package com.openggf.game.soniccd;

import com.openggf.data.cd.Iso9660FileSystem;
import com.openggf.game.timing.DiscWorkRole;
import com.openggf.game.timing.HardwareSubmissionFingerprint;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.game.timing.HardwareWorkSubmission;

import java.util.Objects;

/** Verified ISO identity of work prepared by a production disc owner. */
public record CdDiscWork(int extent, int length, DiscWorkRole role) {
    public CdDiscWork {
        Objects.requireNonNull(role);
        if (extent < 0 || length <= 0) {
            throw new IllegalArgumentException("Invalid ISO disc work extent or length");
        }
    }

    public static CdDiscWork resolve(Iso9660FileSystem.Entry file, DiscWorkRole role) {
        return new CdDiscWork(Math.toIntExact(file.extentBlock()), Math.toIntExact(file.size()), role);
    }

    public String fingerprint() {
        return HardwareSubmissionFingerprint.computeDiscWork(extent, length, role.wireIdentity());
    }

    /** Call only after the production continuation has prepared its verified disc-backed work. */
    public HardwareWorkSubmission preparedDiscWorkSubmission() {
        return new HardwareWorkSubmission(HardwareWorkKind.DISC_WORK, extent, length, 0, 0,
                role.wireIdentity(), 0, false, new CdLoadTiming.Ready());
    }
}
