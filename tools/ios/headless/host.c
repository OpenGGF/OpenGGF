// #1333. A host process owns one isolate for the lifetime of a single opening.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "libheadless.h"

int main(int argc, char **argv) {
    if ((argc != 6 && argc != 7) || (strcmp(argv[4], "true") && strcmp(argv[4], "false"))
            || (argc == 7 && strncmp(argv[6], "-Xmx", 4))) {
        fprintf(stderr, "Usage: host ROM output game true|false frames [-Xmx<size>]\n");
        return 1;
    }
    char *end;
    long frames = strtol(argv[5], &end, 10);
    if (frames < 60 || frames > 3600 || *end) {
        fprintf(stderr, "Expected 60 to 3600 frames\n");
        return 1;
    }
    char *options[] = {argv[0], argv[6], NULL};
    graal_create_isolate_params_t params = {0};
    params.version = __graal_create_isolate_params_version;
    params.argc = 2;
    params.argv = options;
    graal_isolatethread_t *thread = NULL;
    int status = graal_create_isolate(argc == 7 ? &params : NULL, NULL, &thread);
    if (status) {
        fprintf(stderr, "graal_create_isolate failed (%d)\n", status);
        return 2;
    }
    int result = openggf_headless(thread, argv[1], argv[2], argv[3], !strcmp(argv[4], "true"), (int)frames);
    status = graal_tear_down_isolate(thread);
    if (status) {
        fprintf(stderr, "graal_tear_down_isolate failed (%d)\n", status);
        return 3;
    }
    return result;
}
