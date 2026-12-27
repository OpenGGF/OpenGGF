package com.openggf.game.presentation;

import com.openggf.game.MenuChrome;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.CreationProgress;
import com.openggf.level.objects.HudProfileAccess;
import static com.openggf.game.modzone.ModLevelSettings.Rule.*;

/** Two compact rows at the right of the same anchored 320-wide frame as the native score. */
final class GoalCounters {
    private GoalCounters() { }

    static void render(LevelManager manager, PixelFontTextRenderer text, GraphicsManager graphics,
                       int width, float[] projection, ModLevelSettings rules) {
        int rings=rules.value(FINISH_RINGS), enemies=rules.value(FINISH_ENEMIES);
        if (rings+enemies==0 || manager.getLevelGamestate()==null) return;
        var objects=manager.getObjectManager();
        var progress=CreationProgress.get(objects);
        int remaining=progress.warningUntil()-objects.getFrameCounter();
        boolean flash=remaining>0 && (remaining/8 & 1)==0;
        int right=HudProfileAccess.nativeOriginX(graphics,width)+312;
        int held=manager.getLevelGamestate().getRings();
        int defeated=progress.defeated();
        text.setProjectionMatrix(projection);
        if (rings>0) row(graphics,text,right,8,held,rings,true,flash);
        if (enemies>0) row(graphics,text,right,rings>0 ? 25 : 8,defeated,enemies,false,flash);
    }

    private static void row(GraphicsManager graphics, PixelFontTextRenderer text, int right, int y,
                            int have, int need, boolean ring, boolean flash) {
        String count=Math.min(have,need)+"/"+need;
        int x=right-text.measureWidth(count)-17;
        boolean alert=flash && have<need;
        TransportHud.rect(graphics,x,y,right-x,15,alert ? MenuChrome.GOLD : MenuChrome.NAVY,240);
        TransportHud.rect(graphics,x+1,y+1,right-x-2,13,MenuChrome.NAVY,255);
        int left=x+3;
        if (ring) {
            TransportHud.rect(graphics,left+1,y+3,6,9,MenuChrome.GOLD,255);
            TransportHud.rect(graphics,left,y+4,8,7,MenuChrome.GOLD,255);
            TransportHud.rect(graphics,left+2,y+5,4,5,MenuChrome.NAVY,255);
            TransportHud.rect(graphics,left+1,y+4,2,2,MenuChrome.WHITE,255);
        } else {
            TransportHud.rect(graphics,left,y+5,9,6,MenuChrome.AMBER,255);
            for (int i=0;i<2;i++) {
                int side=left+i*6;
                TransportHud.rect(graphics,side,y+3,3,2,MenuChrome.AMBER,255);
                TransportHud.rect(graphics,side+1,y+6,1,2,MenuChrome.NAVY,255);
                TransportHud.rect(graphics,side,y+11,3,1,MenuChrome.WHITE,255);
            }
        }
        graphics.flushScreenSpace();
        text.beginBatch();
        try {
            text.drawShadowedText(count,x+14,y+4,TransportHud.color(
                    alert ? MenuChrome.GOLD : have>=need ? MenuChrome.CYAN : MenuChrome.WHITE),1);
        } finally { text.endBatch(); }
    }
}
