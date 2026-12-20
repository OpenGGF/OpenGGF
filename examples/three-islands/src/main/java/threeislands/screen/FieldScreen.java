package threeislands.screen;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import threeislands.Game;
import threeislands.art.Heroes;
import threeislands.audio.Audio;
import threeislands.core.Hero;
import threeislands.core.HeroId;
import threeislands.core.Item;
import threeislands.core.Story;
import threeislands.core.TextRef;
import threeislands.core.Zone;
import threeislands.field.DungeonArt;
import threeislands.field.Field;
import threeislands.field.MechanismPuzzle;
import threeislands.field.Stage;
import threeislands.view.Lettering;
import threeislands.view.Ui;

/** Free exploration, visible encounters and deliberate conversations in a small connected area. */
public final class FieldScreen implements Screen {
    public static final int ANCHOR_X = 200, ANCHOR_Y = 120;
    private final Stage stage;
    private final Field field;
    private final Zone zone;
    private long ticks;
    private TextRef toast;
    private int toastTicks;
    private boolean entranceQueued;
    private int exitCooldown;
    private double cameraX, cameraY;
    private final DungeonArt dungeonArt;
    private final FieldScreen overworld;

    public FieldScreen(Game game, Stage stage, Field field) {
        this(game, stage, field, null, null);
    }

    public FieldScreen(Game game, Stage stage, Field field, DungeonArt dungeonArt, FieldScreen overworld) {
        this.stage = stage;
        this.field = field;
        this.dungeonArt = dungeonArt;
        this.overworld = overworld;
        zone = stage.zone;
        entranceQueued = field.dungeon != null || (game.progress.seen(zone.key + "-enter") && game.progress.seen(zone.island().key() + "-arrive"));
        field.restore(game.progress);
        camera(game);
    }
    public String name() { return field.dungeon == null ? "FIELD" : "DUNGEON"; }
    public Field field() { return field; }
    public Stage stage() { return stage; }
    public Zone zone() { return zone; }
    public FieldScreen overworld() { return overworld; }

    public void playMusic(Game game) {
        game.audio.music(zone.game, field.dungeon == null ? zone.music : field.dungeon.music(), zone.island().mapMusic);
    }

    public void update(Game game) {
        ticks++;
        game.progress.tick();
        playMusic(game);
        if (toastTicks > 0) toastTicks--;
        if (game.transitioning()) return;
        if (game.controls.menu()) { game.swap(new MenuScreen(game, this, false)); return; }
        int dx = game.controls.horizontal();
        if (exitCooldown > 0) exitCooldown--;
        if (field.dungeon != null && dx < 0 && field.atStart()) { game.leaveDungeon(this); return; }
        if (field.dungeon == null && exitCooldown == 0 && ((dx < 0 && field.atStart())
                || (dx > 0 && field.x() >= field.exitX() - (game.canTravelForward(zone) ? 0 : 18) && Math.abs(field.y() - 336) < 44))) {
            if (!game.travel(this, dx > 0)) {
                if (dx > 0) speak(game, "Sonic", TextRef.of("field.barrier_powered", "The barrier's still powered. I can't get through here yet."));
                else say(TextRef.of("field.trail_surf", "The trail disappears into the surf."));
                exitCooldown = 90;
            }
            return;
        }
        Field.Spot contact = field.step(dx, game.controls.vertical(), game.controls.holdRun(), ticks);
        camera(game);
        if (!entranceQueued && ticks > 8 && field.distance() > 12) {
            entranceQueued = true;
            game.fieldEntrance(this);
            return;
        }
        if (contact != null) { touch(game, contact); return; }
        if (game.controls.accept()) {
            Field.Spot nearby = field.nearby(ticks);
            if (nearby != null) touch(game, nearby);
        }
    }
    private void camera(Game game) {
        cameraX = Math.max(0, Math.min(field.width() - game.width(), field.x() - game.width() / 2.0));
        double entranceLook = 0;
        if (field.dungeon == null) {
            var door = field.entrance();
            double distance = Math.hypot(field.x() - door.homeX, field.y() - door.homeY);
            entranceLook = 56 * Math.max(0, 1 - distance / 192);
        }
        cameraY = Math.max(0, Math.min(field.height() - game.height(), field.y() - game.height() / 2.0 - 16 - entranceLook));
    }
    public int sx(double x) { return (int) Math.round(x - cameraX); }
    public int sy(double y) { return (int) Math.round(y - cameraY); }

    public double worldX(int screenX) { return screenX + cameraX; }
    public double worldY(int screenY) { return screenY + cameraY; }

    private void touch(Game game, Field.Spot spot) {
        switch (spot.kind) {
            case MECHANISM -> {
                String response = field.mechanism(game.progress, spot, game.messages);
                game.audio.sfx(Audio.SFX_STARPOST);
                game.save();
                game.swap(new StoryScreen(game, List.of(new Story.Line(null, response)), this, () -> game.swap(this)));
            }
            case CLUE -> {
                if (spot.id.equals("route-note") || spot.id.equals("dungeon-note")) {
                    field.complete(game.progress, spot);
                    game.save();
                    game.swap(new StoryScreen(game, List.of(new Story.Line(null, field.puzzle.instructions(game.messages))), this, () -> game.swap(this)));
                    return;
                }
                game.replayStory(zone.key + "-" + spot.id, this, () -> {
                    if (!spot.done && spot.id.equals("orchard-letter")) game.progress.addItem(Item.ONE_UP, 1);
                    field.complete(game.progress, spot);
                    game.save();
                    game.swap(this);
                });
            }
            case DUNGEON -> game.enterDungeon(this);
            case GUARDIAN -> game.battle(this, spot, spot.group);
            case RELIC -> {
                if (!field.relicReady()) {
                    say(TextRef.of("field.relic_locked", "The inner chamber needs its sentries defeated and its mechanisms restored."));
                    return;
                }
                game.replayStory(zone.key + "-memory", this, () -> {
                    game.completeDungeon(this, spot);
                    say(TextRef.of("field.party_breathe", "The party catches its breath."));
                });
            }
            case MERCHANT -> game.swap(new ShopScreen(game, this));
            case CHEST -> {
                if (spot.done || game.progress.owns(spot.gear)) {
                    field.complete(game.progress, spot);
                    say(TextRef.of("field.monitor_empty", "The monitor is empty."));
                    return;
                }
                field.complete(game.progress, spot);
                game.progress.addGear(spot.gear);
                game.audio.sfx(Audio.SFX_BREAK);
                game.save();
                game.playStory("gear-tutorial", this, () -> game.swap(this));
                say(TextRef.of("field.found_gear",
                        Map.of("gear", spot.gear.label(game.messages), "desc", spot.gear.description(game.messages)),
                        "Found the " + spot.gear.label + "! " + spot.gear.description + " Equip it from the menu."));
            }
            case ANIMAL -> {
                if (spot.done) return;
                field.complete(game.progress, spot);
                game.progress.addRings(50);
                game.audio.sfx(Audio.SFX_RING);
                game.save();
                int count = game.progress.rescued();
                Runnable home = () -> {
                    threeislands.core.Gear gift = threeislands.core.Progress.rescueGift(count);
                    if (gift != null && game.progress.addGear(gift)) {
                        game.save();
                        game.replayStory("animals-" + count, this, () -> {
                            say(TextRef.of("field.rescue_gift",
                                    Map.of("gear", gift.label(game.messages), "desc", gift.description(game.messages)),
                                    "Received the " + gift.label + "! " + gift.description));
                            game.swap(this);
                        });
                    } else {
                        say(TextRef.of("field.rescue_animal",
                                Map.of("animal", Field.animalName(zone), "count", count),
                                Field.animalName(zone) + " heads for home. Animals rescued: " + count + "/10. +50 rings."));
                        game.swap(this);
                    }
                };
                game.replayStory(zone.key + "-animal", this, home);
            }
            case ENCOUNTER -> game.battle(this, spot, spot.group);
            case MONITOR -> {
                field.complete(game.progress, spot);
                game.progress.addItem(spot.item, 2);
                game.audio.sfx(Audio.SFX_BREAK);
                say(TextRef.of("field.found_items",
                        Map.of("count", 2, "item", spot.item.label(game.messages)),
                        "Found 2 " + spot.item.label + "!"));
            }
            case STARPOST -> {
                field.complete(game.progress, spot);
                game.progress.restAll();
                game.progress.setResume(zone, spot.id.equals("sanctuary") ? 2 : spot.id.equals("waypoint") ? 3 : 1);
                game.progress.setResumeDungeon(field.dungeon != null);
                boolean saved = game.save();
                game.audio.sfx(Audio.SFX_STARPOST);
                if (field.dungeon != null) {
                    say(saved ? TextRef.of("field.rest_saved_dungeon", "Party restored. Journey saved inside the dungeon.")
                            : TextRef.of("field.rest_save_failed", "Party restored. Could not save; progress kept in memory."));
                    return;
                }
                game.playStory(zone.key + "-camp", this, () -> {
                    boolean published = game.save();
                    say(published ? TextRef.of("field.rest_saved", "Party restored. Journey saved.")
                            : TextRef.of("field.rest_save_failed", "Party restored. Could not save; progress kept in memory."));
                    game.swap(this);
                });
            }
            case FRIEND -> {
                boolean helped = !spot.done;
                field.complete(game.progress, spot);
                if (helped) game.progress.addItem(Item.SUPER_RING, 2);
                game.save();
                Runnable returnToField = () -> {
                    if (helped) say(TextRef.of("field.friend_gift",
                            Map.of("count", 2, "item", Item.SUPER_RING.label(game.messages)),
                            "Received 2 Super Ring."));
                    game.swap(this);
                };
                boolean followUp = zone == Zone.GREEN_HILL ? game.progress.seen("ghz-rescue")
                        : game.progress.seen(zone.key + "-field-memory");
                game.replayStory(zone.key + (followUp ? "-friend-after" : "-friend"), this, returnToField);
            }
            case DISCOVERY -> {
                if (!field.relayReady()) {
                    game.replayStory(zone.key + "-relay-sealed", this, () -> game.swap(this));
                    return;
                }
                game.replayStory(zone.key + "-" + spot.id, this, () -> {
                    field.complete(game.progress, spot);
                    for (Hero hero : game.progress.party()) {
                        int target = zone.level + (field.discoveries() == 2 ? 1 : 0);
                        if (hero.level() < target) hero.setLevel(target);
                    }
                    game.progress.restAll();
                    game.progress.setResume(zone, spot.id.equals("signal") ? 2 : 1);
                    game.save();
                    say(TextRef.of("field.journal_updated", "Journal updated. The party is restored."));
                    game.swap(this);
                });
            }
            case ECHO -> {
                if (!field.echoAwake() || spot.done) return;
                game.replayStory(zone.key + "-echo", this, () -> game.battle(this, spot, spot.group));
            }
            case MIDBOSS -> {
                if (!field.anchorExposed()) { shielded(game); return; }
                game.battle(this, spot, spot.group, zone.key + "-mid");
            }
            case BOSS -> {
                if (!field.anchorExposed()) { shielded(game); return; }
                if (!field.bossReady()) {
                    speak(game, "Sonic", TextRef.of("field.midboss_covering", "That other machine's still covering it. I can't get close yet."));
                    return;
                }
                if (!game.chapterBossReady(zone)) {
                    say(TextRef.of("field.other_anchors", "The shield pulses in time with the island's other anchors."));
                    return;
                }
                game.battle(this, spot, spot.group, zone.key + "-boss");
            }
        }
    }
    private void speak(Game game, String speaker, TextRef ref) {
        game.swap(new StoryScreen(game, List.of(new Story.Line(speaker, ref)), this, () -> game.swap(this)));
    }
    private void shielded(Game game) {
        speak(game, "Sonic", TextRef.of("field.shield_blocks", "That light throws me back before I can touch it. Something else is feeding its shield."));
    }
    private void say(Game game, TextRef text) {
        toast = text;
        toastTicks = Ui.textHoldTicks(text == null ? "" : text.format(game.messages));
    }
    private void say(TextRef text) {
        toast = text;
        toastTicks = Ui.textHoldTicks(text == null ? "" : text.fallback());
    }
    public void afterBattle(Game game, Field.Spot spot, boolean won) {
        afterBattle(game, spot, won, this);
    }

    public void afterBattle(Game game, Field.Spot spot, boolean won, Screen stage) {
        if (won) {
            field.complete(game.progress, spot);
            if (field.dungeon != null) {
                game.progress.setResume(zone, 1);
                game.progress.setResumeDungeon(true);
                game.save();
                say(spot.kind == Field.Kind.GUARDIAN
                        ? TextRef.of("field.sentries_fall", "The sentries fall. The gate opens.")
                        : TextRef.of("field.recovered", "Caught your breath: recovered HP and EP."));
                game.swap(this);
                return;
            }
            if (spot.kind == Field.Kind.BOSS) { game.zoneCleared(zone, this, stage); return; }
            if (spot.kind == Field.Kind.ECHO) {
                game.progress.addGear(spot.gear);
                game.progress.addRings(300);
                game.progress.addItem(Item.ONE_UP, 1);
                game.save();
                game.replayStory("echo-clear", this, () -> {
                    say(TextRef.of("field.echo_prize",
                            Map.of("gear", spot.gear.label(game.messages), "desc", spot.gear.description(game.messages)),
                            "The echo leaves behind the " + spot.gear.label + "! " + spot.gear.description + " +300 rings, 1-Up."));
                    game.swap(this);
                });
                return;
            }
            say(TextRef.of("field.recovered", "Caught your breath: recovered HP and EP."));
        } else field.retreat(spot);
        game.swap(this);
    }

    public void draw(Game game, SceneCanvas c) {
        drawWorld(game, c, null, true);
        if (game.screen() == this) hud(game, c);
    }

    public void drawBattleground(Game game, SceneCanvas c) {
        terrain(game, c);
        if (dungeonArt == null) {
            for (int i = 0; i < stage.fieldArt.propCount(); i++) {
                if (visible(c, stage.fieldArt.propX(i), stage.fieldArt.propY(i))) stage.fieldArt.drawProp(c, i, cameraX, cameraY, game.ticks());
            }
        }
        c.fill(0, 0, c.width(), c.height(), 0x58000814);
        c.fill(0, 96, c.width(), 72, 0x18FFFFFF);
    }

    private void terrain(Game game, SceneCanvas c) {
        if (dungeonArt != null) dungeonArt.draw(c, field, cameraX, cameraY, game.ticks());
        else stage.fieldArt.draw(c, field, cameraX, cameraY, game.ticks());
    }

    public void drawWorld(Game game, SceneCanvas c, Field.Spot hidden, boolean showParty) {
        terrain(game, c);
        if (field.dungeon == null && field.sealed(field.exitX(), 336)) {
            int edge = sx(field.exitX() - 8);
            c.fill(edge, sy(88), 24, field.height() - 136, 0x604D60C0);
            for (int i = 0; i < 3; i++) {
                c.fill(edge + i * 6, sy(88), 2, field.height() - 136, 0xB0ACCFFF);
            }
        }
        if (field.dungeon != null) label(game, c, game.messages.text("field.exit_dungeon"), sx(54), sy(286), Ui.GOLD, false);
        if (hidden == null && field.dungeon == null) {
            Zone next = null;
            for (Zone candidate : Zone.values()) if (candidate.ordinal() > zone.ordinal() && game.art.has(candidate.game)) { next = candidate; break; }
            if (next != null) {
                String label = game.canTravelForward(zone)
                        ? game.messages.text("field.to_zone", Map.of("zone", next.label))
                        : game.messages.text("field.rift_sealed");
                label(game, c, label, sx(field.exitX()) - 54, sy(288), Ui.GOLD, true);
                if (next.island() != zone.island() && game.canTravelForward(zone)) {
                    SceneSpriteSet ring = game.art.sprites("s3k:ring");
                    if (ring != null) c.draw(ring.frame((int) (game.ticks() / 8 % 4)), sx(field.exitX()), sy(328), SceneDraw.plain().withScale(3));
                }
            }
        }
        if (showParty && field.dungeon != null && zone == Zone.GREEN_HILL && field.dungeonComplete()) {
            sprite(game, c, "s1:flicky", (int) (ticks / 8 % 2), sx(field.followerX(1)), sy(field.followerY(1)) - 8);
        }
        List<double[]> order = new ArrayList<>();
        for (int i = 0; i < field.spots.size(); i++) if (field.spots.get(i) != hidden) order.add(new double[] {field.spots.get(i).homeY, i});
        List<Hero> party = game.progress.party();
        for (int i = 0; showParty && i < party.size(); i++) order.add(new double[] {i == 0 ? field.y() : field.followerY(i), -1 - i});
        if (dungeonArt == null) {
            for (int i = 0; i < stage.fieldArt.propCount(); i++) {
                if (visible(c, stage.fieldArt.propX(i), stage.fieldArt.propY(i))) order.add(new double[] {stage.fieldArt.propY(i), -100 - i});
            }
        }
        order.sort((a, b) -> Double.compare(a[0], b[0]));
        for (double[] entry : order) {
            int i = (int) entry[1];
            if (i <= -100) stage.fieldArt.drawProp(c, -100 - i, cameraX, cameraY, game.ticks());
            else if (i >= 0) drawSpot(game, c, field.spots.get(i));
            else {
                int n = -i - 1;
                Hero hero = party.get(n);
                double px = n == 0 ? field.x() : field.followerX(n);
                int x = sx(px), y = sy(entry[0]);
                c.fill(x - 9, y - 2, 18, 4, 0x50000000);
                game.heroes.draw(c, game.heroes.gameFor(zone.game, hero.id), hero.id,
                        (field.moving() && game.screen() == this) ? Heroes.WALK : Heroes.IDLE, x, y, field.facingLeft(), ticks + n * 7,
                        SceneDraw.plain(), -1);
            }
        }
    }

    private boolean visible(SceneCanvas c, int x, int y) {
        int px = sx(x), py = sy(y);
        return px > -64 && px < c.width() + 64 && py > -16 && py < c.height() + 160;
    }

    private void drawSpot(Game game, SceneCanvas c, Field.Spot spot) {
        if (spot.done && (spot.hostile() || spot.kind == Field.Kind.ANIMAL)) return;
        int x = sx(spot.x(ticks)), y = sy(spot.homeY);
        if (x < -80 || y < -80 || x > c.width() + 80 || y > c.height() + 80) return;
        c.fill(x - 10, y - 2, 20, 4, 0x50000000);
        switch (spot.kind) {
            case ECHO -> {
                if (!field.echoAwake()) break;
                SceneDraw ghost = SceneDraw.plain().withTint(0xFFC090FF).withAlpha(ticks / 4 % 6 == 0 ? 0.45f : 0.8f);
                int tall = game.enemies.draw(c, spot.group.get(1), x + 14, y, ticks, ghost);
                tall = Math.max(tall, game.enemies.draw(c, spot.group.get(0), x - 14, y + 4, ticks + 20, ghost));
                labelCentred(game, c, field.spotLabel(spot, game.messages), x, y - tall - 12, 0xFFC090FF);
            }
            case ENCOUNTER, MIDBOSS, BOSS, GUARDIAN -> {
                if ((spot.kind == Field.Kind.BOSS || spot.kind == Field.Kind.MIDBOSS) && !field.anchorExposed()) {
                    c.fill(x - 28, y - 54, 56, 56, 0x504D60C0);
                    c.fill(x - 29, y - 55, 2, 58, 0xC0ACCFFF);
                    c.fill(x + 27, y - 55, 2, 58, 0xC0ACCFFF);
                    c.fill(x - 29, y - 55, 58, 2, 0xC0ACCFFF);
                }
                game.enemies.draw(c, spot.group.get(0), x, y, ticks, SceneDraw.plain());
                if (spot.kind == Field.Kind.ENCOUNTER) label(game, c, (spot.blocking ? "! " : "") + "x" + spot.group.size(),
                        x + 10, y - 26, spot.blocking ? Ui.BAD : Ui.DIM, false);
            }
            case MONITOR -> {
                if (!spot.done && spot.item.icon < 0) sprite(game, c, "s3k:sphere", 0, x, y - 10);
                else sprite(game, c, "s3k:monitor", spot.done ? 11 : spot.item.icon, x, y - 15);
            }
            case CHEST -> {
                sprite(game, c, "s3k:monitor", spot.done ? 11 : 10, x, y - 15);
                if (!spot.done && ticks / 20 % 3 == 0) c.fill(x - 1, y - 38, 3, 3, Ui.GOLD);
            }
            case ANIMAL -> {
                if (spot.done) break;
                int hop = (int) Math.abs(Math.sin(ticks / 9.0 + spot.homeX) * 5);
                sprite(game, c, Field.animalArt(zone), (int) (ticks / 8 % 2), x, y - 8 - hop);
            }
            case STARPOST -> {
                sprite(game, c, "s3k:starpost", 0, x, y - 32);
                sprite(game, c, "s3k:starpost", spot.done ? 2 : 1, x, y - 56);
            }
            case MERCHANT -> {
                sprite(game, c, zone.game + ":pocky", 0, x, y - 8);
                labelCentred(game, c, game.messages.text("field.shop_label"), x, y - 30, Ui.GOLD);
            }
            case FRIEND -> {
                if (zone == Zone.EMERALD_HILL && !game.progress.hasJoined(HeroId.TAILS)) {
                    game.heroes.draw(c, "s2", HeroId.TAILS, Heroes.IDLE, x, y, true, ticks, SceneDraw.plain(), -1);
                } else sprite(game, c, zone.game + ":flicky", 0, x, y - 8);
                if (zone == Zone.GREEN_HILL && game.progress.seen("ghz-dungeon-complete")) {
                    sprite(game, c, "s1:flicky", 1, x + 18, y - 8);
                }
            }
            case CLUE -> {
                c.fill(x - 9, y - 12, 18, 12, 0xFF777E89);
                c.fill(x - 7, y - 12, 14, 3, spot.done ? 0xFFAAA894 : 0xFFDED5AF);
            }
            case MECHANISM -> {
                sprite(game, c, "s3k:starpost", spot.done ? 2 : 1, x, y - 16);
                int control = spot.id.contains("-switch-") ? Integer.parseInt(spot.id.substring(spot.id.lastIndexOf('-') + 1)) : -1;
                String mark;
                if (spot.id.contains("-switch-")) {
                    if (spot.done) mark = game.messages.text("field.mark.set");
                    else if (control >= 0 && field.puzzle.rule == MechanismPuzzle.Rule.ROTATE) {
                        mark = game.messages.text("field.mark.dial", Map.of(
                                "label", field.puzzle.label(control, game.messages),
                                "direction", MechanismPuzzle.direction(field.puzzle.facing(control), game.messages)));
                    } else {
                        mark = field.spotLabel(spot, game.messages);
                    }
                } else if (spot.id.startsWith("bell-")) {
                    mark = switch (spot.id) {
                        case "bell-dawn" -> game.messages.text("field.mark.sunrise");
                        case "bell-noon" -> game.messages.text("field.mark.high_sun");
                        default -> game.messages.text("field.mark.sunset");
                    };
                } else {
                    mark = game.messages.text(spot.done ? "field.mark.closed" : "field.mark.open");
                }
                labelCentred(game, c, mark, x, y - 42, Ui.DIM);
            }
            case DUNGEON -> labelCentred(game, c, field.spotLabel(spot, game.messages), x, y - 124, Ui.GOLD);
            case RELIC -> {
                if (zone == Zone.GREEN_HILL) {
                    if (!spot.done) sprite(game, c, "s1:flicky", (int) (ticks / 8 % 2), x, y - 8);
                } else sprite(game, c, "s3k:ring", (int) (ticks / 8 % 4), x, y - 18);
                labelCentred(game, c, spot.done ? game.messages.text("field.mark.recorded") : field.spotLabel(spot, game.messages),
                        x, y - 38, Ui.GOLD);
            }
            case DISCOVERY -> {
                sprite(game, c, "s3k:ring", (int) (ticks / 8 % 4), x, y - 18);
                labelCentred(game, c, spot.done ? game.messages.text("field.mark.recorded") : field.spotLabel(spot, game.messages),
                        x, y - 38, spot.done ? Ui.DIM : Ui.GOLD);
            }
        }
    }
    private void sprite(Game game, SceneCanvas c, String key, int frame, int x, int y) {
        SceneSpriteSet set = game.art.sprites(key);
        if (set != null) c.draw(set.frame(frame), x, y, SceneDraw.plain());
    }
    private static void label(Game game, SceneCanvas c, String text, int x, int y, int colour, boolean rightAligned) {
        if (game.lettering.menuReady()) {
            int tw = game.lettering.textWidth(c, text);
            game.lettering.text(c, text, rightAligned ? x - tw : x, y, ink(colour));
        } else {
            game.font.shadowed(c, text, rightAligned ? x - game.font.width(c, text) : x, y, colour);
        }
    }

    private static void labelCentred(Game game, SceneCanvas c, String text, int centreX, int y, int colour) {
        int tw = game.lettering.menuReady() ? game.lettering.textWidth(c, text) : game.font.width(c, text);
        label(game, c, text, centreX - tw / 2, y, colour, false);
    }

    private static Lettering.Ink ink(int colour) {
        if (colour == Ui.GOLD) return Lettering.Ink.YELLOW;
        if (colour == Ui.DIM) return Lettering.Ink.GREY;
        if (colour == Ui.BAD || colour == 0xFFC090FF) return Lettering.Ink.RED;
        return Lettering.Ink.WHITE;
    }

    private void hud(Game game, SceneCanvas c) {
        if (!game.lettering.menuReady()) {
            fallbackHud(game, c);
            return;
        }
        Lettering l = game.lettering;
        int w = c.width(), h = c.height();
        String place = field.dungeon == null ? zone.label : field.dungeon.label(game.messages);
        int placeH = l.lineHeight(c, place) + 8;
        l.plate(c, 4, 4, l.textWidth(c, place) + 16, placeH);
        l.text(c, place, 12, 8, Lettering.Ink.YELLOW);
        String lvPrefix = game.messages.text("field.hud.level_prefix");
        int panelW = 80;
        for (Hero hero : game.progress.party()) {
            panelW = Math.max(panelW, l.textWidth(c, hero.id.label) + 8
                    + l.textWidth(c, lvPrefix + hero.level()) + 2 + 16);
        }
        int panelX = w - panelW - 4;
        l.plate(c, panelX, 4, panelW, 50);
        miniMapCells(c, panelX + (panelW - 60) / 2, 4 + (50 - 40) / 2);
        List<Hero> party = game.progress.party();
        int namePitch = Math.max(Lettering.MENU_PITCH, l.lineHeight(c, lvPrefix));
        int rowH = namePitch + 9;
        int py = 4 + 50 + 2;
        l.plate(c, panelX, py, panelW, party.size() * rowH + 8);
        for (int i = 0; i < party.size(); i++) {
            Hero hero = party.get(i);
            int ry = py + 5 + i * rowH;
            l.text(c, hero.id.label, panelX + 8, ry, Lettering.Ink.WHITE);
            String level = String.valueOf(hero.level());
            int lx = panelX + panelW - 8 - l.textWidth(c, level);
            l.text(c, level, lx, ry, Lettering.Ink.WHITE);
            l.text(c, lvPrefix, lx - 2 - l.textWidth(c, lvPrefix), ry, Lettering.Ink.YELLOW);
            meter(c, panelX + 8, ry + namePitch, panelW - 16, hero.hp(), hero.maxHp(), false);
            meter(c, panelX + 8, ry + namePitch + 5, panelW - 16, hero.ep(), hero.maxEp(), true);
        }
        Field.Spot nearby = field.nearby(ticks);
        if (nearby != null || (ticks < 180 && !game.quiet())) {
            if (nearby != null) {
                String prompt = game.messages.text("field.hud.prompt", Map.of("label", field.spotLabel(nearby, game.messages)));
                List<String> lines = l.wrap(c, prompt, w - 24, game.lang());
                int pitch = l.lineHeight(c, prompt);
                int pw = 0;
                for (String line : lines) {
                    pw = Math.max(pw, l.textWidth(c, line));
                    pitch = Math.max(pitch, l.lineHeight(c, line));
                }
                int plateH = lines.size() * pitch + 8;
                l.plate(c, (w - (pw + 16)) / 2, h - plateH - 4, pw + 16, plateH);
                for (int i = 0; i < lines.size(); i++) {
                    l.centred(c, lines.get(i), w / 2, h - plateH + i * pitch, Lettering.Ink.YELLOW);
                }
            } else {
                // Keep the in-game control hint to one clean MenuChrome row using the proportional font.
                String prompt = game.messages.text("field.hud.controls");
                List<String> lines = game.font.wrap(c, prompt, w - 24, game.lang());
                int pitch = game.font.lineHeight(c, prompt);
                int pw = 0;
                for (String line : lines) {
                    pw = Math.max(pw, game.font.width(c, line));
                    pitch = Math.max(pitch, game.font.lineHeight(c, line));
                }
                int plateH = lines.size() * pitch + 8;
                int plateW = Math.min(w - 8, pw + 16);
                l.plate(c, (w - plateW) / 2, h - plateH - 4, plateW, plateH);
                for (int i = 0; i < lines.size(); i++) {
                    game.font.centered(c, lines.get(i), w / 2, h - plateH + i * pitch, Ui.TEXT);
                }
            }
        }
        if (toastTicks > 0 && toast != null) {
            String msg = toast.format(game.messages);
            List<String> lines = l.wrap(c, msg, Math.max(80, panelX - 24), game.lang());
            int tw = 0;
            int pitch = l.lineHeight(c, msg);
            for (String line : lines) {
                tw = Math.max(tw, l.textWidth(c, line));
                pitch = Math.max(pitch, l.lineHeight(c, line));
            }
            int top = 4 + placeH + 2;
            l.plate(c, 4, top, Math.min(panelX - 8, tw + 16), lines.size() * pitch + 8);
            for (int i = 0; i < lines.size(); i++) l.text(c, lines.get(i), 12, top + 4 + i * pitch, Lettering.Ink.WHITE);
        }
    }

    private static void meter(SceneCanvas c, int x, int y, int w, int value, int max, boolean ep) {
        c.fill(x, y, w, ep ? 3 : 4, Ui.PLATE_INK);
        int fill = max <= 0 ? 0 : (int) Math.round((w - 2) * Math.max(0, Math.min(1, value / (double) max)));
        int colour = ep ? Ui.EP : Ui.hpColour(value, max);
        if (fill > 0) c.fill(x + 1, y + 1, fill, ep ? 1 : 2, colour);
    }

    private void fallbackHud(Game game, SceneCanvas c) {
        int w = c.width(), h = c.height();
        String place = field.dungeon == null ? zone.label : field.dungeon.label(game.messages);
        int barH = Math.max(17, game.font.lineHeight(c, place) + 6);
        c.fill(0, 0, w, barH, 0xE0102030);
        game.font.draw(c, place, 8, 4, Ui.GOLD);
        miniMap(c, w - 82, 40);
        String lvPrefix = game.messages.text("field.hud.level_prefix");
        int py = 95;
        for (Hero hero : game.progress.party()) {
            c.fill(w - 82, py, 76, 22, 0xC0102030);
            game.font.draw(c, hero.id.label + " " + lvPrefix + hero.level(), w - 78, py + 2, Ui.TEXT);
            game.ui.bar(c, w - 78, py + 13, 66, 3, hero.hp(), hero.maxHp(), 0);
            game.ui.bar(c, w - 78, py + 18, 66, 2, hero.ep(), hero.maxEp(), Ui.EP);
            py += 25;
        }
        Field.Spot nearby = field.nearby(ticks);
        if (nearby != null || (ticks < 180 && !game.quiet())) {
            String prompt = nearby != null
                    ? game.messages.text("field.hud.prompt", Map.of("label", field.spotLabel(nearby, game.messages)))
                    : game.messages.text("field.hud.controls");
            int ph = Math.max(17, game.font.lineHeight(c, prompt) + 6);
            c.fill(0, h - ph, w, ph, 0xE0102030);
            game.font.centered(c, prompt, w / 2, h - ph + 4, nearby != null ? Ui.GOLD : Ui.TEXT);
        }
        if (toastTicks > 0 && toast != null) {
            String msg = toast.format(game.messages);
            List<String> lines = game.font.wrap(c, msg, w - 40, game.lang());
            int pitch = game.font.lineHeight(c, msg);
            game.ui.window(c, 12, 35, w - 24, lines.size() * pitch + 12);
            for (int i = 0; i < lines.size(); i++) game.font.draw(c, lines.get(i), 20, 41 + i * pitch, Ui.TEXT);
        }
    }
    private void miniMap(SceneCanvas c, int x, int y) {
        c.fill(x, y, 76, 51, 0xE0102030);
        miniMapCells(c, x + 8, y + 5);
    }

    private void miniMapCells(SceneCanvas c, int x, int y) {
        double scaleX = field.width() / 60.0, scaleY = field.height() / 40.0;
        for (int my = 0; my < 40; my++) for (int mx = 0; mx < 60; mx++) {
            if (field.walkable((mx + 0.5) * scaleX, (my + 0.5) * scaleY)) c.fill(x + mx, y + my, 1, 1, 0xFF4B776D);
        }
        for (Field.Spot spot : field.spots) {
            if (!spot.done || spot.hostile() || spot.kind == Field.Kind.MONITOR) continue;
            c.fill(x - 1 + (int) (spot.homeX / scaleX), y - 1 + (int) (spot.homeY / scaleY), 2, 2, Ui.DIM);
        }
        c.fill(x - 1 + (int) (field.x() / scaleX), y - 1 + (int) (field.y() / scaleY), 3, 3, Ui.GOLD);
    }

    public void journal(Game game) {
        List<Story.Line> lines = new ArrayList<>();
        lines.addAll(game.story.scene(zone.island().key() + "-purpose"));
        for (String id : new String[] {"memory", "signal", "garden-verse", "garden-song", "orchard-note", "orchard-letter", "horizon"}) {
            if (game.progress.seen(zone.key + "-field-" + id) || game.progress.seen(zone.key + "-" + id)) {
                lines.addAll(game.story.scene(zone.key + "-" + id));
            }
        }
        int rescued = game.progress.rescued();
        if (rescued > 0) {
            String tier = rescued >= 10 ? "all" : rescued < 3 ? "under3" : rescued < 6 ? "under6" : "under10";
            lines.add(new Story.Line(null, TextRef.of("field.journal.animals",
                    Map.of("tier", tier, "count", rescued),
                    "Lost animals rescued: " + rescued + " of 10.")));
        }
        String note = field.dungeon == null ? "route-note" : "dungeon-note";
        if (game.progress.seen(zone.key + "-field-" + note)) {
            lines.add(new Story.Line(null, field.puzzle.instructions(game.messages)));
        }
        if (lines.isEmpty()) lines.add(new Story.Line(null, TextRef.of("field.journal.blank", "The pages are still blank.")));
        game.swap(new StoryScreen(game, lines, this, () -> game.swap(new MenuScreen(game, this, false))));
    }
}
