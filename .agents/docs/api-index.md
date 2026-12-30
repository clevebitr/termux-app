# API 索引 — 已有能力清单（新增前必须查阅）

> 目的：把 `app/` 中**已经存在**的 API 与工具类集中登记，避免重复实现同名能力（命令、偏好、颜色解析、闸门、
> 菜单规则等）。新增任何一个类、接口或工具方法之前，先在本表按关键词检索；命中则复用，不命中才新增，并在
> 本表补一行。按使用场景快速查找入口见 `AGENTS.md` 第 7 节「工具类地图」。
>
> 维护规则：
> 1. 只登记**被多处使用或对外承诺**的 API；纯内部实现细节不登记。
> 2. 行格式固定为「类 / 路径 / 职责 / 不要重复做什么」。
> 3. 新增或移动类时同步更新本表，与代码同一提交或紧随的 `docs:` 提交。
> 4. 本表过期等同于没有：路径写错视为缺陷。

---

## 1. 扩展框架（`com.termux.app.ext`）

| 类 | 路径 | 职责 | 不要重复实现 |
| --- | --- | --- | --- |
| `Extension` | `ext/api/Extension.java` | 扩展契约：`id`/`titleRes`/`summaryRes`/`requires`/`isUserDisableable`/`isEnabledByDefault`/`preferenceKeys`/`settingsPages`/`onEnable`/`onStart`/`onStop`/`onReload`/`onDisable` | 不要再给扩展加「启用状态存储」「依赖解析」等成员，这些属于宿主 |
| `ExtensionContext` | `ext/api/ExtensionContext.java` | 扩展可见的宿主能力：`activity()`、`properties()`、`extensionSettings()`、`logInfo`/`logWarn` | 不要在扩展里直接访问 `TermuxActivity` 字段 |
| `ExtensionSettingsPage` | `ext/api/ExtensionSettingsPage.java` | 设置页声明：`titleRes`、`xmlRes`、`fragmentClassName` | 不要在 `SettingsSearchIndex` 里手写扩展页面 |
| `ExtensionViewSlot` | `ext/api/ExtensionViewSlot.java` | 布局区域声明：`viewId`、`viewName`、`description`；配合 `Extension.slots()` | 不要在宿主里另行接管同一视图，也不要接管终端视图与抽屉结构 |
| `ExtensionLayoutHost` | `ext/api/ExtensionLayoutHost.java` | 宿主实现 `requestExtensionLayout()`，供扩展请求重排 | 不要再加 `onXxxLayoutChanged()` 之类按特性命名的钩子 |
| `ExtensionHost` | `ext/host/ExtensionHost.java` | **扩展状态唯一来源**：`installed`/`statuses`/`stateOf`/`isRunning`/`disabledIds`/`extension`/**`find(Class)`**/**`findRunning(Class)`**/`dependentsOf`/`setEnabled`；合并 `ExtensionManager` 上报的启动失败（`FORCED_DISABLED`） | 不要再写「读 SharedPreferences 判断扩展是否启用」的代码，也不要再用 `instanceof` 强转取扩展实例 |
| `ExtensionManager` | `ext/host/ExtensionManager.java` | 扩展生命周期：`apply`/`onStart`/`onStop`/`onReload`/`destroy`，异常隔离；`onStart` 先 `apply` 再启动运行中的扩展 | 不要在 Activity 里逐个调用扩展的 `onEnable`/`onStart` |
| `ExtensionGraph` | `ext/host/ExtensionGraph.java` | 纯函数依赖解析：拓扑顺序、缺依赖、依赖环、级联 | 不要另写依赖排序 |
| `ExtensionPreferences` | `ext/host/ExtensionPreferences.java` | 偏好层：`enabled.<id>` 读写、`applyPreferenceVisibility`（含空分类收起） | 不要另写「隐藏禁用扩展的设置项」 |
| `ForkExtensions` | `ext/ForkExtensions.java` | 本构建的扩展登记表 | 不要在别处 `new` 扩展实例 |
| 已实现扩展 | `ext/statusbar/`、`ext/backup/` | 状态栏、备份恢复 | 功能实现前先确认是否已被某个扩展拥有 |

**闸门规则**：禁用扩展 = 入口不可达 + 运行时闸门。扩展提供的每个设置页都必须在 `onCreatePreferences` 首行检查
`ExtensionHost.get(context).isRunning(<ID>)`，否则 `ExtensionRegistrySourceTest` 失败。

---

## 2. 命令与动作（`com.termux.app.commands`）

| 类 | 路径 | 职责 | 不要重复实现 |
| --- | --- | --- | --- |
| `TerminalActionRunner` | `commands/TerminalActionRunner.java` | `TerminalMenuAction` → 宿主方法的唯一映射（22 个动作），`run`/`handles` | 不要新增第二个 `switch (action)` 分发 |
| `TerminalActionRunner.Host` | 同上 | 动作的宿主实现（`showTerminalSearch`、`splitScreenVertically`…） | 不要在别处定义同名动作方法 |
| `ShellCommand` | `commands/ShellCommand.java` | 面板条目：id、标题、分组、快捷键、可用性、执行闭包 | — |
| `ShellCommandCatalog` | `commands/ShellCommandCatalog.java` | 按 `terminal-menu-items` 的顺序与 `TerminalMenuItems` 规则生成命令；追加 `new-session`/`new-named-session`/`previous-session`/`next-session`/`toggle-keyboard` 并保证设置/帮助可达；后两者的可用性由 `Host.canSwitchSession()` 决定；快捷键标签来自 `CommandShortcuts` | 不要在面板里手写动作列表或快捷键 |
| `CommandShortcuts` | `commands/CommandShortcuts.java` | `command-shortcuts` 属性 → 命令 id 到快捷键的映射；`shortcutFor` 供面板标签、`matches` 供按键分发；`commandIdFor` 提供一次查表分发 | 不要在别处再解析快捷键或另维护一份默认值 |
| `describeKeyEvent` / `isKeyboardCompatLogEnabled` | `TermuxActivity.java` | `keyboard-compat-log` 开启时输出按键字段，供硬件键盘问题定位 | 不要另外加一份按键日志格式 |
| `TermuxTerminalViewClient.resolveInputType` | `terminal/TermuxTerminalViewClient.java` | 决定上报给 IME 的输入类型：接有硬件键盘且软键盘收起时 `TYPE_NULL`，软键盘可见时文本框类型，无硬件键盘时用视图算出的类型 | 不要在其他地方拼 `InputType` 常量或另写判定；键盘接入状态或软键盘可见性变化后需 `restartInputConnection()` |
| `KeyboardUtils.isHardKeyboardConnected` / `isSoftKeyboardVisible` | `termux-shared`（只读，可直接调用） | 硬件键盘是否连接、软键盘是否可见 | 不要另写 `Configuration.keyboard` 判断或 insets 读取；软键盘可见性需 API 23+ |
| `ShellCommandHost` | `commands/ShellCommandHost.java` | 窗口级动作唯一入口：面板、抽屉按钮、会话新建共用 | 不要在抽屉按钮里另写 `Intent`/`addNewSession` |
| `ShellCommandShortcut` | `commands/ShellCommandShortcut.java` | 把 `Ctrl+Alt+F` 这类显示文本解析为修饰键 + 主键，`matches`/`normalize`；字符匹配失败时回退到物理键码 | 不要另写快捷键解析；标签必须指向真实存在的处理 |
| `ShellCommandPalette` | `commands/ShellCommandPalette.java` | 跟随终端配色方案的命令面板（自绘视图，无 XML 布局）；过滤与选中项移动为纯函数（`filter`/`clampSelection`/`moveSelection`/`firstEnabledPosition`）；过滤框常驻焦点、`↑↓` 选项目、`Tab` 切焦点、`Enter` 执行选中项；面板内可用快捷键触发 | 不要再写一个「命令列表对话框」，也不要另算选中项越界；面板配色必须取自当前会话的配色方案，选中态用 `createSelectableRowBackground` |
| `TerminalMenuAction` | `ext/menu/TerminalMenuAction.java` | 终端菜单动作枚举与默认列表（只读模块定义默认值） | 不要修改既有 id，只允许新增 |
| `TerminalMenuItems` | `ext/menu/TerminalMenuItems.java` | 动作可见性/可用性的纯函数 + `State` 快照 | 不要在 UI 代码里判断「没有选中文本就隐藏」 |
| `TerminalMenuConfig` | `ext/menu/TerminalMenuConfig.java` | `terminal-menu-items`/`selection-toolbar-items` 解析；`defaults()` 供扩展禁用时回退 | 不要另解析这两个属性；外观属性已废弃，不要再加参考 |
| `TerminalMenuItems.State` | 同 `TerminalMenuItems` | 构造一次快照后复用（面板与菜单共用），含扩展可用性 `splitScreenAvailable`/`searchAvailable`/`sessionsDrawerAvailable` | 不要各入口各自拼装状态，也不要为某个入口单独写扩展可用性判断 |
| `NavigationKeymap` | `keyboard/NavigationKeymap.java` | `keyboard-navigation-keys` 的解析与默认键位；`Matcher` 负责列表内 `g g` 这类序列的等待与超时；`idsWithPrefix` 供提示浮层分组 | 不要另写键位表、序列匹配或大小写判断 |
| `KeyboardNavigationController` | `keyboard/KeyboardNavigationController.java` | `Ctrl+Alt` 前导键的判定与提示浮层的按键解释、超时关闭；属性重载后更新键位 | 不要在 Activity 里另写前导键状态机 |
| `KeyboardHintView` | `keyboard/KeyboardHintView.java` | 键位提示浮层的绘制，跟随当前配色方案 | 不要再写第二个提示浮层 |
| `NavigationCommandCatalog` | `keyboard/NavigationCommandCatalog.java` | 前导键动作 id → 会话、分屏、面板、搜索、通知、设置的现有入口；可用性在构建时确定 | 不要在浮层里复制动作实现或自行拼装可用性 |
| `NavigationCommand` | `keyboard/NavigationCommand.java` | 单个前导键动作：id、标题、可用性、执行闭包 | 不要在该类里保存界面状态 |
| `SettingsKeyboardNavigation` | `fragments/settings/SettingsKeyboardNavigation.java` | 设置页列表的 vim 导航：焦点移动、首尾、点击、返回 | 不要在设置页里另写按键处理 |

---

## 3. 终端窗口与视图控制器（`com.termux.app.terminal`）

| 类 | 路径 | 职责 | 不要重复实现 |
| --- | --- | --- | --- |
| `TerminalDrawerController` | `ext/drawer/TerminalDrawerController.java` | 抽屉配色、把手、开合模式、头部概要；`setUp`/`reloadConfig`/`openDrawer`/`updateColors`/`updateSummary`/`setSessionsListAdapter`/`dispose`（禁用时移除监听、锁定抽屉并隐藏把手） | 不要在 Activity 或适配器里另算抽屉颜色与把手位置 |
| `TerminalSearchController` | `ext/search/TerminalSearchController.java` | 终端内搜索栏与搜索历史；`setUp` 幂等、`release` 移除监听与延时回调；颜色取活动会话配色，历史弹窗用终端对话框 | 不要另写搜索栏 |
| `TerminalSplitScreenController` | `ext/split/TerminalSplitScreenController.java` | 分屏状态与两窗格布局 | 不要在 Activity 里直接算分屏布局参数 |
| `TerminalViewClient` 输入法钩子 | `terminal-view/TerminalViewClient.java`（只读模块，需求方已豁免） | `getInputType`/`getImeOptions` 默认返回入参，`TerminalView` 用它覆盖 `EditorInfo` | 不要在 `app/` 里另做 EditorInfo 注入；默认实现必须保持透传 |
| `TermuxTerminalFrame` | `terminal/TermuxTerminalFrame.java` | 包装 `TerminalView`；按 `SecondaryButtonBehaviour`（`mouse-right-click` 属性）决定右键转发还是打开面板 | 不要去改只读模块的 `TerminalView`；行为由 `TermuxActivity.applySecondaryButtonBehaviour()` 注入 |
| `FullScreenWorkAround` | `terminal/io/FullScreenWorkAround.java` | 全屏软键盘布局补偿；`apply(activity)` 幂等注册，`release(activity)` 在活动销毁时移除监听 | 不要在每次页面重建时重复 `apply`，也不要忘记 `release` |
| `PointerDevices` | `terminal/PointerDevices.java` | 指针设备判定：`isPointerSources(int)`（纯函数，含 `SOURCE_MOUSE`/`SOURCE_MOUSE_RELATIVE`/`SOURCE_TOUCHPAD`）、`isPointerDeviceConnected(InputManager)` | 不要另写 `InputDevice` 遍历或源类型判断；手写笔不算指针 |
| `TermuxActivity.isPointerDeviceConnected` | `TermuxActivity.java` | 指针设备连接状态，由既有 `InputDeviceListener` 在设备增减时更新 | 不要在事件回调里重新枚举设备（每次手势/悬停都会调） |
| `TermuxTerminalViewClient.isPointerDependentBehaviourEnabled` | `terminal/TermuxTerminalViewClient.java` | `mouse-adaptive-input` 的统一闸门：属性值与「有指针设备」取交；开关在 `onReloadProperties` 缓存 | 不要在 `shouldTouchDragSendMouseDrag`/`shouldSendMouseHoverMotion` 里各自再读属性 |
| `ExtraKeysPanelIndicatorView` | `terminal/io/ExtraKeysPanelIndicatorView.java` | 虚拟按键面板的圆点指示：`setPanels(panelCount, selected)`、`setColors(textColor, activeTextColor)`、`flash()`（淡入后 1.2 秒淡出）、`hideNow()` | 不要另写一份页码/圆点绘制或淡出计时；颜色必须由 `TermuxActivity.setExtraKeysViewColors` 传入 |
| `TermuxTerminalExtraKeys.getExtraKeysPanelRowCount` | `terminal/io/TermuxTerminalExtraKeys.java` | 单个面板的行数，供工具栏高度跟随当前面板 | 不要用 `getExtraKeysPanels().get(i).getMatrix().length` 在别处重算 |
| `TermuxActivity.setTerminalToolbarHeightForPage` / `onTerminalToolbarPageSelected` | `TermuxActivity.java` | 按当前页的面板行数设置工具栏高度、更新面板指示；`extra-keys-panels-fit-rows` 为 `false` 时回退最大行数 | 不要在页面切换处直接改 `ViewPager` 高度或另算圆点可见性 |
| `maybeShowExtraKeysPanelsHint` | `TermuxActivity.java` | 首次遇到多面板时提示一次滑动切换，记录在 `termux-ui-hints` 偏好 | 不要为提示另建偏好文件或每次启动都提示 |
| `TermuxSessionsListViewController` | `ext/drawer/TermuxSessionsListViewController.java` | 抽屉会话列表适配器（依赖 `TerminalDrawerController`） | 不要另写会话列表行布局逻辑 |
| `TermuxTerminalViewClient` | `terminal/TermuxTerminalViewClient.java` | 终端视图事件（按键、软键盘、颜色、属性重载）与 `resolveInputType()` 输入类型判定 | 不要另写「切换软键盘」实现，用 `onToggleSoftKeyboardRequest()`；不要另拼 `InputType` 常量 |
| `TerminalPaneHost` / `TwoPaneTerminalLayout` | `terminal/layout/` | 窗格宿主抽象：窗格数量、每个窗格的视图与客户端、活动窗格、按会话查窗格 | 不要直接持有 `TerminalView[]` 与活动索引；会话 attach/detach 与视图创建仍由活动负责 |
| `TermuxTerminalSessionActivityClient` | `terminal/TermuxTerminalSessionActivityClient.java` | 会话增删与切换（`addNewSession`、`renameSession`、`switchToSession(forward, animate)`、`setCurrentSession`）；动画式切换在 `attachSession` 前后各取一次状态；`onDestroy` 清理延时滚动 | 不要直接操作 `TermuxService` 的会话列表；不要在 `app/` 内另写会话切换顺序 |
| `SessionSwitchAnimator` | `terminal/SessionSwitchAnimator.java` | 会话切换动画：`Mode`（`slide`/`none`）解析、`capture()` 取旧帧位图、`play()` 旧帧滑出与新内容滑入、`cancel()` 立即结束；`DURATION_MS` 为 220ms | 不要再写第二个切换动画，也不要尝试从只读模块获取手指位移；只能在主线程使用且只能绑定一个终端视图 |
| `SessionDetails` | `ext/drawer/SessionDetails.java` | 前台进程名、工作目录、短详情；`getShortDetails` 读 `/proc` 只能由后台线程调用，`getCachedShortDetails` 供主线程显示缓存 | 不要另写 `/proc` 解析；不要在主线程序列化读取 |
| `DrawerConfig` / `DrawerHandleView` / `DrawerColorUtils` | `ext/drawer/` | `drawer-*` 属性与把手视图；配色与对比度辅助，`blend` 委托 `ColorResolver.blendColors` | 不要另解析 `drawer-*` 或另写颜色混合 |

---

## 4. 颜色、属性与配置

| 类 | 路径 | 职责 | 不要重复实现 |
| --- | --- | --- | --- |
| `ColorResolver` | `core/theme/ColorResolver.java` | 解析 `#...` 与 `theme:<name>` 引用（背景、前景、光标、color0-255）；`replaceAlpha`/`scaleAlpha` 两种 alpha 语义；`getSessionColor` 取活动会话配色，`blendColors` 为唯一颜色混合实现 | 不要在别处解析颜色字符串、调用 `Color.parseColor`、做 alpha 位运算或另写混合 |
| `ConfigRepository` / `ConfigSnapshot` | `core/config/ConfigRepository.java`、`core/config/ConfigSnapshot.java` | `termux.properties` 原始 fork 属性的唯一快照与刷新入口（`current()`/`reload()`）；解析器用 `parseSnapshot(ConfigSnapshot)`，快照只读 | 不要各自读属性文件；测试纯解析时可用 `parse(Properties)` 包装或 `ConfigSnapshot.from(Properties)` |
| `PropertyKeys` | `core/config/PropertyKeys.java` | 仅由 app 解析且不在共享库列表内的 fork 属性键 | 不要重复定义只读模块已声明的键 |
| `TermuxAppSharedProperties` | `termux-shared`（只读） | 共享库已解析的属性（终端边距、内边距等） | 不要重复解析共享库已覆盖的键 |
| `StatusBarConfig` | `ext/statusbar/StatusBarConfig.java` | `status-bar-*` 解析结果（含 `Segment` 与动作常量） | 不要另解析 `status-bar-*` |
| `NotificationConfig` | `ext/notifications/NotificationConfig.java` | `notification-*` 解析结果 | 不要另解析 `notification-*` |

---

## 5. 设置页基础设施（`com.termux.app.fragments.settings`）

| 类 | 路径 | 职责 | 不要重复实现 |
| --- | --- | --- | --- |
| `SettingsSearchIndex` | `fragments/settings/SettingsSearchIndex.java` | 设置搜索索引：核心页常量 + 扩展声明的页；`build`/`search`/`withoutDisabledExtensions` | 不要在搜索里手写页面清单或再写过滤 |
| `SettingsSearchNavigation` | `fragments/settings/SettingsSearchNavigation.java` | 打开搜索结果并高亮；打开前校验扩展状态与条目可见性 | 不要绕过它直接 `startActivity` 打开设置页 |
| `PreferenceResetUtils` | `fragments/settings/termux/PreferenceResetUtils.java` | 长按复位单项设置 | 不要另写长按复位 |
| `PreferenceAccentUtils` | `fragments/settings/PreferenceAccentUtils.java` | 设置页强调色 | 不要另写强调色 |
| `TermuxPropertyPreferenceDataStore` | `fragments/settings/termux/TermuxPropertyPreferenceDataStore.java` | 偏好项 ↔ `termux.properties` 键；读取走 `ConfigRepository` 快照，写入后刷新快照并通知界面；实现 `ResettablePreferenceDataStore` | 不要另写属性读写桥；不要在 `get*` 中读磁盘；只有需要覆写读写方法时才继承 |
| `ResettablePreferenceDataStore` | `fragments/settings/ResettablePreferenceDataStore.java` | 普通 `PreferenceDataStore` 也可声明支持长按复位；`resetToDefault(key)` 返回是否支持该键 | 不要让 `PreferenceResetUtils` 只识别某一种 DataStore |
| `SettingsActivity` / `SettingsPreferenceFragment` | `fragments/settings/` | 设置入口与页面容器 | 不要新建设置 Activity |
| `ExtensionPreferencesFragment` | `fragments/settings/ExtensionPreferencesFragment.java` | 扩展设置页基类：扩展闸门与禁用说明、属性 DataStore、长按复位、搜索高亮、强调色；子类只声明 `getExtensionId`/`getPreferencesRes`，需要时覆写 `getPreferencesDataStore`/`onPreferencesCreated` | 不要再在每个扩展页重写创建流程与禁用提示 |

---

## 6. 通知与事件（`com.termux.app.ext.notifications`）

| 类 | 路径 | 职责 | 不要重复实现 |
| --- | --- | --- | --- |
| `TerminalNotificationManager` | `ext/notifications/TerminalNotificationManager.java` | 卡片、后台通知与历史的总调度；`Listener` 回调 | 不要在别处直接展示通知卡片 |
| `NotificationOverlayView` | `ext/notifications/NotificationOverlayView.java` | 卡片叠层与布局（含状态栏内距）；`setSession` 按活动会话配色原地重着色；`clearAndHide()` 取消过期回调并仅清理卡片，保留容器以便重新启用 | 不要另算卡片位置，也不要对叠层 `removeAllViews()` |
| `RecentNotifications` / `RecentNotificationsDialog` | `ext/notifications/` | 最近通知列表与对话框 | 不要另写历史列表 |
| `OscNotificationHandler` / `OscRateLimiter` | `ext/notifications/` | OSC 9/99/777 解析与限流 | 不要另写 OSC 通知解析 |
| `ExitCodeNotifier` / `AppEventNotifier` / `BackgroundNotifier` | `ext/notifications/` | 失败命令、应用事件、后台通知 | 不要另写通知触发通道 |

---

## 7. 扩展功能实现（已迁移）

| 扩展 | 路径 | 提供的能力 | 宿主接口 |
| --- | --- | --- | --- |
| `statusbar` | `ext/statusbar/` | `StatusBarConfig`/`StatusBarView`/`StatusBarController`/`StatusBarMetrics`/`SparklineView`/`StatusBarPreferencesFragment`，`StatusBarExtension.getConfig()` 供宿主查询；指标在单线程后台执行器采集，`StatusBarController.destroy()` 释放执行器；可点片段可聚焦并响应回车 | 槽位 `status_bar_view`；`ExtensionLayoutHost.requestExtensionLayout()` |
| `builtin.vt` | `ext/builtin/` | `BuiltinVtExtension`（**不可禁用**的核心扩展）与 `BuiltinVtPreferencesFragment`；收纳只能在只读模块内实现的行为开关 | 设置页 `builtin-vt`；不要把可关闭的 fork 功能放进这里 |
| `split` | `ext/split/` | `TerminalSplitScreenController`（窗格排列、分隔条拖拽、活动窗格边框）与 `SplitScreenExtension`；槽位 `terminal_panes_container`/`terminal_split_divider` | `TermuxActivity.setSplitScreen()`（会话挂载仍由宿主负责） |
| `search` | `ext/search/` | `TerminalSearchController`、`TerminalSearchPreferences`、`SearchExtension`；槽位 `terminal_search_bar` | `TermuxActivity.showTerminalSearch()`/`hideTerminalSearch()`/`refreshTerminalSearch()` |
| `drawer` | `ext/drawer/` | `TerminalDrawerController`、`TermuxSessionsListViewController`、`DrawerConfig`/`DrawerHandleView`/`DrawerColorUtils`、`SessionDetails`、`DrawerExtension`；**不可禁用的核心扩展**；会话详情在后台执行器读取并按视图绑定 token 更新；槽位 `left_drawer`/`drawer_handle` | `TermuxActivity.getDrawer()`（布局访问）、`openSessionsDrawer()`；不要在主线程序列化读 `/proc` |
| `notifications` | `ext/notifications/` | `TerminalNotificationManager`（卡片/后台通知/历史）、三个事件适配器、叠层视图与设置页；`NotificationsExtension` 提供事件转发与 `getManager()` | `TermuxActivity.getTerminalNotificationManager()`、`onCommandFinished`/`onBell`/`onOscNotification` 等转发方法 |
| `volume-keys` | `ext/volumekeys/` | `VolumeKeyActions`（动作派发，`Host` 接口）、`VolumeKeysExtension.perform(...)`、`VolumeKeysPreferencesFragment`；宿主侧状态机留在 `TermuxTerminalViewClient` | `ExtensionHost.isRunning()` 闸门 + `VolumeKeyActions.Host` |
| `menu` | `ext/menu/` | `TerminalMenuAction`/`TerminalMenuItems`/`TerminalMenuConfig`/`TerminalMenuExtension`/`TerminalMenuPreferencesFragment` 与两个有序列表偏好项；`getConfig()` 供宿主查询面板动作与选择工具条动作 | `TermuxActivity.showCommandPalette()`、`getTerminalMenuConfig()` |
| `backup` | `ext/backup/` | `TermuxBackupUtils`（脚本解压与执行）、`BackupPreferencesFragment` | 无 |

---

## 8. 测试守卫（新增功能前后必看）

| 测试 | 路径 | 守卫内容 |
| --- | --- | --- |
| `ExtensionRegistrySourceTest` | `app/src/test/java/com/termux/app/ext/` | 扩展声明的 key 必须存在于 `termux_preferences.xml`；声明的设置页源码必须调用 `isRunning(`；页面声明唯一 |
| `ForkExtensionsTest` | 同上 | 扩展 id 唯一、依赖存在、`preferenceKeys` 唯一非空 |
| `ExtensionGraphTest` / `ExtensionHost` 相关 | `ext/host/` | 依赖拓扑、级联、缺依赖、依赖环 |
| `TerminalActionRunnerTest` | `commands/` | 22 个动作全部有映射且映射到唯一宿主方法 |
| `TerminalMenuItemsTest` / `TerminalMenuConfigTest` / `TerminalMenuActionTest` | `ext/menu/`（测试） | 动作可见性（含扩展可用性）、可用性与属性解析、动作顺序 |
| `SettingsSearchIndexTest` | `fragments/settings/` | 搜索排序与禁用扩展过滤 |
| `PreferenceResetSourceTest` | `fragments/settings/termux/` | 每个设置页都安装长按复位监听（页面清单是「类名 → 路径」映射，移动页面必须同步） |
| `TerminalActionRunnerTest` / `ShellCommandPaletteTest` / `CommandShortcutsTest` / `ShellCommandShortcutTest` | `commands/` | 动作映射、过滤、快捷键解析与覆盖/取消；`ShellCommandCatalog` 需要 `Context`，当前无单测 |
| `SessionSwitchAnimatorTest` | `terminal/` | `session-switch-animation` 取值解析（默认 `slide`、大小写、未知值回退）与两个帧的位移：起止位置正确且两帧始终保持一整屏间距 |
| `ResourceClassNameTest` | `app/src/test/java/com/termux/app/ext/` | 资源文件里写的 `com.termux.*` 类名必须存在（自定义控件标签、`app:fragment`）；移动类后忘记改 XML 会在此失败，而不是真机崩溃 |
| `ShapeTokenTest` | `app/src/test/java/com/termux/app/widget/` | `dimens.xml` 的形状令牌必须等于 `TerminalDialogStyles` 的 Java 常量（配置默认值在无 `Context` 时只能读常量，两侧不一致会让终端菜单与 MD3 对话框圆角漂移） |
| `ConfigSnapshotTest` | `app/src/test/java/com/termux/app/core/config/` | 快照不可变、默认值回退、列表解析与源对象隔离 |
| `ColorResolverTest` | `app/src/test/java/com/termux/app/core/theme/` | `replaceAlpha`/`scaleAlpha` 语义与边界；守卫 `Color.parseColor` 只允许出现在 `ColorResolver` |
| `PreferenceDefaultsSourceTest` | `app/src/test/java/com/termux/app/fragments/settings/termux/` | 默认 true 的开关必须在设置页 XML 声明 `app:defaultValue="true"` |
| `StatusBarPropertySourceTest` | `app/src/test/java/com/termux/app/ext/statusbar/` | 原始属性只由 `ConfigRepository` 通过 `getProperties(false)` 读取；其他 app 源码不得读原始属性 |

---

## 9. 常见重复实现清单（历史踩坑）

| 想做的事 | 已有实现 | 备注 |
| --- | --- | --- |
| 判断扩展是否启用 | `ExtensionHost.get(ctx).isRunning(id)` | 不要读 `SharedPreferences("termux-extensions")` |
| 隐藏禁用扩展的设置项 | `ExtensionPreferences.applyPreferenceVisibility` | 已含空分类收起 |
| 搜索里过滤禁用扩展 | `SettingsSearchIndex.build` | 已按扩展状态过滤 |
| 打开命令面板 | `TermuxActivity.showCommandPalette()` | 四个入口共用 |
| 执行终端菜单动作 | `TerminalActionRunner.run(action)` | 不要新增 switch |
| 显示终端动作列表 | `TermuxActivity.showCommandPalette()` | 右键、菜单键、多选「更多」、快捷键、`F12` 全部走它；旧 `TerminalMenuDialog` 已删除 |
| 按键转成可比较的记号 | `keyboard/NavigationKeys.tokenOf` / `normalizeToken` | 前导键与列表键位共用；字母区分大小写 |
| 显示键盘键位提示 | `KeyboardNavigationController` + `KeyboardHintView` | 不要在命令面板或对话框里再写一份提示 |
| 可被键盘选中的行 | `TerminalDialogStyles.createSelectableRowBackground` + 行视图 `setSelected` | 不要依赖 `ListView` 选择器：面板把选择器设为透明，触摸模式下键盘选中不会绘制 |
| 对话框按钮的焦点态 | `TerminalDialogStyles.createFocusableButtonBackground` | 不要给每个对话框自行写 `StateListDrawable` |
| 显示当前虚拟按键面板 | `ExtraKeysPanelIndicatorView` + `TermuxActivity.updateExtraKeysPanelIndicator()` | 不要在 XML 里另加页码控件或自行读 `extra-keys-*` 属性 |
| 判断是否连接了鼠标 | `PointerDevices.isPointerSources` / `TermuxActivity.isPointerDeviceConnected()` | 不要在别处枚举 `InputManager` 的设备，也不要按 `Configuration` 或 `InputDevice.getKeyboardType()` 猜 |
| 列表内 vim 键位 | `NavigationKeymap.Matcher` | 会话抽屉、命令面板、最近通知、设置页共用，不要各写一套 `g g` 超时 |
| 切换软键盘 | `ShellCommandHost.toggleSoftKeyboard()` → `onToggleSoftKeyboardRequest()` | 直接调 Activity 的私有同名方法会递归 |
| 实现音量键动作 | `ext.volumekeys.VolumeKeyActions.perform(...)` | 不要在 `TermuxTerminalViewClient` 里再写 `switch (action)` |
| 切换会话 | `TermuxTerminalSessionActivityClient.switchToSession(forward, animate)` | 手势、快捷键与命令面板传 `animate=true`；抽屉点选与关闭会话后的自动切换不传，直接 `setCurrentSession` |
| 解析颜色 / 主题引用 | `ColorResolver.resolve` | dialogs、通知、设置页共用 |
| 取主题色（`?attr/colorPrimary` 等） | `TerminalDialogStyles.themeColor(context, attr, fallback)` | 不要自己 `obtainStyledAttributes` 或用硬编码颜色 |
| 终端内对话框（菜单、命名、通知历史） | `TerminalDialogBuilder` + `TerminalDialogStyles` | 不要新写 `Dialog` 窗口、按钮栏与尺寸计算 |
| 对话框圆角与行圆角 | `@dimen/termux_dialog_corner_radius`、`@dimen/termux_row_corner_radius` | 不要在 XML/代码里写死 dp |
| 应用级提示对话框 | `MaterialAlertDialogBuilder`（主题已含 `TermuxAlertDialogStyle`） | 不要用 `android.app.AlertDialog.Builder`，否则圆角与按钮样式不随令牌 |
| 打开设置页 | `SettingsActivity` + `SettingsSearchNavigation` | 不要 `startActivity` 绕过校验 |
| 抽屉颜色 | `TerminalDrawerController.get*Color()` | 不要在适配器里重算 |
| 打开/关闭抽屉 | `DrawerExtension.openDrawer()`/`closeDrawer()`（`TermuxActivity.openSessionsDrawer()` 转发） | 不要直接操作 `DrawerLayout` 的开合 |
| 取扩展实例 | `ExtensionHost.get(ctx).findRunning(XxxExtension.class)` | 不要写 `instanceof` 强转，`findRunning` 同时完成「是否启用」判断 |

---

## 10. 界面形状与对话框（`com.termux.app.widget`）

| 类 | 路径 | 职责 | 不要重复实现 |
| --- | --- | --- | --- |
| `TerminalDialogStyles` | `widget/TerminalDialogStyles.java` | 形状令牌（`DIALOG_CORNER_DP`/`ROW_CORNER_DP` 与 `dimens.xml` 对齐，`chipCornerRadiusPx`）、dp 换算、主题色读取、按会话配色的对话框背景/强调色重载、行按下/焦点/选中态、可被键盘选中的行背景（`createSelectableRowBackground`）与按钮焦点背景（`createFocusableButtonBackground`） | 不要在别处写 `GradientDrawable` 圆角或 `obtainStyledAttributes`，也不要自己拼 `state_selected`/`state_focused` 的状态表 |
| `TerminalDialogBuilder` | `widget/TerminalDialogBuilder.java` | 终端内对话框的窗口、标题、自动滚动正文（`setScrollable(false)` 供自带列表的调用方关闭）、按钮栏与尺寸限制（`Style` 描述配色与半径）、可聚焦按钮与 `setOnDismissListener` 关闭清理 | 不要新写 `Dialog` + `setLayout` + 透明窗口背景的组合，也不要另外给对话框按钮加焦点态 |
| `TerminalTextInputDialog` | `widget/TerminalTextInputDialog.java` | 跟随终端配色的单行文本输入（重命名/新建命名会话） | 不要回到只读模块的 `TextInputDialogUtils` |
| `ThemeOverlay.Termux.Dialog` / `TermuxAlertDialogStyle` | `res/values/themes.xml` | 平台与 Material 3 对话框的圆角与按钮样式 | 不要再设 `shapeAppearanceOverlay` 试图改对话框圆角（对话框读 `alertDialogStyle` 的 `shapeAppearance`） |
| `TermuxActivityRootView.WindowInsetsListener` | `terminal/TermuxActivityRootView.java` | 记录状态栏高度，其余 inset 交给根布局的 `fitsSystemWindows` | 不要在 inset 监听器里 `setPadding`：每次调用都会 `requestLayout`，键盘弹起时会与底部 margin 校正互相触发而闪烁；刘海模式见 `TermuxActivity.setDisplayCutoutMode()` |
