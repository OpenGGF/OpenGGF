# Add controls to Settings → Mods

To try it, select [Hello Scene](../../examples/hello-scene/README.md)
in **Mods**. Choose **Play**, grant **Sonic 3 & Knuckles** and choose
**Open game menu**. Inside the session, open **Settings → Mods → Hello
Scene**. Change **Rings per wave** with Left or Right, then press Up
and confirm **Save changes**.

You're back in Settings. Press **Esc** or the controller's **Back** button
to pause the player, then choose **Send Back to game** to close Settings.
Start Sonic 3 & Knuckles from the game shelf to see the new count.

Use **Save and exit** in the player's pause menu to finish. The player
keeps saves for the same packages, order and cartridge selection.
**Try once** discards them when you leave.

A mod declares controls in YAML and reads the saved values in its own
code. The game provides the menu, input handling, validation, defaults and
storage. The tab appears only when an enabled mod has a valid schema.

## Declare `META-INF/openggf-settings.yaml`

Put this optional file beside [the main manifest](formats/manifest.md).
[Hello Scene's schema](../../examples/hello-scene/src/main/resources/META-INF/openggf-settings.yaml)
uses all three control types.

```yaml
formatVersion: 1
settings:
  - id: ring-count
    type: slider
    label: Rings per wave
    help: How many rings appear across Angel Island in each wave.
    applies: load
    default: 6
    min: 3
    max: 12
    step: 1
  - id: sky-theme
    type: choice
    label: Scene palette
    help: Changes the ground strip, HUD counter accent and fallback sky colour.
    applies: load
    default: azure
    choices:
      - id: azure
        label: Azure meadow
      - id: sunset
        label: Sunset gold
      - id: twilight
        label: Twilight indigo
  - id: high-jump
    type: switch
    label: High jump
    help: Gives Sonic a higher jump impulse in the scene.
    applies: load
    default: false
```

### Schema rules and limits

Use the same bounded UTF-8 YAML as the main manifest. Unknown fields,
duplicate keys, aliases, nulls and extra documents are errors. The parser
checks each control against the corresponding `MutatorOption` rules.

| Field | Applies to | Rules |
|---|---|---|
| `formatVersion` | Root | Required integer, must be `1`. |
| `settings` | Root | Required list of `1..32` setting entries with unique `id` values. |
| `id` | All entries | Required local name (`[a-z0-9][a-z0-9._/-]{0,127}`, no `.` or `..` segments). |
| `type` | All entries | Choose `switch`, `choice` or `slider`. |
| `label` | All entries | Required nonblank string, at most `80` characters. |
| `help` | All entries | Optional string, at most `512` characters. |
| `applies` | All entries | Choose `live`, `load` or `launch`. |
| `group` | All entries | Optional section caption, at most `28` characters. Consecutive entries sharing a `group` appear under one non-focusable caption row. |
| `default` | `switch` | Required boolean (`true` or `false`). |
| `choices` | `choice` | Required list of `1..16` mappings, each with unique local-name `id` and nonblank `label` (at most `40` characters). |
| `default` | `choice` | Required string matching one of the declared `choices[].id` tokens. |
| `min`, `max` | `slider` | Required integers with `min <= max` and `max - min <= 1_000_000`. |
| `step` | `slider` | Optional integer `>= 1` (defaults to `1`). `(max - min) % step` must be `0`. |
| `default` | `slider` | Required integer inside `[min, max]` at a multiple of `step` from `min`. |
| `unit` | `slider` | Optional suffix string, at most `32` characters (for example `"%"` or `" px"`). |

An invalid file produces a `MOD_SETTINGS_SCHEMA_INVALID` warning. The
mod's controls stay hidden. Run `sh ggfmod validate my-mod.jar --warnings error`
to catch this during development.

### When changes apply

The menu tells the player when your code reads the file. Saving updates
storage. Your mod must read it at the time you promise.

| Value | When to read |
| --- | --- |
| `live` | After saving, or when play resumes from pause |
| `load` | When a scene or act loads |
| `launch` | At the start of a game |

### Translating labels and help

If your mod ships an `i18n/` catalog (see the [translation guide](../guide/contributing/translations.md#translate-a-mod)),
OpenGGF automatically looks up optional argument-free message IDs before falling back to the English text in
`META-INF/openggf-settings.yaml`. Replace slashes in local names with dots.

- `settings.<id>.label` — option label
- `settings.<id>.help` — option help sentence
- `settings.<id>.choice.<token>` — choice display label

## Read the saved values

The game writes `settings.txt` through the active mod's `ModStorage`.
The file starts with `formatVersion=1` and has one `id=value` line for
each control. Read the file with `ctx.storage()` in a
[scene](guides/mod-scenes.md) or `context.storage()` at registration.
Use the existing `com.openggf.mods.state.VersionedSettings` helper.

```java
Map<String, String> values = Map.of();
try {
    values = ctx.storage().read("settings.txt")
            .map(text -> VersionedSettings.parse(text).requireVersion(1).entries())
            .orElse(Map.of());
} catch (IllegalArgumentException malformed) {
    // Use the defaults for an unsupported or malformed version.
}
boolean highJump = "true".equals(values.get("high-jump"));
```

Use the defaults in your schema when the file is missing. Check saved
numbers against the declared range and step, and check choice IDs against
the allowed list. [HelloScene.java](../../examples/hello-scene/src/main/java/hello/HelloScene.java)
shows the complete example.

## Save, reset and recover

Select a mod with the keyboard, a controller or the pointer. Left and Right
adjust a value. Confirm toggles a switch or opens the list of choices.
**Details** (F1 or the controller's north button) shows the help, default
and timing. **Reset defaults** changes the draft. When there are unsaved
changes, **Back** offers **Save**, **Discard** and **Keep editing**.
In an isolated session, choose **Send Back to game** from the player's
[pause menu](installing-mods.md#leave-a-session) to send that command.

Each mod has a separate file under the active save root at
`mods/<mod-id>/settings.txt`. Two mods can use the same option ID.
Reserve that filename if you add controls to a mod that already saves data.

If a value is invalid, the menu shows its default and retains other valid
values. An unsupported file version resets the displayed values to defaults.
Opening the menu and cancelling leaves the original file alone. Choose
**Save to repair** to write a clean copy.

For host-managed gameplay policies and rewind boundaries, see
[mutators](guides/mutators.md).
