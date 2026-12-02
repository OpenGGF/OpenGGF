package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectVisualFacing;

import com.openggf.game.PlayableEntity;
import com.openggf.game.GroundMode;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.PlayableArchetype;
import java.util.List;

/** Locked-on {@code Obj_FBZWireCage} ($6F), sonic3k.asm $39F2E-$3A220. */
public final class FbzWireCageObjectInstance extends AbstractObjectInstance implements SpawnRewindRecreatable, RomObjectCodePointerProvider, ObjectVisualFacing.NonDirectional {
    private static final int[] VERTICAL_FRAMES = {
            0x6D,0x6D,0x6E,0x6E,0x6F,0x6F,0x70,0x70,0x71,0x71,0x72,0x72,0x73,
            0x73,0x74,0x74,0x75,0x75,0x76,0x76,0x77,0x77,0x6C,0x6C,0x6D,0x6D};
    private final int rangePixels;
    private final boolean verticalMode;
    private final FbzParticipantStateTable participants = new FbzParticipantStateTable(3);
    private boolean nativeP2AliasStanding;

    public FbzWireCageObjectInstance(ObjectSpawn spawn) {
        super(spawn, "FBZWireCage");
        rangePixels = (spawn.subtype() & 0x7F) << 3;
        verticalMode = (spawn.subtype() & 0x80) != 0;
    }

    @Override
    public void releasePlayersForVisualDirection() {
        var query = services().playerQuery();
        var nativeP2 = query.nativeP2OrNull();
        for (var entity : query.playersFor(
                ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (entity instanceof AbstractPlayableSprite player) {
                int slot = participants.slot(player);
                boolean ownsAliasedP2 = nativeP2AliasStanding && player == nativeP2
                        && player.getLatchedSolidObjectInstance() == this;
                if (participants.flag(slot, 2) || ownsAliasedP2) {
                    release(player, slot);
                }
            }
        }
        nativeP2AliasStanding = false;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity ignored) {
        var query = services().playerQuery();
        PlayableEntity main = query.mainPlayerOrNull();
        PlayableEntity nativeP2 = query.nativeP2OrNull();
        int mainArtEnd = -1;
        for (PlayableEntity participant : query.playersFor(participationPolicy())) {
            if (!(participant instanceof AbstractPlayableSprite player)) {
                continue;
            }
            int index = participants.slot(player);
            if (verticalMode) {
                int previousMapping = player.getMappingFrame();
                updateVertical(player, index, player == nativeP2 ? mainArtEnd : -1);
                if (player == main && nativeP2 != null && player.getMappingFrame() != previousMapping) {
                    mainArtEnd = playerArtEnd(player);
                }
            } else {
                updateHorizontal(player, index);
            }
        }
    }

    @Override
    public boolean checksOutOfRangeAfterRoutine() {
        return true;
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        return true;
    }

    @Override
    public boolean isCustomOutOfRange(int cameraX) {
        // Delete_Sprite_If_Not_In_Range (sonic3k.asm:37341-37358) uses
        // the coarse horizontal window after both player passes.
        return isCoarseXOutOfRange(spawn.x(), cameraX, coarseXCullRange());
    }

    private static int playerArtEnd(AbstractPlayableSprite player) {
        var renderer = player.getSpriteRenderer();
        var footprint = renderer == null ? null : renderer.dplcFrame(player.getMappingFrame());
        if (footprint == null || footprint.requests().isEmpty()) {
            return -1;
        }
        // The character Load_PLC2 routines leave the end of the art
        // span and an exhausted count when loading a new cage pose.
        // Sonic_Load_PLC2 (sonic3k.asm:25255-25290) and Knuckles_Load_PLC2
        // (sonic3k.asm:33273-33299) share the Player 1 bank. Tails_Load_PLC2
        // (sonic3k.asm:29675-29703) always uses the Player 2 bank.
        int tiles = PlayableArchetype.isTails(player)
                ? Sonic3kConstants.ART_TILE_TAILS : Sonic3kConstants.ART_TILE_SONIC;
        for (var request : footprint.requests()) {
            tiles += request.count();
        }
        return (tiles * 32) & 0xFFFF;
    }

    private void updateHorizontal(AbstractPlayableSprite p,int i){
        int dx=(short)(p.getCentreX()-spawn.x()),dy=(short)(p.getCentreY()-spawn.y());
        if(!participants.flag(i,2)){
            if(((dx+rangePixels)&0xFFFF)>=rangePixels*2)return;
            if(((dy+0x50)&0xFFFF)<0x18)participants.set(i,1,0x28);
            int cooldown=participants.get(i,1);if(cooldown!=0){participants.set(i,1,cooldown-1);return;}
            // sub_39F7E: BHI rejects positive d0, then CMP #-$10/BLO also
            // rejects zero in unsigned ordering.  Only -$10..-$01 lands.
            int gap=spawn.y()+0x3C-(p.getCentreY()+p.getYRadius()+4);if(gap>=0||gap< -0x10)return;
            NativePositionOps.writeYPosPreserveSubpixel(p,p.getCentreY()+gap+3);
            applyRideObjectSetRide(p);
            // sub_39F7E writes WORD #1 at anim: walk=0, prev_anim=1.
            p.setFlipType(0x80);p.setAnimationId(0);p.publishRunAsPreviousAnimation();participants.set(i,0,0);participants.flag(i,2,true);if(p.getGSpeed()==0)p.setGSpeed((short)1);return;
        }
        if(p.getAir()){int next=(participants.get(i,0)+0x20)&0xFF;if(next<0x40)p.setYSpeed((short)(p.getYSpeed()>>1));else p.setYSpeed((short)0);release(p,i);return;}
        if(((dx+rangePixels)&0xFFFF)>=rangePixels*2){release(p,i);return;}if(!p.isOnObject())return;
        int a=participants.get(i,0)&0xFF;int ny=spawn.y()+((TrigLookupTable.cosHex(a)*0x28)>>8)-(p.getYRadius()-0x13);
        NativePositionOps.writeYPosPreserveSubpixel(p,ny);p.setFlipAngle(a);participants.set(i,0,(a+4)&0xFF);if(p.getGSpeed()==0)p.setGSpeed((short)1);
    }

    private void applyRideObjectSetRide(AbstractPlayableSprite player) {
        boolean wasAirborne = player.getAir();
        int savedDoubleJumpFlag = player.getDoubleJumpFlag();
        transferStandingOwner(player);
        player.setLatchedSolidObject(spawn.objectId(), this);
        player.setInteractSlotIndex(getSlotIndex());
        player.setAngle((byte) 0);
        player.setYSpeed((short) 0);
        player.setGSpeed(player.getXSpeed());
        player.setOnObject(true);
        player.setAir(false);
        if (wasAirborne) {
            applyCageTouchFloor(player);
            player.setGroundMode(GroundMode.GROUND);
            player.applyPostObjectLandingAbilities(savedDoubleJumpFlag);
        }
    }

    private void applyCageTouchFloor(AbstractPlayableSprite player) {
        int centreY = player.getCentreY();
        int oldYRadius = player.getYRadius();
        boolean wasRolling = player.getRolling();
        player.setRolling(false);
        player.restoreDefaultRadii();
        if (wasRolling) {
            // Player_TouchFloor and Tails_TouchFloor adjust the native centre
            // by the radius difference, mirrored by gravity and floor angle
            // (sonic3k.asm:24375-24403,29173-29196).
            int delta = oldYRadius - player.getStandYRadius();
            var gameState = services().gameState();
            boolean reverseGravity = gameState != null && gameState.isReverseGravityActive();
            boolean invertedAngle = ((player.getAngle() + 0x40) & 0x80) != 0;
            NativePositionOps.writeYPosPreserveSubpixel(player,
                    centreY + (reverseGravity ^ invertedAngle ? -delta : delta));
        }
        player.setAir(false);
        player.setPushing(false);
        player.setRollingJump(false);
        player.setJumping(false);
        player.setFlipAngle(0);
        player.setFlipType(0);
        player.setFlipsRemaining(0);
    }

    private void updateVertical(AbstractPlayableSprite player, int index, int mainArtEnd) {
        // Shipped FixBugs=0 loc_3A0B0 (sonic3k.asm:77773-77791) increments
        // the standing-bit selector after the P1 DPLC returns. A nonempty
        // transfer aliases P2's bit to status bit 1 and the P2 vertical
        // window observes the P1 art end and the exhausted count ($FFFF).
        // The fixed branch restores the P2 standing bit alone.
        boolean aliasedP2 = mainArtEnd >= 0;
        int yBias = aliasedP2 ? mainArtEnd : rangePixels;
        int yWindow = aliasedP2 ? 0xFFFF : rangePixels * 2;
        int dy = (short) (player.getCentreY() - spawn.y());
        if (!(aliasedP2 ? nativeP2AliasStanding : participants.flag(index, 2))) {
            int dx = (short) (player.getCentreX() - spawn.x());
            int band = (dx + 0x80) & 0xFFFF;
            if (band >= 0x100 || ((dy + yBias) & 0xFFFF) >= yWindow
                    || player.getDead() || player.isDebugMode()
                    || player.isTouchResponseSuppressedByObjectControl()
                    || (band >= 0x20 && band < 0xE0)) {
                return;
            }
            transferStandingOwner(player);
            if (player.getAir()) {
                // loc_3A126 (sonic3k.asm:77821-77823) calls the airborne ride helper.
                // sub_33C34 (sonic3k.asm:70207-70227) zeroes x_vel and calls Player_TouchFloor.
                // It preserves y_vel for loc_3A14E to derive the cage speed.
                int savedDoubleJumpFlag = player.getDoubleJumpFlag();
                player.setXSpeed((short) 0);
                applyCageTouchFloor(player);
                player.applyPostObjectLandingAbilities(savedDoubleJumpFlag);
                player.setAir(false);
                dy = (short) (player.getCentreY() - spawn.y());
            }
            player.setOnObject(true);
            player.setLatchedSolidObject(spawn.objectId(), this);
            player.setDirection(com.openggf.physics.Direction.RIGHT);
            // loc_3A126 stores the orbit side independently of the ground angle.
            participants.set(index, 0, dx < 0 ? 0x80 : 0);
            int speed = dy < 0 ? player.getYSpeed() : -player.getYSpeed();
            player.setGSpeed((short) (speed == 0 ? 1 : speed));
            player.setAngle((byte) (dy < 0 ? 0x40 : 0xC0));
            ObjectControlState.nativeBits0To6CpuAllowedMovementActive().applyTo(player);
            player.setSuppressGroundWallCollision(true);
            player.setAnimationId(0);
            player.publishRunAsPreviousAnimation();
            player.setFlipAngle(0);
            player.setObjectMappingFrameControl(true);
            if (aliasedP2) {
                nativeP2AliasStanding = true;
            } else {
                participants.flag(index, 2, true);
            }
        }
        if (((dy + yBias) & 0xFFFF) >= yWindow) {
            release(player, index, aliasedP2);
            return;
        }
        if (!player.isOnObject()) {
            return;
        }
        player.setRenderFlips(player.getRenderHFlip(), player.getYSpeed() >= 0);
        int orbit = participants.get(index, 0) & 0xFF;
        int x = spawn.x() + ((TrigLookupTable.cosHex(orbit) * 0x68) >> 8)
                - (player.getYRadius() - 0x13);
        NativePositionOps.writeXPosPreserveSubpixel(player, x);
        player.setMappingFrame(verticalPlayerFrame(orbit / 0x0B));
        participants.set(index, 0, (orbit + 4) & 0xFF);
    }

    private void transferStandingOwner(AbstractPlayableSprite player) {
        if(!player.isOnObject())return;
        ObjectInstance previous=player.getLatchedSolidObjectInstance();
        if(previous==null||previous==this)return;
        ObjectManager objectManager=services().objectManager();
        if(objectManager!=null)objectManager.releaseRidingObject(player,previous);
        if(previous instanceof FbzWireCageObjectInstance cage&&cage!=this)cage.clearStandingOwner(player);
        else if(previous instanceof FbzWireCageStationaryObjectInstance cage)cage.clearStandingOwner(player);
        else if(previous instanceof FbzChainLinkObjectInstance chain)chain.clearForStandingTransfer(player,0);
    }

    void clearStandingOwner(AbstractPlayableSprite player) {
        participants.flag(participants.slot(player), 2, false);
        if (player == services().playerQuery().nativeP2OrNull()) nativeP2AliasStanding = false;
    }

    private void release(AbstractPlayableSprite p, int index) {
        release(p, index, false);
    }

    private void release(AbstractPlayableSprite p, int index, boolean aliasedP2) {
        if (aliasedP2) {
            nativeP2AliasStanding = false;
        } else {
            participants.flag(index, 2, false);
        }
        participants.set(index,0,0);participants.set(index,1,0);
        p.setOnObject(false);
        p.setAir(true);
        p.setFlipsRemaining(0);p.setFlipSpeed(4);p.setFlipType(0);if(verticalMode)p.setFlipAngle(1);p.setObjectMappingFrameControl(false);
        if(verticalMode)p.setSuppressGroundWallCollision(false);
        ObjectControlState.none().applyTo(p);
        ObjectManager objectManager=services().objectManager();
        if(objectManager!=null)objectManager.releaseRidingObject(p,this);
    }

    int rangePixels() { return rangePixels; }
    boolean verticalMode() { return verticalMode; }
    ObjectPlayerParticipationPolicy participationPolicy() {
        return ObjectPlayerParticipationPolicy.MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED;
    }
    boolean heldByParticipant(int index) { return participants.flag(index,2); }
    int angleForParticipant(int index) { return participants.get(index,0)&0xFF; }
    static int verticalPlayerFrame(int index) { return VERTICAL_FRAMES[Math.floorMod(index, VERTICAL_FRAMES.length)]; }
    @Override public int romObjectCodePointerHighWord() { return 0x0003; }
    @Override public void appendRenderCommands(List<GLCommand> commands) { }
}
