package com.openggf.mods.catalogue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * OpenGGF's own mods which some older downloads had inside the game and which players now get from the marketplace.
 * One which a player had switched on is offered again, and keeps its place and its on/off choice.
 */
final class FormerlyBundled {
    /** Names by ID, for a player who is offline. */
    static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("act-practice", "Act Practice"),
            Map.entry("eggmans-sky", "Eggman's Sky"),
            Map.entry("emerald-remix", "Emerald Remix"),
            Map.entry("example-mutators", "Mutator Lab"),
            Map.entry("flappy-tails", "Flappy Tails"),
            Map.entry("hardened-s3k", "Post Two Ambush"),
            Map.entry("hello-scene", "Hello Scene"),
            Map.entry("infinite-sonic", "Infinite Sonic"),
            Map.entry("putt-putt-paradise", "Putt Putt Paradise"),
            Map.entry("robotnik-tower-defense", "Robotnik Tower Defence"),
            Map.entry("second-strike", "Second Strike"),
            Map.entry("sitar-hero", "Sitar Hero"),
            Map.entry("slay-the-robotnik", "Slay the Robotnik"),
            Map.entry("sonic-survivors", "Sonic Survivors"),
            Map.entry("sonic3k-chaos-mode", "Sonic3K Chaos Mode"),
            Map.entry("stageplay-demo", "OpenGGF Stageplay Demo"),
            Map.entry("starfall-frontier", "Starfall Frontier"),
            Map.entry("starpost-valley", "Starpost Valley"),
            Map.entry("super-sonic-bros", "Super Sonic Bros."),
            Map.entry("three-islands", "Three Islands"),
            Map.entry("tractor-factor", "Tractor Factor"),
            Map.entry("typing-of-the-hedgehog", "Typing of the Hedgehog"),
            Map.entry("will-it-run", "Will It Run?"));

    /** The ones the marketplace can't offer yet. Once a signed list has one, that list decides. */
    static Set<String> heldBack = readHeldBack();

    private static Set<String> readHeldBack() {
        try (var in = FormerlyBundled.class.getResourceAsStream("/mod-covers/mods.json")) {
            return ModCatalogue.mapper().readTree(in).required("mods").properties().stream()
                    .filter(mod -> mod.getValue().has("heldBack")).map(Map.Entry::getKey).collect(Collectors.toUnmodifiableSet());
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    private FormerlyBundled() { }
}
