package com.openggf.game.soniccd.objects.shared;

import static com.openggf.game.soniccd.objects.CdObjectRegistration.nativeFactory;

import com.openggf.game.soniccd.objects.CdObjectRegistration;

/**
 * Objects several zones assemble, but not every zone. Each routine's object ID differs by stage:
 * {@code stageObject} names the shared catalogue column ({@code <routine>Id}) that gives, per
 * stage, the ObjectIndex slot starting that routine. The registry resolves an ID as the stage's
 * zone fragment, then this fragment, then the common fragment, so a zone object at the same ID
 * wins and a stage that does not index the routine never sees it.
 */
public final class SharedObjects implements CdObjectRegistration {
    @Override
    public void register(Registrar registrar) {
        // Roll tunnel; Palmtree Panic's and Wacky Workbench's spin tunnel tag is the same body.
        registrar.stageObject("rollTunnelId", "Roll tunnel", nativeFactory(() -> ObjRollTunnel.class, (spawn, r) -> new ObjRollTunnel(spawn)));
        registrar.stageObject("blockId", "Block", nativeFactory(() -> ObjBlock.class, (spawn, r) -> new ObjBlock(spawn)));
        // Quartz Quadrant's block: another routine under the same name; its pieces share the ID.
        registrar.stageObject("fallingBlockId", "Falling block", nativeFactory(() -> ObjFallingBlock.class, (spawn, r) -> new ObjFallingBlock(spawn)));
        // Metallic Madness's crusher; Wacky Workbench's is another routine under the same name.
        registrar.stageObject("crusherId", "Crusher", nativeFactory(() -> ObjCrusher.class, (spawn, r) -> new ObjCrusher(spawn)));
        // Quartz Quadrant's collapse floor; Tidal Tempest's and Metallic Madness's differ in instructions.
        registrar.stageObject("collapseFloorId", "Collapse floor", nativeFactory(() -> ObjCollapseFloor.class, (spawn, r) -> new ObjCollapseFloor(spawn)));
        // Quartz Quadrant's spikes: another routine than the Level dialect's ObjSpikes (common $26).
        registrar.stageObject("qqzSpikesId", "Spikes", nativeFactory(() -> ObjQqzSpikes.class, (spawn, r) -> new ObjQqzSpikes(spawn)));
        // Switch: Wacky Workbench's form and Metallic Madness's act-selected tile form are one body.
        registrar.stageObject("switchId", "Switch", nativeFactory(() -> ObjSwitch.class, (spawn, r) -> new ObjSwitch(spawn)));
        registrar.stageObject("switchByActId", "Switch", nativeFactory(() -> ObjSwitch.class, (spawn, r) -> new ObjSwitch(spawn)));
        registrar.stageObject("wwzDoorId", "Door", nativeFactory(() -> ObjWwzDoor.class, (spawn, r) -> new ObjWwzDoor(spawn)));
        registrar.stageObject("wwzPlatformId", "Platform", nativeFactory(() -> ObjWwzPlatform.class, (spawn, r) -> new ObjWwzPlatform(spawn)));
        // Wacky Workbench's Poh-Bee; Metallic Madness's is another routine under the same name.
        registrar.stageObject("wwzPohBeeId", "Poh-Bee", nativeFactory(() -> ObjWwzPohBee.class, (spawn, r) -> new ObjWwzPohBee(spawn)));
        // Horizontal door, its splash and the tunnel splash: one body in every zone but Tidal Tempest.
        registrar.stageObject("hDoorId", "H door", nativeFactory(() -> ObjHDoor.class, (spawn, r) -> new ObjHDoor(spawn)));
        registrar.stageObject("hDoorSplashId", "H door splash", nativeFactory(() -> ObjHDoorSplash.class, (spawn, r) -> new ObjHDoorSplash(spawn)));
        registrar.stageObject("tunnelSplashId", "Tunnel splash", nativeFactory(() -> ObjTunnelSplash.class, (spawn, r) -> new ObjTunnelSplash(spawn)));
        // Wacky Workbench's spike chain; Collision Chaos's is another routine under the same name.
        registrar.stageObject("spikeChainId", "Spike chain", nativeFactory(() -> ObjSpikeChain.class, (spawn, r) -> new ObjSpikeChain(spawn)));
        // Wacky Workbench's tube door; Metallic Madness's is another routine under the same name.
        registrar.stageObject("wwzTubeDoorId", "Tube door", nativeFactory(() -> ObjWwzTubeDoor.class, (spawn, r) -> new ObjWwzTubeDoor(spawn)));
        // Moving spring: one body in every zone but Metallic Madness (MoveSpringObjectR8 is another routine).
        registrar.stageObject("movingSpringId", "Moving spring", nativeFactory(() -> ObjMovingSpring.class, (spawn, r) -> new ObjMovingSpring(spawn)));
        // Stardust Speedway's swing; Palmtree Panic's, Tidal Tempest's and Quartz Quadrant's are other routines.
        registrar.stageObject("swingId", "Swing", nativeFactory(() -> ObjSwing.class, (spawn, r) -> new ObjSwing(spawn)));
        // Stardust Speedway's Hotaru spawner; its fireflies and sparks are made by it. Metallic Madness's is another routine.
        registrar.stageObject("hotaruId", "Hotaru", nativeFactory(() -> ObjHotaru.class, (spawn, r) -> new ObjHotaru(spawn)));
        // Tunnel path: Quartz Quadrant's and Wacky Workbench's are two routines under one name (Palmtree Panic's and
        // Metallic Madness's are others again).
        registrar.stageObject("qqzTunnelPathId", "Tunnel path", nativeFactory(() -> ObjQqzTunnelPath.class, (spawn, r) -> new ObjQqzTunnelPath(spawn)));
        registrar.stageObject("wwzTunnelPathId", "Tunnel path", nativeFactory(() -> ObjWwzTunnelPath.class, (spawn, r) -> new ObjWwzTunnelPath(spawn)));
        registrar.stageObject("mmzTunnelPathId", "Tunnel path", nativeFactory(() -> ObjMmzTunnelPath.class, (spawn, r) -> new ObjMmzTunnelPath(spawn)));
        // Wacky Workbench's crusher (acts 2 and 3); Metallic Madness's is the crusherId routine above.
        registrar.stageObject("wwzCrusherId", "Crusher", nativeFactory(() -> ObjWwzCrusher.class, (spawn, r) -> new ObjWwzCrusher(spawn)));
        // Metallic Madness's tube door; Wacky Workbench's is the wwzTubeDoorId routine above.
        registrar.stageObject("mmzTubeDoorId", "Tube door", nativeFactory(() -> ObjMmzTubeDoor.class, (spawn, r) -> new ObjMmzTubeDoor(spawn)));
        // Dango: Stardust Speedway's body (Metallic Madness assembles the same one).
        registrar.stageObject("dangoId", "Dango", nativeFactory(() -> ObjDango.class, (spawn, r) -> new ObjDango(spawn)));
        registrar.stageObject("mmzDangoId", "Dango", nativeFactory(() -> ObjDango.class, (spawn, r) -> new ObjDango(spawn)));
        // Quartz Quadrant's platform; Wacky Workbench's is the wwzPlatformId routine above.
        registrar.stageObject("qqzPlatformId", "Platform", nativeFactory(() -> ObjQqzPlatform.class, (spawn, r) -> new ObjQqzPlatform(spawn)));
        // Wacky Workbench's seesaw; Metallic Madness's is another routine under the same name.
        registrar.stageObject("wwzSeesawId", "Seesaw", nativeFactory(() -> ObjWwzSeesaw.class, (spawn, r) -> new ObjWwzSeesaw(spawn)));
        // Metallic Madness's seesaw; Wacky Workbench's is the wwzSeesawId routine above.
        registrar.stageObject("mmzSeesawId", "Seesaw", nativeFactory(() -> ObjMmzSeesaw.class, (spawn, r) -> new ObjMmzSeesaw(spawn)));
        // Stardust Speedway's spike ball; Tidal Tempest's is a static one.
        registrar.stageObject("spikeBallId", "Spike ball", nativeFactory(() -> ObjSpikeBall.class, (spawn, r) -> new ObjSpikeBall(spawn)));
    }

    @Override
    public void registerArt(com.openggf.game.soniccd.objects.art.CdObjectArtProvider art) throws java.io.IOException {
        SharedObjectArt.register(art);
    }
}
