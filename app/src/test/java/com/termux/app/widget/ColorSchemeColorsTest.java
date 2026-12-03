package com.termux.app.widget;

import org.junit.Assert;
import org.junit.Test;

/**
 * Tests the color helpers that do not need an activity, since {@code android.graphics.Color} is not available
 * on the JVM and every surface of the app shares these two helpers instead of keeping its own copy.
 */
public class ColorSchemeColorsTest {

    @Test
    public void testWithAlphaReplacesTheAlphaChannel() {
        Assert.assertEquals(0x8000FF00, ColorSchemeColors.withAlpha(0xFF00FF00, 0x80));
        // A color without an alpha channel, like the value that a color scheme may contain.
        Assert.assertEquals(0xB300FF00, ColorSchemeColors.withAlpha(0x0000FF00, 0xB3));
        Assert.assertEquals(0x0000FF00, ColorSchemeColors.withAlpha(0xFF00FF00, 0));
        Assert.assertEquals(0xFF00FF00, ColorSchemeColors.withAlpha(0xFF00FF00, 0xFF));
        // Out of range values must not wrap around into a fully transparent or a fully opaque color.
        Assert.assertEquals(0x0000FF00, ColorSchemeColors.withAlpha(0xFF00FF00, -10));
        Assert.assertEquals(0xFF00FF00, ColorSchemeColors.withAlpha(0xFF00FF00, 300));
    }

    @Test
    public void testWithAlphaAcceptsAFactor() {
        Assert.assertEquals(0x8000FF00, ColorSchemeColors.withAlpha(0xFF00FF00, 0.5f));
        Assert.assertEquals(0x0000FF00, ColorSchemeColors.withAlpha(0xFF00FF00, -1f));
        Assert.assertEquals(0xFF00FF00, ColorSchemeColors.withAlpha(0xFF00FF00, 2f));
    }
}
