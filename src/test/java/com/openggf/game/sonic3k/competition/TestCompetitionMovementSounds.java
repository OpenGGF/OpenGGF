package com.openggf.game.sonic3k.competition;

import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TestCompetitionMovementSounds {
    @Test
    void actorRequestsEachMovementCueFromItsOwnStep() {
        var terrain = mock(S3kCompetitionPlayer.Terrain.class);
        var bounds = new S3kCompetitionPlayer.Bounds(0xFFFF, 0xFFFF, false, 0);
        var requests = new ArrayList<Sonic3kSfx>();
        var sonic = new S3kCompetitionPlayer(0, S3kCompetitionPlayer.Character.SONIC, 128, 160);
        sonic.bindMovementSound(requests::add);
        sonic.setAnimation(8);
        var rev = new S3kCompetitionPlayer.Input(0x12, 0x10);
        sonic.tick(rev, terrain, bounds, 1);
        sonic.tick(new S3kCompetitionPlayer.Input(2, 0), terrain, bounds, 2);
        sonic.tick(rev, terrain, bounds, 3);
        sonic.tick(S3kCompetitionPlayer.Input.NONE, terrain, bounds, 4);
        when(terrain.canJump(sonic, 6)).thenReturn(true);
        sonic.tick(new S3kCompetitionPlayer.Input(0x10, 0x10), terrain, bounds, 5);
        assertEquals(List.of(Sonic3kSfx.SPINDASH, Sonic3kSfx.SPINDASH, Sonic3kSfx.DASH, Sonic3kSfx.JUMP), requests);
    }

    @Test
    void rollAndFlightUseTheActorFuelAndLevelClock() {
        var terrain = mock(S3kCompetitionPlayer.Terrain.class);
        var bounds = new S3kCompetitionPlayer.Bounds(0xFFFF, 0xFFFF, false, 0);
        var requests = new ArrayList<Sonic3kSfx>();
        var tails = new S3kCompetitionPlayer(1, S3kCompetitionPlayer.Character.TAILS, 128, 160);
        tails.bindMovementSound(requests::add);
        tails.setGroundVelocity(0x400);
        tails.tick(new S3kCompetitionPlayer.Input(2, 0), terrain, bounds, 7);
        tails.setRolling(false);
        tails.setAirborne(true);
        tails.setDoubleJumpFlag(1);
        tails.setDoubleJumpProperty(1);
        for (int i = 8; i <= 24; i++) tails.tick(S3kCompetitionPlayer.Input.NONE, terrain, bounds, i);
        assertEquals(List.of(Sonic3kSfx.ROLL, Sonic3kSfx.FLYING, Sonic3kSfx.FLY_TIRED), requests);
    }
}
