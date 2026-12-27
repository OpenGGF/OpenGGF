package com.openggf.game;

import com.openggf.game.internal.LevelDebugPlacementProvider;
import com.openggf.game.internal.RingCollectionPolicy;
import com.openggf.game.internal.ScoreAdditionPolicy;
import com.openggf.game.internal.TitleAttractDemo;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** A module may only remember "no such service" for a type whose answer can never change. */
class TestUnofferedServices {
    private static void answersOnceItsRomIsBound(GameModule module, List<Class<?>> types)
            throws Exception {
        for (Class<?> type : types) assertNull(module.getGameService(type), type + " before the ROM");
        module.createGame(TestEnvironment.currentRom());
        for (Class<?> type : types) assertNotNull(module.getGameService(type), type + " with the ROM");
    }

    @RequiresRom(SonicGame.SONIC_1)
    @Test void sonic1AnswersOnceItsRomIsBound() throws Exception {
        answersOnceItsRomIsBound(new Sonic1GameModule(),
                List.of(ScoreAdditionPolicy.class, com.openggf.game.resources.PlcLifecycleService.class));
    }

    @RequiresRom(SonicGame.SONIC_2)
    @Test void sonic2AnswersOnceItsRomIsBound() throws Exception {
        answersOnceItsRomIsBound(new Sonic2GameModule(),
                List.of(TitleAttractDemo.class, RingCollectionPolicy.class, ScoreAdditionPolicy.class,
                        com.openggf.game.resources.PlcLifecycleService.class));
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @Test void sonic3kAnswersOnceItsRomIsBound() throws Exception {
        answersOnceItsRomIsBound(new Sonic3kGameModule(),
                List.of(LevelDebugPlacementProvider.class));
    }
}
