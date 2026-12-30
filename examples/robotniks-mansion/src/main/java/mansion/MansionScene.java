package mansion;

import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneAudio;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import static com.openggf.mods.scene.SceneButtons.START;

/** Owns one visit, including prompts, settings-sensitive HUD placement and driver audio. */
final class MansionScene implements ModScene {
    private final Art.Source source;
    private final Controls controls = new Controls();
    private House house;
    private Lettering text;
    private RoomView room;
    private Pages menus;
    private int track = -1, tempo = -1, volume = -1;

    MansionScene(Art.Source source) { this.source = source; }

    @Override public void enter(SceneContext ctx) {
        house = new House(ctx.storage());
        controls.labels(ctx);
        Art art = new Art(ctx.art(), source);
        room = new RoomView(art, house);
        menus = new Pages(art, house, room);
        text = new Lettering(ctx.messages(), controls.action, controls.back);
        mix(ctx.audio());
    }

    @Override public void update(SceneContext ctx) {
        if (controls.sample(ctx, !house.playing()) || !text.language.equals(ctx.messages().languageTag()))
            text = new Lettering(ctx.messages(), controls.action, controls.back);
        house.step(controls.held, controls.pressed, controls.repeated);
        if (house.page == House.Page.LEAVE) {
            ctx.exitToMasterTitle();
            return;
        }
        if (house.sound != 0) ctx.audio().playSfx(house.sound);
        mix(ctx.audio());
    }

    @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
        room.touch = controls.touch;
        if (house.playing()) room.draw(canvas, text, ctx.hudEdgeAnchored(), true);
        else menus.draw(canvas, text, ctx.hudEdgeAnchored());
    }

    private void mix(SceneAudio audio) {
        // Driver requests only. The player's current cartridge provides every sound.
        int next = switch (house.page) {
            case TITLE, REPLACE, LEAVE -> 0x24;
            case RESULTS -> 0x29;
            case ENCORE -> 0x12;
            case ROOM, STORY, LAB -> house.journal.inLab ? 0x2f
                    : house.journal.room == Room.DINING && !house.lit() ? 0x18 : 0x12;
            default -> track;
        };
        int rate = next == 0x12 ? house.lit() ? 100 : 86 : 100;
        int level = switch (house.page) {
            case ROOM, ENCORE -> house.tug.phase == Tug.Phase.PEEK ? 32 : house.lit() ? 82 : 65;
            case PAUSE, STORY, HOW, BOOK, MAP -> 46;
            default -> 78;
        };
        if (next != track) {
            track = next;
            audio.playMusic(track);
            tempo = volume = -1;
        }
        if (rate != tempo) audio.setMusicTempoPercent(tempo = rate);
        if (level != volume) audio.setMusicVolumePercent(volume = level);
    }

    @Override public void focusLost(SceneContext ctx) {
        if (house.playing()) house.step(0, START, 0);
    }

    @Override public void exit(SceneContext ctx) {
        if (house != null && house.slot.pending()) house.slot.retry();
        ctx.audio().setMusicTempoPercent(100);
        ctx.audio().setMusicVolumePercent(100);
        ctx.audio().stopMusic();
    }
}
