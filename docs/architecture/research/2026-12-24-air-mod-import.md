# Importing asset-only Sonic 3 A.I.R. mods

Date: 24 December 2026. Target: 0.9 or 1.0, not scheduled. Engine read at `cb0a0078da` on `next`; prototypes used the
0.8 creator kit built from `eb40738ada`. Nothing here is implemented.

## Question

Sonic 3 A.I.R. has a large mod library built on the same S3&K data that OpenGGF decodes. How much of it could become
ordinary OpenGGF mods, what stops the rest, and which engine changes would unlock the most?

Mods with scripts are out of scope. A.I.R. scripts replace functions in its own game code and read its memory, so running
them would mean maintaining a second game runtime, which the
[reimplementation boundary](../engine-map.md#reimplementation-boundary) rules out.

## Recommendation so far

Add a creator command, `ggfmod import-air`, that starts an OpenGGF project from a mod its author made. It lists
everything that did not carry over, and the author finishes and publishes a normal OpenGGF mod. Don't add an A.I.R.
importer to the player's Mod Manager, and never describe the feature as A.I.R. support or compatibility.

| | Creator command | Mod Manager importer |
|---|---|---|
| Partly supported mod | The author sees the gaps and can fill them before anyone plays it | The player gets a mod with missing pieces and can't fix it |
| Mistaken for A.I.R. support | Unlikely: it lives in the creator kit | Likely: the button promises the whole library |
| Rights to publish | Authors can clear their own work, but not other people's music | A finished JAR can be passed around without anyone's permission |
| Estimated size | 8–10 files | 35 or more, including a new job in the [isolated worker](../../modding/concepts/trust.md) |

If a player picks an archive in **Mods**, the message should say that mods made for Sonic 3 A.I.R. don't work in OpenGGF.

## Progress

| Area | State |
|---|---|
| Library survey | Done |
| Recognising, unpacking and describing mods; import design | Done |
| Music and sound | In progress |
| Character skins and palettes | In progress |
| PNG sprites, HUD and object art | In progress |
| Level files and ROM patches | In progress |

The areas in progress decide which engine changes are worth making. Their results belong in this file.

## How much of the library is asset-only

GameBanana listed 8,997 entries for the game on 24 December 2026. We drew a simple random sample from each section and
classified each entry by the published file list of its newest download. Asset-only means it has a `mod.json` and no
`.lemon` script. Ranges are 95% Wilson intervals.

| Section | Entries | Sampled | Asset-only | Estimate |
|---|---:|---:|---:|---:|
| Mods | 6,637 | 500 | 260 (52%) | 3,450 (3,160–3,740) |
| Sounds | 2,360 | 150 | 136 (91%) | 2,140 (2,000–2,230) |

Popular mods lean on scripts: only 22 of the 100 most-downloaded entries in the Mods section were asset-only.

Among the 260 asset-only entries in Mods, 180 contain PNG sprites, 80 character or other BMP sheets, 43 ROM or level data,
39 audio and 26 palettes. One entry can appear in several groups. PNG sprites are full-colour images, while OpenGGF
draws tiles through the game's palette, so the largest group is also one of the harder ones.

## What today's engine could take

We downloaded the 368 asset-only entries of up to 40 MB for private format testing. They hold 396 mods.

| Predicted outcome | Mods | Reason |
|---|---:|---|
| Whole | 54 (14%) | Music replacing stock tracks |
| Partly | 42 (11%) | The same music, beside sound effects, art or ROM patches |
| Depends on the unfinished areas | 247 (62%) | Sprites or alternate tracks, with no plain stock music |
| Nothing usable | 53 (13%) | Only ROM patches, sound effects, script-played sounds or level files |

These are predictions from each mod's files, not completed conversions. They understate music, because all 28 asset-only
entries over 40 MB contain audio and 25 contain nothing else.

A.I.R. uses separate sped-up files for speed shoes. OpenGGF changes the tempo of the normal track when the pack sets
[`tempoEffects`](../../modding/music-packs.md), so the import would drop the fast files and set that flag.

## Reading the mods

- **Archives:** 337 of the 368 downloads are zips and 31 are rar or 7z. The kit's own reader accepted every zip and every
  unpacked folder. Accept a folder or a zip, and leave the other formats to the author's own tools.
- **Limits:** the existing `ModInputLimits` are far above anything found. The largest mod unpacks to 37 MiB against a limit
  of 512 MiB.
- **JSON:** 93 `mod.json` files aren't strict JSON, mostly because of trailing commas. All were readable with a lenient parser.
- **Several mods in one download:** 21 downloads. Import one at a time and list the choices.
- **Identity:** 352 mods have no `UniqueID`, so the id has to come from the folder name, with an override.

The kit's validator accepted a generated manifest for all 396 mods. That covers metadata only. `Name`, `Author`,
`Description` and `ModVersion` map directly or after reshaping. Mod order maps to `composition`. A required A.I.R. mod
should be reported, not written as a dependency, because its id means nothing to OpenGGF. Icons, web addresses,
`GameVersion` and script settings have no place in the manifest.

## Permission to publish

The public permission fields of the 650 sampled entries say:

- 30 allow a modified version on another site without asking. 580 say to ask first, 36 say no and 4 set a condition.
- 558 show a CC BY-NC-ND licence, which appears to be the site's default.
- 256 are marked as ported or as not the uploader's own work. Among the 50 downloads predicted to import whole, that is 40.

Importing your own mod therefore doesn't settle the rights to its music. The command should say so when it finishes, and
review for the [WebZone catalogue](../../modding/formats/catalogue.md) should check the declared licence and source.

## Wording

```text
ggfmod import-air <folder or .zip> --out <new project> [--id <id>]
Start an OpenGGF project from a Sonic 3 A.I.R. mod you made.
```

A partial import, which is the case most likely to mislead:

```text
Imported part of "Neon Nights" into neon-nights.
Carried over: 1 music track.
Missing: 3 ROM changes. OpenGGF does not patch the ROM.
This is not the complete mod. It will look or play differently from the A.I.R. version.
IMPORT.md lists every missing part. Replace them, or describe the mod without them, before you share it.
Make sure you may publish everything in it, including other people's music and art.
```

A refusal:

```text
"Neon Nights" was not imported. It uses A.I.R. scripts, and OpenGGF cannot run them.
Nothing was written.
```

## Limits of this survey

- File lists show what a download contains, not whether it works in A.I.R.
- Permission flags are the uploaders' own claims. No mod author was contacted, so how creators would react is a guess.
- The downloaded mods belong to their authors. They stay on the test machine, and neither they nor any list of them is
  part of this repository.

A.I.R.'s formats were read from its
[modding manual](https://raw.githubusercontent.com/Eukaryot/sonic3air/main/Oxygen/sonic3air/_master_image_template/doc/Modding.pdf)
and from its source at `e2891d6`. No A.I.R. code is used.
