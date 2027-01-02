package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.PlayableEntity;
import com.openggf.game.session.WorldSession;
import com.openggf.sprites.Sprite;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Transitional player-participation query layer for object code.
 */
@com.openggf.game.ModApi
public final class ObjectPlayerQuery {
    private final Supplier<? extends PlayableEntity> mainPlayerSource;
    private final Supplier<? extends List<? extends PlayableEntity>> sidekickSource;
    private final com.openggf.game.coop.CoopRoster coop;

    @com.openggf.game.ModApi
    public record NearestPlayerX(PlayableEntity player, int distance) {
    }

    @FunctionalInterface
    @com.openggf.game.ModApi
    public interface PlayerVisitor<C> {
        void visit(C context, PlayableEntity player);
    }

    public ObjectPlayerQuery(Supplier<? extends PlayableEntity> mainPlayerSource,
                             Supplier<? extends List<? extends PlayableEntity>> sidekickSource) {
        this(mainPlayerSource, sidekickSource, null);
    }

    private ObjectPlayerQuery(Supplier<? extends PlayableEntity> mainPlayerSource,
                              Supplier<? extends List<? extends PlayableEntity>> sidekickSource,
                              com.openggf.game.coop.CoopRoster coop) {
        this.coop = coop;
        this.mainPlayerSource = Objects.requireNonNull(mainPlayerSource, "mainPlayerSource");
        this.sidekickSource = Objects.requireNonNull(sidekickSource, "sidekickSource");
    }

    public static ObjectPlayerQuery from(ObjectServices services) {
        Objects.requireNonNull(services, "services");
        return new ObjectPlayerQuery(
                () -> resolveMainPlayer(services),
                services::sidekicks, com.openggf.game.coop.CoopRoster.from(services.worldSession()));
    }

    /** Builds the same policy query for non-object runtime code that owns a sprite manager. */
    public static ObjectPlayerQuery from(SpriteManager spriteManager, PlayableEntity mainPlayer) {
        Objects.requireNonNull(spriteManager, "spriteManager");
        return new ObjectPlayerQuery(() -> mainPlayer, spriteManager::getSidekicks,
                com.openggf.sprites.managers.SpriteManagerInternalAccess.coop(spriteManager));
    }

    public PlayableEntity mainPlayerOrNull() {
        return mainPlayerSource.get();
    }

    public PlayableEntity nativeP2OrNull() {
        List<PlayableEntity> sidekicks = sidekicks();
        return sidekicks.isEmpty() ? null : sidekicks.getFirst();
    }

    public List<PlayableEntity> sidekicks() {
        PlayableEntity main = mainPlayerOrNull();
        List<PlayableEntity> players = uniquePlayers(main, rawSidekicks(), Integer.MAX_VALUE);
        if (!players.isEmpty() && players.getFirst() == main) {
            return List.copyOf(players.subList(1, players.size()));
        }
        return List.copyOf(players);
    }

    public List<PlayableEntity> playersFor(ObjectPlayerParticipationPolicy policy) {
        return playersFor(policy, 0, 0);
    }

    public List<PlayableEntity> playersFor(ObjectPlayerParticipationPolicy policy, int referenceX, int referenceY) {
        Objects.requireNonNull(policy, "policy");
        if (coop != null) {
            // First form the named native set, then filter it. A missing P2 must
            // neither turn P3 into P2 nor change the order used by rewind IDs.
            var active = participantsForRomX(policy);
            active.removeIf(coop::returning);
            if (policy == ObjectPlayerParticipationPolicy.NEAREST_ENGINE_PLAYER) {
                var nearest = nearestUnique(null, active, referenceX, referenceY);
                return nearest == null ? List.of() : List.of(nearest);
            }
            return List.copyOf(active);
        }
        List<PlayableEntity> ordered = switch (policy) {
            case MAIN_ONLY_NATIVE -> uniquePlayers(mainPlayerOrNull(), List.of(), 0);
            case NATIVE_P1_P2 -> uniquePlayers(mainPlayerOrNull(), rawSidekicks(), 1);
            case MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED, ALL_ENGINE_PLAYERS ->
                    uniquePlayers(mainPlayerOrNull(), rawSidekicks(), Integer.MAX_VALUE);
            case NEAREST_ENGINE_PLAYER -> nearestEnginePlayer(referenceX, referenceY);
        };
        return List.copyOf(ordered);
    }

    /** Allocation-free ordered participant traversal for per-frame object hot paths. */
    public <C> void visitPlayers(ObjectPlayerParticipationPolicy policy, C context, PlayerVisitor<? super C> visitor) {
        visitPlayers(policy, 0, 0, context, visitor);
    }

    /** Allocation-free ordered participant traversal, including nearest-player policy support. */
    public <C> void visitPlayers(ObjectPlayerParticipationPolicy policy, int referenceX, int referenceY,
                                 C context, PlayerVisitor<? super C> visitor) {
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(visitor, "visitor");
        if (coop != null) {
            for (var player : playersFor(policy, referenceX, referenceY)) visitor.visit(context, player);
            return;
        }
        PlayableEntity main = mainPlayerOrNull();
        List<? extends PlayableEntity> sidekicks = rawSidekicks();
        if (policy == ObjectPlayerParticipationPolicy.NEAREST_ENGINE_PLAYER) {
            PlayableEntity nearest = nearestUnique(main, sidekicks, referenceX, referenceY);
            if (nearest != null) {
                visitor.visit(context, nearest);
            }
            return;
        }
        if (main != null) {
            visitor.visit(context, main);
        }
        if (policy == ObjectPlayerParticipationPolicy.MAIN_ONLY_NATIVE) {
            return;
        }
        int limit = policy == ObjectPlayerParticipationPolicy.NATIVE_P1_P2 ? 1 : Integer.MAX_VALUE;
        int added = 0;
        for (int i = 0; i < sidekicks.size() && added < limit; i++) {
            PlayableEntity candidate = sidekicks.get(i);
            if (candidate == null || candidate == main || duplicateBefore(sidekicks, i, candidate)) {
                continue;
            }
            visitor.visit(context, candidate);
            added++;
        }
    }

    private static boolean duplicateBefore(
            List<? extends PlayableEntity> players, int end, PlayableEntity candidate) {
        for (int i = 0; i < end; i++) {
            if (players.get(i) == candidate) {
                return true;
            }
        }
        return false;
    }

    private static PlayableEntity nearestUnique(
            PlayableEntity main, List<? extends PlayableEntity> sidekicks, int x, int y) {
        PlayableEntity nearest = main;
        long best = main == null ? Long.MAX_VALUE : distanceSquared(main, x, y);
        for (int i = 0; i < sidekicks.size(); i++) {
            PlayableEntity candidate = sidekicks.get(i);
            if (candidate == null || candidate == main || duplicateBefore(sidekicks, i, candidate)) {
                continue;
            }
            long distance = distanceSquared(candidate, x, y);
            if (distance < best) {
                nearest = candidate;
                best = distance;
            }
        }
        return nearest;
    }

    private static long distanceSquared(PlayableEntity player, int x, int y) {
        long dx = (long) player.getCentreX() - x;
        long dy = (long) player.getCentreY() - y;
        return dx * dx + dy * dy;
    }

    public NearestPlayerX nearestByRomX(ObjectPlayerParticipationPolicy policy, int referenceX) {
        return nearestByRomX(policy, referenceX, player -> true);
    }

    public NearestPlayerX nearestByRomX(ObjectPlayerParticipationPolicy policy,
                                        int referenceX,
                                        Predicate<? super PlayableEntity> playerFilter) {
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(playerFilter, "playerFilter");
        List<PlayableEntity> players = participantsForRomX(policy);
        PlayableEntity nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        for (PlayableEntity player : players) {
            if (coop != null && coop.returning(player)) continue;
            if (!playerFilter.test(player)) {
                continue;
            }
            int distance = romSignedXDistance(referenceX, player.getCentreX());
            if (distance < nearestDistance) {
                nearest = player;
                nearestDistance = distance;
            }
        }
        return new NearestPlayerX(nearest, nearestDistance);
    }

    private List<PlayableEntity> nearestEnginePlayer(int referenceX, int referenceY) {
        PlayableEntity nearest = nearestUnique(mainPlayerOrNull(), rawSidekicks(), referenceX, referenceY);
        return nearest == null ? List.of() : List.of(nearest);
    }

    private List<PlayableEntity> participantsForRomX(ObjectPlayerParticipationPolicy policy) {
        return switch (policy) {
            case MAIN_ONLY_NATIVE -> uniquePlayers(mainPlayerOrNull(), List.of(), 0);
            case NATIVE_P1_P2 -> uniquePlayers(mainPlayerOrNull(), rawSidekicks(), 1);
            case MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED, ALL_ENGINE_PLAYERS, NEAREST_ENGINE_PLAYER ->
                    uniquePlayers(mainPlayerOrNull(), rawSidekicks(), Integer.MAX_VALUE);
        };
    }

    private static int romSignedXDistance(int referenceX, int playerX) {
        int delta = (short) ((referenceX - playerX) & 0xFFFF);
        return Math.abs(delta);
    }

    private List<? extends PlayableEntity> rawSidekicks() {
        List<? extends PlayableEntity> sidekicks = sidekickSource.get();
        return sidekicks != null ? sidekicks : List.of();
    }

    private static List<PlayableEntity> uniquePlayers(PlayableEntity main,
                                                      List<? extends PlayableEntity> sidekicks,
                                                      int sidekickLimit) {
        // Teams are small. Identity scans avoid a map and its backing array on
        // every object query while retaining identity (not equals) semantics.
        ArrayList<PlayableEntity> players = new ArrayList<>(1 + Math.min(sidekicks.size(), sidekickLimit));
        if (main != null) players.add(main);
        int addedSidekicks = 0;
        for (int i = 0; i < sidekicks.size() && addedSidekicks < sidekickLimit; i++) {
            PlayableEntity candidate = sidekicks.get(i);
            if (candidate == null || candidate == main || duplicateBefore(sidekicks, i, candidate)) continue;
            players.add(candidate);
            addedSidekicks++;
        }
        return players;
    }

    private static PlayableEntity resolveMainPlayer(ObjectServices services) {
        SpriteManager spriteManager = services.spriteManager();
        PlayableEntity fromSpriteManager = resolveNamedMainFromSpriteManager(
                spriteManager,
                activeMainCharacterCode(services));
        if (fromSpriteManager == null) {
            fromSpriteManager = resolveFirstNonCpuPlayable(spriteManager);
        }
        if (fromSpriteManager != null) {
            return fromSpriteManager;
        }
        Camera camera = services.camera();
        return camera != null ? camera.getFocusedSprite() : null;
    }

    private static PlayableEntity resolveNamedMainFromSpriteManager(SpriteManager spriteManager, String mainCode) {
        if (spriteManager == null || mainCode == null || mainCode.isBlank()) {
            return null;
        }
        Sprite sprite = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, mainCode);
        if (sprite instanceof AbstractPlayableSprite playable && !playable.isCpuControlled()) {
            return playable;
        }
        return null;
    }

    private static PlayableEntity resolveFirstNonCpuPlayable(SpriteManager spriteManager) {
        if (spriteManager == null) {
            return null;
        }
        for (Sprite sprite : spriteManager.getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite playable && !playable.isCpuControlled()) {
                return playable;
            }
        }
        return null;
    }

    private static String activeMainCharacterCode(ObjectServices services) {
        WorldSession worldSession = services.worldSession();
        if (worldSession != null
                && worldSession.getSaveSessionContext() != null
                && worldSession.getSaveSessionContext().selectedTeam() != null) {
            return worldSession.getSaveSessionContext().selectedTeam().mainCharacter();
        }
        SonicConfigurationService configuration = services.configuration();
        return configuration != null ? configuration.getString(SonicConfiguration.MAIN_CHARACTER_CODE) : null;
    }
}
