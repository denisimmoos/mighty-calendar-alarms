// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.accounts.Account;
import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.CalendarContract;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.CustomTooltip;
import com.best.deskclock.utils.LogUtils;

import java.util.HashSet;
import java.util.Set;

/**
 * The round "Sync calendars now" button in the toolbar of the Calendar tab.
 * <p>
 * A tap asks Android to sync the calendars of the switched-on profiles right away and checks them
 * for alarms. While a sync of one of these calendars runs, the icon spins and the button can't be
 * tapped, also when the sync was started by Android, by the regular sync of this app or by another
 * app. Once the sync is over, the calendars are checked again, so the new events show up at once.
 */
public final class CalendarSyncButton {

    /** One turn of the icon. */
    private static final long TURN_MS = 1000L;
    /** A tap spins at least this long, so it is visible even if there is nothing to sync. */
    private static final long MIN_SPIN_MS = TURN_MS;
    /**
     * After a tap, a queued but not yet running sync also counts as running for this long. Syncs
     * that stay queued longer (for example without a connection) don't block the button.
     */
    @VisibleForTesting
    static final long PENDING_GRACE_MS = 60_000L;
    /** Looks again now and then, in case Android doesn't report the end of a sync. */
    private static final long POLL_MS = 2_000L;
    /** About 60 pictures a second while the icon turns. */
    private static final long FRAME_MS = 16L;

    private final Context mAppContext;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mRefresh = this::refresh;
    private ImageView mView;
    /** Uptime at which the current spin began, 0 while the icon stands still. */
    private long mSpinStart;
    /** The spin should end at the next upright position. */
    private boolean mStopAtTurnEnd;
    /**
     * Turns the icon frame by frame. Driven by hand instead of an animator, so it also spins
     * when the phone's animations are switched off or slowed down (developer options, battery
     * saver, or "Remove animations"); an animator would then jump to its end at once.
     */
    private final Runnable mTurn = new Runnable() {
        @Override
        public void run() {
            final ImageView view = mView;
            if (view == null || mSpinStart == 0) {
                return;
            }
            final long elapsed = SystemClock.uptimeMillis() - mSpinStart;
            if (mStopAtTurnEnd && elapsed / TURN_MS > mStopTurn) {
                // The turn in which the stop was asked for is complete: stand upright.
                stopTurning();
                return;
            }
            view.setRotation(360f * (elapsed % TURN_MS) / TURN_MS);
            view.postDelayed(this, FRAME_MS);
        }
    };
    /** The turn during which a stop was asked for. */
    private long mStopTurn;
    private Object mListenerHandle;
    private boolean mStarted;

    /** Uptime of the last tap, 0 if none. */
    private long mTapAt;
    /** The app's own calendar check after a tap is still running. */
    private boolean mCheckRunning;
    /** A sync was seen running, so the calendars are checked again once it ends. */
    private boolean mSawSync;
    private boolean mSpinning;

    public CalendarSyncButton(@NonNull Context context) {
        mAppContext = context.getApplicationContext();
    }

    /** Puts the button into the given toolbar item. */
    // A toolbar action view has no parent to inflate into; the menu item sets its size.
    @android.annotation.SuppressLint("InflateParams")
    public void attach(@NonNull MenuItem item, @NonNull LayoutInflater inflater) {
        final ImageView view = (ImageView) inflater.inflate(R.layout.calendar_sync_action, null, false);
        view.setOnClickListener(v -> onTap());
        view.setOnLongClickListener(v -> {
            CustomTooltip.showBelow(v, v.getContentDescription().toString());
            return true;
        });
        item.setActionView(view);
        if (mView != null) {
            mView.removeCallbacks(mTurn);
        }
        mView = view;
        if (mSpinStart != 0) {
            view.postDelayed(mTurn, FRAME_MS);
        }
        applyState(mSpinning);
    }

    /** Starts following the sync state, for example when the screen is shown. */
    public void start() {
        if (mStarted) {
            return;
        }
        mStarted = true;
        try {
            mListenerHandle = ContentResolver.addStatusChangeListener(
                ContentResolver.SYNC_OBSERVER_TYPE_ACTIVE | ContentResolver.SYNC_OBSERVER_TYPE_PENDING,
                which -> {
                    mHandler.removeCallbacks(mRefresh);
                    mHandler.postDelayed(mRefresh, 200);
                });
        } catch (RuntimeException e) {
            // Without the listener the button still works, it just doesn't show syncs of others.
            LogUtils.w("CalendarSyncButton: could not follow the sync state: " + e);
        }
        refresh();
    }

    /** Stops following the sync state, for example when the screen is hidden. */
    public void stop() {
        if (!mStarted) {
            return;
        }
        mStarted = false;
        if (mListenerHandle != null) {
            ContentResolver.removeStatusChangeListener(mListenerHandle);
            mListenerHandle = null;
        }
        mHandler.removeCallbacksAndMessages(null);
        // The end of a running check may have been among the removed messages: forget it, so
        // the button can't stay locked. The next start reads the state again.
        mCheckRunning = false;
        stopTurning();
    }

    private void stopTurning() {
        mSpinStart = 0;
        mStopAtTurnEnd = false;
        if (mView != null) {
            mView.removeCallbacks(mTurn);
            mView.setRotation(0f);
        }
    }

    private void onTap() {
        if (mSpinning) {
            return;
        }
        // A tap means the button is on screen: make sure its state is followed, so the spin
        // always ends.
        start();
        mTapAt = SystemClock.uptimeMillis();
        mCheckRunning = true;
        applyState(true);
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            try {
                DeviceCalendars.requestSyncForProfiles(mAppContext);
                CalendarAlarmSync.syncAll(mAppContext, CalendarAlarmLog.TRIGGER_MANUAL);
            } catch (RuntimeException e) {
                LogUtils.w("CalendarSyncButton: manual sync failed: " + e);
            } finally {
                mHandler.post(() -> {
                    mCheckRunning = false;
                    refresh();
                });
            }
        });
        // Show the queued sync once Android has registered it.
        mHandler.postDelayed(mRefresh, MIN_SPIN_MS);
    }

    /** Reads the sync state off the main thread and updates the button. */
    private void refresh() {
        mHandler.removeCallbacks(mRefresh);
        if (!mStarted) {
            return;
        }
        final long tapAt = mTapAt;
        com.best.deskclock.base.AppExecutors.getDiskIO().execute(() -> {
            final SyncState state = readState(mAppContext);
            mHandler.post(() -> onState(state, tapAt));
        });
    }

    private void onState(SyncState state, long tapAt) {
        if (!mStarted) {
            return;
        }
        final long now = SystemClock.uptimeMillis();
        final boolean spin = shouldSpin(state.active, state.pending, mCheckRunning, tapAt, now);
        if (state.active) {
            mSawSync = true;
        } else if (mSawSync) {
            // A sync just ended: check the calendars for the new events.
            mSawSync = false;
            CalendarAlarmSync.EXECUTOR.execute(() -> CalendarAlarmSync.syncAll(mAppContext, CalendarAlarmLog.TRIGGER_CHANGE));
        }
        applyState(spin);
        if (spin) {
            final long wait = tapAt > 0 && now - tapAt < MIN_SPIN_MS ? MIN_SPIN_MS - (now - tapAt) : POLL_MS;
            mHandler.postDelayed(mRefresh, wait);
        }
    }

    /**
     * Whether the button spins: while a sync runs, while the app checks the calendars after a tap,
     * for at least one turn after a tap, and while the sync asked for by a tap waits to start
     * (for at most {@link #PENDING_GRACE_MS}).
     */
    @VisibleForTesting
    static boolean shouldSpin(boolean active, boolean pending, boolean checkRunning, long tapAt, long now) {
        if (active || checkRunning) {
            return true;
        }
        if (tapAt <= 0) {
            return false;
        }
        final long sinceTap = now - tapAt;
        return sinceTap < MIN_SPIN_MS || (pending && sinceTap < PENDING_GRACE_MS);
    }

    private void applyState(boolean spin) {
        mSpinning = spin;
        final ImageView view = mView;
        if (view == null) {
            return;
        }
        view.setEnabled(!spin);
        view.setClickable(!spin);
        view.setContentDescription(view.getContext().getString(
            spin ? R.string.calendar_sync_running : R.string.calendar_sync_now));
        if (spin) {
            mStopAtTurnEnd = false;
            if (mSpinStart == 0) {
                mSpinStart = SystemClock.uptimeMillis();
                view.removeCallbacks(mTurn);
                view.postDelayed(mTurn, FRAME_MS);
            }
        } else if (mSpinStart != 0 && !mStopAtTurnEnd) {
            // Finish the current turn, so the icon stops upright.
            mStopAtTurnEnd = true;
            mStopTurn = (SystemClock.uptimeMillis() - mSpinStart) / TURN_MS;
        }
    }

    /** The sync state of the calendars of the switched-on profiles. */
    static final class SyncState {
        final boolean active;
        final boolean pending;

        SyncState(boolean active, boolean pending) {
            this.active = active;
            this.pending = pending;
        }
    }

    @VisibleForTesting
    static SyncState readState(Context context) {
        boolean active = false;
        boolean pending = false;
        try {
            for (Account account : profileAccounts(context)) {
                active |= ContentResolver.isSyncActive(account, CalendarContract.AUTHORITY);
                pending |= ContentResolver.isSyncPending(account, CalendarContract.AUTHORITY);
            }
        } catch (RuntimeException e) {
            LogUtils.w("CalendarSyncButton: could not read the sync state: " + e);
        }
        return new SyncState(active, pending);
    }

    /** The accounts of the calendars that switched-on profiles use, without local calendars. */
    private static Set<Account> profileAccounts(Context context) {
        final Set<Account> accounts = new HashSet<>();
        if (!DeviceCalendars.hasPermission(context)) {
            return accounts;
        }
        final Set<Long> calendarIds = new HashSet<>();
        for (CalendarProfile profile : CalendarProfile.getProfiles(context.getContentResolver())) {
            if (profile.enabled && profile.calendarId >= 0) {
                calendarIds.add(profile.calendarId);
            }
        }
        if (calendarIds.isEmpty()) {
            return accounts;
        }
        try (Cursor c = context.getContentResolver().query(CalendarContract.Calendars.CONTENT_URI,
            new String[]{CalendarContract.Calendars._ID, CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.ACCOUNT_TYPE}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                final String name = c.getString(1);
                final String type = c.getString(2);
                if (calendarIds.contains(c.getLong(0)) && !TextUtils.isEmpty(name) && !TextUtils.isEmpty(type)
                    && !CalendarContract.ACCOUNT_TYPE_LOCAL.equals(type)) {
                    accounts.add(new Account(name, type));
                }
            }
        }
        return accounts;
    }
}
