// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.stats.DeviceStats;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.BackupAndRestoreUtils;
import com.best.deskclock.utils.Utils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Issue #132: a damaged backup changes nothing, or everything else in it comes back and the restore
 * names what did not.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DamagedBackupRestoreTest {

    private static final String FONT = "general_font_1234";

    @Rule
    public TemporaryFolder mTemp = new TemporaryFolder();

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final SharedPreferences mPrefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
    private final BackupRestoreFragment mFragment = new BackupRestoreFragment();

    @Before
    public void setUp() {
        mFragment.mPrefs = mPrefs;
    }

    @After
    public void tearDown() throws Exception {
        BackupAndRestoreUtils.failedRestoreParts = List.of();
        AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
    }

    private JSONObject backup() throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupAndRestoreUtils.settingsToJsonStream(mContext, mPrefs, mPrefs.getAll(), out);
        return new JSONObject(out.toString("UTF-8"));
    }

    private Set<Integer> restore(JSONObject json) throws Exception {
        return BackupAndRestoreUtils.readJson(mContext, mPrefs,
            new ByteArrayInputStream(json.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private Uri zip(JSONObject json, String fileName, byte[] data) throws IOException {
        final File file = mTemp.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("settings.json"));
            zip.write(json.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(fileName));
            zip.write(data);
            zip.closeEntry();
        }
        return Uri.fromFile(file);
    }

    private static void write(File file, String text) throws IOException {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    @Test(timeout = 120000)
    public void aBrokenBackupLeavesSettingsAndFontsAlone() throws Exception {
        final File font = new File(Utils.getSafeStorageContext(mContext).getFilesDir(), "general_font_old");
        write(font, "old font");
        mPrefs.edit().putString(PreferencesKeys.KEY_GENERAL_FONT, font.getPath())
            .putInt("key_shake_intensity", 9).commit();
        final Uri broken = zip(backup().put("Timers IDs", "0"), FONT, new byte[]{1});

        assertThrows(IOException.class, () -> mFragment.restoreBackup(mContext, broken));

        assertTrue(font.isFile());
        assertEquals(font.getPath(), mPrefs.getString(PreferencesKeys.KEY_GENERAL_FONT, null));
        assertEquals(9, mPrefs.getInt("key_shake_intensity", 0));
    }

    /** Values of a wrong type are left out: reading them would crash the app at every start. */
    @Test(timeout = 120000)
    public void valuesOfAWrongTypeAreLeftOutAndNamed() throws Exception {
        mPrefs.edit().clear().putString("key_theme", "0").putInt("my_unknown_number", 1).commit();
        final JSONObject json = backup();
        json.getJSONObject("Boolean settings").put("key_theme", true).put("key_vibrations", "yes")
            .put("key_toolbar_title", false).put("key_visible_tabs", true);
        json.getJSONObject("Integer settings").put("key_shake_intensity", "many").put("key_dark_mode", 3)
            .put("key_snooze_title_color", 5_000_000_000L).put("key_wifi_seen_minutes", 45);
        json.getJSONObject("Long settings").put("timer_state_0", 4).put("key_default_calendar_id", 12);
        json.getJSONObject("String settings").put("key_card_border", "true").put("my_unknown_number", "1");
        json.getJSONObject("Float settings").put("test_float", 0.5).put("key_alarm_blur_intensity", 0.5);
        json.getJSONObject("String set settings").put("stopwatches_list", new JSONArray().put("one"));
        json.put("Timers IDs", new JSONArray().put(new JSONObject()));

        final Set<Integer> failed = restore(json);

        assertEquals(Set.of(R.string.settings), failed);
        for (String key : List.of("key_vibrations", "key_shake_intensity", "key_dark_mode", "key_snooze_title_color",
            "timer_state_0", "key_card_border", "key_alarm_blur_intensity", "timers_list",
            "stopwatches_list")) {
            assertFalse(key, mPrefs.contains(key));
        }
        assertEquals("0", mPrefs.getString("key_theme", null));
        // Not a setting of the app, but it was a number on this phone.
        assertEquals(1, mPrefs.getInt("my_unknown_number", 0));
        assertFalse(mPrefs.getStringSet("key_visible_tabs", Set.of()).isEmpty());
        // Everything else comes back.
        assertFalse(mPrefs.getBoolean("key_toolbar_title", true));
        assertEquals(45, mPrefs.getInt("key_wifi_seen_minutes", 0));
        assertEquals(12L, mPrefs.getLong("key_default_calendar_id", 0));
        assertEquals(0.5f, mPrefs.getFloat("test_float", 0), 0);
    }

    @Test(timeout = 120000)
    public void aDamagedProfileDoesNotStopTheNextOneAndIsNamed() throws Exception {
        final ContentResolver cr = mContext.getContentResolver();
        for (String name : List.of("First", "Second", "Third")) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = name;
            profile.addProfile(cr);
        }
        final JSONObject json = backup();
        json.getJSONArray("Calendar alarm profiles").getJSONObject(0).put("name", JSONObject.NULL);
        json.getJSONArray("Calendar alarm profiles").put(1, "not a profile");

        final Set<Integer> failed = restore(json);

        assertEquals(Set.of(R.string.deleted_profiles_list_category_title), failed);
        final List<CalendarProfile> profiles = CalendarProfile.getProfiles(cr);
        assertEquals(1, profiles.size());
        assertEquals("Third", profiles.get(0).name);
    }

    @Test(timeout = 120000)
    public void damagedPartsOutsideTheMainSettingsAreNamedAndKept() throws Exception {
        DeviceStats.reset(mContext);
        DeviceStats.onAlarmFired(mContext);
        final JSONObject json = backup();
        json.getJSONObject("Mighty settings").put("backup", 1).put("stats", "x").put("globalMute", new JSONArray());

        assertEquals(Set.of(R.string.mighty_category_backup, R.string.mighty_category_stats, R.string.quiet_time_title),
            restore(json));
        assertEquals(1, DeviceStats.getTotalRingCount(mContext));
    }

    /** Fonts and images go where picked ones are, so the alarm screen has them before the unlock. */
    @Test(timeout = 120000)
    public void fontsAreRestoredToDeviceProtectedStorage() throws Exception {
        final Context device = Utils.getSafeStorageContext(mContext);
        final File oldHere = new File(mContext.getFilesDir(), "general_font_old");
        final File oldThere = new File(device.getFilesDir(), "alarm_font_old");
        write(oldHere, "old");
        write(oldThere, "old");

        final List<Integer> failed = mFragment.restoreBackup(mContext, zip(backup(), FONT, new byte[]{1, 2, 3}));

        assertTrue(failed.isEmpty());
        final File font = new File(device.getFilesDir(), FONT);
        assertEquals(font.getAbsolutePath(), mPrefs.getString(PreferencesKeys.KEY_GENERAL_FONT, null));
        assertEquals(3, font.length());
        assertFalse(oldHere.exists());
        assertFalse(oldThere.exists());
    }

    /** A file that can't be written is named; the settings and the other files still come back. */
    @Test(timeout = 120000)
    public void aFontThatCanNotBeWrittenIsNamed() throws Exception {
        assertTrue(new File(Utils.getSafeStorageContext(mContext).getFilesDir(), FONT + "/in_the_way").mkdirs());
        mPrefs.edit().putInt("key_shake_intensity", 9).commit();

        final List<Integer> failed = mFragment.restoreBackup(mContext, zip(backup(), FONT, new byte[]{1, 2, 3}));

        assertEquals(List.of(R.string.restore_part_files), failed);
        assertEquals(9, mPrefs.getInt("key_shake_intensity", 0));
        assertFalse(mPrefs.contains(PreferencesKeys.KEY_GENERAL_FONT));
    }

    @Test(timeout = 120000)
    public void theDialogNamesTheFailedParts() throws Exception {
        BackupAndRestoreUtils.failedRestoreParts = List.of(R.string.mighty_category_stats,
            R.string.deleted_profiles_list_category_title);
        final ActivityController<SettingsActivity> controller =
            Robolectric.buildActivity(SettingsActivity.class).setup();
        ShadowLooper.idleMainLooper();
        controller.get().getSupportFragmentManager().beginTransaction()
            .replace(R.id.content_frame, mFragment).commitNow();
        final AlertDialog dialog = mFragment.restartAppDialog(mContext, false);
        dialog.show();
        ShadowLooper.idleMainLooper();

        assertEquals("Restore incomplete", ((TextView) dialog.findViewById(R.id.dialog_title)).getText().toString());
        final String message = ((TextView) dialog.findViewById(R.id.dialog_message)).getText().toString();
        assertTrue(message, message.startsWith("These parts could not be restored completely: Statistics, Profiles."));
        dialog.dismiss();
        controller.pause().stop().destroy();
    }
}
