// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.ContentResolver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Regex coupling of task lists: which list an alarm gets, and why. First one wins:
 * <ol>
 *     <li>the alarm's own choice (long press in the upcoming alarms): a list, or "No task list";</li>
 *     <li>the profile's own list, while the profile shows one;</li>
 *     <li>the highest list in Settings › Task lists whose regex finds the event title.</li>
 * </ol>
 * The same answer is used when the alarm rings, in the profile's upcoming alarms, in the
 * long-press picker and in the list editor's upcoming matches, so they always agree.
 */
public final class TaskListCoupling {

    /** Where an alarm's list comes from. */
    public enum Source {
        /** No list. */
        NONE,
        /** The alarm's own list. */
        OWN,
        /** The alarm's own choice "No task list for this alarm". */
        OWN_NONE,
        /** The profile's list. */
        PROFILE,
        /** A list by its regex coupling. */
        REGEX
    }

    /**
     * The list of one alarm.
     *
     * @param list    the list that pops up, {@code null} for none
     * @param coupled the highest list whose regex finds the title, also when it is overruled
     */
    public record Choice(@NonNull Source source, @Nullable TaskLists.TaskList list,
                         @Nullable TaskLists.TaskList coupled) {

        /** @return {@code true} if a regex list finds the title but something else decides */
        public boolean couplingOverruled() {
            return coupled != null && source != Source.REGEX;
        }
    }

    /** The lists that couple right now, in their order, with their regex compiled once. */
    public static final class Matcher {

        private final List<TaskLists.TaskList> mLists = new ArrayList<>();
        private final List<Pattern> mPatterns = new ArrayList<>();

        /** {@code lists}: all lists in their order. Only switched on lists with tasks and a valid regex count. */
        public Matcher(List<TaskLists.TaskList> lists, long now) {
            for (TaskLists.TaskList list : lists) {
                if (!list.coupling().isOn(now) || list.tasks().isEmpty()) {
                    continue;
                }
                final Pattern pattern = list.coupling().pattern();
                if (pattern != null) {
                    mLists.add(list);
                    mPatterns.add(pattern);
                }
            }
        }

        /** No list couples. */
        public static Matcher none() {
            return new Matcher(List.of(), 0);
        }

        /** @return the highest list whose regex finds the title, or {@code null} */
        @Nullable
        public TaskLists.TaskList first(@Nullable String title) {
            for (int i = 0; i < mLists.size(); i++) {
                if (CalendarProfile.titleMatches(mPatterns.get(i), title)) {
                    return mLists.get(i);
                }
            }
            return null;
        }
    }

    private TaskListCoupling() {
    }

    /**
     * @param profile     the profile the alarm rings with
     * @param profileList the list the profile points to (deleted: {@code null})
     * @param ownList     the alarm's own list (deleted: {@code null})
     * @return which list the alarm gets and why; the "When" of each source is not checked here
     */
    @NonNull
    public static Choice choose(@Nullable CalendarProfile profile, CalendarAlarmEvent event,
                                @Nullable TaskLists.TaskList profileList, @Nullable TaskLists.TaskList ownList,
                                Matcher matcher, long now) {
        final TaskLists.TaskList coupled = matcher.first(event.title);
        // The alarm's own choice counts only while it rings with its own profile (Wi-Fi hand-over).
        if (profile != null && profile.id == event.profileId && event.hasOwnTaskList()) {
            if (event.taskListId == CalendarAlarmEvent.TASK_LIST_NONE) {
                return new Choice(Source.OWN_NONE, null, coupled);
            }
            if (ownList != null) {
                return new Choice(Source.OWN, ownList, coupled);
            }
            // Its list was deleted: the profile's list counts, then the regex.
        }
        if (profileShowsList(profile, profileList, now)) {
            return new Choice(Source.PROFILE, profileList, coupled);
        }
        return coupled != null ? new Choice(Source.REGEX, coupled, coupled) : new Choice(Source.NONE, null, null);
    }

    /** @return {@code true} if the profile's own list is on and has tasks: then it beats the regex */
    public static boolean profileShowsList(@Nullable CalendarProfile profile, @Nullable TaskLists.TaskList profileList,
                                    long now) {
        return profile != null && profile.isTaskListOn(now) && profileList != null && !profileList.tasks().isEmpty();
    }

    /** @return the list with this id among {@code lists}, or {@code null} */
    @Nullable
    public static TaskLists.TaskList find(List<TaskLists.TaskList> lists, long id) {
        if (id <= 0) {
            return null;
        }
        for (TaskLists.TaskList list : lists) {
            if (list.id() == id) {
                return list;
            }
        }
        return null;
    }

    /**
     * @return the choice for an upcoming alarm of {@code profile}, as it would ring with it: the
     * profile's list counts as it will be at the event's start (an "Off until" may end before)
     */
    @NonNull
    public static Choice chooseFor(CalendarProfile profile, CalendarAlarmEvent event,
                                   List<TaskLists.TaskList> lists, Matcher matcher, long now) {
        return choose(profile, event, find(lists, profile.taskListId),
            event.taskListId > 0 ? find(lists, event.taskListId) : null, matcher, Math.max(now, event.begin));
    }

    /** An upcoming alarm of a profile, as the profile's upcoming alarms show it. */
    public record Upcoming(@NonNull CalendarProfile profile, @NonNull CalendarAlarmEvent event) {
    }

    /** @return the upcoming alarms of every profile, sorted by time; read once for many lists */
    @NonNull
    public static List<Upcoming> loadUpcoming(ContentResolver resolver, long now) {
        final List<Upcoming> upcoming = new ArrayList<>();
        for (CalendarProfile profile : CalendarProfile.getProfiles(resolver)) {
            for (CalendarAlarmEvent event : CalendarAlarmEvent.getEventsForProfile(resolver, profile.id)) {
                if (event.isUpcoming(now)) {
                    upcoming.add(new Upcoming(profile, event));
                }
            }
        }
        upcoming.sort((a, b) -> Long.compare(a.event().begin, b.event().begin));
        return upcoming;
    }

    /** An upcoming alarm whose title a list's regex finds, for the list editor. */
    public record Match(@NonNull CalendarAlarmEvent event, @NonNull CalendarProfile profile, @NonNull Choice choice) {

        /** @return {@code true} if this list pops up at it */
        public boolean pops(long listId) {
            return choice.source() == Source.REGEX && choice.list() != null && choice.list().id() == listId;
        }
    }

    /**
     * The upcoming alarms whose title the regex of {@code edited} finds, sorted by time, with
     * what decides each one.
     *
     * @param upcoming the profiles' upcoming alarms, see {@link #loadUpcoming}
     * @param edited   the list as it is in the editor (id 0 while new); its coupling counts as on
     * @param lists    all saved lists in their order
     */
    @NonNull
    public static List<Match> matches(List<Upcoming> upcoming, TaskLists.TaskList edited,
                                      List<TaskLists.TaskList> lists, long now) {
        final List<Match> found = new ArrayList<>();
        final Pattern pattern = edited.coupling().pattern();
        if (pattern == null) {
            return found;
        }
        final Matcher matcher = new Matcher(withEdited(lists, edited, now), now);
        for (Upcoming alarm : upcoming) {
            if (CalendarProfile.titleMatches(pattern, alarm.event().title)) {
                found.add(new Match(alarm.event(), alarm.profile(),
                    chooseFor(alarm.profile(), alarm.event(), lists, matcher, now)));
            }
        }
        return found;
    }

    /**
     * @return the lists with {@code edited} in its place (a new list at the end), its coupling
     * switched on as if saved so
     */
    @NonNull
    static List<TaskLists.TaskList> withEdited(List<TaskLists.TaskList> lists, TaskLists.TaskList edited, long now) {
        final TaskLists.Coupling c = edited.coupling();
        // A list still without tasks in the editor: matched as if it had some.
        final TaskLists.TaskList on = new TaskLists.TaskList(edited.id(), edited.name(),
            edited.tasks().isEmpty() ? List.of("-") : edited.tasks(), edited.files(), edited.contacts(),
            c.isOn(now) ? c : new TaskLists.Coupling(true, c.regex(), c.when(), 0));
        final List<TaskLists.TaskList> all = new ArrayList<>(lists.size() + 1);
        boolean replaced = false;
        for (TaskLists.TaskList list : lists) {
            if (edited.id() > 0 && list.id() == edited.id()) {
                all.add(on);
                replaced = true;
            } else {
                all.add(list);
            }
        }
        if (!replaced) {
            all.add(on);
        }
        return all;
    }

    /** @return how many upcoming alarms the list's regex gives it now, for Settings › Task lists */
    public static int countPopping(List<Upcoming> upcoming, TaskLists.TaskList list,
                                   List<TaskLists.TaskList> lists, long now) {
        if (!list.coupling().isOn(now)) {
            return 0;
        }
        int count = 0;
        for (Match match : matches(upcoming, list, lists, now)) {
            if (match.pops(list.id())) {
                count++;
            }
        }
        return count;
    }
}
