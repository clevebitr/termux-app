package com.termux.app.commands;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * 目的 — 把命令的快捷键（如 `Ctrl+Alt+F`）解析成可比较的按键组合，使快捷键既能显示也能真正触发命令。
 *
 * <p>行为 — {@link #matches} 判断一个按键事件是否与显示的快捷键等价：修饰键必须完全一致，主键按字母或按
 * 方向键名比较。{@link #normalize} 把用户输入（`ctrl+alt+f`、`C-A-F`）整理成同一形式，使设置搜索与命令面板
 * 的过滤能按快捷键命中。</p>
 *
 * <p>约束 — 只支持 Ctrl、Alt、Shift 三个修饰键与单主键；显示文本与解析结果来自同一份声明，因此不会出现
 * 「面板写着某个快捷键、实际按下去却是别的动作」的情况。</p>
 */
public final class ShellCommandShortcut {

    private static final String KEY_CTRL = "ctrl";
    private static final String KEY_ALT = "alt";
    private static final String KEY_SHIFT = "shift";

    private ShellCommandShortcut() {
    }

    /**
     * 目的 — 保存一次解析的结果，使按键热路径不必为每个事件重新拆分快捷键文本。
     *
     * <p>行为 — 修饰键按位保存；字符快捷键同时保存小写字符与对应的物理键码回退，命名键保存键码。</p>
     *
     * <p>约束 — 只由 {@link ShellCommandShortcut#parse(String)} 创建，匹配规则必须与原有文本解析保持一致。</p>
     */
    static final class Parsed {
        private final boolean mCtrl;
        private final boolean mAlt;
        private final boolean mShift;
        /** The lower case character of a character shortcut, or {@code 0} for a named key. */
        private final char mKeyChar;
        /** The key code of a named key, or the fallback key code of a character shortcut. */
        private final int mKeyCode;

        private Parsed(boolean ctrl, boolean alt, boolean shift, char keyChar, int keyCode) {
            mCtrl = ctrl;
            mAlt = alt;
            mShift = shift;
            mKeyChar = keyChar;
            mKeyCode = keyCode;
        }

        boolean ctrl() {
            return mCtrl;
        }

        boolean alt() {
            return mAlt;
        }

        boolean shift() {
            return mShift;
        }

        char keyChar() {
            return mKeyChar;
        }

        int keyCode() {
            return mKeyCode;
        }

        boolean matches(int keyCode, int unicodeChar, boolean ctrlPressed, boolean altPressed, boolean shiftPressed) {
            if (ctrlPressed != mCtrl || altPressed != mAlt || shiftPressed != mShift) return false;
            if (mKeyChar != 0 && unicodeChar != 0
                && Character.toLowerCase((char) unicodeChar) == mKeyChar) return true;
            return keyCode == mKeyCode;
        }
    }

    /**
     * Parse {@code shortcut} once, so that hot key handling can compare the result instead of splitting the text
     * for every key event.
     *
     * @return The parsed shortcut, or {@code null} if it cannot be parsed, which never matches.
     */
    @Nullable
    static Parsed parse(@Nullable String shortcut) {
        if (shortcut == null || shortcut.isEmpty()) return null;

        boolean ctrl = false, alt = false, shift = false;
        int expectedKeyCode = KeyEvent.KEYCODE_UNKNOWN;
        char keyChar = 0;

        for (String rawPart : shortcut.split("\\+")) {
            String part = rawPart.trim().toLowerCase(Locale.ROOT);
            if (part.isEmpty()) return null;
            if (KEY_CTRL.equals(part)) ctrl = true;
            else if (KEY_ALT.equals(part)) alt = true;
            else if (KEY_SHIFT.equals(part)) shift = true;
            else if (part.length() == 1) keyChar = part.charAt(0);
            else expectedKeyCode = keyCodeOf(part);
        }

        if (keyChar == 0 && expectedKeyCode == KeyEvent.KEYCODE_UNKNOWN) return null;
        if (keyChar != 0) return new Parsed(ctrl, alt, shift, keyChar, keyCodeOfCharacter(keyChar));
        return new Parsed(ctrl, alt, shift, (char) 0, expectedKeyCode);
    }

    /**
     * @return Whether {@code event} presses exactly the combination of {@code shortcut}, like {@code Ctrl+Alt+F}.
     *         A shortcut that cannot be parsed never matches, so a wrong label cannot take a key from the terminal.
     */
    public static boolean matches(@Nullable String shortcut, @NonNull KeyEvent event) {
        if (shortcut == null || shortcut.isEmpty()) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
        return matches(shortcut, event.getKeyCode(), event.getUnicodeChar(0),
            event.isCtrlPressed(), event.isAltPressed(), event.isShiftPressed());
    }

    /**
     * The platform independent part of {@link #matches}, so that the parsing can be tested without a key event.
     *
     * @param unicodeChar The character of the key without modifiers, or {@code 0} for a key that is not one.
     */
    static boolean matches(@Nullable String shortcut, int keyCode, int unicodeChar,
                           boolean ctrlPressed, boolean altPressed, boolean shiftPressed) {
        Parsed parsed = parse(shortcut);
        return parsed != null && parsed.matches(keyCode, unicodeChar, ctrlPressed, altPressed, shiftPressed);
    }

    /**
     * @return The normalized form of {@code shortcut}, like {@code ctrl+alt+f}, with the modifiers in a fixed order,
     *         or the trimmed lower case value when it cannot be parsed.
     */
    @NonNull
    public static String normalize(@Nullable String shortcut) {
        if (shortcut == null) return "";

        boolean ctrl = false, alt = false, shift = false;
        String key = null;
        for (String rawPart : shortcut.split("\\+")) {
            String part = rawPart.trim().toLowerCase(Locale.ROOT);
            if (part.isEmpty()) continue;
            if (KEY_CTRL.equals(part)) ctrl = true;
            else if (KEY_ALT.equals(part)) alt = true;
            else if (KEY_SHIFT.equals(part)) shift = true;
            else key = part;
        }
        if (key == null) return shortcut.trim().toLowerCase(Locale.ROOT);

        StringBuilder normalized = new StringBuilder();
        if (ctrl) normalized.append(KEY_CTRL).append('+');
        if (alt) normalized.append(KEY_ALT).append('+');
        if (shift) normalized.append(KEY_SHIFT).append('+');
        return normalized.append(key).toString();
    }

    /**
     * @return The key code of the letter or digit {@code character}, or {@link KeyEvent#KEYCODE_UNKNOWN} if it is
     *         not one, so that a letter shortcut can match the physical key when the keyboard reports no character.
     */
    private static int keyCodeOfCharacter(char character) {
        if (character >= 'a' && character <= 'z')
            return KeyEvent.KEYCODE_A + (character - 'a');
        if (character >= '0' && character <= '9')
            return KeyEvent.KEYCODE_0 + (character - '0');
        return KeyEvent.KEYCODE_UNKNOWN;
    }

    /** @return The key code of a named key, like {@code up} or {@code pgup}, or {@link KeyEvent#KEYCODE_UNKNOWN}. */
    private static int keyCodeOf(@NonNull String name) {
        switch (name) {
            case "up": return KeyEvent.KEYCODE_DPAD_UP;
            case "down": return KeyEvent.KEYCODE_DPAD_DOWN;
            case "left": return KeyEvent.KEYCODE_DPAD_LEFT;
            case "right": return KeyEvent.KEYCODE_DPAD_RIGHT;
            case "enter": return KeyEvent.KEYCODE_ENTER;
            case "tab": return KeyEvent.KEYCODE_TAB;
            case "space": return KeyEvent.KEYCODE_SPACE;
            case "esc":
            case "escape": return KeyEvent.KEYCODE_ESCAPE;
            case "pgup":
            case "pageup": return KeyEvent.KEYCODE_PAGE_UP;
            case "pgdn":
            case "pagedown": return KeyEvent.KEYCODE_PAGE_DOWN;
            case "home": return KeyEvent.KEYCODE_MOVE_HOME;
            case "end": return KeyEvent.KEYCODE_MOVE_END;
            default: return KeyEvent.KEYCODE_UNKNOWN;
        }
    }
}
