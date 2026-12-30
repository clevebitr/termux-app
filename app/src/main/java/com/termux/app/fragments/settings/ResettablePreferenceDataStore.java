package com.termux.app.fragments.settings;

import androidx.annotation.Nullable;

/**
 * 目的 — 让设置页的长按复位不依赖具体的偏好存储类型，避免对普通 {@code PreferenceDataStore} 静默失效。
 *
 * <p>行为 — 实现方把 {@code key} 对应的值恢复为默认值，并在支持该键时返回 {@code true}；未知键返回
 * {@code false}，由调用方保持原值并跳过界面重建。</p>
 *
 * <p>约束 — 只处理自己持久化的键；实现不得在读取或复位时访问网络或抛出异常。</p>
 */
public interface ResettablePreferenceDataStore {

    /**
     * Reset the value of {@code key} to its default.
     *
     * @return Whether {@code key} is owned by this store and was reset.
     */
    boolean resetToDefault(@Nullable String key);
}
