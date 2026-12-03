package com.termux.app.keyboard;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.widget.ColorSchemeColors;
import com.termux.app.widget.TerminalDialogStyles;

import java.util.List;

/**
 * 目的 — 在前导键按下后显示一张跟随终端配色的小卡片，列出可用的按键与动作，使键盘操作不必记忆键位。
 *
 * <p>行为 — 卡片由一行标题与若干「按键 + 说明」行组成；根层列出动作组与直接动作，进入组后列出该组的按键。
 * 卡片不获取焦点、不拦截触摸，绘制在终端上方，因此不会改变终端网格或输入连接。</p>
 *
 * <p>约束 — 只负责显示，不处理按键；按键由 {@link KeyboardNavigationController} 解释。只能在主线程使用，
 * 颜色在每次渲染时从当前配色方案读取。</p>
 */
public final class KeyboardHintView extends LinearLayout {

    private static final float CARD_CORNER_DP = TerminalDialogStyles.DIALOG_CORNER_DP;
    private static final float CARD_PADDING_HORIZONTAL_DP = 14;
    private static final float CARD_PADDING_VERTICAL_DP = 10;
    private static final float KEY_WIDTH_DP = 56;
    private static final float ROW_SPACING_DP = 4;
    private static final float TITLE_FONT_SIZE_SP = 12;
    private static final float ROW_FONT_SIZE_SP = 13;

    private final TextView mTitleView;
    private final LinearLayout mRows;

    public KeyboardHintView(@NonNull Context context) {
        super(context);
        setOrientation(VERTICAL);
        setFocusable(false);
        setClickable(false);
        setElevation(TerminalDialogStyles.dp(context, 8));
        setPadding(TerminalDialogStyles.dp(context, CARD_PADDING_HORIZONTAL_DP),
            TerminalDialogStyles.dp(context, CARD_PADDING_VERTICAL_DP),
            TerminalDialogStyles.dp(context, CARD_PADDING_HORIZONTAL_DP),
            TerminalDialogStyles.dp(context, CARD_PADDING_VERTICAL_DP));

        int foreground = ColorSchemeColors.getThemeColor(ColorSchemeColors.THEME_FOREGROUND);
        mTitleView = TerminalDialogStyles.createTextView(context, foreground, TITLE_FONT_SIZE_SP, false, true);
        mTitleView.setSingleLine(true);
        addView(mTitleView);

        mRows = new LinearLayout(context);
        mRows.setOrientation(VERTICAL);
        addView(mRows);
    }

    /** One line of the card: the keys to press and what they do. */
    public static final class Row {
        @NonNull
        final String keys;
        @NonNull
        final String label;

        public Row(@NonNull String keys, @NonNull String label) {
            this.keys = keys;
            this.label = label;
        }
    }

    /**
     * Replace the content of the card.
     *
     * @param title The name of the group that is shown, or {@code null} for the root level.
     * @param rows The lines to show.
     */
    public void render(@Nullable String title, @NonNull List<Row> rows, @Nullable String backKeys,
                       @Nullable String backLabel) {
        Context context = getContext();
        int foreground = ColorSchemeColors.getThemeColor(ColorSchemeColors.THEME_FOREGROUND);
        int background = ColorSchemeColors.getThemeColor(ColorSchemeColors.THEME_BACKGROUND);
        int accent = ColorSchemeColors.getThemeColor("cursor");

        GradientDrawable backgroundDrawable = new GradientDrawable();
        backgroundDrawable.setShape(GradientDrawable.RECTANGLE);
        backgroundDrawable.setCornerRadius(TerminalDialogStyles.dp(context, CARD_CORNER_DP));
        backgroundDrawable.setColor(background);
        backgroundDrawable.setStroke(Math.max(1, (int) TerminalDialogStyles.dp(context, 1)),
            TerminalDialogStyles.withAlpha(accent, 0.55f));
        setBackground(backgroundDrawable);

        if (title == null) {
            mTitleView.setVisibility(GONE);
        } else {
            mTitleView.setVisibility(VISIBLE);
            mTitleView.setText(title);
            mTitleView.setTextColor(TerminalDialogStyles.withAlpha(foreground, 0.7f));
        }

        mRows.removeAllViews();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (i > 0) mRows.addView(createSpacer(context));
            mRows.addView(createRow(context, row.keys, row.label, accent, foreground));
        }

        if (backKeys != null && backLabel != null) {
            if (!rows.isEmpty()) mRows.addView(createSpacer(context));
            mRows.addView(createRow(context, backKeys, backLabel,
                TerminalDialogStyles.withAlpha(accent, 0.7f),
                TerminalDialogStyles.withAlpha(foreground, 0.6f)));
        }
    }

    @NonNull
    private LinearLayout createRow(@NonNull Context context, @NonNull String keys, @NonNull String label,
                                   int keyColor, int labelColor) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView keyView = TerminalDialogStyles.createTextView(context, keyColor, ROW_FONT_SIZE_SP, true, true);
        keyView.setSingleLine(true);
        row.addView(keyView, new LinearLayout.LayoutParams(
            TerminalDialogStyles.dp(context, KEY_WIDTH_DP), LayoutParams.WRAP_CONTENT));
        keyView.setText(keys);

        TextView labelView = TerminalDialogStyles.createTextView(context, labelColor, ROW_FONT_SIZE_SP, false, false);
        labelView.setSingleLine(true);
        row.addView(labelView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        labelView.setText(label);

        return row;
    }

    @NonNull
    private android.view.View createSpacer(@NonNull Context context) {
        android.view.View spacer = new android.view.View(context);
        spacer.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT,
            TerminalDialogStyles.dp(context, ROW_SPACING_DP)));
        return spacer;
    }
}
