// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Alarms that fire while another one rings wait here and ring after it, in order. */
@RunWith(RobolectricTestRunner.class)
public class AlarmFireQueueTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Before
    @After
    public void reset() {
        AlarmFireQueue.forgetInMemory();
    }

    @Test
    public void ringsInTheOrderTheyFired() {
        AlarmFireQueue.enqueue(mContext, 7);
        AlarmFireQueue.enqueue(mContext, 3);
        AlarmFireQueue.enqueue(mContext, 9);
        assertEquals(3, AlarmFireQueue.size(mContext));
        assertEquals(Long.valueOf(7), AlarmFireQueue.dequeue(mContext));
        assertEquals(Long.valueOf(3), AlarmFireQueue.dequeue(mContext));
        assertEquals(Long.valueOf(9), AlarmFireQueue.dequeue(mContext));
        assertNull(AlarmFireQueue.dequeue(mContext));
        assertEquals(0, AlarmFireQueue.size(mContext));
    }

    @Test
    public void waitingAlarmsSurviveTheProcessBeingKilled() {
        AlarmFireQueue.enqueue(mContext, 11);
        AlarmFireQueue.enqueue(mContext, 12);
        assertEquals(Long.valueOf(11), AlarmFireQueue.dequeue(mContext));
        AlarmFireQueue.forgetInMemory();
        assertEquals("the one still waiting is not lost", 1, AlarmFireQueue.size(mContext));
        assertEquals(Long.valueOf(12), AlarmFireQueue.dequeue(mContext));
        AlarmFireQueue.forgetInMemory();
        assertEquals("a rung alarm doesn't come back", 0, AlarmFireQueue.size(mContext));
    }

    @Test
    public void aDamagedSavedEntryIsSkippedAndTheOthersStillRing() {
        DeskClockApplication.getDeviceSharedPreferences(mContext, "alarm_fire_queue").edit()
            .putString("queued_instance_ids", "5,x,,6").commit();
        assertEquals(2, AlarmFireQueue.size(mContext));
        assertEquals(Long.valueOf(5), AlarmFireQueue.dequeue(mContext));
        assertEquals(Long.valueOf(6), AlarmFireQueue.dequeue(mContext));
    }
}
