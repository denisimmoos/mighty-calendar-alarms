// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.text.SpannableString;
import android.text.format.DateFormat;
import android.text.style.UnderlineSpan;
import android.util.AttributeSet;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarAlarmInfo;
import com.best.deskclock.mighty.calendar.CalendarAlarmRules;
import com.best.deskclock.mighty.calendar.CalendarEventExtender;
import com.best.deskclock.mighty.calendar.CalendarEventText;
import com.best.deskclock.mighty.calendar.DeviceCalendars;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.SdkUtils;

import java.util.Date;

/**
 * The calendar event on the alarm screen, the same way as the widget and the upcoming alarms of a
 * profile: place, when it rings, day and event time, profile. Read from the calendar when the
 * alarm rings, so later edits of the event are shown too. Descriptions are not shown.
 *
 * <p>Keeps "starts in …" up to date, shows the place after unlocking when the profile keeps it off
 * the lock screen, and opens the place in a maps app when tapped.</p>
 */
public final class CalendarInfoView extends LinearLayout {

    /** What the alarm screen does in reply. */
    public interface Listener {
        /** The phone was unlocked: the alarm title may be shown now. */
        void onUnlocked();

        /** A snooze extends the event; the hint below the snooze bubbles may be shown. */
        void onSnoozeExtendsEvent();
    }

    private TextView mLocation;
    private TextView mCountdown;
    private TextView mEventTime;
    private TextView mProfile;

    private Activity mActivity;
    private long mAlarmId;
    @Nullable
    private AlarmInstance mInstance;
    @Nullable
    private Listener mListener;

    private int mTextColor;
    private boolean mShadow;
    private float mShadowRadius;
    private int mShadowOffset;
    private int mShadowColor;

    private long mEventBegin;
    private String mRing = "";
    private boolean mReleased;

    /** Keeps "starts in …" up to date while the alarm screen is shown. */
    private final Runnable mCountdownUpdater = this::updateCountdown;

    private final BroadcastReceiver mUnlockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            unregisterUnlockReceiver();
            if (mListener != null) {
                mListener.onUnlocked();
            }
            load();
        }
    };
    private boolean mUnlockReceiverRegistered;

    public CalendarInfoView(Context context) {
        super(context);
    }

    public CalendarInfoView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public CalendarInfoView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mLocation = findViewById(R.id.calendar_location);
        mCountdown = findViewById(R.id.calendar_countdown);
        mEventTime = findViewById(R.id.calendar_event_time);
        mProfile = findViewById(R.id.calendar_profile);
    }

    /** The colour and shadow of the alarm title, used for every line. */
    public void setTextStyle(int color, boolean shadow, float shadowRadius, int shadowOffset, int shadowColor) {
        mTextColor = color;
        mShadow = shadow;
        mShadowRadius = shadowRadius;
        mShadowOffset = shadowOffset;
        mShadowColor = shadowColor;
    }

    /**
     * Reads the event of the alarm in the background and shows it.
     *
     * @param activity the alarm screen, to unlock the phone before opening the place
     */
    public void show(@NonNull Activity activity, long alarmId, @Nullable AlarmInstance instance,
            @NonNull Listener listener) {
        mActivity = activity;
        mAlarmId = alarmId;
        mInstance = instance;
        mListener = listener;
        load();
    }

    /** Stops the countdown and the wait for unlocking. Call it when the alarm screen goes away. */
    public void release() {
        mReleased = true;
        removeCallbacks(mCountdownUpdater);
        mCountdown.removeCallbacks(mCountdownUpdater);
        unregisterUnlockReceiver();
    }

    private boolean isGone() {
        return mReleased || mActivity == null || mActivity.isFinishing() || mActivity.isDestroyed();
    }

    private void load() {
        final Context appContext = getContext().getApplicationContext();
        final Context context = getContext();
        final long alarmId = mAlarmId;
        final AlarmInstance instance = mInstance;
        AppExecutors.getDiskIO().execute(() -> {
            final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(appContext.getContentResolver(), alarmId);
            if (event == null) {
                return;
            }
            final long now = System.currentTimeMillis();
            // The profile it rings with: another one if its own one stayed quiet because of Wi-Fi.
            final CalendarProfile profile = CalendarAlarmRules.getProfileForAlarm(appContext.getContentResolver(), alarmId);
            final long alarmTime = instance == null ? now : instance.getAlarmTime().getTimeInMillis();
            final String ring = CalendarAlarmInfo.ringTextForAlarm(context, profile, event, alarmId, alarmTime);
            final String time = event.isTest() ? "" : CalendarAlarmInfo.eventTime(context, event, now);
            final String profileText = profile == null ? "" : CalendarAlarmInfo.profileText(context, profile.name);
            if (event.endAlarmId == alarmId) {
                // The alarm at the end of the event says so, also on the lock screen, and how long
                // a snooze extends the event, if the profile does that.
                final int snoozeMinutes = instance == null ? 0 : instance.mSnoozeDuration;
                final boolean extendsEvent = profile != null && snoozeMinutes > 0
                    && CalendarEventExtender.extendsEvents(appContext, profile)
                    && instance != null
                    && !CalendarAlarmRules.isSnoozeLimitReached(profile, instance)
                    && CalendarEventExtender.hasPermission(appContext);
                AppExecutors.getMainThread().post(() -> showRing(ring, 0, extendsEvent, time, profileText));
            } else if (event.end > event.begin && now >= event.end) {
                // A snoozed early or start alarm ringing after its event ended says when it ended.
                final String ended = ring + " · " + context.getString(R.string.calendar_info_ended,
                    DateFormat.getTimeFormat(context).format(new Date(event.end)));
                AppExecutors.getMainThread().post(() -> showRing(ended, 0, false, time, profileText));
            } else {
                // Before the event, also says how long until it starts. This is not private, so it
                // shows also on the lock screen.
                final long begin = event.isTest() ? 0 : event.begin;
                AppExecutors.getMainThread().post(() -> showRing(ring, begin, false, time, profileText));
            }
            if (event.isTest()) {
                return;
            }
            final KeyguardManager keyguard = appContext.getSystemService(KeyguardManager.class);
            if (profile != null && !profile.showDetailsLocked && keyguard != null && keyguard.isKeyguardLocked()) {
                // The profile keeps the details private on the lock screen. Show them after unlocking.
                AppExecutors.getMainThread().post(this::waitForUnlock);
                return;
            }
            final DeviceCalendars.EventDetails details = DeviceCalendars.getEventDetails(appContext, event.eventId);
            if (details == null) {
                return;
            }
            AppExecutors.getMainThread().post(() -> showDetails(details));
        });
    }

    private void style(TextView line) {
        if (mShadow) {
            line.setShadowLayer(mShadowRadius, mShadowOffset, mShadowOffset, mShadowColor);
        }
        line.setTextColor(mTextColor);
        TextViewCompat.setCompoundDrawableTintList(line, ColorStateList.valueOf(mTextColor));
    }

    /**
     * Shows when the alarm rings relative to the event, the day and event time, and the profile.
     *
     * @param begin the event start, to add how long until it starts; 0 for none
     */
    private void showRing(String ring, long begin, boolean extendsOnSnooze, String time, String profile) {
        if (isGone()) {
            return;
        }
        mRing = ring;
        mEventBegin = begin;
        style(mCountdown);
        style(mEventTime);
        style(mProfile);
        mEventTime.setText(time);
        mEventTime.setVisibility(time.isEmpty() ? GONE : VISIBLE);
        mProfile.setText(profile);
        mProfile.setVisibility(profile.isEmpty() ? GONE : VISIBLE);
        if (extendsOnSnooze && mListener != null) {
            mListener.onSnoozeExtendsEvent();
        }
        mCountdown.setVisibility(VISIBLE);
        setVisibility(VISIBLE);
        updateCountdown();
    }

    private void updateCountdown() {
        if (isGone()) {
            return;
        }
        mCountdown.removeCallbacks(mCountdownUpdater);
        final String timeLeft = mEventBegin <= 0 ? null
            : CalendarEventText.formatTimeUntil(getContext(), mEventBegin, System.currentTimeMillis());
        if (timeLeft == null) {
            mCountdown.setText(mRing);
            return;
        }
        mCountdown.setText(getContext().getString(R.string.dot_join, mRing,
            getContext().getString(R.string.calendar_info_starts_in, timeLeft)));
        mCountdown.postDelayed(mCountdownUpdater, 15_000);
    }

    private void waitForUnlock() {
        if (isGone() || mUnlockReceiverRegistered) {
            return;
        }
        final IntentFilter filter = new IntentFilter(Intent.ACTION_USER_PRESENT);
        if (SdkUtils.isAtLeastAndroid13()) {
            mActivity.registerReceiver(mUnlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            mActivity.registerReceiver(mUnlockReceiver, filter);
        }
        mUnlockReceiverRegistered = true;
    }

    private void unregisterUnlockReceiver() {
        if (mUnlockReceiverRegistered) {
            mActivity.unregisterReceiver(mUnlockReceiver);
            mUnlockReceiverRegistered = false;
        }
    }

    private void showDetails(DeviceCalendars.EventDetails details) {
        if (isGone() || details.location().isEmpty()) {
            return;
        }
        // The whole place, for example all meeting rooms: if it does not fit, it scrolls slowly.
        final SpannableString place = new SpannableString(details.location());
        place.setSpan(new UnderlineSpan(), 0, place.length(), 0);
        mLocation.setText(place);
        style(mLocation);
        mLocation.setContentDescription(getContext().getString(R.string.calendar_alarm_open_location, details.location()));
        mLocation.setOnClickListener(v -> openLocation(details.location()));
        mLocation.setVisibility(VISIBLE);
        mLocation.setSelected(true);
        setVisibility(VISIBLE);
    }

    /**
     * Opens the place in Google Maps, or in another maps app if Google Maps is not installed. On
     * the lock screen the phone is unlocked first. The alarm keeps ringing until it is dismissed.
     */
    private void openLocation(String location) {
        final Activity activity = mActivity;
        final Runnable open = () -> {
            for (Intent intent : CalendarEventText.createMapIntents(location)) {
                try {
                    activity.startActivity(intent);
                    return;
                } catch (ActivityNotFoundException ignored) {
                    // Try the next way to show the place.
                }
            }
            CustomToast.showLong(activity, activity.getString(R.string.calendar_alarm_no_maps_app));
        };

        final KeyguardManager keyguard = activity.getSystemService(KeyguardManager.class);
        if (keyguard != null && keyguard.isKeyguardLocked()) {
            keyguard.requestDismissKeyguard(activity, new KeyguardManager.KeyguardDismissCallback() {
                @Override
                public void onDismissSucceeded() {
                    open.run();
                }
            });
        } else {
            open.run();
        }
    }
}
