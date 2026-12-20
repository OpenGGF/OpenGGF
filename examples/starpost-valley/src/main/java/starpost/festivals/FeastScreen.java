package starpost.festivals;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import java.util.ArrayList;
import java.util.List;
import starpost.core.Game;
import starpost.core.Item;
import starpost.people.Bodies;
import starpost.people.People;
import starpost.ui.Text;
import starpost.scene.TownBackdrop;

/**
 * The Star Light Feast in the plaza at evening: Star Light Zone's night city over the valley (its
 * level kit's own backdrop) and Star Light's music, everyone round Clementine's long table, then
 * the secret gifts. The secret friend named by letter on Winter 18 steps up for the farmer's gift
 * (chosen from the monitors; their taste counts three times over), someone else brings the farmer
 * a present, and the feast ends under fireworks made of Sonic 3 &amp; Knuckles' ring sparkles.
 */
final class FeastScreen extends FestivalScreen {
    private static final int S1_SLZ = 0x84;           // bgm_SLZ

    private final List<String> guests = new ArrayList<>();
    private String friend;
    private String giver;
    private Item gift;
    private int phase;
    private int phaseAt;
    private boolean asked;
    private final List<float[]> sparks = new ArrayList<>();
    private String stepping;     // who has stepped up from the table
    private float stepX;

    FeastScreen(FestivalSystem sys, Festival festival) {
        super(sys, festival);
    }

    @Override
    void begin() {
        int ax = sys.anchorX(festival);
        holdTown(ax - 10);
        offstage(true);
        play.valley().sky = sys.art.starLight();
        guests.addAll(crowd());
        friend = festivals.secretFriend(shell.game);
        giver = festivals.secretGiver(shell.game);
        if (friend != null && !guests.contains(friend)) {
            friend = null;
        }
        shell.music.want("s1", S1_SLZ);
    }

    private int ax() {
        return sys.anchorX(festival);
    }

    @Override
    void step() {
        freezeInput();
        play.update(shell);
        int since = t - phaseAt;
        switch (phase) {
            case 0 -> {
                if (since == 1) {
                    captionKey(Festivals.host(festival, shell.game), "fest.feast.welcome",
                            "item:chili_dog", "heart", "gift", "!");
                }
                if (since > 170) {
                    next(friend == null ? 3 : 1);
                    if (friend == null) {
                        captionKey(null, "fest.feast.no_secret");
                    }
                }
            }
            case 1 -> {
                stepping = friend;
                stepX = Math.min(stepX + 1.2f, 60);
                if (since == 1) {
                    stepX = 0;
                }
                if (since > 60 && !asked) {
                    asked = true;
                    chooseGift();
                }
            }
            case 2 -> {
                if (since > 200) {
                    next(3);
                }
            }
            case 3 -> {
                stepping = giver;
                if (since == 1) {
                    stepX = 0;
                }
                stepX = Math.min(stepX + 1.2f, 60);
                if (since == 70 && giver != null) {
                    captionKey(giver, "fest.feast.giver",
                            java.util.Map.of("farmer", starpost.core.Msg.farmerName(shell.messages(), shell.game.farmer)), "",
                            "gift", "farmer", "heart", "sparkle");
                }
                if (since > (giver == null ? 30 : 230)) {
                    stepping = null;
                    next(4);
                }
            }
            case 4 -> {
                if (since % 14 == 0) {
                    sparks.add(burst());
                    shell.sfx(starpost.scene.Sfx.EXPLODE);
                }
                if (since > 260) {
                    next(5);
                    end();
                }
            }
            default -> {
            }
        }
        sparks.removeIf(s -> t - s[2] > 40);
    }

    /**
     * A firework in the night above the letterbox's edge: the plaza's sky is only a strip under the
     * bunting, full of signs, so the bursts open in the dark band at the top of the screen.
     */
    private float[] burst() {
        return new float[] {24 + Board.mix(t, 1) % 352, 12 + Board.mix(t, 2) % 5, t};
    }

    private void next(int p) {
        phase = p;
        phaseAt = t;
    }

    private void chooseGift() {
        Game game = shell.game;
        var m = shell.messages();
        List<String> labels = new ArrayList<>();
        List<Item> icons = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < game.inventory.size(); i++) {
            String id = game.inventory.id(i);
            if (id != null && !ids.contains(id) && People.giftable(game.item(id))) {
                ids.add(id);
                labels.add(starpost.core.Msg.itemName(m, game.item(id)));
                icons.add(game.item(id));
            }
        }
        String name = BoardScreen.name(shell, friend);
        if (ids.isEmpty()) {
            captionKey(friend, "fest.feast.no_gift_held", "gift", "no", "heart");
            next(2);
            return;
        }
        shell.push(new Choose(shell.t("fest.feast.gift_title", java.util.Map.of("name", name)), labels, icons, i -> {
            gift = i >= 0 && i < ids.size() ? game.item(ids.get(i)) : null;
            react();
        }));
    }

    private void react() {
        People people = people();
        next(2);
        if (gift == null || people == null) {
            captionKey(friend, "fest.feast.no_gift_picked", "heart");
            return;
        }
        var taste = people.cast.get(friend).taste(gift);
        String itemName = starpost.core.Msg.itemName(shell.messages(), gift);
        String key = switch (taste) {
            case LOVE -> "fest.feast.react.love";
            case LIKE -> "fest.feast.react.like";
            case NEUTRAL -> "fest.feast.react.neutral";
            default -> "fest.feast.react.dislike";
        };
        captionKey(friend, key, java.util.Map.of("item", itemName), "",
                "gift", "item:" + gift.id(), taste == starpost.people.Taste.LOVE ? "heart"
                        : taste == starpost.people.Taste.HATE || taste == starpost.people.Taste.DISLIKE ? "sad" : "sparkle");
    }

    private void end() {
        Game game = shell.game;
        var m = shell.messages();
        List<String> lines = new ArrayList<>();
        if (friend != null) {
            String who = BoardScreen.name(shell, friend);
            lines.add(gift == null
                    ? shell.t("fest.feast.res.no_gift", java.util.Map.of("name", who))
                    : shell.t("fest.feast.res.gift", java.util.Map.of("name", who, "item", starpost.core.Msg.itemName(m, gift))));
        }
        lines.addAll(Feast.reward(game, festivals, friend, gift, giver, m));
        lines.add(shell.t("fest.feast.res.ate"));
        finish(shell.t("fest.feast.headline"), lines);
    }

    @Override
    void restore() {
        super.restore();
        offstage(false);
        play.valley().sky = null;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    void paint(SceneCanvas canvas) {
        play.draw(shell, canvas);
        TownBackdrop view = play.valley();
        int cx = Math.round(view.cameraX()), cy = Math.round(view.cameraY());
        int ax = ax();
        // Guests along the plaza and behind Clementine's long table (drawn again over them).
        float farmerX = view.pose.x;
        for (int i = 0; i < guests.size(); i++) {
            String id = guests.get(i);
            float seat = seat(i, ax, farmerX);
            float gx = id.equals(stepping) ? seat + (farmerX + 34 - seat) * Math.min(1f, stepX / 60f) : seat;
            int pose = id.equals(stepping) ? (stepX < 60 ? Bodies.WALK : Bodies.HAPPY)
                    : phase == 4 ? Bodies.LOOK_UP : Bodies.IDLE;
            drawVillager(canvas, id, gx - cx, sys.floor(Math.round(gx)) - cy, pose, gx > farmerX, 0, SceneDraw.plain());
        }
        drawTable(canvas, ax, cx, cy);
    }

    /** A guest's place: either side of the farmer, the far ones behind the table. */
    private static float seat(int i, int ax, float farmerX) {
        float x = ax - 150 + i * 28;
        return Math.abs(x - farmerX) < 22 ? x + 44 : x;
    }

    /** Clementine's long table over the guests behind it: planks on legs, laid with food. */
    private void drawTable(SceneCanvas canvas, int ax, int cx, int cy) {
        int x0 = ax + 40, x1 = ax + 170, floor = sys.floor(ax + 100), top = floor - 18;
        canvas.fill(x0 - cx, top - cy, x1 - x0, 5, 0xFFB66D24);
        canvas.fill(x0 - cx, top + 5 - cy, x1 - x0, 2, 0xFF6D2400);
        canvas.fill(x0 - cx, top + 7 - cy, x1 - x0, floor - top - 7, 0xFF924900);
        String[] food = {"chili_dog", "loop_pie", "radish_soup", "chili_dog", "loop_pie", "radish_soup", "robo_cola"};
        for (int i = 0; i < food.length; i++) {
            if (shell.catalog.hasItem(food[i]) && (phase < 4 || (i + t / 30) % 3 != 0)) {
                shell.art.icons.draw(canvas, shell.catalog.item(food[i]), x0 + 4 + i * 18 - cx, top - 13 - cy,
                        SceneDraw.plain());
            }
        }
    }

    @Override
    void paintOver(SceneCanvas canvas) {
        if (phase >= 4) {
            // The fireworks: ring sparkles bursting in a circle, in the dark over the plaza.
            for (float[] s : sparks) {
                float age = t - s[2];
                float r = Math.min(12, age * 0.5f);
                int frame = 4 + (int) Math.min(3, age / 10);
                for (int k = 0; k < 8; k++) {
                    double a = Math.PI * 2 * k / 8;
                    canvas.draw(shell.art.ring.frame(frame), s[0] + (float) Math.cos(a) * r,
                            s[1] + (float) Math.sin(a) * r * 0.8f, SceneDraw.plain());
                }
            }
            return;
        }
        Text.shadow(canvas, shell.t("fest.star_light_feast.name"), 16, 10, Text.YELLOW);
        if (friend != null) {
            Text.right(canvas, shell.t("fest.feast.hud_friend", java.util.Map.of("name", BoardScreen.name(shell, friend))),
                    canvas.width() - 10, 10, Text.WHITE);
        }
    }
}
