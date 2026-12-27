package com.openggf.game.presentation;

import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.graphics.OverlayRectBatchAccess;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.creation.CreationInstance;
import static com.openggf.game.modzone.ModLevelSettings.Rule.*;

/** Analytic screen particles. A restored frame needs no particle simulation or random stream. */
public final class LevelWeather {
    private LevelWeather() { }
    public static void render(LevelManager manager, GraphicsManager graphics, int width, ModLevelSettings rules) {
        int kind=rules.value(WEATHER), strength=rules.value(INTENSITY)+1;
        if (rules.value(DARKNESS)!=0) shade(manager,graphics,width);
        if (kind==0) return;
        int time=manager.getFrameCounter();
        int drift=rules.value(WIND);
        int count=kind==5 ? 4*strength : strength*Math.clamp(width/15,16,40);
        for (int i=0;i<count;i++) {
            int seed=i*0x9e3779b9;
            seed ^= seed>>>16;
            int t=time+i*29;
            int sway=(int)(Math.sin(t*0.054)*7);
            int x=Math.floorMod(seed + (kind==5 ? time/3 : drift*time+sway),width);
            int y=Math.floorMod((seed>>>12) + switch(kind) {
                case 1 -> time*5;
                case 2 -> time/2;
                case 3 -> time;
                case 4 -> -time*2;
                default -> sway;
            },224);
            switch (kind) {
                case 1 -> rect(graphics,x,y,1,6,0xb0a8e8ff);
                case 2 -> rect(graphics,x,y,1+(i&1),2,0xc8ffffff);
                case 3 -> {
                    rect(graphics,x,y,4,2,0xc5cd7823);
                    rect(graphics,x+(sway>0 ? 2 : 0),y-1,2,1,0xe5ffcf45);
                }
                case 4 -> {
                    rect(graphics,x,y,2,3,0xaaff5927);
                    rect(graphics,x,y,1,1,0xffffdd65);
                }
                case 5 -> {
                    for (int j=0;j<4;j++) {
                        int w=width/2-16*j;
                        rect(graphics,x-w/2,y-2*j,w,10+4*j,0x0cdbedff);
                    }
                }
                default -> throw new IllegalStateException();
            }
        }
    }

    // Draw horizontal spans between the light circles. Keep the HUD corners readable.
    private static void shade(LevelManager manager, GraphicsManager graphics, int width) {
        var objects=manager.getObjectManager();
        var services=objects.getObjectServices();
        var player=services.playerQuery().mainPlayerOrNull();
        if (player==null) return;
        var camera=services.camera();
        int left=camera.getX()-(width-camera.getWidth())/2, top=camera.getY();
        int[] xs=new int[17], ys=new int[17];
        xs[0]=player.getCentreX()-left;
        ys[0]=player.getCentreY()-top;
        int n=1;
        for (var object:objects.getActiveObjects()) {
            if (object instanceof CreationInstance sprite && !sprite.isDestroyed() && sprite.givesLight()
                    && Math.abs(sprite.getX()-left-width/2)<width/2+60 && Math.abs(sprite.getY()-top-112)<172) {
                xs[n]=sprite.getX()-left;
                ys[n++]=sprite.getY()-top;
                if (n==xs.length) break;
            }
        }
        for (int y=0;y<224;y+=4) {
            int start=0, previous=-1;
            for (int x=0;x<=width;x+=4) {
                int d=10000;
                for (int j=0;j<n;j++) {
                    int dx=x-xs[j], dy=y-ys[j];
                    d=Math.min(d,dx*dx+dy*dy);
                }
                int alpha=d<1600 ? 0 : d<2500 ? 90 : d<3600 ? 165 : 232;
                if ((y<56 || y>=192) && x<width/2-48) alpha=Math.min(alpha,95);
                if (alpha!=previous || x+4>width) {
                    if (previous>0) rect(graphics,start,y,x-start,4,previous<<24|0x030918);
                    start=x;
                    previous=alpha;
                }
            }
        }
    }
    private static void rect(GraphicsManager graphics,int x,int y,int w,int h,int color) {
        int top=Math.max(0,y), bottom=Math.min(224,y+h);
        if (bottom>top && w>0) OverlayRectBatchAccess.queueScreenRect(graphics,224,x,top,x+w,bottom,color);
    }
}
