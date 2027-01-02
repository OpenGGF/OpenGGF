# Sound effects for patch mods and editor projects

[Issue 1946](https://github.com/OpenGGF/OpenGGF/issues/1946) covers the gap
between playing a mod's recordings and replacing a sound the game already
plays. This implements [workstream A](../plans/2026-07-13-mod-support-original-scope-follow-ons.md#workstream-a--base-game-streamed-sfx-overrides)
on the 0.9 candidate, starting at `82397aafcc`. Sonic CD is a stock host too.

## Compatibility and input review

An optional `sfxOverrides` map in the mod manifest associates one cue with
one local ID from the same pack's audio manifest. Keep music overrides,
scene sounds and the published 0.8.0 signatures intact. Creators targeting
this addition need the 0.9 contract. Older manifests omit the field.
A default method on the streamed port preserves providers that know only
about music and explicit one-shots. Code mods can obtain an owned reference
from their registration context.

Use the common named requests in all four sound profiles. Fold ring speaker
requests into `ring`. Some native IDs are shared by different actions,
especially on CD. A reverse lookup by number can replace an unrelated
command. Tag the ordinary cartridge badnik destruction, S1 spring, S2
checkpoint and S3K star post at their callers. The default
`ObjectServices.playStockSfx` keeps the exact operand on older hosts.
Other raw operands, music, donor banks and system commands keep their
existing paths. Resolve a named request after observation and
rewind suppression, before submitting to either mailbox. A hit produces
one existing namespaced timeline command. A miss keeps the native route.
There is no second audio player or replay input.

A patch declares one stock game. The last successfully prepared owner wins
a game-wide conflict. Report the collision in stable order. Data-only
campaigns use one-based act numbers and resolve under their own played
zone only. Each act can override player sounds or address a Sprite Studio
enemy by ID and moment (action, hit or defeat). The level editor can use
these bindings with no Java code. Its preview lease lasts for the playtest.
A local choice takes precedence in its own act. Reusing a sprite ID in
another act or campaign must never pick up a neighbour's audio.

Reject unknown cues, ambiguous host scope, duplicate keys, invalid act
numbers, foreign IDs and undeclared effects. Read only bounded project
assets and validated pack entries. Use the existing one-shot duration,
decoded memory, gain, voice and rewind limits. A failed owner cannot hide
a previous good one. Keep decoding and file access out of the frame loop.

## Test order

1. Exercise a real packed fixture for each stock game, including CD. Reject
   hostile manifests, check competing owners and force a failed decode.
2. Observe the timeline for jumps and secondary rings. Keep an unbound
   request, a disabled pack and rewind as controls. Exercise the existing
   decoder, mixer and voice limits.
3. Bind different files to two acts and sprites, save, reopen, playtest,
   export, validate and remix. Check undo, removal and missing files.
4. Run the candidate contract and SDK checks, stock trace spots, main suite,
   structural guards and translation checks before delivery.
