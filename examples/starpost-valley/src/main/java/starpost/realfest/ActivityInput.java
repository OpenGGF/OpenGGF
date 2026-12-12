package starpost.realfest;

import com.openggf.control.*;
import com.openggf.game.*;

/** The native player receives all movement; B is casting/interaction and modal fights hold input. */
public final class ActivityInput implements LevelInputOverlay,GameplayInputFilter {
    private final ActivitySession session;
    public ActivityInput(ActivitySession session) { this.session=session; }
    public PlayerInputState filter(PlayerInputState raw) {
        if(!session.active()) return raw;
        if(session.heldPlayer()) return PlayerInputState.neutral();
        return raw.withoutActions(PlayerInputState.Action.B);
    }
    public boolean handleInput(InputHandler input) {
        if(!session.active()) return false;
        var pad=input.logical().player1(); int hotbar=-1;
        for(int i=0;i<9;i++) if(input.isKeyPressed(49+i)) hotbar=i;
        if(input.isKeyPressed(48)) hotbar=9;
        session.input(input.isKeyPressed(88)||pad.actionPressed(PlayerInputState.Action.B),
            input.isKeyDown(88)||pad.actionHeld(PlayerInputState.Action.B),
            input.isKeyPressed(258)||pad.startPressed(),
            input.isKeyPressed(90)||input.isKeyPressed(32)||pad.actionPressed(PlayerInputState.Action.A)||pad.actionPressed(PlayerInputState.Action.C),hotbar);
        return session.heldPlayer()||pad.startPressed();
    }
}
