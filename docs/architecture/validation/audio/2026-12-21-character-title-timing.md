# Character title music timing

MICA and TALON’s *Run Into the Sunshine* sounded uneven in Sonic 1 and 2.
At `79ce90fee1` the opening A♭ was back in the score, but the snares counted
in faster than the song. In both versions there were two kicks roughly a
sixteenth note apart when the lead entered.

The first percussion events below are NTSC presentation frames, starting at
the music request. Each row ends with the first snare after the lead enters.

| Title | Score | Count-in | Lead and kick | Next kick before snare | Snare |
| --- | --- | --- | ---: | ---: | ---: |
| Sonic 1 | `79ce90fee1` | Snares 0, 14, 28 | 42 | 52 | 72 |
| Sonic 1 | `a7c088e4d1` | Snares 0, 19, 38 | 57 | — | 76 |
| Sonic 2 | `79ce90fee1` | Kick 0, snares 12, 30, 47 | 64 | 75 | 97 |
| Sonic 2 | `a7c088e4d1` | Kick 0, snares 19, 38, 57 | 76 | — | 95 |

An even 20-tick count at the old Sonic 1 tempo left only 32 ticks for the
last note. A trial with the lead ahead of the first kick still left the
entry ambiguous. Both revised scores use 18 ticks per eighth note. The
Sonic 1 timeout of 19 and Sonic 2 accumulator weight of 242 give the same
19-frame spacing through the main phrase. The doubled lead now plays
alongside the melody. The climb keeps its syncopation.

## Repeat the check

Run [CharacterMusicProbe](../../../../src/test/java/com/openggf/tools/audio/CharacterMusicProbe.java)
on the test classpath in a fresh JVM. Supply a verified cartridge, a packed
mod, the local character ID, 1–3600 frames and a new output directory.
For example, after building the bundled mods and compiling the test tools, run
the following with `CP` set to the test classpath and `OUT` to a scratch directory.

```sh
java -cp "$CP" com.openggf.tools.audio.CharacterMusicProbe s1.gen \
    target/bundled/mica-and-talon-0.1.0.jar mica 450 "$OUT/sonic1"
java -cp "$CP" com.openggf.tools.audio.CharacterMusicProbe s2.gen \
    target/bundled/mica-and-talon-0.1.0.jar talon 600 "$OUT/sonic2"
```

Listen to `title.wav` alongside `events.csv`. The probe captures the prepared
package at NTSC speed and full music volume without opening a sound device.
Each CSV row marks a change of track position. A tied pitch bend or volume
step can produce a row without a fresh attack. In these two songs DAC 129 is
the kick, DAC 130 the snare, and FM channels 0 and 1 carry the lead and bass.

Check the actual title separately for sound effects and demo transitions.
With MICA leading on REV01, the final chord started at frames 361 and 380
respectively. The last active tracks were at 420 and 465, before the title
screens left at 428 and 585. Keep the rendered audio local.
