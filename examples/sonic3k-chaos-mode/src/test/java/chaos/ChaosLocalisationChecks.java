package chaos;

import com.openggf.i18n.UiMessages;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModMessages;
import com.openggf.mods.mutators.MutatorOption;
import com.openggf.mods.mutators.OwnedMutator;
import com.openggf.mods.testing.ModTestKit;
import com.openggf.tools.modsdk.GgfModCli;

import javax.tools.ToolProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Verifies Sonic3K Chaos Mode packages its 19-locale catalog cleanly and translates all 27 mutator families live. */
public final class ChaosLocalisationChecks {
    private static final List<String> ALL_LOCALES = List.of(
            "ar", "bn", "de", "es", "es-419", "fr", "hi", "id", "it", "ja",
            "ko", "pl", "pt-BR", "pt-PT", "ru", "th", "ur", "zh-Hans", "zh-Hant");

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    /** Menus, sidegames and their results in all languages; the overlay's cards in one language of each kind of letters. */
    private static void everyLanguageFits(ModMessages messages) {
        for (String tag : ALL_LOCALES) {
            UiMessages.selectLanguage(tag);
            try {
                ChaosControllerChecks.menusAndSidegames(messages);
                for (String receipt : List.of("cancelled", "no_score", "pong_won", "pong 1 2", "snake 3 6", "stack 12 24",
                        "rhythm 22 30", "defence 5 10")) {
                    String text = ChaosSidegame.resultText(messages, ChaosSidegame.RESULT + receipt);
                    check(!text.contains(ChaosSidegame.RESULT) && !text.contains("{"), "Unworded result: " + text);
                    check(!text.equals(ChaosSidegame.resultText(null, ChaosSidegame.RESULT + receipt)), "English result: " + text);
                    check(ChaosUi.wrap(null, text, 288, 3, tag).size() <= 2, "Result needs three lines: " + text);
                }
                if (List.of("de", "ru", "ja", "ar", "hi", "th").contains(tag)) {
                    ChaosControllerChecks.fiveActiveEffects(messages);
                    ChaosControllerChecks.activationCard(messages, new int[] {320, 400}, new int[] {40});
                }
            } catch (AssertionError failure) {
                throw new AssertionError(tag + ": " + failure.getMessage(), failure);
            }
        }
    }

    public static void packagedCatalogTranslatesAll27MutatorFamiliesLive() throws Exception {
        Path work = Files.createTempDirectory("chaos-i18n-check");
        try {
            Path project = Files.isRegularFile(Path.of("src/main/resources/META-INF/openggf-mod.yaml"))
                    ? Path.of(".") : Path.of("examples/sonic3k-chaos-mode");
            Path classes = Files.createDirectory(work.resolve("classes"));
            List<String> args = new ArrayList<>(List.of("--release", "25", "-cp",
                    System.getProperty("java.class.path"), "-d", classes.toString()));
            try (Stream<Path> files = Files.walk(project.resolve("src/main/java"))) {
                files.filter(p -> p.toString().endsWith(".java")).sorted().forEach(p -> args.add(p.toString()));
            }
            check(ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)) == 0,
                    "Chaos Mode failed to compile");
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
                    "--out", repo.resolve("sonic3k-chaos-mode.jar").toString(), "--warnings", "error"},
                    System.out) == 0, "Chaos Mode failed to package");

            try (ModTestKit kit = ModTestKit.openTrusted(repo, work.resolve("saves"))) {
                ModDescriptor descriptor = kit.catalog().effective().orderedEnabled().getFirst();
                check(descriptor.findings().isEmpty(), "Findings: " + descriptor.findings());
                check(descriptor.messages().present(), "Missing catalog");
                check(ALL_LOCALES.equals(descriptor.messages().locales()),
                        "Locales mismatch: " + descriptor.messages().locales());
                check("Sonic3K Chaos Mode".equals(descriptor.displayName()), descriptor.displayName());

                var plan = kit.plan("sonic3k-chaos-mode");
                check(plan.mutators().size() == 27, "Expected 27 mutator families");

                UiMessages.selectLanguage("ja");
                check("Sonic3K カオスモード".equals(descriptor.displayName()), descriptor.displayName());
                for (OwnedMutator mutator : plan.mutators().values()) {
                    check(!mutator.definition().title().equals(mutator.title()),
                            "Untranslated mutator title in ja: " + mutator.definition().localId());
                    check(!mutator.definition().description().equals(mutator.description()),
                            "Untranslated mutator description in ja: " + mutator.definition().localId());
                    for (MutatorOption option : mutator.definition().options()) {
                        check(!option.label().equals(mutator.optionLabel(option.id())),
                                "Untranslated option label in ja: " + mutator.definition().localId() + "." + option.id());
                        if (option instanceof MutatorOption.Choice choice) {
                            for (String token : choice.tokens()) {
                                check(!mutator.choiceLabel(option.id(), token).isBlank(),
                                        "Blank choice label: " + mutator.definition().localId() + "." + option.id() + "." + token);
                            }
                        }
                    }
                }

                UiMessages.selectLanguage("es-419");
                check("Modo Caos de Sonic3K".equals(descriptor.displayName()), descriptor.displayName());
                everyLanguageFits(descriptor.messages());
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
