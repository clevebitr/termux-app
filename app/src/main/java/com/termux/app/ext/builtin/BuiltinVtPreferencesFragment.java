package com.termux.app.ext.builtin;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.XmlRes;

import com.termux.R;
import com.termux.app.fragments.settings.ExtensionPreferencesFragment;

/**
 * 目的 — 集中展示只能开关行为、不能移除实现的核心终端能力。
 *
 * <p>行为 — 页面上的开关写入 `termux.properties`：OSC 52 剪贴板策略、滚动位置保持、鼠标悬停上报与终端内边距。
 * 这些行为由只读模块实现，应用只能改变其取值，因此本页不提供「停用」能力，只提供关闭行为。</p>
 *
 * <p>约束 — 页面必须由 {@link BuiltinVtExtension} 声明并保持不可禁用；不得把可关闭的 fork 功能放进本页，
 * 那些功能属于各自的扩展。闸门、属性读写与复位监听由 {@link ExtensionPreferencesFragment} 统一安装。</p>
 */
@Keep
public class BuiltinVtPreferencesFragment extends ExtensionPreferencesFragment {

    @NonNull
    @Override
    protected String getExtensionId() {
        return BuiltinVtExtension.ID;
    }

    @XmlRes
    @Override
    protected int getPreferencesRes() {
        return R.xml.termux_builtin_vt_preferences;
    }
}
