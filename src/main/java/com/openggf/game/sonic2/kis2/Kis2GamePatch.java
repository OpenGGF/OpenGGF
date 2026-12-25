package com.openggf.game.sonic2.kis2;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomIdentityTable;
import com.openggf.data.RomImageCatalogue;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.patch.GamePatch;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.LogicalRom;
import com.openggf.game.patch.PatchContext;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Knuckles in Sonic 2: the official S&amp;K lock-on program over Sonic 2,
 * implemented from the s2disasm {@code knuckles-in-sonic-2} branch
 * ({@code docs/kis2/BRANCH_DIFFS.md}). Activates when Knuckles is the
 * requested main character for Sonic 2.
 *
 * <p>Tier one requires only the logical S&amp;K ROM. Tier two additionally
 * reads the 256 KiB chip through the {@link LogicalRom#KIS2} lock-on address
 * space when the user-supplied S&amp;K + Sonic 2 dump is available: CNZ
 * layouts, the chip-resident art patches and the chip palettes. Without the
 * dump the patch runs tier one unchanged.
 */
public final class Kis2GamePatch implements GamePatch {

    public static final String ID = Kis2Constants.PATCH_ID;

    /** Whether the checksum identifies a verified full lock-on dump. */
    public static boolean matchesVerifiedDump(String sha1) {
        return RomIdentityTable.knownImages(RomIdentity.KIS2).stream()
                .anyMatch(image -> image.sha1Hex().equalsIgnoreCase(sha1));
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Knuckles in Sonic 2";
    }

    @Override
    public String baseGameId() {
        return "s2";
    }

    @Override
    public boolean activatesFor(GameplayLaunchRequest request) {
        return "knuckles".equals(request.mainCharacter());
    }

    @Override
    public Set<LogicalRom> romPrerequisites() {
        return Set.of(LogicalRom.SK);
    }

    /** The lock-on dump is optional: it upgrades the patch from tier one to tier two. */
    @Override
    public Set<LogicalRom> optionalRomPrerequisites() {
        return Set.of(LogicalRom.KIS2);
    }

    /** Whether this launch can use KiS2 but falls back to tier one without the chip. */
    public boolean usesTierOne(GameplayLaunchRequest request, Supplier<RomImageCatalogue> catalogue) {
        if (!baseGameId().equals(request.gameId()) || !activatesFor(request)) return false;
        RomImageCatalogue roms = catalogue.get();
        if (!roms.isAvailable(RomIdentity.SK)) return false;
        try {
            return roms.open(RomIdentity.KIS2).size() < Kis2Constants.CHIP_WINDOW_END;
        } catch (IOException unavailable) {
            return true;
        }
    }

    @Override
    public List<String> providedMainCharacters() {
        return List.of("knuckles");
    }

    @Override
    public GameModule apply(GameModule base, PatchContext context) {
        // The patch and S3&K both advertise Knuckles. Only the native choice
        // should switch the host's level layouts and character implementation.
        var config = context.configService();
        if (config != null && config.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED)
                && DonationPlan.CUSTOM.equals(config.getString(SonicConfiguration.CROSS_GAME_SOURCE))) {
            try {
                var team = DonationPlan.configured(GameId.S2, config);
                if (team.members().getFirst().character().equals(CharacterKey.KNUCKLES)
                        && !team.needsHostPatch()) return base;
            } catch (IllegalArgumentException invalid) {
                // The launch owner reports invalid direct settings before creating the team.
                return base;
            }
        }
        return new Kis2GameModule(base, context);
    }
}
