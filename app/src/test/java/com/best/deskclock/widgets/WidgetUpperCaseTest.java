// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.utils.WidgetUtils;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Locale;

/** Issue #21: widget text is upper-cased with the app's language, not the phone's (Turkish İ). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "tr")
public class WidgetUpperCaseTest {

    private final Locale mDefault = Locale.getDefault();

    @After
    public void tearDown() {
        Locale.setDefault(mDefault);
    }

    @Test
    public void turkishPhoneKeepsPlainI() {
        Locale.setDefault(new Locale("tr", "TR"));
        Context context = ApplicationProvider.getApplicationContext();
        assertEquals("WI-FI", WidgetUtils.toUpperCase(context, "Wi-Fi"));
    }

    @Test
    public void germanAppUsesGerman() {
        Locale.setDefault(new Locale("tr", "TR"));
        Context context = ApplicationProvider.getApplicationContext();
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString(PreferencesKeys.KEY_LANGUAGE_CODE, "de").commit();
        assertEquals(Locale.GERMAN, WidgetUtils.getAppTextLocale(context));
        assertEquals("STRASSE IM WIND", WidgetUtils.toUpperCase(context, "Straße im Wind"));
    }
}
