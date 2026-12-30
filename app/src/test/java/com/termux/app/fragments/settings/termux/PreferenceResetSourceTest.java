package com.termux.app.fragments.settings.termux;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.Assert;
import org.junit.Test;

/**
 * Guards that every page of the Termux settings installs the long press listener that resets a setting, since
 * a page that forgets it silently loses the feature and the click cannot be reached from a pure JVM test,
 * which has no android view.
 */
public class PreferenceResetSourceTest {

    /**
     * The pages of the settings of the Termux app, which all edit `termux.properties`.
     *
     * <p>The path is declared per page so that a page can move into an extension package without the guard
     * silently stopping to check it.</p>
     */
    private static final String[][] PAGES = new String[][]{
        {"AppearancePreferencesFragment", "src/main/java/com/termux/app/fragments/settings/termux/AppearancePreferencesFragment.java"},
        {"BackupPreferencesFragment", "src/main/java/com/termux/app/ext/backup/BackupPreferencesFragment.java"},
        {"DebuggingPreferencesFragment", "src/main/java/com/termux/app/fragments/settings/termux/DebuggingPreferencesFragment.java"},
        {"NotificationPreferencesFragment", "src/main/java/com/termux/app/ext/notifications/NotificationPreferencesFragment.java"},
        {"StatusBarPreferencesFragment", "src/main/java/com/termux/app/ext/statusbar/StatusBarPreferencesFragment.java"},
        {"VolumeKeysPreferencesFragment", "src/main/java/com/termux/app/ext/volumekeys/VolumeKeysPreferencesFragment.java"},
        {"BuiltinVtPreferencesFragment", "src/main/java/com/termux/app/ext/builtin/BuiltinVtPreferencesFragment.java"},
        {"TerminalIOPreferencesFragment", "src/main/java/com/termux/app/fragments/settings/termux/TerminalIOPreferencesFragment.java"},
        {"TerminalKeyboardPreferencesFragment", "src/main/java/com/termux/app/fragments/settings/termux/TerminalKeyboardPreferencesFragment.java"},
        {"TerminalMenuPreferencesFragment", "src/main/java/com/termux/app/ext/menu/TerminalMenuPreferencesFragment.java"},
        {"TerminalViewPreferencesFragment", "src/main/java/com/termux/app/fragments/settings/termux/TerminalViewPreferencesFragment.java"},
    };

    private static String readSource(Path path) throws IOException {
        Assert.assertTrue("The source file must be readable for this test, looked in \""
            + path.toAbsolutePath() + "\"", Files.exists(path));
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    @Test
    public void testEverySettingsPageInstallsTheResetListener() throws IOException {
        String base = readSource(Paths.get(
            "src/main/java/com/termux/app/fragments/settings/ExtensionPreferencesFragment.java"));
        Assert.assertTrue("The base of the extension settings pages must install the reset listener",
            base.contains("PreferenceResetUtils.installResetOnLongClick(this);"));

        for (String[] page : PAGES) {
            Path path = Paths.get(page[1]);
            String source = readSource(path);
            // A page either installs the listener itself or inherits the resource loading and the installer
            // from the base, which is checked above.
            boolean inheritsFromBase = source.contains("extends ExtensionPreferencesFragment");
            Assert.assertTrue("The page \"" + page[0] + "\" must install the reset listener",
                inheritsFromBase ||
                    (source.contains("setPreferencesFromResource(") &&
                        source.contains("PreferenceResetUtils.installResetOnLongClick(this);")));
        }
    }

    @Test
    public void testPlainDataStoresImplementReset() throws IOException {
        for (String path : new String[]{
            "src/main/java/com/termux/app/fragments/settings/termux/DebuggingPreferencesFragment.java",
            "src/main/java/com/termux/app/fragments/settings/termux/TerminalIOPreferencesFragment.java",
            "src/main/java/com/termux/app/fragments/settings/termux/TerminalViewPreferencesFragment.java"
        }) {
            String source = readSource(Paths.get(path));
            Assert.assertTrue(path + " must implement ResettablePreferenceDataStore",
                source.contains("implements ResettablePreferenceDataStore") || source.contains("@Override\n    public boolean resetToDefault("));
        }
        String terminalView = readSource(Paths.get(
            "src/main/java/com/termux/app/fragments/settings/termux/TerminalViewPreferencesFragment.java"));
        Assert.assertTrue("The terminal margin preference must reset its shared preference value",
            terminalView.contains("KEY_TERMINAL_MARGIN_ADJUSTMENT.equals(key)"));
    }

    @Test
    public void testThePropertyDataStoreCanResetAProperty() throws IOException {
        String source = readSource(
            Paths.get("src/main/java/com/termux/app/fragments/settings/termux/TermuxPropertyPreferenceDataStore.java"));
        Assert.assertTrue("The data store must be able to reset a property of the file",
            source.contains("public boolean resetToDefault("));
        // A property is reset by commenting it out, which makes the app use the default value again.
        Assert.assertTrue("The reset must write an empty value instead of the previous one",
            source.contains("setTermuxPropertyValue(key, null);"));
    }
}
