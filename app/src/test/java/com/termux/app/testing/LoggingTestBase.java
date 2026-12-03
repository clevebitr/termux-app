package com.termux.app.testing;

import com.termux.shared.logger.Logger;

import org.junit.After;
import org.junit.Before;

/**
 * 目的 — 为解析配置的单元测试提供统一的日志开关，避免每个测试重复声明同一个 `@Before`/`@After` 对。
 *
 * <p>行为 — 每个测试开始前把日志级别设为关闭，结束后恢复为测试前的级别，使解析告警不会混入测试输出，也不会改变
 * 其他测试的日志设置。</p>
 *
 * <p>约束 — 只供测试继承；子类不得再声明同名的 `disableLogging`/`restoreLogging`，否则会与基类的生命周期方法重复。</p>
 */
public abstract class LoggingTestBase {

    private int mPreviousLogLevel;

    @Before
    public void disableLogging() {
        mPreviousLogLevel = Logger.getLogLevel();
        Logger.setLogLevel(null, Logger.LOG_LEVEL_OFF);
    }

    @After
    public void restoreLogging() {
        Logger.setLogLevel(null, mPreviousLogLevel);
    }
}
