package com.openggf.level;

import com.openggf.game.*;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.graphics.AppearancePalettes;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderContext;
import com.openggf.level.metadata.ObjectPreviewProvider;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.creation.LookSet;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.render.PlayerResidentBanks;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Private palette leases belong to the loaded level, never the module's shared stock provider. */
final class LevelLooks {
    private final Map<Object, AppearancePalettes.Block> blocks = new IdentityHashMap<>();
    private final List<AppearancePalettes.Block> costumes = new ArrayList<>(4);

    private final List<com.openggf.sprites.render.WorkshopBank> outfits = new ArrayList<>(4);
    private AppearancePalettes.Block face;
    private String stockSeats = "";

    String stockSeats() { return stockSeats; }

    int workshopFaceLine(int line) {
        var context = face == null ? null : face.context();
        return context == null ? line : context.getEffectivePaletteLine(0);
    }

    void release() {
        releaseCostumes();
        blocks.values().forEach(AppearancePalettes.Block::release);
        blocks.clear();
    }

    private void releaseCostumes() {
        costumes.forEach(AppearancePalettes.Block::release);
        costumes.clear();
        outfits.forEach(com.openggf.sprites.render.WorkshopBank::release);
        outfits.clear();
        face = null;
        stockSeats = "";
    }

    /** Art refreshes can replace both renderers, including on a rewind reconstruction. */
    static void bindWorkshop(LevelManager manager, SpriteManager sprites, AbstractPlayableSprite main,
                             GraphicsManager graphics) {
        var world = manager.getWorldSession();
        if (world == null || !graphics.isGlInitialized()) return;
        var launch = world.resolvedGameModule().getGameService(WorkshopLaunch.class);
        if (launch == null || !(manager.getCurrentLevel() instanceof AbstractLevel level)) return;
        var resources = level.lookResources();
        resources.releaseCostumes();
        launch.forEachBody(world, sprites, main, (slot, actor, recipe) ->
                resources.dress(level, graphics, actor, recipe, slot, launch.game()));
    }

    private void dress(AbstractLevel level, GraphicsManager graphics, AbstractPlayableSprite actor,
                       CharacterRecipe recipe, int slot, GameId game) {
        PlayerSpriteRenderer renderer = actor.getSpriteRenderer();
        if (renderer == null) return;
        var replacement = new Palette();
        int mask = WorkshopLaunch.paint(game, recipe, replacement);
        AppearancePalettes.Block block = null;
        if (mask != 0) {
            int line = renderer.paletteLine();
            var original = renderer.getRenderContext();
            var stock = original == null ? level.getPalette(line) : original.getPalette(line);
            block = AppearancePalettes.acquire(graphics, original, line, stock, true, replacement, mask);
            if (block == null) {
                // The image budget is local. Keep every body and its inputs,
                // draw this one normally and name its seat on the local HUD.
                stockSeats += (stockSeats.isEmpty() ? "" : " ") + "P" + (slot + 1);
                recipe = null;
            } else costumes.add(block);
        }
        var outfit = PlayerResidentBanks.dress(renderer, recipe);
        if (outfit != null) outfits.add(outfit);
        if (slot == 0) face = block;
        PlayerResidentBanks.bindWorkshopPalette(renderer, block);
        var tail = actor.getTailsTailsController();
        if (tail != null && tail.getRenderer() != null) PlayerResidentBanks.bindWorkshopPalette(tail.getRenderer(), block);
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

    /** The line that shows shared {@code line} in the colours this level gives its main character. */
    static int mainCharacterLine(int line) {
        var levels = GameServices.levelOrNull();
        var sprites = GameServices.spritesOrNull();
        if (levels == null || sprites == null || !(levels.getCurrentLevel() instanceof AbstractLevel level) || level.looks.entries().isEmpty())
            return line;
        var block = level.lookResources().blocks.get(sprites.getMainPlayable());
        var context = block == null ? null : block.context();
        return context == null ? line : context.getEffectivePaletteLine(line);
    }

    /**
     * The game's object art as this level shows it: redrawn where the project has a look for it. A level that is not
     * one of the game's own zones brings no art list of a zone, so {@code registry} says what its objects need;
     * it is null for the game's zones.
     */
    static ObjectArtProvider objects(Level level, ObjectArtProvider provider, GraphicsManager graphics,
                                     ObjectRegistry registry) throws java.io.IOException {
        if (!(level instanceof AbstractLevel base)) return provider;
        var wanted = new LinkedHashMap<String, LookSet.Look>(base.looks.entries());
        if (registry instanceof ObjectPreviewProvider previews) for (var spawn : level.getObjects())
            if (spawn.objectKey() == null) for (var part : previews.objectPreview(spawn).parts()) wanted.putIfAbsent(part.artKey(), null);
        if (wanted.isEmpty()) return provider;
        Map<String, ObjectSpriteSheet> sheets = new LinkedHashMap<>();
        int remaining = com.openggf.graphics.PatternAtlasRange.OBJECTS.size() - provider.getRegularPatternCount();
        for (var entry : wanted.entrySet()) {
            var key = entry.getKey();
            var look = entry.getValue();
            if (key.startsWith("playable:") || key.contains("shield")) continue;
            var owner = ObjectArtOverlayProvider.owner(provider);
            var stock = provider.getSheet(key);
            // A baked sheet already supplied by a mod owns the entire key.
            if (ObjectArtOverlayProvider.overrides(provider, key)) continue;
            boolean missing = stock == null;
            if (missing && owner instanceof LookSheetSource source) stock = source.loadLookSheet(key);
            if (stock == null || stock.getPatterns().length > remaining) continue;
            var sheet = look == null ? stock : redrawn(base, stock, look, graphics);
            if ((!missing && sheet == stock) || sheet.getPatterns().length > remaining) continue;
            remaining -= sheet.getPatterns().length;
            sheets.put(key, sheet);
        }
        return sheets.isEmpty() ? provider : new ObjectArtOverlayProvider(provider, sheets);
    }

    private static ObjectSpriteSheet redrawn(AbstractLevel level, ObjectSpriteSheet stock, LookSet.Look look, GraphicsManager graphics) {
        int line = LevelObjectArt.line(stock);
        var context = level.lookResources().acquire(stock, graphics, null, level, line, look);
        return LookArt.sheet(stock, look, context == null ? 0 : context.getPaletteLineBase());
    }
}
