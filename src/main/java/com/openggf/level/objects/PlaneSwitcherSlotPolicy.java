package com.openggf.level.objects;

/** Internal registry capability for markers whose gameplay runs in an object slot. */
public interface PlaneSwitcherSlotPolicy {
    boolean planeSwitcherRequiresObjectSlot(ObjectSpawn spawn);
}
