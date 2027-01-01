package com.openggf.game.rules;

import com.openggf.game.DonorCapabilities;
import com.openggf.game.GameModule;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.kis2.Kis2GamePatch;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.soniccd.SonicCdGameModule;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * The preset imports declared capabilities. The custom path has narrow additional movement choices. Every
 * host/donor pair the engine can launch is exercised with the donor module's real
 * {@link DonorCapabilities}.
 */
class TestCrossGamePolicyComposer {

    /** Capability fields a donor may supply; every other field stays the host's. */
    private static final Set<String> DONATED_CAPABILITY_FIELDS = Set.of(
            "spindashEnabled", "spindashSpeedTable", "elementalShieldsEnabled",
            "instaShieldEnabled", "tailsFlightEnabled", "lightningShieldEnabled",
            "glideAttacksEnabled", "timedChargeMoves");

    private static List<GameModule> hosts() {
        return List.of(new Sonic1GameModule(), new Sonic2GameModule(), new Sonic3kGameModule(),
                new SonicCdGameModule(),
                new Kis2GamePatch().apply(new Sonic2GameModule(), mock(PatchContext.class)));
    }

    private static List<GameModule> donors() {
        return List.of(new Sonic1GameModule(), new Sonic2GameModule(), new Sonic3kGameModule(),
                new SonicCdGameModule());
    }

    @Test
    void everyHostDonorPairImportsOnlyDeclaredPlayerCapabilities() throws Exception {
        int donatingPairs = 0;
        for (GameModule hostModule : hosts()) {
            for (GameModule donorModule : donors()) {
                if (hostModule.getGameId() == donorModule.getGameId()) {
                    continue; // same-game donation is rejected before composition
                }
                String pair = hostModule.getIdentifier() + " <- " + donorModule.getIdentifier();
                GamePolicies host = hostModule.getPolicies();
                GamePolicies donor = donorModule.getPolicies();
                DonorCapabilities capabilities = donorModule.getDonorCapabilities();

                GamePolicies composed = CrossGamePolicyComposer.donatePlayerCapabilities(
                        host, donor, capabilities);

                if (capabilities == null) {
                    assertSame(host, composed, pair + ": a game that cannot donate leaves the host intact");
                    continue;
                }
                donatingPairs++;
                assertHostGroupsKept(pair, host.rules(), composed.rules());
                assertCapabilities(pair, host.rules().playerCapability(), donor.rules().playerCapability(),
                        capabilities, composed.rules().playerCapability());
            }
        }
        // Every game donates to every host of another game: S1, S3K and Sonic CD reach four
        // hosts each; S2 reaches three, because the KiS2 lock-on host is a Sonic 2 game.
        assertEquals(15, donatingPairs);
    }

    @Test
    void ruleOnlySelectionsLeaveEveryOtherMovementAndHostRuleUntouched() throws Exception {
        for (var module : hosts()) {
            GamePolicies host = module.getPolicies();
            for (var speedModule : donors()) {
                for (var steeringModule : donors()) {
                    var speed = speedModule.getPolicies();
                    var steering = steeringModule.getPolicies();
                    var result = CrossGamePolicyComposer.donateSelected(host, host, host, host, speed, steering);
                    assertSame(host.audio(), result.audio());
                    var original = host.rules();
                    var rules = result.rules();
                    for (var field : GameRules.class.getRecordComponents()) {
                        if (!field.getName().equals("playerMovement")) {
                            assertSame(field.getAccessor().invoke(original), field.getAccessor().invoke(rules), field.getName());
                        }
                    }
                    for (var field : PlayerMovementRules.class.getRecordComponents()) {
                        if (field.getName().equals("air")) continue;
                        var expected = field.getName().equals("inputAlwaysCapsGroundSpeed") ? speed.rules() : original;
                        assertEquals(field.getAccessor().invoke(expected.playerMovement()),
                                field.getAccessor().invoke(rules.playerMovement()), field.getName());
                    }
                    for (var field : PlayerAirMovementRules.class.getRecordComponents()) {
                        var expected = switch (field.getName()) {
                            case "rollJumpKeepsAirControl" -> steering.rules();
                            case "airSuperspeedPreserved" -> speed.rules();
                            default -> original;
                        };
                        assertEquals(field.getAccessor().invoke(expected.playerMovement().air()),
                                field.getAccessor().invoke(rules.playerMovement().air()), field.getName());
                    }
                }
            }
        }
    }

    @Test
    void absentCapabilitiesReturnTheHostAndMissingPoliciesFail() {
        GamePolicies host = new Sonic2GameModule().getPolicies();
        GamePolicies donor = new Sonic3kGameModule().getPolicies();
        assertSame(host, CrossGamePolicyComposer.donatePlayerCapabilities(host, donor, null));
        DonorCapabilities capabilities = new Sonic3kGameModule().getDonorCapabilities();
        assertThrows(IllegalArgumentException.class,
                () -> CrossGamePolicyComposer.donatePlayerCapabilities(null, donor, capabilities));
        assertThrows(IllegalArgumentException.class,
                () -> CrossGamePolicyComposer.donatePlayerCapabilities(host, null, capabilities));
    }

    /** A character that has not left its game keeps its moves. The next game's world rules already apply. */
    @Test
    void carriedMovesKeepEveryWorldRuleOfTheHost() {
        GamePolicies host = new Sonic2GameModule().getPolicies();
        GamePolicies moves = new Sonic3kGameModule().getPolicies();
        GameRules carried = CrossGamePolicyComposer.carryMoves(host.rules(), moves.rules());
        assertSame(moves.rules().playerCapability(), carried.playerCapability());
        assertSame(moves.rules().playerMovement().air(), carried.playerMovement().air());
        assertSame(host.rules().playerMovement().levelBoundary(), carried.playerMovement().levelBoundary());
        assertSame(host.rules().collision(), carried.collision());
        assertSame(host.rules().camera(), carried.camera());
        assertSame(host.rules().powerUp(), carried.powerUp());
    }

    /**
     * A caller cannot express "the donor's collision (or camera, ring, audio...) under
     * this host": every public entry point takes only whole policies or rule sets and
     * the preset's capability declaration, and the aggregate has no category-replacement method.
     */
    @Test
    void invalidCategoryMixturesAreNotRepresentableThroughThePublicComposer() {
        List<Method> publicMethods = Arrays.stream(CrossGamePolicyComposer.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .toList();
        assertEquals(4, publicMethods.size(), publicMethods.toString());
        for (Method method : publicMethods) {
            var expected = switch (method.getName()) {
                case "donateSelected" -> java.util.Collections.nCopies(6, GamePolicies.class);
                case "donateGroundSpeed" -> List.of(GamePolicies.class, GamePolicies.class);
                case "donatePlayerCapabilities" -> List.of(GamePolicies.class, GamePolicies.class, DonorCapabilities.class);
                case "carryMoves" -> List.of(GameRules.class, GameRules.class);
                default -> throw new AssertionError(method);
            };
            assertEquals(expected, List.of(method.getParameterTypes()));
            assertEquals(method.getName().equals("carryMoves") ? GameRules.class : GamePolicies.class, method.getReturnType());
        }
        assertEquals(0, CrossGamePolicyComposer.class.getConstructors().length, "no instances");

        Set<String> accessors = Arrays.stream(GamePolicies.class.getRecordComponents())
                .map(RecordComponent::getName)
                .collect(java.util.stream.Collectors.toSet());
        for (Method method : GamePolicies.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers())) continue;
            String name = method.getName();
            assertTrue(accessors.contains(name) || Set.of("equals", "hashCode", "toString").contains(name),
                    "GamePolicies exposes no withers or replacement helpers: " + method);
            assertTrue(!Modifier.isStatic(method.getModifiers()), "no static composition on the record: " + method);
        }
        assertEquals(1, GamePolicies.class.getConstructors().length,
                "only the canonical constructor builds policies");
    }

    private static void assertHostGroupsKept(String pair, GameRules host, GameRules composed) throws Exception {
        for (RecordComponent component : GameRules.class.getRecordComponents()) {
            if (component.getName().equals("playerCapability")) continue;
            assertSame(component.getAccessor().invoke(host), component.getAccessor().invoke(composed),
                    pair + ": host keeps " + component.getName());
        }
    }

    private static void assertCapabilities(String pair, PlayerCapabilityRules host, PlayerCapabilityRules donor,
            DonorCapabilities capabilities, PlayerCapabilityRules composed) throws Exception {
        // A timed donor (Sonic CD) brings its charge moves instead of the rev dash.
        boolean timedDash = capabilities.hasSpindash() && donor.timedChargeMoves();
        assertEquals(host.timedChargeMoves() || timedDash, composed.timedChargeMoves(), pair);
        assertEquals(capabilities.hasSpindash() && !timedDash, composed.spindashEnabled(), pair);
        if (capabilities.hasSpindash() && !timedDash) {
            assertArrayEquals(donor.spindashSpeedTable(), composed.spindashSpeedTable(), pair);
        } else {
            assertNull(composed.spindashSpeedTable(), pair);
        }
        assertEquals(capabilities.hasElementalShields(), composed.elementalShieldsEnabled(), pair);
        assertEquals(capabilities.hasElementalShields(), composed.lightningShieldEnabled(), pair);
        assertEquals(capabilities.hasInstaShield(), composed.instaShieldEnabled(), pair);
        assertEquals(capabilities.hasTailsFlight(), composed.tailsFlightEnabled(), pair);
        assertEquals(host.glideAttacksEnabled() || (donor.glideAttacksEnabled()
                        && capabilities.getPlayableCharacters().contains(PlayerCharacter.KNUCKLES)),
                composed.glideAttacksEnabled(), pair);
        for (RecordComponent component : PlayerCapabilityRules.class.getRecordComponents()) {
            if (DONATED_CAPABILITY_FIELDS.contains(component.getName())) continue;
            Object hostValue = component.getAccessor().invoke(host);
            Object composedValue = component.getAccessor().invoke(composed);
            if (hostValue instanceof short[] table) {
                assertArrayEquals(table, (short[]) composedValue, pair + ": host keeps " + component.getName());
            } else {
                assertEquals(hostValue, composedValue, pair + ": host keeps " + component.getName());
            }
        }
    }
}
