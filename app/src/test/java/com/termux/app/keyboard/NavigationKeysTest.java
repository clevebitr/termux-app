package com.termux.app.keyboard;

import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Tests the conversion of a key event to the canonical token that the navigation keymap stores, since a mistake
 * here would make a configured key either never match or match a different key than the one that the hint
 * overlay shows.
 */
public class NavigationKeysTest {

    @Test
    public void testCharactersKeepTheirCase() {
        Assert.assertEquals("g", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_G, 'g', 'g',
            false, false, false));
        Assert.assertEquals("G", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_G, 'G', 'g',
            false, false, true));
        Assert.assertEquals("?", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_SLASH, '?', '/',
            false, false, true));
        Assert.assertEquals("[", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_LEFT_BRACKET, '[',
            '[', false, false, false));
    }

    @Test
    public void testNamedKeys() {
        Assert.assertEquals("enter", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_ENTER, '\n', '\n',
            false, false, false));
        Assert.assertEquals("esc", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_ESCAPE, 27, 27,
            false, false, false));
        Assert.assertEquals("pgdn", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_PAGE_DOWN, 0, 0,
            false, false, false));
        Assert.assertEquals("shift+tab", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_TAB, 0, 0,
            false, false, true));
    }

    @Test
    public void testModifiersUseTheKeyCode() {
        Assert.assertEquals("ctrl+d", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_D, 4, 'd',
            true, false, false));
        Assert.assertEquals("ctrl+alt+n", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_N, 14, 'n',
            true, true, false));
        Assert.assertEquals("alt+1", NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_1, '1', '1',
            false, true, false));
    }

    @Test
    public void testKeysWithoutAToken() {
        Assert.assertNull(NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_VOLUME_UP, 0, 0,
            false, false, false));
        Assert.assertNull(NavigationKeys.tokenOf(android.view.KeyEvent.KEYCODE_VOLUME_DOWN, 0, 0,
            true, false, false));
    }

    @Test
    public void testNormalizeToken() {
        Assert.assertEquals("ctrl+d", NavigationKeys.normalizeToken("Ctrl+D"));
        Assert.assertEquals("enter", NavigationKeys.normalizeToken("Enter"));
        Assert.assertEquals("esc", NavigationKeys.normalizeToken("Escape"));
        Assert.assertEquals("G", NavigationKeys.normalizeToken("G"));
        Assert.assertEquals("ctrl+alt+space", NavigationKeys.normalizeToken("Alt+Ctrl+Space"));
        Assert.assertNull(NavigationKeys.normalizeToken("ctrl+"));
        Assert.assertNull(NavigationKeys.normalizeToken("ab"));
        Assert.assertNull(NavigationKeys.normalizeToken("hyper+x"));
    }

    @Test
    public void testNormalizeSequence() {
        List<String> tokens = NavigationKeys.normalizeSequence("g  t");
        Assert.assertNotNull(tokens);
        Assert.assertEquals(Arrays.asList("g", "t"), tokens);

        Assert.assertNull(NavigationKeys.normalizeSequence("g badkey"));
        Assert.assertNull(NavigationKeys.normalizeSequence("   "));
    }
}
