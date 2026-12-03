package com.termux.app.keyboard;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.List;

/**
 * 目的 — 描述一个前导键动作：标识、在提示浮层中显示的名称、当前是否可用，以及真正执行的闭包。
 *
 * <p>行为 — 可用性在构建时按当前界面状态计算一次，因此浮层里显示的条目都能真正执行；执行由 {@link #run()}
 * 触发，调用方负责在此之前关闭浮层。</p>
 *
 * <p>约束 — 只由 {@link NavigationCommandCatalog} 构建；不要在浮层里判断动作是否可用，也不要在这里保存界面
 * 状态。</p>
 */
public final class NavigationCommand {

    @NonNull
    private final String mId;
    @StringRes
    private final int mLabelRes;
    private final boolean mEnabled;
    @NonNull
    private final Runnable mAction;

    NavigationCommand(@NonNull String id, @StringRes int labelRes, boolean enabled, @NonNull Runnable action) {
        mId = id;
        mLabelRes = labelRes;
        mEnabled = enabled;
        mAction = action;
    }

    /** @return The id of the action, which is the key of the `keyboard-navigation-keys` property. */
    @NonNull
    public String getId() {
        return mId;
    }

    /** @return The resource of the label that the hint overlay shows. */
    @StringRes
    public int getLabelRes() {
        return mLabelRes;
    }

    /** @return Whether the action can run in the state it was built for. */
    public boolean isEnabled() {
        return mEnabled;
    }

    /** Run the action, which must only be called while {@link #isEnabled()} is true. */
    public void run() {
        mAction.run();
    }

    /** @return The command of {@code id} in {@code commands}, or {@code null} if it is not available. */
    @Nullable
    public static NavigationCommand find(@NonNull List<NavigationCommand> commands,
                                         @Nullable String id) {
        if (id == null) return null;
        for (NavigationCommand command : commands) {
            if (command.getId().equals(id)) return command;
        }
        return null;
    }
}
