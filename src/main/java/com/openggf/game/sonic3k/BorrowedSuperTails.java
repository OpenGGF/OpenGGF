package com.openggf.game.sonic3k;

import com.openggf.data.RomByteReader;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.RenderContext;
import com.openggf.level.Palette;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Tails;

import java.util.function.IntFunction;

/** Super Tails with the earlier sheet. His Flickies still use the S3K colour layout. */
public final class BorrowedSuperTails {
    private BorrowedSuperTails() { }

    // Built-in character contexts use line zero. Line one travels with the same
    // bank through palette upload and rewind, without changing the body's blues.
    private static final int FLICKY_LINE = 1;
    private static final int[] FEATHERS = {2, 3, 4};
    // The birds also use the three Tails shades on the original sheet.
    private static final int[] FUR = {8, 9, 11};

    static boolean usesEarlierSheet(AbstractPlayableSprite owner) {
        // Only S2 and S3K supply Tails. Leave isolated runs on their original palette path.
        return owner instanceof Tails && CrossGameFeatureInternalAccess.separateMoveArt(owner)
                && GameplayRunRouting.currentPolicy().teamSwitch();
    }

    private static RenderContext context(AbstractPlayableSprite owner) {
        var body = owner.getSpriteRenderer();
        var context = body == null ? null : body.getRenderContext();
        // Only a native S2 main draws without a private character context.
        return context != null ? context : CrossGameFeatureInternalAccess.effectPaletteFor(owner);
    }

    public static int flickyLine(AbstractPlayableSprite owner, int fallback) {
        if (!usesEarlierSheet(owner)) return fallback;
        var context = context(owner);
        return context != null && context.getPalette(FLICKY_LINE) != null
                ? context.getEffectivePaletteLine(FLICKY_LINE) : fallback;
    }

    static void applyFlickyFrame(AbstractPlayableSprite owner, RomByteReader reader,
                                 byte[] cycle, int offset, IntFunction<byte[]> waterTable) {
        var context = context(owner);
        if (context == null || reader == null) return;
        if (context.getPalette(FLICKY_LINE) == null) {
            var row = new Palette();
            row.fromSegaFormat(reader.slice(Sonic3kConstants.SONIC_PALETTE_ADDR, Palette.PALETTE_SIZE_IN_ROM));
            context.setPalette(FLICKY_LINE, row);
        }
        // A donor bank can survive a change of stage or host. Start each
        // transformation with derived water unless this stage has its own row.
        if (offset == 0) context.setUnderwaterPalette(FLICKY_LINE, null);
        byte[] underwater = cycle;
        var level = owner.currentLevelManagerIfAvailable();
        var water = GameServices.waterOrNull();
        if (CrossGameFeatureInternalAccess.movesFor(owner) == null && level != null && water != null) {
            int zone = level.getFeatureZoneId(), act = level.getFeatureActId();
            var rows = water.getUnderwaterPalette(zone, act);
            var provider = GameServices.module().getWaterDataProvider();
            if (rows != null && rows.length > 0 && rows[0] != null && provider != null) {
                if (context.getUnderwaterPalette(FLICKY_LINE) == null) {
                    context.setUnderwaterPalette(FLICKY_LINE, rows[0].deepCopy());
                }
                underwater = waterTable.apply(provider.getUnderwaterSuperPaletteCycleAddress(zone, act));
            }
        }
        writeFrame(context, cycle, underwater, offset, FEATHERS);
    }

    static void applyFurFrame(AbstractPlayableSprite owner, byte[] cycle, int offset) {
        var context = context(owner);
        if (context != null && context.getPalette(FLICKY_LINE) != null) {
            writeFrame(context, cycle, cycle, offset, FUR);
        }
    }

    private static void writeFrame(RenderContext context, byte[] cycle, byte[] waterCycle, int offset, int[] slots) {
        var row = context.getPalette(FLICKY_LINE);
        var water = context.getUnderwaterPalette(FLICKY_LINE);
        for (int i = 0; i < slots.length; i++) {
            row.getColor(slots[i]).fromSegaFormat(cycle, offset + i * 2);
            if (water instanceof Palette wet) wet.getColor(slots[i]).fromSegaFormat(waterCycle, offset + i * 2);
        }
        PaletteUploadPresentation.cacheLevelPalette(GameServices.graphics(), row,
                context.getEffectivePaletteLine(FLICKY_LINE));
    }
}
