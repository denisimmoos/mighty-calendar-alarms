// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.utils.BackupAndRestoreUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Issue #131: a backup saves every timer as reset. It must come back with its whole length, not with
 * the time it had left when the backup was made; also from backups made before the fix.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TimerRestoreTest {

    private static final long LENGTH = 600_000L;

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final SharedPreferences mPrefs = DeskClockApplication.getDefaultSharedPreferences(mContext);

    private static Timer timer(Timer.State state, long total, long remaining) {
        return new Timer(-1, state, LENGTH, total, Timer.UNUSED, Timer.UNUSED, remaining, "Tea", "60", false);
    }

    private void restore(byte[] json) throws Exception {
        BackupAndRestoreUtils.readJson(mContext, mPrefs, new ByteArrayInputStream(json));
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private void assertWhole(int count) {
        final List<Timer> timers = TimerDAO.getTimers(mPrefs);
        assertEquals(count, timers.size());
        for (Timer timer : timers) {
            assertTrue(timer.isReset());
            assertEquals(LENGTH, timer.getLength());
            assertEquals(LENGTH, timer.getTotalLength());
            assertEquals(LENGTH, timer.getRemainingTime());
        }
    }

    @Test(timeout = 120000)
    public void pausedRunningAndExpiredTimersComeBackWhole() throws Exception {
        TimerDAO.addTimer(mPrefs, timer(Timer.State.PAUSED, LENGTH, 192_000L));
        // Running, with a minute added.
        TimerDAO.addTimer(mPrefs, timer(Timer.State.RESET, LENGTH, LENGTH).start().setRemainingTimeTo(LENGTH + 60_000L));
        TimerDAO.addTimer(mPrefs, timer(Timer.State.RUNNING, LENGTH, 0).expire());
        TimerDAO.addTimer(mPrefs, timer(Timer.State.RESET, LENGTH, LENGTH));

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupAndRestoreUtils.settingsToJsonStream(mContext, mPrefs, mPrefs.getAll(), out);
        restore(out.toByteArray());

        assertWhole(4);
    }

    /** The file of an older version: an expired timer, saved as reset without any time left. */
    @Test(timeout = 120000)
    public void aTimerFromAnOldBackupFileComesBackWhole() throws Exception {
        restore(("{\"Boolean settings\":{\"delete_after_use_0\":false},"
            + "\"String settings\":{\"timer_label_0\":\"Tea\",\"timer_button_time0\":\"60\"},"
            + "\"Integer settings\":{\"timer_state_0\":" + Timer.State.RESET.getValue() + ",\"next_timer_id\":1},"
            + "\"Long settings\":{\"timer_setup_timet_0\":600000,\"timer_original_timet_0\":0,"
            + "\"timer_time_left_0\":0},"
            + "\"Timers IDs\":[\"0\"]}").getBytes(StandardCharsets.UTF_8));

        assertWhole(1);
    }

    /** Timers on the phone that are not reset keep the time they had left. */
    @Test
    public void aPausedTimerOnThePhoneKeepsItsTime() {
        TimerDAO.addTimer(mPrefs, timer(Timer.State.PAUSED, LENGTH + 5_000L, 192_000L));

        final Timer timer = TimerDAO.getTimers(mPrefs).get(0);
        assertEquals(LENGTH + 5_000L, timer.getTotalLength());
        assertEquals(192_000L, timer.getRemainingTime());
    }
}
