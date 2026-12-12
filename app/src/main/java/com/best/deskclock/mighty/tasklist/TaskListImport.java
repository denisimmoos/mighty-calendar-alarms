// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads a task list from a text file, checked before anything is imported:
 * <pre>
 * Pre-flight checklist      (optional first line: the name; without it the file's name)
 * - Passport
 * - Tickets
 * </pre>
 * Every other non-empty line is a task: "-" (or "*"), then its text. Spaces before the dash
 * are fine, empty lines are skipped. A file with any other line is refused as a whole.
 */
public final class TaskListImport {

    /** Largest file read: a list of 30 tasks is far smaller. */
    public static final int MAX_BYTES = 64 * 1024;

    /** Why a file can't be imported. */
    public enum Problem {
        /** A line that is no task: {@link Result#line} tells which. */
        NOT_A_TASK,
        /** A dash with no text after it. */
        EMPTY_TASK,
        /** No task at all. */
        NO_TASKS,
        /** More than {@link TaskLists#MAX_TASKS} tasks. */
        TOO_MANY
    }

    /** A list ready to import, or the problem and its line (from 1, 0 if none). */
    public record Result(@Nullable String name, @NonNull List<String> tasks, @Nullable Problem problem, int line) {

        public boolean ok() {
            return problem == null;
        }
    }

    private TaskListImport() {
    }

    /**
     * @param fileName the file's name, for a list without a name line; ".txt" is left out
     * @param text     the file's text
     */
    @NonNull
    public static Result parse(@Nullable String fileName, @NonNull String text) {
        final String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        String name = null;
        final List<String> tasks = new ArrayList<>();
        boolean first = true;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (i == 0 && line.startsWith("﻿")) {
                line = line.substring(1).trim();
            }
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("-") || line.startsWith("*")) {
                final String task = line.substring(1).trim();
                if (task.isEmpty()) {
                    return new Result(null, List.of(), Problem.EMPTY_TASK, i + 1);
                }
                tasks.add(task);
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
        if (tasks.size() > TaskLists.MAX_TASKS) {
            return new Result(null, List.of(), Problem.TOO_MANY, 0);
        }
        if (name == null) {
            name = nameOf(fileName);
        }
        return new Result(name, tasks, null, 0);
    }

    /** @return the file's name without ".txt", or "" */
    @NonNull
    static String nameOf(@Nullable String fileName) {
        if (fileName == null) {
            return "";
        }
        final String trimmed = fileName.trim();
        return trimmed.toLowerCase(java.util.Locale.ROOT).endsWith(".txt")
            ? trimmed.substring(0, trimmed.length() - 4).trim() : trimmed;
    }
}
