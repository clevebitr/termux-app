package com.termux.app.ext.drawer;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.StateSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.google.android.material.button.MaterialButton;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.core.config.ConfigRepository;
import com.termux.app.core.theme.ColorResolver;
import com.termux.app.widget.TerminalDialogStyles;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * 目的 — 负责会话抽屉（drawer）的外观、把手、开合与概要，把这些逻辑从 Activity 中移出。
 *
 * <p>行为 — 抽屉跟随终端配色方案：{@link #updateColors} 通过 {@link ColorResolver#getSessionColor} 取当前会话
 * 的调色板算出背景、前景、次要文字与强调色，并生成会话行的选中态背景；{@link #setUp} 装配把手、开合模式与
 * 打开时的刷新；{@link #reloadConfig} 重新读取 `drawer-*` 属性；{@link #updateSummary} 在头部显示会话数量、
 * 前台进程与工作目录，进程信息由单线程后台执行器读取后校验代际再回主线程更新。</p>
 *
 * <p>约束 — 公开方法只能在主线程调用。{@link #reloadConfig} 在 `setContentView` 之前也会被调用（属性在创建
 * 视图前解析），因此所有方法必须容忍视图尚未创建，此时直接返回而不抛异常。{@link #dispose} 会关闭执行器、
 * 移除 Handler 回调并递增代际，使尚未返回的后台结果被丢弃。</p>
 */
public final class TerminalDrawerController {

    /** 会话详情后台读取完成后的回调，总是在主线程调用。 */
    interface ShortDetailsListener {
        void onShortDetailsLoaded(@Nullable String shortDetails);
    }

    @NonNull
    private final TermuxActivity mActivity;

    @NonNull
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    /** 读取 `/proc` 的单线程执行器，避免阻塞抽屉打开、列表滚动与会话切换。 */
    @NonNull
    private final ExecutorService mDetailsExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "drawer-session-details");
        thread.setDaemon(true);
        return thread;
    });

    @NonNull
    private DrawerConfig mConfig = new DrawerConfig();

    @Nullable
    private TermuxSessionsListViewController mSessionsListAdapter;

    private int mBackgroundColor;
    private int mForegroundColor;
    private int mSecondaryTextColor;
    private int mAccentColor;
    private int mErrorColor;

    /** 每次 dispose 递增，用于丢弃已经失效的生命周期的异步结果；后台线程也会读取。 */
    private volatile long mGeneration;
    /** 每次刷新头部概要递增，只有最新一次请求的结果能更新概要视图。 */
    private long mSummaryRequestId;
    /** 后台线程在 post 结果前也会检查该标记，因此需保证跨线程可见性。 */
    private volatile boolean mDisposed;
    @Nullable
    private Drawable mSessionRowBackground;

    @Nullable
    private DrawerLayout.DrawerListener mDrawerListener;
    @Nullable
    private View mHandleParent;
    @Nullable
    private View.OnLayoutChangeListener mHandleParentLayoutListener;
    /** Whether the rows of the list must be rebound when the drawer starts opening. */
    private boolean mRowsNeedRefresh;

    public TerminalDrawerController(@NonNull TermuxActivity activity) {
        mActivity = activity;
        // Initialize from the global color scheme so that the getters never return zero before setUp().
        deriveColors(null);
    }

    /**
     * Find the views of the drawer and set up the handle and the listener that refreshes the summary, which
     * must be called when the activity created its content view.
     */
    public void setUp() {
        // The colors are applied before the first session is available, so that the drawer does not flash the
        // app theme colors instead of the global color scheme.
        updateColors(mActivity.getCurrentSession());
        setUpHandle();
        applyConfig();
    }

    /** Let the controller refresh the rows of the session list when the colors of the drawer change. */
    public void setSessionsListAdapter(@Nullable TermuxSessionsListViewController adapter) {
        mSessionsListAdapter = adapter;
    }

    /**
     * Remove the listeners that {@link #setUp()} added to the drawer layout and to the parent of the handle,
     * hide the handle and lock the drawer closed, so that a disabled drawer does not keep receiving layout
     * and drawer changes or leave an unusable handle on the screen.
     */
    public void dispose() {
        mDisposed = true;
        mGeneration++;
        mSummaryRequestId++;
        mMainHandler.removeCallbacksAndMessages(null);
        mDetailsExecutor.shutdownNow();
        mSessionsListAdapter = null;

        DrawerLayout drawer = mActivity.getDrawer();
        if (drawer != null) {
            if (mDrawerListener != null) drawer.removeDrawerListener(mDrawerListener);
            drawer.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED, GravityCompat.START);
        }
        mDrawerListener = null;

        if (mHandleParent != null && mHandleParentLayoutListener != null)
            mHandleParent.removeOnLayoutChangeListener(mHandleParentLayoutListener);
        mHandleParent = null;
        mHandleParentLayoutListener = null;

        DrawerHandleView handle = mActivity.findViewById(R.id.drawer_handle);
        if (handle != null) {
            handle.setOnOpenDrawerListener(null);
            handle.setAlpha(1f);
            handle.setVisibility(View.GONE);
        }
        mRowsNeedRefresh = false;
    }

    /**
     * Read the `drawer-*` properties again from the configuration snapshot and apply them.
     */
    public void reloadConfig() {
        mConfig = DrawerConfig.parseSnapshot(ConfigRepository.get().current());
        applyConfig();
    }

    /** @return The list view that shows the sessions, or {@code null} before the content view exists. */
    @Nullable
    public ListView getSessionsListView() {
        return mActivity.findViewById(R.id.terminal_sessions_list);
    }

    /** Close the drawer if it is open. */
    public void closeDrawer() {
        DrawerLayout drawer = mActivity.getDrawer();
        if (drawer != null) drawer.closeDrawers();
    }

    /** @return Whether the drawer is open. */
    public boolean isOpen() {
        DrawerLayout drawer = mActivity.getDrawer();
        return drawer != null && drawer.isDrawerOpen(GravityCompat.START);
    }

    /** Lock or unlock the edge swipe of the drawer, like while the terminal is in copy mode. */
    public void setLockMode(int lockMode) {
        DrawerLayout drawer = mActivity.getDrawer();
        if (drawer != null) drawer.setDrawerLockMode(lockMode, GravityCompat.START);
    }

    /** Open the drawer, like from the edge handle, the terminal menu or a virtual key. */
    public void openDrawer() {
        DrawerLayout drawer = mActivity.getDrawer();
        if (drawer == null) return;

        // A locked drawer may not be opened by the layout, so it is unlocked for the programmatic open.
        if (drawer.getDrawerLockMode(GravityCompat.START) == DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
            drawer.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.START);

        drawer.openDrawer(GravityCompat.START);
    }

    /**
     * Apply the color scheme of {@code session} to the drawer, so that it uses the background, the foreground
     * and the accent color of the terminal instead of the black and white of the app theme. A session that has
     * no emulator, like before the first session was started, falls back to the global color scheme through
     * {@link ColorResolver#getSessionColor}.
     */
    public void updateColors(@Nullable TerminalSession session) {
        deriveColors(session);
        applyColors();
    }

    /**
     * Compute the colors and the row background from the palette of {@code session}, falling back to the
     * global color scheme when the session has no palette of its own.
     */
    private void deriveColors(@Nullable TerminalSession session) {
        mBackgroundColor = ColorResolver.getSessionColor(session, ColorResolver.THEME_BACKGROUND);
        mForegroundColor = ColorResolver.getSessionColor(session, ColorResolver.THEME_FOREGROUND);
        // The `color4` of the palette (blue) is the accent color of the informational notification cards too,
        // so the whole fork uses the same accent color for the same kind of information. An accent whose alpha
        // is zero would be invisible, in which case the foreground is used instead.
        int accent = ColorResolver.getSessionColor(session, DrawerColorUtils.ACCENT_COLOR_NAME);
        if (Color.alpha(accent) == 0) accent = mForegroundColor;
        accent = ColorResolver.replaceAlpha(accent, 0xFF);
        mAccentColor = DrawerColorUtils.visibleAccentColor(accent, mBackgroundColor);

        // The title of a failed session uses the red of the palette, corrected toward the foreground when the
        // scheme does not have enough contrast with its own background (for example a light red on a light
        // background).
        int error = ColorResolver.getSessionColor(session, DrawerColorUtils.ERROR_COLOR_NAME);
        if (Color.alpha(error) == 0) error = mForegroundColor;
        error = ColorResolver.replaceAlpha(error, 0xFF);
        mErrorColor = DrawerColorUtils.readableColor(error, mBackgroundColor, mForegroundColor);

        // The details of a session are drawn in the secondary text opacity token, which is dimmer than its title.
        mSecondaryTextColor = ColorResolver.scaleAlpha(mForegroundColor, 0.6f);

        // The row of the session that is shown in the terminal keeps the selected row fill of the accent color,
        // and the ripple of a pressed row is drawn on top of it within a mask. Both the content and the mask are
        // rounded, so that the row follows the corner tokens of the app instead of filling the whole width of
        // the drawer like a tui list item.
        float cornerRadius = ViewUtils.dpToPx(mActivity, TerminalDialogStyles.ROW_CORNER_DP);

        GradientDrawable activatedContent = new GradientDrawable();
        activatedContent.setShape(GradientDrawable.RECTANGLE);
        activatedContent.setCornerRadius(cornerRadius);
        activatedContent.setColor(DrawerColorUtils.blend(mBackgroundColor, mAccentColor, 0.30f));

        StateListDrawable rowContent = new StateListDrawable();
        rowContent.addState(new int[]{android.R.attr.state_activated}, activatedContent);
        rowContent.addState(StateSet.WILD_CARD, new ColorDrawable(Color.TRANSPARENT));

        GradientDrawable rippleMask = new GradientDrawable();
        rippleMask.setShape(GradientDrawable.RECTANGLE);
        rippleMask.setCornerRadius(cornerRadius);
        rippleMask.setColor(ColorResolver.replaceAlpha(mForegroundColor, 0xFF));

        mSessionRowBackground = new RippleDrawable(
            ColorStateList.valueOf(ColorResolver.scaleAlpha(mAccentColor, 0.30f)),
            rowContent, rippleMask);
    }

    /** Apply the colors that {@link #updateColors} computed to the views of the drawer. */
    private void applyColors() {
        View drawer = mActivity.findViewById(R.id.left_drawer);
        if (drawer == null) return;

        drawer.setBackgroundColor(mBackgroundColor);

        TextView titleView = mActivity.findViewById(R.id.drawer_title);
        if (titleView != null) titleView.setTextColor(mForegroundColor);

        TextView summaryView = mActivity.findViewById(R.id.drawer_summary);
        if (summaryView != null) summaryView.setTextColor(mSecondaryTextColor);

        View divider = mActivity.findViewById(R.id.drawer_header_divider);
        if (divider != null)
            divider.setBackgroundColor(ColorResolver.scaleAlpha(mForegroundColor, 0.13f));

        ImageButton settingsButton = mActivity.findViewById(R.id.settings_button);
        if (settingsButton != null) settingsButton.setColorFilter(mForegroundColor);

        ImageButton paletteButton = mActivity.findViewById(R.id.palette_button);
        if (paletteButton != null) paletteButton.setColorFilter(mForegroundColor);

        for (int id : new int[]{R.id.toggle_keyboard_button, R.id.new_session_button}) {
            View button = mActivity.findViewById(id);
            if (!(button instanceof MaterialButton)) continue;

            MaterialButton materialButton = (MaterialButton) button;
            materialButton.setTextColor(mForegroundColor);
            materialButton.setIconTint(ColorStateList.valueOf(mForegroundColor));
        }

        ListView sessionsList = mActivity.findViewById(R.id.terminal_sessions_list);
        if (sessionsList != null) sessionsList.setBackgroundColor(Color.TRANSPARENT);

        DrawerHandleView handle = mActivity.findViewById(R.id.drawer_handle);
        if (handle != null) handle.setHandleColor(accentWithConfiguredOpacity());

        updateSummary();

        // The rows that are already laid out keep the colors of the previous color scheme, and the accent
        // strip of the current session may have moved to another row. A closed drawer is refreshed when it
        // starts opening, so its rows are not rebound while it is hidden.
        if (isOpen()) {
            mRowsNeedRefresh = false;
            notifyRowsChanged();
        } else {
            mRowsNeedRefresh = true;
        }
    }

    /** @return The accent color at the opacity that the `drawer-handle-opacity` property configures. */
    private int accentWithConfiguredOpacity() {
        int alpha = Math.round(255f * mConfig.handleOpacityPercent / 100f);
        return ColorResolver.replaceAlpha(mAccentColor, alpha);
    }

    /**
     * Set up the handle on the left edge of the terminal that opens the drawer, since a swipe from the edge is
     * the system back gesture on android 10 and later.
     */
    private void setUpHandle() {
        DrawerHandleView handle = mActivity.findViewById(R.id.drawer_handle);
        if (handle == null) return;

        handle.setOnOpenDrawerListener(this::openDrawer);

        // The handle is drawn under the drawer, so it is faded out while the drawer is dragged open, which
        // also makes it clear that the touch of the drawer belongs to the drawer.
        DrawerLayout drawer = mActivity.getDrawer();
        if (drawer != null && mDrawerListener == null) {
            mDrawerListener = new DrawerLayout.SimpleDrawerListener() {
                @Override
                public void onDrawerSlide(@NonNull View drawerView, float slideOffset) {
                    handle.setAlpha(1f - slideOffset);
                    if (slideOffset > 0 && mRowsNeedRefresh) {
                        mRowsNeedRefresh = false;
                        notifyRowsChanged();
                    }
                }

                @Override
                public void onDrawerOpened(@NonNull View drawerView) {
                    // The details of a session may have changed while the drawer was closed.
                    updateSummary();
                    mRowsNeedRefresh = false;
                    notifyRowsChanged();
                }
            };
            drawer.addDrawerListener(mDrawerListener);
        }

        // The position of the handle is a fraction of the height of the screen, so it is re-applied when the
        // height of the layout changes, like when the soft keyboard or the extra keys change it.
        View parent = (View) handle.getParent();
        if (parent != null && mHandleParentLayoutListener == null) {
            mHandleParent = parent;
            mHandleParentLayoutListener = (view, left, top, right, bottom,
                                          oldLeft, oldTop, oldRight, oldBottom) -> positionHandle();
            parent.addOnLayoutChangeListener(mHandleParentLayoutListener);
        }
    }

    /**
     * Show or hide the handle and enable or disable the edge swipe of the drawer layout, as the
     * `drawer-open-mode` property configures it, and apply the appearance of the handle.
     */
    private void applyConfig() {
        DrawerHandleView handle = mActivity.findViewById(R.id.drawer_handle);
        if (handle != null) {
            handle.setVisibility(mConfig.isHandleVisible() ? View.VISIBLE : View.GONE);
            handle.setHandleWidthDp(mConfig.handleWidthDp);
            handle.setHandleLengthDp(mConfig.handleLengthDp);
            // The opacity of the bar is a percentage of the accent color, so a low value keeps the terminal
            // readable behind it.
            handle.setHandleColor(accentWithConfiguredOpacity());
            positionHandle();
        }

        DrawerLayout drawer = mActivity.getDrawer();
        if (drawer == null) return;

        // The edge drag of the drawer layout is disabled when the system back gesture would steal it, since
        // it would close the app window instead of opening the drawer.
        drawer.setDrawerLockMode(mConfig.isEdgeSwipeEnabled()
            ? DrawerLayout.LOCK_MODE_UNLOCKED : DrawerLayout.LOCK_MODE_LOCKED_CLOSED, GravityCompat.START);
    }

    /** Move the handle to the configured fraction of the height of the terminal content. */
    private void positionHandle() {
        DrawerHandleView handle = mActivity.findViewById(R.id.drawer_handle);
        if (handle == null) return;

        View parent = (View) handle.getParent();
        if (parent == null || parent.getHeight() <= 0) return;

        ViewGroup.LayoutParams rawLayoutParams = handle.getLayoutParams();
        if (!(rawLayoutParams instanceof ViewGroup.MarginLayoutParams)) return;

        int handleHeight = handle.getHeight() > 0 ? handle.getHeight() : handle.getTouchHeightPx();
        int freeHeight = Math.max(0, parent.getHeight() - handleHeight);
        int topMargin = Math.round(freeHeight * mConfig.handlePositionPercent / 100f);

        ViewGroup.MarginLayoutParams layoutParams = (ViewGroup.MarginLayoutParams) rawLayoutParams;
        layoutParams.topMargin = topMargin;
        // The parent is inset by the margin of the content, but the bar has to be flush with the screen edge.
        layoutParams.setMarginStart(-Math.round(ViewUtils.dpToPx(mActivity, 3)));
        if (layoutParams instanceof FrameLayout.LayoutParams)
            ((FrameLayout.LayoutParams) layoutParams).gravity = Gravity.TOP | Gravity.START;
        handle.setLayoutParams(layoutParams);
    }

    /**
     * Show a summary of the current session in the header of the drawer, like the number of sessions and the
     * process and the working directory of the active one, so that the user can tell where they are before
     * opening the drawer.
     *
     * <p>The session count is shown immediately. The process details are read on the background executor and
     * posted back only if this request is still the newest one and the controller has not been disposed, so a
     * slow read never blocks the drawer or overwrites the summary of a newer current session.</p>
     */
    public void updateSummary() {
        if (mDisposed) return;

        TextView summaryView = mActivity.findViewById(R.id.drawer_summary);
        if (summaryView == null) return;

        int sessionCount = mActivity.getTermuxService() != null
            ? mActivity.getTermuxService().getTermuxSessionsSize() : 0;
        long requestId = ++mSummaryRequestId;
        if (sessionCount == 0) {
            summaryView.setVisibility(View.GONE);
            return;
        }

        final String sessionsPart = mActivity.getString(R.string.termux_drawer_summary_sessions, sessionCount);
        final String separator = " " + mActivity.getString(R.string.termux_drawer_summary_separator) + " ";
        final TerminalSession session = mActivity.getCurrentSession();
        final int pid = session != null ? session.getPid() : -1;

        // Use the SessionDetails cache synchronously when it is fresh, otherwise show the session count while
        // the process details are read in the background.
        String cachedShortDetails = pid > 0 ? SessionDetails.getCachedShortDetails(pid) : null;
        if (pid <= 0 || cachedShortDetails != null) {
            summaryView.setText(buildSummary(sessionsPart, cachedShortDetails, separator));
            summaryView.setVisibility(View.VISIBLE);
            return;
        }

        summaryView.setText(sessionsPart);
        summaryView.setVisibility(View.VISIBLE);

        final long generation = mGeneration;
        try {
            mDetailsExecutor.execute(() -> {
                if (mDisposed || generation != mGeneration) return;
                final String shortDetails = SessionDetails.getShortDetails(pid);
                mMainHandler.post(() -> {
                    if (mDisposed || generation != mGeneration || requestId != mSummaryRequestId) return;
                    if (mActivity.getCurrentSession() != session) return;
                    TextView currentView = mActivity.findViewById(R.id.drawer_summary);
                    if (currentView == null) return;
                    currentView.setText(buildSummary(sessionsPart, shortDetails, separator));
                    currentView.setVisibility(View.VISIBLE);
                });
            });
        } catch (RejectedExecutionException e) {
            // The controller was disposed while the update was being scheduled, so there is nothing to show.
        }
    }

    /**
     * Read the details of the session of {@code pid} on the background executor, so that the rows of the
     * session list never read {@code /proc} on the main thread.
     *
     * <p>The callback runs on the main thread only while the controller is alive, and its result is dropped
     * when the controller is disposed before the read finishes. The caller still has to check that the view
     * it wants to update is bound to the same session, since the list reuses its row views.</p>
     */
    void loadShortDetails(int pid, @NonNull ShortDetailsListener listener) {
        if (mDisposed || pid <= 0) return;

        final long generation = mGeneration;
        try {
            mDetailsExecutor.execute(() -> {
                if (mDisposed || generation != mGeneration) return;
                final String shortDetails = SessionDetails.getShortDetails(pid);
                mMainHandler.post(() -> {
                    if (mDisposed || generation != mGeneration) return;
                    listener.onShortDetailsLoaded(shortDetails);
                });
            });
        } catch (RejectedExecutionException e) {
            // The controller was disposed while the read was being scheduled.
        }
    }

    /** @return The header summary with the session count and the optional details of the current session. */
    @NonNull
    private static String buildSummary(@NonNull String sessionsPart, @Nullable String shortDetails,
                                       @NonNull String separator) {
        if (shortDetails == null || shortDetails.isEmpty()) return sessionsPart;

        List<String> parts = new ArrayList<>(2);
        parts.add(sessionsPart);
        parts.add(shortDetails);
        return SessionDetails.join(parts, separator);
    }

    private void notifyRowsChanged() {
        if (mSessionsListAdapter != null) mSessionsListAdapter.notifyDataSetChanged();
    }

    /** @return The background color of the drawer, which follows the terminal color scheme. */
    public int getBackgroundColor() {
        return mBackgroundColor;
    }

    /** @return The color of the text of the drawer, which follows the terminal color scheme. */
    public int getForegroundColor() {
        return mForegroundColor;
    }

    /** @return The color of the details in the drawer, which is dimmer than the foreground. */
    public int getSecondaryTextColor() {
        return mSecondaryTextColor;
    }

    /** @return The accent color of the drawer, which marks the current session. */
    public int getAccentColor() {
        return mAccentColor;
    }

    /** @return The color of the title of a failed session, derived from the palette and kept readable. */
    int getErrorColor() {
        return mErrorColor;
    }

    /**
     * @return A fresh copy of the background of a session row, which tints the row of the current session when it
     *         is activated.
     *
     * <p>Every row needs its own instance: a drawable keeps the state of the view that last applied it, so a
     * single instance shared by the rows would draw the activated tint and the ripple of one row on all of them.
     * </p>
     */
    @Nullable
    public Drawable newSessionRowBackground() {
        Drawable template = mSessionRowBackground;
        if (template == null) return null;

        Drawable.ConstantState state = template.getConstantState();
        return state != null ? state.newDrawable().mutate() : null;
    }
}
