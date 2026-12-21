# Executable-mod trust

Treat every package as untrusted, including data archives, executable mods, imported files, dependencies and packages shipped with OpenGGF. The ordinary player selects opaque bytes and starts a new restricted game process. An unavailable or failed restriction stops the launch. There is no option to run a downloaded mod in the player.

A session receives only the selected packages, chosen cartridge images, its own save snapshot, language and volume preferences, and logical game input. The worker parses archives and manifests, links and runs mod code, decodes content, renders and rewinds. The player accepts bounded pixels, PCM and an opaque save for the active profile. It never uses a worker message as a host path, URL, class name or command. Profiles are keyed by the actual hashes, order and approved games. **Try once** skips existing saves and all save commits.

Mods in the same session can see and change that session's data. Malicious code can spoil progress, display misleading prompts, use resources or crash its game. A worker shares an operating system with the player. Keep the system and game up to date. Use a separate trial when unsure, and do not grant games or progress to a mod that should not see them.

The game picture belongs to the selected mods. A mod can draw a convincing
login or system prompt. Never type a password, invitation, recovery code or
other secret into the game. Only switch on **Typing controls** for a game
that needs text. Leave the session before opening files or changing the
player's settings. Use **Esc**, controller Back or the player's pause button
to return to the trusted controls.

## Bundled mods

The build pins its own packages by ID, version, file name, length and digest in `META-INF/openggf/bundled-mods.json`. The player offers them under **Included**. The pins detect replaced packages. They grant no exemption from isolation. Earlier entries in `mods/modstate.json` do not approve execution in the player. A signed catalogue authenticates the source of a release. Its signature cannot establish that the code behaves safely.

## Development only

**`ggfmod run` and the native author qualification builds run with your own privileges.** Use them only for your own source and trusted test inputs. Setting `ggfmod.dev.modDir` in the ordinary player does not change it into an author tool. Never accept command-line instructions to bypass a package error.

The following checks concern authoring compatibility. On Android the loader verifies package identity for prelinked code, and checks DEX structure, class ownership and reserved names for supported sideloads inside the worker. A class name match cannot prove that two implementations behave alike.

`ggfmod package` always validates its staging jar before publication. The separate
`ggfmod validate` command prints sorted findings for an existing jar. The desktop worker independently validates the classes it loads.
Validation rejects reserved engine-package
classes, malformed/duplicate classes, unsupported static state, constructor service
access, missing rewind recreation/identity coverage, and invalid entrypoints. Direct
references to non-`@ModApi` engine internals are compatibility warnings: they may
break without an API migration promise.

Static gameplay state remains unsupported: keep it on instances or session services,
including state that an immutable record happens to contain. Literal compile-time
primitive/String constants are allowed. A bounded ASM check also recognizes simple
Java 25 enum constants with final primitive/String instance fields, compiler-generated
enum switch tables, and javac's synthetic assertion flag. Enum parameters must be literals, and constructors may only call
`Enum(String, int)` and directly assign those fields; helper calls, constant-specific
subclasses, implemented interfaces, arbitrary initialization, and mutable enum fields
are rejected. The generated backing array factory and cloning `values()` method are
checked too. Switch tables must reference enums validated in the same jar or trusted
JDK/public engine API enums, use the
compiler's literal ordinal assignments and `NoSuchFieldError` guards, and have no
additional methods or runtime writes. Assertion initialization must exactly read
the class or its nest host's assertion status and store its inverse; callbacks,
extra reads and changed branches are rejected. Flags or synthetic-looking names alone never
make a class eligible. Validation reads classfiles without defining or executing
creator classes. External enum metadata comes only from platform resources or
allowlisted engine API resources, with no fallback for a rejected creator enum;
it does not grant general static array, collection, or object state.

Runtime registration is transactional. A callback failure disables the owner for the
session and routes through the engine fault boundary without publishing a partial
registry. See the [finding catalog](../troubleshooting.md) for the checks to run
before distributing a package.
