package com.termux.app.ext.notifications;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.core.theme.ColorResolver;
import com.termux.app.widget.TerminalDialogStyles;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.TerminalNotification;

/**
 * A single notification card, which shows the title, the body and an optional details line of a
 * {@link TerminalNotification} next to a colored accent bar on its left edge, like the notification
 * cards of `nvim-notify` and other tui notification plugins.
 *
 * The default style is flat and square like a tui window, so that the cards look like part of the
 * terminal instead of like material design cards: no rounded corners, no elevation and a 1dp border in
 * the accent color. All of it can be tuned with the style that {@link #setCardStyle} is given.
 *
 * The card is dismissed when it is clicked and {@link OnCardActionListener#onNotificationCardClicked}
 * is called, or when it is swiped sideways, when its close button is clicked or when it expires.
 */
public class NotificationCardView extends FrameLayout {

    /** The listener that is called when the user interacts with the card. */
    public interface OnCardActionListener {
        /**
         * Called when the card itself is clicked, like to jump to the command it is about.
         *
         * @param card The card that was clicked.
         * @param notification The notification that the card shows.
         */
        void onNotificationCardClicked(@NonNull NotificationCardView card, @NonNull TerminalNotification notification);

        /**
         * Called when a button of the card is clicked, like one of the buttons that a program sent with
         * the `OSC 99` `p=buttons` payload.
         *
         * @param card The card whose button was clicked.
         * @param notification The notification that the card shows.
         * @param buttonIndex The index of the button, where the first button has the index 0.
         */
        void onNotificationCardButtonClicked(@NonNull NotificationCardView card, @NonNull TerminalNotification notification, int buttonIndex);

        /**
         * Called when the card must be removed, because it was swiped away, its close button was
         * clicked or it expired.
         *
         * @param card The card that must be removed.
         * @param notification The notification that the card shows.
         * @param expired Whether the card expired instead of being closed by the user.
         */
        void onNotificationCardClosed(@NonNull NotificationCardView card, @NonNull TerminalNotification notification, boolean expired);
    }

    /** The colors and metrics that a card is drawn with, resolved by the overlay from the configuration. */
    public static final class Style {
        public final int backgroundColor;
        public final int foregroundColor;
        public final int accentColor;
        /** The radius of the corners in pixels, 0 for the square corners of a tui window. */
        public final int cornerRadiusPx;
        /** The elevation of the card in pixels, 0 for the flat look of a tui window. */
        public final int elevationPx;
        /** The width of the border around the card in pixels, 0 for no border. */
        public final int borderWidthPx;
        /** The width of the accent bar on the left edge of the card in pixels, 0 for no accent bar. */
        public final int accentWidthPx;
        /** Whether the text of the card is drawn with the monospace font of the terminal. */
        public final boolean monospace;
        /** The maximum number of lines of the body of the card. */
        public final int bodyMaxLines;
        /** The font size of the title of the card in sp. */
        public final int fontSizeSp;
        /** Whether the icon of the notification is shown, from the `notification-osc-icons` property. */
        public final boolean showIcon;

        public Style(int backgroundColor, int foregroundColor, int accentColor, int cornerRadiusPx,
                     int elevationPx, int borderWidthPx, int accentWidthPx, boolean monospace, int bodyMaxLines,
                     int fontSizeSp, boolean showIcon) {
            this.backgroundColor = backgroundColor;
            this.foregroundColor = foregroundColor;
            this.accentColor = accentColor;
            this.cornerRadiusPx = Math.max(0, cornerRadiusPx);
            this.elevationPx = Math.max(0, elevationPx);
            this.borderWidthPx = Math.max(0, borderWidthPx);
            this.accentWidthPx = Math.max(0, accentWidthPx);
            this.monospace = monospace;
            this.bodyMaxLines = Math.max(1, bodyMaxLines);
            this.fontSizeSp = Math.max(6, fontSizeSp);
            this.showIcon = showIcon;
        }
    }

    private static final float CARD_PADDING_HORIZONTAL_DP = 10;
    private static final float CARD_PADDING_VERTICAL_DP = 7;
    /** The margin between the accent bar and the rounded corner of the card, in dp. */
    private static final float ACCENT_MARGIN_START_DP = 6;
    /** The margin between the ends of the accent bar and the top and bottom edges of the card, in dp. */
    private static final float ACCENT_MARGIN_VERTICAL_DP = 8;
    private static final float TITLE_TEXT_SIZE_SP = 13;
    private static final float BODY_TEXT_SIZE_SP = 12;
    private static final float META_TEXT_SIZE_SP = 10.5f;

    @NonNull
    private final LinearLayout mContent;
    /** The container of the buttons that a program sent with the `OSC 99` `p=buttons` payload. */
    @NonNull
    private final LinearLayout mButtonsContainer;
    /** The icon that a program sent with the `OSC 99` `p=icon` payload. */
    @NonNull
    private final ImageView mIconView;
    @NonNull
    private final TextView mTitleView;
    @NonNull
    private final TextView mBodyView;
    @NonNull
    private final TextView mMetaView;
    @NonNull
    private final TextView mCloseView;
    /** The paint of the accent bar, which is drawn by the card itself instead of by a child view. */
    @NonNull
    private final Paint mAccentPaint = new Paint();
    private final RectF mAccentRect = new RectF();

    @Nullable
    private TerminalNotification mNotification;
    @Nullable
    private OnCardActionListener mListener;

    /** The fixed width of the card in pixels, or 0 to fit its content. */
    private int mFixedWidthPx;
    /** The maximum width of the card in pixels when it fits its content, or 0 to not limit it. */
    private int mMaxWidthPx;
    /** The width of the accent bar in pixels, 0 for none. */
    private int mAccentWidthPx;
    /** The inset of the accent bar from the start edge in pixels, precomputed for drawing. */
    private int mAccentMarginStartPx;
    /** The inset of the accent bar from the top and bottom edges in pixels, precomputed for drawing. */
    private int mAccentMarginVerticalPx;
    private boolean mMonospace;
    /** The style that the card was last drawn with, which is needed when the buttons are rebuilt. */
    @Nullable
    private Style mStyle;

    private final int mTouchSlopPx;
    private final int mDismissThresholdPx;

    private float mTouchStartX;
    private boolean mIsDragging;
    /** Whether the card is being animated away, so that a second dismissal is ignored. */
    private boolean mIsDismissing;

    public NotificationCardView(@NonNull Context context) {
        this(context, null);
    }

    public NotificationCardView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);

        mTouchSlopPx = ViewConfiguration.get(context).getScaledTouchSlop();
        mDismissThresholdPx = dp(56);

        setClickable(true);
        setFocusable(true);
        // A minimum width keeps a card with a single short word from looking cramped.
        setMinimumWidth(dp(152));

        mContent = new LinearLayout(context);
        mContent.setOrientation(LinearLayout.VERTICAL);
        mContent.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(mContent);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        mContent.addView(row);

        mIconView = new ImageView(context);
        mIconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mIconView.setVisibility(View.GONE);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(16), dp(16));
        iconParams.gravity = Gravity.TOP;
        iconParams.setMarginEnd(dp(6));
        row.addView(mIconView, iconParams);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        row.addView(texts);

        mTitleView = new TextView(context);
        mTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_TEXT_SIZE_SP);
        mTitleView.setTypeface(Typeface.DEFAULT_BOLD);
        mTitleView.setMaxLines(2);
        mTitleView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(mTitleView, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mBodyView = new TextView(context);
        mBodyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, BODY_TEXT_SIZE_SP);
        mBodyView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(mBodyView, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mMetaView = new TextView(context);
        mMetaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, META_TEXT_SIZE_SP);
        mMetaView.setMaxLines(1);
        mMetaView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(mMetaView, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // The close symbol is a plain text view with the same glyph as the close button of the search
        // bar, so that no new drawable has to be added for every color scheme.
        mCloseView = new TextView(context);
        mCloseView.setText(R.string.action_search_close_symbol);
        mCloseView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        mCloseView.setGravity(Gravity.CENTER);
        mCloseView.setPadding(dp(4), 0, dp(4), 0);
        mCloseView.setMinWidth(dp(28));
        mCloseView.setMinHeight(dp(28));
        mCloseView.setContentDescription(context.getString(R.string.notification_close));
        mCloseView.setClickable(true);
        mCloseView.setOnClickListener(v -> dismiss(false));
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        closeParams.gravity = Gravity.TOP;
        row.addView(mCloseView, closeParams);

        mButtonsContainer = new LinearLayout(context);
        mButtonsContainer.setOrientation(LinearLayout.HORIZONTAL);
        mButtonsContainer.setVisibility(View.GONE);
        LinearLayout.LayoutParams buttonsParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        buttonsParams.topMargin = dp(6);
        mContent.addView(mButtonsContainer, buttonsParams);

        // Apply the default style, derived from the color scheme and matching the defaults of
        // NotificationConfig, so that a card that is added to a layout without a style does not look broken,
        // like in the layout preview of an ide.
        int foreground = ColorResolver.getThemeColor(ColorResolver.THEME_FOREGROUND);
        int background = TerminalDialogStyles.getBackgroundColor(null, foreground);
        int accent = TerminalDialogStyles.getAccentColor(null, foreground);
        setCardStyle(new Style(background, foreground, accent,
            TerminalDialogStyles.rowCornerRadiusPx(context),
            dp(NotificationConfig.DEFAULT_ELEVATION_DP),
            dp(NotificationConfig.DEFAULT_BORDER_WIDTH_DP),
            dp(NotificationConfig.DEFAULT_ACCENT_WIDTH_DP),
            true,
            NotificationConfig.DEFAULT_BODY_MAX_LINES,
            NotificationConfig.DEFAULT_FONT_SIZE_SP,
            false));
    }

    /** Set the listener that is called when the user interacts with the card. */
    public void setOnCardActionListener(@Nullable OnCardActionListener listener) {
        mListener = listener;
    }

    /** @return The notification that the card shows, or {@code null} if none has been set yet. */
    @Nullable
    public TerminalNotification getNotification() {
        return mNotification;
    }

    /**
     * Set the width of the card.
     *
     * @param fixedWidthPx The width of the card in pixels, or 0 to fit its content.
     * @param maxWidthPx The maximum width of the card in pixels when it fits its content, or 0 to not
     *                   limit it. It is only used when {@code fixedWidthPx} is 0.
     */
    public void setCardWidth(int fixedWidthPx, int maxWidthPx) {
        mFixedWidthPx = Math.max(0, fixedWidthPx);
        mMaxWidthPx = Math.max(0, maxWidthPx);
        requestLayout();
    }

    /** Set the notification that the card shows. */
    public void setNotification(@NonNull TerminalNotification notification) {
        mNotification = notification;
        applyNotificationText(notification);
        updateIcon();
        updateButtons();
    }

    /**
     * Set the notification and the style of the card together, so that the buttons of the notification are
     * built once instead of once for the notification and again for the style.
     */
    public void setNotification(@NonNull TerminalNotification notification, @NonNull Style style) {
        mNotification = notification;
        mStyle = style;
        applyNotificationText(notification);
        applyCardStyle(style);
        updateIcon();
        updateButtons();
        invalidate();
    }

    /** Apply the text and the content description of {@code notification} to the text views. */
    private void applyNotificationText(@NonNull TerminalNotification notification) {
        setTextViewText(mTitleView, notification.getTitle());
        setTextViewText(mBodyView, notification.getBody());
        setTextViewText(mMetaView, notification.getMeta());

        setContentDescription(notification.getTitle() != null ? notification.getTitle()
            : notification.getBody() != null ? notification.getBody() : "");
    }

    /** Show the icon of the notification if it has one and the configuration allows it. */
    private void updateIcon() {
        boolean show = mNotification != null && mNotification.getIcon() != null
            && mStyle != null && mStyle.showIcon;
        if (!show) {
            mIconView.setVisibility(View.GONE);
            mIconView.setImageDrawable(null);
            return;
        }

        mIconView.setImageBitmap(mNotification.getIcon());
        mIconView.setVisibility(View.VISIBLE);
    }

    /** Rebuild the buttons that a program sent with the `OSC 99` `p=buttons` payload. */
    private void updateButtons() {
        mButtonsContainer.removeAllViews();

        if (mNotification == null || mNotification.getButtons().isEmpty() || mStyle == null) {
            mButtonsContainer.setVisibility(View.GONE);
            return;
        }

        float textSizeSp = Math.max(6, mStyle.fontSizeSp - 2.5f);
        for (int i = 0; i < mNotification.getButtons().size(); i++) {
            final int buttonIndex = i;
            String label = mNotification.getButtons().get(i);

            TextView button = new TextView(getContext());
            button.setText(label);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
            button.setTextColor(mStyle.foregroundColor);
            if (mStyle.monospace) button.setTypeface(Typeface.MONOSPACE);
            button.setSingleLine(true);
            button.setEllipsize(TextUtils.TruncateAt.END);
            button.setGravity(Gravity.CENTER);
            button.setPadding(dp(8), dp(4), dp(8), dp(4));
            button.setClickable(true);
            button.setContentDescription(label);

            // The buttons are drawn like the card itself, with square corners and a 1dp accent border.
            GradientDrawable background = new GradientDrawable();
            background.setShape(GradientDrawable.RECTANGLE);
            background.setCornerRadius(mStyle.cornerRadiusPx);
            background.setStroke(Math.max(1, dp(1)), mStyle.accentColor);
            background.setColor(Color.TRANSPARENT);
            button.setBackground(background);

            button.setOnClickListener(v -> {
                if (mListener != null && mNotification != null) {
                    mListener.onNotificationCardButtonClicked(this, mNotification, buttonIndex);
                }
            });

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(dp(6));
            mButtonsContainer.addView(button, params);
        }

        mButtonsContainer.setVisibility(View.VISIBLE);
    }

    /** Apply the colors and metrics of the card, like the corner radius and the border. */
    public void setCardStyle(@NonNull Style style) {
        mStyle = style;
        applyCardStyle(style);
        updateIcon();
        updateButtons();
        invalidate();
    }

    /** Apply the drawable, the metrics and the text colors of {@code style} without rebuilding the buttons. */
    private void applyCardStyle(@NonNull Style style) {
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setCornerRadius(style.cornerRadiusPx);
        background.setColor(style.backgroundColor);
        if (style.borderWidthPx > 0)
            background.setStroke(style.borderWidthPx, style.accentColor);
        setBackground(background);

        setElevation(style.elevationPx);

        mAccentWidthPx = style.accentWidthPx;
        mAccentMarginStartPx = dp(ACCENT_MARGIN_START_DP);
        mAccentMarginVerticalPx = dp(ACCENT_MARGIN_VERTICAL_DP);
        mAccentPaint.setColor(style.accentColor);
        mAccentPaint.setStyle(Paint.Style.FILL);

        // The accent bar is inset from the edges of the card, so the content starts after the margin and the bar.
        mContent.setPadding(mAccentMarginStartPx + style.accentWidthPx + dp(CARD_PADDING_HORIZONTAL_DP),
            dp(CARD_PADDING_VERTICAL_DP), dp(2), dp(CARD_PADDING_VERTICAL_DP));

        // The body and the details line are slightly smaller than the title, like in the cards of the tui
        // notification plugins, and are clamped so that they stay readable at small font sizes.
        mTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.fontSizeSp);
        mBodyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(6, style.fontSizeSp - 1));
        mMetaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(6, style.fontSizeSp - 2.5f));
        mCloseView.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(6, style.fontSizeSp - 1));

        mMonospace = style.monospace;
        Typeface typeface = mMonospace ? Typeface.MONOSPACE : null;
        mTitleView.setTypeface(mMonospace ? Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) : Typeface.DEFAULT_BOLD);
        mBodyView.setTypeface(typeface);
        mMetaView.setTypeface(typeface);
        mCloseView.setTypeface(typeface);

        mTitleView.setTextColor(style.foregroundColor);
        mBodyView.setTextColor(style.foregroundColor);
        mMetaView.setTextColor(ColorResolver.scaleAlpha(style.foregroundColor, 0.65f));
        mCloseView.setTextColor(ColorResolver.scaleAlpha(style.foregroundColor, 0.65f));

        mBodyView.setMaxLines(style.bodyMaxLines);
    }

    /** @return Whether the card is being animated away, so that it must not be dismissed again. */
    public boolean isDismissing() {
        return mIsDismissing;
    }

    /** Dismiss the card with an animation and tell the listener to remove it. */
    public void dismiss(boolean expired) {
        if (mIsDismissing || mNotification == null) return;
        mIsDismissing = true;

        float targetTranslationX = getTranslationX() >= 0 ? getWidth() : -getWidth();
        animate()
            .alpha(0f)
            .translationX(targetTranslationX)
            .setDuration(150)
            .withEndAction(() -> {
                if (mListener != null && mNotification != null)
                    mListener.onNotificationCardClosed(this, mNotification, expired);
            })
            .start();
    }

    /** Animate the card in from the edge of the terminal. */
    public void animateIn(int horizontalOffsetPx) {
        setAlpha(0f);
        setTranslationX(horizontalOffsetPx);
        animate().alpha(1f).translationX(0f).setDuration(180).start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        // The accent bar is drawn by the card instead of by a child view, since a child view with
        // `layout_height="match_parent"` would be measured with the `AT_MOST` spec of the card and
        // would then take the whole available height, which made the card fill the screen.
        if (mAccentWidthPx <= 0) return;

        // The bar is a capsule inset from the edges of the card, like the marker of the row of the current
        // session in the sessions drawer, instead of a bar that runs from the top to the bottom edge.
        float inset = Math.min(mAccentMarginVerticalPx,
            Math.max(0, (getHeight() - mAccentWidthPx) / 2f));
        float left = mAccentMarginStartPx;
        float radius = mAccentWidthPx / 2f;
        mAccentRect.set(left, inset, left + mAccentWidthPx, getHeight() - inset);
        canvas.drawRoundRect(mAccentRect, radius, radius, mAccentPaint);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // Only the width is controlled, since the height of the card fits its content. A card that
        // fits its content would otherwise grow as wide as its longest line.
        if (mFixedWidthPx > 0) {
            widthMeasureSpec = MeasureSpec.makeMeasureSpec(mFixedWidthPx, MeasureSpec.EXACTLY);
        } else if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.EXACTLY && mMaxWidthPx > 0) {
            int availableWidth = MeasureSpec.getSize(widthMeasureSpec);
            if (availableWidth == 0 || availableWidth > mMaxWidthPx)
                widthMeasureSpec = MeasureSpec.makeMeasureSpec(mMaxWidthPx, MeasureSpec.AT_MOST);
        }

        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mIsDismissing) return true;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mTouchStartX = event.getRawX();
                mIsDragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float deltaX = event.getRawX() - mTouchStartX;
                if (!mIsDragging && Math.abs(deltaX) > mTouchSlopPx) mIsDragging = true;
                if (mIsDragging) setTranslationX(deltaX);
                return true;
            case MotionEvent.ACTION_UP:
                float draggedX = event.getRawX() - mTouchStartX;
                if (mIsDragging && Math.abs(draggedX) > mDismissThresholdPx) {
                    dismiss(false);
                } else if (mIsDragging) {
                    animate().translationX(0f).setDuration(120).start();
                } else {
                    performClick();
                }
                mIsDragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                mIsDragging = false;
                animate().translationX(0f).setDuration(120).start();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();

        if (mNotification != null && mListener != null)
            mListener.onNotificationCardClicked(this, mNotification);

        // A clicked card is consumed by the action that it runs, so it is closed right away instead of
        // staying in the corner until it expires.
        dismiss(false);

        return true;
    }

    /** Set the text of a text view and hide it when the text is empty. */
    private static void setTextViewText(@NonNull TextView textView, @Nullable String text) {
        if (text == null || text.trim().isEmpty()) {
            textView.setText(null);
            textView.setVisibility(View.GONE);
        } else {
            textView.setText(text);
            textView.setVisibility(View.VISIBLE);
        }
    }

    private int dp(float dp) {
        return Math.round(ViewUtils.dpToPx(getContext(), dp));
    }
}
