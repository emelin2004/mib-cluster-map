/*
 * CLUSTERMAP_CARPLAY_NAV_VOICE=24 or 48: CarPlay navigation prompts at 24 or
 * 48 kHz mono instead of the stock 16 kHz, on MHI2_ER_AU57x_K3663 (see
 * nav_voice.h for what is changed and why). Linked into
 * libcarplay_cluster.so, which is preloaded into dio_manager; the installer
 * passes the setting as CLUSTERMAP_NAV_VOICE in dio_manager's environment.
 *
 * Only memory is changed, never /mnt/app/eso/lib/libairplay.so. Unset, or any
 * build whose code is not the stock one checked in nav_voice.h: nothing is
 * written, CarPlay runs as before.
 */
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/types.h>
#include <unistd.h>

#include "nav_voice.h"

/* /tmp is the unit's RAM: written anew (O_TRUNC) at each dio_manager start,
 * a few lines each time. */
#define NAV_VOICE_LOG "/tmp/carplay_nav_voice.log"

static int g_log = -1;

static void say(const char *fmt, ...)
{
    char line[256];
    va_list ap;
    int n;
    if (g_log < 0) return;
    va_start(ap, fmt);
    n = vsnprintf(line, sizeof line - 1, fmt, ap);
    va_end(ap);
    if (n < 0) return;
    if (n > (int)sizeof line - 2) n = (int)sizeof line - 2;
    line[n++] = '\n';
    if (write(g_log, line, (size_t)n) < 0) g_log = -1;
}

/* Makes the code page holding addr writable: mprotect, or, where QNX refuses
 * write access to a file-backed text page, a private copy of that page at the
 * same address (as the cluster-stream hook does for its own hooks). */
static int page_rw(uintptr_t page, long ps)
{
    uint8_t *copy;
    void *fixed;
    if (mprotect((void *)page, (size_t)ps, PROT_READ | PROT_WRITE) == 0) return 0;
    say("mprotect RW refused (errno %d), using a private copy of the page", errno);
    copy = (uint8_t *)malloc((size_t)ps);
    if (!copy) return -1;
    memcpy(copy, (const void *)page, (size_t)ps);
    fixed = mmap((void *)page, (size_t)ps, PROT_READ | PROT_WRITE,
                 MAP_PRIVATE | MAP_ANON | MAP_FIXED, -1, 0);
    if (fixed == MAP_FAILED || fixed != (void *)page) {
        free(copy);
        return -1;
    }
    memcpy(fixed, copy, (size_t)ps);
    free(copy);
    return 0;
}

__attribute__((constructor))
static void nav_voice_init(void)
{
    const char *owner = getenv("CLUSTERMAP_CARPLAY_OWNER");
    const char *set = getenv("CLUSTERMAP_NAV_VOICE");
    char self[24];
    uint32_t *fn, rate_word = 0, orr_word = 0;
    uintptr_t first, last;
    long ps;
    int khz, r;

    if (!set || !*set) return;
    /* Children of dio_manager inherit the preload: only dio_manager itself. */
    (void)snprintf(self, sizeof self, "%ld", (long)getpid());
    if (owner && strcmp(owner, self) != 0) return;
    khz = atoi(set);
    g_log = open(NAV_VOICE_LOG, O_WRONLY | O_CREAT | O_TRUNC, 0644);

    fn = (uint32_t *)dlsym(RTLD_DEFAULT, NAV_VOICE_FN);
    r = nav_voice_decide(fn, khz, &rate_word, &orr_word);
    if (r == NAV_VOICE_OFF) {
        say("nav voice: CLUSTERMAP_NAV_VOICE=%s is not 24 or 48, left stock", set);
    } else if (!fn) {
        say("nav voice: %s not found, left stock", NAV_VOICE_FN);
    } else if (r == NAV_VOICE_MISMATCH) {
        say("nav voice: %s at %p is not the code this was made for (%08x %08x %08x %08x), left stock",
            NAV_VOICE_FN, (void *)fn, (unsigned)fn[NAV_VOICE_OFF_TYPE], (unsigned)fn[NAV_VOICE_OFF_OTHER],
            (unsigned)fn[NAV_VOICE_OFF_RATE], (unsigned)fn[NAV_VOICE_OFF_ORR]);
    } else if (r == NAV_VOICE_ALREADY) {
        say("nav voice: already %d kHz in libairplay.so itself (CPVOICE24?), nothing written", khz);
    } else {
        ps = sysconf(_SC_PAGESIZE);
        first = (uintptr_t)&fn[NAV_VOICE_OFF_RATE] & ~((uintptr_t)ps - 1u);
        last = (uintptr_t)&fn[NAV_VOICE_OFF_ORR] & ~((uintptr_t)ps - 1u);
        if (ps <= 0 || first != last) {
            say("nav voice: the two words are not on one page (page size %ld), left stock", ps);
        } else if (page_rw(first, ps) != 0) {
            say("nav voice: page %p could not be made writable (errno %d), left stock", (void *)first, errno);
        } else {
            fn[NAV_VOICE_OFF_RATE] = rate_word;
            fn[NAV_VOICE_OFF_ORR] = orr_word;
            __builtin___clear_cache((char *)&fn[NAV_VOICE_OFF_RATE], (char *)&fn[NAV_VOICE_OFF_ORR + 1]);
            if (mprotect((void *)first, (size_t)ps, PROT_READ | PROT_EXEC) != 0)
                say("nav voice: page back to read+execute failed (errno %d)", errno);
            say("nav voice: patched %d kHz mono for audio type 101 at %p", khz, (void *)fn);
        }
    }
    if (g_log >= 0) close(g_log);
    g_log = -1;
}
