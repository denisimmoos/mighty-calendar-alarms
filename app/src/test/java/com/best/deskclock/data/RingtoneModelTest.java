// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

/**
 * Issue #143: the sound picker lists the own sounds in the background while more of them are
 * imported from a folder.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class RingtoneModelTest {

    @Rule
    public TemporaryFolder mTemp = new TemporaryFolder();

    private RingtoneModel mModel;

    @Before
    public void setUp() throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        mModel = new RingtoneModel(context, prefs);
        add("Bell", 1);
        add("Rooster", 2);
    }

    @After
    public void tearDown() {
        mModel.releaseResources();
    }

    private Uri add(String title, int size) throws Exception {
        final File file = mTemp.newFile();
        Files.write(file.toPath(), new byte[size]);
        return mModel.customRingtoneToAdd(Uri.fromFile(file), title);
    }

    @Test
    public void addingAndRemovingSoundsWhileTheyAreListed() throws Exception {
        final List<CustomRingtone> listed = mModel.getCustomRingtones();
        int seen = 0;
        for (CustomRingtone ringtone : listed) {
            seen++;
            add("New " + seen, 10 + seen);
            mModel.removeCustomRingtone(ringtone.getUri());
        }
        assertEquals(2, seen);
        final List<CustomRingtone> now = mModel.getCustomRingtones();
        assertEquals(2, now.size());
        assertEquals("New 1", now.get(0).getTitle());
        assertEquals("New 2", now.get(1).getTitle());
    }

    /** The picker copies the files off the main thread now. */
    @Test
    public void aSoundCanBeAddedOnABackgroundThread() throws Exception {
        final Uri[] added = new Uri[1];
        final Throwable[] error = new Throwable[1];
        final File file = mTemp.newFile();
        Files.write(file.toPath(), new byte[20]);
        final Thread thread = new Thread(() -> {
            try {
                added[0] = DataModel.getDataModel().customRingtoneToAdd(Uri.fromFile(file), "Background");
            } catch (Throwable e) {
                error[0] = e;
            }
        });
        thread.start();
        thread.join();
        assertEquals(null, error[0]);
        assertTrue(new File(added[0].getPath()).isFile());
    }
}
