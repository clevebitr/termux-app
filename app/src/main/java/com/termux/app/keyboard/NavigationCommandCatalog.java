package com.termux.app.keyboard;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.commands.ShellCommandHost;
import com.termux.app.ext.notifications.TerminalNotificationManager;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.List;

/**
 * 目的 — 把前导键的动作 id 映射到宿主已有的能力，使提示浮层与键位表只描述「哪个键执行什么」，不重复实现
 * 新建会话、分屏或搜索。
 *
 * <p>行为 — 每次显示浮层前按当前界面状态构建一次命令列表：动作的可用性由分屏、搜索、抽屉与通知扩展是否运行，
 * 以及是否存在会话决定。执行时调用会话客户端、{@link ShellCommandHost} 与活动已有的公开方法，与命令面板、
 * 抽屉按钮走同一条路径。</p>
 *
 * <p>约束 — 必须在主线程构建与执行；命令只反映构建时的状态，界面变化后由控制器重新构建。</p>
 */
public final class NavigationCommandCatalog {

    private NavigationCommandCatalog() {
    }

    /** @return The commands of the leader bindings that are currently usable. */
    @NonNull
    public static List<NavigationCommand> build(@NonNull TermuxActivity activity) {
        List<NavigationCommand> commands = new ArrayList<>();

        TerminalSession session = activity.getCurrentSession();
        TermuxService service = activity.getTermuxService();
        ShellCommandHost host = activity.getShellCommandHost();
        boolean hasSession = session != null;
        boolean canSwitchSession = host != null && host.canSwitchSession();
        boolean splitAvailable = activity.isSplitScreenAvailable();
        boolean splitEnabled = activity.isSplitScreenEnabled();
        TerminalNotificationManager notifications = activity.getTerminalNotificationManager();

        add(commands, NavigationKeymap.ID_COMMAND_PALETTE, R.string.action_command_palette, true,
            activity::showCommandPalette);
        add(commands, NavigationKeymap.ID_SEARCH, R.string.action_search_terminal,
            activity.isSearchAvailable(), activity::showTerminalSearch);
        add(commands, NavigationKeymap.ID_HELP, R.string.action_open_help, true, activity::openHelp);
        add(commands, NavigationKeymap.ID_RECENT_NOTIFICATIONS, R.string.action_recent_notifications,
            notifications != null, activity::showRecentNotifications);
        add(commands, NavigationKeymap.ID_SETTINGS, R.string.action_open_settings, true,
            activity::openSettings);
        add(commands, NavigationKeymap.ID_SESSIONS_DRAWER, R.string.action_sessions_drawer,
            activity.isSessionsDrawerAvailable(), activity::openSessionsDrawer);

        add(commands, NavigationKeymap.ID_NEW_SESSION, R.string.action_new_session,
            host != null && service != null, () -> run(host, ShellCommandHost::addNewSession));
        add(commands, NavigationKeymap.ID_NEW_NAMED_SESSION, R.string.command_new_named_session,
            host != null && service != null, () -> run(host, ShellCommandHost::addNamedSession));
        add(commands, NavigationKeymap.ID_PREVIOUS_SESSION, R.string.command_previous_session,
            canSwitchSession, () -> run(host, ShellCommandHost::switchToPreviousSession));
        add(commands, NavigationKeymap.ID_NEXT_SESSION, R.string.command_next_session,
            canSwitchSession, () -> run(host, ShellCommandHost::switchToNextSession));
        add(commands, NavigationKeymap.ID_CLOSE_SESSION, R.string.keyboard_navigation_close_session,
            hasSession, activity::killSession);
        add(commands, NavigationKeymap.ID_RENAME_SESSION, R.string.keyboard_navigation_rename_session,
            hasSession, () -> {
                if (activity.getTermuxTerminalSessionClient() != null)
                    activity.getTermuxTerminalSessionClient().renameSession(activity.getCurrentSession());
            });

        add(commands, NavigationKeymap.ID_SPLIT_VERTICAL, R.string.action_split_screen_vertical,
            splitAvailable, activity::splitScreenVertically);
        add(commands, NavigationKeymap.ID_SPLIT_HORIZONTAL, R.string.action_split_screen_horizontal,
            splitAvailable, activity::splitScreenHorizontally);
        add(commands, NavigationKeymap.ID_SPLIT_CLOSE, R.string.action_split_screen_close,
            splitAvailable && splitEnabled, activity::closeSplitScreen);
        add(commands, NavigationKeymap.ID_SWAP_PANES, R.string.keyboard_navigation_swap_panes,
            splitEnabled, activity::swapTerminalPaneSessions);
        add(commands, NavigationKeymap.ID_PANE_LEFT, R.string.keyboard_navigation_pane_left,
            splitEnabled, () -> activity.setActiveTerminalPane(0));
        add(commands, NavigationKeymap.ID_PANE_UP, R.string.keyboard_navigation_pane_up,
            splitEnabled, () -> activity.setActiveTerminalPane(0));
        add(commands, NavigationKeymap.ID_PANE_RIGHT, R.string.keyboard_navigation_pane_right,
            splitEnabled, () -> activity.setActiveTerminalPane(1));
        add(commands, NavigationKeymap.ID_PANE_DOWN, R.string.keyboard_navigation_pane_down,
            splitEnabled, () -> activity.setActiveTerminalPane(1));

        return commands;
    }

    /** Run {@code action} on {@code host}, which is only called for the commands that checked it exists. */
    private static void run(@Nullable ShellCommandHost host, @NonNull Runnable action) {
        if (host != null) action.run();
    }

    private static void add(@NonNull List<NavigationCommand> commands, @NonNull String id,
                            int labelRes, boolean enabled, @NonNull Runnable action) {
        commands.add(new NavigationCommand(id, labelRes, enabled, action));
    }
}
