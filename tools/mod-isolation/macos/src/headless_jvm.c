/*
 * Start the fixed OpenGGF game worker in an already restricted, fresh image.
 * The ordinary macOS Java launcher starts a Cocoa run loop. This worker owns
 * no windows or UI services and needs only the JNI Invocation API.
 *
 * Inputs come from the signed Seatbelt helper: sealed runtime, private scratch,
 * binary stdin/stdout and bounded stderr. Never take VM options or a main class
 * from the command line, application environment or a selected package.
 */
#include "common.h"

#include <dlfcn.h>
#include <jni.h>
#include <limits.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

struct worker {
    const char *runtime;
    const char *scratch;
    int status;
};

typedef jint (JNICALL *create_vm_fn)(JavaVM **, void **, void *);

static int invoke_main(JNIEnv *env) {
    jclass main_class = (*env)->FindClass(env, "com/openggf/isolation/IsolatedGameMain");
    if (!main_class) return 0;
    jmethodID main_method = (*env)->GetStaticMethodID(env, main_class, "main", "([Ljava/lang/String;)V");
    if (!main_method) return 0;
    jclass string_class = (*env)->FindClass(env, "java/lang/String");
    if (!string_class) return 0;
    jobjectArray args = (*env)->NewObjectArray(env, 0, string_class, NULL);
    if (!args) return 0;
    (*env)->CallStaticVoidMethod(env, main_class, main_method, args);
    return !(*env)->ExceptionCheck(env);
}

static void *start_vm(void *argument) {
    struct worker *worker = argument;
    char library[PATH_MAX], classpath[PATH_MAX + 64], tmpdir[PATH_MAX + 32], home[PATH_MAX + 32],
        directory[PATH_MAX + 32];
    if ((size_t)snprintf(library, sizeof(library), "%s/lib/server/libjvm.dylib", worker->runtime) >= sizeof(library))
        return NULL;
    snprintf(classpath, sizeof(classpath), "-Djava.class.path=%s" WORKER_JAR_REL, worker->runtime);
    snprintf(tmpdir, sizeof(tmpdir), "-Djava.io.tmpdir=%s", worker->scratch);
    snprintf(home, sizeof(home), "-Duser.home=%s", worker->scratch);
    snprintf(directory, sizeof(directory), "-Duser.dir=%s", worker->scratch);

    /* HotSpot's own libraries resolve JNI symbols in libjvm. Leave it mapped
     * for the lifetime of this disposable process, including thread exit. */
    fputs("openggf-jvm: loading the bundled VM\n", stderr);
    void *library_handle = dlopen(library, RTLD_NOW | RTLD_GLOBAL);
    if (!library_handle) {
        fprintf(stderr, "openggf-jvm: cannot load VM: %s\n", dlerror());
        return NULL;
    }
    create_vm_fn create_vm = (create_vm_fn)dlsym(library_handle, "JNI_CreateJavaVM");
    if (!create_vm) {
        fputs("openggf-jvm: missing JNI_CreateJavaVM\n", stderr);
        return NULL;
    }

    char *flags[] = { WORKER_JVM_OPTIONS, classpath, tmpdir, home, directory,
                      "-Dsun.java.command=" WORKER_MAIN_CLASS };
    enum { count = sizeof(flags) / sizeof(flags[0]) };
    JavaVMOption options[count];
    for (int i = 0; i < count; i++) options[i] = (JavaVMOption){ .optionString = flags[i] };
    JavaVMInitArgs init = { .version = JNI_VERSION_1_8, .nOptions = count, .options = options,
                            .ignoreUnrecognized = JNI_FALSE };
    JavaVM *vm = NULL;
    JNIEnv *env = NULL;
    fputs("openggf-jvm: starting HotSpot\n", stderr);
    jint result = create_vm(&vm, (void **)&env, &init);
    if (result != JNI_OK || !vm || !env) {
        fprintf(stderr, "openggf-jvm: VM creation failed (%d)\n", (int)result);
        return NULL;
    }
    fputs("openggf-jvm: invoking game worker\n", stderr);
    if (invoke_main(env)) {
        worker->status = 0;
    } else {
        /* The exception may contain arbitrary mod-controlled text. */
        (*env)->ExceptionClear(env);
        fputs("openggf-jvm: game worker did not complete\n", stderr);
        worker->status = 1;
    }
    if ((*vm)->DestroyJavaVM(vm) != JNI_OK) worker->status = 1;
    return NULL;
}

int main(int argc, char **argv) {
    if (argc != 3 || !openggf_profile_safe_path(argv[1]) || !openggf_profile_safe_path(argv[2]) ||
        strlen(argv[1]) >= PATH_MAX || strlen(argv[2]) >= PATH_MAX || strchr(argv[1], ':'))
        return EXIT_CONFIG;
    if (sandbox_check(getpid(), NULL, OPENGGF_SANDBOX_FILTER_NONE) <= 0) return EXIT_SANDBOX;

    /* JNI recommends a separate thread with its own stack for VM creation. */
    struct worker worker = { argv[1], argv[2], EXIT_SANDBOX };
    pthread_attr_t attr;
    pthread_t thread;
    if (pthread_attr_init(&attr) != 0) return EXIT_SANDBOX;
    int rc = pthread_attr_setstacksize(&attr, 4 * 1024 * 1024);
    if (!rc) rc = pthread_create(&thread, &attr, start_vm, &worker);
    pthread_attr_destroy(&attr);
    if (rc || pthread_join(thread, NULL) != 0) return EXIT_SANDBOX;
    return worker.status;
}
