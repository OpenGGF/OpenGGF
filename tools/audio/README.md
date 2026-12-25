# Complete-run audio parity tools

`run_complete_audio_parity.sh` is the create-new orchestration boundary for the
`complete_run_audio.v2` capture format. It runs each fixed producer twice,
requires byte-identical duplicates, validates both captures through the fixed
`CompleteRunAudioTool` class, and publishes the comparison report as one
directory. It never deletes or overwrites a run.

Build the executable JAR on JDK 25 first. Run roots are restricted to a direct
child of `target/audio-parity/runs`:

```bash
tools/audio/run_complete_audio_parity.sh \
  --run-root "$PWD/target/audio-parity/runs/my-new-run" \
  --profile complete-run-profile-id \
  --rom /absolute/pinned-rom \
  --bk2 /absolute/pinned-movie.bk2 \
  --run-manifest /absolute/pinned-run-manifest.json \
  --reference-home /absolute/separate-bizhawk-install
```

The producer dispatcher is a closed in-process `S1`/`S2`/`S3K` registry; callers
cannot replace its class IDs or register implementations. Each profile pins
REFERENCE and OPENGGF independently and returns `PRODUCER_UNAVAILABLE` without
output for an unpinned kind. Built-in producers must write a fresh canonical
capture directory. Only the reference producer receives the separately
installed reference bundle. Its root is the authenticated BizHawk installation
(`EmuHawk.exe`, `dll/`) together with the source-owned `bizhawk-headless/`
launcher, harness and pinned fixtures. The complete tree is covered by the
installation digest; adding a launcher to an already pinned installation
requires fresh review and a new digest. The fixed subprocess exports that exact
root as `BIZHAWK_HOME`, so it cannot silently load an unmeasured nested
`.dependencies` installation.

V2 keeps ten evidence layers independent. Each producer declares what it
observed, while the shared comparison inventory separately declares what may be
compared. Buffered BizHawk captures additionally store authenticated native
token/hook/PC/source events and raw snapshots in diagnostics sidecars. OpenGGF
callback producers omit native sidecars. A null layer is unobserved; a non-null
empty list is observed-empty.
Each built-in profile class statically registers its immutable profile; every
fresh CLI JVM lazily initializes only the profile class fixed in the closed
dispatcher, so no prior process or mutable registration command is required.

The fixed Java preflight authenticates the complete reference installation,
including entry types, permission modes, names, and every regular-file digest;
unknown additions and linked or special entries are rejected. The shell also
rechecks the caller installation and its private capture copy before and after
the producer runs. Any separate stock-control distribution is owned and pinned
inside the later built-in producer, never supplied as a replacement command.

Exit status is `0` for a match, `2` for usage/security refusal, `3` for a valid
semantic mismatch, and `4` for producer or capture failure. Ambient Java, shell,
Git, SSH, and dynamic-loader injection variables are rejected.

`producer-status <profile>` remains pair-wide and is what the parity wrapper
uses. `producer-kind-status <REFERENCE|OPENGGF> <profile>` checks one fixed
producer independently and reports that binding's exact unavailable reason.

`compare_native_pcm_window.py` compares diagnostic final-PCM captures against
the engine's native-compatible PCM. Supply `--rows` to require the intended
presentation count; otherwise equality covers only the inferred observed span.
It validates complete native completion metadata, hashes, counts and per-row
cadence before accepting a result. PCM hashing and comparison read sequential
chunks of at most 64 KiB; only the per-row tables grow with capture duration.
This diagnostic comparison does not install producer identities or publish a
canonical complete-run reference.

`run_s1_ghz1_gameplay_audio_timeline.sh` has never been exercised end-to-end:
its hardcoded in-repo `OUTPUT_ROOT` is rejected by TraceChaser's
`output_policy.py`, which requires probe output to live outside both source
trees (the script's own usage text says this, but it never exposes an
external `--output-root` to satisfy it). Fixing that needs a review of
`S1GameplayAudioTimelineTool`'s validate/publish-reference contract, not a
one-line change; it is out of scope here. The S1 gameplay driver oracle
(`run_s1_audio_parity.sh --mode gameplay`) is the separate, working path for
gameplay-sourced S1 audio capture.

## Sonic 2 extra life and effect requests

Use the [request probe](probes/s2-one-up/run.py) to repeat the
[December 2026 driver check](../../docs/status/audio-frontier-log.md#driver-entry-and-the-original-effect-requests).
It compares the live driver with the REV01 register groups in the external
`w20107-23600` archive. It also runs a music-only control and a third
run that adds the original effect requests from the restore onwards.

Run from the repository root with Java 25, Python 3.10 or newer and
the Linux test queue. Set `ROM` to the absolute path of Sonic 2 World
REV01 and `BIZHAWK_HOME` to BizHawk 2.11. The [transfer observer](probes/s2-one-up/stock/Transfers.cs)
uses the TraceChaser revision from the archived observation. Set
`TRACECHASER_REPO` when the submodule containing that revision lives
in another checkout. The script builds from a Git archive and writes
only to new output paths.

```bash
set -euo pipefail
: "${ROM:?}" "${BIZHAWK_HOME:?}"
p="$PWD/tools/audio/probes/s2-one-up"
movie="$PWD/src/test/resources/traces/s2/runs/s2-sonic-tails-complete-emeralds/sonic-2-sonic-tails-complete-emeralds.bk2"
o=$(mktemp -d "${AGENT_SCRATCH_ROOT:-$HOME/scratch/agent-tmp/runtime}/task-XXXXXXXX")
export TMPDIR="$o" JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Djava.io.tmpdir=$o"
git show '718c3311f2^:src/test/resources/audio/parity/s2/s2-driver-state-w20107-23600.reference-v2.jsonl.gz' > "$o/reference.gz"
agent-run --cores 4 --mem 640M --est 2m --label s2-stock \
    -- bash "$p/stock/capture.sh" "${TRACECHASER_REPO:-$PWD/tools/tracechaser}" \
    "$BIZHAWK_HOME" "$ROM" "$movie" "$o/stock"
python3 -B tools/testing/maven_queue.py -B -Dmse=off -Pfull-suite \
    -Dtest=TestSonic2OneUpService "-Dsonic2.rom.path=$ROM" "-Dopenggf.test.tmpdir=$o" test
python3 -B "$p/test_check.py" -v
args=(--reference "$o/reference.gz" --transfers "$o/stock/stock.csv" --out "$o/observed")
python3 -B "$p/run.py" "${args[@]}"
python3 -B "$p/check.py" "${args[@]}"
```

An existing reference and verified transfer CSV can replace the two
capture steps. The [comparison](probes/s2-one-up/check.py) checks both
identities. Keep the just-built Surefire report for the Java classpath.
Only the 127 request triples go to the [driver](probes/s2-one-up/TestSongTailEffectsProbe.java).
The archived register values and RAM stay in the offline comparison.

Require three executed Java cases. The full comparison checks every
completed service from the first load, including silent groups. The
restore interval also checks the nine represented tracks. Omitting
effects must reproduce the later differences. The reference omits 117
writes counted outside completed groups. The check excludes YM $2A,
device output and command-only playback.

## Original creator voice assets

`eggmans_sky_voice.py` is the offline OpenRouter generator for Eggman's Sky's original
Alice announcements. It requires FFmpeg/FFprobe, NumPy and SciPy. Rendering preserves
clean and processed WAV masters in the external source/verification cache; publication
ships only Ogg/Vorbis quality 4 and records the distinct master and encoded identities.
Its private key and raw-source cache stay outside shipped assets; see the
[mod's regeneration instructions](../../examples/eggmans-sky/README.md#system-voice).

The complete-run wrapper requires `/usr/bin/java` to resolve to Java 25. It checks that fixed system runtime before creating output. Maven’s `JAVA_HOME` does not select this hermetic producer runtime; the wrapper continues to reject ambient Java and tool overrides.

`typing_hedgehog_voice.py` generalises it to Typing of the Hedgehog's multi-speaker cast
(announcer, Robotnik, Tails). [voice-bank.json](../../examples/typing-of-the-hedgehog/voice-bank.json)
gives each speaker an ElevenLabs premade voice, a delivery tag and a shipped preset, and tags
voiced Robotnik taunts with their exact `words/taunts.txt` text. `--list-voices` prints the
voices OpenRouter offers; `--audition DIR` renders each speaker's candidates (render names
ending `+md` add the engine's load-time DAC) with blind transcripts into an external directory.
Only the clean render ships, as bit-exact Ogg Vorbis. Each line's manifest declares
`voice-<line>` and `voice-<line>-md` on the same file, the latter with a per-SFX `dac:` block
from the catalogue's `runtime_variant`, which the engine renders at load time. The tool's
`engine_dac` mirrors that renderer (`ModSfxDac`) on the decoded shipped clip as the
intelligibility gate: the clean clip must pass the blind word check, and a gate mishearing needs
a per-line `retro_mishearing_accepted` reason, recorded in provenance.
Generation and publication refuse a speaker without a chosen voice, or a preset or runtime DAC
whose hash is not approved in the tool. Every paid run checks reported key usage against the
catalogue ceiling and an estimate-based `--budget`. Publication copies verified clips into the
owned `audio/voice/` directory, writes `provenance.json`, owns two marked blocks of the mod's
`audio-manifest.yaml`, and generates `typinghog.audio.VoiceLine` (clean asset and
`asset(retro)`, 60 Hz duration, priority, cooldown, speaker, taunt tag and text). Eleven v4
sometimes repeats a line several times in one take, and the Whisper check can report such a
take as a single utterance, so every check also bounds clip length. The `pitch_formant` step
(FFmpeg rate change plus Rubber Band) raises pitch further than formants for younger voices.
Offline tests: `python3 -m unittest discover -s tools/audio/tests -p test_typing_hedgehog_voice.py`.
