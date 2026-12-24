package mutators;

import com.openggf.game.GameModule;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.mutators.MutatorOption;
import com.openggf.mods.mutators.MutatorSupportProfile;
import com.openggf.mods.mutators.OwnedMutator;
import com.openggf.mods.testing.ModTestKit;
import com.openggf.tools.modsdk.GgfModCli;

import javax.tools.ToolProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Verifies Mutator Lab packages its 19-locale catalog cleanly and translates all 18 mutators and support labels live. */
public final class MutatorsLocalisationChecks {
    private static final List<String> ALL_LOCALES = List.of(
            "ar", "bn", "de", "es", "es-419", "fr", "hi", "id", "it", "ja",
            "ko", "pl", "pt-BR", "pt-PT", "ru", "th", "ur", "zh-Hans", "zh-Hant");

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void packagedCatalogTranslatesAll18MutatorsAndSupportProfileLive() throws Exception {
        Path work = Files.createTempDirectory("mutators-i18n-check");
        try {
            Path project = Files.isRegularFile(Path.of("src/main/resources/META-INF/openggf-mod.yaml"))
                    ? Path.of(".") : Path.of("examples/example-mutators");
            Path classes = Files.createDirectory(work.resolve("classes"));
            List<String> args = new ArrayList<>(List.of("--release", "25", "-cp",
                    System.getProperty("java.class.path"), "-d", classes.toString()));
            try (Stream<Path> files = Files.walk(project.resolve("src/main/java"))) {
                files.filter(p -> p.toString().endsWith(".java")).sorted().forEach(p -> args.add(p.toString()));
            }
            check(ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)) == 0,
                    "Mutator Lab failed to compile");
            Path resources = project.resolve("src/main/resources");
            try (Stream<Path> files = Files.walk(resources)) {
                for (Path source : files.sorted().toList()) {
                    Path target = classes.resolve(resources.relativize(source).toString());
                    if (Files.isDirectory(source)) Files.createDirectories(target);
                    else Files.copy(source, target);
                }
            }
            Path repo = Files.createDirectory(work.resolve("repo"));
            check(GgfModCli.run(new String[] {"package", "--input", classes.toString(),
                    "--out", repo.resolve("example-mutators.jar").toString(), "--warnings", "error"},
                    System.out) == 0, "Mutator Lab failed to package");

            try (ModTestKit kit = ModTestKit.openTrusted(repo, work.resolve("saves"))) {
                ModDescriptor descriptor = kit.catalog().effective().orderedEnabled().getFirst();
                check(descriptor.findings().isEmpty(), "Findings: " + descriptor.findings());
                check(descriptor.messages().present(), "Missing catalog");
                check(ALL_LOCALES.equals(descriptor.messages().locales()),
                        "Locales mismatch: " + descriptor.messages().locales());
                check("Mutator Lab".equals(descriptor.displayName()), descriptor.displayName());

                var plan = kit.plan("example-mutators");
                check(plan.mutators().size() == 18, "Expected 18 mutators");

                var s2Patch = plan.explicitPatches().stream()
                        .filter(p -> p.baseGameId().equals("s2")).findFirst().orElseThrow();
                var patchContext = new com.openggf.game.patch.PatchContext(
                        rom -> { throw new java.io.IOException("No ROM read needed"); },
                        com.openggf.configuration.SonicConfigurationService.createStandalone());
                GameModule s2Module = s2Patch.apply(new Sonic2GameModule(), patchContext);
                MutatorSupportProfile support = s2Module.getGameService(MutatorSupportProfile.class);
                check(support != null, "Missing MutatorSupportProfile");
                check("Start Emerald Hill".equals(support.startLabel()), support.startLabel());
                check("Sonic 2 / Emerald Hill 1".equals(support.locationLabel(0, 0)), support.locationLabel(0, 0));

                for (String tag : List.of("de", "ja", "ar", "th", "ru", "zh-Hans")) {
                    UiMessages.selectLanguage(tag);
                    check(!"Mutator Lab".equals(descriptor.displayName()), "Untranslated mod.name in " + tag);
                    check(!"Start Emerald Hill".equals(support.startLabel()), "Untranslated startLabel in " + tag);
                    check(support.startLabel().contains("Emerald Hill"), "ROM zone name lost in " + tag);
                    check(!support.optionUnavailableReason("no-bonus-stages", "").contains("has no bonus stages"),
                            "Untranslated unavailable reason in " + tag);
                    for (OwnedMutator mutator : plan.mutators().values()) {
                        check(!mutator.definition().title().equals(mutator.title()),
                                "Untranslated title in " + tag + ": " + mutator.definition().localId());
                        check(!mutator.definition().description().equals(mutator.description()),
                                "Untranslated description in " + tag + ": " + mutator.definition().localId());
                        for (MutatorOption option : mutator.definition().options()) {
                            check(!option.help().equals(mutator.optionHelp(option.id())),
                                    "Untranslated help in " + tag + ": " + mutator.definition().localId() + "." + option.id());
                        }
                    }
                }

                UiMessages.selectLanguage("es-419");
                check("Laboratorio de Mutadores".equals(descriptor.displayName()), descriptor.displayName());
                OwnedMutator noPowerups = plan.mutators().get("example-mutators:no-powerups");
                check(noPowerups != null, "Missing no-powerups");
                check("Tenis de velocidad".equals(noPowerups.optionLabel("speed_shoes")),
                        "es-419 delta mismatch: " + noPowerups.optionLabel("speed_shoes"));

                check(kit.findings().isEmpty(), "Runtime findings: " + kit.findings());
                check(kit.disabledOwners().isEmpty(), "Disabled owners: " + kit.disabledOwners());
            } finally {
                UiMessages.selectLanguage("en");
            }
        } finally {
            try (Stream<Path> walk = Files.walk(work)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (Exception ignored) { }
                });
            }
        }
    }
}
