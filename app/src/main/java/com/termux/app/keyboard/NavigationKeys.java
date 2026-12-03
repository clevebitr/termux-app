package com.termux.app.keyboard;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 目的 — 把按键事件与配置里的按键记号统一成同一种文本，使键位表能够解析、比较，并在单元测试中脱离按键事件验证。
 *
 * <p>行为 — 事件的记号由一个或多个修饰键前缀与一个主键组成，例如 {@code ctrl+d}、{@code g}、{@code G}、{@code ?}、
 * {@code enter}。字母与符号区分大小写，因为 {@code g} 与 {@code G} 在 vim 中是两个不同动作；带 Control 或 Alt 的
 * 字母按键从键码取名，因为此时按键的 Unicode 值已变成控制字符。无法归类的按键返回 {@code null}。</p>
 *
 * <p>约束 — 只把按键转换为记号，不判断某个动作是否可用；修饰键顺序固定为 Control、Alt、Shift，配置解析与按键匹配
 * 都依赖这一形式，调用方不得自行拼接。</p>
 */
public final class NavigationKeys {

    /** The prefix of the Control modifier in a key token. */
    public static final String CTRL = "ctrl";
    /** The prefix of the Alt modifier in a key token. */
    public static final String ALT = "alt";
    /** The prefix of the Shift modifier in a key token. */
    public static final String SHIFT = "shift";

    private NavigationKeys() {
    }

    /**
     * @return The token of {@code event}, like {@code ctrl+d} or {@code G}, or {@code null} if the key has no
     *         representation, like a media key or a key that only produces a dead character.
     */
    @Nullable
    public static String tokenOf(@NonNull KeyEvent event) {
        return tokenOf(event.getKeyCode(), event.getUnicodeChar(event.getMetaState()),
            event.getUnicodeChar(0), event.isCtrlPressed(), event.isAltPressed(), event.isShiftPressed());
    }

    /** The platform independent part of {@link #tokenOf(KeyEvent)}, so that the conversion can be tested. */
    @Nullable
    static String tokenOf(int keyCode, int character, int baseCharacter, boolean ctrlPressed,
                          boolean altPressed, boolean shiftPressed) {
        StringBuilder token = new StringBuilder();
        if (ctrlPressed) token.append(CTRL).append('+');
        if (altPressed) token.append(ALT).append('+');

        String named = namedKey(keyCode);
        if (named != null) {
            if (shiftPressed) token.append(SHIFT).append('+');
            return token.append(named).toString();
        }

        // Control and Alt turn the character of a letter into a control character, so the key code is used.
        if (ctrlPressed || altPressed) {
            Character letter = letterOf(keyCode);
            if (letter == null) return null;
            return token.append(letter).toString();
        }

        char value = character != 0 ? (char) character : (char) baseCharacter;
        if (value == 0) return null;

        // Shift is part of the character, so `G` and `?` are compared without a shift prefix.
        return token.append(value).toString();
    }

    /**
     * @return The canonical form of {@code token}, like {@code ctrl+alt+f} or {@code enter}, or {@code null} if
     *         the token is not a combination of Control, Alt, Shift and one known key.
     */
    @Nullable
    public static String normalizeToken(@Nullable String token) {
        if (token == null) return null;

        boolean ctrl = false;
        boolean alt = false;
        boolean shift = false;
        String key = null;

        for (String rawPart : token.trim().split("\\+")) {
            String part = rawPart.trim();
            if (part.isEmpty()) continue;

            String lower = part.toLowerCase(Locale.ROOT);
            if (CTRL.equals(lower)) {
                ctrl = true;
            } else if (ALT.equals(lower)) {
                alt = true;
            } else if (SHIFT.equals(lower)) {
                shift = true;
            } else if (key != null) {
                // More than one main key is a mistake in the configuration, like `a b` without the space.
                return null;
            } else {
                key = normalizeKey(part);
                if (key == null) return null;
            }
        }

        if (key == null) return null;
        // A letter with Control or Alt is always lower case, since the key code cannot report the case that the
        // modifier would have produced.
        if ((ctrl || alt) && key.length() == 1) key = key.toLowerCase(Locale.ROOT);

        StringBuilder normalized = new StringBuilder();
        if (ctrl) normalized.append(CTRL).append('+');
        if (alt) normalized.append(ALT).append('+');
        // Shift is only written for named keys; for a character it is already part of the character.
        if (shift && key.length() > 1) normalized.append(SHIFT).append('+');
        return normalized.append(key).toString();
    }

    /** @return The canonical form of the tokens of {@code sequence}, or {@code null} if one is invalid. */
    @Nullable
    public static List<String> normalizeSequence(@Nullable String sequence) {
        if (sequence == null) return null;

        List<String> tokens = new ArrayList<>();
        for (String rawToken : sequence.trim().split("\\s+")) {
            if (rawToken.isEmpty()) continue;
            String token = normalizeToken(rawToken);
            if (token == null) return null;
            tokens.add(token);
        }
        return tokens.isEmpty() ? null : tokens;
    }

    /** @return The canonical form of one key, like {@code Enter} to {@code enter} or {@code G} to {@code G}. */
    @Nullable
    private static String normalizeKey(@NonNull String key) {
        String lower = key.toLowerCase(Locale.ROOT);

        switch (lower) {
            case "return":
            case "cr":
                return "enter";
            case "escape":
                return "esc";
            case "spacebar":
                return "space";
            case "pageup":
            case "page-up":
            case "pgup":
                return "pgup";
            case "pagedown":
            case "page-down":
            case "pgdn":
                return "pgdn";
            case "arrowup":
                return "up";
            case "arrowdown":
                return "down";
            case "arrowleft":
                return "left";
            case "arrowright":
                return "right";
            case "del":
                return "delete";
            case "back":
                return "backspace";
            default:
                break;
        }

        switch (lower) {
            case "enter":
            case "esc":
            case "space":
            case "tab":
            case "up":
            case "down":
            case "left":
            case "right":
            case "pgup":
            case "pgdn":
            case "home":
            case "end":
            case "delete":
            case "backspace":
                return lower;
            default:
                break;
        }

        if (lower.matches("f([1-9]|1[0-2])")) return lower;

        // A single character is kept as written, so that `g` and `G` stay different.
        return key.length() == 1 ? key : null;
    }

    /** @return The name of a key that is not a character, like {@code enter}, or {@code null}. */
    @Nullable
    private static String namedKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                return "enter";
            case KeyEvent.KEYCODE_ESCAPE:
                return "esc";
            case KeyEvent.KEYCODE_SPACE:
                return "space";
            case KeyEvent.KEYCODE_TAB:
                return "tab";
            case KeyEvent.KEYCODE_DPAD_UP:
                return "up";
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return "down";
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return "left";
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return "right";
            case KeyEvent.KEYCODE_PAGE_UP:
                return "pgup";
            case KeyEvent.KEYCODE_PAGE_DOWN:
                return "pgdn";
            case KeyEvent.KEYCODE_MOVE_HOME:
                return "home";
            case KeyEvent.KEYCODE_MOVE_END:
                return "end";
            case KeyEvent.KEYCODE_FORWARD_DEL:
                return "delete";
            case KeyEvent.KEYCODE_DEL:
                return "backspace";
            case KeyEvent.KEYCODE_F1:
            case KeyEvent.KEYCODE_F2:
            case KeyEvent.KEYCODE_F3:
            case KeyEvent.KEYCODE_F4:
            case KeyEvent.KEYCODE_F5:
            case KeyEvent.KEYCODE_F6:
            case KeyEvent.KEYCODE_F7:
            case KeyEvent.KEYCODE_F8:
            case KeyEvent.KEYCODE_F9:
            case KeyEvent.KEYCODE_F10:
            case KeyEvent.KEYCODE_F11:
            case KeyEvent.KEYCODE_F12:
                return "f" + (keyCode - KeyEvent.KEYCODE_F1 + 1);
            default:
                return null;
        }
    }

    /** @return The lower case letter or digit of {@code keyCode}, or {@code null} if it is neither. */
    @Nullable
    private static Character letterOf(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z)
            return (char) ('a' + keyCode - KeyEvent.KEYCODE_A);
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9)
            return (char) ('0' + keyCode - KeyEvent.KEYCODE_0);
        return null;
    }
}
