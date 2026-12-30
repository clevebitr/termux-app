package com.termux.app.ext.split;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.core.theme.ColorResolver;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

/**
 * The layout of the split screen, which shows two terminal panes next to each other, or above each other,
 * with a divider between them that can be dragged to change their relative sizes.
 *
 * The controller only owns the state and the geometry of the panes, and not the sessions or the terminal
 * views, since those are managed by the activity, which also has to react when the active pane changes.
 */
public final class TerminalSplitScreenController {

    /** The size of the divider between the panes in dp, which is thicker than the drawn line. */
    private static final float DIVIDER_SIZE_DP = 6;
    /** The minimum and the maximum size of the first pane, so that neither pane can be dragged away. */
    private static final float MIN_PANE_RATIO = 0.2f;
    private static final float MAX_PANE_RATIO = 0.8f;
    /** The interval at which a drag of the divider may resize the panes, since that resizes the sessions. */
    private static final long DIVIDER_DRAG_INTERVAL_MS = 40;

    @NonNull
    private final Context mContext;
    @NonNull
    private final FrameLayout[] mPaneContainers;
    @Nullable
    private final LinearLayout mPanesContainer;
    @Nullable
    private final View mDivider;
    /** The relative sizes of the panes, as the weights of the {@link LinearLayout} that holds them. */
    @NonNull
    private final float[] mPaneWeights = new float[]{1f, 1f};

    private boolean mEnabled;
    private int mOrientation = LinearLayout.VERTICAL;
    /** The pane whose session supplies the colors of the active border and the divider. */
    private int mActivePaneIndex;

    /** The location and the size of the panes container when a drag of the divider started. */
    @NonNull
    private final int[] mDividerContainerLocation = new int[2];
    private int mDividerContainerSize;
    private long mDividerLastUpdateTime;

    public TerminalSplitScreenController(@NonNull Context context, @NonNull FrameLayout[] paneContainers,
                                         @Nullable LinearLayout panesContainer, @Nullable View divider) {
        mContext = context;
        mPaneContainers = paneContainers;
        mPanesContainer = panesContainer;
        mDivider = divider;
    }

    /** @return Whether the split screen is enabled, i.e. whether the secondary pane is shown. */
    public boolean isEnabled() {
        return mEnabled;
    }

    /** Show or hide the secondary pane, and make the divider visible with it. */
    public void setEnabled(boolean enabled) {
        mEnabled = enabled;
        mPaneContainers[1].setVisibility(enabled ? View.VISIBLE : View.GONE);
        if (mDivider != null) mDivider.setVisibility(enabled ? View.VISIBLE : View.GONE);
    }

    /** @return The orientation of the panes, either {@link LinearLayout#VERTICAL} or {@link LinearLayout#HORIZONTAL}. */
    public int getOrientation() {
        return mOrientation;
    }

    /** @return The size of the first pane relative to the container, between 0.2 and 0.8. */
    public float getPaneRatio() {
        return mPaneWeights[0];
    }

    /**
     * Set the relative sizes of the panes, like to restore them after the activity was recreated.
     *
     * The views are not touched, so that this can be called before {@link #updateLayout()}, which applies
     * the new sizes together with the orientation and the visibility of the panes.
     */
    public void setPaneRatio(float ratio) {
        if (Float.isNaN(ratio) || Float.isInfinite(ratio)) return;

        mPaneWeights[0] = clampPaneRatio(ratio);
        mPaneWeights[1] = 1f - mPaneWeights[0];
    }

    /**
     * @return The ratio of the first pane, clamped to the range that keeps both panes visible, so that a
     *         restored or dragged value can never hide one of them.
     */
    static float clampPaneRatio(float ratio) {
        return Math.max(MIN_PANE_RATIO, Math.min(MAX_PANE_RATIO, ratio));
    }

    /** @param orientation The orientation of the panes, either {@link LinearLayout#VERTICAL} or {@link LinearLayout#HORIZONTAL}. */
    public void setOrientation(int orientation) {
        if (orientation != LinearLayout.VERTICAL && orientation != LinearLayout.HORIZONTAL) return;
        mOrientation = orientation;
    }

    /** Apply the orientation and the sizes of the panes to their views. */
    public void updateLayout() {
        if (mPanesContainer == null) return;

        final boolean isVertical = mOrientation == LinearLayout.VERTICAL;
        mPanesContainer.setOrientation(mOrientation);

        if (!mEnabled) {
            mPaneContainers[0].setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
            return;
        }

        for (int i = 0; i < mPaneContainers.length; i++) {
            mPaneContainers[i].setLayoutParams(new LinearLayout.LayoutParams(
                isVertical ? LinearLayout.LayoutParams.MATCH_PARENT : 0,
                isVertical ? 0 : LinearLayout.LayoutParams.MATCH_PARENT,
                mPaneWeights[i]));
        }

        if (mDivider != null) {
            int dividerSize = dp(DIVIDER_SIZE_DP);
            mDivider.setLayoutParams(new LinearLayout.LayoutParams(
                isVertical ? LinearLayout.LayoutParams.MATCH_PARENT : dividerSize,
                isVertical ? dividerSize : LinearLayout.LayoutParams.MATCH_PARENT));
            applyDividerColor();
        }
    }

    /**
     * Draw a border around {@code activeIndex}, so that the active pane can be told apart from the other,
     * and color the divider from the active session color scheme so that the split chrome follows the
     * terminal colors instead of fixed gray values.
     */
    public void updatePaneActiveStates(int activeIndex) {
        if (activeIndex < 0 || activeIndex >= mPaneContainers.length) return;
        mActivePaneIndex = activeIndex;

        int foreground = sessionColor(activeIndex, ColorResolver.THEME_FOREGROUND);
        int accent = sessionColor(activeIndex, "color4");
        if (Color.alpha(accent) == 0) accent = foreground;
        accent = ColorResolver.replaceAlpha(accent, 0xFF);

        for (int i = 0; i < mPaneContainers.length; i++) {
            FrameLayout container = mPaneContainers[i];
            if (container == null) continue;

            container.setForeground(mEnabled && i == activeIndex
                ? createActiveBorderDrawable(accent) : null);
        }
        applyDividerColor(foreground);
    }

    /** Color the divider with the foreground of the active session, using the divider alpha token. */
    private void applyDividerColor() {
        applyDividerColor(sessionColor(mActivePaneIndex, ColorResolver.THEME_FOREGROUND));
    }

    private void applyDividerColor(int foreground) {
        if (mDivider != null)
            mDivider.setBackgroundColor(ColorResolver.scaleAlpha(foreground, 0.13f));
    }

    /** @return The border drawable with the accent stroke derived from the active session color scheme. */
    @NonNull
    private Drawable createActiveBorderDrawable(int accentColor) {
        Drawable border = ContextCompat.getDrawable(mContext, R.drawable.terminal_pane_active_border);
        if (border instanceof GradientDrawable) {
            GradientDrawable gradient = (GradientDrawable) border.mutate();
            gradient.setStroke(dp(1), accentColor);
            return gradient;
        }

        GradientDrawable fallback = new GradientDrawable();
        fallback.setShape(GradientDrawable.RECTANGLE);
        fallback.setStroke(dp(1), accentColor);
        return fallback;
    }

    /** @return The color {@code name} of the session shown in the pane at {@code paneIndex}. */
    private int sessionColor(int paneIndex, @NonNull String name) {
        TerminalSession session = null;
        if (paneIndex >= 0 && paneIndex < mPaneContainers.length) {
            TerminalView terminalView = findTerminalView(mPaneContainers[paneIndex]);
            if (terminalView != null) session = terminalView.getCurrentSession();
        }
        return ColorResolver.getSessionColor(session, name);
    }

    /** @return The descendant {@link TerminalView} of {@code view}, or {@code null} if there is none. */
    @Nullable
    private static TerminalView findTerminalView(@Nullable View view) {
        if (view instanceof TerminalView) return (TerminalView) view;
        if (!(view instanceof ViewGroup)) return null;

        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            TerminalView terminalView = findTerminalView(group.getChildAt(i));
            if (terminalView != null) return terminalView;
        }
        return null;
    }

    /** Make the divider between the panes draggable, so that their relative sizes can be changed. */
    public void setUpDividerTouchListener() {
        if (mDivider == null) return;

        mDivider.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    view.getParent().requestDisallowInterceptTouchEvent(true);
                    if (mPanesContainer != null) mPanesContainer.getLocationOnScreen(mDividerContainerLocation);
                    mDividerContainerSize = mOrientation == LinearLayout.VERTICAL
                        ? containerHeight() : containerWidth();
                    mDividerLastUpdateTime = 0;
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    // Throttle the updates, since changing the size of the panes resizes the terminal
                    // sessions and sends a SIGWINCH to their processes.
                    long now = SystemClock.uptimeMillis();
                    if (now - mDividerLastUpdateTime < DIVIDER_DRAG_INTERVAL_MS) return true;
                    mDividerLastUpdateTime = now;
                    updatePaneWeights(event.getRawX(), event.getRawY());
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    view.getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                }
                default:
                    return false;
            }
        });
    }

    /** Change the relative sizes of the panes from the position of a drag event of the divider. */
    private void updatePaneWeights(float rawX, float rawY) {
        if (!mEnabled || mDividerContainerSize <= 0) return;

        final boolean isVertical = mOrientation == LinearLayout.VERTICAL;
        float position = (isVertical ? rawY : rawX) -
            (isVertical ? mDividerContainerLocation[1] : mDividerContainerLocation[0]);
        float ratio = clampPaneRatio(position / mDividerContainerSize);
        if (Math.abs(ratio - mPaneWeights[0]) < 0.01f) return;

        setPaneRatio(ratio);
        for (int i = 0; i < mPaneContainers.length; i++) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) mPaneContainers[i].getLayoutParams();
            params.weight = mPaneWeights[i];
            mPaneContainers[i].setLayoutParams(params);
        }
    }

    private int containerHeight() {
        return mPanesContainer != null ? mPanesContainer.getHeight() : 0;
    }

    private int containerWidth() {
        return mPanesContainer != null ? mPanesContainer.getWidth() : 0;
    }

    private int dp(float dp) {
        return Math.round(ViewUtils.dpToPx(mContext, dp));
    }
}
