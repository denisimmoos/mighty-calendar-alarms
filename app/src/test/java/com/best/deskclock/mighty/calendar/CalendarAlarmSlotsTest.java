// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentResolver;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** A later alarm of an event replaces the snoozed earlier ones, and only those. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarAlarmSlotsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();

    /** @return a new alarm of its own with one instance in the given state. */
    private AlarmInstance instance(int state) {
        final Alarm alarm = new Alarm(2030, 0, 15, 7, 30).addAlarm(mCr);
        final AlarmInstance instance = alarm.createInstanceAfter(Calendar.getInstance());
        instance.mAlarmState = state;
        instance.addInstance(mCr);
        return instance;
    }

    private void event(long eventId, AlarmInstance early, AlarmInstance start, AlarmInstance beforeEnd,
                       AlarmInstance end) {
        final CalendarAlarmEvent event = new CalendarAlarmEvent(1, eventId, 1000, "Stand-up");
        event.alarmId = early.mAlarmId;
        event.startAlarmId = start.mAlarmId;
        event.beforeEndAlarmId = beforeEnd.mAlarmId;
        event.endAlarmId = end.mAlarmId;
        event.save(mCr);
    }

    private List<Long> replacedBy(AlarmInstance instance) {
        final List<Long> ids = new ArrayList<>();
        for (AlarmInstance replaced : CalendarAlarmSlots.getReplacedSnoozes(mContext, instance)) {
            ids.add(replaced.mAlarmId);
        }
        return ids;
    }

    @Test
    public void eachAlarmReplacesTheSnoozedAlarmsBeforeIt() {
        final AlarmInstance early = instance(AlarmInstance.SNOOZE_STATE);
        final AlarmInstance start = instance(AlarmInstance.SNOOZE_STATE);
        final AlarmInstance beforeEnd = instance(AlarmInstance.SNOOZE_STATE);
        final AlarmInstance end = instance(AlarmInstance.SNOOZE_STATE);
        event(1, early, start, beforeEnd, end);

        assertTrue(replacedBy(early).isEmpty());
        assertEquals(List.of(early.mAlarmId), replacedBy(start));
        assertEquals(List.of(early.mAlarmId, start.mAlarmId), replacedBy(beforeEnd));
        assertEquals(List.of(early.mAlarmId, start.mAlarmId, beforeEnd.mAlarmId), replacedBy(end));
    }

    @Test
    public void onlySnoozedAlarmsOfTheSameEventAreReplaced() {
        final AlarmInstance waiting = instance(AlarmInstance.SILENT_STATE);
        final AlarmInstance ringing = instance(AlarmInstance.FIRED_STATE);
        final AlarmInstance end = instance(AlarmInstance.SILENT_STATE);
        event(1, waiting, ringing, instance(AlarmInstance.SILENT_STATE), end);
        event(2, instance(AlarmInstance.SNOOZE_STATE), instance(AlarmInstance.SNOOZE_STATE),
            instance(AlarmInstance.SNOOZE_STATE), instance(AlarmInstance.SILENT_STATE));
        assertTrue(replacedBy(end).isEmpty());
    }

    @Test
    public void anAlarmWithoutAnEventReplacesNothing() {
        assertTrue(replacedBy(instance(AlarmInstance.FIRED_STATE)).isEmpty());
        final AlarmInstance orphan = instance(AlarmInstance.FIRED_STATE);
        orphan.mAlarmId = null;
        assertTrue(replacedBy(orphan).isEmpty());
    }
}
