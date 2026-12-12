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
        assertEquals(0, TaskListLinks.linkify("Passport", tapped::add).getSpans(0, 8, Object.class).length);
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
        // The pencil: the picked contact's edit screen, else add the number to a contact.
        final Intent edit = TaskListLinks.editContactIntent("content://com.android.contacts/contacts/lookup/k/7",
            "tel:+12025550143");
        assertEquals(Intent.ACTION_EDIT, edit.getAction());
        assertEquals("content://com.android.contacts/contacts/lookup/k/7", edit.getDataString());
        assertEquals(ContactsContract.Contacts.CONTENT_ITEM_TYPE, edit.getType());
        final Intent add = TaskListLinks.editContactIntent(null, "tel:+12025550143");
        assertEquals(Intent.ACTION_INSERT_OR_EDIT, add.getAction());
        assertEquals("+12025550143", add.getStringExtra(ContactsContract.Intents.Insert.PHONE));
    }

    /** A number also offers an SMS (opens the messaging app, sends nothing) and a WhatsApp chat link. */
    @Test
    public void aNumberOffersSmsAndWhatsApp() {
        final android.content.Intent sms = TaskListLinks.smsIntent("tel:%2B41%2044%20777%2077%2077");
        assertEquals(android.content.Intent.ACTION_SENDTO, sms.getAction());
        assertEquals("smsto", sms.getData().getScheme());
        assertEquals("+41 44 777 77 77", sms.getData().getSchemeSpecificPart());

        assertEquals("41447777777", TaskListLinks.internationalDigits("+41 44 777 77 77", "CH"));
        assertEquals("41447777777", TaskListLinks.internationalDigits("0041 44 777 77 77", "CH"));
        assertEquals("41447777777", TaskListLinks.internationalDigits("044 777 77 77", "CH"));
        assertEquals(null, TaskListLinks.internationalDigits("044 777 77 77", ""));
        assertEquals(null, TaskListLinks.internationalDigits("+12", "CH"));

        final android.content.Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        // Without WhatsApp no WhatsApp choice.
        assertEquals(null, TaskListLinks.whatsAppIntent(context, "tel:+41447777777"));
        final android.content.pm.PackageInfo whatsApp = new android.content.pm.PackageInfo();
        whatsApp.packageName = "com.whatsapp";
        org.robolectric.Shadows.shadowOf(context.getPackageManager()).installPackage(whatsApp);
        final android.content.Intent chat = TaskListLinks.whatsAppIntent(context, "tel:+41447777777");
        assertEquals("https://wa.me/41447777777", chat.getDataString());
        assertEquals("com.whatsapp", chat.getPackage());
    }
}
