package eggsky.ui;

import com.openggf.mods.ModMessages;
import eggsky.game.Catalog;
import eggsky.game.Vitals;
import eggsky.world.Biome;
import eggsky.world.Biomes;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The title menu lists only the mod's entries; Back, not a menu row, returns to the stock game. */
class TitleMenuTest {
    @Test void menuHasNoStockGameEntry() {
        assertEquals(List.of(TitleMode.MenuItem.NEW_EXPEDITION, TitleMode.MenuItem.HOW_TO_PLAY), TitleMode.menu(false));
        assertEquals(List.of(TitleMode.MenuItem.CONTINUE, TitleMode.MenuItem.NEW_EXPEDITION, TitleMode.MenuItem.HOW_TO_PLAY),
                TitleMode.menu(true));
    }

    @Test void sourceCatalogCoversEveryTableKey() throws Exception {
        String arb;
        try (InputStream in = TitleMenuTest.class.getResourceAsStream("/i18n/source/eggmans-sky.arb")) {
            assertNotNull(in, "source catalog eggmans-sky.arb must exist on classpath");
            arb = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Set<String> keys = new HashSet<>();
        Matcher matcher = Pattern.compile("^  \"([^@\"][^\"]*)\":", Pattern.MULTILINE).matcher(arb);
        while (matcher.find()) {
            keys.add(matcher.group(1));
        }
        ModMessages check = new ModMessages() {
            @Override public String text(String id) {
                assertTrue(keys.contains(id), "Missing catalog key: " + id);
                return id;
            }
            @Override public String text(String id, Map<String, ?> args) { return text(id); }
            @Override public String languageTag() { return "en"; }
        };
        Catalog catalog = new Catalog();
        for (int id : catalog.itemIds()) {
            catalog.name(check, id);
            catalog.info(check, id);
        }
        for (int i = 0; i < Catalog.TECH_COUNT; i++) {
            catalog.techName(check, i);
            catalog.techInfo(check, i);
        }
        for (Biome b : new Biomes().all()) {
            b.title(check);
        }
        for (int c = 0; c <= 8; c++) {
            Biome.climateName(check, c);
            Biome.hazardName(check, c);
            Biome.hazardShortName(check, c);
        }
        for (int w = 0; w <= 8; w++) {
            Biome.weatherName(check, w);
        }
        for (int v = 0; v <= 4; v++) {
            Vitals.name(check, v);
        }
        for (TitleMode.MenuItem m : TitleMode.MenuItem.values()) {
            check.text(m.key);
        }
    }
}
