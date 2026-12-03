package com.termux.app.ext.menu;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.XmlRes;

import com.termux.R;
import com.termux.app.fragments.settings.ExtensionPreferencesFragment;

/**
 * The settings of the terminal actions of the command palette and of the floating text selection toolbar,
 * which decide which actions are shown and in which order.
 *
 * <p>The preferences write the same `terminal-menu-items`, `selection-toolbar-items` and
 * `mouse-right-click` properties to the `termux.properties` file as the user can set in the file itself, so
 * both can be mixed freely. The changes are applied to the running activity when the settings screen is
 * closed, since the configuration is reloaded by the activity.</p>
 *
 * <p>The gate, the property store and the reset listener come from {@link ExtensionPreferencesFragment}.</p>
 */
@Keep
public class TerminalMenuPreferencesFragment extends ExtensionPreferencesFragment {

    @NonNull
    @Override
    protected String getExtensionId() {
        return TerminalMenuExtension.ID;
    }

    @XmlRes
    @Override
    protected int getPreferencesRes() {
        return R.xml.termux_terminal_menu_preferences;
    }
}
