package threeislands.screen;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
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
                if (game.controls.up()) root = (root + n - 1) % n;
                if (game.controls.down()) root = (root + 1) % n;
                if (game.controls.back() || game.controls.menu()) {
                    game.swap(under);
                    return;
                }
                if (game.controls.accept()) {
                    switch (actions[root]) {
                        case ITEMS -> {
                            if (items(game).isEmpty()) say(game, TextRef.of("menu.msg.bag_empty", "Your bag is empty."));
                            else mode = Mode.ITEMS;
                        }
                        case SKILLS -> mode = Mode.SKILL_HERO;
                        case EQUIP -> {
                            if (game.progress.gearMask() == 0) say(game, TextRef.of("menu.msg.no_gear", "No accessories yet. Look for treasure or visit Pocky."));
                            else mode = Mode.EQUIP_HERO;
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
                        case QUIT -> mode = Mode.CONFIRM_QUIT;
                        case JOURNAL -> {
                            if (under instanceof FieldScreen field) field.journal(game);
                            else say(game, TextRef.of("menu.msg.journal_in_zone", "Enter a zone to investigate its rift echoes."));
                        }
                        case CLOSE -> game.swap(under);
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
                if (game.controls.up()) itemIndex = (itemIndex + items.size() - 1) % items.size();
                if (game.controls.down()) itemIndex = (itemIndex + 1) % items.size();
                if (game.controls.back()) mode = Mode.ROOT;
                else if (game.controls.accept()) {
                    Item item = items.get(itemIndex);
                    if (!fieldUsable(item)) say(game, TextRef.of("menu.msg.use_in_battle", "Use that in battle."));
                    else if (item.target == Kinds.ALL_ALLIES) useItem(game, item, null);
                    else {
                        mode = Mode.ITEM_TARGET;
                        target = 0;
                    }
                }
            }
            case ITEM_TARGET -> {
                if (game.controls.up() || game.controls.left()) target = (target + party.size() - 1) % party.size();
                if (game.controls.down() || game.controls.right()) target = (target + 1) % party.size();
                if (game.controls.back()) mode = Mode.ITEMS;
                else if (game.controls.accept()) useItem(game, items(game).get(itemIndex), party.get(target));
            }
            case SKILL_HERO -> {
                if (game.controls.up() || game.controls.left()) heroIndex = (heroIndex + party.size() - 1) % party.size();
                if (game.controls.down() || game.controls.right()) heroIndex = (heroIndex + 1) % party.size();
                if (game.controls.back()) mode = Mode.ROOT;
                else if (game.controls.accept()) {
                    mode = Mode.SKILLS;
                    skillIndex = 0;
                }
            }
            case SKILLS -> {
                List<Skill> skills = skills(game, party.get(heroIndex));
                if (game.controls.up()) skillIndex = (skillIndex + skills.size() - 1) % skills.size();
                if (game.controls.down()) skillIndex = (skillIndex + 1) % skills.size();
                if (game.controls.back()) mode = Mode.SKILL_HERO;
                else if (game.controls.accept()) {
                    Skill skill = skills.get(skillIndex);
                    Hero caster = party.get(heroIndex);
                    if (!fieldUsable(skill)) say(game, TextRef.of("menu.msg.skill_in_battle", "That skill is for battle."));
                    else if (caster.ep() < skill.ep) say(game, TextRef.of("menu.msg.need_ep",
                            Map.of("hero", caster.id.label, "ep", skill.ep), caster.id.label + " needs " + skill.ep + " EP."));
                    else if (skill.target == Kinds.ALL_ALLIES) useSkill(game, skill, caster, null);
                    else {
                        mode = Mode.SKILL_TARGET;
                        target = 0;
                    }
                }
            }
            case SKILL_TARGET -> {
                if (game.controls.up() || game.controls.left()) target = (target + party.size() - 1) % party.size();
                if (game.controls.down() || game.controls.right()) target = (target + 1) % party.size();
                if (game.controls.back()) mode = Mode.SKILLS;
                else if (game.controls.accept()) {
                    Hero caster = party.get(heroIndex);
                    useSkill(game, skills(game, caster).get(skillIndex), caster, party.get(target));
                }
            }
            case EQUIP_HERO -> {
                if (game.controls.up() || game.controls.left()) heroIndex = (heroIndex + party.size() - 1) % party.size();
                if (game.controls.down() || game.controls.right()) heroIndex = (heroIndex + 1) % party.size();
                if (game.controls.back()) mode = Mode.ROOT;
                else if (game.controls.accept()) {
                    mode = Mode.EQUIP;
                    List<Gear> choices = gearChoices(game);
                    gearIndex = Math.max(0, choices.indexOf(party.get(heroIndex).gear()));
                }
            }
            case EQUIP -> {
                List<Gear> choices = gearChoices(game);
                if (game.controls.up()) gearIndex = (gearIndex + choices.size() - 1) % choices.size();
                if (game.controls.down()) gearIndex = (gearIndex + 1) % choices.size();
                if (game.controls.back()) mode = Mode.EQUIP_HERO;
                else if (game.controls.accept()) {
                    Hero hero = party.get(heroIndex);
                    Gear chosen = choices.get(gearIndex);
                    game.progress.equip(hero, chosen);
                    game.audio.sfx(Audio.SFX_SHIELD);
                    message = chosen == null
                            ? TextRef.of("menu.msg.unequipped", Map.of("hero", hero.id.label), hero.id.label + " removed the accessory.")
                            : TextRef.of("menu.msg.equipped", Map.of("hero", hero.id.label, "gear", chosen.label(game.messages)),
                                    hero.id.label + " equipped the " + chosen.label + ".");
                    messageTicks = 90;
                    mode = Mode.EQUIP_HERO;
                }
            }
            case CONFIRM_QUIT -> {
                if (game.controls.back()) mode = Mode.ROOT;
                else if (game.controls.accept()) game.title();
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
        messageTicks = 120;
        game.audio.sfx(Audio.SFX_CURSOR);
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
        messageTicks = 90;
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
        messageTicks = 90;
        mode = Mode.SKILLS;
    }

    @Override
    public void draw(Game game, SceneCanvas c) {
        under.draw(game, c);
        int w = c.width();
        int h = c.height();
        c.fill(0, 0, w, h, 0x80000010);
        List<String> roots = rootLabels(game);
        int rootPitch = game.ui.rowPitch(c, roots);
        int leftW = 112;
        for (String r : roots) leftW = Math.max(leftW, game.font.width(c, r) + 22);
        leftW = Math.min(168, leftW);
        int rootRows = Math.min(roots.size(), Math.max(4, (h - 72) / rootPitch));
        int rootBoxH = rootRows * rootPitch + 12;
        game.ui.window(c, 8, 8, leftW, rootBoxH);
        game.ui.list(c, 14, 14, leftW - 12, rootRows, roots, null, root, null, mode == Mode.ROOT ? ticks : 0);
        Progress progress = game.progress;
        String ringText = game.messages.text("menu.stat.rings", Map.of("count", progress.rings()));
        String emText = game.messages.text("menu.stat.emeralds", Map.of("count", progress.emeraldCount()));
        long minutes = progress.playTicks() / 3600;
        String timeText = game.messages.text("menu.stat.time",
                Map.of("hours", (int) (minutes / 60), "minutes", String.format("%02d", minutes % 60)));
        int statPitch = Math.max(12, Math.max(game.font.lineHeight(c, ringText), game.font.lineHeight(c, emText)));
        int statTop = Math.min(8 + rootBoxH + 4, h - statPitch * 3 - 12);
        game.ui.window(c, 8, statTop, leftW, statPitch * 3 + 10);
        game.font.draw(c, ringText, 14, statTop + 5, Ui.GOLD);
        game.font.draw(c, emText, 14, statTop + 5 + statPitch, Ui.TEXT);
        game.font.draw(c, timeText, 14, statTop + 5 + statPitch * 2, Ui.DIM);
        // Party cards.
        int cardX = 8 + leftW + 6;
        List<Hero> party = progress.party();
        int cardH = 62;
        String hpLabel = game.messages.text("battle.stat.hp");
        String epLabel = game.messages.text("battle.stat.ep");
        for (int i = 0; i < party.size(); i++) {
            Hero hero = party.get(i);
            int y = 8 + i * (cardH + 4);
            boolean picked = (mode == Mode.ITEM_TARGET || mode == Mode.SKILL_TARGET) && i == target
                    || (mode == Mode.SKILL_HERO || mode == Mode.SKILLS || mode == Mode.EQUIP_HERO || mode == Mode.EQUIP)
                    && i == heroIndex;
            game.ui.window(c, cardX, y, w - cardX - 8, cardH, picked ? 0xF02C4C9C : 0xF0182868, 0xF0081030);
            String g = game.heroes.gameFor(progress.island().game, hero.id);
            game.heroes.draw(c, g, hero.id, hero.hp() > 0 ? Heroes.IDLE : Heroes.DOWN, cardX + 24, y + 50, false, ticks,
                    SceneDraw.plain(), -1);
            int tx = cardX + 52;
            game.font.shadowed(c, hero.id.label, tx, y + 5, Ui.GOLD);
            String lv = game.messages.text("menu.stat.lv", Map.of("level", hero.level()));
            game.font.draw(c, lv, tx + Math.max(54, game.font.width(c, hero.id.label) + 8), y + 5, Ui.TEXT);
            int barX = tx + Math.max(16, Math.max(game.font.width(c, hpLabel), game.font.width(c, epLabel)) + 4);
            int barW = Math.max(36, Math.min(60, w - barX - 68));
            game.font.draw(c, hpLabel, tx, y + 18, Ui.DIM);
            game.ui.bar(c, barX, y + 21, barW, 4, hero.hp(), hero.maxHp(), 0);
            game.font.draw(c, hero.hp() + "/" + hero.maxHp(), barX + barW + 4, y + 18, Ui.TEXT);
            game.font.draw(c, epLabel, tx, y + 30, Ui.DIM);
            game.ui.bar(c, barX, y + 33, barW, 4, hero.ep(), hero.maxEp(), Ui.EP);
            game.font.draw(c, hero.ep() + "/" + hero.maxEp(), barX + barW + 4, y + 30, Ui.TEXT);
            String statsLine = game.messages.text("menu.stat.stats",
                    Map.of("atk", hero.atk(), "def", hero.def(), "spd", hero.spd()));
            game.font.draw(c, statsLine, tx, y + 41, Ui.DIM);
            String gearText = hero.gear() == null ? game.messages.text("menu.stat.no_accessory") : hero.gear().label(game.messages);
            game.font.draw(c, gearText, tx, y + 51, hero.gear() == null ? Ui.DIM : Ui.GOLD);
            if (hero.level() < Hero.MAX_LEVEL) {
                String next = game.messages.text("menu.stat.next_xp", Map.of("xp", Hero.xpToNext(hero.level()) - hero.xp()));
                game.font.draw(c, next, w - 14 - game.font.width(c, next), y + 5, Ui.DIM);
            }
        }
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
            int pitch = game.ui.rowPitch(c, labels);
            int rows = Math.min(Math.max(1, items.size()), Math.max(3, (h - 90) / pitch));
            int lw = 150;
            for (int i = 0; i < labels.size(); i++) lw = Math.max(lw, game.font.width(c, labels.get(i)) + game.font.width(c, counts.get(i)) + 26);
            lw = Math.min(w - 40, lw);
            game.ui.window(c, 20, 36, lw, rows * pitch + 12);
            game.ui.list(c, 26, 42, lw - 12, rows, labels, enabled, Math.min(itemIndex, items.size() - 1), counts,
                    mode == Mode.ITEMS ? ticks : 0);
            if (!items.isEmpty()) footer(game, c, items.get(Math.min(itemIndex, items.size() - 1)).description(game.messages));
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
            int pitch = game.ui.rowPitch(c, labels);
            int rows = Math.min(skills.size(), Math.max(3, (h - 90) / pitch));
            int lw = 170;
            for (int i = 0; i < labels.size(); i++) lw = Math.max(lw, game.font.width(c, labels.get(i)) + game.font.width(c, costs.get(i)) + 26);
            lw = Math.min(w - 40, lw);
            game.ui.window(c, 20, 36, lw, rows * pitch + 12);
            game.ui.list(c, 26, 42, lw - 12, rows, labels, enabled, skillIndex, costs, mode == Mode.SKILLS ? ticks : 0);
            footer(game, c, skills.get(skillIndex).description(game.messages));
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
            int pitch = game.ui.rowPitch(c, labels);
            int rows = Math.min(choices.size(), Math.max(3, (h - 90) / pitch));
            int lw = 190;
            for (int i = 0; i < labels.size(); i++) {
                int rw = owners.get(i) == null ? 0 : game.font.width(c, owners.get(i));
                lw = Math.max(lw, game.font.width(c, labels.get(i)) + rw + 26);
            }
            lw = Math.min(w - 40, lw);
            game.ui.window(c, 20, 36, lw, rows * pitch + 12);
            game.ui.list(c, 26, 42, lw - 12, rows, labels, null, Math.min(gearIndex, choices.size() - 1), owners, ticks);
            Gear chosen = choices.get(Math.min(gearIndex, choices.size() - 1));
            String stats = preview(game, hero, chosen);
            String desc = chosen == null
                    ? game.messages.text("menu.equip.remove_preview", Map.of("stats", stats))
                    : game.messages.text("menu.equip.gear_preview", Map.of("desc", chosen.description(game.messages), "stats", stats));
            footer(game, c, desc);
        }
        if (mode == Mode.CONFIRM_QUIT) {
            String ask = game.messages.text("menu.confirm_quit");
            String hint = game.messages.text("menu.confirm_quit_hint");
            int lh = Math.max(game.font.lineHeight(c, ask), game.font.lineHeight(c, hint));
            int pw = Math.min(w - 16, Math.max(220, Math.max(game.font.width(c, ask), game.font.width(c, hint)) + 20));
            int ph = lh * 2 + 18;
            game.ui.window(c, (w - pw) / 2, (h - ph) / 2, pw, ph);
            game.font.centered(c, ask, w / 2, (h - ph) / 2 + 6, Ui.TEXT);
            game.font.centered(c, hint, w / 2, (h - ph) / 2 + 10 + lh, Ui.GOLD);
        }
        if (messageTicks > 0 && message != null) footer(game, c, message.format(game.messages));
    }

    private void footer(Game game, SceneCanvas c, String text) {
        int w = c.width();
        int h = c.height();
        int th = game.ui.paragraphHeight(c, text, w - 30, 3, game.lang());
        int boxH = Math.max(24, th + 12);
        int top = h - boxH - 6;
        game.ui.window(c, 8, top, w - 16, boxH);
        game.ui.paragraph(c, text, 14, top + 6, w - 30, Ui.TEXT, 3, game.lang());
    }
}
