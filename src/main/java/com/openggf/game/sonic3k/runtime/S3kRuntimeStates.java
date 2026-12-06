package com.openggf.game.sonic3k.runtime;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.zone.ZoneRuntimeRegistry;

import java.util.Optional;

public final class S3kRuntimeStates {
    private S3kRuntimeStates() {
    }

    public static Optional<AizZoneRuntimeState> currentAiz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(AizZoneRuntimeState.class);
    }

    public static Optional<HczZoneRuntimeState> currentHcz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(HczZoneRuntimeState.class);
    }

    public static Optional<FbzZoneRuntimeState> currentFbz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(FbzZoneRuntimeState.class);
    }

    public static Optional<CnzZoneRuntimeState> currentCnz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(CnzZoneRuntimeState.class);
    }

    public static Optional<MgzZoneRuntimeState> currentMgz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(MgzZoneRuntimeState.class);
    }

    public static Optional<IczZoneRuntimeState> currentIcz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(IczZoneRuntimeState.class);
    }

    public static Optional<LbzZoneRuntimeState> currentLbz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(LbzZoneRuntimeState.class);
    }

    public static Optional<MhzZoneRuntimeState> currentMhz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(MhzZoneRuntimeState.class);
    }

    public static Optional<SozZoneRuntimeState> currentSoz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(SozZoneRuntimeState.class);
    }

    public static Optional<HpzZoneRuntimeState> currentHpz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(HpzZoneRuntimeState.class);
    }

    public static Optional<LrzZoneRuntimeState> currentLrz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(LrzZoneRuntimeState.class);
    }

    public static Optional<SszZoneRuntimeState> currentSsz(ZoneRuntimeRegistry registry) {
        return registry == null ? Optional.empty() : registry.currentAs(SszZoneRuntimeState.class);
    }

    public static Optional<DdzZoneRuntimeState> currentDdz(ZoneRuntimeRegistry registry) {
        return registry.currentAs(DdzZoneRuntimeState.class);
    }

    public static Optional<S3kDezZoneRuntimeState> currentDez(ZoneRuntimeRegistry registry) {
        return registry.currentAs(S3kDezZoneRuntimeState.class);
    }

    public static PlayerCharacter resolvePlayerCharacter(ZoneRuntimeRegistry registry,
                                                         SonicConfigurationService config) {
        if (registry != null) {
            var current = registry.current();
            if (current instanceof S3kZoneRuntimeState s3kState) {
                return s3kState.playerCharacter();
            }
        }

        return ActiveGameplayTeamResolver.resolvePlayerCharacter(config);
    }

    /**
     * ROM {@code cmpi.b #2,character_id(a1)}: is the touching player Knuckles?
     *
     * <p>While the session's main leads, the engine answers from Player_mode as it always has
     * (the session main is the session character, so the two agree and behaviour is
     * unchanged). Once Heroes mode hands control to another body, the touching body's own
     * character decides. {@code playerOneLegOnly} models routines whose Player_2 leg has no
     * character test: only the controlled leader (Player_1) can then qualify.
     */
    public static boolean touchingKnuckles(com.openggf.level.objects.ObjectServices services,
                                           com.openggf.game.PlayableEntity player, boolean playerOneLegOnly) {
        var leader = com.openggf.sprites.managers.SpriteManagerInternalAccess
                .controlledLeaderOverride(services.spriteManager());
        if (leader == null) {
            return resolvePlayerCharacter(services.zoneRuntimeRegistry(), services.configuration())
                    == PlayerCharacter.KNUCKLES;
        }
        return (!playerOneLegOnly || player == leader)
                && com.openggf.sprites.playable.PlayableArchetype.isKnuckles(player);
    }

    /** ROM {@code character_id(Player_1)}: is the controlled leader Knuckles? (See {@link #touchingKnuckles}.) */
    public static boolean leaderIsKnuckles(com.openggf.level.objects.ObjectServices services) {
        var leader = com.openggf.sprites.managers.SpriteManagerInternalAccess
                .controlledLeaderOverride(services.spriteManager());
        return touchingKnuckles(services, leader, true);
    }
}
