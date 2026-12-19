// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a task list from a text file, checked before anything is imported:
 * <pre>
 * Pre-flight checklist      (optional first line: the name; without it the file's name)
 * - Passport
 * · Tickets
 * 3. Charger
 * - Weather
 *   App: org.example.weather          (optional, under its task: the linked app)
 * - Wi-Fi
 *   Shortcut: intent:#Intent;…;end    (optional, under its task: the linked app shortcut)
 * Regex: Flight|Trip        (optional last line: the regex of its regex coupling)
 * </pre>
 * Every other non-empty line is a task: a mark ("-", "*", "#", "·", "•", "–") or a number
 * ("1." or "1)"), then its text. Spaces before the mark are fine, empty lines are skipped. A file
 * with any other line, or a mark without text, is refused as a whole. The regex line comes last;
 * without it the list gets {@link TaskLists.Coupling#DEFAULT_REGEX}. An imported list's regex
 * coupling is always off. An "App:" or "Shortcut:" line links an app or app shortcut to the
 * task above it, at most one per task; linked files are not in the text (they stay on the phone).
 * {@link #toText} writes a list in this form (export).
 */
public final class TaskListImport {

    /** Largest file read: a list of {@link TaskLists#MAX_TASKS} tasks is far smaller. */
    public static final int MAX_BYTES = 64 * 1024;

    /** Why a file can't be imported. */
    public enum Problem {
        /** A line that is no task: {@link Result#line} tells which. */
        NOT_A_TASK,
        /** A mark or number with no text after it. */
        EMPTY_TASK,
        /** No task at all. */
        NO_TASKS,
        /** More tasks than the limit: {@link Result#line} holds the limit. */
        TOO_MANY,
        /** A regex line that is not the last line. */
        REGEX_NOT_LAST,
        /** The regex line holds no valid regex. */
        INVALID_REGEX,
        /** An "App:" or "Shortcut:" line with no task above it, or a second one for the same task. */
        LINK_WITHOUT_TASK,
        /** An "App:" line with no package name, or a "Shortcut:" line with no intent. */
        INVALID_LINK
    }

    /** What the regex line starts with, any case. */
    public static final String REGEX_PREFIX = "Regex:";
    /** What the line of a task's linked app starts with, any case. */
    public static final String APP_PREFIX = "App:";
    /** What the line of a task's linked app shortcut starts with, any case. */
    public static final String SHORTCUT_PREFIX = "Shortcut:";
    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z][\\w]*(\\.[A-Za-z][\\w]*)+");

    /**
     * A list ready to import, or the problem and its line (from 1, 0 if none).
     *
     * @param files one per task: its app or shortcut, {@link TaskLists.TaskFile#NONE} for none
     */
    public record Result(@Nullable String name, @NonNull List<String> tasks, @NonNull List<TaskLists.TaskFile> files,
                         @Nullable Problem problem, int line, @Nullable String regex) {

        Result(@Nullable String name, @NonNull List<String> tasks, @Nullable Problem problem, int line) {
            this(name, tasks, List.of(), problem, line, null);
        }

        /** @return how many tasks link an app or app shortcut */
        public int links() {
            int links = 0;
            for (TaskLists.TaskFile file : files) {
                if (!file.isEmpty()) {
                    links++;
                }
            }
            return links;
        }

        public boolean ok() {
            return problem == null;
        }

        /** @return the regex coupling of the imported list: always off, its regex or the default */
        @NonNull
        public TaskLists.Coupling coupling() {
            return new TaskLists.Coupling(false, regex, TaskLists.Coupling.OFF.when(), 0);
        }
    }

    private TaskListImport() {
    }

    /**
     * @param fileName the file's name, for a list without a name line; ".txt" is left out
     * @param text     the file's text
     * @param maxTasks the most tasks a list may have ({@link TaskLists#MAX_TASKS})
     */
    @NonNull
    public static Result parse(@Nullable String fileName, @NonNull String text, int maxTasks) {
        final String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        String name = null;
        String regex = null;
        int regexLine = 0;
        final List<String> tasks = new ArrayList<>();
        final List<TaskLists.TaskFile> files = new ArrayList<>();
        boolean first = true;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (i == 0 && line.startsWith("\uFEFF")) {
                line = line.substring(1).trim();
            }
            if (line.isEmpty()) {
                continue;
            }
            if (regexLine > 0) {
                return new Result(null, List.of(), Problem.REGEX_NOT_LAST, regexLine);
            }
            if (startsWith(line, REGEX_PREFIX)) {
                regex = line.substring(REGEX_PREFIX.length()).trim();
                regexLine = i + 1;
                if (new TaskLists.Coupling(false, regex, TaskLists.Coupling.OFF.when(), 0).pattern() == null) {
                    return new Result(null, List.of(), Problem.INVALID_REGEX, regexLine);
                }
                first = false;
                continue;
            }
            final boolean app = startsWith(line, APP_PREFIX);
            // Before the first task such a line can only be the list's name.
            if ((app || startsWith(line, SHORTCUT_PREFIX)) && !(first && tasks.isEmpty())) {
                if (tasks.isEmpty() || !files.get(files.size() - 1).isEmpty()) {
                    return new Result(null, List.of(), Problem.LINK_WITHOUT_TASK, i + 1);
                }
                final String value = line.substring((app ? APP_PREFIX : SHORTCUT_PREFIX).length()).trim();
                final String label = tasks.get(tasks.size() - 1);
                if (app ? !PACKAGE.matcher(value).matches()
                    : !value.startsWith("intent:") || value.chars().anyMatch(Character::isWhitespace)) {
                    return new Result(null, List.of(), Problem.INVALID_LINK, i + 1);
                }
                files.set(files.size() - 1, new TaskLists.TaskFile(
                    (app ? TaskListApps.SCHEME : TaskListApps.SHORTCUT_SCHEME) + value, label));
                first = false;
                continue;
            }
            final String task = taskOf(line);
            if (task != null) {
                if (task.isEmpty()) {
                    return new Result(null, List.of(), Problem.EMPTY_TASK, i + 1);
                }
                tasks.add(task);
                files.add(TaskLists.TaskFile.NONE);
            } else if (first) {
                name = line;
            } else {
                return new Result(null, List.of(), Problem.NOT_A_TASK, i + 1);
            }
            first = false;
        }
        if (tasks.isEmpty()) {
            return new Result(null, List.of(), Problem.NO_TASKS, 0);
        }
        if (tasks.size() > maxTasks) {
            return new Result(null, List.of(), Problem.TOO_MANY, maxTasks);
        }
        if (name == null) {
            name = nameOf(fileName);
        }
        return new Result(name, tasks, files, null, 0, regex == null || regex.isEmpty() ? null : regex);
    }

    private static boolean startsWith(String line, String prefix) {
        return line.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    /**
     * @return the list as text for a .txt file, the way {@link #parse} reads it back: its name,
     * one "- task" per line, each with its "App: …" or "Shortcut: …" line under it, then
     * "Regex: …" with its regex. Linked files are left out: they stay on this phone.
     */
    @NonNull
    public static String toText(TaskLists.TaskList list) {
        final StringBuilder text = new StringBuilder(list.name()).append('\n');
        for (int i = 0; i < list.tasks().size(); i++) {
            text.append("- ").append(list.tasks().get(i)).append('\n');
            final String uri = list.file(i).uri();
            if (uri.startsWith(TaskListApps.SCHEME) && uri.length() > TaskListApps.SCHEME.length()) {
                text.append("  ").append(APP_PREFIX).append(' ').append(uri.substring(TaskListApps.SCHEME.length())).append('\n');
            } else if (uri.startsWith(TaskListApps.SHORTCUT_SCHEME) && uri.length() > TaskListApps.SHORTCUT_SCHEME.length()) {
                text.append("  ").append(SHORTCUT_PREFIX).append(' ')
                    .append(uri.substring(TaskListApps.SHORTCUT_SCHEME.length())).append('\n');
            }
        }
        return text.append(REGEX_PREFIX).append(' ').append(list.coupling().regex()).append('\n').toString();
    }

    /** @return a file name for the list: its name with characters files can't have replaced, ".txt" */
    @NonNull
    public static String fileName(TaskLists.TaskList list) {
        final String name = list.name().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        return (name.isEmpty() ? "task-list" : name) + ".txt";
    }

    /** Marks a task line can start with. */
    private static final String MARKS = "-*#·•–";
    private static final Pattern NUMBER = Pattern.compile("^\\d{1,3}[.)](.*)$");

    /** @return the task of a line with a mark or number ("" if nothing follows), or {@code null} for no task line */
    @Nullable
    static String taskOf(String line) {
        if (MARKS.indexOf(line.charAt(0)) >= 0) {
            return line.substring(1).trim();
        }
        final Matcher number = NUMBER.matcher(line);
        return number.matches() ? number.group(1).trim() : null;
    }

    /** @return the file's name without ".txt", or "" */
    @NonNull
    static String nameOf(@Nullable String fileName) {
        if (fileName == null) {
            return "";
        }
        final String trimmed = fileName.trim();
        return trimmed.toLowerCase(Locale.ROOT).endsWith(".txt")
            ? trimmed.substring(0, trimmed.length() - 4).trim() : trimmed;
    }

    /**
     * @return the text of a file of at most {@link #MAX_BYTES}, as UTF-8
     * @throws IOException if it can't be read or is larger
     */
    @NonNull
    public static String read(@NonNull InputStream in) throws IOException {
        return read(in, MAX_BYTES);
    }

    /** @return the stream's text (UTF-8), refused if longer than {@code maxBytes} */
    @NonNull
    public static String read(@NonNull InputStream in, int maxBytes) throws IOException {
        // Not InputStream.readNBytes: Android has it only from version 13.
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
            if (out.size() > maxBytes) {
                throw new IOException("larger than " + maxBytes + " bytes");
            }
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }
}
