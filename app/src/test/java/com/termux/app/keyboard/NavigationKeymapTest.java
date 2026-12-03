package com.termux.app.keyboard;

import com.termux.app.testing.LoggingTestBase;

import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Tests the parsing of the `keyboard-navigation-keys` property and the matching of the list sequences, since a
 * wrong binding silently gives a key to the wrong action and the hint overlay would document a key that does not
 * work.
 */
public class NavigationKeymapTest extends LoggingTestBase {

    @Test
    public void testDefaultsBindTheDocumentedKeys() {
        NavigationKeymap keymap = NavigationKeymap.defaults();

        Assert.assertEquals(Arrays.asList("p"), keymap.sequenceFor(NavigationKeymap.ID_COMMAND_PALETTE));
        Assert.assertEquals(Arrays.asList("g", "t"), keymap.sequenceFor(NavigationKeymap.ID_NEW_SESSION));
        Assert.assertEquals(Arrays.asList("g", "["), keymap.sequenceFor(NavigationKeymap.ID_PREVIOUS_SESSION));
        Assert.assertEquals(Arrays.asList("g", "]"), keymap.sequenceFor(NavigationKeymap.ID_NEXT_SESSION));
        Assert.assertEquals(Arrays.asList("w", "h"), keymap.sequenceFor(NavigationKeymap.ID_PANE_LEFT));
        Assert.assertEquals(Arrays.asList("g", "g"), keymap.sequenceFor(NavigationKeymap.ID_LIST_TOP));
        Assert.assertEquals(Arrays.asList("G"), keymap.sequenceFor(NavigationKeymap.ID_LIST_BOTTOM));
    }

    @Test
    public void testAnEntryOverridesOnlyItsAction() {
        NavigationKeymap keymap = NavigationKeymap.parseValue("command-palette=x,new-session=z");

        Assert.assertEquals(Arrays.asList("x"), keymap.sequenceFor(NavigationKeymap.ID_COMMAND_PALETTE));
        Assert.assertEquals(Arrays.asList("z"), keymap.sequenceFor(NavigationKeymap.ID_NEW_SESSION));
        // The other defaults are kept, so a configuration only lists what it changes.
        Assert.assertEquals(Arrays.asList("w", "h"), keymap.sequenceFor(NavigationKeymap.ID_PANE_LEFT));
    }

    @Test
    public void testAnEmptySequenceRemovesTheBinding() {
        NavigationKeymap keymap = NavigationKeymap.parseValue("search=,list-bottom=");

        Assert.assertNull(keymap.sequenceFor(NavigationKeymap.ID_SEARCH));
        Assert.assertNull(keymap.sequenceFor(NavigationKeymap.ID_LIST_BOTTOM));
    }

    @Test
    public void testInvalidEntriesAreIgnored() {
        NavigationKeymap keymap = NavigationKeymap.parseValue(
            "unknown-action=x,new-session=g g g g g,list-down=badkey,list-up=k");

        Assert.assertNull(keymap.sequenceFor("unknown-action"));
        Assert.assertEquals(Arrays.asList("g", "t"), keymap.sequenceFor(NavigationKeymap.ID_NEW_SESSION));
        Assert.assertEquals(Arrays.asList("j"), keymap.sequenceFor(NavigationKeymap.ID_LIST_DOWN));
        Assert.assertEquals(Arrays.asList("k"), keymap.sequenceFor(NavigationKeymap.ID_LIST_UP));
    }

    @Test
    public void testDuplicateSequencesAreRejected() {
        // The default `list-up` already uses `k`; a second action must not take the same key.
        NavigationKeymap keymap = NavigationKeymap.parseValue("list-down=k");

        Assert.assertEquals(Arrays.asList("j"), keymap.sequenceFor(NavigationKeymap.ID_LIST_DOWN));
        Assert.assertEquals(Arrays.asList("k"), keymap.sequenceFor(NavigationKeymap.ID_LIST_UP));
    }

    @Test
    public void testMatcherWaitsForTheSecondKey() {
        NavigationKeymap.Matcher matcher = new NavigationKeymap.Matcher(NavigationKeymap.defaults(),
            NavigationKeymap.listIds());

        Assert.assertNull(matcher.onToken("g"));
        Assert.assertEquals(NavigationKeymap.ID_LIST_TOP, matcher.onToken("g"));
    }

    @Test
    public void testMatcherResetsAfterAnUnknownKey() {
        NavigationKeymap.Matcher matcher = new NavigationKeymap.Matcher(NavigationKeymap.defaults(),
            NavigationKeymap.listIds());

        Assert.assertNull(matcher.onToken("g"));
        Assert.assertNull(matcher.onToken("j"));
        // The `g g` sequence was abandoned, so a single `g` must not complete it.
        Assert.assertNull(matcher.onToken("g"));
        Assert.assertEquals(NavigationKeymap.ID_LIST_TOP, matcher.onToken("g"));
    }

    @Test
    public void testMatcherMatchesASingleKey() {
        NavigationKeymap.Matcher matcher = new NavigationKeymap.Matcher(NavigationKeymap.defaults(),
            NavigationKeymap.listIds());

        Assert.assertEquals(NavigationKeymap.ID_LIST_DOWN, matcher.onToken("j"));
        Assert.assertEquals(NavigationKeymap.ID_LIST_BACK, matcher.onToken("esc"));
        Assert.assertEquals(NavigationKeymap.ID_LIST_PAGE_DOWN, matcher.onToken("ctrl+d"));
    }

    @Test
    public void testMatcherDoesNotTakeKeysOfOtherSurfaces() {
        List<String> onlyOpen = Arrays.asList(NavigationKeymap.ID_LIST_OPEN);
        NavigationKeymap.Matcher matcher = new NavigationKeymap.Matcher(NavigationKeymap.defaults(), onlyOpen);

        Assert.assertNull(matcher.onToken("j"));
        Assert.assertEquals(NavigationKeymap.ID_LIST_OPEN, matcher.onToken("enter"));
    }

    @Test
    public void testMatcherIgnoresADisabledSequence() {
        NavigationKeymap keymap = NavigationKeymap.parseValue("list-top=,list-bottom=");
        NavigationKeymap.Matcher matcher = new NavigationKeymap.Matcher(keymap, NavigationKeymap.listIds());

        Assert.assertNull(matcher.onToken("g"));
        Assert.assertNull(matcher.onToken("g"));
        Assert.assertNull(matcher.onToken("G"));
    }

    @Test
    public void testIdsWithPrefix() {
        NavigationKeymap keymap = NavigationKeymap.defaults();

        List<String> sessions = keymap.idsWithPrefix(Arrays.asList("g"));
        Assert.assertTrue(sessions.contains(NavigationKeymap.ID_NEW_SESSION));
        Assert.assertTrue(sessions.contains(NavigationKeymap.ID_LIST_TOP));
        Assert.assertFalse(sessions.contains(NavigationKeymap.ID_PANE_LEFT));

        Assert.assertEquals(Arrays.asList(NavigationKeymap.ID_COMMAND_PALETTE),
            keymap.idsWithPrefix(Arrays.asList("p")));
    }
}
