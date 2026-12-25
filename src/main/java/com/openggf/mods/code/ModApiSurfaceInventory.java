package com.openggf.mods.code;

import com.openggf.game.ModApi;

import java.util.Comparator;
import java.util.List;

/** Canonical annotated-type inventory shared by signature and Javadoc tooling. */
public final class ModApiSurfaceInventory {
    private static final List<String> TYPE_NAMES = List.of(
            "com.openggf.mods.assets.PresentationImages",
            // Character and scene code names the enclosing type of namespaced playback references.
            "com.openggf.audio.StreamedMusicPort",
            "com.openggf.sprites.playable.HomingAttack",
            "com.openggf.net.protocol.TrackKey",
            "com.openggf.level.objects.authored.AuthoredObjectProperties",
            "com.openggf.level.objects.authored.AuthoredStageplayService",
            "com.openggf.game.modzone.ModLevelSettings",
            "com.openggf.game.modzone.ModLevelSettingsProvider",
            "com.openggf.stageplay.StageplayDocument",
            "com.openggf.stageplay.StageplayDialogue",
            "com.openggf.stageplay.StageplayTimeline",
            "com.openggf.stageplay.StageplayControl",
            "com.openggf.stageplay.StageplayPlayback",
            "com.openggf.stageplay.runtime.StageplayNativeBinding",
            "com.openggf.mods.code.GgfMod",
            "com.openggf.mods.mutators.MutatorConfigurationScreen",
            "com.openggf.mods.mutators.MutatorSupportProfile",
            "com.openggf.mods.code.ModContext",
            "com.openggf.mods.code.BakedSheetRef",
            "com.openggf.mods.code.BakedLevelRef",
            "com.openggf.mods.code.ModLevelDefinition",
            "com.openggf.level.objects.BakedSheetReader",
            "com.openggf.game.patch.GamePatch",
            "com.openggf.game.patch.DelegatingGameModule",
            "com.openggf.game.AbstractLevelInitProfile",
            "com.openggf.game.patch.PatchContext",
            "com.openggf.game.patch.PatchContext$LogicalRomSource",
            "com.openggf.game.patch.GameplayLaunchRequest",
            "com.openggf.level.objects.ObjectServices",
            "com.openggf.level.objects.AbstractObjectInstance",
            "com.openggf.level.objects.AbstractBadnikInstance",
            "com.openggf.level.objects.ObjectSpawn",
            "com.openggf.sprites.playable.ObjectControlState",
            "com.openggf.level.objects.ObjectLifetimeOps",
            "com.openggf.level.objects.PoweredScreenAttackable",
            "com.openggf.level.objects.ShieldProjectileMotion",
            "com.openggf.level.objects.ObjectCombatRules",
            "com.openggf.game.mutators.NativeObjectFieldTarget",
            "com.openggf.mods.objects.CaterkillerJrFactory",
            "com.openggf.mods.objects.AizLogBridgeFactory",
            "com.openggf.mods.objects.AizHollowTreeFactory",
            "com.openggf.mods.objects.CollapsingBridgeFactory",
            "com.openggf.mods.objects.HydrocityFactory",
            "com.openggf.mods.objects.MarbleGardenFactory",
            "com.openggf.mods.objects.CarnivalNightFactory",
            "com.openggf.mods.objects.IceCapFactory",
            "com.openggf.mods.objects.LaunchBaseFactory",
            "com.openggf.mods.objects.MushroomHillFactory",
            "com.openggf.mods.objects.LavaReefFactory",
            "com.openggf.mods.objects.HiddenPalaceFactory",
            "com.openggf.mods.objects.DeathEggFactory",
            "com.openggf.mods.objects.DoomsdayFactory",
            "com.openggf.game.sonic3k.difficulty.MushroomHillWindRecipe",
            "com.openggf.game.sonic3k.difficulty.LavaReefHazardRecipe",
            "com.openggf.game.sonic3k.difficulty.FlyingBatteryBossRecipe",
            "com.openggf.game.sonic3k.difficulty.SandopolisChallengeRecipe",
            "com.openggf.game.sonic3k.difficulty.HiddenPalaceDuelRecipe",
            "com.openggf.game.sonic3k.difficulty.SkySanctuaryMetropolisRecipe",
            "com.openggf.game.sonic3k.difficulty.DeathEggGuardRecipe",
            "com.openggf.game.sonic3k.difficulty.DoomsdayMissileRecipe",
            "com.openggf.game.sonic3k.difficulty.MarbleGardenBossRecipe",
            "com.openggf.game.sonic3k.difficulty.AizLogBridgeRecipe",
            "com.openggf.game.sonic3k.difficulty.AizEndBossRecipe",
            "com.openggf.game.sonic3k.difficulty.AizBombingRunRecipe",
            "com.openggf.game.sonic3k.objects.badniks.CaterkillerJrRecipe",
            "com.openggf.game.sonic3k.objects.Sonic3kMonitorFactory",
            "com.openggf.game.sonic3k.objects.Sonic3kStarPostFactory",
            "com.openggf.game.sonic3k.objects.badniks.Sonic3kBadnikConfig",
            "com.openggf.level.objects.ObjectPlayerQuery",
            "com.openggf.game.PhysicsProfile",
            "com.openggf.game.GameServiceBundle",
            "com.openggf.game.sonic3k.difficulty.AizMinibossAttackPolicy",
            "com.openggf.game.sonic3k.difficulty.BlueSphereLayoutPolicy",
            "com.openggf.game.sonic3k.difficulty.GumballSpringPolicy",
            "com.openggf.level.DelegatingLevel",
            "com.openggf.level.LevelPatch",
            // The Typing of the Hedgehog art loader uses these ROM compression identifiers.
            "com.openggf.level.resources.CompressionType",
            // Creator rewind fields use this annotation directly.
            "com.openggf.game.rewind.RewindTransient",
            "com.openggf.mods.state.SnapshotRandom",
            "com.openggf.mods.state.CapturedPool",
            "com.openggf.mods.state.VersionedSettings",
            "com.openggf.mods.state.ModSaveSlot",
            "com.openggf.mods.scene.art.SpriteComposition",
            "com.openggf.mods.ui.SceneCanvasTransform",
            "com.openggf.game.DelegatingZoneRegistry",
            "com.openggf.game.presentation.SceneFrameCodec",
            "com.openggf.game.presentation.SceneReplay",
            "com.openggf.control.MenuInput",
            "com.openggf.control.ButtonPrompts",
            "com.openggf.physics.GroundSensor",
            "com.openggf.physics.TrigLookupTable",
            "com.openggf.graphics.RenderPriority",
            "com.openggf.level.objects.ObjectArtKeys",
            "com.openggf.level.objects.SubpixelMotion",
            "com.openggf.level.objects.PatrolMovementHelper",
            "com.openggf.level.objects.PlatformBobHelper",
            "com.openggf.level.objects.SpringBounceHelper",
            "com.openggf.sprites.NativePositionOps",
            "com.openggf.level.objects.SolidObjectParams",
            "com.openggf.level.objects.SolidObjectProvider",
            "com.openggf.level.objects.MultiBucketRenderable",
            "com.openggf.level.objects.DestructionEffects",
            "com.openggf.level.objects.mod.ModTouchPolicy",
            "com.openggf.level.objects.mod.NativeSprings",
            "com.openggf.mods.title.StockTitleArtwork",
            "com.openggf.mods.title.StockTitleBackground",
            "com.openggf.stageplay.runtime.DirectedWorldPresenter",
            "com.openggf.mods.world.DetachedSectionArtBank",
            "com.openggf.stageplay.runtime.TerrainRehearsal",
            // Explicitly required transitive creator contracts.
            "com.openggf.game.GameModule",
            "com.openggf.game.LevelInputOverlay",
            "com.openggf.game.AbstractStandaloneGameModule",
            "com.openggf.game.ModGame",
            "com.openggf.mods.code.StandaloneLevelLoader",
            "com.openggf.game.RomDataSource",
            "com.openggf.level.objects.PlayableSheetReader",
            "com.openggf.level.objects.PlayableSheetMaterializer",
            "com.openggf.level.objects.ObjectFactory",
            "com.openggf.level.objects.RewindRecreatable",
            "com.openggf.level.objects.ModRewindRecreatable",
            "com.openggf.level.spawn.SpawnPoint",
            // Scene constant holders: mods use their constants, which no signature names.
            "com.openggf.mods.scene.SceneButtons",
            "com.openggf.mods.scene.SceneKeys",
            "com.openggf.mods.scene.SceneClipboard",
            // Optional interface a scene implements; the engine finds it with instanceof.
            "com.openggf.mods.scene.DebuggableScene",
            // Stateful contributed event handlers participate in the owner rewind graph.
            "com.openggf.mods.code.RewindableZoneEvents",
            // Optional creator presentation helpers; static utilities need explicit roots.
            "com.openggf.mods.ui.CompactFont",
            "com.openggf.mods.ui.NameFont",
            "com.openggf.mods.run.CharacterLooks",
            "com.openggf.mods.ui.BitmapFont",
            "com.openggf.mods.ui.AtlasFont",
            "com.openggf.mods.ui.TextLayout",
            "com.openggf.mods.ui.UiPrimitives",
            "com.openggf.mods.ui.MenuTheme",
            "com.openggf.mods.ui.MenuSounds",
            "com.openggf.mods.ui.SceneMenuChrome",
            "com.openggf.mods.objects.AuxiliaryObjectCollection",
            "com.openggf.mods.ui.FocusRegions",
            "com.openggf.mods.ui.LevelOverlayCanvas",
            "com.openggf.mods.ui.NativeLettering",
            "com.openggf.control.ActionReducer",
            "com.openggf.control.ActionMap",
            "com.openggf.control.PhysicalBinding",
            // Shared peer/room transport and protocol contracts, also used by external gameplay mods.
            "com.openggf.net.chat.EnglishQuickChat",
            "com.openggf.net.client.ClientRaceSession",
            "com.openggf.net.client.DirectJoinAddress",
            "com.openggf.net.client.DirectRoomRegistration",
            "com.openggf.net.client.GhostStreamPublisher",
            "com.openggf.net.client.LobbyPosePublisher",
            "com.openggf.net.client.MasterClient",
            "com.openggf.net.client.MasterDiscoveryException",
            "com.openggf.net.client.RaceClient",
            "com.openggf.net.client.RoomAccessRequiredException",
            "com.openggf.net.client.RoomInviteRejectedException",
            "com.openggf.net.client.RaceConnection",
            "com.openggf.net.client.RemoteGhostPlayback",
            "com.openggf.net.client.RemoteGhostRegistry",
            "com.openggf.net.ghost.GhostFrame",
            "com.openggf.net.ghost.GhostFrameCodec",
            "com.openggf.net.host.HostMasterLink",
            "com.openggf.net.host.RaceRoomHost",
            "com.openggf.net.host.jdk.JdkHostLimits",
            "com.openggf.net.host.jdk.JdkRaceHostServer",
            "com.openggf.net.hub.GhostHub",
            "com.openggf.net.hub.HostRoundEngine",
            "com.openggf.net.hub.HubConnection",
            "com.openggf.net.hub.RoomHost",
            "com.openggf.net.hub.RoomHostConfig",
            "com.openggf.net.hub.RoomHostHooks",
            "com.openggf.net.hub.TrackValidationProfile",
            "com.openggf.net.hub.TrackValidationProfileSource",
            "com.openggf.net.hub.ViolationSink",
            "com.openggf.net.identity.PlayerIdentity",
            "com.openggf.net.identity.DisplayNames",
            "com.openggf.net.protocol.ControlMessage",
            "com.openggf.net.protocol.GhostPackets",
            "com.openggf.net.protocol.Protocol",
            "com.openggf.net.protocol.ReadyRules",
            "com.openggf.net.protocol.RoomInviteCode",
            // ROM-qualified art recipes and optional scene utilities.
            "com.openggf.mods.scene.art.StockSceneArt",
            "com.openggf.mods.scene.art.PaletteAssembly",
            "com.openggf.mods.scene.art.SceneArtCache",
            "com.openggf.mods.scene.art.TitleCardPresentation",
            "com.openggf.mods.scene.art.SpriteAnchors",
            "com.openggf.mods.scene.art.AnimationSampling",
            "com.openggf.mods.scene.art.RomAnimationPlayer");

    private ModApiSurfaceInventory() { }

    /** The intentionally curated roots from which the public API closure is derived. */
    public static List<Class<?>> rootTypes() {
        return TYPE_NAMES.stream().map(ModApiSurfaceInventory::load).peek(type -> {
            if (!type.isAnnotationPresent(ModApi.class)) {
                throw new IllegalStateException("Inventory type lacks @ModApi: " + type.getName());
            }
        }).sorted(Comparator.comparing(Class::getName)).toList();
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name, false, ModApiSurfaceInventory.class.getClassLoader());
        } catch (ClassNotFoundException exception) {
            throw new IllegalStateException("Missing curated Mod API root: " + name, exception);
        }
    }

    /** Every engine type recursively exposed by a public/protected root signature. */
    public static List<Class<?>> annotatedTypes() {
        return ModApiSignatureSurface.recursiveTypes().stream().peek(type -> {
            if (!type.isAnnotationPresent(ModApi.class)) {
                throw new IllegalStateException("Recursive API type lacks @ModApi: " + type.getName());
            }
        }).toList();
    }

    public static List<String> annotatedTypeNames() {
        return annotatedTypes().stream().map(Class::getName).toList();
    }
}
