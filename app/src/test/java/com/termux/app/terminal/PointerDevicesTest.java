package com.termux.app.terminal;

import android.view.InputDevice;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 指针设备的按位判断，与设备枚举解耦，可在 JVM 中直接覆盖。 */
public class PointerDevicesTest {

    @Test
    public void mouseIsAPointer() {
        assertTrue(PointerDevices.isPointerSources(InputDevice.SOURCE_MOUSE));
    }

    @Test
    public void relativePointerAndTouchpadArePointers() {
        assertTrue(PointerDevices.isPointerSources(InputDevice.SOURCE_MOUSE_RELATIVE));
        assertTrue(PointerDevices.isPointerSources(InputDevice.SOURCE_TOUCHPAD));
    }

    @Test
    public void touchscreenKeyboardAndStylusAreNotPointers() {
        assertFalse(PointerDevices.isPointerSources(InputDevice.SOURCE_TOUCHSCREEN));
        assertFalse(PointerDevices.isPointerSources(InputDevice.SOURCE_KEYBOARD));
        assertFalse(PointerDevices.isPointerSources(InputDevice.SOURCE_STYLUS));
    }

    @Test
    public void combinedSourcesAreRecognized() {
        assertTrue(PointerDevices.isPointerSources(
            InputDevice.SOURCE_MOUSE | InputDevice.SOURCE_KEYBOARD));
        assertTrue(PointerDevices.isPointerSources(
            InputDevice.SOURCE_TOUCHPAD | InputDevice.SOURCE_TOUCHSCREEN));
    }
}
