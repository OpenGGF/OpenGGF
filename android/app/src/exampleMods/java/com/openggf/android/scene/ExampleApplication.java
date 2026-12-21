package com.openggf.android.scene;

import android.app.Application;
import com.openggf.mods.code.PrelinkedSceneHost;
import java.util.Set;

/** Installed only in the build that includes the reviewed, prelinked examples. */
public final class ExampleApplication extends Application implements PrelinkedSceneHost {
    // These reviewed projects still rely on the trusted, in-process runtime. Adding a
    // project to examples/ or renaming an isolated entry must never opt it into that group.
    private static final Set<String> TRUSTED_LOCAL = Set.of(
            "act-practice:practice.ActPracticeMod",
            "emerald-remix:remix.EmeraldRemixMod",
            "example-mutators:mutators.MutatorsMod",
            "hardened-s3k:hardened.HardenedS3kMod",
            "infinite-sonic:infinite.InfiniteSonicMod",
            "mica-and-talon:micaandtalon.MicaMod",
            "putt-putt-paradise:paradise.PuttPuttParadiseMod",
            "robotnik-tower-defense:towerdefense.TowerDefenseMod",
            "second-strike:secondstrike.SecondStrikeMod",
            "sitar-hero:sitarhero.SitarHeroMod",
            "slay-the-robotnik:slaytherobotnik.SlayTheRobotnikMod",
            "sonic-survivors:survivors.SurvivorsMod",
            "sonic3k-chaos-mode:chaos.ChaosMod",
            "stageplay-demo:stageplaydemo.OpeningMod",
            "starfall-frontier:starfall.StarfallMod",
            "starpost-valley:starpost.StarpostValleyMod",
            "super-sonic-bros:sonicbros.SuperSonicBrosMod",
            "three-islands:threeislands.ThreeIslandsMod",
            "typing-of-the-hedgehog:typinghog.TypingHedgehogMod");

    @Override public Startup isolatedStartup(String owner, String baseGame, String entrypoint) {
        for (BundledScene scene : BundledScene.values()) {
            if (!scene.owner.equals(owner) && !scene.entrypoint.equals(entrypoint)) continue;
            if (!scene.owner.equals(owner) || !scene.entrypoint.equals(entrypoint)
                    || !BundledScene.GAME.equals(baseGame)) {
                throw new IllegalStateException("Mismatched isolated scene registration");
            }
            return new Startup(scene.width, () -> new RemoteScene(new SceneBinding(this), scene));
        }
        if (TRUSTED_LOCAL.contains(owner + ":" + entrypoint)) return null;
        throw new IllegalStateException("No execution policy for bundled entrypoint " + owner);
    }
}
