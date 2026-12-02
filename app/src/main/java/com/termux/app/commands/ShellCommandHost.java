package com.termux.app.commands;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.ext.menu.TerminalMenuAction;
import com.termux.app.widget.TerminalTextInputDialog;

/**
 * 目的 — 作为窗口级动作的唯一执行入口。
 *
 * <p>行为 — 命令面板、会话抽屉按钮与会话新建按钮都调用这里的方法，因此同一个动作只有一份实现：
 * 终端菜单动作交给 {@link TermuxActivity#runTerminalMenuAction(TerminalMenuAction)}，新建会话、新建命名
 * 会话、切换软键盘与上一/下一会话也集中在此。切换软键盘走 {@code onToggleSoftKeyboardRequest()}，即抽屉
 * 按钮原先使用的实现，它同时处理「启用/禁用软键盘」与「显示/隐藏软键盘」两种配置。会话切换以动画方式请求，
 * 以区别于会话抽屉点选，后者直接显示目标会话而不播放动画。</p>
 *
 * <p>约束 — 只能在 {@link TermuxActivity} 创建完成且会话客户端已建立后使用；方法必须在主线程调用，且
 * 调用方关闭命令面板或会话抽屉之后才执行，以免对话框与抽屉竞争焦点。</p>
 */
public final class ShellCommandHost implements ShellCommandCatalog.Host {

    @NonNull
    private final TermuxActivity activity;

    public ShellCommandHost(@NonNull TermuxActivity activity) {
        this.activity = activity;
    }

    @Override
    public void runTerminalMenuAction(@NonNull TerminalMenuAction action) {
        activity.runTerminalMenuAction(action);
    }

    @Override
    public void addNewSession() {
        activity.getTermuxTerminalSessionClient().addNewSession(false, null);
    }

    /**
     * Ask for a name and create the session, or create it without a name through the failsafe button, which
     * exists because a name that the shell rejects cannot be stopped from the dialog itself.
     */
    @Override
    public void addNamedSession() {
        TerminalTextInputDialog.show(activity, activity.getCurrentSession(),
            R.string.title_create_named_session, null,
            R.string.action_create_named_session_confirm,
            text -> activity.getTermuxTerminalSessionClient().addNewSession(false, text));
    }

    @Override
    public void toggleSoftKeyboard() {
        activity.getTermuxTerminalViewClient().onToggleSoftKeyboardRequest();
    }

    @Override
    public void switchToPreviousSession() {
        activity.getTermuxTerminalSessionClient().switchToSession(false, true);
    }

    @Override
    public void switchToNextSession() {
        activity.getTermuxTerminalSessionClient().switchToSession(true, true);
    }

    @Override
    public boolean canSwitchSession() {
        TermuxService service = activity.getTermuxService();
        return service != null && service.getTermuxSessionsSize() > 1;
    }
}
