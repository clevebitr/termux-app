package com.termux.app.ext.search;

import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.core.theme.ColorResolver;
import com.termux.app.widget.TerminalDialogBuilder;
import com.termux.app.widget.TerminalDialogStyles;
import com.termux.shared.view.KeyboardUtils;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import java.util.List;

/**
 * The search bar of the terminal, which finds the matches of a query in the screen and the transcript of
 * the active session, highlights them and lets the user jump between them.
 *
 * The bar is overlayed on top of the terminal instead of being part of its layout, so that the terminal
 * grid is not resized when it is shown, which would change the number of rows and columns.
 *
 * The bar can search case sensitively and with a regular expression, and it remembers the queries that were
 * used recently, so that a query does not have to be typed again. The options and the history are stored by
 * {@link TerminalSearchPreferences}.
 */
public final class TerminalSearchController {

    @NonNull
    private final TermuxActivity mActivity;
    @NonNull
    private final TerminalSearchPreferences mPreferences;

    @Nullable
    private View mSearchBar;
    @Nullable
    private EditText mTextInput;
    @Nullable
    private TextView mResults;
    @Nullable
    private Button mCaseSensitiveButton;
    @Nullable
    private Button mRegexButton;
    @Nullable
    private ImageButton mHistoryButton;
    @Nullable
    private View mPreviousButton;
    @Nullable
    private View mNextButton;
    @Nullable
    private View mCloseButton;
    @Nullable
    private TextWatcher mTextWatcher;

    private boolean mCaseSensitive;
    private boolean mRegex;
    private boolean mSetUp;

    /** The foreground, background and accent colors derived from the active session color scheme. */
    private int mForegroundColor;
    private int mBackgroundColor;
    private int mAccentColor;

    /** Escape leaves the search bar from any of its children, not only from the text input. */
    private final View.OnKeyListener mEscapeKeyListener = (view, keyCode, event) -> {
        if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_ESCAPE) {
            hide();
            return true;
        }
        return false;
    };

    /**
     * The delay before the query of the bar is applied, so that a search is not run for every keystroke.
     * The whole screen and transcript are searched for each query, which would make typing lag in a long
     * session, and a regular expression may be expensive.
     */
    private static final long SEARCH_DEBOUNCE_MILLIS = 120;

    /** The runnable that applies the query of the bar, which is scheduled by {@link #SEARCH_DEBOUNCE_MILLIS}. */
    private final Runnable mApplyQueryRunnable = this::applyQuery;

    public TerminalSearchController(@NonNull TermuxActivity activity) {
        mActivity = activity;
        mPreferences = new TerminalSearchPreferences(activity);
        mCaseSensitive = mPreferences.isCaseSensitive();
        mRegex = mPreferences.isRegex();
    }

    /**
     * Find the views of the search bar and set up their listeners, which must be called when the activity
     * created its content view.
     */
    public void setUp() {
        // Setting the bar up twice would attach a second set of listeners to the same views, which would
        // schedule every query twice and close the bar from the first old listener, so it is idempotent.
        if (mSetUp) return;

        mSearchBar = mActivity.findViewById(R.id.terminal_search_bar);
        if (mSearchBar == null) return;

        mTextInput = mActivity.findViewById(R.id.terminal_search_text_input);
        mResults = mActivity.findViewById(R.id.terminal_search_results);
        if (mTextInput == null) return;

        mTextWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (mTextInput == null || mSearchBar == null) return;
                // Clearing the text while the bar is hidden must not schedule a query again.
                if (mSearchBar.getVisibility() != View.VISIBLE) return;

                // The query is applied after a short delay instead of on every keystroke, since the whole
                // screen and transcript are searched for each query, which would make typing lag.
                mTextInput.removeCallbacks(mApplyQueryRunnable);
                mTextInput.postDelayed(mApplyQueryRunnable, SEARCH_DEBOUNCE_MILLIS);
            }
        };
        mTextInput.addTextChangedListener(mTextWatcher);

        mTextInput.setOnEditorActionListener((v, actionId, event) -> {
            // Pressing the enter/search key on the soft or hardware keyboard selects the next match.
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_NEXT ||
                (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                findNext(true);
                return true;
            }
            return false;
        });

        // Escape leaves the search bar, like it leaves the other surfaces that the keyboard navigation drives.
        // It is attached to every child of the bar, because a key event goes to the focused view and not to the
        // text input once a button of the bar has the focus.
        mSearchBar.setOnKeyListener(mEscapeKeyListener);
        if (mSearchBar instanceof ViewGroup) {
            ViewGroup bar = (ViewGroup) mSearchBar;
            for (int index = 0; index < bar.getChildCount(); index++)
                bar.getChildAt(index).setOnKeyListener(mEscapeKeyListener);
        }
        mTextInput.setOnKeyListener(mEscapeKeyListener);

        mPreviousButton = mActivity.findViewById(R.id.terminal_search_previous_button);
        mNextButton = mActivity.findViewById(R.id.terminal_search_next_button);
        mCloseButton = mActivity.findViewById(R.id.terminal_search_close_button);
        if (mPreviousButton != null) mPreviousButton.setOnClickListener(v -> findNext(false));
        if (mNextButton != null) mNextButton.setOnClickListener(v -> findNext(true));
        if (mCloseButton != null) mCloseButton.setOnClickListener(v -> hide());

        mCaseSensitiveButton = mActivity.findViewById(R.id.terminal_search_case_button);
        mRegexButton = mActivity.findViewById(R.id.terminal_search_regex_button);
        mHistoryButton = mActivity.findViewById(R.id.terminal_search_history_button);

        if (mCaseSensitiveButton != null)
            mCaseSensitiveButton.setOnClickListener(v -> setSearchOptions(!mCaseSensitive, mRegex));
        if (mRegexButton != null)
            mRegexButton.setOnClickListener(v -> setSearchOptions(mCaseSensitive, !mRegex));
        if (mHistoryButton != null)
            mHistoryButton.setOnClickListener(v -> showHistory());

        applyColors();
        updateHistoryButton();
        mSetUp = true;
    }

    /**
     * Remove the listeners and the delayed callbacks that {@link #setUp()} installed and hide the bar, so that
     * a disabled extension leaves no listener behind and enabling it again does not stack a second set.
     */
    public void release() {
        if (isVisible()) hide();

        if (mTextInput != null) {
            mTextInput.removeCallbacks(mApplyQueryRunnable);
            if (mTextWatcher != null) mTextInput.removeTextChangedListener(mTextWatcher);
            mTextInput.setOnEditorActionListener(null);
            mTextInput.setOnKeyListener(null);
        }
        mTextWatcher = null;

        if (mSearchBar != null) {
            mSearchBar.setOnKeyListener(null);
            if (mSearchBar instanceof ViewGroup) {
                ViewGroup bar = (ViewGroup) mSearchBar;
                for (int index = 0; index < bar.getChildCount(); index++)
                    bar.getChildAt(index).setOnKeyListener(null);
            }
        }

        clearClickListener(mPreviousButton);
        clearClickListener(mNextButton);
        clearClickListener(mCloseButton);
        clearClickListener(mCaseSensitiveButton);
        clearClickListener(mRegexButton);
        clearClickListener(mHistoryButton);

        mPreviousButton = null;
        mNextButton = null;
        mCloseButton = null;
        mCaseSensitiveButton = null;
        mRegexButton = null;
        mHistoryButton = null;
        mSearchBar = null;
        mTextInput = null;
        mResults = null;
        mSetUp = false;
    }

    private static void clearClickListener(@Nullable View view) {
        if (view == null) return;
        view.setOnClickListener(null);
        view.setOnKeyListener(null);
    }

    /** Show the search bar and focus its text input, so that the user can type a query. */
    public void show() {
        if (mSearchBar == null || mTextInput == null || mActivity.getTerminalView() == null) return;
        // The active session may have changed its color scheme while the bar was hidden.
        applyColors();
        if (isVisible()) {
            mTextInput.requestFocus();
            return;
        }

        applySearchOptions();
        mSearchBar.setVisibility(View.VISIBLE);
        mTextInput.removeCallbacks(mApplyQueryRunnable);
        mTextInput.setText(null);
        mTextInput.requestFocus();
        // A hardware keyboard types into the field directly, while a raised soft keyboard lets the input method take
        // Tab and the movement keys, so the soft keyboard is only raised when the screen is the input device. The
        // state is read here instead of when the bar is set up, since the keyboard may have been connected since.
        if (!KeyboardUtils.isHardKeyboardConnected(mActivity))
            KeyboardUtils.showSoftKeyboard(mActivity, mTextInput);
        updateResults();
    }

    /** Hide the search bar and clear the search highlights. */
    public void hide() {
        if (mSearchBar == null || mTextInput == null || !isVisible()) return;

        // The query that was looked for is the one that the user wants to find again later, so it is
        // remembered when the bar is closed instead of on every keystroke.
        addCurrentQueryToHistory();

        // The bar is hidden before its text is cleared, so the watcher ignores the clear and cannot schedule
        // the query again after the debounce was removed.
        mSearchBar.setVisibility(View.GONE);
        mTextInput.removeCallbacks(mApplyQueryRunnable);
        mTextInput.setText(null);

        TerminalView terminalView = mActivity.getTerminalView();
        if (terminalView == null) return;

        terminalView.clearSearch();
        terminalView.requestFocus();
        KeyboardUtils.hideSoftKeyboard(mActivity, terminalView);
    }

    /** @return Whether the search bar is shown. */
    public boolean isVisible() {
        return mSearchBar != null && mSearchBar.getVisibility() == View.VISIBLE;
    }

    /**
     * Apply the query of the search bar to the current session again, which is required after a session
     * switch since the search matches of the previous session's buffer are then invalid.
     */
    public void refresh() {
        // Session switches and color scheme reloads both refresh the bar through this entry point.
        applyColors();
        if (!isVisible() || mTextInput == null || mActivity.getTerminalView() == null) return;

        TerminalView terminalView = mActivity.getTerminalView();
        if (terminalView == null) return;

        // The other pane has its own view, which may not have seen the options yet.
        applySearchOptions();
        terminalView.setSearchQuery(mTextInput.getText().toString());
        updateResults();
    }

    /** Set whether the search is case sensitive and whether its query is a regular expression. */
    private void setSearchOptions(boolean caseSensitive, boolean regex) {
        if (mCaseSensitive == caseSensitive && mRegex == regex) return;

        mCaseSensitive = caseSensitive;
        mRegex = regex;
        mPreferences.setCaseSensitive(caseSensitive);
        mPreferences.setRegex(regex);

        updateOptionButtons();
        applySearchOptions();
        updateResults();
    }

    /** Apply the current options to the terminal view and re-run its search query with them. */
    private void applySearchOptions() {
        TerminalView terminalView = mActivity.getTerminalView();
        if (terminalView != null) terminalView.setSearchOptions(mCaseSensitive, mRegex);
    }

    /** Show which options are enabled, since a toggle button has no visible state of its own. */
    private void updateOptionButtons() {
        updateOptionButton(mCaseSensitiveButton, mCaseSensitive);
        updateOptionButton(mRegexButton, mRegex);
    }

    private void updateOptionButton(@Nullable Button button, boolean enabled) {
        if (button == null) return;

        button.setSelected(enabled);
        button.setAlpha(enabled ? 1f : 0.4f);
        button.setTextColor(enabled ? mAccentColor : mForegroundColor);
        button.setTypeface(button.getTypeface(), enabled ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    /**
     * Apply the colors of the active session to the bar, its text, its icons and its options, so that the
     * search surface follows the terminal color scheme instead of the app theme.
     */
    private void applyColors() {
        if (mSearchBar == null) return;

        TerminalSession session = mActivity.getCurrentSession();
        mForegroundColor = ColorResolver.getSessionColor(session, ColorResolver.THEME_FOREGROUND);
        mBackgroundColor = TerminalDialogStyles.getBackgroundColor(null, mForegroundColor, session);
        mAccentColor = TerminalDialogStyles.getAccentColor(null, mForegroundColor, session);

        Drawable background = mSearchBar.getBackground();
        GradientDrawable shape;
        if (background instanceof GradientDrawable) {
            shape = (GradientDrawable) background.mutate();
        } else {
            shape = new GradientDrawable();
            shape.setShape(GradientDrawable.RECTANGLE);
        }
        shape.setColor(mBackgroundColor);
        shape.setStroke(TerminalDialogStyles.dp(mActivity, 1), mAccentColor);
        mSearchBar.setBackground(shape);

        if (mTextInput != null) {
            mTextInput.setTextColor(mForegroundColor);
            mTextInput.setHintTextColor(ColorResolver.scaleAlpha(mForegroundColor, 0.55f));
            mTextInput.setHighlightColor(ColorResolver.scaleAlpha(mAccentColor, 0.30f));
        }
        if (mResults != null)
            mResults.setTextColor(ColorResolver.scaleAlpha(mForegroundColor, 0.6f));

        setTextColor(mPreviousButton, mForegroundColor);
        setTextColor(mNextButton, mForegroundColor);
        setTextColor(mCloseButton, mForegroundColor);
        if (mHistoryButton != null) mHistoryButton.setColorFilter(mForegroundColor);

        updateOptionButtons();
    }

    private static void setTextColor(@Nullable View view, int color) {
        if (view instanceof TextView) ((TextView) view).setTextColor(color);
    }

    /** Show the recent queries, so that one of them can be used again without typing it. */
    private void showHistory() {
        if (mTextInput == null) return;

        List<String> history = mPreferences.getHistory();
        if (history.isEmpty()) {
            mActivity.showToast(mActivity.getString(R.string.action_search_history_empty), false);
            return;
        }

        TerminalSession session = mActivity.getCurrentSession();
        int foreground = ColorResolver.getSessionColor(session, ColorResolver.THEME_FOREGROUND);
        int background = TerminalDialogStyles.getBackgroundColor(null, foreground, session);
        int accent = TerminalDialogStyles.getAccentColor(null, foreground, session);

        LinearLayout list = new LinearLayout(mActivity);
        list.setOrientation(LinearLayout.VERTICAL);
        int listPadding = TerminalDialogStyles.dp(mActivity, 8);
        list.setPadding(listPadding, listPadding, listPadding, listPadding);

        final Dialog[] dialogHolder = new Dialog[1];
        TextView firstRow = null;
        int rowPaddingHorizontal = TerminalDialogStyles.dp(mActivity, 12);
        int rowPaddingVertical = TerminalDialogStyles.dp(mActivity, 8);
        int rowMinHeight = TerminalDialogStyles.dp(mActivity, 48);
        for (String query : history) {
            TextView row = TerminalDialogStyles.createTextView(mActivity, foreground, 14, false, false);
            row.setText(query);
            row.setSingleLine(true);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setPadding(rowPaddingHorizontal, rowPaddingVertical,
                rowPaddingHorizontal, rowPaddingVertical);
            row.setMinHeight(rowMinHeight);
            row.setBackground(TerminalDialogStyles.createRowBackground(mActivity, accent));
            row.setFocusable(true);
            row.setClickable(true);
            row.setOnClickListener(v -> {
                if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                selectHistoryQuery(query);
            });
            list.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            if (firstRow == null) firstRow = row;
        }

        TerminalDialogBuilder.Style style = new TerminalDialogBuilder.Style(foreground, background, accent,
            TerminalDialogStyles.DIALOG_CORNER_DP, 1, 14, false);
        TerminalDialogBuilder builder = TerminalDialogBuilder.create(mActivity, style)
            .setTitle(mActivity.getString(R.string.action_search_history_title))
            .setContent(list)
            .setOnDismissListener(this::restoreSearchFocusAfterHistory);
        builder.addButton(mActivity.getString(android.R.string.cancel), null);

        dialogHolder[0] = builder.show();
        if (firstRow != null) firstRow.post(firstRow::requestFocus);
    }

    /** Put the chosen query into the input and search it, like typing it did. */
    private void selectHistoryQuery(@NonNull String query) {
        if (mTextInput == null) return;

        mPreferences.addToHistory(query);
        mTextInput.setText(query);
        mTextInput.setSelection(mTextInput.getText().length());
        updateHistoryButton();
    }

    /** Return the focus and the input method to the search input after its history dialog closes. */
    private void restoreSearchFocusAfterHistory() {
        if (mTextInput != null && isVisible()) {
            mTextInput.requestFocus();
            KeyboardUtils.showSoftKeyboard(mActivity, mTextInput);
            return;
        }

        TerminalView terminalView = mActivity.getTerminalView();
        if (terminalView == null) return;
        terminalView.requestFocus();
        KeyboardUtils.hideSoftKeyboard(mActivity, terminalView);
    }

    /** Record the query of the bar, so that it can be picked from the history later. */
    private void addCurrentQueryToHistory() {
        if (mTextInput == null) return;

        String query = mTextInput.getText().toString().trim();
        if (query.isEmpty()) return;

        mPreferences.addToHistory(query);
        updateHistoryButton();
    }

    private void updateHistoryButton() {
        if (mHistoryButton == null) return;

        boolean hasHistory = !mPreferences.getHistory().isEmpty();
        mHistoryButton.setEnabled(hasHistory);
        mHistoryButton.setAlpha(hasHistory ? 1f : 0.4f);
    }

    /**
     * Apply the query of the search bar to the terminal view and update the shown result count, which is
     * delayed by {@link #SEARCH_DEBOUNCE_MILLIS} after the query changed.
     */
    private void applyQuery() {
        if (mTextInput == null) return;

        TerminalView terminalView = mActivity.getTerminalView();
        if (terminalView == null) return;

        terminalView.setSearchQuery(mTextInput.getText().toString());
        updateResults();
    }

    /** Select the next or the previous match of the query. */
    private void findNext(boolean forward) {
        TerminalView terminalView = mActivity.getTerminalView();
        if (terminalView == null) return;

        // The query that was typed may not have been applied yet, since it is applied after a delay. It is
        // applied now instead, which already selects the most recent match, so the search must not jump to
        // the next one and skip it.
        if (mTextInput != null && mTextInput.removeCallbacks(mApplyQueryRunnable)) {
            applyQuery();
        } else {
            terminalView.findNextSearchMatch(forward);
            updateResults();
        }

        addCurrentQueryToHistory();
    }

    /** Show which of the matches of the query is selected, like `2/7`. */
    private void updateResults() {
        TerminalView terminalView = mActivity.getTerminalView();
        if (mResults == null || mTextInput == null || terminalView == null) return;

        if (terminalView.isSearchRegexInvalid()) {
            mResults.setText(R.string.action_search_invalid_regex);
            return;
        }

        int count = terminalView.getSearchMatchCount();
        if (count == 0) {
            // Do not show "0/0" for an empty query, only if the query has no matches.
            boolean hasQuery = mTextInput.getText().length() > 0;
            mResults.setText(hasQuery ? mActivity.getString(R.string.action_search_results, 0, 0) : "");
        } else {
            mResults.setText(mActivity.getString(R.string.action_search_results,
                terminalView.getSearchMatchIndex() + 1, count));
        }
    }
}
