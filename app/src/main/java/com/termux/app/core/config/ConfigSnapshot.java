package com.termux.app.core.config;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.data.DataUtils;
import com.termux.shared.logger.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * 目的 — 保存一次 `termux.properties` 读取结果的不可变快照，使配置读取不再随访问次数反复读盘。
 *
 * <p>行为 — 创建时复制全部字符串属性，之后的读取只访问内存；提供与属性文件相同语义的字符串、布尔、整数、
 * 浮点与逗号分隔列表读取方法。未设置或空字符串的键返回调用方给出的默认值。</p>
 *
 * <p>约束 — 只能在构造后读取，不得修改；配置变化由 {@link ConfigRepository#reload()} 生成新快照。配置解析器
 * 直接接收快照，{@code toProperties()} 仅用于仍需 {@link Properties} 的旧接口，调用方不得修改返回的副本。</p>
 */
public final class ConfigSnapshot {

    @NonNull
    private final Map<String, String> mValues;

    private ConfigSnapshot(@NonNull Map<String, String> values) {
        mValues = Collections.unmodifiableMap(values);
    }

    /** @return An empty snapshot, used before the properties file was read or while it is unavailable. */
    @NonNull
    public static ConfigSnapshot empty() {
        return new ConfigSnapshot(Collections.emptyMap());
    }

    /** @return An immutable snapshot of the string properties of {@code properties}. */
    @NonNull
    public static ConfigSnapshot from(@Nullable Properties properties) {
        if (properties == null || properties.isEmpty()) return empty();

        Map<String, String> values = new HashMap<>();
        for (String name : properties.stringPropertyNames()) {
            String value = properties.getProperty(name);
            if (value != null) values.put(name, value);
        }
        return new ConfigSnapshot(values);
    }

    /** @return Whether {@code key} is defined in the snapshot, even when its value is empty. */
    public boolean contains(@NonNull String key) {
        return mValues.containsKey(key);
    }

    /** @return The value of {@code key}, or {@code defaultValue} when the key is not set. */
    @Nullable
    public String getString(@NonNull String key, @Nullable String defaultValue) {
        String value = mValues.get(key);
        return value == null ? defaultValue : value;
    }

    /** @return The value of {@code key} as a boolean, or {@code defaultValue} when empty or unset. */
    public boolean getBoolean(@NonNull String key, boolean defaultValue) {
        String value = mValues.get(key);
        if (DataUtils.isNullOrEmpty(value)) return defaultValue;
        return Boolean.parseBoolean(value.trim());
    }

    /**
     * @return The value of {@code key} as an integer, or {@code defaultValue} when it is empty, invalid or
     *         outside the range [{@code min}, {@code max}].
     */
    public int getInt(@NonNull String logTag, @NonNull String key, int defaultValue, int min, int max) {
        String value = mValues.get(key);
        if (DataUtils.isNullOrEmpty(value)) return defaultValue;

        int intValue = DataUtils.getIntFromString(value, defaultValue);
        if (intValue < min || intValue > max) {
            Logger.logWarn(logTag, "The value \"" + value + "\" for the \"" + key + "\" property is out of range ["
                + min + ", " + max + "], using default value \"" + defaultValue + "\"");
            return defaultValue;
        }

        return intValue;
    }

    /** @return The value of {@code key} as a double, or {@code null} when it is empty or not a number. */
    @Nullable
    public Double getDouble(@NonNull String key) {
        String value = mValues.get(key);
        if (DataUtils.isNullOrEmpty(value)) return null;

        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * @return The comma separated values of {@code key}, in lower case and without duplicates, or the
     *         values of {@code defaultValue} when the key is not set.
     */
    @NonNull
    public List<String> getList(@NonNull String key, @Nullable String defaultValue) {
        String value = mValues.get(key);
        return parseList(value == null ? defaultValue : value);
    }

    /**
     * @return The comma separated {@code value} as a list, in lower case, without duplicates and without
     *         empty values.
     */
    @NonNull
    public static List<String> parseList(@Nullable String value) {
        List<String> list = new ArrayList<>();
        if (DataUtils.isNullOrEmpty(value)) return list;

        for (String item : value.split(",")) {
            item = item.trim().toLowerCase(Locale.ROOT);
            if (item.isEmpty() || list.contains(item)) continue;
            list.add(item);
        }

        return list;
    }

    /**
     * @return A mutable copy with the string properties of the snapshot, for legacy interfaces that still
     *         accept a {@link Properties} object (like {@code ExtensionContext.properties()}). The caller must
     *         not expect changes to it to affect this snapshot.
     */
    @NonNull
    public Properties toProperties() {
        Properties properties = new Properties();
        for (Map.Entry<String, String> entry : mValues.entrySet()) {
            properties.setProperty(entry.getKey(), entry.getValue());
        }
        return properties;
    }
}
