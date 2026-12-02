package com.termux.app.terminal;

import com.termux.shared.logger.Logger;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests the mapping of the `session-switch-animation` property and the offsets of the two frames of the session
 * switching animation.
 *
 * <p>The offsets are the only part of the animation that no device is needed to verify, and they decide whether
 * the animation looks like a slide between two screens or like two frames that drift apart: the old frame has to
 * move away while the new one arrives, and both have to keep exactly one screen of distance between them.</p>
 */
public class SessionSwitchAnimatorTest {

    private static final int WIDTH = 1080;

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

    @Test
    public void testTheAnimationIsOnByDefault() {
        Assert.assertEquals(SessionSwitchAnimator.Mode.SLIDE, SessionSwitchAnimator.Mode.parse(null));
        Assert.assertEquals(SessionSwitchAnimator.Mode.SLIDE, SessionSwitchAnimator.Mode.parse(""));
        Assert.assertEquals(SessionSwitchAnimator.Mode.SLIDE, SessionSwitchAnimator.Mode.parse("  "));
    }

    @Test
    public void testTheModeValuesAreCaseInsensitiveAndTrimmed() {
        Assert.assertEquals(SessionSwitchAnimator.Mode.NONE, SessionSwitchAnimator.Mode.parse("none"));
        Assert.assertEquals(SessionSwitchAnimator.Mode.NONE, SessionSwitchAnimator.Mode.parse(" NONE "));
        Assert.assertEquals(SessionSwitchAnimator.Mode.SLIDE, SessionSwitchAnimator.Mode.parse("Slide"));
    }

    @Test
    public void testAnUnknownModeFallsBackToTheDefault() {
        Assert.assertEquals(SessionSwitchAnimator.Mode.SLIDE, SessionSwitchAnimator.Mode.parse("fade"));
        Assert.assertEquals(SessionSwitchAnimator.Mode.SLIDE, SessionSwitchAnimator.Mode.parse("true"));
    }

    @Test
    public void testTheModeValueRoundTrips() {
        Assert.assertEquals("slide", SessionSwitchAnimator.Mode.SLIDE.value());
        Assert.assertEquals("none", SessionSwitchAnimator.Mode.NONE.value());
        Assert.assertEquals(SessionSwitchAnimator.Mode.NONE,
            SessionSwitchAnimator.Mode.parse(SessionSwitchAnimator.Mode.NONE.value()));
    }

    @Test
    public void testBothFramesStartAndEndWhereExpected() {
        Assert.assertEquals(0f, SessionSwitchAnimator.outgoingOffset(0f, true, WIDTH), 0f);
        Assert.assertEquals(-WIDTH, SessionSwitchAnimator.outgoingOffset(1f, true, WIDTH), 0f);
        Assert.assertEquals(0f, SessionSwitchAnimator.outgoingOffset(0f, false, WIDTH), 0f);
        Assert.assertEquals(WIDTH, SessionSwitchAnimator.outgoingOffset(1f, false, WIDTH), 0f);

        Assert.assertEquals(WIDTH, SessionSwitchAnimator.incomingOffset(0f, true, WIDTH), 0f);
        Assert.assertEquals(0f, SessionSwitchAnimator.incomingOffset(1f, true, WIDTH), 0f);
        Assert.assertEquals(-WIDTH, SessionSwitchAnimator.incomingOffset(0f, false, WIDTH), 0f);
        Assert.assertEquals(0f, SessionSwitchAnimator.incomingOffset(1f, false, WIDTH), 0f);
    }

    @Test
    public void testTheFramesKeepOneScreenOfDistance() {
        // The old frame has to stay exactly one screen away from the new one, otherwise the two frames overlap
        // or a gap shows between them in the middle of the animation.
        for (float fraction = 0f; fraction <= 1f; fraction += 0.1f) {
            float distance = SessionSwitchAnimator.incomingOffset(fraction, true, WIDTH)
                - SessionSwitchAnimator.outgoingOffset(fraction, true, WIDTH);
            Assert.assertEquals(WIDTH, distance, 0.001f);

            float backwardDistance = SessionSwitchAnimator.outgoingOffset(fraction, false, WIDTH)
                - SessionSwitchAnimator.incomingOffset(fraction, false, WIDTH);
            Assert.assertEquals(WIDTH, backwardDistance, 0.001f);
        }
    }

}
