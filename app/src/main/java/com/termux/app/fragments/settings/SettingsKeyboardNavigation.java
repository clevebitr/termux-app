package com.termux.app.fragments.settings;

import android.view.KeyEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceFragmentCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.core.config.ConfigRepository;
import com.termux.app.keyboard.NavigationKeymap;


/**
 * 目的 — 让设置页可以只用键盘浏览：j/k 在条目间移动，gg/G 到首尾，Enter 点击当前条目，Esc 返回上一级，
 * 与终端列表使用同一套键位属性。
 *
 * <p>行为 — 监听设置列表的按键，把已绑定的列表动作翻译成焦点移动或点击；文本输入框获得焦点时按键由输入框
 * 自己处理，因此不会把 j/k 从正在编辑的属性里抢走。键位来自 `keyboard-navigation-keys` 的 `list-*` 条目，
 * 在安装时读取一次。</p>
 *
 * <p>约束 — 只在设置页的列表创建后安装；设置页与活动不同进程状态，因此键位从属性文件读取，不依赖
 * {@code TermuxActivity}。焦点移动依赖列表本身可聚焦，页面被回收后无需解绑。</p>
 */
public final class SettingsKeyboardNavigation {

    private static final int PAGE_STEP_ROWS = 8;
    private static final int MAX_FOCUS_STEPS = 200;

    private SettingsKeyboardNavigation() {
    }

    /** Install the navigation on the list of {@code fragment}. */
    public static void install(@NonNull PreferenceFragmentCompat fragment, @NonNull RecyclerView list) {
        list.setFocusable(true);

        NavigationKeymap.Matcher matcher = new NavigationKeymap.Matcher(
            NavigationKeymap.parseSnapshot(ConfigRepository.get().current()), NavigationKeymap.listIds());

        list.setOnKeyListener((view, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;

            String id = matcher.onKeyEvent(event);
            if (id == null) return false;

            switch (id) {
                case NavigationKeymap.ID_LIST_DOWN:
                    return moveFocus(list, View.FOCUS_DOWN, 1);
                case NavigationKeymap.ID_LIST_UP:
                    return moveFocus(list, View.FOCUS_UP, 1);
                case NavigationKeymap.ID_LIST_TOP:
                    list.scrollToPosition(0);
                    return moveFocus(list, View.FOCUS_UP, MAX_FOCUS_STEPS);
                case NavigationKeymap.ID_LIST_BOTTOM:
                    list.scrollToPosition(Math.max(0, list.getAdapter() != null
                        ? list.getAdapter().getItemCount() - 1 : 0));
                    return moveFocus(list, View.FOCUS_DOWN, MAX_FOCUS_STEPS);
                case NavigationKeymap.ID_LIST_PAGE_DOWN:
                    return moveFocus(list, View.FOCUS_DOWN, PAGE_STEP_ROWS);
                case NavigationKeymap.ID_LIST_PAGE_UP:
                    return moveFocus(list, View.FOCUS_UP, PAGE_STEP_ROWS);
                case NavigationKeymap.ID_LIST_OPEN:
                    return clickFocused(list);
                case NavigationKeymap.ID_LIST_BACK:
                    return fragment.getParentFragmentManager().popBackStackImmediate();
                default:
                    return false;
            }
        });
    }

    /**
     * Move the focus {@code steps} times in {@code direction}.
     *
     * @return Whether the focus moved, so that the key is only consumed when something happened.
     */
    private static boolean moveFocus(@NonNull RecyclerView list, int direction, int steps) {
        View focused = list.findFocus();
        if (focused == null) {
            for (int index = 0; index < list.getChildCount(); index++) {
                View child = list.getChildAt(index);
                if (child != null && child.requestFocus()) return true;
            }
            return false;
        }

        boolean moved = false;
        for (int step = 0; step < steps; step++) {
            View next = focused.focusSearch(direction);
            if (next == null || next == focused) break;
            focused = next;
            moved = true;
        }
        return moved && focused.requestFocus();
    }

    /** Click the row or widget that has the focus, like pressing Enter on it. */
    private static boolean clickFocused(@NonNull RecyclerView list) {
        View focused = list.findFocus();
        if (focused == null) return false;
        focused.performClick();
        return true;
    }
}
