import java.io.BufferedWriter;
import java.io.OutputStreamWriter;
import java.lang.constant.ClassDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;

import jdk.jfr.consumer.RecordedMethod;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;

/**
 * Stream profile events to level_sweep.py attribute from a Java 25 recording.
 * Hill Top's earthquake calls fell into the previous frame when matched
 * with jfr print's millisecond timestamps. Keep the probe's microseconds.
 */
final class JfrFrameEvents {
    public static void main(String[] args) throws Exception {
        try (var recording = new RecordingFile(Path.of(args[0]));
             var output = new BufferedWriter(new OutputStreamWriter(System.out, StandardCharsets.UTF_8))) {
            while (recording.hasMoreEvents()) {
                var event = recording.readEvent();
                String kind = event.getEventType().getName();
                RecordedThread thread;
                String detail = "";
                long amount = 0;
                switch (kind) {
                    case "jdk.ExecutionSample", "jdk.NativeMethodSample" -> thread = event.getThread("sampledThread");
                    case "jdk.ClassLoad" -> {
                        thread = event.getThread();
                        detail = event.getClass("loadedClass").getName();
                        amount = event.getDuration().toNanos();
                    }
                    case "jdk.GCPhasePause" -> {
                        // Top-level stop-the-world pauses only. Their child phases
                        // are nested and would count the same time again.
                        thread = event.getThread();
                        detail = event.getString("name");
                        amount = event.getDuration().toNanos();
                    }
                    case "jdk.MethodTrace" -> {
                        thread = event.getThread();
                        detail = name(event.getValue("method"));
                        amount = event.getDuration().toNanos();
                    }
                    case "jdk.ObjectAllocationSample" -> {
                        thread = event.getThread();
                        detail = event.getClass("objectClass").getName();
                        if (detail.startsWith("[")) {
                            detail = ClassDesc.ofDescriptor(detail.replace('.', '/')).displayName();
                        }
                        amount = event.getLong("weight");
                    }
                    default -> { continue; }
                }
                Instant time = event.getStartTime();
                long micros = time.getEpochSecond() * 1_000_000L + time.getNano() / 1_000L;
                String label = thread != null ? thread.getJavaName() : null;
                var line = new StringBuilder(kind).append('\t').append(micros)
                        .append('\t').append(label == null ? "" : clean(label))
                        .append('\t').append(amount).append('\t').append(clean(detail));
                var stack = event.getStackTrace();
                if (stack != null) {
                    for (var frame : stack.getFrames()) {
                        if (frame.isJavaFrame()) {
                            line.append('\t').append(clean(name(frame.getMethod())))
                                    .append(':').append(frame.getLineNumber());
                        }
                    }
                }
                output.write(line.toString());
                output.newLine();
            }
        }
    }

    private static String name(RecordedMethod method) {
        return method.getType().getName() + "." + method.getName();
    }

    private static String clean(String text) {
        return text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }
}
