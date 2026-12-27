package eggsky;

import eggsky.core.Recolor;
import eggsky.space.Body;
import eggsky.space.SpaceMode;
import eggsky.world.Galaxy;
import eggsky.world.Planet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GenerationTest {
    @Test void continueRecoversAStarpostLeftBehindByWarp() {
        Game g = new ArtFixture().game();
        g.newExpedition(42, 1, null);
        var dest = g.galaxy.near(0, 0, 600).stream().filter(s -> s.planetCount == 2).findFirst().orElseThrow();
        g.player.systemId = dest.id;
        g.player.planet = -1;
        g.player.beaconPlanet = 3;
        g.player.beaconX = 500;
        g.player.statWarps = 7;
        assertTrue(g.save());
        assertTrue(g.hasSave());
        assertTrue(g.load());
        assertEquals(7, g.player.statWarps);
        assertEquals(-1, g.player.beaconPlanet);
        assertEquals(0f, g.player.beaconX);
        g.player.planet = 3;
        assertTrue(g.save());
        assertFalse(g.hasSave(), "invalid current planet remains an error");
    }

    @Test void newGalaxyAtTheSameCoordinateReplacesPlanetAndOrbitalTexture() throws Exception {
        ArtFixture fixture=new ArtFixture();Game retained=fixture.game();
        retained.newExpedition(42,1,null);retained.player.systemId=0;
        Planet first=retained.buildPlanet(0);Object firstTexture=orbit(retained);
        retained.newExpedition(73,2,null);retained.player.systemId=0;
        Planet second=retained.buildPlanet(0);Object secondTexture=orbit(retained);
        assertNotSame(first,second,"same coordinate in another generation builds its own planet");
        assertNotSame(firstTexture,secondTexture,"orbit cache includes the generation");
        Game fresh=fixture.game();fresh.newExpedition(73,2,null);fresh.player.systemId=0;
        Planet expected=fresh.buildPlanet(0);
        assertEquals(expected.spec.seed,second.spec.seed);
        assertArrayEquals(expected.backdrop.pixels(),second.backdrop.pixels());
        for(int i=0;i<expected.minerals.getFirst().sprites.length;i++)
            assertArrayEquals(expected.minerals.getFirst().sprites[i].image().pixels(),second.minerals.getFirst().sprites[i].image().pixels());
        assertTrue(retained.save());assertTrue(retained.load());
        assertNotSame(second,retained.buildPlanet(0),"Continue replaces generation-owned data");
    }
    @Test void carvingLivesWithTheCurrentPlanetAndIsNotInTheExpeditionSave() {
        Game game=new ArtFixture().game();game.newExpedition(42,1,null);
        Planet active=game.buildPlanet(0);int x=0,y=-1;
        for(;x<active.terrain.width();x+=16){y=active.terrain.topFloor(x);if(y>=0)break;}
        assertTrue(y>=0);String saved=game.player.encode();
        assertTrue(active.terrain.carve(x,y+3,6)>0);assertTrue(active.terrain.carvedCells()>0);
        assertSame(active,game.buildPlanet(0),"orbit/relanding on the retained planet preserves edits");
        assertEquals(saved,game.player.encode(),"carving does not alter the v1 stream");
        assertTrue(game.system().planetCount>1);assertNotNull(game.buildPlanet(1));
        Planet rebuilt=game.buildPlanet(0);assertNotSame(active,rebuilt);assertEquals(0,rebuilt.terrain.carvedCells());
        assertTrue(game.save());assertTrue(game.load());assertEquals(0,game.buildPlanet(0).terrain.carvedCells());
    }
    @Test void launchAndFlightSaveTheActiveOrbitBeforeAnyModeExit() {
        Game game = new ArtFixture().game();
        game.newExpedition(42, 1, null);
        game.launch();
        var flight = (SpaceMode) game.mode();
        flight.exit(game);
        var expected = game.player;
        assertTrue(Math.hypot(expected.spaceX, expected.spaceZ) > 1000);
        assertTrue(game.load());
        assertEquals(expected.spaceX, game.player.spaceX);
        assertEquals(expected.spaceY, game.player.spaceY);
        assertEquals(expected.spaceZ, game.player.spaceZ);
        game.player.spaceY = -8000;
        game.player.spaceYaw = 10;
        assertTrue(game.save());
        assertTrue(game.load());
        assertEquals(expected.spaceY, game.player.spaceY);
        assertEquals(expected.spaceYaw, game.player.spaceYaw);
    }

    private Object orbit(Game game) throws Exception {
        SpaceMode mode=new SpaceMode(SpaceMode.ARRIVE_LAUNCH,0);mode.enter(game);
        var field=SpaceMode.class.getDeclaredField("bodies");field.setAccessible(true);
        return ((Body)((List<?>)field.get(mode)).getFirst()).texture;
    }
    @Test void missionWaitsUntilItsBonusFitsAfterDelivery() {
        Game g = new ArtFixture().game();
        g.newExpedition(42, 1, null);
        var cargo = g.player.cargo;
        cargo.add(eggsky.game.Catalog.FERRITE, 16 * 250);
        eggsky.game.Missions.accept(g.player, new long[] {eggsky.game.Missions.DELIVER,
                eggsky.game.Catalog.FERRITE, 40, 0, 1270, 30, eggsky.game.Catalog.WARP_CELL, 1});
        String before = g.player.encode();
        assertNull(eggsky.game.Missions.handIn(g));
        assertEquals(before, g.player.encode());
        cargo.remove(eggsky.game.Catalog.FERRITE, 210);
        assertNotNull(eggsky.game.Missions.handIn(g));
        assertEquals(1, cargo.count(eggsky.game.Catalog.WARP_CELL));
        assertEquals(15 * 250, cargo.count(eggsky.game.Catalog.FERRITE));
        assertNull(eggsky.game.Missions.handIn(g));
    }

    @Test void rejectedLoadPreservesActiveStateAndTheOriginalStoredBytes() {
        ArtFixture fixture=new ArtFixture();Game game=fixture.game();
        game.newExpedition(42,1,null);game.player.systemId=0;
        Planet activePlanet=game.buildPlanet(0);var active=game.player;String before=active.encode();
        for(String text:List.of("arbitrary prose",before.replace("version=1","version=999"),
                before.replace("bonusSlots=0","bonusSlots=1000000"),"x".repeat(1048577))) {
            fixture.storage.files.put(Game.SAVE_FILE,text);
            assertFalse(game.hasSave());assertFalse(game.load());
            assertSame(active,game.player);assertSame(activePlanet,game.planet());assertEquals(before,active.encode());
            assertFalse(game.save());assertEquals(text,fixture.storage.files.get(Game.SAVE_FILE));
        }
    }
    @Test void aSaveInPlayUsesTheShipInsteadOfAnEarlierMenuVisit() {
        Game g = new ArtFixture().game();
        g.newExpedition(42, 1, null);
        g.player.surfaceX = 100;
        g.player.surfaceY = 10;
        var surface = new eggsky.surface.SurfaceMode(g.buildPlanet(0),
                eggsky.surface.SurfaceMode.ARRIVE_RESUME);
        g.setMode(surface);
        surface.ship.x = 600;
        surface.ship.y = 30;
        assertTrue(g.save());
        assertTrue(g.load());
        assertEquals(600f, g.player.surfaceX);
        assertEquals(30f, g.player.surfaceY);
        var landing = new eggsky.surface.SurfaceMode(g.buildPlanet(1),
                eggsky.surface.SurfaceMode.ARRIVE_DESCEND);
        landing.enter(g);
        assertEquals(-1f, g.player.surfaceX);
    }

    @Test void recolourLookupIsBoundedAndEvictedImagesStayValid() throws Exception {
        ArtFixture fixture=new ArtFixture();var art=fixture.game().art;
        var scheme=new Recolor(90,1,1,0,0);var active=art.recolored(fixture.sprite,scheme,"active");
        int[] pixels=active.image().pixels();
        for(int i=0;i<600;i++)art.recolored(fixture.sprite,scheme,"explored:"+i);
        var field=art.getClass().getDeclaredField("tinted");field.setAccessible(true);
        assertTrue(((Map<?,?>)field.get(art)).size()<=256,"mod-owned recolours are bounded");
        assertArrayEquals(pixels,active.image().pixels());
    }
    @Test void failedSaveAndQuitKeepsTheMenuAvailableForRetry() throws Exception {
        ArtFixture fixture = new ArtFixture();
        Game g = fixture.game();
        g.newExpedition(42, 1, null);
        String saved = fixture.storage.files.get(Game.SAVE_FILE);
        g.player.planet = -1;
        g.player.statWarps = 7;
        g.player.menuOpened = true;
        g.player.menuTab = 6;
        g.player.menuRows[6] = 4; // Save and Quit in space
        var menu = new eggsky.ui.MenuMode(new SpaceMode(SpaceMode.ARRIVE_LAUNCH, 0));
        g.setMode(menu);
        menu.update(g);
        menu.update(g);
        fixture.storage.failWrites = true;
        g.in.confirmPressed = true;
        menu.update(g);
        var pending = Game.class.getDeclaredField("pending");
        pending.setAccessible(true);
        assertNull(pending.get(g));
        assertEquals(saved, fixture.storage.files.get(Game.SAVE_FILE));
        assertEquals(7, g.player.statWarps);
        fixture.storage.failWrites = false;
        menu.update(g);
        assertInstanceOf(eggsky.ui.TitleMode.class, pending.get(g));
        assertTrue(g.load());
        assertEquals(7, g.player.statWarps);
    }

    @Test void longExplorationBoundsLookupsAndPreservesHomeWhenEvicted() throws Exception {
        Galaxy galaxy=new Galaxy(42,1);var home=galaxy.start();
        for(int i=100;i<10100;i++)galaxy.system(i,120);
        for(var entry:Map.of("cache",512,"empty",2048).entrySet()) {
            var field=Galaxy.class.getDeclaredField(entry.getKey());field.setAccessible(true);
            assertTrue(((Map<?,?>)field.get(galaxy)).size()<=entry.getValue(),entry.getKey()+" remains bounded");
        }
        var returned=galaxy.system(home.id);assertEquals(home.seed,returned.seed);assertTrue(returned.home);
    }

    @Test void continuingDuringDestructionFinishesRespawnWithoutReplacingTheWreck() {
        Game g = new ArtFixture().game();
        g.newExpedition(42, 1, null);
        g.player.surfaceX = 100;
        g.player.surfaceY = 20;
        g.player.cargo.add(eggsky.game.Catalog.GOLD, 5);
        var live = new eggsky.surface.SurfaceMode(g.buildPlanet(0),
                eggsky.surface.SurfaceMode.ARRIVE_RESUME);
        g.setMode(live);
        assertTrue(live.hurtShip(200, 0));
        String wreck = g.player.graveCargo;
        assertTrue(g.save());
        assertTrue(g.load());
        var again = new eggsky.surface.SurfaceMode(g.buildPlanet(0),
                eggsky.surface.SurfaceMode.ARRIVE_RESUME);
        again.enter(g);
        assertEquals(60f, g.player.hull, .001f);
        assertEquals(wreck, g.player.graveCargo);
        assertEquals(1, g.player.statDeaths);
        assertTrue(again.ship.invulnerable > 0);
    }

    private static void tickSurface(eggsky.surface.SurfaceMode surface, String method) throws Exception {
        var tick = surface.getClass().getDeclaredMethod(method, Game.class);
        tick.setAccessible(true);
        tick.invoke(surface, surface.game);
    }

    private static eggsky.surface.SurfaceMode resumeSurface(Game game) {
        game.player.surfaceX = 100;
        game.player.surfaceY = 20;
        var surface = new eggsky.surface.SurfaceMode(game.buildPlanet(0), eggsky.surface.SurfaceMode.ARRIVE_RESUME);
        game.setMode(surface);
        return surface;
    }

    @Test void partiallyRecoveredWreckSurvivesReload() throws Exception {
        Game game = new ArtFixture().game();
        game.newExpedition(42, 1, null);
        var p = game.player;
        p.graveSystem = p.systemId;
        p.gravePlanet = 0;
        p.graveX = 100;
        p.graveY = 22;
        var cargo = new eggsky.game.Inventory(game.catalog, p.slots());
        int ferrite = eggsky.game.Catalog.FERRITE;
        cargo.add(ferrite, 250);
        p.graveCargo = cargo.encode();
        p.cargo.add(ferrite, p.cargo.room(ferrite) - 10);
        var surface = resumeSurface(game);
        int before = p.cargo.count(ferrite);
        tickSurface(surface, "updateInteractions");
        assertEquals(before + 10, p.cargo.count(ferrite));
        var explode = surface.getClass().getDeclaredMethod("explosion", float.class, float.class, boolean.class);
        explode.setAccessible(true);
        explode.invoke(surface, 100f, 22f, false);
        var field = surface.getClass().getDeclaredField("explosions");
        field.setAccessible(true);
        var explosions = (java.util.List<?>) field.get(surface);
        assertEquals(1, explosions.size());
        for (int i = 0; i < 25; i++) tickSurface(surface, "updateInteractions");
        assertTrue(explosions.isEmpty(), "a full hold must not freeze explosions at the wreck");
        assertTrue(game.save());
        assertTrue(game.load());
        assertEquals(p.systemId, game.player.graveSystem);
        game.player.cargo.remove(ferrite, 250);
        var again = new eggsky.surface.SurfaceMode(game.buildPlanet(0), eggsky.surface.SurfaceMode.ARRIVE_RESUME);
        again.enter(game);
        tickSurface(again, "updateInteractions");
        assertEquals(before, game.player.cargo.count(ferrite));
        assertEquals("", game.player.graveCargo);
        assertEquals(Long.MIN_VALUE, game.player.graveSystem);
    }

    @Test void selectingRegeneratedCurrentSystemCannotSpendAWarpCell() throws Exception {
        Game g = new ArtFixture().game();
        g.newExpedition(42, 1, null);
        g.player.cargo.add(eggsky.game.Catalog.WARP_CELL, 1);
        var home = g.system();
        var map = new eggsky.space.GalaxyMode(null);
        g.setMode(map);
        for (int i = 100; i < 10100; i++) g.galaxy.system(i, 120);
        var regenerated = g.galaxy.system(home.id);
        assertNotSame(home, regenerated);
        var selected = map.getClass().getDeclaredField("selected");
        selected.setAccessible(true);
        selected.set(map, regenerated);
        var warp = map.getClass().getDeclaredMethod("warp", Game.class);
        warp.setAccessible(true);
        warp.invoke(map, g);
        assertEquals(1, g.player.cargo.count(eggsky.game.Catalog.WARP_CELL));
    }

    @Test void firstTierDescriptionsMatchDrainAndHeatInPlay() throws Exception {
        Game game = new ArtFixture().game();
        game.usableBiomes = List.of(new eggsky.world.Biome("s3k", 0, 0, "Fixture",
                eggsky.world.Biome.CLIMATE_HOT, eggsky.world.Biome.WEATHER_NONE, 1, 1, 1, false));
        game.newExpedition(42, 1, null);
        var s = resumeSurface(game);
        int hazard = eggsky.game.Catalog.T_HAZARD;
        int cooler = eggsky.game.Catalog.T_COOLER;
        var beam = s.getClass().getDeclaredMethod("updateBeam", Game.class, game.in.getClass());
        beam.setAccessible(true);
        game.in.beam = true;
        tickSurface(s, "updateVitals");
        beam.invoke(s, game, game.in);
        float drain = s.hazardDrain(), heat = s.heat;
        assertTrue(drain > 0 && heat > 0);
        game.player.tech[hazard] = game.player.tech[cooler] = 1;
        s.heat = 0;
        tickSurface(s, "updateVitals");
        beam.invoke(s, game, game.in);
        assertTrue(game.catalog.tech(hazard).info().contains(Math.round(100 * (1 - s.hazardDrain() / drain)) + "%"));
        assertTrue(game.catalog.tech(cooler).info().contains(Math.round(100 * (1 - s.heat / heat)) + "%"));
    }

    @Test void stormGrowthStopsUntilACrystalIsMined() throws Exception {
        Game game = new ArtFixture().game();
        game.newExpedition(42, 1, null);
        var s = resumeSurface(game);
        s.weather.storm = 1;
        s.things.clear();
        for (int i = 0; i < 64; i++) {
            s.things.add(new eggsky.surface.Thing(new Planet.Placement(Planet.P_CRYSTAL, 10, 10, 3,
                    "storm" + i), null, null));
        }
        for (int i = 0; i < 3000; i++) tickSurface(s, "updateVitals");
        assertEquals(64, s.things.size());
        s.things.getFirst().alive = false;
        for (int i = 0; i < 3000; i++) tickSurface(s, "updateVitals");
        assertEquals(65, s.things.size());
    }

    @Test void cancellingAGiantRingWaitsForReentry() throws Exception {
        Game game = new ArtFixture().game();
        game.newExpedition(42, 1, null);
        var s = resumeSurface(game);
        s.things.clear();
        s.things.add(new eggsky.surface.Thing(new Planet.Placement(Planet.P_GIANT_RING, 100, 22, 0,
                "ring"), null, null));
        var title = s.getClass().getDeclaredField("dialogTitle");
        title.setAccessible(true);
        tickSurface(s, "updateInteractions");
        assertNotNull(title.get(s));
        game.in.backPressed = true;
        tickSurface(s, "updateDialog");
        game.in.backPressed = false;
        for (int i = 0; i < 30; i++) tickSurface(s, "updateInteractions");
        assertNull(title.get(s));
        s.ship.x += 200;
        tickSurface(s, "updateInteractions");
        s.ship.x -= 200;
        tickSurface(s, "updateInteractions");
        assertNotNull(title.get(s));
    }

    @Test void losingThePursuitDoesNotAwardDefeatCredit() throws Exception {
        Game game = new ArtFixture().game();
        game.newExpedition(42, 1, null);
        var s = resumeSurface(game);
        s.wanted = 1;
        for (String name : List.of("unseenTicks", "heroWave")) {
            var counter = s.getClass().getDeclaredField(name);
            counter.setAccessible(true);
            counter.setInt(s, 500);
        }
        s.heroes.add(new eggsky.surface.Hero(eggsky.surface.Hero.FLICKY, s.ship.x + 350, 0, 1));
        tickSurface(s, "updateWanted");
        tickSurface(s, "updateEntities");
        assertEquals(0, game.player.statSonicRepelled);
        assertTrue(s.heroes.isEmpty());
        var beaten = new eggsky.surface.Hero(eggsky.surface.Hero.FLICKY, s.ship.x, 0, 1);
        beaten.hp = 0;
        s.heroes.add(beaten);
        tickSurface(s, "updateEntities");
        assertEquals(1, game.player.statSonicRepelled);
    }

    @Test void carvingRefreshesBothSidesOfTheCellBoundary() {
        Game game = new ArtFixture().game();
        game.newExpedition(42, 1, null);
        var terrain = game.buildPlanet(0).terrain;
        int size = terrain.blockSize();
        for (int y = size; y < terrain.height(); y += size) {
            if (!terrain.solid(0, y) || !terrain.solid(0, y - 1)) continue;
            terrain.carve(0, y - 3, 11);
            for (int dy : new int[]{-1, 0}) {
                assertFalse(terrain.solid(0, y + dy));
                var image = terrain.image(0, (y + dy) / size);
                assertEquals(0, image.pixels()[((y + dy) % size) * size]);
            }
            return;
        }
        fail("fixture needs two adjacent solid cells");
    }

    private static java.lang.reflect.Field field(Object object, String name) throws Exception {
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Game orbit() {
        Game game = new ArtFixture().game();
        game.newExpedition(42, 1, null);
        game.launch();
        return game;
    }

    @Test void dockingDoesNotUnwindAFullRotation() throws Exception {
        var game = orbit();
        var mode = (SpaceMode) game.mode();
        var cam = (eggsky.space.Cam) field(mode, "cam").get(mode);
        var station = (Body) field(mode, "station").get(mode);
        cam.yaw = Math.atan2(station.x - cam.x, station.z - cam.z) + 2 * Math.PI;
        double before = cam.yaw;
        var tick = SpaceMode.class.getDeclaredMethod("updateTransition", Game.class);
        tick.setAccessible(true);
        tick.invoke(mode, game);
        assertEquals(before, cam.yaw, 1e-7);
    }

    @SuppressWarnings("unchecked")
    private static Object ship(SpaceMode mode) throws Exception {
        var constructor = Class.forName("eggsky.space.SpaceMode$Ship3D").getDeclaredConstructor();
        constructor.setAccessible(true);
        Object ship = constructor.newInstance();
        var enemies = (List<Object>) field(mode, "enemies").get(mode);
        enemies.clear();
        enemies.add(ship);
        return ship;
    }

    @Test void theLockUpdatesWithoutFiring() throws Exception {
        var game = orbit();
        var mode = (SpaceMode) game.mode();
        var cam = (eggsky.space.Cam) field(mode, "cam").get(mode);
        var ship = ship(mode);
        field(ship, "x").setDouble(ship, cam.x);
        field(ship, "y").setDouble(ship, cam.y);
        field(ship, "z").setDouble(ship, cam.z + 800);
        var tick = SpaceMode.class.getDeclaredMethod("updateWeapons", Game.class, eggsky.core.Controls.class);
        tick.setAccessible(true);
        for (double yaw : new double[]{0, Math.PI}) {
            cam.pitch = 0;
            cam.yaw = yaw;
            cam.update();
            tick.invoke(mode, game, game.in);
            assertEquals(yaw == 0, field(mode, "lockedOn").getBoolean(mode));
        }
    }

    @Test void resumeDistinguishesTheTornadoFromPirates() throws Exception {
        var game = orbit();
        var mode = (SpaceMode) game.mode();
        var ship = ship(mode);
        field(mode, "combatMusic").setBoolean(mode, true);
        var requests = new java.util.ArrayList<Integer>();
        var audioType = com.openggf.mods.scene.SceneAudio.class;
        var audio = java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{audioType},
                (p, method, args) -> {
                    if (method.getName().equals("playMusic")) requests.add((int) args[0]);
                    return method.getReturnType() == boolean.class ? true : null;
                });
        var context = com.openggf.mods.scene.SceneContext.class;
        game.sound.bind(context.cast(java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{context}, (p, method, args) -> audio)), 1);
        for (boolean boss : new boolean[]{true, false}) {
            field(ship, "tornado").setBoolean(ship, boss);
            mode.enter(game);
        }
        assertEquals(List.of(eggsky.core.Sound.M_BOSS, eggsky.core.Sound.M_DDZ), requests);
    }

    @Test void weatherlessBiomesHaveNoUnnamedStormWarning() throws Exception {
        for (int type : new int[]{eggsky.world.Biome.WEATHER_NONE, eggsky.world.Biome.WEATHER_RAIN}) {
            var game = new ArtFixture().game();
            game.usableBiomes = List.of(new eggsky.world.Biome("s3k", 0, 0, "Fixture",
                    eggsky.world.Biome.CLIMATE_TEMPERATE, type, 1, 1, 1, false));
            game.newExpedition(42, 1, null);
            var weather = resumeSurface(game).weather;
            field(weather, "timer").setInt(weather, 1);
            field(weather, "warned").setBoolean(weather, true);
            game.toasts.clear();
            weather.update(game);
            assertTrue(weather.stormActive);
            assertEquals(type != eggsky.world.Biome.WEATHER_NONE, game.toasts.warningShowing());
        }
    }

    @Test void scrollingAwayAndBackDisarmsDiscard() throws Exception {
        var game = orbit();
        var menu = new eggsky.ui.MenuMode(game.mode());
        game.setMode(menu);
        field(menu, "row").setInt(menu, 3);
        field(menu, "confirmDiscard").setInt(menu, 3);
        for (int wheel : new int[]{3, -3}) {
            game.in.wheel = wheel;
            menu.update(game);
        }
        assertEquals(-1, field(menu, "confirmDiscard").getInt(menu));
    }

    @Test void pointingAtHowToPlaySelectsItsDrawnRow() throws Exception {
        var game = orbit();
        assertTrue(game.save());
        var title = new eggsky.ui.TitleMode();
        title.enter(game);
        game.in.mouseMoved = true;
        game.in.mouseX = game.width / 2;
        game.in.mouseY = 178;
        title.update(game);
        assertEquals(2, field(title, "choice").getInt(title));
    }

    @Test void theBannerGrowsWithItsSubtitleLineHeight() throws Exception {
        var game = new ArtFixture().game();
        var notices = new eggsky.ui.Toasts();
        var layout = eggsky.ui.Toasts.Layout.top(320, 20, true);
        var rect = notices.getClass().getDeclaredMethod("bannerRect", Game.class, layout.getClass());
        rect.setAccessible(true);
        int previous = 0;
        for (String text : List.of("OK", "ภาษาไทย")) {
            notices.clear();
            notices.banner("TITLE", text, -1);
            int height = ((int[]) rect.invoke(notices, game, layout))[3];
            if (previous != 0) assertEquals(game.font.lineHeight(text) - game.font.lineHeight("OK"), height - previous);
            previous = height;
        }
    }

    @Test void aTurkishDesktopKeepsThePlanetNameEditable() throws Exception {
        var game = new ArtFixture().game();
        game.newExpedition(42, 1, null);
        var planet = game.buildPlanet(0);
        var entry = new eggsky.ui.NameEntryMode(game.mode(), planet);
        game.player.names.put(game.system().id + ":" + planet.spec.index, "iris");
        var previous = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr"));
            entry.enter(game);
            assertEquals("IRIS", field(entry, "text").get(entry).toString());
        } finally {
            java.util.Locale.setDefault(previous);
        }
    }

    @Test void noticesLeaveRoomForWideVitals() {
        var game = new ArtFixture().game();
        game.newExpedition(42, 1, null);
        var surface = resumeSurface(game);
        int right = 3 + 12 + game.font.width(game.t("hud.vital.hull")) + 54;
        assertTrue(surface.notices(game).left() > right);
    }
}
