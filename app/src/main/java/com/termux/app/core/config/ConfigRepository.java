package com.termux.app.core.config;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;

/**
 * 目的 — 作为 `termux.properties` 原始 fork 配置的进程内唯一缓存入口，避免界面、设置页与热路径反复读盘。
 *
 * <p>行为 — {@link #current()} 返回当前不可变快照，首次访问时自动从磁盘读取一次；{@link #reload()} 在
 * 应用启动、属性重载或设置写入后重新读取磁盘并替换快照。读取必须使用
 * {@code TermuxAppSharedProperties.getProperties(false)}，因为共享库的缓存会过滤掉非共享库键。</p>
 *
 * <p>约束 — 只在主线程调用；属性文件被外部进程修改时调用方必须先显式 {@link #reload()}，否则读取到的是
 * 最近一次快照。不要把快照交给会被长期持有并修改的地方。</p>
 */
public final class ConfigRepository {

    private static volatile ConfigRepository sInstance;

    @Nullable
    private volatile ConfigSnapshot mSnapshot;

    private ConfigRepository() {
    }

    /** @return The process wide repository. */
    @NonNull
    public static ConfigRepository get() {
        ConfigRepository repository = sInstance;
        if (repository == null) {
            synchronized (ConfigRepository.class) {
                repository = sInstance;
                if (repository == null) {
                    repository = new ConfigRepository();
                    sInstance = repository;
                }
            }
        }
        return repository;
    }

    /**
     * @return The current snapshot, loading the file on the first access. Before
     *         {@code TermuxAppSharedProperties.init()} has run an empty snapshot is returned without caching it,
     *         so the first access after initialization still loads the file.
     */
    @NonNull
    public ConfigSnapshot current() {
        ConfigSnapshot snapshot = mSnapshot;
        if (snapshot == null) {
            synchronized (this) {
                snapshot = mSnapshot;
                if (snapshot == null) snapshot = reloadLocked();
            }
        }
        return snapshot;
    }

    /**
     * Reload the raw properties from disk and replace the current snapshot.
     *
     * @return The new snapshot.
     */
    @NonNull
    public synchronized ConfigSnapshot reload() {
        return reloadLocked();
    }

    @NonNull
    private ConfigSnapshot reloadLocked() {
        TermuxAppSharedProperties properties = TermuxAppSharedProperties.getProperties();
        if (properties == null) {
            // Do not cache an empty snapshot, so a call before TermuxApplication initialization is retried.
            return ConfigSnapshot.empty();
        }

        // SharedProperties uses the file resolved by loadTermuxPropertiesFromDisk(), which can change when the
        // properties file is created or moved after the app started (for example after first install).
        properties.loadTermuxPropertiesFromDisk();
        ConfigSnapshot snapshot = ConfigSnapshot.from(properties.getProperties(false));
        mSnapshot = snapshot;
        return snapshot;
    }
}
