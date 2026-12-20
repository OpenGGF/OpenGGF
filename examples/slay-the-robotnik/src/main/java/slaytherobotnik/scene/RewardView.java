package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import java.util.List;
import java.util.Map;
import slaytherobotnik.core.Card;
import slaytherobotnik.core.PotionDef;
import slaytherobotnik.core.Relic;
import slaytherobotnik.core.Reward;
import slaytherobotnik.run.RewardRoom;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Lettering;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.Hotspots;
import slaytherobotnik.ui.SmallFont;

/** The reward screen: a list of rewards to claim, with card and boss-relic picks. */
final class RewardView implements RunScreen.RoomView {
    private final RewardRoom room;
    private final Hotspots spots = new Hotspots();
    /** Index of the card or boss-relic reward being chosen from, or -1. */
    private int open = -1;
    private String toast;
    private int toastTicks;

    RewardView(RewardRoom room) {
        this.room = room;
    }

    private void layout(Shell shell) {
        spots.clear();
        int w = shell.width();
        if (open >= 0) {
            Reward r = room.rewards().get(open);
            int count = r instanceof Reward.CardChoice cc ? cc.cards().size()
                    : ((Reward.BossRelicChoice) r).relicIds().size();
            int itemW = r instanceof Reward.CardChoice ? CardRenderer.BIG_W : 100;
            int gap = 12;
            int total = count * itemW + (count - 1) * gap;
            for (int i = 0; i < count; i++) {
                spots.add("pick" + i, (w - total) / 2 + i * (itemW + gap), 64, itemW,
                        r instanceof Reward.CardChoice ? CardRenderer.BIG_H : 70);
            }
            spots.add("skip", w / 2 - 48, 196, 96, 17, r instanceof Reward.CardChoice);
            return;
        }
        List<Reward> rewards = room.rewards();
        int rowW = 240;
        int y = 72;
        for (int i = 0; i < rewards.size(); i++) {
            if (!room.claimed(i)) {
                spots.add("r" + i, w / 2 - rowW / 2, y, rowW, 18);
            }
            y += 20;
        }
        spots.add("proceed", w / 2 - 64, 196, 128, 18);
    }

    @Override
    public void update(Shell shell, RunScreen screen) {
        if (toastTicks > 0) {
            toastTicks--;
        }
        layout(shell);
        String picked = spots.update(shell.in);
        if (open >= 0 && (shell.in.back || shell.in.mouse.rightPressed())) {
            open = -1;
            return;
        }
        if (picked == null) {
            return;
        }
        if (open >= 0) {
            Reward r = room.rewards().get(open);
            if (picked.equals("skip")) {
                room.skip(open);
                open = -1;
                shell.sfx(Sounds.SFX_SWITCH);
                return;
            }
            int i = Integer.parseInt(picked.substring(4));
            Hotspots.Spot from = spots.spot(picked);
            if (r instanceof Reward.CardChoice cc) {
                room.pickCard(open, cc.cards().get(i));
                shell.sfx(Sounds.SFX_RING);
                if (from != null) {
                    screen.flyCard(shell, cc.cards().get(i), from.x() + from.w() / 2f, from.y() + from.h() / 2f);
                }
            } else if (r instanceof Reward.BossRelicChoice b) {
                room.pickBossRelic(open, b.relicIds().get(i));
                shell.sfx(Sounds.SFX_SUPER_EMERALD);
            }
            open = -1;
            return;
        }
        if (picked.equals("proceed")) {
            shell.sfx(Sounds.SFX_SPRING);
            room.proceed();
            return;
        }
        int i = Integer.parseInt(picked.substring(1));
        Reward r = room.rewards().get(i);
        if (r instanceof Reward.CardChoice || r instanceof Reward.BossRelicChoice) {
            open = i;
            shell.sfx(Sounds.SFX_SWITCH);
            return;
        }
        if (room.claim(i)) {
            shell.sfx(r instanceof Reward.Rings ? Sounds.SFX_RING : Sounds.SFX_SUPER_EMERALD);
            Hotspots.Spot from = spots.spot(picked);
            float fx = from == null ? shell.width() / 2f : from.x() + 10;
            float fy = from == null ? shell.height() / 2f : from.y() + from.h() / 2f;
            var state = shell.run.state();
            switch (r) {
                case Reward.Rings rings -> screen.flyRings(shell, fx, fy, Math.min(10, Math.max(3, rings.amount() / 5)));
                case Reward.Potion p -> {
                    for (int slot = state.potionSlots() - 1; slot >= 0; slot--) {
                        if (state.potionAt(slot) == p.potion()) {
                            screen.flyPotion(shell, p.potion(), slot, fx, fy);
                            break;
                        }
                    }
                }
                case Reward.RelicReward rr -> screen.flyRelic(shell, shell.catalog.newRelic(rr.relicId()),
                        state.relics().size() - 1, fx, fy);
                default -> {
                }
            }
        } else {
            toast = "reward.potions_full";
            toastTicks = 80;
            shell.sfx(Sounds.SFX_ERROR);
        }
    }

    @Override
    public void draw(Shell shell, RunScreen screen, SceneCanvas c) {
        int w = shell.width();
        // The fight's stage, dimmed behind the rewards.
        LevelStages.draw(shell, c, 134);
        c.fill(0, 0, w, shell.height(), 0x80000010);
        SmallFont f = shell.font;
        // A results-screen heading in the title card's letters: the room's title, or what to pick.
        String title = shell.tr(room.titleKey());
        if (open >= 0) {
            title = shell.tr(room.rewards().get(open) instanceof Reward.CardChoice
                    ? "reward.choose_card" : "reward.choose_relic");
        }
        TitleWords.heading(shell, c, title, w / 2, 36);
        layout(shell);
        if (open >= 0) {
            drawPick(shell, screen, c);
            return;
        }
        int rowW = 240;
        Gfx.panel(c, w / 2 - rowW / 2 - 10, 64, rowW + 20, Math.max(30, room.rewards().size() * 20 + 14));
        List<Reward> rewards = room.rewards();
        int y = 72;
        for (int i = 0; i < rewards.size(); i++) {
            boolean done = room.claimed(i);
            boolean focus = spots.isFocused("r" + i);
            Gfx.button(c, f, "", w / 2 - rowW / 2, y, rowW, 18, focus, !done, shell.ticks);
            drawRewardLine(shell, c, rewards.get(i), w / 2 - rowW / 2 + 6, y, 18, rowW - 12, done);
            y += 20;
        }
        Hotspots.Spot go = spots.spot("proceed");
        Gfx.button(c, f, shell.tr(room.allClaimed() ? "ui.proceed" : "reward.skip_rest"), go.x(), go.y(), go.w(),
                go.h(), spots.isFocused("proceed"), true, shell.ticks);
        if (toastTicks > 0 && toast != null) {
            String msg = shell.tr(toast);
            f.drawOutlined(c, msg, (w - f.width(c, msg)) / 2, 180, Colors.TEXT_BAD, 1);
        }
    }

    private void drawRewardLine(Shell shell, SceneCanvas c, Reward r, int x, int rowY, int rowH, int maxW, boolean done) {
        int color = done ? Colors.TEXT_DIM : Colors.TEXT;
        Lettering.Tone plain = done ? Lettering.Tone.GREY : Lettering.Tone.WHITE;
        Lettering.Tone bright = done ? Lettering.Tone.GREY : Lettering.Tone.YELLOW;
        int iconY = rowY + (rowH - 12) / 2;
        String label;
        Lettering.Tone tone;
        int fallback;
        switch (r) {
            case Reward.Rings rings -> {
                HudIcons.ring(shell, c, x, iconY, 12, shell.ticks);
                label = shell.tr("reward.rings", Map.of("amount", rings.amount()));
                tone = bright;
                fallback = done ? color : Colors.RING;
            }
            case Reward.Potion p -> {
                HudIcons.potion(shell, c, p.potion(), x, iconY, 12);
                label = shell.tr(p.potion().nameMsg());
                tone = plain;
                fallback = color;
            }
            case Reward.RelicReward rr -> {
                Relic relic = shell.catalog.newRelic(rr.relicId());
                HudIcons.relic(shell, c, relic, x, iconY);
                label = shell.tr(relic.nameMsg());
                tone = bright;
                fallback = done ? color : Colors.GOLD;
            }
            case Reward.CardChoice cc -> {
                c.draw(shell.art.icon("ui_deck"), x, iconY + 1);
                label = shell.tr("reward.add_card");
                tone = plain;
                fallback = color;
            }
            case Reward.BossRelicChoice b -> {
                c.draw(shell.art.icon("node_boss"), x - 2, iconY - 1, com.openggf.mods.scene.SceneDraw.plain().withScale(0.8f));
                label = shell.tr("reward.boss_relic");
                tone = bright;
                fallback = done ? color : Colors.GOLD;
            }
        }
        String shown = shell.font.ellipsis(c, label, maxW - 18);
        int ty = rowY + Math.max(1, (rowH - shell.font.height(c, shown)) / 2);
        TitleWords.label(shell, c, shown, x + 16, ty, tone, fallback);
    }

    private void drawPick(Shell shell, RunScreen screen, SceneCanvas c) {
        Reward r = room.rewards().get(open);
        SmallFont f = shell.font;
        if (r instanceof Reward.CardChoice cc) {
            for (int i = 0; i < cc.cards().size(); i++) {
                Hotspots.Spot s = spots.spot("pick" + i);
                boolean focus = spots.isFocused(s.id());
                Card card = cc.cards().get(i);
                screen.cards.drawBig(c, card, null, null, s.x(), s.y() - (focus ? 4 : 0), false);
                if (focus) {
                    Gfx.focusFrame(c, s.x(), s.y() - 4, s.w(), s.h(), shell.ticks);
                    shell.cardTips(card, s.x(), s.y() - 4, s.w());
                }
            }
            Hotspots.Spot skip = spots.spot("skip");
            shell.keepClear(skip.x(), skip.y(), skip.w(), skip.h(), 10);
            Gfx.button(c, f, shell.tr("ui.skip"), skip.x(), skip.y(), skip.w(), skip.h(), spots.isFocused("skip"),
                    true, shell.ticks);
        } else if (r instanceof Reward.BossRelicChoice b) {
            for (int i = 0; i < b.relicIds().size(); i++) {
                Hotspots.Spot s = spots.spot("pick" + i);
                Relic relic = shell.catalog.newRelic(b.relicIds().get(i));
                boolean focus = spots.isFocused(s.id());
                int panelH = 122;
                Gfx.panel(c, s.x(), s.y(), s.w(), panelH);
                HudIcons.relic(shell, c, relic, s.x() + s.w() / 2 - 8, s.y() + 4, 16);
                String rawName = shell.tr(relic.nameMsg());
                String rawDesc = shell.tr(relic.descriptionMsg());
                boolean relicHost = f.needsHost(rawName, rawDesc);
                String name = f.ellipsis(c, rawName, s.w() - 8, relicHost);
                f.drawCentered(c, name, s.x() + s.w() / 2, s.y() + 22, Colors.GOLD, relicHost);
                int ly = s.y() + 22 + f.lineHeight(c, name, relicHost) + 2;
                c.clip(s.x() + 3, ly, s.w() - 6, Math.max(0, s.y() + panelH - 4 - ly));
                f.drawParagraph(c, f.wrap(c, rawDesc, s.w() - 10, relicHost), s.x() + 5, ly, Colors.TEXT, relicHost);
                c.unclip();
                if (focus) {
                    Gfx.focusFrame(c, s.x(), s.y(), s.w(), panelH, shell.ticks);
                }
            }
        }
    }
}
