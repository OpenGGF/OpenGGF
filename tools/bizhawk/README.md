# Native reference capture

[`capture_native_references.py`](capture_native_references.py) runs a supplied
Lua exporter in Linux BizHawk 2.11/GPGX with an isolated configuration. It works
with explicit ROM/BK2 inputs and a zone-owned plan; it supplies no zone selection,
checkpoint offsets or gameplay setup. Canonical trace recording remains in
the [TraceChaser capture workflow](../../.agents/skills/bizhawk-headless-trace/SKILL.md).

## Compare Crackers and Chaotix in BizHawk

[CrackersLinkProbe](CrackersLinkProbe.cs) normally runs 730 inputs from power-on
in stock BizHawk 2.11 (Genesis Plus GX). It reads the verified 1 MiB image
on stdin. It prints a hash of the collision banks and maps, then both
players' positions and pull at the first stretch. The optional second argument
records the inputs and outputs of each `sub_CBC0` call in a new scratch
file. The Java probe checks them individually. See the
[expected results](../../docs/architecture/research/2027-01-01-sonic-crackers-chaotix.md#native-check).
[ChaotixLinkProbe](ChaotixLinkProbe.cs) uses stock PicoDrive for either
32X release. Select a [short check](#check-the-32x-link) or compare
[whole stages](#check-the-chaotix-stage-maps-rubber-band-and-sprite-layer).
Both probes use controller inputs only, outside the TraceChaser game catalogue.

Compile the Java probe first and run from the repository root in Bash. Set `BIZHAWK_HOME` to the verified
2.11 installation, `TASK_DIR` to an empty absolute scratch directory and
`ROM` to the raw file under test. For a zip or 7z file, set `ARCHIVE`
and the exact `MEMBER` name instead of `ROM`. Set `TRACECHASER_REPO` if the
pinned commit is available in another checkout.

```bash
set -euo pipefail
: "${BIZHAWK_HOME:?}" "${TASK_DIR:?}"
unset DISPLAY WAYLAND_DISPLAY XAUTHORITY
export TMPDIR="$TASK_DIR" MONO_PATH="$BIZHAWK_HOME/dll" LD_LIBRARY_PATH="$BIZHAWK_HOME/dll"
pin=$(git rev-parse HEAD:tools/tracechaser)
for src in MutableController RomAsset NoFirmwareProvider; do
    git -C "${TRACECHASER_REPO:-tools/tracechaser}" show \
        "$pin:bizhawk-headless/src/Core/$src.cs" > "$TASK_DIR/$src.cs"
done
agent-run --cores 2 --mem 192M --est 2s -- mono /usr/lib/mono/msbuild/Current/bin/Roslyn/csc.exe \
    /nologo /langversion:7.3 /out:"$TASK_DIR/link.exe" \
    /reference:/usr/lib/mono/4.8-api/Facades/netstandard.dll \
    /reference:"$MONO_PATH"/{BizHawk.Emulation.Cores,BizHawk.Emulation.Common,BizHawk.Common,BizHawk.Emulation.DiscSystem,BizHawk.BizInvoke,Newtonsoft.Json}.dll \
    "$TASK_DIR"/{MutableController,RomAsset,NoFirmwareProvider}.cs tools/bizhawk/{Crackers,Chaotix}LinkProbe.cs
read_image() {
    if [[ -n ${ARCHIVE:-} ]]; then
        7z x -so -- "$ARCHIVE" "${MEMBER:?}"
    else
        cat -- "${ROM:?}"
    fi
}
```

For Crackers, select the April prototype. Leave the observation path out
of the Mono command for a short run without execute callbacks.

```bash
for route in techno-tower speed-slider opposed; do
    observations="$TASK_DIR/$route.txt"
    read_image | agent-run --cores 1 --mem 320M --est 2s -- \
        mono "$TASK_DIR/link.exe" "$route" "$observations" | grep '^Crackers'
    read_image | java -Djava.io.tmpdir="$TASK_DIR" -cp target/classes \
        com.openggf.tools.crackers.CrackersProbe - --check "$observations" |
        grep -E 'maps SHA-1|^Matched'
done
```

### Check both players from the start of the stage

Compile the same probe and set `read_image` as above. With `--steps` the
probe samples both controllers at `sub_CCCA`, before a pickup can consume
the action button. It records the completed update after the sprite list
at `$8A38` or at `loc_EC20` if the stage ends. A slow update can span
more than one display frame.

The [Java comparison](../../src/main/java/com/openggf/game/crackers/CrackersComparison.java)
starts from the stage header. Only the controllers drive it. In solo
mode it derives the second pad from the first and checks the delay.
The other columns compare both centres and velocities including their
fractions, ground speed, pull, angles, selected flags, state, animation,
distance, both cameras and whether the stage ended. For each ring in list order, the
probe hashes X, Y, both velocity components and remaining life. The
32-bit checksum starts at one. Multiply by 31 before adding each integer.
The probe also records the ring count.

The final column checks the 320 × 224 picture. The core presents the
update on its next frame. The probe waits for that frame, discards alpha
and writes the same 32-bit checksum as Java's `Arrays.hashCode(int[])`
over row-major RGB. Java draws the session with the limited channel range
for this comparison. No pictures go in the file.

```bash
for route in techno-tower opposed jump pass return charge solo climb speed-slider speed-jump speed-cross speed-steep speed-return speed-top; do
    observations="$TASK_DIR/$route.steps"
    read_image | agent-run --cores 2 --mem 256M --est 10s -- \
        mono "$TASK_DIR/link.exe" "$route" --steps "$observations"
    case "$route" in
        speed-*) args=(speed-slider) ;;
        solo) args=(techno-tower) ;;
        *) args=(techno-tower --two-player) ;;
    esac
    read_image | agent-run --cores 2 --mem 288M --est 7s -- \
        java -XX:ActiveProcessorCount=2 -Xmx256m -Djava.io.tmpdir="$TASK_DIR" -cp target/classes \
            com.openggf.tools.crackers.CrackersPlay - "${args[@]}" --check "$observations"
done
```

The checker stops at the first gameplay difference. A picture difference
still fails the check, but the comparison continues to the end so the
first bad picture and both totals are available. Updates start at zero.
Run again with new paths to check determinism. Keep the observations local.

Run the [spike checks](../../docs/architecture/validation/levels/crackers-side-stages.md#spike-hit)
separately with `techno-tower --two-player`. Use `spikes` for one hit,
`spikes-pair` to hit both players or `spikes-return` to bring the first player
back onto the spikes twice. Each run should match every gameplay update
and exit with a picture difference. A long scatter can take more than
one display per update. The recorder rejects two updates in a single
display because it cannot give each one its own picture.

### Check the whole Crackers cartridge

Compile the same probe and use the same `read_image` function. The
[Java runner](CrackersScreens.java) drives the game from power-on and
writes just pad states, scene labels and picture checksums to a new file.
The C# probe gives the core only the pad states. Each side loads the
verified image independently. The schedule skips unpolled loading time
in Java. It never reads the native core's state or adjusts the game
according to the result.

```bash
agent-run --cores 2 --mem 160M --est 2s -- javac -proc:none \
    -J-Djava.io.tmpdir="$TASK_DIR" -cp target/classes -d "$TASK_DIR" tools/bizhawk/CrackersScreens.java
check_crackers_screens() {
    local route=$1 file=$2
    shift 2
    read_image | agent-run --cores 2 --mem 256M --est 20s -- \
        java -XX:ActiveProcessorCount=2 -Xmx170m -Djava.io.tmpdir="$TASK_DIR" \
        -cp "$TASK_DIR:target/classes" CrackersScreens "$route" "$file" "$@"
    read_image | agent-run --cores 1 --mem 256M --est 12s -- \
        mono "$TASK_DIR/link.exe" --screens "$file"
}
for route in option rainbow electric pause slider-time tower-time tower-{1..5} circuit pair; do
    check_crackers_screens "$route" "$TASK_DIR/$route.screens"
done
```

Start with `circuit` to visit all four maps and return to the Tower.
The `pair` run follows the same path with two players. Both pads hold
Right in Speed Slider. The low byte in the buttons column gives the
first pad and the high byte gives the second.
The numbered Tower routes select each attraction from the menu.
`option` checks the sound test display and return. The output reports
each group of samples and the first differing display from power-on.
A mismatch exits with an error after printing all groups.

The default runs compare completed pictures, including the wait on a
card, paused play and both result countdowns. To include partial changes
to the card, pause window or column too, use a fresh file. The
[extended checks](../../docs/architecture/validation/levels/crackers-side-stages.md#the-whole-cartridge)
currently report differences on those changes.

```bash
check_crackers_screens circuit "$TASK_DIR/circuit.transitions" --with-transitions
```

### Check the 32X link

For either retail Chaotix region, select the corresponding image using
`ROM` or `ARCHIVE` and `MEMBER` in the same shell. Deterministic PicoDrive
requires [all three 32X BIOS files](https://github.com/TASEmulators/BizHawk/blob/2.11/src/BizHawk.Emulation.Common/Database/FirmwareDatabase.cs#L80-L83)
in `$BIZHAWK_HOME/Firmware`. The probe checks each file's size and SHA-1
and requires the core to report deterministic 32X operation. Keep the
firmware and the observations local.

```bash
observations="$(mktemp -d "$TASK_DIR/chaotix-XXXXXXXX")/link.txt"
read_image | agent-run --cores 2 --mem 192M --est 9s -- \
    mono "$TASK_DIR/link.exe" chaotix "$observations" | grep '^Chaotix'
read_image | java -Djava.io.tmpdir="$TASK_DIR" -cp target/classes \
    com.openggf.tools.crackers.CrackersProbe - --check "$observations"
```

### Check the Chaotix stage maps, rubber band and sprite layer

The same binary can run either route from a cold start. `chaotix`
leaves the pads idle after Start and follows all five demos.
`chaotix-island` enters the colour code through Options and starts
Isolated Island from level select. Hold Right to cross the vertical
seam and switch paths. The probe handles all button presses.

Use the same Bash session and selected cartridge. Each run creates
a new observation file. Keep both regions' output separate.

```bash
check_chaotix_stage() {
    local route=$1 mode=$2 estimate=$3 observations
    observations="$(mktemp -d "$TASK_DIR/chaotix-XXXXXXXX")/stage.txt"
    read_image | agent-run --cores 1 --mem 128M --est "$estimate" -- \
        mono "$TASK_DIR/link.exe" "$route" "$mode" "$observations" | grep '^Chaotix'
    read_image | agent-run --cores 3 --mem 288M --est 5s -- \
        java -XX:ActiveProcessorCount=3 -Xmx184m -Djava.io.tmpdir="$TASK_DIR" -cp target/classes \
        com.openggf.tools.crackers.CrackersProbe - --check "$observations"
}
check_chaotix_stage chaotix --steps 42s
check_chaotix_stage chaotix --sprites 155s
check_chaotix_stage chaotix-island --steps 7s
check_chaotix_stage chaotix-island --sprites 19s
```

- `--steps` checks the [foreground and band](../../docs/architecture/research/2027-01-01-sonic-crackers-chaotix.md#both-corners-and-the-path-change).
  Each interval starts with the live centres and player conditions and
  includes the pad states sampled by the game. Java carries the focus
  and band state across updates. No recorded answers feed the calculation.
- `--sprites` checks [indexed pictures](../../docs/architecture/research/2027-01-01-sonic-crackers-chaotix.md#checking-every-indexed-picture)
  using the camera and the drawables observed at the next controller poll.
  The game can keep a picture across several polls. The comparison counts
  those polls separately and checks every new picture against its hash.
  A matching picture checks sprite drawing. It leaves palette changes
  and the final Mega Drive and 32X composite untested.

Each format records the cartridge SHA-1, consecutive poll numbers and
an end count. The probe stops on missing data or a mismatch. Run twice
and use `cmp` on the two observation files to check repeatability.

### Replay Isolated Island from the controllers

Use the [same shell and firmware](#check-the-32x-link). Choose the
Japan/USA or Europe image before the loop. Repeat with the other region.
For a shorter check, use `check_island_play training`.

```bash
check_island_play() {
    local observations
    observations="$(mktemp -d "$TASK_DIR/chaotix-XXXXXXXX")/$1.txt"
    read_image | agent-run --cores 1 --mem 96M --est 9s -- \
        mono "$TASK_DIR/link.exe" chaotix-island --play "$1" "$observations" | grep '^Chaotix'
    read_image | agent-run --cores 2 --mem 208M --est 3s -- \
        java -XX:ActiveProcessorCount=2 -Xmx128m -Djava.io.tmpdir="$TASK_DIR" -cp target/classes \
        com.openggf.tools.crackers.CrackersProbe - --check "$observations"
}
for route in run brace glide throw charge up jump rail hop post shoes goal training; do
    check_island_play "$route" || break
done
```

Each run starts at power-on. `training` goes through the ordinary title
menu, picks Training and Isolated Island 1, then accepts Knuckles and
Mighty. `goal` and the other routes use Level Select. Both ways in
[reach the same sign](../../docs/architecture/validation/levels/chaotix-isolated-island.md#training-and-the-title).

The file begins when both players exist.
The opening rows advance the spin and release it. The only inputs after
that are the physical buttons sampled for each poll. The recorder keeps
the delayed partner pad and the two players' processed buttons separate
from that input. The Java game derives them for comparison.

`chaotix-play-v1` checks the cartridge SHA-1, poll order, 21 fields for
each player, the camera, ring balance, time, goal flag and final totals.
A gap, changed result or truncated recording fails the check. On
`goal` and `training` the recorder also checks the team, entry path
and request for the title after the sign.
The live practice session stops at the sign. See the [route results](../../docs/architecture/validation/levels/chaotix-isolated-island.md)
for the difference between this check and the separate picture tests.

### Check the Scenario Quest opening

Use the [same shell and firmware](#check-the-32x-link) with each retail
image. This prints a short report. It leaves no save or recording.

```bash
read_image | agent-run --cores 1 --mem 144M --est 10s -- \
    mono "$TASK_DIR/link.exe" chaotix-intro | grep '^Chaotix'
```

The script chooses No Save, gets Knuckles to Espio and presses Start
then A to leave the lesson. It checks the [map sequence](../../docs/architecture/research/2027-01-01-sonic-crackers-chaotix.md#scenario-quest),
the team, rings and time, then holds Right until both players move.
This check runs on the original game only.

## Run a diagnostic

Use absolute paths. `ROM_SHA1` is the independently verified expected ROM hash
(see the root ROM identity table); `TASK_DIR` is an external task directory.
`OUTPUT` must not exist. Install Mono, `monodis`, and official BizHawk 2.11;
framebuffer content checks additionally require Pillow.

```bash
python3 tools/bizhawk/capture_native_references.py \
  --bizhawk-home "$BIZHAWK_HOME" \
  --rom "$ROM" --rom-sha1 "$ROM_SHA1" --movie "$BK2" \
  --exporter "$TASK_DIR/exporter.lua" --plan "$TASK_DIR/plan.lua" \
  --output "$OUTPUT" --require-output observations.csv --timeout 180
```

The plan is a Lua file returning the table the exporter needs, for example
`return {zone=0x0800}`. The host copies and hashes it without adding fields.
`--fixture-state "$STATE"` optionally identifies a native save state. The exporter
owns its loading/setup, input sequence, observations and `client.exit()` call.
A standalone save made after movie playback ended must be loaded **after**
`movie.stop()`; check the load result and actual zone before taking observations.
A loaded state can still contain an intro controller lock. Observe that state
instead of treating a running frame counter as evidence of admitted input.

The Lua environment is:

| Variable | Value |
| --- | --- |
| `OGGF_NATIVE_PLAN` | Copied plan path |
| `OGGF_NATIVE_OUTPUT` | Output directory |
| `OGGF_NATIVE_ROM_SHA1` | Verified ROM hash |
| `OGGF_NATIVE_BK2_SHA256` | Movie hash |
| `OGGF_NATIVE_FIXTURE_STATE` | Optional native save path; absent when not supplied |
| `OGGF_NATIVE_HOST_RECEIPT` | Host result path, written when the process ends |
| `OGGF_NATIVE_FRAMEBUFFER_PROBE` | Shared Python command for `--probe-framebuffer PATH` |
| `OGGF_NATIVE_PYTHON` | Python executable for that command |

`host.json` records source, plan, host and emulator hashes, process status and
failures. A timeout, nonzero emulator exit, logged Lua exception, or missing/empty
`--require-output` file makes the host exit nonzero. Repeat `--require-output`
for each required artifact. A file's presence does not validate its contents:
inspect row counts, state, screenshots and the intended observation boundary.
`execution_status: completed` is execution evidence only; acceptance remains
`pending-independent-pixel-and-state-review`.

`--probe-framebuffer` checks horizontal pixel content across separated active
rows in 320×224 or bordered 348×240 Genesis images. Its result says nothing about
which zone, event, or gameplay state the image depicts.

## Movie endpoint diagnostic

[MovieEndpointProbe.cs](MovieEndpointProbe.cs) checks which gameplay a
movie actually reaches and can verify its recorded movement against a
fresh run of the cartridge. It originated in the
[December 2026 release audit](../../docs/architecture/audits/2026-12-15-develop-release-readiness.md#where-the-native-inputs-stop).
It applies single-controller inputs from power-on with the pinned
TraceChaser mapping, writing mode and zone changes and the last input.
There is no extra advance.

On Linux initialise the pinned `tools/tracechaser` submodule first.
Set `TASK_DIR` to an absolute external scratch directory, `BIZHAWK_HOME`
to the verified 2.11 installation and `ROM` and `BK2` to absolute paths.
Set `OUTPUT` to a new CSV path in scratch. Run the following inside an
`agent-run` allocation from the repository root. The source archive keeps
the harness build private.

```bash
set -euo pipefail
unset DISPLAY WAYLAND_DISPLAY
export TMPDIR="$TASK_DIR" BIZHAWK_HOME
tc="$TASK_DIR/tracechaser"
mkdir "$tc"
pin=$(git rev-parse HEAD:tools/tracechaser)
git -C tools/tracechaser archive "$pin" | tar -xf - -C "$tc"
source "$tc/bizhawk-headless/common-env.sh"
bash "$tc/bizhawk-headless/build.sh"
host="$tc/bizhawk-headless/bin/Release"
export MONO_PATH="$host:$MONO_PATH"
mono /usr/lib/mono/msbuild/Current/bin/Roslyn/csc.exe /nologo /langversion:7.3 \
  "/out:$TASK_DIR/endpoint.exe" "/reference:$host/BizHawk.Headless.Gpgx.exe" \
  "/reference:$BIZHAWK_HOME/dll/BizHawk.Emulation.Cores.dll" \
  "/reference:$BIZHAWK_HOME/dll/BizHawk.Emulation.Common.dll" \
  "/reference:$BIZHAWK_HOME/dll/Newtonsoft.Json.dll" \
  /reference:/usr/lib/mono/4.8-api/Facades/netstandard.dll \
  tools/bizhawk/MovieEndpointProbe.cs
mono "$TASK_DIR/endpoint.exe" "$ROM" "$BK2" "$OUTPUT" "$TASK_DIR/movement.csv.gz" \
  >"$TASK_DIR/endpoint.log" 2>&1
python3 tools/bizhawk/compare_movie_motion.py "$BK2" \
  "$TASK_DIR/endpoint.log" "$TASK_DIR/movement.csv.gz"
```

For mode changes alone, omit the last argument to the probe and skip the
Python step. Otherwise the movement file is
gzip CSV with one row after **each** input. The index is decimal. Words,
angle, status and routine are hexadecimal. Use signed 16-bit speeds.
Movement is centre X and Y, both raw fractions, X and Y speed, ground
speed, angle, air and roll. Occupancy indicates a nonempty second slot.
It does not imply a playable sidekick. S1 always leaves those fields empty.
Compare only fields that make sense for the recorded mode. Establish the
movie index for each stored row from its recording contract. Do not
silently shift past lag, loader or transition rows to improve agreement.

For the ring comparison, add a fifth path such as `"$TASK_DIR/rings.csv.gz"`
after the movement path on the `mono` command. The additional gzip CSV
uses decimal values throughout. Each input has its interrupt counter
(low word), level frame counter and ring count. There is one row per
S3K slot running `Obj_Bouncing_Ring` (sonic3k.asm:35560-35571) or
`Obj_Bouncing_Ring_Reverse_Gravity` (sonic3k.asm:35574-35585). S1,
S2 and lock-on use object ID `$37` in their own 128-slot tables. When
no ring appears, the slot and motion fields are empty. Positions are integer
words followed by signed 16-bit X and Y speeds. The remaining columns
are the raw 16-bit position fractions, routine byte, render flags and
object code (S3K 108106 or 108130, other cartridges 55, all decimal).
Routine 2 is the moving ring.
Keep routine changes, collection, sparkle and deletion separate
(`loc_1A75C` and `loc_1A7C2`, sonic3k.asm:35664-35713).
Inspect the game mode and slot lifetime before interpreting a row.
Match the input and slot independently of player motion. A ring can
bounce early while both players still match the recording. See the
[Marble Garden comparison](../../docs/architecture/audits/2026-12-15-develop-release-readiness.md#a-scattered-ring-bounces-before-its-recorded-floor-check).

[The comparison](compare_movie_motion.py) covers V5 cartridge recordings
whose `source_bk2` names this movie under `src/test/resources/traces`
(or `--root DIR`). Without a movie name the fixture must have one local
BK2 and it must match the supplied movie by name and digest. Any BK2 in the selected
root with the same name but a different digest fails the check.
Use an unambiguous movie name and fresh paired outputs.
Keep the original probe log. It records the movie SHA-256 and the hashes
of the compressed movement and optional ring files after both are closed.
The Python check requires the movie and movement hashes and the completed
input count to match. Verify the ring digest before a separate slot comparison.
The BK2 controller index is always `bk2_frame_offset + row`. Most
profiles record state after that input. [The AIZ end-to-end profile](https://github.com/OpenGGF/TraceChaser/blob/f2ef27b285145e4dd4566a0efc6b1af3e3e7e02a/bizhawk-headless/src/Recording/S3KTraceCaptureRunner.cs#L429-L439)
keeps the arming frame and lists the next input. Compare its state with
the probe after the **previous** input. Leave the controller index unchanged.
The tool checks movement, routine, status and second
slot occupancy, reports the first difference per field per recording and
exits nonzero on differences or missing data. Special-stage layouts have
their own comparators and are counted separately. These results validate
the stored observations. Check the live engine against those rows separately.

For S1 the movement run also logs changes to the primary slot's object
ID. An ID of zero can leave stale position and speed words behind. Use
those entries to distinguish a stored row from a live player sample.

Require exit zero, matching ROM and movie hashes, and exactly one final
row with `completed` equal to the movie's input count. Treat any partial
output as invalid. `input_index` starts at zero. `mode_hex` and
`zone_act_hex` are raw observations. Interpret them with the matching
game's disassembly. The emerald column is empty for S1, the count for
S2 and KiS2, and the Chaos count for S3K. It can change on returning to
the title. This cannot establish the route, art, audio or Java result
on its own. Use a named V5 capture for publication.

### Compare every dropped ring by slot

[compare_ring_slots.py](compare_ring_slots.py) compares S1, S2, lock-on
and S3K observations. Use the same power-on BK2 and fifth probe argument
as above. Pick an ordinary segment with its own comparison window.
The replay checkout also needs the [per-visit observer](https://github.com/OpenGGF/OpenGGF/pull/828).
Use a fresh directory for every run. This example uses the older S3K
movie and its Marble Garden recording.

```bash
SEGMENT=s3k/mgz_completerun
mkdir "$TASK_DIR/ring-visits" "$TASK_DIR/slot-visits"
OGGF_SLOT_PROBE=1 OGGF_SLOT_PROBE_OUT="$TASK_DIR/slot-visits" \
  OGGF_RING_AUDIT_OUT="$TASK_DIR/ring-visits" \
  python3 tools/testing/maven_queue.py --suite segment --segment "$SEGMENT" \
  "-Dopenggf.test.tmpdir=$TASK_DIR"
python3 tools/bizhawk/compare_ring_slots.py "$TASK_DIR/endpoint.log" \
  "$TASK_DIR/rings.csv.gz" "$BK2" "$TASK_DIR/ring-visits" "$SEGMENT"
```

Require a passing replay without skips. For a chain, specify the same
environment on its existing replay command. Pass all the desired
segments of that movie after the directory. Keep the original capture
log. The comparator checks the media identity, movie and compressed
ring hashes, input count, recording extent and callback sequence.
Repeated visits must agree over their full overlap. A visit with no
callbacks supplies no evidence. An empty callback immediately after
the window is counted separately. Missing rows invalidate the result.

Read the JSON for each segment. The physical comparison includes every
input. A changing interrupt counter with an unchanged gameplay counter
marks a possible interruption between the current and next row. The
report keeps the earlier row in `interrupted` and outside `completed`.
It counts a subsequent match only if the full engine observation stayed
unchanged and the following comparison passed at its own index. No
observation is moved to a different input. Pending and collected rings
must match type, slot and position. Moving rings must also match both
speeds and both position fractions. Exit 1 indicates a difference on
any physical row, including an interrupted row. Exit 2 indicates invalid
evidence. The test module includes corrupted-input controls.

See the [beta comparison](../../docs/architecture/audits/2026-12-16-develop-beta-fixes.md#comparing-dropped-rings)
for the measured coverage. The individual loss analysis below answers
a separate question about how a given pair of trajectories diverged.

### Compare the 14 standalone S3K gameplay recordings

Use the recording set for `s3k-complete-sonic-tails.bk2` with the
installed V5 metadata. [This diagnostic](compare_spill_motion.py)
measures the engine independently of the ordinary pass count. The
ending, earlier movies, other characters and transitions between these
starts need their own checks. It does not change any replay decision.

In a clean **disposable** checkout, copy
[SpillSampleAudit.java](../traces/SpillSampleAudit.java) beside
`AbstractTraceReplayTest.java` in `src/test/java/com/openggf/tests/trace`.
In the standalone S3K loop put this immediately before
`binder.compareFrame(comparisonExpected, …)` after the sidekick snapshot.

```java
SpillSampleAudit.sample(traceDirectory().getFileName().toString(),
        driveFrame.frame(), comparisonExpected.frame(), comparedSprite(fixture).getRingCount(),
        TraceCharacterState.fromSprite(comparedSprite(fixture)), actualSidekick);
```

Add this method inside `TestTraceFleetTorture`.

```java
@org.junit.jupiter.api.AfterAll
static void closeSpillAudit() throws java.io.IOException {
    SpillSampleAudit.finish();
}
```

Run one fork. Use a new absolute file under a task directory on disk
and a fresh report directory. Set `TASK_DIR` to that directory. Reuse
the native outputs from the command above for this exact movie with
both optional CSVs enabled. The log must retain the hash lines.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-torture \
  -Dtest=TestTraceFleetTorture -Dsurefire.forkCount=1 \
  '-Dtrace.torture.filter=^s3k/(aiz|hcz|mgz|cnz|icz|lbz|mhz|fbz|soz|lrz|hpz22|hpz|ssz|dez)_completerun$' \
  "-Daudit.sink=$TASK_DIR/spill-samples.gz" test -B
python3 tools/bizhawk/compare_spill_motion.py "$TASK_DIR/endpoint.log" \
  "$TASK_DIR/movement.csv.gz" "$TASK_DIR/rings.csv.gz" "$TASK_DIR/spill-samples.gz"
```

First require all 14 starts to finish without skips. The Python command
checks each sample count against the corresponding full replay report.
It prints JSON. Exit 0 means no observed difference, 1 means differences
or ambiguous pairings, and 2 means the inputs could not be verified.
Keep the original run's logs and compare an uninstrumented control.
Do not count unobserved rows as matches.

Each `splits` entry names a loss input, the first later or immediate
difference, and both slots. Each state is X, Y, signed X and Y speeds,
then the two raw position fractions. Ring motion is compared at the
literal input and at the last consecutive input with the same level
counter. Only the latter is used to follow a ring. At a drop to zero,
associate moving rings only when their velocity pairs are distinct and
the same in both runs. Do not rematch them as play continues. A missing
slot ends a pair. `one_sided_ends` gives the first input where only one
member still moves, both slot numbers and the side that still has the
moving ring. This alone does not distinguish a pickup, a deletion or a
change of routine. A change of object slot can change bounce timing even
when the same motion appears in a different slot. See the
[results and limits](../../docs/architecture/audits/2026-12-15-develop-release-readiness.md#independent-ring-motion).

## Existing FBZ commands

[`capture_fbz_visual_references.py`](capture_fbz_visual_references.py) is the
compatibility profile. Existing flags, default exporter, reviewed manifest,
start-frame offsets and boundary recipes remain there. It delegates launching
and failure handling to the common host and supplies both the new environment
names and the historical `OGGF_FBZ_*` aliases for old external exporters.
Repository FBZ Lua exporters now use `OGGF_NATIVE_*`. The old command remains
valid for [recorded FBZ validation recipes](../../docs/architecture/research/s3k-zones/fbz-validation.md#reproducible-linux-native-capture).

## Trace checkpoint pixels

[`capture_movie_checkpoints.lua`](capture_movie_checkpoints.lua) saves framebuffer PNGs
and whole VRAM/CRAM/VSRAM dumps at planned BK2 frames during movie playback. Its plan can
save a state on a first pass (`save_state_frame`, `save_state_path`); later passes supply
it with `--fixture-state` and `state_frame`. For trace row r the frame is
`bk2_frame_offset + pre_trace_osc_frames + r`.
[`compare_trace_checkpoint_pixels.py`](compare_trace_checkpoint_pixels.py) pairs those
frames with a full-run `TraceCaptureTool` MKV at scale 1, skipping lag rows (the MKV has
no frame for them), and compares 3-bit Genesis colour with optional masked rectangles.
Pass all the desired rows in one call, e.g. `--rows 0:18000:60`. FFmpeg
can extract a regular survey in one pass and stop at the last selected frame.
Lag gaps split a regular stride into separate ranges in the same filter.
Very large irregular selections may use more than one pass to fit the command
line. Temporary engine frames live under `--output`, so choose a disk-backed
directory with room for the selected images.
See the SOZ plan section "Presentation follow-up: native pixel checkpoint survey".

## Focused checks

```bash
python3 tools/bizhawk/test_native_capture.py
python3 -m unittest discover -s tools/bizhawk -p 'test_compare_trace_checkpoint_pixels.py'
python3 src/test/resources/bizhawk/fbz_framebuffer_probe_test.py
lua5.4 tools/bizhawk/test_fbz_boundary_fixture.lua tools/bizhawk/capture_fbz_boundary_fixture.lua
```

The ordinary JUnit suite also invokes the shared host tests through
`TestNativeReferenceCaptureTool`; `TestFbzVisualExporterGuard` exercises the
existing Lua exporter and framebuffer guards.


## Native headless rendered observations

The optional pinned TraceChaser harness also exposes
[`IGpgxVideoCaptureHost`](../tracechaser/bizhawk-headless/src/Core/IGpgxHost.cs)
for owned headless diagnostics. Its [rendered-frame contract](../tracechaser/bizhawk-headless/README.md#diagnostic-rendered-frames)
uses `AdvanceWithVideo()` followed by `CapturePublishedFrame()` to copy actual
ARGB pixels and published VRAM/CRAM/VSRAM, with dimensions, frame/lag identity
and domain endianness. Ordinary `Advance()` stays video-disabled. Ordinary,
audio, failed advancement and same-frame state loading invalidate the previous
rendered generation; stale pixels cannot be relabeled as current.

This is an API for an explicit scene/input observer, not a new screenshot CLI
or canonical fixture publisher. Supply and verify original ROM/movie/runtime
inputs, declare setup writes before observation, preserve original pixels and
CPU/prepared/published identities, and keep artifacts in an external task
directory. Frame-end VDP memory does not prove every earlier scanline's data.
Use normal shared admission and the intended source/classes build lease for
compiler helpers, including external outputs; retain it through owned compiler
children and release it before queued tests. Engine captures continue through
GameplayCaptureTool. The Lua exporter host above remains available for its
explicit isolated diagnostic workflow.

### Inspecting S3K object slots

[The slot reader](S3kSlotWindow.cs) came from the December 2026 beta
audit. It answers two questions that a player's position cannot.
Which objects occupied a particular slot before an allocation, and
which objects could be touched on that update? One example is the
Super Tails bird that hits the guard in Death Egg. The bird is in
a reserved slot outside the ordinary object pool.

Use the checkout's pinned TraceChaser, BizHawk 2.11 and a matching
S3K cartridge and movie. Start with the [route build](#fixed-controller-movement-from-a-declared-start)
through the assignment to `bin`. Keep the same scratch directory and
run the following in that shell under the shared runner. With Mono
the example needs about one core and 416 MiB. The launch starts from
power-on and runs through the last selected input.

```bash
mono /usr/lib/mono/msbuild/Current/bin/Roslyn/csc.exe /nologo /deterministic+ \
    /langversion:7.3 /reference:System.IO.Compression.dll /out:"$out/Slots.exe" \
    /reference:"$bin/BizHawk.Headless.Gpgx.exe" \
    /reference:"$BIZHAWK_HOME/dll/BizHawk.Emulation.Cores.dll" \
    /reference:"$BIZHAWK_HOME/dll/BizHawk.Emulation.Common.dll" \
    /reference:"$BIZHAWK_HOME/dll/Newtonsoft.Json.dll" \
    /reference:/usr/lib/mono/4.8-api/Facades/netstandard.dll \
    "$root/tools/bizhawk/S3kSlotWindow.cs"
export MONO_PATH="$bin:$BIZHAWK_HOME/dll"
campaign="$root/src/test/resources/traces/s3k/runs/s3k-tails-full-chain-all-emeralds"
mono "$out/Slots.exe" "$ROM" "$campaign/s3k-full-chain-tails-all-emeralds.bk2" \
    "$out/tails.csv.gz" 469821:469880:4:29 472038:472600:4:105
gzip -t "$out/tails.csv.gz"
```

Each range is `first-input:last-input:first-slot:last-slot`, inclusive.
Use decimal, zero-based input indices in increasing, disjoint ranges.
Count every recorded input, including lag. For example, input 472566
is row 4407 counting from 468159 in the second Sky Sanctuary segment.
The reader checks the game, cartridge digest, emulator version and
core, uses the movie's sync settings and rejects active second-controller
input.
Give it a new absolute output path.

Each compressed CSV row follows the corresponding input. The level
and interrupt counters, camera copies and bird cursor are decimal.
The seed is hexadecimal. The response list holds hexadecimal object
addresses in game order. Each nonempty slot is a decimal index and
74 bytes of hexadecimal object data separated by a colon. An absent
slot *within the requested range* had a zero code pointer. Other slots
are unknown. Compare the frame counters, seed and a known position
with the existing recording before interpreting a difference. Keep
these files local. The reader has no connection to gameplay restore.

### Fixed controller movement from a declared start

[`S3kRouteProbe.cs`](S3kRouteProbe.cs) compares a controller route to
the locked-on cartridge. Use the same roster and initial conditions
for both runs. The sync BK2 supplies emulator settings only. The probe
checks the ROM, selects an act and roster in the menu, then starts playback.
It repeats the current input across lag. After the declared start there
are no RAM writes, savestate loads or corrections from a replay.

- `mhz1` uses the fresh level start. Row 0 in the
  [controller BK2](../../src/test/resources/routes/s3k) primes the input.
  Observation 0 is the initial state. Row 1 is the first live input.
- `cnz1` uses a [positioned start](../../src/test/resources/inputs/s3k/cnz1-miniboss)
  at the third post with a fresh camera, no checkpoint and no carried state.
  It places the leader on the floor and bypasses the opening airlift for Sonic.
  The second player keeps its own coordinates. This measures the approach
  to the boss from this position only. Row −1 is the initial state and
  row 0 follows the first live input. Text rows give a repeat count and
  a hexadecimal mask with Up, Down, Left, Right, A, B and C in bits 0–6.
  The Carnival Night files use A for Jump.
- `soz2` selects Sandopolis Act 2 through the menu. Its BK2 has a
  live pad at index 0. Compare the initial state at −1 and every input
  through first death. See the [cold movement checks](../../docs/architecture/validation/levels/s3k-soz-act2.md#cold-movement-and-lost-rings-2026-12-16).
- `dez1` selects Death Egg Act 1 through the menu. It uses the same
  text format and initial row −1, with no positioning or checkpoint
  writes. The [spike controls](#death-egg-spike-controls) retain B for Jump.

Run this Bash block from the checkout under
`agent-run --cores 5 --mem 536M --est 2m -- bash`. Export absolute
`BIZHAWK_HOME` (2.11), `ROM` (S3K) and `TASK_DIR` (private scratch
outside Git) paths. Use the initialized TraceChaser checkout or set
`TRACECHASER_REPO` to another checkout containing the same pinned commit.

```bash
set -euo pipefail
: "${BIZHAWK_HOME:?}" "${ROM:?}" "${TASK_DIR:?}"
root=$(git rev-parse --show-toplevel)
pin=$(git rev-parse HEAD:tools/tracechaser)
source_repo=${TRACECHASER_REPO:-"$root/tools/tracechaser"}
out="$TASK_DIR/routes"
mkdir "$out"
mkdir "$out/host" "$out/temp"
export TMPDIR="$out/temp"
unset DISPLAY WAYLAND_DISPLAY XAUTHORITY
git -C "$source_repo" archive "$pin" bizhawk bizhawk-headless dependencies docs |
    tar -x -C "$out/host"
cd "$out/host"
export MONO_PATH="$BIZHAWK_HOME/dll" LD_LIBRARY_PATH="$BIZHAWK_HOME/dll"
bash bizhawk/preflight_bizhawk_2_11.sh --bizhawk-home "$BIZHAWK_HOME"
bash bizhawk-headless/build.sh
bin="$PWD/bizhawk-headless/bin/Release"
mono /usr/lib/mono/msbuild/Current/bin/Roslyn/csc.exe /nologo /deterministic+ \
    /langversion:7.3 /reference:System.IO.Compression.dll /out:"$out/Observe.exe" \
    /reference:"$bin/BizHawk.Headless.Gpgx.exe" \
    /reference:"$BIZHAWK_HOME/dll/BizHawk.Emulation.Cores.dll" \
    /reference:"$BIZHAWK_HOME/dll/BizHawk.Emulation.Common.dll" \
    /reference:"$BIZHAWK_HOME/dll/Newtonsoft.Json.dll" \
    /reference:/usr/lib/mono/4.8-api/Facades/netstandard.dll \
    "$root/tools/bizhawk/S3kRouteProbe.cs"
export MONO_PATH="$bin:$MONO_PATH"
sync_movie="$root/src/test/resources/traces/s3k/_movies/s3k-knuckles-complete-superemeralds.bk2"
routes="$root/src/test/resources/routes/s3k"
cnz="$root/src/test/resources/inputs/s3k/cnz1-miniboss"
mono "$out/Observe.exe" "$ROM" "$sync_movie" "$routes/mhz1-sonic-fresh-320.bk2" \
    1 0 mhz1 80 > "$out/mhz.log"
mono "$out/Observe.exe" "$ROM" "$sync_movie" "$cnz/sonic-320.txt" \
    1 0 cnz1 83 1559 1561 > "$out/cnz.log"
tail -n 1 "$out/mhz.log" "$out/cnz.log"
```

The arguments after the three paths are player (0 for the team, 1 Sonic,
2 Tails, 3 Knuckles), extra neutral inputs (0–600), start and menu wait.
Keep the wait fixed when comparing clocks. An optional final pair requests
dynamic `SLOT` observations over an inclusive input interval.
An `END` line and exit 0 mean the input ran out. Confirm the actual act
and player state before counting a clear. A `DEATH` line gives the first
death row and exits 2.

`DATA` gives the input index, accumulated lag, level clock, camera X and
Y, rings, then two player slots in order. Each has centre X and Y, both
fractions, signed X speed, Y speed and inertia, air, rolling, object
control and angle. The suffix gives zone/act, game mode, host frame,
vertical interrupt count, RNG and both status bytes. Check the second
slot's role before comparing it. Solo Sonic's carrier is temporary.
`SLOT` gives input, slot, code, routine, collision flags, X and Y, both
fractions, X and Y speeds, status, collision property and mapping frame.

#### Capture the last playable input

Use [S3kRouteCapture.cs](S3kRouteCapture.cs) for a private V5 comparison
of a fresh `mhz1`, `soz2` or `dez1` route. The output requires this host
to repeat the menu selection. Keep it outside the fixture collection.
The positioned Carnival Night preset belongs to the single-pass observer.

The first pass saves the physical input at every advance, including
lag. A final neutral advance lets the complete-run recorder see the last
state. Its second pass starts from power-on with the same menu choices
and checks every applied button, both players' positions, fractions,
speeds and state, the clocks, RNG, camera and rings. It writes the run
manifest after the comparisons succeed. `source_result=2` records a
death. The recorder can succeed when the route itself dies.

Run the following in the same Bash environment after the build above,
using `agent-run` for the whole script. Allow about five minutes per
short route on two cores with 536 MiB of memory. The example selects
the team in Sandopolis. The first death is at controller index 15,103.
Eight lag frames put it on physical row 15,111 in a 15,112-row segment.

```bash
mono /usr/lib/mono/msbuild/Current/bin/Roslyn/csc.exe /nologo /deterministic+ \
   /langversion:7.3 /reference:System.IO.Compression.dll /out:"$out/Route.exe" /main:S3kRouteCapture \
   /reference:"$bin/BizHawk.Headless.Gpgx.exe" \
   /reference:"$BIZHAWK_HOME/dll/BizHawk.Emulation.Cores.dll" \
   /reference:"$BIZHAWK_HOME/dll/BizHawk.Emulation.Common.dll" \
   /reference:"$BIZHAWK_HOME/dll/Newtonsoft.Json.dll" \
   /reference:/usr/lib/mono/4.8-api/Facades/netstandard.dll "$root/tools/bizhawk/S3kRouteProbe.cs" "$root/tools/bizhawk/S3kRouteCapture.cs"
git -C "$source_repo" show "$pin:traces/validate_trace_v5.py" > "$out/validate_trace_v5.py"
mkdir -p "$out/s3k/runs"
run="$out/s3k/runs/soz2-team"
mono "$out/Route.exe" "$ROM" "$sync_movie" "$routes/soz2-cold-sonic-tails.bk2" \
    0 0 soz2 80 "$run" > "$out/soz2.log"
grep -E '^(DEATH|END|SEGMENT|CAPTURE|VERIFIED)' "$out/soz2.log"
find "$run" -name '*.gz' -print0 | xargs -0 -r gzip -t --
python3 -B "$out/validate_trace_v5.py" "$run" --require-frame-keyed-auxiliary
```

To reuse the buttons from one known, uninterrupted level interval,
`--polled-input` plays the entire source up to the requested end. It
exports the first player's buttons when the original polls the pad and
enters the level loop exactly once. An input with neither event is
reported and omitted. A split, repeated poll, reset or partner input
in the interval fails the export. Do not apply this to pauses or level
transitions. Its zero-based start and count refer to physical inputs.
Use a new output name. The resulting file has only an input log.

```bash
campaign="$root/src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds"
movie="$campaign/s3k-sonic-tails-complete-emeralds.bk2"
mono "$out/Route.exe" --polled-input "$ROM" "$movie" 468982 39984 "$out/pads.bk2"
run="$out/s3k/runs/dez-81"
mono "$out/Route.exe" "$ROM" "$movie" "$out/pads.bk2" 0 0 dez1 81 "$run" > "$out/dez.log"
grep -E '^(DEATH|END|SEGMENT|CAPTURE|VERIFIED)' "$out/dez.log"
python3 -B "$out/validate_trace_v5.py" "$run" --require-frame-keyed-auxiliary
```

At the pinned capture version this example exports 39,979 controller
inputs and reports five without a poll. The fresh start has its own
inventory and interrupt count. Use the manifest offset and actual zone
word when comparing the resulting level. The segment directory may use
a shared historical name. Do not use the original campaign's state or
the physical input count as the replay length.

#### Compare an exact movement window

[`S3kMotionWindow`](../../src/test/java/com/openggf/tests/S3kMotionWindow.java) checks the
sample count and a SHA-256 of ten big-endian words per actor. Object
control, camera, rings and clock values are separate observations.
For example, regenerate the Carnival Night solo prefix with the first
index, length and number of slots below. It includes the carrier.

```bash
python3 - "$out/cnz.log" -1 3974 2 > "$out/native.txt" <<'PY'
import hashlib, struct, sys

path, first, length, players = sys.argv[1:]
first, length, players = int(first), int(length), int(players)
assert length > 0 and players in (1, 2)
digest, count = hashlib.sha256(), 0
with open(path) as stream:
    for line in stream:
        if not line.startswith("DATA "):
            continue
        row = list(map(int, line[5:].split(",")))
        assert row[0] == first + count and len(row) == 35
        buf = bytearray()
        for start in (6, 17)[:players]:
            fields = row[start:start + 9] + [row[start + 10]]
            buf += struct.pack(">10H", *(v & 65535 for v in fields))
        digest.update(buf)
        print("MOTION", row[0], buf.hex())
        count += 1
        if count == length:
            break
assert count == length
print(digest.hexdigest(), file=sys.stderr)
PY
```

This produces `62041312c87f7a5ea96e1a3252fce2607f56dfca3de7aad4ccbacbaff7d7412a`.
Enable `-Dopenggf.motion.show=cnz` in the corresponding queued Java route
test, save its output in `$out/java.log` and run
`diff -u "$out/native.txt" <(grep '^MOTION ' "$out/java.log")`.
Use the route's declared name to inspect another window. Start at the
first differing word, keeping both input indices fixed. A passing prefix
says nothing about later samples.

#### Death Egg spike controls

Run the setup above first. Keep the cartridge, host and scratch directory.
This generates repeat counts from the original controller movie. No V5
physics or event row supplies input. The [contact record](../../docs/architecture/validation/levels/s3k-dez-act1.md#chainspike-rebound-on-extension-and-return-2026-12-16)
gives the five paths and the phase control. Filter `SLOT` for code
`$91D52` (597330) and slot 9 on the solo Sonic approach. At input 853
in `sonic.log`, the collision flags and property are 0 and 254.
At 846 and 847 in `early.log` they are 24 and 254, then 0 and 253.

```bash
movie="$root/src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/s3k-sonic-tails-complete-emeralds.bk2"
python3 - "$movie" "$out" <<'PY'
import hashlib, itertools, pathlib, sys, zipfile

movie, out = map(pathlib.Path, sys.argv[1:])
assert hashlib.sha256(movie.read_bytes()).hexdigest() == "ad40fb0b0a74fa12b08ab71b2e48a7455b388d14f43f4cded502ac4a15d1b3c0"
with zipfile.ZipFile(movie) as archive:
    lines = archive.read("Input Log.txt").decode().splitlines()
assert lines[0] == "[Input]" and lines[1].startswith("LogKey:#Power|Reset|#P1 Up|")
start = 2 + 468982
pad = []
for row in lines[start:start + 975]:
    assert row.startswith("|..|") and row[12:] == "|........|"
    buttons = row[4:12]
    assert all(b in (".", key) for b, key in zip(buttons, "UDLRABC."))
    pad.append(sum(1 << i for i, b in enumerate(buttons) if b != "."))
assert len(pad) == 975
def write(name, masks):
    with (out / (name + ".txt")).open("w") as stream:
        for mask, group in itertools.groupby(masks):
            print(len(list(group)), format(mask, "02X"), file=stream)
write("original", pad)
write("team", pad[:500] + [0] * 68 + pad[568:950])
for index in (824, 834):
    write("spin" + str(index), pad[:index] + [2] * 11 + [34] * 3 + [32] * 2 + [0] * 94)
PY
observe_death_egg() {
    mono "$out/Observe.exe" "$ROM" "$movie" "$out/$1.txt" "$2" 0 dez1 "$3" 500 900 > "$out/$4.log"
    tail -1 "$out/$4.log"
}
observe_death_egg original 1 80 sonic
observe_death_egg spin824 1 80 early
observe_death_egg spin834 1 80 late
observe_death_egg original 2 80 tails
observe_death_egg team 0 80 team
observe_death_egg team 0 86 teamplus6
```

### HCZ phase publication diagnostic

[`S3kHczPhaseProbe.cs`](S3kHczPhaseProbe.cs) preserves the read-only original-E
observation profile from 2026-11-10. It runs the original
`s3k-complete-sonic-tails.bk2` from power-on and observes completed frames
37,055–39,471. ROM and movie hashes, neutral P2 input and exact movie length are
checked; original named buttons and sync settings are applied. This is a fixed
diagnostic profile, not a canonical recorder or an engine input port.

[`S3kHczColdProbe.cs`](S3kHczColdProbe.cs) supplies the separate callback-free
producer. It accepts `ABSOLUTE_ROM ABSOLUTE_BK2 NEW_OUTPUT_DIR` and writes the
same fixed window with individual-button `input_mask`. Its optional checkpoint
at 37,054 invokes the pinned host's non-public `CloneSavestate` only to serialize
an owned state; it never loads that state. Both probes use the original movie
and sync settings from power-on.

Compile both against the pinned TraceChaser headless host and official BizHawk
2.11 DLLs. Own the source,
host classes and build-activity leases through compiler-child cleanup, even when
the output is external. Release them before ordinary shared native admission.
Bind and verify the actual host/runtime/source hashes and strict installation
preflight; a matching filename alone does not authorize reuse. No GUI or video
backend is needed. `CSC` is the reviewed Mono Roslyn compiler; `TRACECHASER`,
`BIZHAWK_HOME`, `TASK_DIR`, `ROM` and `BK2` are absolute paths. These are compiler
and runtime payloads for the owned launcher, not commands that bypass those
leases/admission and process-group cleanup:

```bash
export MONO_PATH="$BIZHAWK_HOME/dll"
export LD_LIBRARY_PATH="$BIZHAWK_HOME/dll"
bash "$TRACECHASER/bizhawk/preflight_bizhawk_2_11.sh" --bizhawk-home "$BIZHAWK_HOME"
mono "$CSC" -version
for probe in S3kHczColdProbe S3kHczPhaseProbe; do
  mono "$CSC" /nologo /deterministic+ /langversion:7.3 \
    "/out:$TASK_DIR/$probe.exe" \
    "/reference:$TRACECHASER/bizhawk-headless/bin/Release/BizHawk.Headless.Gpgx.exe" \
    "/reference:$BIZHAWK_HOME/dll/BizHawk.Emulation.Cores.dll" \
    "/reference:$BIZHAWK_HOME/dll/BizHawk.Emulation.Common.dll" \
    "/reference:$BIZHAWK_HOME/dll/Newtonsoft.Json.dll" \
    /reference:/usr/lib/mono/4.8-api/Facades/netstandard.dll \
    "$PWD/tools/bizhawk/$probe.cs"
done
export MONO_PATH="$TRACECHASER/bizhawk-headless/bin/Release:$BIZHAWK_HOME/dll"
mono "$TASK_DIR/S3kHczColdProbe.exe" "$ROM" "$BK2" "$TASK_DIR/cold"
mono "$TASK_DIR/S3kHczPhaseProbe.exe" "$ROM" "$BK2" \
  "$PWD/tools/bizhawk/s3k_hcz_phase_sites.json" "$TASK_DIR/observed"
```

Compiler/preflight/version payloads require source/classes/build-activity leases;
each native payload requires its own ordinary shared admission after compiler
cleanup and lease release. Clear display variables and retain actual command,
runtime binding, source/input hashes, completion and owned-child cleanup receipts.
The prebuilt phase probe takes four positional arguments:

```text
S3kHczPhaseProbe.exe ABSOLUTE_ROM ABSOLUTE_BK2 ABSOLUTE_SITES_JSON NEW_OUTPUT_DIR
```

Use [`s3k_hcz_phase_sites.json`](s3k_hcz_phase_sites.json), whose eight registration
sites and optional guard byte sequences are checked against the original ROM
before callbacks are installed. Callbacks retain the registered trigger address
separately from independently read CPU PC: the host's Action wrapper discards the
backend callback-address parameter. Each event retains fourteen selected registers, stack,
five MainRAM regions, inflight input and host completed-frame identity. The probe
does not write RAM/registers or load states. Require `summary.json` completion,
all expected site hits and a separate cold-pass comparison; exit 0 alone is not
acceptance. The raw window does not establish timed shake, death, Knuckles,
unsampled callers, pixels or route parity.

The executed fixed profile had 2,417 samples and 26,179 events: ProcessSprites
2,404; HCZ screen and BG 2,387 each; wall move and diff publication 2,325 each;
shake setup 2,372; floor read 5,991; wall-Y read 5,988. These are source-specific
observations, not counts to manufacture in a producer summary.

[`compare_hcz_phase_observations.py`](compare_hcz_phase_observations.py) analyzes
saved files only. It decodes the thirteen publication values from raw bytes,
checks P1/Tails collision ordering and literal cold-pass bytes/identities, and
retains every difference. Both passes must cover the explicitly declared window.
Completed terminal summaries must bind actual file hashes, samples, event counts,
all eight positive site-hit counts, registration/disposal and the original movie.
The cold summary must declare zero callbacks, RAM writes and state loads.
It rejects empty, incomplete or discontinuous evidence and refuses
to qualify a comparison that has no changing publication control. Individual
A/B/C masks are compared with the cold observer's individual mask; they are never
normalized to the recorder's logical Jump mask.

```bash
python3 -B tools/bizhawk/compare_hcz_phase_observations.py \
  --frames "$TASK_DIR/observed/completed-frames.jsonl" \
  --events "$TASK_DIR/observed/execute-events.jsonl" \
  --sites tools/bizhawk/s3k_hcz_phase_sites.json \
  --cold-frames "$TASK_DIR/cold/completed-frames.jsonl" \
  --summary "$TASK_DIR/observed/summary.json" \
  --cold-summary "$TASK_DIR/cold/summary.json" \
  --first-frame 37055 --last-frame 39471 \
  --output "$TASK_DIR/new-comparison.json"
python3 -B tools/bizhawk/test_hcz_phase_observations.py -v
```

Older executed phase summaries lack `movie_sha256`; supply their original
`--phase-provenance "$TASK_DIR/phase-provenance.json"` containing the recorded
`movie.sha256`. The current producer writes that identity directly. Missing or
conflicting provenance is rejected; no movie identity is defaulted.

Exit 0 means this saved comparison has no reported value differences; 1 preserves
differences and 2 rejects invalid/incomplete evidence. `values_match_timing_partial`
explicitly means some instruction-read fields have no changing-value control.
Every field, including zero counts, and each site's actual read fields are shown.
In the original window EE40 (`camera_y_diff`) never changes at either read site:
Y timing is not discriminated. Floor X differs on 4,995/5,991 reads; the other
996 floor reads and all 5,988 wall-Y reads do not distinguish the generation of
the instruction's read values. Changes to unrelated fields cannot fill that gap.
Event order is separate evidence; end-transition output is descriptive rather
than an expected-transition assertion. The source-specific audit records
the executed native profile and preservation proof; reformatting/promoting the
probe is not another native run. All generated binaries and observations remain
outside Git.

### S2 fixed-tail pressure diagnostic

[`run_s2_fixed_tail_pressure.py`](run_s2_fixed_tail_pressure.py) builds the pinned
TraceChaser host and [`S2FixedTailPressureProbe.cs`](S2FixedTailPressureProbe.cs)
in an owned external directory. It uses the original S2 REV01 ROM and CPZ2 BK2,
explicit-installation preflight, build leases and shared `agent-run` admission.
On Linux, launch each phase directly or inside an existing allocation that
passes its `AGENT_RUN_LEASE_FD` descriptor. The launcher takes the worktree
lock before requesting build or preflight resources. It releases the build
leases after compiler cleanup and before requesting native execution. Each
native batch runs its selected cases sequentially under one reservation.
It never rebuilds the optional checkout or uses an unverified existing harness
binary. Supply an absent external task root; later `run` reuses only that root's
matching ownership marker and prepared source/binary fingerprints. Preparation
also binds the canonical installation path, required preflight files, every file
under its `dll/` tree and potentially shadowing staged runtime dependencies.
`run` rejects changed/different dependencies and repeats the unmodified strict
installation preflight under build leases **before** native admission. It checks
the binding again after queue waiting and native execution. Older preparation
records without this binding require preparation in a new owned directory;
their existing observations remain evidence, without being treated as a launch
authorization for changed inputs.

```bash
python3 -B tools/bizhawk/run_s2_fixed_tail_pressure.py --phase prepare \
  --task-root "$TASK_ROOT" --bizhawk-home "$BIZHAWK_HOME" \
  --rom "$S2_ROM" --movie "$MAIN_CHECKOUT/src/test/resources/traces/s2/cpz2/s2-lvl-select-CPZ.bk2"
python3 -B tools/bizhawk/run_s2_fixed_tail_pressure.py --phase run \
  --task-root "$TASK_ROOT" --bizhawk-home "$BIZHAWK_HOME" \
  --rom "$S2_ROM" --movie "$MAIN_CHECKOUT/src/test/resources/traces/s2/cpz2/s2-lvl-select-CPZ.bk2"
```

All paths must be absolute. The six cases are `live-last`, `empty-last`,
`reinstall-last`, `live-two`, `empty-two` and `reinstall-two`; repeated `--case`
selects an explicit subset. Each fresh core replays original inputs/sync settings
for at most 11,000 ingress frames, then observes 360 frames after setup. There
is a 180-second process timeout. No display or sound device is opened.
During preparation `MONO_PATH` contains only the existing runtime DLL directory;
the built host directory is added for `run`. This avoids Mono warnings from an
absent build directory interfering with the exact compiler-version check.

This Linux launcher starts each command in its own session/process group. It
uses the existing TERM/KILL cleanup helper and a scoped child subreaper to reap
adopted compiler descendants in that group, including on timeout, cancellation
or a parent exiting before its helpers. Cleanup completes before build/admission
leases release. It never sweeps other process groups or queue state. Focused
harmless-process/runtime-selection controls run with:

```bash
python3 -B tools/bizhawk/test_s2_fixed_tail_pressure.py -v
```

`setup-manifest.json` declares the constructed parent SSTs, original positions,
synthetic unused remember entries, optional fixed-tail clear and separately
declared one-time Sidekick reinitialization trigger. Setup runs after Sidekick
dispatch, before the final dynamic slot's ID read. Every byte write records its
old/new value; all subsequent writes come from native execution. These cases
skip placement-loader admission and natural death/respawn and do not certify
their route. The separate DPLC cache is never initialized by the setup.

ROM-byte-checked execute hooks record allocator return, failure-tail writes,
ID-zero/live fixed-slot walks, actual Obj05 copies, DPLC decisions and DMA queue
effects, native installation, physical pair deletion and remember-bit release.
Complete parent/target bytes and CPU/caller context accompany observations.
Each case writes `observations.jsonl` and `summary.json`; the launcher writes
`provenance.json`, `host.json` and bounded launch logs under its external run
directory. Inspect exact events/counts and unmet assertions. `completed` requires
the asserted paths and complete window; missing installation/retirement is
`incomplete`, not evidence that the behavior is absent. Output is reference
research only, with no canonical fixture publication or engine hydration.

### Read-only execution and RAM observations

[`capture_execution_observations.lua`](capture_execution_observations.lua) records
actual Genesis execution callbacks, CPU registers and explicitly selected MainRAM
regions through the host above. It writes observation files and optional owned
savestates only. It never writes RAM or controllers and is not a canonical fixture
exporter. Origin: S2 Competition ring, camera and placement diagnosis, 2026-11-08.

The plan supplies `last`, optional `windows={{first,last},...}`, optional
`save_frame`, and `state_fields` / `event_fields` arrays. Each field has a CSV-safe
`name`, a byte `length`, and either fixed `address` or callback `register` plus
optional `offset`. RAM values are fixed-width hexadecimal bytes; frame/register
columns are decimal. Register pointers wrap into Genesis MainRAM's 64KiB domain.
`callbacks={{name="pickup",pc=0x121DA,min_hits=1}}` selects explicit verified ROM
execution addresses; each callback defaults to at least one required hit. No
address is discovered or supplied by the exporter. It logs the trigger address
separately from the observed PC, which BizHawk may report after an instruction.

First capture from the original movie with `save_frame` near the window and no
callbacks. Later passes use that **same movie's** owned state with
`--fixture-state` and matching `state_frame`. Require `done.txt`, `state.csv`, and
`counts.csv`; callback passes also require `events.csv`. Check counts and the host
receipt, not just exit status. A missing required callback fails before the done
marker. Compare cold/warm completed samples before accepting a warm observation.
NLua callable methods are userdata, so the exporter tests API presence and actual
registration rather than Lua's `function` type. All output stays in the external
capture root; observations never supply engine gameplay or timing authority.

### S2 Competition reference observer

`capture_s2_competition_reference.lua` observes original REV01 S2 RAM without
writes and saves raw framebuffer PNGs plus native states. Supply the ordinary
host and a two-controller power-on BK2. `inputs/*-route.script` supplies the four
menu entries; `ehz-flow.script`, `ehz-finish.script` and `ehz-zone.script` are
bounded traversal attempts, not certified complete routes. The scripts use the
InputLogAuthorTool grammar. Native movies must additionally carry the verified
S2 game identity and matching two-pad GPGX sync settings; the original native
six-button log orders A/B/C before Start, unlike the minimal engine log.

The Lua plan accepts `last` (absolute completed emulator frame), `frames` (explicit
screenshots), `every` (optional screenshot interval), `events` (first ring/life
changes per player and later mode changes), and `state_frame` when the host supplies
`--fixture-state`. Each PNG has a same-frame `.State`; `state.csv` records every
completed frame in the window. Load only a checkpoint whose original movie prefix
matches the supplied movie. `done.txt` and `state.csv` must both be required outputs.
Lua writes files only; console printing slows the Linux host.

The native 2P menu is a grid: Right selects MCZ, Down CNZ, Down+Right Special
Stage. Title entry is Down then Start after the title admits controls. Competition
level/title-card raw output measured **320×448** in BizHawk 2.11, while menu and
results output measured **320×224**, and special stage **256×224**. Retain those dimensions;
do not fold fields or rescale. The first frame after a state load can contain a
stale interlace field: inspect later frames and use a cold run for pixel acceptance.

Player level x/y are object centre words; velocities are signed 8.8 words. Camera
words include both foreground and background pairs. Time is the raw four-byte HUD
clock, score the raw score units (display scales by ten). `card0`–`card5` observe
reserved title-card slots; `anim_counter0`–`15` observe `Anim_Counters`; `slot_*`
observe the native slot-machine owner. Standard player slots and HUD fields have
special-stage-specific meanings in mode 0x10; do not infer level coordinates or
ring totals there. A menu-selected special stage does not prove a results-induced
tiebreaker. CSV/file presence proves execution; inspect the scene and state before
claiming an obligation is met. Keep generated movies, PNGs, CSVs and savestates
outside Git, with a manifest mapping exact movie/frame/state/window provenance.

### S2 competition goal observations

`capture_s2_competition_goals.lua` extends the native reference observations with
`goals.csv`: nonzero SlotMachineInUse plus a visible native D6 cage, and a complete
foreground cell whose resident VRAM bytes match a non-flat ROM AniPLC pose. It
reads controller/actor/ledger/scroll/VRAM/CRAM state only. It never authors input,
replans, changes RAM, supplies gameplay timing or treats a counter as displayed art.
It saves the first slot/flip goal screenshot and matching native state. Required
outputs are `state.csv`, `goals.csv`, and `done.txt`; inspect the host receipt too.

Generate the ROM-backed template Lua table with Java25 after compiling the engine:
`java -cp "$CP" tools/bizhawk/S2CompetitionGoalTemplates.java "$ROM" "$TASK/templates.lua"`.
The producer verifies S2 World REV01 SHA1, uses the production ROM/AniPLC pipeline,
and refuses to overwrite. Embed its returned table under `flip_templates` in the
native plan, rather than referencing an unhashed external asset. The plan also has
`anchor` (completed native ordinary-Level/LFC0 rows), `last`, and optional `frames`.
Use the common isolated2.11 host with the frozen planner-derived BK2. An observed
lag may end state comparison; goal reachability is checked independently. Record
explicit named qualification coverage and never label it full pixel/state parity.

Validate an entire cold movie with `python3 tools/bizhawk/check_s2_competition_goals.py
--capture DIR --movie ROUTE.bk2 --kind slot-flip --out VERDICT.json` (one shell
command). `slot` validates a slot-only prefix; `zone-results` and `tie-special`
require ordinary play in both EHZ acts and the corresponding native result/ledger
state. The validator binds the completed cold host receipt to the full movie,
ROM and observed row count. Stamp with `com.openggf.tools.RouteNativeStampTool
ROUTE.route.json VERDICT.json`; it regenerates and hashes the route's anchored
export before accepting named `qualification[].coverage`. The named checks do
not certify unlisted planner waypoints or state/pixel parity beyond native lag.

Tiebreaker start additionally requires native `SpecialStage_Started` ($DB23) and
initialized SonicSS/TailsSS actors ($09/$10, routine at least2), alongside mode,
ledger, stage, zone and results flags. The mode switch during a black load is not
sufficient. This is the same REV01 flag owner used by the canonical SS recorder.

### Question-mark monitor outcome captures

`capture_every_frame.lua` now records `monitors.csv` alongside every original
framebuffer PNG and `frames.csv`. It reads Obj2E content/parent/routine, the first
EHZ monitor shell, player power flags, lives, rings, timers and monitor banks.
It sets read-only movie playback. The common host also selects the native
`MovieEndAction.Finish` policy: the installed user's `Record` policy otherwise
extends movies even after `movie.setreadonly(true)`. The host rejects any movie
hash change during capture. No controller or RAM writes are used.

For each frozen `ehz-qmark-<content>` route, export its anchored BK2 with
`RouteFiles.exportBk2`, observe the shell break in a preliminary cold RAM pass,
then capture with `return {last=<break native frame + 400>}`. Validate with
`python3 tools/bizhawk/check_s2_qmark_goals.py --capture DIR --movie FILE.bk2
--content N --out VERDICT.json`, then use `RouteNativeStampTool` as above.
The named stamp proves the observed content, award, break before native level
lag and at least four seconds after the award. It does not certify full pixel
parity, other monitors, P2 breaking, act finishes or held rewind.
