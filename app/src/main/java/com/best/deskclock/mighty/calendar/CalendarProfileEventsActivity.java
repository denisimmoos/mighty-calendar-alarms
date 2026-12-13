// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.databinding.CalendarEventItemBinding;
import com.best.deskclock.databinding.CalendarProfileEventsActivityBinding;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;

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
    /** All task lists, for the task list an alarm may have of its own. */
    private List<com.best.deskclock.mighty.tasklist.TaskLists.TaskList> mTaskLists = new ArrayList<>();
    /** The lists with regex coupling, to say which alarms they pop up at. */
    private com.best.deskclock.mighty.tasklist.TaskListCoupling.Matcher mCoupling =
        com.best.deskclock.mighty.tasklist.TaskListCoupling.Matcher.none();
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
        CalendarWifi.registerSystemReceiver(this, mWifiReceiver, wifiFilter());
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
            final List<com.best.deskclock.mighty.tasklist.TaskLists.TaskList> taskLists =
                com.best.deskclock.mighty.tasklist.TaskLists.getAll(appContext);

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
                mTaskLists = taskLists;
                mCoupling = new com.best.deskclock.mighty.tasklist.TaskListCoupling.Matcher(taskLists,
                    System.currentTimeMillis());
                mAdapter.setItems(events, profile);
                mBinding.eventsHint.setVisibility(events.isEmpty() ? GONE : VISIBLE);
                final int days = CalendarProfile.clampLookaheadDays(profile.lookaheadDays);
                mBinding.eventsEmpty.setText(getResources().getQuantityString(
                    R.plurals.calendar_alarm_no_events, days, days));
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
        final long until = now + profile.getLookaheadMillis();
        final List<DeviceCalendars.EventInstance> instances = DeviceCalendars.getEventInstances(
            context, profile.calendarId, now, until, profile.allDayMinutes);
        if (instances == null) {
            return result;
        }
        final CalendarProfile.EventFilter filter = profile.compileFilter();
        for (DeviceCalendars.EventInstance instance : instances) {
            final String key = instance.key;
            final String owner = ringsWith.get(key);
            if (owner == null || ownKeys.contains(key) || instance.begin <= now
                || !Boolean.TRUE.equals(DeviceCalendars.matches(context, filter, instance))
                || CalendarAlarmSync.isSkipped(profile, instance)) {
                continue;
            }
            final CalendarAlarmEvent event = new CalendarAlarmEvent(profile.id, instance.eventId,
                instance.begin, instance.title);
            event.eventKey = key;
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
        final boolean allDay = CalendarAlarmInfo.isAllDay(event);
        CalendarEventLinks.view(context, event.eventId,
            CalendarEventLinks.calendarBegin(event.eventKey, event.begin, allDay), event.end, allDay);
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
            mItem.eventTime.setVisibility(android.view.View.VISIBLE);
            mItem.eventTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16);
            mItem.eventTitle.setTypeface(null, android.graphics.Typeface.NORMAL);
            mItem.eventRing.setVisibility(GONE);
            mItem.eventProfile.setVisibility(GONE);
            mItem.eventDate.setCompoundDrawablesRelative(null, null, null, null);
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

        /**
         * Shows where the event takes place, for example the meeting rooms, or hides the line. A
         * place too long for the line scrolls slowly instead of being cut.
         */
        void bindLocation(String location) {
            if (location == null || location.isEmpty()) {
                mItem.eventLocation.setVisibility(GONE);
                return;
            }
            mItem.eventLocation.setText(location);
            mItem.eventLocation.setContentDescription(
                itemView.getContext().getString(R.string.calendar_alarm_location_description, location));
            mItem.eventLocation.setVisibility(android.view.View.VISIBLE);
            // Marquee only runs on a selected view, and only if the text does not fit.
            mItem.eventLocation.setSelected(true);
        }

        /** The same lines as the widget and the alarm screen: title, place, ring, event time, profile. */
        private void bindCommon(Context context, CalendarAlarmEvent event, long now) {
            mItem.eventTime.setVisibility(GONE);
            mItem.eventTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
            mItem.eventTitle.setTypeface(null, android.graphics.Typeface.BOLD);
            mItem.eventTitle.setText(event.title);
            mItem.eventDate.setText(CalendarAlarmInfo.eventTime(context, event, now));
            mItem.eventDate.setTextColor(com.google.android.material.color.MaterialColors.getColor(mItem.eventDate,
                com.google.android.material.R.attr.colorOnSurface));
            final android.graphics.drawable.Drawable icon = androidx.core.content.ContextCompat.getDrawable(
                context, R.drawable.ic_calendar_info_event);
            if (icon != null) {
                icon.mutate().setTint(com.google.android.material.color.MaterialColors.getColor(mItem.eventDate,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            }
            mItem.eventDate.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
            mItem.eventRing.setVisibility(android.view.View.VISIBLE);
        }

        /** An event that rings with a profile higher up in the list: shown, but grayed out. */
        void bindOther(OtherProfileEvent other) {
            final Context context = itemView.getContext();
            final CalendarAlarmEvent event = other.event();
            bindCommon(context, event, System.currentTimeMillis());
            mItem.eventRing.setText(context.getString(R.string.calendar_alarm_rings_with_other_profile, other.profileName()));
            mItem.eventProfile.setText(CalendarAlarmInfo.profileText(context, other.profileName()));
            mItem.eventProfile.setVisibility(android.view.View.VISIBLE);
            mItem.eventSwitch.setOnCheckedChangeListener(null);
            mItem.eventSwitch.setVisibility(android.view.View.INVISIBLE);
            itemView.setAlpha(0.6f);
            itemView.setOnClickListener(v -> openInCalendar(context, event));
            // It rings with the other profile: only that profile's task list counts for it.
            itemView.setOnLongClickListener(null);
            itemView.setLongClickable(false);
            mItem.eventTaskList.setVisibility(GONE);
        }

        void bind(CalendarAlarmEvent event, CalendarProfile profile) {
            final Context context = itemView.getContext();
            final long now = System.currentTimeMillis();
            // Off until a set time: alarms after the pause look and work as usual.
            final boolean inPause = profile.isPaused() && event.begin < profile.offUntil;
            final boolean profileEnabled = profile.enabled || (profile.isPaused() && !inPause);
            // Settings > Quiet time > Global off: no alarm rings before its end.
            final boolean inGlobalOff = GlobalMuteController.isOffActive(context)
                && event.begin < GlobalMuteController.getOffEndTime(context);
            mItem.eventSwitch.setVisibility(android.view.View.VISIBLE);
            bindCommon(context, event, now);

            final boolean consumed = event.userEnabled && event.isDismissed();
            String ring = consumed
                ? context.getString(R.string.calendar_alarm_event_dismissed)
                : CalendarAlarmInfo.ringText(context, profile, event, now);
            if (inPause) {
                ring += " · " + context.getString(R.string.calendar_pause_profile_off_until,
                    CalendarProfilePause.formatEnd(context, profile.offUntil));
            } else if (inGlobalOff) {
                final long end = GlobalMuteController.getOffEndTime(context);
                ring += " · " + (end == GlobalMuteController.FOREVER
                    ? context.getString(R.string.global_off_in_list_forever)
                    : context.getString(R.string.global_off_in_list, CalendarProfilePause.formatEnd(context, end)));
            }
            mItem.eventRing.setText(ring);
            // The profile's own list: the line would only repeat the profile (issue #6).
            mItem.eventProfile.setVisibility(GONE);

            mItem.eventSwitch.setOnCheckedChangeListener(null);
            mItem.eventSwitch.setChecked(event.userEnabled && !consumed);
            mItem.eventSwitch.setEnabled(profileEnabled);
            mItem.eventSwitch.setOnCheckedChangeListener((button, checked) -> setEventEnabled(event, checked));

            itemView.setAlpha(profileEnabled && event.userEnabled && !consumed && !inGlobalOff ? 1f : 0.6f);
            itemView.setOnClickListener(v -> openInCalendar(context, event));
            // Long press: a task list for this alarm alone.
            itemView.setOnLongClickListener(v -> {
                CalendarAlarmTaskList.pick(context, profile, event, mTaskLists);
                return true;
            });
            // Its own list, or a list by regex coupling (blue), or a regex that is overruled (red).
            final CalendarAlarmTaskList.Row taskList =
                CalendarAlarmTaskList.row(context, profile, event, mTaskLists, mCoupling, now);
            mItem.eventTaskList.setVisibility(taskList == null ? GONE : VISIBLE);
            if (taskList != null) {
                mItem.eventTaskList.setText(taskList.text());
                final int color = com.google.android.material.color.MaterialColors.getColor(mItem.eventTaskList,
                    switch (taskList.kind()) {
                        case REGEX -> androidx.appcompat.R.attr.colorPrimary;
                        case OVERRULED -> androidx.appcompat.R.attr.colorError;
                        default -> com.google.android.material.R.attr.colorOnSurface;
                    });
                mItem.eventTaskList.setTextColor(color);
                androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(mItem.eventTaskList,
                    android.content.res.ColorStateList.valueOf(taskList.kind() == CalendarAlarmTaskList.Row.Kind.PLAIN
                        ? com.google.android.material.color.MaterialColors.getColor(mItem.eventTaskList,
                            com.google.android.material.R.attr.colorOnSurfaceVariant)
                        : color));
            }
        }
    }
}
