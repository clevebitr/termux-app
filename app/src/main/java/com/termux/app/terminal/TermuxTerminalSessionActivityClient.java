package com.termux.app.terminal;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.text.TextUtils;
import android.widget.ListView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.ext.api.Extension;
import com.termux.app.ext.host.ExtensionHost;
import com.termux.app.ext.notifications.NotificationsExtension;
import com.termux.shared.data.DataUtils;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.app.widget.TerminalTextInputDialog;
import com.termux.app.TermuxActivity;
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase;
import com.termux.shared.termux.TermuxConstants;
import com.termux.app.TermuxService;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.terminal.io.BellHandler;
import com.termux.shared.logger.Logger;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalCommandResult;
import com.termux.terminal.TerminalNotification;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import com.termux.terminal.TextStyle;
import com.termux.view.TerminalView;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Properties;

/** The {@link TerminalSessionClient} implementation that may require an {@link Activity} for its interface methods. */
public class TermuxTerminalSessionActivityClient extends TermuxTerminalSessionClientBase {

    private final TermuxActivity mActivity;


    /** The maximum number of sessions that can be created from the app. */
    public static final int MAX_SESSIONS = 8;

    /**
     * The interval in milliseconds between two redraws of the pane that is not the active pane, so
     * that a pane that is flooded with output cannot take main thread time away from the active
     * pane. A value of 0 redraws the inactive pane on every screen update, like the active pane.
     */
    private static final long INACTIVE_PANE_REDRAW_INTERVAL_MS = 50;

    private SoundPool mBellSoundPool;

    private int mBellSoundId;

    /**
     * The animation of the session switching of the active pane, created on the first animated switch, or
     * {@code null} while no animated switch happened yet.
     */
    @Nullable
    private SessionSwitchAnimator mSessionSwitchAnimator;

    /** The list view and the runnable of the delayed scroll to the current session, or {@code null}. */
    @Nullable
    private ListView mScrollToSessionListView;
    @Nullable
    private Runnable mScrollToSessionRunnable;
    private int mScrollToSessionPosition;

    private static final String LOG_TAG = "TermuxTerminalSessionActivityClient";

    public TermuxTerminalSessionActivityClient(TermuxActivity activity) {
        this.mActivity = activity;
    }

    /**
     * @return The extension that owns the notification cards, or {@code null} while it is disabled, in which case
     *         the events of the sessions are dropped instead of being shown.
     */
    @Nullable
    private NotificationsExtension notifications() {
        return ExtensionHost.get(mActivity).findRunning(NotificationsExtension.class);
    }

    /**
     * Should be called when mActivity.onCreate() is called
     */
    public void onCreate() {
        // Set terminal fonts and colors
        checkForFontAndColors();
    }

    /**
     * Should be called when mActivity.onStart() is called
     */
    public void onStart() {
        // The service has connected, but data may have changed since we were last in the foreground.
        // Get the session stored in shared preferences stored by {@link #onStop} if its valid,
        // otherwise get the last session currently running.
        if (mActivity.getTermuxService() != null) {
            setCurrentSession(getCurrentStoredSessionOrLast());
            termuxSessionListNotifyUpdated();
        }

        // The current terminal session may have changed while being away, force
        // a refresh of the displayed terminal.
        mActivity.getTerminalView().onScreenUpdated();

        // The pane that is not the active pane was not redrawn while the activity was not visible.
        TerminalView inactivePaneView = mActivity.getInactiveTerminalPaneView();
        if (inactivePaneView != null) inactivePaneView.onScreenOutput();
    }

    /**
     * Should be called when mActivity.onResume() is called
     */
    public void onResume() {
        // Just initialize the mBellSoundPool and load the sound, otherwise bell might not run
        // the first time bell key is pressed and play() is called, since sound may not be loaded
        // quickly enough before the call to play(). https://stackoverflow.com/questions/35435625
        loadBellSoundPool();

        // The window background color and the status bar and navigation bar icon colors are based
        // on the terminal background color, which is set to the color scheme background color, so
        // they must be updated when the activity becomes visible.
        updateBackgroundColor();
    }

    /**
     * Should be called when mActivity.onStop() is called
     */
    public void onStop() {
        // Store current session in shared preferences so that it can be restored later in
        // {@link #onStart} if needed.
        setCurrentStoredSession();

        // Release mBellSoundPool resources, specially to prevent exceptions like the following to be thrown
        // java.util.concurrent.TimeoutException: android.media.SoundPool.finalize() timed out after 10 seconds
        // Bell is not played in background anyways
        // Related: https://stackoverflow.com/a/28708351/14686958
        releaseBellSoundPool();
    }

    /** Remove the pending delayed callbacks when the activity is destroyed. */
    public void onDestroy() {
        removePendingScrollToSession();
    }

    /**
     * Should be called when mActivity.reloadActivityStyling() is called
     */
    public void onReloadActivityStyling() {
        // Set terminal fonts and colors
        checkForFontAndColors();
    }



    @Override
    public void onTextChanged(@NonNull TerminalSession changedSession) {
        if (!mActivity.isVisible()) return;

        TerminalView changedView = mActivity.getTerminalViewForSession(changedSession);
        if (changedView == null) return;

        if (changedView == mActivity.getTerminalView()) {
            changedView.onScreenUpdated();
        } else {
            // Both panes of a split screen are updated in real time, but the pane that is not the
            // active pane is redrawn at most once per interval, instead of on every screen update.
            changedView.onScreenOutputThrottled(INACTIVE_PANE_REDRAW_INTERVAL_MS);
        }
    }

    @Override
    public void onTitleChanged(@NonNull TerminalSession updatedSession) {
        if (!mActivity.isVisible()) return;

        if (updatedSession != mActivity.getCurrentSession()) {
            // Only tell the user about the title change of other sessions than the current one, since the
            // user probably consciously caused the title change in the current session and does not want
            // to be interrupted for that. The card is shown instead of the toast when the `title` event is
            // enabled, so that both are not shown for the same change.
            if (!notifyTitleChangedSafely(updatedSession))
                mActivity.showToast(toToastTitle(updatedSession), true);
        }

        termuxSessionListNotifyUpdated();
    }

    @Override
    public void onSessionFinished(@NonNull TerminalSession finishedSession) {
        TermuxService service = mActivity.getTermuxService();

        if (service == null || service.wantsToStop()) {
            // The service wants to stop as soon as possible.
            mActivity.finishActivityIfNotFinishing();
            return;
        }

        int index = service.getIndexOfSession(finishedSession);

        // For plugin commands that expect the result back, we should immediately close the session
        // and send the result back instead of waiting fo the user to press enter.
        // The plugin can handle/show errors itself.
        boolean isPluginExecutionCommandWithPendingResult = false;
        TermuxSession termuxSession = service.getTermuxSession(index);
        if (termuxSession != null) {
            isPluginExecutionCommandWithPendingResult = termuxSession.getExecutionCommand().isPluginExecutionCommandWithPendingResult();
            if (isPluginExecutionCommandWithPendingResult)
                Logger.logVerbose(LOG_TAG, "The \"" + finishedSession.mSessionName + "\" session will be force finished automatically since result in pending.");
        }

        if (index >= 0) {
            boolean isPluginCommand = false;
            if (termuxSession != null) {
                com.termux.shared.shell.command.ExecutionCommand executionCommand = termuxSession.getExecutionCommand();
                isPluginCommand = executionCommand != null && executionCommand.isPluginExecutionCommand;
            }

            if (isPluginCommand) {
                // The result of a plugin command is shown to the user even when the command ran in the
                // current session, since the plugin that started it is in another app.
                NotificationsExtension notifications = notifications();
                if (notifications != null) notifications.onSessionFinished(finishedSession, true);
            } else if (mActivity.isVisible() && finishedSession != mActivity.getCurrentSession()) {
                // Show a card or the toast of the upstream app for non-current sessions that exit.
                // Verify that session was not removed before we got told about it finishing:
                NotificationsExtension finishedNotifications = notifications();
                if (finishedNotifications == null || !finishedNotifications.onSessionFinished(finishedSession, false))
                    mActivity.showToast(toToastTitle(finishedSession) + " - exited", true);
            }
        }

        if (mActivity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)) {
            // On Android TV devices we need to use older behaviour because we may
            // not be able to have multiple launcher icons.
            if (service.getTermuxSessionsSize() > 1 || isPluginExecutionCommandWithPendingResult) {
                removeFinishedSession(finishedSession);
            }
        } else {
            // Once we have a separate launcher icon for the failsafe session, it
            // should be safe to auto-close session on exit code '0' or '130'.
            if (finishedSession.getExitStatus() == 0 || finishedSession.getExitStatus() == 130 || isPluginExecutionCommandWithPendingResult) {
                removeFinishedSession(finishedSession);
            }
        }
    }

    @Override
    public void onCopyTextToClipboard(@NonNull TerminalSession session, String text) {
        if (!mActivity.isVisible()) return;

        // A terminal program, like a remote shell, could otherwise silently overwrite the clipboard,
        // so copying is disabled if the `terminal-osc52-clipboard` property is set to `off`.
        if (!mActivity.getProperties().isTerminalOsc52ClipboardWriteAllowed()) return;

        ShareUtils.copyTextToClipboard(mActivity, text);
    }

    /**
     * Return the clipboard text if the terminal program is allowed to read it with the `OSC 52`
     * escape, which requires the `terminal-osc52-clipboard` property to be set to `read-write`.
     * Reading is disabled by default, since a program could otherwise read everything the user has
     * copied without any confirmation.
     */
    @Override
    public String getClipboardText() {
        if (!mActivity.isVisible()) return null;
        if (!mActivity.getProperties().isTerminalOsc52ClipboardReadAllowed()) return null;

        String text;
        try {
            text = ShareUtils.getTextStringFromClipboardIfSet(mActivity, false);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to read the clipboard for an OSC 52 request", e);
            return null;
        }
        if (text == null) return null;

        // The response is written to the pty and could block the terminal if it is very large, so
        // limit it to the same size that is accepted when the clipbooard is written.
        if (text.length() > DataUtils.TRANSACTION_SIZE_LIMIT_IN_BYTES)
            text = text.substring(0, DataUtils.TRANSACTION_SIZE_LIMIT_IN_BYTES);

        return text;
    }

    @Override
    public void onPasteTextFromClipboard(@Nullable TerminalSession session) {
        if (!mActivity.isVisible()) return;

        // Paste into the terminal view of the session that asked for it, since the active pane may be a
        // different one, like when the text was selected in the inactive pane of a split screen.
        TerminalView terminalView = session != null ? mActivity.getTerminalViewForSession(session) : null;
        if (terminalView == null) terminalView = mActivity.getTerminalView();
        if (terminalView == null || terminalView.mEmulator == null) return;

        String text = ShareUtils.getTextStringFromClipboardIfSet(mActivity, true);
        if (text != null) terminalView.pasteText(text);
    }

    @Override
    public void onCommandFinished(@NonNull TerminalSession session, @NonNull TerminalCommandResult result) {
        // The notification cards are shown for the commands of all sessions, since the overlay is
        // shown over the whole terminal and the card says which session its command ran in.
        if (notifyCommandFinishedSafely(session, result)) return;

        // Fall back to the toast of the upstream app when the cards are disabled, which is only shown
        // for the current session since the user probably does not want to be interrupted by the
        // commands of the other sessions.
        if (result.getExitCode() == 0) return;
        if (!mActivity.isVisible()) return;
        if (session != mActivity.getCurrentSession()) return;

        mActivity.showToast(mActivity.getString(R.string.msg_command_failed, result.getExitCode()), false);
    }

    /**
     * Show the notification card of a finished command, without letting an exception escape into the
     * terminal emulator.
     *
     * The emulator processes the output of the session on the main thread, so an exception that is thrown
     * by one of the features that are hooked into it would crash the app and end the session. The cards are
     * optional, so a failure is logged and the fallback of the app is used instead.
     *
     * @return Whether a card was shown for the command.
     */
    private boolean notifyCommandFinishedSafely(@NonNull TerminalSession session, @NonNull TerminalCommandResult result) {
        try {
            NotificationsExtension notifications = notifications();
            return notifications != null && notifications.onCommandFinished(session, result);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to show the notification card of the finished command", e);
            return false;
        }
    }

    /** Show the notification card of a title change, see {@link #notifyCommandFinishedSafely}. */
    private boolean notifyTitleChangedSafely(@NonNull TerminalSession updatedSession) {
        try {
            NotificationsExtension notifications = notifications();
            return notifications != null && notifications.onTitleChanged(updatedSession);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to show the notification card of the title change", e);
            return false;
        }
    }

    @Override
    public void onTerminalNotification(@NonNull TerminalSession session, @NonNull TerminalNotification notification) {
        try {
            NotificationsExtension notifications = notifications();
            if (notifications != null) notifications.onOscNotification(session, notification);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to handle the OSC notification", e);
        }
    }

    /**
     * Decode the icon of an `OSC 99` notification only when the `notification-osc-icons` property is set,
     * since decoding it costs time and memory and the icon is dropped otherwise.
     */
    @Override
    public boolean shouldDecodeOscNotificationIcons() {
        NotificationsExtension notifications = notifications();
        return notifications != null && notifications.isOscIconsEnabled();
    }

    @Override
    public void onOsc99Close(@NonNull TerminalSession session, @Nullable String id) {
        try {
            NotificationsExtension notifications = notifications();
            if (notifications != null) notifications.onOsc99Close(id);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to close the OSC notification", e);
        }
    }

    @Override
    public void onOsc99AliveQuery(@NonNull TerminalSession session, @Nullable String id) {
        try {
            NotificationsExtension notifications = notifications();
            if (notifications != null) notifications.onOsc99AliveQuery(session, id);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to answer the OSC notification alive query", e);
        }
    }

    @Override
    public void onBell(@NonNull TerminalSession session) {
        if (!mActivity.isVisible()) return;

        // The card of a bell is only shown for the sessions that are not the current one, since a bell of
        // the current session is meant for the user that is looking at it anyway.
        if (session != mActivity.getCurrentSession()) {
            try {
                NotificationsExtension notifications = notifications();
                if (notifications != null) notifications.onBell(session);
            } catch (Exception e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Failed to show the notification card of the bell", e);
            }
        }

        switch (mActivity.getProperties().getBellBehaviour()) {
            case TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_VIBRATE:
                BellHandler.getInstance(mActivity).doBell();
                break;
            case TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_BEEP:
                loadBellSoundPool();
                if (mBellSoundPool != null)
                    mBellSoundPool.play(mBellSoundId, 1.f, 1.f, 1, 0, 1.f);
                break;
            case TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_IGNORE:
                // Ignore the bell character.
                break;
        }
    }

    @Override
    public void onColorsChanged(@NonNull TerminalSession changedSession) {
        if (mActivity.getCurrentSession() == changedSession)
            updateBackgroundColor();
    }

    @Override
    public void onTerminalCursorStateChange(boolean enabled) {
        // Do not start cursor blinking thread if activity is not visible
        if (enabled && !mActivity.isVisible()) {
            Logger.logVerbose(LOG_TAG, "Ignoring call to start cursor blinking since activity is not visible");
            return;
        }

        // If cursor is to enabled now, then start cursor blinking if blinking is enabled
        // otherwise stop cursor blinking
        mActivity.getTerminalView().setTerminalCursorBlinkerState(enabled, false);
    }

    @Override
    public void setTerminalShellPid(@NonNull TerminalSession terminalSession, int pid) {
        TermuxService service = mActivity.getTermuxService();
        if (service == null) return;
        
        TermuxSession termuxSession = service.getTermuxSessionForTerminalSession(terminalSession);
        if (termuxSession != null)
            termuxSession.getExecutionCommand().mPid = pid;
    }


    /**
     * Should be called when mActivity.onResetTerminalSession() is called
     */
    public void onResetTerminalSession() {
        // Ensure blinker starts again after reset if cursor blinking was disabled before reset like
        // with "tput civis" which would have called onTerminalCursorStateChange()
        mActivity.getTerminalView().setTerminalCursorBlinkerState(true, true);
    }



    @Override
    public Integer getTerminalCursorStyle() {
        return mActivity.getProperties().getTerminalCursorStyle();
    }



    /** Load mBellSoundPool */
    private synchronized void loadBellSoundPool() {
        if (mBellSoundPool == null) {
            mBellSoundPool = new SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
                new AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build()).build();

            try {
                mBellSoundId = mBellSoundPool.load(mActivity, com.termux.shared.R.raw.bell, 1);
            } catch (Exception e){
                // Catch java.lang.RuntimeException: Unable to resume activity {com.termux/com.termux.app.TermuxActivity}: android.content.res.Resources$NotFoundException: File res/raw/bell.ogg from drawable resource ID
                Logger.logStackTraceWithMessage(LOG_TAG, "Failed to load bell sound pool", e);
            }
        }
    }

    /** Release mBellSoundPool resources */
    private synchronized void releaseBellSoundPool() {
        if (mBellSoundPool != null) {
            mBellSoundPool.release();
            mBellSoundPool = null;
        }
    }



    /** Try switching to session. */
    public void setCurrentSession(TerminalSession session) {
        setCurrentSession(session, false, false);
    }

    /**
     * Show {@code session} in the active pane.
     *
     * @param animate Whether the frame of the session that is currently shown slides out while the new session
     *                slides in, which the switching gestures and the session commands request and the selection of
     *                a session in the drawer does not, since the finger is already at the list there.
     * @param forward Whether the next session is shown, which decides the direction of the animation.
     */
    private void setCurrentSession(TerminalSession session, boolean animate, boolean forward) {
        if (session == null) return;

        // A session cannot be attached to the two terminal views of a split screen at the same time,
        // since the views would resize it differently. So if the session is already shown in the
        // other pane, swap the sessions of the panes instead, so that the requested session is shown
        // in the active pane.
        if (mActivity.isSplitScreenEnabled() && session == mActivity.getInactiveTerminalPaneSession()) {
            mActivity.swapTerminalPaneSessions();
            return;
        }

        TerminalSession previousSession = mActivity.getCurrentSession();
        TerminalView terminalView = mActivity.getTerminalView();

        // The outgoing frame has to be captured before the view is attached to the new session, since the
        // view only holds one session and would have already replaced its content afterwards.
        Bitmap outgoingFrame = null;
        if (animate && terminalView != null && session != previousSession
            && mActivity.getSessionSwitchAnimation() == SessionSwitchAnimator.Mode.SLIDE) {
            mSessionSwitchAnimator = animatorFor(terminalView);
            outgoingFrame = mSessionSwitchAnimator.capture();
        }

        if (terminalView != null && terminalView.attachSession(session)) {
            // The drawer marks the session that is shown, so its rows have to be redrawn when it changes.
            termuxSessionListNotifyUpdated();
            // notify about switched session if not already displaying the session
            notifyOfSessionChange();

            // Only the session being displayed can have focus, so report the focus change to the terminal
            // programs of the previous and the new session, if they have enabled focus reporting with
            // `DECSET 1004`. The focus state of the new session is synced even if the window does not have
            // focus, so that a program that enables focus reporting later is reported the correct state.
            if (previousSession != null && previousSession.getEmulator() != null)
                previousSession.getEmulator().setWindowFocused(false);

            if (session.getEmulator() != null)
                session.getEmulator().setWindowFocused(mActivity.isWindowFocused());
        }

        // We call the following even when the session is already being displayed since config may
        // be stale, like current session not selected or scrolled to.
        checkAndScrollToSession(session);
        updateBackgroundColor();

        // Attaching the session clears the search, since its matches refer to the previous session's
        // buffer, so apply the query of the search bar to the new session.
        mActivity.refreshTerminalSearch();

        // The animation starts after the new content is in place, so that the view that slides in already
        // shows the new session instead of the old one.
        if (outgoingFrame != null && mSessionSwitchAnimator != null)
            mSessionSwitchAnimator.play(outgoingFrame, forward);
    }

    /** @return The animator of {@code terminalView}, created when the active pane changed since the last switch. */
    @NonNull
    private SessionSwitchAnimator animatorFor(@NonNull TerminalView terminalView) {
        SessionSwitchAnimator animator = mSessionSwitchAnimator;
        if (animator == null || animator.getView() != terminalView)
            animator = new SessionSwitchAnimator(terminalView);
        else
            // A previous animation has to be ended first, otherwise its translation would be captured as part
            // of the new frame and the two overlays would both stay in the container.
            animator.cancel();
        return animator;
    }

    void notifyOfSessionChange() {
        if (!mActivity.isVisible()) return;

        if (!mActivity.getProperties().areTerminalSessionChangeToastsDisabled()) {
            TerminalSession session = mActivity.getCurrentSession();
            mActivity.showToast(toToastTitle(session), false);
        }
    }

    public void switchToSession(boolean forward) {
        switchToSession(forward, false);
    }

    /**
     * Switch to the session that follows or precedes the current one.
     *
     * @param animate Whether to slide the frame of the current session out, which the session switching gesture
     *                and the session commands request, while the volume keys and the automatic switch after a
     *                session ended do not.
     */
    public void switchToSession(boolean forward, boolean animate) {
        TermuxService service = mActivity.getTermuxService();
        if (service == null) return;

        TerminalSession currentTerminalSession = mActivity.getCurrentSession();
        int index = service.getIndexOfSession(currentTerminalSession);
        int size = service.getTermuxSessionsSize();
        if (forward) {
            if (++index >= size) index = 0;
        } else {
            if (--index < 0) index = size - 1;
        }

        TermuxSession termuxSession = service.getTermuxSession(index);
        if (termuxSession != null)
            setCurrentSession(termuxSession.getTerminalSession(), animate, forward);
    }

    public void switchToSession(int index) {
        TermuxService service = mActivity.getTermuxService();
        if (service == null) return;

        TermuxSession termuxSession = service.getTermuxSession(index);
        if (termuxSession != null)
            setCurrentSession(termuxSession.getTerminalSession());
    }

    @SuppressLint("InflateParams")
    public void renameSession(final TerminalSession sessionToRename) {
        if (sessionToRename == null) return;

        TerminalTextInputDialog.show(mActivity, sessionToRename, R.string.title_rename_session,
            sessionToRename.mSessionName, R.string.action_rename_session_confirm, text -> {
                renameSession(sessionToRename, text);
                termuxSessionListNotifyUpdated();
            });
    }

    private void renameSession(TerminalSession sessionToRename, String text) {
        if (sessionToRename == null) return;
        sessionToRename.mSessionName = text;
        TermuxService service = mActivity.getTermuxService();
        if (service != null) {
            TermuxSession termuxSession = service.getTermuxSessionForTerminalSession(sessionToRename);
            if (termuxSession != null)
                termuxSession.getExecutionCommand().shellName = text;
        }
    }

    public void addNewSession(boolean isFailSafe, String sessionName) {
        TermuxService service = mActivity.getTermuxService();
        if (service == null) return;

        if (service.getTermuxSessionsSize() >= MAX_SESSIONS) {
            new MaterialAlertDialogBuilder(mActivity).setTitle(R.string.title_max_terminals_reached).setMessage(R.string.msg_max_terminals_reached)
                .setPositiveButton(android.R.string.ok, null).show();
        } else {
            TerminalSession currentSession = mActivity.getCurrentSession();

            String workingDirectory;
            if (currentSession == null) {
                workingDirectory = mActivity.getProperties().getDefaultWorkingDirectory();
            } else {
                workingDirectory = currentSession.getCwd();
            }

            TermuxSession newTermuxSession = service.createTermuxSession(null, null, null, workingDirectory, isFailSafe, sessionName);
            if (newTermuxSession == null) return;

            TerminalSession newTerminalSession = newTermuxSession.getTerminalSession();
            setCurrentSession(newTerminalSession);

            mActivity.getDrawer().closeDrawers();
        }
    }

    public void setCurrentStoredSession() {
        TerminalSession currentSession = mActivity.getCurrentSession();
        if (currentSession != null)
            mActivity.getPreferences().setCurrentSession(currentSession.mHandle);
        else
            mActivity.getPreferences().setCurrentSession(null);
    }

    /** The current session as stored or the last one if that does not exist. */
    public TerminalSession getCurrentStoredSessionOrLast() {
        TerminalSession stored = getCurrentStoredSession();

        if (stored != null) {
            // If a stored session is in the list of currently running sessions, then return it
            return stored;
        } else {
            // Else return the last session currently running
            TermuxService service = mActivity.getTermuxService();
            if (service == null) return null;

            TermuxSession termuxSession = service.getLastTermuxSession();
            if (termuxSession != null)
                return termuxSession.getTerminalSession();
            else
                return null;
        }
    }

    private TerminalSession getCurrentStoredSession() {
        String sessionHandle = mActivity.getPreferences().getCurrentSession();

        // If no session is stored in shared preferences
        if (sessionHandle == null)
            return null;

        // Check if the session handle found matches one of the currently running sessions
        TermuxService service = mActivity.getTermuxService();
        if (service == null) return null;

        return service.getTerminalSessionForHandle(sessionHandle);
    }

    public void removeFinishedSession(TerminalSession finishedSession) {
        // Return pressed with finished session - remove it.
        TermuxService service = mActivity.getTermuxService();
        if (service == null) return;

        int index = service.removeTermuxSession(finishedSession);

        int size = service.getTermuxSessionsSize();
        if (size == 0) {
            // There are no sessions to show, so finish the activity.
            mActivity.finishActivityIfNotFinishing();
        } else {
            if (index >= size) {
                index = size - 1;
            }
            TermuxSession termuxSession = service.getTermuxSession(index);
            if (termuxSession != null)
                setCurrentSession(termuxSession.getTerminalSession());
        }

        // The session was removed from the service, so no pane may keep showing it, like the hidden
        // secondary pane of a split screen that is not the active one.
        mActivity.detachTerminalPaneSession(finishedSession);
    }

    public void termuxSessionListNotifyUpdated() {
        mActivity.termuxSessionListNotifyUpdated();
    }

    public void checkAndScrollToSession(TerminalSession session) {
        if (!mActivity.isVisible()) return;
        TermuxService service = mActivity.getTermuxService();
        if (service == null) return;

        final int indexOfSession = service.getIndexOfSession(session);
        if (indexOfSession < 0) return;
        final ListView termuxSessionsListView = mActivity.findViewById(R.id.terminal_sessions_list);
        if (termuxSessionsListView == null) return;

        termuxSessionsListView.setItemChecked(indexOfSession, true);
        // Remove the previous delayed scroll, so that rapid session switches do not accumulate callbacks and
        // the pending one can be cleaned up when the activity is destroyed.
        removePendingScrollToSession();
        mScrollToSessionListView = termuxSessionsListView;
        mScrollToSessionPosition = indexOfSession;
        mScrollToSessionRunnable = () -> {
            ListView listView = mScrollToSessionListView;
            if (listView != null) listView.smoothScrollToPosition(mScrollToSessionPosition);
            mScrollToSessionListView = null;
            mScrollToSessionRunnable = null;
        };
        // Delay is necessary otherwise sometimes scroll to newly added session does not happen
        termuxSessionsListView.postDelayed(mScrollToSessionRunnable, 1000);
    }

    /** Remove the delayed scroll to the current session, if it is still pending. */
    private void removePendingScrollToSession() {
        if (mScrollToSessionListView != null && mScrollToSessionRunnable != null)
            mScrollToSessionListView.removeCallbacks(mScrollToSessionRunnable);
        mScrollToSessionListView = null;
        mScrollToSessionRunnable = null;
    }


    String toToastTitle(TerminalSession session) {
        TermuxService service = mActivity.getTermuxService();
        if (service == null) return null;

        final int indexOfSession = service.getIndexOfSession(session);
        if (indexOfSession < 0) return null;
        StringBuilder toastTitle = new StringBuilder("[" + (indexOfSession + 1) + "]");
        if (!TextUtils.isEmpty(session.mSessionName)) {
            toastTitle.append(" ").append(session.mSessionName);
        }
        String title = session.getTitle();
        if (!TextUtils.isEmpty(title)) {
            // Space to "[${NR}] or newline after session name:
            toastTitle.append(session.mSessionName == null ? " " : "\n");
            toastTitle.append(title);
        }
        return toastTitle.toString();
    }


    public void checkForFontAndColors() {
        try {
            File colorsFile = TermuxConstants.TERMUX_COLOR_PROPERTIES_FILE;
            File fontFile = TermuxConstants.TERMUX_FONT_FILE;

            final Properties props = new Properties();
            if (colorsFile.isFile()) {
                try (InputStream in = new FileInputStream(colorsFile)) {
                    props.load(in);
                }
            }

            TerminalColors.COLOR_SCHEME.updateWith(props);

            // Update the extra keys view colors, since the color scheme may have been changed by
            // Termux:Styling in the `colors.properties` file, which also defines the colors for the
            // extra keys view, unless they are overridden by the `extra-keys-*` properties in
            // `termux.properties`.
            mActivity.updateExtraKeysViewColors();

            // Update the app night mode, since it may be based on the color scheme with the
            // `color-scheme` value of the `night-mode` property. The activity is recreated if the
            // night mode actually changed.
            mActivity.updateNightMode();

            TerminalSession session = mActivity.getCurrentSession();
            if (session != null && session.getEmulator() != null) {
                session.getEmulator().mColors.reset();
            }
            updateBackgroundColor();

            final Typeface newTypeface = (fontFile.exists() && fontFile.length() > 0) ? Typeface.createFromFile(fontFile) : Typeface.MONOSPACE;

            // Use the `font-italic.ttf` file for italic text, if it exists, so that a real italic font
            // is used instead of the synthetic skew that is applied to the `font.ttf` glyphs. A failure
            // to load it must not prevent the font and colors from being applied, since the italic font
            // is optional.
            Typeface newItalicTypeface = null;
            File italicFontFile = TermuxConstants.TERMUX_FONT_ITALIC_FILE;
            if (italicFontFile.exists() && italicFontFile.length() > 0) {
                try {
                    newItalicTypeface = Typeface.createFromFile(italicFontFile);
                } catch (Exception e) {
                    Logger.logStackTraceWithMessage(LOG_TAG, "Failed to load the italic font file at \"" + italicFontFile.getAbsolutePath() + "\"", e);
                }
            }

            // Apply the font to the view of every pane, since the typeface is per view.
            for (TerminalView terminalView : mActivity.getTerminalViews())
                terminalView.setTypeface(newTypeface, newItalicTypeface);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Error in checkForFontAndColors()", e);
        }
    }

    public void updateBackgroundColor() {
        TerminalSession session = mActivity.getCurrentSession();

        // The sessions drawer follows the colors of the terminal too, so it is updated even when the
        // activity is not visible, so that it does not show the colors of the previous session scheme when
        // it is opened again.
        mActivity.updateDrawerColors(session);

        if (!mActivity.isVisible()) return;
        if (session != null && session.getEmulator() != null) {
            mActivity.updateWindowBackgroundColor(session.getEmulator().mColors.mCurrentColors[TextStyle.COLOR_INDEX_BACKGROUND]);
        }
    }

}
