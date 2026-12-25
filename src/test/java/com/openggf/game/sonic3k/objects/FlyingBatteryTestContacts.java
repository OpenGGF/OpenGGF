package com.openggf.game.sonic3k.objects;

/** Submit the same inputs as the plunger and the arm's terminal during the real object walk. */
public final class FlyingBatteryTestContacts {
    private FlyingBatteryTestContacts() { }

    public static void driveCage(FbzMinibossInstance cage) {
        if (cage.phaseName().equals("WAIT_PLUNGER")) cage.activateFromNativeP1Plunger();
        if (cage.phaseName().equals("ACTIVE") && cage.hitFlashUpdatesRemaining() == 0) {
            cage.publishScriptedTerminalImpact();
        }
    }
}
