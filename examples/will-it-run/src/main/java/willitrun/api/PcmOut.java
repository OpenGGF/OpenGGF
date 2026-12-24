// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

/** Where finished sound goes. The host plays each packet at once through SceneAudio.playGeneratedSfx. */
public interface PcmOut {
    /** At most half a second of signed mono samples at 8-48 kHz; false when it could not be played. */
    boolean play(int sampleRate, short[] mono);
}
