package com.termux.app.ext.host;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.ext.ForkExtensions;
import com.termux.app.ext.api.Extension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 目的 — 提供本进程内扩展状态与登记表的唯一读取入口。
 *
 * <p>行为 — 持有 {@link ForkExtensions#installed()} 的快照，并用
 * {@link ExtensionGraph} 解析一次规格（{@link ExtensionSpec}）与用户标志的组合后缓存结果，使按键、
 * 触摸、输出与设置页闸门的查询为常数时间。SharedPreferences 中任一扩展开关变化时监听器使缓存失效，
 * 下一次读取重新解析。{@link ExtensionManager} 上报的运行时启动失败（{@link ExtensionState#FORCED_DISABLED}）
 * 同样合并进解析结果，使设置页显示与入口闸门一致。</p>
 *
 * <p>约束 — 只在主线程调用；进程内单例，因为扩展设置页与终端 Activity 是两个实例，必须共享同一份
 * 状态。不得绕过本类直接读取扩展开关来决定功能是否运行。</p>
 */
public final class ExtensionHost {

    @Nullable
    private static volatile ExtensionHost sInstance;

    @NonNull
    private final Context appContext;
    @NonNull
    private final List<Extension> installed;
    @NonNull
    private final SharedPreferences mPreferences;
    @NonNull
    private final SharedPreferences.OnSharedPreferenceChangeListener mPreferenceChangeListener;
    @Nullable
    private volatile ResolvedState mResolved;
    /**
     * Runtime states reported by {@link ExtensionManager}, like {@link ExtensionState#FORCED_DISABLED}
     * after an extension failed to start. They only override an otherwise enabled preference state, so a
     * user who disables a failed extension still sees it as disabled.
     */
    @NonNull
    private final Map<String, ExtensionState> mRuntimeStates = new LinkedHashMap<>();

    private static final class ResolvedState {
        @NonNull final List<ExtensionStatus> statuses;
        @NonNull final Map<String, ExtensionState> states;
        @NonNull final Set<String> disabledIds;

        ResolvedState(@NonNull List<ExtensionStatus> statuses) {
            this.statuses = Collections.unmodifiableList(statuses);
            Map<String, ExtensionState> stateMap = new LinkedHashMap<>();
            Set<String> disabled = new LinkedHashSet<>();
            for (ExtensionStatus status : statuses) {
                stateMap.put(status.id, status.state);
                if (!status.state.isRunning()) disabled.add(status.id);
            }
            this.states = Collections.unmodifiableMap(stateMap);
            this.disabledIds = Collections.unmodifiableSet(disabled);
        }
    }

    private ExtensionHost(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.installed = ForkExtensions.installed();
        this.mPreferences = appContext.getSharedPreferences(ExtensionManager.PREFERENCES_NAME, Context.MODE_PRIVATE);
        // SharedPreferences keeps listeners in a WeakHashMap, so hold the listener here to keep it alive.
        this.mPreferenceChangeListener = (preferences, key) -> mResolved = null;
        this.mPreferences.registerOnSharedPreferenceChangeListener(mPreferenceChangeListener);
    }

    /** @return The process wide host, creating it on first use. */
    @NonNull
    public static ExtensionHost get(@NonNull Context context) {
        ExtensionHost host = sInstance;
        if (host == null) {
            synchronized (ExtensionHost.class) {
                host = sInstance;
                if (host == null) {
                    host = new ExtensionHost(context);
                    sInstance = host;
                }
            }
        }
        return host;
    }

    /** @return The registered extensions of this build, in registration order. */
    @NonNull
    public List<Extension> installed() {
        return installed;
    }

    /** @return The resolved state of every registered extension, dependencies first. */
    @NonNull
    public List<ExtensionStatus> statuses() {
        return resolved().statuses;
    }

    @NonNull
    private ResolvedState resolved() {
        ResolvedState resolved = mResolved;
        if (resolved != null) return resolved;

        synchronized (this) {
            resolved = mResolved;
            if (resolved == null) {
                List<ExtensionStatus> statuses = new ArrayList<>(ExtensionGraph.resolve(
                    ExtensionPreferences.specs(installed),
                    ExtensionPreferences.storedFlags(appContext, installed)));
                for (int i = 0; i < statuses.size(); i++) {
                    ExtensionStatus status = statuses.get(i);
                    ExtensionState runtimeState = mRuntimeStates.get(status.id);
                    if (runtimeState != null && runtimeState != status.state && status.state.isRunning()) {
                        statuses.set(i, new ExtensionStatus(status.id, status.requires,
                            status.userDisableable, runtimeState, status.missingDependency));
                    }
                }
                resolved = new ResolvedState(statuses);
                mResolved = resolved;
            }
            return resolved;
        }
    }

    /**
     * @return The state of {@code id}, or {@code null} if the extension is not installed. A caller that gates
     *         an entry point has to treat {@code null} as disabled.
     */
    @Nullable
    public ExtensionState stateOf(@NonNull String id) {
        return resolved().states.get(id);
    }

    /** @return Whether {@code id} is installed and may run; {@code false} for an unknown id. */
    public boolean isRunning(@NonNull String id) {
        ExtensionState state = stateOf(id);
        return state != null && state.isRunning();
    }

    /**
     * @return The installed extension of the given type, or {@code null} if it is not installed.
     *
     * <p>The host needs the concrete extension to read its configuration or to run one of its actions, and this
     * lookup is the only place that has to know the type. Extensions themselves must never cast a host object,
     * they only receive {@link com.termux.app.ext.api.ExtensionContext}.</p>
     */
    @Nullable
    public <T extends Extension> T find(@NonNull Class<T> type) {
        for (Extension extension : installed) {
            if (type.isInstance(extension)) return type.cast(extension);
        }
        return null;
    }

    /**
     * @return The installed extension of the given type if it may run, or {@code null} if it is disabled.
     *
     * <p>Every host call site has to fail closed when a feature is turned off, so the check and the lookup are
     * offered together to keep a caller from running a disabled feature by forgetting the check.</p>
     */
    @Nullable
    public <T extends Extension> T findRunning(@NonNull Class<T> type) {
        T extension = find(type);
        return extension != null && isRunning(extension.id()) ? extension : null;
    }

    /** @return The extension with {@code id}, or {@code null} if it is not installed. */
    @Nullable
    public Extension extension(@NonNull String id) {
        for (Extension extension : installed) {
            if (extension.id().equals(id)) return extension;
        }
        return null;
    }

    /** @return Whether the user may disable the extension; {@code false} for an unknown id. */
    public boolean isUserDisableable(@NonNull String id) {
        Extension extension = extension(id);
        return extension != null && extension.isUserDisableable();
    }

    /** @return The ids of the extensions that would also stop when {@code id} is disabled. */
    @NonNull
    public List<String> dependentsOf(@NonNull String id) {
        return ExtensionGraph.dependentsOf(ExtensionPreferences.specs(installed), id);
    }

    /** @return The ids of the installed extensions that may not run, for hiding their entries. */
    @NonNull
    public Set<String> disabledIds() {
        return resolved().disabledIds;
    }

    /**
     * Store the user's choice.
     *
     * @return Whether the choice was accepted; an extension that is not user disableable rejects disabling.
     */
    public boolean setEnabled(@NonNull String id, boolean enabled) {
        Extension extension = extension(id);
        if (extension == null) return false;
        boolean accepted = ExtensionPreferences.setEnabled(appContext, id, enabled, extension.isUserDisableable());
        if (accepted) {
            clearRuntimeState(id);
            mResolved = null;
        }
        return accepted;
    }

    /**
     * Report a state that differs from the preference-resolved state, like a start failure recorded by
     * {@link ExtensionManager}. The override is only applied while the preference resolves to
     * {@link ExtensionState#ENABLED}, so disabling the extension still shows it as disabled.
     */
    void setRuntimeState(@NonNull String id, @NonNull ExtensionState state) {
        synchronized (this) {
            mRuntimeStates.put(id, state);
            mResolved = null;
        }
    }

    /** Forget the runtime state of one extension, like after the user changed its enabled flag. */
    void clearRuntimeState(@NonNull String id) {
        synchronized (this) {
            if (mRuntimeStates.remove(id) != null) mResolved = null;
        }
    }

    /** Forget the runtime states of the previous {@link ExtensionManager} application. */
    void clearRuntimeStates() {
        synchronized (this) {
            if (mRuntimeStates.isEmpty()) return;
            mRuntimeStates.clear();
            mResolved = null;
        }
    }
}
