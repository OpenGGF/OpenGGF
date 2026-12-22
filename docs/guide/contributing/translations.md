# Contribute a translation

OpenGGF's menus and built-in editor use UTF-8 ARB catalogs with ICU MessageFormat.
You can improve any useful subset or add a language without changing Java. Original
game text and artwork remain ROM-owned. Mods ship their own catalogs in the same
format; see [Translate a mod](#translate-a-mod).

The usual route, with no ROM, engine build or translation account needed until
step 4:

1. Create or open the catalog for your language (below).
2. Translate complete messages, keeping message IDs and named arguments.
3. Run the quick Python checks in [Check, refresh and review](#check-refresh-and-review).
4. With Java 25 set up, run `python3 tools/i18n/catalogs.py check --runtime` and
   preview the real screens.
5. Submit the catalog through the normal contribution workflow.

## Add or improve a language

Edit an existing file in `src/main/resources/i18n/locales/`, preserving message IDs
and named arguments. English wording, context and argument examples are in
`src/main/resources/i18n/source/`. To start another language:

```bash
python3 tools/i18n/catalogs.py init sr-Latn --name "Srpski (latinica)"
python3 tools/i18n/catalogs.py check
python3 tools/i18n/catalogs.py status sr-Latn --details
```

This creates one file, using a BCP 47 language tag and an endonym. The build discovers
catalogs automatically: no Java enum, language registry or per-language native
allowlist needs editing. Empty, missing or stale messages fall back to current
English. Do not copy English to inflate coverage; identical entries are reported
separately. Proper names, code tokens, file extensions and shortcut keys can
legitimately retain their spelling. Such an entry still belongs to its language: it
uses that language's digits and text direction, and wins over a parent catalog.

Regional catalogs may declare existing same-language, same-script catalogs in
`@@parents`. English is the final fallback. Explicit scripts never silently cross
to another script. Partial contributions remain useful and selectable.

## Translate complete messages

Move named arguments to suit your grammar, preserving their names and numeric/text
types. Translate complete sentences, including plural/select branches:

```json
"menu.text.limit": "Limite : {count, plural, one {# caractère} other {# caractères}}"
```

Plural categories belong to the target language; Arabic can use zero/one/two/few/
many/other, while Japanese generally uses other. Every plural/select needs other.
A branch can serve several numbers: `one` covers 0 and 1 in French, Brazilian
Portuguese, Hindi and Bengali, and 1, 21, 31 and so on in Russian. Print the number
there with `#`. Writing "1" or "one" shows the wrong number, and the runtime check
rejects a branch that hides it. Use an exact `=1` branch for wording that fits only one.

In Arabic and Urdu, `<`, `>` and `->` turn round with the text around them. That suits a
menu path such as `Settings > Files`. An arrow that points at a place on the screen must
not turn: put U+200E on both sides of it, and write it on the side it points to.

In French, put a no-break space (U+00A0) before `! ? : ; »` and after `«`, so that a line
never starts with the mark. A text with no accented letter keeps plain spaces: some mods
draw plain ASCII text in their own pixel font, which lacks U+00A0.

Keep semantic select keys (for example character codes) stable and translate the
branch text. Use ICU apostrophe quoting for literal braces. The pattern
`'{videoIn}'` displays `{videoIn}`; an unquoted `{videoIn}` declares a required
runtime argument. Static code examples need the quoted form. See [ICU messages](https://unicode-org.github.io/icu/userguide/format_parse/messages/).

Keep terminology consistent: rings are collectibles, an act is a stage act, a donor
supplies another game's assets, rewind restores timeline history, and playtest runs
an authored level. Preserve trademarks and machine values. Prefer concise labels
without dropping meaning; layout measures, wraps, scrolls or pages text rather than
shrinking it below a script's readable size.

Short labels need their screen context. Add a source description when a word
has several meanings. These distinctions caused errors in the initial drafts.

| Label | Meaning |
| --- | --- |
| Stageplay key | Animation keyframe; resource and runtime keys remain identifiers. |
| Enter a block/chunk | Open the nested editor. |
| Actor position | Position of a cinematic cast entity. |
| Install disabled | Install the mod while leaving it disabled. |
| Search top/bottom | Y coordinates of the bounded route-search region. |
| Unbound | No keyboard input is assigned. |
| Down Keys | Down selects the on-screen letter/symbol keyboard. |
| yes/no in the crop form | Literal ASCII input values accepted by the form. |

Keep creator-supplied names recognizable in cross-references, including
`No Rings` and `Ringfall`. Their display names belong to the content owner.

## Check, refresh and review

Quick checks require Python 3, no ROM, engine build or translation account:

```bash
python3 -m unittest discover -s tools/i18n -p 'test_*.py'
python3 tools/i18n/catalogs.py check
```

These check JSON, IDs, metadata, fingerprints and fallback relationships. They do
**not** parse ICU. With the required Java 25 setup, run the actual production parser:

```bash
python3 tools/i18n/catalogs.py check --runtime
```

This compiles and invokes CatalogTool through the repository Maven queue. CI also
checks caller contracts, ICU grammar, locale plural rules and bundled glyph coverage.
A structural pass does not certify fluency or native-speaker approval. Preview real
screens at 320 by 224 and wider sizes, including long help, confirmation dialogs,
joined scripts and mixed-direction paths/numbers.

Ellipsis fitting logs a `WARNING` with the language, font role, available and
required pixel widths, and the original text (up to 160 code points). Check these
warnings during screen previews, including English. Use the reported text and
widths to identify layout constraints before shortening a translation.

<details>
<summary>When fitting warnings repeat or stay silent</summary>

Repeated frames and resizing
share one warning per text, role and language in a bounded 4,096-entry cache;
evicted entries can warn again. Text that fits, including a literal ellipsis,
does not warn.

</details>

Source fingerprints include wording, meaning-bearing notes and argument contracts.
When English changes, check the new source and revise your translation before
explicitly refreshing its fingerprint:

```bash
python3 tools/i18n/catalogs.py stamp sr-Latn --ids menu.text.limit
python3 tools/i18n/catalogs.py review sr-Latn --reviewer "Your name" --ids menu.text.limit
```

Stamping clears old approval. Review records the named reviewer and exact source
and translation hashes; it must represent a review that really took place. Name a
person, or a model panel together with the maintainer who accepted its result.
Never record a model's review as a person's. Editing reviewed text invalidates
approval. Machine origin is preserved.

Critical wording (`"critical": true`: the legal notice and four mod trust messages)
shows canonical English until the exact translation has been reviewed. Translate it
as a draft too, leaving `reviewed: false`. Copying English does not complete its
translation. The shipped critical translations were approved in December 2026 by a
panel of three models whose result the project owner accepted. No native speaker has
checked them yet, and corrections are welcome. Other machine drafts are shown at
once, with their quality status in the picker.

If a caller joins your translated prefix onto an English sentence or parses a
translated word as data, report the caller. Keep numbers and source identity in
semantic fields, then format a complete ICU message with named arguments. Do not
preserve an English sentinel in a translated label to make parsing work.

Engine contributors add new host UI wording as an English source message and read
it with `UiMessages.text(...)`. `TestHostUiLiteralGuard` fails when an English
literal reaches a menu, toast, status or button call outside `mods`, `tools` and
`debug`. Key caps, transport plate tokens and diagnostics stay on its reviewed
list with a reason.

## How translations ship

Keep editing the ARB files above. During `prepare-package`, Maven runs
`CatalogTool --pack` to build `i18n/catalogs.json` for the engine JARs and
native images. It stores message IDs and repeated review data once. Language
names, fallback chains, message arguments and per-translation review records
survive the round trip. Development runs still read the ARB files directly.
Mods keep their own ARB files and never need to generate this resource.

The JARs built by `run.sh` and `run.cmd` use the same ICU data as the universal
JAR and native executable. They include number and unit formatting, currency,
plural rules, script detection and language matching.
The release filters omit ICU's break dictionaries, collation, transliteration
and language, region and time-zone display names. The engine uses the JDK's
text boundaries. All bundled fonts and language options remain available offline.
If a new message needs another ICU feature, check both the
[JAR assembly](../../../src/assembly/openggf-jar-with-dependencies.xml) and
[native resource rules](../../../src/main/resources/META-INF/native-image/com.openggf/OpenGGF/resource-config.json).

Run `java -cp OpenGGF-universal.jar com.openggf.i18n.CatalogTool --check-packaged`
against the downloaded JAR or `OpenGGF --audit` against a native package to
exercise the bundled data without a ROM.

## Translate a mod

A mod carries its own catalog, in the same ARB format and checked by the same tools.
It lives in the mod project and is packaged at `i18n/` in the mod jar:

```
src/main/resources/i18n/source/<anything>.arb   English, "@@locale": "en"
src/main/resources/i18n/locales/<tag>.arb       one file per language, named by its tag
```

Message IDs belong to the mod alone and need no prefix. Mod code reads them through
the owner-bound `ModMessages` handle, in the player's OpenGGF language:

```java
import com.openggf.mods.ModMessages;
import java.util.Map;

// In GgfMod.register(ModContext context): keep the handle for objects and patches.
ModMessages text = context.messages();
// In a scene, every frame: ctx is the SceneContext.
canvas.text(ctx.messages().text("hud.rings", Map.of("count", rings)), 8, 8, 0xFFFFFFFF);
```

Look the text up when you draw it, or cache it together with
`messages().languageTag()`, the player's language, and rebuild it when the tag changes. The language follows the
player's choice, then the locale's `@@parents`, then the mod's English. A missing ID
(or a mod with no catalog) shows the ID itself. Arguments must match the English
message in name and kind; a mismatch throws in mod code in every language.

OpenGGF reads these reserved IDs itself. They take no arguments, and the manifest or
registration English is shown when they are missing:

| ID | Replaces |
|---|---|
| `mod.name`, `mod.description` | The manifest `name` and `description` in the Mod Manager, game cards and imports |
| `mod.title_entry` | The `registerTitleEntry` label on the master title |
| `mutator.<id>.title`, `mutator.<id>.description` | A registered mutator's title and description |
| `mutator.<id>.<option>.label`, `mutator.<id>.<option>.help` | One option's label and help |
| `mutator.<id>.<option>.choice.<token>` | One choice token's label |

Run the host tools with `--root` pointing at the mod's catalog. For example, to add
Spanish and stamp a machine draft:

```bash
R=examples/hello-scene/src/main/resources/i18n
python3 tools/i18n/catalogs.py --root $R init es --name "Español"
# translate the empty messages in $R/locales/es.arb, then:
python3 tools/i18n/catalogs.py --root $R stamp es --origin claude-opus-5-5
python3 tools/i18n/catalogs.py --root $R check --runtime
```

Without `--root`, `check` and `warn-gaps` cover the host catalog and every
`examples/*` mod and every mod `pom.xml` bundles (`openggf.bundled.mods`, such as
`racing/time-attack`), at `<project>/src/main/resources/i18n`. This is how CI checks them.
`warn-gaps` also reports a mod that has English messages and no language files at all. A regional
locale such as `es-419` can hold only its differences and name `"@@parents": ["es"]`.
When the engine loads a mod it validates the catalog with the runtime ICU parser.
Problems show as Mod Manager warnings (`MOD_CATALOG_INVALID`,
`MOD_CATALOG_LOCALE_INVALID`, `MOD_CATALOG_RESERVED_ID`, `MOD_CATALOG_ENTRY_IGNORED`),
and the affected language, or the whole catalog when the English is broken, falls
back to English. A catalog may hold up to 64 documents of at most 1 MiB each (8 MiB
together). `i18n/openggf-host-catalog.list` marks OpenGGF's own catalog on a classpath,
so a mod that ships it is rejected (`MOD_CATALOG_HOST_MARKER`). [Hello Scene](../../../examples/hello-scene/README.md#translate-it) is the
reference conversion.

Mod scene canvases draw text with their own font, which may not cover every
script; check each language on screen.

## Fonts and initial coverage

The initial set combines the reported 2026 top ten total-speaker languages with
SEGA's Sonic language coverage, regional Spanish/Portuguese, and both Chinese
scripts. Initial translations are Haiku 5.5 drafts; later machine drafts record
their model in `origin` (`claude-haiku-5-5`, `claude-opus-5-5`, `claude-opus-5-6`,
`openai-codex-gpt-6` or `gemini-4-neon`). Opus 5.5 and GPT-6.1 Sol each reviewed the initial catalog
inventory. In December 2026 a three-model panel (Fable 5.2, GPT-6.3 Astra and Gemini 4 Neon)
rechecked the critical messages: the legal notice and the mod trust page. Opus 5.5 merged
their corrections, so those entries record `claude-opus-5-5`. Opus 5.6 then read every Urdu,
European Portuguese and Arabic message, corrected recurring wrong terms in the other languages,
and put 49 more sensitive messages to the same panel; those corrections record
`claude-opus-5-6`. All of this is machine work awaiting a native speaker.
See the [architecture and evidence](../../architecture/designs/2026-10-29-internationalisation.md).

Fonts are ordered in `src/main/resources/fonts/host-fonts.json`. A language using an
existing script needs no renderer changes. A new script may need a redistributable
font, licence, manifest entry and shaping/render checks: glyph presence alone is
insufficient for joined scripts. See the [font design and platform limits](../../architecture/designs/2026-10-29-host-text-shaping-and-fonts.md).

<details>
<summary>Text-field editing, IME support and verified platforms</summary>

Text-field Left/Right navigation follows visual order, including mixed RTL text;
Home/End select the visual left/right edges. Backspace/Delete remove logical
grapheme clusters. Scrolling preserves the full shaped line. Text fields draw OS IME
preedit, focused clauses and a shaped caret without saving uncommitted text.
Scene and course text capture show a host composition strip. A real isolated
X11/IBus check verifies composition, one commit and release before Enter accepts
the field. Windows, macOS and Wayland IMEs remain unverified locally. The
experimental GLFW extension also limits Wayland reset and X11 candidate placement.
See the linked font design for platform evidence and limits.

</details>

Runtime translation is offline. No API key or paid translator is required to
contribute. Submit catalog and licensed font-resource changes through the normal
contribution workflow.


### Long text in menus

Check translations at native width and the 16:9 Settings width. Use measured
wrapping or paging before shortening meaning. A compact preview must have an
advertised complete reader or scrolling route; keep paths and diagnostic values
exact in that reader. Reserve room using the active script's line pitch and ink
bounds, including footer hints and buttons. Fitting warnings identify the locale,
original text, available pixels and required pixels; repeated frames are deduplicated.
In Settings, the longest row sets the height of every row on its page, so one long
label halves the number of settings on screen.
