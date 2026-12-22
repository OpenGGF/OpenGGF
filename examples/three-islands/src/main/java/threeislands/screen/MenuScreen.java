package threeislands.screen;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.ui.SceneMenuChrome;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import threeislands.Game;
import threeislands.art.Heroes;
import threeislands.audio.Audio;
import threeislands.core.Gear;
import threeislands.core.Hero;
import threeislands.core.HeroId;
import threeislands.core.Item;
import threeislands.core.Kinds;
import threeislands.core.Progress;
import threeislands.core.Skill;
import threeislands.core.TextRef;
import threeislands.view.Ui;

/**
 * The party menu over the map or the field: party status, using recovery items and Tails'
 * healing skills outside battle, saving (on the map) and returning to the title.
 */
public final class MenuScreen implements Screen {
    private enum Mode { ROOT, ITEMS, ITEM_TARGET, SKILL_HERO, SKILLS, SKILL_TARGET, EQUIP_HERO, EQUIP, CONFIRM_QUIT }
    private enum RootAction { ITEMS, SKILLS, EQUIP, JOURNAL, SAVE, QUIT, CLOSE }
    /** How long a party card shows its stats, then its accessory, when they share a row. */
    private static final int CARD_TURN_TICKS = 180;

    private final Screen under;
    private final boolean onMap;
    private Mode mode = Mode.ROOT;
    private int root;
    private int itemIndex;
    private int heroIndex;
    private int skillIndex;
    private int target;
    private int gearIndex;
    private TextRef message;
    private int messageTicks;
    private long ticks;

    public MenuScreen(Game game, Screen under, boolean onMap) {
        this.under = under;
        this.onMap = onMap;
    }

    @Override
    public String name() {
        return "MENU_" + mode.name();
    }

    private List<String> rootLabels(Game game) {
        return List.of(
                game.messages.text("menu.root.items"),
                game.messages.text("menu.root.skills"),
                game.messages.text("menu.root.equip"),
                game.messages.text("menu.root.journal"),
                game.messages.text(onMap ? "menu.root.save" : "menu.root.save_starposts"),
                game.messages.text("menu.root.quit"),
                game.messages.text("menu.root.close"));
    }

    private List<Item> items(Game game) {
        List<Item> out = new ArrayList<>();
        for (Item item : Item.values()) if (game.progress.count(item) > 0) out.add(item);
        return out;
    }

    private List<Skill> skills(Game game, Hero hero) {
        List<Skill> out = new ArrayList<>();
        for (Skill skill : Skill.values()) {
            if (!skill.includes(hero.id)) continue;
            if (skill.isTech()) {
                boolean all = true;
                for (HeroId id : HeroId.values()) if (skill.includes(id) && !game.progress.hasJoined(id)) all = false;
                if (all) out.add(skill);
            } else if (hero.level() >= skill.learnLevel) {
                out.add(skill);
            }
        }
        return out;
    }

    private static boolean fieldUsable(Skill skill) {
        return !skill.isTech() && (skill.effect == Kinds.HEAL || skill.effect == Kinds.REVIVE);
    }

    private static boolean fieldUsable(Item item) {
        return item.effect == Kinds.HEAL || item.effect == Kinds.RESTORE_EP || item.effect == Kinds.REVIVE;
    }

    @Override
    public void update(Game game) {
        ticks++;
        if (messageTicks > 0) messageTicks--;
        List<Hero> party = game.progress.party();
        switch (mode) {
            case ROOT -> {
                RootAction[] actions = RootAction.values();
                int n = actions.length;
                if (game.controls.up()) {
                    root = (root + n - 1) % n;
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.down()) {
                    root = (root + 1) % n;
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.back() || game.controls.menu()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    game.swap(under);
                    return;
                }
                if (game.controls.accept()) {
                    switch (actions[root]) {
                        case ITEMS -> {
                            if (items(game).isEmpty()) say(game, TextRef.of("menu.msg.bag_empty", "Your bag is empty."));
                            else { game.audio.sfx(Audio.SFX_CURSOR); mode = Mode.ITEMS; }
                        }
                        case SKILLS -> { game.audio.sfx(Audio.SFX_CURSOR); mode = Mode.SKILL_HERO; }
                        case EQUIP -> {
                            if (game.progress.gearMask() == 0) say(game, TextRef.of("menu.msg.no_gear", "No accessories yet. Look for treasure or visit Pocky."));
                            else { game.audio.sfx(Audio.SFX_CURSOR); mode = Mode.EQUIP_HERO; }
                        }
                        case SAVE -> {
                            if (onMap) {
                                game.progress.setResume(null, 0);
                                boolean saved = game.save();
                                game.audio.sfx(Audio.SFX_STARPOST);
                                say(game, saved ? TextRef.of("menu.msg.saved", "Game saved.")
                                        : TextRef.of("menu.msg.save_failed", "Could not save. Progress kept in memory."));
                            } else {
                                say(game, TextRef.of("menu.msg.save_at_starpost", "Interact with a Starpost to rest and save."));
                            }
                        }
                        case QUIT -> { game.audio.sfx(Audio.SFX_CURSOR); mode = Mode.CONFIRM_QUIT; }
                        case JOURNAL -> {
                            if (under instanceof FieldScreen field) {
                                game.audio.sfx(Audio.SFX_CURSOR);
                                field.journal(game);
                            } else say(game, TextRef.of("menu.msg.journal_in_zone", "Enter a zone to investigate its rift echoes."));
                        }
                        case CLOSE -> { game.audio.sfx(Audio.SFX_CURSOR); game.swap(under); }
                    }
                }
            }
            case ITEMS -> {
                List<Item> items = items(game);
                if (items.isEmpty()) {
                    mode = Mode.ROOT;
                    return;
                }
                itemIndex = Math.min(itemIndex, items.size() - 1);
                if (game.controls.up()) {
                    itemIndex = (itemIndex + items.size() - 1) % items.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.down()) {
                    itemIndex = (itemIndex + 1) % items.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.back()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    mode = Mode.ROOT;
                } else if (game.controls.accept()) {
                    Item item = items.get(itemIndex);
                    if (!fieldUsable(item)) say(game, TextRef.of("menu.msg.use_in_battle", "Use that in battle."));
                    else if (item.target == Kinds.ALL_ALLIES) useItem(game, item, null);
                    else {
                        game.audio.sfx(Audio.SFX_CURSOR);
                        mode = Mode.ITEM_TARGET;
                        target = 0;
                    }
                }
            }
            case ITEM_TARGET -> {
                if (game.controls.up() || game.controls.left()) {
                    target = (target + party.size() - 1) % party.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.down() || game.controls.right()) {
                    target = (target + 1) % party.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.back()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    mode = Mode.ITEMS;
                } else if (game.controls.accept()) useItem(game, items(game).get(itemIndex), party.get(target));
            }
            case SKILL_HERO -> {
                if (game.controls.up() || game.controls.left()) {
                    heroIndex = (heroIndex + party.size() - 1) % party.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.down() || game.controls.right()) {
                    heroIndex = (heroIndex + 1) % party.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.back()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    mode = Mode.ROOT;
                } else if (game.controls.accept()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    mode = Mode.SKILLS;
                    skillIndex = 0;
                }
            }
            case SKILLS -> {
                List<Skill> skills = skills(game, party.get(heroIndex));
                if (game.controls.up()) {
                    skillIndex = (skillIndex + skills.size() - 1) % skills.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.down()) {
                    skillIndex = (skillIndex + 1) % skills.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.back()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    mode = Mode.SKILL_HERO;
                } else if (game.controls.accept()) {
                    Skill skill = skills.get(skillIndex);
                    Hero caster = party.get(heroIndex);
                    if (!fieldUsable(skill)) say(game, TextRef.of("menu.msg.skill_in_battle", "That skill is for battle."));
                    else if (caster.ep() < skill.ep) say(game, TextRef.of("menu.msg.need_ep",
                            Map.of("hero", caster.id.label, "ep", skill.ep), caster.id.label + " needs " + skill.ep + " EP."));
                    else if (skill.target == Kinds.ALL_ALLIES) useSkill(game, skill, caster, null);
                    else {
                        game.audio.sfx(Audio.SFX_CURSOR);
                        mode = Mode.SKILL_TARGET;
                        target = 0;
                    }
                }
            }
            case SKILL_TARGET -> {
                if (game.controls.up() || game.controls.left()) {
                    target = (target + party.size() - 1) % party.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.down() || game.controls.right()) {
                    target = (target + 1) % party.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.back()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    mode = Mode.SKILLS;
                } else if (game.controls.accept()) {
                    Hero caster = party.get(heroIndex);
                    useSkill(game, skills(game, caster).get(skillIndex), caster, party.get(target));
                }
            }
            case EQUIP_HERO -> {
                if (game.controls.up() || game.controls.left()) {
                    heroIndex = (heroIndex + party.size() - 1) % party.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.down() || game.controls.right()) {
                    heroIndex = (heroIndex + 1) % party.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.back()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    mode = Mode.ROOT;
                } else if (game.controls.accept()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    mode = Mode.EQUIP;
                    List<Gear> choices = gearChoices(game);
                    gearIndex = Math.max(0, choices.indexOf(party.get(heroIndex).gear()));
                }
            }
            case EQUIP -> {
                List<Gear> choices = gearChoices(game);
                if (game.controls.up()) {
                    gearIndex = (gearIndex + choices.size() - 1) % choices.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.down()) {
                    gearIndex = (gearIndex + 1) % choices.size();
                    game.audio.sfx(Audio.SFX_CURSOR);
                }
                if (game.controls.back()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    mode = Mode.EQUIP_HERO;
                } else if (game.controls.accept()) {
                    Hero hero = party.get(heroIndex);
                    Gear chosen = choices.get(gearIndex);
                    game.progress.equip(hero, chosen);
                    game.audio.sfx(Audio.SFX_SHIELD);
                    message = chosen == null
                            ? TextRef.of("menu.msg.unequipped", Map.of("hero", hero.id.label), hero.id.label + " removed the accessory.")
                            : TextRef.of("menu.msg.equipped", Map.of("hero", hero.id.label, "gear", chosen.label(game.messages)),
                                    hero.id.label + " equipped the " + chosen.label + ".");
                    messageTicks = Ui.textHoldTicks(message.format(game.messages));
                    mode = Mode.EQUIP_HERO;
                }
            }
            case CONFIRM_QUIT -> {
                if (game.controls.back()) {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    mode = Mode.ROOT;
                } else if (game.controls.accept()) game.title();
            }
            default -> mode = Mode.ROOT;
        }
    }

    private static List<Gear> gearChoices(Game game) {
        List<Gear> out = new ArrayList<>();
        out.add(null);
        for (Gear gear : Gear.values()) if (game.progress.owns(gear)) out.add(gear);
        return out;
    }

    private static String preview(Game game, Hero hero, Gear gear) {
        Gear worn = hero.gear();
        hero.equip(gear);
        int hp = hero.maxHp(), ep = hero.maxEp(), atk = hero.atk(), def = hero.def(), spd = hero.spd();
        hero.equip(worn);
        return game.messages.text("menu.equip.stats_preview", Map.of(
                "hp", arrow(hero.maxHp(), hp),
                "ep", arrow(hero.maxEp(), ep),
                "atk", arrow(hero.atk(), atk),
                "def", arrow(hero.def(), def),
                "spd", arrow(hero.spd(), spd)));
    }

    private static String arrow(int now, int then) {
        return now == then ? String.valueOf(now) : now + ">" + then;
    }

    private void say(Game game, TextRef text) {
        message = text;
        messageTicks = Ui.textHoldTicks(text == null ? "" : text.format(game.messages));
        game.audio.sfx(Audio.SFX_ERROR);
    }

    private void useItem(Game game, Item item, Hero hero) {
        Progress progress = game.progress;
        List<Hero> targets = hero == null ? progress.party() : List.of(hero);
        boolean helped = false;
        for (Hero h : targets) {
            switch (item.effect) {
                case Kinds.HEAL -> {
                    if (h.hp() > 0 && h.hp() < h.maxHp()) {
                        h.setHp(h.hp() + item.amount);
                        helped = true;
                    }
                }
                case Kinds.RESTORE_EP -> {
                    if (h.ep() < h.maxEp()) {
                        h.setEp(h.ep() + item.amount);
                        helped = true;
                    }
                }
                case Kinds.REVIVE -> {
                    if (h.hp() <= 0) {
                        h.setHp(h.maxHp() * item.amount / 100);
                        helped = true;
                    }
                }
                default -> { }
            }
        }
        if (!helped) {
            say(game, TextRef.of("menu.msg.no_effect", "It wouldn't have any effect."));
            return;
        }
        progress.takeItem(item);
        game.audio.sfx(Audio.SFX_RING);
        message = TextRef.of("menu.msg.used_item", Map.of("item", item.label(game.messages)), "Used a " + item.label + ".");
        messageTicks = Ui.textHoldTicks(message.format(game.messages));
        mode = items(game).isEmpty() ? Mode.ROOT : Mode.ITEMS;
    }

    private void useSkill(Game game, Skill skill, Hero caster, Hero hero) {
        List<Hero> targets = hero == null ? game.progress.party() : List.of(hero);
        boolean helped = false;
        for (Hero h : targets) {
            if (skill.effect == Kinds.HEAL && h.hp() > 0 && h.hp() < h.maxHp()) {
                h.setHp(h.hp() + skill.power + 4 * caster.level());
                helped = true;
            } else if (skill.effect == Kinds.REVIVE && h.hp() <= 0) {
                h.setHp(h.maxHp() * skill.power / 100);
                helped = true;
            }
        }
        if (!helped) {
            say(game, TextRef.of("menu.msg.no_effect", "It wouldn't have any effect."));
            return;
        }
        caster.setEp(caster.ep() - skill.ep);
        game.audio.sfx(Audio.SFX_RING);
        message = TextRef.of("menu.msg.used_skill",
                Map.of("hero", caster.id.label, "skill", skill.label(game.messages)),
                caster.id.label + " used " + skill.label + ".");
        messageTicks = Ui.textHoldTicks(message.format(game.messages));
        mode = Mode.SKILLS;
    }

    @Override
    public void draw(Game game, SceneCanvas c) {
        under.draw(game, c);
        int w = c.width();
        int h = c.height();
        c.fill(0, 0, w, h, 0x8802081C);
        Progress progress = game.progress;
        List<Hero> party = progress.party();
        // Clean two-column MenuChrome layout: left column holds navigation or the active submenu,
        // right column holds party cards (54px each, max 170px total for 3 heroes), leaving the
        // bottom band (y = 184..218) clear for descriptions and notices with zero overlap.
        int leftW = 156;
        int cardX = 8 + leftW + 6;
        int cardW = w - cardX - 8;
        String footerText = messageTicks > 0 && message != null ? message.format(game.messages) : null;
        boolean subMenu = mode == Mode.ITEMS || mode == Mode.ITEM_TARGET
                || mode == Mode.SKILLS || mode == Mode.SKILL_TARGET || mode == Mode.EQUIP;
        if (!subMenu) {
            List<String> roots = rootLabels(game);
            String ringText = game.messages.text("menu.stat.rings", Map.of("count", progress.rings()));
            String emText = game.messages.text("menu.stat.emeralds", Map.of("count", progress.emeraldCount()));
            long minutes = progress.playTicks() / 3600;
            String timeText = game.messages.text("menu.stat.time",
                    Map.of("hours", (int) (minutes / 60), "minutes", String.format("%02d", minutes % 60)));
            int statPitch = Math.max(12, Math.max(game.font.lineHeight(c, ringText), game.font.lineHeight(c, emText)));
            int statH = statPitch * 3 + 12;
            // The totals stand below the list. Taller scripts push them down into the notice band,
            // so there they step aside while a notice shows; the list scrolls if it still needs to.
            int rootPitch = game.ui.rowPitch(c, roots);
            int rootRows = Math.min(roots.size(), Math.max(4, (h - 20 - statH - 12) / rootPitch));
            int rootBoxH = rootRows * rootPitch + 12;
            game.ui.window(c, 8, 8, leftW, rootBoxH);
            game.ui.list(c, 14, 14, leftW - 12, rootRows, roots, null, root, null, mode == Mode.ROOT ? ticks : -1);
            int statTop = 8 + rootBoxH + 4;
            if (footerText == null || statTop + statH <= h - footerHeight(game, c, footerText) - 6) {
                game.ui.window(c, 8, statTop, leftW, statH);
                game.font.draw(c, ringText, 16, statTop + 6, Ui.GOLD);
                game.font.draw(c, emText, 16, statTop + 6 + statPitch, Ui.TEXT);
                game.font.draw(c, timeText, 16, statTop + 6 + statPitch * 2, Ui.DIM);
            }
        }
        // Party cards (right column, strictly clear of left column and bottom footer).
        int cardH = 54;
        String hpLabel = game.messages.text("battle.stat.hp");
        String epLabel = game.messages.text("battle.stat.ep");
        for (int i = 0; i < party.size(); i++) {
            Hero hero = party.get(i);
            int y = 8 + i * (cardH + 4);
            boolean picked = (mode == Mode.ITEM_TARGET || mode == Mode.SKILL_TARGET) && i == target
                    || (mode == Mode.SKILL_HERO || mode == Mode.SKILLS || mode == Mode.EQUIP_HERO || mode == Mode.EQUIP)
                    && i == heroIndex;
            game.ui.window(c, cardX, y, cardW, cardH, picked ? Ui.PLATE_HEAD : Ui.MODAL_FILL,
                    picked ? Ui.GOLD : Ui.PLATE_EDGE);
            String g = game.heroes.gameFor(progress.island().game, hero.id);
            game.heroes.draw(c, g, hero.id, hero.hp() > 0 ? Heroes.IDLE : Heroes.DOWN, cardX + 22, y + 46, false, ticks,
                    SceneDraw.plain(), -1);
            int tx = cardX + 46;
            game.font.shadowed(c, hero.id.label, tx, y + 4, Ui.GOLD);
            String lv = game.messages.text("menu.stat.lv", Map.of("level", hero.level()));
            game.font.level(c, lv, tx + Math.max(50, game.font.width(c, hero.id.label) + 6), y + 4, Ui.TEXT);
            int labelW = Math.max(16, Math.max(game.font.width(c, hpLabel), game.font.width(c, epLabel)) + 4);
            int barX = tx + labelW;
            int barW = Math.max(36, Math.min(58, cardX + cardW - barX - 58));
            game.font.level(c, hpLabel, tx, y + 15, Ui.DIM);
            game.ui.bar(c, barX, y + 18, barW, 4, hero.hp(), hero.maxHp(), 0);
            game.font.draw(c, hero.hp() + "/" + hero.maxHp(), barX + barW + 4, y + 15, Ui.TEXT);
            game.font.level(c, epLabel, tx, y + 25, Ui.DIM);
            game.ui.bar(c, barX, y + 28, barW, 4, hero.ep(), hero.maxEp(), Ui.EP);
            game.font.draw(c, hero.ep() + "/" + hero.maxEp(), barX + barW + 4, y + 25, Ui.TEXT);
            String statsLine = game.messages.text("menu.stat.stats",
                    Map.of("atk", hero.atk(), "def", hero.def(), "spd", hero.spd()));
            String gearText = hero.gear() == null ? game.messages.text("menu.stat.no_accessory") : hero.gear().label(game.messages);
            if (Math.max(game.font.above(c, statsLine), game.font.above(c, gearText)) <= 1) {
                game.font.level(c, statsLine, tx, y + 35, Ui.MUTED);
                game.font.level(c, gearText, tx, y + 44, hero.gear() == null ? Ui.DIM : Ui.GOLD);
            } else if (hero.gear() != null && ticks / CARD_TURN_TICKS % 2 == 1) {
                // One row for both in taller scripts: the accessory and the stats take turns.
                game.font.level(c, gearText, tx, y + 39, Ui.GOLD);
            } else {
                game.font.level(c, statsLine, tx, y + 39, Ui.MUTED);
            }
            if (hero.level() < Hero.MAX_LEVEL) {
                String next = game.messages.text("menu.stat.next_xp", Map.of("xp", Hero.xpToNext(hero.level()) - hero.xp()));
                game.font.level(c, next, cardX + cardW - 8 - game.font.width(c, next), y + 4, Ui.DIM);
            }
        }
        String help = null;
        if (mode == Mode.ITEMS || mode == Mode.ITEM_TARGET) {
            List<Item> items = items(game);
            List<String> labels = new ArrayList<>();
            List<String> counts = new ArrayList<>();
            List<Boolean> enabled = new ArrayList<>();
            for (Item item : items) {
                labels.add(item.label(game.messages));
                counts.add("x" + progress.count(item));
                enabled.add(fieldUsable(item));
            }
            drawSubList(game, c, game.messages.text("menu.root.items"), leftW, labels, enabled,
                    Math.min(itemIndex, Math.max(0, items.size() - 1)), counts, mode == Mode.ITEMS ? ticks : -1);
            if (!items.isEmpty()) help = items.get(Math.min(itemIndex, items.size() - 1)).description(game.messages);
        }
        if (mode == Mode.SKILLS || mode == Mode.SKILL_TARGET) {
            List<Skill> skills = skills(game, party.get(heroIndex));
            List<String> labels = new ArrayList<>();
            List<String> costs = new ArrayList<>();
            List<Boolean> enabled = new ArrayList<>();
            for (Skill skill : skills) {
                labels.add(skill.label(game.messages));
                costs.add(game.messages.text("battle.stat.ep_cost", Map.of("ep", skill.ep)));
                enabled.add(fieldUsable(skill));
            }
            drawSubList(game, c, game.messages.text("menu.root.skills"), leftW, labels, enabled,
                    skillIndex, costs, mode == Mode.SKILLS ? ticks : -1);
            help = skills.get(skillIndex).description(game.messages);
        }
        if (mode == Mode.EQUIP) {
            List<Gear> choices = gearChoices(game);
            Hero hero = party.get(heroIndex);
            List<String> labels = new ArrayList<>();
            List<String> owners = new ArrayList<>();
            String noneLabel = game.messages.text("menu.equip.none");
            for (Gear gear : choices) {
                labels.add(gear == null ? noneLabel : gear.label(game.messages));
                Hero wearer = gear == null ? null : progress.wearer(gear);
                owners.add(wearer == null ? null : wearer.id.label);
            }
            drawSubList(game, c, game.messages.text("menu.root.equip"), leftW, labels, null,
                    Math.min(gearIndex, choices.size() - 1), owners, ticks);
            Gear chosen = choices.get(Math.min(gearIndex, choices.size() - 1));
            String stats = preview(game, hero, chosen);
            help = chosen == null
                    ? game.messages.text("menu.equip.remove_preview", Map.of("stats", stats))
                    : game.messages.text("menu.equip.gear_preview", Map.of("desc", chosen.description(game.messages), "stats", stats));
        }
        if (mode == Mode.CONFIRM_QUIT) {
            String ask = game.messages.text("menu.confirm_quit");
            String hint = game.messages.text("menu.confirm_quit_hint");
            int lh = Math.max(game.font.lineHeight(c, ask), game.font.lineHeight(c, hint));
            int pw = Math.min(w - 16, Math.max(230, Math.max(game.font.width(c, ask) + 14, game.font.width(c, hint)) + 24));
            int ph = lh * 2 + 22;
            int px = (w - pw) / 2;
            int py = (h - ph) / 2;
            game.ui.window(c, px, py, pw, ph, Ui.MODAL_FILL, Ui.AMBER);
            int askW = game.font.width(c, ask);
            int ax = w / 2 - (askW + 10) / 2;
            SceneMenuChrome.icon(c, SceneMenuChrome.Tone.WARNING, ax, py + 8);
            game.font.draw(c, ask, ax + 10, py + 7, Ui.TEXT);
            game.font.centered(c, hint, w / 2, py + 12 + lh, Ui.GOLD);
        }
        if (footerText == null) footerText = help;
        if (footerText != null) footer(game, c, footerText);
    }

    private void drawSubList(Game game, SceneCanvas c, String heading, int leftW, List<String> labels,
            List<Boolean> enabled, int selected, List<String> right, long focusTicks) {
        int headH = Math.max(16, game.font.lineHeight(c, heading) + 6);
        int pitch = game.ui.rowPitch(c, labels);
        int maxH = 170;
        int rows = Math.min(Math.max(1, labels.size()), Math.max(3, (maxH - headH - 12) / pitch));
        int boxH = Math.min(maxH, headH + rows * pitch + 12);
        game.ui.window(c, 8, 8, leftW, boxH);
        game.ui.headerBand(c, 8, 8, leftW, headH);
        game.font.shadowed(c, heading, 16, 11, Ui.GOLD);
        game.ui.list(c, 14, 8 + headH + 6, leftW - 12, rows, labels, enabled, selected, right, focusTicks);
    }

    /** Height of the notice band's plate: room for one or two lines of {@code text}. */
    private static int footerHeight(Game game, SceneCanvas c, String text) {
        int lines = game.ui.paragraphHeight(c, text, c.width() - 32, 2, game.lang());
        return Math.max(24, Math.max(Math.min(34, lines + 12), lines + 2));
    }

    private void footer(Game game, SceneCanvas c, String text) {
        int w = c.width();
        int h = c.height();
        int th = game.ui.paragraphHeight(c, text, w - 32, 2, game.lang());
        int boxH = footerHeight(game, c, text);
        int top = h - boxH - 6;
        game.ui.window(c, 8, top, w - 16, boxH);
        game.ui.paragraph(c, text, 16, top + (boxH - th) / 2, w - 32, Ui.TEXT, 2, game.lang());
    }
}
