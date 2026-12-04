package com.termux.app.properties;

/**
 * 目的 — 集中声明 fork 自有、且不共享库 {@code TERMUX_APP_PROPERTIES_LIST} 内的属性键。
 *
 * <p>行为 — 只提供常量。这些键由 {@link ForkProperties} 从磁盘读取，因为共享库的属性加载会丢弃不在其列表内的键：
 * 通过共享库写入的属性在下次加载时会被过滤掉，因此只能存在于 `termux.properties` 文本中。</p>
 *
 * <p>约束 — 已由只读模块 {@code TermuxPropertyConstants} 声明的 fork 键（`drawer-*`、`status-bar-*`、
 * `notification-*`、`terminal-menu-*` 等）一律继续使用只读模块的常量，不要在这里重复定义；新增键必须先确认
 * 只读模块没有同名常量，否则两处会指向同一属性却各自解析。</p>
 */
public final class ForkPropertyKeys {

    private ForkPropertyKeys() {
    }

    /**
     * Whether the height of the terminal toolbar follows the number of the rows of the shown extra keys panel,
     * so that a panel with fewer rows than another one does not leave empty rows below its keys. Default `true`;
     * set it to `false` to keep the height of the tallest panel, which keeps the number of the terminal rows
     * stable while the panels are swiped. See {@code TermuxActivity.setTerminalToolbarHeightForPage}.
     */
    public static final String EXTRA_KEYS_PANELS_FIT_ROWS = "extra-keys-panels-fit-rows";

    /**
     * The shortcuts of the commands of the command palette, as `id=shortcut` entries separated by commas,
     * like `search=Ctrl+Alt+F,palette=Ctrl+Shift+P`. An entry with an empty shortcut, like `search=`,
     * removes the shortcut of that command. See {@code CommandShortcuts}.
     */
    public static final String COMMAND_SHORTCUTS = "command-shortcuts";

    /**
     * The keys of the leader-triggered navigation and of the vim navigation inside lists, as `id=sequence`
     * entries separated by commas, like `command-palette=p,new-session=g t`. An entry with an empty sequence,
     * like `search=`, removes that binding. See {@code NavigationKeymap}.
     */
    public static final String KEYBOARD_NAVIGATION_KEYS = "keyboard-navigation-keys";

    /**
     * Whether the behaviours that only make sense with a mouse follow the presence of a pointing device, as the
     * `mouse-adaptive-input` property, default `false`:
     *
     * - `touch-drag-sends-mouse-drag` and `mouse-hover-sends-mouse-motion` only take effect while a mouse, a relative
     *   pointer (`SOURCE_MOUSE_RELATIVE`) or a touchpad (`SOURCE_TOUCHPAD`) is connected.
     *
     * Both properties keep their own values, so this property only narrows them. Unplugging the device does not need a
     * reload: the check is made per event through {@code TermuxActivity.isPointerDeviceConnected()}. See
     * {@code PointerDevices}.
     */
    public static final String MOUSE_ADAPTIVE_INPUT = "mouse-adaptive-input";

    /**
     * The thickness of the bar of the sessions drawer handle in dp, which the settings page shows as
     * `drawer-handle-width`. The other `drawer-handle-*` keys are part of the shared library constants; this
     * one is read from the file directly because the shared library has no constant for it yet.
     */
    public static final String DRAWER_HANDLE_WIDTH = "drawer-handle-width";

    /**
     * Whether every hardware key event that the activity, the terminal view and the input connection see is
     * logged at info level, so that a keyboard that does not deliver the expected events can be diagnosed from
     * the log. The keys are only logged while this is `true`.
     */
    public static final String KEYBOARD_COMPAT_LOG = "keyboard-compat-log";

    /**
     * What the secondary mouse button does: `auto` forwards it to the program when it tracks the mouse and
     * opens the command palette otherwise, `forward` never opens the palette and only forwards the button,
     * and `palette` always opens the palette. See {@code TermuxTerminalFrame.SecondaryButtonBehaviour}.
     */
    public static final String MOUSE_RIGHT_CLICK = "mouse-right-click";

    /**
     * How the terminal switches between sessions: `slide` slides the old content out instead of replacing it at
     * once, `none` keeps the instant switch. See {@code SessionSwitchAnimator.Mode}.
     */
    public static final String SESSION_SWITCH_ANIMATION = "session-switch-animation";
}
