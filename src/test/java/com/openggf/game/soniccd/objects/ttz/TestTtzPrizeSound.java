package com.openggf.game.soniccd.objects.ttz;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.audio.CdSoundRequests;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestTtzPrizeSound {
    @Test
    void fallingPrizesRequestOneRingSoundUnlessThePickupAwardsALife() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var stage = CdStagePayload.R41C;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage));
            var player = GameServices.camera().getFocusedSprite();
            assertTrue(GameServices.level().getCurrentLevel().getObjects().stream()
                    .anyMatch(spawn -> spawn.objectId() == 0x3F), "stage has a prize switch");
            var services = GameServices.level().getObjectManager().getObjectServices();
            var requests = new ArrayList<Integer>();
            GameServices.audio().setRequestObserver((kind, id) -> requests.add(id));
            try {
                for (int count : new int[]{98, 99, 100, 199, 200}) {
                    player.setRingCount(count);
                    var ring = new ObjRingPrize(new ObjectSpawn(0x300, 0x60, 0x40, 0, 0, false, 0));
                    ring.setServices(services);
                    ring.update(0, player);
                    requests.clear();
                    ring.onTouchResponse(player, null, 1);
                    ring.update(1, player);
                    ring.update(2, player);
                    assertEquals(count + 1, player.getRingCount());
                    int cue = count == 99 || count == 199 ? CdSoundRequests.YES_VOICE : 0x95;
                    assertEquals(List.of(cue), requests, "ring " + (count + 1));
                }
            } finally {
                GameServices.audio().setRequestObserver(null);
            }
        }
    }
}
