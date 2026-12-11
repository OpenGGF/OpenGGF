package starpost.realfest;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;
import starpost.art.RingSparkle;

/** Native level pickup with captured ownership; the champion shares the Ring Hunt's taken bits. */
public final class ActivityRing extends AbstractObjectInstance implements ModRewindRecreatable {
    private boolean collected;
    private transient ActivityPresentation presentation;
    /** Frames since this ring was collected, for its sparkle (RingSparkle); presentation only. */
    private transient int sparkle=RingSparkle.LENGTH;
    public ActivityRing(ObjectSpawn spawn) { super(spawn,"Festival ring"); }
    public boolean isPersistent() { return true; }
    public AbstractObjectInstance recreateForRewind(ObjectReconstructionContext context) { return new ActivityRing(context.spawn()); }
    public void update(int vIntRunCount,PlayableEntity entity) {
        var s=services().gameService(ActivitySession.class);
        if(sparkle<RingSparkle.LENGTH) sparkle++;
        if(s==null || !s.active() || !(entity instanceof AbstractPlayableSprite p) || s.heldPlayer()) return;
        if(!collected && Math.abs(p.getCentreX()-spawn.x())<p.getXRadius()+8 && Math.abs(p.getCentreY()-spawn.y())<p.getYRadius()+8) {
            // A Ring Hunt ring the champion already took is gone: no sparkle for it.
            boolean there=!s.kind().equals("hunt") || !s.taken(spawn.subtype());
            if(s.kind().equals("hunt")) s.take(spawn.subtype(),p); else p.addRings(1);
            collected=true; if(there) sparkle=0;
        }
    }
    public void appendRenderCommands(List<GLCommand> commands) {
        var s=services().gameService(ActivitySession.class);
        if(s==null || !s.active()) return;
        if(presentation==null) presentation=new ActivityPresentation(s);
        if(collected || s.kind().equals("hunt") && s.taken(spawn.subtype())) {
            if(RingSparkle.frame(sparkle)>=0) presentation.sparkle(services(),s,spawn.x(),spawn.y(),RingSparkle.frame(sparkle));
            return;
        }
        presentation.ring(services(),s,spawn.x(),spawn.y());
    }
}
