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

## 3. 注释补充

- Java 使用 Javadoc，Kotlin 使用 KDoc，统一按「目的 — 行为 — 约束」组织：先说明存在目的，再说明行为，
  最后说明调用约束与副作用。
- 未完成事项使用 `TODO(里程碑编号)` 标注，禁止使用 `FIXME`、`XXX` 等含义不明的标记。

## 4. 构建与验证

1. 本机环境：JDK 21、Gradle wrapper、无 Android SDK 与 NDK、无 `adb`。Android NDK 只提供 linux-x86_64
   宿主工具链，无法在 Termux aarch64 上运行，因此本机无法完成 `app/` 的完整构建。
2. 本机具备构建条件时，`app/` 的改动须执行：

   ```
   ./gradlew :app:assembleDebug :app:testDebugUnitTest
   ```

3. 本机不具备条件时，以 CI 结果为准；未执行构建或测试时，禁止使用「已验证」「已通过」「确认可用」等表述，
   须写明「未验证」及原因。
4. 只读模块的完整构建、签名校验与设备侧行为以 CI 与真机结果为准。

## 5. 文档

| 文档 | 职责 | 更新时机 |
| --- | --- | --- |
| `.agents/docs/api-index.md` | 已有 API 与工具类索引，防止重复实现 | 新增、移动或废弃对外 API 时 |
| `.agents/docs/extension-api.md` | 扩展框架的接口、槽位与迁移记录 | 扩展接口变化时 |
| `.agents/docs/keyboard-compat.md` | 键盘与输入法兼容层的设计 | 输入路径变化时 |

- 新增类、接口或工具方法之前必须先查 `.agents/docs/api-index.md`，已登记的能力一律复用，不得另写同义实现。
- 代码级踩坑写入 `.agents/memories/codes/模块名-代码文件名.md`，并在对应代码处留下两行指针；架构级踩坑与
  豁免记录写入 `.agents/memories/architecture/`。
- 文档与代码不一致时，先修正文档，再修改代码。

## 6. 提交与自检

- 一个提交只做一件事；一次改动只升级一组相关依赖。
- 提交前确认：只读模块未被改动（或已取得书面豁免并单独提交）、`app/` 改动已逐项提交、构建装配改动单独提交、
  相关文档已同步、工作区无本次提交之外的多余改动。
