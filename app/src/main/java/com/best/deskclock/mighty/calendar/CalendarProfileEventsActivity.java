// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.databinding.CalendarEventItemBinding;
import com.best.deskclock.databinding.CalendarProfileEventsActivityBinding;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;
import com.best.deskclock.uicomponents.toast.CustomToast;

import java.util.ArrayList;
import java.util.List;

/**
 * Lists the events of one calendar profile within its lookahead window, each with its own on/off switch.
 */
public final class CalendarProfileEventsActivity extends CollapsingToolbarBaseActivity {

    private static final String EXTRA_PROFILE_ID = "extra_profile_id";
    private static final String EXTRA_HISTORY = "extra_history";

    private CalendarProfileEventsActivityBinding mBinding;
    private EventAdapter mAdapter;
    private long mProfileId;
    /** Shows the profile's history instead of its upcoming alarms. */
    private boolean mHistory;
    private String mTitle = "";

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mReload = this::reload;

    /** Updates the Wi-Fi line when the phone's Wi-Fi is turned on or off or connects. */
    private final android.content.BroadcastReceiver mWifiReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context context, android.content.Intent intent) {
            mHandler.removeCallbacks(mReload);
            mHandler.postDelayed(mReload, 300);
        }
    };

    private static android.content.IntentFilter wifiFilter() {
        final android.content.IntentFilter filter = new android.content.IntentFilter(
            android.net.wifi.WifiManager.WIFI_STATE_CHANGED_ACTION);
        filter.addAction(android.net.wifi.WifiManager.NETWORK_STATE_CHANGED_ACTION);
        return filter;
    }
    private final ContentObserver mObserver = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            mHandler.removeCallbacks(mReload);
            mHandler.postDelayed(mReload, 300);
        }
    };

    /** Space between the History bubble and the navigation bar. */
    private static final int BUBBLE_MARGIN_DP = 24;

    private int mListBottomPadding = -1;

    private void applyNavigationBarInset(androidx.core.view.WindowInsetsCompat insets) {
        if (mBinding == null) {
            return;
        }
        final int bottom = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()
            | androidx.core.view.WindowInsetsCompat.Type.mandatorySystemGestures()).bottom;
        final android.view.View history = mBinding.eventsHistoryButton;
        final ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) history.getLayoutParams();
        final int margin = Math.round(BUBBLE_MARGIN_DP * getResources().getDisplayMetrics().density) + bottom;
        if (params.bottomMargin != margin) {
            params.bottomMargin = margin;
            history.setLayoutParams(params);
        }
        if (mListBottomPadding < 0) {
            mListBottomPadding = mBinding.eventsList.getPaddingBottom();
        }
        mBinding.eventsList.setPadding(mBinding.eventsList.getPaddingLeft(), mBinding.eventsList.getPaddingTop(),
            mBinding.eventsList.getPaddingRight(), mListBottomPadding + bottom);
    }

    public static Intent createIntent(Context context, long profileId) {
        return new Intent(context, CalendarProfileEventsActivity.class).putExtra(EXTRA_PROFILE_ID, profileId);
    }

    /** Opens the profile's history: the alarm log filtered to this profile. */
    public static Intent createHistoryIntent(Context context, long profileId) {
        return createIntent(context, profileId).putExtra(EXTRA_HISTORY, true);
    }

    @Override
    protected String getActivityTitle() {
        return mTitle;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mProfileId = getIntent().getLongExtra(EXTRA_PROFILE_ID, CalendarProfile.INVALID_ID);
        mHistory = getIntent().getBooleanExtra(EXTRA_HISTORY, false);
        mBinding = CalendarProfileEventsActivityBinding.inflate(getLayoutInflater(), mBaseBinding.contentFrame, true);

        mAdapter = new EventAdapter();
        mBinding.eventsList.setLayoutManager(new LinearLayoutManager(this));
        mBinding.eventsList.setAdapter(mAdapter);

        // The History bubble floats at the bottom of the screen, above the list. The list itself
        // scrolls with the large title, so the bubble belongs to the screen, not to the list.
        final android.view.View history = mBinding.eventsHistoryButton;
        ((ViewGroup) history.getParent()).removeView(history);
        final androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams params =
            new androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, history.getLayoutParams().height);
        params.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL;
        params.bottomMargin = Math.round(BUBBLE_MARGIN_DP * getResources().getDisplayMetrics().density);
        mBaseBinding.coordinatorLayout.addView(history, params);
        // Keep the bubble and the end of the list clear of Android's navigation bar (buttons or
        // gesture line), which the app draws behind.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(history, (v, insets) -> {
            applyNavigationBarInset(insets);
            return insets;
        });
        history.post(() -> {
            final androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(history);
            if (insets != null) {
                applyNavigationBarInset(insets);
            }
        });
        if (mHistory) {
            mBinding.eventsHistoryButton.setVisibility(GONE);
        } else {
            addSettingsGear();
            mBinding.eventsHistoryButton.setOnClickListener(v ->
                startActivity(createHistoryIntent(this, mProfileId)));
        }
    }

    /**
     * Puts a gear on the same line as the large title, at its right end. It opens the profile's
     * settings and moves into the top bar together with the title when the list is scrolled.
     */
    private void addSettingsGear() {
        final com.google.android.material.appbar.CollapsingToolbarLayout collapsing = mBaseBinding.collapsingToolbar;
        final float density = getResources().getDisplayMetrics().density;
        final int size = Math.round(48 * density);

        final android.widget.ImageButton gear = new androidx.appcompat.widget.AppCompatImageButton(this);
        gear.setId(R.id.calendar_profile_settings_gear);
        gear.setImageResource(R.drawable.ic_settings);
        final android.util.TypedValue value = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true);
        gear.setBackgroundResource(value.resourceId);
        gear.setContentDescription(getString(R.string.calendar_alarm_edit_profile));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(gear, getString(R.string.calendar_alarm_edit_profile));
        gear.setOnClickListener(v -> startActivity(CalendarProfileEditActivity.createIntent(this, mProfileId)));

        // Line the gear up with the middle of the large title.
        final android.graphics.Paint paint = new android.graphics.Paint();
        paint.setTextSize(collapsing.getExpandedTitleTextSize());
        final android.graphics.Paint.FontMetrics metrics = paint.getFontMetrics();
        final float titleHeight = metrics.descent - metrics.ascent;
        // The font's ascent includes room for accents above capitals; the visible letters sit lower.
        final int expandedBottom = Math.round(collapsing.getExpandedTitleMarginBottom() + titleHeight / 2f
            - size / 2f - metrics.descent / 2f - 2 * density);
        // In the collapsed bar the gear sits in the middle of the toolbar instead.
        final int collapsedBottom = Math.round((mBaseBinding.actionBar.getLayoutParams().height - size) / 2f);

        final com.google.android.material.appbar.CollapsingToolbarLayout.LayoutParams params =
            new com.google.android.material.appbar.CollapsingToolbarLayout.LayoutParams(size, size,
                android.view.Gravity.BOTTOM | android.view.Gravity.END);
        params.setCollapseMode(com.google.android.material.appbar.CollapsingToolbarLayout.LayoutParams.COLLAPSE_MODE_OFF);
        params.setMarginEnd(Math.round(12 * density));
        params.bottomMargin = expandedBottom;
        collapsing.addView(gear, params);
        // Keep the title clear of the gear.
        collapsing.setExpandedTitleMarginEnd(Math.round(72 * density));
        // Also in the collapsed bar, where a long title would otherwise run under it.
        final androidx.appcompat.widget.Toolbar toolbar = mBaseBinding.actionBar;
        toolbar.setContentInsetsRelative(toolbar.getContentInsetStart(), Math.round(64 * density));

        mBaseBinding.appBar.addOnOffsetChangedListener((appBar, offset) -> {
            final int range = appBar.getTotalScrollRange();
            final float collapsed = range == 0 ? 0f : -offset / (float) range;
            gear.setTranslationY(collapsed * (expandedBottom - collapsedBottom));
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        getContentResolver().registerContentObserver(CalendarProfile.CONTENT_URI, true, mObserver);
        getContentResolver().registerContentObserver(CalendarAlarmEvent.CONTENT_URI, true, mObserver);
        getContentResolver().registerContentObserver(
            com.best.deskclock.provider.EventLogStore.CONTENT_URI, true, mObserver);
        androidx.core.content.ContextCompat.registerReceiver(this, mWifiReceiver, wifiFilter(),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
        final Context appContext = getApplicationContext();
        final long profileId = mProfileId;
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            // Also fetch the latest changes others made (shared calendars). When they arrive, the
            // calendar change check updates the list.
            final com.best.deskclock.provider.CalendarProfile profile =
                com.best.deskclock.provider.CalendarProfile.getProfile(appContext.getContentResolver(), profileId);
            if (profile != null) {
                DeviceCalendars.requestSync(appContext, profile.calendarId);
            }
            CalendarAlarmSync.syncProfile(appContext, profileId);
        });
    }

    @Override
    protected void onStop() {
        getContentResolver().unregisterContentObserver(mObserver);
        this.unregisterReceiver(mWifiReceiver);
        mHandler.removeCallbacks(mReload);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        mBinding = null;
        super.onDestroy();
    }

    private void reload() {
        final Context appContext = getApplicationContext();
        final long profileId = mProfileId;
        AppExecutors.getDiskIO().execute(() -> {
            final CalendarProfile profile = CalendarProfile.getProfile(appContext.getContentResolver(), profileId);
            final List<Object> events = new ArrayList<>();
            // The profile's history: the alarm log filtered to this profile.
            final List<CalendarAlarmLog.Entry> history = CalendarAlarmLog.getEntries(appContext, profileId);
            final int keepDays = CalendarAlarmLog.getKeepDays(appContext);
            final CalendarWifiGate.Status wifiStatus = CalendarWifiGate.status(appContext, profile, false);
            if (profile != null) {
                final long now = System.currentTimeMillis();
                final java.util.Set<String> ownKeys = new java.util.HashSet<>();
                for (CalendarAlarmEvent event : CalendarAlarmEvent.getEventsForProfile(
                    appContext.getContentResolver(), profileId)) {
                    ownKeys.add(event.eventKey);
                    if (event.isUpcoming(now)) {
                        events.add(event);
                    }
                }
                // Events this profile matches, but a profile higher in the list rings for.
                events.addAll(eventsOfOtherProfiles(appContext, profile, ownKeys, now));
                events.sort((a, b) -> Long.compare(eventOf(a).begin, eventOf(b).begin));
            }
            // Where each event takes place, for example the meeting room of an Outlook meeting.
            final java.util.List<Long> eventIds = new ArrayList<>();
            for (Object item : events) {
                eventIds.add(eventOf(item).eventId);
            }
            final java.util.Map<Long, String> locations = DeviceCalendars.getEventLocations(appContext, eventIds);

            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null) {
                    return;
                }
                if (profile == null) {
                    // The profile was deleted from the editor.
                    finish();
                    return;
                }
                final String name = profile.name.isEmpty() ? profile.calendarName : profile.name;
                mTitle = mHistory ? getString(R.string.alarm_log_history) : name;
                mBaseBinding.collapsingToolbar.setTitle(mTitle);
                if (mHistory) {
                    // Says which profile this history belongs to.
                    mBinding.eventsSubtitle.setText(getString(R.string.alarm_log_history_title,
                        name, CalendarAlarmLog.describeDays(this, keepDays)));
                    mAdapter.setItems(history, profile);
                    mBinding.eventsEmpty.setText(R.string.alarm_log_history_empty);
                    mBinding.eventsEmpty.setVisibility(history.isEmpty() ? VISIBLE : GONE);
                    return;
                }
                mBinding.eventsSubtitle.setText(getString(CalendarProfileFilters.hasMoreThanTitle(profile)
                        ? R.string.calendar_alarm_events_subtitle_filters : R.string.calendar_alarm_events_subtitle,
                    profile.calendarName.isEmpty() ? profile.accountName : profile.calendarName,
                    CalendarProfileFilters.describe(this, profile)));
                final String wifi = CalendarWifiGate.describe(this, wifiStatus);
                CalendarWifiGate.showStatus(mBinding.eventsWifi, wifiStatus, wifi);
                mBinding.eventsHistoryButton.setText(getResources().getQuantityString(
                    R.plurals.alarm_log_history_button, history.size(), history.size()));
                setHistoryButtonEnabled(!history.isEmpty());
                mAdapter.setLocations(locations);
                mAdapter.setItems(events, profile);
                mBinding.eventsEmpty.setText(getString(R.string.calendar_alarm_no_events,
                    CalendarProfile.clampLookaheadDays(profile.lookaheadDays)));
                mBinding.eventsEmpty.setVisibility(events.isEmpty() ? VISIBLE : GONE);
            });
        });
    }

    /** An event the profile matches, while a profile higher up in the list rings for it. */
    record OtherProfileEvent(CalendarAlarmEvent event, String profileName) {
    }

    private static CalendarAlarmEvent eventOf(Object item) {
        return item instanceof OtherProfileEvent other ? other.event() : (CalendarAlarmEvent) item;
    }

    /**
     * @return the upcoming events that match the profile but ring with another profile, because
     * that one is higher in the list. Shown grayed out, so the profile doesn't look broken.
     */
    static List<OtherProfileEvent> eventsOfOtherProfiles(Context context, CalendarProfile profile,
                                                         java.util.Set<String> ownKeys, long now) {
        final List<OtherProfileEvent> result = new ArrayList<>();
        if (!profile.enabled || profile.calendarId < 0 || !DeviceCalendars.hasPermission(context)) {
            return result;
        }
        final android.content.ContentResolver cr = context.getContentResolver();
        final java.util.Map<Long, String> names = new java.util.HashMap<>();
        for (CalendarProfile other : CalendarProfile.getProfiles(cr)) {
            names.put(other.id, other.name.isEmpty() ? other.calendarName : other.name);
        }
        final java.util.Map<String, String> ringsWith = new java.util.HashMap<>();
        for (CalendarAlarmEvent row : CalendarAlarmEvent.getAllEvents(cr)) {
            if (row.profileId != profile.id && !row.isTest() && names.containsKey(row.profileId)) {
                ringsWith.put(row.eventKey, names.get(row.profileId));
            }
        }
        if (ringsWith.isEmpty()) {
            return result;
        }
        final long until = now + java.util.concurrent.TimeUnit.DAYS.toMillis(
            CalendarProfile.clampLookaheadDays(profile.lookaheadDays));
        final List<DeviceCalendars.EventInstance> instances = DeviceCalendars.getEventInstances(
            context, profile.calendarId, now, until, profile.allDayMinutes);
        if (instances == null) {
            return result;
        }
        final CalendarProfile.EventFilter filter = profile.compileFilter();
        for (DeviceCalendars.EventInstance instance : instances) {
            final String key = CalendarAlarmEvent.buildKey(instance.eventId, instance.begin);
            final String owner = ringsWith.get(key);
            if (owner == null || ownKeys.contains(key) || instance.begin <= now
                || !Boolean.TRUE.equals(DeviceCalendars.matches(context, filter, instance))
                || CalendarAlarmSync.isSkipped(profile, instance)) {
                continue;
            }
            final CalendarAlarmEvent event = new CalendarAlarmEvent(profile.id, instance.eventId,
                instance.begin, instance.title);
            event.end = instance.end;
            result.add(new OtherProfileEvent(event, owner));
        }
        return result;
    }

    private void setEventEnabled(CalendarAlarmEvent event, boolean enabled) {
        final Context appContext = getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> CalendarAlarmSync.setEventEnabled(appContext, event.id, enabled));
    }

    /**
     * Opens the calendar entry of the event in the device's calendar app.
     */
    static void openInCalendar(Context context, CalendarAlarmEvent event) {
        final Intent intent = new Intent(Intent.ACTION_VIEW)
            .setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin);
        try {
            context.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            CustomToast.showLong(context, context.getString(R.string.calendar_alarm_no_calendar_app));
        }
    }

    private static boolean isSameDay(long a, long b) {
        final java.util.Calendar first = java.util.Calendar.getInstance();
        first.setTimeInMillis(a);
        final java.util.Calendar second = java.util.Calendar.getInstance();
        second.setTimeInMillis(b);
        return first.get(java.util.Calendar.YEAR) == second.get(java.util.Calendar.YEAR)
            && first.get(java.util.Calendar.DAY_OF_YEAR) == second.get(java.util.Calendar.DAY_OF_YEAR);
    }

    /**
     * The upcoming alarms, or in the history screen what happened to the profile's alarms,
     * newest first.
     */
    private final class EventAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private static final int TYPE_EVENT = 0;
        private static final int TYPE_HISTORY = 1;

        private final List<Object> mItems = new ArrayList<>();
        private CalendarProfile mProfile = new CalendarProfile();
        private java.util.Map<Long, String> mLocations = java.util.Collections.emptyMap();

        void setLocations(java.util.Map<Long, String> locations) {
            mLocations = locations;
        }

        @android.annotation.SuppressLint("NotifyDataSetChanged")
        void setItems(List<?> items, CalendarProfile profile) {
            mItems.clear();
            mItems.addAll(items);
            mProfile = profile;
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            final Object item = mItems.get(position);
            return item instanceof CalendarAlarmEvent || item instanceof OtherProfileEvent ? TYPE_EVENT : TYPE_HISTORY;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            final CalendarEventItemBinding binding = CalendarEventItemBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
            return viewType == TYPE_EVENT ? new EventViewHolder(binding) : new HistoryViewHolder(binding);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            final Object item = mItems.get(position);
            if (holder instanceof EventViewHolder eventHolder && item instanceof OtherProfileEvent other) {
                eventHolder.bindOther(other);
                eventHolder.bindLocation(mLocations.get(other.event().eventId));
            } else if (holder instanceof EventViewHolder eventHolder) {
                eventHolder.bind((CalendarAlarmEvent) item, mProfile);
                eventHolder.bindLocation(mLocations.get(((CalendarAlarmEvent) item).eventId));
            } else {
                ((HistoryViewHolder) holder).bind((CalendarAlarmLog.Entry) item);
            }
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }
    }

    /**
     * Grays the History bubble out while the profile has no entries. The bubble floats over the
     * list, so its disabled colors are opaque rather than the theme's see-through ones.
     */
    private void setHistoryButtonEnabled(boolean enabled) {
        final com.google.android.material.button.MaterialButton button = mBinding.eventsHistoryButton;
        if (mHistoryButtonColors == null) {
            mHistoryButtonColors = new android.content.res.ColorStateList[]{
                button.getBackgroundTintList(), button.getTextColors(), button.getIconTint()};
        }
        button.setEnabled(enabled);
        if (enabled) {
            button.setBackgroundTintList(mHistoryButtonColors[0]);
            button.setTextColor(mHistoryButtonColors[1]);
            button.setIconTint(mHistoryButtonColors[2]);
            return;
        }
        final int background = com.google.android.material.color.MaterialColors.getColor(button,
            com.google.android.material.R.attr.colorSurfaceContainerHighest);
        final int content = androidx.core.graphics.ColorUtils.setAlphaComponent(
            com.google.android.material.color.MaterialColors.getColor(button,
                com.google.android.material.R.attr.colorOnSurface), 0x80);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(background));
        button.setTextColor(content);
        button.setIconTint(android.content.res.ColorStateList.valueOf(content));
    }

    private android.content.res.ColorStateList[] mHistoryButtonColors;

    /** One entry of the history, in the same card as an upcoming alarm, without a switch. */
    private static final class HistoryViewHolder extends RecyclerView.ViewHolder {

        private final CalendarEventItemBinding mItem;

        HistoryViewHolder(CalendarEventItemBinding binding) {
            super(binding.getRoot());
            mItem = binding;
        }

        void bind(CalendarAlarmLog.Entry entry) {
            final Context context = itemView.getContext();
            mItem.eventTime.setText(DateFormat.getTimeFormat(context).format(new java.util.Date(entry.time)));
            mItem.eventTime.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 28);
            mItem.eventTitle.setText(CalendarAlarmLog.title(context, entry));
            mItem.eventDate.setText(CalendarAlarmLog.describeLine(context, entry, java.util.Collections.emptyMap(), false));
            final int color = com.google.android.material.color.MaterialColors.getColor(mItem.eventDate,
                CalendarAlarmLog.isProblem(entry) ? androidx.appcompat.R.attr.colorError
                    : com.google.android.material.R.attr.colorOnSurfaceVariant);
            mItem.eventDate.setTextColor(color);
            mItem.eventSwitch.setVisibility(GONE);
            mItem.eventLocation.setVisibility(GONE);
            if (CalendarLogEventOpener.canOpen(entry)) {
                // Opens the calendar entry of that occurrence, whatever happened to the alarm.
                itemView.setOnClickListener(v -> CalendarLogEventOpener.open(context, entry));
            } else {
                itemView.setOnClickListener(null);
                itemView.setClickable(false);
            }
        }
    }

    private final class EventViewHolder extends RecyclerView.ViewHolder {

        private final CalendarEventItemBinding mItem;

        EventViewHolder(CalendarEventItemBinding binding) {
            super(binding.getRoot());
            mItem = binding;
        }

        /** Shows where the event takes place, for example the meeting room, or hides the line. */
        void bindLocation(String location) {
            if (location == null || location.isEmpty()) {
                mItem.eventLocation.setVisibility(GONE);
                return;
            }
            mItem.eventLocation.setText(location);
            mItem.eventLocation.setContentDescription(
                itemView.getContext().getString(R.string.calendar_alarm_location_description, location));
            mItem.eventLocation.setVisibility(android.view.View.VISIBLE);
        }

        /** An event that rings with a profile higher up in the list: shown, but grayed out. */
        void bindOther(OtherProfileEvent other) {
            final Context context = itemView.getContext();
            final CalendarAlarmEvent event = other.event();
            mItem.eventTime.setText(DateFormat.getTimeFormat(context).format(new java.util.Date(event.begin)));
            mItem.eventTime.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 36);
            mItem.eventTitle.setText(event.title);
            final String date = DateUtils.formatDateTime(context, event.begin,
                DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY
                    | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
            mItem.eventDate.setText(date + " · "
                + context.getString(R.string.calendar_alarm_rings_with_other_profile, other.profileName()));
            mItem.eventSwitch.setOnCheckedChangeListener(null);
            mItem.eventSwitch.setVisibility(android.view.View.INVISIBLE);
            itemView.setAlpha(0.6f);
            itemView.setOnClickListener(v -> openInCalendar(context, event));
        }

        void bind(CalendarAlarmEvent event, CalendarProfile profile) {
            final Context context = itemView.getContext();
            // Off until a set time: alarms after the pause look and work as usual.
            final boolean inPause = profile.isPaused() && event.begin < profile.offUntil;
            final boolean profileEnabled = profile.enabled || (profile.isPaused() && !inPause);
            mItem.eventSwitch.setVisibility(android.view.View.VISIBLE);

            // Events that ring at their end show when they start and end, for example 07:00–09:00.
            // The end follows the calendar, also after snoozing extended the event.
            final java.text.DateFormat timeFormat = DateFormat.getTimeFormat(context);
            final boolean showsEnd = event.end > event.begin && (event.endAlarmId >= 0
                || CalendarAlarmSync.ringsAtEnd(profile, event, System.currentTimeMillis()));
            mItem.eventTime.setText(showsEnd
                ? timeFormat.format(new java.util.Date(event.begin)) + "-" + timeFormat.format(new java.util.Date(event.end))
                : timeFormat.format(new java.util.Date(event.begin)));
            mItem.eventTime.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, showsEnd ? 28 : 36);
            mItem.eventTitle.setText(event.title);

            final String date = DateUtils.formatDateTime(context, event.begin,
                DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY
                    | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
            final boolean consumed = event.userEnabled && event.isDismissed();
            String dateText = consumed
                ? date + " · " + context.getString(R.string.calendar_alarm_event_dismissed)
                : context.getString(R.string.calendar_alarm_next, date);
            final long now = System.currentTimeMillis();
            final boolean atEnd = CalendarAlarmSync.ringsAtEnd(profile, event, now);
            if (event.isRunningWithEndAlarm(now)) {
                // Already started: only the alarm at the end is left.
                dateText = date + " · " + context.getString(R.string.calendar_alarm_running_rings_at_end,
                    DateFormat.getTimeFormat(context).format(new java.util.Date(
                        CalendarAlarmSync.alarmTimeFor(event.end, now))));
            } else if (!consumed && (profile.offsetEnabled || atEnd) && event.alarmId != CalendarAlarmEvent.ALARM_CONSUMED) {
                // With an offset, the alarm rings before the event time shown on the left.
                final long ringTime = CalendarAlarmSync.ringTimeFor(profile, event.begin, now);
                final boolean atStart = profile.ringsEarlyAndAtStart();
                final int text = atEnd
                    ? (atStart ? R.string.calendar_alarm_rings_at_start_and_end : R.string.calendar_alarm_rings_at_and_end)
                    : (atStart ? R.string.calendar_alarm_rings_at_and_start : R.string.calendar_alarm_rings_at);
                dateText += " · " + context.getString(text,
                    DateFormat.getTimeFormat(context).format(new java.util.Date(ringTime)));
            }
            if (showsEnd && !isSameDay(event.begin, event.end)) {
                // The time on the left only shows the hour, so say on which day the event ends.
                dateText += " · " + context.getString(R.string.calendar_alarm_ends_on,
                    DateUtils.formatDateTime(context, event.end, DateUtils.FORMAT_SHOW_WEEKDAY
                        | DateUtils.FORMAT_ABBREV_WEEKDAY | DateUtils.FORMAT_SHOW_DATE
                        | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_TIME));
            }
            if (inPause) {
                dateText += " · " + context.getString(R.string.calendar_pause_profile_off_until,
                    CalendarProfilePause.formatEnd(context, profile.offUntil));
            }
            mItem.eventDate.setText(dateText);

            mItem.eventSwitch.setOnCheckedChangeListener(null);
            mItem.eventSwitch.setChecked(event.userEnabled && !consumed);
            mItem.eventSwitch.setEnabled(profileEnabled);
            mItem.eventSwitch.setOnCheckedChangeListener((button, checked) -> setEventEnabled(event, checked));

            itemView.setAlpha(profileEnabled && event.userEnabled && !consumed ? 1f : 0.6f);
            itemView.setOnClickListener(v -> openInCalendar(context, event));
        }
    }
}
