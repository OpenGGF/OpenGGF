package starpost.realtown;

import com.openggf.camera.Camera;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.mods.scene.*;
import java.util.List;
import java.util.Map;
import starpost.art.Art;
import starpost.festivals.FestivalSystem;
import starpost.people.Bodies;
import starpost.people.PeopleArt;
import starpost.ui.Text;
import starpost.valley.Pickups;
import starpost.valley.Valley;

/** ROM presentation only; schedules, rewards and dialogue changes are never run during draw. */
public final class TownPresentation {
    boolean canDig(int x) { return play != null && shell != null && play.valleyDigAt(shell.game, x) != null; }
    private final Art art;
    private final PeopleArt peopleArt;
    private final FestivalSystem festivals;
    private final starpost.scene.PlayScreen play;
    private final starpost.scene.Shell shell;
    private final Map<SceneImage,List<LevelPictureCanvas.Span>> images=LevelPictureCanvas.cache();
    public TownPresentation(Art art,FestivalSystem festivals) {
        this(art,festivals,null);
    }
    public TownPresentation(Art art,FestivalSystem festivals,starpost.scene.PlayScreen play) {
        this(art,festivals,play,null);
    }
    public TownPresentation(Art art,FestivalSystem festivals,starpost.scene.PlayScreen play,starpost.scene.Shell shell) {
        this.art=art; peopleArt=new PeopleArt(art); this.festivals=festivals; this.play=play; this.shell=shell;
    }
    /** The retained context uses the same scoped donor route as the farm's soundtrack. */
    public void updateMusic(int x) {
        if (shell == null || play == null) return;
        play.chooseValleyMusic(shell,x);
        shell.music.update();
    }
    /** The whole drawn picture, NATIVE widescreen margins included; world points subtract worldX/Y. */
    private LevelPictureCanvas canvas(ObjectServices services) {
        return LevelPictureCanvas.level(services,images);
    }
    /**
     * Buildings, decks and the festival's back dressing, drawn between the act's foreground and its
     * sprites (ActSeasons' scenery stage) so Sonic, neighbours and pickups pass in front of them.
     */
    public void scenery(GraphicsManager graphics,Camera camera,TownSession town,boolean walkways) {
        var canvas=LevelPictureCanvas.level(graphics,images);
        if (festivals!=null) festivals.drawOnLevel(canvas,canvas.worldX(),canvas.worldY(),false,
            x->town.layout().ground.floorBelow(x,0),town.ticks());
        for (var place:town.layout().doors) door(canvas,town,place);
        if (!walkways) return;
        var route=town.walkRoute();
        var log=art.bridge.frame(0);
        var bridges=route.bridges();
        for (int n=0;n<bridges.size();n++) {
            var span=bridges.get(n); var walkway=bridgeWalkways.get(n);
            for (int i=0;i<span.logs();i++) {
                int x=span.left()+i*TownWalkRoute.STEP+8-canvas.worldX();
                if (x<-24 || x>canvas.width()+24) continue;
                int top=span.surface()+(walkway==null?0:walkway.offset(i));
                canvas.draw(log,x,top+log.originY()-canvas.worldY(),SceneDraw.plain());
            }
        }
    }
    private void door(LevelPictureCanvas canvas,TownSession town,Valley.Place place) {
        int x=place.x()-canvas.worldX();
        int floor=town.layout().ground.floorBelow(place.x(),0), y=floor-canvas.worldY();
        if (place.id().equals("museum") && play != null) {
            starpost.museum.MuseumSystem.drawTownAnnex(play,canvas,x,y);
            return;
        }
        SceneImage building=building(town,place);
        if (building!=null) canvas.draw(building,x-building.width()/2f,y-building.height()+2);
        else if (place.id().equals("capsule")) stand(canvas,art.capsule.frame(0),x,y);
        else if (place.id().equals("farm_gate")) stand(canvas,art.starpost.frame(0),x,y);
        int labelY=y-(building==null?56:building.height()+10);
        var m=shell!=null?shell.messages():town.messages();
        String label=place.id().equals("festival") && town.game().section(starpost.festivals.Festivals.class)!=null
                && town.game().section(starpost.festivals.Festivals.class).today(town.game())!=null
            ? starpost.core.Msg.text(m,"fest."+town.game().section(starpost.festivals.Festivals.class).today(town.game()).id+".name",place.label())
            : starpost.core.Msg.placeName(m,place.id(),place.label());
        if (x>=-150 && x<canvas.width()+150) {
            int width=canvas.textWidth(label)+8;
            int lh=Math.max(11,canvas.textHeight(label)+3);
            canvas.fill(x-width/2,labelY,width,lh,0xFF240000);
            canvas.text(label,x-width/2+4,labelY+2,Text.YELLOW);
        }
    }
    private SceneImage building(TownSession town,Valley.Place place) {
        var look=art.season(town.game().calendar.season());
        return switch (place.id()) {
            case "seed_stall"->look.seedStall; case "inn"->look.inn;
            case "workshop"->look.workshop; case "robomart"->look.robomart; default->null;
        };
    }
    /** TownDoor.enter's reach: the doorway Up would go in now, marked over the sprites. */
    private void doorPrompts(LevelPictureCanvas canvas,ObjectServices services,TownSession town) {
        var player=services.camera().getFocusedSprite();
        if (player==null||town.modal()) return;
        for (var place:town.layout().doors) {
            int floor=town.layout().ground.floorBelow(place.x(),0);
            if (Math.abs(player.getCentreX()-place.x())>place.halfWidth()||Math.abs(player.getCentreY()-floor)>48) continue;
            if (place.id().equals("museum") && play != null) continue;   // the annex draws no label
            SceneImage building=building(town,place);
            int x=place.x()-canvas.worldX(), labelY=floor-canvas.worldY()-(building==null?56:building.height()+10);
            if (x>=-150 && x<canvas.width()+150) starpost.ui.Prompt.draw(canvas,x,labelY-1,town.ticks());
        }
    }
    private static void stand(SceneCanvas canvas,SceneSprite sprite,int x,int feet) {
        canvas.draw(sprite,x,feet-(sprite.height()-sprite.originY()),SceneDraw.plain());
    }
    public void villager(ObjectServices services,TownSession town,TownVillager v) {
        var canvas=canvas(services);
        int x=v.getX()-canvas.worldX(), y=v.feet()-canvas.worldY();
        if (x<-60||x>canvas.width()+60) return;
        var player=services.camera().getFocusedSprite();
        String body=v.definition().body();
        // Standing poses run on the town clock, which keeps going while a doorway's fade holds the act.
        int pose=v.walking()?Bodies.WALK:player==null?Bodies.IDLE
            :Bodies.idlePose(body,town.ticks(),Math.abs(player.getCentreX()-v.getX()));
        Bodies.draw(peopleArt,canvas,body,pose,pose==Bodies.WALK?v.animation():town.ticks(),
            x,y,v.facingLeft(),0,SceneDraw.plain());
        if (player!=null&&Math.abs(player.getCentreX()-v.getX())<=40
                && Math.abs(player.getCentreY()+player.getYRadius()-v.feet())<=40) {
            var m=shell!=null?shell.messages():town.messages();
            String vName=starpost.core.Msg.text(m,"people."+v.definition().id+".name",v.definition().name);
            canvas.text(vName,x-canvas.textWidth(vName)/2,y+3,Text.YELLOW);
        }
        // TownController's talk reach: the action button would reach this neighbour now.
        if (player!=null&&!town.modal()&&Math.abs(player.getCentreX()-v.getX())<=22
                && Math.abs(player.getCentreY()+player.getYRadius()-v.feet())<=32) {
            SceneSprite idle=peopleArt.pose(body,Bodies.IDLE,0);
            starpost.ui.Prompt.draw(canvas,x,y-(idle==null?24:idle.height())-Bodies.lift(body,town.ticks())-2,town.ticks());
        }
    }
    private final java.util.Map<Integer,TownWalkway> bridgeWalkways=new java.util.HashMap<>();
    /** The live solid bridge for route bridge {@code n}, so the scenery pass draws its logs where they have sunk. */
    void walkway(int n,TownWalkway walkway) { bridgeWalkways.put(n,walkway); }
    private BridgeBend bend;
    /** The bend tables, read once from the player's Sonic 1 ROM. */
    public BridgeBend bridgeBend() {
        if (bend==null) bend=new BridgeBend(art.s1.read(BridgeBend.Y_MAX,17*16),art.s1.read(BridgeBend.ALIGN,16*16));
        return bend;
    }
    public void pickup(ObjectServices services,TownSession town,Pickups.Pickup pickup) {
        var canvas=canvas(services);
        float x=pickup.x()-canvas.worldX(), y=pickup.y()-canvas.worldY();
        if (x<-24||x>canvas.width()+24) return;
        if (pickup.item()==null) canvas.draw(art.ring.frame((int)(town.ticks()/8%4)),x,y,SceneDraw.plain());
        else art.icons.draw(canvas,town.game().item(pickup.item()),x-8,y-8,SceneDraw.plain());
    }
    /** A collected ring's sparkle (RingSparkle): Map_Ring frame 4-7 at its world position. */
    public void sparkle(ObjectServices services,float worldX,float worldY,int frame) {
        if (art.ring==null || frame>=art.ring.frameCount()) return;
        var canvas=canvas(services);
        canvas.draw(art.ring.frame(frame),worldX-canvas.worldX(),worldY-canvas.worldY(),SceneDraw.plain());
    }
    /** The festival's front dressing (bunting), over the characters. */
    public void decoration(ObjectServices services,TownSession town) {
        if (festivals==null) return;
        var canvas=canvas(services);
        festivals.drawOnLevel(canvas,canvas.worldX(),canvas.worldY(),true,
            x->town.layout().ground.floorBelow(x,0),town.ticks());
    }
    public void draw(ObjectServices services,TownSession town) {
        var canvas=canvas(services);
        doorPrompts(canvas,services,town);
        if(shell!=null) starpost.scene.PlayScreen.drawHud(shell,canvas,shell.ticks+town.ticks());
        if (!town.notice().isEmpty()) {
            canvas.fill(6,43,canvas.textWidth(town.notice())+8,13,0xE0101848);
            canvas.text(town.notice(),10,46,Text.WHITE);
        }
        var m=shell!=null?shell.messages():town.messages();
        if (town.speech()!=null) town.speech().draw(peopleArt,town.people(),town.game(),m,canvas,town.ticks());
        else if (town.askingGift()||town.invited()) {
            int y=canvas.height()-70;
            canvas.fill(8,y,canvas.width()-16,60,0xFF101848);
            String question;
            if (town.invited()) {
                var f=town.game().section(starpost.festivals.Festivals.class).today(town.game());
                String fName=starpost.core.Msg.text(m,"fest."+f.id+".name",f.name);
                question=starpost.core.Msg.text(m,"fest.ask.join",Map.of("festival",fName),"JOIN THE "+f.name+"?");
            } else {
                String iName=starpost.core.Msg.itemName(m,town.game().item(town.gift()));
                var v=town.people().cast.get(town.speaker());
                String vName=starpost.core.Msg.text(m,"people."+v.id+".name",v.name);
                question=starpost.core.Msg.text(m,"people.gift.ask",Map.of("item",iName,"name",vName),
                    "GIVE "+town.game().item(town.gift()).name()+" TO "+v.name+"?");
            }
            List<String> lines=Text.wrap(canvas,question,canvas.width()-36,starpost.core.Msg.lang(m));
            int pitch=Math.min(14,Text.lineHeight(canvas,lines));
            for (int i=0;i<Math.min(2,lines.size());i++) canvas.text(lines.get(i),18,y+8+i*pitch,Text.WHITE);
            String yesLabel=starpost.core.Msg.text(m,"confirm.yes","YES");
            String noLabel=starpost.core.Msg.text(m,"confirm.no","NO");
            canvas.text((town.yes()?"> ":"  ")+yesLabel,canvas.width()/2-64,y+39,town.yes()?Text.YELLOW:Text.GREY);
            canvas.text((town.yes()?"  ":"> ")+noLabel,canvas.width()/2+12,y+39,town.yes()?Text.GREY:Text.YELLOW);
        }
    }
}
