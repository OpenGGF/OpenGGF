package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.SolidObjectListener;

abstract class S3kInvisibleHazard extends Sonic3kInvisibleBlockObjectInstance implements SolidObjectListener {
    private boolean initialized;
    boolean contactsEnabled;

    S3kInvisibleHazard(ObjectSpawn spawn, String name) {
        super(spawn, name);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (selectHurtFace()) {
            super.update(vIntRunCount, player);
        }
    }

    final boolean selectHurtFace() {
        // Obj_InvisibleHurtBlockHorizontal and Obj_InvisibleHurtBlockVertical
        // return after selecting a flipped face. Only the top falls through.
        // See loc_1F448 and loc_1F5F0.
        contactsEnabled = initialized || (spawn.renderFlags() & 3) == 0;
        initialized = true;
        return contactsEnabled;
    }

    @Override
    public boolean isSolidFor(PlayableEntity player) {
        return contactsEnabled;
    }

    final boolean isActiveHurtFace(SolidContact contact) {
        int renderFlags = spawn.renderFlags() & 0x03;
        if ((renderFlags & 0x01) != 0) {
            return contact.touchSide();
        }
        if ((renderFlags & 0x02) != 0) {
            return contact.touchBottom();
        }
        return contact.standing();
    }
}
