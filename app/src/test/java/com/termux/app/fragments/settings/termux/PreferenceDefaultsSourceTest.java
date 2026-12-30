package com.termux.app.fragments.settings.termux;

import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Assert;
import org.junit.Test;

/**
 * 目的 — 守卫默认值为 true 的开关在设置页 XML 中声明相同的默认值，避免界面显示与真实行为相反。
 *
 * <p>行为 — 遍历共享库默认 true 布尔属性列表，在包含这些开关的设置页资源中检查对应
 * {@code SwitchPreferenceCompat} 标签包含 {@code app:defaultValue="true"}；未在设置页暴露的键自动跳过。</p>
 *
 * <p>约束 — 纯源码检查，不依赖 Android Context；文件路径以模块目录 {@code app/} 为工作目录。</p>
 */
public class PreferenceDefaultsSourceTest {

    private static final String[] PREFERENCE_FILES = new String[]{
        "src/main/res/xml/termux_appearance_preferences.xml",
        "src/main/res/xml/termux_builtin_vt_preferences.xml",
        "src/main/res/xml/termux_keyboard_preferences.xml",
        "src/main/res/xml/termux_terminal_view_preferences.xml"
    };

    private static String read(Path path) throws IOException {
        Assert.assertTrue("The preference file must exist: " + path.toAbsolutePath(), Files.exists(path));
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    @Test
    public void testDefaultTrueSwitchesDeclareTheirDefaultValue() throws IOException {
        StringBuilder all = new StringBuilder();
        for (String file : PREFERENCE_FILES) {
            all.append(read(Paths.get(file))).append('\n');
        }
        String xml = all.toString();

        for (String key : TermuxPropertyConstants.TERMUX_DEFAULT_TRUE_BOOLEAN_BEHAVIOUR_PROPERTIES_LIST) {
            Pattern pattern = Pattern.compile("<SwitchPreferenceCompat\\b[^>]*app:key=\"" + Pattern.quote(key) + "\"[^>]*>");
            Matcher matcher = pattern.matcher(xml);
            if (!matcher.find()) continue;
            Assert.assertTrue("The switch for \"" + key + "\" must declare app:defaultValue=\"true\"",
                matcher.group().contains("app:defaultValue=\"true\""));
        }
    }
}
