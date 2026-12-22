// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.AlarmClock;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** Other apps can start and dismiss timers only with the SET_ALARM permission. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class HandleApiCallsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ComponentName mProtected =
        new ComponentName(mContext, HandleApiCalls.PROTECTED_ENTRY);
    private final ComponentName mDirect = new ComponentName(mContext, HandleApiCalls.class);

    @After
    public void tearDown() {
        for (Timer timer : new ArrayList<>(timers())) {
            DataModel.getDataModel().removeTimer(timer);
        }
    }

    private static List<Timer> timers() {
        return DataModel.getDataModel().getTimers();
    }

    private Activity call(ComponentName entry, Intent intent) {
        return Robolectric.buildActivity(HandleApiCalls.class, intent.setComponent(entry)).create().get();
    }

    private static Intent oneMinute() {
        return new Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, 60)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true);
    }

    @Test
    public void aTimerStartsThroughTheProtectedEntry() {
        call(mProtected, oneMinute());
        assertEquals(1, timers().size());
        assertTrue(timers().get(0).isRunning());
    }

    @Test
    public void aTimerDoesNotStartAroundThePermission() {
        final Activity activity = call(mDirect, oneMinute());
        assertTrue(timers().isEmpty());
        assertTrue(activity.isFinishing());
    }

    @Test
    public void aTimerIsDismissedOnlyThroughTheProtectedEntry() {
        call(mProtected, oneMinute());
        final int id = timers().get(0).getId();
        final Intent dismiss = new Intent(AlarmClock.ACTION_DISMISS_TIMER)
            .setData(android.net.Uri.parse("content://timer/" + id));

        call(mDirect, new Intent(dismiss));
        assertTrue(DataModel.getDataModel().getTimer(id).isRunning());

        call(mProtected, new Intent(dismiss));
        final Timer after = DataModel.getDataModel().getTimer(id);
        assertTrue(after == null || !after.isRunning());
    }

    /** The launcher shortcut "New timer" addresses the class directly and gives no length. */
    @Test
    public void theNewTimerShortcutStillOpensTheSetup() {
        final Activity activity = call(mDirect, new Intent(AlarmClock.ACTION_SET_TIMER));
        assertNotNull(Shadows.shadowOf(activity).getNextStartedActivity());
        assertTrue(timers().isEmpty());
    }

    @Test
    public void theManifestAsksForThePermission() throws Exception {
        final PackageManager pm = mContext.getPackageManager();
        final ActivityInfo entry = pm.getActivityInfo(mProtected, 0);
        assertEquals("com.android.alarm.permission.SET_ALARM", entry.permission);
        assertNull(pm.getActivityInfo(mDirect, 0).permission);
        for (String action : new String[] {AlarmClock.ACTION_SET_TIMER, AlarmClock.ACTION_DISMISS_TIMER}) {
            final List<ResolveInfo> found = pm.queryIntentActivities(
                new Intent(action).setPackage(mContext.getPackageName()), PackageManager.MATCH_DEFAULT_ONLY);
            assertFalse(action, found.isEmpty());
            for (ResolveInfo info : found) {
                assertEquals(action, HandleApiCalls.PROTECTED_ENTRY, info.activityInfo.name);
            }
        }
    }
}
