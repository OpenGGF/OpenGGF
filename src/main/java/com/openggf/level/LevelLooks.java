package com.openggf.level;

import com.openggf.game.*;
import com.openggf.graphics.AppearancePalettes;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderContext;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.creation.LookSet;
import com.openggf.sprites.render.PlayerSpriteRenderer;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Private palette leases belong to the loaded level, never the module's shared stock provider. */
final class LevelLooks {
    private final Map<Object, AppearancePalettes.Block> blocks = new IdentityHashMap<>();

    void release() {
        blocks.values().forEach(AppearancePalettes.Block::release);
        blocks.clear();
    }

    private RenderContext acquire(Object owner, GraphicsManager graphics, RenderContext original,
                                  AbstractLevel level, int line, LookSet.Look look) {
        var previous = blocks.remove(owner);
        if (previous != null) previous.release();
        if (look.colors() == null || !graphics.isGlInitialized()) return original;
        var stock = original != null ? original.getPalette(line) : level.getPalette(line);
        if (stock == null) return original;
        var replacement = new Palette();
        for (int i = 0; i < 16; i++) replacement.getColor(i).fromSegaFormat(look.colors().color(i));
        var block = AppearancePalettes.acquire(graphics, original, line, stock.deepCopy(), true, replacement, 0xfffe);
        if (block == null) return original;
        blocks.put(owner, block);
        return block.context();
    }

    static void bind(Level level, Object actor, String character, int line, PlayerSpriteRenderer renderer,
                     GraphicsManager graphics) {
        if (!(level instanceof AbstractLevel base) || base.looks.entries().isEmpty()) return;
        var look = base.looks.find("playable:" + character);
        if (look != null && look.colors() != null)
            renderer.setRenderContext(base.lookResources().acquire(actor, graphics, renderer.getRenderContext(), base, line, look));
    }

    static ObjectArtProvider objects(Level level, ObjectArtProvider provider, GraphicsManager graphics) throws java.io.IOException {
        if (!(level instanceof AbstractLevel base) || base.looks.entries().isEmpty()) return provider;
        Map<String, ObjectSpriteSheet> sheets = new LinkedHashMap<>();
        int remaining = com.openggf.graphics.PatternAtlasRange.OBJECTS.size() - provider.getRegularPatternCount();
        for (var entry : base.looks.entries().entrySet()) {
            var key = entry.getKey();
            if (key.startsWith("playable:") || key.contains("shield")) continue;
            var owner = ObjectArtOverlayProvider.owner(provider);
            var stock = provider.getSheet(key);
            // A baked sheet already supplied by a mod owns the entire key.
            if (ObjectArtOverlayProvider.overrides(provider, key)) continue;
            boolean missing = stock == null;
            if (missing && owner instanceof LookSheetSource source) stock = source.loadLookSheet(key);
            if (stock == null || stock.getPatterns().length > remaining) continue;
            int line = Math.max(0, stock.getPaletteIndex()) & 3;
            if (stock.getFrameCount() > 0 && !stock.getFrame(0).pieces().isEmpty())
                line = (line + stock.getFrame(0).pieces().getFirst().paletteIndex()) & 3;
            var context = base.lookResources().acquire(stock, graphics, null, base, line, entry.getValue());
            var sheet = LookArt.sheet(stock, entry.getValue(), context == null ? 0 : context.getPaletteLineBase());
            if ((!missing && sheet == stock) || sheet.getPatterns().length > remaining) continue;
            remaining -= sheet.getPatterns().length;
            sheets.put(key, sheet);
        }
        return sheets.isEmpty() ? provider : new ObjectArtOverlayProvider(provider, sheets);
    }
}
