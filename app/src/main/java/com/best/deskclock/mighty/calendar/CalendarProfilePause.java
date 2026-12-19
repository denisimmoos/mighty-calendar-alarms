// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Switches a calendar alarm profile off until a set time ("Off until"). At that time the profile
 * turns back on by itself; switching it on earlier, in any way, ends the pause.
 * <p>
 * The end is stored in the profile ({@link CalendarProfile#offUntil}), so it survives a restart
 * and is part of backups. Every calendar check turns on profiles whose pause has ended and plans an
 * exact wake-up for the next end, so the profile is on in time even with no other profile on.
 */
public final class CalendarProfilePause {

    /** A pause ends at most this far ahead. */
    public static final long MAX_PAUSE_MS = TimeUnit.DAYS.toMillis(366);

    private CalendarProfilePause() {
    }

    // Times for the picker

    /** @return the Monday after this week at 00:00: Sunday is still off. */
    public static long untilSunday(long now) {
        final Calendar c = startOfDay(now);
        do {
            c.add(Calendar.DAY_OF_YEAR, 1);
        } while (c.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY);
        return c.getTimeInMillis();
    }

    /**
     * @return the end of {@code weeks} work weeks (Monday to Friday): back on Saturday 00:00, so
     * weekend alarms ring. The current week counts when today is a work day; on
     * a weekend the first work week is the coming one.
     */
    public static long workWeeks(long now, int weeks) {
        final Calendar c = startOfDay(now);
        final int day = c.get(Calendar.DAY_OF_WEEK);
        if (day == Calendar.SATURDAY || day == Calendar.SUNDAY) {
            // The coming week.
            while (c.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) {
                c.add(Calendar.DAY_OF_YEAR, 1);
            }
        }
        while (c.get(Calendar.DAY_OF_WEEK) != Calendar.SATURDAY) {
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        c.add(Calendar.DAY_OF_YEAR, 7 * (weeks - 1));
        return c.getTimeInMillis();
    }

    /** @return {@code hours} from now, to the next full minute */
    public static long hoursFromNow(long now, int hours) {
        return ceilMinute(now + TimeUnit.HOURS.toMillis(hours));
    }

    /** @return tomorrow at 00:00 */
    public static long untilTomorrow(long now) {
        final Calendar c = startOfDay(now);
        c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    /** @return the same time of day {@code weeks} weeks from now (also across a clock change), to the minute */
    public static long weeksFromNow(long now, int weeks) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ceilMinute(now));
        c.add(Calendar.DAY_OF_YEAR, 7 * weeks);
        return c.getTimeInMillis();
    }

    /** @return the first day of next month at 00:00: the rest of this month is off */
    public static long untilEndOfMonth(long now) {
        final Calendar c = startOfDay(now);
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.add(Calendar.MONTH, 1);
        return c.getTimeInMillis();
    }

    /** @return the end brought into the allowed range: at least a minute ahead, at most a year */
    public static long clampEnd(long end, long now) {
        final long min = ceilMinute(now + TimeUnit.MINUTES.toMillis(1));
        return Math.max(min, Math.min(end, now + MAX_PAUSE_MS));
    }

    private static long ceilMinute(long time) {
        final long minute = TimeUnit.MINUTES.toMillis(1);
        return (time + minute - 1) / minute * minute;
    }

    private static Calendar startOfDay(long time) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    /** @return the end of a pause for the screens, for example "Mon, 7 Dec, 00:00" */
    public static String formatEnd(Context context, long end) {
        return android.text.format.DateUtils.formatDateTime(context, end,
            android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY | android.text.format.DateUtils.FORMAT_ABBREV_WEEKDAY
                | android.text.format.DateUtils.FORMAT_SHOW_DATE | android.text.format.DateUtils.FORMAT_ABBREV_MONTH
                | android.text.format.DateUtils.FORMAT_SHOW_TIME);
    }

    // Pausing and resuming

    /**
     * Switches the profile off until {@code until}. Runs in the background.
     */
    public static void pause(Context context, long profileId, long until) {
        final Context appContext = context.getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            final ContentResolver cr = appContext.getContentResolver();
            final CalendarProfile[] saved = new CalendarProfile[1];
            // Read and write while no calendar check runs, so it can't write back an older copy.
            CalendarAlarmSync.runExclusive(() -> {
                final CalendarProfile profile = CalendarProfile.getProfile(cr, profileId);
                if (profile != null) {
                    profile.enabled = false;
                    profile.offUntil = clampEnd(until, System.currentTimeMillis());
                    profile.updateProfile(cr);
                    saved[0] = profile;
                }
            });
            final CalendarProfile profile = saved[0];
            if (profile == null) {
                return;
            }
            CalendarAlarmLog.recordPause(appContext, profile, CalendarAlarmLog.PAUSED,
                String.valueOf(profile.offUntil));
            // "Off until" stops the profile's ringing and snoozed alarms too (#109).
            AlarmStateManager.dismissAllForProfileOff(appContext, profileId);
            // Also plans the wake-up at the end of the pause.
            CalendarAlarmSync.syncProfile(appContext, profileId);
            CalendarAlarmWorker.ensureScheduled(appContext);
        });
    }

    // Silence (bell on the profile card, #36)

    /**
     * Lets the profile's alarms ring silently until {@code until}, or until the sound is turned
     * back on with {@link CalendarProfile#SILENT_FOREVER}. Runs in the background.
     */
    public static void silence(Context context, long profileId, long until) {
        final Context appContext = context.getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            final ContentResolver cr = appContext.getContentResolver();
            final CalendarProfile[] saved = new CalendarProfile[1];
            CalendarAlarmSync.runExclusive(() -> {
                final CalendarProfile profile = CalendarProfile.getProfile(cr, profileId);
                if (profile != null) {
                    profile.silentUntil = until == CalendarProfile.SILENT_FOREVER
                        ? CalendarProfile.SILENT_FOREVER : clampEnd(until, System.currentTimeMillis());
                    profile.updateProfile(cr);
                    saved[0] = profile;
                }
            });
            final CalendarProfile profile = saved[0];
            if (profile == null) {
                return;
            }
            CalendarAlarmLog.recordPause(appContext, profile, CalendarAlarmLog.SILENCED,
                profile.silentUntil > 0 ? String.valueOf(profile.silentUntil) : "");
            // Plans the wake-up at the end of the silence; the widget and lists show it.
            CalendarAlarmSync.syncProfile(appContext, profileId);
        });
    }

    /** The bell is tapped while silent: the profile rings with sound again. Runs in the background. */
    public static void unsilence(Context context, long profileId) {
        final Context appContext = context.getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            final ContentResolver cr = appContext.getContentResolver();
            final CalendarProfile[] saved = new CalendarProfile[1];
            CalendarAlarmSync.runExclusive(() -> {
                final CalendarProfile profile = CalendarProfile.getProfile(cr, profileId);
                if (profile != null && profile.silentUntil != 0) {
                    profile.silentUntil = 0;
                    profile.updateProfile(cr);
                    saved[0] = profile;
                }
            });
            final CalendarProfile profile = saved[0];
            if (profile == null) {
                return;
            }
            CalendarAlarmLog.recordPause(appContext, profile, CalendarAlarmLog.SOUND_BACK,
                CalendarAlarmLog.RESUMED_MANUAL);
            CalendarAlarmSync.syncProfile(appContext, profileId);
        });
    }

    /**
     * The user switches a profile on that was off. Call before saving the profile as on, with the
     * profile as stored before; does nothing if it was already on.
     * <p>
     * Events that started while the profile was off fell into that time: they don't ring as
     * "arrived late" now. Before, this only held for a pause ("Off until"); after a plain switch
     * off, an event added to the calendar during that time rang right away when the profile was
     * switched on again, because no calendar check runs while every profile is off.
     * <p>
     * A paused profile also gets an entry in the alarm log that its pause ended early.
     */
    static void recordManualResume(Context context, CalendarProfile stored) {
        if (stored == null || stored.enabled) {
            return;
        }
        CalendarAlarmSync.markProfileChecked(context, stored.id, System.currentTimeMillis());
        if (stored.isPaused()) {
            CalendarAlarmLog.recordPause(context, stored, CalendarAlarmLog.RESUMED, CalendarAlarmLog.RESUMED_MANUAL);
        }
    }

    /**
     * Switches on the profiles whose pause has ended. Called at the start of every calendar check.
     *
     * @return {@code true} if a profile was switched on
     */
    static boolean resumeDue(Context context, List<CalendarProfile> profiles, long now) {
        boolean resumed = false;
        for (CalendarProfile profile : profiles) {
            // Only the end itself is written: this copy was read when the check started, and the
            // user may have changed the profile since.
            if (profile.isSilentUntil() && profile.silentUntil <= now
                && CalendarProfile.endSilence(context.getContentResolver(), profile.id, profile.silentUntil)) {
                profile.silentUntil = 0;
                CalendarAlarmLog.recordPause(context, profile, CalendarAlarmLog.SOUND_BACK,
                    CalendarAlarmLog.RESUMED_AUTO);
                LogUtils.i("CalendarProfilePause: profile " + profile.id + " rings with sound again");
            }
            if (profile.isPaused() && profile.offUntil <= now
                && CalendarProfile.endPause(context.getContentResolver(), profile.id, profile.offUntil)) {
                profile.enabled = true;
                profile.offUntil = 0;
                // Events that started during the pause must not ring now as "arrived late".
                CalendarAlarmSync.markProfileChecked(context, profile.id, now);
                CalendarAlarmLog.recordPause(context, profile, CalendarAlarmLog.RESUMED, CalendarAlarmLog.RESUMED_AUTO);
                LogUtils.i("CalendarProfilePause: profile " + profile.id + " is on again");
                resumed = true;
            }
        }
        return resumed;
    }

    /**
     * Global mute or Global off (Settings > Quiet time) was changed: plans the wake-up at the end
     * of Global off and updates the next alarm in the widgets. Runs in the background.
     */
    public static void globalChanged(Context context) {
        final Context appContext = context.getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            try {
                final List<CalendarProfile> profiles = CalendarProfile.getProfiles(appContext.getContentResolver());
                schedule(appContext, profiles);
                // Global off ends Focus; its end lets Focus start again.
                CalendarFocus.update(appContext, profiles);
                com.best.deskclock.alarms.AlarmStateManager.updateNextAlarm(appContext);
                // The Quiet time widget shows the same state as Settings > Quiet time.
                com.best.deskclock.widgets.QuietTimeAppWidgetProvider.refresh(appContext);
            } catch (Throwable e) {
                LogUtils.e("CalendarProfilePause: could not apply Quiet time", e);
            }
        });
    }

    /** @return when the next pause ends, or 0 if no profile is paused */
    static long nextEnd(List<CalendarProfile> profiles) {
        long next = 0;
        for (CalendarProfile profile : profiles) {
            if (profile.isPaused() && (next == 0 || profile.offUntil < next)) {
                next = profile.offUntil;
            }
            if (profile.isSilentUntil() && (next == 0 || profile.silentUntil < next)) {
                next = profile.silentUntil;
            }
        }
        return next;
    }

    /**
     * Plans the wake-up at the end of the next pause, or cancels it when nothing is paused.
     */
    static void schedule(Context context, List<CalendarProfile> profiles) {
        long next = nextEnd(profiles);
        // The end of Global off (Settings > Quiet time): the widget shows the next alarm again.
        final long globalOffEnd = GlobalMuteController.isOffActive(context)
            ? GlobalMuteController.getOffEndTime(context) : 0;
        if (globalOffEnd > 0 && globalOffEnd != GlobalMuteController.FOREVER
                && (next == 0 || globalOffEnd < next)) {
            next = globalOffEnd;
        }
        try {
            final AlarmManager am = context.getSystemService(AlarmManager.class);
            final PendingIntent intent = createPendingIntent(context);
            if (next == 0) {
                am.cancel(intent);
                return;
            }
            com.best.deskclock.utils.PermissionUtils.setWakeUp(context, am, next, intent);
        } catch (Exception e) {
            LogUtils.e("CalendarProfilePause: could not plan the end of a pause", e);
        }
    }

    private static PendingIntent createPendingIntent(Context context) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, ResumeReceiver.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Wakes up when a pause ends: the calendar check turns the profile on and sets its alarms. */
    public static final class ResumeReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            final Context appContext = context.getApplicationContext();
            final PendingResult result = goAsync();
            CalendarAlarmSync.EXECUTOR.execute(() -> {
                try {
                    CalendarAlarmSync.syncAll(appContext, CalendarAlarmLog.TRIGGER_OTHER);
                    // Global off may have ended: the next alarm shows again.
                    com.best.deskclock.alarms.AlarmStateManager.updateNextAlarm(appContext);
                    com.best.deskclock.widgets.QuietTimeAppWidgetProvider.refresh(appContext);
                } catch (Throwable e) {
                    LogUtils.e("CalendarProfilePause: check at the end of a pause failed", e);
                } finally {
                    // The regular checks stop while every profile is off; start them again.
                    CalendarAlarmWorker.ensureScheduled(appContext);
                    result.finish();
                }
            });
        }
    }
}
