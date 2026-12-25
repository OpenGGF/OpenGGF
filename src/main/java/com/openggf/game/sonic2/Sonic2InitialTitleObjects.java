package com.openggf.game.sonic2;

import com.openggf.game.InitStep;
import com.openggf.game.PlayableEntity;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase;
import com.openggf.game.internal.NativeLevelLoadPlan;
import com.openggf.game.internal.NativeLevelLoadPlan.Section;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import java.util.List;

final class Sonic2InitialTitleObjects implements AutoCloseable {
    private final Sonic2InitialObjectInputs inputs;
    private ObjectManagerInternalAccess.NativeTitleObjectPass pass;

    Sonic2InitialTitleObjects(Sonic2InitialObjectInputs inputs) {
        this.inputs = inputs;
    }

    void prepare(ObjectManager objects, int cameraX, PlayableEntity player,
                 List<? extends PlayableEntity> sidekicks) {
        if (pass != null) throw new IllegalStateException("The initial RunObjects pass is already prepared");
        pass = ObjectManagerInternalAccess.prepareNativeTitleObjectPass(objects, cameraX, player, sidekicks);
    }

    /** The previous callback can change the live slot population before this method runs. */
    NativeLevelLoadPlan.Section nextCallback() {
        if (pass == null) throw new IllegalStateException("The initial RunObjects pass is not prepared");
        var callback = pass.prepareNextCallback();
        if (callback == null) {
            pass.complete();
            pass = null;
            return null;
        }
        return new Section(Phase.INITIAL_OBJECTS,
                () -> inputs.inputs(callback.objectId(), Sonic2InitialObjectInputs.Cut.DISPATCH),
                () -> true, List.of(),
                List.of(new InitStep("RunInitialObjectSlot",
                        "RunObject selects the next live slot (s2.asm:29833-29845)", callback.execute())));
    }

    @Override public void close() {
        var pending = pass;
        pass = null;
        if (pending != null) pending.close();
    }
}
