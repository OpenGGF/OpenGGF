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
    private static final int HOLD = 90;
    /** Where the stock card's name and ZONE end, and their tops, on the 320-pixel screen. */
    private static final int NAME_RIGHT = 286;
    private static final int NAME_TOP = 84;
    private static final int ZONE_TOP = 116;

    private final BattleArena arena;
    private final List<HeroId> cast;
    private final String game;
    private final SceneSpriteSet card;
    /** For areas from Sonic 1 and 2: the zone's name set in the act cards' letters. */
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
        if (rom != null && field.zone().game.equals("s3k") && rom.hasTitleCard(field.zone().zone, field.zone().act)) {
            card = rom.titleCard(field.zone().zone, field.zone().act);
        } else {
            // Sonic 1 and 2 areas get the same card: the stock red banner with their name set
            // in the act cards' own letters.
            SceneRomArt s3k = game.art.rom("s3k");
            String name = field.zone().label.toUpperCase(java.util.Locale.ROOT);
            if (s3k != null && s3k.hasTitleCard(0, 0) && game.lettering.titleFits(name + "ZONE")) {
                card = s3k.titleCard(0, 0);
                composed = name;
            }
        }
        return new VistaScreen(arena, cast, field.zone().game, card, composed, game.lettering);
    }

    public boolean hasCard() { return card != null; }

    /** Runs {@code next} once the card has gone (at once when there is none). */
    public void then(Runnable next) { this.then = next; }

    @Override
    public String name() { return "VISTA"; }

    private int cardLength() { return 28 + HOLD + exitTick(3) + 22; }

    @Override
    public void update(Game game) {
        ticks++;
        if (started || then == null) return;
        if (card == null ? ticks >= 20 : ticks >= cardLength()) {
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
    }

    private void drawCard(SceneCanvas c) {
        int offset = (c.width() - 320) / 2;
        long exit = ticks - (28 + HOLD);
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
            if (composedName == null) {
                c.draw(card.frame(i), (float) (px + offset), (float) py, SceneDraw.plain());
            } else if (i == 0) {
                c.draw(card.frame(0), (float) (px + offset), (float) py, SceneDraw.plain());
            } else if (i < 3) {
                // Right-aligned like the stock name and ZONE, riding their objects' slide.
                String text = i == 1 ? composedName : "ZONE";
                int right = (int) Math.round(px - p[2]) + offset + NAME_RIGHT;
                lettering.title(c, text, right - lettering.titleWidth(text), i == 1 ? NAME_TOP : ZONE_TOP);
            }
        }
    }
}
