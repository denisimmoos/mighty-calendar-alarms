// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.ClockContract;
import com.best.deskclock.provider.EventLogStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * The stopwatches of the app: counting, laps, several stopwatches at once, their notification,
 * and that a restarted app goes on with the same values.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class StopwatchModelTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final SharedPreferences mPrefs =
        mContext.getSharedPreferences("stopwatch_test", Context.MODE_PRIVATE);
    private final NotificationModel mNotifications = new NotificationModel();
    private final StopwatchModel mModel = model();

    @Before
    public void setUp() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        mNotifications.setApplicationInForeground(true);
    }

    /** A new model reads what the last one saved, as after a restart of the app. */
    private StopwatchModel model() {
        return new StopwatchModel(mContext, mPrefs, mNotifications);
    }

    private static void pass(long millis) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(millis));
    }

    @Test
    public void itCountsWhileRunningAndHoldsWhilePaused() {
        mModel.setStopwatch(mModel.getStopwatch().start());
        pass(3000);
        assertEquals(3000, mModel.getStopwatch().getTotalTime());
        mModel.setStopwatch(mModel.getStopwatch().pause());
        pass(5000);
        assertEquals(3000, mModel.getStopwatch().getTotalTime());
        mModel.setStopwatch(mModel.getStopwatch().start());
        pass(1000);
        assertEquals(4000, mModel.getStopwatch().getTotalTime());
        assertEquals("lost by a restart of the app", 4000, model().getStopwatch().getTotalTime());
        assertTrue(mModel.isAnyStopwatchRunning());
    }

    @Test
    public void lapsAreTimedSavedAndClearedByAReset() {
        assertNull("a stopped stopwatch has no laps", mModel.addLap());
        mModel.setStopwatch(mModel.getStopwatch().start());
        pass(2000);
        assertEquals(2000, mModel.addLap().getLapTime());
        pass(500);
        final Lap second = mModel.addLap();
        assertEquals(2, second.getLapNumber());
        assertEquals(500, second.getLapTime());
        assertEquals(2500, second.getAccumulatedTime());
        assertEquals(2000, mModel.getLongestLapTime());
        assertEquals(300, mModel.getCurrentLapTime(2800));
        assertEquals(2, model().getLaps().size());

        mModel.setStopwatch(mModel.getStopwatch().reset());
        assertTrue(mModel.getLaps().isEmpty());
        assertTrue(model().getLaps().isEmpty());
    }

    @Test
    public void lapsStopAtTheLimit() {
        mModel.setStopwatch(mModel.getStopwatch().start());
        for (int i = 0; i < 98; i++) {
            pass(10);
            assertNotNull(mModel.addLap());
        }
        assertFalse(mModel.canAddMoreLaps());
        assertNull(mModel.addLap());
        assertEquals(98, mModel.getLaps().size());
    }

    @Test
    public void severalStopwatchesRunOnTheirOwn() {
        final List<String> heard = new ArrayList<>();
        mModel.addStopwatchListener(new StopwatchListener() {
            @Override
            public void stopwatchUpdated(Stopwatch before, Stopwatch after) {
                heard.add("updated " + after.getId());
            }

            @Override
            public void stopwatchAdded(Stopwatch stopwatch) {
                heard.add("added " + stopwatch.getId());
            }

            @Override
            public void stopwatchRemoved(Stopwatch stopwatch) {
                heard.add("removed " + stopwatch.getId());
            }
        });
        final int first = mModel.getStopwatch().getId();
        final int second = mModel.addStopwatch("Run").getId();
        assertEquals("a new stopwatch is selected", second, mModel.getSelectedStopwatchId());
        mModel.setStopwatch(mModel.getStopwatch(second).start());
        pass(1000);
        assertEquals(0, mModel.getStopwatch(first).getTotalTime());
        assertEquals(second, model().getSelectedStopwatchId());

        mModel.removeStopwatch(mModel.getStopwatch(second));
        assertEquals(1, mModel.getStopwatches().size());
        assertEquals(first, mModel.getSelectedStopwatchId());
        assertEquals(List.of("added " + second, "updated " + second, "removed " + second), heard);

        // The last one is reset, never removed.
        mModel.setStopwatch(mModel.getStopwatch(first).start());
        pass(1000);
        mModel.removeStopwatch(mModel.getStopwatch(first));
        assertEquals(1, mModel.getStopwatches().size());
        assertTrue(mModel.getStopwatch().isReset());
    }

    @Test
    public void pausingWritesTheTimeToTheLog() {
        mModel.setStopwatch(mModel.getStopwatch().setLabel("Run").start());
        pass(65_000);
        mModel.setStopwatch(mModel.getStopwatch().pause());
        // The paused time is in the log already: a reset adds nothing.
        mModel.setStopwatch(mModel.getStopwatch().reset());
        try (Cursor c = mContext.getContentResolver().query(
            Uri.parse("content://" + ClockContract.AUTHORITY + "/event_log"),
            new String[]{"alarm_label", "details"}, "event_type = ?",
            new String[]{EventLogStore.EVENT_STOPWATCH_STOPPED}, null)) {
            assertEquals(1, c.getCount());
            assertTrue(c.moveToFirst());
            assertEquals("Run", c.getString(0));
            assertTrue(c.getString(1), c.getString(1).contains("65000 ms"));
        }
    }

    @Test
    public void theNotificationShowsOnlyWhileTheAppIsClosedAndAStopwatchHasTime() {
        final NotificationManager nm = mContext.getSystemService(NotificationManager.class);
        final int id = mNotifications.getStopwatchNotificationId();
        mModel.setStopwatch(mModel.getStopwatch().start());
        assertNull(Shadows.shadowOf(nm).getNotification(id));

        mNotifications.setApplicationInForeground(false);
        mModel.updateNotification();
        assertNotNull(Shadows.shadowOf(nm).getNotification(id));

        mModel.setStopwatch(mModel.getStopwatch().reset());
        assertNull(Shadows.shadowOf(nm).getNotification(id));
    }
}
