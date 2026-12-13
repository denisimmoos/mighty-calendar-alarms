// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** Text files for "Import a text list": checked as a whole before anything is imported. */
public class TaskListImportTest {

    @Test
    public void dashListWithAName() {
        final TaskListImport.Result r = TaskListImport.parse("trip.txt",
            "﻿Pre-flight checklist\r\n - Passport\n\n-Tickets\n  * Charger  \n", 10);
        assertTrue(r.ok());
        assertEquals("Pre-flight checklist", r.name());
        assertEquals(List.of("Passport", "Tickets", "Charger"), r.tasks());
    }

    @Test
    public void everyMarkAndNumbersAreTasks() {
        final TaskListImport.Result r = TaskListImport.parse("x.txt",
            "· Honey\n• Venus\n* lalalal\n# hhub\n– Wombat\n1. One\n2)Two\n10. Ten", 25);
        assertTrue(r.ok());
        assertEquals("x", r.name());
        assertEquals(List.of("Honey", "Venus", "lalalal", "hhub", "Wombat", "One", "Two", "Ten"), r.tasks());
    }

    @Test
    public void withoutANameLineTheFileNameIsUsed() {
        final TaskListImport.Result r = TaskListImport.parse("Leaving home.TXT", "- Keys\n- Stove off", 10);
        assertTrue(r.ok());
        assertEquals("Leaving home", r.name());
    }

    @Test
    public void anythingElseIsRefusedWithItsLine() {
        TaskListImport.Result r = TaskListImport.parse("a.txt", "Name\n- one\ntwo\n- three", 10);
        assertFalse(r.ok());
        assertEquals(TaskListImport.Problem.NOT_A_TASK, r.problem());
        assertEquals(3, r.line());
        for (String empty : new String[]{"*", "#", "-", "·", "1.", "2)"}) {
            r = TaskListImport.parse("a.txt", "- one\n" + empty + "  \n", 10);
            assertEquals(empty, TaskListImport.Problem.EMPTY_TASK, r.problem());
            assertEquals(2, r.line());
        }
        assertEquals(TaskListImport.Problem.NOT_A_TASK, TaskListImport.parse("a.txt", "- a\n1 b", 10).problem());
        assertEquals(TaskListImport.Problem.NO_TASKS, TaskListImport.parse("a.txt", "Only a name\n\n", 10).problem());
        assertEquals(TaskListImport.Problem.NO_TASKS, TaskListImport.parse("a.txt", "", 10).problem());
        r = TaskListImport.parse("a.txt", "- x\n".repeat(11), 10);
        assertEquals(TaskListImport.Problem.TOO_MANY, r.problem());
        assertEquals(10, r.line());
        assertTrue(TaskListImport.parse("a.txt", "- x\n".repeat(50), TaskLists.MAX_TASKS).ok());
        assertEquals(TaskListImport.Problem.TOO_MANY,
            TaskListImport.parse("a.txt", "- x\n".repeat(51), TaskLists.MAX_TASKS).problem());
    }

    @Test
    public void readsAFileUpTo64KB() throws Exception {
        assertEquals("- a\n- b", TaskListImport.read(new java.io.ByteArrayInputStream(
            "- a\n- b".getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        try {
            TaskListImport.read(new java.io.ByteArrayInputStream(new byte[TaskListImport.MAX_BYTES + 1]));
            org.junit.Assert.fail("too large");
        } catch (java.io.IOException expected) {
            // refused
        }
    }

    @Test
    public void aRegexLastLineComesAlongSwitchedOff() {
        final TaskListImport.Result result = TaskListImport.parse("x.txt",
            "Travel\n- Passport\n- Tickets\nregex: Flight|Trip\n\n", 50);
        assertTrue(result.ok());
        assertEquals(List.of("Passport", "Tickets"), result.tasks());
        assertEquals("Flight|Trip", result.coupling().regex());
        assertFalse(result.coupling().enabled());
    }

    @Test
    public void withoutARegexLineTheDefaultCounts() {
        final TaskListImport.Result result = TaskListImport.parse("x.txt", "Travel\n- Passport", 50);
        assertEquals(".*", result.coupling().regex());
        assertFalse(result.coupling().enabled());
    }

    @Test
    public void aRegexLineMustBeLastAndValid() {
        assertEquals(TaskListImport.Problem.REGEX_NOT_LAST,
            TaskListImport.parse("x", "A\nRegex: a\n- b", 50).problem());
        assertEquals(TaskListImport.Problem.INVALID_REGEX,
            TaskListImport.parse("x", "A\n- b\nRegex: (", 50).problem());
        assertEquals(3, TaskListImport.parse("x", "A\n- b\nRegex: (", 50).line());
    }

    @Test
    public void anExportReadsBackTheSame() {
        final TaskLists.TaskList list = new TaskLists.TaskList(3, "Travel", List.of("Passport", "- dash"),
            List.of(), java.util.Map.of(), new TaskLists.Coupling(true, "Flight|Trip", 2, 0));
        final String text = TaskListImport.toText(list);
        assertEquals("Travel\n- Passport\n- - dash\nRegex: Flight|Trip\n", text);
        final TaskListImport.Result back = TaskListImport.parse("Travel.txt", text, 50);
        assertEquals("Travel", back.name());
        assertEquals(list.tasks(), back.tasks());
        assertEquals("Flight|Trip", back.coupling().regex());
        assertEquals("a_b.txt", TaskListImport.fileName(new TaskLists.TaskList(1, "a/b", List.of("x"))));
    }
}
