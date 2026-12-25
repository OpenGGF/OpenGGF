package com.openggf.game.soniccd.special;

import com.openggf.platform.HexBytes;
import com.openggf.game.ResultsScreen;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.Supplier;

/** SPMM's real results art and tilemap continuation after the whiteout and SPSS acknowledgement. */
public final class CdSpecialStageResultsSetup {
    @FunctionalInterface
    public interface Admission {
        boolean resultsSetupReady(int ordinal, String fingerprint);
    }

    private final int ordinal;
    private final String fingerprint;
    private final Supplier<ResultsScreen> preparation;

    CdSpecialStageResultsSetup(int ordinal, String fingerprint, Supplier<ResultsScreen> preparation) {
        this.ordinal = ordinal;
        this.fingerprint = fingerprint;
        this.preparation = preparation;
    }

    ResultsScreen resume(Admission admission) {
        // Results (Special Stage/Main.asm:298-353) initializes the display
        // and decodes its resident art before arming VInt_Results.
        // VInt_Lag leaves that preparation pending and runs no ordinary service.
        return admission == null || admission.resultsSetupReady(ordinal, fingerprint)
                ? preparation.get() : null;
    }

    public static String fingerprint(String residentProgram) {
        try {
            var bytes = ("SPMM Results Setup\n" + residentProgram).getBytes(StandardCharsets.UTF_8);
            return "sha256:" + HexBytes.format(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
