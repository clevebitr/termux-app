package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;

import com.termux.R;
import com.termux.app.core.config.PropertyKeys;
import com.termux.app.fragments.settings.PreferenceAccentUtils;
import com.termux.app.fragments.settings.SettingsSearchNavigation;
import com.termux.app.terminal.SessionSwitchAnimator;
import com.termux.app.terminal.TermuxShellIntegration;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

@Keep
public class TerminalViewPreferencesFragment extends PreferenceFragmentCompat {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;

        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setPreferenceDataStore(TerminalViewPreferencesDataStore.getInstance(context));

        setPreferencesFromResource(R.xml.termux_terminal_view_preferences, rootKey);

        PreferenceResetUtils.installResetOnLongClick(this);

        SettingsSearchNavigation.applyPendingHighlight(this);

        PreferenceAccentUtils.applyAccent(this);

        Preference installPreference = findPreference("shell_integration_install");
        if (installPreference != null) {
            // The installed scripts of an older app version do not report the command line of a
            // command, so the user is told to install them again to get it in the notification cards.
            if (TermuxShellIntegration.isInstalledVersionOutdated())
                installPreference.setSummary(R.string.termux_terminal_view_shell_integration_install_outdated_summary);

            installPreference.setOnPreferenceClickListener(preference -> {
                boolean success = TermuxShellIntegration.install(context);
                Logger.showToast(context, context.getString(success
                    ? R.string.msg_shell_integration_installed
                    : R.string.msg_shell_integration_install_failed), true);
                return true;
            });
        }

        Preference uninstallPreference = findPreference("shell_integration_uninstall");
        if (uninstallPreference != null) {
            uninstallPreference.setOnPreferenceClickListener(preference -> {
                boolean success = TermuxShellIntegration.uninstall(context);
                Logger.showToast(context, context.getString(success
                    ? R.string.msg_shell_integration_uninstalled
                    : R.string.msg_shell_integration_uninstall_failed), true);
                return true;
            });
        }
    }

}

/**
 * A {@link TermuxPropertyPreferenceDataStore} for the `termux.properties` file entries shown in
 * {@link TerminalViewPreferencesFragment}.
 *
 * The terminal margin adjustment preference is stored in shared preferences instead of the properties
 * file, since it is specific to the app and not applicable to terminal programs.
 */
class TerminalViewPreferencesDataStore extends TermuxPropertyPreferenceDataStore {

    /** The key of the preference that is stored in shared preferences instead of the properties file. */
    private static final String KEY_TERMINAL_MARGIN_ADJUSTMENT = "terminal_margin_adjustment";

    /**
     * The key of the preference whose property holds one of two names instead of a boolean, so that the property
     * file can describe the animation rather than only whether it is on.
     */
    private static final String KEY_SESSION_SWITCH_ANIMATION = PropertyKeys.SESSION_SWITCH_ANIMATION;

    private final TermuxAppSharedPreferences mPreferences;

    private static TerminalViewPreferencesDataStore mInstance;

    private TerminalViewPreferencesDataStore(Context context) {
        // The properties shown in this screen are read whenever they are needed, so the activity does
        // not have to be recreated for the changes to take effect.
        super(context, false);
        mPreferences = TermuxAppSharedPreferences.build(context, true);
    }

    public static synchronized TerminalViewPreferencesDataStore getInstance(Context context) {
        if (mInstance == null) {
            mInstance = new TerminalViewPreferencesDataStore(context);
        }
        return mInstance;
    }

    @Override
    public void putBoolean(String key, boolean value) {
        if (KEY_TERMINAL_MARGIN_ADJUSTMENT.equals(key)) {
            if (mPreferences == null) return;
            mPreferences.setTerminalMarginAdjustment(value);

            // The margin adjustment is applied when the activity is started, so the activity does not
            // have to be recreated or the styling reloaded for the change to take effect.
            return;
        }

        if (KEY_SESSION_SWITCH_ANIMATION.equals(key)) {
            String propertyValue = modeValue(value);
            if (isLastReadValue(key, propertyValue)) return;
            setTermuxPropertyValue(key, propertyValue);
            return;
        }

        super.putBoolean(key, value);
    }

    @Override
    public boolean getBoolean(String key, boolean defValue) {
        if (KEY_TERMINAL_MARGIN_ADJUSTMENT.equals(key)) {
            if (mPreferences == null) return defValue;
            return mPreferences.isTerminalMarginAdjustmentEnabled();
        }

        if (KEY_SESSION_SWITCH_ANIMATION.equals(key)) {
            String value = readProperty(key);
            boolean enabled = SessionSwitchAnimator.Mode.parse(value) != SessionSwitchAnimator.Mode.NONE;
            // The value that was read is remembered as the property value rather than the boolean, since the
            // switch persists the property value again right after it is initialized from this getter.
            setLastReadValue(key, modeValue(enabled));
            return enabled;
        }

        return super.getBoolean(key, defValue);
    }

    @Override
    public boolean resetToDefault(@Nullable String key) {
        if (key == null) return false;
        if (KEY_TERMINAL_MARGIN_ADJUSTMENT.equals(key)) {
            if (mPreferences == null) return false;
            mPreferences.setTerminalMarginAdjustment(
                TermuxPreferenceConstants.TERMUX_APP.DEFAULT_TERMINAL_MARGIN_ADJUSTMENT);
            return true;
        }
        return super.resetToDefault(key);
    }

    /** @return The `session-switch-animation` property value that shows or hides the animation. */
    @NonNull
    private static String modeValue(boolean enabled) {
        return (enabled ? SessionSwitchAnimator.Mode.SLIDE : SessionSwitchAnimator.Mode.NONE).value();
    }

}
