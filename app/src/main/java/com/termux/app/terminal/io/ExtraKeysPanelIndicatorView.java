package com.termux.app.terminal.io;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 目的 — 在虚拟按键面板正上方的右上角显示当前处于第几个面板，使「左滑可进入更多面板」这件事在界面上可见，
 * 而不遮挡按键本身。
 *
 * <p>行为 — 每个面板一个圆点，当前面板的圆点使用激活文字色，其余使用普通文字色并按 {@link #INACTIVE_ALPHA} 降低不
 * 透明度；面板数不大于 1 时由宿主隐藏整个视图。圆点的颜色来自 `extra-keys-foreground` 与
 * `extra-keys-active-foreground`，因此跟随配色方案与 `extra-keys-*` 属性，与按键行的文字观感一致。</p>
 *
 * <p>约束 — 只反映状态，不处理触摸与焦点：宿主负责在面板数、当前页或工具栏可见性变化时调用 {@link #setPanels}
 * 与 {@link #setVisibility}，本视图不自行读取属性。圆点叠在终端内容之上，且按宿主布局只占终端底部的一小块，
 * 不参与终端行列数计算。</p>
 */
public final class ExtraKeysPanelIndicatorView extends View {

    /** The diameter of one dot in dp. */
    private static final float DOT_SIZE_DP = 4;
    /** The gap between two dots in dp. */
    private static final float DOT_GAP_DP = 5;
    /** The space around the dots in dp, so that they are not clipped by the edges of the toolbar. */
    private static final float INSET_DP = 1;
    /** The opacity of the dots of the panels that are not shown, which keeps them visible on any background. */
    private static final float INACTIVE_ALPHA = 0.40f;

    @NonNull
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int mPanelCount;
    private int mSelectedIndex;
    private int mActiveColor = Color.WHITE;
    private int mInactiveColor = Color.WHITE;

    public ExtraKeysPanelIndicatorView(@NonNull Context context) {
        this(context, null);
    }

    public ExtraKeysPanelIndicatorView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ExtraKeysPanelIndicatorView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        // The dots are decoration: touches must reach the terminal toolbar that they are drawn over, and the
        // current panel is already announced by the pager itself for accessibility services.
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * Set the number of the panels and the index of the shown one.
     *
     * @param panelCount The number of the extra keys panels, which is the number of the dots.
     * @param selectedIndex The index of the shown panel, clamped to the dots.
     */
    public void setPanels(int panelCount, int selectedIndex) {
        mPanelCount = Math.max(0, panelCount);
        mSelectedIndex = mPanelCount <= 0 ? 0 : Math.max(0, Math.min(mPanelCount - 1, selectedIndex));
        requestLayout();
        invalidate();
    }

    /**
     * Set the colors of the dots, which are the colors of the text of the extra keys.
     *
     * @param color The text color of the extra keys, used for the panels that are not shown.
     * @param activeColor The active text color of the extra keys, used for the shown panel.
     */
    public void setColors(int color, int activeColor) {
        mActiveColor = activeColor;
        mInactiveColor = withAlpha(color, INACTIVE_ALPHA);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int dot = Math.round(dp(DOT_SIZE_DP));
        int gap = Math.round(dp(DOT_GAP_DP));
        int inset = Math.round(dp(INSET_DP));
        int width = mPanelCount <= 0 ? 0
            : 2 * inset + mPanelCount * dot + Math.max(0, mPanelCount - 1) * gap;
        int height = dot + 2 * inset;
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (mPanelCount <= 0) return;

        float dot = dp(DOT_SIZE_DP);
        float gap = dp(DOT_GAP_DP);
        float inset = dp(INSET_DP);
        float radius = dot / 2f;
        float centerY = getHeight() / 2f;

        for (int index = 0; index < mPanelCount; index++) {
            mPaint.setColor(index == mSelectedIndex ? mActiveColor : mInactiveColor);
            float centerX = inset + radius + index * (dot + gap);
            canvas.drawCircle(centerX, centerY, radius, mPaint);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    /** @return {@code color} with its alpha replaced by {@code alpha}. */
    private static int withAlpha(int color, float alpha) {
        int alphaValue = Math.max(0, Math.min(255, Math.round(alpha * 255)));
        return (color & 0x00FFFFFF) | (alphaValue << 24);
    }

}
