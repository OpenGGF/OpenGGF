package com.openggf.game;

import com.openggf.architecture.CompositionRoot;
import com.openggf.audio.AudioManager;
import com.openggf.audio.GameAudioProfile;
import com.openggf.audio.GameMusic;
import com.openggf.audio.GameSound;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.sprites.art.PlayerSpriteArtProvider;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomManager;
import com.openggf.sprites.art.SpindashDustArtProvider;
import com.openggf.game.competition.NativeCompetitionRoster;
import com.openggf.game.internal.HostedGameDonor;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.session.SessionManager;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.rules.CrossGamePolicyComposer;
import com.openggf.game.rules.GamePolicies;
import com.openggf.graphics.RenderContext;
import com.openggf.level.Palette;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.animation.AnimationTranslator;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SuperStateController;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Loads donated player art, abilities and effects while the host owns levels,
 * collision, objects and the main audio source.
 *
 * <p>Singleton. Activated via {@code CROSS_GAME_FEATURES_ENABLED} config key.
 * The donor ROM is opened as a secondary ROM (no module detection side-effect).
 */
@CompositionRoot
@com.openggf.game.ModApi
public class CrossGameFeatureProvider implements PlayerSpriteArtProvider, SpindashDustArtProvider {
    private static final Logger LOGGER = Logger.getLogger(CrossGameFeatureProvider.class.getName());
    private static final CanonicalAnimation[] REQUIRED_TAILS_FLIGHT_ANIMATIONS = {
            CanonicalAnimation.TAILS_FLY,
            CanonicalAnimation.TAILS_FLY_ASCEND,
            CanonicalAnimation.TAILS_FLY_CARRY,
            CanonicalAnimation.TAILS_FLY_CARRY_ASCEND,
            CanonicalAnimation.TAILS_FLY_TIRED,
            CanonicalAnimation.TAILS_SWIM,
            CanonicalAnimation.TAILS_SWIM_ASCEND,
            CanonicalAnimation.TAILS_SWIM_CARRY,
            CanonicalAnimation.TAILS_SWIM_TIRED
    };

    private static CrossGameFeatureProvider instance;

    private GameId donorGameId;
    private RomByteReader donorReader;
    private CrossGameDonorProvider donorProvider;
    private final Map<CharacterKey, CharacterPresentation.SignFrame> signBoards = new java.util.HashMap<>();
    private HostedGameDonor hostedDonor;
    private PlayerSpriteArtProvider donorPlayerArtProvider;
    private SpindashDustArtProvider donorDustArtProvider;
    private GameAudioProfile donorAudioProfile;
    private SmpsLoader donorSmpsLoader;
    private DacData donorDacData;
    private GamePolicies hybridPolicies;
    private GamePolicies presetWithoutPeelOutSpeed;
    private GamePolicies sourcePolicies;
    private Map<GameSound, Integer> sourceSounds = Map.of();
    private TeamDonations team;

    TeamDonations team() { return team; }
    GameAudioProfile sourceAudio() { return donorAudioProfile; }
    private RenderContext donorRenderContext;
    private PlayerSpriteRenderer instaShieldRenderer;
    private final com.openggf.sprites.render.ShieldPatternBanks instaShieldBanks =
            new com.openggf.sprites.render.ShieldPatternBanks();
    private SpriteArtSet instaShieldArtSet;
    private ObjectArtProvider effectArt;
    private DonorCapabilities donorCapabilities;
    private final Map<CanonicalAnimation, Integer> familyAnimationIds = new java.util.EnumMap<>(CanonicalAnimation.class);
    private static final int FAMILY_ANIMATION_BASE = 0x200;

    @EngineOnly
    public int resolveFamilyAnimation(CanonicalAnimation animation) {
        Integer exact = familyAnimationIds.get(animation);
        if (exact != null) return exact;
        var family = AnimationFamilies.familyOf(animation);
        Integer preferred = familyAnimationIds.get(family);
        if (preferred != null) return preferred;
        for (var entry : familyAnimationIds.entrySet())
            if (AnimationFamilies.familyOf(entry.getKey()) == family) return entry.getValue();
        return -1;
    }

    /** Canonical requests address the loaded donor art, including families absent from the host. */
    @EngineOnly
    public int resolveDonatedAnimation(CanonicalAnimation animation) {
        int family = resolveFamilyAnimation(animation);
        return family >= 0 ? family : resolveDonorNativeAnimation(animation);
    }

    /**
     * The donor's own number for a pose of a built-in character it supplies, as the donor's module
     * resolves it at home. Only Sonic has host scripts rebuilt on donor art; a donated Tails or
     * Knuckles wears the donor's scripts as loaded, and the host's numbering does not describe them.
     *
     * @return the donor's animation ID, or -1 when the donor has no such character or pose
     */
    int resolveDonorAnimation(CharacterKey character, CanonicalAnimation animation) {
        if (donorCapabilities == null || character == null || !character.isBuiltin()) return -1;
        PlayerCharacter archetype = CharacterKey.TAILS.equals(character) ? PlayerCharacter.TAILS_ALONE
                : CharacterKey.KNUCKLES.equals(character) ? PlayerCharacter.KNUCKLES
                : PlayerCharacter.SONIC_ALONE;
        if (!donorCapabilities.getPlayableCharacters().contains(archetype)) return -1;
        var vocabulary = donorCapabilities.forPlayableCharacter(archetype);
        int id = vocabulary.resolveNativeId(animation);
        if (id >= 0) return id;
        var fallback = vocabulary.getAnimationFallbacks().get(animation);
        return fallback == null ? id : vocabulary.resolveNativeId(fallback);
    }

    private int resolveDonorNativeAnimation(CanonicalAnimation animation) {
        if (donorCapabilities == null) return -1;
        int nativeId = donorCapabilities.resolveNativeId(animation);
        if (nativeId >= 0) return nativeId;
        var fallback = donorCapabilities.getAnimationFallbacks().get(animation);
        return fallback == null ? -1 : donorCapabilities.resolveNativeId(fallback);
    }

    private boolean active;
    private final RomManager romManager;
    private final SonicConfigurationService configService;

    private CrossGameFeatureProvider() {
        this(null, null);
    }

    CrossGameFeatureProvider(RomManager romManager, SonicConfigurationService configService) {
        this.romManager = romManager;
        this.configService = configService;
    }

    private RomManager romManager() {
        return romManager != null ? romManager : GameServices.rom();
    }

    private SonicConfigurationService configService() {
        return configService != null ? configService : GameServices.configuration();
    }

    @com.openggf.game.EngineOnly
    public static synchronized CrossGameFeatureProvider getInstance() {
        if (instance == null) {
            instance = new CrossGameFeatureProvider();
        }
        return instance;
    }

    /**
     * Initializes the provider from the donor game's configured media.
     *
     * @throws IOException if the donor media cannot be opened
     */
    public void initialize(String donorGameCode) throws IOException {
        if (!GameServices.module().supportsCrossGameHost()) {
            close();
            throw new IOException("Cross-game donation is unsupported by host " + GameServices.module().getIdentifier()
                    + ": native animation-family composition is not available");
        }
        close();
        if (DonationPlan.CUSTOM.equalsIgnoreCase(donorGameCode)) {
            initializeTeam();
            return;
        }
        GameId requestedDonor = GameId.fromCode(donorGameCode);
        if (requestedDonor == resolveHostGameId()) {
            LOGGER.info("Donor same as host (" + requestedDonor.code() + "), donation disabled");
            return;
        }

        openSource(requestedDonor, null);
    }

    private void initializeTeam() throws IOException {
        var config = configService();
        DonationPlan plan;
        try {
            plan = DonationPlan.configured(resolveHostGameId(), config);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid custom donation: " + invalid.getMessage(), invalid);
        }
        // An existing save can select a different leader and therefore run without the host patch.
        boolean configuredLeader = plan.members().getFirst().character().persisted()
                .equals(ActiveGameplayTeamResolver.resolveMainCharacterCode(config));
        if (configuredLeader && plan.needsHostPatch()
                && !GameServices.module().getDonorCapabilities().getPlayableCharacters().contains(PlayerCharacter.KNUCKLES)) {
            throw new IOException("The selected team requires the Knuckles in Sonic 2 patch");
        }
        var sources = new EnumMap<GameId, CrossGameFeatureProvider>(GameId.class);
        var host = GameServices.module().getPolicies();
        var policies = new EnumMap<GameId, GamePolicies>(GameId.class);
        policies.put(plan.host(), host);
        try {
            for (var game : plan.donors()) {
                var resource = new CrossGameFeatureProvider(romManager(), config);
                sources.put(game, resource);
                resource.openSource(game, plan);
                policies.put(game, resource.sourcePolicies);
            }
            // Published runs applied explicit speed choices on the ground only and never
            // inherited speed from a charge move. Resolve this once, before binding the team.
            boolean published = GameplayRunRouting.usesPublishedRunRules();
            var speed = policies.get(plan.speed());
            var sharedSpeed = published ? CrossGamePolicyComposer.donateGroundSpeed(host, speed) : speed;
            boolean automatic = !published && plan.speedOverride() == null;
            List<GamePolicies> selected = plan.members().stream().map(member -> {
                var charge = policies.get(member.charge());
                var playerSpeed = automatic && member.character().equals(CharacterKey.SONIC)
                        && charge.rules().playerCapability().timedChargeMoves()
                        ? CrossGamePolicyComposer.donateGroundSpeed(host, charge) : sharedSpeed;
                return CrossGamePolicyComposer.donateSelected(host, policies.get(member.moves()), charge,
                        policies.get(member.instaShield()), playerSpeed, policies.get(plan.steering()));
            }).toList();
            var shared = CrossGamePolicyComposer.donateSelected(host, host, host, host,
                    sharedSpeed, policies.get(plan.steering()));
            var audio = GameServices.module().getAudioProfile();
            team = new TeamDonations(plan, sources, selected.stream().map(GamePolicies::rules).toList(),
                    shared.rules(), audio == null ? Map.of() : audio.getSoundMap());
            hybridPolicies = configuredLeader ? selected.getFirst() : shared;
            // No source may register cues before every requested medium has opened successfully.
            sources.values().forEach(source -> source.registerDonorAudio(false));
            active = true;
        } catch (IOException | RuntimeException failure) {
            sources.values().forEach(CrossGameFeatureProvider::close);
            close();
            throw failure;
        }
    }

    private void openSource(GameId requestedDonor, DonationPlan plan) throws IOException {
        GameModule donorModule;
        Rom donorRom = null;
        try {
            donorGameId = requestedDonor;
            if (GameModuleRegistry.mediaKind(donorGameId) == GameModuleRegistry.MediaKind.HOSTED_MEDIA) {
                donorModule = GameModuleRegistry.createStockModule(donorGameId);
                var source = donorModule.getGameService(HostedGameDonor.Source.class);
                if (source == null) {
                    throw new IOException("No donor source for " + donorGameId.code());
                }
                hostedDonor = source.load(configService());
                donorCapabilities = hostedDonor.capabilities();
            } else {
                donorRom = romManager().getSecondaryRom(donorGameId.code());
                donorReader = RomByteReader.fromRom(donorRom);
                donorModule = resolveDonorModule(donorRom, donorGameId);
                if (donorModule == null) {
                    throw new IOException("Unable to resolve donor module for " + donorGameId.code());
                }
                donorProvider = donorModule.getCrossGameDonorProvider();
                donorCapabilities = donorProvider == null ? null : donorProvider.getDonorCapabilities();
                if (donorCapabilities == null) {
                    throw new IOException("No donor capabilities for " + donorGameId.code());
                }
            }

            sourcePolicies = donorModule.getPolicies();
            if (plan == null) {
                validatePresetTeam();
            } else {
                for (var member : plan.members()) {
                    if (member.sprites() == requestedDonor || member.moves() == requestedDonor) {
                        requireDonorCharacter(member.character().persisted());
                    }
                }
            }
            donorPlayerArtProvider = hostedDonor == null
                    ? donorProvider.createPlayerArtProvider(donorReader) : hostedDonor.art();
            donorDustArtProvider = donorProvider == null ? null : donorProvider.createSpindashDustArtProvider(donorReader);

            if (plan == null) {
                hybridPolicies = CrossGamePolicyComposer.donatePlayerCapabilities(
                        GameServices.module().getPolicies(), sourcePolicies, donorCapabilities);
                if (donorCapabilities.hasSpindash() && sourcePolicies.rules().playerCapability().timedChargeMoves()
                        && !GameplayRunRouting.usesPublishedRunRules()) {
                    presetWithoutPeelOutSpeed = hybridPolicies;
                    hybridPolicies = CrossGamePolicyComposer.donateGroundSpeed(hybridPolicies, sourcePolicies);
                }
            }
            if (plan == null || plan.members().stream().anyMatch(member -> member.sprites() == requestedDonor
                    || member.moves() == requestedDonor || member.charge() == requestedDonor
                    || member.instaShield() == requestedDonor)) {
                donorRenderContext = RenderContext.getOrCreateDonor(donorGameId);
                String character = plan == null ? ActiveGameplayTeamResolver.resolveMainCharacterCode(configService())
                        : plan.members().stream().filter(m -> m.sprites() == requestedDonor)
                                .map(m -> m.character().persisted()).findFirst().orElse("sonic");
                syncDonorRenderPalette(character);
            }
            if (plan == null || plan.members().stream().anyMatch(member -> member.sound() == requestedDonor
                    || member.moves() == requestedDonor || member.charge() == requestedDonor
                    || member.instaShield() == requestedDonor) || plan.save() == requestedDonor) {
                prepareDonorAudio(donorRom);
                if (plan == null) registerDonorAudio(true);
            }
            if (plan == null || plan.members().stream().anyMatch(member -> member.instaShield() == requestedDonor)) {
                loadInstaShieldArt();
            }

            active = true;
            LOGGER.info("Cross-game feature provider initialized with donor: " + donorGameId.code());
        } catch (IOException | RuntimeException failure) {
            close();
            throw failure;
        }
    }

    private void validatePresetTeam() {
        requireDonorCharacter(ActiveGameplayTeamResolver.resolveMainCharacterCode(configService()));
        // Validate the requested team before the donor is active. Applying
        // the live art filter here would drop the very characters it adds.
        for (String companion : ActiveGameplayTeamResolver.requestedSidekicks(configService())) {
            // Native scripted followers retain host-owned art. Admission here precedes
            // their registration, so do not reject a character the host supplies.
            var host = GameServices.module().getDonorCapabilities();
            var character = builtinArchetype(companion);
            if (host == null || character == null || !host.getPlayableCharacters().contains(character))
                requireDonorCharacter(companion);
        }
    }

    /**
     * Returns true if the cross-game feature provider is initialized and active.
     * Sonic 2's two-player acts, including the title screen's first demo, always use the
     * cartridge's own Sonic and Tails: their tile loads read the ROM's own frame tables.
     */
    public static boolean isActive() {
        return instance != null && instance.active
                && NativeCompetitionRoster.from(SessionManager.getCurrentWorldSession()) == null;
    }

    /**
     * Returns true if the cross-game feature provider is active and the donor
     * game is Sonic 3&amp;K. Used to gate features that require S3K donation
     * specifically (e.g., donated data select presentation).
     */
    public static boolean isS3kDonorActive() {
        return isActive() && (instance.team == null ? instance.donorGameId == GameId.S3K
                : instance.team.plan().host() != GameId.S3K && instance.team.plan().save() == GameId.S3K);
    }

    @Override
    public SpriteArtSet loadPlayerSpriteArt(String characterCode) throws IOException {
        syncDonorRenderPalette(characterCode);
        if (donorCapabilities == null) {
            return null;
        }
        if (donorPlayerArtProvider == null) {
            return null;
        }
        requireDonorCharacter(characterCode);
        SpriteArtSet donorArt = donorPlayerArtProvider.loadPlayerSpriteArt(characterCode);
        if (donorArt == null) {
            return donorArt;
        }
        if (characterCode != null && "tails".equalsIgnoreCase(characterCode.trim())
                && donorCapabilities.hasTailsFlight()) {
            validateTailsFlightArtContract(characterCode.trim(), donorArt);
        }
        if (donorArt.animationProfile() == null) {
            return donorArt;
        }
        // Translate the animation profile for host compatibility using the character's own vocabulary
        if (donorArt.animationProfile() instanceof ScriptedVelocityAnimationProfile donorProfile) {
            PlayerCharacter archetype = builtinArchetype(characterCode);
            DonorCapabilities characterCaps = archetype != null
                    ? donorCapabilities.forPlayableCharacter(archetype)
                    : donorCapabilities;
            ScriptedVelocityAnimationProfile translated = AnimationTranslator.translate(
                    characterCaps, donorProfile, donorArt.animationSet());
            if (hostedDonor != null) {
                translated.setPushUsesWalkSpecialHandler(donorProfile.isPushUsesWalkSpecialHandler());
            }
            // Host-owned object scripts borrow phases from the same profile used by creator sheets.
            var scripts = donorArt.animationSet();
            if (active && "sonic".equalsIgnoreCase(characterCode)) {
                familyAnimationIds.clear();
                var host = GameServices.module().getDonorCapabilities();
                var source = GameServices.module().getGameService(com.openggf.game.internal.HostAnimationSource.class);
                if (host != null || source != null) {
                    var nativeHost = source != null ? source.load(characterCode)
                            : host.getPlayerArtProvider(RomByteReader.fromRom(romManager().getRom()))
                                    .loadPlayerSpriteArt(characterCode);
                    if (nativeHost != null) {
                        var donated = new com.openggf.sprites.animation.SpriteAnimationSet();
                        scripts.getAllScripts().forEach(donated::addScript);
                        AnimationFamilies.donate(source != null ? source.families() : host.getAnimationFamilies(),
                                nativeHost.animationSet(), characterCaps, scripts)
                                .forEach((animation, script) -> {
                                    int id = FAMILY_ANIMATION_BASE + animation.ordinal();
                                    familyAnimationIds.put(animation, id);
                                    donated.addScript(id, script);
                                });
                        scripts = donated;
                        if (nativeHost.animationProfile() instanceof ScriptedVelocityAnimationProfile hostProfile) {
                            // Prepared finite host exits retain the host's deep-idle gate.
                            // Obj01_MdNormal_Checks (s2.asm:36444-36468).
                            if (hostProfile.getBlinkAnimId() >= 0)
                                translated.setBlinkAnimId(resolveFamilyAnimation(CanonicalAnimation.BLINK));
                            if (hostProfile.getGetUpAnimId() >= 0)
                                translated.setGetUpAnimId(resolveFamilyAnimation(CanonicalAnimation.GET_UP));
                        }
                    }
                }
            }
            if ("sonic".equalsIgnoreCase(characterCode)) {
                if (familyAnimationIds.containsKey(CanonicalAnimation.WAIT))
                    translated.setIdleAnimId(familyAnimationIds.get(CanonicalAnimation.WAIT));
                if (familyAnimationIds.containsKey(CanonicalAnimation.HURT))
                    translated.setHurtAnimId(familyAnimationIds.get(CanonicalAnimation.HURT));
                if (familyAnimationIds.containsKey(CanonicalAnimation.BALANCE))
                    translated.setBalanceAnimId(familyAnimationIds.get(CanonicalAnimation.BALANCE));
                if (familyAnimationIds.containsKey(CanonicalAnimation.BALANCE2))
                    translated.setBalance2AnimId(familyAnimationIds.get(CanonicalAnimation.BALANCE2));
                if (familyAnimationIds.containsKey(CanonicalAnimation.BALANCE3))
                    translated.setBalance3AnimId(familyAnimationIds.get(CanonicalAnimation.BALANCE3));
                if (familyAnimationIds.containsKey(CanonicalAnimation.BALANCE4))
                    translated.setBalance4AnimId(familyAnimationIds.get(CanonicalAnimation.BALANCE4));
                int skid = familyAnimationIds.getOrDefault(CanonicalAnimation.SKID,
                        familyAnimationIds.getOrDefault(CanonicalAnimation.STOP, -1));
                if (skid >= 0) translated.setSkidAnimId(skid);
                int slide = familyAnimationIds.getOrDefault(CanonicalAnimation.SLIDE,
                        familyAnimationIds.getOrDefault(CanonicalAnimation.WATER_SLIDE, -1));
                if (slide >= 0) translated.setSlideAnimId(slide);
            }
            if (archetype != null && characterCaps.getAnimationFallbacks().get(CanonicalAnimation.BALANCE3)
                    == CanonicalAnimation.BALANCE) {
                translated.mirrorForwardBalanceWhenFacingAway();
            }
            if ("sonic".equalsIgnoreCase(characterCode)) donorArt = withUprightHang(donorArt, characterCaps);
            return new SpriteArtSet(donorArt.artTiles(), donorArt.mappingFrames(),
                    donorArt.dplcFrames(), donorArt.paletteIndex(), donorArt.basePatternIndex(),
                    donorArt.frameDelay(), donorArt.bankSize(), translated, scripts);
        }
        return donorArt;
    }

    /** Prefer a grip from above. Only a sheet with just a sideways grip needs a quarter turn. */
    private SpriteArtSet withUprightHang(SpriteArtSet art, DonorCapabilities caps) {
        if (!active || art.animationSet() == null) return art;
        var host = GameServices.module().getGameId();
        boolean scripted = host == GameId.S2
                && caps.getAnimationFallbacks().get(CanonicalAnimation.HANG2) == CanonicalAnimation.HANG;
        if (!scripted && host != GameId.S3K) return art;
        for (var pose : List.of(CanonicalAnimation.HANG2, CanonicalAnimation.HANG_POLE, CanonicalAnimation.HANG)) {
            for (var family : caps.getAnimationFamilies().entrySet()) {
                var script = family.getValue().animation() == pose
                        ? art.animationSet().getScript(family.getKey()) : null;
                if (script != null && script.frames().stream().noneMatch(
                        frame -> art.mappingFrames().get(frame).pieces().isEmpty())) {
                    return com.openggf.sprites.art.UprightHangArt.extend(art, script.frames(),
                            pose == CanonicalAnimation.HANG, scripted);
                }
            }
        }
        return art;
    }

    private void validateTailsFlightArtContract(String characterCode, SpriteArtSet donorArt) {
        DonorCapabilities tailsCaps = donorCapabilities.forPlayableCharacter(PlayerCharacter.TAILS_ALONE);
        for (CanonicalAnimation required : REQUIRED_TAILS_FLIGHT_ANIMATIONS) {
            int nativeId = tailsCaps.resolveNativeId(required);
            if (nativeId < 0 || donorArt.animationSet() == null
                    || donorArt.animationSet().getScript(nativeId) == null) {
                String source = donorGameId != null ? donorGameId.code() : "unknown";
                String nativeIdText = nativeId >= 0
                        ? "0x" + Integer.toHexString(nativeId)
                        : Integer.toString(nativeId);
                throw new IllegalStateException("Donor " + source
                        + " character " + characterCode
                        + " is missing required animation " + required
                        + " at native ID " + nativeIdText);
            }
        }
    }

    /**
     * Merges donated Sonic's {@code 0x200+} synthetic family scripts into a donor Super Sonic
     * animation set so the translated profile's family IDs remain valid while Super Sonic is active.
     * Super Sonic's dedicated standing ({@code WAIT}) and balance ({@code BALANCE}) scripts replace
     * normal Sonic's family scripts for those two poses.
     */
    com.openggf.sprites.animation.SpriteAnimationSet adaptSuperAnimationSet(
            com.openggf.sprites.animation.SpriteAnimationSet superAnimSet,
            com.openggf.sprites.animation.SpriteAnimationSet normalAnimSet) {
        if (superAnimSet == null || !active || familyAnimationIds.isEmpty()) {
            return superAnimSet;
        }
        var adapted = new com.openggf.sprites.animation.SpriteAnimationSet();
        superAnimSet.getAllScripts().forEach(adapted::addScript);
        int superWaitId = donorCapabilities != null ? donorCapabilities.resolveNativeId(CanonicalAnimation.WAIT) : -1;
        int superBalanceId = donorCapabilities != null ? donorCapabilities.resolveNativeId(CanonicalAnimation.BALANCE) : -1;
        for (var entry : familyAnimationIds.entrySet()) {
            CanonicalAnimation anim = entry.getKey();
            int familyId = entry.getValue();
            if (anim == CanonicalAnimation.WAIT && superWaitId >= 0 && superAnimSet.getScript(superWaitId) != null) {
                adapted.addScript(familyId, superAnimSet.getScript(superWaitId));
            } else if (anim == CanonicalAnimation.BALANCE && superBalanceId >= 0 && superAnimSet.getScript(superBalanceId) != null) {
                adapted.addScript(familyId, superAnimSet.getScript(superBalanceId));
            } else if (normalAnimSet != null && normalAnimSet.getScript(familyId) != null) {
                adapted.addScript(familyId, normalAnimSet.getScript(familyId));
            } else {
                int nativeFallback = resolveDonorNativeAnimation(anim);
                if (nativeFallback >= 0 && superAnimSet.getScript(nativeFallback) != null) {
                    adapted.addScript(familyId, superAnimSet.getScript(nativeFallback));
                }
            }
        }
        return adapted;
    }

    @Override
    public SpriteArtSet loadSpindashDustArt(String characterCode) throws IOException {
        return donorDustArtProvider == null ? null : donorDustArtProvider.loadSpindashDustArt(characterCode);
    }

    /** A preset can also cover a native follower who does not have Sonic's Peel-Out. */
    GamePolicies presetFor(AbstractPlayableSprite player) {
        if (presetWithoutPeelOutSpeed != null && !CharacterKey.SONIC.equals(player.characterKey())) {
            return presetWithoutPeelOutSpeed;
        }
        return getHybridPolicies();
    }

    /** Host policies with the leader's donated capabilities and movement choices. */
    public GamePolicies getHybridPolicies() {
        return hybridPolicies;
    }

    /**
     * Returns true if the donor game natively includes a sidekick character (e.g., Tails).
     */
    public boolean supportsSidekick() {
        return donorCapabilities != null && donorCapabilities.hasSidekick();
    }

    /**
     * Loads the character palette (palette line 0) from the donor ROM.
     * This provides the correct Sonic/Tails colors for donor sprites
     * without interfering with the base game's level palettes (lines 1-3).
     *
     * @return the donor's character palette, or null if unavailable
     */
    public Palette loadCharacterPalette() {
        return loadCharacterPalette(null);
    }

    /**
     * Loads the character palette from the donor ROM.
     * Knuckles uses a separate palette (Pal_Knuckles); Sonic/Tails share one.
     *
     * @param characterCode the character code ("sonic", "tails", "knuckles"), or null for default
     * @return the donor's character palette, or null if unavailable
     */
    @Override
    public Palette loadCharacterPalette(String characterCode) {
        if (hostedDonor != null) return hostedDonor.characterPalette().deepCopy();
        if (donorProvider == null || donorReader == null) {
            return null;
        }
        return donorProvider.loadCharacterPalette(donorReader, characterCode);
    }

    /**
     * Loads the donor's native underwater character palette when available.
     */
    public Palette loadUnderwaterCharacterPalette(String characterCode) {
        if (hostedDonor != null) return hostedDonor.underwaterPalette().deepCopy();
        if (donorProvider == null || donorReader == null) {
            return null;
        }
        return donorProvider.loadUnderwaterCharacterPalette(donorReader, characterCode);
    }

    /**
     * Returns a palette compatible with the HOST game's palette line 0 layout,
     * but with the donor character's colors. For Knuckles donated from S3K into S2,
     * this returns the S2-compatible Knuckles palette (0x060BEA) which has Knuckles'
     * reds at indices 2-5 but keeps S2's universal colors at indices 6-15.
     *
     * @param characterCode character code
     * @return host-compatible palette, or null if not applicable
     */
    public Palette loadHostCompatiblePalette(String characterCode) {
        if (team != null) {
            var main = team.leadArt(characterCode);
            return main == null ? null : main.loadHostCompatiblePalette(characterCode);
        }
        if (donorProvider == null || donorReader == null) {
            return null;
        }
        return donorProvider.loadHostCompatiblePalette(donorReader, characterCode);
    }

    public RenderContext getDonorRenderContext() {
        return donorRenderContext;
    }

    private void syncDonorRenderPalette(String characterCode) {
        if (donorRenderContext == null) {
            return;
        }
        Palette charPalette = loadCharacterPalette(characterCode);
        if (charPalette != null) {
            donorRenderContext.setPalette(0, charPalette);
        }
        donorRenderContext.setUnderwaterPalette(0, loadUnderwaterCharacterPalette(characterCode));
    }

    private void prepareDonorAudio(Rom donorRom) {
        donorAudioProfile = hostedDonor == null ? donorProvider.getAudioProfile() : hostedDonor.audio();
        if (donorAudioProfile == null) {
            LOGGER.warning("No donor audio profile for: " + donorGameId.code());
            return;
        }

        donorSmpsLoader = hostedDonor == null ? donorAudioProfile.createSmpsLoader(donorRom) : hostedDonor.effects();
        donorDacData = donorSmpsLoader.loadDacData();
    }

    /** Only single-source presets contribute to the global fallback map for host sounds. */
    private void registerDonorAudio(boolean globalFallback) {
        if (donorAudioProfile == null) return;
        AudioManager am = GameServices.audio();
        am.registerDonorLoader(donorGameId.code(), donorSmpsLoader, donorDacData,
                donorAudioProfile.getSequencerConfig(), donorAudioProfile, sourcePolicies.audio());
        Map<GameMusic, Integer> donorMusic = hostedDonor == null ? donorAudioProfile.getMusicMap() : Map.of();
        am.registerDonorMusicMap(donorGameId.code(), donorMusic);

        Map<GameSound, Integer> donorSounds = donorAudioProfile.getSoundMap();
        sourceSounds = donorSounds;
        if (globalFallback) {
            for (Map.Entry<GameSound, Integer> entry : donorSounds.entrySet()) {
                am.registerDonorSound(entry.getKey(), donorGameId.code(), entry.getValue());
            }
        }

        LOGGER.info("Donor audio initialized from " + donorGameId.code()
                + " (" + donorSounds.size() + " sounds, " + donorMusic.size() + " music cues registered)");
    }

    boolean playSourceSound(AudioManager audio, GameSound sound) {
        Integer id = sourceSounds.get(sound);
        if (id == null) return false;
        audio.playDonorSfx(donorGameId.code(), id);
        return true;
    }

    boolean chargeIncludesRollSound() {
        return hostedDonor != null && sourceSounds.get(GameSound.ROLLING) != null
                && sourceSounds.get(GameSound.ROLLING).equals(sourceSounds.get(GameSound.SPINDASH_CHARGE));
    }

    /** A timed charge uses its donor's own FM cues, even when the host maps the same sound. */
    boolean playDonatedChargeSound(AbstractPlayableSprite player, AudioManager audio, GameSound sound) {
        if (!active || hostedDonor == null || player.getGameRules() != hybridPolicies.rules()) return false;
        if (sound != GameSound.SPINDASH_CHARGE && sound != GameSound.SPINDASH_RELEASE
                && sound != GameSound.CHARGE_STOP) return false;
        Integer id = hostedDonor.audio().getSoundMap().get(sound);
        if (id == null) return false;
        audio.playDonorSfx(donorGameId.code(), id);
        return true;
    }

    public String getDonorGameId() {
        return donorGameId == null ? null : donorGameId.code();
    }

    /**
     * Returns true if the donor game uses separate art for Tails' tail appendage (Obj05).
     * S3K has separate Map_Tails_Tail / DPLC_Tails_Tail tables; S2 reuses the main body art.
     */
    public boolean hasSeparateTailsTailArt() {
        return donorProvider != null && donorProvider.hasSeparateTailsTailArt();
    }

    /**
     * Loads the separate tail appendage art set from the donor game.
     * Only valid when {@link #hasSeparateTailsTailArt()} returns true.
     */
    public SpriteArtSet loadTailsTailArt() throws IOException {
        if (donorProvider == null || donorReader == null) {
            return SpriteArtSet.EMPTY;
        }
        return donorProvider.loadTailsTailArt(donorReader);
    }

    /**
     * Creates a Super Sonic state controller using the donor game's implementation
     * and pre-loads ROM data from the donor ROM.
     *
     * @param player the player sprite to attach the controller to
     * @return a donor-game SuperStateController with ROM data pre-loaded, or null
     */
    /**
     * Returns the donor game's shield object factory, or {@code null} when no
     * donor is active or the donor contributes no shield variants. Callers fall
     * back to the host {@link GameModule#getShieldFactory()}.
     */
    public java.util.function.BiFunction<AbstractPlayableSprite, ShieldType,
            com.openggf.level.objects.ShieldObjectInstance> getDonorShieldFactory() {
        if (!active || donorProvider == null) {
            return null;
        }
        return donorProvider.getShieldFactory();
    }

    /**
     * Returns the donor game's insta-shield object factory, or {@code null}
     * when no donor is active or the donor has no insta-shield object.
     */
    public java.util.function.Function<AbstractPlayableSprite,
            com.openggf.level.objects.AbstractObjectInstance> getDonorInstaShieldFactory() {
        if (!active || donorProvider == null) {
            return null;
        }
        return donorProvider.getInstaShieldFactory();
    }

    public SuperStateController createSuperStateController(AbstractPlayableSprite player) {
        if (!active || donorReader == null || donorCapabilities == null || donorProvider == null) {
            return null;
        }
        if (!donorCapabilities.hasSuperTransform()) {
            return null;  // S1 donor: no super transformation
        }
        SuperStateController ctrl = donorProvider.createSuperStateController(player);
        if (ctrl == null) {
            return null;
        }
        // Unreadable art for a supported form must reach the level load owner.
        ctrl.loadRomData(donorReader);
        ctrl.setRomDataPreLoaded(true);
        LOGGER.fine("Created cross-game Super Sonic controller from donor: " + donorGameId.code());
        return ctrl;
    }

    public void resetState() {
        familyAnimationIds.clear();
        close();
    }

    public void close() {
        familyAnimationIds.clear();
        donorGameId = null;
        donorReader = null;
        donorProvider = null;
        signBoards.clear();
        hostedDonor = null;
        donorPlayerArtProvider = null;
        donorDustArtProvider = null;
        donorAudioProfile = null;
        donorSmpsLoader = null;
        donorDacData = null;
        if (team != null) team.sources().values().forEach(CrossGameFeatureProvider::close);
        team = null;
        sourcePolicies = null;
        sourceSounds = Map.of();
        hybridPolicies = null;
        presetWithoutPeelOutSpeed = null;
        donorRenderContext = null;
        instaShieldRenderer = null;
        instaShieldBanks.clear();
        instaShieldArtSet = null;
        effectArt = null;
        donorCapabilities = null;
        active = false;
    }

    java.util.Map<Character, CharacterPresentation.Image> donorNameFont() throws IOException {
        if (!(donorProvider instanceof com.openggf.game.internal.DonorLifeArt art))
            throw new IOException("Donor does not supply name lettering");
        return art.nameFont(romManager().getSecondaryRom(donorGameId.code()));
    }

    com.openggf.game.internal.DonorSuperSonicArt.Presentation superSonicArt(GameModule host) {
        // A moves-only donation leaves the sprite slot on the host. The team root
        // has no donor reader, so ask the cartridge that supplied the sheet.
        var source = donorGameId == null ? host.getCrossGameDonorProvider() : donorProvider;
        if (!(source instanceof com.openggf.game.internal.DonorSuperSonicArt art)) return null;
        try {
            var reader = donorGameId == null ? RomByteReader.fromRom(romManager().getRom()) : donorReader;
            return art.loadSuperSonicArt(reader);
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException("Could not load host Super Sonic art", failure);
        }
    }

    com.openggf.game.internal.DonorLifeArt.FinishArt finishArt(String character) throws IOException {
        return donorProvider instanceof com.openggf.game.internal.DonorLifeArt art
                ? art.finishArt(donorReader, character) : null;
    }

    CharacterPresentation.SignFrame signBoard(CharacterKey character) {
        if (!(donorProvider instanceof com.openggf.game.internal.DonorLifeArt art)) return null;
        return signBoards.computeIfAbsent(character, key -> {
            try {
                return art.signBoard(donorReader, key.persisted());
            } catch (IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
        });
    }

    boolean hasLifeArt() {
        return donorProvider instanceof com.openggf.game.internal.DonorLifeArt;
    }

    com.openggf.level.Pattern[] loadLifeArt(String character) throws IOException {
        if (!(donorProvider instanceof com.openggf.game.internal.DonorLifeArt art))
            throw new IOException("Donor does not supply a life icon");
        return art.lifeArt(donorReader, character);
    }

    static PlayerCharacter builtinArchetype(String characterCode) {
        return switch (characterCode == null ? "" : characterCode.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "sonic" -> PlayerCharacter.SONIC_ALONE;
            case "tails" -> PlayerCharacter.TAILS_ALONE;
            case "knuckles" -> PlayerCharacter.KNUCKLES;
            default -> null;
        };
    }

    boolean suppliesCharacter(CharacterKey character) {
        var archetype = character == null ? null : builtinArchetype(character.persisted());
        return donorCapabilities != null && archetype != null
                && donorCapabilities.getPlayableCharacters().contains(archetype);
    }

    boolean allowsHostedDonorCharacter(String code) {
        PlayerCharacter archetype = builtinArchetype(code);
        return !active || hostedDonor == null || archetype == null
                || donorCapabilities.getPlayableCharacters().contains(archetype);
    }

    private void requireDonorCharacter(String characterCode) {
        String normalized = characterCode == null ? "" : characterCode.trim().toLowerCase(java.util.Locale.ROOT);
        if (java.util.Set.of("sonic", "tails", "knuckles").contains(normalized)) {
            PlayerCharacter character = "tails".equals(normalized) ? PlayerCharacter.TAILS_ALONE
                    : "knuckles".equals(normalized) ? PlayerCharacter.KNUCKLES : PlayerCharacter.SONIC_ALONE;
            if (!donorCapabilities.getPlayableCharacters().contains(character))
                throw new IllegalArgumentException("Donor " + donorGameId.code() + " does not supply " + characterCode);
        }
    }

    private GameId resolveHostGameId() {
        if (GameServices.hasRuntime()) {
            return GameServices.module().getGameId();
        }
        return GameServices.currentOrBootstrapGameModule().getGameId();
    }

    /**
     * Loads insta-shield art tiles, mappings, DPLCs, and animations from the S3K donor ROM.
     * Only runs when the donor is S3K; silently skips for S2 donors.
     */
    private void loadInstaShieldArt() {
        if (donorProvider == null || donorReader == null) {
            return;
        }
        try {
            instaShieldArtSet = donorProvider.loadInstaShieldArt(donorReader);
            if (instaShieldArtSet == null || instaShieldArtSet.isEmpty()) {
                return;
            }
            instaShieldRenderer = new PlayerSpriteRenderer(instaShieldArtSet);
            instaShieldRenderer.setRenderContext(donorRenderContext);

            LOGGER.info("Loaded donor insta-shield art: " + instaShieldArtSet.artTiles().length + " tiles, "
                    + instaShieldArtSet.mappingFrames().size() + " mapping frames");
        } catch (IOException e) {
            LOGGER.warning("Failed to load donor insta-shield art: " + e.getMessage());
        }
    }

    public PlayerSpriteRenderer getInstaShieldRenderer() {
        return instaShieldRenderer;
    }

    ObjectArtProvider effectArt() {
        if (effectArt == null && donorProvider instanceof com.openggf.game.internal.DonorEffectArt source) {
            try {
                effectArt = source.loadEffectArt(romManager().getSecondaryRom(donorGameId.code()), instaShieldBanks);
            } catch (IOException failure) {
                throw new java.io.UncheckedIOException("Loading donated effects", failure);
            }
        }
        return effectArt;
    }

    PlayerSpriteRenderer getOwnedInstaShieldRenderer(AbstractPlayableSprite owner) {
        PlayerSpriteRenderer renderer = instaShieldBanks.renderer(owner, instaShieldArtSet, false);
        if (renderer != null) renderer.setRenderContext(donorRenderContext);
        return renderer;
    }

    /**
     * Owner banks the donor insta-shield could need: one per insta-shield user, the main
     * player included, since these banks never share the host's native shield bank, except
     * that followers after the first sidekick share tiles when that takes fewer banks.
     */
    int instaShieldOwnerBanksRequired(int privateInstaShieldSidekicks, int shareableInstaShieldFollowers,
                                      boolean humanMain, boolean mainInstaShield) {
        if (instaShieldArtSet == null || instaShieldArtSet.isEmpty()) return 0;
        return com.openggf.sprites.render.ShieldPatternBanks.ownerBanksRequired(privateInstaShieldSidekicks,
                shareableInstaShieldFollowers, mainInstaShield, instaShieldArtSet);
    }

    /** Releases every insta-shield owner bank; see {@code ShieldOwnerBankSource#admitShieldOwners}. */
    void admitInstaShieldOwners(java.util.Set<com.openggf.sprites.playable.AbstractPlayableSprite>
                                        shareableInstaShieldFollowers) {
        instaShieldBanks.admit(shareableInstaShieldFollowers, instaShieldArtSet);
    }

    public SpriteArtSet getInstaShieldArtSet() {
        return instaShieldArtSet;
    }

    private GameModule resolveDonorModule(Rom donorRom, GameId expectedGameId) {
        return GameServices.romDetection()
                .detectAndCreateModule(donorRom)
                .filter(module -> module.getGameId() == expectedGameId)
                .orElse(null);
    }
}
