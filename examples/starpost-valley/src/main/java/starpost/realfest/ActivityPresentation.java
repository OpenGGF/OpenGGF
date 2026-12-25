package starpost.realfest;

import com.openggf.level.objects.ObjectServices;
import com.openggf.mods.scene.*;
import java.util.*;
import starpost.art.Anim;
import starpost.festivals.*;
import starpost.people.*;
import starpost.realtown.LevelPictureCanvas;
import starpost.ui.Text;

/** ROM-backed actors/board and activity HUD over the real level; drawing never advances rules. */
public final class ActivityPresentation {
    private final Map<SceneImage,List<LevelPictureCanvas.Span>> images=LevelPictureCanvas.cache();
    private final FestivalArt festivalArt;
    private final PeopleArt peopleArt;
    private final starpost.fishing.LakeOverlay lake;
    private final starpost.fishing.LakeView lakeView;
    public ActivityPresentation(ActivitySession s) {
        festivalArt=new FestivalArt(s.shell().art,s.shell().ctx.art().rom("s2"), () -> s.ticks());
        peopleArt=new PeopleArt(s.shell().art); lake=new starpost.fishing.LakeOverlay(s.shell().art, () -> s.ticks()); lakeView=new starpost.fishing.LakeView(s.shell().art, () -> s.ticks());
    }
    /** Presentation-only: the frame Sonic left the snow, for the board's airborne pose. */
    private int airSince=-1;
    /** The whole drawn picture, NATIVE widescreen margins included; world points subtract worldX/Y. */
    private LevelPictureCanvas canvas(ObjectServices services) {
        return LevelPictureCanvas.level(services,images);
    }
    public void ring(ObjectServices services,ActivitySession s,int x,int y) {
        var canvas=canvas(services);
        canvas.draw(s.shell().art.ring.frame(s.ticks()/8%4),x-canvas.worldX(),y-canvas.worldY(),SceneDraw.plain());
    }
    /** A collected ring's sparkle (RingSparkle): Map_Ring frame 4-7. */
    public void sparkle(ObjectServices services,ActivitySession s,int x,int y,int frame) {
        var ring=s.shell().art.ring; if(ring==null || frame>=ring.frameCount()) return;
        var canvas=canvas(services);
        canvas.draw(ring.frame(frame),x-canvas.worldX(),y-canvas.worldY(),SceneDraw.plain());
    }
    public void rock(ObjectServices services,ActivitySession s,int x,int feet) {
        var rock=s.shell().art.purpleRock.frame(0); var canvas=canvas(services);
        canvas.draw(rock,x-canvas.worldX(),feet-canvas.worldY()-(rock.height()-rock.originY()),SceneDraw.plain());
    }
    public void log(ObjectServices services,ActivitySession s,int x,int feet) {
        var log=s.shell().art.bridge.frame(0); var canvas=canvas(services);
        canvas.draw(log,x-canvas.worldX(),feet-canvas.worldY()+log.originY(),SceneDraw.plain());
    }
    /** The hunt runs through the town: its buildings and back dressing sit behind the act's sprites. */
    public static void scenery(com.openggf.graphics.GraphicsManager graphics,com.openggf.camera.Camera camera,ActivitySession s) {
        if(s.active() && s.kind().equals("hunt") && s.town().presentation()!=null)
            s.town().presentation().scenery(graphics,camera,s.town(),false);
    }
    public void draw(ObjectServices services,ActivitySession s) {
        var canvas=canvas(services); int cx=canvas.worldX(),cy=canvas.worldY();
        var player=services.camera().getFocusedSprite(); if(player==null) return;
        if(s.kind().equals("lake")) {
            lakeView.draw(s.shell(),canvas,cx,cy,s.ticks(),x->new starpost.realtown.ActGround(services,768,128).floorBelow(x,128));
            starpost.scene.PlayScreen.drawHud(s.shell(),canvas,s.shell().ticks+s.ticks());
            lake.draw(s.shell(),canvas,s.lake(),player.getCentreX()-cx,player.getCentreY()+player.getYRadius()-cy,cx,cy,s.ticks());
            return;
        }
        if(s.kind().equals("hunt") && s.town().presentation()!=null) s.town().presentation().decoration(services,s.town());
        if(s.kind().equals("snowboard")) {
            board(canvas,s,player,cx,cy);
            // Winter dressing over the native ROM terrain: the world's snowfall, scrolled with the
            // camera, under the HUD band. On a snowy day the act's weather already draws it.
            if(s.game().weather!=starpost.core.Game.SNOW) starpost.scene.WorldWeather.snowfall(s.ticks(),canvas,cx,cy);
        }
        // The activity HUD band spans the picture; its readouts follow the player's HUD anchor.
        var frame=starpost.ui.HudFrame.of(canvas,s.shell());
        var m=s.shell().messages();
        canvas.fill(0,0,canvas.width(),28,0xFF000000);
        String label=s.kind().equals("race") ? starpost.core.Msg.text(m,"act.lap",Map.of("lap",Math.min(2,s.laps()+1),"total",2),"LAP "+Math.min(2,s.laps()+1)+" / 2")
            : s.kind().equals("hunt") ? starpost.core.Msg.text(m,"fest.ring_hunt.name","RING HUNT")
            : starpost.core.Msg.text(m,"fest.icecap.snowboard","SNOWBOARD RUN");
        canvas.text(label,frame.left()+8,6,Text.YELLOW);
        int run=Math.max(0,s.ticks()-Race.COUNTDOWN);
        String time=s.kind().equals("hunt")?Integer.toString(Math.max(0,(RingHunt.TICKS-run+59)/60)):String.format("%d:%02d",run/3600,run/60%60);
        Text.right(canvas,time,frame.right()-8,6,Text.WHITE);
        canvas.text(starpost.core.Msg.text(m,"act.rings",Map.of("count",player.getRingCount()),"RINGS "+player.getRingCount()),frame.left()+8,17,Text.WHITE);
        if(s.ticks()<Race.COUNTDOWN) {
            s.shell().art.hud.number(canvas,Integer.toString((Race.COUNTDOWN-s.ticks()+59)/60),canvas.width()/2f-12,70,3);
        }
        if(s.kind().equals("race")) {
            for(var r:s.rivals()) {
                int x=CourseLevel.START+Math.floorMod(Math.round(r.x()-r.startX),CourseLevel.lapLength())-cx;
                int y=Math.round(r.eggY)-cy;
                if(r.flies()) {
                    var ship=festivalArt.eggMobile();
                    if(ship!=null) { canvas.draw(ship.frame(5),x,y,SceneDraw.plain()); canvas.draw(ship.frame(2),x,y,SceneDraw.plain()); }
                } else Bodies.draw(peopleArt,canvas,"hero:"+r.who,Bodies.WALK,s.ticks(),x,y,false,0,SceneDraw.plain());
            }
        } else if(s.kind().equals("hunt") && s.champion()!=null) {
            var c=s.champion();
            Bodies.draw(peopleArt,canvas,"hero:"+RingHunt.champion(s.game()),Bodies.WALK,s.ticks(),c.x-cx,c.y+16-cy,c.facingLeft,0,SceneDraw.plain());
            Text.right(canvas,starpost.core.Msg.text(m,"act.champ",Map.of("count",c.score),"CHAMP "+c.score),frame.right()-8,17,Text.YELLOW);
        } else if(s.kind().equals("snowboard")) {
            Text.right(canvas,starpost.core.Msg.text(m,"act.tricks",Map.of("count",s.tricks()),"TRICKS "+s.tricks()),frame.right()-8,17,Text.YELLOW);
        }
    }

    /**
     * Sonic on his board, as Ice Cap's opening draws him: the native player is hidden while he rides
     * (ActivityController) and Map_SonicSnowboard's pose replaces him, board included.
     */
    private void board(SceneCanvas canvas,ActivitySession s,com.openggf.sprites.playable.AbstractPlayableSprite player,int cx,int cy) {
        if(!player.isHidden()) { airSince=-1; return; }
        var poses=festivalArt.sonicBoard(); if(poses==null) return;
        if(!player.getAir()) airSince=-1; else if(airSince<0 || airSince>s.ticks()) airSince=s.ticks();
        int frame=SnowboardPose.frame(player.getAir(),player.getAngle(),airSince<0?0:s.ticks()-airSince);
        // A crash keeps him on the board but flickers it, as invulnerability does.
        if(s.crash()>0 && s.ticks()/2%2==0) return;
        boolean left=player.getDirection()==com.openggf.physics.Direction.LEFT;
        canvas.draw(poses.frame(Math.min(frame,poses.frameCount()-1)),player.getCentreX()-cx,player.getCentreY()-cy,
            SceneDraw.plain().withFlipX(left));
    }
}
