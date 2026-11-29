package com.openggf.game.soniccd.objects.wwz;

import static com.openggf.game.soniccd.objects.CdObjectRegistration.nativeFactory;

import com.openggf.game.soniccd.objects.CdObjectRegistration;

/**
 * Object registration fragment of Wacky Workbench. IDs follow the zone's object indexes
 * (Level/Wacky Workbench/Object Index (Act 1 Present).asm:8-71; r6/object_index_1.asm to
 * object_index_3.asm for the other stages). Acts 2 and 3 leave some of these IDs to
 * {@code NullObject}: each class stands down there. The shared objects (platform, switch, tunnel path, door, crusher,
 * Poh-Bee, seesaw, tube door, spike chain, roll tunnel, horizontal door, tunnel splash, projector) and the boss
 * parts belong to other lanes.
 */
public final class WwzObjects implements CdObjectRegistration {
    @Override
    public void register(Registrar registrar) {
        // Metal Sonic's projector (ObjProjector), in the stages whose index starts it (acts 1 and 2; the stage's own code is the test).
        registrar.object(0x2F, "Projector", com.openggf.game.soniccd.objects.projector.ProjectorObjectCatalogue::indexedIn,
                nativeFactory(() -> com.openggf.game.soniccd.objects.projector.CdProjector.class,
                        (spawn, r) -> new com.openggf.game.soniccd.objects.projector.CdProjector(spawn)));
        registrar.object(0x04, "Launcher", nativeFactory(() -> ObjLauncher.class, (spawn, r) -> new ObjLauncher(spawn)));
        registrar.object(0x05, "Freezer", nativeFactory(() -> ObjFreezer.class, (spawn, r) -> new ObjFreezer(spawn)));
        registrar.object(0x08, "Goddess statue", nativeFactory(() -> ObjGoddessStatue.class, (spawn, r) -> new ObjGoddessStatue(spawn)));
        registrar.object(0x20, "Piston", nativeFactory(() -> ObjPiston.class, (spawn, r) -> new ObjPiston(spawn)));
        registrar.object(0x21, "Electric beams", nativeFactory(() -> ObjElectricBeams.class, (spawn, r) -> new ObjElectricBeams(spawn)));
        registrar.object(0x23, "Bouncing platform", nativeFactory(() -> ObjBouncePlatform.class, (spawn, r) -> new ObjBouncePlatform(spawn)));
        registrar.object(0x28, "Spinning platform", nativeFactory(() -> ObjSpinPlatform.class, (spawn, r) -> new ObjSpinPlatform(spawn)));
        registrar.object(0x29, "Animal", nativeFactory(() -> ObjWwzAnimal.class, (spawn, r) -> new ObjWwzAnimal(spawn)));
        registrar.object(0x2A, "Snake blocks", nativeFactory(() -> ObjSnakeBlocks.class, (spawn, r) -> new ObjSnakeBlocks(spawn)));
        registrar.object(0x2B, "Eggman statue", nativeFactory(() -> ObjEggmanStatue.class, (spawn, r) -> new ObjEggmanStatue(spawn)));
        registrar.badnik(0x30, "Bata-pyon", nativeFactory(() -> ObjBataPyon.class, (spawn, r) -> new ObjBataPyon(spawn)));
        registrar.badnik(0x32, "Semi", nativeFactory(() -> ObjSemi.class, (spawn, r) -> new ObjSemi(spawn)));
        registrar.badnik(0x33, "Minomusi", nativeFactory(() -> ObjMinomusi.class, (spawn, r) -> new ObjMinomusi(spawn)));
    }

    @Override
    public void registerArt(com.openggf.game.soniccd.objects.art.CdObjectArtProvider art) throws java.io.IOException {
        WwzObjectArt.register(art);
    }
}
