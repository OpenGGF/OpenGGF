package com.openggf.sprites.render;

import com.openggf.game.GameServices;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Level-art-owned shield banks. Obj_*Shield shares ArtTile_Shield for the native
 * player; every other owner needs one bank because their cursors differ. When team admission
 * finds it cheaper ({@link #sharesInstaShield}), the insta-shield users after the first
 * sidekick instead draw shared tiles (see {@link SharedPlayableArt}), reserved once, from the
 * top of the range down. Admission records those owners ({@link #admit}); the decision never
 * depends on which renderer an owner has installed when its shield first draws.
 * Shield types remain mutually exclusive for one player, including insta-shield.
 */
public final class ShieldPatternBanks {
    // Reserved within TRANSIENT_EFFECTS: +$1000..+$1FFF. Snowboard art starts at +$2000.
    private static final int BASE = PatternAtlasRange.TRANSIENT_EFFECTS.base() + 0x1000;
    private static final int END = BASE + 0x1000;
    // Maximum of the shipped fire/lightning/bubble/insta mapping and DPLC capacities.
    private static final int OWNER_CAPACITY = 36;
    /** Owner banks that fit the reserved range; team admission refuses teams that could need more. */
    public static final int OWNER_BANK_CAPACITY = (END - BASE) / OWNER_CAPACITY;
    private final Map<AbstractPlayableSprite, OwnerBank> owners = new IdentityHashMap<>();
    /** Presentation-only copies (Heroes mode's team shield), each in a virtual bank of its own. */
    private final Map<AbstractPlayableSprite, OwnerBank> presentationOwners = new IdentityHashMap<>();
    private final Map<AbstractPlayableSprite, Map<SpriteArtSet, PlayerSpriteRenderer>> followers =
            new IdentityHashMap<>();
    private int nextBase = BASE;
    /** Lowest ID the shared follower tiles occupy; they grow down from {@link #END}. */
    private int sharedFloor = END;
    private SharedPlayableArt shared = new SharedPlayableArt(this::reserveShared);
    /** The admitted team's owners that draw shared shield tiles. */
    private Set<AbstractPlayableSprite> sharedOwners = Set.of();
    /** The insta-shield art admission proved and costed for {@link #sharedOwners}. */
    private SpriteArtSet sharedArt;
    /** The last art found to show {@link #sharedArt}'s tiles, so the per-frame check is one compare. */
    private SpriteArtSet matchedArt;
    private boolean nativeBankClaimed;

    public PlayerSpriteRenderer renderer(AbstractPlayableSprite owner, SpriteArtSet art) {
        return renderer(owner, art, true);
    }

    /** Donated body art may occupy ArtTile_Shield, so its shield must use virtual space. */
    public PlayerSpriteRenderer renderer(AbstractPlayableSprite owner, SpriteArtSet art, boolean allowNativeBank) {
        if (art == null || owner == null) return null;
        if (art.bankSize() < 0 || art.bankSize() > OWNER_CAPACITY) {
            throw new IllegalArgumentException("Shield art exceeds owner bank capacity: " + art.bankSize());
        }
        // Admission counted this follower's insta-shield as shared tiles, not an owner bank.
        // Any other art it shows was neither proven nor counted for sharing.
        if (sharedOwners.contains(owner) && showsSharedArt(art)) {
            return followers.computeIfAbsent(owner, ignored -> new IdentityHashMap<>())
                    .computeIfAbsent(art, source -> shared.renderer(source, GameServices.graphics()));
        }
        OwnerBank bank = owners.get(owner);
        // Donation can be enabled after initial level boot but before playable-art
        // refresh. Rebind an existing native owner before publishing donated art.
        if (bank != null && !allowNativeBank && bank.base == art.basePatternIndex()) {
            bank = null;
        }
        if (bank == null) {
            int base;
            if (allowNativeBank && !nativeBankClaimed && !owner.isCpuControlled()) {
                nativeBankClaimed = true;
                base = art.basePatternIndex();
            } else {
                if (nextBase > sharedFloor - OWNER_CAPACITY) {
                    throw new IllegalStateException("Shield owner banks exceed reserved effects range");
                }
                base = nextBase;
                nextBase += OWNER_CAPACITY;
            }
            bank = new OwnerBank(base);
            owners.put(owner, bank);
        }
        int base = bank.base;
        PlayerSpriteRenderer renderer = bank.renderers.computeIfAbsent(art, source -> new PlayerSpriteRenderer(new SpriteArtSet(
                source.artTiles(), source.mappingFrames(), source.dplcFrames(), source.paletteIndex(),
                base, source.frameDelay(), source.bankSize(), source.animationProfile(), source.animationSet())));
        // The mutually exclusive type previously displayed at this owner's address
        // may have overwritten the atlas, even when this renderer's frame is unchanged.
        if (bank.lastRenderer != renderer) renderer.invalidateDplcCache();
        bank.lastRenderer = renderer;
        return renderer;
    }

    /**
     * A presentation-only copy of {@code art} for {@code owner}, in a virtual bank of its own so
     * the owner's real shield keeps its bank and DPLC cursor.
     */
    public PlayerSpriteRenderer presentationRenderer(AbstractPlayableSprite owner, SpriteArtSet art) {
        if (art == null || owner == null) return null;
        if (art.bankSize() < 0 || art.bankSize() > OWNER_CAPACITY) {
            throw new IllegalArgumentException("Shield art exceeds owner bank capacity: " + art.bankSize());
        }
        OwnerBank bank = presentationOwners.get(owner);
        if (bank == null) {
            if (nextBase > sharedFloor - OWNER_CAPACITY) {
                throw new IllegalStateException("Shield owner banks exceed reserved effects range");
            }
            bank = new OwnerBank(nextBase);
            nextBase += OWNER_CAPACITY;
            presentationOwners.put(owner, bank);
        }
        int base = bank.base;
        return bank.renderers.computeIfAbsent(art, source -> new PlayerSpriteRenderer(new SpriteArtSet(
                source.artTiles(), source.mappingFrames(), source.dplcFrames(), source.paletteIndex(),
                base, source.frameDelay(), source.bankSize(), source.animationProfile(), source.animationSet())));
    }

    /**
     * Owner banks a team could claim outside the native ArtTile_Shield bank. Sidekicks never
     * hold shields; a CPU sidekick only shows the insta-shield. Each sidekick with
     * {@code SecondaryAbility.INSTA_SHIELD} needs its own bank, except that the followers
     * after the first sidekick share the insta-shield's tiles when that takes fewer banks
     * ({@link #sharesInstaShield}). The main player's shields (monitors, insta-shield,
     * restored or granted) need one more bank only when {@code mainNeedsBank}, i.e. when it
     * cannot use the native bank.
     *
     * @param privateInstaShieldSidekicks   insta-shield sidekicks that always keep a bank (the
     *                                      first sidekick, or one whose bank a native owner
     *                                      models)
     * @param shareableInstaShieldFollowers the other insta-shield sidekicks
     * @param instaShield                   the insta-shield art, or null when it is not loaded
     */
    public static int ownerBanksRequired(int privateInstaShieldSidekicks, int shareableInstaShieldFollowers,
                                         boolean mainNeedsBank, SpriteArtSet instaShield) {
        int followers = Math.max(0, shareableInstaShieldFollowers);
        int followerBanks = sharesInstaShield(instaShield, followers) ? sharedBanks(instaShield) : followers;
        return Math.max(0, privateInstaShieldSidekicks) + (mainNeedsBank ? 1 : 0) + followerBanks;
    }

    /**
     * Heroes mode's worst case for a team of {@code members} whose leader can switch. Banks are
     * keyed by body and released only when team art is admitted again. A switch moves the
     * elemental shield to the new leader, and the native bank stays with its first human owner,
     * so every member may end up holding a virtual bank for a real shield. Each member may also
     * hold one {@link #presentationRenderer presentation} bank for the team's gold shield.
     */
    public static int switchableTeamOwnerBanksRequired(int members) {
        return 2 * Math.max(0, members);
    }

    /**
     * Whether {@code followers} insta-shield users after the first sidekick draw shared tiles:
     * only when the art can be drawn from resident tiles and its tiles, with the pool's blank
     * run, take fewer owner banks than one per follower.
     */
    public static boolean sharesInstaShield(SpriteArtSet instaShield, int followers) {
        return instaShield != null && instaShield.artTiles() != null
                && sharedBanks(instaShield) < followers
                && SharedPlayableArt.drawsWithoutComposites(instaShield);
    }

    private static int sharedBanks(SpriteArtSet art) {
        return (SharedPlayableArt.cost(art) + SharedPlayableArt.BLANK_RUN + OWNER_CAPACITY - 1) / OWNER_CAPACITY;
    }

    /**
     * Releases every owner bank and records the admitted team's insta-shield users after the
     * first sidekick, which share tiles when {@link #sharesInstaShield} holds for them. Banks
     * are keyed by sprite identity, so each team admission releases earlier teams' owners;
     * shield objects fetch their renderer on every update and draw, so current owners rebind
     * on their next frame.
     */
    public void admit(Set<AbstractPlayableSprite> shareableInstaShieldFollowers, SpriteArtSet instaShield) {
        clear();
        Set<AbstractPlayableSprite> owners = Collections.newSetFromMap(new IdentityHashMap<>());
        if (sharesInstaShield(instaShield, shareableInstaShieldFollowers.size())) {
            owners.addAll(shareableInstaShieldFollowers);
        }
        sharedOwners = Collections.unmodifiableSet(owners);
        sharedArt = owners.isEmpty() ? null : instaShield;
        matchedArt = sharedArt;
    }

    /** Whether {@code art} shows the admitted insta-shield's tiles, even after an art reload. */
    private boolean showsSharedArt(SpriteArtSet art) {
        if (sharedArt == null) return false;
        if (art == matchedArt) return true;
        if (!SharedPlayableArt.sameTiles(art, sharedArt) || !SharedPlayableArt.drawsWithoutComposites(art)) return false;
        matchedArt = art;
        return true;
    }

    /**
     * Releases every owner bank and the shared tiles. The admitted team's shared owners stay
     * recorded, since an object-art reload does not re-admit the team; their tiles become
     * resident again on their next shield frame, within the banks admission counted.
     */
    public void clear() {
        owners.clear();
        followers.clear();
        presentationOwners.clear();
        nextBase = BASE;
        sharedFloor = END;
        shared = new SharedPlayableArt(this::reserveShared);
        nativeBankClaimed = false;
    }

    /** Shared tiles take whole owner banks from the top, the admission's unit. */
    private int reserveShared(int count) {
        int banks = (count + OWNER_CAPACITY - 1) / OWNER_CAPACITY;
        int floor = sharedFloor - banks * OWNER_CAPACITY;
        if (floor < nextBase) {
            throw new IllegalStateException("Shield owner banks exceed reserved effects range");
        }
        sharedFloor = floor;
        return floor;
    }

    private static final class OwnerBank {
        final int base;
        PlayerSpriteRenderer lastRenderer;
        final Map<SpriteArtSet, PlayerSpriteRenderer> renderers = new IdentityHashMap<>();
        OwnerBank(int base) { this.base = base; }
    }
}
