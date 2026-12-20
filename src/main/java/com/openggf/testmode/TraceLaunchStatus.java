package com.openggf.testmode;

import com.openggf.i18n.UiMessages;
import com.openggf.trace.catalog.TraceEntry;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/** Process-held diagnostic for a visual trace that failed to launch or replay. */
public final class TraceLaunchStatus {

    /**
     * A held launch failure. {@code kind} is the plain-language summary chosen from the failure's
     * class (never from its message) and is worded in the current interface language when drawn;
     * {@code reason} stays the exact diagnostic text, which players and creators search for.
     */
    public record Failure(String traceLabel, Headline kind, String reason) {
        public Failure {
            traceLabel = requireText(traceLabel, "traceLabel");
            Objects.requireNonNull(kind, "kind");
            reason = requireText(reason, "reason");
        }

        public Failure(String traceLabel, String reason) { this(traceLabel, Headline.NOT_STARTED, reason); }

        /** The plain-language summary in the current interface language. */
        public String headline() { return kind.text(); }
    }

    /** Plain-language launch failure classes; their wording is resolved when drawn. */
    public enum Headline {
        NOT_STARTED, ENDED_BEFORE_START, FILE_UNREADABLE, OUT_OF_MEMORY;

        public String text() {
            return switch (this) {
                case NOT_STARTED -> UiMessages.text("menu.playback.trace_failure.not_started");
                case ENDED_BEFORE_START -> UiMessages.text("menu.playback.trace_failure.ended_before_start");
                case FILE_UNREADABLE -> UiMessages.text("menu.playback.trace_failure.file_unreadable");
                case OUT_OF_MEMORY -> UiMessages.text("menu.playback.trace_failure.out_of_memory");
            };
        }
    }

    private static final AtomicReference<Failure> HELD_FAILURE = new AtomicReference<>();

    private TraceLaunchStatus() {
    }

    public static void record(TraceEntry entry, Throwable failure) {
        Objects.requireNonNull(entry, "entry");
        HELD_FAILURE.set(new Failure(catalogLabel(entry), headline(failure), diagnostic(failure)));
    }

    public static void record(TraceEntry entry, String reason) {
        Objects.requireNonNull(entry, "entry");
        HELD_FAILURE.set(new Failure(catalogLabel(entry), reason));
    }

    public static Optional<Failure> current() {
        return Optional.ofNullable(HELD_FAILURE.get());
    }

    public static void clear() {
        HELD_FAILURE.set(null);
    }

    static String catalogLabel(TraceEntry entry) {
        String identity = entry.isRun()
                ? entry.runManifest().runId()
                : entry.dir().getFileName().toString();
        return entry.gameId() + "/" + identity;
    }

    /** The headline for a failure, by the class of the failure or of a cause in its chain. */
    static Headline headline(Throwable failure) {
        if (failure == null) return Headline.ENDED_BEFORE_START;
        for (Throwable cursor = failure; cursor != null; cursor = cursor.getCause()) {
            if (cursor instanceof java.io.IOException || cursor instanceof java.io.UncheckedIOException)
                return Headline.FILE_UNREADABLE;
            if (cursor instanceof OutOfMemoryError) return Headline.OUT_OF_MEMORY;
        }
        return Headline.NOT_STARTED;
    }

    private static String diagnostic(Throwable failure) {
        if (failure == null) {
            return "The trace session ended before launch completed";
        }
        Throwable cursor = failure;
        String message = null;
        while (cursor != null) {
            if (cursor.getMessage() != null && !cursor.getMessage().isBlank()) {
                message = cursor.getMessage();
            }
            cursor = cursor.getCause();
        }
        return message != null ? message : failure.getClass().getSimpleName();
    }

    private static String requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }
}
