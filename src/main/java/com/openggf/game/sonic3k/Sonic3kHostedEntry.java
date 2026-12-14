package com.openggf.game.sonic3k;

import com.openggf.game.sonic3k.audio.Sonic3kSmpsSequencerConfig;
import com.openggf.game.sonic3k.audio.smps.Sonic3kCoordFlagHandler;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.events.*;
import com.openggf.game.sonic3k.objects.*;
import com.openggf.game.sonic3k.objects.bosses.*;
import com.openggf.game.sonic3k.resources.S3kFrontendPatternResidency;
import com.openggf.game.sonic3k.resources.Sonic3kDeferredLevelResourceProfile;
import com.openggf.game.sonic3k.runtime.*;
import com.openggf.game.sonic3k.scroll.LbzBackgroundEvents;
import com.openggf.game.sonic3k.scroll.Sonic3kScrollHandlerProvider;
import com.openggf.level.resources.HostedEntryLinkage;

import java.io.UncheckedIOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.MethodRefEntry;

/**
 * Types normally reached through the first placement or zone event. Registering
 * the factories alone links the lambdas, leaving their targets cold until play.
 * Initialisation here must be independent of the current world and ROM half.
 */
final class Sonic3kHostedEntry {
    private Sonic3kHostedEntry() { }

    // Only route setup enters this class. Parse the immutable registry once per class loader.
    static {
        loadFactoryTargets();
    }

    /**
     * Both zone sets share one registry. Its lambdas link at registration,
     * but the classes they instantiate normally wait until the first spawn.
     * Read only that stock class, never the class path or a creator factory.
     * Only the registry's own object package and its subpackages contain
     * the campaign spawns we want here. Competition objects and the shared
     * PlaceholderObjectInstance are deliberately outside this prelink.
     * Loading without initialisation cannot publish object art or spawn children.
     */
    private static void loadFactoryTargets() {
        if (System.getProperty("org.graalvm.nativeimage.imagecode") != null) return;
        var registry = Sonic3kObjectRegistry.class;
        String prefix = registry.getPackageName().replace('.', '/') + "/";
        try (var bytes = registry.getResourceAsStream(registry.getSimpleName() + ".class")) {
            if (bytes == null) throw new IllegalStateException("Missing stock object registry class file");
            for (var entry : ClassFile.of().parse(bytes.readAllBytes()).constantPool()) {
                if (!(entry instanceof MethodRefEntry call) || !call.name().equalsString("<init>")) continue;
                String name = call.owner().asInternalName();
                if (name.startsWith(prefix)) {
                    Class.forName(name.replace('/', '.'), false, registry.getClassLoader());
                }
            }
        } catch (java.io.IOException failure) {
            throw new UncheckedIOException("Cannot read stock object registry", failure);
        } catch (ClassNotFoundException failure) {
            throw new LinkageError("Missing stock object factory target", failure);
        }
    }

    static void prepare() {
        Sonic3k.linkHostedEntryTypes();
        Sonic3kScrollHandlerProvider.linkHostedEntryTypes();
        HostedEntryLinkage.prepare(
                Sonic3kConstants.class, Sonic3kBootstrapResolver.class, Sonic3kLevelResourceProfile.class,
                Sonic3kDeferredLevelResourceProfile.class, S3kFrontendPatternResidency.class,
                Sonic3kPhysicsProvider.class, S3kCollisionLayout.class, S3kInitialFixedSstDispatcher.class,
                Sonic3kLevelTitlePlcService.class, Sonic3kObjectArt.class, S3kSpriteDataLoader.class,
                Sonic3kCharacterPresentation.class, Sonic3kSmpsSequencerConfig.class,
                Sonic3kCoordFlagHandler.class);
        // Both zone sets can be present in one route.
        HostedEntryLinkage.prepare(
                Sonic3kAIZEvents.class, Sonic3kHCZEvents.class, Sonic3kMGZEvents.class, Sonic3kCNZEvents.class,
                Sonic3kFBZEvents.class, Sonic3kICZEvents.class, Sonic3kLBZEvents.class,
                LbzBackgroundEvents.class, Sonic3kMHZEvents.class, Sonic3kSOZEvents.class,
                Sonic3kLRZEvents.class, Sonic3kHPZEvents.class, Sonic3kSSZEvents.class, Sonic3kDEZEvents.class,
                DezFinalScreenEvents.class);
        HostedEntryLinkage.prepare(
                AizZoneRuntimeState.class, HczZoneRuntimeState.class, MgzZoneRuntimeState.class,
                CnzZoneRuntimeState.class, FbzZoneRuntimeState.class, IczZoneRuntimeState.class,
                LbzZoneRuntimeState.class, MhzZoneRuntimeState.class, SozZoneRuntimeState.class,
                LrzZoneRuntimeState.class, HpzZoneRuntimeState.class, SszZoneRuntimeState.class,
                S3kDezZoneRuntimeState.class, DezFinalBossZoneRuntimeState.class, DdzZoneRuntimeState.class);
        HostedEntryLinkage.prepare(
                HczMinibossInstance.class, HczEndBossInstance.class, MgzMinibossInstance.class,
                MgzEndBossInstance.class, CnzMinibossInstance.class, CnzEndBossInstance.class,
                FbzMinibossInstance.class, Fbz2SubbossInstance.class, FbzEndBossInstance.class,
                IczMinibossInstance.class, IczEndBossInstance.class, LbzMinibossInstance.class,
                LbzEndBossInstance.class, LbzFinalBoss1Instance.class, LbzFinalBoss2Instance.class,
                MhzMinibossInstance.class, MhzEndBossInstance.class, SozMinibossInstance.class,
                SozEndBossInstance.class, LrzEndBossObjectInstance.class,
                HpzKnucklesBossMusicObjectInstance.class, HPZSSEntryControlObjectInstance.class,
                SszGhzBossObjectInstance.class, SszMtzBossObjectInstance.class,
                SszMechaSonicObjectInstance.class, DezMinibossInstance.class, DezEndBossInstance.class,
                DezFinalBossController.class, DdzFlightControllerObjectInstance.class,
                DdzEndBossObjectInstance.class);
        // Escape, shield carry and the native supply-platform factories.
        HostedEntryLinkage.prepare(
                S3kSignpostInstance.class, S3kBossDefeatSignpostFlow.class, S3kSignpostStubChild.class,
                S3kSignpostSparkleChild.class, S3kHiddenMonitorInstance.class, InstaShieldObjectInstance.class,
                FloatingPlatformObjectInstance.class, HCZBlockObjectInstance.class,
                CnzRisingPlatformInstance.class, FbzPlatformBlocksObjectInstance.class,
                IczPathFollowPlatformObjectInstance.class, LbzMovingPlatformObjectInstance.class,
                MhzMushroomPlatformObjectInstance.class, LrzBossPlatformObjectInstance.class,
                CollapsingBridgeObjectInstance.class, SszFloatingPlatformObjectInstance.class,
                S3kDezFloatingPlatformObjectInstance.class);
    }
}
