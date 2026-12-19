// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.text.format.DateFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.mighty.stats.DeviceStats;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.WidgetUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Statistics from the alarm log for empty widgets (#113): the Next alarm widget without an
 * upcoming alarm, and the Today widget when the screen shown has no alarms. Worked out only when
 * a widget is built, which happens anyway: no wake-ups of its own, except one at the end of an
 * "Off until".
 */
public final class WidgetStats extends BroadcastReceiver {

    /** Settings > Widgets > Statistics when empty. In the backup. */
    public static final String KEY_ENABLED = "key_widget_stats_enabled";
    /** "Off until" of the switch, 0 if none. In the backup. */
    public static final String KEY_OFF_UNTIL = "key_widget_stats_off_until";
    public static final boolean DEFAULT_ENABLED = true;
    /** Device-only: which widgets show statistics now, so a calendar check refreshes only them. */
    private static final String SHOWN_PREFS = "widget_stats_shown";
    public static final String SHOWN_TODAY = "today";
    public static final String SHOWN_NEXT_ALARM = "next_alarm";

    private static final String ACTION_OFF_UNTIL_END = "com.best.deskclock.action.WIDGET_STATS_BACK_ON";

    /** The counts of one period. */
    public record Counts(int rang, int snoozed, int missed, int avgRingSeconds,
                         @Nullable String busiestProfile, int busiestCount) {
    }

    /** One line under the numbers of the Today widget, with its icon. */
    public record Line(int icon, String text) {
    }

    /**
     * The Next alarm widget: the headline, a line below it, and a small last line. Three short
     * lines rather than two long ones, so the widget's text can stay large.
     */
    public record NextAlarm(String headline, String detail, String footer) {
    }

    /**
     * The Today widget: three numbers with their caption (none on the Upcoming screen of a day
     * without alarms), then short lines, most important first.
     */
    public record Today(@Nullable Counts counts, @Nullable String caption, List<Line> lines) {
    }

    // ---------------------------------------------------------------------------------------
    // The switch

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context);
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, DEFAULT_ENABLED);
    }

    public static long getOffUntil(Context context) {
        return prefs(context).getLong(KEY_OFF_UNTIL, 0);
    }

    public static boolean isPaused(Context context, long now) {
        return getOffUntil(context) > now;
    }

    /** @return whether empty widgets show statistics now */
    public static boolean isOn(Context context, long now) {
        return isEnabled(context) && !isPaused(context, now);
    }

    /** Switches the statistics on or off; ends an "Off until". */
    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).remove(KEY_OFF_UNTIL).apply();
        changed(context);
    }

    /** Switches the statistics off until {@code end}; they come back by themselves. */
    public static void offUntil(Context context, long end) {
        prefs(context).edit().putBoolean(KEY_ENABLED, true).putLong(KEY_OFF_UNTIL, end).apply();
        changed(context);
    }

    private static void changed(Context context) {
        schedule(context);
        WidgetUtils.updateAllDigitalWidgets(context);
    }

    /**
     * Plans the widgets' refresh at the end of an "Off until". Not a wake-up: a widget can wait
     * until the screen is on. Safe to call often, for example after a restore.
     */
    public static void schedule(Context context) {
        try {
            final AlarmManager am = context.getSystemService(AlarmManager.class);
            final Intent intent = new Intent(context, WidgetStats.class).setAction(ACTION_OFF_UNTIL_END);
            final PendingIntent pi = PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            final long end = getOffUntil(context);
            if (isEnabled(context) && end > System.currentTimeMillis()) {
                am.set(AlarmManager.RTC, end + 1000, pi);
            } else {
                am.cancel(pi);
            }
        } catch (Exception e) {
            LogUtils.e("WidgetStats: could not plan the end of Off until", e);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_OFF_UNTIL_END.equals(intent.getAction())) {
            WidgetUtils.updateAllDigitalWidgets(context);
        }
    }

    /** Notes whether a kind of widget shows statistics now; see {@link #afterCheck}. */
    public static void noteShown(Context context, String widget, boolean shown) {
        final SharedPreferences prefs = DeskClockApplication.getDeviceSharedPreferences(context, SHOWN_PREFS);
        if (prefs.getBoolean(widget, false) != shown) {
            prefs.edit().putBoolean(widget, shown).apply();
        }
    }

    @VisibleForTesting
    static boolean isShown(Context context) {
        final SharedPreferences prefs = DeskClockApplication.getDeviceSharedPreferences(context, SHOWN_PREFS);
        return prefs.getBoolean(SHOWN_TODAY, false) || prefs.getBoolean(SHOWN_NEXT_ALARM, false);
    }

    /**
     * After a calendar check: widgets that show statistics get the new check time. Only those:
     * a check that changes nothing refreshes no widget otherwise.
     */
    static void afterCheck(Context context) {
        if (isShown(context) && isOn(context, System.currentTimeMillis())) {
            com.best.deskclock.base.AppExecutors.getMainThread().post(() -> WidgetUtils.updateAllDigitalWidgets(context));
        }
    }

    // ---------------------------------------------------------------------------------------
    // Counting

    private static DeviceStats.Logged logged(CalendarAlarmLog.Entry entry) {
        return new DeviceStats.Logged(entry.type == null ? "" : entry.type, entry.time, entry.rangSeconds,
            entry.profileName);
    }

    /**
     * Starts the counters since the start from the alarm log, once (#113). Reads the log, like
     * writing an entry does, so it runs where the log is written.
     */
    static void seedSinceStart(Context context) {
        if (DeviceStats.isSeeded(context)) {
            return;
        }
        final List<DeviceStats.Logged> logged = new ArrayList<>();
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntriesSince(context, CalendarProfile.INVALID_ID, 0)) {
            logged.add(logged(entry));
        }
        DeviceStats.seed(context, logged);
    }

    /** Counts an entry that is about to go into the alarm log in the counters since the start. */
    static void countSinceStart(Context context, CalendarAlarmLog.Entry entry) {
        try {
            seedSinceStart(context);
            DeviceStats.onLogged(context, logged(entry));
        } catch (RuntimeException e) {
            LogUtils.e("WidgetStats: could not count " + entry.type, e);
        }
    }

    /**
     * @param entries the log entries, any order
     * @param from    only entries from then on count
     * @param names   current profile names by id, see {@link CalendarAlarmLog#currentProfileNames}
     */
    @VisibleForTesting
    static Counts count(List<CalendarAlarmLog.Entry> entries, long from, Map<Long, String> names) {
        int rang = 0;
        int snoozed = 0;
        int missed = 0;
        long ringSeconds = 0;
        int dismissals = 0;
        final Map<Long, Integer> byProfile = new HashMap<>();
        final Map<Long, String> loggedNames = new HashMap<>();
        for (CalendarAlarmLog.Entry entry : entries) {
            if (entry.time < from || entry.type == null) {
                continue;
            }
            switch (entry.type) {
                case CalendarAlarmLog.RANG -> {
                    rang++;
                    byProfile.merge(entry.profileId, 1, Integer::sum);
                    if (entry.profileName != null) {
                        loggedNames.put(entry.profileId, entry.profileName);
                    }
                }
                case CalendarAlarmLog.SNOOZED, CalendarAlarmLog.AUTO_SNOOZED -> snoozed++;
                case CalendarAlarmLog.MISSED, CalendarAlarmLog.NOT_ANSWERED -> missed++;
                case CalendarAlarmLog.DISMISSED -> {
                    if (entry.rangSeconds > 0) {
                        ringSeconds += entry.rangSeconds;
                        dismissals++;
                    }
                }
                default -> {
                }
            }
        }
        long busiestId = -1;
        int busiestCount = 0;
        for (Map.Entry<Long, Integer> e : byProfile.entrySet()) {
            if (e.getValue() > busiestCount) {
                busiestId = e.getKey();
                busiestCount = e.getValue();
            }
        }
        String busiest = null;
        if (busiestCount > 0) {
            busiest = names.containsKey(busiestId) ? names.get(busiestId) : loggedNames.get(busiestId);
        }
        return new Counts(rang, snoozed, missed,
            dismissals == 0 ? 0 : (int) Math.round((double) ringSeconds / dismissals),
            busiest, busiest == null ? 0 : busiestCount);
    }

    /** @return whole days without a missed alarm since the start: since the last one, or the start */
    @VisibleForTesting
    static int daysWithoutMiss(Context context, long now) {
        final long last = DeviceStats.getLastMissed(context);
        final long since = last > 0 ? last : DeviceStats.getStatsSince(context);
        return (int) Math.max(0, TimeUnit.MILLISECONDS.toDays(now - since));
    }

    /** @return the counts since the start (#113): the device statistics, started from the log */
    @VisibleForTesting
    @WorkerThread
    static Counts sinceStart(Context context) {
        seedSinceStart(context);
        String busiest = null;
        int busiestCount = 0;
        for (Map.Entry<String, Integer> e : DeviceStats.profileRings(context).entrySet()) {
            if (e.getValue() > busiestCount || (e.getValue() == busiestCount && busiest != null
                    && e.getKey().compareTo(busiest) < 0)) {
                busiest = e.getKey();
                busiestCount = e.getValue();
            }
        }
        return new Counts(DeviceStats.getTotalRingCount(context), DeviceStats.getTotalSnoozeCount(context),
            DeviceStats.getTotalMissedCount(context), DeviceStats.getAverageRingSeconds(context),
            busiestCount > 0 ? busiest : null, busiestCount);
    }

    // ---------------------------------------------------------------------------------------
    // Texts

    /**
     * The Next alarm widget without an upcoming alarm, for example "412 alarms since 25 Nov",
     * "96 snoozes · 3 missed" and "No upcoming alarm". Reads the log once: off
     * the main thread if possible.
     */
    @NonNull
    @WorkerThread
    public static NextAlarm forNextAlarm(Context context, long now) {
        final Counts counts = sinceStart(context);
        final Resources res = context.getResources();
        final String headline = context.getString(R.string.widget_stats_headline,
            res.getQuantityString(R.plurals.widget_stats_alarms, counts.rang(), counts.rang()), since(context));
        final String detail = res.getQuantityString(R.plurals.widget_stats_snoozes, counts.snoozed(), counts.snoozed())
            + " · " + res.getQuantityString(R.plurals.widget_stats_missed, counts.missed(), counts.missed());
        // The last check is on the Today widget: here it made the small line wider than the widget.
        return new NextAlarm(headline, detail, context.getString(R.string.next_alarm_widget_title_no_alarm));
    }

    /**
     * The Today widget when the screen shown has no alarms. Reads the log, the profiles and the
     * next alarm: off the main thread.
     *
     * @param upcomingScreen  the Upcoming screen is shown, not the whole day
     * @param dayHadAlarms    today has alarms, only none still to come (Upcoming screen only)
     */
    @NonNull
    @WorkerThread
    public static Today forToday(Context context, long now, boolean upcomingScreen, boolean dayHadAlarms) {
        final Resources res = context.getResources();
        final List<Line> lines = new ArrayList<>();
        final Counts counts = sinceStart(context);
        if (upcomingScreen && dayHadAlarms) {
            // Today's alarms are over: the numbers since the start, today in one line, what comes next.
            final Counts today = count(CalendarAlarmLog.getEntriesSince(context,
                CalendarProfile.INVALID_ID, TodayAlarms.startOfDay(now)), 0, new HashMap<>());
            lines.add(new Line(R.drawable.ic_check, context.getString(R.string.widget_stats_today_line,
                res.getQuantityString(R.plurals.widget_stats_alarms, today.rang(), today.rang()),
                res.getQuantityString(R.plurals.widget_stats_snoozes, today.snoozed(), today.snoozed()),
                res.getQuantityString(R.plurals.widget_stats_missed, today.missed(), today.missed()))));
            addNextAlarm(context, now, lines);
            if (counts.avgRingSeconds() > 0) {
                lines.add(new Line(R.drawable.ic_tab_timer_static, context.getString(R.string.widget_stats_average,
                    CalendarAlarmLog.describeDuration(context, counts.avgRingSeconds()))));
            }
            return new Today(counts, context.getString(R.string.widget_stats_since_caption, since(context)), lines);
        }
        if (upcomingScreen) {
            // A day without alarms, Upcoming screen: the numbers since the start, what comes
            // next, and how long nothing was missed.
            addNextAlarm(context, now, lines);
            final int clean = daysWithoutMiss(context, now);
            if (clean > 0) {
                lines.add(new Line(R.drawable.ic_check,
                    res.getQuantityString(R.plurals.widget_stats_no_miss, clean, clean)));
            }
            addLastCheck(context, now, lines);
            return new Today(counts, context.getString(R.string.widget_stats_since_caption, since(context)), lines);
        }
        // A day without alarms, Today screen: everything since the start.
        if (counts.avgRingSeconds() > 0) {
            lines.add(new Line(R.drawable.ic_tab_timer_static, context.getString(R.string.widget_stats_average,
                CalendarAlarmLog.describeDuration(context, counts.avgRingSeconds()))));
        }
        if (counts.busiestProfile() != null) {
            lines.add(new Line(R.drawable.ic_tab_calendar_alarm, context.getString(R.string.widget_stats_busiest,
                counts.busiestProfile(), counts.busiestCount())));
        }
        addLastCheck(context, now, lines);
        return new Today(counts, context.getString(R.string.widget_stats_since_caption, since(context)), lines);
    }

    /**
     * The Today widget's third screen (#113): everything since the start, today in one line,
     * what comes next. Shown whatever today holds, also with "Statistics when empty" off.
     */
    @NonNull
    @WorkerThread
    public static Today forStatsScreen(Context context, long now) {
        final Resources res = context.getResources();
        final Counts counts = sinceStart(context);
        final List<Line> lines = new ArrayList<>();
        final Counts today = count(CalendarAlarmLog.getEntriesSince(context,
            CalendarProfile.INVALID_ID, TodayAlarms.startOfDay(now)), 0, new HashMap<>());
        lines.add(new Line(R.drawable.ic_check, context.getString(R.string.widget_stats_today_line,
            res.getQuantityString(R.plurals.widget_stats_alarms, today.rang(), today.rang()),
            res.getQuantityString(R.plurals.widget_stats_snoozes, today.snoozed(), today.snoozed()),
            res.getQuantityString(R.plurals.widget_stats_missed, today.missed(), today.missed()))));
        if (counts.avgRingSeconds() > 0) {
            lines.add(new Line(R.drawable.ic_tab_timer_static, context.getString(R.string.widget_stats_average,
                CalendarAlarmLog.describeDuration(context, counts.avgRingSeconds()))));
        }
        if (counts.busiestProfile() != null) {
            lines.add(new Line(R.drawable.ic_tab_calendar_alarm, context.getString(R.string.widget_stats_busiest,
                counts.busiestProfile(), counts.busiestCount())));
        }
        final int clean = daysWithoutMiss(context, now);
        if (clean > 0) {
            lines.add(new Line(R.drawable.ic_check, res.getQuantityString(R.plurals.widget_stats_no_miss, clean, clean)));
        }
        addNextAlarm(context, now, lines);
        addLastCheck(context, now, lines);
        return new Today(counts, context.getString(R.string.widget_stats_since_caption, since(context)), lines);
    }

    /** @return when the statistics start, for example "25 Nov" */
    private static String since(Context context) {
        return shortDate(context, DeviceStats.getStatsSince(context));
    }

    /** "Next alarm: Mon 07:30 · Stand-up", if there is one after today. */
    private static void addNextAlarm(Context context, long now, List<Line> lines) {
        try {
            final AlarmInstance next = AlarmStateManager.getNextRingingAlarm(context);
            if (next == null) {
                return;
            }
            final long time = next.getAlarmTime().getTimeInMillis();
            String text = DateFormat.format(DateFormat.getBestDateTimePattern(
                context.getResources().getConfiguration().getLocales().get(0), "EEE"), new Date(time))
                + " " + TodayAlarms.time(context, time);
            final CalendarAlarmInfo.Info info = CalendarAlarmInfo.forAlarm(context, next, now);
            if (info != null && info.title() != null && !info.title().isEmpty()) {
                text += " · " + info.title();
            }
            lines.add(new Line(R.drawable.ic_calendar_info_alarm,
                context.getString(R.string.widget_stats_next_alarm, text)));
        } catch (RuntimeException e) {
            LogUtils.w("WidgetStats: could not read the next alarm: " + e);
        }
    }

    private static void addLastCheck(Context context, long now, List<Line> lines) {
        final String check = lastCheck(context, now);
        if (check != null) {
            lines.add(new Line(R.drawable.ic_calendar_info_event, context.getString(R.string.widget_stats_checked, check)));
        }
    }

    /** @return when the calendars were last read: "13:20" today, "Fri 13:20" before; null if never */
    @Nullable
    @VisibleForTesting
    static String lastCheck(Context context, long now) {
        final long last = CalendarAlarmStatus.getLastCheck(context);
        if (last <= 0) {
            return null;
        }
        final String time = TodayAlarms.time(context, last);
        if (last >= TodayAlarms.startOfDay(now)) {
            return time;
        }
        return DateFormat.format(DateFormat.getBestDateTimePattern(
            context.getResources().getConfiguration().getLocales().get(0), "EEE"), new Date(last)) + " " + time;
    }

    /** @return for example "25 Nov", with the year if it is not this year's */
    private static String shortDate(Context context, long time) {
        final java.util.Calendar then = java.util.Calendar.getInstance();
        then.setTimeInMillis(time);
        final boolean thisYear = then.get(java.util.Calendar.YEAR) == java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        return DateFormat.format(DateFormat.getBestDateTimePattern(
            context.getResources().getConfiguration().getLocales().get(0), thisYear ? "dMMM" : "dMMMyyyy"),
            new Date(time)).toString();
    }
}
