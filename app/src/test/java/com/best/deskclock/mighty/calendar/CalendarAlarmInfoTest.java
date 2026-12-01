// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.TimeZone;

/** The alarm info texts shared by the widget, the alarm screen and the upcoming alarms. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarAlarmInfoTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    private static long at(int year, int month, int day, int hour, int minute) {
        final Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, day, hour, minute);
        return c.getTimeInMillis();
    }

    private static CalendarAlarmEvent event(long begin, long end) {
        final CalendarAlarmEvent e = new CalendarAlarmEvent(1, 1, begin, "Alarm: Team");
        e.end = end;
        e.alarmId = 10;
        return e;
    }

    @Test
    public void dayLabelSaysTodayTomorrowOrTheDateWithYear() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Zurich"));
        final long now = at(2026, 12, 1, 8, 0);
        assertEquals("Today", CalendarAlarmInfo.dayLabel(mContext, at(2026, 12, 1, 23, 59), now));
        assertEquals("Tomorrow", CalendarAlarmInfo.dayLabel(mContext, at(2026, 12, 2, 0, 0), now));
        assertEquals("Yesterday", CalendarAlarmInfo.dayLabel(mContext, at(2026, 11, 30, 22, 0), now));
        final String later = CalendarAlarmInfo.dayLabel(mContext, at(2026, 12, 3, 9, 0), now);
        org.junit.Assert.assertTrue(later, later.contains("2026") && later.contains("Dec") && later.contains("3"));
        // Across the change to summer time a day is still a day.
        assertEquals("Tomorrow", CalendarAlarmInfo.dayLabel(mContext, at(2027, 3, 28, 9, 0), at(2027, 3, 27, 23, 30)));
    }

    @Test
    public void eventTimeShowsStartEndAndLength() {
        final long now = at(2026, 12, 1, 8, 0);
        assertEquals("Today · 9:00 AM–10:30 AM (1 h 30 min)", CalendarAlarmInfo.eventTime(mContext,
            event(at(2026, 12, 1, 9, 0), at(2026, 12, 1, 10, 30)), now));
        assertEquals("Today 10:00 PM – Tomorrow 6:00 AM (8 h)", CalendarAlarmInfo.eventTime(mContext,
            event(at(2026, 12, 1, 22, 0), at(2026, 12, 2, 6, 0)), now));
        assertEquals("Tomorrow · All day", CalendarAlarmInfo.eventTime(mContext,
            event(at(2026, 12, 2, 7, 0), 0), now));
    }

    @Test
    public void ringTextIsRelativeToTheEvent() {
        final long now = at(2026, 12, 1, 8, 0);
        final CalendarAlarmEvent e = event(at(2026, 12, 1, 9, 0), at(2026, 12, 1, 10, 0));
        final CalendarProfile p = new CalendarProfile();
        p.offsetEnabled = false;
        p.ringAtEnd = false;
        assertEquals("Rings at start", CalendarAlarmInfo.ringText(mContext, p, e, now));
        p.offsetEnabled = true;
        p.offsetMinutes = 10;
        p.ringAtStart = false;
        assertEquals("Rings 10 min before", CalendarAlarmInfo.ringText(mContext, p, e, now));
        p.ringAtStart = true;
        assertEquals("Rings 10 min before and at start", CalendarAlarmInfo.ringText(mContext, p, e, now));
        p.ringAtEnd = true;
        assertEquals("Rings 10 min before, at start and at end", CalendarAlarmInfo.ringText(mContext, p, e, now));
        p.offsetMinutes = 90;
        p.ringAtStart = false;
        assertEquals("Rings 1 h 30 min before and at end", CalendarAlarmInfo.ringText(mContext, p, e, now));

        // Running, only the alarm at the end is left.
        e.alarmId = CalendarAlarmEvent.ALARM_CONSUMED;
        e.endAlarmId = 11;
        assertEquals("Running · Rings at end", CalendarAlarmInfo.ringText(mContext, p, e, at(2026, 12, 1, 9, 30)));
    }

    @Test
    public void ringTextForOneAlarm() {
        final CalendarAlarmEvent e = event(at(2026, 12, 1, 9, 0), at(2026, 12, 1, 10, 0));
        e.startAlarmId = 12;
        e.endAlarmId = 13;
        final CalendarProfile p = new CalendarProfile();
        p.offsetEnabled = true;
        p.offsetMinutes = 15;
        assertEquals("Rings 15 min before", CalendarAlarmInfo.ringTextForAlarm(mContext, p, e, 10, 0));
        assertEquals("Rings at start", CalendarAlarmInfo.ringTextForAlarm(mContext, p, e, 12, 0));
        assertEquals("Rings at end", CalendarAlarmInfo.ringTextForAlarm(mContext, p, e, 13, 0));
    }

    @Test
    @Config(qualifiers = "de")
    public void germanTexts() {
        final long now = at(2026, 12, 1, 8, 0);
        final CalendarAlarmEvent e = event(at(2026, 12, 1, 9, 0), at(2026, 12, 1, 10, 0));
        final CalendarProfile p = new CalendarProfile();
        p.offsetEnabled = true;
        p.offsetMinutes = 10;
        p.ringAtStart = true;
        p.ringAtEnd = false;
        assertEquals("Klingelt 10 Min. vorher und zu Beginn", CalendarAlarmInfo.ringText(mContext, p, e, now));
        assertEquals("Profil: Arbeit", CalendarAlarmInfo.profileText(mContext, "Arbeit"));
        org.junit.Assert.assertTrue(CalendarAlarmInfo.eventTime(mContext, e, now).startsWith("Heute · "));
    }
}
