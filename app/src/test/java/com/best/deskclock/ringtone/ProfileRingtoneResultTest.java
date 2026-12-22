// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.ringtone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Looper;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.utils.RingtoneUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.List;

/** The sound picker of a calendar profile gives a sound back only when one was chosen (#129). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class ProfileRingtoneResultTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    private ActivityController<RingtonePickerActivity> open(Uri current) throws Exception {
        final ActivityController<RingtonePickerActivity> c = Robolectric.buildActivity(RingtonePickerActivity.class,
            RingtonePickerActivity.createCalendarProfileRingtonePickerIntent(mContext, current)).setup();
        awaitList(c.get());
        return c;
    }

    /** The sounds are read on a background thread. */
    private static void awaitList(RingtonePickerActivity activity) throws Exception {
        final RecyclerView list = activity.findViewById(R.id.ringtone_content);
        for (int i = 0; i < 500; i++) {
            shadowOf(Looper.getMainLooper()).idle();
            if (list.getAdapter().getItemCount() > 0) {
                return;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("No sounds listed");
    }

    private static void tapSilent(RingtonePickerActivity activity) {
        final RecyclerView list = activity.findViewById(R.id.ringtone_content);
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, 1080, 4000);
        final List<RingtoneAdapter.RingtoneItem> items = ((RingtoneAdapter) list.getAdapter()).getItems();
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i) instanceof RingtoneHolder holder && holder.isSilent()) {
                list.findViewHolderForAdapterPosition(i).itemView.performClick();
                return;
            }
        }
        throw new AssertionError("Silent is not listed");
    }

    private static Uri resultOf(Activity activity) {
        assertEquals(Activity.RESULT_OK, shadowOf(activity).getResultCode());
        final Intent data = shadowOf(activity).getResultIntent();
        return data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
    }

    @Test
    public void backWithoutAChoiceChangesNothing() throws Exception {
        try (ActivityController<RingtonePickerActivity> c = open(null)) {
            assertNotNull(c.get().getSelectedRingtoneHolder());
            c.get().finish();
            assertEquals(Activity.RESULT_CANCELED, shadowOf(c.get()).getResultCode());
            assertNull(shadowOf(c.get()).getResultIntent());
        }
    }

    @Test
    public void startsWithTheAppsDefaultSound() throws Exception {
        DataModel.getDataModel().setAlarmRingtoneUriFromSettings(RingtoneUtils.RANDOM_RINGTONE);
        try (ActivityController<RingtonePickerActivity> c = open(null)) {
            assertEquals(RingtoneUtils.RANDOM_RINGTONE, c.get().getSelectedRingtoneHolder().getUri());
        }
    }

    @Test
    public void aChosenSoundIsReturnedAlsoAfterRotation() throws Exception {
        try (ActivityController<RingtonePickerActivity> c = open(null)) {
            tapSilent(c.get());
            c.recreate();
            awaitList(c.get());
            c.get().finish();
            assertEquals(RingtoneUtils.RINGTONE_SILENT, resultOf(c.get()));
        }
    }

    /** A picked file whose app answers only when it is let go. */
    private java.util.concurrent.CountDownLatch slowSound(Uri uri) {
        final java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        shadowOf(mContext.getContentResolver()).registerInputStreamSupplier(uri, () -> new java.io.InputStream() {
            @Override
            public int read() {
                try {
                    release.await(30, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return -1;
            }
        });
        return release;
    }

    private static void awaitImport() throws Exception {
        for (int i = 0; i < 500 && SoundImport.runningForTest() > 0; i++) {
            Thread.sleep(10);
        }
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** #143: alarm actions wait for the disk thread, so a slow file never runs there. */
    @Test
    public void aSlowSoundBlocksNothingAndIsChosenAfterARotation() throws Exception {
        final Uri uri = Uri.parse("content://com.example.cloud/slow");
        final java.util.concurrent.CountDownLatch release = slowSound(uri);
        try (ActivityController<RingtonePickerActivity> c = open(null)) {
            c.get().startImport(uri, false);
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { })
                .get(10, java.util.concurrent.TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
            assertTrue(org.robolectric.shadows.ShadowDialog.getLatestDialog().isShowing());
            c.recreate();
            release.countDown();
            awaitImport();
            c.get().finish();
            assertEquals("file", resultOf(c.get()).getScheme());
        } finally {
            release.countDown();
        }
    }

    @Test
    public void aCancelledSoundIsNotChosen() throws Exception {
        final Uri uri = Uri.parse("content://com.example.cloud/never");
        final java.util.concurrent.CountDownLatch release = slowSound(uri);
        try (ActivityController<RingtonePickerActivity> c = open(null)) {
            c.get().startImport(uri, false);
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
            org.robolectric.shadows.ShadowDialog.getLatestDialog().cancel();
            release.countDown();
            awaitImport();
            c.get().finish();
            assertEquals(Activity.RESULT_CANCELED, shadowOf(c.get()).getResultCode());
        } finally {
            release.countDown();
        }
    }
}
