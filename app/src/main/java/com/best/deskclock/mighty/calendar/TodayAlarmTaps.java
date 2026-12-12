// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * What a tap on one of today's alarms does, in the Today's alarms window and the Today widget:
 * the time opens the upcoming alarms of the alarm's profile, or its History for an alarm that has
 * passed (#73) (Back leads to the list of profiles),
 * the event opens it for editing in the calendar app.
 *
 * <p>The widget can only start one activity per tap: it starts this one, which shows nothing and
 * passes the tap on.</p>
 */
public class TodayAlarmTaps extends Activity {

    private static final String EXTRA_TARGET = "target";
    private static final String EXTRA_PROFILE_ID = "profile_id";
    private static final String EXTRA_EVENT_ID = "event_id";
    private static final String EXTRA_BEGIN = "begin";
    private static final String EXTRA_END = "end";
    private static final String EXTRA_ALL_DAY = "all_day";
    private static final String EXTRA_HISTORY = "history";
    private static final int TARGET_PROFILE = 1;
    private static final int TARGET_EVENT = 2;

    /** @return the widget's tap intent; the rows fill in which alarm and what was tapped */
    public static Intent createIntent(Context context) {
        return new Intent(context, TodayAlarmTaps.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** @return the fill-in of a tap on the alarm's time */
    public static Intent profileFillIn(TodayAlarms.Item item) {
        return new Intent().putExtra(EXTRA_TARGET, TARGET_PROFILE).putExtra(EXTRA_PROFILE_ID, item.profileId())
            .putExtra(EXTRA_HISTORY, isPast(item));
    }

    /** @return whether the alarm has passed: its time tap opens the profile's History */
    static boolean isPast(TodayAlarms.Item item) {
        return item.state() == TodayAlarms.STATE_RANG;
    }

    /**
     * @return whether the calendar no longer has the event of this past alarm: a row from the
     *     History without its event, or one whose occurrence the calendar can't find (end 0)
     */
    static boolean isEventGone(TodayAlarms.Item item) {
        return item.eventId() <= 0 || (isPast(item) && item.end() <= 0 && !item.allDay());
    }

    /**
     * @return the fill-in of a tap on the alarm's event; the profile's History when the event is
     *     gone, so the calendar app is never asked for an event it doesn't have
     */
    public static Intent eventFillIn(TodayAlarms.Item item) {
        if (isEventGone(item)) {
            return new Intent().putExtra(EXTRA_TARGET, TARGET_PROFILE)
                .putExtra(EXTRA_PROFILE_ID, item.profileId()).putExtra(EXTRA_HISTORY, true);
        }
        return new Intent().putExtra(EXTRA_TARGET, TARGET_EVENT).putExtra(EXTRA_EVENT_ID, item.eventId())
            .putExtra(EXTRA_BEGIN, calendarBegin(item)).putExtra(EXTRA_END, item.end())
            .putExtra(EXTRA_ALL_DAY, item.allDay());
    }

    /** @return the alarm's occurrence as the calendar keeps it, see {@link CalendarEventLinks#calendarBegin} */
    static long calendarBegin(TodayAlarms.Item item) {
        return CalendarEventLinks.calendarBegin(item.eventKey(), item.begin(), item.allDay());
    }

    /** Opens the upcoming alarms or the History of the profile, above the list of profiles. */
    static void openProfile(Activity activity, long profileId, boolean history) {
        activity.startActivities(new Intent[] {MorningAgenda.profilesIntent(activity), history
            ? CalendarProfileEventsActivity.createHistoryIntent(activity, profileId)
            : CalendarProfileEventsActivity.createIntent(activity, profileId)});
    }

    /** Opens the alarm's event for editing in the calendar app. */
    static void openEvent(Context context, TodayAlarms.Item item) {
        CalendarEventLinks.edit(context, item.eventId(), calendarBegin(item), item.end(), item.allDay());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final Intent intent = getIntent();
        switch (intent.getIntExtra(EXTRA_TARGET, 0)) {
            case TARGET_PROFILE -> openProfile(this, intent.getLongExtra(EXTRA_PROFILE_ID, -1),
                intent.getBooleanExtra(EXTRA_HISTORY, false));
            case TARGET_EVENT -> CalendarEventLinks.edit(this, intent.getLongExtra(EXTRA_EVENT_ID, -1),
                intent.getLongExtra(EXTRA_BEGIN, 0), intent.getLongExtra(EXTRA_END, 0),
                intent.getBooleanExtra(EXTRA_ALL_DAY, false));
            default -> startActivity(MorningAgenda.profilesIntent(this));
        }
        finish();
    }
}
