package com.openggf.sprites.render;

import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpritePieceRenderer;

/**
 * Engine-internal access for owners that model a native player VRAM bank and its
 * DPLC command path themselves (for example a dedicated bonus-stage sprite whose
 * ROM routine selects another character's DPLC table). Not part of the Mod API.
 */
public final class PlayerResidentBanks {
    private PlayerResidentBanks() { }

    /** The level owns the lease. Body and tail may draw through the same private rows. */
    public static void bindWorkshopPalette(PlayerSpriteRenderer renderer,
                                           com.openggf.graphics.AppearancePalettes.Block block) {
        renderer.workshopPalette = block;
    }

    /** Literal script poses temporarily use a distinct renderer on the same native sheet.
     * The level still owns the shared leases, including during the last held pose. */
    public static void borrowWorkshopArt(PlayerSpriteRenderer body, PlayerSpriteRenderer script) {
        if (body == null) return;
        script.workshopBank = body.workshopBank;
        script.workshopPalette = body.workshopPalette;
    }

    /** Read the same private Workshop colours as the body when an object sheet owns the life icon. */
    public static int workshopLine(PlayerSpriteRenderer body, int fallback) {
        return body == null || body.workshopPalette == null ? fallback
                : body.resolveRenderPaletteIndex(body.paletteLine());
    }

    public static void shareWorkshopPalette(PlayerSpriteRenderer body, PlayerSpriteRenderer icon) {
        icon.workshopPalette = body.workshopPalette;
    }

    public static WorkshopBank dress(PlayerSpriteRenderer renderer, com.openggf.game.workshop.CharacterRecipe recipe) {
        var parts = recipe == null ? null : com.openggf.game.workshop.WorkshopParts.fit(renderer.presentationArt(), recipe);
        renderer.workshopBank = parts == null ? null : new WorkshopBank(parts);
        return renderer.workshopBank;
    }

    /** The immutable source art, independent of this renderer’s writable mapping bank. */
    public static com.openggf.sprites.art.SpriteArtSet presentationArt(PlayerSpriteRenderer renderer) {
        return renderer.presentationArt();
    }

    /** The visible pose can lag the requested mapping until the bank receives its tiles. */
    public static SpritePieceRenderer.FrameBounds displayedBounds(
            PlayerSpriteRenderer renderer, int requested, boolean hFlip, boolean vFlip) {
        var pose = renderer.poseForDraw(requested, hFlip, vFlip);
        return renderer.getFrameBounds(pose.frame(), pose.hFlip(), pose.vFlip());
    }

    /** The frame a draw of {@code requested} shows now, which can lag it while tiles are queued. */
    public static int displayedFrame(PlayerSpriteRenderer renderer, int requested) {
        return renderer.poseForDraw(requested, false, false).frame();
    }

    /** A sprite table entry needs the mapping and its two orientation bits together. */
    public record Pose(int frame, boolean hFlip, boolean vFlip) { }

    public static void publishPose(PlayerSpriteRenderer renderer, Pose pose) {
        renderer.residentPose = pose;
    }

    /** Semantic world capability, independent of game identity and art addresses. */
    public interface Authority {
        boolean ownsBank(com.openggf.sprites.playable.AbstractPlayableSprite player, Role role);
    }
    public enum Role { BODY, APPENDAGE, ATTACHED_EFFECT }

    /**
     * Exact resident tiles and the renderer's own last-loaded frame. A follower drawing shared
     * art (see {@link SharedPlayableArt}) owns no tiles: its state is which source tile each
     * slot holds, and the shared tiles themselves are never captured or restored.
     */
    public record Snapshot(Pattern[] tiles, int lastFrame, int[] sharedSlots) {
        public Snapshot {
            tiles = copy(tiles);
            sharedSlots = sharedSlots == null ? null : sharedSlots.clone();
        }
        public Snapshot(Pattern[] tiles, int lastFrame) {
            this(tiles, lastFrame, null);
        }
        @Override public int[] sharedSlots() { return sharedSlots == null ? null : sharedSlots.clone(); }
        @Override public Pattern[] tiles() { return copy(tiles); }
    }

    /** Ordinary initialization, draw DPLC and runtime decisions stop publishing; explicit owner writes remain. */
    public static void claim(PlayerSpriteRenderer renderer) {
        requirePrivate(renderer);
        renderer.setResidentBankExternal(true);
    }

    public static boolean claimQueuedBank(PlayerSpriteRenderer renderer) {
        return renderer.claimQueuedBank();
    }

    public static void applyQueuedFrame(PlayerSpriteRenderer renderer, int frame) {
        renderer.applyQueuedFrame(frame);
    }

    /** Submits one frame's cues from {@code source} into the resident bank. */
    public static void load(PlayerSpriteRenderer renderer, SpriteDplcFrame cues, Pattern[] source) {
        requirePrivate(renderer);
        if (cues != null && !cues.requests().isEmpty()) {
            renderer.ensureResidentBankCached();
            renderer.residentBank().applyRequests(cues.requests(), source);
        }
    }

    public static Snapshot capture(PlayerSpriteRenderer renderer) {
        if (SharedPlayableArt.isShared(renderer)) {
            return new Snapshot(new Pattern[0], renderer.residentLastFrame(), renderer.sharedSlots());
        }
        return new Snapshot(renderer.residentBank().copyResident(), renderer.residentLastFrame());
    }

    /** Restores CPU and GPU tiles plus the last-loaded frame, without issuing cues. */
    public static void restore(PlayerSpriteRenderer renderer, Snapshot snapshot) {
        if (SharedPlayableArt.isShared(renderer)) {
            renderer.restoreSharedSlots(snapshot.sharedSlots, snapshot.lastFrame());
            return;
        }
        renderer.ensureResidentBankCached();
        renderer.residentBank().restoreResident(snapshot.tiles);
        renderer.restoreResidentLastFrame(snapshot.lastFrame());
    }

    /** Re-uploads a bank whose atlas indices another renderer used meanwhile. */
    public static void refreshTextures(PlayerSpriteRenderer renderer) {
        // Shared tiles are never overwritten, so they need no refresh.
        if (SharedPlayableArt.isShared(renderer)) return;
        renderer.ensureResidentBankCached();
        renderer.residentBank().refreshTextures();
    }

    /** A shared follower bank has no resident tiles an owner could write. */
    private static void requirePrivate(PlayerSpriteRenderer renderer) {
        if (SharedPlayableArt.isShared(renderer)) {
            throw new IllegalArgumentException("A follower's shared art has no private bank to claim or load");
        }
    }

    private static Pattern[] copy(Pattern[] tiles) {
        Pattern[] copy = new Pattern[tiles.length];
        for (int i = 0; i < tiles.length; i++) {
            copy[i] = new Pattern();
            copy[i].copyFrom(tiles[i]);
        }
        return copy;
    }
}
