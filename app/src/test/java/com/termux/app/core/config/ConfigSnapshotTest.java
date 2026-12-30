package com.termux.app.core.config;

import com.termux.app.testing.LoggingTestBase;

import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Properties;

/**
 * 目的 — 验证配置快照的不可变性与读取语义，确保属性解析只依赖同一份快照。
 *
 * <p>行为 — 覆盖字符串、布尔、整数、列表与默认值回退，以及源对象或返回副本的修改不会反向影响快照。</p>
 *
 * <p>约束 — 纯 JVM 单测，不依赖 Android Context 或磁盘文件。</p>
 */
public class ConfigSnapshotTest extends LoggingTestBase {

    private static Properties sampleProperties() {
        Properties properties = new Properties();
        properties.setProperty("string-value", "hello");
        properties.setProperty("boolean-true", "true");
        properties.setProperty("boolean-invalid", "yes");
        properties.setProperty("int-value", "42");
        properties.setProperty("int-out-of-range", "999");
        properties.setProperty("list-value", "Title, bell,title, ,session-exit");
        properties.setProperty("empty-value", "");
        return properties;
    }

    @Test
    public void testStringAndBooleanDefaults() {
        ConfigSnapshot snapshot = ConfigSnapshot.from(sampleProperties());

        Assert.assertEquals("hello", snapshot.getString("string-value", null));
        Assert.assertEquals("fallback", snapshot.getString("missing", "fallback"));
        Assert.assertTrue(snapshot.getBoolean("boolean-true", false));
        // Boolean.parseBoolean treats a non-"true" value as false, matching the existing property semantics.
        Assert.assertFalse(snapshot.getBoolean("boolean-invalid", true));
        Assert.assertTrue(snapshot.getBoolean("missing", true));
        Assert.assertTrue(snapshot.getBoolean("empty-value", true));
    }

    @Test
    public void testIntegerRangeValidation() {
        ConfigSnapshot snapshot = ConfigSnapshot.from(sampleProperties());

        Assert.assertEquals(42, snapshot.getInt("ConfigSnapshotTest", "int-value", 10, 0, 100));
        Assert.assertEquals(10, snapshot.getInt("ConfigSnapshotTest", "int-out-of-range", 10, 0, 100));
        Assert.assertEquals(10, snapshot.getInt("ConfigSnapshotTest", "missing", 10, 0, 100));
        Assert.assertEquals(10, snapshot.getInt("ConfigSnapshotTest", "empty-value", 10, 0, 100));
    }

    @Test
    public void testCommaSeparatedList() {
        ConfigSnapshot snapshot = ConfigSnapshot.from(sampleProperties());

        Assert.assertEquals(Arrays.asList("title", "bell", "session-exit"),
            snapshot.getList("list-value", null));
        Assert.assertEquals(Arrays.asList("a", "b"), ConfigSnapshot.parseList("A, b, a"));
        Assert.assertEquals(Collections.emptyList(), ConfigSnapshot.parseList(null));
        Assert.assertEquals(Collections.emptyList(), ConfigSnapshot.parseList(" , "));
    }

    @Test
    public void testSnapshotIsImmutable() {
        Properties source = sampleProperties();
        ConfigSnapshot snapshot = ConfigSnapshot.from(source);

        source.setProperty("string-value", "changed");
        Assert.assertEquals("hello", snapshot.getString("string-value", null));

        Properties copy = snapshot.toProperties();
        copy.setProperty("string-value", "changed-again");
        Assert.assertEquals("hello", snapshot.getString("string-value", null));
        Assert.assertTrue(snapshot.contains("empty-value"));
        Assert.assertFalse(snapshot.contains("missing"));
    }

    @Test
    public void testNullPropertiesProduceAnEmptySnapshot() {
        ConfigSnapshot snapshot = ConfigSnapshot.from(null);
        Assert.assertFalse(snapshot.contains("string-value"));
        Assert.assertEquals("fallback", snapshot.getString("string-value", "fallback"));
    }
}
