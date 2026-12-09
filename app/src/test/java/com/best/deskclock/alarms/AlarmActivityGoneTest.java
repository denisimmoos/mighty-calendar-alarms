// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.Calendar;

/**
 * Issue #61: the alarm screen finishes quietly when its alarm or instance is gone or no longer
 * rings, instead of crashing in onCreate.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AlarmActivityGoneTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();

    private AlarmInstance instance(int state) {
        final Calendar now = Calendar.getInstance();
        final Alarm alarm = new Alarm(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        alarm.addAlarm(mCr);
        final AlarmInstance instance = alarm.createInstanceAfter(now);
        instance.mAlarmState = state;
        instance.addInstance(mCr);
        return instance;
    }

    private void assertFinishesQuietly(long instanceId) {
        final Intent intent = new Intent(mContext, AlarmActivity.class)
            .setData(AlarmInstance.getContentUri(instanceId));
        final ActivityController<AlarmActivity> controller =
            Robolectric.buildActivity(AlarmActivity.class, intent).create();
        assertTrue(controller.get().isFinishing());
        controller.destroy();
    }

    @Test
    public void aFiredInstanceWhoseAlarmWasDeletedFinishes() {
        final AlarmInstance instance = instance(AlarmInstance.FIRED_STATE);
        Alarm.deleteAlarm(mCr, instance.mAlarmId);
        assertFinishesQuietly(instance.mId);
    }

    @Test
    public void aDeletedInstanceFinishes() {
        assertFinishesQuietly(987_654L);
    }

    @Test
    public void anInstanceThatNoLongerRingsFinishes() {
        assertFinishesQuietly(instance(AlarmInstance.SNOOZE_STATE).mId);
    }
}
