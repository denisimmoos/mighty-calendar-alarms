// SPDX-License-Identifier: GPL-3.0-only
package com.best.deskclock;

import android.os.Looper;

import com.best.deskclock.alarms.AlarmServiceTestHooks;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.ForeignFileReader;
import com.best.deskclock.mighty.calendar.CalendarAlarmSync;

import org.robolectric.Shadows;
import org.robolectric.TestLifecycleApplication;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The app as every Robolectric test sees it (set in robolectric.properties).
 *
 * <p>The app does its database work on executors that live for the whole test run, not for one
 * test. Work that a test started and did not wait for used to run on into the next test: it
 * touched the next test's content provider while Robolectric reset it, so that test's first
 * insert failed (NullPointerException in addProfile or addAlarm), or it counted as the next
 * test's own work (BatteryReviewTest, QuietTileServicesTest). Each test now ends only once that
 * work is done.
 */
public class TestDeskClockApplication extends DeskClockApplication implements TestLifecycleApplication {

    /** Work that queues more work again (executor, main thread, executor) ends within a few rounds. */
    private static final int MAX_ROUNDS = 10;

    /**
     * Android gives an app the permission it declares for its own private receivers (#126, used
     * below Android 13); Robolectric doesn't.
     */
    @Override
    public void onCreate() {
        Shadows.shadowOf(this).grantPermissions(
            getPackageName() + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
        super.onCreate();
    }

    @Override
    public void beforeTest(Method method) {
        // The app start queues work too (DeskClockApplication.onCreate): let it finish first,
        // so it doesn't run during the test's own setup.
        awaitExecutors();
    }

    @Override
    public void prepareTest(Object test) {
    }

    @Override
    public void afterTest(Method method) {
        final ShadowLooper main = Shadows.shadowOf(Looper.getMainLooper());
        for (int round = 0; round < MAX_ROUNDS; round++) {
            awaitExecutors();
            if (main.isIdle()) {
                return;
            }
            try {
                main.idle();
            } catch (RuntimeException e) {
                // A leftover of a screen the test left open; the test itself is over.
                return;
            }
        }
    }

    private static void awaitExecutors() {
        try {
            await(CalendarAlarmSync.EXECUTOR);
            // A read that hangs on purpose is ended by its test.
            for (int i = 0; i < 1000 && ForeignFileReader.readingForTest() > 0; i++) {
                Thread.sleep(5);
            }
            for (int i = 0; i < 1000 && com.best.deskclock.ringtone.SoundImportTestHooks.running() > 0; i++) {
                Thread.sleep(5);
            }
            await(AppExecutors.getDiskIO());
            AlarmServiceTestHooks.awaitFireDecisions();
        } catch (Exception e) {
            throw new AssertionError("Background work of the test did not finish", e);
        }
    }

    private static void await(ExecutorService executor) throws Exception {
        executor.submit(() -> { }).get(30, TimeUnit.SECONDS);
    }
}
