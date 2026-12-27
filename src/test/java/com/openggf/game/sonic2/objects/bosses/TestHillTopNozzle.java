package com.openggf.game.sonic2.objects.bosses;

import java.util.ArrayList;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class TestHillTopNozzle {
    @Test
    void onlyTheActiveNozzleDrawsASecondPicture() throws Exception {
        var scene = new TestHtzDefeat();
        var boss = scene.boss;
        var renderer = scene.renderer;
        var timer = TestHtzDefeat.field("actionTimer");
        boss.getState().routineSecondary = 2;
        timer.setInt(boss, 1);
        for (int frame : new int[] {0, 2, 2, 3, 3, 4}) {
            boss.update(10 - timer.getInt(boss), null);
            clearInvocations(renderer);
            boss.appendRenderCommands(new ArrayList<>());
            verify(renderer).drawFrameIndex(eq(1), anyInt(), anyInt(), anyBoolean(), eq(false));
            if (frame != 0) {
                verify(renderer).drawFrameIndex(eq(frame), anyInt(), anyInt(), anyBoolean(), eq(false));
            }
            verifyNoMoreInteractions(ignoreStubs(renderer));
        }
        timer.setInt(boss, 2);
        boss.getState().routineSecondary = 4;
        boss.update(20, null);
        clearInvocations(renderer);
        boss.appendRenderCommands(new ArrayList<>());
        verify(renderer).drawFrameIndex(eq(1), anyInt(), anyInt(), anyBoolean(), eq(false));
        verifyNoMoreInteractions(ignoreStubs(renderer));
    }
}
