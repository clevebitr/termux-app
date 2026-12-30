# 键盘与输入法兼容层

> 评估对象：`app/`（`com.termux`）与只读模块 `terminal-view/` 的输入路径。
> 本文记录当前的**唯一规则**、实现位置、诊断手段与边界；不再有可调选项。

---

## 1. 结论与证据

### 1.1 按键到达终端的三条路径

```
物理键盘（USB / 蓝牙）
   │
   ├─(A) Window → Activity.dispatchKeyEvent → 视图树 → TerminalView.onKeyDown
   │        → TermuxTerminalViewClient.onKeyDown → 程序
   │
   ├─(B) InputMethodManager.sendKeyEvent → View.dispatchKeyEvent（从视图开始，绕过 Activity）
   │        → TerminalView.onKeyDown → 视图客户端
   │
   └─(C) 输入法 commitText / 组合文本 → TerminalView 的 InputConnection → 程序
```

额外键（`extra-keys`）走 (D)：`TerminalExtraKeys` 直接调用 `TerminalView.onKeyDown(keyCode, event)`，同样绕过 Activity。

### 1.2 根因

输入法一旦把终端当作**文本类编辑器**（`TYPE_CLASS_TEXT` 及变体），就会在 (C) 路径上抢先接管物理键盘：
按键的**按下事件**被输入法取走用于组合，应用只收到抬起事件，文本稍后以 `commitText` 回灌。`Tab` 会被一并取走，
应用根本看不到该事件。

真机日志（`~/.termux/keyboard-compat.log`）给出的直接证据：

| 观测 | 含义 |
| --- | --- |
| `[activity]` 中字母只有 `action=up`，没有 `action=down` | 按下事件在到达 Activity 之前已被输入法取走 |
| `[ime] commitText("e", 1)` 逐字符出现 | 文本经输入连接回灌，与按键分属两条通道 |
| `Tab` 在日志中完全没有记录 | 输入法连 `Tab` 一起取走，应用层无法拦截 |

因此**任何在应用层拦截 `Tab` 的做法都不可能生效**：事件在 Activity 之前就没了。有效的杠杆只有上报给输入法的
输入类型。

### 1.3 既有属性

| 属性 | 作用 |
| --- | --- |
| `enforce-char-based-input` | `TYPE_TEXT_VARIATION_VISIBLE_PASSWORD`，绕开部分输入法在 `TYPE_NULL` 下的异常 |
| `gboard-cjk-workaround` | 未接硬件键盘时把终端上报为普通文本框，适用于 Gboard 与第三方输入法；接有硬件键盘时只影响软键盘可见的分支 |
| `disable-hardware-keyboard-shortcuts` | 关闭 `Ctrl+Alt+*` 组合 |
| `back-key-the-escape-key` | 返回键映射为 Esc |
| `ctrl-space-workaround` | 部分 ROM 的 `Ctrl+Space` 修正 |
| `mouse-tap-shows-keyboard` | 鼠标点击是否也弹软键盘 |

---

## 2. 唯一规则

终端上报给输入法的类型只由「是否有硬件键盘」「软键盘是否可见」与「输入法兼容模式（`gboard-cjk-workaround`）」
决定，不设其他用户选项：

| 硬件键盘 | 软键盘 | 兼容模式 | 上报类型 | 结果 |
| --- | --- | --- | --- | --- |
| 有 | 收起 | 任意 | `TYPE_NULL` | 输入法不介入，`Tab`、`Ctrl`/`Alt` 组合键、方向键与字符全部直达终端 |
| 有 | 弹出 | 任意 | `TYPE_CLASS_TEXT \| NO_SUGGESTIONS \| NORMAL` | 输入法显示悬浮栏与候选词，软键盘与物理键盘都能打拼音 |
| 无 | 任意 | 开 | `TYPE_CLASS_TEXT \| NO_SUGGESTIONS \| NORMAL` | 所有输入法按普通文本框处理，语言切换键与候选词可用 |
| 无 | 任意 | 关 | 视图算出的类型 | 与上游一致，依赖视图按输入法语言标签自行判断 |

规则的含义：**看得见软键盘就是输入法在打字，看不见就是终端在收键**；这条规则用于有物理按键需要保护的情形。
没有物理键盘时不存在需要保护的按键，因此由兼容模式决定是否把终端当作文本框。

为什么兼容模式不按输入法语言标签分流：视图的 `gboard-cjk-workaround` 通过
`InputMethodManager.getCurrentInputMethodSubtype().getLanguageTag()` 判断中日韩，语言变化时依赖 Gboard 调用
`requestCursorUpdates()` 触发重启。第三方输入法（搜狗、百度、讯飞等）常常在同一子类型内切换语言，不上报语言标签，
也不调用该接口，于是终端一直停在 `VISIBLE_PASSWORD` 或 `TYPE_NULL`，语言切换键被隐藏，只能输入英文。
兼容模式下应用层直接覆盖为文本框类型，与语言标签无关，因此对所有输入法一致生效。

---

## 3. 实现

### 3.1 输入类型解析

`TermuxTerminalViewClient.resolveInputType(defaultInputType, hardwareKeyboardAttached, softKeyboardVisible,
imeCompatibilityModeEnabled)` 是唯一的判定点，`getInputType()` 只负责取状态并记录日志：

```java
if (hardwareKeyboardAttached) {
    return softKeyboardVisible ? TEXT_EDITOR_INPUT_TYPE : InputType.TYPE_NULL;
}
return imeCompatibilityModeEnabled ? TEXT_EDITOR_INPUT_TYPE : defaultInputType;
```

`TEXT_EDITOR_INPUT_TYPE` 为 `TYPE_CLASS_TEXT | NO_SUGGESTIONS | NORMAL`。`TerminalView` 在算完自己的
`inputType` 之后调用客户端的 `getInputType()`，因此这里的返回值覆盖 `enforce-char-based-input` 与
`gboard-cjk-workaround` 在视图内部算出的结果。这两个属性仍然保留：`enforce-char-based-input` 只在兼容模式关闭
且没有硬件键盘时生效；`gboard-cjk-workaround` 在应用层作为兼容模式开关使用。

### 3.2 状态的来源

| 状态 | 来源 |
| --- | --- |
| 是否接有硬件键盘 | `KeyboardUtils.isHardKeyboardConnected()`（`Configuration.keyboard` 与 `hardKeyboardHidden`） |
| 软键盘是否可见 | `KeyboardUtils.isSoftKeyboardVisible()`（窗口 inset 的 IME 可见性），在既有的全局布局回调中读取 |

Android 5.0 与 6.0 读不到软键盘可见性，这两个版本上 `TermuxTerminalViewClient.getInputType()` 直接返回视图算出的
类型，即与上游一致（是否文本类取决于 `gboard-cjk-workaround` 等既有属性），不强制改变行为。

### 3.3 重启时机

输入法只在**创建输入连接**时读取编辑器信息，所以下列变化必须重启连接：

重启只在**判定本身翻转**时发生：`updateImePassthroughState()` 缓存「物理键归终端」这一布尔值
（`SDK >= M && 接有硬件键盘 && 软键盘收起`），只有它变化才重启。因此「软键盘可见时接入硬件键盘」这类不会改变
类型的事件不再触发重启。

| 变化 | 处理 |
| --- | --- |
| 硬件键盘接入或拔出 | `TermuxActivity` 的 `InputManager.InputDeviceListener` 与 `onConfigurationChanged` |
| 软键盘显示或隐藏 | `updateTerminalToolbarVisibilityForSoftKeyboardVisibility()` 中的可见性比较 |
| 属性重载（含兼容模式开关） | `TermuxTerminalViewClient.onReloadProperties()` |

没有硬件键盘时上报类型与软键盘可见性无关，因此可见性变化不会重启连接；兼容模式的开关变化由属性重载重启。

重启通过 `TerminalView.restartInputConnection()` 完成，两个窗格都会重启。`onStop()` 会清空
`mPendingKeyDowns`：应用在按住某键时被切走，那条 down 的 up 永远不会到达，否则会长期抑制同一按键的兜底重启。

软键盘**弹出**时还会在 200ms 后再重启一次（`IME_RESTART_AFTER_SOFT_KEYBOARD_SHOWN_DELAY_MS`）：输入法在自己
的窗口播放弹出动画期间可能忽略 `restartInput()`，随后继续使用弹出前读取的类型，终端因此停留在 `TYPE_NULL`，
表现为「软键盘出来了但没有悬浮栏、没有候选词」。收起时只重启一次。

此外 `TermuxActivity.trackKeyEventsForImeState()` 提供兜底：软键盘收起时终端是唯一输入路径，按下与抬起事件都应
到达活动；若某个按键只收到抬起事件而没有对应的按下事件，说明输入法仍持有文本类连接，于是再次重启输入连接
（2 秒内最多一次）。这覆盖了「输入法忽略了收起时的重启、继续吞物理键」的情况。

---

## 4. 中文输入流程

1. 需要输入中文时弹出软键盘：`Ctrl+Alt+K`、额外键栏的键盘键或命令面板的「切换键盘」。

   在 TUI（如 pi、nvim、tmux）里**点击终端不会弹出软键盘**：程序开启鼠标跟踪后，点击被当作鼠标事件转发给程序，
   这是上游行为。需要点击也能弹出时把 `mouse-tap-shows-keyboard` 设为 `true`，代价是点击不再作为鼠标事件送达
   程序。
2. 软键盘弹出期间终端按文本框上报，输入法显示悬浮栏与候选词，软键盘与物理键盘都可用来打拼音，提交文本经
   输入连接写入终端；
3. 收起软键盘后自动回到 `TYPE_NULL`，物理按键重新直达终端。
4. 兼容模式（`gboard-cjk-workaround`）打开且没有硬件键盘时，终端从创建输入连接起就按文本框上报，因此在任何
   输入法中都可以直接切换语言；不需要先切换到中日韩语言再回到终端。

---

## 5. 已删除的内容

| 删除项 | 原因 |
| --- | --- |
| `ime-input-type` 属性、`ImeInputType`、设置页列表项与 5 个取值 | 行为已由唯一规则决定；多套取值互相干扰，且用户无法判断当前生效的是哪一个 |
| `TermuxActivity.handleTerminalTab()` 等活动层 `Tab` 拦截 | 输入法接管物理键盘时根本收不到事件；不接管时终端视图自己就能处理 `Tab` |
| `HardwareKeyboard` 辅助类 | 与只读模块已有的 `KeyboardUtils.isHardKeyboardConnected()` 重复 |

保留 `keyboard-compat-log`（默认关闭）：它只影响日志，不改变行为，是无 `adb` 环境下唯一的现场证据。

---

## 6. 诊断日志

```properties
keyboard-compat-log = true   # 默认 false
```

日志同时写入 logcat 与 `~/.termux/keyboard-compat.log`（超过 128KB 自动重建）：

| 日志前缀 | 来源 |
| --- | --- |
| `[activity]` | 窗口级按键分发、命令快捷键命中 |
| `[terminal-view]` | 终端视图收到的按键 |
| `[ime]` | 上报的输入类型与输入法提交的文本 |

排障判据：

- 直通生效时，每个按键都应有一条 `[terminal-view]`，且 `[ime] getInputType` 的 `reported=0x0`；
- 兼容模式下的 `[ime] getInputType` 行带有 `compatibilityMode=true`，且 `reported` 为文本类；
- 若只有 `[activity]` 的 `action=up`、没有按下事件、也没有 `[terminal-view]`，说明输入法仍在接管物理键盘，
  此时 `reported` 必然不是 `0x0`，需要检查软键盘是否被判定为可见；
- `Tab` 若在日志中完全没有记录，说明事件被输入法取走，问题在输入类型而不在应用层处理。

---

## 7. 验收条件

1. 接有硬件键盘、软键盘收起：终端里运行 `od -c`，按 `Tab`、回车、`Ctrl-D`，输出应含 `\t`。
   `lazyvim` 插入模式按 `Tab` 是否能缩进取决于 `:verbose imap <Tab>` 的结果，见 §7.1。
2. 同状态下 `Ctrl`/`Alt` 组合键、方向键、`Enter` 顺序正确，node 写的 TUI 输入不再错位。
3. 弹出软键盘后中文（拼音）可输入，候选与悬浮栏正常；收起后恢复直通。
4. 键盘接入或拔出后无需重启应用即生效。
5. `keyboard-compat-log=true` 时日志符合 §6 的判据。
6. 硬件键盘直通状态下，单独按下并松开 `Ctrl+Alt` 应显示键位提示；软键盘可见时按键归输入法，提示不出现，
   属预期，见 §2。

### 7.1 常见误判

| 现象 | 实际原因 |
| --- | --- |
| `cat -v` 里按 `Tab` 只看到一片空白，没有 `^I` | 看到的是行规程的**回显**，终端把 `0x09` 渲染成到下一个制表位的空白；`cat` 的输出是行缓冲，要按回车后才会出现 `^I`。改用 `od -c` 或 `stty -echo` 后再测 |
| 日志里有 `[terminal-view] action=down, code=KEYCODE_TAB`，但 nvim 插入模式不缩进 | `Tab` 已到达程序。LazyVim 默认给 blink.cmp 使用 `super-tab` 预设，`<Tab>` 用于展开或选择补全，**不会插入缩进**。用 `nvim --clean` 对照，并在 LazyVim 里执行 `:verbose imap <Tab>` 确认 |
| 软键盘可见时 `Tab` 没有反应 | 按 §2 的规则此时由输入法接管，`Tab` 归输入法；收起软键盘即恢复 |
| TUI 里点击终端不弹软键盘、因此看不到输入法悬浮栏 | 程序开启鼠标跟踪时点击被转发给程序，见 §4；用 `Ctrl+Alt+K` 或额外键拉起，或设置 `mouse-tap-shows-keyboard=true` |
| 软键盘弹出了但没有悬浮栏与候选词 | 输入法在弹出动画期间忽略了重启，见 §3.3；本版本已加 200ms 后的二次重启 |
| 软键盘已收起，但 `Tab` 与字母仍不进入程序，日志里只有 `action=up` | 输入法忽略了收起时的重启、仍持有文本类连接；见 §3.3 的兜底重启，日志会打出 `key up without its down, restarting the input connections` |
| 软键盘可见（输入法在打字）时 `Tab` 不进入程序 | 按 §2 的规则此时物理键归输入法，这是该规则的代价；收起软键盘即恢复 |

---

## 8. 风险与边界

1. `TYPE_NULL` 下输入法不接管物理键盘，物理键盘上的拼音候选不可用；中文依赖软键盘可见这一条件。
2. 重启输入连接可能让输入法短暂重建窗口；只在状态真正变化时重启。若某个输入法在重启时收起软键盘，会退化为
   直通状态，不会形成循环。
3. 个别 ROM 在蓝牙键盘刚连接时 `Configuration` 与输入设备回调都尚未更新，输入类型要等下一次配置变更或设备
   回调才会切换。
4. 软键盘可见性依赖窗口 inset，Android 5.0 与 6.0 不可用，见 §3.2。
5. 兼容模式打开时输入法使用文本框语义，部分输入法在英文下会保留组合文本，字符在提交后才到达程序；
   需要逐字符立即到达时关闭该开关。

---

## 9. 键盘焦点与 Tab 导航

焦点顺序、`Tab`、方向键与 `Enter` 的语义属于应用层，不改变上报给输入法的输入类型（§2）。各界面按下表定义，
实现位置在「命令与动作」「终端窗口与视图控制器」两节登记于 `api-index.md`。

| 界面 | `Tab` | 移动选择 | 执行 | 退出 |
| --- | --- | --- | --- | --- |
| 命令面板 | 过滤框 ↔ 列表 | 过滤框内 `↑`/`↓`/`PageUp`/`PageDown`/`Home`/`End`；列表内 `j`/`k`、`g g`/`G`、`Ctrl+d`/`Ctrl+u` | `Enter` 执行选中项，选中项不可用时执行第一个可用项 | `Esc` |
| 终端内对话框（终端菜单、命名会话、最近通知） | 正文 ↔ 按钮栏 | `j`/`k` 等列表键位 | `Enter` 点击焦点所在按钮 | `Esc` |
| 终端搜索栏 | 输入框 → 各按钮 | — | 输入框内 `Enter` 跳到下一个匹配 | `Esc`（在任一按钮上均有效） |

实现约定：

1. 命令面板的列表同时设置 `setFocusable(true)` 与 `setFocusableInTouchMode(true)`。只设前者时，窗口在触摸模式下
   打开（从抽屉按钮或终端菜单点开）会让 `requestFocus()` 静默失败，表现为「第一次按 Tab 没反应」。
2. 选中项不使用 `ListView` 的选择器：面板把选择器设为透明，触摸模式下键盘选中不会绘制。选中态由行视图的
   `state_selected` 绘制，唯一实现是 `TerminalDialogStyles.createSelectableRowBackground`。
3. 对话框按钮通过 `setFocusable(true)` 加入焦点顺序，焦点态由 `createFocusableButtonBackground` 绘制；`Tab`
   的顺序由系统 `focusSearch` 按视图树顺序决定，不需要为每个对话框手写。
4. 命令面板的按键在过滤框与列表的 `OnKeyListener` 中处理，顺序为 `Tab` → `Enter` → 方向与翻页键 → 命令快捷键。
   `OnKeyListener` 先于视图自身的 `onKeyDown`，因此列表原生的方向键处理不会与自维护的选中项脱节。
5. 接有硬件键盘时不自动弹出软键盘（命令面板与搜索栏）：软键盘可见期间物理按键归输入法，见 §2，`Tab` 与方向键
   会被一并取走。由用户手动拉起软键盘后仍按 §2 的规则处理。

已知边界：进程内无法保证输入法不接管物理按键，输入法是否取走 `Tab` 取决于上报的输入类型（§2）；本节只保证
按键到达应用后的语义。
