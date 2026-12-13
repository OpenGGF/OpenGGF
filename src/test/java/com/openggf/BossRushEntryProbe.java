package com.openggf;

import com.openggf.game.GameServices;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.mods.run.RunHandle;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/**
 * Cold-load a candidate entrance and observe its native lock, player, camera and boss objects.
 * Input: openggf.probe.entries, semicolon-separated game,character,id,zone,act,apparent,x,y,music.
 * Origin: qualifying Boss Rush entries on post-reload maps, December 2026. A report is not
 * a pass. The encounter tests still have to prove an attack, defeat and playable departure.
 */
class BossRushEntryProbe extends BossRushSceneFixture {
    static Stream<String> entries() {
        return Arrays.stream(System.getProperty("openggf.probe.entries").split(";"));
    }

    @ParameterizedTest @MethodSource("entries")
    void observe(String request) throws Exception {
        String[] p = request.split(",");
        if (p.length != 9) throw new IllegalArgumentException("Expected game,character,id,zone,act,apparent,x,y,music");
        var target = new RunHandle.Destination(p[0], new RunHandle.Encounter(Integer.decode(p[3]), Integer.decode(p[4]),
                Integer.decode(p[6]), Integer.decode(p[7]), Integer.decode(p[8])), Integer.decode(p[5]));
        screenWidth = Integer.getInteger("openggf.test.trackWidth", WIDTH);
        boot(false, List.of(p[0]));
        open(new BossRushTestDriver(new BossRushTestDriver.Fight(p[2], p[2], target), p[1]));
        input.handleKeyEvent(right, GLFW_PRESS);
        boolean triggered = false;
        String last = "";
        int limit = Integer.getInteger("openggf.probe.steps", 700);
        for (int step = 0; step <= limit; step++) {
            if (step != 0) tick();
            if (driver.ended != null) {
                System.out.println("Entrance " + p[2] + " ended=" + driver.ended);
                break;
            }
            boolean fired = driver.step != null && driver.step.bossArenaActive();
            if (fired && !triggered && !Boolean.getBoolean("openggf.probe.keepRight")) {
                input.handleKeyEvent(right, GLFW_RELEASE);
            }
            var player = player();
            var level = GameServices.level();
            var camera = GameServices.camera();
            var bosses = level.getObjectManager().getActiveObjects().stream().filter(BossRushEntryProbe::interesting).toList();
            String key = bosses.stream().map(BossRushEntryProbe::state).collect(Collectors.joining(" "));
            if (step % 60 == 0 || step == limit || fired != triggered || !key.equals(last) || player.getDead()) {
                var objects = bosses.stream().map(b -> state(b) + "@%04X/%03X".formatted(b.getX(), b.getY()))
                        .collect(Collectors.joining(" "));
                System.out.printf("Entrance %s %d act=%d/%d p=%04X/%03X v=%d/%d g=%d air=%s cam=%04X/%03X "
                        + "bounds=%04X-%04X/%03X-%03X boss=%02X active=%s push=%s ctrl=%s/%s mode=%s dead=%s %s%n", p[2], step,
                        level.getCurrentAct(), level.getApparentAct(), player.getCentreX(), player.getCentreY(),
                        player.getXSpeed(), player.getYSpeed(), player.getGSpeed(), player.getAir(),
                        camera.getX(), camera.getY(), camera.getMinX(), camera.getMaxX(), camera.getMinY(), camera.getMaxY(),
                        GameServices.gameState().getCurrentBossId(), fired, player.getPushing(), player.isControlLocked(),
                        player.isObjectControlled(), player.getGroundMode(), player.getDead(), objects);
            }
            triggered = fired;
            last = key;
            if (player.getDead()) break;
        }
    }

    private static boolean interesting(ObjectInstance o) {
        var name = o.getClass().getSimpleName();
        return o instanceof AbstractBossInstance || name.contains("Boss") || name.contains("boss")
                || name.contains("Robotnik") || name.contains("MechaSonic") || name.contains("Knuckles");
    }

    private static String state(ObjectInstance object) {
        String name = object.getClass().getSimpleName();
        if (object instanceof AbstractBossInstance boss) {
            name += "[%X/%X hp=%d]".formatted(boss.getState().routine, boss.getState().routineSecondary, boss.getState().hitCount);
        }
        if (object instanceof TouchResponseProvider touch) name += "#%02X".formatted(touch.getCollisionFlags());
        return name;
    }
}
