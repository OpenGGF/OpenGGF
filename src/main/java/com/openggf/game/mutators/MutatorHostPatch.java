package com.openggf.game.mutators;

import com.openggf.game.GameId;
import com.openggf.game.patch.GamePatch;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.patch.ResolutionResult;

import java.util.List;

/** Engine-owned contribution that may host a mutator catalogue after the whole patch stack resolves. */
public interface MutatorHostPatch extends GamePatch {
    boolean contributesMutators();

    MutatorSetupPage.Factory prepareSetup(GameId game, List<MutatorHostPatch> contributions);

    ResolutionResult hostMutators(ResolutionResult.Resolved resolved, GameplayLaunchRequest request,
                                  PatchContext context);
}
