// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.info;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** The states, things, sprite names, sounds and songs from {@code willitrun/info.bin}. One set per game. */
public final class Info {
    /** frame flag: full brightness; the frame number is {@code frame & FRAMEMASK}. */
    public static final int FF_FULLBRIGHT = 0x8000;
    public static final int FF_FRAMEMASK = 0x7fff;

    public final State[] states;
    public final MobjInfo[] things;
    public final String[] sprites;
    public final SfxInfo[] sounds;
    /** Song names; the lump is "D_" + name, upper-cased. */
    public final String[] music;

    public Info(byte[] data) {
        ByteBuffer in = ByteBuffer.wrap(data);
        states = new State[in.getInt()];
        things = new MobjInfo[in.getInt()];
        sprites = new String[in.getInt()];
        sounds = new SfxInfo[in.getInt()];
        music = new String[in.getInt()];
        for (int i = 0; i < states.length; i++) {
            State s = states[i] = new State();
            s.index = i;
            s.sprite = in.getInt();
            s.frame = in.getInt();
            s.tics = in.getInt();
            s.action = in.getInt();
            s.next = in.getInt();
            s.misc1 = in.getInt();
            s.misc2 = in.getInt();
        }
        for (int i = 0; i < things.length; i++) {
            MobjInfo m = things[i] = new MobjInfo();
            m.doomednum = in.getInt(); m.spawnstate = in.getInt(); m.spawnhealth = in.getInt();
            m.seestate = in.getInt(); m.seesound = in.getInt(); m.reactiontime = in.getInt();
            m.attacksound = in.getInt(); m.painstate = in.getInt(); m.painchance = in.getInt();
            m.painsound = in.getInt(); m.meleestate = in.getInt(); m.missilestate = in.getInt();
            m.deathstate = in.getInt(); m.xdeathstate = in.getInt(); m.deathsound = in.getInt();
            m.speed = in.getInt(); m.radius = in.getInt(); m.height = in.getInt(); m.mass = in.getInt();
            m.damage = in.getInt(); m.activesound = in.getInt(); m.flags = in.getInt(); m.raisestate = in.getInt();
        }
        for (int i = 0; i < sprites.length; i++) sprites[i] = text(in);
        for (int i = 0; i < sounds.length; i++) {
            SfxInfo s = sounds[i] = new SfxInfo();
            s.name = text(in);
            s.priority = in.getInt();
            s.link = in.getInt();
            s.pitch = in.getInt();
            s.volume = in.getInt();
        }
        for (int i = 0; i < music.length; i++) music[i] = text(in);
        if (in.hasRemaining()) throw new IllegalArgumentException("info.bin has trailing data");
    }

    private static String text(ByteBuffer in) {
        byte[] b = new byte[in.get() & 255];
        in.get(b);
        return new String(b, StandardCharsets.US_ASCII);
    }
}
