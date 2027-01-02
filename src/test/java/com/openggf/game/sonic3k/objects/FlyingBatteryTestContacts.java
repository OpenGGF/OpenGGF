package com.openggf.game.sonic3k.objects;

/** Submit the arm's terminal impact after the runner has started the fight on the plunger. */
public final class FlyingBatteryTestContacts {
    private FlyingBatteryTestContacts() { }

    public static void driveCage(FbzMinibossInstance cage) {
        if (cage.phaseName().equals("ACTIVE") && cage.hitFlashUpdatesRemaining() == 0) {
            cage.publishScriptedTerminalImpact();
        }
    }
}
