package com.openggf.game.launch;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CharacterKey;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.GameId;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A custom launch has one complete choice per roster position, including the leader.
 * The host is a real choice, so a borrowed character can keep native sounds or moves.
 * No preferences are keyed by character name (a team may have several Sonics).
 */
public record DonationPlan(GameId host, List<Member> members, GameId speedOverride, GameId steering, GameId save) {
    public static final String CUSTOM = "custom";

    public DonationPlan {
        requireStock(host);
        members = List.copyOf(members);
        if (members.isEmpty()) throw new IllegalArgumentException("Missing team leader");
        if (speedOverride != null) requireStock(speedOverride);
        requireStock(steering);
        if (save != host && save != GameId.S3K) throw new IllegalArgumentException("Invalid save screen");
        for (int slot = 0; slot < members.size(); slot++) {
            Member member = members.get(slot);
            if (member.character().isBuiltin()) {
                // KiS2 is a host patch, never an extra character supplied by a Sonic 2 donor.
                if (!supports(host, slot, member.source(), member.character())
                        || !supports(host, slot, member.sprites(), member.character())
                        || !supports(host, slot, member.moves(), member.character())) {
                    throw new IllegalArgumentException("Unsupported source for " + member.character());
                }
                if (!member.character().equals(CharacterKey.SONIC)
                        && (member.charge() == GameId.SCD || member.instaShield() != member.moves())) {
                    throw new IllegalArgumentException("Sonic-only ability for " + member.character());
                }
            } else if (!member.equals(new Member(member.character(), host))) {
                throw new IllegalArgumentException("Creator characters supply their own art and moves");
            }
        }
    }

    public record Member(CharacterKey character, GameId source, GameId sprites, GameId moves,
                         GameId sound, GameId charge, GameId instaShield) {
        public Member {
            Objects.requireNonNull(character);
            requireStock(source);
            requireStock(sprites);
            requireStock(moves);
            requireStock(sound);
            requireStock(charge);
            requireStock(instaShield);
        }

        public Member(CharacterKey character, GameId source) {
            this(character, source, source, source, source, source, source);
        }

        public boolean customized() {
            return sprites != source || moves != source || sound != source || charge != moves || instaShield != moves;
        }

        private String encode() {
            return source.code() + override("+sprites", sprites, source) + override("+moves", moves, source)
                    + override("+sound", sound, source) + override("+charge", charge, moves)
                    + override("+shield", instaShield, moves);
        }
    }

    /** The stock roster advertised to Game Setup, also used by save selection. */
    public static List<String> stockCharacters(GameId game) {
        return switch (game) {
            case S2 -> List.of("sonic", "tails");
            case S3K -> List.of("sonic", "tails", "knuckles");
            case S1, SCD -> List.of("sonic");
            case STANDALONE -> List.of();
        };
    }

    public static boolean supplies(GameId game, CharacterKey key) {
        return stockCharacters(game).contains(key.persisted());
    }

    private static boolean supports(GameId host, int slot, GameId source, CharacterKey key) {
        return supplies(source, key) || slot == 0 && source == host && host == GameId.S2
                && key.equals(CharacterKey.KNUCKLES);
    }

    public boolean needsHostPatch() {
        var lead = members.getFirst();
        return host == GameId.S2 && lead.character().equals(CharacterKey.KNUCKLES)
                && (lead.source() == host || lead.sprites() == host || lead.moves() == host);
    }

    /** Opening the editor never changes a profile. Its first edit expands the current preset. */
    public static DonationPlan expand(GameId host, LaunchProfile profile) {
        if (profile.donations() != null) return profile.donations();
        GameId source = "off".equals(profile.crossGameSource()) ? host : GameId.fromCode(profile.crossGameSource());
        List<Member> members = new ArrayList<>();
        for (String code : profile.teamCodes()) {
            CharacterKey key = CharacterKey.parsePersisted(code);
            members.add(new Member(key, supplies(source, key) ? source : host));
        }
        return new DonationPlan(host, members, null, host, source == GameId.S3K ? source : host);
    }

    public DonationPlan withMembers(List<Member> updated) {
        return new DonationPlan(host, updated, speedOverride, steering, save);
    }

    /** The shared rule. Automatic leaves the ground rule open to a player's charge source. */
    public GameId speed() {
        return speedOverride == null ? host : speedOverride;
    }

    public List<String> teamCodes() {
        return members.stream().map(member -> member.character().persisted()).toList();
    }

    public Set<GameId> donors() {
        var games = EnumSet.of(speed(), steering, save);
        for (Member member : members) {
            games.add(member.sprites());
            games.add(member.moves());
            games.add(member.sound());
            games.add(member.charge());
            games.add(member.instaShield());
        }
        games.remove(host);
        return games;
    }

    /** List positions follow mainCharacter then sidekick. Only exceptions to a source are written. */
    public String encode() {
        return members.stream().map(Member::encode).collect(Collectors.joining(","))
                + override(";speed", speedOverride, null) + override(";steer", steering, host) + override(";save", save, host);
    }

    private static String override(String key, GameId value, GameId fallback) {
        return value == fallback ? "" : key + "=" + value.code();
    }

    /** The persistent team is independent of a roster selected on an existing save slot. */
    public static DonationPlan configured(GameId host, SonicConfigurationService config) {
        return parse(host, config.getString(SonicConfiguration.MAIN_CHARACTER_CODE),
                config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE),
                config.getString(SonicConfiguration.CROSS_GAME_DONATIONS));
    }

    public static DonationPlan parse(GameId host, String main, String sidekicks, String raw) {
        var team = new ArrayList<String>();
        team.add(main == null || main.isBlank() ? "sonic" : main.trim());
        if (!"none".equalsIgnoreCase(sidekicks)) team.addAll(ActiveGameplayTeamResolver.parseConfiguredSidekicks(sidekicks));
        return parse(host, team, raw);
    }

    /** Reject the whole selection if malformed. Never shift another player's overrides into its place. */
    public static DonationPlan parse(GameId host, List<String> team, String raw) {
        String[] options = (raw == null ? "" : raw.strip().toLowerCase(Locale.ROOT)).split(";", -1);
        String[] slots = options[0].split(",", -1);
        if (slots.length != team.size()) throw new IllegalArgumentException("Expected one source per team member");
        List<Member> members = new ArrayList<>();
        for (int i = 0; i < slots.length; i++) {
            String[] fields = slots[i].split("\\+", -1);
            GameId source = GameId.fromCode(fields[0].strip());
            var overrides = overrides(fields, Set.of("sprites", "moves", "sound", "charge", "shield"));
            GameId moves = overrides.getOrDefault("moves", source);
            members.add(new Member(CharacterKey.parsePersisted(team.get(i)), source,
                    overrides.getOrDefault("sprites", source), moves, overrides.getOrDefault("sound", source),
                    overrides.getOrDefault("charge", moves), overrides.getOrDefault("shield", moves)));
        }
        var rules = overrides(options, Set.of("speed", "steer", "save"));
        return new DonationPlan(host, members, rules.get("speed"),
                rules.getOrDefault("steer", host), rules.getOrDefault("save", host));
    }

    private static Map<String, GameId> overrides(String[] fields, Set<String> allowed) {
        Map<String, GameId> result = new HashMap<>();
        for (int i = 1; i < fields.length; i++) {
            String[] pair = fields[i].split("=", -1);
            if (pair.length != 2 || !allowed.contains(pair[0].strip())
                    || result.put(pair[0].strip(), GameId.fromCode(pair[1].strip())) != null) {
                throw new IllegalArgumentException("Invalid donation override " + fields[i]);
            }
        }
        return result;
    }

    private static void requireStock(GameId id) {
        if (id == null || id == GameId.STANDALONE) throw new IllegalArgumentException("Expected a stock game");
    }
}
