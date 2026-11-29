package com.openggf.game.soniccd.objects.ccz;

import static com.openggf.game.soniccd.objects.CdObjectRegistration.nativeFactory;
import static com.openggf.game.soniccd.objects.CdObjectRegistration.nativeFactoryVariants;

import com.openggf.game.soniccd.objects.CdObjectRegistration;

/**
 * Collision Chaos object registration fragment. IDs follow the zone's object indexes (Collision Chaos/Object Index
 * (Act 1 Present).asm:12-71; the other acts differ only where noted on each class: r3/object_index_1b_1c_1d.asm,
 * object_index_2.asm and object_index_3.asm).
 */
public final class CczObjects implements CdObjectRegistration {
    @Override
    public void register(Registrar registrar) {
        // Metal Sonic's projector (ObjProjector), in the stages whose index starts it (acts 1 and 2; the stage's own code is the test).
        registrar.object(0x38, "Projector", com.openggf.game.soniccd.objects.projector.ProjectorObjectCatalogue::indexedIn,
                nativeFactory(() -> com.openggf.game.soniccd.objects.projector.CdProjector.class,
                        (spawn, r) -> new com.openggf.game.soniccd.objects.projector.CdProjector(spawn)));
        registrar.object(0x1D, "Bumper", nativeFactory(() -> CczBumper.class, (spawn, r) -> new CczBumper(spawn)));
        registrar.object(0x1E, "Flipper", nativeFactory(() -> CczFlipperObject.class, (spawn, r) -> new CczFlipperObject(spawn)));
        registrar.object(0x20, "Spikes", nativeFactory(() -> CczSpikes.class, (spawn, r) -> new CczSpikes(spawn)));
        registrar.object(0x21, "Block", nativeFactory(() -> CczBlock.class, (spawn, r) -> new CczBlock(spawn)));
        registrar.object(0x22, "Hidden block", nativeFactory(() -> CczHiddenBlock.class, (spawn, r) -> new CczHiddenBlock(spawn)));
        registrar.object(0x23, "Metal platform", nativeFactory(() -> CczMetalPlatform.class, (spawn, r) -> new CczMetalPlatform(spawn)));
        registrar.object(0x28, "Drum platform", nativeFactory(() -> CczDrumPlatform.class, (spawn, r) -> new CczDrumPlatform(spawn)));
        // $30-$34 are the Act 1 Present intro; the other acts' indexes null or reuse them (Act 3: boss parts).
        registrar.badnik(0x24, "KamaKama", nativeFactory(() -> CczKamaKama.class, (spawn, r) -> new CczKamaKama(spawn)));
        registrar.object(0x26, "Door", nativeFactory(() -> CczDoor.class, (spawn, r) -> new CczDoor(spawn)));
        registrar.object(0x27, "Fire shooter", nativeFactoryVariants(() -> java.util.List.of(CczFireShooter.class, CczFireShooter.Flame.class,
                CczFireShooter.Fireball.class), (spawn, r) -> CczFireShooter.create(spawn)));
        registrar.object(0x29, "Glass shatter", nativeFactory(() -> CczGlassShatter.class, (spawn, r) -> new CczGlassShatter(spawn)));
        registrar.object(0x2A, "Bumper platform", nativeFactory(() -> CczBumperPlatform.class, (spawn, r) -> new CczBumperPlatform(spawn)));
        registrar.object(0x2B, "Teleporter", nativeFactory(() -> CczTeleporter.class, (spawn, r) -> new CczTeleporter(spawn)));
        // ObjSpikeChain (Level/Collision Chaos/Objects/Spike Chain/Main.asm:36-47) dispatches on the subtype sign.
        registrar.object(CczSpikeChain.ID, "Spike chain", nativeFactoryVariants(() -> java.util.List.of(CczSpikeChain.Ball.class, CczSpikeChain.class), (spawn, r) -> (byte) spawn.subtype() < 0
                ? new CczSpikeChain.Ball(spawn) : new CczSpikeChain(spawn)));
        registrar.badnik(0x2D, "Ga", nativeFactoryVariants(() -> java.util.List.of(CczGa.class, CczGa.Dust.class), (spawn, r) -> CczGa.isParent(spawn.subtype()) ? new CczGa(spawn) : new CczGa.Dust(spawn)));
        registrar.badnik(0x2E, "Tentou", nativeFactoryVariants(() -> java.util.List.of(CczTentou.class, CczTentou.Bomb.class), (spawn, r) -> CczTentou.isParent(spawn.subtype()) ? new CczTentou(spawn) : new CczTentou.Bomb(spawn)));
        registrar.object(0x2F, "Pocket", nativeFactory(() -> CczPocket.class, (spawn, r) -> new CczPocket(spawn)));
        registrar.object(0x30, "Intro spikes", nativeFactory(() -> CczIntroSpikes.class, (spawn, r) -> new CczIntroSpikes(spawn)));
        registrar.object(0x32, "Amy Rose", nativeFactory(() -> CczAmyRose.class, (spawn, r) -> new CczAmyRose(spawn)));
        registrar.object(0x33, "Amy heart", nativeFactory(() -> CczAmyRose.Heart.class, (spawn, r) -> new CczAmyRose.Heart(spawn)));
        registrar.object(0x31, "Metal Sonic", nativeFactory(() -> CczMetalSonic.class, (spawn, r) -> new CczMetalSonic(spawn)));
        // $39 is Collision Chaos' own animal (Animal/Main.asm), not the common ObjAnimal.
        registrar.object(0x39, "Animal", nativeFactory(() -> CczAnimal.class, (spawn, r) -> new CczAnimal(spawn)));
        // $13 is the checkpoint in Act 1 Present and ObjNull in the other indexes (ObjNull, Collision Chaos/Object Index (Act 1 Variant).asm:71-73).
        registrar.object(0x13, "Null", p -> com.openggf.game.soniccd.objects.art.CdObjectCatalogue.entry(p).offset("checkpointId") != 0x13,
                nativeFactory(() -> com.openggf.game.soniccd.objects.common.CdNullObject.class,
                        (spawn, r) -> new com.openggf.game.soniccd.objects.common.CdNullObject(spawn)));
        // $36 is ObjNull outside Act 3 (r3/object_index_3.asm:57); the drain stands down there.
        registrar.object(0x36, "Drain", nativeFactoryVariants(() -> java.util.List.of(CczDrain.Switch.class, CczDrain.Light.class,
                CczDrain.Block.class), (spawn, r) -> CczDrain.create(spawn)));
    }

    @Override
    public void registerArt(com.openggf.game.soniccd.objects.art.CdObjectArtProvider art) throws java.io.IOException {
        CczObjectArt.register(art);
    }
}
