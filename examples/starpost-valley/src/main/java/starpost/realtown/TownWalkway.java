package starpost.realtown;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.*;
import java.util.List;

/** A Green Hill log bridge (Sonic 1 Obj11) over a pit on the town route: one top-solid deck the
 * width of its logs, whose logs sag under the standing player and spring back when he leaves.
 * The deck surface is the banks' height and each 16-pixel log hangs below it, as in Bri_Main. */
public final class TownWalkway extends AbstractObjectInstance implements ModRewindRecreatable,SolidObjectProvider {
    /** Bri_Action: the depression angle climbs to $40 by 4 a frame while stood on, then falls back. */
    static final int MAX_ANGLE=0x40, ANGLE_STEP=4;
    private int angle, playerLog;
    public TownWalkway(ObjectSpawn spawn) { super(spawn,"Town bridge"); }
    public boolean isPersistent() { return true; }
    private TownWalkRoute.Span span() {
        var town=services().gameService(TownSession.class);
        if(town==null || town.walkRoute()==null) return null;
        var bridges=town.walkRoute().bridges();
        return spawn.subtype()>=0 && spawn.subtype()<bridges.size()?bridges.get(spawn.subtype()):null;
    }
    private int logs() { var span=span(); return span==null?1:span.logs(); }
    /** The deck stands where the player's log has sunk to, so riding follows the bend. */
    public int getY() { return spawn.y()+4+offset(playerLog); }
    public SolidObjectParams getSolidParams() { return SolidObjectParams.of(logs()*8,4,4); }
    public boolean isTopSolidOnly() { return true; }
    public void update(int vIntRunCount,PlayableEntity entity) {
        register();
        int logs=logs(), left=spawn.x()-logs*8;
        boolean on=entity!=null && !entity.getAir() && entity.getCentreX()>=left && entity.getCentreX()<left+logs*16
            && Math.abs(entity.getCentreY()+entity.getYRadius()-(getY()-4))<=4;
        if(on) {
            playerLog=Math.max(0,Math.min(logs-1,(entity.getCentreX()-left)/16));
            angle=Math.min(MAX_ANGLE,angle+ANGLE_STEP);
        } else angle=Math.max(0,angle-ANGLE_STEP);
    }
    /** Bri_Bend: log {@code i}'s drop below the deck for the current player log and angle. */
    int offset(int i) {
        var town=services().gameService(TownSession.class);
        var presentation=town==null?null:town.presentation();
        return presentation==null?0:BridgeBend.offset(presentation.bridgeBend(),logs(),playerLog,i,angle);
    }
    public AbstractObjectInstance recreateForRewind(ObjectReconstructionContext context) { return new TownWalkway(context.spawn()); }
    /** The log deck is drawn by the town's scenery pass, under the characters standing on it. */
    public void appendRenderCommands(List<GLCommand> commands) { register(); }
    /** Lets the scenery pass find this bridge's bend. */
    private void register() {
        var town=services().gameService(TownSession.class);
        if(town!=null && town.presentation()!=null) town.presentation().walkway(spawn.subtype(),this);
    }
}
