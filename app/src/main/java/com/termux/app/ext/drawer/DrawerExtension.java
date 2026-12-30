package com.termux.app.ext.drawer;

import android.view.KeyEvent;
import android.view.View;
import android.widget.ListView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.drawerlayout.widget.DrawerLayout;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.ext.api.Extension;
import com.termux.app.ext.api.ExtensionContext;
import com.termux.app.ext.api.ExtensionViewSlot;
import com.termux.app.keyboard.NavigationKeymap;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.TermuxTerminalViewClient;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 目的 — 把「会话抽屉」作为扩展实现：左侧抽屉、边缘把手、头部概要与会话列表。
 *
 * <p>行为 — 启用时接管布局预留的抽屉与把手视图，创建 {@link TerminalDrawerController} 并按 `drawer-*`
 * 属性装配；会话列表适配器由扩展创建并绑定，宿主只负责把抽屉打开或关闭。本扩展不可被用户禁用，因此
 * 抽屉与把手在任意时刻都在，不会出现「设置里关了抽屉、界面上却找不到会话入口」的状态。</p>
 *
 * <p>约束 — 适配器读取会话客户端（重命名、切换）与属性，均由扩展通过宿主公开方法获取；扩展不得持有宿主的
 * 会话集合的副本，列表随服务的会话列表变化而刷新。`onDisable` 只在宿主销毁时调用，用于释放适配器与监听。</p>
 */
public final class DrawerExtension implements Extension {

    private static final String LOG_TAG = "DrawerExtension";

    /** The stable id of the extension. */
    public static final String ID = "drawer";

    @Nullable
    private TermuxActivity mActivity;
    @Nullable
    private TerminalDrawerController mController;
    @Nullable
    private TermuxSessionsListViewController mSessionsAdapter;
    @Nullable
    private NavigationKeymap.Matcher mListKeyMatcher;
    @Nullable
    private DrawerLayout.DrawerListener mDrawerListener;

    @NonNull
    @Override
    public String id() {
        return ID;
    }

    @Override
    public int titleRes() {
        return R.string.termux_drawer_extension_title;
    }

    @Override
    public int summaryRes() {
        return R.string.termux_drawer_extension_summary;
    }

    @NonNull
    @Override
    public List<ExtensionViewSlot> slots() {
        return Collections.unmodifiableList(Arrays.asList(
            new ExtensionViewSlot(R.id.left_drawer, "left_drawer",
                "The drawer that lists the sessions"),
            new ExtensionViewSlot(R.id.drawer_handle, "drawer_handle",
                "The handle on the left edge that opens the drawer")));
    }

    @Override
    public boolean isEnabledByDefault() {
        return true;
    }

    /**
     * 目的 — 抽屉是会话的导航入口，关掉它相当于从界面上拿掉会话列表。
     *
     * <p>行为 — 返回 {@code false}，因此设置页的开关置灰并显示「核心功能，不可禁用」，{@code setEnabled}
     * 也会拒绝关闭；{@code ExtensionGraph} 不读已存的开关值，旧版本里存下的「已禁用」自动失效。</p>
     */
    @Override
    public boolean isUserDisableable() {
        return false;
    }

    @Override
    public void onEnable(@NonNull ExtensionContext context) {
        if (!(context.activity() instanceof TermuxActivity)) {
            context.logWarn("The sessions drawer needs the terminal activity, not " + context.activity());
            return;
        }

        mActivity = (TermuxActivity) context.activity();
        mController = new TerminalDrawerController(mActivity);
        mController.reloadConfig();
        // setUp() applies the colors of the current session, so they are not applied twice here.
        mController.setUp();

        setupSessionsList(mActivity);
        context.logInfo("Sessions drawer enabled");
    }

    @Override
    public void onReload() {
        if (mController == null) return;
        mController.reloadConfig();
        mController.updateColors(mActivity != null ? mActivity.getCurrentSession() : null);
        if (mActivity != null) {
            if (mListKeyMatcher != null) mListKeyMatcher.reset();
            mListKeyMatcher = new NavigationKeymap.Matcher(mActivity.getNavigationKeymap(),
                NavigationKeymap.listIds());
        }
    }

    @Override
    public void onDisable() {
        if (mActivity != null) {
            DrawerLayout drawer = mActivity.getDrawer();
            if (drawer != null && mDrawerListener != null)
                drawer.removeDrawerListener(mDrawerListener);
        }
        mDrawerListener = null;

        if (mController != null) {
            ListView listView = mController.getSessionsListView();
            if (listView != null) {
                // The list view outlives the extension, so its listeners must not keep the old adapter
                // or controller alive after the extension is disabled.
                listView.setOnKeyListener(null);
                listView.setOnItemClickListener(null);
                listView.setOnItemLongClickListener(null);
                listView.setAdapter(null);
            }
            mController.setSessionsListAdapter(null);
            mController.closeDrawer();
            mController.dispose();
        }
        if (mSessionsAdapter != null) mSessionsAdapter.dispose();
        if (mListKeyMatcher != null) mListKeyMatcher.reset();
        mSessionsAdapter = null;
        mListKeyMatcher = null;
        mController = null;
        mActivity = null;
    }

    /**
     * Bind the sessions to the list once the service is connected.
     *
     * <p>The drawer is enabled before the terminal service is connected, so the adapter has no sessions to show
     * at that point; the host calls this method when the connection is up.</p>
     */
    public void onSessionsAvailable() {
        if (mActivity == null || mController == null) return;
        setupSessionsList(mActivity);
    }

    /** Open the drawer, like from the handle, the terminal menu or a virtual key. */
    public void openDrawer() {
        if (mController != null) mController.openDrawer();
    }

    /** Close the drawer if it is open. */
    public void closeDrawer() {
        if (mController != null) mController.closeDrawer();
    }

    /** @return Whether the drawer is open. */
    public boolean isDrawerOpen() {
        return mController != null && mController.isOpen();
    }

    /** Enable or disable the edge swipe of the drawer, which the terminal view client needs for copy mode. */
    public void setDrawerLockMode(int lockMode) {
        if (mController != null) mController.setLockMode(lockMode);
    }

    /** Apply the color scheme of {@code session} to the drawer and to the rows of the session list. */
    public void updateColors(@Nullable TerminalSession session) {
        if (mController != null) mController.updateColors(session);
    }

    /** Refresh the rows of the session list, since the details of a session may have changed. */
    public void notifySessionsChanged() {
        if (mSessionsAdapter != null) mSessionsAdapter.notifyDataSetChanged();
    }

    /** Show the summary of the current session in the header of the drawer. */
    public void updateSummary() {
        if (mController != null) mController.updateSummary();
    }

    private void setupSessionsList(@NonNull TermuxActivity activity) {
        TermuxTerminalSessionActivityClient sessions = activity.getTermuxTerminalSessionClient();
        if (sessions == null) {
            Logger.logWarn(LOG_TAG, "The session client is not available yet, the list stays empty");
            return;
        }

        ListView listView = mController != null ? mController.getSessionsListView() : null;
        if (listView == null) return;

        // A service reconnect calls this again, so the previous adapter and its pending callbacks are dropped
        // before a new one is bound to the same list view.
        if (mSessionsAdapter != null) mSessionsAdapter.dispose();
        if (mListKeyMatcher != null) mListKeyMatcher.reset();

        mSessionsAdapter = new TermuxSessionsListViewController(activity,
            activity.getTermuxService() != null
                ? activity.getTermuxService().getTermuxSessions() : new java.util.ArrayList<>(),
            mController);
        listView.setAdapter(mSessionsAdapter);
        listView.setFocusableInTouchMode(true);
        listView.setOnItemClickListener(mSessionsAdapter);
        listView.setOnItemLongClickListener(mSessionsAdapter);
        mListKeyMatcher = new NavigationKeymap.Matcher(activity.getNavigationKeymap(),
            NavigationKeymap.listIds());
        listView.setOnKeyListener((view, keyCode, event) -> handleListKey(listView, event));
        installDrawerFocusListener(activity);
        if (mController != null) mController.setSessionsListAdapter(mSessionsAdapter);
    }

    /** Give the session list the focus while the drawer is open, so that the vim keys reach it. */
    private void installDrawerFocusListener(@NonNull TermuxActivity activity) {
        DrawerLayout drawer = activity.getDrawer();
        if (drawer == null || mDrawerListener != null) return;

        mDrawerListener = new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(@NonNull View drawerView) {
                if (mController == null) return;
                ListView listView = mController.getSessionsListView();
                if (listView == null) return;
                selectCurrentSession(listView);
                listView.requestFocus();
            }

            @Override
            public void onDrawerClosed(@NonNull View drawerView) {
                if (mListKeyMatcher != null) mListKeyMatcher.reset();
                if (activity.getTerminalView() != null) activity.getTerminalView().requestFocus();
            }
        };
        drawer.addDrawerListener(mDrawerListener);
    }

    /** @return Whether {@code event} was handled by a vim key of the session list. */
    private boolean handleListKey(@NonNull ListView listView, @NonNull KeyEvent event) {
        if (mListKeyMatcher == null || mActivity == null) return false;

        String id = mListKeyMatcher.onKeyEvent(event);
        if (id == null) return false;

        int count = listView.getAdapter() != null ? listView.getAdapter().getCount() : 0;
        int position = Math.max(0, listView.getSelectedItemPosition());

        switch (id) {
            case NavigationKeymap.ID_LIST_DOWN:
                return moveSelection(listView, Math.min(count - 1, position + 1), count);
            case NavigationKeymap.ID_LIST_UP:
                return moveSelection(listView, Math.max(0, position - 1), count);
            case NavigationKeymap.ID_LIST_TOP:
                return moveSelection(listView, 0, count);
            case NavigationKeymap.ID_LIST_BOTTOM:
                return moveSelection(listView, count - 1, count);
            case NavigationKeymap.ID_LIST_PAGE_DOWN:
                return moveSelection(listView, Math.min(count - 1, position + 10), count);
            case NavigationKeymap.ID_LIST_PAGE_UP:
                return moveSelection(listView, Math.max(0, position - 10), count);
            case NavigationKeymap.ID_LIST_OPEN:
                if (count > 0)
                    listView.performItemClick(listView, position,
                        listView.getAdapter().getItemId(position));
                return true;
            case NavigationKeymap.ID_LIST_CLOSE:
                closeSelectedSession(listView, position);
                return true;
            case NavigationKeymap.ID_LIST_RENAME:
                renameSelectedSession(listView, position);
                return true;
            case NavigationKeymap.ID_LIST_BACK:
                if (mController != null) mController.closeDrawer();
                return true;
            default:
                return false;
        }
    }

    private boolean moveSelection(@NonNull ListView listView, int position, int count) {
        if (count <= 0) return true;
        listView.setSelection(position);
        listView.setItemChecked(position, true);
        return true;
    }

    /** Select the row of the session that the active pane shows, like when the drawer is opened by touch. */
    private void selectCurrentSession(@NonNull ListView listView) {
        if (mActivity == null) return;
        TerminalSession currentSession = mActivity.getCurrentSession();
        int count = listView.getAdapter() != null ? listView.getAdapter().getCount() : 0;

        for (int index = 0; index < count; index++) {
            Object item = listView.getAdapter().getItem(index);
            if (!(item instanceof TermuxSession)) continue;
            if (((TermuxSession) item).getTerminalSession() != currentSession) continue;
            listView.setSelection(index);
            listView.setItemChecked(index, true);
            return;
        }
    }

    /** Select the session of the row and ask for the confirmation to close it. */
    private void closeSelectedSession(@NonNull ListView listView, int position) {
        TerminalSession session = sessionAt(listView, position);
        if (session == null || mActivity == null) return;
        if (session != mActivity.getCurrentSession())
            mActivity.getTermuxTerminalSessionClient().setCurrentSession(session);
        mActivity.killSession();
    }

    /** Rename the session of the row, like the long press of it does. */
    private void renameSelectedSession(@NonNull ListView listView, int position) {
        TerminalSession session = sessionAt(listView, position);
        if (session == null || mActivity == null) return;
        mActivity.getTermuxTerminalSessionClient().renameSession(session);
    }

    @Nullable
    private TerminalSession sessionAt(@NonNull ListView listView, int position) {
        if (listView.getAdapter() == null || position < 0 || position >= listView.getAdapter().getCount())
            return null;
        Object item = listView.getAdapter().getItem(position);
        return item instanceof TermuxSession ? ((TermuxSession) item).getTerminalSession() : null;
    }
}
