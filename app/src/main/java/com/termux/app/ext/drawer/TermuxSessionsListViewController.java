package com.termux.app.ext.drawer;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.List;

public class TermuxSessionsListViewController extends ArrayAdapter<TermuxSession> implements AdapterView.OnItemClickListener, AdapterView.OnItemLongClickListener {

    final TermuxActivity mActivity;
    /** The drawer whose colors the rows follow, see {@link TerminalDrawerController}. */
    final TerminalDrawerController mDrawerController;

    final StyleSpan boldSpan = new StyleSpan(Typeface.BOLD);
    final StyleSpan italicSpan = new StyleSpan(Typeface.ITALIC);

    /** The radius of the accent strip in dp, which is half of its 3dp width, so that it is a capsule. */
    private static final float ACCENT_STRIP_RADIUS_DP = 1.5f;

    /** The token of the session whose details were last scheduled for a row, to drop stale callbacks. */
    private static final class DetailsBinding {
        final int pid;

        DetailsBinding(int pid) {
            this.pid = pid;
        }
    }

    /** Whether the adapter was disposed, so background details must not update any row anymore. */
    private boolean mDisposed;

    public TermuxSessionsListViewController(TermuxActivity activity, List<TermuxSession> sessionList,
                                            TerminalDrawerController drawerController) {
        super(activity.getApplicationContext(), R.layout.item_terminal_sessions_list, sessionList);
        this.mActivity = activity;
        this.mDrawerController = drawerController;
    }

    /** Stop accepting background details callbacks when the drawer extension is disabled. */
    public void dispose() {
        mDisposed = true;
    }

    @SuppressLint("SetTextI18n")
    @NonNull
    @Override
    public View getView(int position, View convertView, @NonNull ViewGroup parent) {
        View sessionRowView = convertView;
        if (sessionRowView == null) {
            LayoutInflater inflater = mActivity.getLayoutInflater();
            sessionRowView = inflater.inflate(R.layout.item_terminal_sessions_list, parent, false);
        }

        TextView sessionTitleView = sessionRowView.findViewById(R.id.session_title);
        TextView sessionDetailsView = sessionRowView.findViewById(R.id.session_details);

        TerminalSession sessionAtRow = getItem(position).getTerminalSession();
        if (sessionAtRow == null) {
            sessionTitleView.setText("null session");
            sessionDetailsView.setTag(null);
            sessionDetailsView.setText(null);
            sessionDetailsView.setVisibility(View.GONE);
            return sessionRowView;
        }

        // The drawer follows the colors of the terminal color scheme, so the row background and the text
        // colors come from the activity instead of from the app theme. The accent strip marks the session
        // that is shown in the active pane, like the border of the active pane of the split screen.
        sessionRowView.setBackground(mDrawerController.newSessionRowBackground());

        View accentView = sessionRowView.findViewById(R.id.session_accent);
        boolean isCurrentSession = sessionAtRow == mActivity.getCurrentSession();
        // The background is a state list, so the row of the session that is shown is tinted only when it is
        // activated; without this the tint of the current session would never be drawn.
        sessionRowView.setActivated(isCurrentSession);
        // The accent strip marks the session that is shown in the active pane, like the border of the active
        // pane of the split screen. It is a capsule: the radius is half of its width, so that both ends are round
        // and the strip reads as a marker inside the rounded row instead of as the edge of the row.
        GradientDrawable accentBackground = new GradientDrawable();
        accentBackground.setShape(GradientDrawable.RECTANGLE);
        accentBackground.setCornerRadius(ViewUtils.dpToPx(mActivity, ACCENT_STRIP_RADIUS_DP));
        accentBackground.setColor(isCurrentSession ? mDrawerController.getAccentColor() : Color.TRANSPARENT);
        accentView.setBackground(accentBackground);

        final int foregroundColor = mDrawerController.getForegroundColor();
        final int secondaryColor = mDrawerController.getSecondaryTextColor();

        String name = sessionAtRow.mSessionName;
        String sessionTitle = sessionAtRow.getTitle();

        String numberPart = "[" + (position + 1) + "] ";
        String sessionNamePart = (TextUtils.isEmpty(name) ? "" : name);
        String sessionTitlePart = (TextUtils.isEmpty(sessionTitle) ? "" : ((sessionNamePart.isEmpty() ? "" : "\n") + sessionTitle));

        String fullSessionTitle = numberPart + sessionNamePart + sessionTitlePart;
        SpannableString fullSessionTitleStyled = new SpannableString(fullSessionTitle);
        fullSessionTitleStyled.setSpan(boldSpan, 0, numberPart.length() + sessionNamePart.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        fullSessionTitleStyled.setSpan(italicSpan, numberPart.length() + sessionNamePart.length(), fullSessionTitle.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        sessionTitleView.setText(fullSessionTitleStyled);

        boolean sessionRunning = sessionAtRow.isRunning();

        if (sessionRunning) {
            sessionTitleView.setPaintFlags(sessionTitleView.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
        } else {
            sessionTitleView.setPaintFlags(sessionTitleView.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        }
        int color = sessionRunning || sessionAtRow.getExitStatus() == 0
            ? (sessionRunning ? foregroundColor : secondaryColor) : mDrawerController.getErrorColor();
        sessionTitleView.setTextColor(color);

        // Show the info about the session below the title, like the pid and the name of the foreground
        // process and the current working directory of the shell. The pid is shown immediately from the
        // fresh cache when there is one; otherwise the process details are read on the background executor
        // and applied only if this row is still bound to the same session.
        bindSessionDetails(sessionDetailsView, sessionAtRow.getPid(), secondaryColor);
        return sessionRowView;
    }

    /**
     * Bind the details line of a row without reading {@code /proc} on the main thread.
     *
     * <p>The binding is stored as the tag of the details view, so a callback from a row that was recycled for
     * another session, or from a row that was rebound, is dropped instead of writing into the wrong row.</p>
     */
    private void bindSessionDetails(@NonNull TextView detailsView, int pid, int secondaryColor) {
        detailsView.setTextColor(secondaryColor);

        if (pid <= 0) {
            detailsView.setTag(null);
            detailsView.setText(null);
            detailsView.setVisibility(View.GONE);
            return;
        }

        final DetailsBinding binding = new DetailsBinding(pid);
        detailsView.setTag(binding);

        String cachedDetails = SessionDetails.getCachedShortDetails(pid);
        String details = formatSessionDetails(pid, cachedDetails);
        detailsView.setText(details);
        detailsView.setVisibility(details == null ? View.GONE : View.VISIBLE);

        if (cachedDetails != null || mDisposed) return;

        mDrawerController.loadShortDetails(pid, shortDetails -> {
            if (mDisposed) return;
            Object tag = detailsView.getTag();
            if (!(tag instanceof DetailsBinding)) return;
            DetailsBinding currentBinding = (DetailsBinding) tag;
            if (currentBinding != binding || currentBinding.pid != pid) return;
            String loadedDetails = formatSessionDetails(pid, shortDetails);
            detailsView.setText(loadedDetails);
            detailsView.setVisibility(loadedDetails == null ? View.GONE : View.VISIBLE);
        });
    }

    /**
     * @return The details line of {@code pid} with the parts that could be read, or {@code null} if the
     *         session has no pid anymore.
     */
    @Nullable
    private String formatSessionDetails(int pid, @Nullable String shortDetails) {
        if (pid <= 0) return null;

        List<String> details = new ArrayList<>(2);
        details.add(mActivity.getString(R.string.termux_session_details_pid, pid));
        if (shortDetails != null && !shortDetails.isEmpty()) details.add(shortDetails);

        return SessionDetails.join(details, " · ");
    }

    @Override
    public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
        TermuxSession clickedSession = getItem(position);
        mActivity.getTermuxTerminalSessionClient().setCurrentSession(clickedSession.getTerminalSession());
        mActivity.getDrawer().closeDrawers();
    }

    @Override
    public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
        final TermuxSession selectedSession = getItem(position);
        mActivity.getTermuxTerminalSessionClient().renameSession(selectedSession.getTerminalSession());
        return true;
    }

}
