package com.termux.app.terminal;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.media.AudioManager;
import android.os.Build;
import android.os.Environment;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.drawerlayout.widget.DrawerLayout;

import com.termux.R;
import com.termux.app.ForkInfo;
import com.termux.app.TermuxActivity;
import com.termux.app.core.config.ConfigRepository;
import com.termux.app.core.config.ConfigSnapshot;
import com.termux.app.core.config.PropertyKeys;
import com.termux.app.core.theme.ColorResolver;
import com.termux.app.ext.host.ExtensionHost;
import com.termux.app.ext.volumekeys.VolumeKeyActions;
import com.termux.app.ext.volumekeys.VolumeKeysExtension;
import com.termux.app.models.UserAction;
import com.termux.app.terminal.io.KeyboardShortcut;
import com.termux.app.widget.TerminalDialogBuilder;
import com.termux.app.widget.TerminalDialogStyles;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.android.AndroidUtils;
import com.termux.shared.data.DataUtils;
import com.termux.shared.file.FileUtils;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.logger.Logger;
import com.termux.shared.markdown.MarkdownUtils;
import com.termux.shared.models.ReportInfo;
import com.termux.shared.shell.ShellUtils;
import com.termux.shared.termux.TermuxBootstrap;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.termux.data.TermuxUrlUtils;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysView;
import com.termux.shared.termux.extrakeys.SpecialButton;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.terminal.TermuxTerminalViewClientBase;
import com.termux.shared.termux.terminal.io.TerminalExtraKeys;
import com.termux.shared.view.KeyboardUtils;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.KeyHandler;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

public class TermuxTerminalViewClient extends TermuxTerminalViewClientBase {

    /** The input type that presents the terminal to the IME as a plain text editor. */
    private static final int TEXT_EDITOR_INPUT_TYPE =
        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_NORMAL;

    final TermuxActivity mActivity;

    /**
     * The {@link TerminalView} of the pane that this client controls. A {@link TermuxActivity} may
     * show two panes when split screen is enabled, and each pane has its own client, since the
     * callbacks of a view must act on the view that received the event instead of the active pane.
     */
    final TerminalView mTerminalView;

    final TermuxTerminalSessionActivityClient mTermuxTerminalSessionActivityClient;

    /** Keeping track of the special keys acting as Ctrl and Fn for the soft keyboard and other hardware keys. */
    boolean mVirtualControlKeyDown, mVirtualFnKeyDown;

    /** Whether the long press action of the volume key that is currently held down has already been
     * performed, so that the single press action is not also performed when the key is released. */
    private boolean mVolumeKeyLongPressTriggered;

    private Runnable mShowSoftKeyboardRunnable;

    private boolean mShowSoftKeyboardIgnoreOnce;
    private boolean mShowSoftKeyboardWithDelayOnce;

    private boolean mTerminalCursorBlinkerStateAlreadySet;

    private List<KeyboardShortcut> mSessionShortcuts;

    /**
     * Whether the pointer dependent behaviours follow the presence of a mouse, which is the `mouse-adaptive-input`
     * property. Cached until the properties are reloaded, since the getters are called for every scroll and hover
     * event of the terminal view.
     */
    private boolean mMouseAdaptiveInput;

    private static final String LOG_TAG = "TermuxTerminalViewClient";

    public TermuxTerminalViewClient(TermuxActivity activity, @NonNull TerminalView terminalView,
                                    TermuxTerminalSessionActivityClient termuxTerminalSessionActivityClient) {
        this.mActivity = activity;
        this.mTerminalView = terminalView;
        this.mTermuxTerminalSessionActivityClient = termuxTerminalSessionActivityClient;
    }

    public TermuxActivity getActivity() {
        return mActivity;
    }

    /**
     * Should be called when mActivity.onCreate() is called
     */
    public void onCreate() {
        onReloadProperties();

        mTerminalView.setTextSize(mActivity.getPreferences().getFontSize());
        mTerminalView.setKeepScreenOn(mActivity.getPreferences().shouldKeepScreenOn());

        setTerminalViewFocusChangeListener();
    }

    /**
     * Should be called when mActivity.onStart() is called
     */
    public void onStart() {
        // Set {@link TerminalView#TERMINAL_VIEW_KEY_LOGGING_ENABLED} value
        // Also required if user changed the preference from {@link TermuxSettings} activity and returns
        boolean isTerminalViewKeyLoggingEnabled = mActivity.getPreferences().isTerminalViewKeyLoggingEnabled();
        mTerminalView.setIsTerminalViewKeyLoggingEnabled(isTerminalViewKeyLoggingEnabled);

        // Piggyback on the terminal view key logging toggle for now, should add a separate toggle in future
        mActivity.getTermuxActivityRootView().setIsRootViewLoggingEnabled(isTerminalViewKeyLoggingEnabled);
        ViewUtils.setIsViewUtilsLoggingEnabled(isTerminalViewKeyLoggingEnabled);
    }

    /**
     * Should be called when mActivity.onResume() is called
     */
    public void onResume() {
        // While the search bar is open its input is the focus and input target of the surface, so returning
        // from the background must not move the focus to the terminal or show the terminal keyboard.
        if (mTerminalView == mActivity.getTerminalView() && mActivity.isTerminalSearchBarVisible()) {
            View searchInput = mActivity.findViewById(R.id.terminal_search_text_input);
            if (searchInput != null && !searchInput.hasFocus()) {
                searchInput.requestFocus();
                KeyboardUtils.showSoftKeyboard(mActivity, searchInput);
            }
        } else {
            // Show the soft keyboard if required
            setSoftKeyboardState(true, mActivity.isActivityRecreated());
        }

        mTerminalCursorBlinkerStateAlreadySet = false;

        if (mTerminalView.mEmulator != null) {
            // Start terminal cursor blinking if enabled
            // If emulator is already set, then start blinker now, otherwise wait for onEmulatorSet()
            // event to start it. This is needed since onEmulatorSet() may not be called after
            // TermuxActivity is started after device display timeout with double tap and not power button.
            setTerminalCursorBlinkerState(true);
            mTerminalCursorBlinkerStateAlreadySet = true;
        }
    }

    /**
     * Should be called when mActivity.onStop() is called
     */
    public void onStop() {
        // Stop terminal cursor blinking if enabled
        setTerminalCursorBlinkerState(false);
    }

    /**
     * Should be called when mActivity.reloadProperties() is called
     */
    public void onReloadProperties() {
        setSessionShortcuts();

        // The pointer dependent behaviours only follow a connected mouse when this property is enabled; the value is
        // cached here since the getters run for every scroll and hover event.
        ConfigSnapshot snapshot = ConfigRepository.get().current();
        mMouseAdaptiveInput = snapshot.getBoolean(PropertyKeys.MOUSE_ADAPTIVE_INPUT, false);

        // Restart the input connection so that the IME reloads the input attributes returned by
        // TerminalView.onCreateInputConnection(), since properties like gboard-cjk-workaround may have changed.
        TerminalView terminalView = mTerminalView;
        if (terminalView != null) terminalView.restartInputConnection();
    }

    /**
     * Restart the input connection of the terminal view so that the IME reads the input type again, which is
     * needed after a hardware keyboard was attached or detached or the soft keyboard was shown or hidden.
     */
    public void restartInputConnection() {
        TerminalView terminalView = mTerminalView;
        if (terminalView != null) terminalView.restartInputConnection();
    }

    /**
     * Should be called when mActivity.reloadActivityStyling() is called
     */
    public void onReloadActivityStyling() {
        // Show the soft keyboard if required
        setSoftKeyboardState(false, true);

        // Start terminal cursor blinking if enabled
        setTerminalCursorBlinkerState(true);
    }

    /**
     * Should be called when {@link com.termux.view.TerminalView#mEmulator} is set
     */
    @Override
    public void onEmulatorSet() {
        if (!mTerminalCursorBlinkerStateAlreadySet) {
            // Start terminal cursor blinking if enabled
            // We need to wait for the first session to be attached that's set in
            // TermuxActivity.onServiceConnected() and then the multiple calls to TerminalView.updateSize()
            // where the final one eventually sets the mEmulator when width/height is not 0. Otherwise
            // blinker will not start again if TermuxActivity is started again after exiting it with
            // double back press. Check TerminalView.setTerminalCursorBlinkerState().
            setTerminalCursorBlinkerState(true);
            mTerminalCursorBlinkerStateAlreadySet = true;
        }
    }



    @Override
    public float onScale(float scale) {
        if (scale < 0.9f || scale > 1.1f) {
            boolean increase = scale > 1.f;
            changeFontSize(increase);
            return 1.0f;
        }
        return scale;
    }



    @Override
    public void onSingleTapUp(MotionEvent e) {
        TerminalEmulator term = mTerminalView.getCurrentSession().getEmulator();

        if (mActivity.getProperties().shouldOpenTerminalTranscriptURLOnClick()) {
            int[] columnAndRow = mTerminalView.getColumnAndRow(e, true);

            // Prefer the OSC 8 hyperlink that the tapped cell is explicitly part of over a URL found in
            // the text of the cell, since the text may be a shortened or different form of the link.
            String hyperlink = term.getScreen().getHyperlinkAtLocation(columnAndRow[0], columnAndRow[1]);
            if (hyperlink != null) {
                ShareUtils.openUrl(mActivity, hyperlink);
                return;
            }

            String wordAtTap = term.getScreen().getWordAtLocation(columnAndRow[0], columnAndRow[1]);
            LinkedHashSet<CharSequence> urlSet = TermuxUrlUtils.extractUrls(wordAtTap);

            if (!urlSet.isEmpty()) {
                String url = (String) urlSet.iterator().next();
                ShareUtils.openUrl(mActivity, url);
                return;
            }
        }

        // A tap with a mouse or while mouse tracking is active is normally forwarded to the terminal
        // instead of being treated as a keyboard show request, unless the user has explicitly enabled
        // the `mouse-tap-shows-keyboard` property.
        boolean isMouseTap = e.isFromSource(InputDevice.SOURCE_MOUSE) || term.isMouseTrackingActive();

        if (!isMouseTap || mActivity.getProperties().shouldShowSoftKeyboardOnMouseTap()) {
            if (!KeyboardUtils.areDisableSoftKeyboardFlagsSet(mActivity))
                KeyboardUtils.showSoftKeyboard(mActivity, mTerminalView);
            else
                Logger.logVerbose(LOG_TAG, "Not showing soft keyboard onSingleTapUp since its disabled");
        }
    }

    @Override
    public boolean shouldBackButtonBeMappedToEscape() {
        return mActivity.getProperties().isBackKeyTheEscapeKey();
    }

    @Override
    public boolean shouldEnforceCharBasedInput() {
        return mActivity.getProperties().isEnforcingCharBasedInput();
    }

    @Override
    public boolean isGboardCjkWorkaroundEnabled() {
        return mActivity.getProperties().isGboardCjkWorkaroundEnabled();
    }

    @Override
    public void onImeEvent(@NonNull String message) {
        if (mActivity.isKeyboardCompatLogEnabled()) KeyboardCompatLog.log("ime", message);
    }

    @Override
    public int getInputType(int defaultInputType) {
        // The soft keyboard visibility is read from the window insets, which android 5.0 and 6.0 do not report, so
        // the type that the view computed is kept there, which is the upstream behaviour.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return defaultInputType;

        boolean hardwareKeyboardAttached = KeyboardUtils.isHardKeyboardConnected(mActivity);
        boolean softKeyboardVisible = mActivity.isSoftKeyboardVisibleForIme();
        boolean imeCompatibilityModeEnabled = mActivity.getProperties().isGboardCjkWorkaroundEnabled();
        int inputType = resolveInputType(defaultInputType, hardwareKeyboardAttached, softKeyboardVisible,
            imeCompatibilityModeEnabled);

        if (mActivity.isKeyboardCompatLogEnabled()) {
            KeyboardCompatLog.log("ime", "getInputType hardwareKeyboard=" + hardwareKeyboardAttached
                + ", softKeyboardVisible=" + softKeyboardVisible
                + ", compatibilityMode=" + imeCompatibilityModeEnabled
                + ", default=0x" + Integer.toHexString(defaultInputType)
                + ", reported=0x" + Integer.toHexString(inputType));
        }
        return inputType;
    }

    /**
     * Resolve the input type that the terminal reports to the IME.
     *
     * <p>Purpose - keep the IME out of the way of the physical keys, since an IME that treats the terminal as a
     * text editor takes the key down events of the physical keyboard, including Tab, and returns them later as
     * committed text. That breaks the key order that programs like `vim` and node TUIs depend on. The IME must
     * still see a plain text editor whenever only the soft keyboard is typing, otherwise it hides the language
     * switch and the candidate view and only the ASCII keyboard of the current language is reachable.</p>
     *
     * <p>Behavior - with a hardware keyboard the terminal is an untyped editor while the soft keyboard is hidden,
     * so that the IME cannot take the physical keys, and a plain text editor while the soft keyboard is visible,
     * so that the IME shows its toolbar and candidate view and can compose CJK text from the software and the
     * physical keyboard. Without a hardware keyboard, the compatibility mode that the {@code gboard-cjk-workaround}
     * property enables always reports a plain text editor, so that every IME, including the ones that switch the
     * language inside their own UI and report no useful language tag, keeps its language switch; with the mode
     * disabled the type that the terminal view computed is kept, which is the upstream behaviour.</p>
     *
     * <p>Constraint - the IME only reads the editor information when it creates the input connection, so the
     * connections must be restarted when the state changes. See
     * {@code TermuxActivity.updateImePassthroughState()} and {@code TermuxTerminalViewClient.onReloadProperties()}.</p>
     */
    static int resolveInputType(int defaultInputType, boolean hardwareKeyboardAttached, boolean softKeyboardVisible,
                                boolean imeCompatibilityModeEnabled) {
        if (hardwareKeyboardAttached)
            return softKeyboardVisible ? TEXT_EDITOR_INPUT_TYPE : InputType.TYPE_NULL;

        return imeCompatibilityModeEnabled ? TEXT_EDITOR_INPUT_TYPE : defaultInputType;
    }

    /**
     * 目的 — 判断鼠标类行为此刻是否生效，使 `mouse-adaptive-input` 能按指针设备的存在与否统一控制它们。
     *
     * <p>行为 — 属性本身关闭时直接返回假；属性开启时，只有接有鼠标、相对指针或触控板才返回属性值。缓存的是
     * 开关而不是设备状态，因此插拔指针设备无需重新读属性。</p>
     *
     * <p>约束 — 只允许用于「为鼠标服务」的行为（手指拖拽上报、悬停上报），不要用它决定与鼠标无关的开关。</p>
     */
    private boolean isPointerDependentBehaviourEnabled(boolean configured) {
        if (!configured) return false;
        return !mMouseAdaptiveInput || mActivity.isPointerDeviceConnected();
    }

    @Override
    public boolean shouldTouchDragSendMouseDrag() {
        return isPointerDependentBehaviourEnabled(mActivity.getProperties().shouldTouchDragSendMouseDrag());
    }

    @Override
    public boolean shouldSendMouseHoverMotion() {
        return isPointerDependentBehaviourEnabled(mActivity.getProperties().shouldSendMouseHoverMotion());
    }

    @Override
    public boolean shouldKeepScrollPositionOnOutput() {
        return mActivity.getProperties().shouldKeepScrollPositionOnOutput();
    }

    @Override
    public boolean shouldSwitchSessionOnSwipe() {
        return mActivity.getProperties().shouldSwitchSessionOnSwipe();
    }

    @Override
    public void onSwitchSessionSwipe(boolean forward) {
        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.switchToSession(forward, true);
    }

    @Override
    public boolean shouldUseCtrlSpaceWorkaround() {
        return mActivity.getProperties().isUsingCtrlSpaceWorkaround();
    }

    @Override
    public boolean isTerminalViewSelected() {
        return mActivity.getTerminalToolbarViewPager() == null || mActivity.isTerminalViewSelected() || mTerminalView.hasFocus();
    }



    @Override
    public void copyModeChanged(boolean copyMode) {
        // Disable drawer while copying, and keep it locked once the drawer extension is disabled so that
        // leaving copy mode cannot unlock an empty drawer again.
        DrawerLayout drawer = mActivity.getDrawer();
        if (drawer == null) return;
        boolean lockClosed = copyMode || !mActivity.isSessionsDrawerAvailable();
        drawer.setDrawerLockMode(lockClosed
            ? DrawerLayout.LOCK_MODE_LOCKED_CLOSED : DrawerLayout.LOCK_MODE_UNLOCKED);
    }



    @SuppressLint("RtlHardcoded")
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession currentSession) {
        if (mActivity.isKeyboardCompatLogEnabled())
            KeyboardCompatLog.log("terminal-view", TermuxActivity.describeKeyEvent(e));

        // A virtual key in the extra keys row that sends F12 opens the command palette, so that the palette
        // is reachable without a hardware keyboard. The key is only taken when it was not combined, so that
        // a program can still bind a modified F12.
        if (keyCode == KeyEvent.KEYCODE_F12 && !e.isCtrlPressed() && !e.isAltPressed() && !e.isShiftPressed()) {
            mActivity.showCommandPalette();
            return true;
        }

        // The extra keys send their events directly to the view, which bypasses the activity, so the configured
        // command shortcuts are taken here as well as in `TermuxActivity.dispatchKeyEvent()`.
        if (mActivity.handleCommandShortcut(e)) return true;

        if (handleVirtualKeys(keyCode, e, true)) return true;

        if (keyCode == KeyEvent.KEYCODE_ENTER && !currentSession.isRunning()) {
            mTermuxTerminalSessionActivityClient.removeFinishedSession(currentSession);
            return true;
        } else if (!mActivity.getProperties().areHardwareKeyboardShortcutsDisabled() &&
            e.isCtrlPressed() && e.isAltPressed()) {
            // Get the unmodified code point:
            int unicodeChar = e.getUnicodeChar(0);

            // Switching sessions is configurable with the `next-session` and `previous-session` shortcuts, so it is
            // not duplicated here; otherwise a removed or rebound shortcut would still take Ctrl+Alt+P/N.
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                mTermuxTerminalSessionActivityClient.switchToSession(true, true);
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                mTermuxTerminalSessionActivityClient.switchToSession(false, true);
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                // The drawer can only be opened while its extension is running, like via the handle or menu.
                if (mActivity.isSessionsDrawerAvailable()) mActivity.openSessionsDrawer();
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                mActivity.getDrawer().closeDrawers();
            } else if (unicodeChar == 'm'/* palette */) {
                mActivity.showCommandPalette();
            } else if (unicodeChar == 'r'/* rename */) {
                mTermuxTerminalSessionActivityClient.renameSession(currentSession);
            } else if (unicodeChar == 'u' /* urls */) {
                showUrlSelection();
            } else if (unicodeChar == 'v') {
                doPaste();
            } else if (unicodeChar == '+' || e.getUnicodeChar(KeyEvent.META_SHIFT_ON) == '+') {
                // We also check for the shifted char here since shift may be required to produce '+',
                // see https://github.com/termux/termux-api/issues/2
                changeFontSize(true);
            } else if (unicodeChar == '-') {
                changeFontSize(false);
            } else if (unicodeChar >= '1' && unicodeChar <= '9') {
                int index = unicodeChar - '1';
                mTermuxTerminalSessionActivityClient.switchToSession(index);
            }
            return true;
        }

        return false;

    }



    @Override
    public boolean onKeyUp(int keyCode, KeyEvent e) {
        // If emulator is not set, like if bootstrap installation failed and user dismissed the error
        // dialog, then just exit the activity, otherwise they will be stuck in a broken state.
        if (keyCode == KeyEvent.KEYCODE_BACK && mTerminalView.mEmulator == null) {
            mActivity.finishActivityIfNotFinishing();
            return true;
        }

        return handleVirtualKeys(keyCode, e, false);
    }

    /** Handle dedicated volume buttons as virtual keys if applicable. */
    private boolean handleVirtualKeys(int keyCode, KeyEvent event, boolean down) {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_DOWN && keyCode != KeyEvent.KEYCODE_VOLUME_UP) return false;
        if (mActivity.getProperties().areVirtualVolumeKeysDisabled()) return false;

        // The actions of the volume keys belong to the extension, so a disabled extension leaves the keys to
        // the system, which changes the volume as on any other app.
        VolumeKeysExtension extension = ExtensionHost.get(mActivity).findRunning(VolumeKeysExtension.class);
        if (extension == null) return false;

        InputDevice inputDevice = event.getDevice();
        if (inputDevice != null && inputDevice.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC) {
            // Do not steal dedicated buttons from a full external keyboard.
            return false;
        }

        handleVolumeKey(extension, keyCode == KeyEvent.KEYCODE_VOLUME_UP, event, down);
        return true;
    }

    /**
     * Handle the volume up or down key based on the `volume-up-action`, `volume-up-long-action`,
     * `volume-down-action` and `volume-down-long-action` properties. If the action is the
     * {@link TermuxPropertyConstants#IVALUE_VOLUME_KEY_ACTION_DEFAULT} one, then the key behaves as the
     * virtual CTRL key (volume down) or virtual FN key (volume up) for as long as it is held down, which
     * is the upstream termux behaviour. Otherwise the action is performed once, either when the key is
     * released, or when it is held down long enough for the key to start repeating, in which case the
     * long press action is performed instead, unless it is the
     * {@link TermuxPropertyConstants#IVALUE_VOLUME_KEY_ACTION_NONE} one, in which case the single press
     * action is also performed on release.
     */
    private void handleVolumeKey(@NonNull VolumeKeysExtension extension, boolean isVolumeUp, KeyEvent event,
                                 boolean down) {
        String action = mActivity.getProperties().getVolumeKeyAction(isVolumeUp, false);
        boolean isDefaultAction = TermuxPropertyConstants.IVALUE_VOLUME_KEY_ACTION_DEFAULT.equals(action);

        if (down) {
            if (event.getRepeatCount() == 0) {
                mVolumeKeyLongPressTriggered = false;

                // The virtual modifier must be applied as soon as the key is pressed, since it may be
                // combined with other keys that are pressed before the volume key is released. It is
                // also cleared here, in case the action was changed while the key was still held down.
                setVirtualVolumeKeyDown(isVolumeUp, isDefaultAction);
            } else if (!mVolumeKeyLongPressTriggered) {
                // The key started repeating, so it is a long press. The single press action must not be
                // performed on release if the long press action was performed instead.
                String longAction = mActivity.getProperties().getVolumeKeyAction(isVolumeUp, true);
                if (!TermuxPropertyConstants.IVALUE_VOLUME_KEY_ACTION_NONE.equals(longAction)) {
                    mVolumeKeyLongPressTriggered = true;
                    performVolumeKeyAction(extension, longAction, isVolumeUp);
                }
            }
        } else {
            // Always clear the virtual modifier, since the action may have been changed while the key
            // was held down, in which case the single press action was not applied on release.
            setVirtualVolumeKeyDown(isVolumeUp, false);
            if (!mVolumeKeyLongPressTriggered) performVolumeKeyAction(extension, action, isVolumeUp);
            mVolumeKeyLongPressTriggered = false;
        }
    }

    /** Set whether the volume key is currently applying the virtual CTRL key (volume down) or the
     * virtual FN key (volume up). */
    private void setVirtualVolumeKeyDown(boolean isVolumeUp, boolean down) {
        if (isVolumeUp)
            mVirtualFnKeyDown = down;
        else
            mVirtualControlKeyDown = down;
    }

    /**
     * Perform the action of a volume key, which is implemented by the volume keys extension.
     *
     * <p>{@link TermuxPropertyConstants#IVALUE_VOLUME_KEY_ACTION_DEFAULT} does not have to do anything, since the
     * virtual modifier is applied by {@link #handleVolumeKey} when the key is pressed and released.</p>
     */
    private void performVolumeKeyAction(@NonNull VolumeKeysExtension extension, String action, boolean isVolumeUp) {
        if (action == null) return;

        extension.perform(mActivity, mVolumeKeyActionHost, action, isVolumeUp);
    }

    /** The behaviours that a volume key action may trigger, implemented by this client. */
    private final VolumeKeyActions.Host mVolumeKeyActionHost = new VolumeKeyActions.Host() {
        @Override
        public void toggleSoftKeyboard() {
            onToggleSoftKeyboardRequest();
        }

        @Override
        public void toggleExtraKeys() {
            mActivity.toggleTerminalToolbar();
        }

        @Override
        public void scrollToPreviousCommand() {
            mTerminalView.scrollToPreviousCommand();
        }

        @Override
        public void scrollToNextCommand() {
            mTerminalView.scrollToNextCommand();
        }

        @Override
        public void switchToPreviousSession() {
            mTermuxTerminalSessionActivityClient.switchToSession(false);
        }

        @Override
        public void switchToNextSession() {
            mTermuxTerminalSessionActivityClient.switchToSession(true);
        }

        @Override
        public void addNewSession() {
            mTermuxTerminalSessionActivityClient.addNewSession(false, null);
        }

        @Override
        public void paste() {
            doPaste();
        }

        @Override
        public void sendKeySequence(boolean isVolumeUp) {
            sendVolumeKeySequence(mActivity.getProperties().getVolumeKeySendKeys(isVolumeUp));
        }

        @Override
        public void sendHardwareKey(int keyCode) {
            sendVolumeKeyHardwareKey(keyCode);
        }
    };

    /** Send a hardware key to the terminal of the current session, like the virtual FN key combos do. */
    private void sendVolumeKeyHardwareKey(int keyCode) {
        TerminalSession session = mTerminalView.getCurrentSession();
        if (session == null) return;

        TerminalEmulator term = session.getEmulator();
        if (term == null) return;

        session.write(KeyHandler.getCode(keyCode, 0, term.isCursorKeysApplicationMode(), term.isKeypadApplicationMode()));
    }

    /**
     * Send a key sequence to the terminal of the current session, using the same syntax as the
     * `extra-keys` macros, like `ESC`, `CTRL c`, `UP UP` or `FN UP`. The sequence is split on space and
     * each key is either a key name defined in
     * {@link com.termux.shared.termux.extrakeys.ExtraKeysConstants#PRIMARY_KEY_CODES_FOR_STRINGS}, or
     * some text, optionally prefixed with `CTRL`, `ALT`, `SHIFT` or `FN` to apply it as a modifier.
     */
    private void sendVolumeKeySequence(String sequence) {
        if (DataUtils.isNullOrEmpty(sequence)) return;

        TerminalView terminalView = mTerminalView;
        if (terminalView == null) return;

        new TerminalExtraKeys(terminalView).onExtraKeyButtonClick(null, new ExtraKeyButton(sequence, true, sequence), null);
    }



    @Override
    public boolean readControlKey() {
        return readExtraKeysSpecialButton(SpecialButton.CTRL) || mVirtualControlKeyDown;
    }

    @Override
    public boolean readAltKey() {
        return readExtraKeysSpecialButton(SpecialButton.ALT);
    }

    @Override
    public boolean readShiftKey() {
        return readExtraKeysSpecialButton(SpecialButton.SHIFT);
    }

    @Override
    public boolean readFnKey() {
        return readExtraKeysSpecialButton(SpecialButton.FN);
    }

    public boolean readExtraKeysSpecialButton(SpecialButton specialButton) {
        // The special button state is stored in each extra keys panel separately, so the button is
        // considered active if it is active in any of the panels. Reading the state also disables the
        // active state of the panel, unless it is locked.
        boolean state = false;
        for (ExtraKeysView extraKeysView : mActivity.getExtraKeysViews()) {
            Boolean viewState = extraKeysView.readSpecialButton(specialButton, true);
            if (viewState == null) {
                Logger.logError(LOG_TAG, "Failed to read an unregistered " + specialButton + " special button value from extra keys.");
            } else if (viewState) {
                state = true;
            }
        }
        return state;
    }

    @Override
    public boolean onLongPress(MotionEvent event) {
        return false;
    }

    /**
     * Show the command palette instead of the system context menu.
     *
     * <p>The palette carries the actions of the old context menu, in the order of the `terminal-menu-items`
     * property, and follows the color scheme of the terminal, so the right click of a mouse and the "more"
     * button of the text selection toolbar open the same list as the shortcut and the drawer button.</p>
     */
    @Override
    public boolean onShowContextMenu(@NonNull TerminalView view) {
        mActivity.showCommandPalette();
        return true;
    }

    /** The actions of the floating text selection toolbar, from the `selection-toolbar-items` property. */
    @NonNull
    @Override
    public List<Integer> getTextSelectionToolbarActions() {
        return mActivity.getTerminalMenuConfig().selectionToolbarActions;
    }



    @Override
    public boolean onCodePoint(final int codePoint, boolean ctrlDown, TerminalSession session) {
        if (mVirtualFnKeyDown) {
            int resultingKeyCode = -1;
            int resultingCodePoint = -1;
            boolean altDown = false;
            int lowerCase = Character.toLowerCase(codePoint);
            switch (lowerCase) {
                // Arrow keys.
                case 'w':
                    resultingKeyCode = KeyEvent.KEYCODE_DPAD_UP;
                    break;
                case 'a':
                    resultingKeyCode = KeyEvent.KEYCODE_DPAD_LEFT;
                    break;
                case 's':
                    resultingKeyCode = KeyEvent.KEYCODE_DPAD_DOWN;
                    break;
                case 'd':
                    resultingKeyCode = KeyEvent.KEYCODE_DPAD_RIGHT;
                    break;

                // Page up and down.
                case 'p':
                    resultingKeyCode = KeyEvent.KEYCODE_PAGE_UP;
                    break;
                case 'n':
                    resultingKeyCode = KeyEvent.KEYCODE_PAGE_DOWN;
                    break;

                // Some special keys:
                case 't':
                    resultingKeyCode = KeyEvent.KEYCODE_TAB;
                    break;
                case 'i':
                    resultingKeyCode = KeyEvent.KEYCODE_INSERT;
                    break;
                case 'h':
                    resultingCodePoint = '~';
                    break;

                // Special characters to input.
                case 'u':
                    resultingCodePoint = '_';
                    break;
                case 'l':
                    resultingCodePoint = '|';
                    break;

                // Function keys.
                case '1':
                case '2':
                case '3':
                case '4':
                case '5':
                case '6':
                case '7':
                case '8':
                case '9':
                    resultingKeyCode = (codePoint - '1') + KeyEvent.KEYCODE_F1;
                    break;
                case '0':
                    resultingKeyCode = KeyEvent.KEYCODE_F10;
                    break;

                // Other special keys.
                case 'e':
                    resultingCodePoint = /*Escape*/ 27;
                    break;
                case '.':
                    resultingCodePoint = /*^.*/ 28;
                    break;

                case 'b': // alt+b, jumping backward in readline.
                case 'f': // alf+f, jumping forward in readline.
                case 'x': // alt+x, common in emacs.
                    resultingCodePoint = lowerCase;
                    altDown = true;
                    break;

                // Volume control.
                case 'v':
                    resultingCodePoint = -1;
                    AudioManager audio = (AudioManager) mActivity.getSystemService(Context.AUDIO_SERVICE);
                    audio.adjustSuggestedStreamVolume(AudioManager.ADJUST_SAME, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
                    break;

                // Writing mode:
                case 'q':
                case 'k':
                    mActivity.toggleTerminalToolbar();
                    mVirtualFnKeyDown=false; // force disable fn key down to restore keyboard input into terminal view, fixes termux/termux-app#1420
                    break;
            }

            if (resultingKeyCode != -1) {
                TerminalEmulator term = session.getEmulator();
                session.write(KeyHandler.getCode(resultingKeyCode, 0, term.isCursorKeysApplicationMode(), term.isKeypadApplicationMode()));
            } else if (resultingCodePoint != -1) {
                session.writeCodePoint(altDown, resultingCodePoint);
            }
            return true;
        } else if (ctrlDown) {
            if (codePoint == 106 /* Ctrl+j or \n */ && !session.isRunning()) {
                mTermuxTerminalSessionActivityClient.removeFinishedSession(session);
                return true;
            }

            List<KeyboardShortcut> shortcuts = mSessionShortcuts;
            if (shortcuts != null && !shortcuts.isEmpty()) {
                int codePointLowerCase = Character.toLowerCase(codePoint);
                for (int i = shortcuts.size() - 1; i >= 0; i--) {
                    KeyboardShortcut shortcut = shortcuts.get(i);
                    if (codePointLowerCase == shortcut.codePoint) {
                        switch (shortcut.shortcutAction) {
                            case TermuxPropertyConstants.ACTION_SHORTCUT_CREATE_SESSION:
                                mTermuxTerminalSessionActivityClient.addNewSession(false, null);
                                return true;
                            case TermuxPropertyConstants.ACTION_SHORTCUT_NEXT_SESSION:
                                mTermuxTerminalSessionActivityClient.switchToSession(true, true);
                                return true;
                            case TermuxPropertyConstants.ACTION_SHORTCUT_PREVIOUS_SESSION:
                                mTermuxTerminalSessionActivityClient.switchToSession(false, true);
                                return true;
                            case TermuxPropertyConstants.ACTION_SHORTCUT_RENAME_SESSION:
                                mTermuxTerminalSessionActivityClient.renameSession(mTerminalView.getCurrentSession());
                                return true;
                        }
                    }
                }
            }
        }

        return false;
    }

    /**
     * Set the terminal sessions shortcuts.
     */
    private void setSessionShortcuts() {
        mSessionShortcuts = new ArrayList<>();

        // The {@link TermuxPropertyConstants#MAP_SESSION_SHORTCUTS} stores the session shortcut key and action pair
        for (Map.Entry<String, Integer> entry : TermuxPropertyConstants.MAP_SESSION_SHORTCUTS.entrySet()) {
            // The mMap stores the code points for the session shortcuts while loading properties
            Integer codePoint = (Integer) mActivity.getProperties().getInternalPropertyValue(entry.getKey(), true);
            // If codePoint is null, then session shortcut did not exist in properties or was invalid
            // as parsed by {@link #getCodePointForSessionShortcuts(String,String)}
            // If codePoint is not null, then get the action for the MAP_SESSION_SHORTCUTS key and
            // add the code point to sessionShortcuts
            if (codePoint != null)
                mSessionShortcuts.add(new KeyboardShortcut(codePoint, entry.getValue()));
        }
    }





    public void changeFontSize(boolean increase) {
        mActivity.getPreferences().changeFontSize(increase);
        // The font size is per view, so it must be applied to the view of every pane.
        for (TerminalView terminalView : mActivity.getTerminalViews())
            terminalView.setTextSize(mActivity.getPreferences().getFontSize());
    }



    /**
     * Called when user requests the soft keyboard to be toggled via "KEYBOARD" toggle button in
     * drawer or extra keys, or with ctrl+alt+k hardware keyboard shortcut.
     */
    public void onToggleSoftKeyboardRequest() {
        // If soft keyboard toggle behaviour is enable/disabled
        if (mActivity.getProperties().shouldEnableDisableSoftKeyboardOnToggle()) {
            // If soft keyboard is visible
            if (!KeyboardUtils.areDisableSoftKeyboardFlagsSet(mActivity)) {
                Logger.logVerbose(LOG_TAG, "Disabling soft keyboard on toggle");
                mActivity.getPreferences().setSoftKeyboardEnabled(false);
                KeyboardUtils.disableSoftKeyboard(mActivity, mTerminalView);
            } else {
                // Show with a delay, otherwise pressing keyboard toggle won't show the keyboard after
                // switching back from another app if keyboard was previously disabled by user.
                // Also request focus, since it wouldn't have been requested at startup by
                // setSoftKeyboardState if keyboard was disabled. #2112
                Logger.logVerbose(LOG_TAG, "Enabling soft keyboard on toggle");
                mActivity.getPreferences().setSoftKeyboardEnabled(true);
                KeyboardUtils.clearDisableSoftKeyboardFlags(mActivity);
                if(mShowSoftKeyboardWithDelayOnce) {
                    mShowSoftKeyboardWithDelayOnce = false;
                    mTerminalView.postDelayed(getShowSoftKeyboardRunnable(), 500);
                    mTerminalView.requestFocus();
                } else
                    KeyboardUtils.showSoftKeyboard(mActivity, mTerminalView);
            }
        }
        // If soft keyboard toggle behaviour is show/hide
        else {
            // If soft keyboard is disabled by user for Termux
            if (!mActivity.getPreferences().isSoftKeyboardEnabled()) {
                Logger.logVerbose(LOG_TAG, "Maintaining disabled soft keyboard on toggle");
                KeyboardUtils.disableSoftKeyboard(mActivity, mTerminalView);
            } else {
                Logger.logVerbose(LOG_TAG, "Showing/Hiding soft keyboard on toggle");
                KeyboardUtils.clearDisableSoftKeyboardFlags(mActivity);
                KeyboardUtils.toggleSoftKeyboard(mActivity);
            }
        }
    }

    public void setSoftKeyboardState(boolean isStartup, boolean isReloadTermuxProperties) {
        // Only the terminal view of the active pane may request focus and show the soft keyboard,
        // otherwise the view of the other pane would steal the focus when split screen is enabled.
        if (mTerminalView != mActivity.getTerminalView()) return;

        boolean noShowKeyboard = false;

        // Requesting terminal view focus is necessary regardless of if soft keyboard is to be
        // disabled or hidden at startup, otherwise if hardware keyboard is attached and user
        // starts typing on hardware keyboard without tapping on the terminal first, then a colour
        // tint will be added to the terminal as highlight for the focussed view. Test with a light
        // theme. For android 8.+, the "defaultFocusHighlightEnabled" attribute is also set to false
        // in TerminalView layout to fix the issue.

        // If soft keyboard is disabled by user for Termux (check function docs for Termux behaviour info)
        if (KeyboardUtils.shouldSoftKeyboardBeDisabled(mActivity,
            mActivity.getPreferences().isSoftKeyboardEnabled(),
            mActivity.getPreferences().isSoftKeyboardEnabledOnlyIfNoHardware())) {
            Logger.logVerbose(LOG_TAG, "Maintaining disabled soft keyboard");
            KeyboardUtils.disableSoftKeyboard(mActivity, mTerminalView);
            mTerminalView.requestFocus();
            noShowKeyboard = true;
            // Delay is only required if onCreate() is called like when Termux app is exited with
            // double back press, not when Termux app is switched back from another app and keyboard
            // toggle is pressed to enable keyboard
            if (isStartup && mActivity.isOnResumeAfterOnCreate())
                mShowSoftKeyboardWithDelayOnce = true;
        } else {
            // Set flag to automatically push up TerminalView when keyboard is opened instead of showing over it
            KeyboardUtils.setSoftInputModeAdjustResize(mActivity);

            // Clear any previous flags to disable soft keyboard in case setting updated
            KeyboardUtils.clearDisableSoftKeyboardFlags(mActivity);

            // If soft keyboard is to be hidden on startup
            if (isStartup && mActivity.getProperties().shouldSoftKeyboardBeHiddenOnStartup()) {
                Logger.logVerbose(LOG_TAG, "Hiding soft keyboard on startup");
                // Required to keep keyboard hidden when Termux app is switched back from another app
                KeyboardUtils.setSoftKeyboardAlwaysHiddenFlags(mActivity);

                KeyboardUtils.hideSoftKeyboard(mActivity, mTerminalView);
                mTerminalView.requestFocus();
                noShowKeyboard = true;
                // Required to keep keyboard hidden on app startup
                mShowSoftKeyboardIgnoreOnce = true;
            }
        }

        // Do not force show soft keyboard if termux-reload-settings command was run with hardware keyboard
        // or soft keyboard is to be hidden or is disabled
        if (!isReloadTermuxProperties && !noShowKeyboard) {
            // Request focus for TerminalView
            // Also show the keyboard, since onFocusChange will not be called if TerminalView already
            // had focus on startup to show the keyboard, like when opening url with context menu
            // "Select URL" long press and returning to Termux app with back button. This
            // will also show keyboard even if it was closed before opening url. #2111
            Logger.logVerbose(LOG_TAG, "Requesting TerminalView focus and showing soft keyboard");
            mTerminalView.requestFocus();
            mTerminalView.postDelayed(getShowSoftKeyboardRunnable(), 300);
        }
    }

    /**
     * Set the listener that shows or hides the soft keyboard when the focus of the pane's terminal
     * view changes. The listener is set for every pane, but the keyboard is only hidden if no other
     * terminal view of the activity has focus, since tapping one pane moves the focus to it and must
     * not hide the keyboard that the other pane's view is about to show.
     */
    private void setTerminalViewFocusChangeListener() {
        mTerminalView.setOnFocusChangeListener((view, hasFocus) -> {
            // Force show soft keyboard if TerminalView or toolbar text input view has
            // focus and close it if they don't
            boolean textInputViewHasFocus = mActivity.isTerminalSearchBarVisible();
            final EditText textInputView = mActivity.findViewById(R.id.terminal_toolbar_text_input);
            if (textInputView != null) textInputViewHasFocus = textInputViewHasFocus || textInputView.hasFocus();

            boolean showKeyboard = hasFocus || textInputViewHasFocus || mActivity.isAnyTerminalViewFocused();

            if (showKeyboard) {
                if (mShowSoftKeyboardIgnoreOnce) {
                    mShowSoftKeyboardIgnoreOnce = false; return;
                }
                Logger.logVerbose(LOG_TAG, "Showing soft keyboard on focus change");
            } else {
                Logger.logVerbose(LOG_TAG, "Hiding soft keyboard on focus change");
            }

            KeyboardUtils.setSoftKeyboardVisibility(getShowSoftKeyboardRunnable(), mActivity, mTerminalView, showKeyboard);
        });
    }

    private Runnable getShowSoftKeyboardRunnable() {
        if (mShowSoftKeyboardRunnable == null) {
            mShowSoftKeyboardRunnable = () -> {
                KeyboardUtils.showSoftKeyboard(mActivity, mTerminalView);
            };
        }
        return mShowSoftKeyboardRunnable;
    }



    public void setTerminalCursorBlinkerState(boolean start) {
        if (start) {
            // If set/update the cursor blinking rate is successful, then enable cursor blinker
            if (mTerminalView.setTerminalCursorBlinkerRate(mActivity.getProperties().getTerminalCursorBlinkRate()))
                mTerminalView.setTerminalCursorBlinkerState(true, true);
            else
                Logger.logError(LOG_TAG,"Failed to start cursor blinker");
        } else {
            // Disable cursor blinker
            mTerminalView.setTerminalCursorBlinkerState(false, true);
        }
    }



    public void shareSessionTranscript() {
        TerminalSession session = mTerminalView.getCurrentSession();
        if (session == null) return;

        String transcriptText = ShellUtils.getTerminalSessionTranscriptText(session, false, true);
        if (transcriptText == null) return;

        // See https://github.com/termux/termux-app/issues/1166.
        transcriptText = DataUtils.getTruncatedCommandOutput(transcriptText, DataUtils.TRANSACTION_SIZE_LIMIT_IN_BYTES, false, true, false).trim();
        ShareUtils.shareText(mActivity, mActivity.getString(R.string.title_share_transcript),
            transcriptText, mActivity.getString(R.string.title_share_transcript_with));
    }

    public void shareSelectedText() {
        String selectedText = mTerminalView.getStoredSelectedText();
        if (DataUtils.isNullOrEmpty(selectedText)) return;
        ShareUtils.shareText(mActivity, mActivity.getString(R.string.title_share_selected_text),
            selectedText, mActivity.getString(R.string.title_share_selected_text_with));
    }

    public void showUrlSelection() {
        TerminalSession session = mTerminalView.getCurrentSession();
        if (session == null) return;

        String text = ShellUtils.getTerminalSessionTranscriptText(session, true, true);

        LinkedHashSet<CharSequence> urlSet = TermuxUrlUtils.extractUrls(text);
        int foreground = ColorResolver.getSessionColor(session, ColorResolver.THEME_FOREGROUND);
        int background = TerminalDialogStyles.getBackgroundColor(null, foreground, session);
        int accent = TerminalDialogStyles.getAccentColor(null, foreground, session);
        if (urlSet.isEmpty()) {
            TerminalDialogBuilder.create(mActivity, createDialogStyle(foreground, background, accent))
                .setContent(createDialogMessageView(foreground,
                    mActivity.getString(R.string.title_select_url_none_found)))
                .setOnDismissListener(this::restoreTerminalFocusAfterDialog)
                .addButton(mActivity.getString(android.R.string.ok), null)
                .show();
            return;
        }

        final CharSequence[] urls = urlSet.toArray(new CharSequence[0]);
        Collections.reverse(Arrays.asList(urls)); // Latest first.

        LinearLayout list = new LinearLayout(mActivity);
        list.setOrientation(LinearLayout.VERTICAL);
        int listPadding = TerminalDialogStyles.dp(mActivity, 8);
        list.setPadding(listPadding, listPadding, listPadding, listPadding);

        // The dialog does not exist before it is shown, so the rows reach it through this holder.
        final Dialog[] dialogHolder = new Dialog[1];
        TextView firstRow = null;
        int rowPaddingHorizontal = TerminalDialogStyles.dp(mActivity, 12);
        int rowPaddingVertical = TerminalDialogStyles.dp(mActivity, 8);
        int rowMinHeight = TerminalDialogStyles.dp(mActivity, 48);
        for (CharSequence url : urls) {
            TextView row = TerminalDialogStyles.createTextView(mActivity, foreground, 14, false, false);
            row.setText(url);
            row.setSingleLine(true);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setPadding(rowPaddingHorizontal, rowPaddingVertical,
                rowPaddingHorizontal, rowPaddingVertical);
            row.setMinHeight(rowMinHeight);
            row.setBackground(TerminalDialogStyles.createRowBackground(mActivity, accent));
            row.setFocusable(true);
            row.setClickable(true);
            // Click copies the URL to the clipboard, long press opens it, like the platform list dialog did.
            row.setOnClickListener(v -> {
                if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                ShareUtils.copyTextToClipboard(mActivity, url.toString(),
                    mActivity.getString(R.string.msg_select_url_copied_to_clipboard));
            });
            row.setOnLongClickListener(v -> {
                if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                ShareUtils.openUrl(mActivity, url.toString());
                return true;
            });
            list.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            if (firstRow == null) firstRow = row;
        }

        TerminalDialogBuilder builder = TerminalDialogBuilder.create(mActivity,
                createDialogStyle(foreground, background, accent))
            .setTitle(mActivity.getString(R.string.title_select_url_dialog))
            .setContent(list)
            .setOnDismissListener(this::restoreTerminalFocusAfterDialog);
        builder.addButton(mActivity.getString(android.R.string.cancel), null);

        dialogHolder[0] = builder.show();
        if (firstRow != null) firstRow.post(firstRow::requestFocus);
    }

    public void reportIssueFromTranscript() {
        TerminalSession session = mTerminalView.getCurrentSession();
        if (session == null) return;

        final String transcriptText = ShellUtils.getTerminalSessionTranscriptText(session, false, true);
        if (transcriptText == null) return;

        int foreground = ColorResolver.getSessionColor(session, ColorResolver.THEME_FOREGROUND);
        int background = TerminalDialogStyles.getBackgroundColor(null, foreground, session);
        int accent = TerminalDialogStyles.getAccentColor(null, foreground, session);
        final Dialog[] dialogHolder = new Dialog[1];

        TerminalDialogBuilder builder = TerminalDialogBuilder.create(mActivity,
                createDialogStyle(foreground, background, accent))
            .setTitle(TermuxConstants.TERMUX_APP_NAME + " Report Issue")
            .setContent(createDialogMessageView(foreground,
                mActivity.getString(R.string.msg_add_termux_debug_info)))
            .setOnDismissListener(this::restoreTerminalFocusAfterDialog);
        builder.addButton(mActivity.getString(com.termux.shared.R.string.action_no), () -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            reportIssueFromTranscript(transcriptText, false);
        });
        builder.addButton(mActivity.getString(com.termux.shared.R.string.action_yes), () -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            reportIssueFromTranscript(transcriptText, true);
        });
        dialogHolder[0] = builder.show();
    }

    private TerminalDialogBuilder.Style createDialogStyle(int foreground, int background, int accent) {
        return new TerminalDialogBuilder.Style(foreground, background, accent,
            TerminalDialogStyles.DIALOG_CORNER_DP, 1, 14, false);
    }

    private TextView createDialogMessageView(int foregroundColor, CharSequence text) {
        TextView message = TerminalDialogStyles.createTextView(mActivity, foregroundColor, 15, false, false);
        message.setText(text);
        int padding = TerminalDialogStyles.dialogPaddingPx(mActivity);
        message.setPadding(padding, TerminalDialogStyles.dp(mActivity, 4), padding, 0);
        return message;
    }

    /** Return the focus and the input method to the terminal after a terminal dialog closes. */
    private void restoreTerminalFocusAfterDialog() {
        if (mTerminalView == null) return;
        mTerminalView.requestFocus();
        KeyboardUtils.hideSoftKeyboard(mActivity, mTerminalView);
    }

    private void reportIssueFromTranscript(String transcriptText, boolean addTermuxDebugInfo) {
        Logger.showToast(mActivity, mActivity.getString(R.string.msg_generating_report), true);

        new Thread() {
            @Override
            public void run() {
                StringBuilder reportString = new StringBuilder();

                String title = TermuxConstants.TERMUX_APP_NAME + " Report Issue";

                reportString.append("## Transcript\n");
                reportString.append("\n").append(MarkdownUtils.getMarkdownCodeForString(transcriptText, true));
                reportString.append("\n##\n");

                if (addTermuxDebugInfo) {
                    reportString.append("\n\n").append(TermuxUtils.getAppInfoMarkdownString(mActivity, TermuxUtils.AppInfoMode.TERMUX_AND_PLUGIN_PACKAGES));
                } else {
                    reportString.append("\n\n").append(TermuxUtils.getAppInfoMarkdownString(mActivity, TermuxUtils.AppInfoMode.TERMUX_PACKAGE));
                }

                reportString.append("\n\n").append(AndroidUtils.getDeviceInfoMarkdownString(mActivity, true));

                if (TermuxBootstrap.isAppPackageManagerAPT()) {
                    String termuxAptInfo = TermuxUtils.geAPTInfoMarkdownString(mActivity);
                    if (termuxAptInfo != null)
                        reportString.append("\n\n").append(termuxAptInfo);
                }

                if (addTermuxDebugInfo) {
                    String termuxDebugInfo = TermuxUtils.getTermuxDebugMarkdownString(mActivity);
                    if (termuxDebugInfo != null)
                        reportString.append("\n\n").append(termuxDebugInfo);
                }

                String userActionName = UserAction.REPORT_ISSUE_FROM_TRANSCRIPT.getName();

                ReportInfo reportInfo = new ReportInfo(userActionName,
                    TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY_NAME, title);
                reportInfo.setReportString(reportString.toString());
                reportInfo.setReportStringSuffix("\n\n" + ForkInfo.getReportIssueMarkdownString());
                reportInfo.setReportSaveFileLabelAndPath(userActionName,
                    Environment.getExternalStorageDirectory() + "/" +
                        FileUtils.sanitizeFileName(TermuxConstants.TERMUX_APP_NAME + "-" + userActionName + ".log", true, true));

                ReportActivity.startReportActivity(mActivity, reportInfo);
            }
        }.start();
    }

    public void doPaste() {
        TerminalSession session = mTerminalView.getCurrentSession();
        if (session == null) return;
        if (!session.isRunning()) return;

        String text = ShareUtils.getTextStringFromClipboardIfSet(mActivity, true);
        if (text != null)
            mTerminalView.pasteText(text);
    }

}
