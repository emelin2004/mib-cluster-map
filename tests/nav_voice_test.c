/* Host test of carplay/nav_voice.h: the words the unit checks and writes.
 * The stock words are those of MHI2_ER_AU57x_K3663_1 libairplay.so (MU1425),
 * AudioSessionGetSupportedOutputFormats at 0x43214. */
#include <stdio.h>
#include <string.h>
#include "nav_voice.h"

static int fails;
#define CHECK(c) do { if (!(c)) { printf("FAIL line %d: %s\n", __LINE__, #c); fails++; } } while (0)

int main(void)
{
    static const uint32_t stock[16] = {
        0xe92d40f0, 0xe24dd00c, 0xe1a07000, 0xebff4b6d, 0xe59f607c, 0xe3570065,
        0xe59f7078, 0x13a04902, 0xe08f6006, 0x03a04010, 0x13a05000, 0x03a05000,
        0xe1844000, 0xe7960007, 0xe1855001, 0xe5903000 };
    uint32_t f[16], a = 0, b = 0;

    memcpy(f, stock, sizeof f);
    CHECK(nav_voice_decide(f, 0, &a, &b) == NAV_VOICE_OFF);
    CHECK(nav_voice_decide(f, 16, &a, &b) == NAV_VOICE_OFF);
    CHECK(nav_voice_decide(f, 24, &a, &b) == NAV_VOICE_PATCH && a == 0x03a04040u && b == 0x11844000u);
    CHECK(nav_voice_decide(f, 48, &a, &b) == NAV_VOICE_PATCH && a == 0x03a04901u && b == 0x11844000u);
    /* The same bytes CPVOICE24 2.0 wrote at file offsets 0x43238 / 0x43247. */
    CHECK(nav_voice_rate_word(24) == 0x03a04040u && nav_voice_rate_word(48) == 0x03a04901u);

    /* CPVOICE24 already in the file: nothing to write for that rate, mismatch for the other. */
    f[NAV_VOICE_OFF_RATE] = 0x03a04040u; f[NAV_VOICE_OFF_ORR] = 0x11844000u;
    CHECK(nav_voice_decide(f, 24, &a, &b) == NAV_VOICE_ALREADY);
    CHECK(nav_voice_decide(f, 48, &a, &b) == NAV_VOICE_MISMATCH);

    /* Another build: any of the checked words different leaves it stock. */
    memcpy(f, stock, sizeof f); f[NAV_VOICE_OFF_TYPE] = 0xe3570066u;
    CHECK(nav_voice_decide(f, 24, &a, &b) == NAV_VOICE_MISMATCH);
    memcpy(f, stock, sizeof f); f[NAV_VOICE_OFF_OTHER] = 0;
    CHECK(nav_voice_decide(f, 24, &a, &b) == NAV_VOICE_MISMATCH);
    memcpy(f, stock, sizeof f); f[NAV_VOICE_OFF_ORR] = 0xe1844001u;
    CHECK(nav_voice_decide(f, 48, &a, &b) == NAV_VOICE_MISMATCH);
    CHECK(nav_voice_decide(NULL, 24, &a, &b) == NAV_VOICE_MISMATCH);

    if (fails) return 1;
    printf("nav_voice_test: OK\n");
    return 0;
}
