package com.openggf.game.timing;

/**
 * Hardware work classes for normal-play pacing and recorded readiness. See the timing contract
 * in docs/architecture/designs/2026-07-27-cross-game-hardware-timing-trace-contract.md.
 */
public enum HardwareWorkKind {
    KOS_MODULE_QUEUE,
    KOS_DECOMPRESSION_QUEUE,
    /**
     * Sonic 1's {@code RunPLC} arming edge (docs/s1disasm/sonic.asm:1379).
     * The recorded readiness is the moment the ROM accepts the Nemesis PLC
     * FIFO head for decompression, not the delivery of any decoded art --
     * that payload stays owned by the production PLC pipeline.
     */
    NEMESIS_PLC_QUEUE,
    /**
     * A Sonic CD stage load: {@code LevelStart} from {@code .ClearFlowers} to {@code Level_MainLoop}'s first
     * {@code VSync} (Level/Main.asm:182-333), keyed by the stage program file and the art list
     * {@code LoadLevelData} queues for live pacing.
     */
    CD_LEVEL_INIT,
    /** Verified, production-prepared disc work eligible for run-root replay readiness. */
    DISC_WORK,
    /**
     * A Sonic CD video stream read's readiness: {@code ROMREADN} to the first sector
     * ({@code ReadFMVSectors}, CD System Program/SP.asm:720-757), keyed by file position and sector count.
     * Normal-play pacing only.
     */
    CD_READ_READY;

    /**
     * Whether a trace stream may carry this kind's readiness.
     */
    public boolean recordable() {
        return this != CD_READ_READY && this != CD_LEVEL_INIT;
    }

    public static HardwareWorkKind fromWireName(String wireName) {
        if ("kos_module_queue".equals(wireName)) {
            return KOS_MODULE_QUEUE;
        }
        if ("kos_decompression_queue".equals(wireName)) {
            return KOS_DECOMPRESSION_QUEUE;
        }
        if ("nemesis_plc_queue".equals(wireName)) {
            return NEMESIS_PLC_QUEUE;
        }
        if ("disc_work".equals(wireName)) {
            return DISC_WORK;
        }
        if ("cd_level_init".equals(wireName)) {
            return CD_LEVEL_INIT;
        }
        if ("cd_read_ready".equals(wireName)) {
            return CD_READ_READY;
        }
        throw new IllegalArgumentException("unknown kind: " + wireName);
    }
}
