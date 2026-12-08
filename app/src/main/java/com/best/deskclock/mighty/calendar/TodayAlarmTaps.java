// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * What a tap on one of today's alarms does, in the Today's alarms window and the Today widget:
 * the time opens the upcoming alarms of the alarm's profile (Back leads to the list of profiles),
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
    private static final int TARGET_PROFILE = 1;
    private static final int TARGET_EVENT = 2;

    /** @return the widget's tap intent; the rows fill in which alarm and what was tapped */
    public static Intent createIntent(Context context) {
        return new Intent(context, TodayAlarmTaps.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** @return the fill-in of a tap on the alarm's time */
    public static Intent profileFillIn(TodayAlarms.Item item) {
        return new Intent().putExtra(EXTRA_TARGET, TARGET_PROFILE).putExtra(EXTRA_PROFILE_ID, item.profileId());
    }

    /** @return the fill-in of a tap on the alarm's event */
    public static Intent eventFillIn(TodayAlarms.Item item) {
        return new Intent().putExtra(EXTRA_TARGET, TARGET_EVENT).putExtra(EXTRA_EVENT_ID, item.eventId())
            .putExtra(EXTRA_BEGIN, item.begin()).putExtra(EXTRA_END, item.end());
    }

    /** Opens the upcoming alarms of the profile, above the list of profiles. */
    static void openProfile(Activity activity, long profileId) {
        activity.startActivities(new Intent[] {MorningAgenda.profilesIntent(activity),
            CalendarProfileEventsActivity.createIntent(activity, profileId)});
    }

    /** Opens the alarm's event for editing in the calendar app. */
    static void openEvent(Context context, long eventId, long begin, long end) {
        CalendarEventLinks.edit(context, eventId, begin, end);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final Intent intent = getIntent();
        switch (intent.getIntExtra(EXTRA_TARGET, 0)) {
            case TARGET_PROFILE -> openProfile(this, intent.getLongExtra(EXTRA_PROFILE_ID, -1));
            case TARGET_EVENT -> openEvent(this, intent.getLongExtra(EXTRA_EVENT_ID, -1),
                intent.getLongExtra(EXTRA_BEGIN, 0), intent.getLongExtra(EXTRA_END, 0));
            default -> startActivity(MorningAgenda.profilesIntent(this));
        }
        finish();
    }
}
