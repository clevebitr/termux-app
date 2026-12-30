package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceDataStore;

import com.termux.app.TermuxActivity;
import com.termux.app.core.config.ConfigRepository;
import com.termux.app.fragments.settings.ResettablePreferenceDataStore;
import com.termux.shared.data.DataUtils;
import com.termux.shared.termux.settings.properties.TermuxSharedProperties;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A {@link PreferenceDataStore} that persists the preference values in the `termux.properties` file
 * instead of shared preferences, since the preferences using it are termux properties that can also
 * be set by the user in the file itself, by Termux:Styling or by scripts.
 *
 * A change made by the user is applied to the running termux app immediately, without having to
 * restart the app. The preference key must be equal to the property key.
 */
public class TermuxPropertyPreferenceDataStore extends PreferenceDataStore implements ResettablePreferenceDataStore {

    private static TermuxPropertyPreferenceDataStore sSharedInstance;
    private static TermuxPropertyPreferenceDataStore sSharedRecreateActivityInstance;

    private final Context mContext;

    /**
     * Whether the {@link TermuxActivity} must be recreated for the changes to take effect, like for
     * properties that are only read when the activity is created, for example the `night-mode` and
     * `fullscreen` properties.
     */
    private final boolean mRecreateActivity;

    /**
     * The values last returned by the getters for each key. {@link androidx.preference.ListPreference},
     * {@link androidx.preference.SwitchPreferenceCompat} and {@link androidx.preference.SeekBarPreference}
     * persist their value again when they are initialized with the value they just read, which must
     * not be treated as a change made by the user, otherwise the properties file would be rewritten
     * and the {@link TermuxActivity} recreated every time the settings screen is opened.
     *
     * The comparison is made against the value read from the snapshot instead of the value being put,
     * since preferences fall back to their default value if the property is not defined in the file.
     */
    private final Map<String, String> mLastReadValues = new HashMap<>();

    protected TermuxPropertyPreferenceDataStore(Context context, boolean recreateActivity) {
        mContext = context.getApplicationContext();
        mRecreateActivity = recreateActivity;
    }

    /**
     * @return The data store shared by the settings pages whose properties are read when they are needed, or the
     *         one shared by the pages whose properties are only read when the activity is created.
     *
     * <p>The instance is shared instead of one being created per page, since the store keeps no state except the
     * value that was last read per key. A page that needs a different behaviour overrides the getters and puts of
     * the store, like {@code AppearancePreferencesDataStore}, and keeps its own instance.</p>
     */
    @NonNull
    public static synchronized TermuxPropertyPreferenceDataStore getInstance(@NonNull Context context,
                                                                             boolean recreateActivity) {
        if (recreateActivity) {
            if (sSharedRecreateActivityInstance == null)
                sSharedRecreateActivityInstance = new TermuxPropertyPreferenceDataStore(context, true);
            return sSharedRecreateActivityInstance;
        }

        if (sSharedInstance == null) sSharedInstance = new TermuxPropertyPreferenceDataStore(context, false);
        return sSharedInstance;
    }

    protected Context getContext() {
        return mContext;
    }

    @Override
    public void putBoolean(String key, boolean value) {
        if (isLastReadValue(key, String.valueOf(value))) return;

        setTermuxPropertyValue(key, String.valueOf(value));
    }

    @Override
    public boolean getBoolean(String key, boolean defValue) {
        String value = readProperty(key);
        boolean booleanValue = DataUtils.isNullOrEmpty(value) ? defValue : Boolean.parseBoolean(value.trim());

        setLastReadValue(key, String.valueOf(booleanValue));
        return booleanValue;
    }

    @Override
    public void putString(String key, @Nullable String value) {
        if (isLastReadValue(key, value)) return;

        setTermuxPropertyValue(key, DataUtils.isNullOrEmpty(value) ? null : value);
    }

    @Nullable
    @Override
    public String getString(String key, @Nullable String defValue) {
        String value = readProperty(key);
        String stringValue = !DataUtils.isNullOrEmpty(value) ? value : defValue;

        setLastReadValue(key, stringValue);
        return stringValue;
    }

    @Override
    public void putStringSet(String key, @Nullable Set<String> values) {
        // An empty set is written as an empty value instead of commenting the property out, since a
        // commented out property would make the configuration use its default value again, which may
        // select some items, like all of the notification events.
        String value = joinStringSet(values);
        if (isLastReadValue(key, value)) return;

        setTermuxPropertyValue(key, value);
    }

    @NonNull
    @Override
    public Set<String> getStringSet(String key, @Nullable Set<String> defValues) {
        // A property that exists but is empty means that the user selected nothing, while a property that
        // does not exist at all means that the default value of the preference is used.
        String value = readProperty(key);

        Set<String> values;
        if (value != null)
            values = splitStringSet(value);
        else if (defValues != null)
            values = defValues;
        else
            // Never return null, since MultiSelectListPreference.setValues() passes the value to
            // Set.addAll(), which crashes with a NullPointerException instead of treating it as empty.
            values = new LinkedHashSet<>();

        setLastReadValue(key, joinStringSet(values));
        return values;
    }

    @Override
    public void putInt(String key, int value) {
        if (isLastReadValue(key, String.valueOf(value))) return;

        setTermuxPropertyValue(key, String.valueOf(value));
    }

    @Override
    public int getInt(String key, int defValue) {
        String value = readProperty(key);
        int intValue = DataUtils.isNullOrEmpty(value) ? defValue : DataUtils.getIntFromString(value, defValue);

        setLastReadValue(key, String.valueOf(intValue));
        return intValue;
    }

    /**
     * @return The comma separated {@code values}, sorted so that the comparison with the value that was
     *         read is stable no matter the iteration order of the set, an empty string if the set is
     *         empty, or {@code null} if there is no set at all, which comments the property out.
     */
    @Nullable
    static String joinStringSet(@Nullable Set<String> values) {
        if (values == null) return null;
        if (values.isEmpty()) return "";

        List<String> sortedValues = new ArrayList<>(values);
        Collections.sort(sortedValues);

        StringBuilder joined = new StringBuilder();
        for (String value : sortedValues) {
            if (DataUtils.isNullOrEmpty(value)) continue;
            if (joined.length() > 0) joined.append(',');
            joined.append(value);
        }

        return joined.toString();
    }

    /** @return The values of the comma separated {@code value}. */
    @NonNull
    static Set<String> splitStringSet(@NonNull String value) {
        Set<String> values = new LinkedHashSet<>();
        for (String item : value.split(",")) {
            item = item.trim();
            if (!item.isEmpty()) values.add(item);
        }
        return values;
    }

    /** Remember the value read for the {@code key}, so that a preference persisting it again can be
     * recognized as a no-op. */
    protected void setLastReadValue(String key, @Nullable String value) {
        if (key == null) return;

        mLastReadValues.put(key, value);
    }

    /** Returns whether the {@code value} is the same as the value last read for the {@code key}. */
    protected boolean isLastReadValue(String key, @Nullable String value) {
        if (key == null) return false;

        String lastReadValue = mLastReadValues.remove(key);
        if (lastReadValue == null) return value == null;

        return lastReadValue.equals(value);
    }

    /**
     * @return The raw property value of {@code key} from the configuration snapshot, or {@code null} when the
     *         property is not defined or commented out.
     */
    @Nullable
    protected String readProperty(@Nullable String key) {
        if (key == null) return null;
        return ConfigRepository.get().current().getString(key, null);
    }

    /**
     * Reset the {@code key} property to its default value by commenting it out in the `termux.properties`
     * file, since a property that is not set makes the app use its default value.
     */
    @Override
    public boolean resetToDefault(@Nullable String key) {
        if (key == null) return false;
        return setTermuxPropertyValue(key, null);
    }

    /**
     * Set the value of the property in the properties file and apply the changes to the running termux app,
     * so that they take effect immediately, without having to restart the app.
     */
    protected boolean setTermuxPropertyValue(String key, @Nullable String value) {
        if (key == null) return false;
        if (!TermuxSharedProperties.setTermuxPropertyValue(mContext, key, value)) return false;

        // ConfigRepository reloads the shared properties too, before building the new snapshot.
        ConfigRepository.get().reload();
        TermuxActivity.updateTermuxActivityStyling(mContext, mRecreateActivity);
        return true;
    }

}
