package com.termux.app.terminal;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.properties.ForkPropertyKeys;
import com.termux.shared.data.DataUtils;
import com.termux.shared.logger.Logger;

import java.util.Locale;

/**
 * 目的 — 会话切换时让旧内容滑出、新内容自另一侧滑入，呈现整屏横向换页的观感，而不是内容瞬变。
 *
 * <p>行为 — 切换前用 {@link #capture()} 把终端当前帧绘制到位图；会话切换完成后再调用 {@link #play}，位图以
 * 图片视图覆盖在终端视图之上向一侧滑出，终端视图同时自相反方向滑入，两者同步、位移相等。方向与触发动作一致：
 * 切到下一会话时旧内容向左滑出、新内容自右侧滑入；切到上一会话时相反。</p>
 *
 * <p>约束 — 一个终端视图同时只承载一个会话，旧内容因此只能来自位图，不能来自第二个视图；采集在视图尚未测量
 * 或尺寸为零时返回 {@code null}，调用方据此退化为瞬时切换。动画期间再次切换会先结束前一次动画并复位位移，
 * 因此不会有两次位移叠加。视图必须已挂到父容器上，否则 {@link #play} 只回收位图而不播放。</p>
 */
public final class SessionSwitchAnimator {

    private static final String LOG_TAG = "SessionSwitchAnimator";

    /**
     * 动画时长。取 220 毫秒：短于系统 Activity 切换的 300 毫秒，使连续切换会话时手感接近翻页而
     * 不产生等待感。
     */
    public static final long DURATION_MS = 220;

    /** 切换动画的档位，取值由 `session-switch-animation` 属性决定。 */
    public enum Mode {
        /** 不播放动画，会话内容瞬时替换。 */
        NONE("none"),
        /** 旧内容滑出、新内容滑入。 */
        SLIDE("slide");

        @NonNull
        private final String mValue;

        Mode(@NonNull String value) {
            mValue = value;
        }

        /** @return The value of the mode in the `session-switch-animation` property. */
        @NonNull
        public String value() {
            return mValue;
        }

        /**
         * @return The mode of the property value, which is {@link #SLIDE} for an empty value, since sliding is
         *         the configured default, and for an unknown value, which is logged and otherwise ignored.
         */
        @NonNull
        public static Mode parse(@Nullable String value) {
            if (DataUtils.isNullOrEmpty(value)) return SLIDE;

            String normalized = value.trim().toLowerCase(Locale.ROOT);
            if (NONE.mValue.equals(normalized)) return NONE;
            if (SLIDE.mValue.equals(normalized)) return SLIDE;

            Logger.logWarn(LOG_TAG, "The value \"" + value + "\" for the \""
                + ForkPropertyKeys.SESSION_SWITCH_ANIMATION
                + "\" property is unknown, using \"" + SLIDE.mValue + "\"");
            return SLIDE;
        }
    }

    @NonNull
    private final View mView;

    @Nullable
    private ValueAnimator mAnimator;
    @Nullable
    private ImageView mOverlay;
    @Nullable
    private Bitmap mOutgoing;

    /**
     * @param view The terminal view whose content is switched, which is also the view that slides in.
     */
    public SessionSwitchAnimator(@NonNull View view) {
        mView = view;
    }

    /** @return The view that this animator slides, so that a caller can reuse the animator per view. */
    @NonNull
    public View getView() {
        return mView;
    }

    /**
     * Draw the current content of the view into a bitmap, which becomes the outgoing frame of the animation.
     *
     * @return The bitmap, or {@code null} if the view is not laid out or the frame cannot be captured, in which
     *         case the caller must not start an animation.
     */
    @Nullable
    public Bitmap capture() {
        int width = mView.getWidth();
        int height = mView.getHeight();
        if (width <= 0 || height <= 0) return null;

        Bitmap bitmap;
        try {
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError e) {
            Logger.logWarn(LOG_TAG, "Not enough memory to capture the terminal frame, the session is switched "
                + "without an animation");
            return null;
        }

        try {
            mView.draw(new Canvas(bitmap));
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to capture the terminal frame, the session is "
                + "switched without an animation", e);
            bitmap.recycle();
            return null;
        }

        return bitmap;
    }

    /**
     * Slide the captured frame out of the view while the view slides in from the opposite side.
     *
     * @param outgoing The frame from {@link #capture()}, which this method owns and recycles.
     * @param forward  Whether the next session is shown, which decides the direction.
     */
    public void play(@NonNull Bitmap outgoing, boolean forward) {
        // A previous animation must not keep its translation nor its overlay, since both would be added to
        // the offsets of this one.
        cancel();

        ViewParent parent = mView.getParent();
        int width = mView.getWidth();
        int height = mView.getHeight();
        if (!(parent instanceof ViewGroup) || width <= 0 || height <= 0) {
            outgoing.recycle();
            return;
        }

        ViewGroup container = (ViewGroup) parent;
        ImageView overlay = new ImageView(mView.getContext());
        overlay.setScaleType(ImageView.ScaleType.FIT_XY);
        overlay.setImageBitmap(outgoing);
        overlay.setFocusable(false);
        overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        container.addView(overlay, new ViewGroup.LayoutParams(width, height));

        // The overlay is laid out at the origin of the container, which is where the terminal view is in the
        // pane layout, but the offsets are taken from the view so that a differently placed view still works.
        float baseX = mView.getX();
        float baseY = mView.getY();
        overlay.setX(baseX);
        overlay.setY(baseY);

        mOverlay = overlay;
        mOutgoing = outgoing;

        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(DURATION_MS);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            float fraction = (float) animation.getAnimatedValue();
            overlay.setX(baseX + outgoingOffset(fraction, forward, width));
            mView.setTranslationX(incomingOffset(fraction, forward, width));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                finish();
            }
        });

        mAnimator = animator;
        animator.start();
    }

    /** End a running animation immediately, which restores the view and removes the overlay. */
    public void cancel() {
        ValueAnimator animator = mAnimator;
        if (animator != null) {
            // Cancelling notifies the listener, which finishes the animation and clears the fields.
            mAnimator = null;
            animator.cancel();
        }
        finish();
    }

    /** Reset the view and remove the overlay, which is safe to call when no animation is running. */
    private void finish() {
        mView.setTranslationX(0f);

        ImageView overlay = mOverlay;
        mOverlay = null;
        if (overlay != null) {
            ViewParent parent = overlay.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(overlay);
            overlay.setImageDrawable(null);
        }

        Bitmap outgoing = mOutgoing;
        mOutgoing = null;
        if (outgoing != null && !outgoing.isRecycled()) outgoing.recycle();
    }

    /**
     * @return The horizontal offset of the outgoing frame, which moves away from the view as the fraction grows.
     */
    static float outgoingOffset(float fraction, boolean forward, int width) {
        return forward ? -width * fraction : width * fraction;
    }

    /**
     * @return The horizontal offset of the view, which starts at one side and reaches zero at the end.
     */
    static float incomingOffset(float fraction, boolean forward, int width) {
        return forward ? width * (1f - fraction) : -width * (1f - fraction);
    }
}
