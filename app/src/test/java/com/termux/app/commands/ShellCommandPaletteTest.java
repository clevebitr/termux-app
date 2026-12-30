package com.termux.app.commands;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The filtering rule of the command palette. */
public class ShellCommandPaletteTest {

    private static ShellCommand command(String id, String title, String shortcut) {
        return new ShellCommand(id, title, "Terminal", shortcut, true, () -> { });
    }

    private static List<ShellCommand> all() {
        return Arrays.asList(
            command("search", "Search", null),
            command("sessions", "Sessions", null),
            command("settings", "Settings", "Ctrl+Shift+P"));
    }

    private static List<String> idsOf(List<ShellCommand> commands) {
        List<String> ids = new ArrayList<>();
        for (ShellCommand c : commands) ids.add(c.id);
        return ids;
    }

    @Test
    public void blankQueryKeepsEverything() {
        List<ShellCommand> out = new ArrayList<>();
        ShellCommandPalette.filter(all(), out, "   ");
        assertEquals(3, out.size());
    }

    @Test
    public void matchesTitleCaseInsensitively() {
        List<ShellCommand> out = new ArrayList<>();
        ShellCommandPalette.filter(all(), out, "SESS");
        assertEquals(Collections.singletonList("sessions"), idsOf(out));
    }

    @Test
    public void matchesShortcutToo() {
        List<ShellCommand> out = new ArrayList<>();
        ShellCommandPalette.filter(all(), out, "shift+p");
        assertEquals(Collections.singletonList("settings"), idsOf(out));
    }

    @Test
    public void noMatchProducesEmptyList() {
        List<ShellCommand> out = new ArrayList<>();
        ShellCommandPalette.filter(all(), out, "nothing-matches");
        assertTrue(out.isEmpty());
    }

    @Test
    public void selectionMovesOneRowAndStaysInsideTheList() {
        assertEquals(1, ShellCommandPalette.moveSelection(0, 1, 3));
        assertEquals(2, ShellCommandPalette.moveSelection(2, 1, 3));
        assertEquals(0, ShellCommandPalette.moveSelection(0, -1, 3));
        assertEquals(-1, ShellCommandPalette.moveSelection(0, 1, 0));
    }

    @Test
    public void selectionMovesByAPageAndToTheEnds() {
        assertEquals(8, ShellCommandPalette.moveSelection(0, 8, 20));
        assertEquals(19, ShellCommandPalette.moveSelection(5, Integer.MAX_VALUE, 20));
        assertEquals(0, ShellCommandPalette.moveSelection(5, Integer.MIN_VALUE, 20));
    }

    @Test
    public void disabledCommandsAreClampedAway() {
        assertEquals(-1, ShellCommandPalette.clampSelection(3, 0));
        assertEquals(0, ShellCommandPalette.clampSelection(-2, 3));
        assertEquals(2, ShellCommandPalette.clampSelection(9, 3));
    }

    @Test
    public void selectionStartsAtTheFirstCommandThatCanRun() {
        List<ShellCommand> commands = Arrays.asList(
            new ShellCommand("first", "First", "Terminal", null, false, () -> { }),
            command("second", "Second", null),
            command("third", "Third", null));
        assertEquals(1, ShellCommandPalette.firstEnabledPosition(commands));

        List<ShellCommand> onlyDisabled = Collections.singletonList(
            new ShellCommand("first", "First", "Terminal", null, false, () -> { }));
        assertEquals(0, ShellCommandPalette.firstEnabledPosition(onlyDisabled));
        assertEquals(0, ShellCommandPalette.firstEnabledPosition(Collections.emptyList()));
    }
}
