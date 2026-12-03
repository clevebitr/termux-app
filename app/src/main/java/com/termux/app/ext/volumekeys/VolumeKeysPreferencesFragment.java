package com.termux.app.ext.volumekeys;

import android.content.Context;
import android.widget.Toast;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.XmlRes;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.termux.R;
import com.termux.app.fragments.settings.ExtensionPreferencesFragment;
import com.termux.app.fragments.settings.termux.TermuxPropertyPreferenceDataStore;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;

/**
 * 目的 — 配置音量键行为：是否把音量键当作虚拟键，以及单按与长按分别执行什么动作。
 *
 * <p>行为 — 偏好项写入 `volume-*` 属性，与用户手改 `termux.properties` 等价；`volume-*-send-keys` 只在对应动作
 * 为「发送按键序列」时显示，避免大多数用户看到两个无效条目；复位入口把六个属性注释掉，回到默认值。</p>
 *
 * <p>约束 — 闸门、属性读写与复位监听由 {@link ExtensionPreferencesFragment} 安装，本页只追加动作联动与复位逻辑，
 * 不得另写一套属性读写。</p>
 */
@Keep
public class VolumeKeysPreferencesFragment extends ExtensionPreferencesFragment {

    /** The root key the preferences were created with, required to recreate them after a reset. */
    private String mRootKey;

    @NonNull
    @Override
    protected String getExtensionId() {
        return VolumeKeysExtension.ID;
    }

    @XmlRes
    @Override
    protected int getPreferencesRes() {
        return R.xml.termux_volume_keys_preferences;
    }

    @Override
    protected void onPreferencesCreated(@Nullable String rootKey) {
        mRootKey = rootKey;
        setupActionPreferences();
    }

    private void setupActionPreferences() {
        setupActionPreferences("volume-up-action", "volume-up-long-action", "volume-up-send-keys");
        setupActionPreferences("volume-down-action", "volume-down-long-action", "volume-down-send-keys");

        Preference resetPreference = findPreference("reset-volume-key-actions");
        if (resetPreference != null) {
            resetPreference.setOnPreferenceClickListener(preference -> {
                resetActions();
                return true;
            });
        }
    }

    /**
     * The key sequence of a volume key is only sent if the action of its single press or long press is
     * {@link TermuxPropertyConstants#IVALUE_VOLUME_KEY_ACTION_SEND_KEYS}, so its preference is only shown if that
     * is the case, otherwise the page would offer two entries that do nothing for most users.
     */
    private void setupActionPreferences(String actionKey, String longActionKey, String sendKeysKey) {
        ListPreference actionPreference = findPreference(actionKey);
        ListPreference longActionPreference = findPreference(longActionKey);
        EditTextPreference sendKeysPreference = findPreference(sendKeysKey);
        if (actionPreference == null || longActionPreference == null || sendKeysPreference == null) return;

        // The listener is called before the new value is persisted, so the value of the other preference is
        // still the current one.
        Preference.OnPreferenceChangeListener listener = (preference, newValue) -> {
            boolean isActionChanged = actionPreference.getKey().equals(preference.getKey());
            String actionValue = isActionChanged ? (String) newValue : actionPreference.getValue();
            String longActionValue = isActionChanged ? longActionPreference.getValue() : (String) newValue;

            sendKeysPreference.setVisible(isSendKeysAction(actionValue) || isSendKeysAction(longActionValue));
            return true;
        };

        actionPreference.setOnPreferenceChangeListener(listener);
        longActionPreference.setOnPreferenceChangeListener(listener);

        sendKeysPreference.setVisible(isSendKeysAction(actionPreference.getValue())
            || isSendKeysAction(longActionPreference.getValue()));
    }

    private static boolean isSendKeysAction(String action) {
        return TermuxPropertyConstants.IVALUE_VOLUME_KEY_ACTION_SEND_KEYS.equals(action);
    }

    /** Comment out the volume key action properties, so that their default values are used again. */
    private void resetActions() {
        Context context = getContext();
        if (context == null) return;

        TermuxPropertyPreferenceDataStore dataStore =
            TermuxPropertyPreferenceDataStore.getInstance(context, false);
        for (String key : VolumeKeysExtension.ownedProperties()) dataStore.resetToDefault(key);

        Toast.makeText(context, R.string.termux_volume_key_actions_reset_done, Toast.LENGTH_SHORT).show();

        // Recreate the preferences, so that the restored default values are shown.
        setPreferencesFromResource(R.xml.termux_volume_keys_preferences, mRootKey);
        setupActionPreferences();
    }
}
