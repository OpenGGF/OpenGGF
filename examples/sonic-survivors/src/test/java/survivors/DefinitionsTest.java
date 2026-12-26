package survivors;

import com.openggf.level.objects.ObjectServices;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** Pure owner-definition checks runnable in the exported creator fork, without a ROM. */
class DefinitionsTest {
    private static Object definitions() throws Exception {
        try { return Class.forName("survivors.Definitions").getDeclaredConstructor().newInstance(); }
        catch (ClassNotFoundException missing) { return null; }
    }

    @Test void warmedEnemyTraitsReuseOnePreparedDefinition() throws Exception {
        Object definitions = definitions();
        var enemy = new Enemy(Enemy.spawnAt(100, 200, Species.COCONUTS, false));
        enemy.setServices((ObjectServices) Proxy.newProxyInstance(ObjectServices.class.getClassLoader(),
                new Class<?>[]{ObjectServices.class}, (proxy, method, args) -> {
                    if (method.getName().equals("gameService")) return definitions;
                    throw new AssertionError("Unexpected definition lookup dependency: " + method.getName());
                }));
        enemy.traits();
        var distinct = Collections.newSetFromMap(new IdentityHashMap<Species.Traits, Boolean>());
        for (int lookup = 0; lookup < 1000; lookup++) distinct.add(enemy.traits());
        System.out.println("Warmed Enemy.traits: 1000 lookups, " + distinct.size() + " distinct trait records");
        assertEquals(1, distinct.size(), "warmed lookups reuse the immutable owner definition");
    }

    @Test void frameArraysCannotMutateAnExistingTrait() {
        var traits = Species.of(Species.COCONUTS);
        int first = traits.frame(0);
        int[] exposed = traits.frames();
        exposed[0] = 999;
        assertEquals(first, traits.frame(0));
        assertNotSame(traits.frames(), traits.frames());
    }

    private static Object lookup(Object definitions, String name, int id) throws Exception {
        assertNotNull(definitions, "one owner catalogue is prepared before lookups");
        return definitions.getClass().getDeclaredMethod(name, int.class).invoke(definitions, id);
    }

    @Test void preparedSpeciesPreserveEveryAuthoredTraitAndWrappedId() throws Exception {
        Object definitions = definitions();
        for (int id = 0; id < Species.COUNT; id++) {
            var expected = Species.of(id);
            var actual = (Species.Traits) lookup(definitions, "species", id);
            assertSame(actual, lookup(definitions, "species", id + Species.COUNT));
            assertSame(actual, lookup(definitions, "species", id - Species.COUNT));
            for (var component : Species.Traits.class.getRecordComponents()) {
                if (component.getName().equals("frames")) assertArrayEquals(expected.frames(), actual.frames());
                else assertEquals(component.getAccessor().invoke(expected), component.getAccessor().invoke(actual),
                        "species " + id + " " + component.getName());
            }
            for (int tick = 0; tick < 100; tick++) assertEquals(expected.frame(tick), actual.frame(tick));
        }
    }

    @SuppressWarnings("unchecked")
    @Test void preparedLineupsKeepEncounterOrderAndRejectConsumerMutation() throws Exception {
        Object definitions = definitions();
        for (int stage = 0; stage < Stages.COUNT; stage++) {
            Object lineup = lookup(definitions, "stage", stage);
            assertSame(lineup, lookup(definitions, "stage", stage));
            List<Integer> ground = (List<Integer>) lineup.getClass().getDeclaredMethod("ground").invoke(lineup);
            List<Integer> air = (List<Integer>) lineup.getClass().getDeclaredMethod("air").invoke(lineup);
            List<Integer> frames = (List<Integer>) lineup.getClass().getDeclaredMethod("bossFrames").invoke(lineup);
            assertEquals(java.util.Arrays.stream(Stages.ground(stage)).boxed().toList(), ground);
            assertEquals(java.util.Arrays.stream(Stages.air(stage)).boxed().toList(), air);
            assertEquals(java.util.Arrays.stream(Stages.bossFrames(stage)).boxed().toList(), frames);
            assertEquals(Stages.averageHp(stage), lineup.getClass().getDeclaredMethod("averageHp").invoke(lineup));
            assertThrows(UnsupportedOperationException.class, () -> ground.add(999));
            assertThrows(UnsupportedOperationException.class, () -> air.add(999));
            assertThrows(UnsupportedOperationException.class, () -> frames.set(0, 999));
        }
    }

    @Test void independentOwnerGraphsPrepareTheirOwnTables() throws Exception {
        Object first = definitions(), second = definitions();
        var distinctSpecies = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        var distinctLineups = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        for (int lookup = 0; lookup < 1000; lookup++) {
            int id = lookup % Species.COUNT, stage = lookup % Stages.COUNT;
            Object species = lookup(first, "species", id), lineup = lookup(first, "stage", stage);
            distinctSpecies.add(species);
            distinctLineups.add(lineup);
            assertNotSame(species, lookup(second, "species", id));
            assertNotSame(lineup, lookup(second, "stage", stage));
        }
        assertEquals(Species.COUNT, distinctSpecies.size());
        assertEquals(Stages.COUNT, distinctLineups.size());
    }
    /** Sonic 2's level-select font (ArtNem_FontStuff, s2.asm:4677-4682) plus the blank. */
    private static final String MENU_FONT = "0123456789*@:.ABCDEFGHIJKLMNOPQRSTUVWXYZ ";

    private static List<String> catalogueText() {
        var out = new java.util.ArrayList<String>();
        for (int id = 0; id < Upgrades.COUNT; id++) {
            out.add(Upgrades.name(id));
            out.add(Upgrades.kindName(id));
            out.add(Upgrades.unlockShort(id));
            out.add(Upgrades.unlockRequirement(id));
            out.add(Hud.abbreviation(id));
            for (int level = 1; level <= Upgrades.maxLevel(id); level++) out.add(Upgrades.effect(id, level));
        }
        for (int evo = 0; evo < Upgrades.EVOLUTIONS; evo++) { out.add(Upgrades.evoName(evo)); out.add(Upgrades.evoEffect(evo)); }
        for (int item = 0; item < Profile.SHOP_COUNT; item++) { out.add(Profile.shopName(item)); out.add(Profile.shopEffect(item)); }
        for (int e = 0; e < Profile.EMERALDS; e++) { out.add(Profile.emeraldName(e)); out.add(Profile.emeraldEffect(e)); }
        for (int rule = 0; rule < Rules.COUNT; rule++) { out.add(Rules.name(rule)); out.add(Rules.effect(rule)); }
        for (int stage = Stages.EHZ; stage <= Stages.DEZ; stage++) {
            out.add(Stages.name(stage)); out.add(Stages.bossName(stage)); out.add(Stages.eventName(stage));
        }
        for (int act = 0; act < 3; act++) out.add(Stages.actFlavour(act));
        for (int mode = 0; mode < 3; mode++) out.add(RunState.modeName(mode));
        for (int tab = 0; tab < 4; tab++) out.add(Hud.tabName(tab));
        return out;
    }

    @Test void everyCatalogueStringIsDrawnLetterForLetterInTheMenuFont() {
        // Text.menuText drops any sign the font lacks, so a stray comma or dash would vanish silently.
        var bad = new java.util.ArrayList<String>();
        for (String text : catalogueText()) {
            for (char c : text.toCharArray()) {
                if (MENU_FONT.indexOf(c) < 0) { bad.add('"' + text + "\" has '" + c + "'"); break; }
            }
        }
        assertEquals(List.of(), bad, "catalogue strings outside Sonic 2's menu font");
    }

    @Test void onlyScriptsThatJoinOrStackTheirLettersNeedShapedText() {
        for (String text : List.of("Größe Żółw", "Уровень 4 → 5", "生存", "レベルアップ", "서바이벌")) {
            assertFalse(Text.needsShaping(text), text);
        }
        for (String text : List.of("درع", "ڈھال", "ढाल", "ঢাল", "โล่")) assertTrue(Text.needsShaping(text), text);
        assertEquals("Lager EMERALD HILL", Text.visible("Lager \u2068EMERALD HILL\u2069"),
                "NameFont would draw the direction marks around a name as boxes");
    }

    @Test void chestPrizeRowsFitTheirPanel() {
        int inner = Hud.CHEST_PANEL_W - 20, gap = 16;
        var bad = new java.util.ArrayList<String>();
        for (int evo = 0; evo < Upgrades.EVOLUTIONS; evo++) {
            // The evolution's name has its own line; its effect is indented 8 on the next.
            if (Text.menuWidth(Upgrades.evoName(evo)) > inner) bad.add(Upgrades.evoName(evo));
            if (Text.menuWidth(Upgrades.evoEffect(evo)) + 8 > inner) bad.add(Upgrades.evoEffect(evo));
        }
        for (int id = 0; id < Upgrades.COUNT; id++) {
            String name = Upgrades.name(id) + " LV " + Upgrades.maxLevel(id);
            String detail = "NEW " + Upgrades.kindName(id);
            if (Text.menuWidth(name) + gap + Text.menuWidth(detail) > inner) bad.add(name + " | " + detail);
        }
        assertEquals(List.of(), bad, "chest rows that would overprint");
    }

    @Test void eliteHordeHalvesOpeningInterval() throws Exception {
        RunState run = new RunState();
        Stage stage = new Stage(Stage.spawnAt(100, 200));
        stage.setServices((ObjectServices) Proxy.newProxyInstance(ObjectServices.class.getClassLoader(),
                new Class<?>[]{ObjectServices.class}, (proxy, method, args) ->
                        args[0] == RunState.class ? run : Arena.of(Stages.EHZ, 0)));
        var begin = Stage.class.getDeclaredMethod("beginFight");
        begin.setAccessible(true);
        begin.invoke(stage);
        assertEquals(1800, stage.eliteTimer);
        run.rules = 1 << Rules.ELITE_HORDE;
        begin.invoke(stage);
        assertEquals(900, stage.eliteTimer);
    }

    @Test void killingTheBossClearsAnEliteHitInTheSameFrame() throws Exception {
        var stage = new Stage(Stage.spawnAt(100, 200));
        var enemy = new Enemy(Enemy.spawnAt(100, 200, Species.COCONUTS, true), 10);
        var run = new RunState();
        var camera = new com.openggf.camera.Camera();
        var manager = new com.openggf.level.objects.ObjectManager(List.of(), null, 0, null, null, null, camera, null) {
            @Override public java.util.Collection<com.openggf.level.objects.ObjectInstance> getActiveObjects() {
                return List.of(stage, enemy);
            }
        };
        var defs = definitions();
        ObjectServices services = (ObjectServices) Proxy.newProxyInstance(ObjectServices.class.getClassLoader(),
                new Class<?>[]{ObjectServices.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "gameService" -> args[0] == RunState.class ? run : args[0] == Arena.class ? Arena.of(Stages.DEZ, 0) : defs;
                    case "objectManager" -> manager;
                    case "camera" -> camera;
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
        stage.setServices(services);
        enemy.setServices(services);
        assertFalse(enemy.hurt(1, 0));
        assertTrue(enemy.alive());
        stage.onBossBeaten();
        assertFalse(enemy.alive());
        assertEquals(1, run.kills);
        assertEquals(0, run.elitesDefeated);
    }

    @Test void pickerShowsTheLevelsGrantedAtTheSelectedStage() throws Exception {
        var storage = (com.openggf.mods.ModStorage) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{com.openggf.mods.ModStorage.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "read" -> java.util.Optional.empty();
                    case "list" -> List.of();
                    default -> true;
                });
        var profile = new Profile(storage);
        profile.unlocked = 7;
        var messages = new com.openggf.mods.ModMessages() {
            int levels;
            public String languageTag() { return "en"; }
            public String text(String id) { return id; }
            public String text(String id, java.util.Map<String, ?> args) {
                if (args.containsKey("levels")) levels = (int) args.get("levels");
                return "STAGE";
            }
        };
        var title = new SurvivorsTitle(null, () -> profile, messages);
        var selected = SurvivorsTitle.class.getDeclaredField("selected");
        selected.setAccessible(true);
        var picker = SurvivorsTitle.class.getDeclaredMethod("drawPicker", com.openggf.mods.ui.PixelCanvas.class, int.class, float.class);
        picker.setAccessible(true);
        var canvas = new com.openggf.mods.ui.PixelCanvas() {
            public int width() { return 320; }
            public int height() { return 224; }
            public void fill(int x, int y, int width, int height, int argb) { }
        };
        for (int stage : new int[]{0, 2, 7}) {
            var run = new RunState();
            run.begin(stage, profile, 17);
            selected.setInt(title, stage);
            picker.invoke(title, canvas, 320, 1f);
            assertEquals(run.pendingLevels, messages.levels);
        }
    }

    @Test void standingInvincibleContactStillDamagesTheBoss() {
        var sonic = new com.openggf.sprites.playable.Sonic("sonic", (short) 100, (short) 200);
        sonic.setAir(false);
        sonic.setInvincibleFrames(30);
        Boss boss = new Boss(Boss.spawnAt(100, 200, Stages.EHZ), 10);
        boss.setServices((ObjectServices) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ObjectServices.class}, (p, method, args) -> null));
        boss.onPlayerAttack(sonic, null);
        assertTrue(boss.hp() < 10);
    }

    @Test void asteronFusesStartOnApproachWhateverTheSpawnColumn() throws Exception {
        var defs = definitions();
        for (int x : new int[]{0, 3}) {
            var enemy = new Enemy(Enemy.spawnAt(x, 100, Species.ASTERON, false));
            var shots = new java.util.concurrent.atomic.AtomicInteger();
            enemy.setServices((ObjectServices) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{ObjectServices.class}, (p, method, args) -> {
                        if (method.getName().equals("gameService") && args[0] == Definitions.class) return defs;
                        if (method.getName().equals("findFloorSurface"))
                            return new com.openggf.level.objects.TerrainSurface(false, 0, 0, 0);
                        if (method.getName().equals("spawnAuxiliary")) shots.incrementAndGet();
                        return method.getReturnType() == boolean.class ? false : null;
                    }));
            for (int tick = 1; tick <= 20; tick++) {
                enemy.updateMovement(tick, null);
                assertEquals(0, shots.get());
            }
            enemy.updateMovement(21, null);
            assertEquals(5, shots.get());
        }
    }

    @Test void victoryKeepsBothStageAndSettlementUnlocks() throws Exception {
        var storage = (com.openggf.mods.ModStorage) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{com.openggf.mods.ModStorage.class}, (p, m, a) -> switch (m.getName()) {
                    case "read" -> java.util.Optional.empty();
                    case "list" -> List.of();
                    default -> true;
                });
        var profile = new Profile(storage);
        var run = new RunState();
        run.begin(Stages.DEZ, profile, 17);
        var stage = new Stage(Stage.spawnAt(100, 200));
        var camera = new com.openggf.camera.Camera();
        stage.setServices((ObjectServices) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ObjectServices.class}, (p, m, a) -> switch (m.getName()) {
                    case "gameService" -> a[0] == RunState.class ? run : a[0] == Profile.class ? profile : Arena.of(Stages.DEZ, 0);
                    case "camera" -> camera;
                    default -> null;
                }));
        run.bestCombo = 25;
        stage.newUnlocks = profile.claimNewUnlocks(profile.upgradePool(run, 0, 0));
        run.elitesDefeated = 20;
        var bank = Stage.class.getDeclaredMethod("bank", boolean.class, boolean.class);
        bank.setAccessible(true);
        bank.invoke(stage, true, false);
        assertTrue((stage.newUnlocks & (1 << Upgrades.COMBO_KEEPER)) != 0);
        assertTrue((stage.newUnlocks & (1 << Upgrades.REACH)) != 0);
    }
}
