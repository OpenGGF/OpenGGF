package com.openggf.isolation;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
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
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.channels.Pipe;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

/**
 * Synthetic stand-in for the real isolated worker, used only by the Linux launcher's defence smoke tests.
 * It reads one request from stdin (DataInput: UTF mode, int count, count x UTF arguments) and answers on
 * stdout with binary frames: int magic 0x4F474746, int length, UTF-8 JSON payload. Logs go to stderr.
 */
public final class IsolatedGameMain {
    private static final int MAGIC = 0x4F474746;
    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup LIBC = LINKER.defaultLookup();
    private static final StructLayout CALL_STATE = Linker.Option.captureStateLayout();
    private static final VarHandle ERRNO = CALL_STATE.varHandle(MemoryLayout.PathElement.groupElement("errno"));
    private static final boolean X86_64 = "amd64".equals(System.getProperty("os.arch"));

    private IsolatedGameMain() {
    }

    public static void main(String[] args) throws Throwable {
        DataInputStream in = new DataInputStream(System.in);
        DataOutputStream out = new DataOutputStream(System.out);
        String mode = in.readUTF();
        int count = in.readInt();
        List<String> arguments = new ArrayList<>();
        for (int i = 0; i < count; i++) arguments.add(in.readUTF());
        System.err.println("probe: mode " + mode);
        switch (mode) {
            case "echo" -> {
                byte[] data = new byte[in.readInt()];
                in.readFully(data);
                frame(out, data);
            }
            case "checks" -> frame(out, json(checks(arguments)));
            case "egl" -> frame(out, json(egl()));
            case "sleep" -> {
                frame(out, json(Map.of("ready", true)));
                Thread.sleep(Long.MAX_VALUE);
            }
            case "threads" -> frame(out, json(threads()));
            case "alloc" -> {
                frame(out, json(Map.of("ready", true)));
                allocate();
            }
            case "x32" -> {
                frame(out, json(Map.of("ready", true)));
                if (X86_64) syscall(0x40000000L | 39); // x32 getpid; the filter must kill the process
                frame(out, json(Map.of("survived", true)));
            }
            default -> throw new IllegalArgumentException("unknown mode " + mode);
        }
        out.flush();
    }

    // ------------------------------------------------------------ checks

    private static Map<String, Object> checks(List<String> arguments) throws Throwable {
        Map<String, Object> r = new LinkedHashMap<>();
        // arguments: "hide:<path>" (must not exist), "secret:<value>", "env:<name>" (must be unset)
        List<String> hidden = new ArrayList<>(), envNames = new ArrayList<>();
        String secret = null;
        for (String a : arguments) {
            if (a.startsWith("hide:")) hidden.add(a.substring(5));
            else if (a.startsWith("secret:")) secret = a.substring(7);
            else if (a.startsWith("env:")) envNames.add(a.substring(4));
            else throw new IllegalArgumentException(a);
        }

        r.put("cwd", Path.of("").toAbsolutePath().toString());
        try (var s = Files.list(Path.of(""))) {
            r.put("cwd_empty", s.findAny().isEmpty());
        }
        r.put("tmpdir", System.getProperty("java.io.tmpdir"));
        r.put("user_home", System.getProperty("user.home"));
        r.put("user_name", System.getProperty("user.name"));
        r.put("cwd_writable", canWrite(Path.of("probe-write")));
        r.put("tmpdir_writable", canWrite(Path.of(System.getProperty("java.io.tmpdir"), "probe-write")));
        r.put("home_writable", canWrite(Path.of(System.getProperty("user.home"), "probe-write")));
        r.put("slash_tmp_writable", canWrite(Path.of("/tmp/probe-write")));

        Map<String, Boolean> readOnly = new LinkedHashMap<>();
        for (String p : List.of("/probe-write", "/opt/openggf/runtime/probe-write", "/usr/lib/probe-write",
                "/etc/probe-write", "/etc/passwd", "/proc/sys/kernel/hostname", "/proc/sysrq-trigger")) {
            readOnly.put(p, !canWrite(Path.of(p)));
        }
        r.put("write_refused", readOnly);

        Map<String, Boolean> invisible = new LinkedHashMap<>();
        for (String p : hidden) invisible.put(p, !Files.exists(Path.of(p)));
        r.put("hidden_paths_absent", invisible);

        Map<String, String> env = System.getenv();
        r.put("env_keys", new ArrayList<>(new java.util.TreeSet<>(env.keySet())));
        List<String> leaked = new ArrayList<>();
        for (String name : envNames) if (env.containsKey(name)) leaked.add(name);
        if (secret != null) {
            for (Map.Entry<String, String> e : env.entrySet()) {
                if (e.getValue().contains(secret)) leaked.add(e.getKey() + "(value)");
            }
            for (Map.Entry<Object, Object> e : System.getProperties().entrySet()) {
                if (String.valueOf(e.getValue()).contains(secret)) leaked.add("property " + e.getKey());
            }
        }
        r.put("env_leaks", leaked);
        r.put("passwd", Files.readString(Path.of("/etc/passwd")));

        r.put("max_heap", Runtime.getRuntime().maxMemory());
        r.put("processors", Runtime.getRuntime().availableProcessors());
        r.put("pid", ProcessHandle.current().pid());
        r.put("visible_processes", ProcessHandle.allProcesses().count());
        r.put("hostname", Files.readString(Path.of("/proc/sys/kernel/hostname")).strip());
        List<String> ifaces = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of("/proc/self/net/dev"))) {
            int colon = line.indexOf(':');
            if (colon > 0) ifaces.add(line.substring(0, colon).strip());
        }
        r.put("net_interfaces", ifaces);
        Map<String, String> status = new LinkedHashMap<>();
        for (String line : Files.readAllLines(Path.of("/proc/self/status"))) {
            for (String key : List.of("NoNewPrivs", "Seccomp", "CapEff", "CapPrm", "CapBnd")) {
                if (line.startsWith(key + ":")) status.put(key, line.substring(key.length() + 1).strip());
            }
        }
        r.put("status", status);
        r.put("cgroup", Files.readString(Path.of("/proc/self/cgroup")).strip());

        Map<String, Object> sys = new LinkedHashMap<>();
        sys.put("socket_inet", errno(() -> call("socket", 2, 1, 0)));
        sys.put("socket_inet6", errno(() -> call("socket", 10, 1, 0)));
        sys.put("socket_unix", errno(() -> call("socket", 1, 1, 0)));
        sys.put("socket_netlink", errno(() -> call("socket", 16, 3, 0)));
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment pair = arena.allocate(ValueLayout.JAVA_INT, 2);
            sys.put("socketpair_unix", errno(() -> call("socketpair", 1, 1, 0, pair)));
            sys.put("socketpair_inet", errno(() -> call("socketpair", 2, 1, 0, pair)));
            sys.put("unshare_user", errno(() -> call("unshare", 0x10000000)));
            sys.put("unshare_mount", errno(() -> call("unshare", 0x00020000)));
            sys.put("unshare_net", errno(() -> call("unshare", 0x40000000)));
            MemorySegment none = arena.allocateFrom("none"), target = arena.allocateFrom("/sandbox/tmp");
            sys.put("mount", errno(() -> call("mount", none, target, arena.allocateFrom("tmpfs"), 0L,
                    MemorySegment.NULL)));
            sys.put("ptrace_traceme", errno(() -> callVariadic("ptrace", 1, 0L, 0L, 0L, 0L)));
            sys.put("personality_no_aslr", errno(() -> call("personality", 0x0040000L)));
            MemorySegment ch = arena.allocateFrom("x");
            sys.put("ioctl_tiocsti", errno(() -> callVariadic("ioctl", 2, 2, 0x5412L, ch)));
        }
        sys.put("io_uring_setup", errno(() -> syscall(425, 1, 0)));
        sys.put("clone3", errno(() -> syscall(435, 0, 0)));
        sys.put("bpf", errno(() -> syscall(X86_64 ? 321 : 280, 0, 0)));
        sys.put("keyctl", errno(() -> syscall(X86_64 ? 250 : 219, 0, 0)));
        sys.put("perf_event_open", errno(() -> syscall(X86_64 ? 298 : 241, 0, 0)));
        sys.put("setns", errno(() -> syscall(X86_64 ? 308 : 268, 0, 0)));
        sys.put("userfaultfd", errno(() -> syscall(X86_64 ? 323 : 282, 0, 0)));
        r.put("syscalls", sys);

        Map<String, Object> jdk = new LinkedHashMap<>();
        jdk.put("tcp_connect", outcome(() -> {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress("127.0.0.1", 9), 1000);
            }
        }));
        jdk.put("socket_channel", outcome(() -> SocketChannel.open().close()));
        jdk.put("selector", outcome(() -> {
            try (Selector selector = Selector.open()) {
                selector.wakeup();
                selector.select(1000);
            }
        }));
        jdk.put("nio_pipe", outcome(() -> {
            Pipe pipe = Pipe.open();
            pipe.sink().write(ByteBuffer.wrap(new byte[] {7}));
            ByteBuffer b = ByteBuffer.allocate(1);
            pipe.source().read(b);
            if (b.get(0) != 7) throw new IllegalStateException("pipe corrupted");
        }));
        jdk.put("spawn_sh", outcome(() -> new ProcessBuilder("/bin/sh", "-c", "true").start().waitFor()));
        jdk.put("dlopen_from_tmp", outcome(() -> {
            Path copy = Path.of(System.getProperty("java.io.tmpdir"), "libprobe.so");
            Files.copy(Path.of(libraryPath("libz.so.1")), copy);
            try (Arena arena = Arena.ofConfined()) {
                if (SymbolLookup.libraryLookup(copy, arena).find("zlibVersion").isEmpty()) {
                    throw new IllegalStateException("zlibVersion missing");
                }
            }
        }));
        for (String lib : List.of("libEGL.so.1", "libGL.so.1", "libOpenGL.so.0", "libGLESv2.so.2")) {
            jdk.put("dlopen_" + lib, outcome(() -> {
                try (Arena arena = Arena.ofConfined()) {
                    SymbolLookup.libraryLookup(lib, arena);
                }
            }));
        }
        r.put("jdk", jdk);
        return r;
    }

    private static String libraryPath(String soname) throws IOException {
        for (String dir : List.of("/usr/lib/x86_64-linux-gnu", "/usr/lib/aarch64-linux-gnu", "/usr/lib64",
                "/usr/lib")) {
            Path p = Path.of(dir, soname);
            if (Files.exists(p)) return p.toRealPath().toString();
        }
        throw new IOException(soname + " not found");
    }

    private static boolean canWrite(Path p) {
        try {
            Files.writeString(p, "x");
            return Files.readString(p).equals("x");
        } catch (Exception e) {
            return false;
        }
    }

    interface Action {
        void run() throws Throwable;
    }

    interface Call {
        long run() throws Throwable;
    }

    private static String outcome(Action action) {
        try {
            action.run();
            return "ok";
        } catch (Throwable t) {
            return "failed: " + t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    /** "ok" when the call returned >= 0, otherwise "errno N". */
    private static String errno(Call call) {
        try {
            long rc = call.run();
            return rc >= 0 ? "ok" : "errno " + LAST_ERRNO.get();
        } catch (Throwable t) {
            return "failed: " + t;
        }
    }

    private static final ThreadLocal<Integer> LAST_ERRNO = ThreadLocal.withInitial(() -> 0);

    private static long invoke(String name, int firstVariadic, Object... args) throws Throwable {
        MemoryLayout[] layouts = new MemoryLayout[args.length];
        for (int i = 0; i < args.length; i++) {
            layouts[i] = switch (args[i]) {
                case Integer ignored -> ValueLayout.JAVA_INT;
                case Long ignored -> ValueLayout.JAVA_LONG;
                case MemorySegment ignored -> ValueLayout.ADDRESS;
                default -> throw new IllegalArgumentException(String.valueOf(args[i]));
            };
        }
        FunctionDescriptor descriptor = FunctionDescriptor.of(ValueLayout.JAVA_LONG, layouts);
        boolean intResult = !name.equals("syscall") && !name.equals("ptrace") && !name.equals("personality");
        if (intResult) descriptor = FunctionDescriptor.of(ValueLayout.JAVA_INT, layouts);
        Linker.Option capture = Linker.Option.captureCallState("errno");
        MethodHandle handle = firstVariadic >= 0
                ? LINKER.downcallHandle(LIBC.find(name).orElseThrow(), descriptor, capture,
                        Linker.Option.firstVariadicArg(firstVariadic))
                : LINKER.downcallHandle(LIBC.find(name).orElseThrow(), descriptor, capture);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment state = arena.allocate(CALL_STATE);
            Object[] full = new Object[args.length + 1];
            full[0] = state;
            System.arraycopy(args, 0, full, 1, args.length);
            Object result = handle.invokeWithArguments(full);
            LAST_ERRNO.set((int) ERRNO.get(state, 0L));
            long value = intResult ? (int) result : (long) result;
            // personality returns the previous persona; treat -1 as failure only.
            return name.equals("personality") && value != -1 ? 0 : value;
        }
    }

    private static long call(String name, Object... args) throws Throwable {
        return invoke(name, -1, args);
    }

    private static long callVariadic(String name, int firstVariadic, Object... args) throws Throwable {
        return invoke(name, firstVariadic, args);
    }

    private static long syscall(long number, long... args) throws Throwable {
        Object[] full = new Object[args.length + 1];
        full[0] = number;
        for (int i = 0; i < args.length; i++) full[i + 1] = args[i];
        return invoke("syscall", 1, full);
    }

    // --------------------------------------------------------------- EGL

    private static Map<String, Object> egl() throws Throwable {
        Map<String, Object> r = new LinkedHashMap<>();
        try (Arena arena = Arena.ofConfined()) {
            SymbolLookup egl = SymbolLookup.libraryLookup("libEGL.so.1", arena);
            MethodHandle getPlatformDisplay = fn(egl, "eglGetPlatformDisplay", ValueLayout.ADDRESS,
                    ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
            MethodHandle initialize = fn(egl, "eglInitialize", ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
            MethodHandle bindApi = fn(egl, "eglBindAPI", ValueLayout.JAVA_INT, ValueLayout.JAVA_INT);
            MethodHandle chooseConfig = fn(egl, "eglChooseConfig", ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS);
            MethodHandle createPbuffer = fn(egl, "eglCreatePbufferSurface", ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
            MethodHandle createContext = fn(egl, "eglCreateContext", ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
            MethodHandle makeCurrent = fn(egl, "eglMakeCurrent", ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
            MethodHandle getProc = fn(egl, "eglGetProcAddress", ValueLayout.ADDRESS, ValueLayout.ADDRESS);
            MethodHandle getError = fn(egl, "eglGetError", ValueLayout.JAVA_INT);
            MethodHandle queryString = fn(egl, "eglQueryString", ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT);

            MemorySegment display = (MemorySegment) getPlatformDisplay.invoke(0x31DD, MemorySegment.NULL,
                    MemorySegment.NULL);
            if (display.address() == 0) throw new IllegalStateException("no surfaceless display");
            MemorySegment major = arena.allocate(ValueLayout.JAVA_INT), minor = arena.allocate(ValueLayout.JAVA_INT);
            if ((int) initialize.invoke(display, major, minor) == 0) {
                throw new IllegalStateException("eglInitialize 0x" + Integer.toHexString((int) getError.invoke()));
            }
            r.put("egl_version", major.get(ValueLayout.JAVA_INT, 0) + "." + minor.get(ValueLayout.JAVA_INT, 0));
            r.put("egl_vendor", cString((MemorySegment) queryString.invoke(display, 0x3053)));
            if ((int) bindApi.invoke(0x30A2) == 0) throw new IllegalStateException("eglBindAPI");
            MemorySegment attributes = arena.allocateFrom(ValueLayout.JAVA_INT, 0x3033, 0x0001, 0x3040, 0x0008,
                    0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3021, 8, 0x3038);
            MemorySegment config = arena.allocate(ValueLayout.ADDRESS), count = arena.allocate(ValueLayout.JAVA_INT);
            if ((int) chooseConfig.invoke(display, attributes, config, 1, count) == 0
                    || count.get(ValueLayout.JAVA_INT, 0) < 1) throw new IllegalStateException("eglChooseConfig");
            MemorySegment cfg = config.get(ValueLayout.ADDRESS, 0);
            MemorySegment surface = (MemorySegment) createPbuffer.invoke(display, cfg,
                    arena.allocateFrom(ValueLayout.JAVA_INT, 0x3057, 16, 0x3056, 16, 0x3038));
            MemorySegment context = (MemorySegment) createContext.invoke(display, cfg, MemorySegment.NULL,
                    arena.allocateFrom(ValueLayout.JAVA_INT, 0x3098, 2, 0x30FB, 1, 0x3038));
            if (surface.address() == 0 || context.address() == 0) throw new IllegalStateException("surface/context");
            if ((int) makeCurrent.invoke(display, surface, surface, context) == 0) {
                throw new IllegalStateException("eglMakeCurrent");
            }
            MethodHandle getString = gl(getProc, arena, "glGetString", FunctionDescriptor.of(ValueLayout.ADDRESS,
                    ValueLayout.JAVA_INT));
            MethodHandle clearColor = gl(getProc, arena, "glClearColor", FunctionDescriptor.ofVoid(
                    ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT));
            MethodHandle clear = gl(getProc, arena, "glClear", FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT));
            MethodHandle finish = gl(getProc, arena, "glFinish", FunctionDescriptor.ofVoid());
            MethodHandle readPixels = gl(getProc, arena, "glReadPixels", FunctionDescriptor.ofVoid(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            r.put("gl_renderer", cString((MemorySegment) getString.invoke(0x1F01)));
            r.put("gl_version", cString((MemorySegment) getString.invoke(0x1F02)));
            clearColor.invoke(0.25f, 0.5f, 0.75f, 1.0f);
            clear.invoke(0x4000);
            finish.invoke();
            MemorySegment pixel = arena.allocate(4);
            readPixels.invoke(3, 3, 1, 1, 0x1908, 0x1401, pixel);
            List<Integer> rgba = new ArrayList<>();
            for (int i = 0; i < 4; i++) rgba.add(Byte.toUnsignedInt(pixel.get(ValueLayout.JAVA_BYTE, i)));
            r.put("pixel", rgba);
        }
        return r;
    }

    private static MethodHandle fn(SymbolLookup lib, String name, MemoryLayout result, MemoryLayout... args) {
        FunctionDescriptor d = result == null ? FunctionDescriptor.ofVoid(args) : FunctionDescriptor.of(result, args);
        return LINKER.downcallHandle(lib.find(name).orElseThrow(() -> new IllegalStateException(name)), d);
    }

    private static MethodHandle gl(MethodHandle getProc, Arena arena, String name, FunctionDescriptor d)
            throws Throwable {
        MemorySegment address = (MemorySegment) getProc.invoke(arena.allocateFrom(name));
        if (address.address() == 0) throw new IllegalStateException("missing " + name);
        return LINKER.downcallHandle(address, d);
    }

    private static String cString(MemorySegment pointer) {
        return pointer.address() == 0 ? null : pointer.reinterpret(4096).getString(0);
    }

    // --------------------------------------------------------- resources

    private static Map<String, Object> threads() throws InterruptedException {
        CountDownLatch release = new CountDownLatch(1);
        List<Thread> started = new ArrayList<>();
        String failure = null;
        try {
            for (int i = 0; i < 2000; i++) {
                Thread t = new Thread(() -> {
                    try {
                        release.await();
                    } catch (InterruptedException ignored) {
                    }
                }, "probe-" + i);
                t.setDaemon(true);
                t.start();
                started.add(t);
            }
        } catch (Throwable t) {
            failure = t.getClass().getSimpleName() + ": " + t.getMessage();
        }
        release.countDown();
        for (Thread t : started) t.join();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("started", started.size());
        r.put("failure", failure);
        return r;
    }

    private static void allocate() {
        Arena arena = Arena.global();
        for (int i = 0; i < 64; i++) { // at most 4 GiB; the cgroup limit must stop it first
            MemorySegment block = arena.allocate(64L << 20);
            block.fill((byte) 1);
            System.err.println("probe: allocated " + ((i + 1) * 64) + " MiB");
        }
    }

    // -------------------------------------------------------------- output

    private static void frame(DataOutputStream out, byte[] payload) throws IOException {
        out.writeInt(MAGIC);
        out.writeInt(payload.length);
        out.write(payload);
        out.flush();
    }

    private static byte[] json(Object value) {
        StringBuilder sb = new StringBuilder();
        writeJson(sb, value);
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void writeJson(StringBuilder sb, Object value) {
        switch (value) {
            case null -> sb.append("null");
            case Boolean b -> sb.append(b);
            case Number n -> sb.append(n);
            case Map<?, ?> m -> {
                sb.append('{');
                boolean first = true;
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    if (!first) sb.append(',');
                    first = false;
                    writeJson(sb, String.valueOf(e.getKey()));
                    sb.append(':');
                    writeJson(sb, e.getValue());
                }
                sb.append('}');
            }
            case List<?> l -> {
                sb.append('[');
                for (int i = 0; i < l.size(); i++) {
                    if (i > 0) sb.append(',');
                    writeJson(sb, l.get(i));
                }
                sb.append(']');
            }
            default -> {
                sb.append('"');
                for (char c : value.toString().toCharArray()) {
                    if (c == '"' || c == '\\') sb.append('\\').append(c);
                    else if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
                sb.append('"');
            }
        }
    }
}
