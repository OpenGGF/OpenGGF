# Importing asset-only Sonic 3 A.I.R. mods

Date: 24 December 2026. Target: 0.9 or 1.0, not scheduled. Engine read at `cb0a0078da` on `next`; prototypes used the
0.8 creator kit built from `eb40738ada`. This records what was true that day. The command in step 1 has since been built
in #1133; the other steps are proposals.

## Question

Sonic 3 A.I.R. has a large mod library built on the same S3&K data that OpenGGF decodes. How much of it could become
ordinary OpenGGF mods, what stops the rest, and which engine changes would unlock the most?

Mods with scripts are out of scope. A.I.R. scripts replace functions in its own game code and read its memory, so running
them would mean maintaining a second game runtime, which the
[reimplementation boundary](../engine-map.md#reimplementation-boundary) rules out.

## Answer

About a quarter of the asset-only mods we tested convert whole with today's engine, and most of those are music. The
engine changes below would raise that to about 45%. Another 30% replace nothing that S3&K itself has.

| 368 asset-only downloads | Today | After the changes below |
|---|---:|---:|
| Whole | 98 (27%) | 165 (45%) |
| Partly | 88 (24%) | 79 (21%) |
| Nothing carries over | 72 (20%) | 14 (4%) |
| Nothing in it exists in S3&K | 110 (30%) | 110 (30%) |

"Whole" means the prototypes converted everything in the mod that S3&K has, and the kit's reader or validator accepted the
result. For music it allows the losses listed under [Music](#music-and-sound). The second column is a projection. Skins
count as whole only when nothing is dropped, which hides their biggest gain: 15 of 61 look right throughout a level today,
and 49 would.

**Build a creator command, not player support.** `ggfmod import-air` would start an OpenGGF project from a mod its author
made and list everything that did not carry over. The author finishes it and publishes a normal OpenGGF mod. Don't add an
A.I.R. importer to the player's Mod Manager, and never describe the feature as A.I.R. support or compatibility.

| | Creator command | Mod Manager importer |
|---|---|---|
| Partly supported mod | The author sees the gaps and can fill them before anyone plays it | The player gets a mod with missing pieces and can't fix it |
| Mistaken for A.I.R. support | Unlikely: it lives in the creator kit | Likely: the button promises the whole library |
| Rights to publish | Authors can clear their own work, but not other people's music | A finished JAR can be passed around without anyone's permission |
| Estimated size | 8–10 files, plus the converters | 35 or more, including a new job in the [isolated worker](../../modding/concepts/trust.md) |

If a player picks an archive in **Mods**, the message should say that mods made for Sonic 3 A.I.R. don't work in OpenGGF.

## Suggested order

File counts are estimates from reading the code. "Whole" is the running total of the 368 mods once that step is in.

| Step | Change | Files | Whole |
|---|---|---:|---:|
| 1 | `import-air` for music, character poses and monitors, with its report. A warning in `ggfmod validate` for soundtracks over the launch memory limit | 10–15 | up to 98 |
| 2 | Audio slots: a separate Super theme, stock sound-effect overrides and the SEGA chant | 15–20 | 131 |
| 3 | HUD, results and continue-screen art keys, single-frame replacement, and sheets that keep their own 15 colours | 30–40 | 152 |
| 4 | Pose keys for Super Sonic and Tails' tails, and a private palette line for each skin | about 20 | 159 |
| 5 | ROM edits declared as data and applied to the session's in-memory ROM | 8–12 | 165 |

- Steps 3 and 4 share the palette work. `AppearancePalettes` already gives a sprite private palette rows that follow fades
  and water, and `LocalPlayerLook` uses it for hosted runs.
- Of the 98, 16 rely on ROM edits. Those are possible today only by generating a code mod, so step 1 alone reaches about 82
  unless it includes that route.
- A second private palette line, ring art and special-stage art would add a few more mods each. A full-colour sprite path
  would take 30–40 files and mostly add transparency for 12 mods, so it isn't worth building for this.

## What we measured

GameBanana listed 8,997 entries for the game on 24 December 2026. We drew a simple random sample from each section and
classified each entry by the published file list of its newest download. Asset-only means it has a `mod.json` and no
`.lemon` script. Ranges are 95% Wilson intervals.

| Section | Entries | Sampled | Asset-only | Estimate |
|---|---:|---:|---:|---:|
| Mods | 6,637 | 500 | 260 (52%) | 3,450 (3,160–3,740) |
| Sounds | 2,360 | 150 | 136 (91%) | 2,140 (2,000–2,230) |

Popular mods lean on scripts: only 22 of the 100 most-downloaded entries in the Mods section were asset-only.

We downloaded the 368 asset-only entries of up to 40 MB for private format testing. The other 28 all contain audio. Those
were classified from their file lists and headers, and are left out of the table above.

### Music and sound

Of 175 mods that replace audio, 80 convert fully, 38 partly and 57 not at all. That includes the 28 large ones, which are
predictions. The kit accepted all 99 packs built from the rest.

- **Track numbers match** from hex `01` to `32`. Hex `33` doesn't: it is the ring sound in A.I.R. and the S&K credits here.
- **`LoopStart` copies across unchanged.** The A.I.R. manual says it counts 48 kHz samples, but its code counts the file's own.
- **Speed shoes:** A.I.R. uses a separate faster file. OpenGGF speeds up the normal track when the pack sets
  [`tempoEffects`](../../modding/music-packs.md), which also raises its pitch.
- **Only 37 of the 78 smaller "full" conversions lose nothing.** The others lose a fast version, an alternate version or both.
- **Large soundtracks hit a limit.** Enabled mods share 512 MiB of decoded audio, about 47 minutes in stereo. About 17 of
  26 large soundtracks would exceed it, and the whole pack is then switched off at launch. `ggfmod validate` doesn't
  check this.
- **No slot today:** the separate Super theme (39 mods), stock sound effects (21) and the SEGA chant (19).

### Character skins

61 mods redraw a character's body.

- **Poses convert almost perfectly.** 12,565 of 12,570 changed poses passed validation and redrew exactly. Frame numbers
  match the ROM's for Sonic, Tails and Knuckles. The 64-tile limit refused one pose.
- **Colour is the main problem.** 29 skins look wrong on the shared palette line. One private line would raise correct bodies
  from 32 to 50.
- **Missing forms look broken.** 34 redraw Super Sonic and 10 redraw Tails' tails, and neither has a key. A ball-shaped
  character grows fox tails.
- **Slopes need rebuilding.** A.I.R. rotates the flat walk and run frames, so authors rarely draw the angled ones that
  OpenGGF uses. In 43 of 52 skins some are stock, blank or unrelated. The importer can rotate the flat frames.

### PNG sprites, HUD and object art

177 mods contain PNG sprites, but 103 of them replace nothing S3&K draws: mostly art that only a scripted mod uses, or
A.I.R.'s own menus. Of the other 74, 4 convert fully, 2 convert but include untouched ROM frames, 13 convert partly and
55 don't convert.

- **HUD and results art has no override key.** Adding both would cover 32 of the 74 mods. Either alone covers 7 or none.
- **Colours need to travel with the sheet.** GGFS files already store them, but the engine ignores them. With them, 60 of the
  73 mods we could measure look right, against 11 today.
- **Overrides replace whole sheets.** An author who redraws one frame has to ship the untouched ROM frames too.

### Levels and ROM patches

43 mods write data over the ROM or replace a level's layout, objects or rings. An edited in-memory copy of the player's ROM
handles most of them, because OpenGGF decodes these assets from the ROM.

- 103 of 141 patches are palettes, and none touch 68000 code.
- All 84 replaced acts decoded exactly as they do from a fully edited ROM. One object placement has no engine equivalent.
- Through today's Mod API, which only reaches the level loader, 22 carry over fully, 17 partly and 4 not at all. If every ROM
  read saw the edits, that would be 36, 6 and 1.
- The edits must be applied after the cartridge is verified, inside the worker. Attract demos and native Competition check the
  ROM's hash, so they need a decision.
- The prototype moved oversized object and ring lists into unused ROM space. A real version should give the loader typed
  lists for each act.

## What the importer must do

- **Input:** accept a folder or a zip. 337 of the 368 downloads are zips, and the kit's own reader accepted all of them. The
  existing `ModInputLimits` are far above anything found.
- **JSON:** read it leniently. 93 of 396 `mod.json` files aren't strict JSON, mostly because of trailing commas.
- **Identity:** 352 of the 396 mods have no `UniqueID`, so take the id from the folder name and allow an override.
- **Several mods in one download:** 21 downloads. Import one at a time and list the choices.
- **Leave out Sega's art and data.** Many mods include frames copied unchanged from A.I.R.'s templates, and 14 of the 43
  ROM-data mods contain original ROM bytes. Skip unchanged frames, and write ROM edits as the author's bytes plus
  references into the player's own ROM.
- **Report every part:** carried over, no slot in OpenGGF, belongs to a scripted mod, untouched original art, or file missing.

`Name`, `Author`, `Description` and `ModVersion` map to the manifest directly or after reshaping, and the kit accepted a
generated manifest for all 396 mods. Report a required A.I.R. mod instead of writing it as a dependency, because its id
means nothing to OpenGGF. Icons, web addresses, `GameVersion` and script settings have no place in the manifest.

### Permission to publish

The public permission fields of the 650 sampled entries say:

- 30 allow a modified version on another site without asking. 580 say to ask first, 36 say no and 4 set a condition.
- 558 show a CC BY-NC-ND licence, which appears to be the site's default.
- 256 are marked as ported or as not the uploader's own work, and the share is higher among music replacements.

Importing your own mod therefore doesn't settle the rights to its music. The command should say so when it finishes, and
review for the [WebZone catalogue](../../modding/formats/catalogue.md) should check the declared licence and source.

### Wording

```text
ggfmod import-air <folder or .zip> --out <new project> [--id <id>]
Start an OpenGGF project from a Sonic 3 A.I.R. mod you made.
```

A partial import, which is the case most likely to mislead:

```text
Imported part of "Neon Nights" into neon-nights.
Carried over: 1 music track.
Missing: 3 sound effects. OpenGGF has no slot for them.
This is not the complete mod. It will look or play differently from the A.I.R. version.
IMPORT.md lists every missing part. Replace them, or describe the mod without them, before you share it.
Make sure you may publish everything in it, including other people's music and art.
```

A refusal:

```text
"Neon Nights" was not imported. It uses A.I.R. scripts, and OpenGGF cannot run them.
Nothing was written.
```

## Problems found along the way

These affect OpenGGF whether or not the importer is built. They come from reading or probing `next` on 24 December. The
shield fault was fixed in 0.8 (#1132), and so was most of the Ogg one (#1134). The level-copy
probe has not been repeated since `da71a149aa` made copies keep the level's rules.

- **S3&K shield overrides do nothing.** `StockArtOverrideCatalog` accepts `fire_shield`, `lightning_shield`, `bubble_shield`
  and `insta_shield`, but those four objects get their art through `Sonic3kObjectArtProvider.of()`, which steps around
  overrides. The pack validates and the game shows the stock art.
- **Some valid Ogg files are refused as truncated.** `OggPcmDecoder` expects as many frames as the stream length declares,
  so files whose timestamps start above zero fail. This hit 23 tracks in 9 mods.
- **Unedited level copies may not play the same.** A headless probe played 33 S3&K acts for 900 frames, natively and through
  an unedited `MutableLevel.snapshot`. In 12 the player or camera ended up somewhere else, 5 differed only in tile or map
  data, and 2 crashed in `EndingSceneResourceHandoff`, which expects a `Sonic3kLevel`. The editor builds on that class, but
  the probe swapped the level in itself, so check this through the editor first.

## Limits

- Conversions were validated and drawn through the engine's own classes, not seen or heard in play. Rewind, water, fades and
  act changes with converted content are untested.
- Permission flags are the uploaders' own claims. No mod author was contacted, so how creators would react is a guess.
- The downloaded mods belong to their authors. They stay on the test machine, and neither they nor any list of them is part
  of this repository.

A.I.R.'s formats were read from its
[modding manual](https://raw.githubusercontent.com/Eukaryot/sonic3air/main/Oxygen/sonic3air/_master_image_template/doc/Modding.pdf)
and from its source at `e2891d6`. No A.I.R. code is used.
