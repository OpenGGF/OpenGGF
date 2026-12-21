# Quickstart: object or badnik

Read [setup and first build](../getting-started.md) first: Java 25, Maven, and matching absolute engine/SDK jars from one commit. Generate a complete starter with `ggfmod init /absolute/my-object --id my-object --kind object --package example.myobject`. Build with the jar properties shown there, edit source, and repeat the same package command.

The Mod API supports new objects and zones. Build against the current API and
declare `engineApiRange: ">=0.7.0 <0.8.0"`.

1. Run `ggfmod init <dir> --id <id> --kind object --package <java.package>`.
2. Extend the supported object/badnik base in the generated project and use injected
   `ObjectServices`; never fetch manager singletons from object code.
3. Register an owned local key from the mod entrypoint and reference it as
   `<mod-id>:<local-name>`.
4. Keep mutable gameplay state on instances/session services, implement the supported
   rewind recreate path, and bake art with `convert art`.
5. Build, run `ggfmod package`, then run `ggfmod validate` on the JAR. Fix every
   error and review any warning before testing your own build with `ggfmod run`
   or launching the packaged JAR in an isolated **Mods** session.

[`sample-mod-src`](../../../src/test/resources/mods/sample-mod-src/README.md) is the
maintained badnik+zone project. The [trust](../concepts/trust.md),
[identity](../concepts/id-semantics.md), and [finding catalog](../troubleshooting.md)
explain the validator boundary.
