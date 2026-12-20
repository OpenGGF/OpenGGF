package slaytherobotnik.content;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import slaytherobotnik.core.Card;
import slaytherobotnik.core.CardDef;
import slaytherobotnik.core.CardRarity;
import slaytherobotnik.core.CardType;
import slaytherobotnik.core.Cards;
import slaytherobotnik.core.Catalog;
import slaytherobotnik.core.EncounterDef;
import slaytherobotnik.core.EventContext;
import slaytherobotnik.core.EventDef;
import slaytherobotnik.core.EventOption;
import slaytherobotnik.core.Msg;
import slaytherobotnik.core.PotionDef;
import slaytherobotnik.core.Relic;
import slaytherobotnik.core.RelicTier;
import slaytherobotnik.core.Reward;
import slaytherobotnik.core.RunState;
import slaytherobotnik.core.TextKeys;

/**
 * "?" room events. Each is a short dialogue written against {@link EventContext}: show a
 * page, and each option changes the run and shows the next page or leaves. The comment above
 * each event names the Slay the Spire event it follows.
 */
public final class Events {
    private Events() {
    }

    public static void register(Catalog c) {
        // Golden Wing family: a gamble for a relic.
        c.addEvent(new EventDef("event:giant_ring", "Giant Ring", "event:giant_ring", Set.of(1, 2, 3), null, ctx ->
                ctx.page(Msg.of("event.giant_ring.intro"),
                        EventOption.of(Msg.of("event.giant_ring.opt.jump"), Msg.of("event.giant_ring.opt.jump.detail"), () -> {
                            String relic = ctx.run().takeRelicFromPool(ctx.run().rollRelicTier(ctx.rng()));
                            ctx.page(Msg.of("event.giant_ring.jumping"));
                            ctx.illustrate(relic == null ? "jump" : "jump:" + relic, () -> {
                                ctx.run().loseHp(8);
                                if (relic != null) {
                                    ctx.obtainRelic(relic);
                                    ctx.page(Msg.of("event.giant_ring.result_relic",
                                            "relic", Msg.of(TextKeys.relicName(relic))), ctx.leave());
                                } else {
                                    ctx.page(Msg.of("event.giant_ring.result_none"), ctx.leave());
                                }
                            });
                        }),
                        ctx.leave())));

        // The Cleric: pay to heal or to remove a card.
        c.addEvent(new EventDef("event:starpost_medic", "Wandering Medic", "event:medic", Set.of(1, 2), null, ctx -> {
            int healCost = 35;
            int removeCost = 50;
            boolean canHeal = ctx.run().rings() >= healCost;
            boolean canRemove = ctx.run().rings() >= removeCost && !ctx.run().removableCards().isEmpty();
            ctx.page(Msg.of("event.starpost_medic.intro"),
                    canHeal ? EventOption.of(Msg.of("event.starpost_medic.opt.heal"),
                            Msg.of("event.starpost_medic.opt.heal.detail", "cost", healCost), () -> {
                                ctx.page(Msg.of("event.starpost_medic.healing"));
                                ctx.illustrate("heal", () -> {
                                    ctx.run().spendRings(healCost);
                                    ctx.run().heal(ctx.run().maxHp() / 4);
                                    ctx.page(Msg.of("event.starpost_medic.healed"), ctx.leave());
                                });
                            })
                            : EventOption.locked(Msg.of("event.starpost_medic.opt.heal"),
                            Msg.of("event.requires_rings", "cost", healCost)),
                    canRemove ? EventOption.of(Msg.of("event.starpost_medic.opt.purify"),
                            Msg.of("event.starpost_medic.opt.purify.detail", "cost", removeCost), () ->
                                    ctx.chooseCards(Msg.of("choice.remove", "count", 1), ctx.run().removableCards(), 1, 1, chosen -> {
                                        ctx.page(Msg.of("event.starpost_medic.purifying"));
                                        ctx.illustrate("purify:" + named(chosen.get(0)), () -> {
                                            ctx.run().spendRings(removeCost);
                                            for (Card card : chosen) {
                                                ctx.run().removeCard(card);
                                            }
                                            ctx.page(Msg.of("event.starpost_medic.purified"), ctx.leave());
                                        });
                                    }))
                            : EventOption.locked(Msg.of("event.starpost_medic.opt.purify"),
                            Msg.of("event.requires_rings", "cost", removeCost)),
                    ctx.leave());
        }));

        // Big Fish.
        c.addEvent(new EventDef("event:monitor_row", "Monitor Row", "event:monitor_row", Set.of(1), null, ctx -> {
            int heal = ctx.run().maxHp() / 3;
            ctx.page(Msg.of("event.monitor_row.intro"),
                    EventOption.of(Msg.of("event.monitor_row.opt.super_ring"),
                            Msg.of("event.monitor_row.opt.super_ring.detail", "amount", heal), () -> {
                                ctx.page(Msg.of("event.monitor_row.jumping_ring"));
                                ctx.illustrate("0", () -> {
                                    ctx.run().heal(heal);
                                    ctx.page(Msg.of("event.monitor_row.healed"), ctx.leave());
                                });
                            }),
                    EventOption.of(Msg.of("event.monitor_row.opt.one_up"),
                            Msg.of("event.monitor_row.opt.one_up.detail"), () -> {
                                ctx.page(Msg.of("event.monitor_row.jumping_one_up"));
                                ctx.illustrate("1", () -> {
                                    ctx.run().gainMaxHp(5);
                                    ctx.page(Msg.of("event.monitor_row.sturdier"), ctx.leave());
                                });
                            }),
                    EventOption.of(Msg.of("event.monitor_row.opt.mystery"),
                            Msg.of("event.monitor_row.opt.mystery.detail",
                                    "card", Msg.of(TextKeys.cardName(CommonCards.ROBOTNIKS_LAUGH))),
                            () -> {
                                ctx.page(Msg.of("event.monitor_row.jumping_mystery"));
                                ctx.illustrate("2", () -> {
                                    ctx.obtainRandomRelic();
                                    ctx.obtainCard(CommonCards.ROBOTNIKS_LAUGH, false);
                                    ctx.page(Msg.of("event.monitor_row.cursed"), ctx.leave());
                                });
                            }));
        }));

        // Wheel of Change.
        c.addEvent(new EventDef("event:slot_machine", "Slot Machine", "event:slot_machine", Set.of(1, 2, 3), null,
                ctx -> ctx.page(Msg.of("event.slot_machine.intro"),
                        EventOption.of(Msg.of("event.slot_machine.opt.pull"), Msg.of("event.slot_machine.opt.pull.detail"),
                                () -> spin(ctx)),
                        ctx.leave())));

        // Golden Idol.
        c.addEvent(new EventDef("event:emerald_altar", "Emerald Altar", "event:emerald_altar", Set.of(1),
                run -> !run.hasRelic(Relics.EMERALD_IDOL), ctx ->
                ctx.page(Msg.of("event.emerald_altar.intro"),
                        EventOption.of(Msg.of("event.emerald_altar.opt.take"),
                                Msg.of("event.emerald_altar.opt.take.detail",
                                        "relic", Msg.of(TextKeys.relicName(Relics.EMERALD_IDOL))), () -> {
                                    ctx.page(Msg.of("event.emerald_altar.taking"));
                                    ctx.illustrate("take", () -> emeraldAltarTaken(ctx));
                                }),
                        ctx.leave())));

        // Living Wall.
        c.addEvent(new EventDef("event:hidden_palace_mural", "Hidden Palace Mural", "event:mural", Set.of(1), null,
                ctx -> ctx.page(Msg.of("event.hidden_palace_mural.intro"),
                        EventOption.of(Msg.of("event.hidden_palace_mural.opt.forget"),
                                Msg.of("event.hidden_palace_mural.opt.forget.detail"), () ->
                                        ctx.removeCards(1, () -> mural(ctx, "forget",
                                                Msg.of("event.hidden_palace_mural.word.forget"),
                                                Msg.of("event.hidden_palace_mural.result.forget")))),
                        EventOption.of(Msg.of("event.hidden_palace_mural.opt.change"),
                                Msg.of("event.hidden_palace_mural.opt.change.detail"), () ->
                                        ctx.transformCards(1, () -> mural(ctx, "change",
                                                Msg.of("event.hidden_palace_mural.word.change"),
                                                Msg.of("event.hidden_palace_mural.result.change")))),
                        EventOption.of(Msg.of("event.hidden_palace_mural.opt.grow"),
                                Msg.of("event.hidden_palace_mural.opt.grow.detail"), () ->
                                        ctx.upgradeCards(1, () -> mural(ctx, "grow",
                                                Msg.of("event.hidden_palace_mural.word.grow"),
                                                Msg.of("event.hidden_palace_mural.result.grow")))))));

        // Dead Adventurer.
        c.addEvent(new EventDef("event:badnik_scrapyard", "Badnik Scrapyard", "event:scrapyard", Set.of(1), null,
                Events::scrapyard));

        // Hypnotizing Colored Mushrooms.
        c.addEvent(new EventDef("event:strange_mushrooms", "Strange Mushrooms", "event:mushrooms", Set.of(1), null,
                ctx -> {
                    int heal = ctx.run().maxHp() / 4;
                    ctx.page(Msg.of("event.strange_mushrooms.intro"),
                            EventOption.of(Msg.of("event.strange_mushrooms.opt.stomp"),
                                    Msg.of("event.strange_mushrooms.opt.stomp.detail"), () -> {
                                        ctx.page(Msg.of("event.strange_mushrooms.stomping"));
                                        ctx.illustrate("stomp", () -> {
                                            ctx.addReward(new Reward.RelicReward(Relics.MUSHROOM_CAP));
                                            ctx.fight("aiz:wildlife", null);
                                        });
                                    }),
                            EventOption.of(Msg.of("event.strange_mushrooms.opt.eat"),
                                    Msg.of("event.strange_mushrooms.opt.eat.detail", "amount", heal,
                                            "card", Msg.of(TextKeys.cardName(CommonCards.TANGLED))), () -> {
                                        ctx.page(Msg.of("event.strange_mushrooms.eating"));
                                        ctx.illustrate("eat", () -> {
                                            ctx.run().heal(heal);
                                            ctx.obtainCard(CommonCards.TANGLED, false);
                                            ctx.page(Msg.of("event.strange_mushrooms.eaten"), ctx.leave());
                                        });
                                    }));
                }));

        // Golden Shrine.
        c.addEvent(new EventDef("event:ring_shrine", "Ring Shrine", "event:ring_shrine", Set.of(1, 2), null, ctx ->
                ctx.page(Msg.of("event.ring_shrine.intro"),
                        EventOption.of(Msg.of("event.ring_shrine.opt.pray"),
                                Msg.of("event.ring_shrine.opt.pray.detail"), () -> {
                                    ctx.page(Msg.of("event.ring_shrine.praying"));
                                    ctx.illustrate("pray", () -> {
                                        ctx.run().gainRings(100);
                                        ctx.page(Msg.of("event.ring_shrine.prayed"), ctx.leave());
                                    });
                                }),
                        EventOption.of(Msg.of("event.ring_shrine.opt.desecrate"),
                                Msg.of("event.ring_shrine.opt.desecrate.detail",
                                        "card", Msg.of(TextKeys.cardName(CommonCards.LOST_RINGS))), () -> {
                                    ctx.page(Msg.of("event.ring_shrine.desecrating"));
                                    ctx.illustrate("desecrate", () -> {
                                        ctx.run().gainRings(275);
                                        ctx.obtainCard(CommonCards.LOST_RINGS, false);
                                        ctx.page(Msg.of("event.ring_shrine.desecrated"), ctx.leave());
                                    });
                                }),
                        ctx.leave())));

        // Upgrade Shrine.
        c.addEvent(new EventDef("event:workbench", "Abandoned Workbench", "event:workbench", Set.of(1, 2, 3),
                run -> !run.upgradableCards().isEmpty(), ctx -> {
                    boolean tails = ctx.run().character().id().equals(Characters.TAILS);
                    ctx.page(Msg.of(tails ? "event.workbench.intro_tails" : "event.workbench.intro"),
                            EventOption.of(Msg.of("event.workbench.opt.tinker"),
                                    Msg.of("event.workbench.opt.tinker.detail"), () -> {
                                        List<Card> before = ctx.run().upgradableCards();
                                        ctx.upgradeCards(1, () -> {
                                            Card upgraded = firstUpgraded(before);
                                            ctx.page(Msg.of(tails ? "event.workbench.working_tails" : "event.workbench.working"));
                                            ctx.illustrate("tinker" + (upgraded == null ? "" : ":" + named(upgraded)),
                                                    () -> ctx.page(Msg.of("event.workbench.done"), ctx.leave()));
                                        });
                                    }),
                            ctx.leave());
                }));

        // Purifier.
        c.addEvent(new EventDef("event:waterfall", "Purifying Waterfall", "event:waterfall", Set.of(1, 2, 3),
                run -> !run.removableCards().isEmpty(), ctx ->
                ctx.page(Msg.of("event.waterfall.intro"),
                        EventOption.of(Msg.of("event.waterfall.opt.wash"), Msg.of("event.waterfall.opt.wash.detail"), () -> {
                            List<Card> before = new ArrayList<>(ctx.run().deck());
                            ctx.removeCards(1, () -> {
                                Card gone = leftDeck(before, ctx.run().deck());
                                ctx.page(Msg.of("event.waterfall.washing"));
                                ctx.illustrate("wash:" + cardKey(gone), () -> ctx.page(
                                        Msg.of("event.waterfall.done"), ctx.leave()));
                            });
                        }),
                        ctx.leave())));

        // Transmogrifier.
        c.addEvent(new EventDef("event:special_stage", "Special Stage Warp", "event:special_stage", Set.of(1, 2, 3),
                run -> !run.removableCards().isEmpty(), ctx ->
                ctx.page(Msg.of("event.special_stage.intro"),
                        EventOption.of(Msg.of("event.special_stage.opt.enter"),
                                Msg.of("event.special_stage.opt.enter.detail"), () -> {
                                    List<Card> before = new ArrayList<>(ctx.run().deck());
                                    ctx.transformCards(1, () -> {
                                        Card gone = leftDeck(before, ctx.run().deck());
                                        Card added = leftDeck(ctx.run().deck(), before);
                                        ctx.page(Msg.of("event.special_stage.entering"));
                                        ctx.illustrate("enter:" + cardKey(gone) + ">" + cardKey(added), () -> ctx.page(
                                                Msg.of("event.special_stage.done"), ctx.leave()));
                                    });
                                }),
                        ctx.leave())));

        // Duplicator.
        c.addEvent(new EventDef("event:mirror_monitor", "Mirror Monitor", "event:mirror_monitor", Set.of(2, 3), null,
                ctx -> ctx.page(Msg.of("event.mirror_monitor.intro"),
                        EventOption.of(Msg.of("event.mirror_monitor.opt.copy"),
                                Msg.of("event.mirror_monitor.opt.copy.detail"), () -> {
                                    int before = ctx.run().deck().size();
                                    ctx.duplicateCard(() -> {
                                        List<Card> deck = ctx.run().deck();
                                        Card copy = deck.size() > before ? deck.get(before) : null;
                                        ctx.page(Msg.of("event.mirror_monitor.copying"));
                                        ctx.illustrate("copy" + (copy == null ? "" : ":" + named(copy)),
                                                () -> ctx.page(Msg.of("event.mirror_monitor.done"), ctx.leave()));
                                    });
                                }),
                        ctx.leave())));

        // Scrap Ooze.
        c.addEvent(new EventDef("event:clogged_pipe", "Clogged Pipe", "event:clogged_pipe", Set.of(2), null,
                ctx -> cloggedPipe(ctx, 3, 25, Msg.of("event.clogged_pipe.intro"))));

        // Bonfire Spirits.
        c.addEvent(new EventDef("event:flicky_campfire", "Flicky Campfire", "event:campfire", Set.of(1, 2, 3),
                run -> !run.removableCards().isEmpty(), ctx ->
                ctx.page(Msg.of("event.flicky_campfire.intro"),
                        EventOption.of(Msg.of("event.flicky_campfire.opt.offer"),
                                Msg.of("event.flicky_campfire.opt.offer.detail"), () ->
                                        ctx.chooseCards(Msg.of("choice.offer"), ctx.run().removableCards(), 1, 1, chosen -> {
                                            Card card = chosen.get(0);
                                            ctx.run().removeCard(card);
                                            ctx.page(Msg.of("event.flicky_campfire.offering", "card", Cards.nameMsg(card)));
                                            ctx.illustrate(card.rarity() + "|" + card.id() + "|" + (card.upgraded() ? 1 : 0)
                                                    + "|" + campfireGain(ctx.run(), card), () ->
                                                    ctx.page(campfire(ctx, card), ctx.leave()));
                                        })),
                        ctx.leave())));

        // The Library.
        c.addEvent(new EventDef("event:archive_terminal", "Archive Terminal", "event:terminal", Set.of(2), null, ctx -> {
            int heal = ctx.run().maxHp() / 3;
            ctx.page(Msg.of("event.archive_terminal.intro"),
                    EventOption.of(Msg.of("event.archive_terminal.opt.read"),
                            Msg.of("event.archive_terminal.opt.read.detail"), () -> {
                                List<Card> cards = new ArrayList<>();
                                List<String> seen = new ArrayList<>();
                                for (int i = 0; i < 40 && cards.size() < 20; i++) {
                                    CardDef def = ctx.randomCard(null);
                                    if (def != null && !seen.contains(def.id())) {
                                        seen.add(def.id());
                                        cards.add(new Card(def));
                                    }
                                }
                                ctx.chooseCards(Msg.of("choice.add_to_deck"), cards, 1, 1, chosen -> {
                                    ctx.page(Msg.of("event.archive_terminal.downloading"));
                                    ctx.illustrate("read:" + named(chosen.get(0)), () -> {
                                        ctx.obtainCard(chosen.get(0).id(), false);
                                        ctx.page(Msg.of("event.archive_terminal.downloaded"), ctx.leave());
                                    });
                                });
                            }),
                    EventOption.of(Msg.of("event.archive_terminal.opt.rest"),
                            Msg.of("event.archive_terminal.opt.rest.detail", "amount", heal), () -> {
                                ctx.page(Msg.of("event.archive_terminal.resting"));
                                ctx.illustrate("rest", () -> {
                                    ctx.run().heal(heal);
                                    ctx.page(Msg.of("event.archive_terminal.rested"), ctx.leave());
                                });
                            }));
        }));

        // The Lab.
        c.addEvent(new EventDef("event:robotnik_lab", "Robotnik's Lab", "event:lab", Set.of(2), null, ctx ->
                ctx.page(Msg.of("event.robotnik_lab.intro"),
                        EventOption.of(Msg.of("event.robotnik_lab.opt.search"),
                                Msg.of("event.robotnik_lab.opt.search.detail"), () -> {
                                    List<PotionDef> found = new ArrayList<>();
                                    for (int i = 0; i < 3; i++) {
                                        PotionDef potion = randomPotion(ctx);
                                        if (potion != null) {
                                            found.add(potion);
                                        }
                                    }
                                    List<String> ids = new ArrayList<>();
                                    found.forEach(potion -> ids.add(potion.id()));
                                    ctx.page(Msg.of("event.robotnik_lab.searching"));
                                    ctx.illustrate("search:" + String.join(",", ids), () -> {
                                        for (PotionDef potion : found) {
                                            ctx.addReward(new Reward.Potion(potion));
                                        }
                                        ctx.page(Msg.of("event.robotnik_lab.done"), ctx.leave());
                                    });
                                }))));

        // The Woman in Blue.
        c.addEvent(new EventDef("event:chao_cart", "Chao Cart", "event:chao_cart", Set.of(2, 3), null, ctx -> {
            int[][] deals = {{1, 20}, {2, 30}, {3, 40}};
            List<EventOption> options = new ArrayList<>();
            for (int[] deal : deals) {
                Msg label = Msg.of("event.chao_cart.opt.buy", "count", deal[0]);
                if (ctx.run().rings() >= deal[1]) {
                    options.add(EventOption.of(label,
                            Msg.of("event.chao_cart.opt.buy.detail", "cost", deal[1], "count", deal[0]), () -> {
                                List<PotionDef> bought = new ArrayList<>();
                                StringBuilder ids = new StringBuilder("buy:");
                                for (int i = 0; i < deal[0]; i++) {
                                    PotionDef potion = randomPotion(ctx);
                                    if (potion != null) {
                                        bought.add(potion);
                                        ids.append(bought.size() > 1 ? "," : "").append(potion.id());
                                    }
                                }
                                ctx.page(Msg.of("event.chao_cart.paying", "cost", deal[1]));
                                ctx.illustrate(ids.toString(), () -> {
                                    ctx.run().spendRings(deal[1]);
                                    for (PotionDef potion : bought) {
                                        ctx.addReward(new Reward.Potion(potion));
                                    }
                                    ctx.page(Msg.of("event.chao_cart.done"), ctx.leave());
                                });
                            }));
                } else {
                    options.add(EventOption.locked(label, Msg.of("event.requires_rings", "cost", deal[1])));
                }
            }
            options.add(ctx.leave());
            ctx.page(Msg.of("event.chao_cart.intro"), options.toArray(new EventOption[0]));
        }));

        // N'loth.
        c.addEvent(new EventDef("event:collector", "The Collector", "event:collector", Set.of(2, 3),
                run -> tradableRelics(run).size() >= 2, ctx -> {
                    List<Relic> tradable = tradableRelics(ctx.run());
                    if (tradable.size() < 2) {
                        ctx.page(Msg.of("event.collector.intro_none"), ctx.leave());
                        return;
                    }
                    Relic first = ctx.rng().pick(tradable);
                    tradable.remove(first);
                    Relic second = ctx.rng().pick(tradable);
                    ctx.page(Msg.of("event.collector.intro", "first", first.nameMsg(), "second", second.nameMsg()),
                            trade(ctx, first), trade(ctx, second), ctx.leave());
                }));

        // Mind Bloom.
        c.addEvent(new EventDef("event:hyper_remote", "The Hyper Remote", "event:hyper_remote", Set.of(3), null,
                ctx -> {
                    List<EncounterDef> bosses = ctx.run().catalog().encounters(1, EncounterDef.BOSS);
                    EncounterDef boss = bosses.isEmpty() ? null : ctx.rng().pick(bosses);
                    ctx.page(Msg.of("event.hyper_remote.intro"),
                            boss == null
                                    ? EventOption.locked(Msg.of("event.hyper_remote.opt.rematch"),
                                            Msg.of("event.hyper_remote.opt.rematch.none"))
                                    : EventOption.of(Msg.of("event.hyper_remote.opt.rematch"),
                                            Msg.of("event.hyper_remote.opt.rematch.detail",
                                                    "boss", Msg.of(TextKeys.encounterName(boss.id()))), () -> {
                                                ctx.page(Msg.of("event.hyper_remote.rematching",
                                                        "boss", Msg.of(TextKeys.encounterName(boss.id()))));
                                                ctx.illustrate("rematch:" + boss.id(), () -> {
                                                    String relic = ctx.run().takeRelicFromPool(RelicTier.RARE);
                                                    if (relic != null) {
                                                        ctx.addReward(new Reward.RelicReward(relic));
                                                    }
                                                    ctx.fight(boss.id(), null);
                                                });
                                            }),
                            EventOption.of(Msg.of("event.hyper_remote.opt.jackpot"),
                                    Msg.of("event.hyper_remote.opt.jackpot.detail",
                                            "card", Msg.of(TextKeys.cardName(CommonCards.LOST_RINGS))), () -> {
                                        ctx.page(Msg.of("event.hyper_remote.jackpot_wait"));
                                        ctx.illustrate("jackpot", () -> {
                                            ctx.run().gainRings(999);
                                            ctx.obtainCard(CommonCards.LOST_RINGS, false);
                                            ctx.obtainCard(CommonCards.LOST_RINGS, false);
                                            ctx.page(Msg.of("event.hyper_remote.jackpot_done"), ctx.leave());
                                        });
                                    }),
                            EventOption.of(Msg.of("event.hyper_remote.opt.overclock"),
                                    Msg.of("event.hyper_remote.opt.overclock.detail",
                                            "card", Msg.of(TextKeys.cardName(CommonCards.ROBOTNIKS_LAUGH))), () -> {
                                        ctx.page(Msg.of("event.hyper_remote.overclock_wait"));
                                        ctx.illustrate("overclock", () -> {
                                            for (Card card : ctx.run().upgradableCards()) {
                                                ctx.run().upgradeCard(card);
                                            }
                                            ctx.obtainCard(CommonCards.ROBOTNIKS_LAUGH, false);
                                            ctx.page(Msg.of("event.hyper_remote.overclock_done"), ctx.leave());
                                        });
                                    }));
                }));

        // Cursed Tome.
        c.addEvent(new EventDef("event:echidna_tablets", "Echidna Tablets", "event:tablets", Set.of(2),
                run -> !run.hasRelic(Relics.ANCIENT_TABLET), ctx ->
                ctx.page(Msg.of("event.echidna_tablets.intro"),
                        EventOption.of(Msg.of("event.echidna_tablets.opt.read"),
                                Msg.of("event.lose_hp", "amount", 1), () -> readTablet(ctx, 0, 1, () ->
                                        ctx.page(Msg.of("event.echidna_tablets.page1"),
                                                EventOption.of(Msg.of("event.echidna_tablets.opt.continue"),
                                                        Msg.of("event.lose_hp", "amount", 2), () -> readTablet(ctx, 1, 2, () ->
                                                                ctx.page(Msg.of("event.echidna_tablets.page2"),
                                                                        EventOption.of(Msg.of("event.echidna_tablets.opt.continue"),
                                                                                Msg.of("event.lose_hp", "amount", 3), () ->
                                                                                        readTablet(ctx, 2, 3, () -> lastTablet(ctx))))))))),
                        ctx.leave())));

        // Vampires(?).
        c.addEvent(new EventDef("event:robotnik_offer", "Robotnik's Offer", "event:robotnik_offer", Set.of(2),
                run -> !basicAttacks(run).isEmpty(), ctx -> {
                    int loss = Math.max(1, ctx.run().maxHp() * 30 / 100);
                    ctx.page(Msg.of("event.robotnik_offer.intro"),
                            EventOption.of(Msg.of("event.robotnik_offer.opt.accept"),
                                    Msg.of("event.robotnik_offer.opt.accept.detail", "amount", loss,
                                            "card", Msg.of(TextKeys.cardName(CommonCards.ROBO_ARM))), () -> {
                                        ctx.page(Msg.of("event.robotnik_offer.accepting"));
                                        ctx.illustrate("accept", () -> {
                                            ctx.run().setMaxHp(ctx.run().maxHp() - loss);
                                            for (Card card : basicAttacks(ctx.run())) {
                                                ctx.run().removeCard(card);
                                            }
                                            for (int i = 0; i < 5; i++) {
                                                ctx.obtainCard(CommonCards.ROBO_ARM, false);
                                            }
                                            ctx.page(Msg.of("event.robotnik_offer.accepted"), ctx.leave());
                                        });
                                    }),
                            EventOption.of(Msg.of("event.robotnik_offer.opt.refuse"), Msg.empty(), () -> {
                                ctx.page(Msg.of("event.robotnik_offer.refusing"));
                                ctx.illustrate("refuse", () -> ctx.page(Msg.of("event.robotnik_offer.refused"), ctx.leave()));
                            }));
                }));
    }

    // ------------------------------------------------------------------ helpers

    private static final int FACE_SONIC = 1;
    private static final int FACE_TAILS = 2;
    private static final int FACE_KNUCKLES = 3;
    private static final int FACE_ROBOTNIK = 4;
    private static final int FACE_RING = 5;
    private static final int FACE_BAR = 6;

    /** Pulls the lever: the reels spin to three of the rolled face, then it pays out. */
    private static void spin(EventContext ctx) {
        int outcome = ctx.rng().nextInt(6);
        int face = switch (outcome) {
            case 0 -> FACE_RING;
            case 1 -> FACE_SONIC;
            case 2 -> FACE_TAILS;
            case 3 -> FACE_ROBOTNIK;
            case 4 -> FACE_KNUCKLES;
            default -> FACE_BAR;
        };
        ctx.page(Msg.of("event.slot_machine.spinning"));
        ctx.illustrate(Integer.toString(face), () -> payOut(ctx, outcome));
    }

    private static void payOut(EventContext ctx, int outcome) {
        RunState run = ctx.run();
        switch (outcome) {
            case 0 -> {
                int rings = 100 * run.act();
                run.gainRings(rings);
                ctx.page(Msg.of("event.slot_machine.result.ring", "amount", rings), ctx.leave());
            }
            case 1 -> {
                String relicId = ctx.obtainRandomRelic();
                if (relicId == null) {
                    ctx.page(Msg.of("event.slot_machine.result.sonic_none"), ctx.leave());
                } else {
                    ctx.page(Msg.of("event.slot_machine.result.sonic", "relic", Msg.of(TextKeys.relicName(relicId))),
                            ctx.leave());
                }
            }
            case 2 -> {
                run.heal(run.maxHp());
                ctx.page(Msg.of("event.slot_machine.result.tails"), ctx.leave());
            }
            case 3 -> {
                ctx.obtainCard(CommonCards.LOST_RINGS, false);
                ctx.page(Msg.of("event.slot_machine.result.robotnik"), ctx.leave());
            }
            case 4 -> ctx.removeCards(1, () -> ctx.page(Msg.of("event.slot_machine.result.knuckles"), ctx.leave()));
            default -> {
                int damage = Math.max(1, run.maxHp() / 10);
                run.loseHp(damage);
                ctx.page(Msg.of("event.slot_machine.result.bar", "amount", damage), ctx.leave());
            }
        }
    }

    /** Golden Idol: the idol is yours, and the altar's trap is sprung. */
    private static void emeraldAltarTaken(EventContext ctx) {
        ctx.obtainRelic(Relics.EMERALD_IDOL);
        int damage = ctx.run().maxHp() / 4;
        int maxHpLoss = Math.max(1, ctx.run().maxHp() * 8 / 100);
        ctx.page(Msg.of("event.emerald_altar.trap"),
                EventOption.of(Msg.of("event.emerald_altar.opt.outrun"),
                        Msg.of("event.emerald_altar.opt.outrun.detail",
                                "card", Msg.of(TextKeys.cardName(CommonCards.SPRAINED_ANKLE))), () -> {
                            ctx.page(Msg.of("event.emerald_altar.outrunning"));
                            ctx.illustrate("outrun", () -> {
                                ctx.obtainCard(CommonCards.SPRAINED_ANKLE, false);
                                ctx.page(Msg.of("event.emerald_altar.outrun_done"), ctx.leave());
                            });
                        }),
                EventOption.of(Msg.of("event.emerald_altar.opt.smash"),
                        Msg.of("event.take_damage", "amount", damage), () -> {
                            ctx.page(Msg.of("event.emerald_altar.smashing"));
                            ctx.illustrate("smash:" + damage, () -> {
                                ctx.run().loseHp(damage);
                                ctx.page(Msg.of("event.emerald_altar.smash_done"), ctx.leave());
                            });
                        }),
                EventOption.of(Msg.of("event.emerald_altar.opt.hide"),
                        Msg.of("event.lose_max_hp", "amount", maxHpLoss), () -> {
                            ctx.page(Msg.of("event.emerald_altar.hiding"));
                            ctx.illustrate("hide:" + maxHpLoss, () -> {
                                ctx.run().setMaxHp(ctx.run().maxHp() - maxHpLoss);
                                ctx.page(Msg.of("event.emerald_altar.hide_done"), ctx.leave());
                            });
                        }));
    }

    /** Living Wall, after the card pick: the socket by the chosen word shows what it did. */
    private static void mural(EventContext ctx, String detail, Msg word, Msg result) {
        ctx.page(Msg.of("event.hidden_palace_mural.pressing", "word", word));
        ctx.illustrate(detail, () -> ctx.page(result, ctx.leave()));
    }

    /** Cursed Tome: reading tablet {@code tablet} lights its carvings, then takes its toll. */
    private static void readTablet(EventContext ctx, int tablet, int hp, Runnable then) {
        ctx.page(Msg.of("event.echidna_tablets.reading"));
        ctx.illustrate("read:" + tablet + ":" + hp, () -> {
            ctx.run().loseHp(hp);
            then.run();
        });
    }

    private static void lastTablet(EventContext ctx) {
        ctx.page(Msg.of("event.echidna_tablets.last"),
                EventOption.of(Msg.of("event.echidna_tablets.opt.take"),
                        Msg.of("event.echidna_tablets.opt.take.detail",
                                "relic", Msg.of(TextKeys.relicName(Relics.ANCIENT_TABLET))), () -> {
                            ctx.page(Msg.of("event.echidna_tablets.taking"));
                            ctx.illustrate("take:10", () -> {
                                ctx.run().loseHp(10);
                                ctx.obtainRelic(Relics.ANCIENT_TABLET);
                                ctx.page(Msg.of("event.echidna_tablets.taken"), ctx.leave());
                            });
                        }),
                EventOption.of(Msg.of("event.echidna_tablets.opt.stop"),
                        Msg.of("event.lose_hp", "amount", 3), () -> {
                            ctx.page(Msg.of("event.echidna_tablets.stopping"));
                            ctx.illustrate("stop:3", () -> {
                                ctx.run().loseHp(3);
                                ctx.page(Msg.of("event.echidna_tablets.stopped"), ctx.leave());
                            });
                        }));
    }

    /** The card in {@code before} that is no longer in {@code after} (the one just removed), or null. */
    private static Card leftDeck(List<Card> before, List<Card> after) {
        for (Card card : before) {
            boolean kept = false;
            for (Card other : after) {
                if (other == card) {
                    kept = true;
                    break;
                }
            }
            if (!kept) {
                return card;
            }
        }
        return null;
    }

    /** A card as event pictures read it: its id, "+" when upgraded; empty for none. */
    private static String cardKey(Card card) {
        return card == null ? "" : card.id() + (card.upgraded() ? "+" : "");
    }

    /** Dead Adventurer: each search risks waking the elite buried in the pile. */
    private static void scrapyard(EventContext ctx) {
        List<Reward> loot = new ArrayList<>();
        loot.add(new Reward.Rings(30));
        String relic = ctx.run().takeRelicFromPool(ctx.run().rollRelicTier(ctx.rng()));
        if (relic != null) {
            loot.add(new Reward.RelicReward(relic));
        }
        loot.add(null);
        ctx.rng().shuffle(loot);
        List<EncounterDef> elites = ctx.run().catalog().encounters(ctx.run().act(), EncounterDef.ELITE);
        EncounterDef elite = elites.isEmpty() ? null : ctx.rng().pick(elites);
        searchScrap(ctx, loot, elite, 25, Msg.of("event.badnik_scrapyard.intro"));
    }

    private static void searchScrap(EventContext ctx, List<Reward> loot, EncounterDef elite, int danger, Msg text) {
        if (loot.isEmpty()) {
            ctx.page(Msg.of("event.badnik_scrapyard.clean"), ctx.leave());
            return;
        }
        Msg foe = elite == null ? Msg.of("event.badnik_scrapyard.foe_default")
                : Msg.of(TextKeys.encounterName(elite.id()));
        ctx.page(text,
                EventOption.of(Msg.of("event.badnik_scrapyard.opt.search"),
                        Msg.of("event.badnik_scrapyard.opt.search.detail", "chance", danger, "foe", foe), () -> {
                            if (elite != null && ctx.rng().nextInt(100) < danger) {
                                ctx.page(Msg.of("event.badnik_scrapyard.ambush_wait"));
                                ctx.illustrate("elite:" + elite.id(), () -> {
                                    for (Reward r : loot) {
                                        if (r != null) {
                                            ctx.addReward(r);
                                        }
                                    }
                                    ctx.page(Msg.of("event.badnik_scrapyard.ambush",
                                            "foe", Msg.of(TextKeys.encounterName(elite.id()))),
                                            EventOption.of(Msg.of("event.badnik_scrapyard.opt.fight"), Msg.empty(),
                                                    () -> ctx.fight(elite.id(), null)));
                                });
                                return;
                            }
                            Reward found = loot.remove(0);
                            String detail = found instanceof Reward.Rings rings ? "rings:" + rings.amount()
                                    : found instanceof Reward.RelicReward r ? "relic:" + r.relicId() : "bolts";
                            ctx.page(Msg.of("event.badnik_scrapyard.digging"));
                            ctx.illustrate(detail, () -> {
                                Msg nextText;
                                if (found instanceof Reward.Rings rings) {
                                    ctx.run().gainRings(rings.amount());
                                    nextText = Msg.of("event.badnik_scrapyard.found_rings", "amount", rings.amount());
                                } else if (found instanceof Reward.RelicReward r) {
                                    ctx.obtainRelic(r.relicId());
                                    nextText = Msg.of("event.badnik_scrapyard.found_relic",
                                            "relic", Msg.of(TextKeys.relicName(r.relicId())));
                                } else {
                                    nextText = Msg.of("event.badnik_scrapyard.found_bolts");
                                }
                                searchScrap(ctx, loot, elite, danger + 25, nextText);
                            });
                        }),
                ctx.leave());
    }

    private static void cloggedPipe(EventContext ctx, int damage, int chance, Msg text) {
        ctx.page(text,
                EventOption.of(Msg.of("event.clogged_pipe.opt.reach"),
                        Msg.of("event.clogged_pipe.opt.reach.detail", "damage", damage, "chance", chance), () -> {
                            boolean fatal = ctx.run().hp() <= damage;
                            boolean prize = !fatal && ctx.rng().nextInt(100) < chance;
                            ctx.page(Msg.of("event.clogged_pipe.reaching"));
                            ctx.illustrate((prize ? "prize:" : "cut:") + damage, () -> {
                                ctx.run().loseHp(damage);
                                if (ctx.run().dead()) {
                                    ctx.finish();
                                    return;
                                }
                                if (prize) {
                                    String relicId = ctx.obtainRandomRelic();
                                    if (relicId == null) {
                                        ctx.page(Msg.of("event.clogged_pipe.prize_none"), ctx.leave());
                                    } else {
                                        ctx.page(Msg.of("event.clogged_pipe.prize_relic",
                                                "relic", Msg.of(TextKeys.relicName(relicId))), ctx.leave());
                                    }
                                } else {
                                    cloggedPipe(ctx, damage + 1, chance + 10, Msg.of("event.clogged_pipe.cut"));
                                }
                            });
                        }),
                ctx.leave());
    }

    /** What the fire gives back for {@code card}, for its picture: HP healed, or Max HP for a rare card. */
    private static int campfireGain(RunState run, Card card) {
        return switch (card.rarity()) {
            case CardRarity.CURSE, CardRarity.BASIC -> 0;
            case CardRarity.UNCOMMON -> run.maxHp() - run.hp();
            case CardRarity.RARE -> 10;
            default -> Math.min(5, run.maxHp() - run.hp());
        };
    }

    private static Msg campfire(EventContext ctx, Card card) {
        RunState run = ctx.run();
        switch (card.rarity()) {
            case CardRarity.CURSE -> {
                String relicId = ctx.obtainRelicOfTier(RelicTier.COMMON);
                return relicId == null ? Msg.of("event.flicky_campfire.result.curse_none")
                        : Msg.of("event.flicky_campfire.result.curse_relic", "relic", Msg.of(TextKeys.relicName(relicId)));
            }
            case CardRarity.BASIC -> {
                return Msg.of("event.flicky_campfire.result.basic");
            }
            case CardRarity.UNCOMMON -> {
                run.heal(run.maxHp());
                return Msg.of("event.flicky_campfire.result.uncommon");
            }
            case CardRarity.RARE -> {
                run.gainMaxHp(10);
                run.heal(run.maxHp());
                return Msg.of("event.flicky_campfire.result.rare");
            }
            default -> {
                run.heal(5);
                return Msg.of("event.flicky_campfire.result.common");
            }
        }
    }

    private static PotionDef randomPotion(EventContext ctx) {
        int roll = ctx.rng().nextInt(100);
        String rarity = roll < 65 ? CardRarity.COMMON : roll < 90 ? CardRarity.UNCOMMON : CardRarity.RARE;
        List<PotionDef> pool = ctx.run().catalog().potions(rarity);
        if (pool.isEmpty()) {
            pool = ctx.run().catalog().potions(CardRarity.COMMON);
        }
        return pool.isEmpty() ? null : ctx.rng().pick(pool);
    }

    private static List<Relic> tradableRelics(RunState run) {
        List<Relic> list = new ArrayList<>();
        for (Relic r : run.relics()) {
            if (!r.tier().equals(RelicTier.STARTER) && !r.tier().equals(RelicTier.BOSS)
                    && !r.id().equals(Relics.COLLECTORS_BADGE)) {
                list.add(r);
            }
        }
        return list;
    }

    private static EventOption trade(EventContext ctx, Relic relic) {
        return EventOption.of(Msg.of("event.collector.opt.trade"),
                Msg.of("event.collector.opt.trade.detail", "relic", relic.nameMsg(),
                        "badge", Msg.of(TextKeys.relicName(Relics.COLLECTORS_BADGE))), () -> {
                    ctx.page(Msg.of("event.collector.trading", "relic", relic.nameMsg()));
                    ctx.illustrate("trade:" + relic.id(), () -> {
                        ctx.run().loseRelic(relic.id());
                        ctx.obtainRelic(Relics.COLLECTORS_BADGE);
                        ctx.page(Msg.of("event.collector.traded"), ctx.leave());
                    });
                });
    }

    /** How an event's picture is told a card: its id, with "+" when upgraded. */
    private static String named(Card card) {
        return card.id() + (card.upgraded() ? "+" : "");
    }

    /** The first of {@code before} that has since been upgraded (the card an upgrade choice picked), or null. */
    private static Card firstUpgraded(List<Card> before) {
        for (Card card : before) {
            if (card.upgraded()) {
                return card;
            }
        }
        return null;
    }

    private static List<Card> basicAttacks(RunState run) {
        List<Card> list = new ArrayList<>();
        for (Card card : run.deck()) {
            if (card.rarity().equals(CardRarity.BASIC) && card.type().equals(CardType.ATTACK)) {
                list.add(card);
            }
        }
        return list;
    }
}
