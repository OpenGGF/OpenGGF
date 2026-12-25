package com.openggf.game.modzone;

import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.ModApi;

/**
 * Immutable authored runtime choices; null components retain the flat, dry, unrestricted defaults. {@code source}
 * is the stage of the game the level's tiles come from; without one the level brings no zone's object art.
 */
@ModApi
public record ModLevelSettings(StockScrollSource background, Integer waterHeight, GameplayLaunchTeam team,
                               java.util.Map<Rule,Integer> rules, SourceStage source) {
    /** Ability settings use 0 for native, 1 for off and 2 for on. Time is in seconds, -1 disables it. */
    @ModApi
    public enum Rule {
        TIME(-1,600), START_RINGS(0,999), FINISH_RINGS(0,999), FINISH_ENEMIES(0,999),
        WEATHER(0,5), INTENSITY(0,2), WIND(-1,1), DARKNESS(0,1), LOW_GRAVITY(0,1),
        SPIN_DASH(0,2), SHIELD_MOVES(0,2), FLIGHT(0,2), GLIDE(0,2), SUPER(0,2);
        private final int min, max;
        Rule(int min, int max) { this.min=min; this.max=max; }
    }

    public ModLevelSettings(StockScrollSource background, Integer waterHeight, GameplayLaunchTeam team) {
        this(background,waterHeight,team,java.util.Map.of());
    }

    public ModLevelSettings(StockScrollSource background, Integer waterHeight, GameplayLaunchTeam team,
                            java.util.Map<Rule,Integer> rules) {
        this(background,waterHeight,team,rules,null);
    }

    public int value(Rule rule) { return rules.getOrDefault(rule,0); }
    public ModLevelSettings withRule(Rule rule, int value) {
        var next = new java.util.EnumMap<Rule,Integer>(Rule.class);
        next.putAll(rules);
        if (value==0) next.remove(rule); else next.put(rule,value);
        return new ModLevelSettings(background,waterHeight,team,next,source);
    }

    public static final ModLevelSettings DEFAULT = new ModLevelSettings(null, null, null);

    public ModLevelSettings {
        rules = java.util.Map.copyOf(rules);
        rules.forEach((rule,value) -> {
            if (value<rule.min || value>rule.max) throw new IllegalArgumentException("Out of range: "+rule);
        });
        if (waterHeight != null && (waterHeight < Short.MIN_VALUE || waterHeight > Short.MAX_VALUE))
            throw new IllegalArgumentException("Authored water height must fit a signed 16-bit Y coordinate");
    }

    public ModLevelSettings withBackground(StockScrollSource value) {
        return new ModLevelSettings(value, waterHeight, team, rules, source);
    }

    public ModLevelSettings withWaterHeight(Integer height) {
        return new ModLevelSettings(background, height, team, rules, source);
    }

    public ModLevelSettings withTeam(GameplayLaunchTeam value) {
        return new ModLevelSettings(background, waterHeight, value, rules, source);
    }

    public ModLevelSettings withSource(SourceStage value) {
        return new ModLevelSettings(background, waterHeight, team, rules, value);
    }

    /** Host stock zone/act identity, interpreted only by the selected host's capability. */
    @ModApi
    public record StockScrollSource(int zone, int act) {
        public StockScrollSource {
            if (zone < 0 || zone > 255 || act < 0 || act > 255)
                throw new IllegalArgumentException("Stock scroll zone and act must be unsigned bytes");
        }
    }

    /**
     * Where a level's tiles come from. {@code zone} is the number the game's own level data has for the zone and
     * {@code act} counts from 0. With {@code movingTiles} the game keeps redrawing the stage's waterfalls, flowers
     * and other moving tiles and cycles its colours, all but the {@code steadyColors} (palette line * 16 + colour).
     */
    @ModApi
    public record SourceStage(int zone, int act, boolean movingTiles, java.util.List<Integer> steadyColors) {
        public SourceStage(int zone, int act, boolean movingTiles) { this(zone, act, movingTiles, java.util.List.of()); }
        public SourceStage {
            if (zone < 0 || zone > 255 || act < 0 || act > 255)
                throw new IllegalArgumentException("Source zone and act must be unsigned bytes");
            steadyColors = steadyColors.stream().distinct().sorted().toList();
            for (int color : steadyColors) if (color < 0 || color > 63)
                throw new IllegalArgumentException("A steady colour must lie in one of the four palette lines");
        }
        public SourceStage withMovingTiles(boolean value) { return new SourceStage(zone, act, value, steadyColors); }
        public SourceStage withSteadyColors(java.util.List<Integer> value) { return new SourceStage(zone, act, movingTiles, value); }
    }
}
