package com.openggf.game.save;

import com.openggf.game.session.WorldSession;
import com.openggf.game.session.WorldSessionPolicyAccess;

/** A host can narrow normal campaign writes without changing the public recording format. */
public enum CampaignSavePolicy {
    UNSAVED;

    static boolean allowsWrites(WorldSession world) {
        return WorldSessionPolicyAccess.getService(world, CampaignSavePolicy.class) != UNSAVED;
    }
}
