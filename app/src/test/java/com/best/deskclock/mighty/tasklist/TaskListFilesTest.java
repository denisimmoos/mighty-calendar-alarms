// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

/** Files linked to tasks: copied into the app, opened every time, deleted when unlinked. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TaskListFilesTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    private Uri source(String name, String text) throws Exception {
        final File file = new File(mContext.getCacheDir(), name);
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return Uri.fromFile(file);
    }

    @Test
    public void aPickedFileIsCopiedAndOpensEveryTime() throws Exception {
        final Uri source = source("boarding-pass.pdf", "%PDF ticket");
        final TaskListFiles.Result result = TaskListFiles.copy(mContext, source);
        assertNull(result.problem());
        final TaskLists.TaskFile file = result.file();
        assertNotNull(file);
        assertEquals("boarding-pass.pdf", file.name());
        assertTrue(file.uri().startsWith(TaskListFiles.SCHEME));
        // The original may go away: the copy still opens.
        assertTrue(new File(source.getPath()).delete());
        for (int i = 0; i < 3; i++) {
            assertTrue(TaskListFiles.canOpen(mContext, file));
            final Intent open = TaskListFiles.openIntent(mContext, file);
            assertEquals(Intent.ACTION_VIEW, open.getAction());
            assertEquals("application/pdf", open.getType());
            assertEquals("content", open.getData().getScheme());
            assertTrue((open.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        }
        assertEquals("%PDF ticket", new String(Files.readAllBytes(
            TaskListFiles.fileOf(mContext, file).toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void aCopyGoesWhenNoListLinksIt() throws Exception {
        final TaskLists.TaskFile file = TaskListFiles.copy(mContext, source("a.txt", "a")).file();
        final TaskLists.TaskList list = TaskLists.save(mContext,
            new TaskLists.TaskList(0, "A", List.of("x"), List.of(file)));
        final TaskLists.TaskList copy = TaskLists.copy(mContext, list, "B");
        // Still linked by the clone.
        TaskLists.delete(mContext, list.id());
        assertTrue(TaskListFiles.canOpen(mContext, file));
        // Linked by no list.
        TaskLists.delete(mContext, copy.id());
        assertFalse(TaskListFiles.canOpen(mContext, file));
        assertFalse(TaskListFiles.fileOf(mContext, file).getParentFile().exists());
    }

    @Test
    public void filesPickedButNotSavedGo() throws Exception {
        final TaskLists.TaskFile file = TaskListFiles.copy(mContext, source("b.txt", "b")).file();
        TaskLists.dropUnlinked(mContext, Set.of(file.uri()));
        assertFalse(TaskListFiles.canOpen(mContext, file));
    }

    /** Linked files stay on the phone: the backup has the lists and their links, not the files. */
    @Test
    public void linkedFilesStayOnThePhoneAndAreNotInTheBackup() throws Exception {
        final TaskLists.TaskFile ticket = TaskListFiles.copy(mContext, source("ticket.pdf", "%PDF ticket")).file();
        final TaskLists.TaskList list = TaskLists.getAll(mContext).get(0);
        final java.util.List<TaskLists.TaskFile> files = new java.util.ArrayList<>(list.files());
        files.set(0, ticket);
        TaskLists.save(mContext, new TaskLists.TaskList(list.id(), list.name(), list.tasks(), files));

        final android.content.SharedPreferences prefs =
            com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext);
        final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        com.best.deskclock.utils.BackupAndRestoreUtils.writeFullBackup(mContext, prefs, out);
        final java.util.List<String> entries = new java.util.ArrayList<>();
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(out.toByteArray()))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries.add(entry.getName());
            }
        }
        assertFalse(entries.isEmpty());
        for (String entry : entries) {
            assertFalse(entry, entry.contains("task_list_files"));
            assertFalse(entry, entry.contains("ticket.pdf"));
        }
        // The copy stays on the phone and the list keeps its link.
        assertTrue(TaskListFiles.canOpen(mContext, ticket));
        assertEquals(ticket.uri(), TaskLists.getAll(mContext).get(0).files().get(0).uri());
    }

    /** As after a restore or a reinstall: the copy is gone, the link comes back from where the file was picked. */
    @Test
    public void aLinkWhoseCopyIsGoneGetsItsFileAgainFromWhereItWasPicked() throws Exception {
        final Uri source = source("ticket.pdf", "%PDF ticket");
        final TaskLists.TaskFile ticket = TaskListFiles.copy(mContext, source).file();
        TaskLists.save(mContext, new TaskLists.TaskList(0, "Trip", List.of("Ticket"), List.of(ticket)));
        assertEquals(source, TaskListFiles.sourceOf(mContext, ticket));

        final File copy = TaskListFiles.fileOf(mContext, ticket);
        assertTrue(copy.delete());
        assertTrue(copy.getParentFile().delete());
        assertFalse(TaskListFiles.canOpen(mContext, ticket));

        assertEquals(1, TaskListFiles.restoreMissing(mContext));
        assertTrue(TaskListFiles.canOpen(mContext, ticket));
        assertEquals("%PDF ticket", new String(Files.readAllBytes(copy.toPath()), StandardCharsets.UTF_8));
        // Nothing left to do the next time.
        assertEquals(0, TaskListFiles.restoreMissing(mContext));
    }

    /** The picked file is gone too (another phone): "file missing", and a pick goes into the same link. */
    @Test
    public void aPickAgainGoesIntoTheSameLink() throws Exception {
        final Uri source = source("pass.pdf", "old");
        final TaskLists.TaskFile pass = TaskListFiles.copy(mContext, source).file();
        TaskLists.save(mContext, new TaskLists.TaskList(0, "Trip", List.of("Pass"), List.of(pass)));
        final File copy = TaskListFiles.fileOf(mContext, pass);
        assertTrue(copy.delete());
        assertTrue(new File(source.getPath()).delete());

        assertEquals(0, TaskListFiles.restoreMissing(mContext));
        assertFalse(TaskListFiles.canOpen(mContext, pass));
        // The picker still knows where the file was.
        assertEquals(source, TaskListFiles.sourceOf(mContext, pass));

        final Uri again = source("pass-new.pdf", "new");
        assertNull(TaskListFiles.refill(mContext, pass, again));
        assertTrue(TaskListFiles.canOpen(mContext, pass));
        assertEquals("new", new String(Files.readAllBytes(copy.toPath()), StandardCharsets.UTF_8));
        assertEquals(again, TaskListFiles.sourceOf(mContext, pass));
        assertEquals(pass.uri(), TaskLists.getAll(mContext).get(TaskLists.getAll(mContext).size() - 1).files().get(0).uri());
    }

    /** Where each file was picked is a setting, so it is in the backup; unlinked files are forgotten. */
    @Test
    public void whereAFileWasPickedIsInTheBackupUntilNoListLinksIt() throws Exception {
        final TaskLists.TaskFile file = TaskListFiles.copy(mContext, source("c.txt", "c")).file();
        final TaskLists.TaskList list = TaskLists.save(mContext,
            new TaskLists.TaskList(0, "C", List.of("x"), List.of(file)));
        assertNotNull(TaskListFiles.sourceOf(mContext, file));

        final android.content.SharedPreferences prefs =
            com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext);
        final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        com.best.deskclock.utils.BackupAndRestoreUtils.writeFullBackup(mContext, prefs, out);
        final StringBuilder backup = new StringBuilder();
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(out.toByteArray()))) {
            while (zip.getNextEntry() != null) {
                backup.append(new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        assertTrue(backup.toString().contains(TaskListFiles.KEY_SOURCES));

        TaskLists.delete(mContext, list.id());
        assertNull(TaskListFiles.sourceOf(mContext, file));
    }

    @Test
    public void namesAndLinksAreSafe() {
        assertEquals("_etc_passwd", TaskListFiles.safeName("/etc/passwd"));
        assertEquals("file", TaskListFiles.safeName(".."));
        assertEquals("file", TaskListFiles.safeName(null));
        assertEquals("a_b.pdf", TaskListFiles.safeName("a:b.pdf"));
        assertNull(TaskListFiles.fileOf(mContext, new TaskLists.TaskFile(TaskListFiles.SCHEME + "../x", "x")));
        assertNull(TaskListFiles.fileOf(mContext, new TaskLists.TaskFile("content://docs/x", "x")));
        assertFalse(TaskListFiles.canOpen(mContext, TaskLists.TaskFile.NONE));
        assertEquals("*/*", TaskListFiles.mimeType("noextension"));
    }

    @Test
    public void anUnreadableFileIsNotLinked() {
        final TaskListFiles.Result result = TaskListFiles.copy(mContext, Uri.parse("content://nobody/none"));
        assertNull(result.file());
        assertEquals(TaskListFiles.Problem.UNREADABLE, result.problem());
    }

    @Test
    public void copiesNoListLinksAreCleanedUp() throws Exception {
        final TaskLists.TaskFile kept = TaskListFiles.copy(mContext, source("k.txt", "k")).file();
        final TaskLists.TaskFile orphan = TaskListFiles.copy(mContext, source("o.txt", "o")).file();
        TaskListFiles.deleteUnlinked(mContext, Set.of(kept.uri()));
        assertTrue(TaskListFiles.canOpen(mContext, kept));
        assertFalse(TaskListFiles.canOpen(mContext, orphan));
    }
}
