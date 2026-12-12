// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.provider.ContactsContract;
import android.text.Spannable;
import android.text.style.ClickableSpan;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** Links in task texts: which become tappable and what a tap opens. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TaskListLinksTest {

    @Test
    public void webLinksAndEmailAddressesBecomeTappable() {
        final List<String> tapped = new ArrayList<>();
        final Spannable text = TaskListLinks.linkify("Check in on example.org or write to desk@example.org", tapped::add);
        final ClickableSpan[] links = text.getSpans(0, text.length(), ClickableSpan.class);
        assertEquals(2, links.length);
        for (ClickableSpan link : links) {
            link.onClick(null);
        }
        assertTrue(tapped.get(0).startsWith("http"));
        assertTrue(tapped.get(0).endsWith("example.org"));
        assertEquals("mailto:desk@example.org", tapped.get(1));
        assertFalse(TaskListLinks.hasLinks("Passport"));
    }

    @Test
    public void eachLinkOpensTheRightApp() {
        assertEquals(Intent.ACTION_SENDTO, TaskListLinks.linkIntent("mailto:desk@example.org").getAction());
        final Intent web = TaskListLinks.linkIntent("https://example.org");
        assertEquals(Intent.ACTION_VIEW, web.getAction());
        assertTrue(web.hasCategory(Intent.CATEGORY_BROWSABLE));
        // A number never calls by itself: the dialer opens with it.
        assertTrue(TaskListLinks.isPhone("tel:+12025550143"));
        assertFalse(TaskListLinks.isPhone("https://example.org"));
        assertEquals("+12025550143", TaskListLinks.phoneNumber("tel:%2B12025550143"));
        assertEquals(Intent.ACTION_DIAL, TaskListLinks.callIntent("tel:+12025550143").getAction());
        assertEquals(ContactsContract.Intents.SHOW_OR_CREATE_CONTACT,
            TaskListLinks.contactIntent("tel:+12025550143").getAction());
    }

    @Test
    public void aFileOpensWithReadAccess() {
        final Intent intent = TaskListLinks.fileIntent(org.robolectric.RuntimeEnvironment.getApplication(),
            new TaskLists.TaskFile("content://docs/ticket.pdf", "ticket.pdf"));
        assertEquals(Intent.ACTION_VIEW, intent.getAction());
        assertTrue((intent.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        assertFalse(TaskListLinks.canRead(org.robolectric.RuntimeEnvironment.getApplication(), TaskLists.TaskFile.NONE));
    }
}
