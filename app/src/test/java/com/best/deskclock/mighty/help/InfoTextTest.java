// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.help;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;
import android.view.ContextThemeWrapper;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Locale;

/** Help texts: first line shown, the rest behind More; short first lines in English and German. */
@RunWith(RobolectricTestRunner.class)
/* Android 8, 16 and 17. */
@Config(sdk = {26, 36, 37}, qualifiers = "en-rUS")
public class InfoTextTest {

    /** Every help text that opens with More. */
    private static final int[] EXPANDABLE = {
        R.string.alarm_log_info, R.string.calendar_sync_interval_warning,
        R.string.calendar_sync_interval_warning_short, R.string.calendar_sync_interval_info,
        R.string.calendars_series_info, R.string.deleted_profiles_info, R.string.morning_agenda_info,
        R.string.quiet_time_info, R.string.task_lists_info, R.string.task_lists_info_lists,
        R.string.task_lists_info_alarm, R.string.task_lists_info_regex, R.string.task_lists_info_links,
        R.string.task_lists_info_backup, R.string.wifi_seen_info, R.string.calendar_alarm_escalation_help,
        R.string.task_list_help, R.string.tasker_help, R.string.task_list_edit_hint,
        R.string.task_list_coupling_hint,
    };

    /** Texts that must show whole: input helper text, a text with its own tap action, short ones. */
    private static final int[] WHOLE = {
        R.string.calendar_alarm_max_duration_help, R.string.calendar_alarm_sound_wifi_help,
        R.string.task_lists_info_limits, R.string.task_lists_import_summary,
    };

    private static final int MAX_FIRST_LINE = 110;
    private static final int MAX_HIDDEN_LINES = 6;
    private static final int MAX_TEXT = 300;

    private final Context mContext = new ContextThemeWrapper(
        ApplicationProvider.getApplicationContext(), R.style.Theme_DeskClock);

    @Test
    public void splitIndex_findsTheFirstBlankLineOnly() {
        assertEquals(5, InfoText.splitIndex("Short\n\nMore\n\nEven more"));
        assertEquals(-1, InfoText.splitIndex("One line\nTwo lines"));
        assertEquals(-1, InfoText.splitIndex(null));
        assertEquals(-1, InfoText.splitIndex(""));
        assertEquals(-1, InfoText.splitIndex("\n\nNo first line"));
        assertEquals(-1, InfoText.splitIndex("Nothing after it\n\n"));
    }

    @Test
    public void build_showsFirstLineAndMoreThenEverythingAndLess() {
        final String full = "First line.\n\nHidden one.\nHidden two.";
        final String collapsed = InfoText.build(mContext, full, false).toString();
        assertEquals("First line.\n" + mContext.getString(R.string.info_more), collapsed);
        final String expanded = InfoText.build(mContext, full, true).toString();
        assertEquals(full + "\n" + mContext.getString(R.string.info_less), expanded);
        assertEquals("Plain text", InfoText.build(mContext, "Plain text", false).toString());
    }

    @Test
    public void infoPreference_tapOpensAndClosesTheRest() {
        final InfoPreference preference = new InfoPreference(mContext, null);
        preference.setSummary("First.\n\nSecond.");
        assertTrue(preference.isSelectable());
        assertFalse(preference.getSummary().toString().contains("Second."));
        preference.performClick();
        assertTrue(preference.isExpanded());
        assertTrue(preference.getSummary().toString().contains("Second."));
        preference.performClick();
        assertFalse(preference.isExpanded());
        assertEquals("First.\n\nSecond.", preference.getFullSummary().toString());
    }

    @Test
    public void infoPreference_withoutRestIsNotTappable() {
        final InfoPreference preference = new InfoPreference(mContext, null);
        preference.setSummary(R.string.task_lists_info_limits);
        assertFalse(preference.isSelectable());
        assertEquals(mContext.getString(R.string.task_lists_info_limits), preference.getSummary().toString());
    }

    @Test
    public void infoTextView_tapOpensAndClosesTheRest() {
        final InfoTextView view = new InfoTextView(mContext, null);
        view.setText("First.\n\nSecond.");
        assertFalse(view.getText().toString().contains("Second."));
        view.performClick();
        assertTrue(view.isExpanded());
        assertTrue(view.getText().toString().contains("Second."));
        view.setText("New text");
        assertFalse(view.isExpanded());
        assertEquals("New text", view.getText().toString());
        assertFalse(view.isClickable());
    }

    @Test
    public void helpTexts_englishAndGerman_followTheStyle() {
        for (Locale locale : new Locale[]{Locale.US, Locale.GERMAN}) {
            final Context context = localized(locale);
            for (int id : EXPANDABLE) {
                final String text = context.getString(id);
                final String name = locale + " " + context.getResources().getResourceEntryName(id);
                final int split = InfoText.splitIndex(text);
                assertTrue(name + ": needs a first line and a rest", split > 0);
                assertTrue(name + ": first line too long", split <= MAX_FIRST_LINE);
                final String rest = text.substring(split + InfoText.SEPARATOR.length());
                assertTrue(name + ": too many hidden lines", rest.split("\n").length <= MAX_HIDDEN_LINES);
            }
            for (int id : WHOLE) {
                final String name = locale + " " + context.getResources().getResourceEntryName(id);
                assertFalse(name + ": must show whole", InfoText.hasMore(context.getString(id)));
            }
        }
    }

    /** No text in the app is a wall of words; expandable help may be longer, it shows one line first. */
    @Test
    public void allTexts_englishAndGerman_stayShort() throws Exception {
        final java.util.Set<Integer> exempt = new java.util.HashSet<>();
        for (int id : EXPANDABLE) {
            exempt.add(id);
        }
        // Welcome screen lists (HTML bullets), the maintainer's own statement, spoken timer texts.
        for (String name : new String[]{"first_launch_main_feature_message", "first_launch_important_info_message",
            "keep_android_open_message", "keep_android_open_message_italic", "task_lists_import_format",
            "location_permission_dialog_text", "contacts_permission_dialog_text"}) {
            exempt.add(R.string.class.getField(name).getInt(null));
        }
        for (Locale locale : new Locale[]{Locale.US, Locale.GERMAN}) {
            final Context context = localized(locale);
            for (java.lang.reflect.Field field : R.string.class.getFields()) {
                final int id = field.getInt(null);
                if (exempt.contains(id) || field.getName().startsWith("timer_notifications")
                    || field.getName().equals("hours_minutes_seconds")
                    || field.getName().startsWith("abc_") || field.getName().startsWith("m3_")
                    || field.getName().startsWith("mtrl_") || field.getName().startsWith("material_")) {
                    continue;
                }
                final String text;
                try {
                    text = context.getString(id);
                } catch (android.content.res.Resources.NotFoundException e) {
                    continue;
                }
                assertTrue(locale + " " + field.getName() + " is too long (" + text.length() + ")",
                    text.length() <= MAX_TEXT);
            }
        }
    }

    private Context localized(Locale locale) {
        final Configuration configuration = new Configuration(mContext.getResources().getConfiguration());
        configuration.setLocale(locale);
        return mContext.createConfigurationContext(configuration);
    }
}
