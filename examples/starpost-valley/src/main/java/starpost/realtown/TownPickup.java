package starpost.realtown;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.*;
import java.util.List;
import starpost.valley.Pickups;

/**
 * The day's rings and forage, as one object: the scene's exact availability and reward rules.
 * One slot holds them all. Sonic 3&amp;K has 90 dynamic object slots, and a slot per pickup (about 70)
 * on top of the town's people and doors filled them, so the last pickups and the act's own Star
 * Post, spring and loop path swappers could not load.
 */
public final class TownPickup extends AbstractObjectInstance implements ModRewindRecreatable {
    public TownPickup(ObjectSpawn spawn) { super(spawn,"Town pickups"); }
    public boolean isPersistent() { return true; }
    public int getPriorityBucket() { return 3; }
    private TownSession town() { return services().gameService(TownSession.class); }
    private List<Pickups.Pickup> today(TownSession t) {
        return t.pickups().today(t.game(),t.layout().ground,t.layout().springX,t.layout().loopX);
    }
    public void update(int vIntRunCount, PlayableEntity player) {
        TownSession town=town();
        if (town==null || !town.active() || town.modal() || player==null) return;
        for (Pickups.Pickup pickup : today(town)) {
            if (Math.abs(player.getCentreX()-pickup.x())<12 && Math.abs(player.getCentreY()-pickup.y())<22
                && town.pickups().collect(pickup.index(),pickup.item(),town.game())) {
                town.collected(pickup.item());
                if (pickup.item()==null) services().levelGamestate().addRings(1);
                services().playSfx(pickup.item()==null?starpost.scene.Sfx.RING:starpost.scene.Sfx.GRAB);
            }
        }
    }
    public AbstractObjectInstance recreateForRewind(ObjectReconstructionContext context) { return new TownPickup(context.spawn()); }
    public void appendRenderCommands(List<GLCommand> commands) {
        TownSession town=town();
        if (town==null || !town.active() || town.presentation()==null) return;
        for (Pickups.Pickup pickup : today(town))
            if (!town.pickups().taken(pickup.index())) town.presentation().pickup(services(),town,pickup);
    }
}
