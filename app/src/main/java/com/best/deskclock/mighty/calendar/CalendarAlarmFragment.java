// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static android.view.View.GONE;
import static android.view.View.INVISIBLE;
import static android.view.View.VISIBLE;
import static com.best.deskclock.uidata.UiDataModel.Tab.CALENDAR_ALARM;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.Typeface;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.CalendarContract;
import android.text.format.DateUtils;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import android.widget.PopupWindow;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.DeskClockFragment;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.databinding.CalendarAlarmFragmentBinding;
import com.best.deskclock.databinding.CalendarProfileItemBinding;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.settings.PermissionsManagementActivity;
import com.best.deskclock.settings.SettingsActivity;
import com.best.deskclock.uicomponents.toast.CustomToast;

import com.best.deskclock.utils.LogUtils;
import com.google.android.material.color.MaterialColors;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The Calendar Alarm tab: lists the calendar profiles. Each profile turns matching calendar
 * events into fullscreen alarms.
 */
public final class CalendarAlarmFragment extends DeskClockFragment {

    private CalendarAlarmFragmentBinding mBinding;
    private ProfileAdapter mAdapter;
    /** Moves profiles by their drag handle. */
    private ItemTouchHelper mDragHelper;
    /** While a profile is dragged, reloads wait, so the list doesn't jump under the finger. */
    private boolean mDragging;
    private boolean mReloadAfterDrag;
    /** The Clone / Test / Share bubbles of a long-pressed profile, while they are shown. */
    private PopupWindow mActionBubbles;
    /** Share profile and Import profile (#115). */
    private final ProfileShareUi mShare = new ProfileShareUi(this);

    /** The "Turn off until..." picker, while open. */
    private CalendarPauseSheet mPauseSheet;

    @VisibleForTesting
    CalendarPauseSheet getPauseSheet() {
        return mPauseSheet != null && mPauseSheet.getDialog().isShowing() ? mPauseSheet : null;
    }

    /** The Clone / Test / Share bubbles, for screenshots. */
    @VisibleForTesting
    PopupWindow getActionBubbles() {
        return mActionBubbles;
    }

    @VisibleForTesting
    boolean isShowingProfileActions() {
        return mActionBubbles != null && mActionBubbles.isShowing();
    }

    /** @return whether a profile is being dragged by its handle */
    @VisibleForTesting
    boolean isDraggingProfile() {
        return mDragging;
    }

    private final Handler mHandler = new Handler(Looper.getMainLooper());

    private final ContentObserver mObserver = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            // Sync writes many rows at once; reload once they are done.
            mHandler.removeCallbacks(mReload);
            mHandler.postDelayed(mReload, 300);
        }
    };

    private final Runnable mReload = this::reload;

    private static final long SCAN_RELOAD_MS = 30_000;
    private long mLastScanReload;

    /** Updates the Wi-Fi line when the phone's Wi-Fi is turned on or off, connects or scanned. */
    private final BroadcastReceiver mWifiReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Scan results come every half minute or so while the screen is on: reload for them
            // at most every 30 seconds, for a change of the Wi-Fi state right away.
            final long now = SystemClock.elapsedRealtime();
            if (WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(intent.getAction())) {
                if (now - mLastScanReload < SCAN_RELOAD_MS) {
                    return;
                }
                mLastScanReload = now;
            }
            mHandler.removeCallbacks(mReload);
            mHandler.postDelayed(mReload, 300);
        }
    };

    private static IntentFilter wifiFilter() {
        final IntentFilter filter = new IntentFilter(
            WifiManager.WIFI_STATE_CHANGED_ACTION);
        filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        filter.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        return filter;
    }

    private final ActivityResultLauncher<String> mPermissionLauncher = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) {
                syncAndReload();
                CalendarAlarmWorker.ensureScheduled(requireContext());
            } else if (getContext() != null) {
                CustomToast.showLong(requireContext(), getString(R.string.calendar_alarm_permission_denied));
            }
            updatePermissionCard();
        });

    /**
     * The public no-arg constructor required by all fragments.
     */
    public CalendarAlarmFragment() {
        super(CALENDAR_ALARM);
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        mBinding = CalendarAlarmFragmentBinding.inflate(inflater, container, false);
        mShare.restoreState(savedInstanceState);

        mAdapter = new ProfileAdapter();
        mBinding.profilesList.setLayoutManager(new LinearLayoutManager(requireContext()));
        mBinding.profilesList.setAdapter(mAdapter);
        mDragHelper = new ItemTouchHelper(new DragCallback());
        mDragHelper.attachToRecyclerView(mBinding.profilesList);

        mBinding.permissionButton.setOnClickListener(v ->
            mPermissionLauncher.launch(Manifest.permission.READ_CALENDAR));

        return mBinding.getRoot();
    }

    @Override
    public void onStart() {
        super.onStart();
        requireContext().getContentResolver()
            .registerContentObserver(CalendarProfile.CONTENT_URI, true, mObserver);
        requireContext().getContentResolver()
            .registerContentObserver(CalendarAlarmEvent.CONTENT_URI, true, mObserver);
        CalendarWifi.registerSystemReceiver(requireContext(), mWifiReceiver, wifiFilter());
    }

    @Override
    public void onResume() {
        super.onResume();
        updatePermissionCard();
        syncAndReload();
        requestWifiScan();
    }

    /**
     * Asks for a fresh Wi-Fi scan while the list is open, so a profile's Wi-Fi line tells what an
     * alarm would do now, not what an old scan said. The results reload the list.
     */
    private void requestWifiScan() {
        final Context appContext = requireContext().getApplicationContext();
        if (!CalendarWifi.hasForegroundPermission(appContext)) {
            return;
        }
        AppExecutors.getDiskIO().execute(() -> {
            try {
                for (CalendarProfile profile : CalendarProfile.getProfiles(appContext.getContentResolver())) {
                    if (profile.wifiCheck || profile.vibrateWifi || profile.flashWifi) {
                        final WifiManager wifi =
                            appContext.getSystemService(WifiManager.class);
                        if (wifi != null && wifi.isWifiEnabled()) {
                            CalendarWifi.requestScan(wifi);
                        }
                        return;
                    }
                }
            } catch (RuntimeException e) {
                LogUtils.e("Could not ask for a Wi-Fi scan", e);
            }
        });
    }

    @Override
    public void onStop() {
        // The bubbles belong to the screen as it was; don't leave them over another app or tab.
        dismissActionBubbles();
        requireContext().getContentResolver().unregisterContentObserver(mObserver);
        requireContext().unregisterReceiver(mWifiReceiver);
        mHandler.removeCallbacks(mReload);
        super.onStop();
    }

    private void dismissActionBubbles() {
        if (mActionBubbles != null) {
            mActionBubbles.dismiss();
            mActionBubbles = null;
        }
        // The bubbles of a long press on +, too: they must not outlive the screen.
        if (mFabBubbles != null) {
            mFabBubbles.dismiss();
            mFabBubbles = null;
        }
    }

    @Override
    public void onDestroyView() {
        if (mPauseSheet != null) {
            mPauseSheet.getDialog().dismiss();
            mPauseSheet = null;
        }
        mBinding = null;
        super.onDestroyView();
    }

    private void updatePermissionCard() {
        if (mBinding != null) {
            mBinding.permissionCard.setVisibility(DeviceCalendars.hasPermission(requireContext()) ? GONE : VISIBLE);
            updateStatus();
        }
    }

    /**
     * Shows when the calendar was last read, and a hint if battery saving may delay the checks.
     */
    private void updateStatus() {
        if (mBinding == null || getContext() == null) {
            return;
        }
        final Context context = requireContext();
        final long lastCheck = CalendarAlarmStatus.getLastCheck(context);
        final StringBuilder status = new StringBuilder(lastCheck > 0
            ? getString(R.string.calendar_alarm_last_check, DateUtils.formatDateTime(context, lastCheck,
                DateUtils.isToday(lastCheck) ? DateUtils.FORMAT_SHOW_TIME
                    : DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH))
            : getString(R.string.calendar_alarm_never_checked));
        final boolean batteryOptimized = CalendarAlarmStatus.isBatteryOptimized(context);
        if (batteryOptimized) {
            status.append('\n').append(getString(R.string.calendar_alarm_battery_hint));
        }
        mBinding.statusText.setText(status);
        updateQuietTimeNote(context);
        mBinding.statusText.setClickable(batteryOptimized);
        mBinding.statusText.setOnClickListener(batteryOptimized ? v -> startActivity(
            new Intent(context, PermissionsManagementActivity.class)) : null);
    }

    /**
     * A red line while Settings > Quiet time is on, so no one forgets that alarms are off or
     * silent. Global off wins: while it is on, nothing rings.
     */
    private void updateQuietTimeNote(Context context) {
        final String text;
        if (GlobalMuteController.isOffActive(context)) {
            final long end = GlobalMuteController.getOffEndTime(context);
            text = end == GlobalMuteController.FOREVER ? getString(R.string.quiet_time_note_off_forever)
                : getString(R.string.quiet_time_note_off_until, CalendarProfilePause.formatEnd(context, end));
        } else if (GlobalMuteController.isActive(context)) {
            final long end = GlobalMuteController.getEndTime(context);
            text = end == GlobalMuteController.FOREVER ? getString(R.string.quiet_time_note_mute_forever)
                : getString(R.string.quiet_time_note_mute_until, CalendarProfilePause.formatEnd(context, end));
        } else {
            text = null;
        }
        mBinding.quietTimeNote.setVisibility(text == null ? GONE : VISIBLE);
        mBinding.quietTimeNote.setText(text);
        mBinding.quietTimeNote.setOnClickListener(text == null ? null : v -> startActivity(
            new Intent(context, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_OPEN_QUIET_TIME, true)));
    }

    /**
     * Settings > Quiet time changed from the "All" switch in the toolbar: shows the red line and
     * the grayed alarms at once.
     */
    public void onQuietTimeChanged() {
        if (mBinding == null || getContext() == null) {
            return;
        }
        updateStatus();
        reload();
    }

    /**
     * Shows the stored state right away, then checks the calendars and shows the result.
     */
    private void syncAndReload() {
        reload();
        final Context appContext = requireContext().getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            // Also fetch the latest changes others made (shared calendars).
            DeviceCalendars.requestSyncForProfiles(appContext);
            CalendarAlarmSync.syncAll(appContext, CalendarAlarmLog.TRIGGER_APP);
        });
    }

    private void reload() {
        if (getContext() == null) {
            return;
        }
        final Context appContext = requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final List<ProfileRow> rows = new ArrayList<>();
            final long now = System.currentTimeMillis();
            final List<DeviceCalendars.CalendarInfo> calendars = DeviceCalendars.hasPermission(appContext)
                ? DeviceCalendars.getCalendars(appContext) : null;
            // Global off (Settings > Quiet time): alarms before its end don't ring.
            final long globalOffEnd = GlobalMuteController.isOffActive(appContext)
                ? GlobalMuteController.getOffEndTime(appContext) : 0;
            for (CalendarProfile profile : CalendarProfile.getProfiles(appContext.getContentResolver())) {
                int count = 0;
                long next = -1;
                final List<CalendarAlarmEvent> events = CalendarAlarmEvent.getEventsForProfile(
                    appContext.getContentResolver(), profile.id);
                for (CalendarAlarmEvent event : events) {
                    // A switched off profile rings for nothing. One that is off until a set time
                    // shows what rings after that.
                    if ((profile.enabled || profile.isPaused()) && event.isUpcoming(now) && event.userEnabled
                        && !event.isDismissed()) {
                        // A running event shows when it rings at its end.
                        final long when = event.begin > now ? event.begin : event.end;
                        if ((profile.isPaused() && when < profile.offUntil) || when < globalOffEnd) {
                            continue;
                        }
                        count++;
                        if (next < 0 || when < next) {
                            next = when;
                        }
                    }
                }
                // Matching events that a profile higher in the list takes: the user should
                // change the title filter or move this profile up.
                int taken = 0;
                final LinkedHashSet<String> takenBy = new LinkedHashSet<>();
                if (profile.enabled) {
                    try {
                        final Set<String> ownKeys = new HashSet<>();
                        for (CalendarAlarmEvent event : CalendarAlarmEvent.getEventsForProfile(
                            appContext.getContentResolver(), profile.id)) {
                            ownKeys.add(event.eventKey);
                        }
                        for (CalendarProfileEventsActivity.OtherProfileEvent other
                            : CalendarProfileEventsActivity.eventsOfOtherProfiles(appContext, profile, ownKeys, now)) {
                            taken++;
                            takenBy.add(other.profileName());
                        }
                    } catch (RuntimeException e) {
                        LogUtils.e("Could not check overlapping profiles", e);
                    }
                }
                final CalendarFocus.Times focusNow = CalendarFocus.activeFor(appContext, profile.id);
                rows.add(new ProfileRow(profile, count, next, isCalendarMissing(profile, calendars),
                    CalendarWifiGate.status(appContext, profile, false), taken, String.join(", ", takenBy),
                    focusNow, focusNow != null ? null : CalendarFocus.nextFor(profile, events, now)));
            }
            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null) {
                    return;
                }
                if (mDragging) {
                    mReloadAfterDrag = true;
                    return;
                }
                mAdapter.setRows(rows);
                updateStatus();
                mBinding.emptyView.setVisibility(rows.isEmpty() ? VISIBLE : GONE);
            });
        });
    }

    private void openProfileEvents(CalendarProfile profile) {
        startActivity(CalendarProfileEventsActivity.createIntent(requireContext(), profile.id));
    }

    private void openProfileEditor(long profileId) {
        startActivity(CalendarProfileEditActivity.createIntent(requireContext(), profileId));
    }

    private void setProfileEnabled(CalendarProfile profile, boolean enabled) {
        final Context appContext = requireContext().getApplicationContext();
        final long profileId = profile.id;
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            // Change only the switch. The list's copy may be older than what the profile settings
            // or the calendar check saved since; saving that copy would undo their changes.
            final CalendarProfile current = CalendarProfile.getProfile(appContext.getContentResolver(), profileId);
            if (current == null) {
                return;
            }
            if (enabled) {
                // Switching a paused profile on ends the pause early.
                CalendarProfilePause.recordManualResume(appContext, current);
            }
            current.enabled = enabled;
            // A tap switches off until switched on again; only a long press sets an end.
            current.offUntil = 0;
            current.updateProfile(appContext.getContentResolver());
            if (!enabled) {
                // Its ringing and snoozed alarms stop now (#109).
                AlarmStateManager.dismissAllForProfileOff(appContext, profileId);
            }
            CalendarAlarmSync.syncProfile(appContext, profileId);
            CalendarAlarmWorker.ensureScheduled(appContext);
        });
    }

    @Override
    public void onFabClick() {
        openProfileEditor(CalendarProfile.INVALID_ID);
    }

    @Override
    public void onUpdateFab(@NonNull ImageView fab) {
        fab.setVisibility(VISIBLE);
        fab.setImageResource(R.drawable.ic_add);
        fab.setContentDescription(getString(R.string.calendar_alarm_add_profile));
        // Long press: a new event in the calendar app, or a new alarm series
        // built on the word board.
        fab.setOnLongClickListener(v -> {
            mFabBubbles = ProfileActionBubbles.show(v,
                R.string.series_bubble_event, R.drawable.ic_add, this::openNewCalendarEvent,
                R.string.series_bubble_series, R.drawable.ic_calendar_sync,
                () -> startActivity(AlarmSeriesActivity.createIntent(requireContext())),
                new ProfileActionBubbles.Bubble(R.string.profile_import, R.drawable.ic_file_open,
                    mShare::startImport));
            return true;
        });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        mShare.saveState(outState);
    }

    /** Share profile and Import profile, for tests and screenshots. */
    @VisibleForTesting
    ProfileShareUi getShare() {
        return mShare;
    }

    /** The bubbles of a long press on +, for screenshots. */
    private PopupWindow mFabBubbles;

    @VisibleForTesting
    PopupWindow getFabBubbles() {
        return mFabBubbles;
    }

    /** Opens the calendar app to create a new event. */
    private void openNewCalendarEvent() {
        final Intent insert = new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI);
        try {
            startActivity(insert);
        } catch (ActivityNotFoundException e) {
            CustomToast.showLong(requireContext(), getString(R.string.calendar_alarm_no_calendar_app));
        }
    }

    @Override
    public void onUpdateFabButtons(@NonNull ImageView left, @NonNull ImageView right) {
        left.setVisibility(INVISIBLE);
        right.setVisibility(INVISIBLE);
    }

    private record ProfileRow(CalendarProfile profile, int upcomingCount, long nextBegin, boolean calendarMissing,
                              CalendarWifiGate.Status wifiStatus, int takenCount, String takenBy,
                              CalendarFocus.Times focusNow, CalendarFocus.Times focusNext) {
    }

    /**
     * @return {@code true} if the profile's calendar was removed or now belongs to another account.
     */
    private static boolean isCalendarMissing(CalendarProfile profile, List<DeviceCalendars.CalendarInfo> calendars) {
        if (profile.calendarId < 0) {
            return true;
        }
        if (calendars == null || calendars.isEmpty()) {
            // Without access nothing can be said; the permission card covers that case.
            return false;
        }
        for (DeviceCalendars.CalendarInfo info : calendars) {
            if (info.id == profile.calendarId) {
                return !profile.accountName.isEmpty() && !profile.accountName.equals(info.accountName);
            }
        }
        return true;
    }

    /**
     * Drag a profile by its handle to change the order: when several profiles match an event,
     * the one higher up rings. Long press stays with Clone and Test.
     */
    private final class DragCallback extends ItemTouchHelper.Callback {

        @Override
        public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder holder) {
            return makeMovementFlags(ItemTouchHelper.UP
                | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean isLongPressDragEnabled() {
            // Only the handle starts a drag: a long press belongs to the Clone/Test bubbles.
            return false;
        }

        @Override
        public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder from,
                              @NonNull RecyclerView.ViewHolder to) {
            mAdapter.move(from.getBindingAdapterPosition(), to.getBindingAdapterPosition());
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
        }

        @Override
        public void onSelectedChanged(RecyclerView.ViewHolder holder, int actionState) {
            super.onSelectedChanged(holder, actionState);
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                mDragging = true;
                dismissActionBubbles();
                if (holder != null) {
                    holder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                }
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder holder) {
            super.clearView(recyclerView, holder);
            mDragging = false;
            saveOrder();
        }
    }

    /** Saves the order on screen and checks the calendar again, as another profile may now ring. */
    private void saveOrder() {
        final List<Long> ids = mAdapter.profileIds();
        final Context appContext = requireContext().getApplicationContext();
        mReloadAfterDrag = false;
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            CalendarAlarmSync.runExclusive(() -> CalendarProfile.saveOrder(appContext.getContentResolver(), ids));
            CalendarAlarmSync.syncAll(appContext);
            AppExecutors.getMainThread().post(this::reload);
        });
    }

    private final class ProfileAdapter extends RecyclerView.Adapter<ProfileViewHolder> {

        private final List<ProfileRow> mRows = new ArrayList<>();

        void move(int from, int to) {
            if (from < 0 || to < 0 || from >= mRows.size() || to >= mRows.size() || from == to) {
                return;
            }
            mRows.add(to, mRows.remove(from));
            notifyItemMoved(from, to);
        }

        List<Long> profileIds() {
            final List<Long> ids = new ArrayList<>();
            for (ProfileRow row : mRows) {
                ids.add(row.profile().id);
            }
            return ids;
        }

        @SuppressLint("NotifyDataSetChanged")
        void setRows(List<ProfileRow> rows) {
            mRows.clear();
            mRows.addAll(rows);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ProfileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ProfileViewHolder(CalendarProfileItemBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ProfileViewHolder holder, int position) {
            holder.bind(mRows.get(position));
        }

        @Override
        public int getItemCount() {
            return mRows.size();
        }
    }

    private final class ProfileViewHolder extends RecyclerView.ViewHolder {

        private final CalendarProfileItemBinding mItem;

        ProfileViewHolder(CalendarProfileItemBinding binding) {
            super(binding.getRoot());
            mItem = binding;
        }

        /**
         * The bell below the switch (#36): tap rings silently / with sound again, long press
         * opens "Silence until...". A switched-off profile shows it grayed out: off wins.
         */
        private void bindBell(CalendarProfile profile, Context context,
                boolean globalMuted) {
            // The profile's own silence; the tap and long press change only that.
            final boolean silent = profile.isSilent(System.currentTimeMillis());
            // Global mute (toolbar, Settings > Quiet time, widget) silences every profile, so
            // every bell shows crossed out while it is on.
            final boolean shownSilent = silent || globalMuted;
            mItem.profileBell.setImageResource(shownSilent ? R.drawable.ic_bell_off : R.drawable.ic_bell);
            mItem.profileBell.setImageTintList(ColorStateList.valueOf(
                MaterialColors.getColor(mItem.profileBell,
                    shownSilent ? androidx.appcompat.R.attr.colorPrimary
                        : com.google.android.material.R.attr.colorOnSurfaceVariant)));
            mItem.profileBell.setAlpha(profile.enabled || profile.isPaused() ? 1f : 0.38f);
            // Without a sound there is nothing to silence: a dark crossed-out bell that can't be
            // tapped.
            final boolean noSound = !silent && profile.hasNoSound();
            mItem.profileBell.setEnabled(!noSound);
            if (noSound) {
                mItem.profileBell.setImageResource(R.drawable.ic_bell_off);
                mItem.profileBell.setImageTintList(ColorStateList.valueOf(
                    MaterialColors.getColor(mItem.profileBell,
                        com.google.android.material.R.attr.colorOnSurface)));
                mItem.profileBell.setContentDescription(context.getString(R.string.calendar_silence_no_sound));
                // Removing the listeners last: setting one makes the view clickable again.
                mItem.profileBell.setOnClickListener(null);
                mItem.profileBell.setOnLongClickListener(null);
                mItem.profileBell.setClickable(false);
                mItem.profileBell.setLongClickable(false);
                mItem.profileSilent.setVisibility(GONE);
                return;
            }
            mItem.profileBell.setContentDescription(context.getString(silent
                ? R.string.calendar_silence_back_on : R.string.calendar_silence_bell));
            if (silent) {
                mItem.profileSilent.setText(profile.isSilentUntil()
                    ? context.getString(R.string.calendar_silence_until,
                        CalendarProfilePause.formatEnd(context, profile.silentUntil))
                    : context.getString(R.string.calendar_silence_forever));
                mItem.profileSilent.setVisibility(VISIBLE);
            } else if (globalMuted) {
                mItem.profileSilent.setText(R.string.calendar_silence_global);
                mItem.profileSilent.setVisibility(VISIBLE);
            } else {
                mItem.profileSilent.setVisibility(GONE);
            }
            final String name = CalendarAlarmLog.displayName(profile);
            mItem.profileBell.setOnClickListener(v -> {
                dismissActionBubbles();
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (silent) {
                    CalendarProfilePause.unsilence(context, profile.id);
                    CustomToast.show(context,
                        context.getString(R.string.calendar_silence_off, name));
                } else {
                    CalendarProfilePause.silence(context, profile.id, CalendarProfile.SILENT_FOREVER);
                    CustomToast.show(context,
                        context.getString(R.string.calendar_silence_on, name));
                }
            });
            mItem.profileBell.setOnLongClickListener(v -> {
                dismissActionBubbles();
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                mPauseSheet = CalendarPauseSheet.show(requireContext(), getChildFragmentManager(), profile, true);
                return true;
            });
        }

        @SuppressLint("ClickableViewAccessibility")
        void bind(ProfileRow row) {
            final CalendarProfile profile = row.profile();
            final Context context = itemView.getContext();

            mItem.profileName.setText(profile.name.isEmpty() ? profile.calendarName : profile.name);
            if (profile.isPaused()) {
                // Off until a set time: says when it is on again, the next alarm is the one after.
                mItem.profileEventCount.setText(context.getString(R.string.calendar_pause_off_until,
                    CalendarProfilePause.formatEnd(context, profile.offUntil)));
                mItem.profileEventCount.setTypeface(null, Typeface.BOLD);
                mItem.profileEventCount.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.ic_calendar_pause_small, 0, 0, 0);
            } else {
                mItem.profileEventCount.setText(context.getResources().getQuantityString(
                    R.plurals.calendar_alarm_event_count, row.upcomingCount(), row.upcomingCount(),
                    CalendarProfile.clampLookaheadDays(profile.lookaheadDays)));
                mItem.profileEventCount.setTypeface(null, Typeface.NORMAL);
                mItem.profileEventCount.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
            }

            if (row.nextBegin() > 0) {
                final String when = DateUtils.formatDateTime(context, row.nextBegin(),
                    DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY
                        | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH
                        | DateUtils.FORMAT_SHOW_TIME);
                mItem.profileNext.setText(context.getString(R.string.calendar_alarm_next, when));
            } else {
                mItem.profileNext.setText(R.string.calendar_alarm_no_next);
            }

            final StringBuilder source = new StringBuilder();
            if (row.calendarMissing()) {
                source.append(context.getString(R.string.calendar_alarm_calendar_missing));
            } else {
                source.append(profile.accountName);
                if (!profile.calendarName.isEmpty() && !profile.calendarName.equals(profile.accountName)) {
                    source.append(" · ").append(profile.calendarName);
                }
            }
            source.append(" · ").append(CalendarProfileFilters.describe(context, profile));
            mItem.profileCalendar.setText(source);

            final String wifi = CalendarWifiGate.describe(context, row.wifiStatus());
            CalendarWifiGate.showStatus(mItem.profileWifi, row.wifiStatus(), wifi);

            // #35: which alarms of this profile ring without sound near which Wi-Fi.
            final CalendarRingMode.CardLine quiet = CalendarRingMode.describe(context, profile, System.currentTimeMillis());
            if (quiet == null) {
                mItem.profileQuiet.setVisibility(GONE);
            } else {
                mItem.profileQuiet.setText(quiet.text);
                mItem.profileQuiet.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    quiet.vibrates ? R.drawable.ic_vibration : R.drawable.ic_flash, 0, 0, 0);
                mItem.profileQuiet.setVisibility(VISIBLE);
            }

            // #112: Focus runs now, or the next one, each with its begin and end.
            if (row.focusNow() != null) {
                mItem.profileFocus.setText(context.getString(R.string.focus_on_range,
                    DateUtils.formatDateRange(context, row.focusNow().begin(), row.focusNow().end(),
                        DateUtils.FORMAT_SHOW_TIME)));
                mItem.profileFocus.setVisibility(VISIBLE);
            } else if (row.focusNext() != null) {
                mItem.profileFocus.setText(context.getString(R.string.focus_next,
                    DateUtils.formatDateRange(context, row.focusNext().begin(), row.focusNext().end(),
                        DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY | DateUtils.FORMAT_SHOW_TIME)));
                mItem.profileFocus.setVisibility(VISIBLE);
            } else {
                mItem.profileFocus.setVisibility(GONE);
            }

            if (row.takenCount() > 0) {
                mItem.profileOverlap.setText(context.getResources().getQuantityString(
                    CalendarProfileFilters.hasMoreThanTitle(profile)
                        ? R.plurals.calendar_alarm_profile_overlap_filters : R.plurals.calendar_alarm_profile_overlap,
                    row.takenCount(), row.takenCount(), row.takenBy(),
                    CalendarProfileFilters.describe(context, profile)));
                mItem.profileOverlap.setVisibility(VISIBLE);
            } else {
                mItem.profileOverlap.setVisibility(GONE);
            }

            mItem.profileSwitch.setOnCheckedChangeListener(null);
            mItem.profileSwitch.setChecked(profile.enabled);
            mItem.profileSwitch.setOnCheckedChangeListener((button, checked) -> setProfileEnabled(profile, checked));
            // Long press on the switch only: turn off until a set time. The switch keeps this
            // touch, so the long press of the row (Clone/Test) doesn't open.
            mItem.profileSwitch.setOnLongClickListener(v -> {
                dismissActionBubbles();
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                mPauseSheet = CalendarPauseSheet.show(requireContext(), getChildFragmentManager(), profile);
                return true;
            });

            bindBell(profile, context, GlobalMuteController.isActive(context));

            mItem.getRoot().setOnClickListener(v -> openProfileEvents(profile));
            mItem.profileSettings.setOnClickListener(v -> openProfileEditor(profile.id));
            mItem.getRoot().setOnLongClickListener(v -> {
                dismissActionBubbles();
                mActionBubbles = ProfileActionBubbles.show(v,
                    0, 0, () -> startActivity(CalendarProfileEditActivity.createCloneIntent(context, profile.id)),
                    0, 0, () -> CalendarProfileTester.start(context, profile.id),
                    new ProfileActionBubbles.Bubble(R.string.profile_share, R.drawable.ic_share,
                        () -> mShare.share(profile)));
                return true;
            });

            // The order only matters with several profiles.
            mItem.profileDragHandle.setVisibility(mAdapter.getItemCount() > 1 ? VISIBLE : INVISIBLE);
            // Only a touch on the handle starts a drag. The handle keeps that touch to itself, so
            // holding it never opens the Clone/Test bubbles of the row. A long press anywhere else
            // on the row opens them and never starts a drag (long-press drag is turned off).
            mItem.profileDragHandle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    mDragHelper.startDrag(this);
                }
                return true;
            });

            // Grayed while the profile is off, and while the "All" switch (Global off) is off.
            final boolean allOff = GlobalMuteController.isOffActive(itemView.getContext());
            itemView.setAlpha(profile.enabled && !allOff ? 1f : 0.6f);
        }
    }
}
