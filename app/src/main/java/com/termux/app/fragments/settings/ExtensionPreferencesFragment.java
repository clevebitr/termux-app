package com.termux.app.fragments.settings;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.XmlRes;
import androidx.preference.Preference;
import androidx.preference.PreferenceDataStore;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;

import com.termux.R;
import com.termux.app.ext.host.ExtensionHost;
import com.termux.app.fragments.settings.termux.PreferenceResetUtils;
import com.termux.app.fragments.settings.termux.TermuxPropertyPreferenceDataStore;

/**
 * 目的 — 收纳扩展设置页的共同骨架：扩展闸门、禁用说明、属性读写、长按复位、搜索高亮与强调色，使每个页面只声明
 * 自己的扩展、资源与额外初始化。
 *
 * <p>行为 — 页面创建时先检查所属扩展是否运行；未运行时用一条不可选中的说明替换整页，并同样应用强调色，避免从搜索
 * 结果或恢复的返回栈进入后仍能改写属性。扩展运行时依次安装属性数据存储、加载资源、安装长按复位监听、应用待高亮的
 * 搜索项与强调色，最后调用 {@link #onPreferencesCreated(String)} 供子类追加初始化。默认数据存储为
 * {@link TermuxPropertyPreferenceDataStore} 的共享实例，读取属性后即时生效；需要重建活动才生效的页面用
 * {@code getInstance(context, true)}。</p>
 *
 * <p>约束 — 扩展声明的每个设置页都必须继承本类，否则 {@code ExtensionRegistrySourceTest} 与
 * {@code PreferenceResetSourceTest} 会失败：闸门与复位监听只在此处安装，页面内重复实现会让两处规则漂移。</p>
 */
public abstract class ExtensionPreferencesFragment extends PreferenceFragmentCompat {

    /** @return 页面所属扩展的 id，用于运行时闸门与禁用说明。 */
    @NonNull
    protected abstract String getExtensionId();

    /** @return 页面内容的偏好 XML。 */
    @XmlRes
    protected abstract int getPreferencesRes();

    /**
     * @return 页面的属性数据存储，或 {@code null} 表示页面不持久化偏好项（如备份页只执行动作）。
     *
     * <p>默认复用 {@link TermuxPropertyPreferenceDataStore} 的共享实例，因为绝大多数扩展页面编辑的是
     * `termux.properties` 中的键。</p>
     */
    @Nullable
    protected PreferenceDataStore getPreferencesDataStore(@NonNull Context context) {
        return TermuxPropertyPreferenceDataStore.getInstance(context, false);
    }

    /** 资源加载与公共初始化完成后的钩子，供子类绑定按钮或按需调整偏好项。 */
    protected void onPreferencesCreated(@Nullable String rootKey) {
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;

        // 页面可经搜索结果或恢复的返回栈进入，此时根页面的入口虽已隐藏，页面本身仍可达，故在页面内再判一次。
        if (!ExtensionHost.get(context).isRunning(getExtensionId())) {
            showDisabledNotice(context);
            return;
        }

        PreferenceDataStore dataStore = getPreferencesDataStore(context);
        if (dataStore != null) getPreferenceManager().setPreferenceDataStore(dataStore);

        setPreferencesFromResource(getPreferencesRes(), rootKey);

        PreferenceResetUtils.installResetOnLongClick(this);

        SettingsSearchNavigation.applyPendingHighlight(this);

        PreferenceAccentUtils.applyAccent(this);

        onPreferencesCreated(rootKey);
    }

    /** 用一条说明替换整页，使被禁用的扩展不留下可操作的空页面。 */
    private void showDisabledNotice(@NonNull Context context) {
        PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(context);
        Preference notice = new Preference(context);
        notice.setTitle(R.string.termux_extensions_page_disabled_title);
        notice.setSummary(R.string.termux_extensions_page_disabled_summary);
        notice.setSelectable(false);
        screen.addPreference(notice);
        setPreferenceScreen(screen);
        PreferenceAccentUtils.applyAccent(this);
    }
}
