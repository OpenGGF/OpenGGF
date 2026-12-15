package com.openggf.graphics;

import com.openggf.game.GameId;
import com.openggf.level.Palette;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-game palette isolation for cross-game sprite rendering.
 *
 * <p>The base game occupies palette lines 0-3. Each donor game gets its own
 * block of 4 palette lines (4-7, 8-11, etc.) so donor sprites render with
 * their own colors without interfering with the base game's palettes.
 *
 * <p>Combines instance state (one game's palette context) with a static
 * registry that manages all active donor contexts.
 */
@com.openggf.game.ModApi
public class RenderContext {

    // --- Static registry ---

    /** Number of palette lines per context (matches Mega Drive's 4 palette lines). */
    public static final int LINES_PER_CONTEXT = 4;

    // A private level can allocate the very same row numbers as the current
    // game. Only the render thread publishes its registry together with its rows.
    private static volatile Registry live = new Registry();

    private static Registry current() {
        var prepared = PreparedLevelGraphics.PALETTES.isBound() ? PreparedLevelGraphics.PALETTES.get() : null;
        return prepared == null ? live : prepared.contexts;
    }

    static void publish(Registry registry) {
        live = registry;
    }

    static final class Registry {
        // Readers can retain a view through a whole upload. Never expose a
        // mutable collection or hold the allocator lock across graphics calls.
        private volatile List<RenderContext> donors = List.of();
        private volatile List<RenderContext> sidekicks = List.of();
        private final Map<Object, Integer> scoped = new IdentityHashMap<>();
        private int highWater = LINES_PER_CONTEXT;
        private volatile int next = LINES_PER_CONTEXT;

        // Allocation and the donor lookup that precedes it share this registry's monitor.
        private RenderContext add(RenderContext context, boolean sidekick) {
            next += LINES_PER_CONTEXT;
            var updated = new ArrayList<>(sidekick ? sidekicks : donors);
            updated.add(context);
            if (sidekick) sidekicks = List.copyOf(updated);
            else donors = List.copyOf(updated);
            return context;
        }

        // Ordinary contexts retain dynamic growth. Private banks share the
        // bounded 64-row texture range and reuse holes after a release.
        synchronized int reserve(Object token) {
            for (int base = LINES_PER_CONTEXT; base < 64; base += LINES_PER_CONTEXT) {
                if (occupied(donors, base) || occupied(sidekicks, base)) continue;
                boolean reserved = false;
                for (int row : scoped.values()) if (row == base) reserved = true;
                if (reserved) continue;
                scoped.put(token, base);
                highWater = Math.max(highWater, base + LINES_PER_CONTEXT);
                next = Math.max(next, highWater);
                return base;
            }
            throw new IllegalStateException("All bounded palette banks are reserved");
        }

        private static boolean occupied(List<RenderContext> contexts, int base) {
            for (var context : contexts) if (context.paletteLineBase == base) return true;
            return false;
        }

        synchronized boolean valid(Object token, int base) {
            Integer row = scoped.get(token);
            return row != null && row == base;
        }

        synchronized void release(Object token) {
            scoped.remove(token);
        }

        synchronized void clearSidekicks() {
            sidekicks = List.of();
            recomputeNext();
        }

        // Shrink only when rebuilding the texture. Otherwise UVs still use
        // the previous height, even after a bank has been returned.
        synchronized void lowerHighWater() {
            highWater = LINES_PER_CONTEXT;
            for (int base : scoped.values()) highWater = Math.max(highWater, base + LINES_PER_CONTEXT);
            recomputeNext();
        }

        private void recomputeNext() {
            int end = highWater;
            for (var ctx : donors) end = Math.max(end, ctx.paletteLineBase + LINES_PER_CONTEXT);
            for (var ctx : sidekicks) end = Math.max(end, ctx.paletteLineBase + LINES_PER_CONTEXT);
            next = end;
        }

        synchronized void reset() {
            donors = List.of();
            sidekicks = List.of();
            scoped.clear();
            highWater = next = LINES_PER_CONTEXT;
        }
    }

    /** A donor shares its four lines with other sprites from the same game. */
    public static RenderContext getOrCreateDonor(GameId gameId) {
        Registry registry = current();
        synchronized (registry) {
            for (var donor : registry.donors) {
                if (donor.gameId == gameId) return donor;
            }
            return registry.add(new RenderContext(gameId, registry.next), false);
        }
    }

    /** Sidekicks each have a separate block, even for the same game. */
    public static RenderContext createSidekickContext(GameId gameId) {
        Registry registry = current();
        synchronized (registry) {
            return registry.add(new RenderContext(gameId, registry.next), true);
        }
    }

    static int reserveScopedPaletteBank(Object token) { return current().reserve(token); }
    static boolean scopedPaletteBankValid(Object token, int base) { return current().valid(token, base); }
    static void releaseScopedPaletteBank(Object token) { current().release(token); }
    static void lowerScopedPaletteHighWater() { current().lowerHighWater(); }

    /**
     * An unregistered context over a reserved bank whose rows its owner composes and uploads
     * itself ({@link AppearancePalettes}); donor/sidekick lookups never see it.
     */
    static RenderContext privateBlock(RenderContext source, int base) {
        return new RenderContext(source == null ? null : source.gameId, base);
    }

    /**
     * Returns the total number of palette lines needed (base + all donors).
     */
    public static int getTotalPaletteLines() {
        return current().next;
    }

    /**
     * Uploads all donor palettes to the GPU palette texture.
     */
    public static void uploadDonorPalettes(GraphicsManager gm) {
        Registry registry = current();
        upload(gm, registry.donors);
        upload(gm, registry.sidekicks);
    }

    private static void upload(GraphicsManager gm, List<RenderContext> contexts) {
        for (RenderContext ctx : contexts) {
            for (int line = 0; line < LINES_PER_CONTEXT; line++) {
                Palette palette = ctx.palettes[line];
                if (palette != null) gm.cachePaletteTexture(palette, ctx.paletteLineBase + line);
            }
        }
    }

    /** Returns an immutable snapshot of the current donor contexts. */
    public static Collection<RenderContext> getDonorContexts() {
        return current().donors;
    }

    /** Returns an immutable snapshot of the current per-sidekick contexts. */
    public static Collection<RenderContext> getSidekickContexts() {
        return current().sidekicks;
    }

    /** Returns a donor-supplied native underwater palette for an expanded row. */
    public static PaletteView getUnderwaterPaletteForEffectiveLine(int effectiveLine) {
        Registry registry = current();
        PaletteView palette = getUnderwaterPaletteForEffectiveLine(registry.donors, effectiveLine);
        return palette != null ? palette : getUnderwaterPaletteForEffectiveLine(registry.sidekicks, effectiveLine);
    }

    private static PaletteView getUnderwaterPaletteForEffectiveLine(
            Collection<RenderContext> contexts, int effectiveLine) {
        for (RenderContext ctx : contexts) {
            int logicalLine = effectiveLine - ctx.paletteLineBase;
            if (logicalLine >= 0 && logicalLine < LINES_PER_CONTEXT) {
                return ctx.underwaterPalettes[logicalLine];
            }
        }
        return null;
    }

    /**
     * Derives an underwater palette for a donor sprite by applying the base
     * game's average normal-to-underwater color shift to each donor color.
     *
     * <p>Uses a global per-channel ratio averaged across all non-transparent
     * colors, rather than per-index ratios. This is necessary because color
     * indices map to completely different things across games (e.g. S1 index 3
     * might be Sonic's blue while the donor's index 3 is Tails' orange).
     *
     * @param donorNormal    the donor's normal (above-water) palette
     * @param normalBase     the base game's normal palette (line 0)
     * @param underwaterBase the base game's underwater palette (line 0)
     * @return a new Palette with underwater-tinted donor colors
     */
    public static Palette deriveUnderwaterPalette(Palette donorNormal,
                                                   Palette normalBase,
                                                   Palette underwaterBase) {
        // Compute global per-channel ratio: avg(underwater) / avg(normal)
        long sumNR = 0, sumNG = 0, sumNB = 0;
        long sumUR = 0, sumUG = 0, sumUB = 0;
        for (int i = 1; i < 16; i++) { // skip index 0 (transparent)
            Palette.Color nb = normalBase.getColor(i);
            Palette.Color ub = underwaterBase.getColor(i);
            int normalRgb = legacyRgb(nb);
            int nbR = normalRgb >>> 16;
            int nbG = (normalRgb >>> 8) & 255;
            int nbB = normalRgb & 255;
            if (UnderwaterPaletteTransform.eligible(nbR, nbG, nbB)) {
                int waterRgb = legacyRgb(ub);
                sumNR += nbR; sumNG += nbG; sumNB += nbB;
                sumUR += waterRgb >>> 16;
                sumUG += (waterRgb >>> 8) & 255;
                sumUB += waterRgb & 255;
            }
        }

        // Ratios scaled by 256 for fixed-point math
        int ratioR = UnderwaterPaletteTransform.ratioX256(sumNR, sumUR);
        int ratioG = UnderwaterPaletteTransform.ratioX256(sumNG, sumUG);
        int ratioB = UnderwaterPaletteTransform.ratioX256(sumNB, sumUB);

        Palette result = new Palette();
        for (int i = 0; i < 16; i++) {
            Palette.Color dn = donorNormal.getColor(i);
            int donorRgb = legacyRgb(dn);
            int dnR = donorRgb >>> 16;
            int dnG = (donorRgb >>> 8) & 255;
            int dnB = donorRgb & 255;

            int r = UnderwaterPaletteTransform.scale(dnR, ratioR);
            int g = UnderwaterPaletteTransform.scale(dnG, ratioG);
            int b = UnderwaterPaletteTransform.scale(dnB, ratioB);

            result.setColor(i, new Palette.Color((byte) r, (byte) g, (byte) b));
        }
        return result;
    }

    private static int legacyRgb(Palette.Color color) {
        return (Byte.toUnsignedInt(color.r) << 16)
                | (Byte.toUnsignedInt(color.g) << 8)
                | Byte.toUnsignedInt(color.b);
    }

    /**
     * Clears all sidekick palette contexts and reclaims their palette line slots.
     * Called at the start of each level load to prevent accumulation.
     */
    public static void clearSidekickContexts() {
        current().clearSidekicks();
    }

    /** Clears the current world's contexts on game reset or engine cleanup. */
    public static void reset() {
        current().reset();
    }

    // --- Instance state ---

    private final GameId gameId;
    private final int paletteLineBase;
    private final Palette[] palettes = new Palette[LINES_PER_CONTEXT];
    private final PaletteView[] underwaterPalettes = new PaletteView[LINES_PER_CONTEXT];

    private RenderContext(GameId gameId, int paletteLineBase) {
        this.gameId = gameId;
        this.paletteLineBase = paletteLineBase;
    }

    public GameId getGameId() {
        return gameId;
    }

    public int getPaletteLineBase() {
        return paletteLineBase;
    }

    /**
     * Maps a logical palette line (0-3) to the effective line in the
     * expanded palette texture.
     */
    public int getEffectivePaletteLine(int logical) {
        return paletteLineBase + logical;
    }

    public void setPalette(int line, Palette p) {
        palettes[line] = p;
    }

    public Palette getPalette(int line) {
        return palettes[line];
    }

    public void setUnderwaterPalette(int line, PaletteView palette) {
        underwaterPalettes[line] = palette;
    }

    public PaletteView getUnderwaterPalette(int line) {
        return underwaterPalettes[line];
    }
}
