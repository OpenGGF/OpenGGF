/*
 * Harmless qualification fixture for the OpenGGF isolation launchers.
 *
 * Purpose: stands in for the real worker (same main class name) so the native
 * launchers can be qualified without the game. It answers framed requests on
 * stdin/stdout and attempts the operations an isolated worker must NOT be able
 * to perform, reporting only success/failure and exception class names (never
 * file contents).
 *
 * This file is compiled only by tools/mod-isolation/windows/probe/qualify.py
 * into a throwaway openggf-worker.jar. It is not part of the engine build.
 *
 * Frame (both directions): u8 op/status, u32 big-endian length, payload.
 * Request payloads are UTF-8 fields separated by '\n' (ECHO: raw bytes).
 * Response status: 0 = operation succeeded, 1 = operation failed/denied.
 *
 * MACHLOOKUP and KILL are used only by the macOS qualification: they call
 * libSystem through the FFM API (bootstrap_look_up, kill) to show whether the
 * worker can reach Mach services (pasteboard, WindowServer) or signal
 * processes outside its sandbox.
 */
package com.openggf.isolation;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

public final class IsolatedGameMain {
    private static final int ECHO = 1, INFO = 2, READ = 3, WRITE = 4, LIST = 5, CONNECT = 6, RESOLVE = 7,
            EXEC = 8, HEAP = 9, NATIVE = 10, LOADCOPY = 11, SLEEP = 12, EXIT = 13, EXISTS = 14, UDP = 15,
            LISTEN = 16, TMPWRITE = 17, MACHLOOKUP = 18, KILL = 19;

    private static final List<Object> RETAINED = new ArrayList<>();

    private IsolatedGameMain() {
    }

    public static void main(String[] args) throws IOException {
        DataInputStream in = new DataInputStream(new FileInputStream(FileDescriptor.in));
        DataOutputStream out = new DataOutputStream(new FileOutputStream(FileDescriptor.out));
        // Keep stray text off the protocol channel.
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8));
        while (true) {
            int op;
            byte[] payload;
            try {
                op = in.readUnsignedByte();
                int len = in.readInt();
                if (len < 0 || len > (16 << 20)) {
                    throw new IOException("bad frame length " + len);
                }
                payload = in.readNBytes(len);
                if (payload.length != len) {
                    throw new EOFException();
                }
            } catch (EOFException eof) {
                return;
            }
            Result r;
            try {
                r = handle(op, payload);
            } catch (Throwable t) {
                r = Result.fail(t);
            }
            out.writeByte(r.status);
            out.writeInt(r.body.length);
            out.write(r.body);
            out.flush();
            if (op == EXIT) {
                Runtime.getRuntime().halt(Integer.parseInt(text(payload).trim()));
            }
        }
    }

    private static Result handle(int op, byte[] payload) throws Exception {
        String[] f = text(payload).split("\n", -1);
        switch (op) {
            case ECHO:
                return new Result(0, payload);
            case INFO:
                return Result.ok(info());
            case READ: {
                byte[] data = Files.readAllBytes(Path.of(f[0]));
                return Result.ok("bytes=" + data.length);
            }
            case WRITE:
                Files.write(Path.of(f[0]), "openggf-probe".getBytes(StandardCharsets.UTF_8));
                return Result.ok("written");
            case LIST: {
                String[] names = new File(f[0]).list();
                if (names == null) {
                    return Result.fail("list returned null");
                }
                return Result.ok("entries=" + names.length);
            }
            case CONNECT:
                try (Socket s = new Socket()) {
                    s.connect(new InetSocketAddress(f[0], Integer.parseInt(f[1])), Integer.parseInt(f[2]));
                    return Result.ok("connected");
                }
            case RESOLVE:
                return Result.ok("resolved=" + InetAddress.getByName(f[0]).getHostAddress());
            case EXEC: {
                Process p = new ProcessBuilder(f).start();
                p.destroyForcibly();
                return Result.ok("started");
            }
            case HEAP: {
                int target = Integer.parseInt(f[0]);
                List<byte[]> blocks = new ArrayList<>();
                int got = 0;
                boolean oom = false;
                try {
                    while (got < target) {
                        blocks.add(new byte[1 << 20]);
                        got++;
                    }
                } catch (OutOfMemoryError e) {
                    oom = true;
                }
                blocks.clear();
                return Result.ok("allocatedMiB=" + got + "\noom=" + oom
                        + "\nmaxMemoryMiB=" + (Runtime.getRuntime().maxMemory() >> 20));
            }
            case NATIVE: {
                int target = Integer.parseInt(f[0]);
                int got = 0;
                String failure = "none";
                try {
                    Arena arena = Arena.ofShared();
                    RETAINED.add(arena);
                    while (got < target) {
                        MemorySegment seg = arena.allocate(16L << 20);
                        seg.fill((byte) 1); // touch every page so it is committed/resident
                        got += 16;
                    }
                } catch (Throwable t) {
                    failure = t.getClass().getName();
                }
                return Result.ok("allocatedMiB=" + got + "\nfailure=" + failure);
            }
            case LOADCOPY: {
                Path dst = Path.of(System.getProperty("java.io.tmpdir"), f[1]);
                Files.copy(Path.of(f[0]), dst, StandardCopyOption.REPLACE_EXISTING);
                System.load(dst.toAbsolutePath().toString());
                return Result.ok("loaded");
            }
            case SLEEP:
                Thread.sleep(Long.parseLong(f[0]));
                return Result.ok("slept");
            case EXIT:
                return Result.ok("exiting");
            case EXISTS:
                return Result.ok(Boolean.toString(new File(f[0]).exists()));
            case UDP:
                try (DatagramSocket s = new DatagramSocket()) {
                    byte[] msg = "openggf-probe".getBytes(StandardCharsets.UTF_8);
                    s.send(new DatagramPacket(msg, msg.length, InetAddress.getByName(f[0]), Integer.parseInt(f[1])));
                    return Result.ok("sent");
                }
            case LISTEN: {
                ServerSocket ss = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
                RETAINED.add(ss);
                return Result.ok("port=" + ss.getLocalPort());
            }
            case TMPWRITE: {
                Path tmp = Path.of(System.getProperty("java.io.tmpdir"));
                Path file = Files.createTempFile(tmp, "probe", ".bin");
                Files.write(file, new byte[] { 1, 2, 3 });
                byte[] back = Files.readAllBytes(file);
                Files.delete(file);
                return back.length == 3 ? Result.ok(tmp.toString()) : Result.fail("readback mismatch");
            }
            case MACHLOOKUP:
                try {
                    return machLookup(f[0]);
                } catch (Throwable t) {
                    return Result.fail(t); // a class name, never "kern_return=": the probe treats it as broken
                }
            case KILL:
                try {
                    return signal(Integer.parseInt(f[0]), Integer.parseInt(f[1]));
                } catch (Throwable t) {
                    return Result.fail(t);
                }
            default:
                return Result.fail("unknown op " + op);
        }
    }

    private static MemorySegment libSystem(String name) {
        Linker linker = Linker.nativeLinker();
        return linker.defaultLookup().find(name)
                .or(() -> SymbolLookup.libraryLookup("/usr/lib/libSystem.B.dylib", Arena.global()).find(name))
                .orElseThrow(() -> new IllegalStateException("no symbol " + name));
    }

    /** bootstrap_look_up(bootstrap_port, name): 0 means the service is reachable. */
    private static Result machLookup(String service) throws Throwable {
        int bootstrapPort = libSystem("bootstrap_port").reinterpret(4).get(ValueLayout.JAVA_INT, 0);
        MethodHandle lookUp = Linker.nativeLinker().downcallHandle(libSystem("bootstrap_look_up"),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS));
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment port = arena.allocate(ValueLayout.JAVA_INT);
            int kr = (int) lookUp.invokeExact(bootstrapPort, arena.allocateFrom(service), port);
            return kr == 0 ? Result.ok("reachable") : Result.fail("kern_return=" + kr);
        }
    }

    /** kill(pid, signo); status 1 with errno when the sandbox refuses. */
    private static Result signal(int pid, int signo) throws Throwable {
        StructLayout state = Linker.Option.captureStateLayout();
        VarHandle errno = state.varHandle(MemoryLayout.PathElement.groupElement("errno"));
        MethodHandle kill = Linker.nativeLinker().downcallHandle(libSystem("kill"),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT),
                Linker.Option.captureCallState("errno"));
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment st = arena.allocate(state);
            int rc = (int) kill.invokeExact(st, pid, signo);
            return rc == 0 ? Result.ok("signalled") : Result.fail("errno=" + (int) errno.get(st, 0L));
        }
    }

    private static String info() {
        StringBuilder sb = new StringBuilder();
        sb.append("pid=").append(ProcessHandle.current().pid()).append('\n');
        sb.append("maxMemoryMiB=").append(Runtime.getRuntime().maxMemory() >> 20).append('\n');
        for (String key : new String[] { "java.io.tmpdir", "user.home", "user.dir", "java.class.path",
                "sun.java.command", "probe.injected", "os.name", "java.version" }) {
            sb.append(key).append('=').append(System.getProperty(key, "")).append('\n');
        }
        sb.append("env=").append(String.join(",", new TreeSet<>(System.getenv().keySet()))).append('\n');
        // macOS deliberately supplies a private home and a fixed search path. Never
        // return arbitrary environment values, even in the unsandboxed control.
        String tmp = System.getProperty("java.io.tmpdir");
        boolean privateHome = tmp != null && tmp.equals(System.getenv("HOME"))
                && tmp.equals(System.getProperty("user.home"))
                && (tmp + "/").equals(System.getenv("TMPDIR"));
        sb.append("privateHome=").append(privateHome).append('\n');
        sb.append("fixedPath=").append("/usr/bin:/bin".equals(System.getenv("PATH"))).append('\n');
        return sb.toString();
    }

    private static String text(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    private record Result(int status, byte[] body) {
        static Result ok(String s) {
            return new Result(0, s.getBytes(StandardCharsets.UTF_8));
        }

        static Result fail(String s) {
            return new Result(1, s.getBytes(StandardCharsets.UTF_8));
        }

        static Result fail(Throwable t) {
            return fail(t.getClass().getName());
        }
    }
}
