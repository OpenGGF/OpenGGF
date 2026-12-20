package threeislands.screen;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.List;
import threeislands.Game;
import threeislands.art.Heroes;
import threeislands.core.HeroId;
import threeislands.field.BattleArena;

/**
 * An area's arrival, staged side-on on the act itself: the cast stands on the act's floor in
 * front of its native background while the area's story plays. Sonic 3 &amp; Knuckles areas
 * first run the act's own title card (the ROM's four card objects, moved as the ROM moves them).
 */
public final class VistaScreen implements Screen {
    /** Card objects' start and resting positions on the 320-pixel screen, as SceneRomArt.titleCard documents. */
    private static int[] card(int element) {
        return switch (element) {
            case 0 -> new int[] {96, -112, 96, 64};
            case 1 -> new int[] {480, 96, 160, 96};
            case 2 -> new int[] {636, 128, 252, 128};
            default -> new int[] {708, 160, 260, 160};
        };
    }

    /** Exit counter value at which each card object starts to leave: 1, 3, 5, 7. */
    private static int exitTick(int element) { return element * 2 + 1; }
    private static final int SLIDE_IN = 28;
    private static final int HOLD = 36;

    private final BattleArena arena;
    private final List<HeroId> cast;
    private final String game;
    private final SceneSpriteSet card;
    /** For Sonic 2 areas: the zone's name, set in Sonic 2's own title-card letters (no S3K banner). */
    private final String composedName;
    private final threeislands.view.Lettering lettering;
    private Runnable then;
    private long ticks;
    private boolean started;

    private VistaScreen(BattleArena arena, List<HeroId> cast, String game, SceneSpriteSet card, String composedName,
            threeislands.view.Lettering lettering) {
        this.arena = arena;
        this.cast = List.copyOf(cast);
        this.game = game;
        this.card = card;
        this.composedName = composedName;
        this.lettering = lettering;
    }

    /** The vista for {@code field}'s area, or null when its act has no stretch to stand on. */
    public static VistaScreen create(Game game, FieldScreen field, List<HeroId> cast) {
        if (field.field().dungeon != null || field.stage() == null) return null;
        SceneRomArt rom = game.art.rom(field.zone().game);
        BattleArena arena = BattleArena.create(field.stage(), rom, 0.1, 400);
        if (arena == null) return null;
        SceneSpriteSet card = null;
        String composed = null;
        String name = field.zone().label.toUpperCase(java.util.Locale.ROOT);
        if (rom != null && field.zone().game.equals("s3k") && rom.hasTitleCard(field.zone().zone, field.zone().act)) {
            card = rom.titleCard(field.zone().zone, field.zone().act);
        } else if (field.zone().game.equals("s2") && game.lettering.s2TitleFits(name + "ZONE")) {
            // A Sonic 2 area announces itself in Sonic 2's own title-card letters; a Sonic 1 area,
            // whose letters the engine cannot supply yet, has no card at all.
            composed = name;
        }
        return new VistaScreen(arena, cast, field.zone().game, card, composed, game.lettering);
    }

    public boolean hasCard() { return card != null || composedName != null; }

    /** Runs {@code next} once the card has gone (at once when there is none). */
    public void then(Runnable next) { this.then = next; }

    @Override
    public String name() { return "VISTA"; }

    private int cardLength() { return SLIDE_IN + HOLD + exitTick(3) + 20; }

    @Override
    public void update(Game game) {
        ticks++;
        if (started || then == null) return;
        boolean skip = hasCard() && ticks >= SLIDE_IN && (game.controls.accept() || game.controls.menu());
        if (skip || (!hasCard() ? ticks >= 4 : ticks >= cardLength())) {
            started = true;
            then.run();
        }
    }

    @Override
    public void draw(Game game, SceneCanvas c) {
        arena.draw(c, ticks, 0);
        int x = c.width() / 2 + 20;
        for (HeroId hero : cast) {
            game.heroes.draw(c, game.heroes.gameFor(this.game, hero), hero, Heroes.IDLE, x,
                    arena.floorAt(x), false, ticks, SceneDraw.plain(), -1);
            x -= 34;
        }
        if (card != null) drawCard(c);
        else if (composedName != null) drawSonic2Name(c);
    }

    /**
     * NAME and ZONE in Sonic 2's title-card letters, right-aligned and sliding in from the right
     * on the stock card's beats (16 pixels a frame in, 32 out, ZONE two frames behind).
     */
    private void drawSonic2Name(SceneCanvas c) {
        int right = c.width() / 2 + 126;
        long exit = ticks - (SLIDE_IN + HOLD);
        for (int i = 0; i < 2; i++) {
            String text = i == 0 ? composedName : "ZONE";
            long in = Math.max(0, ticks - i * 2);
            double px = Math.max(0, 320 - 16 * in);
            if (exit >= exitTick(i + 1)) px = 32 * (exit - exitTick(i + 1));
            int top = i == 0 ? 72 : 72 + lettering.s2TitleHeight() + 4;
            lettering.s2Title(c, text, (int) (right + px) - lettering.s2TitleWidth(text), top);
        }
    }

    private void drawCard(SceneCanvas c) {
        int offset = (c.width() - 320) / 2;
        long exit = ticks - (SLIDE_IN + HOLD);
        for (int i = 0; i < 4 && i < card.frameCount(); i++) {
            int[] p = card(i);
            double px = p[0], py = p[1];
            if (i == 0) py = Math.min(p[3], p[1] + 16 * ticks);
            else px = Math.max(p[2], p[0] - 16 * ticks);
            if (exit >= exitTick(i)) {
                long out = exit - exitTick(i);
                if (i == 0) py = p[3] - 32 * out;
                else px = p[2] + 32 * out;
            }
            c.draw(card.frame(i), (float) (px + offset), (float) py, SceneDraw.plain());
        }
    }
}
