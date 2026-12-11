package starpost.realtown;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.*;
import java.util.List;

/** ROM bridge-log stair/deck, real top-solid contact shared by player and scheduled neighbours. */
public final class TownWalkway extends AbstractObjectInstance implements ModRewindRecreatable,SolidObjectProvider {
    public TownWalkway(ObjectSpawn spawn) { super(spawn,"Town footpath"); }
    public boolean isPersistent() { return true; }
    public SolidObjectParams getSolidParams() { return SolidObjectParams.of(8,4,4); }
    public boolean isTopSolidOnly() { return true; }
    public void update(int vIntRunCount,PlayableEntity entity) {}
    public AbstractObjectInstance recreateForRewind(ObjectReconstructionContext context) { return new TownWalkway(context.spawn()); }
    /** The log deck is drawn by the town's scenery pass, under the characters standing on it. */
    public void appendRenderCommands(List<GLCommand> commands) {}
}
