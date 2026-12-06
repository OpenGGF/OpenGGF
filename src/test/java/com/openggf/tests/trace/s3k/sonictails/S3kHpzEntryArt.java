package com.openggf.tests.trace.s3k.sonictails;

/**
 * Terminal handoff identities for Sonic and Tails MHZ leaves that end inside
 * the Hidden Palace destination's initial presentation.
 *
 * <p>The destination's initial object pass runs {@code Obj_HPZSSEntryControl}
 * (sonic3k.asm:197849-197855), which queues {@code ArtKosM_HPZSmallEmeralds}
 * and then {@code ArtKosM_Teleporter}. Each recording ends before
 * {@code LevelLoop} services either module. The run's next segment completes
 * both, in this order, on its first post-object rows.
 */
final class S3kHpzEntryArt {
    static final int SMALL_EMERALDS_ROM = 0x1759AC;
    static final String SMALL_EMERALDS_FINGERPRINT =
            "sha256:7693aa6df865bad1e27dc781a64428c71c6427766abb35b721e6342ae5ccac05";
    static final int TELEPORTER_ROM = 0x17588A;
    static final String TELEPORTER_FINGERPRINT =
            "sha256:6598bb4ec93bc788f02876934a8a78f511402ed38bc7bf0e5715e24bae2eefca";

    private S3kHpzEntryArt() {
    }
}
