/*
 * OpenGGF isolated worker launcher for macOS (trusted, unsandboxed side).
 *
 * Purpose: start the Java worker (com.openggf.isolation.IsolatedGameMain)
 * under a deny-by-default Seatbelt profile via the independently signed
 * OpenGGFWorker.app helper, and supervise it: host loss, termination
 * requests, memory overuse and loss of the reaper kill the worker, and a
 * detached reaper kills it if this launcher is itself killed (SIGKILL).
 *
 * Contract (shared with Windows, see ../../platforms.md):
 *   openggf-isolate <absolute worker runtime directory>
 *   - exactly one argument, which must be the runtime sealed inside the
 *     sibling OpenGGFWorker.app: <launcher dir>/OpenGGFWorker.app/Contents/runtime;
 *   - stdin and stdout must be pipes or sockets; they become the worker's
 *     stdin/stdout directly (binary protocol, no launcher text);
 *   - diagnostics and a bounded copy of worker stderr go to stderr.
 *
 * Fail-closed rule: the worker bundle's code signature must satisfy the
 * requirement compiled in (OPENGGF_WORKER_REQUIREMENT, normally a cdhash pin)
 * and carry no sandbox entitlements, the reaper must be running, and the
 * helper must report a functionally verified Seatbelt profile before the
 * launcher lets it exec Java. Otherwise the launcher exits EXIT_SANDBOX (71)
 * and no worker code runs.
 */
#include "common.h"

#include <CoreFoundation/CoreFoundation.h>
#include <dirent.h>
#include <fts.h>
#include <pwd.h>
#include <Security/Security.h>
#include <errno.h>
#include <fcntl.h>
#include <libgen.h>
#include <libproc.h>
#include <limits.h>
#include <mach-o/dyld.h>
#include <poll.h>
#include <signal.h>
#include <spawn.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/event.h>
#include <sys/file.h>
#include <sys/proc_info.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <unistd.h>

#ifndef OPENGGF_WORKER_REQUIREMENT
#error "build.sh must define OPENGGF_WORKER_REQUIREMENT (code requirement for OpenGGFWorker.app)"
#endif

#define FOOTPRINT_LIMIT_BYTES (1536ULL * 1024 * 1024)
#define STDERR_RELAY_LIMIT (64 * 1024)
#define WATCHDOG_MS 250
#define HANDSHAKE_TIMEOUT_MS 20000
#define STALE_UNLOCKED_ROOT_SECONDS 600
#define REAPER_KILL_WAIT_MS 10000

static void diag(const char *fmt, ...) {
    char buf[2048];
    int n = snprintf(buf, sizeof(buf) - 1, "openggf-isolation: ");
    va_list ap;
    va_start(ap, fmt);
    int m = vsnprintf(buf + n, sizeof(buf) - 1 - (size_t)n, fmt, ap);
    va_end(ap);
    if (m < 0) m = 0;
    n += m;
    if (n > (int)sizeof(buf) - 2) n = (int)sizeof(buf) - 2;
    buf[n++] = '\n';
    (void)!write(2, buf, (size_t)n);
}

static int is_stream_fd(int fd) {
    struct stat st;
    return fstat(fd, &st) == 0 && (S_ISFIFO(st.st_mode) || S_ISSOCK(st.st_mode));
}

/* ---- code signature validation ------------------------------------------ */

/* The helper must carry no entitlements at all (in particular not
 * app-sandbox: the helper applies its own Seatbelt profile, and an App
 * Sandbox would add a persistent container). The JNI host may carry only
 * cs.allow-jit (hardened-runtime release builds need it for the JIT). */
static int entitlements_ok(SecStaticCodeRef code, int allow_jit) {
    CFDictionaryRef info = NULL;
    int ok = 0;
    if (SecCodeCopySigningInformation(code, kSecCSRequirementInformation | kSecCSSigningInformation, &info) !=
            errSecSuccess || !info)
        return 0;
    CFTypeRef ent = CFDictionaryGetValue(info, kSecCodeInfoEntitlementsDict);
    if (!ent) {
        ok = 1;
    } else if (CFGetTypeID(ent) == CFDictionaryGetTypeID()) {
        CFDictionaryRef d = (CFDictionaryRef)ent;
        CFIndex count = CFDictionaryGetCount(d);
        CFTypeRef jit = CFDictionaryGetValue(d, CFSTR("com.apple.security.cs.allow-jit"));
        ok = count == 0 || (allow_jit && count == 1 && jit == kCFBooleanTrue);
    }
    CFRelease(info);
    return ok;
}

static SecStaticCodeRef static_code(const char *path) {
    CFURLRef url = CFURLCreateFromFileSystemRepresentation(NULL, (const UInt8 *)path, (CFIndex)strlen(path), false);
    SecStaticCodeRef code = NULL;
    if (url) {
        if (SecStaticCodeCreateWithPath(url, kSecCSDefaultFlags, &code) != errSecSuccess) code = NULL;
        CFRelease(url);
    }
    return code;
}

static int validate_worker_bundle(const char *bundle, const char *java) {
    SecRequirementRef req = NULL;
    SecStaticCodeRef code = static_code(bundle), jcode = static_code(java);
    int ok = 0;
    OSStatus st;
    if (!code || !jcode) {
        diag("cannot open worker bundle code");
        goto out;
    }
    if (SecRequirementCreateWithString(CFSTR(OPENGGF_WORKER_REQUIREMENT), kSecCSDefaultFlags, &req) != errSecSuccess) {
        diag("compiled worker requirement does not parse");
        goto out;
    }
    st = SecStaticCodeCheckValidity(code, kSecCSCheckAllArchitectures | kSecCSStrictValidate | kSecCSCheckNestedCode,
                                    req);
    if (st != errSecSuccess) {
        diag("worker bundle signature invalid or not the pinned build (OSStatus %d)", (int)st);
        goto out;
    }
    st = SecStaticCodeCheckValidity(jcode, kSecCSCheckAllArchitectures | kSecCSStrictValidate, NULL);
    if (st != errSecSuccess) {
        diag("bundled JVM host signature invalid (OSStatus %d)", (int)st);
        goto out;
    }
    if (!entitlements_ok(code, 0)) {
        diag("worker helper must be signed without entitlements");
        goto out;
    }
    if (!entitlements_ok(jcode, 1)) {
        diag("bundled JVM host may carry only com.apple.security.cs.allow-jit");
        goto out;
    }
    ok = 1;
out:
    if (req) CFRelease(req);
    if (code) CFRelease(code);
    if (jcode) CFRelease(jcode);
    return ok;
}

/* ---- helpers ------------------------------------------------------------- */

static int read_byte_timeout(int fd, int timeout_ms, char *out) {
    struct pollfd p = { fd, POLLIN, 0 };
    int r;
    do {
        r = poll(&p, 1, timeout_ms);
    } while (r < 0 && errno == EINTR);
    if (r <= 0) return -1;
    ssize_t n;
    do {
        n = read(fd, out, 1);
    } while (n < 0 && errno == EINTR);
    return (int)n; /* 1 = byte, 0 = EOF, -1 = error */
}

static void kill_and_reap(pid_t pid, int *status, int *reaped) {
    if (*reaped) return;
    kill(pid, SIGKILL);
    while (waitpid(pid, status, 0) < 0 && errno == EINTR) {
    }
    *reaped = 1;
}

static void relay_stderr_chunk(const char *buf, size_t len, size_t *relayed, int *truncated) {
    if (*relayed < STDERR_RELAY_LIMIT) {
        size_t take = len;
        if (*relayed + take > STDERR_RELAY_LIMIT) take = STDERR_RELAY_LIMIT - *relayed;
        (void)!write(2, buf, take);
        *relayed += take;
        if (take < len && !*truncated) {
            *truncated = 1;
            diag("worker stderr exceeded %d bytes; discarding the rest", STDERR_RELAY_LIMIT);
        }
    } else if (!*truncated) {
        *truncated = 1;
        diag("worker stderr exceeded %d bytes; discarding the rest", STDERR_RELAY_LIMIT);
    }
}

/* Drains any buffered helper/dyld/JVM stderr once the worker has been reaped,
 * bounded to STDERR_RELAY_LIMIT. Non-blocking so it never hangs if anything
 * else unexpectedly still holds the write end. */
static void drain_stderr(int fd, size_t *relayed, int *truncated) {
    if (fd < 0) return;
    int flags = fcntl(fd, F_GETFL, 0);
    if (flags >= 0) (void)fcntl(fd, F_SETFL, flags | O_NONBLOCK);
    for (;;) {
        char buf[4096];
        ssize_t r = read(fd, buf, sizeof(buf));
        if (r < 0) {
            if (errno == EINTR) continue;
            break;
        }
        if (r == 0) break;
        relay_stderr_chunk(buf, (size_t)r, relayed, truncated);
    }
}

/* ---- private session directory ------------------------------------------ */

/* Deletes a tree the (dead) worker wrote. Never follows symlinks, stays on
 * one device, and undoes chmod/chflags tricks before unlinking. */
static void remove_tree(const char *path) {
    char *paths[2] = { (char *)path, NULL };
    FTS *fts = fts_open(paths, FTS_PHYSICAL | FTS_NOCHDIR | FTS_XDEV, NULL);
    if (!fts) return;
    FTSENT *e;
    while ((e = fts_read(fts)) != NULL) {
        switch (e->fts_info) {
            case FTS_D:
                lchflags(e->fts_accpath, 0);
                chmod(e->fts_accpath, 0700); /* FTS_D is a real directory (FTS_PHYSICAL) */
                break;
            case FTS_DP:
                rmdir(e->fts_accpath);
                break;
            case FTS_F:
            case FTS_SL:
            case FTS_SLNONE:
            case FTS_DEFAULT:
                lchflags(e->fts_accpath, 0);
                unlink(e->fts_accpath);
                break;
            default:
                break;
        }
    }
    fts_close(fts);
}

static int user_temp_dir(char *out, size_t cap) {
    char tmp[PATH_MAX];
    size_t n = confstr(_CS_DARWIN_USER_TEMP_DIR, tmp, sizeof(tmp));
    return n > 0 && n <= sizeof(tmp) && realpath(tmp, out) && strlen(out) < cap;
}

/* Removes session roots no live launcher or reaper holds (left behind only
 * if both were killed). A root without a lock file is only removed once it
 * is old, so a launcher between mkdtemp and its locked open is not raced. */
static void sweep_stale_roots(const char *tmp) {
    DIR *d = opendir(tmp);
    if (!d) return;
    struct dirent *de;
    time_t now = time(NULL);
    while ((de = readdir(d)) != NULL) {
        char root[PATH_MAX], lock[PATH_MAX];
        struct stat st;
        if (strncmp(de->d_name, SESSION_ROOT_PREFIX, strlen(SESSION_ROOT_PREFIX)) != 0) continue;
        if ((size_t)snprintf(root, sizeof(root), "%s/%s", tmp, de->d_name) >= sizeof(root)) continue;
        if (lstat(root, &st) != 0 || !S_ISDIR(st.st_mode) || st.st_uid != getuid()) continue;
        snprintf(lock, sizeof(lock), "%s/" SESSION_LOCK_NAME, root);
        int fd = open(lock, O_RDONLY | O_NOFOLLOW | O_CLOEXEC);
        if (fd < 0) {
            if (errno == ENOENT && now - st.st_mtime > STALE_UNLOCKED_ROOT_SECONDS) remove_tree(root);
            continue;
        }
        if (flock(fd, LOCK_EX | LOCK_NB) == 0) remove_tree(root);
        close(fd);
    }
    closedir(d);
}

/* Creates <user temp>/openggf-isolation-XXXXXXXX (0700) holding a lock file
 * opened with O_EXLOCK and an empty 0700 scratch directory. */
static int create_session(char *root, size_t root_cap, char *scratch, size_t scratch_cap, int *lock_fd) {
    char tmp[PATH_MAX], lock[PATH_MAX];
    if (!user_temp_dir(tmp, sizeof(tmp)) || !openggf_profile_safe_path(tmp)) {
        diag("cannot resolve a usable per-user temp directory");
        return 0;
    }
    sweep_stale_roots(tmp);
    if ((size_t)snprintf(root, root_cap, "%s/" SESSION_ROOT_PREFIX "XXXXXXXX", tmp) >= root_cap || !mkdtemp(root)) {
        diag("cannot create the session directory: %s", strerror(errno));
        return 0;
    }
    snprintf(lock, sizeof(lock), "%s/" SESSION_LOCK_NAME, root);
    *lock_fd = open(lock, O_RDWR | O_CREAT | O_EXCL | O_NOFOLLOW | O_EXLOCK | O_NONBLOCK | O_CLOEXEC, 0600);
    if (*lock_fd < 0 || (size_t)snprintf(scratch, scratch_cap, "%s/" SESSION_SCRATCH_NAME, root) >= scratch_cap ||
        mkdir(scratch, 0700) != 0 || chmod(scratch, 0700) != 0) {
        diag("cannot prepare the session directory: %s", strerror(errno));
        if (*lock_fd >= 0) close(*lock_fd);
        *lock_fd = -1;
        remove_tree(root);
        return 0;
    }
    return 1;
}

/* ---- reaper --------------------------------------------------------------- */

/* Identity of the worker process: its pid plus its start time, which
 * survives the helper's exec and changes on pid reuse. */
struct worker_id {
    pid_t pid;
    uint64_t start_sec;
    uint64_t start_usec;
};

#define REAPER_MSG_WORKER 'P' /* followed by struct worker_id */
#define REAPER_MSG_DONE 'D'   /* launcher finished and cleaned up normally */

static int proc_start(pid_t pid, uint64_t *sec, uint64_t *usec) {
    struct proc_bsdinfo bi;
    if (proc_pidinfo(pid, PROC_PIDTBSDINFO, 0, &bi, (int)sizeof(bi)) != (int)sizeof(bi)) return 0;
    *sec = bi.pbi_start_tvsec;
    *usec = bi.pbi_start_tvusec;
    return 1;
}

static int worker_still_same(const struct worker_id *w) {
    uint64_t sec, usec;
    return proc_start(w->pid, &sec, &usec) && sec == w->start_sec && usec == w->start_usec;
}

/*
 * Runs in a child forked before any framework call (so the fork is
 * single-threaded). It is not sandboxed and not in the host's or worker's
 * process group or session, so group signals and the sandboxed worker
 * (Seatbelt allows signals only to itself) cannot reach it. It holds the
 * session lock and the read end of the life pipe. EOF on that pipe without
 * REAPER_MSG_DONE means the launcher died, however it died, including
 * SIGKILL: the reaper then kills the worker it was told about (after
 * checking its identity) and deletes the session directory.
 */
static void reaper_main(int life_fd, int ready_fd, int lock_fd, const char *root) {
    struct worker_id w;
    unsigned char buf[1 + sizeof(struct worker_id)];
    size_t have = 0;
    int known = 0, exited = 0;
    setsid();
    signal(SIGTERM, SIG_IGN);
    signal(SIGINT, SIG_IGN);
    signal(SIGHUP, SIG_IGN);
    signal(SIGPIPE, SIG_IGN);
    int devnull = open("/dev/null", O_RDWR);
    if (devnull >= 0) {
        dup2(devnull, 0);
        dup2(devnull, 1);
        dup2(devnull, 2);
        if (devnull > 2) close(devnull);
    }
    /* Hold nothing the host might wait on: only the life pipe, the ready
     * pipe and the session lock stay open. */
    for (int fd = 3, max = getdtablesize(); fd < max; fd++)
        if (fd != life_fd && fd != ready_fd && fd != lock_fd) close(fd);
    int kq = kqueue();
    struct kevent ev;
    EV_SET(&ev, (uintptr_t)life_fd, EVFILT_READ, EV_ADD, 0, 0, NULL);
    char ok = (kq >= 0 && kevent(kq, &ev, 1, NULL, 0, NULL) == 0) ? 'R' : 'F';
    (void)!write(ready_fd, &ok, 1);
    close(ready_fd);
    if (ok != 'R') _exit(1);
    for (;;) {
        struct kevent got[2];
        int k = kevent(kq, NULL, 0, got, 2, NULL);
        if (k < 0) {
            if (errno == EINTR) continue;
            break;
        }
        int launcher_gone = 0;
        for (int i = 0; i < k; i++) {
            if (got[i].filter == EVFILT_PROC) {
                exited = 1;
            } else if (got[i].filter == EVFILT_READ) {
                ssize_t r = read(life_fd, buf + have, sizeof(buf) - have);
                if (r <= 0) {
                    launcher_gone = 1;
                    continue;
                }
                have += (size_t)r;
                if (buf[0] == REAPER_MSG_DONE) _exit(0);
                if (buf[0] == REAPER_MSG_WORKER && have == sizeof(buf) && !known) {
                    memcpy(&w, buf + 1, sizeof(w));
                    known = 1;
                    have = 0;
                    struct kevent pev;
                    EV_SET(&pev, (uintptr_t)w.pid, EVFILT_PROC, EV_ADD, NOTE_EXIT, 0, NULL);
                    if (kevent(kq, &pev, 1, NULL, 0, NULL) != 0) exited = 1; /* already gone */
                } else if (buf[0] != REAPER_MSG_WORKER || have == sizeof(buf)) {
                    launcher_gone = 1; /* protocol violation: treat as loss */
                }
            }
        }
        if (launcher_gone) break;
    }
    if (known && !exited) {
        struct timespec zero = { 0, 0 };
        struct kevent got;
        while (kevent(kq, NULL, 0, &got, 1, &zero) == 1)
            if (got.filter == EVFILT_PROC) exited = 1;
        if (!exited && worker_still_same(&w)) {
            kill(w.pid, SIGKILL);
            struct timespec wait = { REAPER_KILL_WAIT_MS / 1000, 0 };
            while (!exited && kevent(kq, NULL, 0, &got, 1, &wait) == 1)
                if (got.filter == EVFILT_PROC) exited = 1;
        }
    }
    remove_tree(root);
    _exit(0);
}

static pid_t start_reaper(const char *root, int lock_fd, int *life_write) {
    int life[2], ready[2];
    if (pipe(life) != 0) return -1;
    if (pipe(ready) != 0) {
        close(life[0]);
        close(life[1]);
        return -1;
    }
    pid_t pid = fork();
    if (pid == 0) {
        close(life[1]);
        close(ready[0]);
        reaper_main(life[0], ready[1], lock_fd, root);
        _exit(1);
    }
    close(life[0]);
    close(ready[1]);
    char b = 0;
    if (pid < 0 || read_byte_timeout(ready[0], HANDSHAKE_TIMEOUT_MS, &b) != 1 || b != 'R') {
        close(ready[0]);
        close(life[1]);
        if (pid > 0) {
            kill(pid, SIGKILL);
            waitpid(pid, NULL, 0);
        }
        return -1;
    }
    close(ready[0]);
    fcntl(life[1], F_SETFD, FD_CLOEXEC);
    *life_write = life[1];
    return pid;
}

static int tell_reaper_worker(int life_write, pid_t pid) {
    struct worker_id w = { pid, 0, 0 };
    unsigned char msg[1 + sizeof(w)];
    if (!proc_start(pid, &w.start_sec, &w.start_usec)) return 0;
    msg[0] = REAPER_MSG_WORKER;
    memcpy(msg + 1, &w, sizeof(w));
    return write(life_write, msg, sizeof(msg)) == (ssize_t)sizeof(msg); /* < PIPE_BUF: atomic */
}

/* ---- main ---------------------------------------------------------------- */

int main(int argc, char **argv) {
    char exe[PATH_MAX], real_exe[PATH_MAX], dir[PATH_MAX], bundle[PATH_MAX], helper[PATH_MAX], runtime[PATH_MAX],
        java[PATH_MAX], resolved[PATH_MAX], root[PATH_MAX], scratch[PATH_MAX], home[PATH_MAX];
    uint32_t size = sizeof(exe);
    int ready_pipe[2] = { -1, -1 }, go_pipe[2] = { -1, -1 }, err_pipe[2] = { -1, -1 };
    int result = EXIT_SANDBOX, status = 0, reaped = 0, session = 0, lock_fd = -1, life_w = -1, reaper_reaped = 0;
    size_t relayed = 0;
    int truncated = 0;
    pid_t pid = -1, reaper = -1;

    signal(SIGPIPE, SIG_IGN);
    if (argc != 2 || argv[1][0] != '/') {
        diag("usage: openggf-isolate <absolute worker runtime directory> (exactly one argument)");
        return EXIT_USAGE;
    }
    if (!is_stream_fd(0) || !is_stream_fd(1)) {
        diag("stdin and stdout must both be pipes or sockets (binary protocol channel)");
        return EXIT_CONFIG;
    }
    if (_NSGetExecutablePath(exe, &size) != 0 || !realpath(exe, real_exe)) {
        diag("cannot resolve launcher path");
        return EXIT_SANDBOX;
    }
    snprintf(dir, sizeof(dir), "%s", real_exe);
    snprintf(bundle, sizeof(bundle), "%s/" WORKER_BUNDLE_NAME, dirname(dir));
    snprintf(helper, sizeof(helper), "%s" WORKER_HELPER_REL, bundle);
    snprintf(runtime, sizeof(runtime), "%s" WORKER_RUNTIME_REL, bundle);
    snprintf(java, sizeof(java), "%s" WORKER_JAVA_REL, runtime);
    if (!realpath(argv[1], resolved) || strcmp(resolved, argv[1]) != 0 || strcmp(argv[1], runtime) != 0) {
        diag("runtime directory must be the canonical path %s", runtime);
        return EXIT_CONFIG;
    }
    if (!openggf_profile_safe_path(runtime)) {
        diag("runtime path contains a quote, backslash or control character");
        return EXIT_CONFIG;
    }

    pid_t host = getppid();
    if (host <= 1) {
        diag("host already exited");
        return EXIT_SANDBOX;
    }
    if (strcmp(OPENGGF_ISOLATION_TIER, "release") != 0)
        diag("isolation tier %s: CI and development only, not a releasable boundary (platforms.md)",
             OPENGGF_ISOLATION_TIER);

    /* Session directory and reaper come first: the reaper is forked before
     * any framework call, while this process is still single-threaded. */
    if (!create_session(root, sizeof(root), scratch, sizeof(scratch), &lock_fd)) return EXIT_SANDBOX;
    session = 1;
    reaper = start_reaper(root, lock_fd, &life_w);
    if (reaper < 0) {
        diag("cannot start the reaper that kills the worker if this launcher dies");
        goto fail;
    }

    if (!validate_worker_bundle(bundle, java)) goto fail;
    {
        struct passwd *pw = getpwuid(getuid());
        if (!pw || !pw->pw_dir || !realpath(pw->pw_dir, home)) {
            diag("cannot resolve the home directory");
            goto fail;
        }
    }

    if (pipe(ready_pipe) || pipe(go_pipe) || pipe(err_pipe)) {
        diag("pipe failed: %s", strerror(errno));
        goto fail;
    }
    fcntl(ready_pipe[0], F_SETFD, FD_CLOEXEC);
    fcntl(go_pipe[1], F_SETFD, FD_CLOEXEC);
    fcntl(err_pipe[0], F_SETFD, FD_CLOEXEC);

    {
        posix_spawnattr_t at;
        posix_spawn_file_actions_t fa;
        sigset_t all, none;
        sigfillset(&all);
        sigemptyset(&none);
        posix_spawnattr_init(&at);
        posix_spawnattr_setflags(&at, POSIX_SPAWN_CLOEXEC_DEFAULT | POSIX_SPAWN_SETPGROUP | POSIX_SPAWN_SETSIGDEF |
                                          POSIX_SPAWN_SETSIGMASK);
        posix_spawnattr_setpgroup(&at, 0);
        posix_spawnattr_setsigdefault(&at, &all);
        posix_spawnattr_setsigmask(&at, &none);
        posix_spawn_file_actions_init(&fa);
        posix_spawn_file_actions_addinherit_np(&fa, 0);
        posix_spawn_file_actions_addinherit_np(&fa, 1);
        posix_spawn_file_actions_adddup2(&fa, err_pipe[1], 2);
        posix_spawn_file_actions_adddup2(&fa, ready_pipe[1], HELPER_FD_READY);
        posix_spawn_file_actions_adddup2(&fa, go_pipe[0], HELPER_FD_GO);
        char *const hargv[] = { helper, "--session", runtime, scratch, NULL };
        char *const henv[] = { "PATH=/usr/bin:/bin", NULL };
        int rc = posix_spawn(&pid, helper, &fa, &at, hargv, henv);
        posix_spawn_file_actions_destroy(&fa);
        posix_spawnattr_destroy(&at);
        if (rc != 0) {
            diag("posix_spawn(helper) failed: %s", strerror(rc));
            pid = -1;
            goto fail;
        }
    }
    close(ready_pipe[1]);
    close(go_pipe[0]);
    close(err_pipe[1]);
    ready_pipe[1] = go_pipe[0] = err_pipe[1] = -1;

    /* The reaper learns the worker's identity before the helper may exec. */
    if (!tell_reaper_worker(life_w, pid)) {
        diag("cannot register the worker with the reaper");
        goto fail;
    }

    /* Handshake: the helper verified its profile from the inside; confirm
     * from the outside before allowing the exec. */
    {
        char b = 0;
        int r = read_byte_timeout(ready_pipe[0], HANDSHAKE_TIMEOUT_MS, &b);
        if (r != 1 || b != HS_READY) {
            diag("worker helper could not establish the sandbox");
            goto fail;
        }
        char path[PROC_PIDPATHINFO_MAXSIZE];
        if (proc_pidpath(pid, path, sizeof(path)) <= 0 || strcmp(path, helper) != 0) {
            diag("helper process identity mismatch");
            goto fail;
        }
        if (sandbox_check(pid, NULL, OPENGGF_SANDBOX_FILTER_NONE) <= 0 ||
            sandbox_check(pid, "file-read-data", OPENGGF_SANDBOX_FILTER_PATH, home) <= 0) {
            diag("helper is not sandboxed according to sandbox_check");
            goto fail;
        }
        char go = HS_GO;
        if (write(go_pipe[1], &go, 1) != 1) goto fail;
        close(go_pipe[1]);
        go_pipe[1] = -1;
        r = read_byte_timeout(ready_pipe[0], HANDSHAKE_TIMEOUT_MS, &b);
        if (r != 0) {
            diag("worker exec failed");
            goto fail;
        }
        if (proc_pidpath(pid, path, sizeof(path)) <= 0 || strcmp(path, java) != 0) {
            diag("worker process identity mismatch after exec");
            goto fail;
        }
        if (sandbox_check(pid, NULL, OPENGGF_SANDBOX_FILTER_NONE) <= 0 ||
            sandbox_check(pid, "file-read-data", OPENGGF_SANDBOX_FILTER_PATH, home) <= 0) {
            diag("worker is not sandboxed after exec");
            goto fail;
        }
    }

    /* Supervision. */
    {
        int kq = kqueue();
        struct kevent ev[7];
        int n = 0;
        signal(SIGTERM, SIG_IGN);
        signal(SIGINT, SIG_IGN);
        signal(SIGHUP, SIG_IGN);
        EV_SET(&ev[n++], (uintptr_t)reaper, EVFILT_PROC, EV_ADD, NOTE_EXIT, 0, NULL);
        EV_SET(&ev[n++], (uintptr_t)SIGTERM, EVFILT_SIGNAL, EV_ADD, 0, 0, NULL);
        EV_SET(&ev[n++], (uintptr_t)SIGINT, EVFILT_SIGNAL, EV_ADD, 0, 0, NULL);
        EV_SET(&ev[n++], (uintptr_t)SIGHUP, EVFILT_SIGNAL, EV_ADD, 0, 0, NULL);
        EV_SET(&ev[n++], (uintptr_t)err_pipe[0], EVFILT_READ, EV_ADD, 0, 0, NULL);
        EV_SET(&ev[n++], 1, EVFILT_TIMER, EV_ADD, 0, WATCHDOG_MS, NULL);
        if (kq < 0 || kevent(kq, ev, n, NULL, 0, NULL) < 0) {
            diag("kqueue setup failed (or the reaper is gone): %s", strerror(errno));
            if (kq >= 0) close(kq);
            kill_and_reap(pid, &status, &reaped);
            goto report;
        }
        struct kevent pidev;
        EV_SET(&pidev, (uintptr_t)pid, EVFILT_PROC, EV_ADD, NOTE_EXIT, 0, NULL);
        if (kevent(kq, &pidev, 1, NULL, 0, NULL) < 0) {
            if (waitpid(pid, &status, WNOHANG) == pid) {
                reaped = 1;
            } else {
                diag("kqueue worker registration failed: %s", strerror(errno));
                kill_and_reap(pid, &status, &reaped);
            }
            close(kq);
            goto report;
        }
        struct kevent hostev;
        EV_SET(&hostev, (uintptr_t)host, EVFILT_PROC, EV_ADD, NOTE_EXIT, 0, NULL);
        if (kevent(kq, &hostev, 1, NULL, 0, NULL) < 0 || getppid() != host) {
            diag("host exited");
            close(kq);
            kill_and_reap(pid, &status, &reaped);
            goto report;
        }
        int err_open = 1, ended = 0;
        while (!ended) {
            struct kevent got[8];
            int k = kevent(kq, NULL, 0, got, 8, NULL);
            if (k < 0) {
                if (errno == EINTR) continue;
                kill_and_reap(pid, &status, &reaped);
                break;
            }
            for (int i = 0; i < k && !ended; i++) {
                struct kevent *e = &got[i];
                if (e->filter == EVFILT_PROC && (pid_t)e->ident == host) {
                    diag("host exited; worker killed");
                    kill_and_reap(pid, &status, &reaped);
                    ended = 1;
                } else if (e->filter == EVFILT_PROC && (pid_t)e->ident == reaper) {
                    diag("reaper exited; worker killed (it could no longer be stopped if this launcher died)");
                    kill_and_reap(pid, &status, &reaped);
                    while (waitpid(reaper, NULL, 0) < 0 && errno == EINTR) {
                    }
                    reaper_reaped = 1;
                    ended = 1;
                } else if (e->filter == EVFILT_PROC && (pid_t)e->ident == pid) {
                    while (waitpid(pid, &status, 0) < 0 && errno == EINTR) {
                    }
                    reaped = 1;
                    ended = 1;
                } else if (e->filter == EVFILT_SIGNAL) {
                    diag("stop requested; worker killed");
                    kill_and_reap(pid, &status, &reaped);
                    ended = 1;
                } else if (e->filter == EVFILT_READ && err_open) {
                    char buf[4096];
                    ssize_t r = read(err_pipe[0], buf, sizeof(buf));
                    if (r <= 0) {
                        struct kevent del;
                        EV_SET(&del, (uintptr_t)err_pipe[0], EVFILT_READ, EV_DELETE, 0, 0, NULL);
                        kevent(kq, &del, 1, NULL, 0, NULL);
                        err_open = 0;
                    } else {
                        relay_stderr_chunk(buf, (size_t)r, &relayed, &truncated);
                    }
                } else if (e->filter == EVFILT_TIMER) {
                    struct rusage_info_v4 ri;
                    if (proc_pid_rusage(pid, RUSAGE_INFO_V4, (rusage_info_t *)&ri) == 0 &&
                        ri.ri_phys_footprint > FOOTPRINT_LIMIT_BYTES) {
                        diag("worker memory footprint exceeded %llu MiB; killed", FOOTPRINT_LIMIT_BYTES >> 20);
                        kill_and_reap(pid, &status, &reaped);
                        ended = 1;
                    } else {
                        pid_t kids[4];
                        memset(kids, 0, sizeof(kids));
                        if (proc_listchildpids(pid, kids, (int)sizeof(kids)) > 0) {
                            diag("isolation breach: worker created a process; killed");
                            for (int j = 0; j < 4; j++)
                                if (kids[j] > 0) kill(kids[j], SIGKILL);
                            kill_and_reap(pid, &status, &reaped);
                            ended = 1;
                        }
                    }
                }
            }
        }
        close(kq);
    }
report:
    /* Report like the Linux launcher: worker status, or 128+signal. */
    if (!reaped) kill_and_reap(pid, &status, &reaped);
    if (err_pipe[1] >= 0) {
        close(err_pipe[1]);
        err_pipe[1] = -1;
    }
    drain_stderr(err_pipe[0], &relayed, &truncated);
    if (WIFEXITED(status)) {
        result = WEXITSTATUS(status);
    } else {
        result = 128 + (WIFSIGNALED(status) ? WTERMSIG(status) : SIGKILL);
        diag("worker ended by signal %d", result - 128);
    }
    goto done;

fail:
    result = EXIT_SANDBOX;
    if (pid > 0) kill_and_reap(pid, &status, &reaped);
    if (err_pipe[1] >= 0) {
        close(err_pipe[1]);
        err_pipe[1] = -1;
    }
    drain_stderr(err_pipe[0], &relayed, &truncated);
    diag("isolation could not be established; the worker was not started");

done:
    if (pid > 0 && !reaped) kill_and_reap(pid, &status, &reaped);
    if (ready_pipe[0] >= 0) close(ready_pipe[0]);
    if (ready_pipe[1] >= 0) close(ready_pipe[1]);
    if (go_pipe[0] >= 0) close(go_pipe[0]);
    if (go_pipe[1] >= 0) close(go_pipe[1]);
    if (err_pipe[1] >= 0) close(err_pipe[1]);
    if (err_pipe[0] >= 0) close(err_pipe[0]);
    /* The worker is dead and reaped: delete its scratch, then release the
     * reaper. If this launcher dies anywhere before here, the reaper does both. */
    if (session) remove_tree(root);
    if (lock_fd >= 0) close(lock_fd);
    if (life_w >= 0) {
        char d = REAPER_MSG_DONE;
        (void)!write(life_w, &d, 1);
        close(life_w);
    }
    if (reaper > 0 && !reaper_reaped) {
        int i = 0;
        while (waitpid(reaper, NULL, WNOHANG) == 0 && i++ < 50) usleep(20000);
        if (i > 50) {
            kill(reaper, SIGKILL);
            waitpid(reaper, NULL, 0);
        }
    }
    return result;
}
