package com.openggf.game.soniccd.level;

import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdStageDemo;

import java.io.IOException;
import java.util.Objects;

/**
 * The one stage loader: reads a stage file from the disc and decodes it through the
 * generated {@link CdStageCatalogue}. Every stage payload takes the same path; nothing
 * here depends on which zone, act or period is loaded.
 */
public final class CdStageLoader {
    private final CdDiscDataSource disc;

    public CdStageLoader(CdDiscDataSource disc) {
        this.disc = Objects.requireNonNull(disc, "disc");
    }

    public CdStageImage readStage(CdStagePayload payload) throws IOException {
        var variant = disc.variant();
        return CdStageImage.forStage(disc.readFile(payload.file()), payload, variant);
    }

    /** Decodes a stage; {@code publishGraphics} uploads patterns and palettes to the live renderer. */
    public CdLevel load(CdStagePayload payload, int zoneIndex, boolean publishGraphics) throws IOException {
        return load(payload, readStage(payload), zoneIndex, publishGraphics);
    }

    /** Decodes an already-read stage image. */
    public CdLevel load(CdStagePayload payload, CdStageImage image, int zoneIndex, boolean publishGraphics)
            throws IOException {
        requireImage(image, CdStageCatalogue.entry(payload, disc.variant()));
        return new CdLevel(payload, image, image.entry(), zoneIndex, publishGraphics, disc.identity(), image, null);
    }
    public CdStageImage readDemo(CdStageDemo demo) throws IOException {
        var variant = disc.variant();
        return new CdStageImage(disc.readFile(demo.file()), variant, CdStageCatalogue.entry(demo, variant));
    }

    public CdLevel loadDemo(CdStageDemo demo, CdStageImage image, CdStageImage objectImage, int zoneIndex)
            throws IOException {
        requireImage(image, CdStageCatalogue.entry(demo, disc.variant()));
        requireImage(objectImage, CdStageCatalogue.entry(demo.payload(), disc.variant()));
        return new CdLevel(demo.payload(), image, image.entry(), zoneIndex, true, disc.identity(),
                objectImage, demo);
    }

    private void requireImage(CdStageImage image, CdStageCatalogue.Entry expected) throws IOException {
        if (image.variant() != disc.variant() || image.entry() != expected) {
            throw new IOException("Stage image belongs to a different release or program");
        }
    }

    /** Reject foreign media and inconsistent payload coordinates before reading a stage. */
    public CdLevel load(com.openggf.game.internal.NativeProjectSource source, int zoneIndex,
                        boolean publishGraphics) throws IOException {
        return load(validate(source), zoneIndex, publishGraphics);
    }

    public CdStagePayload validate(com.openggf.game.internal.NativeProjectSource source) throws IOException {
        if (!disc.identity().equals(source.mediaIdentity()))
            throw new IOException("Native project disc identity does not match the opened disc");
        final CdStagePayload payload;
        try { payload = CdStagePayload.valueOf(source.stage()); }
        catch (IllegalArgumentException error) { throw new IOException("Unknown native project stage", error); }
        var stage = payload.stage();
        if (source.zone() != stage.zone().nativeRound() || source.act() != stage.actNumber()
                || !source.period().equals(stage.period().name()) || !source.program().equals(payload.file().isoName())
                || source.blockGridSide() != 16)
            throw new IOException("Native project stage coordinates/program disagree with the selected payload");
        return payload;
    }
}
