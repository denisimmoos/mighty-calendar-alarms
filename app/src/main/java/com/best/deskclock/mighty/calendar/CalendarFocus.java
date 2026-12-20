package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.AlarmManager;
import android.app.AutomaticZenRule;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.Condition;
import android.service.notification.ZenPolicy;

import androidx.annotation.ChecksSdkIntAtLeast;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.VisibleForTesting;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.best.deskclock.DeskClock;
import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.PermissionUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Focus (#112): Do Not Disturb from the start to the end of each event of a profile with Focus
 * on. Planned from the events the calendar check stored, so a moved, shortened or deleted event
 * changes Focus at the next check.
 * <ul>
 * <li>Android 10 and newer: the app's own automatic rule "MCA Focus" (a mode of its own on
 * Android 15). The system puts back the user's own mode when it ends.</li>
 * <li>Android 8 and 9: the app sets the interruption filter itself and puts the one from before
 * back at the end, unless the user changed it meanwhile.</li>
 * </ul>
 * No Focus for all-day events (they have no end), single alarms switched off, paused or switched
 * off profiles, Global off, or while the profile's Wi-Fi check says "not near" at the start.
 */
public final class CalendarFocus {

    private static final String PREFS_NAME = "calendar_focus";
    /** Event row ids Focus is on for right now. */
    private static final String KEY_ACTIVE_IDS = "active_ids";
    /** Profile ids Focus is on for right now (profile cards). */
    private static final String KEY_ACTIVE_PROFILES = "active_profiles";
    /** When the current Focus began and ends, 0 when it is off. */
    private static final String KEY_ACTIVE_BEGIN = "active_begin";
    private static final String KEY_ACTIVE_END = "active_end";
    /** Event row ids the user ended Focus for ("End now", or Do Not Disturb turned off by hand). */
    private static final String KEY_ENDED_IDS = "ended_ids";
    /** Android 8 and 9: the filter before Focus, and the one Focus set. */
    private static final String KEY_PREVIOUS_FILTER = "previous_filter";
    private static final String KEY_SET_FILTER = "set_filter";
    /** Android 10+: id of the app's automatic rule. */
    private static final String KEY_RULE_ID = "rule_id";

    private static final String CHANNEL_ID = "calendar_focus";
    private static final int NOTIFICATION_ID = 0x0CA2F0C5;
    static final String ACTION_END_NOW = "com.best.deskclock.mighty.calendar.FOCUS_END_NOW";

    private CalendarFocus() {
    }

    /**
     * One event Focus is planned for. {@code id} names this occurrence: a moved event gets a new
     * row that may reuse the old row id, so the id also holds the event key, which has the start.
     */
    public record Window(String id, long profileId, String title, long begin, long end, int filter) {
        boolean contains(long now) {
            return begin <= now && now < end;
        }
    }

    /**
     * @return the id of the event's occurrence, see {@link Window}. It starts with the profile
     * id, so a "Focus off" line still names the profile after the event is gone.
     */
    static String id(CalendarAlarmEvent event) {
        return event.profileId + "/" + event.id + "/" + event.eventKey;
    }

    /** @return the profile id an {@link #id} starts with, {@link CalendarProfile#INVALID_ID} if none */
    static long profileOf(String id) {
        try {
            return Long.parseLong(id.substring(0, id.indexOf('/')));
        } catch (RuntimeException e) {
            return CalendarProfile.INVALID_ID;
        }
    }

    /**
     * What Focus does now: on with {@code activeIds} until {@code activeEnd}, or off (empty ids).
     * {@code nextWake} is the next start or end to look again, 0 if none.
     */
    public record Plan(Set<String> activeIds, Set<Long> activeProfiles, long activeBegin, long activeEnd, int filter,
                       @Nullable Window main, long nextWake) {
        public boolean isOn() {
            return !activeIds.isEmpty();
        }
    }

    /**
     * @return the events Focus is planned for, from now on: profiles on with Focus on, alarms
     * switched on, events with an end (not all-day). Empty while Global off is on.
     */
    @VisibleForTesting
    static List<Window> windows(List<CalendarProfile> profiles, List<CalendarAlarmEvent> events, long now,
                                boolean globalOff) {
        final List<Window> windows = new ArrayList<>();
        if (globalOff) {
            return windows;
        }
        final Map<Long, CalendarProfile> byId = new HashMap<>();
        for (CalendarProfile profile : profiles) {
            if (profile.enabled && !profile.isDeleted() && profile.isFocusOn(now)) {
                byId.put(profile.id, profile);
            }
        }
        if (byId.isEmpty()) {
            return windows;
        }
        for (CalendarAlarmEvent event : events) {
            final CalendarProfile profile = byId.get(event.profileId);
            if (profile == null || !event.userEnabled || event.end <= event.begin || event.end <= now) {
                continue;
            }
            windows.add(new Window(id(event), profile.id, event.title == null ? "" : event.title,
                event.begin, event.end, profile.focusFilter));
        }
        return windows;
    }

    /**
     * @param ended     event row ids the user ended Focus for
     * @param wasActive event row ids Focus was already on for: the Wi-Fi check only decides the
     *                  start, so a later check without a fresh scan doesn't end Focus
     * @param wifiSkips whether the Wi-Fi check of a profile keeps its alarms quiet right now
     */
    @VisibleForTesting
    static Plan plan(List<Window> windows, long now, Set<String> ended, Set<String> wasActive,
                     Predicate<Long> wifiSkips) {
        final Set<String> ids = new HashSet<>();
        final Set<Long> profiles = new HashSet<>();
        final Map<Long, Boolean> wifi = new HashMap<>();
        long activeBegin = 0;
        long activeEnd = 0;
        long nextWake = 0;
        boolean alarmsOnly = false;
        Window main = null;
        for (Window window : windows) {
            if (window.begin > now) {
                nextWake = earliest(nextWake, window.begin);
                continue;
            }
            if (!window.contains(now) || ended.contains(window.id)) {
                continue;
            }
            if (!wasActive.contains(window.id)
                && wifi.computeIfAbsent(window.profileId, wifiSkips::test)) {
                continue;
            }
            ids.add(window.id);
            profiles.add(window.profileId);
            nextWake = earliest(nextWake, window.end);
            alarmsOnly |= window.filter == CalendarProfile.FOCUS_ALARMS_ONLY;
            if (main == null || window.end > main.end) {
                main = window;
            }
            activeEnd = Math.max(activeEnd, window.end);
            activeBegin = earliest(activeBegin, window.begin);
        }
        final int filter = ids.isEmpty() || alarmsOnly
            ? CalendarProfile.FOCUS_ALARMS_ONLY : CalendarProfile.FOCUS_PRIORITY;
        return new Plan(ids, profiles, activeBegin, activeEnd, filter, main, nextWake);
    }

    /**
     * @return when to look again: the plan's next start or end, or earlier the end of a
     * profile's "Off until" for Focus, so Focus comes on in an event that is already running.
     */
    @VisibleForTesting
    static long nextWake(Plan plan, List<CalendarProfile> profiles, long now) {
        long next = plan.nextWake();
        for (CalendarProfile profile : profiles) {
            if (profile.enabled && !profile.isDeleted() && !profile.focusEnabled && profile.focusOffUntil > now) {
                next = earliest(next, profile.focusOffUntil);
            }
        }
        return next;
    }

    private static long earliest(long a, long b) {
        return a == 0 ? b : Math.min(a, b);
    }

    /** @return {@code true} if a profile uses Focus, also one switched off until a set time. */
    public static boolean isUsed(List<CalendarProfile> profiles) {
        for (CalendarProfile profile : profiles) {
            if (profile.focusEnabled || profile.focusOffUntil > 0) {
                return true;
            }
        }
        return false;
    }

    /** @return {@code true} if the app may change Do Not Disturb. */
    public static boolean hasAccess(Context context) {
        final NotificationManager nm = context.getSystemService(NotificationManager.class);
        return nm != null && nm.isNotificationPolicyAccessGranted();
    }

    /** @return the screen where the user allows Do Not Disturb access */
    public static Intent createAccessIntent() {
        return new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** When a Focus begins and ends. */
    public record Times(long begin, long end) {
    }

    /**
     * @return when the profile's Focus began and ends, if it is on now; {@code null} otherwise.
     * Reads only the stored state: cheap enough for the profile cards.
     */
    @Nullable
    public static Times activeFor(Context context, long profileId) {
        final SharedPreferences prefs = prefs(context);
        final long end = prefs.getLong(KEY_ACTIVE_END, 0);
        if (end <= System.currentTimeMillis() || !readIds(prefs, KEY_ACTIVE_PROFILES).contains(profileId)) {
            return null;
        }
        // Turned off by hand since the last look: the card says so right away.
        final NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null && endedByUser(nm, prefs)) {
            return null;
        }
        return new Times(prefs.getLong(KEY_ACTIVE_BEGIN, 0), end);
    }

    /** @return the profile's next Focus, {@code null} if none is planned. */
    @Nullable
    public static Times nextFor(CalendarProfile profile, List<CalendarAlarmEvent> events, long now) {
        if (!profile.enabled) {
            return null;
        }
        CalendarAlarmEvent next = null;
        for (CalendarAlarmEvent event : events) {
            // Switched off until a time: the first event that starts after it.
            if (event.profileId == profile.id && event.userEnabled && event.end > event.begin
                && event.begin > now && profile.isFocusOn(event.begin) && (next == null || event.begin < next.begin)) {
                next = event;
            }
        }
        return next == null ? null : new Times(next.begin, next.end);
    }

    /**
     * Turns Focus on or off as the stored events say, and plans the next look. Runs in the
     * background, at the end of every calendar check and at every start and end of an event.
     */
    public static synchronized void update(Context context, List<CalendarProfile> profiles) {
        try {
            updateLocked(context.getApplicationContext(), profiles, System.currentTimeMillis());
        } catch (Throwable e) {
            LogUtils.e("CalendarFocus: update failed", e);
        }
    }

    private static void updateLocked(Context context, List<CalendarProfile> profiles, long now) {
        final SharedPreferences prefs = prefs(context);
        final Set<String> wasActive = new HashSet<>(prefs.getStringSet(KEY_ACTIVE_IDS, Set.of()));
        // Every event Focus was on for gets its "Focus off" line, also one the user ended.
        final Set<String> logOff = new HashSet<>(wasActive);
        final Set<String> ended = new HashSet<>(prefs.getStringSet(KEY_ENDED_IDS, Set.of()));
        final NotificationManager nm = context.getSystemService(NotificationManager.class);

        // No profile uses Focus and nothing is left to undo: no event reads, no wake-up (battery).
        if (!isUsed(profiles) && wasActive.isEmpty() && !prefs.contains(KEY_SET_FILTER)) {
            final PendingIntent planned = wakeUpIntent(context, PendingIntent.FLAG_NO_CREATE);
            if (planned != null) {
                context.getSystemService(AlarmManager.class).cancel(planned);
                planned.cancel();
            }
            return;
        }

        // The user turned Do Not Disturb off (or changed it on Android 8 and 9) during Focus:
        // leave it as it is for these events.
        if (!wasActive.isEmpty() && nm != null && endedByUser(nm, prefs)) {
            ended.addAll(wasActive);
            // Also ends the app's mode on Android 10+: one turned off by hand stays snoozed while
            // it is on, and would not come back for the next event (phone test of #112).
            turnOff(context, prefs);
            wasActive.clear();
        }

        final List<Window> windows = windows(profiles,
            CalendarAlarmEvent.getAllEvents(context.getContentResolver()), now,
            GlobalMuteController.isOffActive(context));
        final Map<Long, CalendarProfile> byId = new HashMap<>();
        for (CalendarProfile profile : profiles) {
            byId.put(profile.id, profile);
        }
        Plan plan = plan(windows, now, ended, wasActive, id -> CalendarWifiGate.isSkipping(
            CalendarWifiGate.status(context, byId.get(id), false)));
        final boolean access = hasAccess(context);
        if (plan.isOn() && !access) {
            LogUtils.w("CalendarFocus: no Do Not Disturb access, Focus stays off");
            plan = new Plan(Set.of(), Set.of(), 0, 0, CalendarProfile.FOCUS_ALARMS_ONLY, null, plan.nextWake());
        }

        if (plan.isOn()) {
            turnOn(context, prefs, plan, !wasActive.isEmpty());
            for (String id : plan.activeIds()) {
                if (!wasActive.contains(id)) {
                    final Window window = find(windows, id);
                    if (window != null) {
                        CalendarAlarmLog.recordFocusOn(context, byId.get(window.profileId()), window.title(), window.end());
                    }
                }
            }
            showNotification(context, plan);
        } else {
            if (!wasActive.isEmpty() || prefs.contains(KEY_SET_FILTER)) {
                turnOff(context, prefs);
            }
            cancelNotification(context);
        }
        for (String id : logOff) {
            if (!plan.activeIds().contains(id)) {
                final Window window = find(windows, id);
                // Ended by the user: turned off by hand or "End now".
                CalendarAlarmLog.recordFocusOff(context, byId.get(profileOf(id)),
                    window == null ? null : window.title(), ended.contains(id));
            }
        }

        // Forget ended events that are over or gone.
        final Set<String> keepEnded = new HashSet<>();
        for (Window window : windows) {
            if (ended.contains(window.id())) {
                keepEnded.add(window.id());
            }
        }
        prefs.edit()
            .putStringSet(KEY_ACTIVE_IDS, plan.activeIds())
            .putStringSet(KEY_ACTIVE_PROFILES, toStrings(plan.activeProfiles()))
            .putLong(KEY_ACTIVE_BEGIN, plan.activeBegin())
            .putLong(KEY_ACTIVE_END, plan.activeEnd())
            .putStringSet(KEY_ENDED_IDS, keepEnded)
            .apply();
        schedule(context, nextWake(plan, profiles, now));
    }

    @Nullable
    private static Window find(List<Window> windows, String id) {
        for (Window window : windows) {
            if (window.id().equals(id)) {
                return window;
            }
        }
        return null;
    }

    /**
     * @return {@code true} if Do Not Disturb is no longer what Focus set: off now (the user ended
     * the mode), or on Android 8 and 9 another filter than the one Focus set.
     */
    private static boolean endedByUser(NotificationManager nm, SharedPreferences prefs) {
        final int current = nm.getCurrentInterruptionFilter();
        if (usesRule()) {
            return current == NotificationManager.INTERRUPTION_FILTER_ALL;
        }
        return current != prefs.getInt(KEY_SET_FILTER, -1);
    }

    /** "End now": Focus ends for the events it is on for now. */
    static synchronized void endNow(Context context) {
        final SharedPreferences prefs = prefs(context);
        final Set<String> ended = new HashSet<>(prefs.getStringSet(KEY_ENDED_IDS, Set.of()));
        ended.addAll(prefs.getStringSet(KEY_ACTIVE_IDS, Set.of()));
        prefs.edit().putStringSet(KEY_ENDED_IDS, ended).apply();
        update(context, CalendarProfile.getProfiles(context.getContentResolver()));
    }

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.Q)
    private static boolean usesRule() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
    }

    private static int systemFilter(int focusFilter) {
        return focusFilter == CalendarProfile.FOCUS_PRIORITY
            ? NotificationManager.INTERRUPTION_FILTER_PRIORITY : NotificationManager.INTERRUPTION_FILTER_ALARMS;
    }

    private static Uri conditionId(Context context) {
        return new Uri.Builder().scheme(Condition.SCHEME).authority(context.getPackageName()).appendPath("focus").build();
    }

    private static void turnOn(Context context, SharedPreferences prefs, Plan plan, boolean alreadyOn) {
        final NotificationManager nm = context.getSystemService(NotificationManager.class);
        final int filter = systemFilter(plan.filter());
        try {
            if (usesRule()) {
                final String id = ensureRule(context, nm, prefs, filter);
                if (id != null) {
                    if (!alreadyOn) {
                        // A fresh start: end any earlier state first, so a mode the user turned
                        // off by hand comes on again.
                        nm.setAutomaticZenRuleState(id, new Condition(conditionId(context),
                            context.getString(R.string.focus_off), Condition.STATE_FALSE));
                    }
                    nm.setAutomaticZenRuleState(id, new Condition(conditionId(context),
                        context.getString(R.string.focus_on_until,
                            CalendarProfilePause.formatEnd(context, plan.activeEnd())), Condition.STATE_TRUE));
                }
            } else {
                if (!alreadyOn || !prefs.contains(KEY_SET_FILTER)) {
                    prefs.edit().putInt(KEY_PREVIOUS_FILTER, nm.getCurrentInterruptionFilter()).apply();
                }
                nm.setInterruptionFilter(filter);
                prefs.edit().putInt(KEY_SET_FILTER, filter).apply();
            }
        } catch (RuntimeException e) {
            LogUtils.e("CalendarFocus: could not turn Do Not Disturb on", e);
        }
    }

    private static void turnOff(Context context, SharedPreferences prefs) {
        final NotificationManager nm = context.getSystemService(NotificationManager.class);
        try {
            if (usesRule()) {
                final String id = prefs.getString(KEY_RULE_ID, null);
                if (id != null && nm.getAutomaticZenRule(id) != null) {
                    nm.setAutomaticZenRuleState(id, new Condition(conditionId(context),
                        context.getString(R.string.focus_off), Condition.STATE_FALSE));
                }
            } else if (prefs.contains(KEY_SET_FILTER)) {
                // Only if it is still what Focus set: a change by the user stays.
                if (nm.getCurrentInterruptionFilter() == prefs.getInt(KEY_SET_FILTER, -1)) {
                    nm.setInterruptionFilter(prefs.getInt(KEY_PREVIOUS_FILTER,
                        NotificationManager.INTERRUPTION_FILTER_ALL));
                }
            }
        } catch (RuntimeException e) {
            LogUtils.e("CalendarFocus: could not turn Do Not Disturb off", e);
        }
        prefs.edit().remove(KEY_SET_FILTER).remove(KEY_PREVIOUS_FILTER).apply();
    }

    /** @return the id of the app's automatic rule, created if needed, with the given filter */
    @Nullable
    @RequiresApi(Build.VERSION_CODES.Q)
    private static String ensureRule(Context context, NotificationManager nm, SharedPreferences prefs, int filter) {
        String id = prefs.getString(KEY_RULE_ID, null);
        AutomaticZenRule rule = id == null ? null : nm.getAutomaticZenRule(id);
        if (rule == null) {
            // The id was lost (app data cleared, restore): take the app's own mode, not a second one.
            for (Map.Entry<String, AutomaticZenRule> entry : nm.getAutomaticZenRules().entrySet()) {
                if (conditionId(context).equals(entry.getValue().getConditionId())) {
                    id = entry.getKey();
                    rule = entry.getValue();
                    prefs.edit().putString(KEY_RULE_ID, id).apply();
                    break;
                }
            }
        }
        if (rule == null) {
            final ComponentName settings = new ComponentName(context, DeskClock.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                // Android 15+: a mode of its own, shown as a calendar mode in Settings > Modes.
                rule = new AutomaticZenRule.Builder(context.getString(R.string.focus_mode_name), conditionId(context))
                    .setConfigurationActivity(settings)
                    .setInterruptionFilter(filter)
                    .setZenPolicy(alarmsAllowed())
                    .setType(AutomaticZenRule.TYPE_SCHEDULE_CALENDAR)
                    .setEnabled(true)
                    .build();
            } else {
                rule = new AutomaticZenRule(context.getString(R.string.focus_mode_name), null,
                    settings, conditionId(context), alarmsAllowed(), filter, true);
            }
            id = nm.addAutomaticZenRule(rule);
            prefs.edit().putString(KEY_RULE_ID, id).apply();
        } else if (rule.getInterruptionFilter() != filter || rule.getZenPolicy() == null) {
            // The user's own changes to the mode (name, switched off, what gets through) stay; only
            // the filter follows. A mode made before it had a policy gets one that lets alarms in.
            rule.setInterruptionFilter(filter);
            if (rule.getZenPolicy() == null) {
                rule.setZenPolicy(alarmsAllowed());
            }
            nm.updateAutomaticZenRule(id, rule);
        }
        return id;
    }

    /**
     * @return the mode's policy: alarms get through. Without it, "Priority only" follows the
     * phone's Do Not Disturb settings, and if those block alarms, Focus silences the profile's
     * own alarms during the event ("before the end", snoozed). Everything else is left unset, so
     * it follows the phone's settings as before.
     */
    @VisibleForTesting
    @RequiresApi(Build.VERSION_CODES.Q)
    static ZenPolicy alarmsAllowed() {
        return new ZenPolicy.Builder().allowAlarms(true).build();
    }

    private static void showNotification(Context context, Plan plan) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            final NotificationManager nm = context.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.focus_channel), NotificationManager.IMPORTANCE_LOW));
            final Intent open = new Intent(context, DeskClock.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            final PendingIntent content = PendingIntent.getActivity(context, NOTIFICATION_ID, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            final PendingIntent endNow = PendingIntent.getBroadcast(context, NOTIFICATION_ID,
                new Intent(context, Receiver.class).setAction(ACTION_END_NOW),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            final NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_focus)
                .setContentTitle(context.getString(R.string.focus_on_until,
                    CalendarProfilePause.formatEnd(context, plan.activeEnd())))
                .setContentText(plan.main() == null ? null : plan.main().title())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(content)
                .addAction(0, context.getString(R.string.focus_end_now), endNow);
            if (plan.main() != null) {
                final PendingIntent edit = PendingIntent.getActivity(context, NOTIFICATION_ID + 1,
                    CalendarProfileEditActivity.createIntent(context, plan.main().profileId())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                builder.addAction(0, context.getString(R.string.focus_edit_profile), edit);
            }
            nm.notify(NOTIFICATION_ID, builder.build());
        } catch (RuntimeException e) {
            LogUtils.e("CalendarFocus: could not show the notification", e);
        }
    }

    private static void cancelNotification(Context context) {
        final NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancel(NOTIFICATION_ID);
        }
    }

    private static void schedule(Context context, long time) {
        try {
            final AlarmManager am = context.getSystemService(AlarmManager.class);
            final PendingIntent intent = wakeUpIntent(context, PendingIntent.FLAG_UPDATE_CURRENT);
            if (time == 0) {
                am.cancel(intent);
            } else {
                PermissionUtils.setWakeUp(context, am, time, intent);
            }
        } catch (Exception e) {
            LogUtils.e("CalendarFocus: could not plan the next start or end", e);
        }
    }

    @Nullable
    private static PendingIntent wakeUpIntent(Context context, int flags) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, Receiver.class),
            flags | PendingIntent.FLAG_IMMUTABLE);
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDeviceSharedPreferences(context, PREFS_NAME);
    }

    private static Set<Long> readIds(SharedPreferences prefs, String key) {
        final Set<Long> ids = new HashSet<>();
        for (String s : prefs.getStringSet(key, Set.of())) {
            try {
                ids.add(Long.parseLong(s));
            } catch (NumberFormatException ignored) {
                // Written by this class only.
            }
        }
        return ids;
    }

    private static Set<String> toStrings(Set<Long> ids) {
        final Set<String> strings = new HashSet<>();
        for (Long id : ids) {
            strings.add(String.valueOf(id));
        }
        return strings;
    }

    /** Wakes up at the start or end of an event with Focus, and for "End now". */
    public static final class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            final Context appContext = context.getApplicationContext();
            final boolean endNow = ACTION_END_NOW.equals(intent.getAction());
            final PendingResult result = goAsync();
            CalendarAlarmSync.EXECUTOR.execute(() -> {
                try {
                    if (endNow) {
                        endNow(appContext);
                    } else {
                        update(appContext, CalendarProfile.getProfiles(appContext.getContentResolver()));
                    }
                } finally {
                    result.finish();
                }
            });
        }
    }

    /**
     * Android 10+ reports a change of the app's mode, for example the user turned "MCA Focus" off:
     * Focus looks again, so the notification and the profile card follow.
     */
    public static final class ModeReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!NotificationManager.ACTION_AUTOMATIC_ZEN_RULE_STATUS_CHANGED.equals(intent.getAction())) {
                return;
            }
            final Context appContext = context.getApplicationContext();
            final PendingResult result = goAsync();
            CalendarAlarmSync.EXECUTOR.execute(() -> {
                try {
                    update(appContext, CalendarProfile.getProfiles(appContext.getContentResolver()));
                } finally {
                    result.finish();
                }
            });
        }
    }
}
