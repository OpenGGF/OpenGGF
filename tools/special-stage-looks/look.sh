#!/bin/bash
# Purpose: compile, film and check Sonic 2, Blue Spheres and Sonic CD special stage displays.
# Inputs: one Maven compile of this worktree, and the corresponding ROM or disc.
# Origin: issues #1718 and #1926. Run it from the worktree's root.
#
#   look.sh build                          compile the special stage and its tools
#   look.sh sheet DISPLAY                  the moments that matter: target/look-sheets/DISPLAY/*.png
#   look.sh strip DISPLAY ROW [RECORDING]  sixteen consecutive frames, to judge motion
#   look.sh check [s2|s3k|scd]             GL checks, replay identity and 1440p timings (default s2)
#   look.sh film OPTIONS                   film a stage; SpecialStageLookCaptureTool lists the options
#   look.sh tour START [AIM ...] OPTIONS   start a CD drive by a machine, then just steer. See CdCourseTour.
#   look.sh cameras                        after a change to the pipe: the table that joins the wide original's sides on
#
# DISPLAY is a value of display.s2SpecialStage, display.s3kSpecialStage or display.scdSpecialStage. For Blue Spheres use:
#   look.sh film --recording src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/ss \
#     --rows 160-540 --size 800x448 --out target/look-spheres
# That compares the original's 320 columns with the wide picture from the same run.
# Add --display 3D_HIGH to compare the wide original with the smooth ball.
# For Sonic CD, give --recording a special stage directory, or use --scd-stage 1 to 8:
#   look.sh film --scd-stage 6 --rows 1440-1799 --size 1056x448 --display 3D_HIGH --fps 144 --out target/look-cd
OUT=${LOOK_CLASSES:-target/look-classes}; CP=target/look-cp.txt; TRACES=src/test/resources/traces/s2
RUN=$TRACES/runs/s2-sonic-tails-complete-emeralds; STAGE1=$TRACES/special_stage
[ -d target/classes/com/openggf ] || { echo "Compile once first: python3 tools/testing/maven_queue.py -Dmse=off compile"; exit 1; }
if [ ! -s $CP ]; then
  mvn -q -B -Dmse=off dependency:build-classpath -Dmdep.outputFile="$PWD/$CP" -Dmdep.includeScope=test || exit 1
fi
CLASSPATH_="$OUT:src/main/resources:target/classes:$(cat $CP)"
# Classes from an older build would hide newer ones from Maven, and the pictures would be wrong without looking broken.
if [ "$1" != build ] && [ -d "$OUT" ] && { [ ! -e "$OUT/built" ] \
    || [ -n "$(find target/classes/com/openggf -name '*.class' -newer "$OUT/built" -print -quit)" ]; }; then
  echo "Maven has compiled since the last look.sh build. Run look.sh build again first."; exit 1
fi

# A check uses one reservation. The probes run one after another, so the
# measurements never include another display check competing for the GPU.
if [ "$1" = check ]; then
  case "${2:-s2}" in
    scd) resources=(--cores 3 --mem 768M --vram 512M --est 3m) ;;
    s3k) resources=(--cores 3 --mem 704M --vram 384M --est 1m) ;;
    *)   resources=(--cores 4 --mem 768M --vram 576M --est 1m) ;;
  esac
  exec agent-run "${resources[@]}" --label "Check special stage displays" -- \
    bash "$0" check-in-reservation "${2:-s2}"
fi
# Find a verified CHD in the main checkout too. An explicit media property still wins.
if [ "$1" = film ] || [ "$1" = tour ] || [ "$2" = scd ]; then
  mapfile -t disc < <(python3 -c 'from tools.testing.rom_inputs import caller_rom_properties, rom_args, without_caller
for arg in without_caller(rom_args("."), caller_rom_properties([], ".")):
    if arg.startswith("-Dsoniccd.disc.path="): print(arg)')
fi
budget=(agent-run --cores 4 --mem 768M --vram 320M --est "${TAKES:-15s}" --label "Special stage displays" --)
if [[ ( "$1" = film || "$1" = tour ) && " $* " != *" --no-video "* ]]; then
  # The encoder runs alongside the game. Allow for both, including two wide pictures.
  budget=(agent-run --cores 5 --mem 1G --vram 320M --est "${TAKES:-25s}" --label "Film special stage displays" --)
fi
if [[ ( "$1" = tour || " $* " = *" --scd-stage "* || "$*" = */scd/* ) && " $* " =~ " --size "([0-9]+)x([0-9]+)" " ]]; then
  # At 2560x1440 a CD pair peaked at 1.62 GiB including x264, with 345 MiB on the GPU.
  pixels=$((BASH_REMATCH[1] * BASH_REMATCH[2]))
  if (( pixels > 1600 * 720 )); then
    gpu=$((256 + 192 * pixels / (2560 * 1440)))
    if [[ " $* " = *" --no-video "* ]]; then
      budget=(agent-run --cores 4 --mem 768M --vram "${gpu}M" --est "${TAKES:-15s}" --label "Special stage displays" --)
    else
      mem=$((512 + 1408 * pixels / (2560 * 1440)))
      budget=(agent-run --cores 6 --mem "${mem}M" --vram "${gpu}M" --est "${TAKES:-36s}" --label "Film special stage displays" --)
    fi
  fi
fi
if [ "$1" = check-in-reservation ]; then budget=(); fi

run() { # ES or desktop GL, class, arguments
  local api=$1; shift
  "${budget[@]}" \
    env -u DISPLAY -u WAYLAND_DISPLAY java -Xmx900m -XX:ActiveProcessorCount=3 --enable-native-access=ALL-UNNAMED \
    -Dopenggf.headless.gl=surfaceless-egl \
    -Dopenggf.headless.egl.api="$api" "${disc[@]}" -cp "$CLASSPATH_" "$@" 2>&1 \
    | grep -v "^WARNING\|^INFO\|^Picked up\|^[A-Z][a-z][a-z] [0-9]*, 20\|^agent-run: requested\|SmpsPhysicalDevice\|^$"
  return "${PIPESTATUS[0]}"
}
film() { run desktop com.openggf.tools.SpecialStageLookCaptureTool "$@"; }
stills() { # folder, recording, rows, view, size
  film --recording "$2" --display "$name" --view "$4" --size "$5" --no-video --stills "$3" --out "$work/$1" | grep -v "stage finished"
}

case "$1" in
  build)
    mkdir -p $OUT
    javac -proc:none -nowarn -d $OUT -cp "target/classes:$(cat $CP)" \
      $(find src/main/java/com/openggf/game/{sonic2,sonic3k}/specialstage src/main/java/com/openggf/game/specialstage/look src/main/java/com/openggf/game/soniccd/special src/main/java/com/openggf/platform/gl -name '*.java') \
      src/main/java/com/openggf/game/internal/SpecialStageDisplays.java src/main/java/com/openggf/graphics/GpuStopwatch.java \
      src/main/java/com/openggf/tools/SpecialStage*.java src/main/java/com/openggf/desktop/Lwjgl*Driver.java \
      src/main/java/com/openggf/game/soniccd/program/CdProgramScreenRenderer.java \
      src/main/java/com/openggf/trace/replay/runs/{CdRunReplaySession,CdSpecialProgramReplay}.java \
      src/test/java/com/openggf/tools/PresentationOffscreenTestContext.java \
      src/test/java/com/openggf/tools/{StageLookCheck,HalfpipeLookCheck}.java \
      src/test/java/com/openggf/game/soniccd/special/{CdLookCheck,CdLookMeasurements,CdCourseTour}.java \
      src/test/java/com/openggf/game/sonic3k/specialstage/S3kLookCheck.java 2>&1 | grep -v "^Note:\|^Picked up"
    [ "${PIPESTATUS[0]}" = 0 ] && touch "$OUT/built" ;;
  film)
    shift; film "$@" ;;
  tour)
    shift; run desktop com.openggf.game.soniccd.special.CdCourseTour "$@" ;;
  cameras)
    javac -proc:none -nowarn -d $OUT -cp "$CLASSPATH_" -sourcepath src/test/java \
      src/test/java/com/openggf/game/sonic2/specialstage/HalfpipeCameraFit.java 2>&1 | grep -v "^Note:\|^Picked up"
    TAKES=40s run desktop com.openggf.game.sonic2.specialstage.HalfpipeCameraFit ;;
  strip)
    name=${2:?a display}; row=${3:?a row}; work=target/look-sheets/$name; mkdir -p "$work"; rm -rf "$work/strip"
    stills strip "${4:-$STAGE1}" "$(seq -s, "$row" $((row + 15)))" display 960x540
    magick montage "$work"/strip/*.png -tile 4x -geometry 640x+4+4 "$work/strip-$row.png"; ls "$work/strip-$row.png" ;;
  sheet)
    name=${2:?a display}; work=target/look-sheets/$name; rm -rf "$work"; mkdir -p "$work"
    # Fade in, banner, first rings, right wall, bend, checkpoint, rise, drop, bombs, left bend, loop of rings, emerald, fade out.
    stills stage1 $STAGE1 146,330,780,960,1590,1780,2310,2400,2620,3120,4560,5120,5186 both 960x540 &
    # Drop with a bomb, bomb close up, both on the walls, bombs ahead, rise, jump through a ring of bombs, bend and rise, knocked-out rings.
    stills stage7 $RUN/ss_7 2010,2270,2660,3570,5390,6040,6820,6950 both 960x540 &
    for n in 2 3 4 5 6; do stills colours$n $RUN/ss_$n 1500,2600 display 960x540 & done
    stills narrow $STAGE1 330,960,2400 display 640x448 &
    stills wide $STAGE1 330,960,2400 display 1320x560 &
    stills widest $STAGE1 330,960,2400 display 2000x560 &
    wait
    for s in stage1 stage7; do magick montage "$work/$s"/*.png -tile 2x -geometry 1200x+4+4 "$work/$s.png" & done
    magick montage "$work"/colours?/*.png -tile 4x -geometry 600x+4+4 "$work/colours.png" &
    magick \( "$work"/narrow/*.png -resize 800x +append \) \( "$work"/wide/*.png -resize 800x +append \) \
      \( "$work"/widest/*.png -resize 800x +append \) -append "$work/shapes.png" &
    wait
    ls "$work"/*.png ;;
  check-in-reservation)
    set -o pipefail
    rows=2200-3100
    timingSize=2560x1440
    displays=(ORIGINAL 3D_LOW 3D_MEDIUM 3D_HIGH MODERN)
    summary=12
    second=(--size 640x360 --swap 45)
    case "$2" in
      s2)
        work=target/look-check; recording=$STAGE1
        checker=com.openggf.tools.HalfpipeLookCheck
        ;;
      s3k)
        work=target/look-check-s3k; recording=src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/ss_13
        CLASSPATH_="$CLASSPATH_:src/test/resources"  # vertex check for the ball
        checker=com.openggf.game.sonic3k.specialstage.S3kLookCheck
        ;;
      scd)
        work=target/look-check-scd; recording=src/test/resources/traces/scd/runs/special-won-full/001-special
        checker=com.openggf.game.soniccd.special.CdLookCheck
        rows=380-1280
        timingSize=3200x1440
        summary=25
        second=(--size 800x224 --swap 45) ;;
      *) echo "Use look.sh check s2, s3k or scd"; exit 1 ;;
    esac
    mkdir -p "$work"; bad=0
    choices=()
    for name in "${displays[@]}"; do choices+=(--display "$name"); done
    for api in desktop es; do run "$api" "$checker" > "$work/$api.txt" || bad=1; done
    film --recording "$recording" --display ORIGINAL --view display --size 320x224 --no-video --states \
      --out "$work/original" > "$work/original.txt" || bad=1
    film --recording "$recording" "${choices[@]}" "${second[@]}" \
      --view display --no-video --states --out "$work/swapped" > "$work/swapped.txt" || bad=1
    for api in desktop es; do
      head -n "$summary" "$work/$api.txt"; grep -q "^Passed on" "$work/$api.txt" || { echo "FAILED on $api"; bad=1; }
    done
    if [ -s "$work/original/states.csv" ] && cmp -s "$work/original/states.csv" "$work/swapped/states.csv" && grep -q "stage finished" "$work/swapped.txt" \
      && ! grep -q ", 0 pictures" "$work/original.txt" "$work/swapped.txt"; then
      echo "The whole stage plays the same with the displays taking turns every 45 rows"
    else
      echo "FAILED, the stage changed or the film stopped"; tail -12 "$work/swapped.txt"; bad=1
    fi
    for name in "${displays[@]}"; do
      times=$(film --recording "$recording" --display "$name" --view display --size "$timingSize" --no-video --timings --rows "$rows" \
        --out "$work/time" | grep "processor median") || bad=1
      echo "$name: $times"
    done
    film --recording "$recording" "${choices[@]}" --view display --size "$timingSize" --no-video --timings \
      --rows "$rows" --swap 45 --out "$work/time" | grep "switches" || bad=1
    exit $bad ;;
  *) sed -n 2,16p "$0"; exit 1 ;;
esac
