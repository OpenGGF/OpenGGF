package starpost;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.mods.ModMessages;
import java.io.InputStream;
import java.util.*;
import org.junit.jupiter.api.Test;
import starpost.core.*;
import starpost.festivals.*;
import starpost.museum.Exhibits;
import starpost.orchard.Orchard;
import starpost.people.*;

/**
 * Verifies that every runtime-registered Starpost Valley item, villager, dialogue line, event step,
 * letter, skill, profession, capsule bundle, festival, exhibit and landmark is present in
 * {@code i18n/source/starpost-valley.arb} with exact placeholder-set agreement.
 */
final class LocalisationCatalogTest {
    private static ModMessages loadSource() throws Exception {
        JsonNode root;
        try (InputStream in = LocalisationCatalogTest.class.getResourceAsStream("/i18n/source/starpost-valley.arb")) {
            assertNotNull(in, "i18n/source/starpost-valley.arb must be packaged on the classpath");
            root = new ObjectMapper().readTree(in);
        }
        Map<String, String> values = new HashMap<>();
        Map<String, Set<String>> placeholders = new HashMap<>();
        Iterator<Map.Entry<String, JsonNode>> it = root.fields();
        while (it.hasNext()) {
            var e = it.next();
            String k = e.getKey();
            if (k.startsWith("@@")) {
                continue;
            }
            if (k.startsWith("@")) {
                Set<String> names = new HashSet<>();
                JsonNode ph = e.getValue().path("placeholders");
                if (ph.isObject()) {
                    ph.fieldNames().forEachRemaining(names::add);
                }
                placeholders.put(k.substring(1), names);
            } else {
                values.put(k, e.getValue().asText());
            }
        }
        return new ModMessages() {
            @Override
            public String languageTag() {
                return "en";
            }

            @Override
            public String text(String id) {
                assertTrue(values.containsKey(id), "Missing catalog key: " + id);
                Set<String> expected = placeholders.getOrDefault(id, Set.of());
                assertTrue(expected.isEmpty(), "Key " + id + " requires arguments " + expected);
                return values.get(id);
            }

            @Override
            public String text(String id, Map<String, ?> arguments) {
                assertTrue(values.containsKey(id), "Missing catalog key: " + id);
                Set<String> expected = placeholders.getOrDefault(id, Set.of());
                assertEquals(expected, arguments.keySet(), "Argument mismatch for key " + id);
                return values.get(id);
            }
        };
    }

    @Test
    void everyRuntimeContentKeyResolvesWithExactArguments() throws Exception {
        ModMessages m = loadSource();
        Catalog catalog = new Catalog();
        Game game = new Game(catalog, 1L);

        assertEquals("Starpost Valley", m.text("mod.name"));
        assertFalse(m.text("mod.description").isBlank());

        for (Item item : catalog.items()) {
            assertNotEquals("item." + item.id() + ".name", Msg.itemName(m, item));
            assertNotEquals("item." + item.id() + ".text", Msg.itemText(m, item));
        }

        for (int s = 0; s < 4; s++) {
            assertNotEquals("cal.season." + s, Msg.season(m, s));
            assertNotEquals("cal.season.short." + s, Msg.seasonShort(m, s));
        }
        for (int w = 0; w < 7; w++) {
            assertNotEquals("cal.weekday." + w, Msg.weekday(m, w));
        }
        for (int w = 0; w < 4; w++) {
            assertNotEquals("weather." + w, Msg.weather(m, w));
        }
        for (int s = 0; s < Skills.COUNT; s++) {
            assertNotEquals("skill." + s, Msg.skill(m, s));
            assertNotEquals("skill.short." + s, Msg.skillShort(m, s));
            for (int lvl : new int[] {5, 10}) {
                for (String prof : new Skills().choices(s, lvl)) {
                    assertNotEquals("prof." + prof + ".name", Msg.professionName(m, prof));
                    assertNotEquals("prof." + prof + ".desc", Msg.professionDesc(m, prof));
                }
            }
        }
        for (int t = 0; t <= Sneakers.CHAOS; t++) {
            assertNotEquals("sneaker." + t, Msg.sneakerName(m, t));
        }

        Capsule capsule = new Capsule();
        for (Capsule.Chamber c : capsule.chambers(catalog)) {
            assertNotEquals("capsule.chamber." + c.id() + ".name", Msg.chamberName(m, c));
            assertNotEquals("capsule.chamber." + c.id() + ".reward", Msg.chamberReward(m, c));
            for (Capsule.Bundle b : c.bundles()) {
                assertNotEquals("capsule.bundle." + b.id(), Msg.bundleName(m, b));
            }
        }

        Cast cast = new Cast();
        for (VillagerDef v : cast.all()) {
            assertNotEquals("people." + v.id + ".name", m.text("people." + v.id + ".name"));
            for (Line line : v.lines()) {
                assertNotEquals(line.messageKey(), line.resolve(m, game));
            }
            for (Taste taste : Taste.values()) {
                for (Line line : v.giftLines(taste)) {
                    assertNotEquals(line.messageKey(), line.resolve(m, game));
                }
            }
            for (Line line : v.birthdayGiftLines()) {
                assertNotEquals(line.messageKey(), line.resolve(m, game));
            }
            for (Line line : v.againLines()) {
                assertNotEquals(line.messageKey(), line.resolve(m, game));
            }
            for (Line line : v.thanksLines()) {
                assertNotEquals(line.messageKey(), line.resolve(m, game));
            }
        }
        for (HeartEvent e : cast.events()) {
            for (Step step : e.steps()) {
                if (step.messageKey() != null) {
                    Map<String, Object> args = Msg.speechArgs(m, game, step.text(), step.messageArgs());
                    String rendered = args.isEmpty() ? m.text(step.messageKey()) : m.text(step.messageKey(), args);
                    assertNotEquals(step.messageKey(), rendered);
                }
            }
        }
        for (Letter letter : cast.letters()) {
            Map<String, Object> args = Msg.speechArgs(m, game, letter.text(), null);
            String rendered = args.isEmpty() ? m.text("mail." + letter.id) : m.text("mail." + letter.id, args);
            assertNotEquals("mail." + letter.id, rendered);
        }

        FestivalBook book = new FestivalBook();
        for (Festival f : book.all()) {
            assertNotEquals("fest." + f.id + ".name", m.text("fest." + f.id + ".name"));
            assertNotEquals("fest." + f.id + ".where", m.text("fest." + f.id + ".where"));
            assertNotEquals("fest." + f.id + ".blurb", m.text("fest." + f.id + ".blurb"));
        }
        for (Exhibits.Exhibit e : Exhibits.all(catalog)) {
            assertNotEquals("museum.exhibit." + e.id(), m.text("museum.exhibit." + e.id()));
            assertNotEquals("museum.tab." + e.id(), m.text("museum.tab." + e.id()));
            for (int i = 0; i < e.milestones().size(); i++) {
                assertNotEquals("museum.milestone." + e.id() + "." + i, m.text("museum.milestone." + e.id() + "." + i));
            }
        }
        for (String tree : List.of(Orchard.PALM, Orchard.RING_FRUIT, Orchard.CHAOS_CHERRY)) {
            assertNotEquals("orchard.tree." + tree, m.text("orchard.tree." + tree));
        }
        for (int c = 5; c <= 40; c += 5) {
            assertNotEquals("ruins.landmark." + c, m.text("ruins.landmark." + c));
        }
    }

    @Test void professionChoicesDiscloseUnimplementedBenefits() throws Exception {
        var messages = loadSource();
        for (String profession : List.of("smelter", "palm_tapper", "lure_maker", "brawler", "diver",
                "geologist", "insta_shield", "pot_master", "tracker", "trapper", "shard_hunter",
                "hyper_bopper", "drop_dash", "prospector", "acrobat")) {
            assertEquals("NO EFFECT IN THIS VERSION.", Msg.professionDesc(messages, profession), profession);
            assertEquals(Msg.professionDesc(messages, profession), Msg.professionDesc(null, profession));
        }
        assertNotEquals(Msg.professionDesc(messages, "smelter"), Msg.professionDesc(messages, "scrapper"));
    }

    @Test void swarmForecastResolvesInTheMorningCatalog() throws Exception {
        assertEquals(Game.weatherName(Game.SWARM), Msg.weather(loadSource(), Game.SWARM));
    }
}
