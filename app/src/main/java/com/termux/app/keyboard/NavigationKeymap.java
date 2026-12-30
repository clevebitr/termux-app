package com.termux.app.keyboard;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.core.config.ConfigSnapshot;
import com.termux.app.core.config.PropertyKeys;
import com.termux.shared.data.DataUtils;
import com.termux.shared.logger.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * 目的 — 作为前导键导航与列表内 vim 导航的唯一键位来源，使提示浮层、按键处理与用户配置读取同一份映射。
 *
 * <p>行为 — 从 `keyboard-navigation-keys` 属性解析「动作 id = 按键序列」的映射，序列由空格分隔，如
 * {@code new-session=g t}；单键序列（如 {@code palette=p}）在前导键之后直接执行。未列出的动作使用默认值，
 * 写成 {@code search=} 则取消该绑定。无法解析的序列、未知 id 与重复序列会记录警告并忽略。列表内的导航动作
 * （{@code list-*}）由 {@link Matcher} 在对应视图获得焦点时匹配，不出现在提示浮层中。</p>
 *
 * <p>约束 — 前导键固定为 Control+Alt，序列中的普通按键区分大小写；调用方只能通过 {@link #parse} 构建，不要
 * 在别处另写一份解析。属性值只从 `termux.properties` 读取，不写入偏好存储。</p>
 */
public final class NavigationKeymap {

    private static final String LOG_TAG = "NavigationKeymap";

    /** The id of the command that opens the command palette. */
    public static final String ID_COMMAND_PALETTE = "command-palette";
    /** The id of the command that shows the terminal search bar. */
    public static final String ID_SEARCH = "search";
    /** The id of the command that opens the help. */
    public static final String ID_HELP = "help";
    /** The id of the command that opens the recent notifications. */
    public static final String ID_RECENT_NOTIFICATIONS = "recent-notifications";
    /** The id of the command that opens the settings. */
    public static final String ID_SETTINGS = "settings";
    /** The id of the command that opens the sessions drawer. */
    public static final String ID_SESSIONS_DRAWER = "sessions-drawer";
    /** The id of the command that creates a session without a name. */
    public static final String ID_NEW_SESSION = "new-session";
    /** The id of the command that asks for a name and creates a session. */
    public static final String ID_NEW_NAMED_SESSION = "new-named-session";
    /** The id of the command that shows the previous session. */
    public static final String ID_PREVIOUS_SESSION = "previous-session";
    /** The id of the command that shows the next session. */
    public static final String ID_NEXT_SESSION = "next-session";
    /** The id of the command that closes the current session. */
    public static final String ID_CLOSE_SESSION = "close-session";
    /** The id of the command that renames the current session. */
    public static final String ID_RENAME_SESSION = "rename-session";
    /** The id of the command that splits the screen vertically. */
    public static final String ID_SPLIT_VERTICAL = "split-vertical";
    /** The id of the command that splits the screen horizontally. */
    public static final String ID_SPLIT_HORIZONTAL = "split-horizontal";
    /** The id of the command that closes the split screen. */
    public static final String ID_SPLIT_CLOSE = "split-close";
    /** The id of the command that swaps the sessions of the two panes. */
    public static final String ID_SWAP_PANES = "swap-panes";
    /** The id of the command that focuses the left pane. */
    public static final String ID_PANE_LEFT = "pane-left";
    /** The id of the command that focuses the right pane. */
    public static final String ID_PANE_RIGHT = "pane-right";
    /** The id of the command that focuses the upper pane. */
    public static final String ID_PANE_UP = "pane-up";
    /** The id of the command that focuses the lower pane. */
    public static final String ID_PANE_DOWN = "pane-down";

    /** The id of the list action that moves the selection down. */
    public static final String ID_LIST_DOWN = "list-down";
    /** The id of the list action that moves the selection up. */
    public static final String ID_LIST_UP = "list-up";
    /** The id of the list action that selects the first item. */
    public static final String ID_LIST_TOP = "list-top";
    /** The id of the list action that selects the last item. */
    public static final String ID_LIST_BOTTOM = "list-bottom";
    /** The id of the list action that opens the selected item. */
    public static final String ID_LIST_OPEN = "list-open";
    /** The id of the list action that closes the selected item, where the surface supports it. */
    public static final String ID_LIST_CLOSE = "list-close";
    /** The id of the list action that renames the selected item, where the surface supports it. */
    public static final String ID_LIST_RENAME = "list-rename";
    /** The id of the list action that leaves the surface. */
    public static final String ID_LIST_BACK = "list-back";
    /** The id of the list action that moves the selection down by a page. */
    public static final String ID_LIST_PAGE_DOWN = "list-page-down";
    /** The id of the list action that moves the selection up by a page. */
    public static final String ID_LIST_PAGE_UP = "list-page-up";

    /** The list actions, which are matched by the surfaces instead of the hint overlay. */
    private static final List<String> LIST_IDS = Collections.unmodifiableList(Arrays.asList(
        ID_LIST_DOWN, ID_LIST_UP, ID_LIST_TOP, ID_LIST_BOTTOM, ID_LIST_OPEN, ID_LIST_CLOSE,
        ID_LIST_RENAME, ID_LIST_BACK, ID_LIST_PAGE_DOWN, ID_LIST_PAGE_UP));

    /** The default bindings, which are the vim-like keys that the hint overlay documents. */
    public static final String DEFAULT = ID_COMMAND_PALETTE + "=p,"
        + ID_SEARCH + "=/,"
        + ID_HELP + "=?,"
        + ID_RECENT_NOTIFICATIONS + "=n,"
        + ID_SETTINGS + "=s,"
        + ID_SESSIONS_DRAWER + "=g d,"
        + ID_NEW_SESSION + "=g t,"
        + ID_NEW_NAMED_SESSION + "=g n,"
        + ID_PREVIOUS_SESSION + "=g [,"
        + ID_NEXT_SESSION + "=g ],"
        + ID_CLOSE_SESSION + "=g x,"
        + ID_RENAME_SESSION + "=g r,"
        + ID_SPLIT_VERTICAL + "=w v,"
        + ID_SPLIT_HORIZONTAL + "=w s,"
        + ID_SPLIT_CLOSE + "=w c,"
        + ID_SWAP_PANES + "=w o,"
        + ID_PANE_LEFT + "=w h,"
        + ID_PANE_RIGHT + "=w l,"
        + ID_PANE_UP + "=w k,"
        + ID_PANE_DOWN + "=w j,"
        + ID_LIST_DOWN + "=j,"
        + ID_LIST_UP + "=k,"
        + ID_LIST_TOP + "=g g,"
        + ID_LIST_BOTTOM + "=G,"
        + ID_LIST_OPEN + "=enter,"
        + ID_LIST_CLOSE + "=d,"
        + ID_LIST_RENAME + "=r,"
        + ID_LIST_BACK + "=esc,"
        + ID_LIST_PAGE_DOWN + "=ctrl+d,"
        + ID_LIST_PAGE_UP + "=ctrl+u";

    /** The longest sequence that is accepted, so that a typo cannot create an unusable binding. */
    private static final int MAX_SEQUENCE_LENGTH = 4;

    @NonNull
    private final Map<String, List<String>> mSequences;

    private NavigationKeymap(@NonNull Map<String, List<String>> sequences) {
        mSequences = sequences;
    }

    /** @return The default bindings. */
    @NonNull
    public static NavigationKeymap defaults() {
        return parseValue(DEFAULT);
    }

    /** @return The bindings of the `keyboard-navigation-keys` property of {@code properties}. */
    @NonNull
    public static NavigationKeymap parse(@Nullable Properties properties) {
        return parseSnapshot(ConfigSnapshot.from(properties));
    }

    /** @return The bindings of the `keyboard-navigation-keys` property in the snapshot. */
    @NonNull
    public static NavigationKeymap parseSnapshot(@Nullable ConfigSnapshot snapshot) {
        String value = snapshot != null ? snapshot.getString(PropertyKeys.KEYBOARD_NAVIGATION_KEYS, null) : null;
        return DataUtils.isNullOrEmpty(value) ? defaults() : parseValue(value);
    }

    /** @return The bindings of the {@code value} of the property. */
    @NonNull
    static NavigationKeymap parseValue(@Nullable String value) {
        Map<String, List<String>> sequences = new LinkedHashMap<>();
        readInto(sequences, DEFAULT);
        readInto(sequences, value);
        return new NavigationKeymap(Collections.unmodifiableMap(sequences));
    }

    /** Read the `id=sequence` entries of {@code value} into {@code out}, overriding earlier entries. */
    private static void readInto(@NonNull Map<String, List<String>> out, @Nullable String value) {
        if (DataUtils.isNullOrEmpty(value)) return;

        for (String entry : value.split(",")) {
            int separator = entry.indexOf('=');
            if (separator <= 0) {
                Logger.logWarn(LOG_TAG, "Ignoring \"" + entry.trim() + "\", the entries of the \""
                    + PropertyKeys.KEYBOARD_NAVIGATION_KEYS + "\" property must be \"id=sequence\" pairs");
                continue;
            }

            String id = entry.substring(0, separator).trim().toLowerCase(Locale.ROOT);
            String sequence = entry.substring(separator + 1).trim();

            if (!isKnownId(id)) {
                Logger.logWarn(LOG_TAG, "Ignoring the binding of the unknown navigation id \"" + id
                    + "\" of the \"" + PropertyKeys.KEYBOARD_NAVIGATION_KEYS + "\" property");
                continue;
            }

            List<String> tokens = NavigationKeys.normalizeSequence(sequence);
            if (tokens == null) {
                if (sequence.isEmpty()) {
                    // An empty sequence removes the binding of the action.
                    out.remove(id);
                } else {
                    Logger.logWarn(LOG_TAG, "Ignoring the invalid sequence \"" + sequence + "\" of the \""
                        + id + "\" navigation action");
                }
                continue;
            }
            if (tokens.size() > MAX_SEQUENCE_LENGTH) {
                Logger.logWarn(LOG_TAG, "Ignoring the sequence \"" + sequence + "\" of the \"" + id
                    + "\" navigation action, more than " + MAX_SEQUENCE_LENGTH + " keys are not supported");
                continue;
            }
            if (isSequenceUsed(out, id, tokens)) {
                Logger.logWarn(LOG_TAG, "Ignoring the sequence \"" + sequence + "\" of the \"" + id
                    + "\" navigation action, another action already uses it");
                continue;
            }

            out.put(id, tokens);
        }
    }

    /** @return Whether {@code tokens} is already bound to an action other than {@code id}. */
    private static boolean isSequenceUsed(@NonNull Map<String, List<String>> sequences, @NonNull String id,
                                          @NonNull List<String> tokens) {
        for (Map.Entry<String, List<String>> entry : sequences.entrySet()) {
            if (entry.getKey().equals(id)) continue;
            if (entry.getValue().equals(tokens)) return true;
        }
        return false;
    }

    /** @return Whether {@code id} is a navigation action, so that a typo does not silently do nothing. */
    public static boolean isKnownId(@Nullable String id) {
        if (id == null) return false;
        switch (id) {
            case ID_COMMAND_PALETTE:
            case ID_SEARCH:
            case ID_HELP:
            case ID_RECENT_NOTIFICATIONS:
            case ID_SETTINGS:
            case ID_SESSIONS_DRAWER:
            case ID_NEW_SESSION:
            case ID_NEW_NAMED_SESSION:
            case ID_PREVIOUS_SESSION:
            case ID_NEXT_SESSION:
            case ID_CLOSE_SESSION:
            case ID_RENAME_SESSION:
            case ID_SPLIT_VERTICAL:
            case ID_SPLIT_HORIZONTAL:
            case ID_SPLIT_CLOSE:
            case ID_SWAP_PANES:
            case ID_PANE_LEFT:
            case ID_PANE_RIGHT:
            case ID_PANE_UP:
            case ID_PANE_DOWN:
            case ID_LIST_DOWN:
            case ID_LIST_UP:
            case ID_LIST_TOP:
            case ID_LIST_BOTTOM:
            case ID_LIST_OPEN:
            case ID_LIST_CLOSE:
            case ID_LIST_RENAME:
            case ID_LIST_BACK:
            case ID_LIST_PAGE_DOWN:
            case ID_LIST_PAGE_UP:
                return true;
            default:
                return false;
        }
    }

    /** @return The list actions, which are matched by lists and dialogs instead of the hint overlay. */
    @NonNull
    public static List<String> listIds() {
        return LIST_IDS;
    }

    /** @return Whether {@code id} is a list action. */
    public static boolean isListId(@Nullable String id) {
        return id != null && LIST_IDS.contains(id);
    }

    /** @return The tokens of {@code id}, or {@code null} if the action has no binding. */
    @Nullable
    public List<String> sequenceFor(@Nullable String id) {
        return id == null ? null : mSequences.get(id.toLowerCase(Locale.ROOT));
    }

    /** @return The ids that have a binding, in the order of the defaults, with the configured ones appended. */
    @NonNull
    public Set<String> ids() {
        return mSequences.keySet();
    }

    /**
     * @param prefix The tokens that were already pressed after the leader.
     * @return The ids whose sequence starts with {@code prefix}, in the order of the defaults.
     */
    @NonNull
    public List<String> idsWithPrefix(@NonNull List<String> prefix) {
        List<String> ids = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : mSequences.entrySet()) {
            List<String> tokens = entry.getValue();
            if (tokens.size() < prefix.size()) continue;
            if (tokens.subList(0, prefix.size()).equals(prefix)) ids.add(entry.getKey());
        }
        return ids;
    }

    /**
     * A matcher for the keys of one surface, like the session list or the command palette.
     *
     * <p>The matcher keeps the tokens of a sequence that is not complete yet, like the first {@code g} of
     * {@code g g}, and forgets them after {@link #SEQUENCE_TIMEOUT_MILLIS} so that a stray key does not make the
     * next one a sequence. Only the actions that the surface passes to the constructor are matched.</p>
     */
    public static final class Matcher {

        /** How long an incomplete sequence is remembered. */
        private static final long SEQUENCE_TIMEOUT_MILLIS = 1200;

        @NonNull
        private final NavigationKeymap mKeymap;
        @NonNull
        private final List<String> mIds;
        @NonNull
        private final List<String> mPending = new ArrayList<>();
        private long mLastKeyAtMillis;

        public Matcher(@NonNull NavigationKeymap keymap, @NonNull List<String> ids) {
            mKeymap = keymap;
            mIds = ids;
        }

        /**
         * @return The action of the sequence that {@code event} completes, or {@code null} if the event is not
         *         part of one, in which case the caller must leave the event to the view.
         */
        @Nullable
        public String onKeyEvent(@NonNull KeyEvent event) {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return null;
            return onToken(NavigationKeys.tokenOf(event));
        }

        /**
         * The platform independent part of {@link #onKeyEvent(KeyEvent)}, so that the matching of a sequence
         * can be tested without a key event.
         */
        @Nullable
        String onToken(@Nullable String token) {
            if (token == null) {
                mPending.clear();
                return null;
            }

            long now = System.currentTimeMillis();
            if (now - mLastKeyAtMillis > SEQUENCE_TIMEOUT_MILLIS) mPending.clear();
            mLastKeyAtMillis = now;
            mPending.add(token);

            String matched = null;
            boolean isPrefix = false;
            for (String id : mIds) {
                List<String> sequence = mKeymap.sequenceFor(id);
                if (sequence == null || sequence.size() < mPending.size()) continue;
                if (!sequence.subList(0, mPending.size()).equals(mPending)) continue;

                if (sequence.size() == mPending.size()) matched = id;
                else isPrefix = true;
            }

            if (matched != null) {
                mPending.clear();
                return matched;
            }
            if (!isPrefix) mPending.clear();
            return null;
        }

        /** Forget an incomplete sequence, like when the surface loses the focus. */
        public void reset() {
            mPending.clear();
        }
    }
}
