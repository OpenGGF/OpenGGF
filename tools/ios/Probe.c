// The host executable and the iPhone app call exactly the same generated ABI.
#include <inttypes.h>
#include <stdio.h>

#include "Probe.h"
#include "libengineprobe.h"
#include "reference.h"

int probe_has_engine(void) {
    return PROBE_WITH_ENGINE;
}

int run_probe(const char *temporary_directory, const char *cartridge, int rewind_enabled) {
    graal_isolatethread_t *thread = NULL;
    int create = graal_create_isolate(NULL, NULL, &thread);
    if (create != 0) {
        fprintf(stderr, "graal_create_isolate failed (%d)\n", create);
        return 1;
    }

    int status = 0;
#if PROBE_WITH_ENGINE
    if (cartridge) {
        int result = openggf_headless(thread, (char *)cartridge, (char *)temporary_directory,
                                      "s2", rewind_enabled, 3600);
        if (result != 0) status = result == 2 ? 5 : 6;
    } else if (openggf_startup(thread, (char *)temporary_directory) != 0) {
        fprintf(stderr, "Headless engine startup failed\n");
        status = 4;
    }
#else
    (void)temporary_directory;
    (void)rewind_enabled;
    if (cartridge) status = 6;
#endif
    for (size_t i = 0; !cartridge && !status && i < sizeof(cases) / sizeof(cases[0]); ++i) {
        int64_t result = openggf_probe(thread, cases[i].seed);
        printf("seed %08x: %" PRId64 ", JVM %" PRId64 "\n",
               (unsigned) cases[i].seed, result, cases[i].expected);
        if (result != cases[i].expected) {
            status = 2;
            break;
        }
    }

    int teardown = graal_tear_down_isolate(thread);
    if (teardown != 0) {
        fprintf(stderr, "graal_tear_down_isolate failed (%d)\n", teardown);
        return 3;
    }
    return status;
}

#ifdef PROBE_CLI
int main(int argc, char **argv) {
    if (argc == 2) return run_probe(argv[1], NULL, 0);
    if (argc == 4 && (argv[3][0] == '0' || argv[3][0] == '1') && !argv[3][1])
        return run_probe(argv[1], argv[2], argv[3][0] == '1');
    return 64;
}
#endif
