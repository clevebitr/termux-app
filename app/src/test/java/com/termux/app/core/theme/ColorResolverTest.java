package com.termux.app.core.theme;

import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 目的 — 验证不依赖 Android 运行时的纯 alpha 运算，避免各界面再次各自实现颜色算术。
 *
 * <p>行为 — 覆盖替换 alpha 与按比例缩放 alpha 的边界值与语义差异。</p>
 *
 * <p>约束 — 测试只使用整型位运算，不调用需要 Android 框架实现的静态方法。</p>
 */
public class ColorResolverTest {

    @Test
    public void testReplaceAlphaReplacesTheAlphaChannel() {
        Assert.assertEquals(0x8000FF00, ColorResolver.replaceAlpha(0xFF00FF00, 0x80));
        // A color without an alpha channel, like the value that a color scheme may contain.
        Assert.assertEquals(0xB300FF00, ColorResolver.replaceAlpha(0x0000FF00, 0xB3));
        Assert.assertEquals(0x0000FF00, ColorResolver.replaceAlpha(0xFF00FF00, 0));
        Assert.assertEquals(0xFF00FF00, ColorResolver.replaceAlpha(0xFF00FF00, 0xFF));
        // Out of range values must not wrap around into a fully transparent or a fully opaque color.
        Assert.assertEquals(0x0000FF00, ColorResolver.replaceAlpha(0xFF00FF00, -10));
        Assert.assertEquals(0xFF00FF00, ColorResolver.replaceAlpha(0xFF00FF00, 300));
    }

    @Test
    public void testReplaceAlphaAcceptsAFactor() {
        Assert.assertEquals(0x8000FF00, ColorResolver.replaceAlpha(0xFF00FF00, 0.5f));
        Assert.assertEquals(0x0000FF00, ColorResolver.replaceAlpha(0xFF00FF00, -1f));
        Assert.assertEquals(0xFF00FF00, ColorResolver.replaceAlpha(0xFF00FF00, 2f));
    }

    @Test
    public void testScaleAlphaMultipliesTheExistingAlpha() {
        Assert.assertEquals(0x4000FF00, ColorResolver.scaleAlpha(0x8000FF00, 0.5f));
        Assert.assertEquals(0x0000FF00, ColorResolver.scaleAlpha(0xFF00FF00, 0f));
        Assert.assertEquals(0x8000FF00, ColorResolver.scaleAlpha(0xFF00FF00, 0.5f));
    }

    @Test
    public void testColorParsingStaysInColorResolver() throws IOException {
        List<String> offenders = new ArrayList<>();
        Path sourceRoot = Paths.get("src/main/java");
        Assert.assertTrue("The source root must exist, looked in " + sourceRoot.toAbsolutePath(),
            Files.isDirectory(sourceRoot));
        try (Stream<Path> files = Files.walk(sourceRoot)) {
            files.filter(path -> path.toString().endsWith(".java")).forEach(path -> {
                if (path.getFileName().toString().equals("ColorResolver.java")) return;
                try {
                    String source = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
                    String withoutBlockComments = source.replaceAll("(?s)/\\*.*?\\*/", "");
                    String code = withoutBlockComments.replaceAll("(?m)//.*$", "");
                    if (code.contains("Color.parseColor(")) {
                        offenders.add(sourceRoot.relativize(path).toString());
                    }
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
        Assert.assertTrue("Color.parseColor must only be called from ColorResolver, found in: " + offenders,
            offenders.isEmpty());
    }
}
