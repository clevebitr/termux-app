package com.termux.app.terminal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.hardware.input.InputManager;
import android.view.InputDevice;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 目的 — 集中判断当前是否连接了指针设备（鼠标、相对指针、触控板），供「按指针设备开关鼠标特性」这类高级行为使用。
 *
 * <p>行为 — {@link #isPointerSources(int)} 只做按位判断，不依赖运行时状态，因此可以在 JVM 测试中覆盖；
 * {@link #isPointerDeviceConnected(InputManager)} 遍历当前已连接设备并复用同一判断。{@code SOURCE_MOUSE_RELATIVE}
 * 与 {@code SOURCE_TOUCHPAD} 的常量值在编译期内联，旧系统上这些位不会被置位，因此无需按 API 级别分支。</p>
 *
 * <p>约束 — 不缓存结果，也不注册监听器：热插拔由 {@code TermuxActivity} 已有的
 * {@link InputManager.InputDeviceListener} 触发重算。手写笔（{@code SOURCE_STYLUS}）不算指针设备，避免只接笔时
 * 就被判成鼠标。</p>
 */
public final class PointerDevices {

    private PointerDevices() {
    }

    /**
     * @param sources The {@code InputDevice.getSources()} bit field of a device.
     * @return Whether the device reports itself as a mouse, a relative pointer or a touchpad.
     */
    @SuppressLint("InlinedApi") // 常量在编译期内联，旧系统上这些位不会被置位，无需按 API 级别分支。
    public static boolean isPointerSources(int sources) {
        return (sources & InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
            || (sources & InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE
            || (sources & InputDevice.SOURCE_TOUCHPAD) == InputDevice.SOURCE_TOUCHPAD;
    }

    /**
     * @param inputManager The input manager of the context, or {@code null} if the service is unavailable.
     * @return Whether a connected device is a mouse, a relative pointer or a touchpad.
     */
    public static boolean isPointerDeviceConnected(@Nullable InputManager inputManager) {
        if (inputManager == null) return false;

        for (int deviceId : inputManager.getInputDeviceIds()) {
            InputDevice device = inputManager.getInputDevice(deviceId);
            if (device == null) continue;
            if (isPointerSources(device.getSources())) return true;
        }
        return false;
    }

    /** @return The {@code InputManager} of {@code context}, or {@code null} if it cannot be resolved. */
    @Nullable
    public static InputManager getInputManager(@NonNull Context context) {
        return (InputManager) context.getSystemService(Context.INPUT_SERVICE);
    }
}
