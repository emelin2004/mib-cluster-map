/*
 * CarPlay navigation prompts at 24 or 48 kHz (CLUSTERMAP_CARPLAY_NAV_VOICE),
 * the part that decides: which words of AudioSessionGetSupportedOutputFormats
 * are checked and what they become. Kept apart from nav_voice.c so the host
 * test (tests/nav_voice_test.c) runs the same code the unit does.
 *
 * Stock MHI2_ER_AU57x_K3663_1 (MU1425) libairplay.so offers the iPhone only
 * PCM 16 kHz mono for the "alternate" audio stream (audio type 101, the
 * navigation prompts). In that function (exported, 164 bytes):
 *
 *   +0x14  e3570065  cmp    r7, #0x65        audio type 101?
 *   +0x1c  13a04902  movne  r4, #0x8000      other types
 *   +0x24  03a04010  moveq  r4, #0x10        type 101: PCM 16 kHz mono
 *   +0x30  e1844000  orr    r4, r4, r0       plus the formats asked for
 *
 * The patch offers 24 kHz mono (#0x40) or 48 kHz mono (#0x4000) instead of
 * 16 kHz for type 101, and makes the orr conditional (orrne) so type 101
 * offers only that one format. Music, Siri and calls are not type 101 and
 * stay stock. The same three bytes as CPVOICE24 2.0 wrote into the file
 * (from luka-dev/mib2q-carplay-rgi issue #75); here they are written in
 * memory only, so the file on the unit is never changed.
 */
#ifndef NAV_VOICE_H
#define NAV_VOICE_H

#include <stdint.h>

#define NAV_VOICE_FN "AudioSessionGetSupportedOutputFormats"

enum {
    NAV_VOICE_OFF = 0,        /* setting unset or not 24/48: nothing done */
    NAV_VOICE_PATCH = 1,      /* stock code found: write *w24, *w30 */
    NAV_VOICE_ALREADY = 2,    /* already this rate (e.g. CPVOICE24 in the file) */
    NAV_VOICE_MISMATCH = -1   /* another build or another patch: leave stock */
};

#define NAV_VOICE_OFF_TYPE    (0x14 / 4)
#define NAV_VOICE_OFF_OTHER   (0x1c / 4)
#define NAV_VOICE_OFF_RATE    (0x24 / 4)
#define NAV_VOICE_OFF_ORR     (0x30 / 4)

static inline uint32_t nav_voice_rate_word(int khz)
{
    return khz == 48 ? 0x03a04901u   /* moveq r4, #0x4000 */
         : khz == 24 ? 0x03a04040u   /* moveq r4, #0x40 */
         : 0x03a04010u;              /* moveq r4, #0x10 (stock) */
}

/*
 * fn: the function's first word. khz: the setting. On NAV_VOICE_PATCH the two
 * words to write are returned in *rate_word (at +0x24) and *orr_word (+0x30).
 */
static inline int nav_voice_decide(const uint32_t *fn, int khz,
                                   uint32_t *rate_word, uint32_t *orr_word)
{
    uint32_t want = nav_voice_rate_word(khz);
    if (khz != 24 && khz != 48) return NAV_VOICE_OFF;
    if (!fn || fn[NAV_VOICE_OFF_TYPE] != 0xe3570065u ||
        fn[NAV_VOICE_OFF_OTHER] != 0x13a04902u) return NAV_VOICE_MISMATCH;
    if (fn[NAV_VOICE_OFF_RATE] == want && fn[NAV_VOICE_OFF_ORR] == 0x11844000u)
        return NAV_VOICE_ALREADY;
    if (fn[NAV_VOICE_OFF_RATE] != 0x03a04010u || fn[NAV_VOICE_OFF_ORR] != 0xe1844000u)
        return NAV_VOICE_MISMATCH;
    *rate_word = want;
    *orr_word = 0x11844000u;                 /* orrne r4, r4, r0 */
    return NAV_VOICE_PATCH;
}

#endif
