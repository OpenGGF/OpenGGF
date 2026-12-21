# Isolated mod sessions

Target `next` and the unpublished Mod API candidate. Preserve existing Java source and run the engine and a selected group of mods together. Treat local files, included examples, catalogue entries, their dependencies and data-only content alike. A whole group shares one disposable security principal. The OS, the installed worker image and the small host protocol are in the trusted computing base.

## Seven delivery gates

1. Start a fresh Linux process with private storage, bounded resources, read-only runtime, no host network, no display or audio server, no home or device access, and a fail-closed parent. Exercise containment and teardown.
2. Pass only selected cartridge bytes and package bytes. Run the normal game, rewind and GL pipeline on a worker-owned offscreen context. Exchange fixed-size video, bounded PCM and logical input. Keep save commits under host control, scoped to the precise content. Exercise a complete round trip with real packages and a user cartridge.
3. Apply the same duplex contract to restricted Windows and Android workers. Enforce application-container or isolated-UID restrictions before creator code. Keep executable imports out of Play distributions. Check platform capabilities, dependencies and release builds.
4. Build an independently sandboxed macOS worker. Exercise packaged systems on their respective OS. Leave unavailable transports closed.
5. Exercise malicious lengths, invalid sequences, corrupt archives, stalled workers, resource limits, shutdown, profile separation, capability denial and unprivileged platform startup. Review independently. Carry unverified platform claims forward explicitly.
6. Authenticate catalogue metadata, pin release and dependency bytes, stage outside auto-discovery and support trials without persistence, explicit installs, upgrades and rollback. Do not derive trust from an author name or a catalogue hash alone.
7. Allow only explicitly paired controller input between trusted hosts. Keep identities, peer addresses, raw network traffic and online results out of mod sessions. Mods that require direct network access stay offline.

## Responsibilities and verification

Use the repository queue for Maven, an isolated display or surfaceless EGL for rendering, the Android build and portability checks, and focused platform checks. A platform test requires its real OS. A build or mock alone cannot qualify it.

Credentials, user-selected files, display authorities and signing material stay with the host. The host never treats worker bytes as a path, class, URL, codec, log message, socket destination, save for another profile, or instruction to grant access. The user can stop the worker independently. A failure to start containment must never select in-process mod execution.

## Decisions and discarded approaches

* The [three-scene prototype](../validation/performance/2026-12-21-android-isolated-scenes.md) at `a95c8abda4` made startup scenes portable but still ran 19 example entrypoints in the player. Extending the drawing API would leave live callbacks, patches, registration and assets in the player. Move the whole engine into the worker and present a fixed raster instead. Keep the old results separate from the figures below.
* Do not treat a Java class loader, caller check, API allowlist, hash or signature as a sandbox. A hybrid archive can carry different implementations in JVM and DEX bytecode. Even an included mod gets the same process restrictions. Validation and packaging catch compatibility problems. The player takes its launch policy from the installation.
* Convert Java packages when publishing. The Android build runs the engine rewrites before D8. A strict one-to-one class count rejected legitimate compiler helpers for lambdas and private access. Check that every original class is present, assign generated names to their owner and check collisions. Preserve native records on API 34 and later. Refuse unsupported code on older devices.
* Grant the selected packages one game and one save domain. This preserves Java object identity, direct dependencies and synchronous callbacks. A group can affect its own progress. Run unrelated packages separately when they should not share a save or a cartridge. Changing the selected bytes, order or games starts a new profile. Carrying progress across that boundary requires an explicit copy.
* A controller service can share input without providing an arbitrary network channel. Time Attack retains solo bests in mod storage. Multiplayer services that take sockets, identities, chat, uploads or server addresses from game code remain unavailable in an isolated game.

## Local evidence on 21 December

The worktree started at `7e359afc18` on `next` and included the prototype at `a95c8abda4`. The following checks cover the replacement worker. The [qualification guide](../../../tools/mod-isolation/README.md) gives the commands and scope.

### Linux

On x86-64 CachyOS, [15 launcher tests](../../../tools/mod-isolation/linux/README.md#local-qualification) checked OS restrictions, resource limits and cleanup. A fresh Java fixture could neither read the player's temporary marker nor listen on loopback. Both operations worked in the player control. A normal session saved, a disposable trial left the save unchanged and a new normal session advanced it. This also passed with the three-package release layout.

All 24 packages in the all-mods build started in separate workers and returned a picture and a save acknowledgement without a cartridge. A second pass exercised four packages with one verified cartridge each. Each row is one visit with a fresh JVM on a Ryzen 9 9950X using Mesa llvmpipe. The first picture includes worker startup. After warm-up the probe took intervals between consumed pictures on the player clock. The transfer tail starts after the first read and ends after the last read of the same reply.

| Package and grant | Received frames | First picture | Median interval | p95 interval | Median transfer tail | p95 tail |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Mica and Talon, S2 | 901 | 1,957 ms | 16.84 ms | 17.88 ms | 53 µs | 99 µs |
| Boss Rush, S3&K | 181 | 1,877 ms | 16.84 ms | 17.86 ms | 54 µs | 89 µs |
| Time Attack, S1 | 151 | 1,906 ms | 16.84 ms | 17.88 ms | 51 µs | 84 µs |
| Hello Scene, S3&K | 301 | 2,060 ms | 16.86 ms | 17.95 ms | 67 µs | 188 µs |

The probe observed changing frames and non-silent PCM on all four visits. It sent Start, held movement and requested rewind in the longest visit. The paced game and the polling interval affect these results. The transfer tail excludes GPU readback, the first chunk and display. Establishing the incremental cost of a full game needs a matched local control. These short runs establish transport and startup behaviour only.

### Android

The Android packager converted all 24 desktop packages, retaining each original entry byte for byte. The example and release APKs passed build, lint and portability checks. The release APK had no isolated session service, dynamic DEX loader or internet permission. The example build keeps the worker, storage and signature provider. The instrumentation package alone contains the two imported-code fixtures and timing probe.
