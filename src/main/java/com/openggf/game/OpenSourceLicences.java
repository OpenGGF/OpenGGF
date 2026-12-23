package com.openggf.game;

import com.openggf.i18n.UiMessages;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The licence texts and notices a package carries, for players to read in the app.
 *
 * <p>A package that bundles its notices with the engine writes {@code META-INF/openggf/licences.index}:
 * one tab-separated line per entry. {@code library<TAB>name<TAB>version<TAB>licence} names a bundled
 * third-party library; {@code document<TAB>path} names a text under {@code META-INF/openggf/}. The Android
 * packager writes the index from what it actually packs. Desktop packages keep these files beside the
 * program instead and have no index.
 */
public final class OpenSourceLicences {
    static final String ROOT = "/META-INF/openggf/";
    static final String INDEX = ROOT + "licences.index";
    private static final java.util.regex.Pattern LINK = java.util.regex.Pattern.compile("\\[([^\\]]+)]\\(([^)]+)\\)");

    record Library(String name, String version, String licence) { }
    record Index(List<Library> libraries, List<String> documents) { }

    private OpenSourceLicences() {
    }

    /** True when this package carries a licence index. */
    public static boolean available() {
        return OpenSourceLicences.class.getResource(INDEX) != null;
    }

    /** The page: the included libraries, then each document in index order. */
    public static MenuDetailsScreen.Content content() {
        Index index = parse(read(INDEX));
        var sections = new ArrayList<MenuDetailsScreen.Section>();
        var included = new ArrayList<MenuDetailsScreen.Row>();
        included.add(new MenuDetailsScreen.Row("OpenGGF", "GPL-3.0-only"));
        for (Library library : index.libraries())
            included.add(new MenuDetailsScreen.Row(library.name() + " " + library.version(), library.licence()));
        sections.add(new MenuDetailsScreen.Section(UiMessages.text("menu.licences.included"), included, false));
        for (String document : index.documents())
            sections.addAll(document(document, read(ROOT + document)));
        return new MenuDetailsScreen.Content(UiMessages.text("menu.licences.title"), "",
                UiMessages.text("menu.licences.intro"), MenuDetailsScreen.Tone.INFO, sections, "", List.of(), "");
    }

    static Index parse(String text) {
        var libraries = new ArrayList<Library>();
        var documents = new ArrayList<String>();
        for (String line : text.split("\n")) {
            String[] field = line.strip().split("\t");
            if (field.length == 4 && field[0].equals("library")) libraries.add(new Library(field[1], field[2], field[3]));
            else if (field.length == 2 && field[0].equals("document") && !field[1].contains(".."))
                documents.add(field[1]);
        }
        return new Index(List.copyOf(libraries), List.copyOf(documents));
    }

    /**
     * One document as page sections. Plain texts become one section of paragraphs. Markdown files start a
     * section at each heading, give each list item its own row and drop inline markup, so players read
     * text rather than syntax.
     */
    static List<MenuDetailsScreen.Section> document(String path, String text) {
        if (!path.endsWith(".md")) return List.of(section(path, paragraphs(text)));
        var sections = new ArrayList<MenuDetailsScreen.Section>();
        String title = path;
        var block = new StringBuilder();
        for (String line : text.replace("\r", "").split("\n", -1)) {
            String trimmed = line.strip();
            if (trimmed.startsWith("#")) {
                if (sections.isEmpty() && trimmed.startsWith("# ")) continue;
                sections.add(section(title, markdownParagraphs(block.toString())));
                title = inline(trimmed.replaceFirst("^#+\\s*", ""));
                block.setLength(0);
            } else {
                block.append(line).append('\n');
            }
        }
        sections.add(section(title, markdownParagraphs(block.toString())));
        sections.removeIf(section -> section.rows().isEmpty() && !section.title().equals(path));
        return sections;
    }

    private static MenuDetailsScreen.Section section(String title, List<String> paragraphs) {
        return new MenuDetailsScreen.Section(title, paragraphs.stream().map(p -> new MenuDetailsScreen.Row("", p)).toList(), false);
    }

    private static List<String> markdownParagraphs(String text) {
        var lines = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            String trimmed = line.strip();
            // A list item starts its own paragraph.
            if (trimmed.matches("[-*] .*")) {
                lines.append('\n').append("- ").append(trimmed.substring(2));
            } else {
                lines.append(line);
            }
            lines.append('\n');
        }
        return paragraphs(lines.toString()).stream().map(OpenSourceLicences::inline).toList();
    }

    /** Drops Markdown emphasis and code marks; a link keeps its text, and its address when it leaves the package. */
    static String inline(String text) {
        // A find loop rather than Matcher.replaceAll(Function), which Android only has from API 34.
        var link = LINK.matcher(text);
        var linked = new StringBuilder();
        int end = 0;
        while (link.find()) {
            linked.append(text, end, link.start()).append(link.group(1));
            if (link.group(2).startsWith("http")) linked.append(" (").append(link.group(2)).append(')');
            end = link.end();
        }
        linked.append(text, end, text.length());
        return linked.toString().replace("`", "").replace("**", "");
    }

    /** Blank-line separated paragraphs, each reflowed onto one line so narrow screens can rewrap it. */
    static List<String> paragraphs(String text) {
        var result = new ArrayList<String>();
        var current = new StringBuilder();
        for (String line : text.replace("\r", "").split("\n", -1)) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                if (!current.isEmpty()) result.add(current.toString());
                current.setLength(0);
            } else {
                if (!current.isEmpty()) current.append(' ');
                current.append(trimmed);
            }
        }
        if (!current.isEmpty()) result.add(current.toString());
        return result;
    }

    private static String read(String resource) {
        try (InputStream input = OpenSourceLicences.class.getResourceAsStream(resource)) {
            if (input == null) throw new IllegalStateException("Missing packaged licence text " + resource);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
