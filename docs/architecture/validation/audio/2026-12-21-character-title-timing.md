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
19-frame spacing through the main phrase.

At `a7c088e4d1` the drums kept time, but the sustained A♭ from the
previous phrase still made the entrance sound late. Moving that note to
the next snare left the same problem. The new scores leave the opening
kick to the bass and chords. Two snare hits a sixteenth apart bring in
the C–D♭ slide on the second hit. The lead and its double enter together.
The high chimes that echoed the earlier A♭ are gone.

Compare the 14 attacks from tick 336 through 630 in `Hook B / Lead`
with FM channel 0. Subtract the first attack in each score and scale the
full song’s intervals from 21 to 18 ticks per eighth note. That preserves
the rhythm of the climb and the early arrival of the held high A♭.

| Title | Bass and kick | Snare fill | First C | Four steps on kicks | Held A♭ and kick |
| --- | ---: | --- | ---: | --- | ---: |
| Sonic 1 | 57 | 76, 85 | 85 | 209, 247, 285, 323 | 351 |
| Sonic 2 | 76 | 95, 104 | 104 | 228, 266, 304, 342 | 371 |

## Sonic 3 & Knuckles opening

At `ea7028bbb7` the rising sound used the right instrument, but both
sweeps started a semitone low. The first PSG line played eleven semitones
high. Changing only the FM notes left the bright line in the wrong octave.

The two FM voices now start on E. Voice 4 enters on channel 2 at frame 96
and on channel 0 at frame 108, with the second detuned by −10. The PSG
lines climb alternately, three frames apart.

The hook at `4010498a2e` ran on a 20-frame pulse. The lead and its
double played two frames apart. Moving the hook into A major and
lowering the lead at `766800d1d2` put it closer to the title brass but
lost the register of the song. Auditions that also matched the native
A4 opening and backbeat made the tune hard to recognise.

At `5bc3974332` the sweeps held E until the E♭ pickup. Both voices
stopped as the lead and brass came in. The level rose by 2.76 dB
across the join. At `4d24f47a02` easing down from E to E♭ over twelve
frames softened the change but gave the held note an audible pitch dip.

Let the synth reach E♭ on the way up. The first 154 frames match
`5bc3974332` exactly (123,200 stereo sample pairs at 48 kHz). At frame
154 on FM channel 2 and 166 on channel 0, hold the sweep two frames
earlier. Its final step takes the frequency number from 1510 or 1500
to 1532. Both voices then hold steady. Check that the sum of `fnum`,
`detune` and `modulation` never decreases during either sweep.
Block 4 at 1532 has the same pitch as the lead at block 5, F-number
766. The last bass and PSG notes follow the new key from frame 156.

At `63bfc25c85` the synth held its pitch but a new instrument still
attacked the first note. At `4d3f881cfc` the synth carried that note,
but channel 0 grew too loud. Its volume offset dropped from 21 to 8
in ten frames while both voices were still playing.

Keep the synth on E♭ at its original level across the drum hit at
frame 192. Check voice 4 on both channels in `channels.csv`. Channel
0 keeps volume offset 21 until it releases at frame 224. Channel 2
stays at 16 until frame 218, then fades out by frame 231 in place
of the first echo. The usual lead enters on the second note at frame
235. The last six frames before the drum hit and first six after it
differ by 1.20 dB in stereo RMS. Compared with `4d3f881cfc`, only
frames 192–224 of the probe audio change.

To check for a second attack, enable `FINE` logging for
`com.openggf.audio.smps.SmpsSequencer` and its console handler. Run
the probe for 235 frames. Each of channels 0 and 2 should log just
one `FM KEY ON` during the rise and pickup combined. A position
change in `events.csv` can be a volume change on a tied note.

Compare the two *Sunshine* cues from frame 96 on Sonic 3 and frame
192 on Sonic 3 & Knuckles. All 43 drum hits match. Each arrangement
uses its own title voices, so compare pitch classes and rests across
these channels. For the locked-on pickup check E♭ on voice 4 as above.
Resume the comparison on channel 0 at frame 224 and channel 2 at 231.

| Part | Sonic 3 FM channel | Locked-on FM channel |
| --- | --- | --- |
| Lead | 0 | 0 |
| Echo | 1 | 2 |
| Bass | 2 | 1 |
| Left and right harmony | 3, 4 | 4, 3 |

For a direct check against the full song, take the last note of
`Hook A / Lead` as tick −42 and `Hook B / Lead` through tick 630.
For each tick `t` in this phrase the locked-on frame is
`234 + t + floor((138 + t) / 127)`. The score holds the first
note from the sweep. Check its sounding pitch in `channels.csv`.
Channel 0 has no new event between frames 166 and 224.
The remaining 30 attacks and 64 tied pitch steps match in pitch and
timing. Keep the last A♭ instead of playing the descending slide into
the next phrase.

Sonic 3 uses 21 ticks per eighth note. Its tempo byte of 2 adds
one frame per 127 ticks. The locked-on score writes those frame
intervals directly so that the intro can keep its original clock.
On the locked-on title, FM channel 0 lands on A♭ at frame 870
(block 5, F-number 1023). Hold that last note for 46 frames and
leave six frames of release. The last active frame is 921, before
the demo transition.

Compare the first 154 frames of `channels.csv` with the cartridge, using
zero-based FM channels 0, 2, 3 and 4 and all three PSG channels. Check
rests first. For sounding notes compare the block, the sum of `fnum`,
`detune` and `modulation`, the volume offset, voice, pan and envelope.
The middle PSG channel starts at 1015 + 12 in the score and 1023 + 4 on
the cartridge, before modulation. The period is the same. The bass and
drums keep the arrangement’s rhythm.

## Repeat the check

Run [CharacterMusicProbe](../../../../src/test/java/com/openggf/tools/audio/CharacterMusicProbe.java)
on the test classpath in a fresh JVM. Supply a verified cartridge, a packed
mod and local character ID (or `--stock`), 1–3600 frames and a new output
directory.
For example, after building the bundled mods and compiling the test tools, run
the following with `CP` set to the test classpath and `OUT` to a scratch directory.

```sh
java -cp "$CP" com.openggf.tools.audio.CharacterMusicProbe s1.gen \
    target/bundled/mica-and-talon-0.1.0.jar mica 450 "$OUT/sonic1"
java -cp "$CP" com.openggf.tools.audio.CharacterMusicProbe s2.gen \
    target/bundled/mica-and-talon-0.1.0.jar talon 600 "$OUT/sonic2"
java -cp "$CP" com.openggf.tools.audio.CharacterMusicProbe s3k.gen \
    --stock 192 "$OUT/locked-on-reference"
java -cp "$CP" com.openggf.tools.audio.CharacterMusicProbe s3k.gen \
    target/bundled/mica-and-talon-0.1.0.jar mica 960 "$OUT/locked-on"
```

Listen to `title.wav` alongside `events.csv`. The probe plays the title at NTSC
speed and full music volume without opening a sound device. Each event marks
a change of track position. A tied pitch bend or volume step can produce an
event without a fresh attack. In the Sonic 1 and 2 scores DAC 129 is the kick,
DAC 130 the snare, and FM channels 0 and 1 carry the lead and bass.
`channels.csv` includes every active channel on every frame, so it also
shows the pitch changing between events.

Check the actual title separately for sound effects and demo transitions.
With MICA leading on REV01 at 60 Hz, the last active tracks were at
frame 420 in Sonic 1 and 456 in Sonic 2. The title screens left at 428
and 585 respectively. Keep the rendered audio local.
