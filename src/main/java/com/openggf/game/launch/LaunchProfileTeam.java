package com.openggf.game.launch;

import com.openggf.game.MasterTitleScreen;

/**
 * Provenance of session team overrides written from a game's hub launch profile. Recordings,
 * mod scenes, Stageplay and other session owners write the same overrides without it.
 */
record LaunchProfileTeam(MasterTitleScreen.GameEntry entry, String mainCharacter) { }
