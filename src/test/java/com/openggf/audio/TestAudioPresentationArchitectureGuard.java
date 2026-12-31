package com.openggf.audio;

import com.openggf.audio.presentation.AudioPresentationParityProbe;
import com.openggf.audio.presentation.AudioPresentationMixer;
import com.openggf.audio.presentation.AudioPresentationProducer;
import com.openggf.audio.presentation.AudioPresentationSessionCommandApplier;
import com.openggf.audio.presentation.AudioPresentationSnapshot;
import com.openggf.audio.presentation.AudioPresentationSourceFactory;
import com.openggf.audio.presentation.PcmPresentationVoice;
import com.openggf.audio.presentation.PresentationVoiceSnapshot;
import com.openggf.audio.presentation.SampleBackedVoice;
import com.openggf.audio.rewind.AudioKeyframeStore;
import com.openggf.audio.rewind.SmpsDriverSnapshot;
import com.openggf.audio.runtime.AudioFrameClock;
import com.openggf.audio.driver.SmpsDriver;
import com.openggf.audio.session.SmpsDriverSession;
import com.openggf.audio.session.SmpsPhysicalDevice;
import com.openggf.audio.session.SmpsPhysicalPort;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.smps.SmpsSequencerHost;
import com.openggf.audio.synth.Synthesizer;
import com.openggf.audio.synth.VirtualSynthesizer;
import com.openggf.tests.JavaSourceIndex;
import com.openggf.tests.SharedArchUnitClasses;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TestAudioPresentationArchitectureGuard {
    private JavaClasses productionClasses() {
        return SharedArchUnitClasses.production();
    }

    private static final Path AUDIO_ROOT =
            Path.of("src/main/java/com/openggf/audio");
    private static final Path PRODUCTION_ROOT =
            Path.of("src/main/java/com/openggf");
    private static final Set<String> BACKEND_COMMANDS = Set.of(
            "playMusic", "playSfx", "playSmps", "playSfxSmps",
            "toggleMute", "toggleSolo", "isMuted", "isSoloed");
    /**
     * The v2 timeline schema has no production-audio data dependency. Future
     * entries need a plan-mandated immutable/read-only interface and an
     * explicit review here; mutating owners are never allow-listed.
     */
    private static final Set<String> TIMELINE_READ_ONLY_AUDIO_DEPENDENCIES = Set.of();

    /**
     * Superseded split-runtime / recording-lease-switch identifiers. None may
     * survive anywhere in production once the unified presentation producer is
     * the sole owner of cadence, final PCM, history and capture leases.
     */
    private static final List<String> FORBIDDEN_RUNTIME_TOKENS = List.of(
            "DeterministicAudioRuntime",
            "setDeterministicAudioRuntime",
            "applyDeterministicAudioRuntime",
            "supportsDeterministicRuntimePresentation",
            "supportsLiveCapturePresentation",
            "presentationHandoff",
            "handoffMusicData",
            "handoffSfxData",
            "runtimeProvidesPresentationPcm",
            "deferredLiveCaptureRuntime",
            "preCaptureRuntime",
            "captureRuntime");

    /**
     * Files allowed to construct an {@link
     * com.openggf.audio.runtime.AudioFrameClock}. The producer owns the
     * presentation clock and its capture-handle internals; the clocked-silence
     * degradation handle continues a detached capture lease at the producer's
     * phase; the parity probe is a read-only presentation-package diagnostic
     * that mirrors — and never drives — that cadence.
     *
     * <p>Matched on the repo-relative path, not the bare file name, so a new
     * production file that merely happens to share one of these names does not
     * inherit the exemption.
     */
    private static final Set<String> AUDIO_FRAME_CLOCK_OWNERS = Set.of(
            "audio/presentation/AudioPresentationProducer.java",
            "audio/ClockedSilenceAudioHandle.java",
            "audio/presentation/AudioPresentationParityProbe.java");

    private static final Set<String> PCM_HISTORY_OWNERS = Set.of(
            "audio/presentation/AudioPresentationProducer.java");

    private static final Set<String> PCM_HISTORY_ITSELF = Set.of(
            "audio/runtime/PcmHistoryRing.java");

    private static final Set<String> DESKTOP_PCM_DEVICE = Set.of(
            "desktop/OpenAlDevice.java");

    /** The one production site allowed to publish a presented packet. */
    private static final Set<String> PRESENTATION_FAN_OUT_OWNER = Set.of(
            "audio/presentation/AudioPresentationProducer.java");

    /** The listener contract itself, which only declares the callback. */
    private static final Set<String> PRESENTATION_LISTENER_CONTRACT = Set.of(
            "audio/presentation/AudioPresentationListener.java");

    /**
     * The manager-only reverse-release failure injection. It is consumed on
     * every reverse release and reset by {@code resetState()}, but a second
     * production reference could arm it and abort a real held-rewind release,
     * so exactly one production file may name it.
     */
    private static final Set<String> REVERSE_RELEASE_INJECTION_OWNER = Set.of(
            "audio/AudioManager.java");

    private static final String SPEAKER_PUMP = "GameServices.audio().update()";
    private static final String OPENAL_IMPORT = "import org.lwjgl.openal";
    private static final String CLOCK_CONSTRUCTION = "new AudioFrameClock(";
    private static final String HISTORY_CONSTRUCTION = "new PcmHistoryRing(";
    private static final String REVERSE_CURSOR = "PcmHistoryRing.ReverseCursor";
    private static final String RELEASE_FAILURE = "failNextReverseRelease";
    private static final String SPEAKER_OUTPUT = "sink.accept(";
    private static final String CAPTURE_OUTPUT = "onPresentationFrame(";

    private static final List<String> OPENAL_TOKENS = List.of(
            OPENAL_IMPORT,
            "alGenSources",
            "alSourcePlay",
            "alSourceQueueBuffers",
            "alSourceUnqueueBuffers",
            "alBufferData",
            "alSourcei(",
            "AL_LOOPING",
            "AL_PITCH");

    private final JavaSourceIndex productionSites = new JavaSourceIndex(PRODUCTION_ROOT,
            FORBIDDEN_RUNTIME_TOKENS, OPENAL_TOKENS,
            List.of(CLOCK_CONSTRUCTION, HISTORY_CONSTRUCTION, REVERSE_CURSOR,
                    RELEASE_FAILURE, SPEAKER_OUTPUT, CAPTURE_OUTPUT, SPEAKER_PUMP));

    @Test
    void productionIndexKeepsEveryMatchingRuleButOnlyOneEntryPerFile(
            @org.junit.jupiter.api.io.TempDir Path root) throws IOException {
        Path java = Files.writeString(root.resolve("Foreign.java"),
                "import org.lwjgl.openal.AL10; // alGenSources alGenSources");
        Files.writeString(root.resolve("notes.txt"), "alGenSources");
        JavaSourceIndex sites = new JavaSourceIndex(root, OPENAL_TOKENS);
        assertEquals(List.of(java), sites.containing(OPENAL_IMPORT));
        assertEquals(List.of(java), sites.containing("alGenSources"));
        assertEquals(List.of(), sites.containing("alSourcePlay"));
        assertEquals(List.of(java), sites.containingAny(OPENAL_TOKENS));
        assertThrows(IllegalArgumentException.class, () -> sites.containing("unknown"));
    }

    @Test
    void mutatorAccessOwnsColdManagerLifetimeBindingAndCompleteFeedbackProtocol() throws Exception {
        int privateFinal = java.lang.reflect.Modifier.PRIVATE | java.lang.reflect.Modifier.FINAL;
        var installation = AudioManager.class.getDeclaredField("mutatorAccess");
        assertEquals(privateFinal, installation.getModifiers());
        assertEquals(AudioMutatorAccess.class, installation.getType());
        assertEquals(1, Arrays.stream(AudioManager.class.getDeclaredFields())
                .filter(field -> field.getType() == AudioMutatorAccess.class).count());
        var ingress = AudioManager.class.getDeclaredMethod("mutatorAccess", AudioManager.class);
        assertEquals(java.lang.reflect.Modifier.STATIC | java.lang.reflect.Modifier.FINAL, ingress.getModifiers());
        assertEquals(AudioMutatorAccess.class, ingress.getReturnType());
        Map<String, Class<?>> state = Map.of("currentBinding", AudioMutatorAccess.Binding.class,
                "submissionDepth", int.class);
        assertEquals(state, Arrays.stream(AudioMutatorAccess.class.getDeclaredFields())
                .filter(field -> !field.isSynthetic()).collect(java.util.stream.Collectors.toMap(
                        java.lang.reflect.Field::getName, java.lang.reflect.Field::getType)));
        for (String name : state.keySet()) {
            assertEquals(java.lang.reflect.Modifier.PRIVATE,
                    AudioMutatorAccess.class.getDeclaredField(name).getModifiers());
        }
        assertThrows(NoSuchFieldException.class, () -> AudioManager.class.getDeclaredField("mutatorBinding"));
        assertThrows(NoSuchFieldException.class, () -> AudioManager.class.getDeclaredField("mutatorSubmissionDepth"));
        assertEquals(Map.of("audio", AudioManager.class, "listener", AudioMutatorAccess.Listener.class,
                        "owner", Thread.class),
                Arrays.stream(AudioMutatorAccess.Binding.class.getDeclaredFields()).filter(field -> !field.isSynthetic())
                        .peek(field -> assertEquals(privateFinal, field.getModifiers()))
                        .collect(java.util.stream.Collectors.toMap(java.lang.reflect.Field::getName, java.lang.reflect.Field::getType)),
                "manager/listener/thread remain strong per-token references");
        assertEquals(0, AudioMutatorAccess.class.getInterfaces().length);
        assertEquals(1, AudioMutatorAccess.class.getDeclaredConstructors().length);
        assertEquals(0, AudioMutatorAccess.class.getDeclaredConstructors()[0].getModifiers());
        var compiled = productionClasses().get(AudioMutatorAccess.class);
        assertEquals(Set.of("bind", "install", "isCurrent", "release", "reset", "musicIntent", "sfxIntent", "submit"),
                Arrays.stream(AudioMutatorAccess.class.getDeclaredMethods()).filter(method -> !method.isSynthetic())
                        .peek(method -> assertEquals(method.getName().equals("bind")
                                        ? java.lang.reflect.Modifier.PUBLIC | java.lang.reflect.Modifier.STATIC
                                        : Set.of("reset", "musicIntent", "sfxIntent", "submit").contains(method.getName())
                                        ? 0 : java.lang.reflect.Modifier.PRIVATE, method.getModifiers()))
                        .map(java.lang.reflect.Method::getName).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(Object.class.getName()), compiled.getConstructors().stream()
                .flatMap(ctor -> ctor.getConstructorCallsFromSelf().stream())
                .map(call -> call.getTargetOwner().getName()).collect(java.util.stream.Collectors.toSet()));
        assertEquals(List.of(), compiled.getConstructors().stream()
                .flatMap(ctor -> ctor.getMethodCallsFromSelf().stream()).toList(), "cold construction calls no collaborator");
        assertEquals(List.of(), compiled.getFieldAccessesFromSelf().stream()
                .filter(access -> access.getOrigin().getName().equals("<init>")).toList(),
                "both plain slots begin at JVM defaults, without presentation realization");
        var constructions = productionClasses().stream().flatMap(caller -> caller.getConstructorCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner().isEquivalentTo(AudioMutatorAccess.class)).toList();
        assertEquals(1, constructions.size());
        assertEquals(AudioManager.class.getName(), constructions.getFirst().getOriginOwner().getName());
        assertEquals("<init>", constructions.getFirst().getOrigin().getName());
        var tokens = productionClasses().stream().flatMap(caller -> caller.getConstructorCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner().isEquivalentTo(AudioMutatorAccess.Binding.class)).toList();
        assertEquals(1, tokens.size());
        assertEquals(AudioMutatorAccess.class.getName(), tokens.getFirst().getOriginOwner().getName());
        assertEquals("bind", tokens.getFirst().getOrigin().getName());
        List<String> escaped = new ArrayList<>();
        Set<String> submissions = Set.of("playTemporaryMusic", "resumeNativeMusic", "playLandingCue");
        for (JavaClass caller : productionClasses()) {
            for (var access : caller.getFieldAccessesFromSelf()) {
                if (access.getTargetOwner().isEquivalentTo(AudioMutatorAccess.class) && state.containsKey(access.getName())) {
                    if (!caller.isEquivalentTo(AudioMutatorAccess.class)) escaped.add(access.toString());
                    if (access.getAccessType() == com.tngtech.archunit.core.domain.JavaFieldAccess.AccessType.SET
                            && !(access.getName().equals("currentBinding")
                            ? Set.of("install", "release", "reset") : Set.of("submit")).contains(access.getOrigin().getName()))
                        escaped.add(access.toString());
                }
                if (access.getTargetOwner().isEquivalentTo(AudioManager.class) && access.getName().equals("mutatorAccess")
                        && !(caller.isEquivalentTo(AudioManager.class)
                        && Set.of("<init>", "mutatorAccess", "mutatorMusicIntent", "mutatorSfxIntent", "resetState", "playSecondaryNativeRequest")
                        .contains(access.getOrigin().getName())
                        && (access.getAccessType() == com.tngtech.archunit.core.domain.JavaFieldAccess.AccessType.GET
                        || access.getOrigin().getName().equals("<init>")))) escaped.add(access.toString());
            }
            for (var call : caller.getMethodCallsFromSelf()) {
                String name = call.getName(), origin = call.getOrigin().getName();
                if (call.getTargetOwner().isEquivalentTo(AudioMutatorAccess.class)
                        && !caller.isEquivalentTo(AudioMutatorAccess.class)) {
                    boolean allowed = caller.getName().equals("com.openggf.game.mutators.AudioMutatorRuntime")
                            && name.equals("bind") && origin.equals("bindAudio")
                            || caller.isEquivalentTo(AudioManager.class) && (
                            name.equals("musicIntent") && origin.equals("mutatorMusicIntent")
                            || name.equals("sfxIntent") && origin.equals("mutatorSfxIntent")
                            || name.equals("reset") && origin.equals("resetState")
                            || name.equals("submit") && origin.equals("playSecondaryNativeRequest"))
                            || caller.isEquivalentTo(AudioMutatorAccess.Binding.class) && (
                            name.equals("isCurrent") && origin.equals("active")
                            || name.equals("release") && origin.equals("close")
                            || name.equals("submit") && submissions.contains(origin));
                    if (!allowed) escaped.add(call.toString());
                }
                if (call.getTargetOwner().isEquivalentTo(AudioManager.class) && name.equals("mutatorAccess")
                        && !(caller.isEquivalentTo(AudioMutatorAccess.class) && origin.equals("bind")
                        || caller.isEquivalentTo(AudioMutatorAccess.Binding.class)
                        && (Set.of("active", "close").contains(origin) || submissions.contains(origin)))) escaped.add(call.toString());
            }
        }
        assertEquals(List.of(), escaped, "owner alone mutates policy; Root and subordinate capabilities use exact operation boundaries");
        assertEquals(1, productionClasses().get(AudioManager.class).getMethodCallsFromSelf().stream()
                .filter(call -> call.getOrigin().getName().equals("playSecondaryNativeRequest")
                        && call.getTargetOwner().isEquivalentTo(AudioMutatorAccess.class)
                        && call.getName().equals("submit")).count(),
                "one native secondary submission owns its nested feedback suppression");
        String manager = Files.readString(AUDIO_ROOT.resolve("AudioManager.java"));
        String owner = Files.readString(AUDIO_ROOT.resolve("AudioMutatorAccess.java"));
        java.util.function.UnaryOperator<String> compact = text -> text.replaceAll("\\s+", "");
        assertTrue(manager.contains("private final AudioMutatorAccess mutatorAccess = new AudioMutatorAccess();"));
        assertEquals("returnaudio.mutatorAccess;", compact.apply(methodBody(manager, "static final AudioMutatorAccess mutatorAccess(AudioManager audio)")));
        assertEquals("mutatorAccess.musicIntent(kind,value);", compact.apply(methodBody(manager, "private void mutatorMusicIntent")));
        assertEquals("mutatorAccess.sfxIntent(id);", compact.apply(methodBody(manager, "private void mutatorSfxIntent")));
        assertEquals("mutatorAccess.reset();invalidateAndReleaseStreamedMusicSession();sourcePublication.reset();",
                compact.apply(methodBody(manager, "public synchronized void resetState()")));
        assertEquals("varprevious=currentBinding;currentBinding=binding;if(previous!=null)previous.listener.onDisplaced();returnbinding;",
                compact.apply(methodBody(owner, "private Binding install")));
        assertEquals("returncurrentBinding==binding;", compact.apply(methodBody(owner, "private boolean isCurrent")));
        assertEquals("if(isCurrent(binding))currentBinding=null;", compact.apply(methodBody(owner, "private void release")));
        assertEquals("if(currentBinding!=null){varprevious=currentBinding;currentBinding=null;previous.musicIntent(Kind.STOP,0);}",
                compact.apply(methodBody(owner, "void reset()")));
        assertEquals("if(currentBinding!=null&&submissionDepth==0)currentBinding.musicIntent(kind,value);",
                compact.apply(methodBody(owner, "void musicIntent(Kind kind, int value)")));
        assertEquals("if(currentBinding==null||submissionDepth!=0)return;if(id>=0xE0)currentBinding.musicIntent(Kind.COMMAND,id);elsecurrentBinding.sfxIntent(id);",
                compact.apply(methodBody(owner, "void sfxIntent(int id)")));
        assertEquals("submissionDepth++;try{action.run();}finally{submissionDepth--;}",
                compact.apply(methodBody(owner, "void submit(Runnable action)")));
        assertEquals("if(EngineCallerAccess.callerOutside(AudioMutatorAccess.class).getClassLoader()!=AudioMutatorAccess.class.getClassLoader()"
                        + "||listener.getClass().getClassLoader()!=AudioMutatorAccess.class.getClassLoader())"
                        + "thrownewSecurityException(\"Nativeaudiobindingsbelongtotheengine\");"
                        + "varbinding=newBinding(Objects.requireNonNull(audio),Objects.requireNonNull(listener));returnAudioManager.mutatorAccess(audio).install(binding);",
                compact.apply(methodBody(owner, "public static Binding bind")));
        assertEquals("returnAudioManager.mutatorAccess(audio).isCurrent(this);", compact.apply(methodBody(owner, "public boolean active()")));
        assertEquals("if(EngineCallerAccess.callerOutside(Binding.class).getClassLoader()!=Binding.class.getClassLoader())"
                        + "thrownewSecurityException(\"Nativeaudiobindingsbelongtotheengine\");"
                        + "if(Thread.currentThread()!=owner||!active())thrownewIllegalStateException(\"Nativeaudiobindingisnolongerownedbythisworld/thread\");",
                compact.apply(methodBody(owner, "private void requireOwner()")));
        assertEquals("if(EngineCallerAccess.callerOutside(Binding.class).getClassLoader()!=Binding.class.getClassLoader())"
                        + "thrownewSecurityException(\"Nativeaudiobindingsbelongtotheengine\");"
                        + "if(Thread.currentThread()!=owner)thrownewIllegalStateException(\"Nativeaudiobindingbelongstoanotherthread\");"
                        + "AudioManager.mutatorAccess(audio).release(this);", compact.apply(methodBody(owner, "public void close()")));
    }

    @Test
    void diagnosticInstallationOwnsColdManagerLifetimeStateAndTheCompleteLeaseProtocol() throws Exception {
        var installation = AudioManager.class.getDeclaredField("diagnosticInstallation");
        int privateFinal = java.lang.reflect.Modifier.PRIVATE | java.lang.reflect.Modifier.FINAL;
        assertEquals(privateFinal, installation.getModifiers());
        Class<?> owner = installation.getType();
        assertEquals(AudioManager.class, owner.getEnclosingClass());
        assertEquals(privateFinal, owner.getModifiers());
        assertEquals(0, owner.getInterfaces().length);
        assertEquals(1, Arrays.stream(AudioManager.class.getDeclaredFields())
                .filter(field -> field.getType() == owner).count());
        Class<?> token = Arrays.stream(AudioManager.class.getDeclaredClasses())
                .filter(type -> type.getSimpleName().equals("DiagnosticObserverLease")).findFirst().orElseThrow();
        Map<String, Class<?>> state = Map.of("requestObserver", AudioRequestObserver.class,
                "admissionObserver", AudioAdmissionObserver.class,
                "driverServiceObserver", com.openggf.audio.driver.SmpsDriverServiceObserver.class,
                "chipWriteObserver", com.openggf.audio.synth.ChipWriteObserver.class,
                "sfxContentionObserver", com.openggf.audio.driver.SfxContentionObserver.class,
                "activeDiagnosticObserverLease", token);
        assertEquals(state, Arrays.stream(owner.getDeclaredFields()).filter(field -> !field.isSynthetic())
                .collect(java.util.stream.Collectors.toMap(java.lang.reflect.Field::getName, java.lang.reflect.Field::getType)),
                "five plain observer slots plus the lease are the complete installation state");
        for (String name : state.keySet()) {
            assertThrows(NoSuchFieldException.class, () -> AudioManager.class.getDeclaredField(name));
            assertEquals(java.lang.reflect.Modifier.PRIVATE, owner.getDeclaredField(name).getModifiers());
        }
        assertEquals(privateFinal, token.getModifiers());
        assertEquals(Map.of("ownerThread", Thread.class, "active", boolean.class),
                Arrays.stream(token.getDeclaredFields()).filter(field -> !field.isSynthetic())
                        .collect(java.util.stream.Collectors.toMap(java.lang.reflect.Field::getName, java.lang.reflect.Field::getType)));
        assertEquals(privateFinal, token.getDeclaredField("ownerThread").getModifiers());
        assertEquals(java.lang.reflect.Modifier.PRIVATE, token.getDeclaredField("active").getModifiers());
        Set<String> protocol = Set.of("acquireDiagnosticObservers", "setRequestObserver", "setAdmissionObserver",
                "setDriverServiceObserver", "setChipWriteObserver", "setSfxContentionObserver",
                "rejectObserverReplacementWhileLeased", "currentDiagnosticObservers", "applyDiagnosticObservers",
                "propagateDiagnosticObservers", "active", "close", "installBackendDiagnosticObservers", "reset",
                "requestObserver", "admissionObserver", "driverServiceObserver", "chipWriteObserver", "sfxContentionObserver");
        assertEquals(protocol, Arrays.stream(owner.getDeclaredMethods()).filter(method -> !method.isSynthetic())
                .peek(method -> assertEquals(java.lang.reflect.Modifier.PRIVATE, method.getModifiers()))
                .map(java.lang.reflect.Method::getName).collect(java.util.stream.Collectors.toSet()));
        Set<String> entries = Set.of("acquireDiagnosticObservers", "setRequestObserver", "setAdmissionObserver",
                "setDriverServiceObserver", "setChipWriteObserver", "setSfxContentionObserver");
        for (var method : AudioManager.class.getDeclaredMethods()) {
            if (entries.contains(method.getName())) assertEquals(java.lang.reflect.Modifier.PUBLIC
                    | java.lang.reflect.Modifier.SYNCHRONIZED, method.getModifiers());
        }
        assertEquals(1, owner.getDeclaredConstructors().length);
        JavaClass compiledOwner = productionClasses().get(owner);
        assertEquals(Set.of(Object.class.getName()), compiledOwner.getConstructors().stream()
                .flatMap(constructor -> constructor.getConstructorCallsFromSelf().stream())
                .map(call -> call.getTargetOwner().getName()).collect(java.util.stream.Collectors.toSet()));
        assertEquals(List.of("java.util.Objects.requireNonNull(java.lang.Object)"), compiledOwner.getConstructors().stream()
                .flatMap(constructor -> constructor.getMethodCallsFromSelf().stream())
                .map(call -> call.getTarget().getFullName()).sorted().toList(),
                "Java 25 may check the enclosing reference; no Host, service or observer callback is cold");
        Set<String> coldFieldOwners = state.values().stream().filter(type -> type != token)
                .map(Class::getName).collect(java.util.stream.Collectors.toSet());
        assertTrue(compiledOwner.getFieldAccessesFromSelf().stream().filter(access -> access.getOrigin().getName().equals("<init>"))
                .allMatch(access -> access.getTargetOwner().getName().equals(owner.getName())
                        && access.getAccessType() == com.tngtech.archunit.core.domain.JavaFieldAccess.AccessType.SET
                        || coldFieldOwners.contains(access.getTargetOwner().getName()) && access.getName().equals("NONE")
                        && access.getAccessType() == com.tngtech.archunit.core.domain.JavaFieldAccess.AccessType.GET),
                "cold construction stores only its own state and reads disabled observer constants");
        var constructions = productionClasses().stream().flatMap(caller -> caller.getConstructorCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner().getName().equals(owner.getName())).toList();
        assertEquals(1, constructions.size());
        assertEquals(AudioManager.class.getName(), constructions.getFirst().getOriginOwner().getName());
        assertEquals("<init>", constructions.getFirst().getOrigin().getName());
        var tokenConstructions = productionClasses().stream().flatMap(caller -> caller.getConstructorCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner().getName().equals(token.getName())).toList();
        assertEquals(1, tokenConstructions.size());
        assertEquals(owner.getName(), tokenConstructions.getFirst().getOriginOwner().getName());
        assertEquals("acquireDiagnosticObservers", tokenConstructions.getFirst().getOrigin().getName());

        List<String> escapedState = new ArrayList<>();
        List<String> escapedProtocol = new ArrayList<>();
        Set<String> bindingReads = Set.of("admissionObserver", "driverServiceObserver", "chipWriteObserver", "sfxContentionObserver");
        for (JavaClass caller : productionClasses()) {
            for (var access : caller.getFieldAccessesFromSelf()) {
                String target = access.getTargetOwner().getName();
                if (target.equals(owner.getName()) && state.containsKey(access.getName())
                        && !caller.getName().equals(owner.getName())) escapedState.add(access.toString());
                if (target.equals(owner.getName()) && state.containsKey(access.getName())
                        && access.getAccessType() == com.tngtech.archunit.core.domain.JavaFieldAccess.AccessType.SET) {
                    Set<String> writes = access.getName().equals("activeDiagnosticObserverLease")
                            ? Set.of("acquireDiagnosticObservers", "close") : Set.of("<init>", "applyDiagnosticObservers", "reset");
                    if (!writes.contains(access.getOrigin().getName())) escapedState.add(access.toString());
                }
                if (target.equals(token.getName()) && !access.getTarget().getName().startsWith("this$")
                        && !(caller.getName().equals(token.getName()) && access.getOrigin().getName().equals("<init>"))
                        && !(caller.getName().equals(owner.getName())
                        && Set.of("active", "close").contains(access.getOrigin().getName()))) escapedState.add(access.toString());
            }
            for (var call : caller.getMethodCallsFromSelf()) {
                if (!call.getTargetOwner().getName().equals(owner.getName()) || caller.getName().equals(owner.getName())) continue;
                String origin = call.getOrigin().getName();
                String name = call.getName();
                boolean allowed = caller.isEquivalentTo(AudioManager.class) && (
                        entries.contains(name) && origin.equals(name)
                        || name.equals("reset") && origin.equals("resetNonSourceState")
                        || name.equals("installBackendDiagnosticObservers") && Set.of("setBackend", "setBackendForLaunch").contains(origin)
                        || name.equals("requestObserver") && Set.of("playMusic", "playSfx", "playMusicMailboxNativeRequest", "playSecondaryNativeRequest").contains(origin)
                        || name.equals("admissionObserver") && (origin.equals("observeBlockedRingAdmission")
                                || origin.startsWith("lambda$observeBlockedRingAdmission$"))
                        // ArchUnit attributes lambda accesses to the enclosing production method.
                        || name.equals("driverServiceObserver") && Set.of("pause", "resume").contains(origin))
                        || caller.getName().equals(AudioManager.class.getName() + "$PresentationBinding") && bindingReads.contains(name)
                        && origin.equals("ensureShadowPresentation")
                        // Observers run on the host, so their presence decides whether a frame may be lent.
                        || caller.getName().equals(AudioManager.class.getName() + "$PresentationLoan")
                        && name.equals("currentDiagnosticObservers") && origin.equals("lend")
                        || caller.getName().equals(token.getName()) && Set.of("active", "close").contains(name) && origin.equals(name);
                if (!allowed) escapedProtocol.add(call.toString());
            }
        }
        assertEquals(List.of(), escapedState, "owner alone reads/writes installation; token constructor only initializes subordinate state");
        assertEquals(List.of(), escapedProtocol, "only exact compatibility, emission, Binding-read and token boundaries may enter");
        assertEquals(4, productionClasses().get(AudioManager.class).getMethodCallsFromSelf().stream()
                .filter(call -> call.getOrigin().getName().equals("playSecondaryNativeRequest")
                        && call.getTargetOwner().getName().equals(owner.getName())
                        && call.getName().equals("requestObserver")).count(),
                "the four native-secondary branches retain their exact observer reads");

        String manager = Files.readString(AUDIO_ROOT.resolve("AudioManager.java"));
        String body = methodBody(manager, "private final class DiagnosticInstallation");
        java.util.function.UnaryOperator<String> compact = text -> text.replaceAll("\\s+", "");
        assertTrue(manager.contains("private final DiagnosticInstallation diagnosticInstallation = new DiagnosticInstallation();"));
        assertTrue(compact.apply(body).startsWith("privateAudioRequestObserverrequestObserver=AudioRequestObserver.NONE;"
                + "privateAudioAdmissionObserveradmissionObserver=AudioAdmissionObserver.NONE;"
                + "privateSmpsDriverServiceObserverdriverServiceObserver=SmpsDriverServiceObserver.NONE;"
                + "privateChipWriteObserverchipWriteObserver=ChipWriteObserver.NONE;"
                + "privateSfxContentionObserversfxContentionObserver=SfxContentionObserver.NONE;"
                + "privateDiagnosticObserverLeaseactiveDiagnosticObserverLease;"));
        for (String name : entries) {
            String marker = name.equals("acquireDiagnosticObservers") ? "public synchronized DiagnosticObserverHandle " + name
                    : "public synchronized void " + name;
            assertEquals((name.equals("acquireDiagnosticObservers") ? "return" : "") + "diagnosticInstallation."
                            + name + "(" + (name.equals("acquireDiagnosticObservers") ? "observers" : "observer") + ");",
                    compact.apply(methodBody(manager, marker)), "Root compatibility delegate: " + name);
        }
        for (String name : List.of("requestObserver", "admissionObserver", "driverServiceObserver", "chipWriteObserver", "sfxContentionObserver")) {
            String type = state.get(name).getSimpleName();
            assertEquals("return" + name + ";", compact.apply(methodBody(body, "private " + type + " " + name + "()")));
        }
        assertEquals("Objects.requireNonNull(observers,\"observers\");if(activeDiagnosticObserverLease!=null||!currentDiagnosticObservers().isNone())"
                        + "{thrownewIllegalStateException(\"diagnosticobserversarealreadyinstalled\");}applyDiagnosticObservers(observers);"
                        + "DiagnosticObserverLeaselease=newDiagnosticObserverLease(Thread.currentThread());activeDiagnosticObserverLease=lease;returnlease;",
                compact.apply(methodBody(body, "private DiagnosticObserverHandle acquireDiagnosticObservers(")));
        assertEquals("DiagnosticObserverSetprevious=currentDiagnosticObservers();try{propagateDiagnosticObservers(desired);}"
                        + "catch(RuntimeException|Errorfailure){try{propagateDiagnosticObservers(previous);}catch(RuntimeException|ErrorrollbackFailure)"
                        + "{failure.addSuppressed(rollbackFailure);}throwfailure;}requestObserver=desired.request();admissionObserver=desired.admission();"
                        + "driverServiceObserver=desired.driverService();chipWriteObserver=desired.chipWrite();sfxContentionObserver=desired.sfxContention();",
                compact.apply(methodBody(body, "private void applyDiagnosticObservers(")));
        assertEquals("if(backend!=null){backend.setAdmissionObserver(observers.admission());backend.setDriverServiceObserver(observers.driverService());"
                        + "backend.setChipWriteObserver(observers.chipWrite());backend.setSfxContentionObserver(observers.sfxContention());}"
                        + "presentationBinding.propagateDiagnosticObservers(observers);",
                compact.apply(methodBody(body, "private void propagateDiagnosticObservers(")));
        assertEquals("synchronized(AudioManager.this){returnlease.active;}", compact.apply(methodBody(body, "private boolean active(")));
        assertEquals("synchronized(AudioManager.this){if(!lease.active){return;}if(Thread.currentThread()!=lease.ownerThread)"
                        + "{thrownewIllegalStateException(\"diagnosticobserverleasemustcloseonitsownerthread\");}if(activeDiagnosticObserverLease!=lease)"
                        + "{thrownewIllegalStateException(\"diagnosticobserverleaseownershipwaslost\");}applyDiagnosticObservers(DiagnosticObserverSet.none());"
                        + "lease.active=false;activeDiagnosticObserverLease=null;}", compact.apply(methodBody(body, "private void close(")));
        assertEquals("if(activeDiagnosticObserverLease==null){this.requestObserver=AudioRequestObserver.NONE;this.admissionObserver=AudioAdmissionObserver.NONE;"
                        + "this.driverServiceObserver=SmpsDriverServiceObserver.NONE;this.chipWriteObserver=ChipWriteObserver.NONE;"
                        + "this.sfxContentionObserver=SfxContentionObserver.NONE;}if(backend!=null){installBackendDiagnosticObservers();}",
                compact.apply(methodBody(body, "private void reset()")));
        assertEquals("backend.setAdmissionObserver(admissionObserver);backend.setDriverServiceObserver(driverServiceObserver);"
                        + "backend.setChipWriteObserver(chipWriteObserver);backend.setSfxContentionObserver(sfxContentionObserver);",
                compact.apply(methodBody(body, "private void installBackendDiagnosticObservers()")));
        String subordinate = methodBody(manager, "private final class DiagnosticObserverLease");
        assertEquals("returndiagnosticInstallation.active(this);", compact.apply(methodBody(subordinate, "public boolean active()")));
        assertEquals("diagnosticInstallation.close(this);", compact.apply(methodBody(subordinate, "public void close()")));
        String nativeSecondary = methodBody(manager, "void playSecondaryNativeRequest(int nativeId)");
        String requestEmission = "diagnosticInstallation.requestObserver\\(\\).onRequested";
        int secondaryEmissions = nativeSecondary.split(requestEmission, -1).length - 1;
        assertEquals(4, secondaryEmissions, "each native-secondary branch reports its one raw request");
        assertEquals(7, manager.split(requestEmission, -1).length - 1 - secondaryEmissions,
                "the original seven non-secondary emission sites remain exact");
        String reset = compact.apply(methodBody(manager, "private void resetNonSourceState()"));
        assertTrue(reset.startsWith("this.soundMap=null;diagnosticInstallation.reset();logicalPublication.setRingLeft(true);"));
    }

    @Test
    void levelMusicAccessOwnsColdManagerLifetimeAdmissionAndTheCompleteControlProtocol() throws Exception {
        var field = AudioManager.class.getDeclaredField("levelMusicAccess");
        assertEquals(java.lang.reflect.Modifier.PRIVATE | java.lang.reflect.Modifier.FINAL, field.getModifiers());
        assertEquals(LevelMusicAccess.class, field.getType());
        assertEquals(1, Arrays.stream(AudioManager.class.getDeclaredFields())
                .filter(candidate -> candidate.getType() == LevelMusicAccess.class).count());
        var accessor = AudioManager.class.getDeclaredMethod("levelMusicAccess");
        assertEquals(java.lang.reflect.Modifier.FINAL, accessor.getModifiers(), "package-private final forwarding only");
        assertEquals(LevelMusicAccess.class, accessor.getReturnType());
        Map<String, Class<?>> state = Map.of("audio", AudioManager.class,
                "levelMusicControls", int.class, "levelEntryMusicControls", int.class);
        assertEquals(state, Arrays.stream(LevelMusicAccess.class.getDeclaredFields())
                .collect(java.util.stream.Collectors.toMap(java.lang.reflect.Field::getName, java.lang.reflect.Field::getType)));
        for (String name : state.keySet()) {
            assertEquals(java.lang.reflect.Modifier.PRIVATE | (name.equals("audio") ? java.lang.reflect.Modifier.FINAL : 0),
                    LevelMusicAccess.class.getDeclaredField(name).getModifiers());
            if (!name.equals("audio")) assertThrows(NoSuchFieldException.class,
                    () -> AudioManager.class.getDeclaredField(name));
        }
        assertEquals(1, LevelMusicAccess.class.getDeclaredConstructors().length);
        assertEquals(0, LevelMusicAccess.class.getDeclaredConstructor(AudioManager.class).getModifiers());
        assertEquals(Map.of("owner", LevelMusicAccess.class, "entry", boolean.class, "closed", boolean.class),
                Arrays.stream(LevelMusicAccess.Control.class.getDeclaredFields())
                        .collect(java.util.stream.Collectors.toMap(java.lang.reflect.Field::getName, java.lang.reflect.Field::getType)));
        for (var tokenField : LevelMusicAccess.Control.class.getDeclaredFields()) {
            assertEquals(java.lang.reflect.Modifier.PRIVATE | (tokenField.getName().equals("closed") ? 0
                    : java.lang.reflect.Modifier.FINAL), tokenField.getModifiers());
        }
        assertEquals(java.lang.reflect.Modifier.PUBLIC | java.lang.reflect.Modifier.STATIC | java.lang.reflect.Modifier.FINAL,
                LevelMusicAccess.Control.class.getModifiers());
        assertEquals(Set.of("acquire", "allowsAutomatic", "allowsEntryMusic", "allowsEntryRequest", "release"),
                Arrays.stream(LevelMusicAccess.class.getDeclaredMethods())
                        .filter(method -> !java.lang.reflect.Modifier.isStatic(method.getModifiers()))
                        .peek(method -> assertEquals(java.lang.reflect.Modifier.PRIVATE, method.getModifiers()))
                        .map(java.lang.reflect.Method::getName).collect(java.util.stream.Collectors.toSet()));

        List<String> escapedState = new ArrayList<>();
        List<String> escapedProtocol = new ArrayList<>();
        for (JavaClass caller : productionClasses()) {
            for (var access : caller.getFieldAccessesFromSelf()) {
                String target = access.getTargetOwner().getName();
                if (target.equals(LevelMusicAccess.class.getName()) && !caller.isEquivalentTo(LevelMusicAccess.class))
                    escapedState.add(access.toString());
                if (target.equals(LevelMusicAccess.Control.class.getName()) && !caller.isEquivalentTo(LevelMusicAccess.Control.class)
                        && !(caller.isEquivalentTo(LevelMusicAccess.class) && access.getOrigin().getName().equals("release")))
                    escapedState.add(access.toString());
                if (target.equals(AudioManager.class.getName()) && access.getName().equals("levelMusicAccess")
                        && !(caller.isEquivalentTo(AudioManager.class)
                        && Set.of("<init>", "levelMusicAccess").contains(access.getOrigin().getName())))
                    escapedState.add(access.toString());
            }
            caller.getMethodCallsFromSelf().stream()
                    .filter(call -> call.getTargetOwner().isEquivalentTo(LevelMusicAccess.class))
                    .filter(call -> Set.of("acquire", "release", "queryOwner").contains(call.getName())
                            || !call.getTarget().getRawParameterTypes().contains(productionClasses().get(AudioManager.class)))
                    .filter(call -> !caller.isEquivalentTo(LevelMusicAccess.class)
                            && !(caller.isEquivalentTo(LevelMusicAccess.Control.class) && call.getName().equals("release")))
                    .map(Object::toString).forEach(escapedProtocol::add);
        }
        assertEquals(List.of(), escapedState, "all state stays private to its owner and subordinate release protocol");
        assertEquals(List.of(), escapedProtocol, "no external caller can bypass the compatibility boundaries");
        var ownerConstructions = productionClasses().stream()
                .flatMap(caller -> caller.getConstructorCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner().isEquivalentTo(LevelMusicAccess.class)).toList();
        assertEquals(1, ownerConstructions.size());
        assertEquals(AudioManager.class.getName(), ownerConstructions.getFirst().getOriginOwner().getName());
        assertEquals("<init>", ownerConstructions.getFirst().getOrigin().getName());
        var tokenConstructions = productionClasses().stream()
                .flatMap(caller -> caller.getConstructorCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner().isEquivalentTo(LevelMusicAccess.Control.class)).toList();
        assertEquals(1, tokenConstructions.size());
        assertEquals(LevelMusicAccess.class.getName(), tokenConstructions.getFirst().getOriginOwner().getName());
        assertEquals("acquire", tokenConstructions.getFirst().getOrigin().getName());

        // Check the emitted constructor operations as well as source: only Object construction
        // and exact parameter stores are cold. Debug/stack-map metadata is deliberately ignored.
        for (Class<?> type : List.of(LevelMusicAccess.class, LevelMusicAccess.Control.class)) {
            List<String> instructions = new ArrayList<>();
            String internal = type.getName().replace('.', '/');
            try (var bytes = type.getResourceAsStream("/" + internal + ".class")) {
                assertTrue(bytes != null);
                new org.objectweb.asm.ClassReader(bytes).accept(new org.objectweb.asm.ClassVisitor(org.objectweb.asm.Opcodes.ASM9) {
                    @Override public org.objectweb.asm.MethodVisitor visitMethod(int access, String name, String descriptor,
                            String signature, String[] exceptions) {
                        if (!name.equals("<init>")) return null;
                        return new org.objectweb.asm.MethodVisitor(org.objectweb.asm.Opcodes.ASM9) {
                            @Override public void visitVarInsn(int opcode, int slot) { instructions.add(opcode + ":" + slot); }
                            @Override public void visitInsn(int opcode) { instructions.add(Integer.toString(opcode)); }
                            @Override public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                                instructions.add(opcode + ":" + owner + "." + name + ":" + descriptor);
                            }
                            @Override public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean itf) {
                                instructions.add(opcode + ":" + owner + "." + name + descriptor);
                            }
                        };
                    }
                }, org.objectweb.asm.ClassReader.SKIP_DEBUG | org.objectweb.asm.ClassReader.SKIP_FRAMES);
            }
            List<String> expected = new ArrayList<>(List.of("25:0", "183:java/lang/Object.<init>()V", "25:0", "25:1",
                    "181:" + internal + (type == LevelMusicAccess.class ? ".audio:Lcom/openggf/audio/AudioManager;"
                            : ".owner:Lcom/openggf/audio/LevelMusicAccess;")));
            if (type == LevelMusicAccess.Control.class) expected.addAll(List.of("25:0", "21:2", "181:" + internal + ".entry:Z"));
            expected.add("177");
            assertEquals(expected, instructions, "cold Java 25 constructor for " + type.getName());
        }
        String manager = Files.readString(AUDIO_ROOT.resolve("AudioManager.java"));
        String owner = Files.readString(AUDIO_ROOT.resolve("LevelMusicAccess.java"));
        java.util.function.UnaryOperator<String> compact = text -> text.replaceAll("\\s+", "");
        assertTrue(manager.contains("private final LevelMusicAccess levelMusicAccess = new LevelMusicAccess(this);"));
        assertEquals("returnlevelMusicAccess;", compact.apply(methodBody(manager, "final LevelMusicAccess levelMusicAccess()")));
        assertEquals("this.audio=audio;", compact.apply(methodBody(owner, "LevelMusicAccess(AudioManager audio)")));
        assertEquals("returnObjects.requireNonNull(audio).levelMusicAccess().acquire(false);",
                compact.apply(methodBody(owner, "public static Control suppressAutomatic(")));
        assertEquals("returnObjects.requireNonNull(audio).levelMusicAccess().acquire(true);",
                compact.apply(methodBody(owner, "public static Control suppressAutomaticEntry(")));
        assertEquals("returnqueryOwner(audio).allowsAutomatic();", compact.apply(methodBody(owner, "public static boolean allowsAutomatic(")));
        assertEquals("returnqueryOwner(audio).allowsEntryMusic();", compact.apply(methodBody(owner, "static boolean allowsEntryMusic(")));
        assertEquals("returnqueryOwner(audio).allowsEntryRequest(command);", compact.apply(methodBody(owner, "static boolean allowsEntryRequest(")));
        assertEquals("if(audio==null){synchronized(audio){}}returnaudio.levelMusicAccess();",
                compact.apply(methodBody(owner, "private static LevelMusicAccess queryOwner(")));
        assertEquals("Controlcontrol=newControl(this,entry);synchronized(audio){levelMusicControls++;if(entry)levelEntryMusicControls++;}returncontrol;",
                compact.apply(methodBody(owner, "private Control acquire(")));
        assertEquals("synchronized(audio){returnlevelMusicControls==0;}", compact.apply(methodBody(owner, "private boolean allowsAutomatic()")));
        assertEquals("synchronized(audio){returnlevelEntryMusicControls==0;}", compact.apply(methodBody(owner, "private boolean allowsEntryMusic()")));
        assertEquals("returnallowsEntryMusic()||!(commandinstanceofcom.openggf.audio.rewind.AudioCommand.PlayMusic||commandinstanceofcom.openggf.audio.rewind.AudioCommand.FadeOutMusic||commandinstanceofcom.openggf.audio.rewind.AudioCommand.StopMusic);",
                compact.apply(methodBody(owner, "private boolean allowsEntryRequest(")));
        assertEquals("synchronized(audio){if(!control.closed){control.closed=true;levelMusicControls--;if(control.entry)levelEntryMusicControls--;}}",
                compact.apply(methodBody(owner, "private void release(")));
        assertEquals("owner.release(this);", compact.apply(methodBody(owner, "@Override public void close()")));
    }

    @Test
    void logicalPublicationOwnsExactlyTwoColdFieldsAndTheCompletePublicationProtocol() throws Exception {
        var publication = AudioManager.class.getDeclaredField("logicalPublication");
        assertTrue(java.lang.reflect.Modifier.isPrivate(publication.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isFinal(publication.getModifiers()));
        assertFalse(java.lang.reflect.Modifier.isStatic(publication.getModifiers()));
        Class<?> owner = publication.getType();
        assertEquals(AudioManager.class, owner.getEnclosingClass());
        assertTrue(java.lang.reflect.Modifier.isPrivate(owner.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isFinal(owner.getModifiers()));
        assertFalse(java.lang.reflect.Modifier.isStatic(owner.getModifiers()));
        Map<String, Class<?>> fields = Map.of("ringLeft", boolean.class,
                "logicalRestorePublications", int.class);
        assertEquals(fields, Arrays.stream(owner.getDeclaredFields()).filter(field -> !field.isSynthetic())
                .collect(java.util.stream.Collectors.toMap(java.lang.reflect.Field::getName,
                        java.lang.reflect.Field::getType)), "no collaborators or duplicate logical state");
        for (String name : fields.keySet()) {
            assertThrows(NoSuchFieldException.class, () -> AudioManager.class.getDeclaredField(name));
            assertEquals(java.lang.reflect.Modifier.PRIVATE, owner.getDeclaredField(name).getModifiers(),
                    "logical values are private instance fields, without static/volatile modifiers");
        }
        assertEquals(Set.of("rawRingLeft", "setRingLeft", "playFallbackRing", "currentRingLeft",
                        "captureLogicalSnapshot", "restoreLogicalSnapshotNow", "publishHeldRestoreLedger",
                        "logicalRestorePublications", "resetLogicalRestorePublicationCount"),
                Arrays.stream(owner.getDeclaredMethods()).filter(method -> !method.isSynthetic())
                        .map(java.lang.reflect.Method::getName).collect(java.util.stream.Collectors.toSet()));
        assertTrue(Arrays.stream(owner.getDeclaredMethods()).allMatch(method ->
                java.lang.reflect.Modifier.isPrivate(method.getModifiers())
                        && !java.lang.reflect.Modifier.isSynchronized(method.getModifiers())));
        List<String> foreignStateAccesses = new ArrayList<>();
        for (JavaClass caller : productionClasses()) {
            caller.getFieldAccessesFromSelf().stream()
                    .filter(access -> access.getTargetOwner().getName().equals(owner.getName()))
                    .filter(access -> fields.containsKey(access.getTarget().getName()))
                    .filter(access -> !access.getOriginOwner().getName().equals(owner.getName()))
                    .map(Object::toString).forEach(foreignStateAccesses::add);
        }
        assertEquals(List.of(), foreignStateAccesses, "all raw reads and writes belong to the logical owner");
        JavaClass bytecodeOwner = productionClasses().get(owner);
        assertEquals(Set.of(Object.class.getName()), bytecodeOwner.getConstructors().stream()
                .flatMap(constructor -> constructor.getConstructorCallsFromSelf().stream())
                .map(call -> call.getTargetOwner().getName()).collect(java.util.stream.Collectors.toSet()));
        assertEquals(List.of("java.util.Objects.requireNonNull(java.lang.Object)"),
                bytecodeOwner.getConstructors().stream()
                        .flatMap(constructor -> constructor.getMethodCallsFromSelf().stream())
                        .map(call -> call.getTarget().getFullName()).sorted().toList(),
                "cold construction only checks/stores the enclosing instance and initializes ring true");
        var constructions = productionClasses().stream()
                .flatMap(caller -> caller.getConstructorCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner().getName().equals(owner.getName())).toList();
        assertEquals(1, constructions.size(), "one cold owner is constructed per manager");
        assertEquals(AudioManager.class.getName(), constructions.getFirst().getOriginOwner().getName());
        String manager = Files.readString(AUDIO_ROOT.resolve("AudioManager.java"));
        String logical = methodBody(manager, "private final class LogicalPublication");
        assertTrue(logical.replaceAll("\\s+", "").startsWith("privatebooleanringLeft=true;"));
        assertTrue(logical.contains("private int logicalRestorePublications;"), "count starts at Java's zero default");
        assertEquals("returnlogicalPublication.captureLogicalSnapshot();",
                methodBody(manager, "public AudioLogicalSnapshot captureLogicalSnapshot()").replaceAll("\\s+", ""));
        assertEquals("returnlogicalPublication.restoreLogicalSnapshotNow(snapshot,preservePresentation);",
                methodBody(manager, "private boolean restoreLogicalSnapshotNow(").replaceAll("\\s+", ""));
        assertEquals("logicalPublication.publishHeldRestoreLedger(selected,publishedBindings);",
                methodBody(manager, "private void publishHeldRestoreLedger(").replaceAll("\\s+", ""));
        assertEquals("AudioManager.this.playGameSfxResolved(ringLeft?GameSound.RING_LEFT:GameSound.RING_RIGHT,pitch);ringLeft=!ringLeft;",
                methodBody(logical, "private void playFallbackRing(").replaceAll("\\s+", ""));
        String capture = methodBody(logical, "private AudioLogicalSnapshot captureLogicalSnapshot()");
        assertTrue(capture.indexOf("captureSoundBindings()") < capture.indexOf("currentRingLeft()"));
        assertTrue(capture.indexOf("currentRingLeft()") < capture.indexOf("commandTimeline.currentFrame()"));
        assertTrue(capture.indexOf("shadowProducer.snapshot()") < capture.indexOf("shadowRequestService.snapshot()"));
        String eager = methodBody(logical, "private boolean restoreLogicalSnapshotNow(");
        assertTrue(eager.indexOf("sourcePublication.copySoundBindings()") < eager.indexOf("try {"));
        assertTrue(eager.contains("catch (RuntimeException failure)"));
        assertTrue(eager.indexOf("sourcePublication.restoreSoundBindings(snapshot.donorBindings())")
                < eager.indexOf("logicalRestorePublications++"));
        assertTrue(eager.indexOf("failure.addSuppressed(rollbackFailure)")
                < eager.indexOf("AudioDiagnosticObserverException.rethrowIfPresent(failure)"));
        assertEquals("logicalRestorePublications++;ringLeft=selected.ringLeft();commandTimeline.restoreCursor(selected.commandTimelineFrame(),selected.commandTimelineNextOrder());sourcePublication.restoreSoundBindings(publishedBindings);",
                methodBody(logical, "private void publishHeldRestoreLedger(").replaceAll("\\s+", ""));
    }

    @Test
    void presentationBindingOwnsCompleteColdAssemblyAndOpaquePhysicalDecisions() throws Exception {
        var binding = AudioManager.class.getDeclaredField("presentationBinding");
        int modifiers = binding.getModifiers();
        assertTrue(java.lang.reflect.Modifier.isPrivate(modifiers));
        assertTrue(java.lang.reflect.Modifier.isFinal(modifiers));
        assertFalse(java.lang.reflect.Modifier.isStatic(modifiers));
        Class<?> owner = binding.getType();
        assertEquals(AudioManager.class, owner.getEnclosingClass());
        assertTrue(java.lang.reflect.Modifier.isPrivate(owner.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isFinal(owner.getModifiers()));
        assertFalse(java.lang.reflect.Modifier.isStatic(owner.getModifiers()));
        Set<String> fields = Set.of("shadowCommands", "shadowFactory", "shadowResolver",
                "shadowRegistry", "shadowProducer", "shadowSmpsSession", "shadowRequestService",
                "shadowFrameRate", "shadowParity", "shadowTuning", "nativeCompatiblePcmCapture",
                "nativeCompatiblePcmSessions", "standaloneTuning", "standaloneFrameRate",
                "presentationCoordFlagHandlers", "presentationCoordHandlerGameIds",
                "presentationSink", "presentationSpeakerFailed");
        assertEquals(fields, Arrays.stream(owner.getDeclaredFields())
                .filter(field -> !field.isSynthetic()).map(java.lang.reflect.Field::getName)
                .collect(java.util.stream.Collectors.toSet()));
        for (String field : fields) {
            assertThrows(NoSuchFieldException.class, () -> AudioManager.class.getDeclaredField(field));
        }
        List<String> foreignMutationsOrSourceReads = new ArrayList<>();
        for (JavaClass caller : productionClasses()) {
            caller.getFieldAccessesFromSelf().stream()
                    .filter(access -> access.getTargetOwner().getName().equals(owner.getName()))
                    .filter(access -> fields.contains(access.getTarget().getName()))
                    .filter(access -> !access.getOriginOwner().getName().equals(owner.getName()))
                    .filter(access -> access.getAccessType()
                            == com.tngtech.archunit.core.domain.JavaFieldAccess.AccessType.SET
                            || access.getTarget().getName().equals("presentationCoordHandlerGameIds")
                            || access.getOriginOwner().getName().startsWith(
                                    AudioManager.class.getName() + "$SourcePublication"))
                    .map(Object::toString).forEach(foreignMutationsOrSourceReads::add);
        }
        assertEquals(List.of(), foreignMutationsOrSourceReads);
        JavaClass bytecodeOwner = productionClasses().get(owner);
        assertEquals(Set.of(Object.class.getName(), java.util.LinkedHashSet.class.getName()),
                bytecodeOwner.getConstructors().stream()
                        .flatMap(constructor -> constructor.getConstructorCallsFromSelf().stream())
                        .map(call -> call.getTargetOwner().getName())
                        .collect(java.util.stream.Collectors.toSet()), "binding construction only initializes storage");
        assertEquals(List.of("java.util.Objects.requireNonNull(java.lang.Object)"),
                bytecodeOwner.getConstructors().stream()
                        .flatMap(constructor -> constructor.getMethodCallsFromSelf().stream())
                        .map(call -> call.getTarget().getFullName()).sorted().toList(),
                "javac checks the implicit enclosing instance; construction invokes no callbacks");
        String preparation = owner.getName() + "$PresentationCoordHandlerPreparation";
        assertTrue(productionClasses().stream().flatMap(caller -> caller.getMethodCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner().getName().equals(preparation))
                .allMatch(call -> call.getOriginOwner().getName().equals(owner.getName())),
                "only binding interprets the opaque coordination preparation");
    }

    @Test
    void sourcePublicationOwnsOneCompleteColdManagerLifetimeNamespace() throws Exception {
        var publication = AudioManager.class.getDeclaredField("sourcePublication");
        int modifiers = publication.getModifiers();
        assertTrue(java.lang.reflect.Modifier.isPrivate(modifiers));
        assertTrue(java.lang.reflect.Modifier.isFinal(modifiers));
        assertFalse(java.lang.reflect.Modifier.isStatic(modifiers));
        Class<?> owner = publication.getType();
        assertEquals(AudioManager.class, owner.getEnclosingClass());
        assertTrue(java.lang.reflect.Modifier.isPrivate(owner.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isFinal(owner.getModifiers()));
        Set<String> fields = Set.of("baseAudioSource", "donorAudioSources",
                "donorGenerationCounters", "sourceMutationInProgress",
                "donorSoundBindings", "donorMusicBindings");
        assertEquals(fields, Arrays.stream(owner.getDeclaredFields())
                .filter(field -> !field.isSynthetic())
                .map(java.lang.reflect.Field::getName)
                .collect(java.util.stream.Collectors.toSet()),
                "the source owner stores no presentation/backend/session dependencies");
        for (String name : fields) {
            assertThrows(NoSuchFieldException.class, () -> AudioManager.class.getDeclaredField(name));
        }
        Set<String> volatileFields = Arrays.stream(owner.getDeclaredFields())
                .filter(field -> java.lang.reflect.Modifier.isVolatile(field.getModifiers()))
                .map(java.lang.reflect.Field::getName)
                .collect(java.util.stream.Collectors.toSet());
        assertEquals(Set.of("baseAudioSource", "donorAudioSources", "donorGenerationCounters"), volatileFields);
        List<String> foreignAccesses = new ArrayList<>();
        for (JavaClass caller : productionClasses()) {
            caller.getFieldAccessesFromSelf().stream()
                    .filter(access -> access.getTargetOwner().getName().equals(owner.getName()))
                    .filter(access -> fields.contains(access.getTarget().getName()))
                    .filter(access -> !access.getOriginOwner().getName().equals(owner.getName()))
                    .map(Object::toString).forEach(foreignAccesses::add);
        }
        assertTrue(foreignAccesses.isEmpty(), () -> "source state accessed outside its owner: " + foreignAccesses);
        var matchedIngress = AudioManager.class.getDeclaredMethod("installMatchedSource",
                com.openggf.data.Rom.class, GameAudioProfile.class, AudioRules.class);
        assertEquals(java.lang.reflect.Modifier.SYNCHRONIZED, matchedIngress.getModifiers(),
                "the matched-source ingress uses the existing manager monitor without extending the creator API");
        assertEquals(void.class, matchedIngress.getReturnType());
        var matchedOperation = owner.getDeclaredMethod("installMatchedSource",
                com.openggf.data.Rom.class, GameAudioProfile.class, AudioRules.class);
        assertEquals(java.lang.reflect.Modifier.PRIVATE, matchedOperation.getModifiers());
        String manager = Files.readString(AUDIO_ROOT.resolve("AudioManager.java"));
        java.util.function.UnaryOperator<String> compact = text -> text.replaceAll("\\s+", "");
        assertEquals("sourcePublication.installMatchedSource(rom,audioProfile,rules);",
                compact.apply(methodBody(manager, "synchronized void installMatchedSource(")));
        String operation = compact.apply(methodBody(
                methodBody(manager, "private final class SourcePublication"),
                "private void installMatchedSource("));
        assertTrue(operation.startsWith("beginSourceMutation();try{Objects.requireNonNull(rules,\"rules\");BaseAudioSourceprevious=baseAudioSource;"
                        + "if(previous.profile()==audioProfile&&previous.rom()==rom&&rules.equals(previous.rules())){return;}"),
                "mutation admission precedes even the identical or absent pair no-op");
        for (String boundary : List.of("nextGeneration(", "createSmpsLoader(", "loadDac(",
                "getSequencerConfig(", "prepareBaseCoordination(", "applyBaseCoordination(",
                "publishPresentationCoordHandlers(", "baseAudioSource=newBaseAudioSource(",
                "mutatorMusicIntent(AudioMutatorAccess.Kind.SOURCE,0)", "profilePublished(")) {
            assertEquals(1, operation.split(Pattern.quote(boundary), -1).length - 1, boundary);
        }
        assertTrue(operation.endsWith("}finally{endSourceMutation();}"));
    }

    @Test
    void sourcePublicationKeepsTheExactReviewedRomDependencyDelta() throws Exception {
        // Read the unchanged underlying rule, never enable frozen-store writes.
        // The strict frozen check remains separate: solved records otherwise
        // request a save before ArchUnit can report the replacement identities.
        Class<?> rules = Class.forName("com.openggf.tests.TestArchUnitRules");
        var ruleField = rules.getDeclaredField("low_level_layers_do_not_depend_on_runtime_layers");
        ruleField.setAccessible(true);
        Object frozen = ruleField.get(null);
        var delegateField = frozen.getClass().getDeclaredField("delegate");
        delegateField.setAccessible(true);
        var rule = (com.tngtech.archunit.lang.ArchRule) delegateField.get(frozen);
        java.util.function.UnaryOperator<String> normalize = value ->
                value.replaceAll("\\(([^():]+\\.java):[0-9]+\\)", "($1:0)");
        List<String> stored = Files.readAllLines(Path.of("src/test/resources/archunit/frozen/40afa018-d450-4b84-8cb9-d539d75d8062"))
                .stream().map(normalize).sorted().toList();
        List<String> live = rule.evaluate(productionClasses()).getFailureReport().getDetails()
                .stream().map(normalize).sorted().toList();
        Set<String> removed = new java.util.TreeSet<>(stored);
        removed.removeAll(live);
        Set<String> added = new java.util.TreeSet<>(live);
        added.removeAll(stored);
        System.out.println("SourcePublication live low-level records: " + live.size()
                + "\nRemoved: " + removed + "\nAdded: " + added);
        // These are the existing ROM dependencies whose signatures now carry a
        // rules value. Pin the rest of the inherited debt byte for byte.
        List<String> reviewedDelta = List.of(
                "Constructor <com.openggf.audio.AudioManager$BaseAudioSource.<init>(com.openggf.data.Rom, com.openggf.audio.GameAudioProfile, com.openggf.audio.AudioRules, com.openggf.audio.smps.SmpsLoader, com.openggf.audio.smps.DacData, com.openggf.audio.smps.SmpsSequencerConfig, long)> has parameter of type <com.openggf.data.Rom> in (AudioManager.java:0)",
                "Method <com.openggf.audio.AudioManager$SourcePublication.reinstallsInstalledSource(com.openggf.audio.GameAudioProfile, com.openggf.audio.AudioRules, com.openggf.data.Rom)> has parameter of type <com.openggf.data.Rom> in (AudioManager.java:0)",
                "Method <com.openggf.audio.AudioManager.installMatchedSource(com.openggf.data.Rom, com.openggf.audio.GameAudioProfile, com.openggf.audio.AudioRules)> has parameter of type <com.openggf.data.Rom> in (AudioManager.java:0)",
                "Method <com.openggf.audio.AudioManager$SourcePublication.installMatchedSource(com.openggf.data.Rom, com.openggf.audio.GameAudioProfile, com.openggf.audio.AudioRules)> has parameter of type <com.openggf.data.Rom> in (AudioManager.java:0)",
                "Method <com.openggf.audio.AudioManagerInternalAccess.installMatchedSource(com.openggf.audio.AudioManager, com.openggf.data.Rom, com.openggf.audio.GameAudioProfile, com.openggf.audio.AudioRules)> has parameter of type <com.openggf.data.Rom> in (AudioManagerInternalAccess.java:0)");
        assertEquals(122, stored.size());
        assertTrue(stored.containsAll(reviewedDelta));
        List<String> inherited = stored.stream().filter(value -> !reviewedDelta.contains(value)).toList();
        assertEquals(117, inherited.size());
        byte[] inheritedBytes = (String.join("\n", inherited) + "\n")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertEquals("4be3e9fcab12e742a003e335eedbb91923c21277947f671a360fc5158c3168ec", java.util.HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-256").digest(inheritedBytes)),
                "all 117 records outside the five reviewed signatures remain exact");
        assertEquals(stored, live, "live dependencies must match the exact reviewed inventory, including multiplicity");
        assertEquals(122, live.size());
    }

    @Test
    void smpsDriverRemainsTheLogicalSynthesizerWithoutPhysicalInheritance() {
        assertTrue(Synthesizer.class.isAssignableFrom(SmpsDriver.class));
        assertFalse(VirtualSynthesizer.class.isAssignableFrom(SmpsDriver.class));
    }

    @Test
    void smpsSequencerUsesItsLogicalHostWithoutDependingOnTheDriver() {
        JavaClasses classes = new ClassFileImporter()
                .importClasses(SmpsSequencer.class);

        assertTrue(SmpsSequencerHost.class.isInterface());
        assertFalse(classes.get(SmpsSequencer.class)
                        .getDirectDependenciesFromSelf().stream()
                        .anyMatch(dependency -> dependency.getTargetClass()
                                .isEquivalentTo(SmpsDriver.class)),
                "sequencers must reach driver callbacks through SmpsSequencerHost");
    }

    @Test
    void sessionBackedPresentationHasNoAuthoritativeCarrierDependency()
            throws IOException {
        Set<String> compatibilityTypes = Set.of(
                "com.openggf.audio.presentation.SmpsCompositeVoice");
        JavaClasses authoritative = new ClassFileImporter().importClasses(
                AudioPresentationProducer.class,
                AudioPresentationMixer.class,
                AudioPresentationSnapshot.class,
                AudioPresentationSessionCommandApplier.class,
                PcmPresentationVoice.class);
        List<String> dependencies = authoritative.stream()
                .flatMap(owner -> owner.getDirectDependenciesFromSelf()
                        .stream())
                .filter(dependency -> compatibilityTypes.contains(
                        dependency.getTargetClass().getFullName()))
                .map(Dependency::getDescription)
                .sorted()
                .toList();

        assertEquals(List.of(), dependencies,
                "authoritative producer/mixer/snapshot paths must not read "
                        + "standalone SMPS compatibility carriers");
        assertTrue(PcmPresentationVoice.class
                .isAssignableFrom(SampleBackedVoice.class));
        assertThrows(ClassNotFoundException.class, () -> Class.forName(
                "com.openggf.audio.presentation.SmpsCompositeVoice"));

        String producer = Files.readString(PRODUCTION_ROOT.resolve(
                "audio/presentation/AudioPresentationProducer.java"));
        String sessionMix = compactMethod(producer,
                "private short[] mixSessionForwardAtRate(");
        assertTrue(sessionMix.contains("smpsSession.serviceForward()"),
                "accelerated playback must interleave source services with synthesis");
        assertTrue(sessionMix.contains("smpsSession.renderFrames("));
        assertTrue(sessionMix.contains("mixer.mixPcmVoicesInPlace("));
        assertFalse(sessionMix.contains("mixer.mix("));

        String factory = Files.readString(PRODUCTION_ROOT.resolve(
                "audio/presentation/AudioPresentationSourceFactory.java"));
        String sessionMusic = compactMethod(factory,
                "MusicVoiceEntry musicSmpsFromRegistered(");
        assertTrue(sessionMusic.contains("if (smpsSession == null)"));
        assertTrue(sessionMusic.contains("prepareMusicActivation(source)"));
        assertFalse(sessionMusic.contains("SmpsCompositeVoice"));

        String registry = Files.readString(PRODUCTION_ROOT.resolve(
                "audio/presentation/AudioVoiceRegistry.java"));
        String apply = compactMethod(registry,
                "public void apply(AudioPresentationCommand command)");
        assertTrue(apply.indexOf("hasUnownedSmps(command)")
                        < apply.indexOf("applySessionMetadata(command)"),
                "session commands must reject compatibility carriers before "
                        + "the authoritative metadata path");
        String restore = compactMethod(registry,
                "public PreparedSnapshotRestore prepareSnapshotRestore(");
        assertTrue(restore.indexOf("validateAuthoritativeSnapshot(snapshot)")
                        < restore.indexOf("resolver.beginDiagnosticTransaction()"),
                "carrier snapshots must fail before dependency recreation");
        assertFalse(registry.contains("standaloneSmps"));
    }

    @Test
    void sessionCompositionStoresNoPortAndOwnsTheOnlyComposedDriverFactory() {
        Class<?> access = Arrays.stream(
                        SmpsDriverSession.class.getDeclaredClasses())
                .filter(type -> type.getSimpleName().equals(
                        "SmpsSessionSynthesizerAccess"))
                .findFirst()
                .orElseThrow();
        assertEquals(List.of(), Arrays.stream(access.getDeclaredFields())
                .filter(field -> field.getGenericType().getTypeName()
                        .contains(SmpsPhysicalPort.class.getName()))
                .map(field -> field.getName() + ":"
                        + field.getGenericType().getTypeName())
                .toList(),
                "session logical access must resolve each ephemeral port "
                        + "from the current scoped epoch");

        JavaClasses production = productionClasses();
        List<String> foreignFactories = production.stream()
                .flatMap(owner -> owner.getMethodCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner()
                        .isEquivalentTo(SmpsDriver.class))
                .filter(call -> call.getName().equals(
                        "createSessionDriver"))
                .filter(call -> !call.getOriginOwner()
                        .isEquivalentTo(SmpsDriverSession.class))
                .map(JavaMethodCall::getDescription)
                .sorted()
                .toList();
        assertEquals(List.of(), foreignFactories,
                "only the session composition root may create a driver "
                        + "without a private chip pair");
    }

    @Test
    void logicalSnapshotHasNoPhysicalStateField() {
        assertEquals(List.of(), Arrays.stream(
                        SmpsDriverSnapshot.class.getRecordComponents())
                .filter(component -> component.getType()
                                == SmpsPhysicalDevice.Snapshot.class
                        || component.getType().getName().startsWith(
                                "com.openggf.audio.synth.VirtualSynthesizer"))
                .map(component -> component.getName() + ":"
                        + component.getType().getName())
                .toList());
    }

    @Test
    void presentationCannotConstructPrivateChipPairsOrStorePhysicalPorts()
            throws IOException {
        String presentation = Files.walk(PRODUCTION_ROOT.resolve(
                        "audio/presentation"))
                .filter(path -> path.toString().endsWith(".java"))
                .sorted()
                .map(path -> {
                    try {
                        return Files.readString(path);
                    } catch (IOException failure) {
                        throw new IllegalStateException(failure);
                    }
                })
                .reduce("", String::concat);
        assertFalse(presentation.contains("new VirtualSynthesizer"));
        assertFalse(presentation.matches(
                "(?s).*new\\s+SmpsDriver\\s*\\(.*"));
        assertEquals(List.of(), Arrays.stream(SmpsDriver.class
                        .getDeclaredFields())
                .filter(field -> field.getType()
                        == SmpsPhysicalPort.class)
                .map(field -> field.getName() + ":"
                        + field.getType().getName())
                .toList());
    }

    @Test
    void logicalSnapshotsAndVoicesCannotRenderOrOwnPhysicalState() {
        assertEquals(List.of(), Arrays.stream(
                        SmpsDriverSnapshot.class.getRecordComponents())
                .filter(component -> component.getType()
                        == VirtualSynthesizer.Snapshot.class)
                .map(component -> component.getName() + ":"
                        + component.getType().getName())
                .toList());
        assertThrows(ClassNotFoundException.class, () -> Class.forName(
                "com.openggf.audio.presentation.SmpsCompositeVoice"));
    }

    private static String compactMethod(String source, String marker) {
        String body = methodBody(sanitizedSource(source), marker);
        if (body == null) {
            throw new AssertionError("missing guarded method " + marker);
        }
        return body.replaceAll("\\s+", " ");
    }

    @Test
    void smpsOwnershipDetectorRejectsRepresentativeHotPathRegressions() {
        Map<String, String> sources = representativeSafeSmpsSources();
        sources.put("audio/smps/DacData.java",
                "public byte[] rawSample() { return bytes; }");
        sources.put("audio/smps/SmpsProgramView.java",
                "public int[] rawPointers();");
        sources.put("audio/presentation/AudioPresentationSourceFactory.java",
                "void freshSource() {} void copyDac() {} "
                        + "void newSequencer() { SmpsSourceDescriptor.from(data); }");
        sources.put("audio/presentation/AudioPresentationCommandResolver.java",
                "private Object resolveSmpsSfxCommand() { loadNow(); "
                        + "factory.findRegisteredSmpsSfxAsset(key, generation); } "
                        + "private Object loadNow() { return loader.load(); }");
        sources.put("audio/presentation/AudioVoiceRegistry.java",
                "private void addSmpsSfxToOwner() { "
                        + "captureLiveCommandMutation(); }");
        sources.put("audio/driver/SmpsDriver.java",
                "public void commitSfxAdmission() { "
                        + "hasChipWriteObserver(); "
                        + "captureLiveCommandMutation(); }");
        sources.put("audio/AudioManager.java",
                safeAudioManagerClassificationMethods()
                        + " private boolean ensureRegisteredSmpsSfx() { "
                        + "loadAsset(); catalog.findRegisteredSmpsSfxAsset(); "
                        + "return true; } "
                        + "private Object loadAsset() { "
                        + "return source.loader().loadSfx(1); }");

        assertEquals(List.of(
                "public raw DAC array @ audio/smps/DacData.java",
                "public raw SMPS array @ audio/smps/SmpsProgramView.java",
                "freshSource/copyDac @ audio/presentation/AudioPresentationSourceFactory.java",
                "load before lookup @ audio/presentation/AudioPresentationCommandResolver.java",
                "load before lookup @ audio/AudioManager.java",
                "retired registry SMPS owner method @ audio/presentation/AudioVoiceRegistry.java",
                "warmed descriptor materialization @ audio/presentation/AudioPresentationSourceFactory.java",
                "unguarded driver snapshot @ audio/driver/SmpsDriver.java"),
                smpsOwnershipViolations(sources));
    }

    @Test
    void productionSmpsOwnershipKeepsAssetWorkOutOfTheWarmedPath()
            throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        for (String relative : List.of(
                "audio/smps/DacData.java",
                "audio/smps/SmpsProgramView.java",
                "audio/AudioManager.java",
                "audio/presentation/AudioPresentationSourceFactory.java",
                "audio/presentation/AudioPresentationCommandResolver.java",
                "audio/presentation/AudioVoiceRegistry.java",
                "audio/driver/SmpsDriver.java")) {
            sources.put(relative,
                    Files.readString(PRODUCTION_ROOT.resolve(relative)));
        }
        assertEquals(List.of(), smpsOwnershipViolations(sources));
    }

    @Test
    void smpsOwnershipDetectorFailsClosedOnRenamedMethods() {
        Map<String, String> sources = representativeSafeSmpsSources();
        sources.put("audio/AudioManager.java",
                safeAudioManagerClassificationMethods().replace(
                        "ensureRegisteredSmpsSfx(", "renamedOwner(")
                        + " private boolean renamedOwner() { return true; }");
        sources.put("audio/driver/SmpsDriver.java",
                "public void renamedAdmission() {}");

        List<String> violations = smpsOwnershipViolations(sources);

        assertTrue(violations.contains(
                "missing method ensureRegisteredSmpsSfx( @ audio/AudioManager.java"));
        assertTrue(violations.contains(
                "missing method commitSfxAdmission( @ audio/driver/SmpsDriver.java"));
    }

    @Test
    void smpsOwnershipDetectorIgnoresCommentsAndRequiresObserverControlFlow() {
        Map<String, String> sources = representativeSafeSmpsSources();
        sources.put("audio/driver/SmpsDriver.java",
                "public void commitSfxAdmission() { "
                        + "String lie = \"hasChipWriteObserver() ? \"; "
                        + "// captureLiveCommandMutation()\n"
                        + "captureLiveCommandMutation(); }");

        assertTrue(smpsOwnershipViolations(sources).contains(
                "unguarded driver snapshot @ audio/driver/SmpsDriver.java"));
    }

    @Test
    void lookupMemoKeepsIdenticalBodiesInDifferentSourceGraphsIndependent() {
        String root = "private void root() { helper(); source.loader().loadSfx(1); } ";
        String safe = root + "private void helper() { catalog.findRegisteredSmpsSfxAsset(); }";
        String unsafe = root + "private void helper() { }";
        assertTrue(lookupPrecedesEveryLoad(safe, "root"));
        assertFalse(lookupPrecedesEveryLoad(unsafe, "root"));
        assertTrue(lookupPrecedesEveryLoad(safe, "root"));
    }

    @Test
    void smpsOwnershipDetectorRejectsPublicAndExtractedLoadBeforeLookup() {
        for (String mutation : List.of(
                "source.loader().loadSfx(sfxName); "
                        + "ensureRegisteredSmpsSfx();",
                "loadBeforeOwner(); ensureRegisteredSmpsSfx(); "
                        + "} private final void loadBeforeOwner() { "
                        + "source.loader().loadSfx(7);",
                "this.source.loader().loadSfx(7); "
                        + "ensureRegisteredSmpsSfx();")) {
            Map<String, String> sources = representativeSafeSmpsSources();
            sources.put("audio/AudioManager.java",
                    safeAudioManagerClassificationMethods().replace(
                            "ensureRegisteredSmpsSfx(); } "
                                    + "public void playSfx(GameSound",
                            mutation + " } public void playSfx(GameSound")
                            + " private synchronized boolean "
                            + "ensureRegisteredSmpsSfx() { "
                            + "catalog.findRegisteredSmpsSfxAsset(); "
                            + "return source.loader().loadSfx(1) != null; }");

            assertTrue(smpsOwnershipViolations(sources).contains(
                    "load before lookup @ audio/AudioManager.java"),
                    mutation);
        }
    }

    @Test
    void observerGuardRejectsEveryUnconditionalOrExtractedCapture() {
        for (String driver : List.of(
                "public void commitSfxAdmission() { Object state = "
                        + "hasChipWriteObserver() ? "
                        + "captureLiveCommandMutation() : null; "
                        + "captureLiveCommandMutation(); }",
                "public synchronized void commitSfxAdmission() { "
                        + "captureFallback(); } private final void "
                        + "captureFallback() { captureLiveCommandMutation(); }")) {
            Map<String, String> sources = representativeSafeSmpsSources();
            sources.put("audio/driver/SmpsDriver.java", driver);

            assertTrue(smpsOwnershipViolations(sources).contains(
                    "unguarded driver snapshot @ audio/driver/SmpsDriver.java"),
                    driver);
        }
    }

    @Test
    void lookupGuardTraversesUnsafeLaterOverloadsAndThrowsHelpers() {
        for (String helperDeclarations : List.of(
                "private void classify(int id) { "
                        + "catalog.findRegisteredSmpsSfxAsset(); "
                        + "source.loader().loadSfx(id); } "
                        + "private void classify(String name) { "
                        + "source.loader().loadSfx(name); }",
                "private final synchronized void classify(int id) "
                        + "throws IOException { "
                        + "source.loader().loadSfx(id); }")) {
            Map<String, String> sources = representativeSafeSmpsSources();
            sources.put("audio/AudioManager.java",
                    safeAudioManagerClassificationMethods().replace(
                            "ensureRegisteredSmpsSfx(); } "
                                    + "public void playSfx(GameSound",
                            "classify(7); ensureRegisteredSmpsSfx(); } "
                                    + "public void playSfx(GameSound")
                            + helperDeclarations
                            + " private boolean ensureRegisteredSmpsSfx() { "
                            + "catalog.findRegisteredSmpsSfxAsset(); "
                            + "return source.loader().loadSfx(1) != null; }");

            assertTrue(smpsOwnershipViolations(sources).contains(
                    "load before lookup @ audio/AudioManager.java"),
                    helperDeclarations);
        }
    }

    @Test
    void observerGuardRejectsNonPositiveConditionsAndRegistryHelpers() {
        for (String driver : List.of(
                "public void commitSfxAdmission() { if "
                        + "(!hasChipWriteObserver()) { "
                        + "captureLiveCommandMutation(); } }",
                "public void commitSfxAdmission() { if "
                        + "(hasChipWriteObserver() || true) { "
                        + "captureLiveCommandMutation(); } }",
                "public void commitSfxAdmission() { Object state = "
                        + "!hasChipWriteObserver() ? "
                        + "captureLiveCommandMutation() : null; }")) {
            Map<String, String> sources = representativeSafeSmpsSources();
            sources.put("audio/driver/SmpsDriver.java", driver);
            assertTrue(smpsOwnershipViolations(sources).contains(
                    "unguarded driver snapshot @ audio/driver/SmpsDriver.java"),
                    driver);
        }

        Map<String, String> registryMutation = representativeSafeSmpsSources();
        registryMutation.put("audio/presentation/AudioVoiceRegistry.java",
                "private void addSmpsSfxToOwner() { captureHelper(); } "
                        + "private final void captureHelper() throws IOException { "
                        + "captureLiveCommandMutation(); }");
        assertTrue(smpsOwnershipViolations(registryMutation).contains(
                "retired registry SMPS owner method @ "
                        + "audio/presentation/AudioVoiceRegistry.java"));
    }

    @Test
    void observerGuardTraversesAllDriverHelperOverloads() {
        Map<String, String> sources = representativeSafeSmpsSources();
        sources.put("audio/driver/SmpsDriver.java",
                "public void commitSfxAdmission() { captureHelper(1); } "
                        + "private void captureHelper(int id) { } "
                        + "private void captureHelper(String id) "
                        + "throws IOException { captureLiveCommandMutation(); }");

        assertTrue(smpsOwnershipViolations(sources).contains(
                "unguarded driver snapshot @ audio/driver/SmpsDriver.java"));
    }

    @Test
    void lookupGuardTraversesAnnotatedHelpersIncludingArgumentsAndStacks() {
        for (String declaration : List.of(
                "@Deprecated private void annotatedLoad() { "
                        + "source.loader().loadSfx(7); }",
                "@SuppressWarnings(value = \"unchecked\") @Deprecated "
                        + "private final synchronized void annotatedLoad() "
                        + "throws IOException { source.loader().loadSfx(7); }",
                "@Outer(value = @Inner(factory(\"unsafe\"))) @Deprecated "
                        + "private void annotatedLoad() { "
                        + "source.loader().loadSfx(7); }")) {
            Map<String, String> sources = representativeSafeSmpsSources();
            sources.put("audio/AudioManager.java",
                    safeAudioManagerClassificationMethods().replace(
                            "ensureRegisteredSmpsSfx(); } "
                                    + "public void playSfx(GameSound",
                            "annotatedLoad(); ensureRegisteredSmpsSfx(); } "
                                    + "public void playSfx(GameSound")
                            + declaration
                            + " private boolean ensureRegisteredSmpsSfx() { "
                            + "catalog.findRegisteredSmpsSfxAsset(); "
                            + "return source.loader().loadSfx(1) != null; }");

            assertTrue(smpsOwnershipViolations(sources).contains(
                    "load before lookup @ audio/AudioManager.java"),
                    declaration);
        }
    }

    @Test
    void observerGuardTraversesUnsafeAnnotatedDriverHelpers() {
        for (String declaration : List.of(
                "@Deprecated private void annotatedCapture() { "
                        + "captureLiveCommandMutation(); }",
                "@SuppressWarnings(value = \"unchecked\") @Deprecated "
                        + "private final void annotatedCapture() "
                        + "throws IOException { "
                        + "captureLiveCommandMutation(); }",
                "@Outer(value = @Inner(factory(\"unsafe\"))) @Deprecated "
                        + "private void annotatedCapture() { "
                        + "captureLiveCommandMutation(); }")) {
            Map<String, String> sources = representativeSafeSmpsSources();
            sources.put("audio/driver/SmpsDriver.java",
                    "public void commitSfxAdmission() { "
                            + "annotatedCapture(); } " + declaration);

            assertTrue(smpsOwnershipViolations(sources).contains(
                    "unguarded driver snapshot @ audio/driver/SmpsDriver.java"),
                    declaration);
        }
    }

    @Test
    void registryGuardRejectsEveryCaptureEvenUnderPositiveObserverGate() {
        for (String registry : List.of(
                "private void addSmpsSfxToOwner() { "
                        + "captureLiveCommandMutation(); }",
                "private void addSmpsSfxToOwner() { "
                        + "if (hasChipWriteObserver()) { "
                        + "captureLiveCommandMutation(); } }",
                "private void addSmpsSfxToOwner() { "
                        + "if (this.hasChipWriteObserver()) { "
                        + "annotatedCapture(); } } "
                        + "@SuppressWarnings(value = nested(\"unchecked\")) "
                        + "@Deprecated private final void annotatedCapture() "
                        + "throws IOException { "
                        + "captureLiveCommandMutation(); }")) {
            Map<String, String> sources = representativeSafeSmpsSources();
            sources.put("audio/presentation/AudioVoiceRegistry.java",
                    registry);

            assertTrue(smpsOwnershipViolations(sources).contains(
                    "retired registry SMPS owner method @ "
                            + "audio/presentation/AudioVoiceRegistry.java"),
                    registry);
        }
    }

    @Test
    void driverGuardAllowsOnlyItsExactPositiveObserverBranches() {
        for (String driver : List.of(
                "public void commitSfxAdmission() { "
                        + "if (hasChipWriteObserver()) { "
                        + "captureLiveCommandMutation(); } }",
                "public void commitSfxAdmission() { Object state = "
                        + "this.hasChipWriteObserver() "
                        + "? captureLiveCommandMutation() : null; }")) {
            Map<String, String> sources = representativeSafeSmpsSources();
            sources.put("audio/driver/SmpsDriver.java", driver);

            assertFalse(smpsOwnershipViolations(sources).contains(
                    "unguarded driver snapshot @ audio/driver/SmpsDriver.java"),
                    driver);
        }
    }

    @Test
    void warmedMaterializationGuardTraversesAnnotatedHelpers() {
        for (String forbidden : List.of(
                "SmpsSourceDescriptor.from(data);",
                "data.getData();",
                "describeSfx(data);")) {
            Map<String, String> sources = representativeSafeSmpsSources();
            sources.put(
                    "audio/presentation/AudioPresentationSourceFactory.java",
                    "private void newSequencer() { materialize(); } "
                            + "@SuppressWarnings(value = nested(\"unsafe\")) "
                            + "@Deprecated private final void materialize() { "
                            + forbidden + " }");

            assertTrue(smpsOwnershipViolations(sources).contains(
                    "warmed descriptor materialization @ "
                            + "audio/presentation/AudioPresentationSourceFactory.java"),
                    forbidden);
        }
    }

    @Test
    void lookupGuardRejectsMutuallyExclusiveLookupAndLoadBranches() {
        Map<String, String> resolverMutation = representativeSafeSmpsSources();
        resolverMutation.put(
                "audio/presentation/AudioPresentationCommandResolver.java",
                "private Object resolveSmpsSfxCommand() { "
                        + "if (catalogReady) { "
                        + "factory.findRegisteredSmpsSfxAsset(); "
                        + "} else { return loader.load(); } return null; }");
        assertTrue(smpsOwnershipViolations(resolverMutation).contains(
                "load before lookup @ "
                        + "audio/presentation/AudioPresentationCommandResolver.java"));

        Map<String, String> managerMutation = representativeSafeSmpsSources();
        managerMutation.put("audio/AudioManager.java",
                safeAudioManagerClassificationMethods()
                        + " private boolean ensureRegisteredSmpsSfx() { "
                        + "if (catalogReady) { "
                        + "catalog.findRegisteredSmpsSfxAsset(); "
                        + "} else { return source.loader().loadSfx(1) != null; } "
                        + "return true; }");
        assertTrue(smpsOwnershipViolations(managerMutation).contains(
                "load before lookup @ audio/AudioManager.java"));
    }

    @Test
    void lookupGuardRejectsMutuallyExclusiveAnnotatedHelperBranches() {
        Map<String, String> sources = representativeSafeSmpsSources();
        sources.put(
                "audio/presentation/AudioPresentationCommandResolver.java",
                "private Object resolveSmpsSfxCommand() { "
                        + "if (catalogReady) { lookupHelper(); } "
                        + "else { return loadHelper(); } return null; } "
                        + "@Deprecated private void lookupHelper() { "
                        + "factory.findRegisteredSmpsSfxAsset(); } "
                        + "@SuppressWarnings(value = nested(\"unsafe\")) "
                        + "private Object loadHelper() { return loader.load(); }");

        assertTrue(smpsOwnershipViolations(sources).contains(
                "load before lookup @ "
                        + "audio/presentation/AudioPresentationCommandResolver.java"));
    }

    @Test
    void managerDoesNotDuplicateRomStateOutsideTheBaseSourceTuple() {
        JavaClasses classes = new ClassFileImporter()
                .importClasses(AudioManager.class);
        List<String> managerRomFields = classes.get(AudioManager.class)
                .getFields().stream()
                .filter(field -> field.getRawType().getName()
                        .equals("com.openggf.data.Rom"))
                .map(field -> field.getFullName())
                .sorted()
                .toList();

        assertEquals(List.of(), managerRomFields,
                "ROM ownership belongs to the typed BaseAudioSource tuple");
    }

    private static Map<String, String> representativeSafeSmpsSources() {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("audio/smps/DacData.java", "final class DacData {}");
        sources.put("audio/smps/SmpsProgramView.java",
                "interface SmpsProgramView {}");
        sources.put("audio/AudioManager.java",
                safeAudioManagerClassificationMethods()
                        + " private boolean ensureRegisteredSmpsSfx() { "
                        + "catalog.findRegisteredSmpsSfxAsset(); "
                        + "return source.loader().loadSfx(1) != null; }");
        sources.put("audio/presentation/AudioPresentationSourceFactory.java",
                "private void newSequencer() {}");
        sources.put("audio/presentation/AudioPresentationCommandResolver.java",
                "private Object resolveSmpsSfxCommand() { "
                        + "factory.findRegisteredSmpsSfxAsset(); "
                        + "return loader.load(); }");
        sources.put("audio/presentation/AudioVoiceRegistry.java", "");
        sources.put("audio/driver/SmpsDriver.java",
                "public void commitSfxAdmission() { Object state = "
                        + "hasChipWriteObserver() "
                        + "? captureLiveCommandMutation() : null; }");
        return sources;
    }

    private static String safeAudioManagerClassificationMethods() {
        return "public void playSfx(String sfxName, float pitch) { "
                + "ensureRegisteredSmpsSfx(); } "
                + "public void playSfx(GameSound sound, float pitch) { "
                + "playBaseSfx(); ensureRegisteredSmpsSfx(); } "
                + "public boolean playSfx(int sfxId, float pitch) { "
                + "return playBaseSfx(); } "
                + "public void playDonorSfx(String donorGameId, int sfxId) { "
                + "ensureRegisteredSmpsSfx(); }";
    }

    private static List<String> smpsOwnershipViolations(
            Map<String, String> sources) {
        List<String> violations = new ArrayList<>();
        String dac = sanitizedSource(
                source(sources, "audio/smps/DacData.java"));
        if (Pattern.compile(
                "\\bpublic\\s+(?:final\\s+)?(?:byte|short|int|long)\\[\\]"
                        + "\\s+\\w+")
                .matcher(dac).find()
                || Pattern.compile(
                "\\bpublic\\s+(?:final\\s+)?Map<[^>]*\\[\\][^>]*>")
                .matcher(dac).find()) {
            violations.add("public raw DAC array @ audio/smps/DacData.java");
        }

        String programView = sanitizedSource(source(
                sources, "audio/smps/SmpsProgramView.java"));
        if (Pattern.compile(
                "\\b(?:byte|short|int|long)\\[\\]\\s+\\w+\\s*\\(")
                .matcher(programView).find()) {
            violations.add(
                    "public raw SMPS array @ audio/smps/SmpsProgramView.java");
        }

        String factory = sanitizedSource(source(sources,
                "audio/presentation/AudioPresentationSourceFactory.java"));
        if (factory.contains("freshSource") || factory.contains("copyDac")) {
            violations.add("freshSource/copyDac @ "
                    + "audio/presentation/AudioPresentationSourceFactory.java");
        }

        String resolverSource = sanitizedSource(source(sources,
                "audio/presentation/AudioPresentationCommandResolver.java"));
        String resolver = requiredMethodBody(resolverSource,
                "resolveSmpsSfxCommand(",
                "audio/presentation/AudioPresentationCommandResolver.java",
                violations);
        if (resolver != null && !lookupPrecedesEveryLoad(
                resolverSource, "resolveSmpsSfxCommand")) {
            violations.add("load before lookup @ "
                    + "audio/presentation/AudioPresentationCommandResolver.java");
        }

        String managerSource = sanitizedSource(
                source(sources, "audio/AudioManager.java"));
        requireClassificationMethod(managerSource,
                "public void playSfx(String sfxName, float pitch)",
                "ensureRegisteredSmpsSfx(", violations);
        requireClassificationMethod(managerSource,
                "public void playSfx(GameSound sound, float pitch)",
                "ensureRegisteredSmpsSfx(", violations);
        requireClassificationMethod(managerSource,
                "public boolean playSfx(int sfxId, float pitch)",
                "playBaseSfx(", violations);
        requireClassificationMethod(managerSource,
                "public void playDonorSfx(String donorGameId, int sfxId)",
                "ensureRegisteredSmpsSfx(", violations);
        String managerOwner = requiredMethodBody(managerSource,
                "ensureRegisteredSmpsSfx(", "audio/AudioManager.java",
                violations);
        if (managerOwner != null && !lookupPrecedesEveryLoad(
                managerSource, "ensureRegisteredSmpsSfx")) {
            violations.add("load before lookup @ audio/AudioManager.java");
        }
        Map<MethodSignature, String> managerMethods = methodBodies(managerSource);
        Set<String> managerRelevantMethods =
                lookupRelevantMethods(managerMethods);
        for (String marker : List.of(
                "public void playSfx(String sfxName, float pitch)",
                "public void playSfx(GameSound sound, float pitch)",
                "public boolean playSfx(int sfxId, float pitch)",
                "public void playDonorSfx(String donorGameId, int sfxId)")) {
            String route = methodBody(managerSource, marker);
            if (route != null && !inspectLookupOrder(
                    route, managerMethods, managerRelevantMethods,
                    false, new HashSet<>()).valid()
                    && !violations.contains(
                    "load before lookup @ audio/AudioManager.java")) {
                violations.add("load before lookup @ audio/AudioManager.java");
            }
        }

        String registrySource = sanitizedSource(source(sources,
                "audio/presentation/AudioVoiceRegistry.java"));
        if (methodBody(registrySource, "addSmpsSfxToOwner(") != null) {
            violations.add("retired registry SMPS owner method @ "
                    + "audio/presentation/AudioVoiceRegistry.java");
        }

        String instantiation = requiredMethodBody(factory, "newSequencer(",
                "audio/presentation/AudioPresentationSourceFactory.java",
                violations);
        if (instantiation != null
                && reachableContainsAny(factory, "newSequencer", List.of(
                "SmpsSourceDescriptor.from(", "getData()",
                "describeSfx("))) {
            violations.add("warmed descriptor materialization @ "
                    + "audio/presentation/AudioPresentationSourceFactory.java");
        }

        String driverSource = sanitizedSource(source(sources,
                "audio/driver/SmpsDriver.java"));
        String driver = requiredMethodBody(driverSource,
                "commitSfxAdmission(", "audio/driver/SmpsDriver.java",
                violations);
        if (driver != null && !observerSafeReachable(
                driverSource, "commitSfxAdmission", true)) {
            violations.add("unguarded driver snapshot @ "
                    + "audio/driver/SmpsDriver.java");
        }
        return List.copyOf(violations);
    }

    private static String source(
            Map<String, String> sources, String path) {
        String source = sources.get(path);
        if (source == null) {
            throw new AssertionError("missing guard source " + path);
        }
        return source;
    }

    private static void requireClassificationMethod(
            String source, String marker, String ownerCall,
            List<String> violations) {
        String path = "audio/AudioManager.java";
        String body = requiredMethodBody(source, marker, path, violations);
        boolean delegatedGameSoundClassification = marker.contains(
                "playSfx(GameSound sound, float pitch)")
                && body != null
                && classifiesThroughDelegate(source, body,
                        "playGameSfxResolved(");
        if (body != null
                && !classifiesThroughDelegate(source, body, ownerCall)
                && !delegatedGameSoundClassification) {
            violations.add("classification bypass " + marker + " @ " + path);
        }
    }

    /**
     * True when the entry point performs the classification call itself or
     * forwards to a private overload that does.
     *
     * <p>A public entry point is allowed to share its body with a sibling
     * request shape by delegating to one private overload -- the S2 secondary
     * request route does exactly that. What the guard protects is that the
     * classification owner is still called before the request leaves the
     * manager, so the search follows local calls rather than reading only the
     * entry point's own text.
     */
    private static boolean classifiesThroughDelegate(
            String source, String body, String ownerCall) {
        Map<MethodSignature, String> methods = methodBodies(source);
        Set<String> visited = new HashSet<>();
        Deque<String> pending = new ArrayDeque<>();
        pending.push(body);
        int inspected = 0;
        while (!pending.isEmpty() && inspected++ < CLASSIFICATION_HOP_LIMIT) {
            String current = pending.pop();
            if (current.contains(ownerCall)) {
                return true;
            }
            for (String method : methodNames(methods)) {
                if (!visited.add(method)) {
                    continue;
                }
                if (localCallPattern(method).matcher(current).find()) {
                    for (Map.Entry<MethodSignature, String> target
                            : methodsNamed(methods, method)) {
                        pending.push(target.getValue());
                    }
                }
            }
        }
        return false;
    }

    /** Bounds the delegation walk so the guard cannot run away on a cycle. */
    private static final int CLASSIFICATION_HOP_LIMIT = 64;

    private static String requiredMethodBody(
            String source, String marker, String path,
            List<String> violations) {
        String body = methodBody(source, marker);
        if (body == null) {
            violations.add("missing method " + marker + " @ " + path);
        }
        return body;
    }

    /** The body without its leading take-back, which TestAudioManagerTakesPresentationBackGuard enforces. */
    private static String methodBody(String source, String marker) {
        int markerIndex = source.indexOf(marker);
        if (markerIndex < 0) {
            return null;
        }
        int open = source.indexOf('{', markerIndex + marker.length());
        if (open < 0) {
            return null;
        }
        int depth = 0;
        for (int index = open; index < source.length(); index++) {
            char character = source.charAt(index);
            if (character == '{') {
                depth++;
            } else if (character == '}' && --depth == 0) {
                return source.substring(open + 1, index).replaceFirst("^\\s*awaitPresentation\\(\\);", "");
            }
        }
        return null;
    }

    private static boolean lookupPrecedesEveryLoad(
            String source, String rootMethod) {
        Map<MethodSignature, String> methods = methodBodies(source);
        Set<String> relevantMethods = lookupRelevantMethods(methods);
        List<Map.Entry<MethodSignature, String>> roots =
                methodsNamed(methods, rootMethod);
        return !roots.isEmpty() && roots.stream().allMatch(root ->
                inspectLookupOrder(root.getValue(), methods,
                        relevantMethods, false,
                        new HashSet<>(Set.of(root.getKey()))).valid());
    }

    /**
     * Memo for {@link #inspectLookupOrder}. The walk expands every local call
     * at every call site, so the same (body, seen, cycle-cut) state is
     * re-derived thousands of times over the manager's call graph; the result
     * is a pure function of that state, so caching it is behaviour-preserving.
     */
    private record LookupState(String body, boolean lookupSeen,
            Set<MethodSignature> activeMethods) {
    }

    private static final Map<Map<MethodSignature, String>, Map<LookupState, LookupInspection>>
            LOOKUP_MEMO = new java.util.IdentityHashMap<>();

    private static LookupInspection inspectLookupOrder(
            String body,
            Map<MethodSignature, String> methods,
            Set<String> relevantMethods,
            boolean lookupSeen,
            Set<MethodSignature> activeMethods) {
        LookupState state = new LookupState(body, lookupSeen,
                Set.copyOf(activeMethods));
        Map<LookupState, LookupInspection> memo = LOOKUP_MEMO.computeIfAbsent(
                methods, ignored -> new HashMap<>());
        LookupInspection memoised = memo.get(state);
        if (memoised != null) {
            return memoised;
        }
        LookupInspection computed = computeLookupOrder(
                body, methods, relevantMethods, lookupSeen, activeMethods);
        memo.put(state, computed);
        return computed;
    }

    private static LookupInspection computeLookupOrder(
            String body,
            Map<MethodSignature, String> methods,
            Set<String> relevantMethods,
            boolean lookupSeen,
            Set<MethodSignature> activeMethods) {
        ConditionalBranch branch = firstRelevantConditional(
                body, relevantMethods);
        if (branch == null) {
            return inspectLinearLookupOrder(
                    body, methods, relevantMethods,
                    lookupSeen, activeMethods);
        }
        String prefix = body.substring(0, branch.start())
                + branch.condition() + ";";
        LookupInspection beforeBranch = inspectLinearLookupOrder(
                prefix, methods, relevantMethods, lookupSeen,
                new HashSet<>(activeMethods));
        if (!beforeBranch.valid()) {
            return beforeBranch;
        }
        String whenTrue = branch.compatibilityCondition()
                ? maskCompatibilityLoads(branch.whenTrue())
                : branch.whenTrue();
        LookupInspection trueBranch = inspectLookupOrder(
                whenTrue, methods, relevantMethods,
                beforeBranch.lookupSeen(),
                new HashSet<>(activeMethods));
        if (!trueBranch.valid()) {
            return trueBranch;
        }
        LookupInspection falseBranch = inspectLookupOrder(
                branch.whenFalse(), methods, relevantMethods,
                beforeBranch.lookupSeen(),
                new HashSet<>(activeMethods));
        if (!falseBranch.valid()) {
            return falseBranch;
        }
        boolean everyBranchSeesLookup = trueBranch.lookupSeen()
                && falseBranch.lookupSeen();
        return inspectLookupOrder(
                body.substring(branch.end()), methods, relevantMethods,
                everyBranchSeesLookup, activeMethods);
    }

    private static LookupInspection inspectLinearLookupOrder(
            String body,
            Map<MethodSignature, String> methods,
            Set<String> relevantMethods,
            boolean lookupSeen,
            Set<MethodSignature> activeMethods) {
        List<GuardEvent> events = new ArrayList<>();
        addEvents(events, body, "findRegisteredSmpsSfxAsset(", "lookup");
        addEvents(events, body, "loader.load(", "load");
        addEvents(events, body, ".loadSfx(", "load");
        for (String method : methodNames(methods)) {
            addLocalCallEvents(events, body, method);
        }
        events.sort(Comparator.comparingInt(GuardEvent::offset));
        boolean seen = lookupSeen;
        for (GuardEvent event : events) {
            if (event.kind().equals("lookup")) {
                seen = true;
            } else if (event.kind().equals("load")) {
                if (!seen && !isExplicitCompatibilityLoad(
                        body, event.offset())) {
                    return new LookupInspection(false, seen);
                }
            } else {
                String called = event.kind().substring("call:".length());
                boolean everyTargetSeesLookup = true;
                for (Map.Entry<MethodSignature, String> target
                        : methodsNamed(methods, called)) {
                    if (activeMethods.add(target.getKey())) {
                        LookupInspection nested = inspectLookupOrder(
                                target.getValue(), methods,
                                relevantMethods, seen,
                                activeMethods);
                        activeMethods.remove(target.getKey());
                        if (!nested.valid()) {
                            return nested;
                        }
                        everyTargetSeesLookup &= nested.lookupSeen();
                    }
                }
                seen |= everyTargetSeesLookup;
            }
        }
        return new LookupInspection(true, seen);
    }

    private static ConditionalBranch firstRelevantConditional(
            String body, Set<String> relevantMethods) {
        Matcher matcher = Pattern.compile("(?<![A-Za-z0-9_$])if\\s*\\(")
                .matcher(body);
        while (matcher.find()) {
            int conditionOpen = body.indexOf('(', matcher.start());
            int conditionClose = matching(body, conditionOpen, '(', ')');
            if (conditionClose < 0) {
                return null;
            }
            int thenOpen = skipWhitespace(body, conditionClose + 1);
            if (thenOpen >= body.length() || body.charAt(thenOpen) != '{') {
                continue;
            }
            int thenClose = matching(body, thenOpen, '{', '}');
            if (thenClose < 0) {
                return null;
            }
            int end = thenClose + 1;
            String whenFalse = "";
            int elseStart = skipWhitespace(body, end);
            if (body.startsWith("else", elseStart)
                    && identifierEndsAt(body, elseStart + 4)) {
                int elseOpen = skipWhitespace(body, elseStart + 4);
                if (elseOpen < body.length()
                        && body.charAt(elseOpen) == '{') {
                    int elseClose = matching(body, elseOpen, '{', '}');
                    if (elseClose < 0) {
                        return null;
                    }
                    whenFalse = body.substring(elseOpen + 1, elseClose);
                    end = elseClose + 1;
                }
            }
            String whenTrue = body.substring(thenOpen + 1, thenClose);
            if (containsLookupEvent(whenTrue, relevantMethods)
                    || containsLookupEvent(whenFalse, relevantMethods)) {
                String condition = body.substring(
                        conditionOpen + 1, conditionClose);
                return new ConditionalBranch(
                        matcher.start(), end, condition,
                        whenTrue, whenFalse,
                        isExplicitCompatibilityCondition(condition));
            }
        }
        return null;
    }

    private static boolean containsLookupEvent(
            String body, Set<String> relevantMethods) {
        if (body.contains("findRegisteredSmpsSfxAsset(")
                || body.contains("loader.load(")
                || body.contains(".loadSfx(")) {
            return true;
        }
        return relevantMethods.stream().anyMatch(method ->
                body.contains(method) && localCallPattern(method).matcher(body).find());
    }

    private static Set<String> lookupRelevantMethods(
            Map<MethodSignature, String> methods) {
        Set<String> relevant = new HashSet<>();
        methods.forEach((signature, body) -> {
            if (containsLookupEvent(body, Set.of())) {
                relevant.add(signature.name());
            }
        });
        boolean changed;
        do {
            changed = false;
            for (Map.Entry<MethodSignature, String> method
                    : methods.entrySet()) {
                if (!relevant.contains(method.getKey().name())
                        && relevant.stream().anyMatch(name ->
                        localCallPattern(name).matcher(
                                method.getValue()).find())) {
                    changed |= relevant.add(method.getKey().name());
                }
            }
        } while (changed);
        return Set.copyOf(relevant);
    }

    private static int skipWhitespace(String source, int offset) {
        int cursor = offset;
        while (cursor < source.length()
                && Character.isWhitespace(source.charAt(cursor))) {
            cursor++;
        }
        return cursor;
    }

    private static boolean identifierEndsAt(String source, int offset) {
        return offset >= source.length()
                || !Character.isJavaIdentifierPart(source.charAt(offset));
    }

    private static boolean isExplicitCompatibilityCondition(
            String condition) {
        return condition.contains("< 0")
                || condition.contains(".isBlank(")
                || condition.contains("!hasCatalogDependencies(");
    }

    private static String maskCompatibilityLoads(String body) {
        return body.replace("loader.load(", "loader.compatibilityLoad(")
                .replace(".loadSfx(", ".compatibilityLoadSfx(");
    }

    private static boolean reachableContainsAny(
            String source, String rootMethod, List<String> tokens) {
        Map<MethodSignature, String> methods = methodBodies(source);
        return methodsNamed(methods, rootMethod).stream().anyMatch(root ->
                reachableContainsAny(root.getValue(), methods, tokens,
                        new HashSet<>(Set.of(root.getKey()))));
    }

    private static boolean reachableContainsAny(
            String body,
            Map<MethodSignature, String> methods,
            List<String> tokens,
            Set<MethodSignature> activeMethods) {
        if (tokens.stream().anyMatch(body::contains)) {
            return true;
        }
        for (Map.Entry<MethodSignature, String> method : methods.entrySet()) {
            if (!body.contains(method.getKey().name())
                    || !localCallPattern(method.getKey().name()).matcher(body).find()) {
                continue;
            }
            if (activeMethods.add(method.getKey())) {
                boolean forbidden = reachableContainsAny(
                        method.getValue(), methods, tokens, activeMethods);
                activeMethods.remove(method.getKey());
                if (forbidden) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void addEvents(
            List<GuardEvent> events, String body,
            String token, String kind) {
        int offset = body.indexOf(token);
        while (offset >= 0) {
            events.add(new GuardEvent(offset, kind));
            offset = body.indexOf(token, offset + token.length());
        }
    }

    private static void addLocalCallEvents(
            List<GuardEvent> events, String body, String method) {
        // The regex quotes the name literally. An absent substring cannot
        // match, so avoid scanning the entire body through the regex engine.
        if (!body.contains(method)) {
            return;
        }
        Matcher calls = localCallPattern(method).matcher(body);
        while (calls.find()) {
            events.add(new GuardEvent(calls.start(), "call:" + method));
        }
    }

    /**
     * Cache of the per-method call patterns. The lookup-order walk re-scans the
     * same method names across thousands of body fragments, and recompiling
     * these patterns each time dominated the guard's runtime.
     */
    private static final Map<String, Pattern> LOCAL_CALL_PATTERNS =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static Pattern localCallPattern(String method) {
        return LOCAL_CALL_PATTERNS.computeIfAbsent(method, name ->
                Pattern.compile("(?<![A-Za-z0-9_.$])(?:this\\s*\\.\\s*)?"
                        + Pattern.quote(name) + "\\s*\\("));
    }

    private static final Map<String, Map<MethodSignature, String>> METHOD_BODY_CACHE =
            new HashMap<>();

    @AfterEach
    void clearAnalysisCaches() {
        METHOD_BODY_CACHE.clear();
        METHOD_NAME_CACHE.clear();
        METHODS_NAMED_CACHE.clear();
        LOOKUP_MEMO.clear();
    }

    private static Map<MethodSignature, String> methodBodies(String source) {
        return METHOD_BODY_CACHE.computeIfAbsent(source,
                TestAudioPresentationArchitectureGuard::parseMethodBodies);
    }

    private static Map<MethodSignature, String> parseMethodBodies(String source) {
        String declarationsSource = annotationsElided(source);
        Pattern declarations = Pattern.compile(
                "(?:^|[;}])\\s*"
                        + "(?:(?:public|protected|private|static|final|synchronized|"
                        + "native|abstract|strictfp)\\s+)*"
                        + "(?:[\\w<>?.,\\[\\]]+\\s+)+"
                        + "([A-Za-z][A-Za-z0-9_]*)\\s*"
                        + "\\(([^;{}]*)\\)\\s*"
                        + "(?:throws\\s+[\\w.,\\s]+)?\\{");
        Matcher matcher = declarations.matcher(declarationsSource);
        Map<MethodSignature, String> methods = new LinkedHashMap<>();
        while (matcher.find()) {
            String name = matcher.group(1);
            if (Set.of("if", "for", "while", "switch", "catch", "try",
                    "else", "do", "synchronized").contains(name)) {
                continue;
            }
            String body = bracedBody(
                    declarationsSource, matcher.end() - 1);
            MethodSignature signature = new MethodSignature(
                    name, matcher.group(2).replaceAll("\\s+", " ").trim());
            methods.put(signature, body);
        }
        return methods;
    }

    private static String annotationsElided(String source) {
        char[] elided = source.toCharArray();
        for (int index = 0; index < source.length(); index++) {
            if (source.charAt(index) != '@'
                    || source.startsWith("@interface", index)) {
                continue;
            }
            int cursor = index + 1;
            if (cursor >= source.length()
                    || !Character.isJavaIdentifierStart(
                    source.charAt(cursor))) {
                continue;
            }
            cursor++;
            while (cursor < source.length()) {
                char current = source.charAt(cursor);
                if (Character.isJavaIdentifierPart(current)
                        || current == '.') {
                    cursor++;
                } else {
                    break;
                }
            }
            while (cursor < source.length()
                    && Character.isWhitespace(source.charAt(cursor))) {
                cursor++;
            }
            if (cursor < source.length() && source.charAt(cursor) == '(') {
                int close = matching(source, cursor, '(', ')');
                if (close < 0) {
                    continue;
                }
                cursor = close + 1;
            }
            for (int blank = index; blank < cursor; blank++) {
                if (elided[blank] != '\n' && elided[blank] != '\r') {
                    elided[blank] = ' ';
                }
            }
            index = cursor - 1;
        }
        return new String(elided);
    }

    /**
     * Per-method-map caches. {@code methodNames} and {@code methodsNamed} are
     * called once per inspected body fragment over an unchanging map, so the
     * repeated stream scans were pure overhead.
     */
    private static final Map<Map<MethodSignature, String>, Set<String>>
            METHOD_NAME_CACHE = new java.util.IdentityHashMap<>();
    private static final Map<Map<MethodSignature, String>,
            Map<String, List<Map.Entry<MethodSignature, String>>>>
            METHODS_NAMED_CACHE = new java.util.IdentityHashMap<>();

    private static Set<String> methodNames(
            Map<MethodSignature, String> methods) {
        return METHOD_NAME_CACHE.computeIfAbsent(methods, source -> {
            Set<String> names = new HashSet<>();
            source.keySet().forEach(method -> names.add(method.name()));
            return names;
        });
    }

    private static List<Map.Entry<MethodSignature, String>> methodsNamed(
            Map<MethodSignature, String> methods, String name) {
        return METHODS_NAMED_CACHE
                .computeIfAbsent(methods, source -> new HashMap<>())
                .computeIfAbsent(name, wanted -> methods.entrySet().stream()
                        .filter(entry -> entry.getKey().name().equals(wanted))
                        .toList());
    }

    private static String bracedBody(String source, int open) {
        int depth = 0;
        for (int index = open; index < source.length(); index++) {
            char character = source.charAt(index);
            if (character == '{') {
                depth++;
            } else if (character == '}' && --depth == 0) {
                return source.substring(open + 1, index);
            }
        }
        return "";
    }

    private static boolean isExplicitCompatibilityLoad(
            String body, int loadOffset) {
        int search = 0;
        while ((search = body.indexOf("if", search)) >= 0) {
            int conditionOpen = body.indexOf('(', search + 2);
            if (conditionOpen < 0) {
                return false;
            }
            int conditionClose = matching(body, conditionOpen, '(', ')');
            int blockOpen = conditionClose < 0 ? -1
                    : body.indexOf('{', conditionClose);
            int blockClose = blockOpen < 0 ? -1
                    : matching(body, blockOpen, '{', '}');
            if (blockOpen >= 0 && loadOffset > blockOpen
                    && loadOffset < blockClose) {
                String condition = body.substring(
                        conditionOpen + 1, conditionClose);
                if (condition.contains("< 0")
                        || condition.contains(".isBlank(")
                        || condition.contains("!hasCatalogDependencies(")) {
                    return true;
                }
            }
            search += 2;
        }
        return false;
    }

    private static boolean observerSafeReachable(
            String source, String rootMethod,
            boolean allowDriverObserverGate) {
        Map<MethodSignature, String> methods = methodBodies(source);
        List<Map.Entry<MethodSignature, String>> roots =
                methodsNamed(methods, rootMethod);
        return !roots.isEmpty() && roots.stream().allMatch(root ->
                observerSafe(root.getValue(), methods,
                        allowDriverObserverGate, false,
                        new HashSet<>(Set.of(root.getKey()))));
    }

    private static boolean observerSafe(
            String body,
            Map<MethodSignature, String> methods,
            boolean allowDriverObserverGate,
            boolean inheritedObserverDominance,
            Set<MethodSignature> activeMethods) {
        int capture = body.indexOf("captureLiveCommandMutation(");
        while (capture >= 0) {
            if (!allowDriverObserverGate
                    || (!inheritedObserverDominance
                    && !observerDominates(body, capture))) {
                return false;
            }
            capture = body.indexOf(
                    "captureLiveCommandMutation(", capture + 1);
        }
        for (Map.Entry<MethodSignature, String> method : methods.entrySet()) {
            String called = method.getKey().name();
            if (called.equals("captureLiveCommandMutation")
                    || called.equals("hasChipWriteObserver")) {
                continue;
            }
            if (!body.contains(called)) {
                continue;
            }
            Matcher calls = localCallPattern(called).matcher(body);
            while (calls.find()) {
                int call = calls.start();
                if (activeMethods.add(method.getKey())) {
                    boolean dominated = allowDriverObserverGate
                            && (inheritedObserverDominance
                            || observerDominates(body, call));
                    boolean safe = observerSafe(method.getValue(), methods,
                            allowDriverObserverGate, dominated, activeMethods);
                    activeMethods.remove(method.getKey());
                    if (!safe) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean observerDominates(String body, int offset) {
        Matcher ternary = Pattern.compile(
                "(?:^|[=,(])\\s*(?:this\\.)?hasChipWriteObserver"
                        + "\\s*\\(\\s*\\)\\s*\\?")
                .matcher(body);
        while (ternary.find() && ternary.start() < offset) {
            int colon = body.indexOf(':', ternary.end());
            if (ternary.end() <= offset && colon > offset) {
                return true;
            }
        }
        int search = 0;
        while ((search = body.indexOf("if", search)) >= 0) {
            int conditionOpen = body.indexOf('(', search + 2);
            int conditionClose = conditionOpen < 0 ? -1
                    : matching(body, conditionOpen, '(', ')');
            int blockOpen = conditionClose < 0 ? -1
                    : body.indexOf('{', conditionClose);
            int blockClose = blockOpen < 0 ? -1
                    : matching(body, blockOpen, '{', '}');
            if (blockOpen >= 0 && offset > blockOpen && offset < blockClose
                    && isPositiveObserverCondition(body.substring(
                    conditionOpen + 1, conditionClose))) {
                return true;
            }
            search += 2;
        }
        return false;
    }

    private static boolean isPositiveObserverCondition(String condition) {
        String compact = condition.replaceAll("\\s+", "");
        return compact.equals("hasChipWriteObserver()")
                || compact.equals("this.hasChipWriteObserver()")
                || compact.equals("hasPotentiallyThrowingAdmissionObserver()")
                || compact.equals(
                        "this.hasPotentiallyThrowingAdmissionObserver()")
                || compact.contains(
                        "&&hasPotentiallyThrowingAdmissionObserver()");
    }

    private static int matching(
            String source, int open, char opening, char closing) {
        int depth = 0;
        for (int index = open; index < source.length(); index++) {
            if (source.charAt(index) == opening) {
                depth++;
            } else if (source.charAt(index) == closing && --depth == 0) {
                return index;
            }
        }
        return -1;
    }

    private static String sanitizedSource(String source) {
        StringBuilder clean = new StringBuilder(source.length());
        int state = 0;
        for (int index = 0; index < source.length(); index++) {
            char value = source.charAt(index);
            char next = index + 1 < source.length()
                    ? source.charAt(index + 1) : '\0';
            if (state == 0 && value == '/' && next == '/') {
                clean.append("  ");
                index++;
                state = 1;
            } else if (state == 0 && value == '/' && next == '*') {
                clean.append("  ");
                index++;
                state = 2;
            } else if (state == 0 && (value == '"' || value == '\'')) {
                clean.append(' ');
                state = value == '"' ? 3 : 4;
            } else if (state == 1 && (value == '\n' || value == '\r')) {
                clean.append(value);
                state = 0;
            } else if (state == 2 && value == '*' && next == '/') {
                clean.append("  ");
                index++;
                state = 0;
            } else if ((state == 3 || state == 4) && value == '\\') {
                clean.append(' ');
                if (++index < source.length()) {
                    clean.append(' ');
                }
            } else if ((state == 3 && value == '"')
                    || (state == 4 && value == '\'')) {
                clean.append(' ');
                state = 0;
            } else {
                clean.append(state == 0 ? value : ' ');
            }
        }
        return clean.toString();
    }

    private record GuardEvent(int offset, String kind) {
    }

    private record MethodSignature(String name, String parameters) {
    }

    private record LookupInspection(boolean valid, boolean lookupSeen) {
    }

    private record ConditionalBranch(
            int start,
            int end,
            String condition,
            String whenTrue,
            String whenFalse,
            boolean compatibilityCondition) {
    }

    @Test
    void lwjglBackendDoesNotOwnIndependentMusicOrSfxSources()
            throws IOException {
        String source = Files.readString(
                AUDIO_ROOT.resolve("HostAudioBackend.java"));
        for (String forbidden : List.of(
                "sfxSources", "musicSource", "playWav(",
                "AL_LOOPING", "AL_PITCH", "alSourcei(source, AL_BUFFER")) {
            assertFalse(source.contains(forbidden), forbidden);
        }
    }

    @Test
    void openAlImportsExistOnlyInTheDesktopDevice() throws IOException {
        List<Path> offenders = productionSites.containing(OPENAL_IMPORT).stream()
                .filter(path -> !path.endsWith("desktop/OpenAlDevice.java"))
                .toList();
        assertTrue(offenders.isEmpty(), offenders::toString);
    }

    @Test
    void finalPcmSinkOwnsOneStereoPresentationSource()
            throws IOException {
        String sink = Files.readString(AUDIO_ROOT.resolve("output/QueuedPcmSink.java"));
        String source = Files.readString(AUDIO_ROOT.resolve("../desktop/OpenAlDevice.java"));
        assertEquals(1, Pattern.compile(
                        "\\bint\\s+presentationSource\\b")
                .matcher(source).results().count());
        assertTrue(sink.contains(
                "import com.openggf.audio.presentation.AudioPresentationFrameView;"));
        assertTrue(sink.contains(
                "void accept(AudioPresentationFrameView frame)"));
        assertTrue(source.contains("AL_FORMAT_STEREO16"));
        assertFalse(source.contains("AL_FORMAT_MONO"));
        assertFalse(source.contains("AL_LOOPING"));
        assertTrue(source.contains(
                "AL10.alSourcef(presentationSource, AL10.AL_PITCH, (float) ratio);"),
                "Only the final presentation source receives speaker clock correction");
    }

    @Test
    void productionPumpsTheSpeakerExactlyOnceAtTheOuterFrameBoundary()
            throws IOException {
        List<String> pumps = new ArrayList<>();
        for (Path path : productionSites.containing(SPEAKER_PUMP)) {
            for (String line : Files.readAllLines(path)) {
                if (line.contains(SPEAKER_PUMP)) {
                    pumps.add(path + ": " + line.trim());
                }
            }
        }
        assertEquals(List.of(
                Path.of("src/main/java/com/openggf/Engine.java")
                        + ": GameServices.audio().update();"), pumps);
    }

    @Test
    void backendHasNoSecondCoordFlagOwnerOrCompatibilityFactory()
            throws IOException {
        String source = Files.readString(
                AUDIO_ROOT.resolve("AbstractSmpsAudioBackend.java"));
        assertFalse(source.contains("legacyCoordFlagHandlers"));
        assertFalse(source.contains("inactiveCoordFlagHandlers"));
        assertFalse(source.contains("createLegacySourceFactory"));
    }

    @Test
    void onlyProducerOwnsAudioFrameClockAndPcmHistory() throws IOException {
        assertEquals(List.of(),
                productionOffenders(CLOCK_CONSTRUCTION,
                        AUDIO_FRAME_CLOCK_OWNERS, Set.of()),
                "AudioFrameClock construction outside the producer, its "
                        + "capture handles, and the clocked-silence handle");
        assertEquals(List.of(),
                productionOffenders(HISTORY_CONSTRUCTION,
                        PCM_HISTORY_OWNERS, PCM_HISTORY_ITSELF),
                "PcmHistoryRing construction outside the producer");
        // No trailing space: a reintroduced second cursor is at least as likely
        // to appear as `new PcmHistoryRing.ReverseCursor(...)`, a generic type
        // argument or a cast as it is as a bare field declaration.
        assertEquals(List.of(),
                productionOffenders(REVERSE_CURSOR,
                        PCM_HISTORY_OWNERS, PCM_HISTORY_ITSELF),
                "PcmHistoryRing reverse cursor ownership outside the producer");

        // The parity probe is exempted from the clock allow-list only because
        // it mirrors cadence; bound that exemption by proving its clock never
        // escapes to drive anything.
        for (var method : AudioPresentationParityProbe.class.getMethods()) {
            assertNotEquals(AudioFrameClock.class, method.getReturnType(),
                    "the parity probe must not hand out its mirror clock: "
                            + method.getName());
        }
    }

    @Test
    void noRuntimeInstallationOrCaptureLeaseSwitchRemains() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (String token : FORBIDDEN_RUNTIME_TOKENS) {
            offenders.addAll(
                    productionOffenders(token, Set.of(), Set.of()));
        }
        assertEquals(List.of(), offenders.stream().sorted().distinct().toList(),
                "superseded runtime installation / capture-lease switch tokens");

        assertEquals(List.of(),
                productionOffenders(RELEASE_FAILURE,
                        REVERSE_RELEASE_INJECTION_OWNER, Set.of()),
                "the reverse-release failure injection is manager-private");
    }

    @Test
    void backendHasNoPresentationHandoffOrReverseCursor() throws IOException {
        for (String backendFile : List.of(
                "AudioBackend.java",
                "AbstractSmpsAudioBackend.java",
                "LWJGLAudioBackend.java",
                "HostAudioBackend.java",
                "HeadlessSmpsAudioBackend.java",
                "NullAudioBackend.java")) {
            String source = Files.readString(AUDIO_ROOT.resolve(backendFile));
            for (String forbidden : List.of(
                    "presentationHandoff",
                    "handoffMusicData",
                    "handoffSfxData",
                    "pcmHistory",
                    "PcmHistoryRing",
                    "reverseCursor",
                    "ReverseCursor",
                    "AudioBackendLogicalSnapshot",
                    "DeterministicAudioRuntime",
                    "beginReversePresentation",
                    "endReversePresentation",
                    "setReversePlaybackRate",
                    "setForwardPlaybackRate",
                    "setRewindHistoryArmed")) {
                assertFalse(source.contains(forbidden),
                        backendFile + " still owns " + forbidden);
            }
        }
    }

    /**
     * The speaker and every capture lease must be fed by the one producer
     * fan-out, from the one packet that presentation just selected. A second
     * production site that handed a frame view to a sink or a listener could
     * give the recorder a different packet from the speaker's — exactly the
     * split the ROM/integration parity tests assert cannot happen — so the fan
     * out is pinned to the producer here rather than only observed in tests.
     */
    @Test
    void onlyTheProducerFansOnePacketOutToSpeakerAndCaptureConsumers()
            throws IOException {
        assertEquals(List.of(),
                productionOffenders(SPEAKER_OUTPUT,
                        PRESENTATION_FAN_OUT_OWNER, Set.of()),
                "speaker packets are handed out only by the producer");
        assertEquals(List.of(),
                productionOffenders(CAPTURE_OUTPUT,
                        PRESENTATION_FAN_OUT_OWNER,
                        PRESENTATION_LISTENER_CONTRACT),
                "capture packets are handed out only by the producer");
    }

    @Test
    void noVoiceWritesDirectlyToOpenAl() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (String token : OPENAL_TOKENS) {
            offenders.addAll(productionOffenders(
                    token, DESKTOP_PCM_DEVICE, Set.of()));
        }
        assertEquals(List.of(), offenders.stream().sorted().distinct().toList(),
                "OpenAL is written to only by the single final-PCM sink");
    }

    @Test
    void gameplayAudioTimelineIsToolingOnlyAndCannotDriveAudioOrTraceAuthority()
            throws IOException {
        JavaClasses production = productionClasses();
        assertEquals(List.of(), timelineDependenciesOutsideTimeline(production),
                "production runtime must not depend on gameplay-audio timeline tooling");

        JavaClasses timeline = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("com.openggf.tools.audio.timeline");
        assertEquals(List.of(), timelineAuthorityCalls(timeline),
                "timeline tooling must remain a read-only schema boundary");
        assertEquals(List.of(), timelineAudioOwnerDependencies(timeline),
                "timeline tooling may not depend on mutation-capable audio owners");

        JavaClasses fixture = new ClassFileImporter()
                .importClasses(RepresentativeTimelineAuthorityBypass.class);
        assertEquals(1, timelineDependenciesOutsideTimeline(fixture).size(),
                "fully-qualified timeline references must be visible as class dependencies");
        assertEquals(13, timelineAuthorityCalls(fixture).size(),
                "representative direct audio mutation/advance calls must be visible");

        JavaClasses ownerFixture = new ClassFileImporter()
                .importClasses(RepresentativeTimelineAudioOwnerBypass.class);
        assertEquals(7, timelineAudioOwnerDependencies(ownerFixture).size(),
                "fully-qualified mutation-capable audio owners must be denied by ownership");
    }

    /**
     * @param allowedPaths repo-relative path suffixes (e.g.
     *                     {@code "audio/presentation/X.java"}) permitted to
     *                     contain {@code token}; matched on the path so a
     *                     same-named file elsewhere is not exempted
     */
    private List<String> productionOffenders(
            String token, Set<String> allowedPaths,
            Set<String> ignoredPaths) throws IOException {
        return productionSites.containing(token).stream()
                .filter(path -> !matchesAny(path, allowedPaths))
                .filter(path -> !matchesAny(path, ignoredPaths))
                .map(path -> token + " @ " + path)
                .sorted()
                .toList();
    }

    private static boolean matchesAny(Path path, Set<String> pathSuffixes) {
        String normalized = path.toString().replace('\\', '/');
        return pathSuffixes.stream()
                .anyMatch(suffix -> normalized.endsWith("/" + suffix));
    }

    private static List<String> timelineDependenciesOutsideTimeline(JavaClasses classes) {
        return classes.stream()
                .filter(origin -> !origin.getPackageName().startsWith("com.openggf.tools.audio.timeline"))
                .flatMap(origin -> origin.getDirectDependenciesFromSelf().stream())
                .filter(dependency -> dependency.getTargetClass().getPackageName()
                        .startsWith("com.openggf.tools.audio.timeline"))
                .map(Dependency::getDescription)
                .sorted()
                .toList();
    }

    private static List<String> timelineAuthorityCalls(JavaClasses classes) {
        return classes.stream()
                .flatMap(origin -> origin.getMethodCallsFromSelf().stream())
                .filter(call -> isTimelineAuthorityCall(call, call.getTargetOwner()))
                .map(JavaMethodCall::getDescription)
                .sorted()
                .toList();
    }

    private static List<String> timelineAudioOwnerDependencies(JavaClasses classes) {
        return classes.stream()
                .flatMap(origin -> origin.getDirectDependenciesFromSelf().stream())
                .filter(dependency -> dependency.getTargetClass().getPackageName()
                        .startsWith("com.openggf.audio"))
                .filter(dependency -> !TIMELINE_READ_ONLY_AUDIO_DEPENDENCIES
                        .contains(dependency.getTargetClass().getFullName()))
                .map(Dependency::getDescription)
                .sorted()
                .toList();
    }

    private static boolean isTimelineAuthorityCall(JavaMethodCall call, JavaClass targetOwner) {
        if (targetOwner.isEquivalentTo(AudioManager.class)) {
            return Set.of("playMusic", "playSfx", "replayTimelineCommand",
                    "replayTimelineCommandLogically", "restoreLogicalSnapshot", "presentFrame", "update")
                    .contains(call.getName());
        }
        if (targetOwner.isEquivalentTo(AudioPresentationProducer.class)) {
            return call.getName().equals("present");
        }
        if (targetOwner.isEquivalentTo(AudioKeyframeStore.class)) {
            return call.getName().equals("replayTo") || call.getName().equals("replayToLogicalState");
        }
        if (targetOwner.isAssignableTo(AudioBackend.class)) {
            return Set.of("playMusic", "playSfx", "update").contains(call.getName());
        }
        return targetOwner.getPackageName().startsWith("com.openggf.trace.timing");
    }

    @Test
    void productionDoesNotBypassManagerOwnedAudioCommands() {
        JavaClasses production = productionClasses();

        assertEquals(List.of(), directBackendCommandBypasses(production));
    }

    @Test
    void directBackendGuardRejectsRepresentativeBypass() {
        JavaClasses fixture = new ClassFileImporter()
                .importClasses(RepresentativeBackendBypass.class);

        List<String> bypasses = directBackendCommandBypasses(fixture);

        assertEquals(2, bypasses.size(), bypasses::toString);
        assertTrue(bypasses.stream().anyMatch(
                call -> call.contains(".playMusic(")));
        assertTrue(bypasses.stream().anyMatch(
                call -> call.contains(".toggleMute(")));
    }

    private static List<String> directBackendCommandBypasses(
            JavaClasses classes) {
        return classes.stream()
                .flatMap(owner -> owner.getMethodCallsFromSelf().stream())
                .filter(TestAudioPresentationArchitectureGuard
                        ::targetsBackendCommand)
                .filter(call -> !isApprovedBackendCommandOwner(
                        call.getOriginOwner()))
                .map(JavaMethodCall::getDescription)
                .sorted()
                .toList();
    }

    private static boolean targetsBackendCommand(JavaMethodCall call) {
        return BACKEND_COMMANDS.contains(call.getName())
                && call.getTargetOwner().isAssignableTo(AudioBackend.class);
    }

    private static boolean isApprovedBackendCommandOwner(
            com.tngtech.archunit.core.domain.JavaClass owner) {
        return owner.isEquivalentTo(AudioManager.class)
                || owner.isEquivalentTo(AudioPresentationSourceFactory.class)
                || owner.isAssignableTo(AudioBackend.class);
    }

    private static final class RepresentativeBackendBypass {
        private final AudioBackend backend = new NullAudioBackend();

        private void bypass() {
            backend.playMusic(1);
            backend.toggleMute(ChannelType.FM, 0);
        }
    }

    private static final class RepresentativeTimelineAuthorityBypass {
        @SuppressWarnings("unused")
        private final com.openggf.tools.audio.timeline.S1GameplayAudioTimeline.Metadata metadata = null;

        private void bypass(com.openggf.audio.AudioManager audio,
                com.openggf.audio.presentation.AudioPresentationProducer producer,
                com.openggf.audio.rewind.AudioKeyframeStore keyframes,
                com.openggf.audio.AudioBackend backend) {
            audio.playMusic(0x81);
            audio.playSfx("ring");
            audio.replayTimelineCommand(null);
            audio.replayTimelineCommandLogically(null);
            audio.restoreLogicalSnapshot(null);
            audio.presentFrame(null);
            audio.update();
            producer.present(0, null);
            keyframes.replayTo(null, 0, null);
            keyframes.replayToLogicalState(null, 0);
            backend.playMusic(0x81);
            backend.playSfx("ring");
            backend.update();
        }
    }

    private static final class RepresentativeTimelineAudioOwnerBypass {
        private void bypass(com.openggf.audio.AudioManager audio,
                com.openggf.audio.debug.StandaloneAudioPresentationHost host) {
            audio.playStandaloneMusic(null, null);
            audio.playStandaloneSfx(null, null, 1.0f);
            host.playMusic(null, null);
            host.playSfx(null, null, 1.0f);
            host.presentFrame();
        }
    }
}
