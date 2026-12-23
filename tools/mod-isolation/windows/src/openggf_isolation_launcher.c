/*
 * OpenGGF isolated worker launcher for Windows.
 *
 * Purpose: start the bundled Java worker (com.openggf.isolation.IsolatedGameMain)
 * inside a per-session Less Privileged AppContainer (LPAC) and a kill-on-close
 * Job Object, on a private window station and desktop, so untrusted Java mods
 * cannot reach the player's files, network, other windows or clipboard.
 *
 * Contract (shared with macOS, see ../../platforms.md):
 *   openggf-isolate.exe <absolute worker runtime directory>
 *   - exactly one argument; the runtime directory holds bin\java.exe, the JDK
 *     runtime files and lib\openggf-worker.jar;
 *   - the launcher's stdin and stdout must be pipes; they are handed to the
 *     worker directly as its stdin/stdout (binary protocol, no launcher text);
 *   - launcher diagnostics and a bounded copy of the worker's stderr go to the
 *     launcher's stderr;
 *   - exit codes follow the Linux launcher (sysexits style): see below.
 *
 * Fail-closed rule: every security property below is either established and
 * verified before the worker's first instruction runs, or the launcher exits
 * with EXIT_SANDBOX (or EXIT_UNAVAILABLE) and the worker never starts.
 *
 * Origin: written for the seven-phase mod isolation programme (phases 3-5).
 */

#ifndef _WIN32_WINNT
#define _WIN32_WINNT 0x0A00
#endif
#ifndef WINVER
#define WINVER 0x0A00
#endif
#define WIN32_LEAN_AND_MEAN
#define UNICODE
#define _UNICODE

#include <windows.h>
#include <userenv.h>
#include <sddl.h>
#include <aclapi.h>
#include <shlobj.h>
#include <knownfolders.h>
#include <tlhelp32.h>
#include <bcrypt.h>
#include <shellapi.h>
#include <stdarg.h>
#include <stdio.h>
#include <wchar.h>

#ifdef _MSC_VER
#pragma comment(lib, "advapi32.lib")
#pragma comment(lib, "userenv.lib")
#pragma comment(lib, "bcrypt.lib")
#pragma comment(lib, "shell32.lib")
#pragma comment(lib, "ole32.lib")
#pragma comment(lib, "user32.lib")
#endif

/* ---- contract constants ------------------------------------------------- */

#define WORKER_MAIN_CLASS L"com.openggf.isolation.IsolatedGameMain"
#define WORKER_JAR_REL L"\\lib\\openggf-worker.jar"
#define WORKER_JAVA_REL L"\\bin\\java.exe"
#define WORKER_FREETYPE_REL L"\\bin\\openggf-freetype.dll"

/* Capability granted read/execute on the runtime directory. Only processes
 * this launcher creates carry it. Changing the string changes the SID. */
#define RUNTIME_CAPABILITY_NAME L"openggfIsolationWorkerRuntime"
/* LPAC cannot open registry keys without this documented capability
 * (learn.microsoft.com "AppContainer isolation"); the JVM reads HKLM. */
#define REGISTRY_CAPABILITY_NAME L"registryRead"

#define CONTAINER_PREFIX L"OpenGGF.Worker."
#define LIVENESS_PREFIX L"Local\\OpenGGF.Worker.Live."
#define SESSION_DIR_NAME L"\\openggf-session"

#define JOB_COMMIT_LIMIT_BYTES ((SIZE_T)1536 * 1024 * 1024)
#define STDERR_RELAY_LIMIT (64 * 1024)
#define MAX_RUNTIME_ENTRIES 20000
#define MAX_RUNTIME_DEPTH 32
#define PATH_CAP 4096

/* 0-63 and 79-127: the worker's own exit status, passed through. */
enum exit_code {
    EXIT_USAGE = 64,        /* not exactly one absolute drive-letter argument */
    EXIT_UNAVAILABLE = 69,  /* this Windows lacks a required isolation facility */
    EXIT_SANDBOX = 71,      /* isolation could not be set up or verified; no worker code ran */
    EXIT_CONFIG = 78,       /* runtime directory or stdio failed validation */
    EXIT_ABNORMAL = 134,    /* worker ended with an NTSTATUS / exception code */
    EXIT_KILLED = 137       /* worker killed by the launcher (host lost or stop requested) */
};

static int g_unavailable = 0; /* a missing OS facility turns EXIT_SANDBOX into EXIT_UNAVAILABLE */

/* ---- diagnostics (stderr only; stdout belongs to the worker protocol) ---- */

static HANDLE g_stderr = INVALID_HANDLE_VALUE;
static CRITICAL_SECTION g_stderr_lock;

static void write_stderr_raw(const char *data, DWORD len) {
    DWORD written;
    if (g_stderr == INVALID_HANDLE_VALUE || g_stderr == NULL || len == 0) return;
    EnterCriticalSection(&g_stderr_lock);
    WriteFile(g_stderr, data, len, &written, NULL);
    LeaveCriticalSection(&g_stderr_lock);
}

static void diag(const char *fmt, ...) {
    char buf[2048];
    int n = _snprintf(buf, sizeof(buf) - 2, "openggf-isolation: ");
    va_list ap;
    va_start(ap, fmt);
    int m = _vsnprintf(buf + n, sizeof(buf) - 2 - (size_t)n, fmt, ap);
    va_end(ap);
    if (m < 0) m = (int)(sizeof(buf) - 2 - (size_t)n);
    n += m;
    buf[n++] = '\n';
    write_stderr_raw(buf, (DWORD)n);
}

static void diag_w(const char *what, const wchar_t *w) {
    char utf8[3 * PATH_CAP];
    int n = WideCharToMultiByte(CP_UTF8, 0, w, -1, utf8, (int)sizeof(utf8), NULL, NULL);
    if (n <= 0) strcpy(utf8, "<unprintable>");
    diag("%s: %s", what, utf8);
}

static void diag_err(const char *what) {
    diag("%s failed (Win32 error %lu)", what, (unsigned long)GetLastError());
}

/* ---- small helpers ------------------------------------------------------ */

static int wcopy(wchar_t *dst, size_t cap, const wchar_t *a, const wchar_t *b) {
    size_t la = wcslen(a), lb = b ? wcslen(b) : 0;
    if (la + lb + 1 > cap) return 0;
    memcpy(dst, a, la * sizeof(wchar_t));
    if (lb) memcpy(dst + la, b, lb * sizeof(wchar_t));
    dst[la + lb] = 0;
    return 1;
}

static int random_hex(wchar_t *out, size_t hex_chars) {
    unsigned char bytes[32];
    static const wchar_t digits[] = L"0123456789abcdef";
    size_t nbytes = (hex_chars + 1) / 2;
    if (nbytes > sizeof(bytes)) return 0;
    if (!BCRYPT_SUCCESS(BCryptGenRandom(NULL, bytes, (ULONG)nbytes, BCRYPT_USE_SYSTEM_PREFERRED_RNG)))
        return 0;
    for (size_t i = 0; i < hex_chars; i++) {
        unsigned char b = bytes[i / 2];
        out[i] = digits[(i & 1) ? (b & 0xF) : (b >> 4)];
    }
    out[hex_chars] = 0;
    return 1;
}

/* ---- runtime directory validation --------------------------------------- */

struct runtime {
    wchar_t root[PATH_CAP];
    wchar_t java[PATH_CAP];
    wchar_t jar[PATH_CAP];
    HANDLE h_root, h_java, h_jar;   /* held for the whole session: no rename/delete/write */
};

/* Open a path without following a final reparse point, deny other writers and
 * deleters for as long as the handle lives, and require that its final
 * (junction- and symlink-resolved) path equals the requested path. */
static HANDLE open_pinned(const wchar_t *path, int want_dir) {
    HANDLE h = CreateFileW(path, GENERIC_READ, FILE_SHARE_READ, NULL, OPEN_EXISTING,
                           FILE_FLAG_OPEN_REPARSE_POINT | (want_dir ? FILE_FLAG_BACKUP_SEMANTICS : 0), NULL);
    if (h == INVALID_HANDLE_VALUE) {
        diag_w("cannot open runtime path", path);
        diag_err("CreateFileW");
        return INVALID_HANDLE_VALUE;
    }
    BY_HANDLE_FILE_INFORMATION info;
    if (!GetFileInformationByHandle(h, &info)) {
        diag_err("GetFileInformationByHandle");
        CloseHandle(h);
        return INVALID_HANDLE_VALUE;
    }
    int is_dir = (info.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY) != 0;
    if ((info.dwFileAttributes & FILE_ATTRIBUTE_REPARSE_POINT) || is_dir != want_dir) {
        diag_w(want_dir ? "runtime path is not a plain directory" : "runtime path is not a plain file", path);
        CloseHandle(h);
        return INVALID_HANDLE_VALUE;
    }
    wchar_t final_path[PATH_CAP];
    DWORD n = GetFinalPathNameByHandleW(h, final_path, PATH_CAP, FILE_NAME_NORMALIZED | VOLUME_NAME_DOS);
    if (n == 0 || n >= PATH_CAP) {
        diag_err("GetFinalPathNameByHandleW");
        CloseHandle(h);
        return INVALID_HANDLE_VALUE;
    }
    const wchar_t *fp = final_path;
    if (wcsncmp(fp, L"\\\\?\\", 4) == 0) fp += 4;
    if (CompareStringOrdinal(fp, -1, path, -1, TRUE) != CSTR_EQUAL) {
        diag_w("runtime path resolves elsewhere (junction, symlink or short name)", path);
        diag_w("resolved to", fp);
        CloseHandle(h);
        return INVALID_HANDLE_VALUE;
    }
    return h;
}

static int is_absolute_drive_path(const wchar_t *arg) {
    size_t len = wcslen(arg);
    return len >= 4 && len <= 1024 &&
           ((arg[0] >= L'A' && arg[0] <= L'Z') || (arg[0] >= L'a' && arg[0] <= L'z')) && arg[1] == L':' &&
           arg[2] == L'\\';
}

static int validate_runtime_argument(const wchar_t *arg, struct runtime *rt) {
    size_t len = wcslen(arg);
    rt->h_root = rt->h_java = rt->h_jar = INVALID_HANDLE_VALUE;
    if (wcschr(arg, L'/') || wcschr(arg, L'"') || arg[len - 1] == L'\\') {
        diag("runtime directory must use backslashes, no quotes and no trailing separator");
        return 0;
    }
    wchar_t full[PATH_CAP];
    DWORD n = GetFullPathNameW(arg, PATH_CAP, full, NULL);
    if (n == 0 || n >= PATH_CAP || wcscmp(full, arg) != 0) {
        diag("runtime directory must already be in canonical full-path form");
        return 0;
    }
    wchar_t drive_root[4] = { arg[0], L':', L'\\', 0 };
    if (GetDriveTypeW(drive_root) != DRIVE_FIXED) {
        diag("runtime directory must be on a local fixed drive");
        return 0;
    }
    if (!wcopy(rt->root, PATH_CAP, arg, NULL) ||
        !wcopy(rt->java, PATH_CAP, arg, WORKER_JAVA_REL) ||
        !wcopy(rt->jar, PATH_CAP, arg, WORKER_JAR_REL)) {
        diag("runtime directory path too long");
        return 0;
    }
    rt->h_root = open_pinned(rt->root, 1);
    if (rt->h_root == INVALID_HANDLE_VALUE) return 0;
    rt->h_java = open_pinned(rt->java, 0);
    if (rt->h_java == INVALID_HANDLE_VALUE) return 0;
    rt->h_jar = open_pinned(rt->jar, 0);
    if (rt->h_jar == INVALID_HANDLE_VALUE) return 0;
    return 1;
}

static void release_runtime(struct runtime *rt) {
    if (rt->h_jar != INVALID_HANDLE_VALUE) CloseHandle(rt->h_jar);
    if (rt->h_java != INVALID_HANDLE_VALUE) CloseHandle(rt->h_java);
    if (rt->h_root != INVALID_HANDLE_VALUE) CloseHandle(rt->h_root);
    rt->h_jar = rt->h_java = rt->h_root = INVALID_HANDLE_VALUE;
}

/* ---- stdio validation ---------------------------------------------------- */

static int is_pipe_handle(HANDLE h) {
    if (h == NULL || h == INVALID_HANDLE_VALUE) return 0;
    SetLastError(0);
    return GetFileType(h) == FILE_TYPE_PIPE && GetLastError() == NO_ERROR;
}

/* ---- capabilities -------------------------------------------------------- */

typedef BOOL (WINAPI *derive_caps_fn)(LPCWSTR, PSID **, DWORD *, PSID **, DWORD *);

static PSID derive_capability_sid(const wchar_t *name) {
    static derive_caps_fn fn = NULL;
    if (!fn) {
        HMODULE m = GetModuleHandleW(L"kernelbase.dll");
        if (m) fn = (derive_caps_fn)(void (*)(void))GetProcAddress(m, "DeriveCapabilitySidsFromName");
        if (!fn) {
            m = GetModuleHandleW(L"advapi32.dll");
            if (m) fn = (derive_caps_fn)(void (*)(void))GetProcAddress(m, "DeriveCapabilitySidsFromName");
        }
        if (!fn) {
            g_unavailable = 1;
            diag("DeriveCapabilitySidsFromName is unavailable (Windows 10 or later required)");
            return NULL;
        }
    }
    PSID *groups = NULL, *caps = NULL;
    DWORD ngroups = 0, ncaps = 0;
    if (!fn(name, &groups, &ngroups, &caps, &ncaps) || ncaps < 1) {
        diag_err("DeriveCapabilitySidsFromName");
        return NULL;
    }
    DWORD sid_len = GetLengthSid(caps[0]);
    PSID copy = LocalAlloc(LPTR, sid_len);
    if (copy) CopySid(sid_len, copy, caps[0]);
    for (DWORD i = 0; i < ngroups; i++) LocalFree(groups[i]);
    for (DWORD i = 0; i < ncaps; i++) LocalFree(caps[i]);
    LocalFree(groups);
    LocalFree(caps);
    return copy;
}

/* Grant the runtime capability read+execute on the runtime directory tree,
 * once. The ACE names a capability only this launcher hands out, never ALL
 * APPLICATION PACKAGES or ALL RESTRICTED APPLICATION PACKAGES. */
static int ensure_runtime_capability_ace(const wchar_t *root, PSID cap_sid) {
    PACL dacl = NULL;
    PSECURITY_DESCRIPTOR sd = NULL;
    const DWORD want = FILE_GENERIC_READ | FILE_GENERIC_EXECUTE;
    const BYTE want_flags = OBJECT_INHERIT_ACE | CONTAINER_INHERIT_ACE;
    if (GetNamedSecurityInfoW(root, SE_FILE_OBJECT, DACL_SECURITY_INFORMATION, NULL, NULL, &dacl, NULL, &sd)
        != ERROR_SUCCESS) {
        diag_err("GetNamedSecurityInfoW(runtime)");
        return 0;
    }
    int present = 0;
    if (dacl) {
        for (DWORD i = 0; i < dacl->AceCount && !present; i++) {
            ACE_HEADER *hdr;
            if (!GetAce(dacl, i, (void **)&hdr)) continue;
            if (hdr->AceType != ACCESS_ALLOWED_ACE_TYPE) continue;
            ACCESS_ALLOWED_ACE *ace = (ACCESS_ALLOWED_ACE *)hdr;
            if (EqualSid((PSID)&ace->SidStart, cap_sid) && (ace->Mask & want) == want &&
                (hdr->AceFlags & want_flags) == want_flags && !(hdr->AceFlags & INHERIT_ONLY_ACE))
                present = 1;
        }
    }
    if (present) {
        LocalFree(sd);
        return 1;
    }
    EXPLICIT_ACCESSW ea;
    ZeroMemory(&ea, sizeof(ea));
    ea.grfAccessPermissions = want;
    ea.grfAccessMode = GRANT_ACCESS;
    ea.grfInheritance = SUB_CONTAINERS_AND_OBJECTS_INHERIT;
    ea.Trustee.TrusteeForm = TRUSTEE_IS_SID;
    ea.Trustee.TrusteeType = TRUSTEE_IS_WELL_KNOWN_GROUP;
    ea.Trustee.ptstrName = (LPWSTR)cap_sid;
    PACL new_dacl = NULL;
    DWORD rc = SetEntriesInAclW(1, &ea, dacl, &new_dacl);
    LocalFree(sd);
    if (rc != ERROR_SUCCESS) {
        SetLastError(rc);
        diag_err("SetEntriesInAclW(runtime)");
        return 0;
    }
    rc = SetNamedSecurityInfoW((LPWSTR)root, SE_FILE_OBJECT, DACL_SECURITY_INFORMATION, NULL, NULL, new_dacl, NULL);
    LocalFree(new_dacl);
    if (rc != ERROR_SUCCESS) {
        LPWSTR sid_str = NULL;
        ConvertSidToStringSidW(cap_sid, &sid_str);
        SetLastError(rc);
        diag_err("SetNamedSecurityInfoW(runtime)");
        diag_w("an installer must grant read+execute, inherited, to capability SID", sid_str ? sid_str : L"?");
        if (sid_str) LocalFree(sid_str);
        return 0;
    }
    return 1;
}

/* ---- stale session sweep ------------------------------------------------- */

static int safe_delete_tree(const wchar_t *dir, int depth);

/* Deletes a tree without ever following a reparse point: a junction or
 * symlink planted by the worker is removed as a link, never traversed. */
static int safe_delete_tree(const wchar_t *dir, int depth) {
    if (depth > 64) return 0;
    wchar_t pattern[PATH_CAP];
    if (!wcopy(pattern, PATH_CAP, dir, L"\\*")) return 0;
    WIN32_FIND_DATAW fd;
    HANDLE f = FindFirstFileExW(pattern, FindExInfoBasic, &fd, FindExSearchNameMatch, NULL, 0);
    int ok = 1;
    if (f != INVALID_HANDLE_VALUE) {
        do {
            if (!wcscmp(fd.cFileName, L".") || !wcscmp(fd.cFileName, L"..")) continue;
            wchar_t child[PATH_CAP];
            if (!wcopy(child, PATH_CAP, dir, L"\\") || wcslen(child) + wcslen(fd.cFileName) + 1 > PATH_CAP) {
                ok = 0;
                continue;
            }
            wcscat(child, fd.cFileName);
            DWORD a = fd.dwFileAttributes;
            if (a & FILE_ATTRIBUTE_READONLY) SetFileAttributesW(child, a & ~FILE_ATTRIBUTE_READONLY);
            if (a & FILE_ATTRIBUTE_REPARSE_POINT) {
                if (!((a & FILE_ATTRIBUTE_DIRECTORY) ? RemoveDirectoryW(child) : DeleteFileW(child))) ok = 0;
            } else if (a & FILE_ATTRIBUTE_DIRECTORY) {
                if (!safe_delete_tree(child, depth + 1) || !RemoveDirectoryW(child)) ok = 0;
            } else if (!DeleteFileW(child)) {
                ok = 0;
            }
        } while (FindNextFileW(f, &fd));
        FindClose(f);
    }
    return ok;
}

static int container_folder(const wchar_t *container_name, wchar_t *out, size_t cap) {
    PSID sid = NULL;
    LPWSTR sid_str = NULL;
    PWSTR folder = NULL;
    int ok = 0;
    if (SUCCEEDED(DeriveAppContainerSidFromAppContainerName(container_name, &sid)) &&
        ConvertSidToStringSidW(sid, &sid_str) &&
        SUCCEEDED(GetAppContainerFolderPath(sid_str, &folder)))
        ok = wcopy(out, cap, folder, NULL);
    if (folder) CoTaskMemFree(folder);
    if (sid_str) LocalFree(sid_str);
    if (sid) FreeSid(sid);
    return ok;
}

static void delete_container(const wchar_t *container_name) {
    wchar_t folder[PATH_CAP], session[PATH_CAP];
    if (container_folder(container_name, folder, PATH_CAP) && wcopy(session, PATH_CAP, folder, SESSION_DIR_NAME)) {
        DWORD a = GetFileAttributesW(session);
        if (a != INVALID_FILE_ATTRIBUTES && !(a & FILE_ATTRIBUTE_REPARSE_POINT)) {
            safe_delete_tree(session, 0);
            RemoveDirectoryW(session);
        }
    }
    HRESULT hr = DeleteAppContainerProfile(container_name);
    if (FAILED(hr)) diag("DeleteAppContainerProfile failed (HRESULT 0x%08lx)", (unsigned long)hr);
}

/* A container is stale when no launcher holds its liveness mutex. The mutex
 * lives in the launcher's session namespace, which AppContainer processes
 * cannot create objects in, so a worker cannot keep a container "alive". */
static void sweep_stale_containers(void) {
    PWSTR local = NULL;
    if (FAILED(SHGetKnownFolderPath(&FOLDERID_LocalAppData, KF_FLAG_DONT_VERIFY, NULL, &local))) return;
    wchar_t pattern[PATH_CAP];
    int ok = wcopy(pattern, PATH_CAP, local, L"\\Packages\\" CONTAINER_PREFIX L"*");
    CoTaskMemFree(local);
    if (!ok) return;
    WIN32_FIND_DATAW fd;
    HANDLE f = FindFirstFileExW(pattern, FindExInfoBasic, &fd, FindExSearchNameMatch, NULL, 0);
    if (f == INVALID_HANDLE_VALUE) return;
    do {
        if (!(fd.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY)) continue;
        size_t plen = wcslen(CONTAINER_PREFIX);
        if (wcslen(fd.cFileName) != plen + 16) continue;
        wchar_t mutex_name[128];
        if (!wcopy(mutex_name, 128, LIVENESS_PREFIX, fd.cFileName + plen)) continue;
        HANDLE m = OpenMutexW(SYNCHRONIZE, FALSE, mutex_name);
        if (m) {
            CloseHandle(m);
            continue;
        }
        if (GetLastError() != ERROR_FILE_NOT_FOUND) continue;
        delete_container(fd.cFileName);
    } while (FindNextFileW(f, &fd));
    FindClose(f);
}

/* ---- private window station and desktop ---------------------------------- */

static int grant_object_to_sid(HANDLE obj, PSID sid, DWORD mask) {
    PACL dacl = NULL;
    PSECURITY_DESCRIPTOR sd = NULL;
    if (GetSecurityInfo(obj, SE_WINDOW_OBJECT, DACL_SECURITY_INFORMATION, NULL, NULL, &dacl, NULL, &sd)
        != ERROR_SUCCESS) {
        diag_err("GetSecurityInfo(window object)");
        return 0;
    }
    EXPLICIT_ACCESSW ea;
    ZeroMemory(&ea, sizeof(ea));
    ea.grfAccessPermissions = mask;
    ea.grfAccessMode = GRANT_ACCESS;
    ea.grfInheritance = NO_INHERITANCE;
    ea.Trustee.TrusteeForm = TRUSTEE_IS_SID;
    ea.Trustee.TrusteeType = TRUSTEE_IS_UNKNOWN;
    ea.Trustee.ptstrName = (LPWSTR)sid;
    PACL new_dacl = NULL;
    DWORD rc = SetEntriesInAclW(1, &ea, dacl, &new_dacl);
    LocalFree(sd);
    if (rc != ERROR_SUCCESS) return 0;
    rc = SetSecurityInfo(obj, SE_WINDOW_OBJECT, DACL_SECURITY_INFORMATION, NULL, NULL, new_dacl, NULL);
    LocalFree(new_dacl);
    if (rc != ERROR_SUCCESS) {
        SetLastError(rc);
        diag_err("SetSecurityInfo(window object DACL)");
        return 0;
    }
    /* AppContainer tokens run at Low integrity; label the private objects Low
     * (no-write-up) so the worker's user32 initialisation can use them. */
    PSECURITY_DESCRIPTOR label_sd = NULL;
    PACL sacl = NULL;
    BOOL present = FALSE, defaulted = FALSE;
    if (!ConvertStringSecurityDescriptorToSecurityDescriptorW(L"S:(ML;;NW;;;LW)", SDDL_REVISION_1, &label_sd, NULL) ||
        !GetSecurityDescriptorSacl(label_sd, &present, &sacl, &defaulted) || !present) {
        if (label_sd) LocalFree(label_sd);
        diag_err("build low integrity label");
        return 0;
    }
    rc = SetSecurityInfo(obj, SE_WINDOW_OBJECT, LABEL_SECURITY_INFORMATION, NULL, NULL, NULL, sacl);
    LocalFree(label_sd);
    if (rc != ERROR_SUCCESS) {
        SetLastError(rc);
        diag_err("SetSecurityInfo(window object label)");
        return 0;
    }
    return 1;
}

struct private_desktop {
    HWINSTA winsta;
    HDESK desk;
    wchar_t spec[160]; /* "winsta\desktop" for STARTUPINFO.lpDesktop */
};

static int create_private_desktop(struct private_desktop *pd, const wchar_t *suffix, PSID ac_sid) {
    wchar_t name[96];
    pd->winsta = NULL;
    pd->desk = NULL;
    if (!wcopy(name, 96, L"OpenGGFWorker-", suffix)) return 0;
    HWINSTA original = GetProcessWindowStation();
    pd->winsta = CreateWindowStationW(name, 0, WINSTA_ALL_ACCESS | READ_CONTROL | WRITE_DAC | WRITE_OWNER, NULL);
    if (!pd->winsta) {
        diag_err("CreateWindowStationW");
        return 0;
    }
    if (!SetProcessWindowStation(pd->winsta)) {
        diag_err("SetProcessWindowStation");
        return 0;
    }
    pd->desk = CreateDesktopW(name, NULL, NULL, 0, GENERIC_ALL, NULL);
    DWORD desk_err = GetLastError();
    SetProcessWindowStation(original);
    if (!pd->desk) {
        SetLastError(desk_err);
        diag_err("CreateDesktopW");
        return 0;
    }
    const DWORD winsta_mask = WINSTA_ENUMDESKTOPS | WINSTA_READATTRIBUTES | WINSTA_ACCESSCLIPBOARD |
                              WINSTA_ACCESSGLOBALATOMS | WINSTA_ENUMERATE | READ_CONTROL;
    const DWORD desk_mask = DESKTOP_READOBJECTS | DESKTOP_CREATEWINDOW | DESKTOP_CREATEMENU |
                            DESKTOP_ENUMERATE | DESKTOP_WRITEOBJECTS | READ_CONTROL;
    if (!grant_object_to_sid(pd->winsta, ac_sid, winsta_mask) || !grant_object_to_sid(pd->desk, ac_sid, desk_mask))
        return 0;
    if (!wcopy(pd->spec, 160, name, L"\\") || wcslen(pd->spec) + wcslen(name) + 1 > 160) return 0;
    wcscat(pd->spec, name);
    return 1;
}

static void destroy_private_desktop(struct private_desktop *pd) {
    if (pd->desk) CloseDesktop(pd->desk);
    if (pd->winsta) CloseWindowStation(pd->winsta);
    pd->desk = NULL;
    pd->winsta = NULL;
}

/* ---- host liveness ------------------------------------------------------- */

static HANDLE open_host_process(void) {
    DWORD self = GetCurrentProcessId(), parent = 0;
    HANDLE snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    if (snap == INVALID_HANDLE_VALUE) return NULL;
    PROCESSENTRY32W pe;
    pe.dwSize = sizeof(pe);
    if (Process32FirstW(snap, &pe)) {
        do {
            if (pe.th32ProcessID == self) {
                parent = pe.th32ParentProcessID;
                break;
            }
        } while (Process32NextW(snap, &pe));
    }
    CloseHandle(snap);
    if (!parent) return NULL;
    HANDLE h = OpenProcess(SYNCHRONIZE | PROCESS_QUERY_LIMITED_INFORMATION, FALSE, parent);
    if (!h) return NULL;
    /* Guard against PID reuse: the real parent was created before us. */
    FILETIME pc, pe_, pk, pu, sc, se, sk, su;
    if (!GetProcessTimes(h, &pc, &pe_, &pk, &pu) || !GetProcessTimes(GetCurrentProcess(), &sc, &se, &sk, &su) ||
        CompareFileTime(&pc, &sc) > 0 || WaitForSingleObject(h, 0) == WAIT_OBJECT_0) {
        CloseHandle(h);
        return NULL;
    }
    return h;
}

static HANDLE g_stop_event = NULL;

static BOOL WINAPI on_console_ctrl(DWORD type) {
    (void)type;
    if (g_stop_event) SetEvent(g_stop_event);
    return TRUE;
}

/* ---- worker token verification ------------------------------------------- */

static int token_has_access(HANDLE imp_token, PSECURITY_DESCRIPTOR sd, ACCESS_MASK desired, ACCESS_MASK *granted_out) {
    GENERIC_MAPPING map = { FILE_GENERIC_READ, FILE_GENERIC_WRITE, FILE_GENERIC_EXECUTE, FILE_ALL_ACCESS };
    BYTE privs[256];
    DWORD privs_len = sizeof(privs);
    ACCESS_MASK granted = 0;
    BOOL status = FALSE;
    MapGenericMask(&desired, &map);
    if (!AccessCheck(sd, imp_token, desired, &map, (PPRIVILEGE_SET)privs, &privs_len, &granted, &status))
        return -1;
    if (granted_out) *granted_out = status ? granted : 0;
    return status ? 1 : 0;
}

/* LPAC check by behaviour, not by token internals: a regular AppContainer is
 * granted access through an ALL APPLICATION PACKAGES ACE, an LPAC is not. */
static int verify_lpac_semantics(HANDLE imp_token) {
    PSECURITY_DESCRIPTOR sd = NULL;
    int ok = 1;
    /* Everyone + ALL APPLICATION PACKAGES (AC) + internetClient (S-1-15-3-1)
     * + privateNetworkClientServer (S-1-15-3-3) + internetClientServer (S-1-15-3-2) */
    static const wchar_t *probes[] = {
        L"O:SYG:SYD:(A;;FR;;;WD)(A;;FR;;;AC)",
        L"O:SYG:SYD:(A;;FR;;;WD)(A;;FR;;;S-1-15-3-1)",
        L"O:SYG:SYD:(A;;FR;;;WD)(A;;FR;;;S-1-15-3-2)",
        L"O:SYG:SYD:(A;;FR;;;WD)(A;;FR;;;S-1-15-3-3)",
        L"O:SYG:SYD:(A;;FR;;;WD)(A;;FR;;;S-1-15-2-2)", /* ALL RESTRICTED APPLICATION PACKAGES: expected granted */
    };
    for (int i = 0; i < 5 && ok; i++) {
        if (!ConvertStringSecurityDescriptorToSecurityDescriptorW(probes[i], SDDL_REVISION_1, &sd, NULL)) {
            diag_err("build probe security descriptor");
            return 0;
        }
        int r = token_has_access(imp_token, sd, FILE_READ_DATA, NULL);
        LocalFree(sd);
        sd = NULL;
        int expect = (i == 4) ? 1 : 0;
        if (r != expect) {
            diag("worker token failed LPAC/capability probe %d (got %d, expected %d)", i, r, expect);
            ok = 0;
        }
    }
    return ok;
}

static int verify_worker_token(HANDLE process, PSID ac_sid, PSID *caps, DWORD ncaps, HANDLE *imp_out) {
    HANDLE tok = NULL, imp = NULL;
    BYTE buf[4096];
    DWORD len = 0;
    int ok = 0;
    *imp_out = NULL;
    if (!OpenProcessToken(process, TOKEN_QUERY | TOKEN_DUPLICATE, &tok)) {
        diag_err("OpenProcessToken(worker)");
        return 0;
    }
    DWORD is_ac = 0;
    if (!GetTokenInformation(tok, TokenIsAppContainer, &is_ac, sizeof(is_ac), &len) || !is_ac) {
        diag("worker token is not an AppContainer token");
        goto done;
    }
    if (!GetTokenInformation(tok, TokenAppContainerSid, buf, sizeof(buf), &len) ||
        !((TOKEN_APPCONTAINER_INFORMATION *)buf)->TokenAppContainer ||
        !EqualSid(((TOKEN_APPCONTAINER_INFORMATION *)buf)->TokenAppContainer, ac_sid)) {
        diag("worker token carries an unexpected AppContainer SID");
        goto done;
    }
    if (!GetTokenInformation(tok, TokenCapabilities, buf, sizeof(buf), &len)) {
        diag_err("GetTokenInformation(TokenCapabilities)");
        goto done;
    }
    TOKEN_GROUPS *tg = (TOKEN_GROUPS *)buf;
    if (tg->GroupCount != ncaps) {
        diag("worker token has %lu capabilities, expected %lu", (unsigned long)tg->GroupCount, (unsigned long)ncaps);
        goto done;
    }
    for (DWORD i = 0; i < tg->GroupCount; i++) {
        int found = 0;
        for (DWORD j = 0; j < ncaps; j++)
            if (EqualSid(tg->Groups[i].Sid, caps[j])) found = 1;
        if (!found) {
            diag("worker token has an unexpected capability");
            goto done;
        }
    }
    if (!GetTokenInformation(tok, TokenIntegrityLevel, buf, sizeof(buf), &len)) goto done;
    {
        PSID il = ((TOKEN_MANDATORY_LABEL *)buf)->Label.Sid;
        DWORD rid = *GetSidSubAuthority(il, *GetSidSubAuthorityCount(il) - 1);
        if (rid > SECURITY_MANDATORY_LOW_RID) {
            diag("worker token integrity is above Low (0x%lx)", (unsigned long)rid);
            goto done;
        }
    }
    if (!DuplicateToken(tok, SecurityIdentification, &imp)) {
        diag_err("DuplicateToken(worker)");
        goto done;
    }
    if (!verify_lpac_semantics(imp)) goto done;
    ok = 1;
done:
    if (!ok && imp) {
        CloseHandle(imp);
        imp = NULL;
    }
    if (tok) CloseHandle(tok);
    *imp_out = imp;
    return ok;
}

static int verify_mitigations(HANDLE process) {
    PROCESS_MITIGATION_IMAGE_LOAD_POLICY il;
    PROCESS_MITIGATION_EXTENSION_POINT_DISABLE_POLICY ep;
    PROCESS_MITIGATION_CHILD_PROCESS_POLICY cp;
    PROCESS_MITIGATION_FONT_DISABLE_POLICY fp;
    ZeroMemory(&il, sizeof(il));
    ZeroMemory(&ep, sizeof(ep));
    ZeroMemory(&cp, sizeof(cp));
    ZeroMemory(&fp, sizeof(fp));
    if (!GetProcessMitigationPolicy(process, ProcessImageLoadPolicy, &il, sizeof(il)) ||
        !il.NoRemoteImages || !il.NoLowMandatoryLabelImages) {
        diag("image-load mitigation not in effect on worker");
        return 0;
    }
    if (!GetProcessMitigationPolicy(process, ProcessExtensionPointDisablePolicy, &ep, sizeof(ep)) ||
        !ep.DisableExtensionPoints) {
        diag("extension-point mitigation not in effect on worker");
        return 0;
    }
    if (!GetProcessMitigationPolicy(process, ProcessChildProcessPolicy, &cp, sizeof(cp)) ||
        !cp.NoChildProcessCreation) {
        diag("child-process mitigation not in effect on worker");
        return 0;
    }
    if (!GetProcessMitigationPolicy(process, ProcessFontDisablePolicy, &fp, sizeof(fp)) ||
        !fp.DisableNonSystemFonts) {
        diag("font mitigation not in effect on worker");
        return 0;
    }
    return 1;
}

/* Every runtime entry must be readable and not modifiable by the worker, and
 * no entry may be a reparse point. */
static int check_runtime_tree(const wchar_t *dir, HANDLE imp, int depth, int *count) {
    const ACCESS_MASK write_mask = FILE_WRITE_DATA | FILE_APPEND_DATA | FILE_WRITE_EA | FILE_WRITE_ATTRIBUTES |
                                   FILE_DELETE_CHILD | DELETE | WRITE_DAC | WRITE_OWNER;
    if (depth > MAX_RUNTIME_DEPTH) {
        diag("runtime tree is deeper than %d levels", MAX_RUNTIME_DEPTH);
        return 0;
    }
    wchar_t pattern[PATH_CAP];
    if (!wcopy(pattern, PATH_CAP, dir, L"\\*")) return 0;
    WIN32_FIND_DATAW fd;
    HANDLE f = FindFirstFileExW(pattern, FindExInfoBasic, &fd, FindExSearchNameMatch, NULL, 0);
    if (f == INVALID_HANDLE_VALUE) {
        diag_w("cannot list runtime directory", dir);
        return 0;
    }
    int ok = 1;
    do {
        if (!wcscmp(fd.cFileName, L".") || !wcscmp(fd.cFileName, L"..")) continue;
        if (++*count > MAX_RUNTIME_ENTRIES) {
            diag("runtime tree has more than %d entries", MAX_RUNTIME_ENTRIES);
            ok = 0;
            break;
        }
        wchar_t child[PATH_CAP];
        if (!wcopy(child, PATH_CAP, dir, L"\\") || wcslen(child) + wcslen(fd.cFileName) + 1 > PATH_CAP) {
            ok = 0;
            break;
        }
        wcscat(child, fd.cFileName);
        if (fd.dwFileAttributes & FILE_ATTRIBUTE_REPARSE_POINT) {
            diag_w("runtime contains a reparse point", child);
            ok = 0;
            break;
        }
        BYTE sd_buf[8192];
        DWORD need = 0;
        PSECURITY_DESCRIPTOR sd = (PSECURITY_DESCRIPTOR)sd_buf;
        SECURITY_INFORMATION si = OWNER_SECURITY_INFORMATION | GROUP_SECURITY_INFORMATION |
                                  DACL_SECURITY_INFORMATION | LABEL_SECURITY_INFORMATION;
        if (!GetFileSecurityW(child, si, sd, sizeof(sd_buf), &need)) {
            diag_w("cannot read runtime security descriptor", child);
            ok = 0;
            break;
        }
        ACCESS_MASK granted = 0;
        if (token_has_access(imp, sd, MAXIMUM_ALLOWED, &granted) < 0) {
            diag_err("AccessCheck(runtime)");
            ok = 0;
            break;
        }
        int is_dir = (fd.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY) != 0;
        ACCESS_MASK need_read = is_dir ? (FILE_LIST_DIRECTORY | FILE_TRAVERSE) : (FILE_READ_DATA | FILE_EXECUTE);
        if (granted & write_mask) {
            diag_w("worker could modify runtime entry", child);
            ok = 0;
            break;
        }
        if ((granted & need_read) != need_read) {
            diag_w("worker cannot read runtime entry (capability ACE not inherited?)", child);
            ok = 0;
            break;
        }
        if (is_dir && !check_runtime_tree(child, imp, depth + 1, count)) {
            ok = 0;
            break;
        }
    } while (FindNextFileW(f, &fd));
    FindClose(f);
    return ok;
}

static int check_path_access(const wchar_t *path, HANDLE imp, ACCESS_MASK must_have, ACCESS_MASK must_lack) {
    BYTE sd_buf[8192];
    DWORD need = 0;
    SECURITY_INFORMATION si = OWNER_SECURITY_INFORMATION | GROUP_SECURITY_INFORMATION |
                              DACL_SECURITY_INFORMATION | LABEL_SECURITY_INFORMATION;
    ACCESS_MASK granted = 0;
    if (!GetFileSecurityW(path, si, (PSECURITY_DESCRIPTOR)sd_buf, sizeof(sd_buf), &need) ||
        token_has_access(imp, (PSECURITY_DESCRIPTOR)sd_buf, MAXIMUM_ALLOWED, &granted) < 0)
        return 0;
    return (granted & must_have) == must_have && (granted & must_lack) == 0;
}

/* ---- stderr relay -------------------------------------------------------- */

struct relay {
    HANDLE read_end;
};

static DWORD WINAPI stderr_relay_thread(LPVOID arg) {
    struct relay *r = (struct relay *)arg;
    char buf[4096];
    DWORD got, forwarded = 0;
    int truncated = 0;
    while (ReadFile(r->read_end, buf, sizeof(buf), &got, NULL) && got > 0) {
        if (forwarded < STDERR_RELAY_LIMIT) {
            DWORD take = got;
            if (forwarded + take > STDERR_RELAY_LIMIT) take = STDERR_RELAY_LIMIT - forwarded;
            write_stderr_raw(buf, take);
            forwarded += take;
        } else if (!truncated) {
            truncated = 1;
            diag("worker stderr exceeded %d bytes; discarding the rest", STDERR_RELAY_LIMIT);
        }
    }
    return 0;
}

/* ---- command line and environment --------------------------------------- */

static int append(wchar_t *buf, size_t cap, size_t *pos, const wchar_t *s) {
    size_t l = wcslen(s);
    if (*pos + l + 1 > cap) return 0;
    memcpy(buf + *pos, s, l * sizeof(wchar_t));
    *pos += l;
    buf[*pos] = 0;
    return 1;
}

/* Every argument is quoted; paths contain no '"' (rejected or impossible) and
 * never end with '\', so standard MSVC argv rules apply unchanged. */
static int build_command_line(wchar_t *cmd, size_t cap, const struct runtime *rt, const wchar_t *scratch) {
    size_t pos = 0;
    cmd[0] = 0;
    const wchar_t *fixed[] = {
        /* Same options as the Linux launcher, plus the stdout guards: the JVM
         * prints unified-logging warnings and VM output to stdout by default. */
        L"-Xms32m",
        L"-Xmx512m",
        L"-XX:MaxMetaspaceSize=256m",
        L"-XX:ReservedCodeCacheSize=128m",
        L"-XX:MaxDirectMemorySize=256m",
        L"-XX:ActiveProcessorCount=2",
        L"-XX:+DisableAttachMechanism",
        L"-XX:-UsePerfData",
        L"-XX:+ExitOnOutOfMemoryError",
        L"-XX:+ErrorFileToStderr",
        L"-XX:+DisplayVMOutputToStderr",
        L"-Xlog:disable",
        L"-Xlog:all=warning:stderr",
        L"-Duser.name=openggf",
        L"-Djava.awt.headless=true",
        L"-Dfile.encoding=UTF-8",
        L"--enable-native-access=ALL-UNNAMED",
        NULL
    };
    if (!append(cmd, cap, &pos, L"\"") || !append(cmd, cap, &pos, rt->java) || !append(cmd, cap, &pos, L"\""))
        return 0;
    for (int i = 0; fixed[i]; i++)
        if (!append(cmd, cap, &pos, L" \"") || !append(cmd, cap, &pos, fixed[i]) || !append(cmd, cap, &pos, L"\""))
            return 0;
    /* Never bind LWJGL to the JDK's own bin\freetype.dll. package_worker.py
     * installs its FreeType build under this separate name in the sealed image. */
    if (!append(cmd, cap, &pos, L" \"-Dorg.lwjgl.freetype.libname=") || !append(cmd, cap, &pos, rt->root) ||
        !append(cmd, cap, &pos, WORKER_FREETYPE_REL) ||
        !append(cmd, cap, &pos, L"\" \"-Djava.io.tmpdir=") || !append(cmd, cap, &pos, scratch) ||
        !append(cmd, cap, &pos, L"\" \"-Duser.home=") || !append(cmd, cap, &pos, scratch) ||
        !append(cmd, cap, &pos, L"\" \"-Duser.dir=") || !append(cmd, cap, &pos, scratch) ||
        !append(cmd, cap, &pos, L"\" -cp \"") || !append(cmd, cap, &pos, rt->jar) ||
        !append(cmd, cap, &pos, L"\" " WORKER_MAIN_CLASS))
        return 0;
    return 1;
}

/* Environment: nothing inherited. JAVA_TOOL_OPTIONS, _JAVA_OPTIONS,
 * JDK_JAVA_OPTIONS, tokens and other user paths are therefore absent.
 *
 * LOCALAPPDATA is required, not optional: when PROC_THREAD_ATTRIBUTE_SECURITY_
 * CAPABILITIES is present, CreateProcessW rewrites LOCALAPPDATA, TEMP and TMP
 * in the supplied block to the container's own Packages\<moniker>\AC folders,
 * and fails with ERROR_ENVVAR_NOT_FOUND (203) before creating the process when
 * the block has no LOCALAPPDATA. Microsoft does not document this; it is
 * reported by other AppContainer launchers and matches the 203 this launcher
 * hit on the Windows Server 2025 hosted runner. The value given is the launcher's own
 * Local AppData known folder, the root under which the container folder (and
 * the session scratch) already lives, so the worker learns no new location and
 * gains no access: the token, not the variable, decides what it can open.
 * Names are kept in case-insensitive sorted order, as CreateProcessW expects. */
#define ENV_VAR_COUNT 4
static const wchar_t *const ENV_VAR_NAMES[ENV_VAR_COUNT] = { L"LOCALAPPDATA", L"SystemRoot", L"TEMP", L"TMP" };

static int build_environment(wchar_t *env, size_t cap, const wchar_t *scratch) {
    wchar_t sysroot[MAX_PATH], local[PATH_CAP];
    UINT n = GetSystemWindowsDirectoryW(sysroot, MAX_PATH);
    if (n == 0 || n >= MAX_PATH) return 0;
    PWSTR known = NULL;
    HRESULT hr = SHGetKnownFolderPath(&FOLDERID_LocalAppData, KF_FLAG_DONT_VERIFY, NULL, &known);
    int have_local = SUCCEEDED(hr) && known && known[0] && wcopy(local, PATH_CAP, known, NULL);
    if (known) CoTaskMemFree(known);
    if (!have_local) {
        diag("cannot resolve the Local AppData known folder (HRESULT 0x%08lx)", (unsigned long)hr);
        return 0;
    }
    const wchar_t *values[ENV_VAR_COUNT] = { local, sysroot, scratch, scratch };
    size_t pos = 0;
    for (int i = 0; i < ENV_VAR_COUNT; i++) {
        size_t a = wcslen(ENV_VAR_NAMES[i]), b = wcslen(values[i]);
        if (pos + a + 1 + b + 2 > cap) return 0;
        memcpy(env + pos, ENV_VAR_NAMES[i], a * sizeof(wchar_t));
        env[pos + a] = L'=';
        memcpy(env + pos + a + 1, values[i], b * sizeof(wchar_t));
        pos += a + 1 + b;
        env[pos++] = 0;
    }
    env[pos] = 0;
    return 1;
}

/* Names only (values hold user paths): enough to diagnose a CreateProcessW
 * environment rejection from a CI log without exposing the account. */
static void diag_environment_names(void) {
    char names[256];
    size_t pos = 0;
    names[0] = 0;
    for (int i = 0; i < ENV_VAR_COUNT; i++) {
        int m = _snprintf(names + pos, sizeof(names) - pos, "%s%ls", i ? "," : "", ENV_VAR_NAMES[i]);
        if (m < 0 || (size_t)m >= sizeof(names) - pos) break;
        pos += (size_t)m;
    }
    diag("worker environment variable names: %s", names);
}

/* ---- main ---------------------------------------------------------------- */

static int run(int argc, wchar_t **argv) {
    struct runtime rt;
    struct private_desktop pd = { NULL, NULL, { 0 } };
    wchar_t suffix[17], container_name[64], mutex_name[96], scratch[PATH_CAP];
    PSID ac_sid = NULL, cap_runtime = NULL, cap_registry = NULL;
    HANDLE liveness = NULL, host = NULL, job = NULL, port = NULL, imp = NULL;
    HANDLE child_in = NULL, child_out = NULL, child_err = NULL, err_read = NULL, relay_thread = NULL;
    LPPROC_THREAD_ATTRIBUTE_LIST attrs = NULL;
    PROCESS_INFORMATION pi = { NULL, NULL, 0, 0 };
    int container_created = 0, result = EXIT_SANDBOX, started = 0;
    struct relay relay;
    static wchar_t cmd[16384];
    static wchar_t env[4096];

    rt.h_root = rt.h_java = rt.h_jar = INVALID_HANDLE_VALUE;
    scratch[0] = 0;

    if (argc != 2 || !is_absolute_drive_path(argv[1])) {
        diag("usage: openggf-isolate <absolute X:\\ worker runtime directory> (exactly one argument)");
        return EXIT_USAGE;
    }
    HANDLE std_in = GetStdHandle(STD_INPUT_HANDLE), std_out = GetStdHandle(STD_OUTPUT_HANDLE);
    if (!is_pipe_handle(std_in) || !is_pipe_handle(std_out)) {
        diag("stdin and stdout must both be pipes (binary protocol channel)");
        return EXIT_CONFIG;
    }
    if (!validate_runtime_argument(argv[1], &rt)) {
        release_runtime(&rt);
        return EXIT_CONFIG;
    }

    host = open_host_process();
    if (!host) {
        diag("cannot open the host (parent) process; refusing to start an unsupervised worker");
        release_runtime(&rt);
        return EXIT_SANDBOX;
    }
    g_stop_event = CreateEventW(NULL, TRUE, FALSE, NULL);
    if (!g_stop_event || !SetConsoleCtrlHandler(on_console_ctrl, TRUE)) {
        diag_err("console control handler");
        goto fail;
    }

    sweep_stale_containers();

    if (!random_hex(suffix, 16) || !wcopy(container_name, 64, CONTAINER_PREFIX, suffix) ||
        !wcopy(mutex_name, 96, LIVENESS_PREFIX, suffix)) {
        diag("cannot generate a session name");
        goto fail;
    }
    liveness = CreateMutexW(NULL, TRUE, mutex_name);
    if (!liveness || GetLastError() == ERROR_ALREADY_EXISTS) {
        diag("cannot create session liveness mutex");
        goto fail;
    }

    cap_runtime = derive_capability_sid(RUNTIME_CAPABILITY_NAME);
    cap_registry = derive_capability_sid(REGISTRY_CAPABILITY_NAME);
    if (!cap_runtime || !cap_registry) goto fail;
    if (!ensure_runtime_capability_ace(rt.root, cap_runtime)) goto fail;

    HRESULT hr = CreateAppContainerProfile(container_name, L"OpenGGF isolated worker",
                                           L"Per-session OpenGGF mod worker", NULL, 0, &ac_sid);
    if (FAILED(hr)) {
        if (hr == E_NOTIMPL || hr == HRESULT_FROM_WIN32(ERROR_CALL_NOT_IMPLEMENTED)) g_unavailable = 1;
        diag("CreateAppContainerProfile failed (HRESULT 0x%08lx)", (unsigned long)hr);
        goto fail;
    }
    container_created = 1;

    {
        /* The DACL is inherited from the container folder (session SID only);
         * the explicit inheritable Low label lets the Low-integrity worker
         * write here whatever label the parent folder carries. */
        wchar_t folder[PATH_CAP];
        SECURITY_ATTRIBUTES sa = { sizeof(sa), NULL, FALSE };
        if (!ConvertStringSecurityDescriptorToSecurityDescriptorW(L"S:(ML;OICI;NW;;;LW)", SDDL_REVISION_1,
                                                                  &sa.lpSecurityDescriptor, NULL)) {
            diag_err("build scratch label");
            goto fail;
        }
        BOOL made = container_folder(container_name, folder, PATH_CAP) &&
                    wcopy(scratch, PATH_CAP, folder, SESSION_DIR_NAME) && CreateDirectoryW(scratch, &sa);
        LocalFree(sa.lpSecurityDescriptor);
        if (!made) {
            diag_err("create session scratch directory");
            goto fail;
        }
        if (wcschr(scratch, L'"')) goto fail;
    }

    if (!create_private_desktop(&pd, suffix, ac_sid)) goto fail;

    /* Job: kill-on-close ties the worker's life to this launcher; one active
     * process means the worker can never start a descendant. */
    job = CreateJobObjectW(NULL, NULL);
    port = CreateIoCompletionPort(INVALID_HANDLE_VALUE, NULL, 0, 1);
    if (!job || !port) {
        diag_err("CreateJobObjectW/CreateIoCompletionPort");
        goto fail;
    }
    {
        JOBOBJECT_EXTENDED_LIMIT_INFORMATION li;
        ZeroMemory(&li, sizeof(li));
        li.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE |
                                              JOB_OBJECT_LIMIT_DIE_ON_UNHANDLED_EXCEPTION |
                                              JOB_OBJECT_LIMIT_ACTIVE_PROCESS | JOB_OBJECT_LIMIT_JOB_MEMORY;
        li.BasicLimitInformation.ActiveProcessLimit = 1;
        li.JobMemoryLimit = JOB_COMMIT_LIMIT_BYTES;
        JOBOBJECT_BASIC_UI_RESTRICTIONS ui;
        ui.UIRestrictionsClass = JOB_OBJECT_UILIMIT_HANDLES | JOB_OBJECT_UILIMIT_READCLIPBOARD |
                                 JOB_OBJECT_UILIMIT_WRITECLIPBOARD | JOB_OBJECT_UILIMIT_SYSTEMPARAMETERS |
                                 JOB_OBJECT_UILIMIT_DISPLAYSETTINGS | JOB_OBJECT_UILIMIT_GLOBALATOMS |
                                 JOB_OBJECT_UILIMIT_DESKTOP | JOB_OBJECT_UILIMIT_EXITWINDOWS;
        JOBOBJECT_ASSOCIATE_COMPLETION_PORT acp;
        acp.CompletionKey = (PVOID)1;
        acp.CompletionPort = port;
        if (!SetInformationJobObject(job, JobObjectExtendedLimitInformation, &li, sizeof(li)) ||
            !SetInformationJobObject(job, JobObjectBasicUIRestrictions, &ui, sizeof(ui)) ||
            !SetInformationJobObject(job, JobObjectAssociateCompletionPortInformation, &acp, sizeof(acp))) {
            diag_err("SetInformationJobObject");
            goto fail;
        }
    }

    /* Handle allowlist: exactly the worker's stdin, stdout and stderr, with
     * the narrowest access each needs. */
    {
        HANDLE self = GetCurrentProcess(), err_write = NULL;
        if (!DuplicateHandle(self, std_in, self, &child_in, FILE_READ_DATA | SYNCHRONIZE, TRUE, 0) ||
            !DuplicateHandle(self, std_out, self, &child_out, FILE_WRITE_DATA | SYNCHRONIZE, TRUE, 0)) {
            diag_err("DuplicateHandle(stdio)");
            goto fail;
        }
        if (!CreatePipe(&err_read, &err_write, NULL, 0)) {
            diag_err("CreatePipe(stderr)");
            goto fail;
        }
        BOOL dup_ok = DuplicateHandle(self, err_write, self, &child_err, FILE_WRITE_DATA | SYNCHRONIZE, TRUE, 0);
        CloseHandle(err_write);
        if (!dup_ok) {
            diag_err("DuplicateHandle(stderr)");
            goto fail;
        }
    }

    if (!build_command_line(cmd, sizeof(cmd) / sizeof(cmd[0]), &rt, scratch) ||
        !build_environment(env, sizeof(env) / sizeof(env[0]), scratch)) {
        diag("command line or environment too long");
        goto fail;
    }

    SID_AND_ATTRIBUTES caps[2];
    caps[0].Sid = cap_runtime;
    caps[0].Attributes = SE_GROUP_ENABLED;
    caps[1].Sid = cap_registry;
    caps[1].Attributes = SE_GROUP_ENABLED;
    SECURITY_CAPABILITIES sc;
    sc.AppContainerSid = ac_sid;
    sc.Capabilities = caps;
    sc.CapabilityCount = 2;
    sc.Reserved = 0;
    DWORD all_packages_opt_out = PROCESS_CREATION_ALL_APPLICATION_PACKAGES_OPT_OUT;
    DWORD child_policy = PROCESS_CREATION_CHILD_PROCESS_RESTRICTED;
    DWORD64 mitigation = PROCESS_CREATION_MITIGATION_POLICY_EXTENSION_POINT_DISABLE_ALWAYS_ON |
                         PROCESS_CREATION_MITIGATION_POLICY_FONT_DISABLE_ALWAYS_ON |
                         PROCESS_CREATION_MITIGATION_POLICY_IMAGE_LOAD_NO_REMOTE_ALWAYS_ON |
                         PROCESS_CREATION_MITIGATION_POLICY_IMAGE_LOAD_NO_LOW_LABEL_ALWAYS_ON |
                         PROCESS_CREATION_MITIGATION_POLICY_HEAP_TERMINATE_ALWAYS_ON;
    HANDLE inherit_list[3] = { child_in, child_out, child_err };
    HANDLE job_list[1] = { job };
    {
        SIZE_T size = 0;
        InitializeProcThreadAttributeList(NULL, 6, 0, &size);
        attrs = (LPPROC_THREAD_ATTRIBUTE_LIST)HeapAlloc(GetProcessHeap(), 0, size);
        if (!attrs || !InitializeProcThreadAttributeList(attrs, 6, 0, &size) ||
            !UpdateProcThreadAttribute(attrs, 0, PROC_THREAD_ATTRIBUTE_SECURITY_CAPABILITIES, &sc, sizeof(sc), NULL, NULL) ||
            !UpdateProcThreadAttribute(attrs, 0, PROC_THREAD_ATTRIBUTE_ALL_APPLICATION_PACKAGES_POLICY,
                                       &all_packages_opt_out, sizeof(all_packages_opt_out), NULL, NULL) ||
            !UpdateProcThreadAttribute(attrs, 0, PROC_THREAD_ATTRIBUTE_HANDLE_LIST, inherit_list, sizeof(inherit_list), NULL, NULL) ||
            !UpdateProcThreadAttribute(attrs, 0, PROC_THREAD_ATTRIBUTE_MITIGATION_POLICY, &mitigation, sizeof(mitigation), NULL, NULL) ||
            !UpdateProcThreadAttribute(attrs, 0, PROC_THREAD_ATTRIBUTE_CHILD_PROCESS_POLICY, &child_policy, sizeof(child_policy), NULL, NULL) ||
            !UpdateProcThreadAttribute(attrs, 0, PROC_THREAD_ATTRIBUTE_JOB_LIST, job_list, sizeof(job_list), NULL, NULL)) {
            diag_err("process attribute list");
            goto fail;
        }
    }

    STARTUPINFOEXW si;
    ZeroMemory(&si, sizeof(si));
    si.StartupInfo.cb = sizeof(si);
    si.StartupInfo.dwFlags = STARTF_USESTDHANDLES;
    si.StartupInfo.hStdInput = child_in;
    si.StartupInfo.hStdOutput = child_out;
    si.StartupInfo.hStdError = child_err;
    si.StartupInfo.lpDesktop = pd.spec;
    si.lpAttributeList = attrs;
    if (!CreateProcessW(rt.java, cmd, NULL, NULL, TRUE,
                        EXTENDED_STARTUPINFO_PRESENT | CREATE_SUSPENDED | CREATE_UNICODE_ENVIRONMENT |
                            DETACHED_PROCESS | CREATE_NEW_PROCESS_GROUP,
                        env, scratch, &si.StartupInfo, &pi)) {
        DWORD create_err = GetLastError();
        diag("CreateProcessW(worker) failed (Win32 error %lu)", (unsigned long)create_err);
        if (create_err == ERROR_ENVVAR_NOT_FOUND) diag_environment_names();
        goto fail;
    }
    started = 1;
    /* The suspended worker has run no code yet. Verify before resuming. */
    {
        BOOL in_job = FALSE;
        if (!IsProcessInJob(pi.hProcess, job, &in_job) || !in_job) {
            diag("worker is not in its job object");
            goto fail;
        }
    }
    PSID cap_list[2] = { cap_runtime, cap_registry };
    if (!verify_worker_token(pi.hProcess, ac_sid, cap_list, 2, &imp)) goto fail;
    if (!verify_mitigations(pi.hProcess)) goto fail;
    {
        int count = 0;
        const ACCESS_MASK root_write = FILE_WRITE_DATA | FILE_APPEND_DATA | FILE_WRITE_EA | FILE_WRITE_ATTRIBUTES |
                                       FILE_DELETE_CHILD | DELETE | WRITE_DAC | WRITE_OWNER;
        if (!check_path_access(rt.root, imp, FILE_LIST_DIRECTORY | FILE_TRAVERSE, root_write)) {
            diag("worker must be able to read, and unable to modify, the runtime directory");
            goto fail;
        }
        if (!check_runtime_tree(rt.root, imp, 0, &count)) goto fail;
        const ACCESS_MASK rw = FILE_READ_DATA | FILE_WRITE_DATA | FILE_ADD_SUBDIRECTORY;
        if (!check_path_access(scratch, imp, rw, 0)) {
            diag("worker cannot read and write its scratch directory");
            goto fail;
        }
    }

    CloseHandle(child_in);
    CloseHandle(child_out);
    CloseHandle(child_err);
    child_in = child_out = child_err = NULL;
    relay.read_end = err_read;
    relay_thread = CreateThread(NULL, 0, stderr_relay_thread, &relay, 0, NULL);
    if (!relay_thread) {
        diag_err("CreateThread(stderr relay)");
        goto fail;
    }
    if (ResumeThread(pi.hThread) == (DWORD)-1) {
        diag_err("ResumeThread(worker)");
        goto fail;
    }

    /* Supervise: worker exit, host exit, or a stop request. */
    HANDLE waits[3] = { pi.hProcess, host, g_stop_event };
    DWORD w = WaitForMultipleObjects(3, waits, FALSE, INFINITE);
    if (w != WAIT_OBJECT_0) {
        TerminateJobObject(job, 0xC000013A);
        WaitForSingleObject(pi.hProcess, 5000);
        diag(w == WAIT_OBJECT_0 + 1 ? "host exited; worker killed" : "stop requested; worker killed");
        result = EXIT_KILLED;
    } else {
        DWORD code = 1;
        GetExitCodeProcess(pi.hProcess, &code);
        TerminateJobObject(job, 0);
        if (code <= 255) {
            result = (int)code;
        } else {
            diag("worker ended abnormally (0x%08lx)", (unsigned long)code);
            result = EXIT_ABNORMAL;
        }
    }
    {
        DWORD msg;
        ULONG_PTR key;
        LPOVERLAPPED ov;
        while (GetQueuedCompletionStatus(port, &msg, &key, &ov, 0)) {
            if (msg == JOB_OBJECT_MSG_JOB_MEMORY_LIMIT) {
                diag("worker reached the job commit limit (%lu MiB)", (unsigned long)(JOB_COMMIT_LIMIT_BYTES >> 20));
            } else if (msg == JOB_OBJECT_MSG_ACTIVE_PROCESS_LIMIT) {
                diag("worker attempted to create a process; refused");
            }
        }
    }
    goto cleanup;

fail:
    /* Every jump here happens before ResumeThread: no worker code has run. */
    result = g_unavailable ? EXIT_UNAVAILABLE : EXIT_SANDBOX;
    if (job) TerminateJobObject(job, 0xC0000022);
    if (started && pi.hProcess) TerminateProcess(pi.hProcess, 0xC0000022);
    diag("isolation could not be established; the worker was not started");

cleanup:
    if (pi.hProcess) {
        WaitForSingleObject(pi.hProcess, 5000);
        CloseHandle(pi.hProcess);
    }
    if (pi.hThread) CloseHandle(pi.hThread);
    if (child_in) CloseHandle(child_in);
    if (child_out) CloseHandle(child_out);
    if (child_err) CloseHandle(child_err);
    if (relay_thread) {
        if (WaitForSingleObject(relay_thread, 2000) != WAIT_OBJECT_0) CancelSynchronousIo(relay_thread);
        WaitForSingleObject(relay_thread, 1000);
        CloseHandle(relay_thread);
    }
    if (err_read) CloseHandle(err_read);
    if (attrs) {
        DeleteProcThreadAttributeList(attrs);
        HeapFree(GetProcessHeap(), 0, attrs);
    }
    if (imp) CloseHandle(imp);
    if (job) CloseHandle(job);
    if (port) CloseHandle(port);
    destroy_private_desktop(&pd);
    if (container_created) delete_container(container_name);
    if (ac_sid) FreeSid(ac_sid);
    if (cap_runtime) LocalFree(cap_runtime);
    if (cap_registry) LocalFree(cap_registry);
    if (liveness) {
        ReleaseMutex(liveness);
        CloseHandle(liveness);
    }
    if (host) CloseHandle(host);
    release_runtime(&rt);
    return result;
}

int main(void) {
    InitializeCriticalSection(&g_stderr_lock);
    g_stderr = GetStdHandle(STD_ERROR_HANDLE);
    SetErrorMode(SEM_FAILCRITICALERRORS | SEM_NOGPFAULTERRORBOX | SEM_NOOPENFILEERRORBOX);
    SetDefaultDllDirectories(LOAD_LIBRARY_SEARCH_SYSTEM32);
    HeapSetInformation(NULL, HeapEnableTerminationOnCorruption, NULL, 0);
    int argc = 0;
    wchar_t **argv = CommandLineToArgvW(GetCommandLineW(), &argc);
    if (!argv) return EXIT_USAGE;
    int rc = run(argc, argv);
    LocalFree(argv);
    return rc;
}
