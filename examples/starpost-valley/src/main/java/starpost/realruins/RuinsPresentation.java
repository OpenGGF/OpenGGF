package starpost.realruins;

import com.openggf.level.objects.ObjectServices;
import com.openggf.mods.scene.*;
import java.util.*;
import starpost.realtown.LevelPictureCanvas;
import starpost.ruins.*;
import starpost.ui.Text;

/** Draw-only ROM pictures and shafts; no gameplay mutation from rendering. */
public final class RuinsPresentation {
    private final Map<SceneImage,List<LevelPictureCanvas.Span>> images=LevelPictureCanvas.cache();
    private final Map<Integer,RomSheetPictures> badniks=new HashMap<>();
    private final Map<Integer,RomSheetPictures> wetBadniks=new HashMap<>();
    /** One picture drawn with its dry or underwater colours. */
    private interface Picture { void draw(boolean wet); }
    /**
     * Draws {@code picture} as Labyrinth shows a sprite crossing its water line: dry colours above
     * the line and the underwater palette's below it (the VDP swaps palettes mid-frame), or dry
     * everywhere in a chamber without water.
     */
    private static void split(LevelPictureCanvas canvas,Chamber chamber,int cy,Picture picture) {
        if(chamber.waterY==Chamber.NO_WATER) { picture.draw(false); return; }
        int line=Math.max(0,Math.min(canvas.height(),chamber.waterY-cy));
        if(line>0) { canvas.clip(0,0,canvas.width(),line); picture.draw(false); }
        if(line<canvas.height()) { canvas.clip(0,line,canvas.width(),canvas.height()-line); picture.draw(true); }
        canvas.unclip();
    }
    public RuinsPresentation(RuinsSession session) {}
    /** The whole drawn picture, NATIVE widescreen margins included; world points subtract worldX/Y. */
    private LevelPictureCanvas canvas(ObjectServices services) {
        return LevelPictureCanvas.level(services,images);
    }
    public void thing(ObjectServices services,RuinsSession session,int index) {
        var canvas=canvas(services); var t=session.chamber().things.get(index);
        int cx=canvas.worldX(),cy=canvas.worldY()-RuinsLevel.ORIGIN;
        var art=session.art();
        if(t.type()==Chamber.BADNIK) {
            var b=session.badnik(index); if(b==null || !b.alive) return;
            var sheet=services.renderManager().getSheet("starpost-valley:ruins-badnik-"+b.kind);
            if(sheet==null) return;
            int band=session.chamber().band;
            var dry=badniks.computeIfAbsent(b.kind,k->new RomSheetPictures(sheet,art.palette(band)));
            var wet=wetBadniks.computeIfAbsent(b.kind,k->new RomSheetPictures(sheet,art.palette(RuinsArt.UNDERWATER)));
            var style=SceneDraw.plain().withFlipX(!b.facingLeft);
            split(canvas,session.chamber(),cy,w->{
                var pictures=w?wet:dry;
                if(b.kind==Badnik.CATERKILLER) for(int i=3;i>=1;i--) { var seg=b.segment(i); canvas.draw(pictures.frame(8),seg[0]-cx,seg[1]-cy,style); }
                canvas.draw(pictures.frame(BadnikFrames.frame(b,session.ticks())),b.x-cx,b.y-cy,style);
                if(b.kind==Badnik.ORBINAUT) for(int i=0;i<4;i++) { var ball=b.ball(i); canvas.draw(pictures.frame(3),ball[0]-cx,ball[1]-cy,style); }
            });
            return;
        }
        int x=t.x()-cx,y=t.y()-cy, band=session.chamber().band;
        switch(t.type()) {
            case Chamber.RING -> {
                // Obj25's rings spin on SynchroAnimate's shared 8-frame timer (Sync2).
                int f=(int)(session.ticks()/8%4);
                split(canvas,session.chamber(),cy,w->{ var set=art.ring(w?RuinsArt.UNDERWATER:band); if(set!=null) canvas.draw(set.frame(f),x,y,SceneDraw.plain()); });
            }
            case Chamber.ROCK -> stand(canvas,band==RuinsRules.MARBLE?art.greenBlock():art.art.purpleRock,0,x,y);
            case Chamber.MONITOR -> split(canvas,session.chamber(),cy,w->{
                stand(canvas,w?art.wetS3k(art.art.monitor,session.waterPlayerLine()):art.art.monitor,0,x,y);
                if(t.param()>=0 && t.param()<session.chamber().prizes.size()) art.art.icons.draw(canvas,
                    session.game().item(session.chamber().prizes.get(t.param())),x-8,y-29,SceneDraw.plain());
            });
            default -> { }
        }
    }
    /** A collected ring's sparkle (RingSparkle): Obj25's Map_Ring frame 4-7, over and under the water line. */
    public void sparkle(ObjectServices services,RuinsSession session,int index,int frame) {
        var canvas=canvas(services); var t=session.chamber().things.get(index);
        int cy=canvas.worldY()-RuinsLevel.ORIGIN, x=t.x()-canvas.worldX(), y=t.y()-cy, band=session.chamber().band;
        var art=session.art();
        split(canvas,session.chamber(),cy,w->{ var set=art.ring(w?RuinsArt.UNDERWATER:band);
            if(set!=null && frame<set.frameCount()) canvas.draw(set.frame(frame),x,y,SceneDraw.plain()); });
    }
    private static void stand(SceneCanvas canvas,SceneSpriteSet set,int frame,float x,float feet) {
        if(set==null) return; var sprite=set.frame(frame);
        canvas.draw(sprite,x,feet-(sprite.height()-sprite.originY()),SceneDraw.plain());
    }
    public void find(ObjectServices services,RuinsSession session,int index) {
        var find=session.finds().get(index); if(find.count()<=0) return;
        var canvas=canvas(services); session.art().art.icons.draw(canvas,session.game().item(find.id()),
            find.x()-canvas.worldX()-8,find.y()+RuinsLevel.ORIGIN-canvas.worldY()-8,SceneDraw.plain());
    }
    public void draw(ObjectServices services,RuinsSession session) {
        var canvas=canvas(services); var chamber=session.chamber(); var art=session.art();
        int cx=canvas.worldX(),cy=canvas.worldY()-RuinsLevel.ORIGIN;
        // S1's lava animation art is ROM-backed; its collision tags remain generated unchanged.
        int frame=(int)(session.ticks()/20%3);
        var surface=art.lavaSurface(frame); var magma=art.magma(frame,session.ticks());
        int viewW=canvas.width(),viewH=canvas.height();
        for(var lava:session.lava()) {
            var picture=lava.surface()?surface:magma;
            if(picture==null || lava.x()-cx>=viewW || lava.x()+lava.w()-cx<=0 || lava.y()-cy>=viewH || lava.y()+lava.h()-cy<=0) continue;
            int pw=32,ph=lava.surface()?16:32;
            var style=SceneDraw.plain().withFlipX(lava.flipX()).withFlipY(lava.flipY());
            canvas.clip(lava.x()-cx,lava.y()-cy,lava.w(),lava.h());
            for(int y=lava.y()-Math.floorMod(lava.y()-lava.oy(),ph);y<lava.y()+lava.h();y+=ph)
                for(int x=lava.x()-Math.floorMod(lava.x()-lava.ox(),pw);x<lava.x()+lava.w();x+=pw) canvas.draw(picture,x-cx,y-cy,style);
            canvas.unclip();
        }
        if(chamber.waterY!=Chamber.NO_WATER) surface(canvas,session,chamber,cy,cx);
        int band=chamber.band;
        for(var shot:session.shots()) {
            int kind=shot.kind==Badnik.Shot.CANNONBALL?Badnik.BALL_HOG:shot.kind==Badnik.Shot.SPIKEBALL?Badnik.ORBINAUT:Badnik.BOMB;
            int f=shot.kind==Badnik.Shot.CANNONBALL?BadnikFrames.CANNONBALL:shot.kind==Badnik.Shot.SHRAPNEL?10+(int)(session.ticks()/4%2):shot.kind==Badnik.Shot.SPIKEBALL?BadnikFrames.ORBINAUT_BALL:(int)(session.ticks()/4%2);
            split(canvas,chamber,cy,w->{
                int b=w?RuinsArt.UNDERWATER:band;
                SceneSpriteSet set=shot.kind==Badnik.Shot.MISSILE?art.missile(b):art.badnik(kind,b);
                if(set!=null) canvas.draw(set.frame(f),shot.x-cx,shot.y-cy,SceneDraw.plain().withFlipX(shot.vx>0));
            });
        }
        for(var puff:session.puffs()) split(canvas,chamber,cy,w->{
            var set=w?art.wetS3k(art.explosion,session.waterPlayerLine()):art.explosion;
            canvas.draw(set.frame(Math.min(set.frameCount()-1,puff.age()/4)),puff.x()-cx,puff.y()-cy,SceneDraw.plain());
        });
        for(var animal:session.animals()) split(canvas,chamber,cy,w->{
            var set=art.art.animal(animal.name());
            stand(canvas,w?art.wetPlayerLine(set):set,!animal.hopping()?2:animal.vy()<0?1:0,animal.x()-cx,animal.feet()-cy);
        });
    }
    /**
     * Labyrinth's water surface (Obj1B, Map_Surf): its frames laid edge to edge along the line,
     * cycling every 8 frames, in place of a translucent wash over the whole picture: the act's
     * underwater palette already colours everything below the line. Each frame is 32-pixel strips
     * with 32-pixel gaps; Surf_Action shifts it $20 on odd frames, so the strips flicker into a
     * see-through surface. Its lower rows sit under the line and take the underwater colours.
     */
    /** The two Obj1B objects stand $C0 apart ($60 and $120), three strips each. */
    private static final int SURFACE_STRIDE=0xC0;
    private static void surface(LevelPictureCanvas canvas,RuinsSession session,Chamber chamber,int cy,int cx) {
        int line=chamber.waterY-cy;
        if(line<-16 || line>canvas.height()+16) return;
        int frame=(int)(session.ticks()/8%3), shift=(int)(session.ticks()&1)*0x20;
        split(canvas,chamber,cy,w->{
            var set=session.art().surface(w); if(set==null) return;
            var sprite=set.frame(frame);
            for(int x=-Math.floorMod(cx-shift,SURFACE_STRIDE)-SURFACE_STRIDE;x<canvas.width()+SURFACE_STRIDE;x+=SURFACE_STRIDE)
                canvas.draw(sprite,x+sprite.originX(),line,SceneDraw.plain());
        });
    }
    /**
     * The chamber's doorways, behind every sprite (ActLayers' scenery stage): the Star Post the
     * farmer climbed down beside, and the dark hatch down to the next chamber.
     */
    public void doorways(ObjectServices services,RuinsSession session) {
        var canvas=canvas(services); var chamber=session.chamber(); var art=session.art();
        int cx=canvas.worldX(),cy=canvas.worldY()-RuinsLevel.ORIGIN;
        int x=chamber.entryX-cx,feet=chamber.entryY-cy;
        split(canvas,chamber,cy,w->stand(canvas,w?art.wetS3k(art.art.starpost,session.waterPlayerLine()):art.art.starpost,0,x,feet));
        if(chamber.exitX>=0) hatch(canvas,chamber.exitX-cx,chamber.exitY-cy);
    }
    /** HUD and prompts, drawn in the act's overlay stage over every sprite. */
    public void hud(ObjectServices services,RuinsSession session) {
        var canvas=canvas(services); var chamber=session.chamber();
        if(session.shell()!=null) starpost.scene.PlayScreen.drawHud(session.shell(),canvas,session.shell().ticks+session.ticks());
        int rings=services.camera().getFocusedSprite()==null?0:services.camera().getFocusedSprite().getRingCount();
        var hud=starpost.ui.HudFrame.of(canvas,session.shell());
        var m=session.shell()==null?null:session.shell().messages();
        Text.shadow(canvas,starpost.core.Msg.text(m,"ruins.health_rings",Map.of("count",rings),"HEALTH RINGS "+rings),hud.left()+16,40,Text.GREY);
        Text.right(canvas,starpost.core.Msg.text(m,"ruins.chamber_option",Map.of("number",chamber.number),"CHAMBER "+chamber.number),hud.right()-8,40,Text.YELLOW);
        if(!session.notice().isEmpty()) Text.centred(canvas,session.notice(),56,Text.YELLOW);
        var player=services.camera().getFocusedSprite();
        if(player!=null && !player.getAir()) {
            int x=player.getCentreX(),feet=player.getCentreY()+player.getYRadius()-RuinsLevel.ORIGIN;
            String label=Math.abs(x-chamber.entryX)<32 && Math.abs(feet-chamber.entryY)<16
                    ? starpost.core.Msg.text(m,"ruins.prompt.climb_out","UP: CLIMB OUT")
                : chamber.exitX>=0 && Math.abs(x-chamber.exitX)<32 && Math.abs(feet-chamber.exitY)<16
                    ? starpost.core.Msg.text(m,"ruins.prompt.next_chamber",Map.of("number",chamber.number+1),"DOWN: CHAMBER "+(chamber.number+1))
                : chamber.elevatorX>=0 && Math.abs(x-chamber.elevatorX)<32
                    ? starpost.core.Msg.text(m,"ruins.prompt.elevator","UP: ELEVATOR") : "";
            if(!label.isEmpty()) Text.centred(canvas,label,canvas.height()-24,Text.YELLOW);
        }
    }
    private static void hatch(SceneCanvas canvas,int x,int feet) {
        canvas.fill(x-10,feet-4,20,8,0xFF101018);
        canvas.fill(x-12,feet-6,24,2,0xFFB6B6B6);
    }
}
