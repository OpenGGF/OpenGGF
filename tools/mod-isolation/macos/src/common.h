/*
 * Shared constants for the OpenGGF macOS isolation launcher and its
 * Seatbelt worker helper. See ../../platforms.md for the contract.
 */
#ifndef OPENGGF_ISOLATION_COMMON_H
#define OPENGGF_ISOLATION_COMMON_H

#include <sys/types.h>

#define WORKER_BUNDLE_ID "com.openggf.isolation.worker"
#define WORKER_BUNDLE_NAME "OpenGGFWorker.app"
#define WORKER_HELPER_REL "/Contents/MacOS/openggf-worker-helper"
#define WORKER_RUNTIME_REL "/Contents/runtime"
#define WORKER_JAVA_REL "/bin/openggf-jvm"
#define WORKER_JAR_REL "/lib/openggf-worker.jar"
#define WORKER_MAIN_CLASS "com.openggf.isolation.IsolatedGameMain"

/* Per-session private directory, created by the trusted launcher in the
 * user's Darwin temp dir (confstr _CS_DARWIN_USER_TEMP_DIR):
 *   <user temp>/openggf-isolation-XXXXXXXX/        0700, not writable by the worker
 *     .lock                                        flock held by launcher + reaper
 *     scratch/                                     0700, the ONLY worker-writable path
 * It is deleted when the session ends (by the launcher, or by the reaper if
 * the launcher was killed), and stale unlocked roots are swept at start. */
#define SESSION_ROOT_PREFIX "openggf-isolation-"
#define SESSION_LOCK_NAME ".lock"
#define SESSION_SCRATCH_NAME "scratch"

/* Helper -> launcher handshake bytes on fd 3. */
#define HS_READY 'R'      /* Seatbelt profile applied and functionally verified, limits set */
#define HS_NOT_ISOLATED 'N'
#define HS_EXEC_FAILED 'X'
/* Launcher -> helper on fd 4. */
#define HS_GO 'G'

#define HELPER_FD_READY 3
#define HELPER_FD_GO 4

/* Isolation tier compiled into the launcher (build.sh --tier). Only
 * "release" may be admitted for end-user mod play; see platforms.md. */
#ifndef OPENGGF_ISOLATION_TIER
#define OPENGGF_ISOLATION_TIER "experimental"
#endif

/* Launcher exit codes, shared with the Linux and Windows launchers.
 * 0-63 and 79-127 are the worker's own status; 128+N means killed by signal N
 * (137: killed by the launcher after host loss, a stop request or a limit). */
enum exit_code {
    EXIT_USAGE = 64,
    EXIT_UNAVAILABLE = 69,
    EXIT_SANDBOX = 71,
    EXIT_CONFIG = 78
};

/* JVM options, identical to the Linux launcher plus the stdout guards
 * (unified logging and VM output default to stdout). */
#define WORKER_JVM_OPTIONS                                                                                   \
    "-Xms32m", "-Xmx512m", "-XX:MaxMetaspaceSize=256m", "-XX:ReservedCodeCacheSize=128m",                   \
        "-XX:MaxDirectMemorySize=256m", "-XX:ActiveProcessorCount=2", "-XX:+DisableAttachMechanism",         \
        "-XX:-UsePerfData", "-XX:+ExitOnOutOfMemoryError", "-XX:+ErrorFileToStderr",                        \
        "-XX:+DisplayVMOutputToStderr", "-Xlog:disable", "-Xlog:all=warning:stderr", "-Duser.name=openggf", \
        "-Djava.awt.headless=true", "-Dfile.encoding=UTF-8", "--enable-native-access=ALL-UNNAMED"

/*
 * libsystem_sandbox SPI (exported, used by Chromium and WebKit; not a public
 * API). Returns non-zero when the operation would be denied, or, with a NULL
 * operation, when the process is sandboxed. Apple DTS states there is no
 * supported way to preflight a sandbox, so this is defence in depth next to
 * the functional self-tests, never the only check.
 */
int sandbox_check(pid_t pid, const char *operation, int type, ...);
#define OPENGGF_SANDBOX_FILTER_NONE 0
#define OPENGGF_SANDBOX_FILTER_PATH 1

/* Path characters accepted for anything embedded in the Seatbelt profile or
 * compared as a session path: printable, no quote, no backslash. */
static inline int openggf_profile_safe_path(const char *p) {
    if (!p || p[0] != '/') return 0;
    for (const unsigned char *c = (const unsigned char *)p; *c; c++)
        if (*c < 0x20 || *c == 0x7f || *c == '"' || *c == '\\') return 0;
    return 1;
}

#endif
