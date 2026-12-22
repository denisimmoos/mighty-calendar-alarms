// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.BuildConfig;
import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.settings.PreferencesKeys;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.file.Files;
import java.util.Calendar;

/**
 * Issue #139: the release version writes the log file only while logging is switched on, the file
 * has a size limit, and event titles don't get into it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LogFileTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final File mFile = new File(
        mContext.createDeviceProtectedStorageContext().getFilesDir(), "log_utils_logs.txt");

    @Before
    public void setUp() throws Exception {
        awaitDisk();
        LogUtils.sDebugBuild = false;
        LogUtils.clearSavedLocalLogs(mContext);
    }

    @After
    public void tearDown() throws Exception {
        awaitDisk();
        LogUtils.sDebugBuild = BuildConfig.DEBUG;
        LogUtils.clearSavedLocalLogs(mContext);
    }

    private static void awaitDisk() throws Exception {
        AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private void setLogging(boolean on) {
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putBoolean(PreferencesKeys.KEY_DISPLAY_DEBUG_SETTINGS, on).commit();
    }

    @Test
    public void withLoggingOffNothingIsWritten() throws Exception {
        setLogging(false);
        LogUtils.i("info");
        LogUtils.w("warning");
        LogUtils.e("error", new IllegalStateException("test"));
        LogUtils.wtf("wtf");
        awaitDisk();
        assertFalse(mFile.exists());
    }

    @Test
    public void withLoggingOnTheFileKeepsTheNewestLinesBelowTheLimit() throws Exception {
        setLogging(true);
        final String filler = "x".repeat(1000);
        for (int i = 0; i < 2500; i++) {
            LogUtils.i("line %d %s", i, filler);
        }
        awaitDisk();

        assertTrue("size " + mFile.length(), mFile.length() <= LogUtils.MAX_LOG_FILE_BYTES);
        final String[] lines = LogUtils.getSavedLocalLogs(mContext).split("\n");
        assertTrue("too little is kept: " + lines.length, lines.length > 400);
        assertTrue(lines[lines.length - 1].contains("line 2499 "));
        // Whole lines, without a gap.
        for (int i = 0; i < lines.length; i++) {
            assertTrue(lines[i].contains("line " + (2500 - lines.length + i) + " "));
        }
    }

    @Test
    public void anOldFileGoesAwayOnlyWhileLoggingIsOff() throws Exception {
        Files.writeString(mFile.toPath(), "old\n");
        setLogging(true);
        LogUtils.deleteLogFileIfOff(mContext);
        awaitDisk();
        assertEquals("old\n", LogUtils.getSavedLocalLogs(mContext));

        setLogging(false);
        LogUtils.deleteLogFileIfOff(mContext);
        awaitDisk();
        assertFalse(mFile.exists());
    }

    @Test
    public void anAlarmInTheLogHasNoTitle() {
        final Alarm alarm = new Alarm(2030, Calendar.JANUARY, 1, 8, 0);
        alarm.label = "Alarm: Dentist";
        final AlarmInstance instance = alarm.createInstanceAfter(Calendar.getInstance());
        assertEquals("Alarm: Dentist", instance.mLabel);
        assertFalse(instance.toString().contains("Dentist"));
        assertFalse(alarm.toString().contains("Dentist"));
    }

    /** The message of a JSON error quotes the text it could not read. */
    @Test
    public void unreadableTextIsNotInTheLog() throws Exception {
        setLogging(true);
        try {
            new org.json.JSONArray("[{\"name\": \"Dentist\"");
            org.junit.Assert.fail("readable");
        } catch (org.json.JSONException e) {
            LogUtils.e("unreadable", new IllegalStateException(e));
        }
        awaitDisk();
        final String log = LogUtils.getSavedLocalLogs(mContext);
        assertTrue(log.contains("unreadable") && log.contains("JSONException"));
        assertFalse(log.contains("Dentist"));
    }
}
