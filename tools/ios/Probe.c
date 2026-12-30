// The host executable and the iPhone app call exactly the same generated ABI.
#include <inttypes.h>
#include <stdio.h>

#include "Probe.h"
#include "libengineprobe.h"
#include "reference.h"

int run_probe(void) {
    graal_isolatethread_t *thread = NULL;
    int create = graal_create_isolate(NULL, NULL, &thread);
    if (create != 0) {
        fprintf(stderr, "graal_create_isolate failed (%d)\n", create);
        return 1;
    }

    int status = 0;
    for (size_t i = 0; i < sizeof(cases) / sizeof(cases[0]); ++i) {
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
int main(void) {
    return run_probe();
}
#endif
