package com.termux.app.widget;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.core.theme.ColorResolver;
import com.termux.shared.data.DataUtils;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.TerminalSession;

/**
 * The colors, the shapes and the drawables that the dialogs of the fork share, like the terminal context menu,
 * the recent notifications dialog and the window of the Material 3 dialogs, so that they all use the same
 * color scheme colors and the same rounded corner tokens.
 */
public final class TerminalDialogStyles {

    /** The rounding of a dialog window, which is the large corner size of Material 3. */
    public static final int DIALOG_CORNER_DP = 16;
    /** The rounding of a row, a card or a chip inside a dialog, which is the medium corner size of Material 3. */
    public static final int ROW_CORNER_DP = 12;
    /** The fraction of the foreground color that is blended into a default background to separate it from the terminal. */
    private static final float BACKGROUND_BLEND_RATIO = 0.10f;

    private TerminalDialogStyles() {
    }

    /** @return The corner radius of a dialog window in pixels, from the shape tokens of the app. */
    public static int dialogCornerRadiusPx(@NonNull Context context) {
        return context.getResources().getDimensionPixelSize(R.dimen.termux_dialog_corner_radius);
    }

    /** @return The corner radius of a row, a card or a chip in pixels, from the shape tokens of the app. */
    public static int rowCornerRadiusPx(@NonNull Context context) {
        return context.getResources().getDimensionPixelSize(R.dimen.termux_row_corner_radius);
    }

    /** @return The corner radius of a key cap, a shortcut chip or a small control in pixels. */
    public static int chipCornerRadiusPx(@NonNull Context context) {
        return context.getResources().getDimensionPixelSize(R.dimen.termux_chip_corner_radius);
    }

    /** @return The horizontal margin between a dialog and the edge of the screen in pixels. */
    public static int dialogMarginPx(@NonNull Context context) {
        return context.getResources().getDimensionPixelSize(R.dimen.termux_dialog_margin);
    }

    /** @return The maximum width of a dialog in pixels. */
    public static int dialogMaxWidthPx(@NonNull Context context) {
        return context.getResources().getDimensionPixelSize(R.dimen.termux_dialog_max_width);
    }

    /** @return The padding of the content of a dialog in pixels. */
    public static int dialogPaddingPx(@NonNull Context context) {
        return context.getResources().getDimensionPixelSize(R.dimen.termux_dialog_padding);
    }

    /** @return The minimum height of a text button of a dialog in pixels. */
    public static int dialogButtonHeightPx(@NonNull Context context) {
        return context.getResources().getDimensionPixelSize(R.dimen.termux_dialog_button_height);
    }

    /** @return The background color of a dialog, which is derived from the global color scheme if not set. */
    public static int getBackgroundColor(@Nullable String value, int foregroundColor) {
        return getBackgroundColor(value, foregroundColor, null);
    }

    /**
     * @return The background color of a dialog, which follows the palette of {@code session} when it is
     *         available and is derived from the global color scheme otherwise.
     */
    public static int getBackgroundColor(@Nullable String value, int foregroundColor,
                                         @Nullable TerminalSession session) {
        if (!DataUtils.isNullOrEmpty(value))
            return ColorResolver.resolve(value, ColorResolver.THEME_BACKGROUND, session);

        int backgroundColor = ColorResolver.getSessionColor(session, ColorResolver.THEME_BACKGROUND);
        // Blend the background towards the foreground color with the shared ratio and blending function, so
        // that the surface is visible when it would otherwise have the same color as the terminal behind it.
        return ColorResolver.blendColors(backgroundColor, foregroundColor, BACKGROUND_BLEND_RATIO);
    }

    /** @return The accent color of a dialog, which is the `color4` of the global color scheme by default. */
    public static int getAccentColor(@Nullable String value, int foregroundColor) {
        return getAccentColor(value, foregroundColor, "color4", null);
    }

    /**
     * @return The accent color of a dialog, which is the `color4` of the palette of {@code session} when it
     *         is available.
     */
    public static int getAccentColor(@Nullable String value, int foregroundColor,
                                     @Nullable TerminalSession session) {
        return getAccentColor(value, foregroundColor, "color4", session);
    }

    /**
     * @return The accent color of a surface of {@code session}, with {@code defaultThemeColorName} as the
     *         palette color when {@code value} is empty or invalid.
     */
    public static int getAccentColor(@Nullable String value, int foregroundColor,
                                     @NonNull String defaultThemeColorName,
                                     @Nullable TerminalSession session) {
        int accent = ColorResolver.resolve(value, defaultThemeColorName, session);
        // An accent color of a color scheme without a color set for it can be fully transparent, in which
        // case the border would not be visible, so fall back to the foreground color.
        if (Color.alpha(accent) == 0) accent = foregroundColor;
        return ColorResolver.replaceAlpha(accent, 0xFF);
    }

    /** @return The color of the theme attribute {@code attr}, or {@code fallback} if the theme does not set it. */
    public static int themeColor(@NonNull Context context, int attr, int fallback) {
        TypedValue value = new TypedValue();
        if (!context.getTheme().resolveAttribute(attr, value, true)) return fallback;
        if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT)
            return value.data;
        if (value.resourceId != 0) {
            try {
                return ContextCompat.getColor(context, value.resourceId);
            } catch (Resources.NotFoundException e) {
                return fallback;
            }
        }
        return fallback;
    }

    /** @return The background of a dialog, with the given corner radius and border width in pixels. */
    @NonNull
    public static GradientDrawable createDialogBackgroundPx(@NonNull Context context, int backgroundColor,
                                                            int accentColor, int cornerRadiusPx, int borderWidthPx) {
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setCornerRadius(cornerRadiusPx);
        background.setColor(backgroundColor);
        if (borderWidthPx > 0)
            background.setStroke(borderWidthPx, accentColor);
        return background;
    }

    /**
     * @return The background of a row of a dialog, which highlights it with the accent color while it is
     *         pressed, instead of a ripple, so that the rows look like part of a rounded dialog.
     */
    @NonNull
    public static StateListDrawable createRowBackground(@NonNull Context context, int accentColor) {
        return createRowBackgroundPx(context, accentColor, rowCornerRadiusPx(context));
    }

    /**
     * 目的 — 为自绘的对话框按钮提供键盘焦点态，使 Tab 到达按钮时用户能看出焦点位置。
     *
     * <p>行为 — 获得焦点时以强调色淡填充并描边 1dp，按下时填充加深，其余状态透明；与行的按下态使用同一套
     * 强调色与圆角，因此按钮与同一对话框内的行观感一致。</p>
     *
     * <p>约束 — 调用方仍需自行调用 {@code setFocusable(true)} 与 {@code setOnClickListener}，否则焦点不会到达、
     * 回车也不会执行。</p>
     */
    @NonNull
    public static StateListDrawable createFocusableButtonBackground(@NonNull Context context, int accentColor) {
        StateListDrawable background = new StateListDrawable();

        GradientDrawable pressed = new GradientDrawable();
        pressed.setShape(GradientDrawable.RECTANGLE);
        pressed.setCornerRadius(dp(context, ROW_CORNER_DP));
        pressed.setColor(ColorResolver.scaleAlpha(accentColor, 0.30f));

        GradientDrawable focused = new GradientDrawable();
        focused.setShape(GradientDrawable.RECTANGLE);
        focused.setCornerRadius(dp(context, ROW_CORNER_DP));
        focused.setColor(ColorResolver.scaleAlpha(accentColor, 0.16f));
        focused.setStroke(Math.max(1, dp(context, 2)), accentColor);

        background.addState(new int[]{android.R.attr.state_pressed}, pressed);
        background.addState(new int[]{android.R.attr.state_focused}, focused);
        background.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
        return background;
    }

    /**
     * @return The background of a row of a dialog, which highlights it with the accent color while it is
     *         pressed, focused or selected, instead of a ripple, so that the rows look like part of a rounded
     *         dialog. The states are ordered so that a pressed row wins over a focused or selected one, and the
     *         keyboard focus is visible with the outline and the light fill of the focus state.
     */
    @NonNull
    public static StateListDrawable createRowBackground(@NonNull Context context, int accentColor, int cornerRadiusDp) {
        return createRowBackgroundPx(context, accentColor, dp(context, cornerRadiusDp));
    }

    @NonNull
    private static StateListDrawable createRowBackgroundPx(@NonNull Context context, int accentColor,
                                                           int cornerRadiusPx) {
        StateListDrawable background = new StateListDrawable();

        GradientDrawable pressed = new GradientDrawable();
        pressed.setShape(GradientDrawable.RECTANGLE);
        pressed.setCornerRadius(cornerRadiusPx);
        pressed.setColor(ColorResolver.scaleAlpha(accentColor, 0.30f));
        background.addState(new int[]{android.R.attr.state_pressed}, pressed);

        GradientDrawable focused = new GradientDrawable();
        focused.setShape(GradientDrawable.RECTANGLE);
        focused.setCornerRadius(cornerRadiusPx);
        focused.setColor(ColorResolver.scaleAlpha(accentColor, 0.16f));
        focused.setStroke(dp(context, 2), accentColor);
        background.addState(new int[]{android.R.attr.state_focused}, focused);

        GradientDrawable selected = new GradientDrawable();
        selected.setShape(GradientDrawable.RECTANGLE);
        selected.setCornerRadius(cornerRadiusPx);
        selected.setColor(ColorResolver.scaleAlpha(accentColor, 0.30f));
        background.addState(new int[]{android.R.attr.state_selected}, selected);

        background.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));

        return background;
    }

    /**
     * 目的 — 为可被键盘选中的对话框行提供可见的选中态。
     *
     * <p>行为 — 状态为 {@code state_selected} 时以强调色淡填充并描边 1dp，按下时填充加深；其余状态透明。选中态由
     * 调用方通过 {@code View.setSelected(boolean)} 切换，因此同一个行视图可以在选中与普通之间切换而无需重建背景。</p>
     *
     * <p>约束 — 只用于自行绘制行、不依赖 {@code ListView} 选择器的高亮；行内的文字颜色是纯色，不随选中态变化，
     * 需要更强对比时由调用方另行调整透明度。</p>
     */
    @NonNull
    public static StateListDrawable createSelectableRowBackground(@NonNull Context context, int accentColor) {
        return createSelectableRowBackground(context, accentColor, ROW_CORNER_DP);
    }

    /**
     * 目的 — 同 {@link #createSelectableRowBackground(Context, int)}，但由调用方给定圆角半径。
     *
     * <p>行为 — 与 {@link #createRowBackground(Context, int, int)} 的按下态一致，另加 {@code state_selected} 的
     * 淡填充与描边。</p>
     *
     * <p>约束 — 调用方必须自行维护选中项的唯一性与可见性，本方法不处理滚动与焦点。</p>
     */
    @NonNull
    public static StateListDrawable createSelectableRowBackground(@NonNull Context context, int accentColor,
                                                                 int cornerRadiusDp) {
        StateListDrawable background = new StateListDrawable();

        GradientDrawable pressed = new GradientDrawable();
        pressed.setShape(GradientDrawable.RECTANGLE);
        pressed.setCornerRadius(dp(context, cornerRadiusDp));
        pressed.setColor(ColorResolver.scaleAlpha(accentColor, 0.30f));

        GradientDrawable selected = new GradientDrawable();
        selected.setShape(GradientDrawable.RECTANGLE);
        selected.setCornerRadius(dp(context, cornerRadiusDp));
        selected.setColor(ColorResolver.scaleAlpha(accentColor, 0.30f));

        background.addState(new int[]{android.R.attr.state_pressed}, pressed);
        background.addState(new int[]{android.R.attr.state_selected}, selected);
        background.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));

        return background;
    }

    /**
     * @return A text view for a row of a dialog, with the given font size and the monospace font if
     *         {@code monospace} is set.
     */
    @NonNull
    public static TextView createTextView(@NonNull Context context, int textColor, float textSizeSp,
                                         boolean monospace, boolean bold) {
        TextView textView = new TextView(context);
        textView.setTextColor(textColor);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
        textView.setGravity(Gravity.CENTER_VERTICAL);
        if (monospace)
            textView.setTypeface(bold ? android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE,
                android.graphics.Typeface.BOLD) : android.graphics.Typeface.MONOSPACE);
        else if (bold)
            textView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return textView;
    }

    /** @return The {@code dp} value in pixels. */
    public static int dp(@NonNull Context context, float dp) {
        return Math.round(ViewUtils.dpToPx(context, dp));
    }
}
