package com.termux.app.commands;

import android.view.KeyEvent;

import com.termux.app.testing.LoggingTestBase;

import org.junit.Assert;
import org.junit.Test;

import java.util.Properties;

/**
 * Tests the parsing of the `command-shortcuts` property, which is the single source of the labels of the palette
 * and of the keys that the terminal takes.
 *
 * <p>A mistake here is user visible in two ways: a command shows a shortcut that does not run it, or a shortcut
 * that the user removed still takes the key from the terminal program.</p>
 */
public class CommandShortcutsTest extends LoggingTestBase {

    private static CommandShortcuts parse(String... keyValues) {
        Properties properties = new Properties();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            properties.setProperty(keyValues[i], keyValues[i + 1]);
        }
        return CommandShortcuts.parse(properties);
    }

    @Test
    public void testDefaultsAreUsedWhenThePropertyIsNotSet() {
        CommandShortcuts shortcuts = parse();

        Assert.assertEquals("Ctrl+Shift+P", shortcuts.shortcutFor(CommandShortcuts.ID_PALETTE));
        Assert.assertEquals("Ctrl+Alt+F", shortcuts.shortcutFor("search"));
        Assert.assertEquals("Ctrl+Alt+K", shortcuts.shortcutFor(ShellCommandCatalog.ID_TOGGLE_KEYBOARD));
        Assert.assertEquals("Ctrl+Alt+C", shortcuts.shortcutFor(ShellCommandCatalog.ID_NEW_SESSION));
        Assert.assertEquals("Ctrl+Alt+P", shortcuts.shortcutFor(ShellCommandCatalog.ID_PREVIOUS_SESSION));
        Assert.assertEquals("Ctrl+Alt+N", shortcuts.shortcutFor(ShellCommandCatalog.ID_NEXT_SESSION));
        Assert.assertNull(shortcuts.shortcutFor("split-vertical"));
    }

    @Test
    public void testTheSessionSwitchCommandsAreKnownIds() {
        Assert.assertTrue(CommandShortcuts.isKnownId(ShellCommandCatalog.ID_PREVIOUS_SESSION));
        Assert.assertTrue(CommandShortcuts.isKnownId(ShellCommandCatalog.ID_NEXT_SESSION));
    }

    @Test
    public void testTheSessionSwitchShortcutsCanBeReboundAndRemoved() {
        CommandShortcuts rebound = parse("command-shortcuts", "next-session=Ctrl+PageDown");
        Assert.assertEquals("Ctrl+PageDown", rebound.shortcutFor(ShellCommandCatalog.ID_NEXT_SESSION));
        Assert.assertEquals("Ctrl+Alt+P", rebound.shortcutFor(ShellCommandCatalog.ID_PREVIOUS_SESSION));

        CommandShortcuts removed = parse("command-shortcuts", "previous-session=,next-session=");
        Assert.assertNull(removed.shortcutFor(ShellCommandCatalog.ID_PREVIOUS_SESSION));
        Assert.assertNull(removed.shortcutFor(ShellCommandCatalog.ID_NEXT_SESSION));
    }

    @Test
    public void testAnEntryOnlyOverridesItsOwnCommand() {
        CommandShortcuts shortcuts = parse("command-shortcuts", "search=Ctrl+Shift+S");

        Assert.assertEquals("Ctrl+Shift+S", shortcuts.shortcutFor("search"));
        // The commands that are not listed keep their default, so a configuration only lists what it changes.
        Assert.assertEquals("Ctrl+Alt+K", shortcuts.shortcutFor(ShellCommandCatalog.ID_TOGGLE_KEYBOARD));
        Assert.assertEquals("Ctrl+Shift+P", shortcuts.shortcutFor(CommandShortcuts.ID_PALETTE));
    }

    @Test
    public void testAnEmptyShortcutRemovesTheShortcut() {
        CommandShortcuts shortcuts = parse("command-shortcuts", "search=,new-session=");

        Assert.assertNull(shortcuts.shortcutFor("search"));
        Assert.assertNull(shortcuts.shortcutFor(ShellCommandCatalog.ID_NEW_SESSION));
        Assert.assertEquals("Ctrl+Alt+K", shortcuts.shortcutFor(ShellCommandCatalog.ID_TOGGLE_KEYBOARD));
    }

    @Test
    public void testUnknownCommandIdsAreIgnored() {
        CommandShortcuts shortcuts = parse("command-shortcuts", "not-a-command=Ctrl+Q,search=Ctrl+Alt+G");

        Assert.assertEquals("Ctrl+Alt+G", shortcuts.shortcutFor("search"));
        Assert.assertNull(shortcuts.shortcutFor("not-a-command"));
    }

    @Test
    public void testShortcutsOfTheTerminalActionsCanBeRebound() {
        CommandShortcuts shortcuts = parse(
            "command-shortcuts", "split-vertical=Ctrl+Alt+Up,sessions=Ctrl+Alt+D");

        Assert.assertEquals("Ctrl+Alt+Up", shortcuts.shortcutFor("split-vertical"));
        Assert.assertEquals("Ctrl+Alt+D", shortcuts.shortcutFor("sessions"));
    }

    @Test
    public void testDefaultShortcutsAreFoundByOneLookup() {
        CommandShortcuts shortcuts = parse();

        Assert.assertEquals(CommandShortcuts.ID_PALETTE,
            shortcuts.commandIdFor(KeyEvent.KEYCODE_P, 'p', true, false, true));
        Assert.assertEquals("search",
            shortcuts.commandIdFor(KeyEvent.KEYCODE_F, 'f', true, true, false));
        Assert.assertEquals(ShellCommandCatalog.ID_TOGGLE_KEYBOARD,
            shortcuts.commandIdFor(KeyEvent.KEYCODE_K, 'k', true, true, false));
        Assert.assertEquals(ShellCommandCatalog.ID_NEW_SESSION,
            shortcuts.commandIdFor(KeyEvent.KEYCODE_C, 'c', true, true, false));
        Assert.assertEquals(ShellCommandCatalog.ID_PREVIOUS_SESSION,
            shortcuts.commandIdFor(KeyEvent.KEYCODE_P, 'p', true, true, false));
        Assert.assertEquals(ShellCommandCatalog.ID_NEXT_SESSION,
            shortcuts.commandIdFor(KeyEvent.KEYCODE_N, 'n', true, true, false));
        // The exact modifier combination is part of the key, so a missing modifier does not match.
        Assert.assertNull(shortcuts.commandIdFor(KeyEvent.KEYCODE_F, 'f', true, false, false));
        Assert.assertNull(shortcuts.commandIdFor(KeyEvent.KEYCODE_UNKNOWN, 0, false, false, false));
    }

    @Test
    public void testCharacterShortcutsFollowTheCharacterBeforeThePhysicalKey() {
        CommandShortcuts shortcuts = parse();

        // A layout where the character comes from another physical key still matches the character.
        Assert.assertEquals("search",
            shortcuts.commandIdFor(KeyEvent.KEYCODE_E, 'f', true, true, false));
        // A keyboard that reports no character while a modifier is held falls back to the physical key.
        Assert.assertEquals("search",
            shortcuts.commandIdFor(KeyEvent.KEYCODE_F, 0, true, true, false));
        Assert.assertEquals("search",
            shortcuts.commandIdFor(KeyEvent.KEYCODE_UNKNOWN, 'F', true, true, false));
    }

    @Test
    public void testNamedKeyShortcut() {
        CommandShortcuts shortcuts = parse("command-shortcuts", "split-vertical=Ctrl+Alt+Up");

        Assert.assertEquals("split-vertical",
            shortcuts.commandIdFor(KeyEvent.KEYCODE_DPAD_UP, 0, true, true, false));
        Assert.assertNull(shortcuts.commandIdFor(KeyEvent.KEYCODE_DPAD_DOWN, 0, true, true, false));
    }

    @Test
    public void testACancelledShortcutNoLongerTakesTheKey() {
        CommandShortcuts shortcuts = parse("command-shortcuts", "previous-session=,next-session=");

        Assert.assertNull(shortcuts.commandIdFor(KeyEvent.KEYCODE_P, 'p', true, true, false));
        Assert.assertNull(shortcuts.commandIdFor(KeyEvent.KEYCODE_N, 'n', true, true, false));
        Assert.assertEquals("search",
            shortcuts.commandIdFor(KeyEvent.KEYCODE_F, 'f', true, true, false));
    }

    @Test
    public void testACustomTerminalActionShortcut() {
        CommandShortcuts shortcuts = parse("command-shortcuts", "sessions=Ctrl+Alt+D");

        Assert.assertEquals("sessions",
            shortcuts.commandIdFor(KeyEvent.KEYCODE_D, 'd', true, true, false));
    }

    @Test
    public void testTheFixedPriorityWinsWhenTwoCommandsShareAShortcut() {
        CommandShortcuts shortcuts = parse(
            "command-shortcuts", "split-vertical=Ctrl+Alt+F,sessions=Ctrl+Alt+C");

        // `search` comes before the terminal menu actions, so binding an action to its key does not steal it.
        Assert.assertEquals("search",
            shortcuts.commandIdFor(KeyEvent.KEYCODE_F, 'f', true, true, false));
        // The fixed commands come before the menu actions, so `new-session` keeps its default key.
        Assert.assertEquals(ShellCommandCatalog.ID_NEW_SESSION,
            shortcuts.commandIdFor(KeyEvent.KEYCODE_C, 'c', true, true, false));

        CommandShortcuts paletteConflict = parse("command-shortcuts", "search=Ctrl+Shift+P");
        Assert.assertEquals(CommandShortcuts.ID_PALETTE,
            paletteConflict.commandIdFor(KeyEvent.KEYCODE_P, 'p', true, false, true));
    }
}
