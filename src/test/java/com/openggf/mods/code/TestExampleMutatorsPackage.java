package com.openggf.mods.code;

import com.openggf.io.*;
import com.openggf.mods.*;
import com.openggf.mods.mutators.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.parallel.Isolated;
import com.openggf.game.*;
import com.openggf.game.session.*;
import com.openggf.game.patch.PatchContext;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.net.URLClassLoader;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Maintained source builds against this candidate and passes the actual package boundary. */
@Isolated
class TestExampleMutatorsPackage {
    @TempDir Path temp;
    private String oldRoot;
    @BeforeEach void setup() {
        TestEnvironment.resetAll();
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        oldRoot = System.getProperty("openggf.saveRoot");
        System.setProperty("openggf.saveRoot", temp.resolve("saves").toString());
        GameServices.configuration().setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        GameServices.configuration().setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "none");
    }
    @AfterEach void cleanup() {
        TestEnvironment.resetAll();
        if (oldRoot == null) System.clearProperty("openggf.saveRoot");
        else System.setProperty("openggf.saveRoot", oldRoot);
    }
    private static Object unwrapOwned(Object value) throws Exception {
        if (!java.lang.reflect.Proxy.isProxyClass(value.getClass())) return value;
        var handler=java.lang.reflect.Proxy.getInvocationHandler(value);
        var trusted = Class.forName(
                com.openggf.game.internal.NativeProviderDispatch.class.getName() + "$PublishedHandler",
                false, com.openggf.game.internal.NativeProviderDispatch.class.getClassLoader());
        assertSame(trusted, handler.getClass(), "Expected an authenticated engine provider envelope");
        var source = trusted.getDeclaredField("source");
        source.setAccessible(true);
        return unwrapOwned(source.get(handler));
    }

    @Test
    void cdDiscCaptureAppliesStartingRingsAndNoRings() throws Exception {
        com.openggf.game.soniccd.CdTestMedia.usaCue();
        var jar = com.openggf.tests.ExampleMutatorsPackage.build(temp);
        assertEquals(37, cdCaptureRings(jar, false));
        assertEquals(0, cdCaptureRings(jar, true), "No Rings takes precedence over a starting grant");
    }

    private int cdCaptureRings(Path jar, boolean noRings) throws Exception {
        var args = new ArrayList<>(List.of("--game", "scd", "--zone", "ppz", "--act", "1",
                "--mod", jar.toString(), "--mutator", "start-rings:rings=37",
                "--no-video", "--out-dir", temp.resolve(noRings ? "no-rings" : "rings").toString()));
        if (noRings) {
            args.addAll(List.of("--mutator", "no-rings", "--frames", "210", "--capture-from", "209"));
        } else {
            var inputs = com.openggf.tools.InputLogAuthorTool.author(
                    "120 -; 1 A; 300 -", temp.resolve("lab-start.txt"), "Sonic CD");
            args.addAll(List.of("--title-screen", "--input", inputs.output().toString(), "--capture-from", "420"));
        }
        var capture = com.openggf.tools.GameplayCaptureTool.run(
                com.openggf.tools.GameplayCaptureTool.Arguments.parse(args.toArray(String[]::new)));
        var rows = Files.readAllLines(capture.stateCsv());
        var columns = List.of(rows.getFirst().split(","));
        var last = rows.getLast().split(",");
        assertEquals("LEVEL", last[columns.indexOf("mode")]);
        return Integer.parseInt(last[columns.indexOf("rings")]);
    }

    @Test void sourceBuildsPackagesAndRegistersRomOnlyBoundedPolicies() throws Exception {
        var packagePath = com.openggf.tests.ExampleMutatorsPackage.build(temp);
        var classes = temp.resolve("classes");
        try(var loader=new URLClassLoader(new java.net.URL[]{classes.toUri().toURL()},getClass().getClassLoader());
            var assets=ModAssetRoot.snapshotDirectory(classes,classes,ModInputLimits.production(),DirectoryAccess.TEST)) {
            var mod=Class.forName("mutators.MutatorsMod",true,loader).asSubclass(GgfMod.class).getConstructor().newInstance();
            var context=new ModContext("example-mutators","any",assets);mod.register(context);var plan=context.freeze();
            assertEquals(Set.of("example-mutators:gravity","example-mutators:ringfall","example-mutators:big-head",
                    "example-mutators:stealth","example-mutators:no-powerups","example-mutators:no-checkpoints",
                    "example-mutators:no-rings","example-mutators:game-speed","example-mutators:no-special-stages",
                    "example-mutators:no-bonus-stages","example-mutators:violent-explosions",
                    "example-mutators:homing-attack","example-mutators:beta-flight","example-mutators:start-rings","example-mutators:start-time",
                    "example-mutators:start-score","example-mutators:start-lives",
                    "example-mutators:hungry-for-rings"),plan.mutators().keySet());
            assertEquals(4,plan.explicitPatches().size());assertTrue(plan.objectFactories().isEmpty());
            assertEquals(List.of("s1","s2","s3k","scd"),plan.stockScenePlans().stream().map(ModRegistrationPlan::baseGameId).toList());
            for(var game:plan.stockScenePlans()) {
                assertEquals(plan.mutators(),game.mutators());
                assertEquals(1,game.explicitPatches().size());
                assertEquals(game.baseGameId(),game.explicitPatches().getFirst().baseGameId());
                assertEquals(plan.mutators(),game.mutators());
                com.openggf.game.GameModule nativeModule=switch(game.baseGameId()) {
                    case "s1" -> new com.openggf.game.sonic1.Sonic1GameModule();
                    case "s2" -> new com.openggf.game.sonic2.Sonic2GameModule();
                    case "scd" -> new com.openggf.game.soniccd.SonicCdGameModule();
                    default -> new com.openggf.game.sonic3k.Sonic3kGameModule();
                };
                var config = GameServices.configuration();
                var injectedConfig=com.openggf.configuration.SonicConfigurationService.createStandalone();
                config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,true);
                injectedConfig.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,false);
                var contextForPatch = new PatchContext(rom -> { throw new java.io.IOException("No ROM fixture needed"); }, injectedConfig);
                var decorated=game.explicitPatches().getFirst().apply(nativeModule,contextForPatch);
                assertEquals(nativeModule.getGameId(),decorated.getGameId());
                assertEquals(nativeModule.requiredDisplayAspect(), decorated.requiredDisplayAspect());
                assertNull(decorated.getDataSelectProvider(),"Lab Start cannot route into a stock save-slot selection");
                assertEquals(nativeModule.supportsSidekick(),decorated.supportsSidekick(),"Native team support stays with the base module");
                var support=decorated.getGameService(MutatorSupportProfile.class);
                assertFalse(support.capabilities(0,0).isEmpty());
                injectedConfig.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,true);
                assertTrue(support.capabilities(0,0).isEmpty(),"Live donor configuration stays behind the injected patch context");
                injectedConfig.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,false);
                assertFalse(support.capabilities(0,0).isEmpty(),"Supplied native configuration wins over the disagreeing ambient donor flag");
                config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,false);

                // Exercise the real packaged capture loader, not just a manually
                // selected patch: a shared jar must produce exactly one Lab over
                // this native title, never an ACTIVE Lab over two other Labs.
                var captured = DevelopmentPatchLoader.fromJar(packagePath).apply(nativeModule);
                GameModuleRegistry.setCurrent(captured);
                SessionManager.openGameplaySession(nativeModule,captured,null);
                TestEnvironment.activeGameplayMode();
                Object title = unwrapOwned(captured.getTitleScreenProvider());
                assertInstanceOf(MutatorConfigurationScreen.class,title);
                var backdrop=MutatorConfigurationScreen.class.getDeclaredField("backdrop");backdrop.setAccessible(true);
                assertSame(nativeModule.getTitleScreenProvider(),unwrapOwned(backdrop.get(title)),
                        "Capture keeps the actual native intro as its immediate backdrop");
                SessionManager.clear();

                config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE,"tails");
                var declined=DevelopmentPatchLoader.fromJar(packagePath).apply(nativeModule);
                if (nativeModule.getGameId() == GameId.S1 || nativeModule.getGameId() == GameId.SCD) {
                    assertSame(nativeModule.getTitleScreenProvider(),declined.getTitleScreenProvider(),
                            "This host has no native Tails art");
                } else {
                    GameModuleRegistry.setCurrent(declined);
                    SessionManager.openGameplaySession(nativeModule,declined,null);
                    assertInstanceOf(MutatorConfigurationScreen.class,unwrapOwned(declined.getTitleScreenProvider()),
                            "Native Tails can enter the Lab");
                    SessionManager.clear();
                }
                config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE,"sonic");
            }
            for (String game : List.of("s1","s2","s3k")) {
                var profile=(MutatorSupportProfile)Class.forName("mutators.NativeLabProfile",true,loader)
                        .getConstructor(String.class).newInstance(game);
                assertTrue(profile.startLabel().startsWith("Start "));
                assertTrue(profile.locationLabel(0,0).contains(switch(game) {
                    case "s1" -> "Green Hill"; case "s2" -> "Emerald Hill"; default -> "Angel Island";
                }));
                assertFalse(profile.locationLabel(1,0).contains(switch(game) {
                    case "s1" -> "Green Hill"; case "s2" -> "Emerald Hill"; default -> "Angel Island";
                }),"Later acts must not keep the opening-zone caption");
                assertTrue(profile.supportsPlayer(MutatorCapability.PLAYER_STEALTH,"tails",false));
                assertEquals(!game.equals("s1"),profile.supportsPlayer(MutatorCapability.BIG_HEAD,"tails",false));
                assertEquals(game.equals("s3k"),profile.supportsPlayer(MutatorCapability.BIG_HEAD,"knuckles",true));
                assertTrue(profile.optionUnavailableReason("no-powerups","rings").isBlank());
                assertEquals(game.equals("s3k"),profile.optionUnavailableReason("no-powerups","bubble_shield").isBlank());
            }
            for(var owned:plan.mutators().values()) {
                assertEquals("example-mutators",owned.ownerModId());
                String local=owned.definition().localId();
                var scope=Set.of("no-powerups","no-checkpoints","no-rings").contains(local) ? MutatorScope.LOAD
                        : Set.of("start-score","start-lives").contains(local) ? MutatorScope.LAUNCH : MutatorScope.LIVE;
                assertEquals(scope,owned.definition().enableScope());assertEquals(scope,owned.definition().disableScope());
                assertTrue(owned.definition().options().stream().allMatch(o->o.editScope()==scope));
                assertEquals(owned.definition().capabilities(),owned.definition().factory()
                        .prepare(new MutatorOptions(owned.definition().defaults())).stream()
                        .map(MutatorPolicy::capability).collect(java.util.stream.Collectors.toSet()));
            }
            var startRings=plan.mutators().get("example-mutators:start-rings").definition();
            assertEquals(List.of(new StartingStatePolicy.Rings(50,0)),startRings.factory().prepare(new MutatorOptions(startRings.defaults())));
            var startTime=plan.mutators().get("example-mutators:start-time").definition();
            assertEquals(List.of(new StartingStatePolicy.Time(300)),startTime.factory().prepare(new MutatorOptions(startTime.defaults())));
            var hunger=plan.mutators().get("example-mutators:hungry-for-rings").definition();
            assertEquals(List.of(new RingHungerPolicy(30,1,1,0,5)),hunger.factory().prepare(new MutatorOptions(hunger.defaults())));
            var gravity=plan.mutators().get("example-mutators:gravity").definition();
            assertEquals(List.of(new MutatorPolicy.DrySonicGravity(100)),gravity.factory().prepare(new MutatorOptions(gravity.defaults())));
            assertEquals(1,gravity.schemaVersion(),"Existing saved Gravity options remain valid");
            var stealth=plan.mutators().get("example-mutators:stealth").definition();
            assertEquals(1,stealth.schemaVersion());assertEquals(Set.of("target","effects"),stealth.defaults().keySet());
            var source=new MutatorPreferences("s2",Map.of("example-mutators:gravity",
                    new MutatorPreferences.Entry(1,true,Map.of("percent",50)),"example-mutators:stealth",
                    new MutatorPreferences.Entry(1,true,Map.of("target","leader","effects",false))));
            var retained=source.forSession(List.copyOf(plan.mutators().values()));
            assertEquals(50,retained.get("example-mutators:gravity").options().get("percent"));
            assertTrue(retained.get("example-mutators:stealth").enabled());
            var head=plan.mutators().get("example-mutators:big-head").definition();
            assertEquals(1,head.schemaVersion());assertEquals(false,head.defaults().get("rings"),"ring scaling defaults off");
            var savedHead=new MutatorPreferences("s2",Map.of("example-mutators:big-head",
                    new MutatorPreferences.Entry(1,true,Map.of("percent",180,"target","leader"))))
                    .forSession(List.copyOf(plan.mutators().values())).get("example-mutators:big-head");
            assertEquals(List.of(new MutatorPolicy.BigHead(180,MutatorPolicy.Target.LEADER)),
                    head.factory().prepare(new MutatorOptions(savedHead.options())),"a saved fixed head stays fixed");
        }
        try(var jar=new java.util.zip.ZipFile(packagePath.toFile())) {
            assertTrue(jar.stream().noneMatch(e->e.getName().endsWith(".gen")||e.getName().endsWith(".png")||e.getName().endsWith(".wav")),"gameplay assets come only from supplied ROMs");
        }
    }
}
