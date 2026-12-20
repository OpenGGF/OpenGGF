package com.openggf.level.resources;

/** Engine-internal binding outside the annotated creator-facing queue surface. */
public final class KosModuleTransferAccess {
    private KosModuleTransferAccess() { }

    /** Native targets can certify stable tile identities and observe every
     * pattern read for a checkpoint. Ordinary DmaTargets are sampled each time. */
    public interface PatternTarget extends KosinskiModuleQueue.DmaTarget {
        com.openggf.level.Level patternOwner();
        byte[] read(int destination, int length, com.openggf.level.PatternPackedInternalAccess.Watch watch);

        @Override default byte[] read(int destination, int length) {
            return read(destination, length, null);
        }
    }

    /**
     * A complete physical pattern, unlike unbound logical DMA bookkeeping.
     * The queue validates and confirms the write before recording it.
     */
    public static boolean publishPattern(KosinskiModuleQueue queue, int destination, byte[] pattern) {
        return queue.publishConfirmedPattern(destination, pattern);
    }

    public static void bind(KosinskiModuleQueue queue, NativeKosModuleTransfer transfer) {
        queue.bindNativeTransfer(transfer);
    }

    /** No FIFO mutation if physical validation or the actual timed submission fails. */
    public static <T> T enqueuePaired(KosinskiModuleQueue queue, com.openggf.data.Rom rom,
            int source, int destinationVramBytes, java.util.function.Supplier<T> submission)
            throws java.io.IOException {
        return queue.enqueueWithAdmission(rom, source, destinationVramBytes, submission);
    }
}
