# Robotnik's Mansion

Robotnik has invited Sonic for the night. Something in the cloakroom has
tried on every hat in the house.

This example is in development for the published OpenGGF Mod API 0.8.0.
It uses the player's locked-on Sonic 3 & Knuckles game for the cast and
sound. This directory contains no cartridge data.

## Catching a guest

Walk towards the eyes. Hold the lamp button to shade the light, then let
go to startle the guest. Wait a little longer and you get extra time on
each pull. Wait too long and the guest gets to say boo first.

Once the horn catches hold, lean away from the guest. Tap the same button
when the line goes taut. Watch where the guest lands after each pull.
The first guest will wait while you get the hang of it.

[Tug](src/main/java/mansion/Tug.java) runs the encounter at 60 ticks per
second. [TugTest](src/test/java/mansion/TugTest.java) plays it with directions,
holds and fresh presses, including missed pulls and changes of side.
