// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmActivity;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.settings.AlarmDisplayPreviewActivity;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.settings.TimerDisplayPreviewActivity;
import com.best.deskclock.timer.ExpiredTimersActivity;
import com.best.deskclock.timer.TimerItem;
import com.best.deskclock.timer.TimerItemCompact;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;
import java.util.Calendar;
import java.util.concurrent.TimeUnit;

/**
 * Pins how the ringing screens and their previews look: the ringtone line with or without a
 * shadow, the background, the alarm title and clock, the expired timer row, and that the ringing
 * screens show over the lock screen. Written before the alarm screen and the expired timer screen
 * share this code with their previews (#95).
 */
@RunWith(RobolectricTestRunner.class)
public class RingingScreensLookTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final SharedPreferences mPrefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
    private Timer mTimer;

    @After
    public void tearDown() {
        if (mTimer != null) {
            final Timer t = DataModel.getDataModel().getTimer(mTimer.getId());
            if (t != null) {
                DataModel.getDataModel().removeTimer(t);
            }
        }
    }

    // ---- timer screens ----

    @Test
    @Config(sdk = 35)
    public void timerScreensWithShadowAndTransparentBackground() {
        timerPrefs(true, true, false);
        checkTimerScreen(startExpiredTimers(), true, true, TimerItem.class);
        checkTimerScreen(Robolectric.buildActivity(TimerDisplayPreviewActivity.class).setup(), true, true, TimerItem.class);
    }

    @Test
    @Config(sdk = 35)
    public void timerScreensPlainAndCompact() {
        timerPrefs(false, false, true);
        checkTimerScreen(startExpiredTimers(), false, false, TimerItemCompact.class);
        checkTimerScreen(Robolectric.buildActivity(TimerDisplayPreviewActivity.class).setup(), false, false,
            TimerItemCompact.class);
    }

    /**
     * The preview never ticks, so the expired blink must not leave the ring or the time hidden:
     * it opened in the "off" half of the blink about every second time (#95, Android 8 check).
     */
    @Test
    @Config(sdk = 35)
    public void timerPreviewShowsRingAndTimeInTheBlinkOffHalf() {
        timerPrefs(false, false, false);
        checkPreviewFullyShown(new int[] {R.id.circular_progress_indicator, R.id.timer_time_text});
        timerPrefs(false, false, true);
        checkPreviewFullyShown(new int[] {R.id.linear_progress_indicator, R.id.timer_time_text});
    }

    private void checkPreviewFullyShown(int[] ids) {
        final long now = SystemClock.elapsedRealtime();
        ShadowSystemClock.advanceBy(Duration.ofMillis(1000 - now % 1000 + 100));
        final ActivityController<TimerDisplayPreviewActivity> c =
            Robolectric.buildActivity(TimerDisplayPreviewActivity.class).setup();
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
        final View row = ((ViewGroup) c.get().findViewById(R.id.expired_timers_list)).getChildAt(0);
        for (int id : ids) {
            final View v = row.findViewById(id);
            assertEquals(c.get().getResources().getResourceEntryName(id) + " alpha", 1f, v.getAlpha(), 0.001f);
        }
        c.pause().stop().destroy();
    }

    private void timerPrefs(boolean shadow, boolean transparent, boolean compact) {
        mPrefs.edit()
            .putBoolean(PreferencesKeys.KEY_DISPLAY_TIMER_RINGTONE_TITLE, true)
            .putInt(PreferencesKeys.KEY_TIMER_RINGTONE_TITLE_COLOR, Color.RED)
            .putBoolean(PreferencesKeys.KEY_TIMER_DISPLAY_TEXT_SHADOW, shadow)
            .putInt(PreferencesKeys.KEY_TIMER_SHADOW_OFFSET, 4)
            .putInt(PreferencesKeys.KEY_TIMER_SHADOW_COLOR, Color.BLUE)
            .putBoolean(PreferencesKeys.KEY_TRANSPARENT_BACKGROUND_FOR_EXPIRED_TIMER, transparent)
            .putBoolean(PreferencesKeys.KEY_DISPLAY_COMPACT_TIMERS, compact)
            .putBoolean(PreferencesKeys.KEY_SINGLE_TIMER_MODE, false)
            .commit();
    }

    private ActivityController<ExpiredTimersActivity> startExpiredTimers() {
        mTimer = DataModel.getDataModel().addTimer(60_000L, "Tea", "60", false);
        DataModel.getDataModel().startTimer(mTimer);
        DataModel.getDataModel().expireTimer(null, DataModel.getDataModel().getTimer(mTimer.getId()));
        return Robolectric.buildActivity(ExpiredTimersActivity.class).setup();
    }

    private void checkTimerScreen(ActivityController<? extends Activity> c, boolean shadow, boolean transparent,
                                  Class<?> rowClass) {
        ShadowLooper.idleMainLooper();
        final Activity a = c.get();
        final String name = a.getClass().getSimpleName();
        checkRingtoneLine(a, Color.RED, shadow, 4, Color.BLUE, name);
        final View background = a.findViewById(R.id.timer_background_image);
        if (transparent) {
            assertEquals(name + " background image", View.GONE, background.getVisibility());
            final Drawable window = a.getWindow().getDecorView().getBackground();
            assertTrue(name + " window colour", window instanceof ColorDrawable);
            assertEquals(name + " transparent", Color.TRANSPARENT, ((ColorDrawable) window).getColor());
        }
        final ViewGroup list = a.findViewById(R.id.expired_timers_list);
        assertEquals(name + " one row", 1, list.getChildCount());
        final View row = list.getChildAt(0);
        assertEquals(name + " row type", rowClass, row.getClass());
        assertEquals(name + " label shown", View.VISIBLE, row.findViewById(R.id.timer_label).getVisibility());
        assertEquals(name + " no reset", View.GONE, row.findViewById(R.id.reset_or_edit_button).getVisibility());
        assertEquals(name + " no delete", View.GONE, row.findViewById(R.id.delete_timer_button).getVisibility());
        c.pause().stop().destroy();
    }

    // ---- alarm screens ----

    @Test
    @Config(sdk = 34)
    public void alarmScreensWithShadow() {
        alarmPrefs(true, true);
        checkAlarmScreen(startAlarm(), true, true);
        // The preview reads the phone's default alarm sound, which Robolectric does not have.
        alarmPrefs(true, false);
        checkAlarmScreen(Robolectric.buildActivity(AlarmDisplayPreviewActivity.class).setup(), true, false);
    }

    @Test
    @Config(sdk = 34)
    public void alarmScreensWithoutShadowOrRingtoneLine() {
        alarmPrefs(false, false);
        checkAlarmScreen(startAlarm(), false, false);
        checkAlarmScreen(Robolectric.buildActivity(AlarmDisplayPreviewActivity.class).setup(), false, false);
    }

    private void alarmPrefs(boolean shadow, boolean ringtoneLine) {
        mPrefs.edit()
            .putBoolean(PreferencesKeys.KEY_DISPLAY_RINGTONE_TITLE, ringtoneLine)
            .putInt(PreferencesKeys.KEY_RINGTONE_TITLE_COLOR, Color.RED)
            .putInt(PreferencesKeys.KEY_ALARM_TITLE_COLOR, Color.GREEN)
            .putInt(PreferencesKeys.KEY_ALARM_TITLE_FONT_SIZE_PREF, 30)
            .putBoolean(PreferencesKeys.KEY_ALARM_DISPLAY_TEXT_SHADOW, shadow)
            .putInt(PreferencesKeys.KEY_ALARM_SHADOW_OFFSET, 6)
            .putInt(PreferencesKeys.KEY_ALARM_SHADOW_COLOR, Color.BLUE)
            .putInt(PreferencesKeys.KEY_ALARM_BACKGROUND_COLOR, 0xFF112233)
            .putInt(PreferencesKeys.KEY_ALARM_CLOCK_COLOR, Color.YELLOW)
            .commit();
    }

    private ActivityController<AlarmActivity> startAlarm() {
        final ContentResolver cr = mContext.getContentResolver();
        final Calendar now = Calendar.getInstance();
        final Alarm alarm = new Alarm(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        alarm.addAlarm(cr);
        final AlarmInstance instance = alarm.createInstanceAfter(now);
        instance.mAlarmState = AlarmInstance.FIRED_STATE;
        instance.addInstance(cr);
        final Intent intent = new Intent(mContext, AlarmActivity.class)
            .setData(AlarmInstance.getContentUri(instance.mId));
        return Robolectric.buildActivity(AlarmActivity.class, intent).create();
    }

    private void checkAlarmScreen(ActivityController<? extends Activity> c, boolean shadow, boolean ringtoneLine) {
        ShadowLooper.idleMainLooper();
        final Activity a = c.get();
        final String name = a.getClass().getSimpleName();
        final TextView title = a.findViewById(R.id.alarm_title);
        assertEquals(name + " title colour", Color.GREEN, title.getCurrentTextColor());
        final float px30 = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 30,
            a.getResources().getDisplayMetrics());
        assertEquals(name + " title size", px30, title.getTextSize(), 0.5f);
        assertEquals(name + " title shadow", shadow ? 3f : 0f, title.getShadowRadius(), 0.01f);

        final TextView digital = a.findViewById(R.id.digital_clock);
        if (digital.getVisibility() == View.VISIBLE) {
            assertEquals(name + " clock colour", Color.YELLOW, digital.getCurrentTextColor());
            assertEquals(name + " clock shadow", shadow ? 3f : 0f, digital.getShadowRadius(), 0.01f);
        }

        final Drawable window = a.getWindow().getDecorView().getBackground();
        assertTrue(name + " window colour", window instanceof ColorDrawable);
        assertEquals(name + " background colour", 0xFF112233, ((ColorDrawable) window).getColor());

        final View ringtoneLayout = a.findViewById(R.id.ringtone_layout);
        if (ringtoneLine) {
            checkRingtoneLine(a, Color.RED, shadow, 6, Color.BLUE, name);
        } else {
            assertEquals(name + " no ringtone line", View.GONE, ringtoneLayout.getVisibility());
        }
        c.pause().stop().destroy();
    }

    private static void checkRingtoneLine(Activity a, int color, boolean shadow, int offset, int shadowColor,
                                          String name) {
        assertEquals(name + " ringtone line", View.VISIBLE, a.findViewById(R.id.ringtone_layout).getVisibility());
        final TextView title = a.findViewById(R.id.ringtone_title);
        assertEquals(name + " ringtone colour", color, title.getCurrentTextColor());
        assertTrue(name + " ringtone scrolls", title.isSelected());
        assertFalse(name + " ringtone text", title.getText().toString().isEmpty());
        final ImageView icon = a.findViewById(R.id.ringtone_icon);
        assertEquals(name + " shadowed icon", shadow, icon.getDrawable() instanceof BitmapDrawable);
        if (shadow) {
            assertEquals(name + " ringtone shadow", offset * 0.5f, title.getShadowRadius(), 0.01f);
            assertEquals(name + " ringtone shadow dx", (float) offset, title.getShadowDx(), 0.01f);
            assertEquals(name + " ringtone shadow colour", shadowColor, title.getShadowColor());
            final BitmapDrawable bitmap = (BitmapDrawable) icon.getDrawable();
            final int size = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 24,
                a.getResources().getDisplayMetrics()));
            assertEquals(name + " icon size with shadow", size + offset, bitmap.getBitmap().getWidth());
        } else {
            assertEquals(name + " no shadow", 0f, title.getShadowRadius(), 0.01f);
        }
    }

    // ---- over the lock screen ----

    @Test
    @Config(sdk = 26)
    public void ringingScreensShowOverTheLockScreenOnAndroid8() {
        final int all = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            | WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON;
        timerPrefs(false, false, false);
        final ActivityController<ExpiredTimersActivity> t = startExpiredTimers();
        assertEquals(all, t.get().getWindow().getAttributes().flags & all);
        t.pause().stop().destroy();
        final ActivityController<AlarmActivity> alarm = startAlarm();
        assertEquals(all, alarm.get().getWindow().getAttributes().flags & all);
        alarm.destroy();
    }

    @Test
    @Config(sdk = 34)
    public void ringingScreensShowOverTheLockScreen() {
        final int flags = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            | WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON;
        timerPrefs(false, false, false);
        final ActivityController<ExpiredTimersActivity> t = startExpiredTimers();
        assertEquals(flags, t.get().getWindow().getAttributes().flags & flags);
        assertTrue(shadowOf(t.get()).getTurnScreenOn());
        assertTrue(shadowOf(t.get()).getShowWhenLocked());
        t.pause().stop().destroy();
        final ActivityController<AlarmActivity> alarm = startAlarm();
        assertEquals(flags, alarm.get().getWindow().getAttributes().flags & flags);
        assertTrue(shadowOf(alarm.get()).getTurnScreenOn());
        assertTrue(shadowOf(alarm.get()).getShowWhenLocked());
        alarm.destroy();
    }
}
