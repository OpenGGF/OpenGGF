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
    // Use the cartridge’s stage and battle slots. The audio manifest
    // binds them to redacted portable scores in the current mod session.
    private static final int EXPLORE = 18, TUG = 24, BOSS = 25, LAB = 47, SUPPER = 50;
    private int track = -1, volume = -1;

    MansionScene(Art.Source source) { this.source = source; }

    @Override public void enter(SceneContext ctx) {
        house = new House(ctx.storage());
        controls.sample(ctx, true);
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
        mix(ctx.audio());
        if (house.sound != 0) ctx.audio().playSfx(house.sound);
    }

    @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
        room.touch = controls.touch;
        if (house.playing()) room.draw(canvas, text, ctx.hudEdgeAnchored(), true);
        else menus.draw(canvas, text, ctx.hudEdgeAnchored());
    }

    private void mix(SceneAudio audio) {
        Tug t = house.tug;
        boolean fighting = switch (t.phase) {
            case HIDDEN, PEEK, CAUGHT, ESCAPED -> false;
            case POP -> t.age < 34;
            default -> true;
        };
        // Keep a phrase running under the book, map and dialogue. A new
        // tune starts only with a change in the action or location.
        int next = switch (house.page) {
            case TITLE, REPLACE, LEAVE -> EXPLORE;
            case LAB -> LAB;
            case PHOTO, RESULTS -> SUPPER;
            case ENCORE, ROOM -> {
                if (fighting) yield t.guest.pulls == 4 ? BOSS : TUG;
                if (house.page == House.Page.ROOM && (house.lit() || t.phase == Tug.Phase.POP
                        && house.journal.step + 1 == house.place().end))
                    yield house.place() == Room.TOWER ? SUPPER : LAB;
                yield EXPLORE;
            }
            case STORY -> house.journal.finished() ? SUPPER : house.journal.inLab() ? LAB : track;
            default -> track;
        };
        int level = switch (house.page) {
            case ROOM, ENCORE -> t.phase == Tug.Phase.PEEK ? 48
                    : t.phase == Tug.Phase.POP && fighting ? 94 - (t.age / 6) * 16 : 94;
            case PAUSE, STORY, HOW, BOOK, MAP -> 65;
            default -> 92;
        };
        if (next != track) {
            track = next;
            audio.playMusic(track);
            volume = -1;
        }
        if (level != volume) audio.setMusicVolumePercent(volume = level);
    }

    @Override public void focusLost(SceneContext ctx) {
        if (house.playing()) house.step(0, START, 0);
    }

    @Override public void exit(SceneContext ctx) {
        if (house != null && house.slot.pending()) house.slot.retry();
        ctx.audio().setMusicVolumePercent(100);
        ctx.audio().stopMusic();
    }
}
