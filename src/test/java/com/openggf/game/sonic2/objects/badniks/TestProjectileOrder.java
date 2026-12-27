package com.openggf.game.sonic2.objects.badniks;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import java.util.List;
import static org.mockito.Mockito.*;

class TestProjectileOrder {
    @Test
    void projectileOrder() throws Exception {
        for (var kind : List.of(BadnikProjectileInstance.ProjectileType.SPINY_SPIKE, BadnikProjectileInstance.ProjectileType.ASTERON_SPIKE)) {
            var shot = new BadnikProjectileInstance(new ObjectSpawn(160, 112, 0x98, 0, 0, false, 0),kind,160,112,0,0,false,false);
            assertEquals(5,shot.getPriorityBucket());
        }
    }
}
