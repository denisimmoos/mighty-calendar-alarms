// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;

/** The texts of the app fit together: main English, regional English, German, and none in the code. */
public class TextConsistencyTest {

    private static final File RES = new File(new File("src/main").exists() ? "." : "app", "src/main/res");

    private static final Pattern PLACEHOLDER = Pattern.compile("%(?:\\d+\\$)?0?\\d*[dsf]");

    /** British spelling and its American form, the only thing a regional text may change. */
    private static final String[][] SPELLINGS = {
        {"alogue", "alog"}, {"ravelling", "raveling"}, {"ancelled", "anceled"}, {"olour", "olor"},
        {"Grey", "Gray"}, {"ustomise", "ustomize"}, {"nchronise", "nchronize"},
        {"ptimisation", "ptimization"}, {"PTIMISATION", "PTIMIZATION"},
    };

    /** An old regional text would hide every later change of the main text. */
    @Test
    public void regionalEnglish_onlyChangesTheSpelling() throws Exception {
        final Map<String, String> main = texts("values");
        final List<String> wrong = new ArrayList<>();
        final File[] regions = RES.listFiles((dir, name) -> name.startsWith("values-en-r"));
        assertEquals(4, regions == null ? 0 : regions.length);
        for (File region : regions) {
            for (Map.Entry<String, String> text : texts(region.getName()).entrySet()) {
                final String mainText = main.get(text.getKey());
                String american = text.getValue();
                for (String[] spelling : SPELLINGS) {
                    american = american.replace(spelling[0], spelling[1]);
                }
                if (text.getValue().equals(mainText) || !american.equals(mainText)) {
                    wrong.add(region.getName() + " " + text.getKey() + ": " + text.getValue());
                }
            }
        }
        assertEquals("Remove these regional texts:\n" + String.join("\n", wrong), 0, wrong.size());
    }

    /** A missing or different placeholder crashes the app or shows a wrong value in one language. */
    @Test
    public void german_hasTheSamePlaceholdersAsEnglish() throws Exception {
        final Map<String, String> english = texts("values");
        final List<String> wrong = new ArrayList<>();
        for (Map.Entry<String, String> text : texts("values-de").entrySet()) {
            final String mainText = english.get(text.getKey());
            // "One" may spell its number out.
            if (mainText != null && !text.getKey().endsWith("#one")
                && !placeholders(mainText).equals(placeholders(text.getValue()))) {
                wrong.add(text.getKey() + ": " + mainText + " | " + text.getValue());
            }
        }
        assertEquals("Different placeholders:\n" + String.join("\n", wrong), 0, wrong.size());
    }

    /** "Aufgabe" is an item of a task list, "Tasker-Task" a task of the Tasker app. */
    @Test
    public void german_usesOneWordForATaskerTask() throws Exception {
        for (Map.Entry<String, String> text : texts("values-de").entrySet()) {
            assertFalse(text.getKey() + ": " + text.getValue(),
                text.getValue().toLowerCase().contains("tasker-aufgabe")
                    || text.getKey().startsWith("tasker_") && text.getValue().contains("Aufgabe"));
        }
    }

    /** A message written in the code would be English on a German phone. */
    @Test
    public void toasts_useTextResources() throws IOException {
        final Pattern hardCoded = Pattern.compile("CustomToast\\.show\\w*\\([^;]*\"[^;]*;");
        final List<String> wrong = new ArrayList<>();
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(new File(RES, "../java").toPath())) {
            files = walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
        }
        for (Path file : files) {
            final Matcher m = hardCoded.matcher(
                new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            while (m.find()) {
                wrong.add(file.getFileName() + ": " + m.group());
            }
        }
        assertEquals("Texts in the code:\n" + String.join("\n", wrong), 0, wrong.size());
    }

    private static TreeSet<String> placeholders(String text) {
        final TreeSet<String> found = new TreeSet<>();
        final Matcher m = PLACEHOLDER.matcher(text);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }

    /** Every text of all files in the folder, plurals as "name#quantity". */
    private static Map<String, String> texts(String folder) throws Exception {
        final Map<String, String> texts = new LinkedHashMap<>();
        final File[] files = new File(RES, folder).listFiles((dir, name) -> name.endsWith(".xml"));
        assertFalse(folder, files == null || files.length == 0);
        for (File file : files) {
            final Element root =
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getDocumentElement();
            final NodeList strings = root.getElementsByTagName("string");
            for (int i = 0; i < strings.getLength(); i++) {
                final Element string = (Element) strings.item(i);
                texts.put(string.getAttribute("name"), clean(string));
            }
            final NodeList plurals = root.getElementsByTagName("plurals");
            for (int i = 0; i < plurals.getLength(); i++) {
                final Element plural = (Element) plurals.item(i);
                final NodeList items = plural.getElementsByTagName("item");
                for (int j = 0; j < items.getLength(); j++) {
                    final Element item = (Element) items.item(j);
                    texts.put(plural.getAttribute("name") + "#" + item.getAttribute("quantity"), clean(item));
                }
            }
        }
        return texts;
    }

    private static String clean(Element text) {
        final String s = text.getTextContent().trim();
        return s.length() > 1 && s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s;
    }
}
