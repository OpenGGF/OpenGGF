package tractor;

import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModMessageCatalog;
import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.host.SceneText;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class WorkshopTextTest {
    /** A canvas that only measures. */
    private static final SceneCanvas RULER = (SceneCanvas) Proxy.newProxyInstance(
            WorkshopTextTest.class.getClassLoader(), new Class<?>[]{SceneCanvas.class},
            (canvas, method, arguments) -> switch (method.getName()) {
                case "textWidth" -> SceneText.width((String) arguments[0]);
                case "textHeight" -> SceneText.height((String) arguments[0]);
                default -> throw new UnsupportedOperationException(method.getName());
            });

    @Test void theTightSpotsHoldTheWordsOfEveryLanguage() throws IOException {
        Map<String, String> documents = new TreeMap<>();
        Path root = Path.of("src/main/resources/i18n");
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                documents.put(root.relativize(file).toString().replace('\\', '/'), Files.readString(file));
            }
        }
        var messages = ModMessageCatalog.fromDocuments("tractor-factor", documents, ModInputLimits.production());
        assertEquals(19, messages.locales().size(), "OpenGGF's languages other than English");
        Locale before = UiMessages.locale();
        try {
            for (String tag : messages.locales()) {
                UiMessages.selectLanguage(tag);
                fits(tag, messages);
            }
        } finally {
            UiMessages.selectLanguage(before.toLanguageTag());
        }
    }

    private static void fits(String tag, ModMessages messages) {
        for (String row : new String[]{"shed.zone", "shed.act", "shed.route", "shed.parts"}) {
            line(tag, messages, row, Workshop.LABEL);
        }
        line(tag, messages, "parts.harvest", Workshop.PART);
        line(tag, messages, "parts.shield", Workshop.PART);
        for (Garage.Pair part : new Garage(false, 0).parts) {
            line(tag, messages, "part." + part.key(false), Workshop.PART);
            line(tag, messages, "part." + part.key(true), Workshop.PART);
        }
        for (String tip : new String[]{"shed.media", "shed.save_failed", "shed.bookmark", "shed.first", "shed.pause",
                "inspection.finish", "inspection.warning", "inspection.reset", "report.check", "report.skip"}) {
            line(tag, messages, tip, 304);
        }
        fits(tag, "shed.nitro", messages.text("shed.nitro", Map.of("key", messages.text("key.trigger"))), 304);
    }

    private static void line(String tag, ModMessages messages, String id, int room) {
        fits(tag, id, messages.text(id), room);
    }

    private static void fits(String tag, String id, String text, int room) {
        int width = Lettering.line(RULER, text).width();
        assertTrue(width <= room, tag + " " + id + " takes " + width + " of " + room + " pixels");
    }
}
