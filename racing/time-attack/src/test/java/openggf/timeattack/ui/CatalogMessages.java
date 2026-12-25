package openggf.timeattack.ui;

import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModMessageCatalog;
import com.openggf.mods.ModMessages;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Time Attack's own catalog files, for tests of its pages in other languages. */
public final class CatalogMessages {
    private static final Path CATALOG = Path.of("racing/time-attack/src/main/resources/i18n");
    private static Map<String, String> documents;

    private CatalogMessages() { }

    /** Time Attack's messages in {@code language}, which becomes the interface language: restore English after. */
    public static ModMessages in(String language) throws IOException {
        if (documents == null) {
            Map<String, String> read = new TreeMap<>();
            try (Stream<Path> files = Files.walk(CATALOG)) {
                for (Path file : files.filter(path -> path.toString().endsWith(".arb")).toList()) {
                    read.put(CATALOG.relativize(file).toString().replace('\\', '/'), Files.readString(file));
                }
            }
            documents = read;
        }
        UiMessages.selectLanguage(language);
        return ModMessageCatalog.fromDocuments("time-attack", documents, ModInputLimits.production());
    }

    /** Back to English, after {@link #in}. */
    public static void restore() {
        UiMessages.selectLanguage("en");
    }
}
