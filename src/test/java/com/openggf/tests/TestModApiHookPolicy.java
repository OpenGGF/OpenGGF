package com.openggf.tests;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class TestModApiHookPolicy {
    private static final Path HOOK = Path.of(".githooks/validate-policy.sh").toAbsolutePath();
    private static final String API = "src/main/java/com/openggf/mods/Example Api.java";
    private static final String PIN = "src/test/resources/mods/mod-api-signatures-0.7.txt";
    private static final String CLASS_API = "src/main/java/com/openggf/mods/ExampleClass.java";
    private static final String DESCRIPTOR = "mod-api-release-policy.properties";
    private static final String MESSAGE = """
            test: fixture

            Changelog: n/a
            Guide: n/a
            Known-Discrepancies: n/a
            S3K-Known-Discrepancies: n/a
            Agent-Docs: n/a
            Configuration-Docs: n/a
            Skills: n/a
            """;

    @TempDir Path temp;

    @Test void annotatedSurfaceAndCandidatePinMustChangeTogether() throws Exception {
        Path repo = fixture();
        write(repo, API, "@ModApi public interface Example { void added(); }\n");
        git(repo, "add", API);
        assertStagedFails(repo);
        write(repo, PIN, "changed\n");
        git(repo, "add", PIN);
        assertStagedPasses(repo);
    }

    @Test void annotatedClassBodyAndCommentEditsNeedNoPinChange() throws Exception {
        Path repo = fixtureWithAnnotatedClass();
        write(repo, CLASS_API, "import com.openggf.game.ModApi;\n/** Changed documentation. */\n@ModApi\npublic class ExampleClass {\n    public int value(int input) {\n        // a different body\n        return input * 2;\n    }\n    private void helper() { value(3); }\n}\n");
        git(repo, "add", CLASS_API);
        assertStagedPasses(repo);
    }

    @Test void internalNestedClassAdditionAndRemovalNeedNoPinChange() throws Exception {
        Path repo = fixtureWithAnnotatedClass();
        String baseline = Files.readString(repo.resolve(CLASS_API));
        String internalTypes = """
                    private static final class PrivateHelper {
                        public int value() { return 1; }
                        public static class InvisibleExport { }
                    }
                    private static class InlineHelper { public void internal() { } }
                    private static final class MultiLineHelper
                            implements Runnable {
                        public void run() { String braces = "{ }"; }
                        private static class Deeper { }
                    }
                    static final class PackageHelper
                            implements Runnable {
                        public void run() { String braces = "{ }"; }
                        public static class PackageExport { }
                    }
                    interface PackageContract { void run(); }
                """;
        write(repo, CLASS_API, baseline.replace("    public int value", internalTypes + "    public int value"));
        git(repo, "add", CLASS_API);
        assertStagedPasses(repo);
        commit(repo);
        write(repo, CLASS_API, baseline);
        git(repo, "add", CLASS_API);
        assertStagedPasses(repo);
    }

    @Test void implicitlyPublicTypesInsideVisibleInterfacesStillRequireThePin() throws Exception {
        Path repo = fixtureWithClassMembers("public interface Contract { void run(); }\n");
        write(repo, CLASS_API, annotatedClass("public interface Contract { void run(); class Added { } }\n"));
        git(repo, "add", CLASS_API);
        assertStagedFails(repo);
    }

    @Test void removingAnnotatedPrivateFieldsNeedsNoSignaturePinChange() throws Exception {
        Path repo = fixtureWithClassMembers("""
                    @SuppressWarnings("unused")
                    private final Object rom = null;
                    @Deprecated private int sameLine;
                """);
        write(repo, CLASS_API, annotatedClass(""));
        git(repo, "add", CLASS_API);
        assertStagedPasses(repo);
    }

    @Test void exportedNestedTypesAndNewPublicMethodsRequireThePin() throws Exception {
        Path repo = fixtureWithAnnotatedClass();
        String baseline = Files.readString(repo.resolve(CLASS_API));
        for (String declaration : List.of(
                "public class Exported { }",
                "public static class Exported { }",
                "protected static class Exported { }",
                "public interface Exported { void run(); }",
                "protected interface Exported { void run(); }",
                "public record Exported(int value) { }",
                "public enum Exported { VALUE }",
                "public @interface Exported { }",
                "public void added() { }")) {
            write(repo, CLASS_API, baseline.substring(0, baseline.lastIndexOf('}'))
                    + "    " + declaration + "\n}\n");
            git(repo, "add", CLASS_API);
            assertStagedFails(repo);
        }
    }

    @Test void privateRecordHeadersAndTheirPublicMembersNeedNoSignaturePinChange() throws Exception {
        Path repo = fixtureWithClassMembers("""
                    @SuppressWarnings("unused")
                    private record Source(
                            Object rom,
                            String name) implements java.io.Serializable {
                        public Source { if (name == null) { throw new IllegalArgumentException("}"); } }
                        public Object value() { return rom; }
                        public record Nested(int value) {}
                    } public int visible() { return 1; }
                """);
        write(repo, CLASS_API, annotatedClass("""
                    private record Source(
                            String rom,
                            long generation,
                            String name) {
                        public Source { if (generation < 0) throw new IllegalArgumentException("{ // /*"); }
                        public String value(int ignored) { return rom; }
                        public record Nested(long value) {}
                    } public int visible() { return 2; }
                """));
        git(repo, "add", CLASS_API);
        assertStagedPasses(repo);
    }

    @Test void annotationsOnPrivateConstructorsAndMethodsStayWithTheirDeclarations() throws Exception {
        Path repo = fixtureWithClassMembers("""
                    @SuppressWarnings(
                            "unused")
                    private ExampleClass(Object source) { String braces = "{ } // /*"; }
                    @Deprecated private void helper(
                            Object source) { }
                    public int visible() { return 1; }
                """);
        write(repo, CLASS_API, annotatedClass("""
                    private ExampleClass(String source) { String braces = "}"; }
                    @SuppressWarnings("unused") private void helper(String source, int count) { }
                    public int visible() { return 1; }
                """));
        git(repo, "add", CLASS_API);
        assertStagedPasses(repo);
    }

    @Test void promotingPrivateNestedRecordsStillRequiresTheSignaturePin() throws Exception {
        Path repo = fixtureWithClassMembers("private record Source(\n    Object rom) {}\n");
        write(repo, CLASS_API, annotatedClass("public record Source(\n    Object rom) {}\n"));
        git(repo, "add", CLASS_API);
        assertStagedFails(repo);
        write(repo, PIN, "newly exposed Source record\n");
        git(repo, "add", PIN);
        assertStagedPasses(repo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"public", "protected"})
    void visibleNestedRecordHeadersAndComponentsStillRequireTheSignaturePin(String visibility) throws Exception {
        Path repo = fixtureWithClassMembers(visibility + " record Source(\n    Object rom) {}\n");
        write(repo, CLASS_API, annotatedClass(visibility
                + " record Source(\n    String rom,\n    long generation) implements java.io.Serializable {}\n"));
        git(repo, "add", CLASS_API);
        assertStagedFails(repo);
        write(repo, PIN, "changed exposed Source components and interfaces\n");
        git(repo, "add", PIN);
        assertStagedPasses(repo);
    }

    @Test void sameLineVisibleMembersAfterPrivateTypesStillRequireTheSignaturePin() throws Exception {
        String privateType = "private record Source(Object rom) { public String ignored() { return \"} // /*\"; } } ";
        Path repo = fixtureWithClassMembers(privateType + "public int visible() { return 1; }\n");
        write(repo, CLASS_API, annotatedClass(privateType + "public long visible() { return 1; }\n"));
        git(repo, "add", CLASS_API);
        assertStagedFails(repo);
    }

    @Test void annotationsOnVisibleDeclarationsStillRequireTheSignaturePin() throws Exception {
        Path repo = fixtureWithClassMembers("@SuppressWarnings(\"private record Hidden { } // /*\") public int visible() { return 1; }\n");
        write(repo, CLASS_API, annotatedClass("public int visible() { return 1; }\n"));
        git(repo, "add", CLASS_API);
        assertStagedFails(repo);
    }

    @Test void recordCompactConstructorBodyEditsNeedNoSignaturePinChange() throws Exception {
        Path repo = fixtureWithAnnotatedRecord();
        write(repo, CLASS_API, "@ModApi\npublic record ExampleClass(int value) {\n"
                + "    public ExampleClass {\n"
                + "        if (value < -32768) { throw new IllegalArgumentException(\"bad { word }\"); }\n"
                + "    }\n}\n");
        git(repo,"add",CLASS_API);
        assertStagedPasses(repo);
    }

    @Test void recordComponentChangesStillRequireTheSignaturePin() throws Exception {
        Path repo = fixtureWithAnnotatedRecord();
        write(repo, CLASS_API, "@ModApi\npublic record ExampleClass(long value) {\n"
                + "    public ExampleClass {\n"
                + "        if (value < 0) throw new IllegalArgumentException();\n"
                + "    }\n}\n");
        git(repo,"add",CLASS_API); assertStagedFails(repo);
        write(repo,PIN,"updated component signature\n");
        git(repo,"add",PIN); assertStagedPasses(repo);
    }

    @Test void annotatedClassPublicSignatureEditsStillRequireThePin() throws Exception {
        Path repo = fixtureWithAnnotatedClass();
        write(repo, CLASS_API, "import com.openggf.game.ModApi;\n/** Example. */\n@ModApi\npublic class ExampleClass {\n    public int value(int input,\n    int extra) {\n        return input;\n    }\n}\n");
        git(repo, "add", CLASS_API);
        assertStagedFails(repo);
        write(repo, PIN, "changed for the new parameter\n");
        git(repo, "add", PIN);
        assertStagedPasses(repo);
    }

    @Test void qualifiedAnnotationSurfaceEditsRequireAndAcceptThePin() throws Exception {
        Path repo = fixture();
        write(repo, CLASS_API, "/** Example. */\n@com.openggf.game.ModApi\npublic class ExampleClass {\n    public int value(int input) {\n        return input;\n    }\n    public int removed() {\n        return 0;\n    }\n}\n");
        write(repo, PIN, "baseline with qualified class\n");
        git(repo, "add", ".");
        commit(repo);
        write(repo, CLASS_API, "/** Example. */\n@com.openggf.game.ModApi\npublic class ExampleClass {\n    public int value(int input) {\n        return input;\n    }\n}\n");
        git(repo, "add", CLASS_API);
        assertStagedFails(repo);
        write(repo, PIN, "changed for the removed method\n");
        git(repo, "add", PIN);
        assertStagedPasses(repo);
    }

    @Test void annotatedClassNewProtectedMemberRequiresThePin() throws Exception {
        Path repo = fixtureWithAnnotatedClass();
        write(repo, CLASS_API, "import com.openggf.game.ModApi;\n/** Example. */\n@ModApi\npublic class ExampleClass {\n    public int value(int input) {\n        return input;\n    }\n    protected void added() { }\n}\n");
        git(repo, "add", CLASS_API);
        assertStagedFails(repo);
    }

    @Test void annotatedInterfaceMemberEditsStillRequireThePin() throws Exception {
        Path repo = fixture();
        write(repo, API, "@ModApi public interface Example {\n    void implicitlyPublic();\n}\n");
        git(repo, "add", API);
        assertStagedFails(repo);
    }

    @ParameterizedTest
    @CsvSource(value = {"A|A, B", "A, B|A", "A|RENAMED", "A,|A, B,", "A;|A, B;"}, delimiter = '|')
    void enumConstantEditsRequireAndAcceptTheSignaturePin(String before, String after) throws Exception {
        Path repo = fixture();
        write(repo, API, "@ModApi public enum Example { " + before + " }\n");
        write(repo, PIN, "baseline enum constants\n");
        git(repo, "add", API, PIN);
        commit(repo);

        write(repo, API, "@ModApi public enum Example { " + after + " }\n");
        git(repo, "add", API);
        assertStagedFails(repo);
        write(repo, PIN, "updated enum constants\n");
        git(repo, "add", PIN);
        assertStagedPasses(repo);
    }

    @Test void privateEnumConstantEditsNeedNoSignaturePinChange() throws Exception {
        Path repo = fixtureWithClassMembers("private enum Hidden { A }\n");
        write(repo, CLASS_API, annotatedClass("private enum Hidden { A, B }\n"));
        git(repo, "add", CLASS_API);
        assertStagedPasses(repo);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "String[] value() default {\"old\"};|String[] value() default {\"new\"};",
            "int[] value() default {};|int[] value() default {1, 2};",
            "String value() default \"old\";|String value() default \"new\";"
    }, delimiter = '|')
    void annotationElementDefaultEditsRequireAndAcceptTheSignaturePin(String before, String after) throws Exception {
        Path repo = fixture();
        write(repo, API, "@ModApi public @interface Example { " + before + " }\n");
        write(repo, PIN, "baseline annotation default\n");
        git(repo, "add", API, PIN);
        commit(repo);

        write(repo, API, "@ModApi public @interface Example { " + after + " }\n");
        git(repo, "add", API);
        assertStagedFails(repo);
        write(repo, PIN, "updated annotation default\n");
        git(repo, "add", PIN);
        assertStagedPasses(repo);
    }

    @Test void defaultInterfaceMethodBodyEditsNeedNoSignaturePinChange() throws Exception {
        Path repo = fixture();
        write(repo, API, "@ModApi public interface Example { default String value() { return \"old\"; } }\n");
        write(repo, PIN, "baseline interface default method\n");
        git(repo, "add", API, PIN);
        commit(repo);
        write(repo, API, "@ModApi public interface Example { default String value() { return \"new\"; } }\n");
        git(repo, "add", API);
        assertStagedPasses(repo);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "String[] value() default {\"old\"};|String[] value() default {\"new\"};",
            "int[] value() default {};|int[] value() default {1, 2};"
    }, delimiter = '|')
    void primaryRecordAnnotationArrayDefaultsRequireAndAcceptTheSignaturePin(String before, String after) throws Exception {
        Path repo = fixtureWithAnnotatedRecord();
        String prefix = "@ModApi public record ExampleClass(int value) { public @interface Contract { ";
        String suffix = " } }\n";
        write(repo, CLASS_API, prefix + before + suffix);
        write(repo, PIN, "baseline record annotation default\n");
        git(repo, "add", CLASS_API, PIN);
        commit(repo);

        write(repo, CLASS_API, prefix + after + suffix);
        git(repo, "add", CLASS_API);
        assertStagedFails(repo);
        write(repo, PIN, "updated record annotation default\n");
        git(repo, "add", PIN);
        assertStagedPasses(repo);
    }

    @Test void primaryRecordDefaultInterfaceMethodBodyEditsNeedNoSignaturePinChange() throws Exception {
        Path repo = fixtureWithAnnotatedRecord();
        String before = "@ModApi public record ExampleClass(int value) { "
                + "public interface Nested { @SuppressWarnings(\"unused\") default String text() { return \"old\"; } } }\n";
        write(repo, CLASS_API, before);
        write(repo, PIN, "baseline record interface default method\n");
        git(repo, "add", CLASS_API, PIN);
        commit(repo);

        write(repo, CLASS_API, before.replace("\"old\"", "\"new { //\""));
        git(repo, "add", CLASS_API);
        assertStagedPasses(repo);
    }

    @Test void primaryRecordPrivateArrayInitializersAndExecutableBodiesNeedNoSignaturePinChange() throws Exception {
        Path repo = fixtureWithAnnotatedRecord();
        write(repo, CLASS_API, """
                @ModApi public record ExampleClass(int value) {
                    private static int[] extra = {1, 2};
                    public ExampleClass { if (value < -1) throw new IllegalArgumentException("new { }"); }
                    private static class Hidden { public int changed() { return extra[0]; } }
                }
                """);
        git(repo, "add", CLASS_API);
        assertStagedPasses(repo);
    }

    @Test void privateAnnotationArrayDefaultsNeedNoSignaturePinChange() throws Exception {
        Path repo = fixtureWithClassMembers("private @interface Hidden { String[] value() default {\"old\"}; }\n");
        write(repo, CLASS_API, annotatedClass("private @interface Hidden { String[] value() default {\"new\"}; }\n"));
        git(repo, "add", CLASS_API);
        assertStagedPasses(repo);
    }

    @Test void candidatePinContentCannotChangeByItself() throws Exception {
        Path repo = fixture();
        write(repo, PIN, "changed\n");
        git(repo, "add", PIN);
        assertStagedFails(repo);
    }

    @Test void deletingAnnotatedDeclarationIsDetected() throws Exception {
        Path repo = fixture();
        git(repo, "rm", API);
        assertStagedFails(repo);
        write(repo, PIN, "changed after deletion\n");
        git(repo, "add", PIN);
        assertStagedPasses(repo);
    }

    @Test void pinRenameRequiresDescriptorAndCurrentRequiresBothCompanions() throws Exception {
        Path repo = fixture();
        git(repo, "mv", PIN, "src/test/resources/mods/mod-api-signatures-0.7.0.txt");
        assertStagedFails(repo);
        write(repo, DESCRIPTOR, descriptor("published", "0.7.0"));
        git(repo, "add", DESCRIPTOR);
        assertStagedPasses(repo);

        git(repo, "reset", "--hard", "HEAD");
        write(repo, "src/main/java/com/openggf/mods/ModApiVersion.java", "class ModApiVersion {\n    static final String CURRENT = \"0.7.1\"; }\n");
        git(repo, "add", ".");
        assertStagedFails(repo);
    }

    @Test void ciPushAppliesSamePerCommitCoupling() throws Exception {
        Path repo = fixture();
        String base = gitText(repo, "rev-parse", "HEAD").trim();
        write(repo, API, "@ModApi public interface Example { void ciAdded(); }\n");
        git(repo, "add", API);
        commit(repo);
        String head = gitText(repo, "rev-parse", "HEAD").trim();
        assertHookFails(repo, "ci-push", base, head, "next");
    }

    @Test void ciPrAppliesSamePerCommitCoupling() throws Exception {
        Path repo = fixture();
        String base = gitText(repo, "rev-parse", "HEAD").trim();
        write(repo, API, "@ModApi public interface Example { void prAdded(); }\n");
        git(repo, "add", API);
        commit(repo);
        String head = gitText(repo, "rev-parse", "HEAD").trim();
        assertHookFails(repo, "ci-pr", base, head, "next", "feature/test");
    }

    @Test void currentTransitionPassesWithDescriptorAndNormalizedCandidateRename() throws Exception {
        Path repo = fixture();
        write(repo, API, "@ModApi public interface Example { void nextLine(); }\n");
        write(repo, "src/main/java/com/openggf/mods/ModApiVersion.java",
                "class ModApiVersion {\n    static final String CURRENT = \"0.8.0\"; }\n");
        write(repo, DESCRIPTOR, descriptorForCurrent("0.8", "0.8.0"));
        git(repo, "mv", PIN, "src/test/resources/mods/mod-api-signatures-0.8.txt");
        git(repo, "add", DESCRIPTOR, API, "src/main/java/com/openggf/mods/ModApiVersion.java");
        assertStagedPasses(repo);
    }

    @Test void firstPublicationRequiresNewFullVersionPinAndProtectsItAfterRollover() throws Exception {
        Path repo = fixture();
        String version = "src/main/java/com/openggf/mods/ModApiVersion.java";
        String topology = "schemaVersion=1\nmasterLine=0.8\ndevelopLine=0.9\nnextLine=0.10\n";
        String publishedPin = "src/test/resources/mods/mod-api-signatures-0.8.0.txt";
        write(repo, DESCRIPTOR, topology + "targetBranch=master\ncurrentApi=0.8.0\n"
                + "currentStatus=published\npublishedBaselines=0.8.0\n");
        write(repo, version, "class ModApiVersion {\n    static final String CURRENT = \"0.8.0\"; }\n");
        git(repo, "add", DESCRIPTOR, version);
        assertStagedFails(repo);
        git(repo, "mv", PIN, publishedPin);
        assertStagedPasses(repo);
        commit(repo);

        String nextPin = "src/test/resources/mods/mod-api-signatures-0.9.txt";
        write(repo, DESCRIPTOR, topology + "targetBranch=develop\ncurrentApi=0.9.0\n"
                + "currentStatus=candidate\npublishedBaselines=0.8.0\n");
        write(repo, version, "class ModApiVersion {\n    static final String CURRENT = \"0.9.0\"; }\n");
        write(repo, nextPin, Files.readString(repo.resolve(publishedPin)));
        git(repo, "add", DESCRIPTOR, version, nextPin);
        assertStagedPasses(repo);
        commit(repo);

        write(repo, API, "@ModApi public interface Example { void additive(); }\n");
        write(repo, nextPin, "baseline with additive method\n");
        git(repo, "add", API, nextPin);
        assertStagedPasses(repo);
        write(repo, publishedPin, "rewritten baseline\n");
        git(repo, "add", publishedPin);
        assertStagedFails(repo);
        git(repo, "restore", "--staged", "--worktree", publishedPin);

        git(repo, "rm", publishedPin);
        write(repo, DESCRIPTOR, topology + "targetBranch=develop\ncurrentApi=0.9.0\n"
                + "currentStatus=candidate\npublishedBaselines=\n");
        git(repo, "add", DESCRIPTOR);
        assertStagedFails(repo);
    }

    @Test void developOnTheReleasedLineCannotChangeThePublishedApi() throws Exception {
        Path repo = fixture();
        String version = "src/main/java/com/openggf/mods/ModApiVersion.java";
        String publishedPin = "src/test/resources/mods/mod-api-signatures-0.8.0.txt";
        String published = "currentApi=0.8.0\ncurrentStatus=published\npublishedBaselines=0.8.0\n";
        write(repo, DESCRIPTOR, "schemaVersion=1\ntargetBranch=master\nmasterLine=0.8\ndevelopLine=0.9\nnextLine=0.10\n"
                + published);
        write(repo, version, "class ModApiVersion {\n    static final String CURRENT = \"0.8.0\"; }\n");
        git(repo, "mv", PIN, publishedPin);
        git(repo, "add", DESCRIPTOR, version);
        commit(repo);
        write(repo, DESCRIPTOR, "schemaVersion=1\ntargetBranch=develop\nmasterLine=0.8\ndevelopLine=0.8\nnextLine=0.9\n"
                + published);
        git(repo, "add", DESCRIPTOR);
        assertStagedPasses(repo);
        commit(repo);

        write(repo, API, "@ModApi public interface Example { void added(); }\n");
        git(repo, "add", API);
        assertStagedFails(repo);
        String candidatePin = "src/test/resources/mods/mod-api-signatures-0.8.txt";
        write(repo, candidatePin, "baseline with the addition\n");
        git(repo, "add", candidatePin);
        assertStagedFails(repo);
        git(repo, "rm", "--cached", candidatePin);
        write(repo, publishedPin, "baseline with the addition\n");
        git(repo, "add", publishedPin);
        assertStagedFails(repo);
    }

    @Test void ciPrAcceptsValidApiAndCandidatePair() throws Exception {
        Path repo = fixture();
        String base = gitText(repo, "rev-parse", "HEAD").trim();
        write(repo, API, "@ModApi public interface Example { void paired(); }\n");
        write(repo, PIN, "paired signature\n");
        git(repo, "add", API, PIN);
        commit(repo);
        String head = gitText(repo, "rev-parse", "HEAD").trim();
        for (int result : runHooks(repo, "ci-pr", base, head, "next", "feature/test")) assertEquals(0, result);
    }

    @Test void structuralPinAdditionAndDeletionRequireDescriptorTransition() throws Exception {
        Path repo = fixture();
        write(repo, "src/test/resources/mods/mod-api-signatures-9.9.9.txt", "unexpected\n");
        git(repo, "add", ".");
        assertStagedFails(repo);
        git(repo, "reset", "--hard", "HEAD");
        git(repo, "rm", PIN);
        assertStagedFails(repo);
    }

    @Test void publishedFullVersionPinIsImmutableEvenWithApiDelta() throws Exception {
        Path repo = fixture();
        git(repo, "mv", PIN, "src/test/resources/mods/mod-api-signatures-0.7.0.txt");
        write(repo, DESCRIPTOR, descriptor("published", "0.7.0"));
        git(repo, "add", ".");
        commit(repo);
        write(repo, API, "@ModApi public interface Example { void forbidden(); }\n");
        write(repo, "src/test/resources/mods/mod-api-signatures-0.7.0.txt", "changed\n");
        git(repo, "add", ".");
        assertStagedFails(repo);
    }

    @Test void descriptorEditWithUnchangedNormalizedPinMapIsAllowed() throws Exception {
        Path repo = fixture();
        write(repo, DESCRIPTOR, descriptor("candidate", "") + "policyNote=clarified\n");
        git(repo, "add", DESCRIPTOR);
        assertStagedPasses(repo);
    }

    @Test void ordinaryCandidateRewriteMustNotEditDescriptor() throws Exception {
        Path repo = fixture();
        write(repo, API, "@ModApi public interface Example { void ordinary(); }\n");
        write(repo, PIN, "regenerated\n");
        write(repo, DESCRIPTOR, descriptor("candidate", "") + "policyNote=unrelated\n");
        git(repo, "add", ".");
        assertStagedFails(repo);
    }

    @Test void descriptorBootstrapAllowsPreexistingNormalizedCandidateAndToolingMentions() throws Exception {
        Path repo = temp.resolve("bootstrap repo");
        Files.createDirectories(repo);
        git(repo, "init", "-b", "feature/test");
        git(repo, "config", "user.email", "test@example.invalid");
        git(repo, "config", "user.name", "Test");
        write(repo, PIN, "baseline\n");
        write(repo, "src/main/java/com/openggf/mods/ModApiVersion.java", """
                class ModApiVersion {
                    static final String CURRENT = "0.7.0";
                    static final String DIAGNOSTIC = "before";
                }
                """);
        write(repo, "src/main/java/com/openggf/mods/ModApiSignatureSurface.java", """
                /** Tooling that scans the text @ModApi without declaring an API. */
                class ModApiSignatureSurface { String marker = "@ModApi"; }
                """);
        git(repo, "add", ".");
        commit(repo);

        write(repo, DESCRIPTOR, descriptor("candidate", ""));
        write(repo, "src/main/java/com/openggf/mods/ModApiVersion.java", """
                class ModApiVersion {
                    static final String CURRENT = "0.7.0";
                    static final String DIAGNOSTIC = "after";
                }
                """);
        write(repo, "src/main/java/com/openggf/mods/ModApiSignatureSurface.java", """
                /** Tooling that scans literal @ModApi annotation names. */
                class ModApiSignatureSurface { String marker = "mentions @ModApi only"; }
                """);
        git(repo, "add", ".");
        assertStagedPasses(repo);
    }

    @Test void toolingAndJavadocMentionsAreNotApiSurfaceDeltas() throws Exception {
        Path repo = fixture();
        String tooling = "src/main/java/com/openggf/mods/ModApiSignatureSurface.java";
        write(repo, tooling, "/** Mentions @ModApi in documentation. */\nclass ModApiSignatureSurface { String text = \"@ModApi\"; }\n");
        git(repo, "add", tooling);
        commit(repo);
        write(repo, tooling, "/** Changed tooling mention of @ModApi. */\nclass ModApiSignatureSurface { String text = \"scan @ModApi\"; }\n");
        git(repo, "add", tooling);
        assertStagedPasses(repo);
    }

    private Path fixtureWithAnnotatedRecord() throws Exception {
        Path repo = prepareFixture();
        write(repo,CLASS_API,"@ModApi\npublic record ExampleClass(int value) {\n"
                + "    public ExampleClass {\n"
                + "        if (value < 0) throw new IllegalArgumentException();\n"
                + "    }\n}\n");
        write(repo,PIN,"baseline with record\n"); git(repo,"add","."); commit(repo); return repo;
    }

    private Path fixtureWithAnnotatedClass() throws Exception {
        Path repo = prepareFixture();
        write(repo, CLASS_API, "import com.openggf.game.ModApi;\n/** Example. */\n@ModApi\npublic class ExampleClass {\n    public int value(int input) {\n        return input;\n    }\n}\n");
        write(repo, PIN, "baseline with class\n");
        git(repo, "add", ".");
        commit(repo);
        return repo;
    }

    private Path fixtureWithClassMembers(String members) throws Exception {
        Path repo = prepareFixture();
        write(repo, CLASS_API, annotatedClass(members));
        write(repo, PIN, "baseline with class members\n");
        git(repo, "add", ".");
        commit(repo);
        return repo;
    }

    private static String annotatedClass(String members) {
        return "@ModApi\npublic class ExampleClass {\n" + members + "}\n";
    }

    private Path fixture() throws Exception {
        Path repo = prepareFixture();
        git(repo, "add", ".");
        commit(repo);
        return repo;
    }

    private Path prepareFixture() throws Exception {
        // Specialized fixtures add their initial API declarations before the
        // first commit, avoiding an unused intermediate baseline tree.
        Path repo = temp.resolve("repo");
        Files.createDirectories(repo);
        git(repo, "init", "-b", "feature/test");
        git(repo, "config", "user.email", "test@example.invalid");
        git(repo, "config", "user.name", "Test");
        write(repo, DESCRIPTOR, descriptor("candidate", ""));
        write(repo, API, "@ModApi public interface Example { }\n");
        write(repo, "src/main/java/com/openggf/mods/ModApiVersion.java", "class ModApiVersion {\n    static final String CURRENT = \"0.7.0\"; }\n");
        write(repo, PIN, "baseline\n");
        return repo;
    }

    private static String descriptor(String status, String published) {
        return "schemaVersion=1\ntargetBranch=next\nmasterLine=0.5\ndevelopLine=0.6\nnextLine=0.7\ncurrentApi=0.7.0\ncurrentStatus=" + status + "\npublishedBaselines=" + published + "\n";
    }

    private static String descriptorForCurrent(String nextLine, String currentApi) {
        return "schemaVersion=1\ntargetBranch=next\nmasterLine=0.5\ndevelopLine=0.6\nnextLine=" + nextLine
                + "\ncurrentApi=" + currentApi + "\ncurrentStatus=candidate\npublishedBaselines=\n";
    }

    private void assertStagedPasses(Path repo) throws Exception {
        for (int result : staged(repo)) assertEquals(0, result);
    }

    private void assertStagedFails(Path repo) throws Exception {
        for (int result : staged(repo)) assertNotEquals(0, result);
    }

    private List<Integer> staged(Path repo) throws Exception {
        Path message = repo.resolve("message.txt");
        Files.writeString(message, MESSAGE);
        return runHooks(repo, "commit-msg", message.toString());
    }

    private void assertHookFails(Path repo, String... args) throws Exception {
        for (int result : runHooks(repo, args)) assertNotEquals(0, result);
    }

    private static List<Integer> runHooks(Path repo, String... args) throws Exception {
        List<String> bash = new ArrayList<>(List.of("bash", HOOK.toString()));
        bash.addAll(List.of(args));
        Process process = new ProcessBuilder(bash).directory(repo.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            return List.of(process.waitFor());
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private static void commit(Path repo) throws Exception {
        Path message = repo.resolve("commit-message.txt");
        Files.writeString(message, MESSAGE);
        git(repo, "commit", "-F", message.toString());
    }

    private static void write(Path repo, String relative, String content) throws IOException {
        Path path = repo.resolve(relative);
        if (path.getParent() != null) Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    private static void git(Path repo, String... args) throws Exception {
        List<String> command = new ArrayList<>(); command.add("git"); command.addAll(List.of(args));
        int code = run(repo, command.toArray(String[]::new));
        if (code != 0) throw new AssertionError("git command failed: " + command);
    }

    private static String gitText(Path repo, String... args) throws Exception {
        List<String> command = new ArrayList<>(); command.add("git"); command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).directory(repo.toFile()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        if (process.waitFor() != 0) throw new AssertionError(output);
        return output;
    }

    private static int run(Path repo, String... command) throws Exception {
        Process process = new ProcessBuilder(command).directory(repo.toFile()).redirectErrorStream(true).start();
        process.getInputStream().readAllBytes();
        return process.waitFor();
    }
}
