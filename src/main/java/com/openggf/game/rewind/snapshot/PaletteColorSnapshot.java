package com.openggf.game.rewind.snapshot;

import java.util.Objects;
import java.util.List;
import java.util.UUID;

/**
 * Snapshot of live palette COLOR data for native surfaces and shared donor rows.
 *
 * <p>Layout: 3 bytes (r, g, b) per color, 16 colors per line, lines in
 * index order. {@code normalRgb} covers the level's normal palette lines;
 * {@code underwaterRgb} covers the underwater mirror set and is empty when
 * the current level has no underwater palettes. Complements
 * {@link PaletteOwnershipSnapshot}, which captures ownership metadata only.
 *
 * <p>Arrays are owned by the snapshot once constructed - treat as immutable
 * (consistent with the other snapshot records in this package).
 */
public record PaletteColorSnapshot(byte[] normalRgb, byte[] underwaterRgb, List<DonorColors> donors) {
    private static final byte[] EMPTY_BYTES = new byte[0];

    public PaletteColorSnapshot(byte[] normalRgb, byte[] underwaterRgb) {
        this(normalRgb, underwaterRgb, List.of());
    }

    public PaletteColorSnapshot {
        normalRgb = cloneOrEmpty(Objects.requireNonNull(normalRgb, "normalRgb"));
        underwaterRgb = cloneOrEmpty(Objects.requireNonNull(underwaterRgb, "underwaterRgb"));
        donors = donors.isEmpty() ? List.of() : List.copyOf(donors);
    }

    private static byte[] cloneOrEmpty(byte[] bytes) {
        return bytes.length == 0 ? EMPTY_BYTES : bytes.clone();
    }

    /** Value rows and an adapter-local lifetime token; no renderer, palette aliases or GPU row addresses. */
    public record DonorColors(UUID lifetime, int presentLines, byte[] rgb) {
        public DonorColors {
            Objects.requireNonNull(lifetime, "lifetime");
            rgb = cloneOrEmpty(Objects.requireNonNull(rgb, "rgb"));
        }
    }
}
