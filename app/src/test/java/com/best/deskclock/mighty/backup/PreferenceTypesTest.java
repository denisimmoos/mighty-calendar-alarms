// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.best.deskclock.settings.PreferencesKeys;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Issue #132: {@link PreferenceTypes} must know every setting with the type the app reads it in. A new
 * setting that is missing there, or has another type there, makes this test fail.
 */
public class PreferenceTypesTest {

    private static final Map<String, Class<?>> TYPES = Map.of("Boolean", Boolean.class, "Int", Integer.class,
        "Long", Long.class, "String", String.class, "StringSet", Set.class);

    private static final Pattern READ = Pattern.compile(
        "[pP]refs\\w*\\s*\\.get(Boolean|Int|Long|String|StringSet)\\(\\s*(?:PreferencesKeys\\.)?(KEY_\\w+)");
    private static final Pattern CONSTANT = Pattern.compile("String (KEY_\\w+) =\\s*\"([^\"]+)\"");

    @Test
    public void everySettingHasTheTypeTheAppReads() throws IOException {
        final List<String> wrong = new ArrayList<>();
        int checked = 0;
        final List<Path> sources;
        try (Stream<Path> files = Files.walk(Paths.get("src/main/java"))) {
            sources = files.filter(file -> file.toString().endsWith(".java")).toList();
        }
        for (Path file : sources) {
            final String source = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            final Matcher read = READ.matcher(source);
            while (read.find()) {
                final String key = valueOf(read.group(2), source);
                // Values kept outside the main settings have short names, such as "mute_mode".
                if (key == null || !key.startsWith("key_")) {
                    continue;
                }
                checked++;
                if (PreferenceTypes.typeOf(key) != TYPES.get(read.group(1))) {
                    wrong.add(key + " is read as " + read.group(1) + " in " + file.getFileName());
                }
            }
        }
        assertTrue("Missing or wrong in PreferenceTypes: " + wrong, wrong.isEmpty());
        assertTrue("Only " + checked + " settings found in the sources", checked > 200);
    }

    @Test
    public void numberedSettingsAreKnown() {
        assertEquals(Integer.class, PreferenceTypes.typeOf("timer_state_12"));
        assertEquals(Long.class, PreferenceTypes.typeOf("timer_time_left_0"));
        assertEquals(String.class, PreferenceTypes.typeOf("city_id_3"));
        assertEquals(Integer.class, PreferenceTypes.typeOf("DigitalAppWidgetProvider_widget_count"));
        assertEquals(null, PreferenceTypes.typeOf("some_new_setting"));
    }

    private static String valueOf(String constant, String source) {
        final Matcher own = CONSTANT.matcher(source);
        while (own.find()) {
            if (own.group(1).equals(constant)) {
                return own.group(2);
            }
        }
        try {
            return (String) PreferencesKeys.class.getField(constant).get(null);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }
}
