// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import willitrun.Doom;
import willitrun.api.Event;
import willitrun.api.GameControl;
import willitrun.api.Materials;
import willitrun.api.Renderer;
import willitrun.api.Sound;
import willitrun.api.Video;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.game.Runs;
import willitrun.world.Defs;

/**
 * Works every menu with a D-pad, accept and back, looking only at what is drawn: it moves the skull to the item it
 * wants. The WAD has empty lumps, so no game data is needed.
 */
class PadMenuTest {
    private static final int ACCEPT = Event.ENTER, BACK = Event.BACKSPACE;

    private record Drawn(String lump, int x, int y) { }

    private final Screen screen = new Screen(400, 224);
    private final List<Drawn> drawn = new ArrayList<>();
    /** What the menus asked the game to do. */
    private final List<String> asked = new ArrayList<>();
    private String[] saved = new String[6];
    private Doom doom;

    private void start(int mode) {
        String[] maps = switch (mode) {
            case Defs.SHAREWARE -> new String[] {"E1M1"};
            case Defs.REGISTERED -> new String[] {"E1M1", "E2M1", "E3M1"};
            case Defs.RETAIL -> new String[] {"E1M1", "E2M1", "E3M1", "E4M1"};
            default -> new String[] {"MAP01"};
        };
        doom = new Doom(wad(maps), Runs.resource("tables.bin"), Runs.resource("info.bin"), new Runs.MemoryStore());
        doom.game.mode = mode;
        doom.game.playerInGame[0] = true;
        doom.game.episode = doom.game.map = 1;
        doom.game.state = Defs.GS_DEMOSCREEN;
        doom.sound = stub(Sound.class);
        doom.renderer = stub(Renderer.class);
        doom.materials = stub(Materials.class);
        doom.video = stub(Video.class);
        doom.control = stub(GameControl.class);
        doom.ui = new Front(doom);
        tic();
    }

    private void playing() {
        doom.game.userGame = true;
        doom.game.state = Defs.GS_LEVEL;
        tic();
        while (doom.ui.wiping()) tic();
    }

    @ParameterizedTest
    @ValueSource(ints = {Defs.SHAREWARE, Defs.REGISTERED, Defs.RETAIL, Defs.COMMERCIAL})
    void everyEpisodeAndSkillStarts(int mode) {
        start(mode);
        int episodes = mode == Defs.RETAIL ? 4 : mode == Defs.REGISTERED ? 3 : 1;
        String[] skills = {"M_JKILL", "M_ROUGH", "M_HURT", "M_ULTRA", "M_NMARE"};
        for (int episode = 1; episode <= episodes; episode++) {
            for (int skill = 0; skill < 5; skill++) {
                press(ACCEPT);
                choose("M_NGAME");
                if (mode != Defs.COMMERCIAL) choose("M_EPI" + episode);
                choose(skills[skill]);
                if (skill == 4) answer(true);
                assertAsked("newGame " + skill + " " + episode + " 1");
            }
        }
        if (mode == Defs.SHAREWARE) {
            press(ACCEPT);
            choose("M_NGAME");
            choose("M_EPI2");
            assertTrue(text().contains("OK"), text());
            press(ACCEPT);
            assertAsked();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {Defs.SHAREWARE, Defs.COMMERCIAL})
    void optionsAreAllReachable(int mode) {
        start(mode);
        press(ACCEPT);
        choose("M_OPTION");
        boolean messages = doom.options.messages, run = doom.options.alwaysRun, smooth = doom.options.smooth;
        choose("M_MESSG");
        chooseText("ALWAYSRUN:");
        chooseText("SMOOTHMOTION:");
        assertEquals(List.of(!messages, !run, !smooth),
                List.of(doom.options.messages, doom.options.alwaysRun, doom.options.smooth));
        slide("M_SCRNSZ", Event.LEFT);
        assertEquals(3, doom.options.screenBlocks);
        slide("M_SCRNSZ", Event.RIGHT);
        assertEquals(11, doom.options.screenBlocks);
        choose("M_SVOL");
        slide("M_SFXVOL", Event.LEFT);
        slide("M_MUSVOL", Event.RIGHT);
        assertEquals(List.of(0, 15), List.of(doom.options.sfxVolume, doom.options.musicVolume));
        press(BACK);
        assertTrue(shows("M_OPTTTL"));
        press(BACK);
        assertTrue(shows("M_DOOM"));
        press(BACK);
        assertFalse(doom.game.menuActive);
    }

    @ParameterizedTest
    @ValueSource(ints = {Defs.RETAIL, Defs.COMMERCIAL})
    void savesWithoutTypingThenLoads(int mode) {
        start(mode);
        press(ACCEPT);
        choose("M_SAVEG");
        assertTrue(text().contains("OK"), "says why there is nothing to save: " + text());
        press(BACK);
        playing();
        open();
        choose("M_SAVEG");
        press(Event.DOWN);
        press(ACCEPT);
        press(BACK);
        press(BACK);
        assertAsked();
        press(ACCEPT);
        press(ACCEPT);
        String name = mode == Defs.COMMERCIAL ? "LEVEL 1: ENTRYWAY" : "E1M1: HANGAR";
        assertAsked("saveGame 1 " + name);
        open();
        choose("M_LOADG");
        press(ACCEPT);
        assertAsked();
        press(Event.DOWN);
        press(ACCEPT);
        assertAsked("loadGame 1");
    }

    @ParameterizedTest
    @ValueSource(ints = {Defs.RETAIL, Defs.COMMERCIAL})
    void endGameReadThisAndQuitAskFirst(int mode) {
        start(mode);
        playing();
        open();
        choose("M_OPTION");
        choose("M_ENDGAM");
        answer(false);
        assertAsked();
        open();
        choose("M_OPTION");
        choose("M_ENDGAM");
        answer(true);
        assertAsked("endGame");
        if (mode == Defs.RETAIL) {
            open();
            choose("M_RDTHIS");
            assertTrue(shows("CREDIT"));
            press(BACK);
            press(BACK);
        }
        open();
        choose("M_QUITG");
        answer(false);
        for (int i = 0; i < 100; i++) tic();
        assertAsked();
        open();
        choose("M_QUITG");
        answer(true);
        for (int i = 0; i < 100; i++) tic();
        assertAsked("quit");
    }

    /** Whatever is pressed, back always leads out, and no text asks for a key. */
    @ParameterizedTest
    @ValueSource(ints = {Defs.SHAREWARE, Defs.REGISTERED, Defs.RETAIL, Defs.COMMERCIAL})
    void backAlwaysLeadsOut(int mode) {
        start(mode);
        Random random = new Random(mode);
        int[] pad = {Event.UP, Event.DOWN, Event.LEFT, Event.RIGHT, ACCEPT, ACCEPT, BACK};
        for (int i = 0; i < 20000; i++) {
            if (i == 10000) playing();
            if (!doom.game.menuActive) doom.ui.toggleMenu();
            press(pad[random.nextInt(pad.length)]);
            assertFalse(text().matches("(?i).*(PRESS|KEY|ESC|CTRL).*"), text());
            if (i % 50 != 0) continue;
            // The quit scream takes a second and a half.
            for (int t = 0; t < 60; t++) tic();
            for (int back = 0; back < 6 && doom.game.menuActive; back++) press(BACK);
            assertFalse(doom.game.menuActive, "stuck after " + i);
        }
    }

    // Pad

    private void open() {
        assertFalse(doom.game.menuActive);
        doom.ui.toggleMenu();
        tic();
    }

    /** What DoomApp does with a key: any one opens the menu while nobody plays. */
    private void press(int key) {
        if (!doom.ui.responder(Event.down(key, 0)) && !doom.game.menuActive) doom.ui.toggleMenu();
        doom.ui.responder(Event.up(key));
        tic();
    }

    private void tic() {
        doom.ui.menuTicker();
        drawn.clear();
        doom.ui.draw(screen, Fixed.FRACUNIT);
    }

    private void choose(String lump) {
        moveTo(lump);
        press(ACCEPT);
    }

    private void chooseText(String text) {
        for (int i = 0; i < 20 && !textAt(skull().y).equals(text); i++) press(Event.DOWN);
        assertEquals(text, textAt(skull().y));
        press(ACCEPT);
    }

    private void slide(String lump, int way) {
        moveTo(lump);
        for (int i = 0; i < 20; i++) press(way);
    }

    private void moveTo(String lump) {
        for (int i = 0; i < 20; i++) {
            Drawn skull = skull();
            // The skull is drawn 5 rows above its item.
            if (drawn.contains(new Drawn(lump, skull.x + 32, skull.y + 5))) return;
            press(Event.DOWN);
        }
        throw new AssertionError("The skull never reached " + lump + ": " + drawn);
    }

    private void answer(boolean yes) {
        assertTrue(text().endsWith("YESNO"), text());
        if (!yes) press(Event.RIGHT);
        press(ACCEPT);
    }

    // Eyes

    private Drawn skull() {
        return drawn.stream().filter(d -> d.lump.startsWith("M_SKULL")).findFirst().orElseThrow();
    }

    private boolean shows(String lump) { return drawn.stream().anyMatch(d -> d.lump.equals(lump)); }

    /** The small font's letters on screen, without spaces. */
    private String text() { return textAt(-1); }

    /** The same for the row an item's skull is on. */
    private String textAt(int skullY) {
        StringBuilder text = new StringBuilder();
        for (Drawn d : drawn)
            if (d.lump.startsWith("STCFN") && (skullY < 0 || d.y == skullY + 9)) text.append((char) Integer.parseInt(d.lump.substring(5)));
        return text.toString();
    }

    private void assertAsked(String... requests) {
        assertEquals(List.of(requests), asked);
        asked.clear();
    }

    // The rest of the game

    private Object answer(String method, Object[] args) {
        switch (method) {
            case "patch" -> drawn.add(new Drawn(doom.wad.name((int) args[3]), (int) args[1], (int) args[2]));
            case "saveDescriptions" -> { return saved; }
            case "newGame", "loadGame", "endGame", "quit", "saveGame" -> {
                StringBuilder request = new StringBuilder(method);
                if (args != null) for (Object arg : args) request.append(' ').append(arg);
                asked.add(request.toString());
                if (method.equals("saveGame")) saved[(int) args[0]] = (String) args[1];
            }
            default -> { }
        }
        return null;
    }

    private <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Object answer = answer(method.getName(), args);
            if (answer != null) return answer;
            return method.getReturnType() == boolean.class ? false : method.getReturnType() == int.class ? 4 : null;
        }));
    }

    private static byte[] wad(String... maps) {
        List<String> names = new ArrayList<>(List.of(maps));
        for (int c = '!'; c <= '_'; c++) names.add("STCFN0" + c);
        for (int i = 0; i < 10; i++) names.addAll(List.of("STTNUM" + i, "STYSNUM" + i, "STGNUM" + i, "WINUM" + i, "AMMNUM" + i));
        for (int i = 0; i < 6; i++) names.add("STKEYS" + i);
        for (int pain = 0; pain < 5; pain++) {
            for (int look = 0; look < 3; look++) names.add("STFST" + pain + look);
            names.addAll(List.of("STFTR" + pain + "0", "STFTL" + pain + "0", "STFOUCH" + pain, "STFEVL" + pain, "STFKILL" + pain));
        }
        names.addAll(List.of("STFGOD0", "STFDEAD0", "STBAR", "STARMS", "STTPRCNT", "TITLEPIC", "CREDIT", "M_DOOM", "M_SKULL1",
                "M_SKULL2", "M_NGAME", "M_OPTION", "M_LOADG", "M_SAVEG", "M_RDTHIS", "M_QUITG", "M_NEWG", "M_SKILL", "M_JKILL",
                "M_ROUGH", "M_HURT", "M_ULTRA", "M_NMARE", "M_EPISOD", "M_EPI1", "M_EPI2", "M_EPI3", "M_EPI4", "M_OPTTTL",
                "M_ENDGAM", "M_MESSG", "M_MSGON", "M_MSGOFF", "M_SCRNSZ", "M_SVOL", "M_SFXVOL", "M_MUSVOL"));
        ByteBuffer wad = ByteBuffer.allocate(12 + 16 * names.size()).order(ByteOrder.LITTLE_ENDIAN);
        wad.put("IWAD".getBytes(StandardCharsets.US_ASCII)).putInt(names.size()).putInt(12);
        for (String name : names)
            wad.putInt(12).putInt(0).put(java.util.Arrays.copyOf(name.getBytes(StandardCharsets.US_ASCII), 8));
        return wad.array();
    }
}
