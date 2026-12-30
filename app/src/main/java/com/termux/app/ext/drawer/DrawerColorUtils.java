package com.termux.app.ext.drawer;

import androidx.annotation.NonNull;

import com.termux.app.core.theme.ColorResolver;

/**
 * The contrast helpers for the sessions drawer, whose colors are derived from the color scheme of the terminal,
 * so that the drawer looks like the terminal it belongs to instead of having its own hardcoded black and white.
 *
 * The functions are pure, so that the contrast rules can be tested without an activity. The blending itself lives
 * only in {@link ColorResolver#blendColors}, which this class delegates to.
 */
public final class DrawerColorUtils {

    /** The palette color that is the accent of the drawer, the same `color4` that the other surfaces use. */
    static final String ACCENT_COLOR_NAME = "color4";
    /** The palette color of failed sessions, the same `color1` that the failed notification cards use. */
    static final String ERROR_COLOR_NAME = "color1";

    /** The minimum contrast ratio of normal text against its background, from WCAG AA. */
    private static final double MINIMUM_TEXT_CONTRAST_RATIO = 4.5;

    private DrawerColorUtils() {
    }

    /**
     * @return The color that is {@code ratio} of the way from {@code base} to {@code accent}, where the
     *         ratio is clamped to the range from 0 to 1.
     *
     * A small ratio is used to tint a background with the accent color, like for the row of the session
     * that is shown in the terminal, which keeps the text readable on it. The blend has a single implementation
     * in {@link ColorResolver#blendColors(int, int, float)}.
     */
    public static int blend(int base, int accent, float ratio) {
        return ColorResolver.blendColors(base, accent, ratio);
    }

    /**
     * @return Whether the text of the drawer must be dark to be readable on {@code backgroundColor}.
     *
     * The perceived brightness is used instead of the luminance of the color, since a saturated color like
     * a bright green would otherwise be treated as dark. This is only the last-resort correction for the case
     * where the color scheme has no usable foreground or where its accent collides with its background; every
     * normal drawer color still comes from the palette.
     */
    public static boolean isLightBackground(int backgroundColor) {
        int red = (backgroundColor >> 16) & 0xFF;
        int green = (backgroundColor >> 8) & 0xFF;
        int blue = backgroundColor & 0xFF;
        return (red * 299 + green * 587 + blue * 114) / 1000 > 128;
    }

    /**
     * @return A readable dark or light text color for {@code backgroundColor}, used only when the palette has
     *         no foreground of its own or its accent is indistinguishable from the background.
     */
    public static int contrastingTextColor(int backgroundColor) {
        return isLightBackground(backgroundColor) ? 0xFF212121 : 0xFFEEEEEE;
    }

    /**
     * @return {@code color} when its contrast with {@code backgroundColor} is enough for normal text, otherwise
     *         {@code fallback} when it is readable there, or the last-resort contrasting text color.
     *
     * Used for the palette colors that carry a state, like the red of a failed session, so that a color scheme
     * with a light background cannot draw light state text on it.
     */
    static int readableColor(int color, int backgroundColor, int fallback) {
        if (contrastRatio(color, backgroundColor) >= MINIMUM_TEXT_CONTRAST_RATIO) return color;
        if (contrastRatio(fallback, backgroundColor) >= MINIMUM_TEXT_CONTRAST_RATIO) return fallback;
        return contrastingTextColor(backgroundColor);
    }

    private static double contrastRatio(int first, int second) {
        double firstLuminance = relativeLuminance(first);
        double secondLuminance = relativeLuminance(second);
        double lighter = Math.max(firstLuminance, secondLuminance);
        double darker = Math.min(firstLuminance, secondLuminance);
        return (lighter + 0.05) / (darker + 0.05);
    }

    private static double relativeLuminance(int color) {
        return 0.2126 * linearizeChannel((color >> 16) & 0xFF)
            + 0.7152 * linearizeChannel((color >> 8) & 0xFF)
            + 0.0722 * linearizeChannel(color & 0xFF);
    }

    private static double linearizeChannel(int channel) {
        double srgb = channel / 255.0;
        return srgb <= 0.04045 ? srgb / 12.92 : Math.pow((srgb + 0.055) / 1.055, 2.4);
    }

    /**
     * @return {@code accent} if it can be told apart from {@code backgroundColor}, or the contrasting text
     *         color when it cannot, like when the color scheme sets both to the same value.
     */
    public static int visibleAccentColor(int accent, int backgroundColor) {
        return accent == backgroundColor ? contrastingTextColor(backgroundColor) : accent;
    }

    /** @return A human readable description of {@code color}, like {@code #ff00ff00}, for the logs. */
    @NonNull
    public static String toHexString(int color) {
        return String.format("#%08x", color);
    }
}
