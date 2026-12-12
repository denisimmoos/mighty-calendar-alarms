// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Talking to Tasker (#77): installed or not, permission, Tasker's settings, the run broadcast. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TaskerBridgeTest {

    private Application mContext;

    /** Tasker's settings as other apps read them: "true" or "false" per column. */
    public static final class FakeTaskerPrefs extends ContentProvider {
        static String sEnabled = "true";
        static String sAccess = "true";

        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
            final MatrixCursor c = new MatrixCursor(projection);
            c.addRow(new Object[]{TaskerBridge.PREF_ENABLED.equals(projection[0]) ? sEnabled : sAccess});
            return c;
        }

        @Override
        public String getType(Uri uri) {
            return null;
        }

        @Override
        public Uri insert(Uri uri, ContentValues values) {
            return null;
        }

        @Override
        public int delete(Uri uri, String selection, String[] args) {
            return 0;
        }

        @Override
        public int update(Uri uri, ContentValues values, String selection, String[] args) {
            return 0;
        }
    }

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        FakeTaskerPrefs.sEnabled = "true";
        FakeTaskerPrefs.sAccess = "true";
    }

    /** Installs a fake Tasker from the Play Store, with or without the permission to run tasks. */
    public static void installTasker(Application context, boolean permission) {
        final PackageInfo info = new PackageInfo();
        info.packageName = TaskerBridge.PACKAGE_MARKET;
        Shadows.shadowOf(context.getPackageManager()).installPackage(info);
        if (permission) {
            Shadows.shadowOf(context).grantPermissions(TaskerBridge.PERMISSION_RUN_TASKS);
        }
    }

    @Test
    public void withoutTaskerNothingIsStarted() {
        assertFalse(TaskerBridge.isInstalled(mContext));
        assertEquals(TaskerBridge.Status.NOT_INSTALLED, TaskerBridge.status(mContext));
        assertEquals(TaskerBridge.Status.NOT_INSTALLED, TaskerBridge.run(mContext, "Lights on", new LinkedHashMap<>()));
        assertTrue(Shadows.shadowOf(mContext).getBroadcastIntents().isEmpty());
    }

    @Test
    public void installedWithoutPermissionAsksForIt() {
        installTasker(mContext, false);
        assertEquals(TaskerBridge.PACKAGE_MARKET, TaskerBridge.installedPackage(mContext));
        assertEquals(TaskerBridge.Status.NO_PERMISSION, TaskerBridge.status(mContext));
    }

    @Test
    public void unreadableSettingsDoNotBlock() {
        installTasker(mContext, true);
        assertEquals(TaskerBridge.Status.OK, TaskerBridge.status(mContext));
    }

    @Test
    public void taskerSettingsAreChecked() {
        installTasker(mContext, true);
        Robolectric.setupContentProvider(FakeTaskerPrefs.class, TaskerBridge.PACKAGE_DIRECT);
        assertEquals(TaskerBridge.Status.OK, TaskerBridge.status(mContext));
        FakeTaskerPrefs.sAccess = "false";
        assertEquals(TaskerBridge.Status.ACCESS_BLOCKED, TaskerBridge.status(mContext));
        FakeTaskerPrefs.sEnabled = "false";
        assertEquals(TaskerBridge.Status.TASKER_OFF, TaskerBridge.status(mContext));
    }

    @Test
    public void runSendsTheTaskWithItsVariablesToTaskerOnly() {
        installTasker(mContext, true);
        final Map<String, String> variables = new LinkedHashMap<>();
        variables.put("mca_trigger", "start");
        variables.put("MCA_Title", "Alarm: Dentist");
        assertEquals(TaskerBridge.Status.OK, TaskerBridge.run(mContext, "Lights on", variables));

        final List<Intent> sent = Shadows.shadowOf(mContext).getBroadcastIntents();
        assertEquals(1, sent.size());
        final Intent intent = sent.get(0);
        assertEquals(TaskerBridge.ACTION_TASK, intent.getAction());
        assertEquals(TaskerBridge.PACKAGE_MARKET, intent.getPackage());
        assertEquals("Lights on", intent.getStringExtra(TaskerBridge.EXTRA_TASK_NAME));
        assertEquals(List.of("%mca_trigger", "%mca_title"), intent.getStringArrayListExtra(TaskerBridge.EXTRA_VAR_NAMES));
        assertEquals(List.of("start", "Alarm: Dentist"), intent.getStringArrayListExtra(TaskerBridge.EXTRA_VAR_VALUES));
        assertTrue(intent.getDataString().startsWith("id:"));
    }

    @Test
    public void twoRunsOfTheSameTaskStayApart() {
        final Intent a = TaskerBridge.createRunIntent(null, "T", new LinkedHashMap<>());
        final Intent b = TaskerBridge.createRunIntent(null, "T", new LinkedHashMap<>());
        assertFalse(a.getDataString().equals(b.getDataString()));
    }

    @Test
    public void pickerResultGivesTheTaskName() {
        assertNull(TaskerBridge.pickedTask(null));
        assertNull(TaskerBridge.pickedTask(new Intent()));
        assertNull(TaskerBridge.pickedTask(new Intent().setData(Uri.parse(" "))));
        assertEquals("Lights on", TaskerBridge.pickedTask(new Intent().setData(Uri.parse("Lights on"))));
    }

    @Test
    public void helpIntentsGoToTaskerAndItsWebsite() {
        installTasker(mContext, true);
        assertEquals(TaskerBridge.ACTION_TASK_SELECT, TaskerBridge.createPickIntent(mContext).getAction());
        assertEquals(TaskerBridge.PACKAGE_MARKET, TaskerBridge.createPickIntent(mContext).getPackage());
        final Intent prefs = TaskerBridge.createAccessSettingsIntent(mContext);
        assertEquals(TaskerBridge.PREFS_TAB_MISC, prefs.getIntExtra(TaskerBridge.EXTRA_PREFS_TAB, -1));
        assertEquals("https://tasker.joaoapps.com", TaskerBridge.createWebsiteIntent().getDataString());
    }
}
