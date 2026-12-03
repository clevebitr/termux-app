package com.termux.app.ext.drawer;

import org.junit.Assert;
import org.junit.Test;

/**
 * Tests the colors of the sessions drawer, which are derived from the color scheme of the terminal, since a
 * color scheme with a light background must not produce a drawer with an unreadable text and the accent of
 * the current session must stay visible on any background.
 */
public class DrawerColorUtilsTest {

    @Test
    public void testBlend() {
        int base = 0xFF000000;
        int accent = 0xFFFFFFFF;

        Assert.assertEquals(base, DrawerColorUtils.blend(base, accent, 0f));
        Assert.assertEquals(accent, DrawerColorUtils.blend(base, accent, 1f));
        Assert.assertEquals(0xFF808080, DrawerColorUtils.blend(base, accent, 0.5f));
        // The ratio is clamped, so a value from a drag or from a broken config cannot invert the colors.
        Assert.assertEquals(base, DrawerColorUtils.blend(base, accent, -1f));
        Assert.assertEquals(accent, DrawerColorUtils.blend(base, accent, 5f));
    }

    @Test
    public void testIsLightBackground() {
        Assert.assertTrue(DrawerColorUtils.isLightBackground(0xFFFFFFFF));
        Assert.assertTrue(DrawerColorUtils.isLightBackground(0xFFF0F0F0));
        Assert.assertFalse(DrawerColorUtils.isLightBackground(0xFF000000));
        Assert.assertFalse(DrawerColorUtils.isLightBackground(0xFF202020));
        // A saturated green is bright even though its blue channel is zero.
        Assert.assertTrue(DrawerColorUtils.isLightBackground(0xFF00FF00));
    }

    @Test
    public void testContrastingTextColor() {
        Assert.assertEquals(0xFF212121, DrawerColorUtils.contrastingTextColor(0xFFFFFFFF));
        Assert.assertEquals(0xFFEEEEEE, DrawerColorUtils.contrastingTextColor(0xFF000000));
    }

    @Test
    public void testVisibleAccentColor() {
        // An accent that is the same color as the background would make the strip of the current session
        // invisible, so the text color is used instead.
        Assert.assertEquals(0xFFEEEEEE, DrawerColorUtils.visibleAccentColor(0xFF000000, 0xFF000000));
        Assert.assertEquals(0xFF0000FF, DrawerColorUtils.visibleAccentColor(0xFF0000FF, 0xFF000000));
    }
}
