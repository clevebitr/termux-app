package com.termux.app.core.theme;

import android.graphics.Color;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.data.DataUtils;
import com.termux.shared.logger.Logger;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalColorScheme;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;

import java.util.Locale;

/**
 * 目的 — 作为全应用颜色值的唯一解析入口，统一处理颜色字面量、`theme:<名称>` 配色方案引用与 alpha 操作。
 *
 * <p>行为 — {@link #resolve(String, String)} 把空值、合法字面量或配色方案引用解析为颜色；非法值记录一次
 * 错误并回退到指定的配色方案颜色。{@link #replaceAlpha} 替换 alpha 通道，{@link #scaleAlpha} 在当前
 * alpha 上按比例缩放，语义与命名一一对应。</p>
 *
 * <p>约束 — 不持有可变缓存；调用方在重复刷新路径（如状态栏每秒刷新）必须自行缓存解析结果，不要在每帧或
 * 每个定时 tick 重新解析字符串。</p>
 */
public final class ColorResolver {

    private static final String LOG_TAG = "ColorResolver";

    /** The prefix of a value that references a color of the termux color scheme. */
    public static final String THEME_COLOR_PREFIX = "theme:";

    /** The name of the color scheme color that is used for the status bar background by default. */
    public static final String THEME_BACKGROUND = "background";
    /** The name of the color scheme color that is used for the status bar text by default. */
    public static final String THEME_FOREGROUND = "foreground";

    private ColorResolver() {
    }

    /**
     * Resolve the {@code value} of a color property to a color.
     *
     * @param value The property value, either a `#...` color, a `theme:<name>` reference or empty.
     * @param defaultThemeColorName The color scheme color that is used if the value is empty or invalid.
     * @return The resolved color; an unknown color scheme name falls back to the foreground color, and
     *         {@link Color#WHITE} is returned only when no color scheme is loaded.
     */
    public static int resolve(@Nullable String value, @NonNull String defaultThemeColorName) {
        return resolve(value, defaultThemeColorName, null);
    }

    /**
     * Resolve the {@code value} of a color property against the colors of {@code session}.
     *
     * <p>An empty or invalid value and a {@code theme:<name>} reference use the colors of the current
     * session when it has an emulator, and fall back to the global color scheme otherwise, so that every
     * color of a surface is derived from the same session palette instead of mixing both sources.</p>
     *
     * @param value The property value, either a `#...` color, a `theme:<name>` reference or empty.
     * @param defaultThemeColorName The color scheme color that is used if the value is empty or invalid.
     * @param session The session whose current colors are used, or {@code null} for the global color scheme.
     * @return The resolved color.
     */
    public static int resolve(@Nullable String value, @NonNull String defaultThemeColorName,
                              @Nullable TerminalSession session) {
        if (DataUtils.isNullOrEmpty(value)) return getSessionColor(session, defaultThemeColorName);

        Integer parsed = parseValueOrNull(value.trim(), session);
        if (parsed != null) return parsed;

        Logger.logError(LOG_TAG, "Invalid color \"" + value + "\", using the \""
            + defaultThemeColorName + "\" color of the color scheme instead");
        return getSessionColor(session, defaultThemeColorName);
    }

    /**
     * Resolve the {@code value} of a color property, falling back to a color chosen by the caller.
     *
     * <p>Used by surfaces whose fallback is not a fixed color scheme color, like the extra keys colors which
     * derive their default from the color scheme.</p>
     */
    public static int resolve(@Nullable String value, int fallbackColor) {
        return resolve(value, fallbackColor, null);
    }

    /**
     * Resolve {@code value} with a caller chosen fallback, naming the property in the error log when it is
     * invalid so that a broken configuration can be traced back to its key.
     */
    public static int resolve(@Nullable String value, int fallbackColor, @Nullable String propertyName) {
        if (DataUtils.isNullOrEmpty(value)) return fallbackColor;

        Integer parsed = parseValueOrNull(value.trim(), null);
        if (parsed != null) return parsed;

        String location = propertyName == null ? "" : " defined for the \"" + propertyName + "\" property";
        Logger.logError(LOG_TAG, "Invalid color \"" + value + "\"" + location
            + ", using the derived fallback color instead");
        return fallbackColor;
    }

    @Nullable
    private static Integer parseValueOrNull(@NonNull String trimmedValue, @Nullable TerminalSession session) {
        if (trimmedValue.toLowerCase(Locale.ROOT).startsWith(THEME_COLOR_PREFIX))
            return getSessionColor(session, trimmedValue.substring(THEME_COLOR_PREFIX.length()).trim());

        try {
            return Color.parseColor(trimmedValue);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * @param name The name of the color scheme color, `background`, `foreground`, `cursor` or
     *             `color0` to `color255`.
     * @return The color of the current termux color scheme, the foreground color if the name is unknown, or
     *         {@link Color#WHITE} if no color scheme is loaded.
     */
    public static int getThemeColor(@Nullable String name) {
        TerminalColorScheme colorScheme = TerminalColors.COLOR_SCHEME;
        if (colorScheme == null || name == null) return Color.WHITE;

        String normalizedName = name.trim().toLowerCase(Locale.ROOT);
        int index = themeColorIndex(normalizedName);
        if (index >= 0 && index < colorScheme.mDefaultColors.length)
            return colorScheme.mDefaultColors[index];

        Logger.logError(LOG_TAG, "Unknown color scheme color \"" + name + "\", using the foreground color instead");
        return colorScheme.mDefaultColors[TextStyle.COLOR_INDEX_FOREGROUND];
    }

    /**
     * Resolve the color named {@code name} from the current colors of {@code session}.
     *
     * <p>The names are the same as {@link #getThemeColor(String)}: {@code foreground}, {@code background},
     * {@code cursor} and {@code color0} to {@code color255}. When the session has no emulator or its current
     * colors are not available, the global color scheme is used by {@link #getThemeColor(String)}.</p>
     *
     * @param session The session whose current palette is read, or {@code null} for the global color scheme.
     * @param name The name of the color scheme color.
     * @return The color of the current palette of the session, or of the global color scheme without one.
     */
    public static int getSessionColor(@Nullable TerminalSession session, @Nullable String name) {
        int[] colors = getSessionColors(session);
        if (colors == null || name == null) return getThemeColor(name);

        int index = themeColorIndex(name.trim().toLowerCase(Locale.ROOT));
        if (index >= 0 && index < colors.length) return colors[index];

        Logger.logError(LOG_TAG, "Unknown color scheme color \"" + name + "\", using the foreground color instead");
        return colors[TextStyle.COLOR_INDEX_FOREGROUND];
    }

    /** @return The current palette of {@code session}, or {@code null} when it has no available palette. */
    @Nullable
    private static int[] getSessionColors(@Nullable TerminalSession session) {
        if (session == null) return null;
        TerminalEmulator emulator = session.getEmulator();
        if (emulator == null || emulator.mColors == null) return null;

        int[] colors = emulator.mColors.mCurrentColors;
        if (colors == null || colors.length < TextStyle.NUM_INDEXED_COLORS) return null;
        return colors;
    }

    /** @return The palette index for the normalized name, or -1 if the name is not a valid color name. */
    private static int themeColorIndex(@NonNull String normalizedName) {
        switch (normalizedName) {
            case THEME_BACKGROUND:
            case "bg":
                return TextStyle.COLOR_INDEX_BACKGROUND;
            case THEME_FOREGROUND:
            case "fg":
                return TextStyle.COLOR_INDEX_FOREGROUND;
            case "cursor":
                return TextStyle.COLOR_INDEX_CURSOR;
            default:
                break;
        }

        if (!normalizedName.startsWith("color")) return -1;

        try {
            int index = Integer.parseInt(normalizedName.substring("color".length()));
            return index >= 0 ? index : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** @return Whether the value is a reference to a color of the termux color scheme. */
    public static boolean isThemeColorReference(@Nullable String value) {
        return value != null && value.trim().toLowerCase(Locale.ROOT).startsWith(THEME_COLOR_PREFIX);
    }

    /** @return Whether the value is a valid reference to a color of the termux color scheme. */
    public static boolean isValidThemeColorReference(@Nullable String value) {
        if (!isThemeColorReference(value)) return false;

        String name = value.trim().substring(THEME_COLOR_PREFIX.length()).trim().toLowerCase(Locale.ROOT);
        int index = themeColorIndex(name);
        if (index < 0) return false;
        if (!name.startsWith("color")) return true;

        TerminalColorScheme colorScheme = TerminalColors.COLOR_SCHEME;
        return colorScheme != null && index < colorScheme.mDefaultColors.length;
    }

    /** @return Whether the value is a valid color literal or color scheme reference. */
    public static boolean isValidColorValue(@Nullable String value) {
        if (DataUtils.isNullOrEmpty(value)) return false;

        value = value.trim();
        if (value.toLowerCase(Locale.ROOT).startsWith(THEME_COLOR_PREFIX)) return isValidThemeColorReference(value);

        try {
            Color.parseColor(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** @return The {@code color} with its alpha replaced by {@code alpha}, clamped to 0..255. */
    public static int replaceAlpha(int color, int alpha) {
        int alphaValue = Math.max(0, Math.min(255, alpha));
        return (color & 0x00FFFFFF) | (alphaValue << 24);
    }

    /** @return The {@code color} with its alpha replaced by the factor {@code alpha}, clamped to 0..1. */
    public static int replaceAlpha(int color, float alpha) {
        return replaceAlpha(color, Math.round(Math.max(0f, Math.min(1f, alpha)) * 255));
    }

    /**
     * @return The {@code color} with its existing alpha multiplied by {@code factor}, clamped to 0..1 of the
     *         original alpha.
     */
    public static int scaleAlpha(int color, float factor) {
        int currentAlpha = (color >>> 24) & 0xFF;
        int colorAlpha = Math.round(currentAlpha * Math.max(0f, Math.min(1f, factor)));
        return replaceAlpha(color, colorAlpha);
    }

    /**
     * Blend the {@code overlay} color into the {@code base} color by {@code ratio}.
     *
     * <p>Every ARGB channel is interpolated linearly and rounded to the nearest integer, and the ratio is
     * clamped to the range from 0 to 1. This is the only color blending implementation of the app: dialogs,
     * notification cards and other terminal surfaces must call this method instead of using
     * {@code TerminalColorScheme.blendColors} or keeping a local copy.</p>
     *
     * @param base The color to blend into.
     * @param overlay The color to blend over the base color.
     * @param ratio The ratio of the overlay color, clamped to 0..1.
     * @return The blended color.
     */
    public static int blendColors(int base, int overlay, float ratio) {
        float clampedRatio = Math.max(0f, Math.min(1f, ratio));
        int alpha = blendChannel(base, overlay, clampedRatio, 24);
        int red = blendChannel(base, overlay, clampedRatio, 16);
        int green = blendChannel(base, overlay, clampedRatio, 8);
        int blue = blendChannel(base, overlay, clampedRatio, 0);
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    private static int blendChannel(int base, int overlay, float ratio, int shift) {
        int baseChannel = (base >>> shift) & 0xFF;
        int overlayChannel = (overlay >>> shift) & 0xFF;
        return Math.round(baseChannel + (overlayChannel - baseChannel) * ratio);
    }
}
