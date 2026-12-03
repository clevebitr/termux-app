package com.termux.app.ext.notifications;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.XmlRes;

import com.termux.R;
import com.termux.app.fragments.settings.ExtensionPreferencesFragment;

/**
 * The settings of the notification cards, which are shown in a corner of the terminal when a command
 * exits with a non-zero exit code, like the notifications of the tui notification plugins.
 *
 * The preferences write the same `notification-*` properties to the `termux.properties` file as the user
 * can set in the file itself, so both can be mixed freely. The changes are applied to the running
 * activity when the settings screen is closed.
 *
 * <p>The gate, the property store and the reset listener come from {@link ExtensionPreferencesFragment}.</p>
 */
@Keep
public class NotificationPreferencesFragment extends ExtensionPreferencesFragment {

    @NonNull
    @Override
    protected String getExtensionId() {
        return NotificationsExtension.ID;
    }

    @XmlRes
    @Override
    protected int getPreferencesRes() {
        return R.xml.termux_notification_preferences;
    }
}
