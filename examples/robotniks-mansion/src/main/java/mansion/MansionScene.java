package mansion;

import com.openggf.mods.scene.ModScene;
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
    private MenuLayout layout;
    private Soundtrack music;

    MansionScene(Art.Source source) { this.source = source; }

    @Override public void enter(SceneContext ctx) {
        house = new House(ctx.storage());
        music = new Soundtrack();
        controls.sample(ctx, true);
        Art art = new Art(ctx.art(), source);
        room = new RoomView(art, house);
        menus = new Pages(art, house, room);
        text = new Lettering(ctx.messages(), controls.action, controls.back);
        music.update(house, ctx.audio());
    }

    @Override public void update(SceneContext ctx) {
        if (controls.sample(ctx, !house.playing()) || !text.language.equals(ctx.messages().languageTag()))
            text = new Lettering(ctx.messages(), controls.action, controls.back);
        var mouse = ctx.mouse();
        if (!house.playing() && controls.pressed == 0 && mouse.inside() && mouse.leftPressed())
            house.tap(layout(ctx.width()), mouse.x(), mouse.y());
        else house.step(controls.held, controls.pressed, controls.repeated);
        if (house.page == House.Page.LEAVE) {
            ctx.exitToMasterTitle();
            return;
        }
        music.update(house, ctx.audio());
        if (house.sound != 0) ctx.audio().playSfx(house.sound);
    }

    @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
        room.touch = controls.touch;
        if (house.playing()) room.draw(canvas, text, ctx.hudEdgeAnchored(), true);
        else menus.draw(canvas, text, ctx.hudEdgeAnchored(), layout(canvas.width()));
    }

    private MenuLayout layout(int width) {
        if (layout == null || layout.width != width || layout.touch != controls.touch)
            layout = new MenuLayout(width, controls.touch);
        return layout;
    }

    @Override public void focusLost(SceneContext ctx) {
        if (house.playing()) house.step(0, START, 0);
    }

    @Override public void exit(SceneContext ctx) {
        if (house != null && house.slot.pending()) house.slot.retry();
        if (music != null) music.stop(ctx.audio());
    }
}
