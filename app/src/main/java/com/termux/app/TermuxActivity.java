package com.termux.app;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.input.InputManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.termux.R;
import com.termux.app.activities.HelpActivity;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.api.file.FileReceiverActivity;
import com.termux.app.commands.CommandShortcuts;
import com.termux.app.commands.ShellCommand;
import com.termux.app.commands.ShellCommandCatalog;
import com.termux.app.commands.ShellCommandHost;
import com.termux.app.commands.ShellCommandPalette;
import com.termux.app.commands.TerminalActionRunner;
import com.termux.app.core.config.ConfigRepository;
import com.termux.app.core.config.ConfigSnapshot;
import com.termux.app.core.config.PropertyKeys;
import com.termux.app.core.theme.ColorResolver;
import com.termux.app.ext.api.ExtensionContext;
import com.termux.app.ext.api.ExtensionLayoutHost;
import com.termux.app.ext.drawer.DrawerExtension;
import com.termux.app.ext.host.ExtensionHost;
import com.termux.app.ext.host.ExtensionManager;
import com.termux.app.ext.menu.TerminalMenuAction;
import com.termux.app.ext.menu.TerminalMenuConfig;
import com.termux.app.ext.menu.TerminalMenuExtension;
import com.termux.app.ext.menu.TerminalMenuItems;
import com.termux.app.ext.notifications.NotificationsExtension;
import com.termux.app.ext.notifications.TerminalNotificationManager;
import com.termux.app.ext.search.SearchExtension;
import com.termux.app.ext.split.SplitScreenExtension;
import com.termux.app.ext.statusbar.StatusBarConfig;
import com.termux.app.ext.statusbar.StatusBarExtension;
import com.termux.app.keyboard.KeyboardNavigationController;
import com.termux.app.keyboard.NavigationKeymap;
import com.termux.app.terminal.KeyboardCompatLog;
import com.termux.app.terminal.PointerDevices;
import com.termux.app.terminal.SessionSwitchAnimator;
import com.termux.app.terminal.TermuxActivityRootView;
import com.termux.app.terminal.TermuxTerminalFrame;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.TermuxTerminalViewClient;
import com.termux.app.terminal.io.ExtraKeysPanelIndicatorView;
import com.termux.app.terminal.io.FullScreenWorkAround;
import com.termux.app.terminal.io.TerminalToolbarViewPager;
import com.termux.app.terminal.io.TermuxTerminalExtraKeys;
import com.termux.app.terminal.layout.TerminalPaneHost;
import com.termux.app.terminal.layout.TwoPaneTerminalLayout;
import com.termux.app.widget.TerminalDialogBuilder;
import com.termux.app.widget.TerminalDialogStyles;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.activity.ActivityUtils;
import com.termux.shared.activity.media.AppCompatActivityUtils;
import com.termux.shared.android.PermissionUtils;
import com.termux.shared.data.DataUtils;
import com.termux.shared.data.IntentUtils;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.termux.crash.TermuxCrashUtils;
import com.termux.shared.termux.extrakeys.ExtraKeysView;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.termux.theme.TermuxThemeUtils;
import com.termux.shared.theme.NightMode;
import com.termux.shared.view.KeyboardUtils;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.TerminalColorScheme;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * A terminal emulator activity.
 * <p/>
 * See
 * <ul>
 * <li>http://www.mongrel-phones.com.au/default/how_to_make_a_local_service_and_bind_to_it_in_android</li>
 * <li>https://code.google.com/p/android/issues/detail?id=6426</li>
 * </ul>
 * about memory leaks.
 */
public final class TermuxActivity extends AppCompatActivity
    implements ServiceConnection, TerminalActionRunner.Host, ExtensionLayoutHost {

    /**
     * The connection to the {@link TermuxService}. Requested in {@link #onCreate(Bundle)} with a call to
     * {@link #bindService(Intent, ServiceConnection, int)}, and obtained and stored in
     * {@link #onServiceConnected(ComponentName, IBinder)}.
     */
    TermuxService mTermuxService;

    /**
     * The {@link TerminalView} shown in  {@link TermuxActivity} that displays the terminal.
     */
    TerminalView mTerminalView;

    /**
     *  The {@link TerminalViewClient} interface implementation to allow for communication between
     *  {@link TerminalView} and {@link TermuxActivity}.
     */
    TermuxTerminalViewClient mTermuxTerminalViewClient;

    /**
     *  The {@link TerminalSessionClient} interface implementation to allow for communication between
     *  {@link TerminalSession} and {@link TermuxActivity}.
     */
    TermuxTerminalSessionActivityClient mTermuxTerminalSessionActivityClient;

    /**
     * Termux app shared preferences manager.
     */
    private TermuxAppSharedPreferences mPreferences;

    /**
     * Termux app SharedProperties loaded from termux.properties
     */
    private TermuxAppSharedProperties mProperties;

    /**
     * The root view of the {@link TermuxActivity}.
     */
    TermuxActivityRootView mTermuxActivityRootView;

    /**
     * The space at the bottom of {@link @mTermuxActivityRootView} of the {@link TermuxActivity}.
     */
    View mTermuxActivityBottomSpaceView;

    /** The search bar of the terminal, which is overlayed on top of the terminal view. */

    /** The layout of the split screen, which owns the sizes and the orientation of the panes. */

    /**
     * The containers of the terminal panes. Index 0 is the primary pane, which is always shown, and
     * index 1 is the secondary pane, which is only shown when split screen is enabled.
     */
    private final FrameLayout[] mTerminalPaneContainers = new FrameLayout[2];

    /**
     * The panes of the terminal and which of them is active. The active pane is the one that receives the keyboard,
     * the extra keys and the menus; its view and client are cached in {@link #mTerminalView} and
     * {@link #mTermuxTerminalViewClient} so that the code that was written for a single terminal view keeps working.
     */
    @NonNull
    private final TerminalPaneHost mPanes = new TwoPaneTerminalLayout();

    /**
     * The drawer of the sessions: its colors, its handle and the summary of the current session. Created with the
     * activity instead of in {@link #onCreate(Bundle)}, since the `drawer-*` properties are reloaded before the
     * views exist; every method of the controller tolerates missing views.
     */
    @NonNull



    /**
     * The terminal extra keys view.
     */
    /**
     * The {@link ExtraKeysView} of each extra keys panel that has been created by the terminal toolbar
     * view pager, since multiple panels can be defined with the `extra-keys-panels` property and swiped
     * between. The views are removed when the pager destroys them, like when the panel count changes.
     */
    final List<ExtraKeysView> mExtraKeysViews = new ArrayList<>();

    /**
     * The client for the {@link #mExtraKeysViews extra keys views}.
     */
    TermuxTerminalExtraKeys mTermuxTerminalExtraKeys;

    /**
     * The termux sessions list controller.
     */

    /**
     * The {@link TermuxActivity} broadcast receiver for various things like terminal style configuration changes.
     */
    private final BroadcastReceiver mTermuxActivityBroadcastReceiver = new TermuxActivityBroadcastReceiver();

    /** Whether {@link #mTermuxActivityBroadcastReceiver} is currently registered. */
    private boolean mIsBroadcastReceiverRegistered;

    /**
     * The last toast shown, used cancel current toast before showing new in {@link #showToast(String, boolean)}.
     */
    Toast mLastToast;

    /**
     * Starts and stops the extensions of the fork. Created with the activity, since an extension may own
     * views, and released in {@link #onDestroy()}.
     */
    private ExtensionManager mExtensionManager;

    /**
     * Runs the window level actions for every entry point that offers them, like the command palette and the
     * buttons of the sessions drawer, so that an action has one implementation.
     */
    private ShellCommandHost mShellCommandHost;
    /** The leader chord and the hint overlay of the keyboard navigation. */
    private KeyboardNavigationController mKeyboardNavigation;

    /**
     * Maps a terminal menu action to its implementation, which is one of the {@code Host} methods of this
     * activity. Replaces the switch that used to run the actions, so that the mapping is complete and testable.
     */
    private TerminalActionRunner mTerminalActionRunner;

    /** The shortcuts of the palette commands, read from the `command-shortcuts` property. */
    @NonNull
    private CommandShortcuts mCommandShortcuts = CommandShortcuts.defaults();

    /** What the secondary mouse button does, read from the `mouse-right-click` property. */
    @NonNull
    private TermuxTerminalFrame.SecondaryButtonBehaviour mSecondaryButtonBehaviour =
        TermuxTerminalFrame.SecondaryButtonBehaviour.AUTO;

    /** Whether the key events that the activity sees are logged, from `keyboard-compat-log`. */
    private boolean mKeyboardCompatLog;

    /** How the terminal switches between sessions, from the `session-switch-animation` property. */
    @NonNull
    private SessionSwitchAnimator.Mode mSessionSwitchAnimation = SessionSwitchAnimator.Mode.SLIDE;

    /**
     * Whether a hardware keyboard was attached when the current input connections were created.
     * The input connections are restarted when it changes, since the IME only reads the input type
     * when it creates them.
     */
    private boolean mHardwareKeyboardAttached;

    /**
     * Whether a mouse, a relative pointer or a touchpad is connected as of the last input device change. Read by
     * {@link TermuxTerminalViewClient} when the `mouse-adaptive-input` property is enabled, so that the pointer
     * dependent behaviours only take effect while a pointer is present.
     */
    private boolean mPointerDeviceConnected;

    /**
     * Whether the soft keyboard is visible as of the last layout pass, which decides whether the terminal is
     * presented to the IME as a text editor or as an untyped editor. See
     * {@link TermuxTerminalViewClient#getInputType(int)}.
     */
    private boolean mIsSoftKeyboardVisible;

    /** Notified when an input device is added or removed, which is when a hardware keyboard may have changed. */
    private InputManager.InputDeviceListener mInputDeviceListener;

    /**
     * How long to wait after the soft keyboard becomes visible before the input connections are restarted a
     * second time. An IME may ignore the restart while its window is still animating in, and then keeps the input
     * type it read before, which leaves the terminal without the IME toolbar and candidate view.
     */
    private static final long IME_RESTART_AFTER_SOFT_KEYBOARD_SHOWN_DELAY_MS = 200;

    /**
     * The key codes whose {@link KeyEvent#ACTION_DOWN} the activity saw and whose {@link KeyEvent#ACTION_UP} it has
     * not seen yet. A key up without a recorded down means that the IME took the down event even though the
     * terminal should be the input path, which is recovered from in {@link #trackKeyEventsForImeState(KeyEvent)}.
     */
    private final Set<Integer> mPendingKeyDowns = new HashSet<>();

    /**
     * Whether the physical keys are the input path as of the last restart of the input connections. The IME only
     * reads the editor information when it creates the connection, so the connections are restarted when this
     * decision changes, and not on every keyboard state change.
     */
    private boolean mPhysicalKeyPassthroughForIme;

    /** When the input connections were last restarted because a key down was missing, to limit the restarts. */
    private long mLastMissingKeyDownRestartMs;

    /** The minimum time between two restarts that are caused by a missing key down event. */
    private static final long MISSING_KEY_DOWN_RESTART_INTERVAL_MS = 2000;

    /** Restarts the input connections again after the soft keyboard was shown, see the delay constant. */
    private final Runnable mDelayedImeRestart = () -> {
        if (mKeyboardCompatLog) {
            KeyboardCompatLog.log("ime", "restarting the input connections after the soft keyboard was shown");
        }
        restartTerminalInputConnections();
    };

    /**
     * If between onResume() and onStop(). Note that only one session is in the foreground of the terminal view at the
     * time, so if the session causing a change is not in the foreground it should probably be treated as background.
     */
    private boolean mIsVisible;

    /**
     * Whether a {@link TERMUX_ACTIVITY#ACTION_RELOAD_STYLE} broadcast was received while the activity
     * was not visible, and its styling therefore still has to be reloaded. The settings activities are
     * launched in front of this activity and change the termux properties while it is stopped, in which
     * case the styling is reloaded in {@link #onStart()} instead, since reloading it while the activity
     * is not visible is not safe.
     */
    private boolean mReloadActivityStylingOnStart;

    /**
     * Whether the activity must be recreated when {@link #mReloadActivityStylingOnStart} is handled,
     * since some properties are only applied when the activity is created, like the `fullscreen` and
     * `extra-keys-style` properties.
     */
    private boolean mRecreateActivityOnStart;

    /**
     * Whether the soft keyboard was last reported as visible, or {@code null} if it has not been
     * determined yet. See {@link #updateTerminalToolbarVisibilityForSoftKeyboardVisibility()}.
     */
    private Boolean mIsSoftKeyboardVisibleForToolbar;

    /**
     * Whether the terminal toolbar visibility was last set manually by the user, in which case the
     * `hide-extra-keys-when-soft-keyboard-hidden` property does not change it until the soft keyboard
     * visibility changes again.
     */
    private boolean mIsTerminalToolbarVisibilitySetManually;

    /**
     * If onResume() was called after onCreate().
     */
    private boolean mIsOnResumeAfterOnCreate = false;

    /**
     * If activity was restarted like due to call to {@link #recreate()} after receiving
     * {@link TERMUX_ACTIVITY#ACTION_RELOAD_STYLE}, system dark night mode was changed or activity
     * was killed by android.
     */
    private boolean mIsActivityRecreated = false;

    /**
     * The {@link TermuxActivity} is in an invalid state and must not be run.
     */
    private boolean mIsInvalidState;

    private int mNavBarHeight;

    private float mTerminalToolbarDefaultHeight;



    private static final String ARG_TERMINAL_TOOLBAR_TEXT_INPUT = "terminal_toolbar_text_input";
    private static final String ARG_ACTIVITY_RECREATED = "activity_recreated";

    /** The preferences file that remembers the hints that were already shown, so that they are shown once. */
    private static final String PREFS_UI_HINTS = "termux-ui-hints";
    /** Whether the hint about swiping the extra keys panels was already shown. */
    private static final String PREF_EXTRA_KEYS_PANELS_HINT_SHOWN = "extra_keys_panels_hint_shown";

    /** The keys of the state of the split screen, which is restored after the activity was recreated. */
    private static final String ARG_SPLIT_SCREEN_ENABLED = "split_screen_enabled";
    private static final String ARG_SPLIT_SCREEN_ORIENTATION = "split_screen_orientation";
    private static final String ARG_SPLIT_SCREEN_PANE_RATIO = "split_screen_pane_ratio";
    private static final String ARG_SPLIT_SCREEN_ACTIVE_PANE = "split_screen_active_pane";
    private static final String ARG_SPLIT_SCREEN_PRIMARY_SESSION = "split_screen_primary_session";
    private static final String ARG_SPLIT_SCREEN_SECONDARY_SESSION = "split_screen_secondary_session";

    /**
     * The state of the split screen that was saved before the activity was recreated, like when the theme
     * or the night mode changed, which is restored when the sessions are available again.
     */
    private boolean mSavedSplitScreenEnabled;
    private int mSavedSplitScreenOrientation = LinearLayout.VERTICAL;
    private float mSavedSplitScreenPaneRatio = -1;
    private int mSavedSplitScreenActivePane;
    @Nullable
    private String mSavedSplitScreenPrimarySessionHandle;
    @Nullable
    private String mSavedSplitScreenSecondarySessionHandle;

    private static final String LOG_TAG = "TermuxActivity";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        Logger.logDebug(LOG_TAG, "onCreate");
        mIsOnResumeAfterOnCreate = true;

        if (savedInstanceState != null)
            mIsActivityRecreated = savedInstanceState.getBoolean(ARG_ACTIVITY_RECREATED, false);
        restoreSplitScreenStateFromBundle(savedInstanceState);

        // Delete ReportInfo serialized object files from cache older than 14 days
        ReportActivity.deleteReportInfoFilesOlderThanXDays(this, 14, false);

        // Load Termux app SharedProperties from disk
        mProperties = TermuxAppSharedProperties.getProperties();
        mKeyboardNavigation = new KeyboardNavigationController(this);
        reloadProperties();

        setActivityTheme();

        super.onCreate(savedInstanceState);

        // The cutout mode is a window attribute, so it is set before the content view is created and measured.
        setDisplayCutoutMode();

        setContentView(R.layout.activity_termux);

        registerHardwareKeyboardWatcher();

        // Load termux shared preferences
        // This will also fail if TermuxConstants.TERMUX_PACKAGE_NAME does not equal applicationId
        mPreferences = TermuxAppSharedPreferences.build(this, true);
        if (mPreferences == null) {
            // An AlertDialog should have shown to kill the app, so we don't continue running activity code
            mIsInvalidState = true;
            return;
        }

        setMargins();
        setTerminalPadding();

        mTermuxActivityRootView = findViewById(R.id.activity_termux_root_view);
        mTermuxActivityRootView.setActivity(this);
        mTermuxActivityBottomSpaceView = findViewById(R.id.activity_termux_bottom_space_view);
        mTermuxActivityRootView.setOnApplyWindowInsetsListener(new TermuxActivityRootView.WindowInsetsListener());

        View content = findViewById(android.R.id.content);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            mNavBarHeight = insets.getSystemWindowInsetBottom();
            return insets;
        });

        if (mProperties.isUsingFullScreen()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }

        setTermuxTerminalViewAndClients();

        mShellCommandHost = new ShellCommandHost(this);
        mTerminalActionRunner = new TerminalActionRunner(this);

        mExtraKeysPanelIndicator = findViewById(R.id.terminal_toolbar_panel_indicator);

        setTerminalToolbarView(savedInstanceState);

        setSettingsButtonView();

        setNewSessionButtonView();

        setToggleKeyboardView();


        // The receiver must be registered for the whole lifetime of the activity and not only while it
        // is started, since the settings activities change termux properties while this activity is
        // stopped, and the reload style broadcast that they send must not be lost.
        registerTermuxActivityBroadcastReceiver();

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this);

        try {
            // Start the {@link TermuxService} and make it run regardless of who is bound to it
            Intent serviceIntent = new Intent(this, TermuxService.class);
            startService(serviceIntent);

            // Attempt to bind to the service, this will call the {@link #onServiceConnected(ComponentName, IBinder)}
            // callback if it succeeds.
            if (!bindService(serviceIntent, this, 0))
                throw new RuntimeException("bindService() failed");
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG,"TermuxActivity failed to start TermuxService", e);
            Logger.showToast(this,
                getString(e.getMessage() != null && e.getMessage().contains("app is in background") ?
                    R.string.error_termux_service_start_failed_bg : R.string.error_termux_service_start_failed_general),
                true);
            mIsInvalidState = true;
            return;
        }

        // Send the {@link TermuxConstants#BROADCAST_TERMUX_OPENED} broadcast to notify apps that Termux
        // app has been opened.
        // Start the enabled extensions after the terminal, the drawer and the menu are set up.
        setupExtensions();

        TermuxUtils.sendTermuxOpenedBroadcast(this);
    }

    /**
     * Create the extension manager and start the enabled extensions.
     *
     * <p>Kept out of {@link #onCreate(Bundle)} so that the terminal views and the settings are set up
     * first; an extension may contribute views that need the activity to be fully initialized.</p>
     */
    private void setupExtensions() {
        mExtensionManager = new ExtensionManager(this);
        mExtensionManager.apply();
    }

    @Override
    public void onStart() {
        super.onStart();

        Logger.logDebug(LOG_TAG, "onStart");

        if (mIsInvalidState) return;

        mIsVisible = true;

        if (mExtensionManager != null) mExtensionManager.onStart();

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onStart();

        for (TermuxTerminalViewClient viewClient : mPanes.getViewClients()) {
            if (viewClient != null) viewClient.onStart();
        }

        if (mPreferences.isTerminalMarginAdjustmentEnabled() || mProperties.shouldHideExtraKeysWhenSoftKeyboardIsHidden())
            addTermuxActivityRootViewGlobalLayoutListener();

        // Apply the styling reload requested by the settings activities while this activity was stopped.
        if (mReloadActivityStylingOnStart) {
            boolean recreateActivity = mRecreateActivityOnStart;
            mReloadActivityStylingOnStart = false;
            mRecreateActivityOnStart = false;

            Logger.logDebug(LOG_TAG, "Applying activity styling reload requested while not visible");
            reloadActivityStyling(recreateActivity);
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        Logger.logVerbose(LOG_TAG, "onResume");

        if (mIsInvalidState) return;

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onResume();

        for (TermuxTerminalViewClient viewClient : mPanes.getViewClients()) {
            if (viewClient != null) viewClient.onResume();
        }

        // Check if a crash happened on last run of the app or if a plugin crashed and show a
        // notification with the crash details if it did
        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(this, LOG_TAG);

        mIsOnResumeAfterOnCreate = false;

        // The extensions page stores the flags; apply them when the user returns to the terminal so that
        // an extension that owns views is started or stopped on a stable point of the lifecycle.
        if (mExtensionManager != null) mExtensionManager.apply();
    }

    /**
     * Report the focus change of the terminal window to the terminal program of the current session,
     * if it has enabled focus reporting with `DECSET 1004`. A program can use it to know when the app
     * is switched away from, like to save files, which cannot be done when the app is not visible.
     */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        Logger.logVerbose(LOG_TAG, "onWindowFocusChanged(hasFocus=" + hasFocus + ")");

        if (mIsInvalidState) return;

        TerminalSession session = getCurrentSession();
        if (session == null) return;

        TerminalEmulator emulator = session.getEmulator();
        if (emulator != null) emulator.setWindowFocused(hasFocus);
    }

    /** Returns whether the window of the activity currently has focus. */
    public boolean isWindowFocused() {
        return hasWindowFocus();
    }

    @Override
    protected void onPause() {
        super.onPause();

        if (mKeyboardNavigation != null) mKeyboardNavigation.onActivityPaused();
    }

    @Override
    protected void onStop() {
        super.onStop();

        Logger.logDebug(LOG_TAG, "onStop");

        // A key that was still held when the activity stopped never reports its up event, so the set would keep
        // the stale down and suppress the recovery restart for the same key later.
        mPendingKeyDowns.clear();

        if (mIsInvalidState) return;

        mIsVisible = false;

        if (mExtensionManager != null) mExtensionManager.onStop();

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onStop();

        for (TermuxTerminalViewClient viewClient : mPanes.getViewClients()) {
            if (viewClient != null) viewClient.onStop();
        }

        removeTermuxActivityRootViewGlobalLayoutListener();

        getDrawer().closeDrawers();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        Logger.logDebug(LOG_TAG, "onDestroy");

        unregisterHardwareKeyboardWatcher();

        View rootView = getTermuxActivityRootView();
        if (rootView != null) rootView.removeCallbacks(mDelayedImeRestart);

        // The receiver is registered before the service is bound, so it must be unregistered even when
        // the activity ended up in the invalid state, like when binding the service failed.
        FullScreenWorkAround.release(this);
        unregisterTermuxActivityBroadcastReceiver();

        if (mExtensionManager != null) {
            mExtensionManager.destroy();
            mExtensionManager = null;
        }

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onDestroy();

        if (mTermuxService != null) {
            // Do not leave service and session clients with references to activity.
            mTermuxService.unsetTermuxTerminalSessionClient();
            mTermuxService = null;
        }

        // The service is unbound in the invalid state too, since the bind may have succeeded before an
        // exception put the activity into it; the catch ignores the exception when it was never bound.
        try {
            unbindService(this);
        } catch (Exception e) {
            // ignore.
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle savedInstanceState) {
        Logger.logVerbose(LOG_TAG, "onSaveInstanceState");

        super.onSaveInstanceState(savedInstanceState);
        saveTerminalToolbarTextInput(savedInstanceState);
        saveSplitScreenState(savedInstanceState);
        savedInstanceState.putBoolean(ARG_ACTIVITY_RECREATED, true);
    }

    /**
     * Save the state of the split screen, so that the two panes keep showing the same sessions after the
     * activity is recreated, like when the theme or the night mode changed.
     *
     * The sessions are identified by their handle, since the sessions live in the {@link TermuxService} and
     * only the activity is recreated. When the app process was killed, the sessions are gone with it, so the
     * handle does not resolve and the split screen is not restored.
     */
    private void saveSplitScreenState(@NonNull Bundle savedInstanceState) {
        SplitScreenExtension splitScreen = splitScreenExtension();
        if (splitScreen == null || !splitScreen.isEnabled()) return;

        savedInstanceState.putBoolean(ARG_SPLIT_SCREEN_ENABLED, true);
        savedInstanceState.putInt(ARG_SPLIT_SCREEN_ORIENTATION, splitScreen.getOrientation());
        savedInstanceState.putFloat(ARG_SPLIT_SCREEN_PANE_RATIO, splitScreen.getPaneRatio());
        savedInstanceState.putInt(ARG_SPLIT_SCREEN_ACTIVE_PANE, mPanes.getActiveIndex());

        TerminalSession primarySession = mPanes.getView(0) != null ? mPanes.getView(0).getCurrentSession() : null;
        if (primarySession != null)
            savedInstanceState.putString(ARG_SPLIT_SCREEN_PRIMARY_SESSION, primarySession.mHandle);

        TerminalSession secondarySession = mPanes.getView(1) != null ? mPanes.getView(1).getCurrentSession() : null;
        if (secondarySession != null)
            savedInstanceState.putString(ARG_SPLIT_SCREEN_SECONDARY_SESSION, secondarySession.mHandle);
    }

    /** Read the state of the split screen that {@link #saveSplitScreenState(Bundle)} saved, if any. */
    private void restoreSplitScreenStateFromBundle(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState == null) return;

        mSavedSplitScreenEnabled = savedInstanceState.getBoolean(ARG_SPLIT_SCREEN_ENABLED, false);
        if (!mSavedSplitScreenEnabled) return;

        mSavedSplitScreenOrientation = savedInstanceState.getInt(ARG_SPLIT_SCREEN_ORIENTATION, LinearLayout.VERTICAL);
        mSavedSplitScreenPaneRatio = savedInstanceState.getFloat(ARG_SPLIT_SCREEN_PANE_RATIO, -1);
        mSavedSplitScreenActivePane = savedInstanceState.getInt(ARG_SPLIT_SCREEN_ACTIVE_PANE, 0);
        mSavedSplitScreenPrimarySessionHandle = savedInstanceState.getString(ARG_SPLIT_SCREEN_PRIMARY_SESSION);
        mSavedSplitScreenSecondarySessionHandle = savedInstanceState.getString(ARG_SPLIT_SCREEN_SECONDARY_SESSION);
    }

    /**
     * Show the two panes again with the sessions that they showed before the activity was recreated.
     *
     * @return Whether the split screen was restored, so that the caller does not have to pick a session,
     *         which is the case when the sessions of the panes are gone, like when the app was killed.
     */
    private boolean restoreSplitScreenState() {
        if (!mSavedSplitScreenEnabled) return false;
        // The state is only restored once, so that a later recreation starts from the current state again.
        mSavedSplitScreenEnabled = false;

        TerminalSession primarySession = findSessionByHandle(mSavedSplitScreenPrimarySessionHandle);
        TerminalSession secondarySession = findSessionByHandle(mSavedSplitScreenSecondarySessionHandle);
        if (primarySession == null || secondarySession == null || primarySession == secondarySession) return false;
        if (!secondarySession.isRunning()) return false;

        // Show the primary session in the first pane, which attaches it to the active pane, and then the
        // secondary one in the other pane, so that the panes keep the order that they had.
        mTermuxTerminalSessionActivityClient.setCurrentSession(primarySession);
        mPanes.getView(1).attachSession(secondarySession);

        SplitScreenExtension splitScreen = splitScreenExtension();
        if (splitScreen != null) splitScreen.setOrientation(mSavedSplitScreenOrientation);
        if (mSavedSplitScreenPaneRatio > 0)
            if (splitScreen != null) splitScreen.setPaneRatio(mSavedSplitScreenPaneRatio);
        setSplitScreen(true, mSavedSplitScreenOrientation);
        setActiveTerminalPane(mSavedSplitScreenActivePane);

        return true;
    }

    /** @return The running session with the handle {@code handle}, or {@code null} if it does not exist. */
    @Nullable
    private TerminalSession findSessionByHandle(@Nullable String handle) {
        if (handle == null) return null;

        TermuxService service = getTermuxService();
        if (service == null) return null;

        for (int i = 0; i < service.getTermuxSessionsSize(); i++) {
            TermuxSession termuxSession = service.getTermuxSession(i);
            if (termuxSession == null) continue;
            TerminalSession session = termuxSession.getTerminalSession();
            if (session != null && handle.equals(session.mHandle) && session.isRunning()) return session;
        }

        return null;
    }





    /**
     * Part of the {@link ServiceConnection} interface. The service is bound with
     * {@link #bindService(Intent, ServiceConnection, int)} in {@link #onCreate(Bundle)} which will cause a call to this
     * callback method.
     */
    @Override
    public void onServiceConnected(ComponentName componentName, IBinder service) {
        Logger.logDebug(LOG_TAG, "onServiceConnected");

        mTermuxService = ((TermuxService.LocalBinder) service).service;

        // The sessions drawer extension fills its list when it is started, which happens after the service is
        // connected, so the list has to be told that the sessions are available now.
        DrawerExtension drawer = drawerExtension();
        if (drawer != null) drawer.onSessionsAvailable();

        final Intent intent = getIntent();
        setIntent(null);

        if (mTermuxService.isTermuxSessionsEmpty()) {
            if (mIsVisible) {
                TermuxInstaller.setupBootstrapIfNeeded(TermuxActivity.this, () -> {
                    if (mTermuxService == null) return; // Activity might have been destroyed.
                    try {
                        boolean launchFailsafe = false;
                        if (intent != null && intent.getExtras() != null) {
                            launchFailsafe = intent.getExtras().getBoolean(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false);
                        }
                        mTermuxTerminalSessionActivityClient.addNewSession(launchFailsafe, null);
                    } catch (WindowManager.BadTokenException e) {
                        // Activity finished - ignore.
                    }
                });
            } else {
                // The service connected while not in foreground - just bail out.
                finishActivityIfNotFinishing();
            }
        } else {
            // If termux was started from launcher "New session" shortcut and activity is recreated,
            // then the original intent will be re-delivered, resulting in a new session being re-added
            // each time.
            if (!mIsActivityRecreated && intent != null && Intent.ACTION_RUN.equals(intent.getAction())) {
                // Android 7.1 app shortcut from res/xml/shortcuts.xml.
                boolean isFailSafe = intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false);
                mTermuxTerminalSessionActivityClient.addNewSession(isFailSafe, null);
            } else if (!restoreSplitScreenState()) {
                // The activity was recreated without a split screen to restore, so show the session that was
                // shown before, like upstream does.
                mTermuxTerminalSessionActivityClient.setCurrentSession(mTermuxTerminalSessionActivityClient.getCurrentStoredSessionOrLast());
            }
        }

        // Update the {@link TerminalSession} and {@link TerminalEmulator} clients.
        mTermuxService.setTermuxTerminalSessionClient(mTermuxTerminalSessionActivityClient);
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        Logger.logDebug(LOG_TAG, "onServiceDisconnected");

        // Respect being stopped from the {@link TermuxService} notification action.
        finishActivityIfNotFinishing();
    }






    /**
     * Reload the termux properties from disk.
     *
     * @return Whether the extra keys panels changed, in which case the views of the extra keys must be
     *         recreated, since the views are created from the panels.
     */
    private boolean reloadProperties() {
        ConfigSnapshot configSnapshot = ConfigRepository.get().reload();

        // The shortcuts of the palette and the behaviour of the secondary mouse button belong to the host
        // rather than to an extension, so they are read here, which is the single place every reload goes through.
        mCommandShortcuts = CommandShortcuts.parseSnapshot(configSnapshot);
        mKeyboardNavigation.onPropertiesReloaded(configSnapshot);
        mSecondaryButtonBehaviour = parseSecondaryButtonBehaviour(configSnapshot);
        mSessionSwitchAnimation = SessionSwitchAnimator.Mode.parse(
            configSnapshot.getString(PropertyKeys.SESSION_SWITCH_ANIMATION, null));
        mKeyboardCompatLog = configSnapshot.getBoolean(PropertyKeys.KEYBOARD_COMPAT_LOG, false);
        applySecondaryButtonBehaviour();

        // The extensions are notified only after the snapshot and the navigation keymap were refreshed, so
        // that they read the new configuration and the new key bindings, and only once per reload event.
        // The fork specific properties, like the `drawer-*`, `status-bar-*`, `notification-*`, `terminal-menu-*`
        // and `volume-*` ones, are not part of the properties that the shared library parses, so the extensions
        // that own them reload them from the refreshed snapshot here.
        if (mExtensionManager != null) mExtensionManager.onReload();

        for (TermuxTerminalViewClient viewClient : mPanes.getViewClients()) {
            if (viewClient != null) viewClient.onReloadProperties();
        }

        // The extra keys panels are only parsed when the extra keys client is created or when they are
        // reloaded, since the parsing is not handled by `onReloadProperties()` above.
        return mTermuxTerminalExtraKeys != null && mTermuxTerminalExtraKeys.reloadExtraKeys();
    }



    /**
     * @return How the terminal switches between sessions, read from the `session-switch-animation` property,
     *         which the terminal view client and the session client consult before they start an animation.
     */
    @NonNull
    public SessionSwitchAnimator.Mode getSessionSwitchAnimation() {
        return mSessionSwitchAnimation;
    }

    /**
     * Apply the configured secondary button behaviour to the terminal panes.
     *
     * <p>The panes do not exist yet when the properties are loaded before the content view is created, so the
     * method tolerates a missing view; it is called again after the views are created.</p>
     */
    private void applySecondaryButtonBehaviour() {
        for (int id : new int[]{R.id.terminal_frame, R.id.terminal_frame_2}) {
            View view = findViewById(id);
            if (view instanceof TermuxTerminalFrame)
                ((TermuxTerminalFrame) view).setSecondaryButtonBehaviour(mSecondaryButtonBehaviour);
        }
    }

    /** @return The behaviour of the secondary mouse button of the `mouse-right-click` property. */
    @NonNull
    private static TermuxTerminalFrame.SecondaryButtonBehaviour parseSecondaryButtonBehaviour(
        @Nullable ConfigSnapshot snapshot) {
        if (snapshot == null) return TermuxTerminalFrame.SecondaryButtonBehaviour.AUTO;

        String value = snapshot.getString(PropertyKeys.MOUSE_RIGHT_CLICK, "auto");
        if (value == null) return TermuxTerminalFrame.SecondaryButtonBehaviour.AUTO;

        switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "forward":
                return TermuxTerminalFrame.SecondaryButtonBehaviour.FORWARD;
            case "palette":
                return TermuxTerminalFrame.SecondaryButtonBehaviour.PALETTE;
            default:
                return TermuxTerminalFrame.SecondaryButtonBehaviour.AUTO;
        }
    }

    /**
     * 目的 — 让窗口在配置允许时使用刘海（display cutout）区域，避免全屏时顶部留下一条黑带。
     *
     * <p>行为 — `fullscreen=true` 时使用 {@code LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES}，终端可以绘制到位于
     * 屏幕短边（顶部或底部）的挖孔区域；否则使用默认模式，内容避开挖孔，状态栏图标不被摄像头遮挡。</p>
     *
     * <p>约束 — 只能在 {@code onCreate()} 里、{@code setContentView()} 之前调用；属性变更需要重建 Activity
     * 才生效。API 28 以下没有该属性，直接返回。内边距仍由根布局的 {@code fitsSystemWindows} 处理，
     * 不在这里设 padding：在 inset 监听器里调 {@code setPadding} 会与键盘出现时的底部 margin 校正、
     * 全屏高度补偿互相触发，导致额外键闪烁。</p>
     */
    private void setDisplayCutoutMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || mProperties == null) return;

        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.layoutInDisplayCutoutMode = mProperties.isUsingFullScreen()
            ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
        getWindow().setAttributes(attributes);
    }

    private void setActivityTheme() {
        // Update NightMode.APP_NIGHT_MODE. If the `night-mode` property is set to `color-scheme`,
        // then it is resolved to light or dark based on the termux color scheme background color.
        TermuxThemeUtils.setAppNightMode(mProperties.getNightMode());

        // Set activity night mode. If NightMode.SYSTEM is set, then android will automatically
        // trigger recreation of activity when uiMode/dark mode configuration is changed so that
        // day or night theme takes affect.
        AppCompatActivityUtils.setNightMode(this, NightMode.getAppNightMode().getName(), true);
    }

    /**
     * Re-apply the app night mode, since it may be based on the termux color scheme with the
     * `color-scheme` value of the `night-mode` property, which may have been changed by
     * Termux:Styling in the `colors.properties` file. The activity is recreated by
     * {@link AppCompatActivityUtils} if the night mode actually changed, so that the new theme
     * takes effect.
     */
    public void updateNightMode() {
        setActivityTheme();
    }

    /**
     * Set the window (decor view) background color, like the terminal background color, and update
     * the status bar and navigation bar icon colors so that they remain visible on the background,
     * since it may be a light or dark color depending on the termux color scheme set by
     * Termux:Styling in the `colors.properties` file.
     *
     * The status bar and navigation bar are translucent, so their background color is the window
     * background color, but their icon colors must be manually updated, since android does not do
     * that automatically for a runtime set background color when the app theme does not match it.
     */
    public void updateWindowBackgroundColor(int backgroundColor) {
        getWindow().getDecorView().setBackgroundColor(backgroundColor);

        boolean isLightBackground = TermuxThemeUtils.isLightBackground(backgroundColor);
        WindowInsetsControllerCompat windowInsetsController = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (windowInsetsController != null) {
            windowInsetsController.setAppearanceLightStatusBars(isLightBackground);
            windowInsetsController.setAppearanceLightNavigationBars(isLightBackground);
        }

        updateTerminalSurfaceColors();
    }

    /**
     * Refresh all terminal surface chrome that follows the active session color scheme: the terminal
     * scrollbars, the split screen border and divider, and the search bar. Called when the active session
     * changes or its colors are reloaded, so every terminal surface switches colors together.
     */
    private void updateTerminalSurfaceColors() {
        TerminalSession session = getCurrentSession();
        int foreground = ColorResolver.getSessionColor(session, ColorResolver.THEME_FOREGROUND);
        int scrollbarColor = ColorResolver.scaleAlpha(foreground, 0.40f);

        for (TerminalView terminalView : getTerminalViews()) {
            if (terminalView == null) continue;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Drawable thumb = ContextCompat.getDrawable(this, R.drawable.terminal_scroll_shape);
                if (thumb != null) {
                    thumb = thumb.mutate();
                    if (thumb instanceof GradientDrawable)
                        ((GradientDrawable) thumb).setColor(scrollbarColor);
                    terminalView.setVerticalScrollbarThumbDrawable(thumb);
                }
            }
        }

        SplitScreenExtension splitScreen = splitScreenExtension();
        if (splitScreen != null && splitScreen.isEnabled())
            splitScreen.updatePaneActiveStates(mPanes.getActiveIndex());

        refreshTerminalSearch();
    }

    /** Apply the color scheme of {@code session} to the sessions drawer, see {@link TerminalDrawerController}. */
    public void updateDrawerColors(@Nullable TerminalSession session) {
        DrawerExtension extension = drawerExtension();
        if (extension != null) extension.updateColors(session);
    }

    /** Open the sessions drawer, like from the edge handle, the terminal menu or a virtual key. */
    @Override
    public void openSessionsDrawer() {
        DrawerExtension extension = drawerExtension();
        if (extension != null) extension.openDrawer();
    }

    /** @return The {@link TerminalView} of every pane, including the hidden secondary pane. */
    public TerminalView[] getTerminalViews() {
        return mPanes.getViews();
    }

    /** @return Whether split screen is enabled, i.e. whether the secondary pane is visible. */
    public boolean isSplitScreenEnabled() {
        SplitScreenExtension splitScreen = splitScreenExtension();
        return splitScreen != null && splitScreen.isEnabled();
    }

    /** @return Whether the split screen extension is running, i.e. whether its actions can do anything. */
    public boolean isSplitScreenAvailable() {
        return splitScreenExtension() != null;
    }

    /** @return Whether the search extension is running, i.e. whether the search actions can do anything. */
    public boolean isSearchAvailable() {
        return searchExtension() != null;
    }

    /** @return Whether the sessions drawer extension is running, i.e. whether it can be opened. */
    public boolean isSessionsDrawerAvailable() {
        return drawerExtension() != null;
    }

    /**
     * Enable or disable split screen, and set the orientation of the panes.
     *
     * When split screen is enabled, the secondary pane shows a running session that is not shown in
     * the primary pane, or a new session if there is none. Both panes can show any session from the
     * sessions drawer, and tapping a pane makes it the active pane that receives the keyboard, the
     * extra keys and the menus. Closing split screen does not stop the session of the secondary pane.
     *
     * @param enabled Whether split screen should be enabled.
     * @param orientation Either {@link LinearLayout#VERTICAL} for panes above each other or
     *                    {@link LinearLayout#HORIZONTAL} for panes next to each other.
     */
    /** @return The orientation of the split screen panes, either {@link LinearLayout#VERTICAL} or {@link LinearLayout#HORIZONTAL}. */
    public int getSplitScreenOrientation() {
        SplitScreenExtension splitScreen = splitScreenExtension();
        return splitScreen != null ? splitScreen.getOrientation() : LinearLayout.VERTICAL;
    }

    public void setSplitScreen(boolean enabled, int orientation) {
        if (orientation != LinearLayout.VERTICAL && orientation != LinearLayout.HORIZONTAL) return;

        SplitScreenExtension splitScreen = splitScreenExtension();
        if (splitScreen == null) return;

        splitScreen.setOrientation(orientation);

        if (!enabled) {
            if (splitScreen.isEnabled()) {
                splitScreen.setEnabled(false);
                splitScreen.updateLayout();
                setActiveTerminalPane(0);
                splitScreen.updatePaneActiveStates(mPanes.getActiveIndex());
                clearFinishedSecondaryPaneSession();
            }
            return;
        }

        if (splitScreen.isEnabled()) {
            // Already split, so just change the orientation of the panes.
            splitScreen.updateLayout();
            return;
        }

        clearFinishedSecondaryPaneSession();
        TerminalSession primarySession = mPanes.getView(0).getCurrentSession();
        TerminalSession secondarySession = mPanes.getView(1).getCurrentSession();
        if (secondarySession == null || secondarySession == primarySession || !secondarySession.isRunning()) {
            // Show a different session in the secondary pane, or create a new one if there is none.
            secondarySession = findSessionForSecondaryPane(primarySession);
            if (secondarySession == null) {
                TermuxService service = getTermuxService();
                if (service != null && service.getTermuxSessionsSize() >= TermuxTerminalSessionActivityClient.MAX_SESSIONS) {
                    showToast(getString(R.string.msg_max_terminals_reached), true);
                    return;
                }
                secondarySession = createSessionForSecondaryPane();
            }
            if (secondarySession == null) return;

            // Attach the session to the secondary pane's view. The fonts and the font size have
            // already been applied to it, since they are applied to the view of every pane.
            mPanes.getView(1).attachSession(secondarySession);
        }

        splitScreen.setEnabled(true);
        splitScreen.updateLayout();
        splitScreen.updatePaneActiveStates(mPanes.getActiveIndex());
        // The secondary pane may have been running for a long time while it was hidden, so show its
        // current output right away instead of waiting for the next output of its session.
        mPanes.getView(1).onScreenOutput();
    }

    /**
     * Make the pane at {@code index} the active pane, which receives the keyboard, the extra keys
     * and the context menu. Only the session of the active pane receives focus events.
     */
    public void setActiveTerminalPane(int index) {
        if (index < 0 || index >= mPanes.getPaneCount()) return;
        SplitScreenExtension splitScreen = splitScreenExtension();
        if (splitScreen == null || !splitScreen.isEnabled()) index = 0;
        if (index == mPanes.getActiveIndex()) return;

        TerminalSession previousSession = getCurrentSession();
        // Clear the search highlights of the previously active pane, since the search bar operates
        // on the active pane only.
        mPanes.getView(mPanes.getActiveIndex()).clearSearch();

        mPanes.setActiveIndex(index);
        mTerminalView = mPanes.getView(index);
        mTermuxTerminalViewClient = mPanes.getViewClient(index);

        if (splitScreen != null) splitScreen.updatePaneActiveStates(mPanes.getActiveIndex());

        // Only the session of the active pane may report having window focus.
        if (previousSession != null && previousSession.getEmulator() != null)
            previousSession.getEmulator().setWindowFocused(false);

        TerminalSession session = mTerminalView.getCurrentSession();
        if (session != null && session.getEmulator() != null)
            session.getEmulator().setWindowFocused(isWindowFocused());

        mTerminalView.requestFocus();
        // The pane was not redrawn while it was not the active pane, so show the output that arrived
        // in the meantime, without changing its scroll position.
        mTerminalView.onScreenOutput();
        if (session != null) {
            mTermuxTerminalSessionActivityClient.checkAndScrollToSession(session);
            mTermuxTerminalSessionActivityClient.updateBackgroundColor();
            refreshTerminalSearch();
        }
    }

    /** @return Whether the {@link TerminalView} of any pane has focus. */
    public boolean isAnyTerminalViewFocused() {
        for (TerminalView terminalView : mPanes.getViews()) {
            if (terminalView != null && terminalView.hasFocus()) return true;
        }
        return false;
    }

    /** @return The {@link TerminalView} of the pane that is not active, or {@code null} if split screen is disabled. */
    @Nullable
    public TerminalView getInactiveTerminalPaneView() {
        SplitScreenExtension splitScreen = splitScreenExtension();
        if (splitScreen == null || !splitScreen.isEnabled()) return null;
        return mPanes.getInactiveView();
    }

    /**
     * @return The {@link TerminalView} of the visible pane that is showing {@code session}, or
     *         {@code null} if no visible pane is showing it, like when the session is only in the
     *         sessions drawer.
     */
    @Nullable
    public TerminalView getTerminalViewForSession(@Nullable TerminalSession session) {
        if (session == null) return null;

        boolean splitScreenResolved = false;
        boolean splitScreenEnabled = false;
        for (int i = 0; i < mPanes.getPaneCount(); i++) {
            // The secondary pane is hidden when split screen is disabled, so it must not be redrawn.
            if (i != 0) {
                if (!splitScreenResolved) {
                    splitScreenResolved = true;
                    SplitScreenExtension splitScreen = splitScreenExtension();
                    splitScreenEnabled = splitScreen != null && splitScreen.isEnabled();
                }
                if (!splitScreenEnabled) continue;
            }
            TerminalView terminalView = mPanes.getView(i);
            if (terminalView != null && terminalView.getCurrentSession() == session) return terminalView;
        }

        return null;
    }

    /** @return The session shown in the pane that is not active, or {@code null} if split screen is disabled. */
    @Nullable
    public TerminalSession getInactiveTerminalPaneSession() {
        SplitScreenExtension splitScreen = splitScreenExtension();
        if (splitScreen == null || !splitScreen.isEnabled()) return null;
        return mPanes.getInactiveView().getCurrentSession();
    }

    /**
     * Detach the session of the secondary pane when it is no longer running or no longer managed by the
     * service, so that closing or disabling the split screen does not leave a removed session bound to the
     * hidden pane. A running session stays bound, since closing the split screen does not stop it.
     */
    public void clearFinishedSecondaryPaneSession() {
        TerminalView secondaryView = mPanes.getView(1);
        if (secondaryView == null) return;

        TerminalSession session = secondaryView.getCurrentSession();
        if (session == null) return;

        TermuxService service = getTermuxService();
        if (service != null && session.isRunning() && service.getIndexOfSession(session) >= 0) return;

        detachTerminalPaneSession(session);
    }

    /**
     * Remove {@code session} from every pane that still shows it, so that a session removed from the
     * service is no longer bound to a terminal view, like the secondary pane of a split screen.
     */
    public void detachTerminalPaneSession(@NonNull TerminalSession session) {
        for (int i = 0; i < mPanes.getPaneCount(); i++) {
            TerminalView terminalView = mPanes.getView(i);
            if (terminalView == null || terminalView.getCurrentSession() != session) continue;
            if (session.getEmulator() != null) session.getEmulator().setWindowFocused(false);
            terminalView.attachSession(null);
        }
    }

    /**
     * Swap the sessions of the two panes, so that the session that was shown in the inactive pane is
     * shown in the active one. This is used when the user selects the session of the other pane from
     * the sessions drawer, since a session cannot be attached to two terminal views at the same time,
     * because the views would resize it differently.
     */
    public void swapTerminalPaneSessions() {
        SplitScreenExtension splitScreen = splitScreenExtension();
        if (splitScreen == null || !splitScreen.isEnabled()) return;

        TerminalView activeView = mPanes.getView(mPanes.getActiveIndex());
        TerminalView inactiveView = mPanes.getInactiveView();
        TerminalSession activeSession = activeView.getCurrentSession();
        TerminalSession inactiveSession = inactiveView.getCurrentSession();

        if (inactiveSession != null) activeView.attachSession(inactiveSession);
        if (activeSession != null) inactiveView.attachSession(activeSession);

        // The active pane now shows the other session, so the window focus report is moved with it:
        // only the session of the active pane may report having window focus.
        if (inactiveSession != null && activeSession != inactiveSession) {
            if (activeSession != null && activeSession.getEmulator() != null)
                activeSession.getEmulator().setWindowFocused(false);
            if (inactiveSession.getEmulator() != null)
                inactiveSession.getEmulator().setWindowFocused(isWindowFocused());
        }

        // The active pane now shows a different session, which has not been redrawn while it was
        // shown in the inactive pane. Redraw the inactive pane, which also gets the other session.
        TerminalView inactivePaneView = getInactiveTerminalPaneView();
        if (inactivePaneView != null) inactivePaneView.onScreenOutput();

        if (inactiveSession != null) {
            mTermuxTerminalSessionActivityClient.checkAndScrollToSession(inactiveSession);
            mTermuxTerminalSessionActivityClient.updateBackgroundColor();
            refreshTerminalSearch();
        }
    }

    /** @return A running session that is not {@code excludedSession}, or {@code null} if there is none. */
    @Nullable
    private TerminalSession findSessionForSecondaryPane(@Nullable TerminalSession excludedSession) {
        TermuxService service = getTermuxService();
        if (service == null) return null;

        for (int i = 0; i < service.getTermuxSessionsSize(); i++) {
            TermuxSession termuxSession = service.getTermuxSession(i);
            if (termuxSession == null) continue;
            TerminalSession session = termuxSession.getTerminalSession();
            if (session == null || session == excludedSession || !session.isRunning()) continue;
            return session;
        }
        return null;
    }

    /** @return A new session for the secondary pane, or {@code null} if it failed to be created. */
    @Nullable
    private TerminalSession createSessionForSecondaryPane() {
        TermuxService service = getTermuxService();
        if (service == null) return null;

        TermuxSession termuxSession = service.createTermuxSession(null, null, null,
            mProperties.getDefaultWorkingDirectory(), false, null);
        return termuxSession != null ? termuxSession.getTerminalSession() : null;
    }

    /** Update the layout params of the panes and the divider for the current orientation and split state. */
    /** @return The extension that owns the search bar, or {@code null} while it is disabled. */
    @Nullable
    private SearchExtension searchExtension() {
        return ExtensionHost.get(this).findRunning(SearchExtension.class);
    }

    /** Show the terminal search bar and focus its text input, so that the user can type a query. */
    @Override
    public void showTerminalSearch() {
        SearchExtension extension = searchExtension();
        if (extension != null) extension.show();
    }

    /** Hide the terminal search bar and clear the search highlights. */
    public void hideTerminalSearch() {
        SearchExtension extension = searchExtension();
        if (extension != null) extension.hide();
    }

    /** @return Whether the search bar of the terminal is shown. */
    public boolean isTerminalSearchBarVisible() {
        SearchExtension extension = searchExtension();
        return extension != null && extension.isVisible();
    }

    /**
     * Apply the query of the search bar to the current session again, which is required after a
     * session switch since the search matches of the previous session's buffer are then invalid.
     */
    public void refreshTerminalSearch() {
        SearchExtension extension = searchExtension();
        if (extension != null) extension.refresh();
    }

    private void setMargins() {
        RelativeLayout relativeLayout = findViewById(R.id.activity_termux_root_relative_layout);
        int marginHorizontal = mProperties.getTerminalMarginHorizontal();
        int marginVertical = mProperties.getTerminalMarginVertical();
        ViewUtils.setLayoutMarginsInDp(relativeLayout, marginHorizontal, marginVertical, marginHorizontal, marginVertical);
    }

    /**
     * Set the padding around the terminal view from the `terminal-padding-left`, `terminal-padding-top`,
     * `terminal-padding-right` and `terminal-padding-bottom` properties, so that the terminal grid is
     * inset from the edges of the window, like the padding of the Windows Terminal.
     *
     * The padding is applied to the container of the terminal panes instead of the terminal views
     * themselves, so that only their size is reduced and the drawing, touch coordinates, text
     * selection and input connection code of the terminal views do not need to know about the
     * padding. The terminal toolbar and the sessions drawer are not padded, so that they stay full
     * width and the padding area shows the terminal background color, like a frame around the panes.
     */
    private void setTerminalPadding() {
        View terminalPanesContainer = findViewById(R.id.terminal_panes_container);
        if (terminalPanesContainer == null) return;

        int paddingTop = mProperties.getTerminalPaddingTop();
        int paddingBottom = mProperties.getTerminalPaddingBottom();

        // When the status bar does not overlay the terminal, its height is reserved by insetting the
        // panes container on the edge it is shown on. This resizes the terminal views, so that the
        // terminal has fewer rows and the terminal program gets a SIGWINCH, instead of the content
        // being covered by the status bar or being pushed into the soft keyboard area.
        StatusBarConfig statusBarConfig = getStatusBarConfig();
        if (statusBarConfig != null && statusBarConfig.enabled && !statusBarConfig.segments.isEmpty()
            && !statusBarConfig.overlay) {
            if (statusBarConfig.positionBottom)
                paddingBottom += statusBarConfig.heightDp;
            else
                paddingTop += statusBarConfig.heightDp;
        }

        terminalPanesContainer.setPadding(
            dpToPx(mProperties.getTerminalPaddingLeft()),
            dpToPx(paddingTop),
            dpToPx(mProperties.getTerminalPaddingRight()),
            dpToPx(paddingBottom));
    }

    /**
     * @return The configuration of the status bar, or {@code null} while the status bar extension is disabled.
     *
     * <p>The host reads the configuration of an extension through the instance that the extension registry
     * holds, which is the only way the layout of the host may depend on a feature that can be turned off.</p>
     */
    @Nullable
    private StatusBarConfig getStatusBarConfig() {
        StatusBarExtension extension = ExtensionHost.get(this).findRunning(StatusBarExtension.class);
        return extension != null ? extension.getConfig() : null;
    }

    private int dpToPx(int dp) {
        return Math.round(ViewUtils.dpToPx(this, dp));
    }

    /** @return The extension that owns the notification cards, or {@code null} while it is disabled. */
    @Nullable
    private NotificationsExtension notificationsExtension() {
        return ExtensionHost.get(this).findRunning(NotificationsExtension.class);
    }

    /** @return The manager of the notification cards, or {@code null} while the extension is disabled. */
    @Nullable
    public TerminalNotificationManager getTerminalNotificationManager() {
        NotificationsExtension extension = notificationsExtension();
        return extension != null ? extension.getManager() : null;
    }

    /**
     * Move the notification cards below the status bar when it overlays the terminal.
     *
     * <p>Called through {@link #requestExtensionLayout()} after the layout of a decorated region changed, since
     * only the host knows when the status bar takes space.</p>
     */
    public void updateNotificationOverlayLayout() {
        NotificationsExtension extension = notificationsExtension();
        if (extension != null) extension.updateOverlayLayout();
    }

    /**
     * Jump to the command with {@code commandSequence} in {@code session}, like when the card of a
     * failed command is clicked.
     *
     * The session is switched to first if it is not shown in a pane, and the command is looked up by
     * its sequence number, so that the right command is jumped to even when other commands have
     * finished in the meantime.
     */
    public void jumpToCommand(@Nullable TerminalSession session, int commandSequence) {
        if (session == null) return;

        TerminalView terminalView = getTerminalViewForSession(session);
        if (terminalView == null && mTermuxTerminalSessionActivityClient != null) {
            mTermuxTerminalSessionActivityClient.setCurrentSession(session);
            terminalView = getTerminalViewForSession(session);
        }
        if (terminalView == null) return;

        // Fall back to the previous command if the command is no longer in the buffer, which happens
        // when the output of the command was longer than the whole buffer.
        if (!terminalView.scrollToCommandSequence(commandSequence))
            terminalView.scrollToPreviousCommand();
    }

    /** Send a test notification, which is implemented by the notifications extension. */
    @Override
    public void sendTestNotification() {
        NotificationsExtension extension = notificationsExtension();
        if (extension != null) extension.sendTestNotification();
    }

    /** Show the recently shown notifications, which is implemented by the notifications extension. */
    @Override
    public void showRecentNotifications() {
        NotificationsExtension extension = notificationsExtension();
        if (extension != null) extension.showRecentNotifications();
    }

    /**
     * Hook the system menu of the activity to show the command palette instead, so that the hardware menu key
     * opens the palette, which now carries the actions of the old context menu.
     */
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        showCommandPalette();
        return false;
    }

    /**
     * @return The configuration of the terminal context menu and of the text selection toolbar, read from the
     *         terminal menu extension, or an empty configuration while the extension is disabled.
     */
    @NonNull
    public TerminalMenuConfig getTerminalMenuConfig() {
        TerminalMenuExtension extension = ExtensionHost.get(this).findRunning(TerminalMenuExtension.class);
        return extension != null ? extension.getConfig() : TerminalMenuConfig.defaults();
    }

    /** Run the action of an item of the terminal context menu, or of a command of the palette. */
    public void runTerminalMenuAction(@NonNull TerminalMenuAction action) {
        mTerminalActionRunner.run(action);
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
    public void splitScreenVertically() {
        setSplitScreen(true, LinearLayout.VERTICAL);
    }

    @Override
    public void splitScreenHorizontally() {
        setSplitScreen(true, LinearLayout.HORIZONTAL);
    }

    @Override
    public void closeSplitScreen() {
        setSplitScreen(false, getSplitScreenOrientation());
    }

    @Override
    public void selectUrl() {
        mTermuxTerminalViewClient.showUrlSelection();
    }

    @Override
    public void shareTranscript() {
        mTermuxTerminalViewClient.shareSessionTranscript();
    }

    @Override
    public void shareSelectedText() {
        mTermuxTerminalViewClient.shareSelectedText();
    }

    @Override
    public void autofillUsername() {
        mTerminalView.requestAutoFillUsername();
    }

    @Override
    public void autofillPassword() {
        mTerminalView.requestAutoFillPassword();
    }

    @Override
    public void resetTerminal() {
        onResetTerminalSession(getCurrentSession());
    }

    @Override
    public void killSession() {
        showKillSessionDialog(getCurrentSession());
    }

    @Override
    public void openHelp() {
        ActivityUtils.startActivity(this, new Intent(this, HelpActivity.class));
    }

    @Override
    public void openSettings() {
        ActivityUtils.startActivity(this, new Intent(this, SettingsActivity.class));
    }

    @Override
    public void reportIssue() {
        mTermuxTerminalViewClient.reportIssueFromTranscript();
    }

    /**
     * Open the command palette, which is the single entry point of the terminal actions.
     *
     * <p>The terminal actions and their order come from the `terminal-menu-items` property, the visibility and
     * enabled rules from {@link TerminalMenuItems}, and the shortcuts from {@link CommandShortcuts}, so that the
     * palette, the text selection toolbar and the terminal keys cannot drift apart. The commands run through the
     * existing action dispatcher, which keeps a single implementation per action.</p>
     */
    @Override
    public void showCommandPalette() {
        TerminalSession session = getCurrentSession();
        if (session == null || mTerminalView == null) return;

        TerminalMenuItems.State state = new TerminalMenuItems.State(
            isSplitScreenAvailable(),
            isSplitScreenEnabled(),
            isSearchAvailable(),
            isSessionsDrawerAvailable(),
            !DataUtils.isNullOrEmpty(mTerminalView.getStoredSelectedText()),
            mTerminalView.isAutoFillEnabled(),
            getTerminalNotificationManager() != null && getTerminalNotificationManager().isEnabled(),
            // The list is only useful when a notification was shown since the app was started.
            getTerminalNotificationManager() != null
                && !getTerminalNotificationManager().getRecentNotifications().isEmpty(),
            session.isRunning());

        List<ShellCommand> commands = ShellCommandCatalog.build(
            this, getTerminalMenuConfig().menuItems, state, mCommandShortcuts, session, mShellCommandHost);
        ShellCommandPalette.show(this, commands, session);
    }

    /**
     * Take the configured command shortcuts before the key reaches the terminal.
     *
     * <p>The activity sees the keys first, whether the terminal view or another child has the focus, so the
     * shortcuts that the palette shows work from every entry point and can be changed with the
     * `command-shortcuts` property without touching the key handling of the terminal view.</p>
     */
    @Override
    public boolean dispatchKeyEvent(@NonNull KeyEvent event) {
        trackKeyEventsForImeState(event);
        if (mKeyboardNavigation != null && mKeyboardNavigation.handleKeyEvent(event)) return true;
        if (handleCommandShortcut(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    /**
     * Restart the input connections when a key up arrives without its key down.
     *
     * <p>The terminal is an untyped editor whenever the physical keys are the input path, so the activity sees the
     * down and the up event of every key. An IME that still holds a text editor connection takes the down events
     * and returns the text later, which leaves the activity with the up event only; restarting the connections
     * makes the IME read the type that {@link TermuxTerminalViewClient#getInputType(int)} resolves again. This is
     * the recovery for an IME that ignored the restart when the soft keyboard was hidden.</p>
     */
    private void trackKeyEventsForImeState(@NonNull KeyEvent event) {
        int keyCode = event.getKeyCode();

        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            mPendingKeyDowns.add(keyCode);
            return;
        }
        if (event.getAction() != KeyEvent.ACTION_UP) return;
        if (mPendingKeyDowns.remove(keyCode)) return;

        // While the soft keyboard is visible the IME is the input path on purpose, so a missing down is expected.
        if (mIsSoftKeyboardVisible || !mHardwareKeyboardAttached) return;

        long now = SystemClock.uptimeMillis();
        if (now - mLastMissingKeyDownRestartMs < MISSING_KEY_DOWN_RESTART_INTERVAL_MS) return;
        mLastMissingKeyDownRestartMs = now;

        if (mKeyboardCompatLog) {
            KeyboardCompatLog.log("ime", "key up without its down, restarting the input connections");
        }
        restartTerminalInputConnections();
    }

    /**
     * Recompute the input type state after the configuration changed.
     *
     * <p>The activity declares `keyboard` and `keyboardHidden` in its `configChanges`, so it survives a hardware
     * keyboard being attached or detached and must update the input type itself.</p>
     */
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateHardwareKeyboardState();
    }

    /**
     * Record the current hardware keyboard state and listen for input devices being added or removed.
     *
     * <p>The configuration change covers most keyboards, but a keyboard that only the input service reports, like
     * one that is still being paired, does not always change it.</p>
     */
    private void registerHardwareKeyboardWatcher() {
        mHardwareKeyboardAttached = KeyboardUtils.isHardKeyboardConnected(this);
        updatePointerDeviceState();

        InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
        if (inputManager == null) return;

        mInputDeviceListener = new InputManager.InputDeviceListener() {
            @Override
            public void onInputDeviceAdded(int deviceId) {
                updateHardwareKeyboardState();
                updatePointerDeviceState();
            }

            @Override
            public void onInputDeviceRemoved(int deviceId) {
                updateHardwareKeyboardState();
                updatePointerDeviceState();
            }

            @Override
            public void onInputDeviceChanged(int deviceId) {
                updateHardwareKeyboardState();
                updatePointerDeviceState();
            }
        };
        inputManager.registerInputDeviceListener(mInputDeviceListener, null);
    }

    /** Stop listening for input devices, since the listener holds a reference to this activity. */
    private void unregisterHardwareKeyboardWatcher() {
        if (mInputDeviceListener == null) return;

        InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
        if (inputManager != null) inputManager.unregisterInputDeviceListener(mInputDeviceListener);
        mInputDeviceListener = null;
    }

    /**
     * Record the hardware keyboard state after it was attached or detached and apply the resulting input type.
     *
     * <p>See {@link #updateImePassthroughState()} for when the input connections have to be restarted.</p>
     */
    private void updateHardwareKeyboardState() {
        boolean attached = KeyboardUtils.isHardKeyboardConnected(this);
        if (attached == mHardwareKeyboardAttached) return;

        mHardwareKeyboardAttached = attached;
        if (mKeyboardCompatLog) {
            KeyboardCompatLog.log("ime", "hardware keyboard " + (attached ? "attached" : "detached"));
        }

        updateImePassthroughState();
    }

    /**
     * 目的 — 让与指针设备相关的行为（`mouse-adaptive-input`）能知道自己此刻该不该生效。
     *
     * <p>行为 — 在注册输入设备监听时以及每次设备增减时重算，判断逻辑见 {@link PointerDevices}；不缓存到属性
     * 里，也不改变终端视图的任何状态，因此拔掉鼠标后下一次手势/悬停事件就会用新值。</p>
     */
    private void updatePointerDeviceState() {
        mPointerDeviceConnected = PointerDevices.isPointerDeviceConnected(
            PointerDevices.getInputManager(this));
    }

    /**
     * @return Whether a mouse, a relative pointer or a touchpad is connected as of the last input device change.
     *         Only meaningful while the `mouse-adaptive-input` property is enabled.
     */
    public boolean isPointerDeviceConnected() {
        return mPointerDeviceConnected;
    }

    /**
     * Record the soft keyboard visibility and apply the resulting input type.
     *
     * <p>The terminal is an untyped editor while the soft keyboard is hidden, so that the physical keys reach the
     * program directly, and a text editor while it is visible, so that the IME can show its toolbar and candidate
     * view and compose CJK text. See {@link #updateImePassthroughState()}.</p>
     */
    private void updateImePassthroughForSoftKeyboardVisibility(boolean softKeyboardVisible) {
        if (softKeyboardVisible == mIsSoftKeyboardVisible) return;
        mIsSoftKeyboardVisible = softKeyboardVisible;

        if (mKeyboardCompatLog) {
            KeyboardCompatLog.log("ime", "soft keyboard " + (softKeyboardVisible ? "shown" : "hidden"));
        }

        updateImePassthroughState();
    }

    /**
     * Restart the input connections when the decision about which of the terminal and the IME owns the physical
     * keys changed.
     *
     * <p>The decision is {@link TermuxTerminalViewClient#resolveInputType(int, boolean, boolean, boolean)}: the
     * physical keys belong to the terminal while a hardware keyboard is attached and the soft keyboard is hidden.
     * Only a change of that decision needs a new input connection, since the IME reads the editor information only
     * when it creates the connection, so a hardware keyboard that is attached while the soft keyboard is visible is
     * a no-op. Without a hardware keyboard the type does not depend on the soft keyboard visibility, so the
     * compatibility mode of the {@code gboard-cjk-workaround} property never restarts the connection here; toggling
     * the property restarts it through {@code TermuxTerminalViewClient.onReloadProperties()}. Android 5.0 and 6.0 do
     * not report the soft keyboard visibility, so the terminal keeps the type that the view computed there, which
     * is what {@code TermuxTerminalViewClient.getInputType()} does.</p>
     */
    private void updateImePassthroughState() {
        boolean passthrough = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
            && mHardwareKeyboardAttached && !mIsSoftKeyboardVisible;
        if (passthrough == mPhysicalKeyPassthroughForIme) return;
        mPhysicalKeyPassthroughForIme = passthrough;

        if (mKeyboardCompatLog) {
            KeyboardCompatLog.log("ime", "physical keys " + (passthrough ? "owned by the terminal" : "owned by the IME")
                + ", restarting the input connections");
        }

        restartTerminalInputConnections();

        // The IME may ignore the restart while its window is still animating in, so the type is applied again once
        // the soft keyboard is ready.
        View rootView = getTermuxActivityRootView();
        if (rootView == null) return;
        rootView.removeCallbacks(mDelayedImeRestart);
        if (!passthrough)
            rootView.postDelayed(mDelayedImeRestart, IME_RESTART_AFTER_SOFT_KEYBOARD_SHOWN_DELAY_MS);
    }

    /**
     * Restart the input connections of both panes, so that the IME reads the input type that
     * {@link TermuxTerminalViewClient#getInputType(int)} resolves for the current keyboard state.
     */
    private void restartTerminalInputConnections() {
        for (TermuxTerminalViewClient viewClient : mPanes.getViewClients()) {
            if (viewClient != null) viewClient.restartInputConnection();
        }
    }

    /**
     * @return Whether the soft keyboard is visible as of the last layout pass, which decides whether the IME
     *         takes over the input.
     */
    public boolean isSoftKeyboardVisibleForIme() {
        return mIsSoftKeyboardVisible;
    }

    /** @return Whether key events are logged, as the `keyboard-compat-log` property configures it. */
    public boolean isKeyboardCompatLogEnabled() {
        return mKeyboardCompatLog;
    }

    /** @return The fields of {@code event} for the keyboard log, like the key code and the modifiers. */
    @NonNull
    public static String describeKeyEvent(@NonNull KeyEvent event) {
        return "action=" + (event.getAction() == KeyEvent.ACTION_DOWN ? "down" : "up")
            + ", code=" + KeyEvent.keyCodeToString(event.getKeyCode())
            + ", unicode=" + event.getUnicodeChar(0)
            + ", ctrl=" + event.isCtrlPressed()
            + ", alt=" + event.isAltPressed()
            + ", shift=" + event.isShiftPressed()
            + ", source=0x" + Integer.toHexString(event.getSource())
            + ", device=" + event.getDeviceId();
    }

    /**
     * Run the command whose shortcut is {@code event}, if any.
     *
     * <p>Public because the extra keys send their key events directly to the terminal view, which bypasses the
     * activity, so the view client asks the host to take the configured shortcut as well.</p>
     *
     * @return Whether the event was taken by a command, so that it is not sent to the terminal.
     */
    public boolean handleCommandShortcut(@NonNull KeyEvent event) {
        if (mKeyboardCompatLog)
            KeyboardCompatLog.log("activity", describeKeyEvent(event));

        if (event.getAction() != KeyEvent.ACTION_DOWN || mShellCommandHost == null) return false;

        // One lookup of the pre-parsed shortcuts replaces checking every command and menu action in turn.
        String commandId = mCommandShortcuts.commandIdFor(event);
        if (commandId == null) return false;

        // The palette id is also the id of its menu action, so it has to be handled before the action lookup.
        if (CommandShortcuts.ID_PALETTE.equals(commandId)) {
            showCommandPalette();
            return true;
        }
        if (ShellCommandCatalog.ID_TOGGLE_KEYBOARD.equals(commandId)) {
            mShellCommandHost.toggleSoftKeyboard();
            return true;
        }
        if (ShellCommandCatalog.ID_NEW_SESSION.equals(commandId)) {
            mShellCommandHost.addNewSession();
            return true;
        }
        if (ShellCommandCatalog.ID_NEW_NAMED_SESSION.equals(commandId)) {
            mShellCommandHost.addNamedSession();
            return true;
        }
        if (ShellCommandCatalog.ID_PREVIOUS_SESSION.equals(commandId)) {
            mShellCommandHost.switchToPreviousSession();
            return true;
        }
        if (ShellCommandCatalog.ID_NEXT_SESSION.equals(commandId)) {
            mShellCommandHost.switchToNextSession();
            return true;
        }

        TerminalMenuAction action = TerminalMenuAction.valueOfId(commandId);
        if (action == null) return false;
        if (mKeyboardCompatLog) KeyboardCompatLog.log("activity", "matched action " + action.getId());
        runTerminalMenuAction(action);
        return true;
    }

    /**
     * Recompute the space that the decorated regions take from the terminal, and move the notification cards
     * below the status bar when it overlays the terminal.
     *
     * <p>Called by an extension through {@link ExtensionContext#requestExtensionLayout()} after it changed the
     * visibility or the height of its slot, since only the host knows how the panes and the overlay are laid
     * out.</p>
     */
    @Override
    public void requestExtensionLayout() {
        setTerminalPadding();
        updateNotificationOverlayLayout();
    }

    public void addTermuxActivityRootViewGlobalLayoutListener() {
        getTermuxActivityRootView().getViewTreeObserver().addOnGlobalLayoutListener(getTermuxActivityRootView());
    }

    public void removeTermuxActivityRootViewGlobalLayoutListener() {
        if (getTermuxActivityRootView() != null)
            getTermuxActivityRootView().getViewTreeObserver().removeOnGlobalLayoutListener(getTermuxActivityRootView());
    }



    private void setTermuxTerminalViewAndClients() {
        // Set termux terminal session client
        mTermuxTerminalSessionActivityClient = new TermuxTerminalSessionActivityClient(this);

        // Set termux terminal views, one for each pane, and their clients
        mTerminalPaneContainers[0] = findViewById(R.id.terminal_pane_0);
        mTerminalPaneContainers[1] = findViewById(R.id.terminal_pane_1);
        mPanes.setView(0, findViewById(R.id.terminal_view));
        mPanes.setView(1, findViewById(R.id.terminal_view_2));

        for (int i = 0; i < mPanes.getPaneCount(); i++) {
            final int paneIndex = i;
            TerminalView terminalView = mPanes.getView(i);
            TermuxTerminalViewClient viewClient =
                new TermuxTerminalViewClient(this, terminalView, mTermuxTerminalSessionActivityClient);
            mPanes.setViewClient(i, viewClient);
            terminalView.setTerminalViewClient(viewClient);

            // Make the pane of the tapped view the active pane before the view handles the touch, so
            // that all the gesture callbacks, the keyboard and the menus act on that pane.
            terminalView.setOnTouchListener((view, event) -> {
                SplitScreenExtension splitScreen = splitScreenExtension();
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                    && splitScreen != null && splitScreen.isEnabled()
                    && paneIndex != mPanes.getActiveIndex())
                    setActiveTerminalPane(paneIndex);
                return false;
            });
        }

        applySecondaryButtonBehaviour();

        mPanes.setActiveIndex(0);
        mTerminalView = mPanes.getView(0);
        mTermuxTerminalViewClient = mPanes.getViewClient(0);

        for (TermuxTerminalViewClient viewClient : mPanes.getViewClients()) {
            if (viewClient != null) viewClient.onCreate();
        }

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onCreate();

    }

    /** @return The extension that owns the split screen, or {@code null} while it is disabled. */
    @Nullable
    private SplitScreenExtension splitScreenExtension() {
        return ExtensionHost.get(this).findRunning(SplitScreenExtension.class);
    }

    /** @return The extension that owns the sessions drawer, or {@code null} while it is disabled. */
    @Nullable
    private DrawerExtension drawerExtension() {
        return ExtensionHost.get(this).findRunning(DrawerExtension.class);
    }



    private void setTerminalToolbarView(Bundle savedInstanceState) {
        mTermuxTerminalExtraKeys = new TermuxTerminalExtraKeys(this, mTerminalView,
            mTermuxTerminalViewClient, mTermuxTerminalSessionActivityClient);

        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (mPreferences.shouldShowTerminalToolbar()) terminalToolbarViewPager.setVisibility(View.VISIBLE);

        ViewGroup.LayoutParams layoutParams = terminalToolbarViewPager.getLayoutParams();
        mTerminalToolbarDefaultHeight = layoutParams.height;

        setTerminalToolbarHeight();

        String savedTextInput = null;
        if (savedInstanceState != null)
            savedTextInput = savedInstanceState.getString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT);

        terminalToolbarViewPager.setAdapter(new TerminalToolbarViewPager.PageAdapter(this, savedTextInput));
        terminalToolbarViewPager.addOnPageChangeListener(new TerminalToolbarViewPager.OnPageChangeListener(this, terminalToolbarViewPager));
        updateExtraKeysPanelIndicator(false);
        maybeShowExtraKeysPanelsHint();
    }

    /**
     * Recreate the pages of the terminal toolbar view pager, like when the extra keys panels have changed,
     * since each extra keys page is created from a panel. The text typed in the text input page is
     * preserved by the pager adapter.
     */
    private void recreateTerminalToolbarViewPagerPages() {
        ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        PagerAdapter adapter = terminalToolbarViewPager.getAdapter();
        if (adapter == null) return;

        Logger.logDebug(LOG_TAG, "Recreating the terminal toolbar view pager pages since the extra keys panels changed");
        adapter.notifyDataSetChanged();

        // The current page may not exist anymore if the number of the panels decreased.
        if (terminalToolbarViewPager.getCurrentItem() >= adapter.getCount())
            terminalToolbarViewPager.setCurrentItem(adapter.getCount() - 1, false);

        // The number of the panels changed, so the number of the dots and the height of the page must follow.
        setTerminalToolbarHeightForPage(terminalToolbarViewPager.getCurrentItem());
        updateExtraKeysPanelIndicator(false);
    }

    private void setTerminalToolbarHeight() {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        setTerminalToolbarHeightForPage(terminalToolbarViewPager.getCurrentItem());
    }

    /**
     * 目的 — 让工具栏高度跟随当前页的行数，避免只有两行的面板在按最大行数算出的高度里留出空白。
     *
     * <p>行为 — 按当前页对应面板的行数设置高度；当前页为文本输入页、面板数不足或
     * `extra-keys-panels-fit-rows` 为 `false` 时，回退到所有面板中的最大行数，即此前的行为。行高仍是
     * {@link #mTerminalToolbarDefaultHeight} 乘以 `terminal-toolbar-height` 的倍率。</p>
     *
     * <p>约束 — 高度变化会改变终端可视区域并触发一次 `SIGWINCH`，因此同一属性可关闭自适应以换取滑动时
     * 行列数稳定；本方法只在高度确实变化时重新设置布局参数。</p>
     */
    public void setTerminalToolbarHeightForPage(int page) {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null || mTermuxTerminalExtraKeys == null) return;

        int rows = mTermuxTerminalExtraKeys.getExtraKeysPanelsMaxRows();
        int panelCount = mTermuxTerminalExtraKeys.getExtraKeysPanelCount();
        if (shouldFitExtraKeysPanelRows() && page >= 0 && page < panelCount) {
            rows = mTermuxTerminalExtraKeys.getExtraKeysPanelRowCount(page);
        }

        ViewGroup.LayoutParams layoutParams = terminalToolbarViewPager.getLayoutParams();
        int height = Math.round(mTerminalToolbarDefaultHeight * rows *
            mProperties.getTerminalToolbarHeightScaleFactor());
        if (layoutParams.height == height) return;

        layoutParams.height = height;
        terminalToolbarViewPager.setLayoutParams(layoutParams);
    }

    /**
     * @return Whether the height of the toolbar follows the number of the rows of the shown panel, which is the
     *         `extra-keys-panels-fit-rows` property, default {@code true}.
     */
    private boolean shouldFitExtraKeysPanelRows() {
        return ConfigRepository.get().current().getBoolean(PropertyKeys.EXTRA_KEYS_PANELS_FIT_ROWS, true);
    }

    /**
     * Called when the toolbar shows another page, so that the height and the panel indicator follow it. The update is
     * posted, since a page change is also dispatched while the pager lays out its children, where a new height of the
     * pager itself would be ignored.
     */
    public void onTerminalToolbarPageSelected(int page) {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        terminalToolbarViewPager.post(() -> {
            setTerminalToolbarHeightForPage(page);
            updateExtraKeysPanelIndicator(true);
        });
    }

    /**
     * 目的 — 同步面板指示的圆点状态，并在页面切换后短暂显示它，使指示不常驻、静止时既不挡终端也不占按键。
     *
     * <p>行为 — 总是同步圆点的数量与当前页；面板数不大于 1、当前页是文本输入页或工具栏隐藏时立即隐藏，
     * 否则仅在 {@code flash} 为真时淡入，并在 1.2 秒后淡出。</p>
     */
    private void updateExtraKeysPanelIndicator(boolean flash) {
        if (mExtraKeysPanelIndicator == null || mTermuxTerminalExtraKeys == null) return;

        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        int panelCount = mTermuxTerminalExtraKeys.getExtraKeysPanelCount();
        int page = terminalToolbarViewPager.getCurrentItem();
        mExtraKeysPanelIndicator.setPanels(panelCount, page);

        boolean visible = terminalToolbarViewPager.getVisibility() == View.VISIBLE
            && panelCount > 1 && page < panelCount;
        if (!visible) {
            mExtraKeysPanelIndicator.hideNow();
        } else if (flash) {
            mExtraKeysPanelIndicator.flash();
        }
    }

    /**
     * 目的 — 多面板不是默认配置，圆点又只在切换后短暂出现，因此首次遇到多面板时提示一次滑动切换，避免用户
     * 根本不知道还有第二页按键。
     *
     * <p>行为 — 面板数大于 1 且工具栏可见时，如果 `termux-ui-hints` 中尚未记录已提示，则弹出一次 toast 并记录；
     * 记录是持久化的，因此只提示一次。</p>
     *
     * <p>约束 — 工具栏整体隐藏或只有一个面板时不提示，也不写记录，等下次创建时再判定。</p>
     */
    private void maybeShowExtraKeysPanelsHint() {
        if (mTermuxTerminalExtraKeys == null) return;
        if (mTermuxTerminalExtraKeys.getExtraKeysPanelCount() <= 1) return;

        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null || terminalToolbarViewPager.getVisibility() != View.VISIBLE) return;

        SharedPreferences preferences = getSharedPreferences(PREFS_UI_HINTS, MODE_PRIVATE);
        if (preferences.getBoolean(PREF_EXTRA_KEYS_PANELS_HINT_SHOWN, false)) return;
        preferences.edit().putBoolean(PREF_EXTRA_KEYS_PANELS_HINT_SHOWN, true).apply();

        Logger.showToast(this, getString(R.string.msg_extra_keys_panels_hint), true);
    }

    public void toggleTerminalToolbar() {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        final boolean showNow = mPreferences.toogleShowTerminalToolbar();
        Logger.showToast(this, (showNow ? getString(R.string.msg_enabling_terminal_toolbar) : getString(R.string.msg_disabling_terminal_toolbar)), true);
        // The user made the choice manually, so it should be respected even if the
        // `hide-extra-keys-when-soft-keyboard-hidden` property would hide the toolbar, until the soft
        // keyboard visibility changes again.
        mIsTerminalToolbarVisibilitySetManually = true;
        setTerminalToolbarVisibility(showNow);
    }

    private void setTerminalToolbarVisibility(boolean visible) {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        if ((terminalToolbarViewPager.getVisibility() == View.VISIBLE) == visible) return;

        terminalToolbarViewPager.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible && isTerminalToolbarTextInputViewSelected()) {
            // Focus the text input view if just revealed.
            findViewById(R.id.terminal_toolbar_text_input).requestFocus();
        }
        updateExtraKeysPanelIndicator(false);
    }

    /**
     * Update whether the terminal toolbar is visible based on the soft keyboard visibility, if the
     * `hide-extra-keys-when-soft-keyboard-hidden` property is enabled, so that the rows occupied by
     * the extra keys are given back to the terminal while the soft keyboard is hidden, like when the
     * terminal is being read.
     *
     * The soft keyboard visibility can only be checked when the layout is updated, so this must be
     * called from an {@link android.view.ViewTreeObserver.OnGlobalLayoutListener}, and needs to be
     * called when the properties are reloaded so that a change of the property takes effect
     * immediately even if the layout does not change afterwards.
     */
    public void updateTerminalToolbarVisibilityForSoftKeyboardVisibility() {
        if (mIsInvalidState || mProperties == null || mPreferences == null) return;

        boolean hideWhenSoftKeyboardIsHidden = mProperties.shouldHideExtraKeysWhenSoftKeyboardIsHidden();

        // The soft keyboard visibility cannot be checked on android 7 and below, so it is treated as hidden there.
        Boolean softKeyboardVisible = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            softKeyboardVisible = KeyboardUtils.isSoftKeyboardVisible(this) ? Boolean.TRUE : Boolean.FALSE;
            updateImePassthroughForSoftKeyboardVisibility(softKeyboardVisible);
        }

        Boolean isSoftKeyboardVisible = null;
        if (hideWhenSoftKeyboardIsHidden) isSoftKeyboardVisible = softKeyboardVisible;

        if (!Objects.equals(isSoftKeyboardVisible, mIsSoftKeyboardVisibleForToolbar)) {
            // The soft keyboard visibility changed, so the user should have to toggle the toolbar again
            // if they want it shown while the soft keyboard is hidden.
            mIsSoftKeyboardVisibleForToolbar = isSoftKeyboardVisible;
            mIsTerminalToolbarVisibilitySetManually = false;
        }

        boolean isTerminalToolbarVisible = mPreferences.shouldShowTerminalToolbar();
        if (isTerminalToolbarVisible && hideWhenSoftKeyboardIsHidden && !mIsTerminalToolbarVisibilitySetManually &&
            Boolean.FALSE.equals(isSoftKeyboardVisible)) {
            Logger.logDebug(LOG_TAG, "Hiding terminal toolbar since the soft keyboard is hidden");
            isTerminalToolbarVisible = false;
        }

        setTerminalToolbarVisibility(isTerminalToolbarVisible);
    }

    private void saveTerminalToolbarTextInput(Bundle savedInstanceState) {
        if (savedInstanceState == null) return;

        final EditText textInputView = findViewById(R.id.terminal_toolbar_text_input);
        if (textInputView != null) {
            String textInput = textInputView.getText().toString();
            if (!textInput.isEmpty()) savedInstanceState.putString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT, textInput);
        }
    }



    private void setSettingsButtonView() {
        ImageButton settingsButton = findViewById(R.id.settings_button);
        settingsButton.setOnClickListener(v
            -> mShellCommandHost.runTerminalMenuAction(TerminalMenuAction.SETTINGS));

        ImageButton paletteButton = findViewById(R.id.palette_button);
        if (paletteButton != null) {
            paletteButton.setOnClickListener(v -> {
                getDrawer().closeDrawers();
                showCommandPalette();
            });
        }
    }

    private void setNewSessionButtonView() {
        View newSessionButton = findViewById(R.id.new_session_button);
        newSessionButton.setOnClickListener(v -> mShellCommandHost.addNewSession());
        newSessionButton.setOnLongClickListener(v -> {
            // The drawer is closed first, like the other buttons of the header, so that the dialog is not shown
            // over a drawer that stays open after the session was created.
            getDrawer().closeDrawers();
            mShellCommandHost.addNamedSession();
            return true;
        });
    }

    private void setToggleKeyboardView() {
        findViewById(R.id.toggle_keyboard_button).setOnClickListener(v -> {
            mShellCommandHost.toggleSoftKeyboard();
            getDrawer().closeDrawers();
        });

        findViewById(R.id.toggle_keyboard_button).setOnLongClickListener(v -> {
            toggleTerminalToolbar();
            return true;
        });
    }





    @SuppressLint({"RtlHardcoded", "MissingSuperCall"})
    @Override
    public void onBackPressed() {
        if (isTerminalSearchBarVisible()) {
            hideTerminalSearch();
        } else if (getDrawer().isDrawerOpen(Gravity.LEFT)) {
            getDrawer().closeDrawers();
        } else {
            finishActivityIfNotFinishing();
        }
    }

    public void finishActivityIfNotFinishing() {
        // prevent duplicate calls to finish() if called from multiple places
        if (!TermuxActivity.this.isFinishing()) {
            finish();
        }
    }

    /** Show a toast and dismiss the last one if still visible. */
    public void showToast(String text, boolean longDuration) {
        if (text == null || text.isEmpty()) return;
        if (mLastToast != null) mLastToast.cancel();
        mLastToast = Toast.makeText(TermuxActivity.this, text, longDuration ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT);
        mLastToast.setGravity(Gravity.TOP, 0, 0);
        mLastToast.show();
    }




    private void showKillSessionDialog(TerminalSession session) {
        if (session == null) return;

        int foreground = ColorResolver.getSessionColor(session, ColorResolver.THEME_FOREGROUND);
        int background = TerminalDialogStyles.getBackgroundColor(null, foreground, session);
        int accent = TerminalDialogStyles.getAccentColor(null, foreground, session);

        TextView message = TerminalDialogStyles.createTextView(this, foreground, 15, false, false);
        message.setText(R.string.title_confirm_kill_process);
        int padding = TerminalDialogStyles.dialogPaddingPx(this);
        message.setPadding(padding, TerminalDialogStyles.dp(this, 4), padding, 0);

        TerminalDialogBuilder.Style style = new TerminalDialogBuilder.Style(foreground, background, accent,
            TerminalDialogStyles.DIALOG_CORNER_DP, 1, 15, false);
        // The dialog does not exist before it is shown, so the confirm button reaches it through this holder.
        final Dialog[] dialogHolder = new Dialog[1];
        TerminalDialogBuilder builder = TerminalDialogBuilder.create(this, style)
            .setContent(message)
            .setOnDismissListener(this::restoreTerminalFocusAfterDialog);
        builder.addButton(getString(android.R.string.no), null);
        builder.addButton(getString(android.R.string.yes), () -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            session.finishIfRunning();
        });
        dialogHolder[0] = builder.show();
    }

    /** Return the focus and the input method to the terminal after a terminal dialog closes. */
    private void restoreTerminalFocusAfterDialog() {
        TerminalView terminalView = getTerminalView();
        if (terminalView == null) return;
        terminalView.requestFocus();
        KeyboardUtils.hideSoftKeyboard(this, terminalView);
    }

    private void onResetTerminalSession(TerminalSession session) {
        if (session != null) {
            session.reset();
            showToast(getResources().getString(R.string.msg_terminal_reset), true);

            if (mTermuxTerminalSessionActivityClient != null)
                mTermuxTerminalSessionActivityClient.onResetTerminalSession();
        }
    }

    @Override
    public void showStylingDialog() {
        Intent stylingIntent = new Intent();
        stylingIntent.setClassName(TermuxConstants.TERMUX_STYLING_PACKAGE_NAME, TermuxConstants.TERMUX_STYLING_APP.TERMUX_STYLING_ACTIVITY_NAME);
        try {
            startActivity(stylingIntent);
        } catch (ActivityNotFoundException | IllegalArgumentException e) {
            // The startActivity() call is not documented to throw IllegalArgumentException.
            // However, crash reporting shows that it sometimes does, so catch it here.
            // This is an app level installation guide for the styling app, which the ui spec keeps on
            // the app theme together with the installer and system confirmations instead of the terminal dialog.
            new MaterialAlertDialogBuilder(this).setMessage(getString(R.string.error_styling_not_installed))
                .setPositiveButton(R.string.action_styling_install,
                    (dialog, which) -> ActivityUtils.startActivity(this, new Intent(Intent.ACTION_VIEW, Uri.parse(TermuxConstants.TERMUX_STYLING_FDROID_PACKAGE_URL))))
                .setNegativeButton(android.R.string.cancel, null).show();
        }
    }

    @Override
    public void toggleKeepScreenOn() {
        if (mTerminalView.getKeepScreenOn()) {
            mTerminalView.setKeepScreenOn(false);
            mPreferences.setKeepScreenOn(false);
        } else {
            mTerminalView.setKeepScreenOn(true);
            mPreferences.setKeepScreenOn(true);
        }
    }



    /**
     * For processes to access primary external storage (/sdcard, /storage/emulated/0, ~/storage/shared),
     * termux needs to be granted legacy WRITE_EXTERNAL_STORAGE or MANAGE_EXTERNAL_STORAGE permissions
     * if targeting targetSdkVersion 30 (android 11) and running on sdk 30 (android 11) and higher.
     */
    public void requestStoragePermission(boolean isPermissionCallback) {
        new Thread() {
            @Override
            public void run() {
                // Do not ask for permission again
                int requestCode = isPermissionCallback ? -1 : PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION;

                // If permission is granted, then also setup storage symlinks.
                if(PermissionUtils.checkAndRequestLegacyOrManageExternalStoragePermission(
                    TermuxActivity.this, requestCode, !isPermissionCallback)) {
                    if (isPermissionCallback)
                        Logger.logInfoAndShowToast(TermuxActivity.this, LOG_TAG,
                            getString(com.termux.shared.R.string.msg_storage_permission_granted_on_request));

                    TermuxInstaller.setupStorageSymlinks(TermuxActivity.this);
                } else {
                    if (isPermissionCallback)
                        Logger.logInfoAndShowToast(TermuxActivity.this, LOG_TAG,
                            getString(com.termux.shared.R.string.msg_storage_permission_not_granted_on_request));
                }
            }
        }.start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Logger.logVerbose(LOG_TAG, "onActivityResult: requestCode: " + requestCode + ", resultCode: "  + resultCode + ", data: "  + IntentUtils.getIntentString(data));
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Logger.logVerbose(LOG_TAG, "onRequestPermissionsResult: requestCode: " + requestCode + ", permissions: "  + Arrays.toString(permissions) + ", grantResults: "  + Arrays.toString(grantResults));
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true);
        }
    }



    public int getNavBarHeight() {
        return mNavBarHeight;
    }

    public TermuxActivityRootView getTermuxActivityRootView() {
        return mTermuxActivityRootView;
    }

    public View getTermuxActivityBottomSpaceView() {
        return mTermuxActivityBottomSpaceView;
    }

    /** The text color applied to the extra keys view buttons and the terminal toolbar text input view. */
    private int mExtraKeysTextColor = ExtraKeysView.DEFAULT_BUTTON_TEXT_COLOR;
    /**
     * The dots that show which extra keys panel is shown, or {@code null} if the layout has no indicator. The
     * view is decoration only, the panels themselves are created by {@link TerminalToolbarViewPager}.
     */
    @Nullable
    private ExtraKeysPanelIndicatorView mExtraKeysPanelIndicator;

    /** Get the {@link ExtraKeysView} of each extra keys panel that is currently created, if any. */
    public List<ExtraKeysView> getExtraKeysViews() {
        return mExtraKeysViews;
    }

    public TermuxTerminalExtraKeys getTermuxTerminalExtraKeys() {
        return mTermuxTerminalExtraKeys;
    }

    /**
     * Add a {@link ExtraKeysView} panel to {@link #mExtraKeysViews} and set its colors. Must be called
     * before the caller reloads the extra keys view, since the colors are applied to the buttons when
     * they are created in {@link ExtraKeysView#reload(com.termux.shared.termux.extrakeys.ExtraKeysInfo, float)}.
     */
    public void addExtraKeysView(ExtraKeysView extraKeysView) {
        mExtraKeysViews.add(extraKeysView);
        setExtraKeysViewColors(extraKeysView);
    }

    /** Remove a {@link ExtraKeysView} panel from {@link #mExtraKeysViews}, like when the pager destroys it. */
    public void removeExtraKeysView(ExtraKeysView extraKeysView) {
        mExtraKeysViews.remove(extraKeysView);
    }

    /**
     * Update the colors of the extra keys view buttons from the termux color scheme and the
     * `extra-keys-*` properties and recreate the buttons so that the new colors are applied.
     *
     * This should be called whenever the colors of the termux color scheme set by Termux:Styling in
     * the `colors.properties` file or the `extra-keys-*` properties in `termux.properties` may have
     * changed.
     */
    public void updateExtraKeysViewColors() {
        for (ExtraKeysView extraKeysView : mExtraKeysViews) {
            setExtraKeysViewColors(extraKeysView);

            // The colors are applied to the buttons when they are created, so they must be recreated.
            extraKeysView.reload(extraKeysView.getExtraKeysInfo(), getTerminalToolbarDefaultHeight());
        }
    }

    /**
     * Set the colors of the extra keys view buttons from the termux color scheme, like the one set
     * by Termux:Styling in the `colors.properties` file, and the `extra-keys-*` properties in
     * `termux.properties`, which take precedence and are not overwritten by Termux:Styling.
     */
    private void setExtraKeysViewColors(@NonNull ExtraKeysView extraKeysView) {
        TerminalColorScheme colorScheme = TerminalColors.COLOR_SCHEME;

        int textColor = getExtraKeysColor(mProperties.getExtraKeysForeground(),
            TermuxPropertyConstants.KEY_EXTRA_KEYS_FOREGROUND, colorScheme.getExtraKeysForegroundColor());
        int activeTextColor = getExtraKeysColor(mProperties.getExtraKeysActiveForeground(),
            TermuxPropertyConstants.KEY_EXTRA_KEYS_ACTIVE_FOREGROUND, colorScheme.getExtraKeysActiveForegroundColor());
        int backgroundColor = getExtraKeysColor(mProperties.getExtraKeysBackground(),
            TermuxPropertyConstants.KEY_EXTRA_KEYS_BACKGROUND, colorScheme.getExtraKeysBackgroundColor());
        int activeBackgroundColor = getExtraKeysColor(mProperties.getExtraKeysActiveBackground(),
            TermuxPropertyConstants.KEY_EXTRA_KEYS_ACTIVE_BACKGROUND, colorScheme.getExtraKeysActiveBackgroundColor());
        int tileBackgroundColor = getExtraKeysColor(mProperties.getExtraKeysTileBackground(),
            TermuxPropertyConstants.KEY_EXTRA_KEYS_TILE_BACKGROUND_COLOR, colorScheme.getExtraKeysTileBackgroundColor());
        int tileActiveBackgroundColor = getExtraKeysColor(mProperties.getExtraKeysTileActiveBackground(),
            TermuxPropertyConstants.KEY_EXTRA_KEYS_TILE_ACTIVE_BACKGROUND_COLOR, colorScheme.getExtraKeysTileActiveBackgroundColor());

        // The text color is also used by the terminal toolbar text input view, whose text color is
        // hardcoded to white in the layout and would not be visible if the toolbar background is light.
        mExtraKeysTextColor = textColor;

        // The panel indicator uses the colors of the extra keys text, so that it follows the color scheme and the
        // `extra-keys-foreground` and `extra-keys-active-foreground` properties like the buttons do.
        if (mExtraKeysPanelIndicator != null)
            mExtraKeysPanelIndicator.setColors(textColor, activeTextColor);

        extraKeysView.setButtonColors(textColor, activeTextColor, backgroundColor, activeBackgroundColor);
        extraKeysView.setButtonTileColors(tileBackgroundColor, tileActiveBackgroundColor);

        // The extra keys view is hosted in the terminal toolbar view pager, which also contains the
        // text input view, and its background is hardcoded to black in the layout, which would show
        // through around the extra keys buttons, so it must be updated as well to match the colors.
        View terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager != null)
            terminalToolbarViewPager.setBackgroundColor(backgroundColor);

        // The extra keys view background is set as well since its background defined by the
        // `buttonBarStyle` may be drawn over the parent view pager background.
        extraKeysView.setBackgroundColor(backgroundColor);

        EditText textInputView = findViewById(R.id.terminal_toolbar_text_input);
        if (textInputView != null)
            setTerminalToolbarTextInputViewColors(textInputView);
    }

    /**
     * Set the colors of the terminal toolbar text input view, which shows the text being entered
     * with the keyboard, to the same colors as the extra keys view buttons, so that its text is
     * visible regardless of the toolbar background color. It is called when the view is created by
     * {@link TerminalToolbarViewPager} as well, since the view may not exist when the colors are
     * otherwise updated.
     */
    public void setTerminalToolbarTextInputViewColors(@NonNull EditText textInputView) {
        textInputView.setTextColor(mExtraKeysTextColor);
        textInputView.setHighlightColor(ColorResolver.scaleAlpha(mExtraKeysTextColor, 0.20f));
    }

    /**
     * Get the color defined by {@code value} for the {@code propertyName} property, otherwise the
     * {@code fallbackColor} if the property is not set or its value is invalid.
     */
    private int getExtraKeysColor(@Nullable String value, @NonNull String propertyName, int fallbackColor) {
        return ColorResolver.resolve(value, fallbackColor, propertyName);
    }

    public DrawerLayout getDrawer() {
        return (DrawerLayout) findViewById(R.id.drawer_layout);
    }


    public ViewPager getTerminalToolbarViewPager() {
        return (ViewPager) findViewById(R.id.terminal_toolbar_view_pager);
    }

    public float getTerminalToolbarDefaultHeight() {
        return mTerminalToolbarDefaultHeight;
    }

    public boolean isTerminalViewSelected() {
        return getTerminalToolbarViewPager().getCurrentItem() < mTermuxTerminalExtraKeys.getExtraKeysPanelCount();
    }

    public boolean isTerminalToolbarTextInputViewSelected() {
        return getTerminalToolbarViewPager().getCurrentItem() == mTermuxTerminalExtraKeys.getExtraKeysPanelCount();
    }


    public void termuxSessionListNotifyUpdated() {
        DrawerExtension extension = drawerExtension();
        if (extension != null) extension.notifySessionsChanged();
    }

    public boolean isVisible() {
        return mIsVisible;
    }

    public boolean isOnResumeAfterOnCreate() {
        return mIsOnResumeAfterOnCreate;
    }

    public boolean isActivityRecreated() {
        return mIsActivityRecreated;
    }



    public TermuxService getTermuxService() {
        return mTermuxService;
    }

    public TerminalView getTerminalView() {
        return mTerminalView;
    }

    public TermuxTerminalViewClient getTermuxTerminalViewClient() {
        return mTermuxTerminalViewClient;
    }

    public TermuxTerminalSessionActivityClient getTermuxTerminalSessionClient() {
        return mTermuxTerminalSessionActivityClient;
    }

    /**
     * @return The host of the window level actions, which the command palette, the drawer buttons and the
     *         keyboard navigation share, or {@code null} before the activity is created.
     */
    @Nullable
    public ShellCommandHost getShellCommandHost() {
        return mShellCommandHost;
    }

    /** @return The navigation bindings, which the sessions list and the command palette share. */
    @NonNull
    public NavigationKeymap getNavigationKeymap() {
        return mKeyboardNavigation != null ? mKeyboardNavigation.getKeymap() : NavigationKeymap.defaults();
    }


    @Nullable
    public TerminalSession getCurrentSession() {
        if (mTerminalView != null)
            return mTerminalView.getCurrentSession();
        else
            return null;
    }

    public TermuxAppSharedPreferences getPreferences() {
        return mPreferences;
    }

    public TermuxAppSharedProperties getProperties() {
        return mProperties;
    }




    public static void updateTermuxActivityStyling(Context context, boolean recreateActivity) {
        // Make sure that terminal styling is always applied.
        Intent stylingIntent = new Intent(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        stylingIntent.putExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, recreateActivity);
        context.sendBroadcast(stylingIntent);
    }

    private void registerTermuxActivityBroadcastReceiver() {
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH);
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS);

        registerReceiver(mTermuxActivityBroadcastReceiver, intentFilter);
        mIsBroadcastReceiverRegistered = true;
    }

    private void unregisterTermuxActivityBroadcastReceiver() {
        if (!mIsBroadcastReceiverRegistered) return;
        mIsBroadcastReceiverRegistered = false;
        try {
            unregisterReceiver(mTermuxActivityBroadcastReceiver);
        } catch (Exception e) {
            // The receiver was already unregistered by the system.
        }
    }

    private void fixTermuxActivityBroadcastReceiverIntent(Intent intent) {
        if (intent == null) return;

        String extraReloadStyle = intent.getStringExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
        if ("storage".equals(extraReloadStyle)) {
            intent.removeExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
            intent.setAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS);
        }
    }

    class TermuxActivityBroadcastReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;

            // The settings activities change the termux properties while this activity is stopped, since
            // they are launched in front of it, and the styling cannot be reloaded while the activity is
            // not visible, so the reload is applied in onStart() instead of being lost.
            if (!mIsVisible) {
                fixTermuxActivityBroadcastReceiverIntent(intent);

                if (TERMUX_ACTIVITY.ACTION_RELOAD_STYLE.equals(intent.getAction())) {
                    Logger.logDebug(LOG_TAG, "Received intent to reload styling while not visible");
                    mReloadActivityStylingOnStart = true;
                    mRecreateActivityOnStart = mRecreateActivityOnStart ||
                        intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true);
                }

                return;
            }

            fixTermuxActivityBroadcastReceiverIntent(intent);

            switch (intent.getAction()) {
                case TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH:
                    Logger.logDebug(LOG_TAG, "Received intent to notify app crash");
                    TermuxCrashUtils.notifyAppCrashFromCrashLogFile(context, LOG_TAG);
                    return;
                case TERMUX_ACTIVITY.ACTION_RELOAD_STYLE:
                    Logger.logDebug(LOG_TAG, "Received intent to reload styling");
                    reloadActivityStyling(intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true));
                    return;
                case TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS:
                    Logger.logDebug(LOG_TAG, "Received intent to request storage permissions");
                    requestStoragePermission(false);
                    return;
                default:
            }
        }
    }

    private void reloadActivityStyling(boolean recreateActivity) {
        if (mProperties != null) {
            boolean extraKeysPanelsChanged = reloadProperties();

            if (extraKeysPanelsChanged) {
                // The views of the extra keys are created from the panels, so they must be recreated, which
                // also applies the new colors and the all caps setting to them.
                recreateTerminalToolbarViewPagerPages();
            } else {
                for (ExtraKeysView extraKeysView : mExtraKeysViews) {
                    extraKeysView.setButtonTextAllCaps(mProperties.shouldExtraKeysTextBeAllCaps());
                    extraKeysView.setShowPopupHints(mProperties.shouldExtraKeysPopupHintsBeShown());
                    extraKeysView.setShowTileBackground(mProperties.shouldExtraKeysTileBackgroundBeShown());
                    setExtraKeysViewColors(extraKeysView);
                    extraKeysView.reload(extraKeysView.getExtraKeysInfo(), mTerminalToolbarDefaultHeight);
                }
            }

            // Update NightMode.APP_NIGHT_MODE, since the `night-mode` property may be set to
            // `color-scheme`, in which case it depends on the termux color scheme.
            if (recreateActivity) {
                TermuxThemeUtils.setAppNightMode(mProperties.getNightMode());
            } else {
                // Applying the night mode locally recreates the activity if the mode actually
                // changed, so that a change of the `night-mode` property takes effect immediately.
                setActivityTheme();
            }
        }

        setMargins();
        setTerminalPadding();
        setTerminalToolbarHeight();

        // Reload the `terminal-menu-*` and `selection-toolbar-items` properties.

        // Update the terminal toolbar visibility in case the `hide-extra-keys-when-soft-keyboard-hidden`
        // property was changed or disabled while the soft keyboard was hidden, since the layout may not
        // change afterwards, like if the toolbar is hidden by this or if the terminal view does not change.
        updateTerminalToolbarVisibilityForSoftKeyboardVisibility();

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this);

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onReloadActivityStyling();

        for (TermuxTerminalViewClient viewClient : mPanes.getViewClients()) {
            if (viewClient != null) viewClient.onReloadActivityStyling();
        }

        // To change the activity and drawer theme, activity needs to be recreated.
        // It will destroy the activity, including all stored variables and views, and onCreate()
        // will be called again. Extra keys input text, terminal sessions and transcripts will be preserved.
        if (recreateActivity) {
            Logger.logDebug(LOG_TAG, "Recreating activity");
            TermuxActivity.this.recreate();
        }
    }



    public static void startTermuxActivity(@NonNull final Context context) {
        ActivityUtils.startActivity(context, newInstance(context));
    }

    public static Intent newInstance(@NonNull final Context context) {
        Intent intent = new Intent(context, TermuxActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

}
