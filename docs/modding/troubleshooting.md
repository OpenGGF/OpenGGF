# `ggfmod validate` finding catalog

`ggfmod validate <mod.jar>` prints sorted numbered findings and exits nonzero for
errors. Packaging invokes the same validator on its staging jar and refuses to
publish when errors are present;
`NON_API_ENGINE_REFERENCE` is a warning but means the referenced internal type has no
compatibility promise. The authoritative producers are
[`ModJarValidator`](../../src/main/java/com/openggf/tools/modsdk/ModJarValidator.java),
[`ModCatalogValidator`](../../src/main/java/com/openggf/mods/ModCatalogValidator.java),
[`ModValidator`](../../src/main/java/com/openggf/mods/validation/ModValidator.java),
and, for multi-mod eligibility,
[`EffectiveCatalogBuilder`](../../src/main/java/com/openggf/mods/EffectiveCatalogBuilder.java).

## Jar, manifest, dependency, and budget findings

The single-JAR CLI emits the direct JAR, manifest, API, anchor and pattern-budget
findings below. The normal player disables in-process discovery and the old
Trust and Apply flow for every package, including bundled mods, and keeps
creator-supplied findings inside the isolation boundary. `DUPLICATE_MOD_ID`,
`DISABLED`, `CODE_TRUST_REQUIRED`, `DESCRIPTOR_INVALID` and the `DEPENDENCY_*`
findings come from effective-catalogue checks in authoring, test or legacy
in-process paths when comparing multiple mods. The `REPOSITORY_*` findings come
from multi-JAR repository preflight, and the `BUNDLED_*` findings come from pin
checks on packages shipped with the engine build.

| Code | What to fix |
|---|---|
| `MOD_JAR_INVALID` | Rebuild a regular non-symlink jar with safe, unique, bounded entry names/content. |
| `JAR_SIZE_LIMIT` / `JAR_READ_FAILED` / `MALFORMED_JAR` | Reduce/rebuild the archive and verify it can be read completely. |
| `MANIFEST_MISSING` / `MANIFEST_INVALID` | Add strict `META-INF/openggf-mod.yaml`; remove unknown/duplicate/alternate fields. |
| `DUPLICATE_MOD_ID` | Give each discovered jar a unique manifest id. |
| `ENGINE_API_INCOMPATIBLE` | Compile against a supported API and correct `engineApiRange`. |
| `DISABLED` | Legacy in-process catalogue state. In the normal player, select the package in **Mods** to start an isolated session, or use `ggfmod run` for your own source build. |
| `CODE_TRUST_REQUIRED` | Legacy in-process catalogue state. The normal player runs every package in an isolated session with no trust prompt, and `ggfmod run` runs your own source build unsandboxed. |
| `DEPENDENCY_MISSING` / `DEPENDENCY_DISABLED` / `DEPENDENCY_BLOCKED` | Install/enable/fix the named dependency first. |
| `DEPENDENCY_VERSION_INCOMPATIBLE` / `DEPENDENCY_BASE_GAME_MISMATCH` | Align dependency version range and patch base game. |
| `DEPENDENCY_CYCLE` | Remove a cycle from manifest dependencies. |
| `DESCRIPTOR_INVALID` | Fix the underlying manifest/jar descriptor error reported with it. |
| `INSERT_AFTER_STOCK_ANCHOR_INVALID` | Use a supported stock progression anchor for the manifest base game. |
| `PATTERN_WINDOW_BUDGET_EXCEEDED` | Lower `patternWindows` or reduce the effective enabled-mod window total. |
| `REPOSITORY_JAR_LIMIT_EXCEEDED` / `REPOSITORY_VALIDATION_BYTES_EXCEEDED` / `REPOSITORY_PREFLIGHT_FAILED` | Reduce/fix the `mods/` repository before retrying. |
| `MOD_JAR_CHANGED` | Stop mutating the jar during validation; rebuild and validate an immutable artifact. |
| `BUNDLED_MANIFEST_INVALID` | The engine artifact's bundled-mod manifest is unreadable; reinstall OpenGGF. |
| `BUNDLED_MOD_MISSING` / `BUNDLED_MOD_INVALID` | A mod bundled with OpenGGF is absent or unreadable; reinstall OpenGGF with its `bundled/` folder. |
| `BUNDLED_MOD_HASH_MISMATCH` / `BUNDLED_MOD_IDENTITY_MISMATCH` | A bundled jar differs from the build manifest and was not loaded; reinstall OpenGGF rather than editing it. |
| `BUNDLED_MOD_ID_RESERVED` | Remove the `mods/` copy; the id belongs to a mod bundled with OpenGGF. |

## Asset, level, and audio findings

`AUDIO_OVERRIDE_CONFLICT` also requires an effective catalog with at least two owners;
the remaining rows can be produced while validating one packed jar.

| Code | What to fix |
|---|---|
| `UNKNOWN_ART_OVERRIDE_KEY` | Check the exact case-sensitive stock key with `ggfmod art-keys --game <baseGame>`; an unrequested key has no visible effect. |
| `ASSET_MISSING` / `ASSET_FORMAT_INVALID` | Include the declared baked asset and regenerate it with the matching converter. |
| `LEVEL_FORMAT_INVALID` | Re-export/reconvert the exact `ModLevelDefinition` v1 inventory and remove trailing/mismatched bytes. |
| `LEVEL_OWNER_MISMATCH` | Use object/track keys owned by the declaring manifest id. |
| `AUDIO_MANIFEST_MISSING` / `AUDIO_MANIFEST_INVALID` | Add/fix strict `audio/audio-manifest.yaml` and its declared entries. |
| `AUDIO_ASSET_MISSING` / `AUDIO_ASSET_INVALID` | Include a bounded WAV/Ogg with supported rate/channels/duration/PCM size. |
| `AUDIO_LOOP_INVALID` | Express loop points in decoded source frames and keep start/end within the asset. |
| `AUDIO_OVERRIDE_ID_INVALID` / `AUDIO_OVERRIDE_TRACK_MISSING` | Use a valid stock music id and an existing owned track. |
| `AUDIO_OVERRIDE_CONFLICT` | Resolve the intentional later-wins conflict or accept the reported effective owner. |
| `SFX_UNSUPPORTED_PHASE1` (older engines) | Use a matching current JVM build for patch-scene namespaced SFX; both patch scenes and standalone games can declare bounded one-shots. Base-game SFX override mapping remains unavailable. |
| `STANDALONE_AUDIO_OVERRIDE` | Remove base-game numeric music overrides from a standalone manifest. |

## Compiled-code and rewind findings

| Code | What to fix |
|---|---|
| `ENTRYPOINT_MISSING` / `ENTRYPOINT_CONTRACT` / `ENTRYPOINT_CONSTRUCTOR` | Declare a present public concrete `GgfMod` with a public no-arg constructor. |
| `DUPLICATE_CLASS` / `CLASS_ENTRY_NAME_MISMATCH` / `MALFORMED_CLASSFILE` | Rebuild unique valid class entries at paths matching their binary names. |
| `RESERVED_ENGINE_PACKAGE` | Move creator classes out of `com.openggf.*`. |
| `OBJECT_BASE_CONTRACT` | Extend a supported public mod object base rather than implementing internals directly. |
| `STATIC_STATE_UNSUPPORTED` | Keep gameplay state on instances/session services. Literal compile-time primitive/String constants, verified simple immutable Java enums, and javac's synthetic assertion flags/enum switch tables are supported; arbitrary class initialization, mutable enums and other static arrays/objects are not. See [executable-mod trust](concepts/trust.md). |
| `OBJECT_RECREATE_PATH_MISSING` | Implement the supported rewind recreation contract for every concrete mod object. |
| `FINAL_SCALAR_REWIND_GAP` | Make changing scalar state capturable/restorable instead of uncaptured final instance state. |
| `OBJECT_REFERENCE_REWIND_ID_MISSING` | Capture referenced objects by rewind identity and restore through the supported context. |
| `CONSTRUCTOR_SERVICES_ACCESS` | Move service access out of construction into lifecycle callbacks. |
| `NON_API_ENGINE_REFERENCE` | Prefer an `@ModApi` type; otherwise accept that this internal reference may break. |

## Related runtime/discovery findings

These use the same structured-finding vocabulary during worker session
preparation, registration, callbacks or authoring and legacy discovery paths.
The normal player shows only host-defined failure messages across the isolation
boundary, so inspect detailed findings with `ggfmod validate` or in your own
authoring tests.

| Code | What to fix |
|---|---|
| `MOD_REPOSITORY_INVALID` | Repair the repository root/entries before discovery. |
| `MOD_STATE_SAVE_FAILED` / `MOD_DISABLE_SAVE_FAILED` | Check mod-state directory permissions/ownership; do not replace paths concurrently. |
| `MOD_ART_ASSET_INVALID` / `MOD_LEVEL_ASSET_INVALID` | Fix the owner contribution's bounded path/container before registration. |
| `AUDIO_DEPENDENCY_FAILED` / `AUDIO_PREPARATION_FAILED` | Fix the upstream owner/asset; the stock fallback remains available. |
| `MOD_REGISTRATION_FAILED` / `MOD_CALLBACK_FAILED` | Fix the throwing owner callback; registration is discarded or the owner is disabled for the session. |
| `NATIVE_UNSUPPORTED` (older builds) | Older closed-world native packages rejected code mods. Current players run every mod in an isolated session with a matching [OS isolation runtime](../../tools/mod-isolation/README.md) and refuse on unqualified platforms. |
| `MOD_REGISTRATION_DISABLE_SAVE_FAILED` / `TRUST_REVOCATION_SAVE_FAILED` | Legacy in-process mod-state storage error after a failed registration or trust revocation. Check directory permissions if encountered in legacy or test paths. |
| `MOD_PATCH_METADATA_FAILED` / `MOD_PATCH_APPLY_FAILED` | Fix the patch owner's metadata/callback failure; the engine leaves that patch unapplied. |
| `MOD_DECLARED_CONFLICT` | Advisory author declaration between enabled mods. Read the participants/evidence; it does not block the combination. |
| `MOD_EXCLUSIVE_OVERLAP` | Advisory competing exclusive claim. The ordinary override policy still selects a winner. |
| `MOD_CONTRIBUTION_OVERLAP` / `MOD_AUDIO_OVERLAP` | Published contributions share a target; evidence names the winner and replaced owners. Change order or disable one if the replacement is unwanted. |
| `MOD_CALLBACK_INTERACTION_UNKNOWN` | The named owner failed while the listed relevant owners were prepared. Recovery isolates the failed owner/dependents; a causal mod combination has not been established. |
| `MOD_RUNTIME_OWNER_REJECTED` | A mandatory runtime requirement, such as immutable snapshot identity or dependency availability, failed before registration. Details name the requirement and affected content. |
| `MOD_CHARACTER_DISABLED_FALLBACK` / `MOD_CHARACTER_UNKNOWN_FALLBACK` | Re-enable/install the saved character owner or select an available character; launch used a stock fallback. |

Successful packaging prints warnings too. `--format json` emits versioned structured
findings with additive `guidance.documentation`, `guidance.nextAction`, and (only
when known) `guidance.supportedReplacement`. Original code, severity, location,
member and message remain unchanged. Guidance is advisory: it does not relax
validation, prove runtime safety, or invent a public replacement for an internal
symbol. Unknown codes link back to this catalog and ask for inspection in the
matching build. Text reports include the next action and documentation reference.

For validate/package JSON input and operational failures, inspect the error finding
(`CLI_INPUT_INVALID`, `COMMAND_FAILED`, or `VALIDATION_FAILED`); correct arguments,
paths or filesystem access before retrying. The command exits nonzero and emits
one JSON report. No successful artifact validation is implied by an operational
failure. See the [CLI report contract](ggfmod.md).

`--warnings allow` is the default; `--warnings error` makes warnings fail
CI and prevents publication when used with `package`. Errors always fail.

Run validation again after every change. A zero-finding result prints
`Validation passed: 0 findings`; packaging invokes the same validator automatically.
