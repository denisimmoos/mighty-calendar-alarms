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
            "﻿Pre-flight checklist\r\n - Passport\n\n-Tickets\n  * Charger  \n");
        assertTrue(r.ok());
        assertEquals("Pre-flight checklist", r.name());
        assertEquals(List.of("Passport", "Tickets", "Charger"), r.tasks());
    }

    @Test
    public void withoutANameLineTheFileNameIsUsed() {
        final TaskListImport.Result r = TaskListImport.parse("Leaving home.TXT", "- Keys\n- Stove off");
        assertTrue(r.ok());
        assertEquals("Leaving home", r.name());
    }

    @Test
    public void anythingElseIsRefusedWithItsLine() {
        TaskListImport.Result r = TaskListImport.parse("a.txt", "Name\n- one\ntwo\n- three");
        assertFalse(r.ok());
        assertEquals(TaskListImport.Problem.NOT_A_TASK, r.problem());
        assertEquals(3, r.line());
        r = TaskListImport.parse("a.txt", "- one\n-   \n");
        assertEquals(TaskListImport.Problem.EMPTY_TASK, r.problem());
        assertEquals(2, r.line());
        assertEquals(TaskListImport.Problem.NO_TASKS, TaskListImport.parse("a.txt", "Only a name\n\n").problem());
        assertEquals(TaskListImport.Problem.NO_TASKS, TaskListImport.parse("a.txt", "").problem());
        assertEquals(TaskListImport.Problem.TOO_MANY,
            TaskListImport.parse("a.txt", "- x\n".repeat(TaskLists.MAX_TASKS + 1)).problem());
        assertTrue(TaskListImport.parse("a.txt", "- x\n".repeat(TaskLists.MAX_TASKS)).ok());
    }
}
