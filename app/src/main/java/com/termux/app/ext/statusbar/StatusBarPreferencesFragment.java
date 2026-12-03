package com.termux.app.ext.statusbar;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.XmlRes;

import com.termux.R;
import com.termux.app.fragments.settings.ExtensionPreferencesFragment;

/**
 * The settings of the status bar, which is shown above or below the terminal and displays
 * information like the time, the battery level, the memory and cpu usage, the network traffic and
 * the ip and proxy of the device.
 *
 * The preferences write the same `status-bar-*` properties to the `termux.properties` file as the
 * user can set in the file itself, so both can be mixed freely. The changes are applied to the
 * running activity when the settings screen is closed.
 *
 * <p>The gate, the property store and the reset listener come from {@link ExtensionPreferencesFragment}.</p>
 */
@Keep
public class StatusBarPreferencesFragment extends ExtensionPreferencesFragment {

    @NonNull
    @Override
    protected String getExtensionId() {
        return StatusBarExtension.ID;
    }

    @XmlRes
    @Override
    protected int getPreferencesRes() {
        return R.xml.termux_status_bar_preferences;
    }
}
