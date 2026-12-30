package com.termux.app.keyboard;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.core.theme.ColorResolver;
import com.termux.app.widget.TerminalDialogStyles;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.List;

/**
 * 目的 — 在前导键按下后显示一张跟随终端配色的小卡片，列出可用的按键与动作，使键盘操作不必记忆键位。
 *
 * <p>行为 — 卡片由一行标题与若干「按键 + 说明」行组成；根层列出动作组与直接动作，进入组后列出该组的按键。
 * 卡片不获取焦点、不拦截触摸，绘制在终端上方，因此不会改变终端网格或输入连接。</p>
 *
 * <p>约束 — 只负责显示，不处理按键；按键由 {@link KeyboardNavigationController} 解释。只能在主线程使用，
 * 颜色在每次渲染时从当前会话的配色快照读取，无会话时回退全局配色方案。视图与行在渲染之间复用。</p>
 */
public final class KeyboardHintView extends LinearLayout {

    private static final float CARD_PADDING_HORIZONTAL_DP = 14;
    private static final float CARD_PADDING_VERTICAL_DP = 10;
    private static final float KEY_WIDTH_DP = 56;
    private static final float ROW_SPACING_DP = 4;
    private static final float TITLE_FONT_SIZE_SP = 12;
    private static final float ROW_FONT_SIZE_SP = 13;

    private final TextView mTitleView;
    private final LinearLayout mRows;
    private final List<RowViews> mRowViews = new ArrayList<>();
    private int mActiveRowCount;
    @Nullable
    private GradientDrawable mBackgroundDrawable;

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

        int foreground = ColorResolver.getThemeColor(ColorResolver.THEME_FOREGROUND);
        mTitleView = TerminalDialogStyles.createTextView(context, foreground, TITLE_FONT_SIZE_SP, false, true);
        mTitleView.setSingleLine(true);
        mTitleView.setEllipsize(TextUtils.TruncateAt.END);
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
     * Replace the content of the card with the colors of the global color scheme.
     *
     * @param title The name of the group that is shown, or {@code null} for the root level.
     * @param rows The lines to show.
     */
    public void render(@Nullable String title, @NonNull List<Row> rows, @Nullable String backKeys,
                       @Nullable String backLabel) {
        render(title, rows, backKeys, backLabel, null);
    }

    /**
     * Replace the content of the card with the colors of {@code session}, or of the global color scheme when
     * there is no session.
     *
     * @param title The name of the group that is shown, or {@code null} for the root level.
     * @param rows The lines to show.
     * @param session The session whose palette is used for the foreground, the background and the accent.
     */
    public void render(@Nullable String title, @NonNull List<Row> rows, @Nullable String backKeys,
                       @Nullable String backLabel, @Nullable TerminalSession session) {
        Context context = getContext();
        int foreground = ColorResolver.getSessionColor(session, ColorResolver.THEME_FOREGROUND);
        int background = TerminalDialogStyles.getBackgroundColor(null, foreground, session);
        int accent = TerminalDialogStyles.getAccentColor(null, foreground, session);

        // The card background is updated in place, so a re-render does not allocate a new drawable.
        if (mBackgroundDrawable == null) {
            mBackgroundDrawable = new GradientDrawable();
            mBackgroundDrawable.setShape(GradientDrawable.RECTANGLE);
            mBackgroundDrawable.setCornerRadius(TerminalDialogStyles.dialogCornerRadiusPx(context));
            setBackground(mBackgroundDrawable);
        }
        mBackgroundDrawable.setColor(background);
        mBackgroundDrawable.setStroke(Math.max(1, (int) TerminalDialogStyles.dp(context, 1)),
            ColorResolver.scaleAlpha(accent, 0.55f));

        if (title == null) {
            mTitleView.setVisibility(GONE);
        } else {
            mTitleView.setVisibility(VISIBLE);
            mTitleView.setText(title);
            mTitleView.setTextColor(ColorResolver.scaleAlpha(foreground, 0.7f));
        }

        boolean hasBack = backKeys != null && backLabel != null;
        int totalCount = rows.size() + (hasBack ? 1 : 0);

        // Rows are pooled in their display order, so changing the number of rows adds or removes only the
        // missing lines and reuses the views and their text views of the rows that stay.
        while (mRowViews.size() < totalCount) {
            int index = mRowViews.size();
            mRowViews.add(createRow(context, index > 0, foreground));
        }

        if (totalCount > mActiveRowCount) {
            for (int index = mActiveRowCount; index < totalCount; index++) {
                RowViews rowViews = mRowViews.get(index);
                if (rowViews.spacer != null) mRows.addView(rowViews.spacer);
                mRows.addView(rowViews.row);
            }
        } else if (totalCount < mActiveRowCount) {
            for (int index = mActiveRowCount - 1; index >= totalCount; index--) {
                RowViews rowViews = mRowViews.get(index);
                mRows.removeView(rowViews.row);
                if (rowViews.spacer != null) mRows.removeView(rowViews.spacer);
            }
        }
        mActiveRowCount = totalCount;

        int dataCount = rows.size();
        for (int index = 0; index < totalCount; index++) {
            RowViews rowViews = mRowViews.get(index);
            if (index < dataCount) {
                Row row = rows.get(index);
                rowViews.keyView.setText(row.keys);
                rowViews.keyView.setTextColor(accent);
                rowViews.labelView.setText(row.label);
                rowViews.labelView.setTextColor(foreground);
            } else {
                rowViews.keyView.setText(backKeys);
                rowViews.keyView.setTextColor(ColorResolver.scaleAlpha(accent, 0.7f));
                rowViews.labelView.setText(backLabel);
                rowViews.labelView.setTextColor(ColorResolver.scaleAlpha(foreground, 0.6f));
            }
        }
    }

    /** The reusable views of one line of the card, including the spacer above a line that is not the first. */
    private static final class RowViews {
        @Nullable
        final View spacer;
        @NonNull
        final LinearLayout row;
        @NonNull
        final TextView keyView;
        @NonNull
        final TextView labelView;

        RowViews(@Nullable View spacer, @NonNull LinearLayout row, @NonNull TextView keyView,
                 @NonNull TextView labelView) {
            this.spacer = spacer;
            this.row = row;
            this.keyView = keyView;
            this.labelView = labelView;
        }
    }

    @NonNull
    private RowViews createRow(@NonNull Context context, boolean withSpacer, int foreground) {
        View spacer = null;
        if (withSpacer) {
            spacer = new View(context);
            spacer.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT,
                TerminalDialogStyles.dp(context, ROW_SPACING_DP)));
        }

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView keyView = TerminalDialogStyles.createTextView(context, foreground, ROW_FONT_SIZE_SP, true, true);
        keyView.setSingleLine(true);
        row.addView(keyView, new LinearLayout.LayoutParams(
            TerminalDialogStyles.dp(context, KEY_WIDTH_DP), LayoutParams.WRAP_CONTENT));

        TextView labelView = TerminalDialogStyles.createTextView(context, foreground, ROW_FONT_SIZE_SP, false, false);
        labelView.setSingleLine(true);
        labelView.setEllipsize(TextUtils.TruncateAt.END);
        // The label keeps its natural width instead of a weight, because a weighted child makes the
        // wrap_content card stretch to the width of the screen on a tablet.
        row.addView(labelView, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        return new RowViews(spacer, row, keyView, labelView);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // The card follows the maximum width of the other floating windows, so that a long label or local
        // configuration does not stretch it across a tablet or a landscape window.
        int mode = MeasureSpec.getMode(widthMeasureSpec);
        int size = MeasureSpec.getSize(widthMeasureSpec);
        int maxWidth = TerminalDialogStyles.dialogMaxWidthPx(getContext());
        if (mode != MeasureSpec.UNSPECIFIED && size > maxWidth)
            widthMeasureSpec = MeasureSpec.makeMeasureSpec(maxWidth, mode);
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
