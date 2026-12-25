package com.openggf.game.presentation;

import com.openggf.game.MenuChrome;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.level.AbstractLevel;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.creation.CreationInstance;

/** One non-modal speaker, selected from the current rewindable population. */
public final class CreationDialogue {
    private CreationDialogue() { }

    public static void render(LevelManager manager, PixelFontTextRenderer text, GraphicsManager graphics,
                              int viewportWidth, float[] projection) {
        if (manager == null || !(manager.getCurrentLevel() instanceof AbstractLevel level)
                || manager.getObjectManager() == null) return;
        var rules = com.openggf.level.AuthoredRules.settings(level);
        if (!rules.rules().isEmpty()) {
            LevelWeather.render(manager,graphics,viewportWidth,rules);
            graphics.flushScreenSpace();
            GoalCounters.render(manager,text,graphics,viewportWidth,projection,rules);
        }
        if (com.openggf.level.LevelCreations.library(level).isEmpty()) return;
        int hits = 0, keys = 0;
        for (var instance : manager.getObjectManager().getActiveObjects()) {
            if (instance instanceof CreationInstance actor && !actor.isDestroyed()) {
                hits = Math.max(hits,actor.hitsLeft());
                keys = Math.max(keys,actor.keysNeeded());
            }
        }
        int needed = Math.max(0,keys-com.openggf.level.objects.CreationProgress.get(manager.getObjectManager()).keys());
        for (int i=0;i<hits;i++) {
            int x = viewportWidth/2 - Math.min(hits,16)*3 + i%16*6;
            int y = 8+i/16*6;
            TransportHud.rect(graphics,x,y,6,6,MenuChrome.NAVY,255);
            TransportHud.rect(graphics,x+1,y+1,4,4,MenuChrome.GOLD,255);
        }
        if (hits>0) graphics.flushScreenSpace();
        if (needed>0) {
            graphics.flushScreenSpace();
            text.setProjectionMatrix(projection);
            text.beginBatch();
            try {
                text.drawShadowedText((keys-needed)+"/"+keys, viewportWidth/2-15,52,TransportHud.color(MenuChrome.TEXT),1);
            } finally { text.endBatch(); }
        }
        for (var instance : manager.getObjectManager().getActiveObjects()) {
            if (!(instance instanceof CreationInstance actor) || actor.isDestroyed()) continue;
            String message = actor.message();
            if (message == null || message.isBlank()) continue;
            int width = Math.min(360, viewportWidth - 20);
            var font = (MenuPixelFont) text.font();
            var lines = font.wrap(message, width - 20, 1);
            boolean rtl = !lines.isEmpty() && font.shape(lines.getFirst(), 1).rightToLeft();
            int pitch = Math.max(text.lineHeight() + 2, MenuChrome.DESCRIPTION_PITCH);
            int count = Math.min(lines.size(), Math.max(1, 84 / pitch));
            int height = count * pitch + 10;
            int x = (viewportWidth - width) / 2, y = 184 - height;
            TransportHud.rect(graphics, x, y, width, height, MenuChrome.EDGE, 255);
            TransportHud.rect(graphics, x+1, y+1, width-2, height-2, MenuChrome.NAVY, 255);
            graphics.flushScreenSpace();
            text.setProjectionMatrix(projection);
            text.beginBatch();
            try {
                int duration = Math.max(180, message.length() * 6);
                int first = (lines.size() - count + 1) * (duration - actor.talkRemaining()) / duration;
                for (int i = 0; i < count; i++) {
                    var line = lines.get(first+i);
                    int left = rtl ? x + width - 8 - text.measureWidth(line) : x + 8;
                    text.drawShadowedText(line, left, y+6+i*pitch, TransportHud.color(MenuChrome.TEXT), 1);
                }
            } finally { text.endBatch(); }
            return;
        }
    }
}
