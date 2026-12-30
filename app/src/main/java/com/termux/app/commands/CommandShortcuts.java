package com.termux.app.commands;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.core.config.ConfigSnapshot;
import com.termux.app.core.config.PropertyKeys;
import com.termux.app.ext.menu.TerminalMenuAction;
import com.termux.shared.data.DataUtils;
import com.termux.shared.logger.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * 目的 — 作为命令面板与终端按键处理的唯一快捷键来源，使面板上显示的组合键与实际按键行为不会漂移。
 *
 * <p>行为 — 从 `command-shortcuts` 属性解析「命令 id = 快捷键」的映射，例如
 * {@code search=Ctrl+Alt+F,palette=Ctrl+Shift+P}；未列出的命令使用默认值，写成 {@code search=} 则取消该命令的
 * 快捷键。解析失败或未知的命令 id 会记录警告并忽略，不会让应用启动失败。{@link #shortcutFor} 供面板显示标签，
 * {@link #matches} 与 {@link #commandIdFor} 供按键分发判断，均读取同一份映射。</p>
 *
 * <p>约束 — 快捷键文本必须能被 {@link ShellCommandShortcut} 解析（修饰键 + 主键，如 `Ctrl+Alt+F`），无法解析的
 * 文本永不匹配；调用方只能通过 {@link #parse} 构建，不要在别处另写一份解析。</p>
 */
public final class CommandShortcuts {

    private static final String LOG_TAG = "CommandShortcuts";

    /** The id of the command that opens the palette itself, which is also the id of its menu action. */
    public static final String ID_PALETTE = TerminalMenuAction.COMMAND_PALETTE.getId();

    /** The shortcut that the palette shows and takes by default, as `id=shortcut` entries. */
    public static final String DEFAULT = ID_PALETTE + "=Ctrl+Shift+P,"
        + TerminalMenuAction.SEARCH.getId() + "=Ctrl+Alt+F,"
        + ShellCommandCatalog.ID_TOGGLE_KEYBOARD + "=Ctrl+Alt+K,"
        + ShellCommandCatalog.ID_NEW_SESSION + "=Ctrl+Alt+C,"
        + ShellCommandCatalog.ID_PREVIOUS_SESSION + "=Ctrl+Alt+P,"
        + ShellCommandCatalog.ID_NEXT_SESSION + "=Ctrl+Alt+N";

    @NonNull
    private final Map<String, String> mShortcuts;

    /** The parsed shortcuts by lower case command id, so key dispatch never parses the text again. */
    @NonNull
    private final Map<String, ShellCommandShortcut.Parsed> mParsedShortcuts;

    /** The command id of each character shortcut by modifiers and lower case character. */
    @NonNull
    private final Map<Integer, String> mCommandIdByUnicodeChar;

    /** The command id of each key code shortcut by modifiers and key code. */
    @NonNull
    private final Map<Integer, String> mCommandIdByKeyCode;

    private CommandShortcuts(@NonNull Map<String, String> shortcuts) {
        mShortcuts = shortcuts;

        Map<String, ShellCommandShortcut.Parsed> parsed = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : shortcuts.entrySet()) {
            ShellCommandShortcut.Parsed shortcut = ShellCommandShortcut.parse(entry.getValue());
            if (shortcut != null) parsed.put(entry.getKey(), shortcut);
        }
        mParsedShortcuts = Collections.unmodifiableMap(parsed);

        // The insertion order is the priority when two commands share a shortcut: the fixed commands in the order
        // that the activity used to check them, then the terminal menu actions in the order of the menu.
        Map<Integer, String> byUnicodeChar = new HashMap<>();
        Map<Integer, String> byKeyCode = new HashMap<>();
        for (String id : priorityIds()) {
            ShellCommandShortcut.Parsed shortcut = parsed.get(id);
            if (shortcut == null) continue;
            if (shortcut.keyChar() != 0) {
                byUnicodeChar.putIfAbsent(indexKey(shortcut.ctrl(), shortcut.alt(), shortcut.shift(),
                    shortcut.keyChar()), id);
                // Some keyboards report no character while a modifier is held, so the letter or digit key is
                // indexed as the fallback of the character.
                if (shortcut.keyCode() != KeyEvent.KEYCODE_UNKNOWN)
                    byKeyCode.putIfAbsent(indexKey(shortcut.ctrl(), shortcut.alt(), shortcut.shift(),
                        shortcut.keyCode()), id);
            } else {
                byKeyCode.putIfAbsent(indexKey(shortcut.ctrl(), shortcut.alt(), shortcut.shift(),
                    shortcut.keyCode()), id);
            }
        }
        mCommandIdByUnicodeChar = Collections.unmodifiableMap(byUnicodeChar);
        mCommandIdByKeyCode = Collections.unmodifiableMap(byKeyCode);
    }

    /** @return The command ids in the order that resolves a shortcut shared by several commands. */
    @NonNull
    private static List<String> priorityIds() {
        List<String> ids = new ArrayList<>();
        ids.add(ID_PALETTE);
        ids.add(ShellCommandCatalog.ID_TOGGLE_KEYBOARD);
        ids.add(ShellCommandCatalog.ID_NEW_SESSION);
        ids.add(ShellCommandCatalog.ID_NEW_NAMED_SESSION);
        ids.add(ShellCommandCatalog.ID_PREVIOUS_SESSION);
        ids.add(ShellCommandCatalog.ID_NEXT_SESSION);
        for (TerminalMenuAction action : TerminalMenuAction.values()) ids.add(action.getId());
        return ids;
    }

    /** Pack the three modifier bits and a character or key code, both of which fit in 16 bits, into one key. */
    private static int indexKey(boolean ctrl, boolean alt, boolean shift, int key) {
        int modifiers = (ctrl ? 1 : 0) | (alt ? 2 : 0) | (shift ? 4 : 0);
        return (modifiers << 16) | (key & 0xffff);
    }

    /** @return The default shortcuts, which are the combinations that the terminal view client always took. */
    @NonNull
    public static CommandShortcuts defaults() {
        return parseValue(DEFAULT);
    }

    /** @return The shortcuts of the {@code properties} of the `termux.properties` file. */
    @NonNull
    public static CommandShortcuts parse(@Nullable Properties properties) {
        return parseSnapshot(ConfigSnapshot.from(properties));
    }

    /** @return The bindings of the `command-shortcuts` property in the snapshot. */
    @NonNull
    public static CommandShortcuts parseSnapshot(@Nullable ConfigSnapshot snapshot) {
        String value = snapshot != null ? snapshot.getString(PropertyKeys.COMMAND_SHORTCUTS, null) : null;
        return DataUtils.isNullOrEmpty(value) ? defaults() : parseValue(value);
    }

    /** @return The shortcuts of the {@code value} of the `command-shortcuts` property. */
    @NonNull
    static CommandShortcuts parseValue(@Nullable String value) {
        // The defaults are the starting point, so that a configuration only has to list what it changes.
        Map<String, String> shortcuts = new LinkedHashMap<>();
        readInto(shortcuts, DEFAULT);

        Map<String, String> parsed = new LinkedHashMap<>();
        if (readInto(parsed, value)) shortcuts.putAll(parsed);

        return new CommandShortcuts(Collections.unmodifiableMap(shortcuts));
    }

    /**
     * Read the `id=shortcut` entries of {@code value} into {@code out}.
     *
     * @return Whether at least one valid entry was read.
     */
    private static boolean readInto(@NonNull Map<String, String> out, @Nullable String value) {
        if (DataUtils.isNullOrEmpty(value)) return false;

        boolean readAny = false;
        for (String entry : value.split(",")) {
            int separator = entry.indexOf('=');
            if (separator <= 0) {
                Logger.logWarn(LOG_TAG, "Ignoring \"" + entry.trim() + "\", the entries of the \""
                    + PropertyKeys.COMMAND_SHORTCUTS + "\" property must be \"id=shortcut\" pairs");
                continue;
            }

            String id = entry.substring(0, separator).trim().toLowerCase(java.util.Locale.ROOT);
            String shortcut = entry.substring(separator + 1).trim();
            if (!isKnownId(id)) {
                Logger.logWarn(LOG_TAG, "Ignoring the shortcut of the unknown command id \"" + id
                    + "\" of the \"" + PropertyKeys.COMMAND_SHORTCUTS + "\" property");
                continue;
            }

            out.put(id, shortcut);
            readAny = true;
        }
        return readAny;
    }

    /**
     * @return The shortcut that is shown and taken for the command, or {@code null} if it has none, either
     *         because none is configured or because the entry disabled it with an empty value.
     */
    @Nullable
    public String shortcutFor(@Nullable String commandId) {
        if (commandId == null) return null;
        String shortcut = mShortcuts.get(commandId.toLowerCase(java.util.Locale.ROOT));
        return DataUtils.isNullOrEmpty(shortcut) ? null : shortcut;
    }

    /** @return Whether {@code event} is the shortcut of the command, so that the caller can run it. */
    public boolean matches(@Nullable String commandId, @NonNull KeyEvent event) {
        if (commandId == null) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
        // Command ids are lower case constants, so the direct lookup avoids lower casing on the hot path while
        // still keeping the case insensitive behaviour of `shortcutFor`.
        ShellCommandShortcut.Parsed shortcut = mParsedShortcuts.get(commandId);
        if (shortcut == null) shortcut = mParsedShortcuts.get(commandId.toLowerCase(java.util.Locale.ROOT));
        if (shortcut == null) return false;
        return shortcut.matches(event.getKeyCode(), event.getUnicodeChar(0),
            event.isCtrlPressed(), event.isAltPressed(), event.isShiftPressed());
    }

    /**
     * @return The command whose shortcut is {@code event}, or {@code null} if no command takes it. Only an
     *         {@link KeyEvent#ACTION_DOWN} event can match, so that the key up does not run the command twice.
     */
    @Nullable
    public String commandIdFor(@NonNull KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) return null;
        return commandIdFor(event.getKeyCode(), event.getUnicodeChar(0),
            event.isCtrlPressed(), event.isAltPressed(), event.isShiftPressed());
    }

    /**
     * The platform independent part of {@link #commandIdFor(KeyEvent)}, so that the dispatch can be tested
     * without a key event.
     *
     * <p>The character is looked up before the key code, since a shortcut describes the character and not the
     * physical key, and the key code is only the fallback for keyboards that report no character with a modifier.</p>
     */
    @Nullable
    String commandIdFor(int keyCode, int unicodeChar, boolean ctrl, boolean alt, boolean shift) {
        if (unicodeChar != 0) {
            String commandId = mCommandIdByUnicodeChar.get(
                indexKey(ctrl, alt, shift, Character.toLowerCase((char) unicodeChar)));
            if (commandId != null) return commandId;
        }
        return mCommandIdByKeyCode.get(indexKey(ctrl, alt, shift, keyCode));
    }

    /** @return Whether {@code id} belongs to a known command, so that a typo does not silently do nothing. */
    public static boolean isKnownId(@Nullable String id) {
        if (id == null) return false;
        if (ShellCommandCatalog.ID_NEW_NAMED_SESSION.equals(id)
            || ShellCommandCatalog.ID_TOGGLE_KEYBOARD.equals(id)
            || ShellCommandCatalog.ID_PREVIOUS_SESSION.equals(id)
            || ShellCommandCatalog.ID_NEXT_SESSION.equals(id)
            || ShellCommandCatalog.ID_NEW_SESSION.equals(id)) return true;
        return TerminalMenuAction.valueOfId(id) != null;
    }
}
