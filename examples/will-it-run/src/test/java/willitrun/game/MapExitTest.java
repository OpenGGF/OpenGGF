// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import willitrun.Doom;
import willitrun.api.Materials;
import willitrun.api.Renderer;
import willitrun.api.Sound;
import willitrun.api.Ui;
import willitrun.map.MapSpecials;
import willitrun.play.Play;
import willitrun.world.Defs;

class MapExitTest {
    @Test void aHitBeforeTheExitDoesNotBreakTheNextMapsSave() {
        Doom doom = new Doom(twoMaps(), Runs.resource("tables.bin"), Runs.resource("info.bin"), new Runs.MemoryStore());
        Game game = start(doom);
        var body = doom.game.console().mo;
        doom.actors.damage(body, null, body, 5);
        assertSame(body, doom.game.console().attacker);
        game.exitLevel();
        game.tic();
        assertEquals(Defs.GS_INTERMISSION, doom.game.state);
        game.worldDone();
        game.tic();
        assertTrue(game.saveNow(0, "SECOND MAP"));
        assertTrue(game.loadNow(0));
        assertEquals(2, doom.game.map);
        assertEquals(95, doom.game.console().health);
    }

    private static <T> T silent(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, method, args) -> {
            if (method.getName().equals("checkTexture")) return -1;
            if (method.getReturnType() == int.class) return 0;
            if (method.getReturnType() == boolean.class) return false;
            return null;
        }));
    }

    // Two one-sector maps. Loading the second must allocate a different subsector for the player.
    private static byte[] twoMaps() {
        ByteBuffer wad = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN);
        wad.put("IWAD".getBytes(StandardCharsets.US_ASCII)).putInt(22).putInt(0);
        ByteBuffer index = ByteBuffer.allocate(22 * 16).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 1; i <= 2; i++) {
            String[] names = {"E1M" + i, "THINGS", "LINEDEFS", "SIDEDEFS", "VERTEXES", "SEGS",
                    "SSECTORS", "NODES", "SECTORS", "REJECT", "BLOCKMAP"};
            int[][] words = {{}, {0,0,0,1,7}, {0,1,1,0,0,0,-1}, new int[15], {-64,64,64,64},
                    {0,1,0,0,0,0}, {1,0}, {}, {0,128,0,0,0,0,0,0,0,0,160,0,0}, {0},
                    {-64,-64,1,1,5,0,-1}};
            for (int n = 0; n < names.length; n++) {
                index.putInt(wad.position()).putInt(2 * words[n].length);
                index.put(java.util.Arrays.copyOf(names[n].getBytes(StandardCharsets.US_ASCII), 8));
                for (int word : words[n]) wad.putShort((short) word);
            }
        }
        wad.putInt(8, wad.position()).put(index.array());
        return wad.array();
    }

    @Test void aDemoCannotOverwriteTheLastManualSave() {
        var store = new Runs.MemoryStore();
        Doom doom = new Doom(twoMaps(), Runs.resource("tables.bin"), Runs.resource("info.bin"), store);
        Game game = start(doom);
        game.saveGame(0, "PLAYER");
        game.tic();
        game.tic();
        String slot = store.files.keySet().iterator().next();
        byte[] original = store.files.get(slot).clone();
        doom.game.console().health = 25;
        byte save = (byte) (Defs.BT_SPECIAL | Defs.BTS_SAVEGAME);
        game.resumeDemo(Demo.open(new byte[]{109,2,1,1,0,0,0,0,0,1,0,0,0, 0,0,0,save, 0,0,0,0}));
        game.tic();
        game.tic();
        assertArrayEquals(original, store.files.get(slot));
    }

    private static Game start(Doom doom) {
        doom.game.mode = Defs.SHAREWARE;
        doom.ui = silent(Ui.class);
        doom.renderer = silent(Renderer.class);
        doom.sound = silent(Sound.class);
        doom.materials = silent(Materials.class);
        doom.actors = new Play(doom);
        MapSpecials specials = new MapSpecials(doom);
        doom.specials = specials;
        Game game = new Game(doom, specials, 1);
        doom.control = game;
        game.newGame(2, 1, 1);
        game.tic();
        return game;
    }
}
