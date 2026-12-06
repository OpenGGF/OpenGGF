package com.openggf.sprites.render;

import com.openggf.graphics.PatternAtlasRange;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Level-art-owned shield banks. Obj_*Shield shares ArtTile_Shield for the native
 * player; the main player and the first sidekick need one bank per owner because their
 * cursors differ. Later followers draw their shield art from shared tiles (see
 * {@link SharedPlayableArt}), reserved once, from the top of the range down, so a team's
 * demand no longer grows with its size.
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
    private final Map<AbstractPlayableSprite, Map<SpriteArtSet, PlayerSpriteRenderer>> followers =
            new IdentityHashMap<>();
    private int nextBase = BASE;
    /** Lowest ID the shared follower tiles occupy; they grow down from {@link #END}. */
    private int sharedFloor = END;
    private SharedPlayableArt shared = new SharedPlayableArt(this::reserveShared);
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
        // A follower whose body draws shared art has no shield bank of its own either.
        if (SharedPlayableArt.isShared(owner.getSpriteRenderer())) {
            return followers.computeIfAbsent(owner, ignored -> new IdentityHashMap<>())
                    .computeIfAbsent(art, source -> shared.renderer(source, owner.getSpriteRenderer().graphics()));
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
     * Owner banks a team could claim outside the native ArtTile_Shield bank. Sidekicks never
     * hold shields; a CPU sidekick only shows the insta-shield. Each sidekick with
     * {@code SecondaryAbility.INSTA_SHIELD} and a private body bank (the first sidekick) needs
     * its own bank; followers with shared body art share the insta-shield's tiles, which count
     * once, as the owner banks they displace. The main player's shields (monitors,
     * insta-shield, restored or granted) need one more bank only when {@code mainNeedsBank},
     * i.e. when it cannot use the native bank.
     *
     * @param privateInstaShieldSidekicks insta-shield sidekicks with a private body bank
     * @param sharedInstaShield           the insta-shield art followers with shared body art
     *                                    show, or null when none of them uses it
     */
    public static int ownerBanksRequired(int privateInstaShieldSidekicks, boolean mainNeedsBank,
                                         SpriteArtSet sharedInstaShield) {
        int shared = sharedInstaShield == null ? 0
                : (SharedPlayableArt.cost(sharedInstaShield) + OWNER_CAPACITY - 1) / OWNER_CAPACITY;
        return Math.max(0, privateInstaShieldSidekicks) + (mainNeedsBank ? 1 : 0) + shared;
    }

    public void clear() {
        owners.clear();
        followers.clear();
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
