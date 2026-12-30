package com.termux.app.keyboard;

import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.core.config.ConfigSnapshot;
import com.termux.app.widget.TerminalDialogStyles;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 目的 — 把 Control+Alt 这一前导键变成可发现、可配置的键盘操作入口：按下并松开两个修饰键后显示键位提示，
 * 随后的按键执行对应动作，不必记住一整套组合键。
 *
 * <p>行为 — 前导键只有在同时按下 Control 与 Alt、且期间没有按下其他键时才触发；因此原有的 {@code Ctrl+Alt+*}
 * 快捷键不受影响。提示显示后，单个字母/符号执行直接动作，{@code g}、{@code w} 等首键进入分组，{@code Esc}
 * 返回上一层或关闭提示。提示在 {@link #HIDE_DELAY_MILLIS} 内没有按键时自动关闭；点击其他界面不改变终端输入。
 * 动作由 {@link NavigationCommandCatalog} 构建，可用性在显示时确定。</p>
 *
 * <p>约束 — 只在主线程使用；提示显示期间所有按键都被本控制器消费，因此不会泄漏到终端程序。硬件键盘快捷键被
 * 关闭时（`disable-hardware-keyboard-shortcuts`）前导键同样不生效。属性重载后调用
 * {@link #onPropertiesReloaded(ConfigSnapshot)} 更新键位。</p>
 */
public final class KeyboardNavigationController {

    /** How long the hint stays visible without a key being pressed. */
    private static final long HIDE_DELAY_MILLIS = 6000;

    @NonNull
    private final TermuxActivity mActivity;
    @NonNull
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    @NonNull
    private final Runnable mHideRunnable = this::hide;

    @NonNull
    private NavigationKeymap mKeymap = NavigationKeymap.defaults();
    @NonNull
    private List<NavigationCommand> mCommands = Collections.emptyList();
    @NonNull
    private final List<String> mPending = new ArrayList<>();

    @Nullable
    private KeyboardHintView mHintView;
    private boolean mVisible;

    private boolean mCtrlDown;
    private boolean mAltDown;
    private boolean mChordSeen;
    private boolean mChordUsed;

    public KeyboardNavigationController(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    /** Read the bindings again after the properties were reloaded, and close a hint that shows the old ones. */
    public void onPropertiesReloaded(@Nullable ConfigSnapshot snapshot) {
        mKeymap = NavigationKeymap.parseSnapshot(snapshot);
        hide();
    }

    /** Close the hint, like when the activity is paused. */
    public void onActivityPaused() {
        hide();
        resetChord();
    }

    /** @return Whether the hint is currently shown, so that callers can avoid stealing the keys. */
    public boolean isVisible() {
        return mVisible;
    }

    /** @return The bindings that are currently in effect, which the list surfaces share. */
    @NonNull
    public NavigationKeymap getKeymap() {
        return mKeymap;
    }

    /**
     * Handle a key event of the activity.
     *
     * @return Whether the event was consumed by the leader chord or by the hint.
     */
    public boolean handleKeyEvent(@NonNull KeyEvent event) {
        if (mActivity.getProperties() != null
            && mActivity.getProperties().areHardwareKeyboardShortcutsDisabled()) {
            resetChord();
            return false;
        }

        if (mVisible) return handleHintKey(event);
        return trackChord(event);
    }

    /**
     * Track the Control+Alt chord. The event is only consumed when the chord completes without another key, so
     * that the existing shortcuts, which start with the same modifiers, keep working.
     */
    private boolean trackChord(@NonNull KeyEvent event) {
        int keyCode = event.getKeyCode();
        boolean ctrlKey = isCtrlKey(keyCode);
        boolean altKey = isAltKey(keyCode);

        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() > 0) return false;

            if (ctrlKey) {
                mCtrlDown = true;
                if (mAltDown) mChordSeen = true;
            } else if (altKey) {
                mAltDown = true;
                if (mCtrlDown) mChordSeen = true;
            } else if (mCtrlDown && mAltDown) {
                // Another key was pressed, so the chord belongs to a shortcut or the terminal.
                mChordUsed = true;
            }
            return false;
        }

        if (event.getAction() != KeyEvent.ACTION_UP) return false;

        if (ctrlKey) {
            mCtrlDown = false;
        } else if (altKey) {
            mAltDown = false;
        } else if (mCtrlDown && mAltDown) {
            mChordUsed = true;
        }

        if (mChordSeen && !mCtrlDown && !mAltDown) {
            boolean show = !mChordUsed;
            resetChord();
            if (show) {
                showRoot();
                return true;
            }
        }
        return false;
    }

    /** @return Whether {@code event} is handled by the shown hint. */
    private boolean handleHintKey(@NonNull KeyEvent event) {
        // All keys are consumed while the hint is visible, including the key up events of the next chord.
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;

        mHandler.removeCallbacks(mHideRunnable);
        mHandler.postDelayed(mHideRunnable, HIDE_DELAY_MILLIS);

        String token = NavigationKeys.tokenOf(event);
        if (token == null) {
            hide();
            return true;
        }

        if (mPending.isEmpty()) {
            return handleRootKey(token);
        }
        return handleGroupKey(token);
    }

    private boolean handleRootKey(@NonNull String token) {
        if (NavigationKeymap.ID_LIST_BACK.equals(bindingOf(token))) {
            // `esc` closes the hint, like it leaves every other surface.
            hide();
            return true;
        }

        NavigationCommand direct = commandWithSequence(Collections.singletonList(token));
        if (direct != null) {
            run(direct);
            return true;
        }

        List<String> prefix = Collections.singletonList(token);
        if (hasCommandsWithPrefix(prefix)) {
            mPending.clear();
            mPending.add(token);
            showGroup(prefix);
            return true;
        }

        hide();
        return true;
    }

    private boolean handleGroupKey(@NonNull String token) {
        if (NavigationKeymap.ID_LIST_BACK.equals(bindingOf(token))) {
            // Esc goes back to the root of the hint, so that a group never traps the user.
            mPending.clear();
            showRoot();
            return true;
        }

        mPending.add(token);
        List<String> prefix = new ArrayList<>(mPending);

        NavigationCommand exact = commandWithSequence(prefix);
        if (exact != null) {
            run(exact);
            return true;
        }
        if (hasCommandsWithPrefix(prefix)) {
            showGroup(prefix);
            return true;
        }

        hide();
        return true;
    }

    private void run(@NonNull NavigationCommand command) {
        hide();
        if (command.isEnabled()) command.run();
    }

    /** Show the root level: the groups and the actions that a single key runs. */
    private void showRoot() {
        mCommands = NavigationCommandCatalog.build(mActivity);
        mPending.clear();

        Set<String> groups = new LinkedHashSet<>();
        List<KeyboardHintView.Row> directRows = new ArrayList<>();
        for (NavigationCommand command : mCommands) {
            // An action that cannot run right now must not be advertised, since picking its key would close
            // the hint without doing anything and would make the hint document keys that do not work.
            if (!command.isEnabled()) continue;
            List<String> sequence = leaderSequenceOf(command);
            if (sequence == null) continue;
            if (sequence.size() == 1) {
                directRows.add(new KeyboardHintView.Row(sequence.get(0), labelOf(command)));
            } else {
                groups.add(sequence.get(0));
            }
        }

        List<KeyboardHintView.Row> rows = new ArrayList<>();
        for (String group : groups) {
            rows.add(new KeyboardHintView.Row(group, groupLabel(group)));
        }
        rows.addAll(directRows);

        if (rows.isEmpty()) return;

        show(mActivity.getString(R.string.keyboard_navigation_hint_title), rows, null, null);
        mHandler.postDelayed(mHideRunnable, HIDE_DELAY_MILLIS);
    }

    /** Show the actions below {@code prefix}, like the sessions of {@code g}. */
    private void showGroup(@NonNull List<String> prefix) {
        List<KeyboardHintView.Row> rows = new ArrayList<>();
        for (NavigationCommand command : mCommands) {
            if (!command.isEnabled()) continue;
            List<String> sequence = leaderSequenceOf(command);
            if (sequence == null || sequence.size() <= prefix.size()) continue;
            if (!sequence.subList(0, prefix.size()).equals(prefix)) continue;

            StringBuilder keys = new StringBuilder(sequence.get(prefix.size()));
            for (int i = prefix.size() + 1; i < sequence.size(); i++) {
                keys.append(' ').append(sequence.get(i));
            }
            rows.add(new KeyboardHintView.Row(keys.toString(), labelOf(command)));
        }

        if (rows.isEmpty()) {
            hide();
            return;
        }

        String title = groupLabel(prefix.get(0));
        List<String> backSequence = mKeymap.sequenceFor(NavigationKeymap.ID_LIST_BACK);
        String backKeys = backSequence != null ? join(backSequence) : "esc";
        show(title, rows, backKeys, mActivity.getString(R.string.keyboard_navigation_hint_back));
        mHandler.postDelayed(mHideRunnable, HIDE_DELAY_MILLIS);
    }

    private void show(@Nullable String title, @NonNull List<KeyboardHintView.Row> rows,
                      @Nullable String backKeys, @Nullable String backLabel) {
        ensureHintView();
        if (mHintView == null) return;

        TerminalSession session = mActivity.getCurrentSession();
        mHintView.render(title, rows, backKeys, backLabel, session);
        RelativeLayout.LayoutParams layoutParams = (RelativeLayout.LayoutParams) mHintView.getLayoutParams();
        layoutParams.bottomMargin = TerminalDialogStyles.dp(mActivity, 16) + toolbarHeightPx();
        mHintView.setLayoutParams(layoutParams);
        mHintView.setVisibility(View.VISIBLE);
        mHintView.bringToFront();
        mVisible = true;
    }

    /** Hide the hint and forget the keys that were already pressed. */
    public void hide() {
        mHandler.removeCallbacks(mHideRunnable);
        mVisible = false;
        mPending.clear();
        mCommands = Collections.emptyList();
        if (mHintView != null) mHintView.setVisibility(View.GONE);
    }

    private void ensureHintView() {
        if (mHintView != null) return;

        RelativeLayout root = mActivity.findViewById(R.id.activity_termux_root_relative_layout);
        if (root == null) return;

        mHintView = new KeyboardHintView(mActivity);
        RelativeLayout.LayoutParams layoutParams = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        layoutParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        layoutParams.addRule(RelativeLayout.CENTER_HORIZONTAL);
        layoutParams.bottomMargin = TerminalDialogStyles.dp(mActivity, 16);
        root.addView(mHintView, layoutParams);
        mHintView.setVisibility(View.GONE);
    }

    /** @return The height of the extra keys toolbar, so that the hint is shown above it. */
    private int toolbarHeightPx() {
        View toolbar = mActivity.findViewById(R.id.terminal_toolbar_view_pager);
        if (toolbar == null || toolbar.getVisibility() != View.VISIBLE) return 0;
        return toolbar.getHeight();
    }

    @Nullable
    private List<String> leaderSequenceOf(@NonNull NavigationCommand command) {
        if (NavigationKeymap.isListId(command.getId())) return null;
        return mKeymap.sequenceFor(command.getId());
    }

    @Nullable
    private NavigationCommand commandWithSequence(@NonNull List<String> prefix) {
        for (NavigationCommand command : mCommands) {
            if (!command.isEnabled()) continue;
            List<String> sequence = leaderSequenceOf(command);
            if (sequence != null && sequence.equals(prefix)) return command;
        }
        return null;
    }

    private boolean hasCommandsWithPrefix(@NonNull List<String> prefix) {
        for (NavigationCommand command : mCommands) {
            if (!command.isEnabled()) continue;
            List<String> sequence = leaderSequenceOf(command);
            if (sequence == null || sequence.size() <= prefix.size()) continue;
            if (sequence.subList(0, prefix.size()).equals(prefix)) return true;
        }
        return false;
    }

    /** @return The binding of the action that the list surfaces use for the key, like {@code esc}. */
    @Nullable
    private String bindingOf(@NonNull String token) {
        for (String id : NavigationKeymap.listIds()) {
            List<String> sequence = mKeymap.sequenceFor(id);
            if (sequence != null && sequence.size() == 1 && sequence.get(0).equals(token)) return id;
        }
        return null;
    }

    @NonNull
    private String labelOf(@NonNull NavigationCommand command) {
        return mActivity.getString(command.getLabelRes());
    }

    @NonNull
    private String groupLabel(@NonNull String token) {
        switch (token) {
            case "g":
                return mActivity.getString(R.string.keyboard_navigation_group_sessions);
            case "w":
                return mActivity.getString(R.string.keyboard_navigation_group_panes);
            default:
                return mActivity.getString(R.string.keyboard_navigation_group_more);
        }
    }

    @NonNull
    private static String join(@NonNull List<String> tokens) {
        StringBuilder joined = new StringBuilder();
        for (String token : tokens) {
            if (joined.length() > 0) joined.append(' ');
            joined.append(token);
        }
        return joined.toString();
    }

    private static boolean isCtrlKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT;
    }

    private static boolean isAltKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_ALT_LEFT || keyCode == KeyEvent.KEYCODE_ALT_RIGHT;
    }

    private void resetChord() {
        mCtrlDown = false;
        mAltDown = false;
        mChordSeen = false;
        mChordUsed = false;
    }
}
