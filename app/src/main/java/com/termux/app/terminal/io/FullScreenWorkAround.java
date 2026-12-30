package com.termux.app.terminal.io;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import com.termux.app.TermuxActivity;

import java.util.IdentityHashMap;

/**
 * Work around for fullscreen mode in Termux to fix ExtraKeysView not being visible.
 * This class is derived from:
 * https://stackoverflow.com/questions/7417123/android-how-to-adjust-layout-in-full-screen-mode-when-softkeyboard-is-visible
 * and has some additional tweaks
 * ---
 * For more information, see https://issuetracker.google.com/issues/36911528
 */
public class FullScreenWorkAround {
    /** Main thread only; entries must be removed by {@link #release(TermuxActivity)}. */
    private static final IdentityHashMap<TermuxActivity, FullScreenWorkAround> ACTIVE =
        new IdentityHashMap<>();

    private final View mChildOfContent;
    private int mUsableHeightPrevious;
    private final ViewGroup.LayoutParams mViewGroupLayoutParams;
    private final ViewTreeObserver.OnGlobalLayoutListener mLayoutListener =
        this::possiblyResizeChildOfContent;

    private final int mNavBarHeight;


    /**
     * Register the layout listener of {@code activity} once, so that recreating the toolbar pager does not
     * add another listener to the first child of the content view.
     */
    public static void apply(TermuxActivity activity) {
        if (activity == null || ACTIVE.containsKey(activity)) return;

        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null || content.getChildCount() == 0) return;

        ACTIVE.put(activity, new FullScreenWorkAround(activity, content));
    }

    /** Remove the layout listener that {@link #apply(TermuxActivity)} added to the content child. */
    public static void release(TermuxActivity activity) {
        if (activity == null) return;
        FullScreenWorkAround workAround = ACTIVE.remove(activity);
        if (workAround != null) workAround.dispose();
    }

    private FullScreenWorkAround(TermuxActivity activity, ViewGroup content) {
        mChildOfContent = content.getChildAt(0);
        mViewGroupLayoutParams = mChildOfContent.getLayoutParams();
        mNavBarHeight = activity.getNavBarHeight();
        mChildOfContent.getViewTreeObserver().addOnGlobalLayoutListener(mLayoutListener);
    }

    private void dispose() {
        mChildOfContent.getViewTreeObserver().removeOnGlobalLayoutListener(mLayoutListener);
    }

    private void possiblyResizeChildOfContent() {
        int usableHeightNow = computeUsableHeight();
        if (usableHeightNow != mUsableHeightPrevious) {
            int usableHeightSansKeyboard = mChildOfContent.getRootView().getHeight();
            int heightDifference = usableHeightSansKeyboard - usableHeightNow;
            if (heightDifference > (usableHeightSansKeyboard / 4)) {
                // keyboard probably just became visible

                // ensures that usable layout space does not extend behind the
                // soft keyboard, causing the extra keys to not be visible
                mViewGroupLayoutParams.height = (usableHeightSansKeyboard - heightDifference) + getNavBarHeight();
            } else {
                // keyboard probably just became hidden
                mViewGroupLayoutParams.height = usableHeightSansKeyboard;
            }
            mChildOfContent.requestLayout();
            mUsableHeightPrevious = usableHeightNow;
        }
    }

    private int getNavBarHeight() {
        return mNavBarHeight;
    }

    private int computeUsableHeight() {
        Rect r = new Rect();
        mChildOfContent.getWindowVisibleDisplayFrame(r);
        return (r.bottom - r.top);
    }

}

