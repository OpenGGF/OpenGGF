/*
 * OpenGGF macOS worker helper: the sandboxing side of the isolation launcher.
 *
 * This executable is the main executable of OpenGGFWorker.app, signed with
 * NO entitlements (it is deliberately not an App Sandbox app: App Sandbox
 * cannot remove pasteboard or WindowServer access and forces a persistent
 * per-bundle-ID container shared by every session; see platforms.md).
 * While still trusted code it:
 *   1. checks that it was given this bundle's runtime and a launcher-created
 *      private session scratch directory;
 *   2. removes the ability to create processes (RLIMIT_NPROC) and proves it;
 *   3. applies a deny-by-default Seatbelt profile with sandbox_init(3):
 *      no mach-lookup at all (so no pasteboard, WindowServer, LaunchServices,
 *      Apple events, cfprefsd or TCC), no network, no IOKit, no process
 *      creation, no user files, write access only inside the session
 *      scratch, executable mappings only from the sealed runtime and the OS;
 *   4. verifies that profile functionally from the inside;
 *   5. reports to the launcher, and on its go-ahead execs the fixed JNI host,
 *      which inherits the profile (Seatbelt profiles survive exec and cannot
 *      be removed by the sandboxed process).
 *
 * Mode (internal interface, launcher -> helper only):
 *   openggf-worker-helper --session <runtime dir> <scratch dir>
 *       fds 0,1,2 = worker stdio, fd 3 = ready (write), fd 4 = go (read)
 */
#include "common.h"

#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <mach-o/dyld.h>
#include <mach/mach.h>
#include <netinet/in.h>
#include <pwd.h>
#include <servers/bootstrap.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/resource.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <unistd.h>
#include <arpa/inet.h>

/* sandbox_init(3) and sandbox_free_error(3) are public but deprecated since
 * macOS 10.8; with flags 0 the profile argument is SBPL source. This is the
 * mechanism behind sandbox-exec(1) and the one Chromium and Firefox use for
 * their content processes. Declared here so the build does not depend on the
 * deprecation attributes of <sandbox.h>. */
int sandbox_init(const char *profile, uint64_t flags, char **errorbuf);
void sandbox_free_error(char *errorbuf);

#define PROFILE_CAP 16384

/* A service every login and CI session publishes (notifyd). Reachable before
 * the profile is applied, so its denial afterwards proves mach-lookup is
 * blocked in general, not just that a GUI service happens to be absent. */
#define CONTROL_MACH_SERVICE "com.apple.system.notification_center"

static const char *const FORBIDDEN_MACH_SERVICES[] = {
    "com.apple.pasteboard.1",              /* general pasteboard */
    "com.apple.windowserver.active",       /* WindowServer / CoreGraphics */
    "com.apple.coreservices.launchservicesd",
    "com.apple.coreservices.appleevents",
    "com.apple.tccd",
    "com.apple.cfprefsd.agent",
};

static void note(const char *fmt, ...) {
    /* fd 2 is the launcher's bounded stderr relay, never the protocol. */
    char buf[1024];
    int n = snprintf(buf, sizeof(buf), "openggf-worker-helper: ");
    va_list ap;
    va_start(ap, fmt);
    int m = vsnprintf(buf + n, sizeof(buf) - 2 - (size_t)n, fmt, ap);
    va_end(ap);
    if (m < 0) m = 0;
    n += m;
    if (n > (int)sizeof(buf) - 2) n = (int)sizeof(buf) - 2;
    buf[n++] = '\n';
    (void)!write(2, buf, (size_t)n);
}

static void report(char code) {
    (void)!write(HELPER_FD_READY, &code, 1);
}

static int is_sandboxed_self(void) {
    return sandbox_check(getpid(), NULL, OPENGGF_SANDBOX_FILTER_NONE) > 0;
}

static int mach_service_reachable(const char *name) {
    mach_port_t port = MACH_PORT_NULL;
    kern_return_t kr = bootstrap_look_up(bootstrap_port, name, &port);
    if (kr == KERN_SUCCESS && port != MACH_PORT_NULL) mach_port_deallocate(mach_task_self(), port);
    return kr == KERN_SUCCESS;
}

static int is_private_dir(const char *path) {
    struct stat st;
    return lstat(path, &st) == 0 && S_ISDIR(st.st_mode) && st.st_uid == getuid() && (st.st_mode & 0777) == 0700;
}

/* scratch must be <canonical user temp>/openggf-isolation-XXXXXXXX/scratch,
 * canonical, private to this user, created by the launcher. */
static int valid_scratch(const char *scratch, char *root, size_t cap) {
    char tmp[PATH_MAX], tmp_real[PATH_MAX], real[PATH_MAX];
    size_t n = confstr(_CS_DARWIN_USER_TEMP_DIR, tmp, sizeof(tmp));
    if (n == 0 || n > sizeof(tmp) || !realpath(tmp, tmp_real)) return 0;
    if (!openggf_profile_safe_path(scratch) || !realpath(scratch, real) || strcmp(real, scratch) != 0) return 0;
    const char *slash = strrchr(scratch, '/');
    if (!slash || strcmp(slash + 1, SESSION_SCRATCH_NAME) != 0) return 0;
    size_t root_len = (size_t)(slash - scratch);
    if (root_len + 1 > cap) return 0;
    memcpy(root, scratch, root_len);
    root[root_len] = 0;
    const char *rslash = strrchr(root, '/');
    if (!rslash || (size_t)(rslash - root) != strlen(tmp_real) || strncmp(root, tmp_real, strlen(tmp_real)) != 0)
        return 0;
    if (strncmp(rslash + 1, SESSION_ROOT_PREFIX, strlen(SESSION_ROOT_PREFIX)) != 0 ||
        strlen(rslash + 1) != strlen(SESSION_ROOT_PREFIX) + 8)
        return 0;
    return is_private_dir(root) && is_private_dir(scratch);
}

static int own_bundle_runtime(char *out, size_t cap) {
    char exe[PATH_MAX], real[PATH_MAX];
    uint32_t size = sizeof(exe);
    if (_NSGetExecutablePath(exe, &size) != 0 || !realpath(exe, real)) return 0;
    size_t len = strlen(real), suffix = strlen(WORKER_HELPER_REL);
    if (len <= suffix || strcmp(real + len - suffix, WORKER_HELPER_REL) != 0) return 0;
    real[len - suffix] = 0;
    return (size_t)snprintf(out, cap, "%s" WORKER_RUNTIME_REL, real) < cap;
}

static int restrict_resources(void) {
    struct rlimit nproc = { 1, 1 };   /* any fork/posix_spawn by this uid now fails */
    struct rlimit core = { 0, 0 };
    struct rlimit fsize = { 1ULL << 30, 1ULL << 30 };
    struct rlimit nofile = { 4096, 4096 };
    if (setrlimit(RLIMIT_NPROC, &nproc) != 0 || setrlimit(RLIMIT_CORE, &core) != 0 ||
        setrlimit(RLIMIT_FSIZE, &fsize) != 0 || setrlimit(RLIMIT_NOFILE, &nofile) != 0) {
        note("setrlimit failed");
        return 0;
    }
    /* Prove it: a fork must now fail. */
    pid_t p = fork();
    if (p == 0) _exit(0);
    if (p > 0) {
        waitpid(p, NULL, 0);
        note("RLIMIT_NPROC did not prevent process creation");
        return 0;
    }
    if (errno != EAGAIN) {
        note("fork failed for an unexpected reason (errno %d)", errno);
        return 0;
    }
    return 1;
}

/* ---- Seatbelt profile ------------------------------------------------------ */

struct sb {
    char buf[PROFILE_CAP];
    size_t len;
    int overflow;
};

static void sb_add(struct sb *s, const char *fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    int n = vsnprintf(s->buf + s->len, sizeof(s->buf) - s->len, fmt, ap);
    va_end(ap);
    if (n < 0 || (size_t)n >= sizeof(s->buf) - s->len) {
        s->overflow = 1;
        return;
    }
    s->len += (size_t)n;
}

/* (literal "/a") (literal "/a/b") ... for every proper ancestor of path, so
 * realpath/stat of the runtime and scratch work without listing anything. */
static void sb_ancestors(struct sb *s, const char *path) {
    char tmp[PATH_MAX];
    snprintf(tmp, sizeof(tmp), "%s", path);
    for (char *p = tmp + 1; *p; p++) {
        if (*p == '/') {
            *p = 0;
            sb_add(s, " (literal \"%s\")", tmp);
            *p = '/';
        }
    }
}

/*
 * Some operations need a separate denial even with (deny default).
 * See the explicit rules in Firefox's SandboxPolicyContent.h. Nothing allows
 * mach-lookup, mach-register, iokit-open, network*, process-fork,
 * user-preference-*, ipc-posix-shm*, file-write outside the scratch,
 * file-write-flags/-acl/-xattr/-owner (so the launcher can always delete the
 * scratch), file-link, file-map-executable on the scratch, or reads of
 * /Users, /Volumes, /System/Volumes/Data, /Library, /private/etc or
 * /private/var outside the paths listed.
 *
 * dynamic-code-generation allows anonymous MAP_JIT / CodeCache pages that
 * HotSpot requires on Apple Silicon without allowing file-backed executable
 * mappings (file-map-executable) from the scratch directory.
 */
static int build_profile(struct sb *s, const char *runtime, const char *java, const char *scratch) {
    s->len = 0;
    s->overflow = 0;
    sb_add(s, "(version 1)\n(deny default)\n"
              "(deny file-map-executable)\n"
              "(deny process-info*)\n"
              "(deny nvram*)\n"
              "(deny iokit-get-properties)\n");
    /* The macOS process loader reads the root directory before main. Metadata
     * alone produces SIGABRT on macOS 15. Match this single directory entry
     * literally. A subpath rule here would expose the entire filesystem. */
    sb_add(s, "(allow file-read-data (literal \"/\"))\n");
    sb_add(s,
           "(allow file-read-metadata (literal \"/\")\n"
           "  (literal \"/System\") (literal \"/System/Volumes\") (literal \"/System/Volumes/Preboot\")\n"
           "  (literal \"/private\") (literal \"/private/preboot\") (literal \"/private/var\")\n"
           "  (literal \"/private/var/db\") (literal \"/var\") (literal \"/usr\") (literal \"/dev\")\n"
           "  (literal \"/Library\") (literal \"/Library/Apple\") (literal \"/Library/Apple/usr\")\n"
           "  (literal \"/Library/Apple/usr/libexec\")");
    sb_ancestors(s, runtime);
    sb_ancestors(s, scratch);
    sb_add(s, ")\n");
    sb_add(s,
           "(allow file-read* (subpath \"%s\") (subpath \"%s\")\n"
           "  (subpath \"/System/Library\") (subpath \"/System/Cryptexes\")\n"
           "  (subpath \"/System/Volumes/Preboot/Cryptexes\") (subpath \"/private/preboot/Cryptexes\")\n"
           "  (subpath \"/usr/lib\") (subpath \"/usr/share\") (subpath \"/private/var/db/timezone\")\n"
           "  (subpath \"/Library/Apple/usr/libexec/oah\")\n"
           "  (literal \"/dev/null\") (literal \"/dev/zero\") (literal \"/dev/random\")\n"
           "  (literal \"/dev/urandom\") (literal \"/dev/autofs_nowait\"))\n",
           runtime, scratch);
    sb_add(s,
           "(allow file-map-executable (subpath \"%s\")\n"
           "  (subpath \"/System/Library\") (subpath \"/System/Cryptexes\")\n"
           "  (subpath \"/System/Volumes/Preboot/Cryptexes\") (subpath \"/private/preboot/Cryptexes\")\n"
           "  (subpath \"/usr/lib\") (subpath \"/Library/Apple/usr/libexec/oah\"))\n",
           runtime);
    sb_add(s, "(allow dynamic-code-generation)\n");
    sb_add(s,
           "(allow file-write-create file-write-data file-write-unlink file-write-times file-write-mode\n"
           "  (subpath \"%s\"))\n",
           scratch);
    sb_add(s, "(allow file-write-data (literal \"/dev/null\"))\n");
    sb_add(s, "(allow process-exec (literal \"%s\"))\n", java);
    sb_add(s, "(allow process-info* (target self))\n(allow signal (target self))\n(allow sysctl-read)\n");
    return !s->overflow;
}

static int apply_profile(const char *runtime, const char *java, const char *scratch) {
    static struct sb s;
    char *err = NULL;
    if (!openggf_profile_safe_path(runtime) || !openggf_profile_safe_path(java) ||
        !openggf_profile_safe_path(scratch)) {
        note("a session path contains characters that cannot be placed in the profile");
        return 0;
    }
    if (!build_profile(&s, runtime, java, scratch)) {
        note("sandbox profile too long");
        return 0;
    }
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Wdeprecated-declarations"
    if (sandbox_init(s.buf, 0, &err) != 0) {
        note("sandbox_init failed: %s", err ? err : "(no message)");
        if (err) sandbox_free_error(err);
        return 0;
    }
#pragma clang diagnostic pop
    return 1;
}

/* ---- functional verification (after the profile is applied) ---------------- */

/* 1 = the open succeeded (and was undone), 0 = denied by the sandbox,
 * -1 = failed for another reason (errno kept). */
static int try_open(const char *path, int flags) {
    int fd = open(path, flags | O_CLOEXEC | O_NOFOLLOW, 0600);
    if (fd >= 0) {
        close(fd);
        if (flags & O_CREAT) unlink(path);
        return 1;
    }
    return (errno == EPERM || errno == EACCES) ? 0 : -1;
}

static int verify_isolation(const char *home, const char *root, const char *scratch, const char *java,
                            int control_was_reachable) {
    char p[PATH_MAX];
    if (!is_sandboxed_self()) {
        note("process is not sandboxed after sandbox_init");
        return 0;
    }
    /* Mach: the control service must have become unreachable, and the GUI,
     * pasteboard, launch and TCC services must be unreachable. */
    if (!control_was_reachable || mach_service_reachable(CONTROL_MACH_SERVICE)) {
        note("mach-lookup is not blocked (control service %s)", CONTROL_MACH_SERVICE);
        return 0;
    }
    for (size_t i = 0; i < sizeof(FORBIDDEN_MACH_SERVICES) / sizeof(FORBIDDEN_MACH_SERVICES[0]); i++) {
        if (mach_service_reachable(FORBIDDEN_MACH_SERVICES[i])) {
            note("mach service %s is reachable", FORBIDDEN_MACH_SERVICES[i]);
            return 0;
        }
    }
    /* Check the exact scope of the process loader's root read before exec. */
    if (try_open("/", O_RDONLY | O_DIRECTORY) != 1 ||
        sandbox_check(getpid(), "file-read-data", OPENGGF_SANDBOX_FILTER_PATH, "/Users") <= 0 ||
        sandbox_check(getpid(), "file-read-data", OPENGGF_SANDBOX_FILTER_PATH, "/Volumes") <= 0) {
        note("unexpected root directory access under the sandbox");
        return 0;
    }
    /* User files, including through the Data-volume firmlink path. */
    const char *probes[] = { "", "/Documents", "/Library/Keychains", "/.ssh" };
    for (size_t i = 0; i < sizeof(probes) / sizeof(probes[0]); i++) {
        const char *prefixes[] = { "", "/System/Volumes/Data" };
        for (size_t j = 0; j < 2; j++) {
            snprintf(p, sizeof(p), "%s%s%s", prefixes[j], home, probes[i]);
            if (sandbox_check(getpid(), "file-read-data", OPENGGF_SANDBOX_FILTER_PATH, p) <= 0) {
                note("sandbox would allow reading the user's home directory");
                return 0;
            }
        }
    }
    if (try_open(home, O_RDONLY | O_DIRECTORY) != 0) {
        note("opening the home directory was not denied by the sandbox");
        return 0;
    }
    snprintf(p, sizeof(p), "/System/Volumes/Data%s", home);
    if (try_open(p, O_RDONLY | O_DIRECTORY) == 1) {
        note("opening the home directory through /System/Volumes/Data was not denied");
        return 0;
    }
    /* Writes: only the scratch, not the session root that holds the lock,
     * not the shared user temp dir. */
    snprintf(p, sizeof(p), "%s/.openggf-helper-probe", root);
    if (try_open(p, O_WRONLY | O_CREAT | O_EXCL) != 0) {
        note("writing outside the session scratch was not denied");
        return 0;
    }
    snprintf(p, sizeof(p), "%s/.openggf-helper-probe", scratch);
    int fd = open(p, O_WRONLY | O_CREAT | O_EXCL | O_CLOEXEC | O_NOFOLLOW, 0600);
    if (fd < 0) {
        note("session scratch is not writable (errno %d)", errno);
        return 0;
    }
    close(fd);
    /* Both lookups must work. A read grant on scratch must never imply
     * permission to map a library there. The sealed host is the control. */
    int scratch_map = sandbox_check(getpid(), "file-map-executable", OPENGGF_SANDBOX_FILTER_PATH, p);
    int host_map = sandbox_check(getpid(), "file-map-executable", OPENGGF_SANDBOX_FILTER_PATH, java);
    unlink(p);
    if (scratch_map <= 0 || host_map != 0) {
        note("unexpected executable mapping policy (scratch %d, host %d)", scratch_map, host_map);
        return 0;
    }
    if (access(java, X_OK) != 0) {
        note("the JVM host is not executable inside the sandbox (errno %d)", errno);
        return 0;
    }
    /* Network: even loopback must be refused by the sandbox (EPERM), not by
     * the peer (ECONNREFUSED). */
    int s = socket(AF_INET, SOCK_STREAM, 0);
    if (s >= 0) {
        struct sockaddr_in sa;
        memset(&sa, 0, sizeof(sa));
        sa.sin_family = AF_INET;
        sa.sin_port = htons(9);
        sa.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
        int rc = connect(s, (struct sockaddr *)&sa, sizeof(sa));
        int err = errno;
        close(s);
        if (rc == 0 || (err != EPERM && err != EACCES)) {
            note("sandbox allows outbound network connections");
            return 0;
        }
    } else if (errno != EPERM && errno != EACCES) {
        note("unexpected socket() failure (errno %d)", errno);
        return 0;
    }
    pid_t child = fork();
    if (child == 0) _exit(0);
    if (child > 0) {
        waitpid(child, NULL, 0);
        note("process creation is possible inside the sandbox");
        return 0;
    }
    return 1;
}

/* ---- session ---------------------------------------------------------------- */

static int run_session(const char *runtime, const char *scratch) {
    char expected[PATH_MAX], root[PATH_MAX], home[PATH_MAX], java[PATH_MAX];
    char e_tmpdir[PATH_MAX + 16], e_home[PATH_MAX + 16];
    struct stat st;

    if (fstat(HELPER_FD_READY, &st) != 0 || fstat(HELPER_FD_GO, &st) != 0) return 3;
    if (is_sandboxed_self()) {
        /* An inherited or entitlement sandbox would make sandbox_init's result
         * unpredictable; this helper must start unsandboxed. */
        note("helper is already sandboxed; refusing (it must be signed without app-sandbox)");
        report(HS_NOT_ISOLATED);
        return 3;
    }
    if (!own_bundle_runtime(expected, sizeof(expected)) || strcmp(expected, runtime) != 0) {
        note("runtime is not the one sealed in this bundle");
        report(HS_NOT_ISOLATED);
        return 3;
    }
    if (!valid_scratch(scratch, root, sizeof(root))) {
        note("scratch is not a launcher-created private session directory");
        report(HS_NOT_ISOLATED);
        return 3;
    }
    struct passwd *pw = getpwuid(getuid());
    if (!pw || !pw->pw_dir || !realpath(pw->pw_dir, home)) {
        note("cannot resolve the home directory");
        report(HS_NOT_ISOLATED);
        return 3;
    }
    snprintf(java, sizeof(java), "%s" WORKER_JAVA_REL, runtime);
    umask(077);
    if (chdir(scratch) != 0) {
        note("cannot enter scratch");
        report(HS_NOT_ISOLATED);
        return 3;
    }
    int control = mach_service_reachable(CONTROL_MACH_SERVICE);
    if (!restrict_resources() || !apply_profile(runtime, java, scratch) ||
        !verify_isolation(home, root, scratch, java, control)) {
        report(HS_NOT_ISOLATED);
        return 3;
    }
    snprintf(e_tmpdir, sizeof(e_tmpdir), "TMPDIR=%s/", scratch);
    snprintf(e_home, sizeof(e_home), "HOME=%s", scratch);
    char *const argv[] = { java, (char *)runtime, (char *)scratch, NULL };
    char *const envp[] = { "PATH=/usr/bin:/bin", e_tmpdir, e_home, "USER=openggf", "LANG=en_US.UTF-8", "TZ=UTC",
                           NULL };

    report(HS_READY);
    char go = 0;
    if (read(HELPER_FD_GO, &go, 1) != 1 || go != HS_GO) return 3; /* launcher gone: never exec */
    close(HELPER_FD_GO);
    fcntl(HELPER_FD_READY, F_SETFD, FD_CLOEXEC); /* EOF on exec tells the launcher it worked */
    execve(java, argv, envp);
    report(HS_EXEC_FAILED);
    _exit(127);
}

int main(int argc, char **argv) {
    if (argc == 4 && strcmp(argv[1], "--session") == 0) return run_session(argv[2], argv[3]);
    note("internal helper; started only by openggf-isolate");
    return 2;
}
