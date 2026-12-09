// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.Calendar;

/**
 * Issue #51: the "Alarm off" / "Snoozed" message after dismissing or snoozing goes after about a
 * second, and a tap closes it at once.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AlarmActionMessageTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();

    private ActivityController<AlarmActivity> ringingScreen() {
        final Calendar now = Calendar.getInstance();
        final Alarm alarm = new Alarm(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        alarm.addAlarm(mCr);
        final AlarmInstance instance = alarm.createInstanceAfter(now);
        instance.mAlarmState = AlarmInstance.FIRED_STATE;
        instance.addInstance(mCr);
        final Intent intent = new Intent(mContext, AlarmActivity.class)
            .setData(AlarmInstance.getContentUri(instance.mId));
        return Robolectric.buildActivity(AlarmActivity.class, intent).create();
    }

    @Test
    public void theMessageLastsAboutASecond() {
        // A short fade and about a second to read: together at most 1.2 s, instead of 3 s.
        assertTrue(AlarmActivity.ALERT_REVEAL_DURATION_MILLIS + AlarmActivity.ALERT_DISMISS_DELAY_MILLIS <= 1200);
        assertTrue(AlarmActivity.ALERT_DISMISS_DELAY_MILLIS >= 500);
    }

    @Test
    public void aTapOnTheMessageClosesTheScreenAtOnce() {
        final ActivityController<AlarmActivity> controller = ringingScreen();
        final AlarmActivity activity = controller.get();
        assertFalse(activity.isFinishing());
        activity.displayAlarmActionMessage(R.string.alarm_alert_off_text, null,
            activity.getString(R.string.alarm_alert_off_text));
        final View message = activity.findViewById(R.id.action_message_view);
        assertTrue(message.getVisibility() == View.VISIBLE);
        message.performClick();
        assertTrue(activity.isFinishing());
        controller.destroy();
    }

    @Test
    public void withoutATapTheScreenClosesAfterAboutASecond() {
        final ActivityController<AlarmActivity> controller = ringingScreen();
        final AlarmActivity activity = controller.get();
        activity.displayAlarmActionMessage(R.string.alarm_alert_off_text, null,
            activity.getString(R.string.alarm_alert_off_text));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AlarmActivity.ALERT_REVEAL_DURATION_MILLIS + 50));
        assertFalse("still readable right after the fade", activity.isFinishing());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AlarmActivity.ALERT_DISMISS_DELAY_MILLIS + 50));
        assertTrue(activity.isFinishing());
        controller.destroy();
    }
}
