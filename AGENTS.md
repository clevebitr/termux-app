# AGENTS.md

本文件只补充本仓库特有的约束。代码风格、注释、提交、文档、架构与行事风格等通用规范以根工作规范为准；
两者冲突时以本文件为准，用户当次指令优先于两者。

## 1. 模块边界

1. `terminal-view/`、`terminal-emulator/`、`termux-shared/` 为上游只读模块：不得修改其源码、资源与构建脚本，
   也不得在其中新增属性、资源或接口。新能力一律在 `app/` 内实现。
2. 交付目标为 `app/`。`app/` 的改动须逐项单独提交，不得与其他改动混在一个提交中。
3. 只读模块只允许以下三种用法，且须在 `.agents/memories/architecture` 记录：
   - 只读依赖：以 Gradle 依赖方式引用，例如 `implementation project(":terminal-view")`；
   - 包装层：在 `app/` 内包裹或继承，仅通过公开 API 或受保护方法实现行为，禁止以反射改写；
   - 复制基线：复制源码并迁移包名，仅当需求方书面确认后执行。
4. 确需修改只读模块时，须先取得需求方书面豁免，单独提交，并把豁免范围与理由写入
   `.agents/memories/architecture`。
5. 构建装配文件（`settings.gradle`、`gradle.properties`、根 `build.gradle`）如需改动，必须单独提交，
   并在提交信息中说明目的与影响范围。
6. 禁止修改 `.github/workflows/` 下的工作流，除非需求方明确要求。

## 2. 上游基准

- 本仓库是 `termux/termux-app` 的 fork。当前浅克隆的基准提交为 `ce1dcaa`（上游，2026-10-19），
  其后的提交为本分支改动。
- 与上游存在差异属预期，但差异须来自实际需求；审核差异时重点检查只读模块的改动、被删除的上游文件与
  失效的 fork 代码。
- 同步上游前先审阅差异，不得直接覆盖 fork 特性。

## 3. 新功能开发规范

### 3.1 先查、先复用、保持轻量

- 写代码前先查 `.agents/docs/api-index.md`（含第 8 节守卫测试与第 9 节常见重复实现）和本文第 7 节工具类地图；
  已有能力一律复用，不得另写同义实现。
- 沿用现有实现路径，优先补现有类/扩展的一小段逻辑，不新造框架、事件总线、Controller 体系或通用抽象；
  没有至少两个真实调用方的抽象直接删除。
- 新增功能优先做成 `ext/<feature>/` 下的独立 `Extension`；只有基础能力（配置、颜色、命令、键盘、通用控件）
  才放进 `core/`、`commands/`、`keyboard/`、`widget/`。
- 一个提交只做一件事；一个功能涉及多个独立修复/优化时拆成多个小提交，能回退。

### 3.2 分层与依赖方向

目标依赖方向为：

```
core/*（不依赖 Activity、ext/、terminal/、commands/、keyboard/）
  ↑
ext/api、commands、keyboard、widget
  ↑
ext/* 功能包与 terminal/ 控制器
  ↑
TermuxActivity（只做装配、生命周期转发与宿主接口）
```

- `core/config`、`core/theme` 不得依赖 `TermuxActivity`、`ext/`、`terminal/` 或任何界面类。
- 扩展只依赖 `core/*`、`ext/api`、自身包与只读模块公开 API；不得新增对 `TermuxActivity` 的强转、字段访问、
  视图 ID 直查或跨扩展调用。需要宿主能力时给 `ExtensionContext`/窄接口加最小方法，并在
  `.agents/docs/extension-api.md` 记录。
- 共享工具放对应基础包，不要在功能包里复制一份；不要为新功能把业务逻辑塞进 `TermuxActivity`，只允许加
  必要的薄转发方法。现有历史耦合不要扩大，改到相关代码时可顺手收窄。
- 配置模型/解析器优先放 `core/config` 或功能包内，但必须只从 `ConfigSnapshot` 取值，不自行读文件。

### 3.3 代码风格与语法

- 使用 Java 8 基础语法与 Android/标准库 API；优先 `for`/`if`/小方法，不引入新依赖、反射、隐藏 API、动态代理、
  复杂泛型或流式链，除非有明确必要并记录原因。
- 与所在模块及原项目原生代码风格保持一致：命名、缩进、括号、导入顺序、异常处理和 Javadoc 语言按周边文件
  写法来；不要顺手重排、重格式化与本次无关的代码。
- Java 使用 Javadoc，Kotlin 使用 KDoc，按「目的 — 行为 — 约束」组织；注释说明意图与约束，不复述字面代码。
- 删除死代码、注释掉的代码和多余导入；未完成事项用 `TODO(里程碑编号)`，禁止 `FIXME`、`XXX`。

### 3.4 性能与生命周期

- 主线程禁止读盘、读 `/proc`、解析 `termux.properties`、访问网络或做长耗时同步操作；周期采样用单线程
  `Executor`，结果校验生命周期/配置代际后 `post` 回主线程。
- 热路径（`onDraw`/`onMeasure`/`onKeyDown`/`onTouch`/`onTextChanged`/定时 tick）禁止重复解析字符串/颜色/属性、
  编译正则、创建大量临时对象；配置从 `ConfigSnapshot` 一次解析，结果缓存复用。
- 所有 `Handler` 回调、`Drawable`/`Bitmap`/`Animator`、监听器、`Executor`、`Runnable` 必须在
  `onDisable()`/`onDestroy()`/视图销毁处显式移除或释放；集合/缓存按可见性或配置变化更新，不在每次刷新重绑整表。
- 输入热路径优先一次查表（如 `CommandShortcuts.commandIdFor`），不要逐条匹配所有命令；触摸/按键处理不要查询
  扩展状态后反复解析依赖图或读 `SharedPreferences`。

### 3.5 配置、资源与测试

- 读属性只用 `ConfigRepository.get().current()` / `ConfigSnapshot`；不在共享库列表内的 fork 键放
  `core/config/PropertyKeys`，已由只读模块声明的键继续用 `TermuxPropertyConstants`；解析器提供
  `parseSnapshot(ConfigSnapshot)`。
- 设置页沿用 `ExtensionPreferencesFragment`、`TermuxPropertyPreferenceDataStore`、
  `ResettablePreferenceDataStore`、`PreferenceResetUtils`、`PreferenceAccentUtils`、`SettingsSearchIndex`/
  `SettingsSearchNavigation`；默认 true 的开关必须在 XML 声明 `app:defaultValue="true"`。
- 新增界面文本同时补 `values/strings.xml` 与 `values-zh/strings.xml`；可见行为变化同步 `FORK.md`。
- 新纯逻辑写 JVM 单测；影响设置页/扩展/动作的行为优先补源码守卫测试。新增或移动对外 API 时同步更新
  `.agents/docs/api-index.md`，接口变化更新 `.agents/docs/extension-api.md`。

## 4. 构建与验证

1. 本机环境：JDK 21、Gradle wrapper、Android SDK；Android NDK 使用 Termux 可运行的 aarch64 社区版
   `termux-ndk` r30（当前位于 `~/opt/android-ndk-r30`）。`local.properties` 指向 `sdk.dir` 与 `ndk.dir`；
   项目 `gradle.properties` 的 `ndkVersion` 为 29.x 时用 `-PndkVersion=30.0.16248370` 覆盖。
2. 本机构建与单测命令：

   ```
   ./gradlew -PndkVersion=30.0.16248370 :app:assembleDebug :app:testDebugUnitTest
   ```

   若本机没有可用 NDK 或离线依赖，仍以 CI 结果为准；未执行构建或测试时禁止使用「已验证」「已通过」「确认可用」
   等表述，须写明「未验证」及原因。
3. 本机已知 `FileReceiverActivityTest.testIsSharedTextAnUrl` 在 Robolectric teardown 阶段因
   `ShadowActivityThread.reset: ActivityThread not set` 失败，属环境问题；新增/修改测试应确保其余测试通过，
   最终以 CI 与真机结果为准。
4. 只读模块的完整构建、签名校验与设备侧行为以 CI 与真机结果为准。

## 5. 文档

| 文档 | 职责 | 更新时机 |
| --- | --- | --- |
| `.agents/docs/api-index.md` | 已有 API 与工具类索引（含守卫测试与常见重复实现） | 新增、移动或废弃对外 API 时 |
| `.agents/docs/extension-api.md` | 扩展框架的接口、槽位与迁移记录 | 扩展接口变化时 |
| `.agents/docs/keyboard-compat.md` | 键盘与输入法兼容层的设计 | 输入路径变化时 |
| `.agents/docs/ui-spec.md` | 界面设计规范：颜色、令牌、组件、键盘模型、状态与验收 | 新增或修改界面组件、颜色与形状令牌、键盘交互时 |

- 新增类、接口或工具方法之前必须先查 `.agents/docs/api-index.md`，已登记的能力一律复用。
- 代码级踩坑写入 `.agents/memories/codes/模块名-代码文件名.md`，并在对应代码处留下两行指针；架构级踩坑与
  豁免记录写入 `.agents/memories/architecture/`。
- 文档与代码不一致时，先修正文档，再修改代码。

## 6. 提交与自检

- 一个提交只做一件事；一次改动只升级一组相关依赖。
- 提交前确认：只读模块未被改动（或已取得书面豁免并单独提交）、`app/` 改动已逐项提交、构建装配改动单独提交、
  相关文档已同步、工作区无本次提交之外的多余改动。

## 7. 工具类地图

按场景查入口；详细职责与「不要重复实现」见 `.agents/docs/api-index.md`。

| 场景 | 首选入口 | 关键约束 |
| --- | --- | --- |
| 配置读取/刷新 | `core/config/ConfigRepository`、`ConfigSnapshot`、`PropertyKeys`；`TermuxAppSharedProperties`（只读共享库属性） | 不自行 `Properties.load`、不调用 `getProperties(true/false)`；解析器用 `parseSnapshot` |
| 颜色与主题 | `core/theme/ColorResolver`（`resolve`/`replaceAlpha`/`scaleAlpha`）；`widget/TerminalDialogStyles.themeColor`；`res/values/dimens.xml` 形状令牌 | 不手写 `Color.parseColor`、alpha 位运算、圆角/颜色混合 |
| 对话框与输入 | `widget/TerminalDialogBuilder`、`TerminalDialogStyles`、`TerminalTextInputDialog` | 不新写 `Dialog`/按钮栏/尺寸计算，不回退到旧 `TextInputDialogUtils` |
| 命令、菜单、快捷键 | `commands/CommandShortcuts`（`commandIdFor`/`shortcutFor`）、`ShellCommandShortcut`、`ShellCommandCatalog`、`ShellCommandHost`、`ShellCommandPalette`、`TerminalActionRunner`；`ext/menu/TerminalMenuAction`、`TerminalMenuItems`、`TerminalMenuConfig` | 快捷键只解析一次并查表；动作分发只走 `TerminalActionRunner`；不新增第二套动作表/快捷键解析 |
| 键盘、IME、导航 | `keyboard/NavigationKeymap`、`NavigationKeys`、`KeyboardNavigationController`、`KeyboardHintView`、`SettingsKeyboardNavigation`；`terminal/TermuxTerminalViewClient.resolveInputType`；`termux-shared/KeyboardUtils`、`ExtraKeysView` | 前导键/列表 vim 共用 `NavigationKeymap`；输入类型只由 `resolveInputType` 决定；不另写软键盘判定 |
| 扩展框架 | `ext/api/Extension`、`ExtensionContext`；`ext/host/ExtensionHost`（状态/`findRunning`）、`ExtensionManager`（生命周期）、`ExtensionPreferences`；`ForkExtensions`；`ExtensionPreferencesFragment` | 扩展放 `ext/<feature>/` 并注册；启用状态只查 `ExtensionHost`；禁用清理所有监听器/Executor/视图；每个设置页首行进 `isRunning` 闸门 |
| 会话、窗口、抽屉、分屏、搜索 | `terminal/TermuxTerminalSessionActivityClient`、`TermuxTerminalFrame`、`TerminalPaneHost`/`TwoPaneTerminalLayout`、`SessionSwitchAnimator`；`ext/drawer/TerminalDrawerController`、`DrawerConfig`、`SessionDetails`；`ext/split/TerminalSplitScreenController`；`ext/search/TerminalSearchController` | 会话操作走 session client；不直接操作 `TermuxService` 会话列表或 `DrawerLayout` 开合；开关/监听器成对清理 |
| 通知与状态栏 | `ext/notifications/TerminalNotificationManager`、`NotificationPolicy`、`NotificationConfig`、`NotificationOverlayView`、`OscNotificationHandler`、`ExitCodeNotifier`/`AppEventNotifier`/`BackgroundNotifier`；`ext/statusbar/StatusBarConfig`、`StatusBarController`、`StatusBarView`、`StatusBarMetrics`、`SparklineView` | 通知只经 manager；状态栏采样在后台执行器，更新前校验生命周期代际；颜色加载时缓存，tick 不解析字符串 |
| 设置页与偏好 | `fragments/settings/ExtensionPreferencesFragment`、`TermuxPropertyPreferenceDataStore`、`ResettablePreferenceDataStore`、`PreferenceResetUtils`、`PreferenceAccentUtils`、`SettingsSearchIndex`、`SettingsSearchNavigation` | 继承既有基类/DataStore；长按复位走接口；默认值在 XML 与共享库列表一致；不新建 Settings Activity |
| 通用工具与只读能力 | `com.termux.shared.logger.Logger`、`DataUtils`、`FileUtils`、`ViewUtils`、`KeyboardUtils`、`SharedPreferenceUtils`、`TermuxConstants`、`MarkdownUtils`；`TermuxPropertyConstants` | 直接复用公开工具；不为已有能力再包一层同名工具；只读模块只读使用 |
| 测试守卫 | 见 `.agents/docs/api-index.md` 第 8 节（`ConfigSnapshotTest`、`ColorResolverTest`、`PreferenceDefaultsSourceTest`、`StatusBarPropertySourceTest`、`ExtensionRegistrySourceTest` 等） | 新增功能补纯逻辑单测；移动类/资源/属性键时同步更新守卫 |

**工具地图维护规则**：新增、移动或废弃共享工具类时，同步更新本表与 `.agents/docs/api-index.md`；功能包内部私有类不强制入表。
