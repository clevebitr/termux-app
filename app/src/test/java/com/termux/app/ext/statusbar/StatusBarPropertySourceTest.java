package com.termux.app.ext.statusbar;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.Assert;
import org.junit.Test;

/**
 * 目的 — 守卫 fork 属性只从 {@code ConfigRepository} 的原始属性快照读取，不读被共享库过滤的缓存，也不在别处
 * 自行读盘。
 *
 * <p>行为 — 检查 {@code ConfigRepository} 使用 {@code getProperties(false)}；扫描整个 {@code app} 源码，要求
 * {@code getProperties(true)}、{@code getProperties(false)} 与 {@code getTermuxPropertyValue()} 不得出现在
 * {@code ConfigRepository} 之外；检查配置解析器与刷新入口使用快照。</p>
 *
 * <p>约束 — 纯源码扫描，不依赖 Android Context；文件路径以模块目录 {@code app/} 为工作目录。</p>
 */
public class StatusBarPropertySourceTest {

    private static final Path SOURCE_ROOT = Paths.get("src/main/java");

    private static final Path CONFIG_REPOSITORY_SOURCE =
        SOURCE_ROOT.resolve("com/termux/app/core/config/ConfigRepository.java");

    private static final String[] CONFIGURATION_SOURCES = new String[]{
        "com/termux/app/ext/statusbar/StatusBarController.java",
        "com/termux/app/ext/notifications/TerminalNotificationManager.java",
        "com/termux/app/ext/drawer/TerminalDrawerController.java",
        "com/termux/app/ext/menu/TerminalMenuExtension.java",
        "com/termux/app/ext/notifications/RecentNotificationsDialog.java",
        "com/termux/app/fragments/settings/SettingsKeyboardNavigation.java",
        "com/termux/app/TermuxActivity.java",
        "com/termux/app/activities/SettingsActivity.java",
        "com/termux/app/TermuxApplication.java",
    };

    private static String readSource(Path path) throws IOException {
        Assert.assertTrue("The source file must be readable for this test, looked in \""
            + path.toAbsolutePath() + "\"", Files.exists(path));
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static String stripComments(String source) {
        String withoutBlock = source.replaceAll("(?s)/\\*.*?\\*/", "");
        return withoutBlock.replaceAll("(?m)//.*$", "");
    }

    @Test
    public void testPropertiesAreReadFromDiskAndNotFromTheFilteredCache() throws IOException {
        String repository = stripComments(readSource(CONFIG_REPOSITORY_SOURCE));

        Assert.assertTrue(
            "ConfigRepository must read the properties with getProperties(false), since the cached properties "
                + "only contain the keys of TERMUX_APP_PROPERTIES_LIST, which does not include the keys of the fork",
            repository.contains(".getProperties(false)"));
        Assert.assertFalse(
            "ConfigRepository must not read the properties with getProperties(true)",
            repository.contains(".getProperties(true)"));
    }

    @Test
    public void testOnlyConfigRepositoryReadsRawProperties() throws IOException {
        Assert.assertTrue("The source root must exist, looked in " + SOURCE_ROOT.toAbsolutePath(),
            Files.isDirectory(SOURCE_ROOT));

        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(SOURCE_ROOT)) {
            files.filter(path -> path.toString().endsWith(".java")).forEach(path -> {
                if (path.toAbsolutePath().equals(CONFIG_REPOSITORY_SOURCE.toAbsolutePath())) return;
                try {
                    String source = stripComments(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
                    if (source.contains(".getProperties(false)")
                        || source.contains(".getProperties(true)")
                        || source.contains("getTermuxPropertyValue(")) {
                        offenders.add(SOURCE_ROOT.relativize(path).toString());
                    }
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
        Assert.assertTrue("Only ConfigRepository may read raw termux.properties, found in: " + offenders,
            offenders.isEmpty());
    }

    @Test
    public void testConfigurationsUseTheSharedSnapshot() throws IOException {
        for (String relative : CONFIGURATION_SOURCES) {
            String source = stripComments(readSource(SOURCE_ROOT.resolve(relative)));
            Assert.assertTrue(relative + " must use the shared ConfigRepository snapshot",
                source.contains("ConfigRepository.get()"));
        }
    }
}
