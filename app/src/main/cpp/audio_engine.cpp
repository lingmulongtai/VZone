#include "audio_engine.hpp"

#include <algorithm>
#include <cmath>

namespace vzone {

namespace {
constexpr float kTwoPi = 6.28318530717958647692f;

// Major pentatonic ascending payout ladder: C5..C7 (11 core notes) + D7..C8 for steps 11..15
constexpr float kAttackerPentatonicHz[16] = {
    523.251f,   // 0:  C5
    587.330f,   // 1:  D5
    659.255f,   // 2:  E5
    783.991f,   // 3:  G5
    880.000f,   // 4:  A5
    1046.502f,  // 5:  C6
    1174.659f,  // 6:  D6
    1318.510f,  // 7:  E6
    1567.982f,  // 8:  G6
    1760.000f,  // 9:  A6
    2093.005f,  // 10: C7
    2349.318f,  // 11: D7
    2637.020f,  // 12: E7
    3135.963f,  // 13: G7
    3520.000f,  // 14: A7
    4186.009f   // 15: C8
};

// Sparkling 7-note Rainbow Upgrade arpeggio: C6-E6-G6-B6-C7-E7-G7
constexpr float kRainbowArpHz[7] = {
    1046.502f,  // C6
    1318.510f,  // E6
    1567.982f,  // G6
    1975.533f,  // B6
    2093.005f,  // C7
    2637.020f,  // E7
    3135.963f   // G7
};

constexpr int32_t kNumMachineThemes = 18;

// Theme BPM table: [theme][mode - 1] for SpBattle (1), Bonus (2), Rush (3)
constexpr float kThemeBpm[kNumMachineThemes][3] = {
    {142.0f, 168.0f, 176.0f},  // 0: ONIGAKARI_2 (J-Anisong Eurobeat / Electro-Trance)
    {136.0f, 152.0f, 162.0f},  // 1: EVA_IMPACT (Heroic Orchestral / Industrial March)
    {154.0f, 174.0f, 182.0f},  // 2: GARO_GOLD (Galloping Symphonic Metal / Gothic Fanfare)
    {132.0f, 150.0f, 160.0f},  // 3: OCEAN_PARADISE (Tropical Steel-Drum / Marimba Samba)
    {156.0f, 178.0f, 188.0f},  // 4: NEON_CYBER (Hyper-Fast Vocaloid / Cyber-Synth Trance)
    {138.0f, 158.0f, 168.0f},  // 5: HANEMONO_CLASSIC (Tokyo Big-Band Brass / Parlor Swing)
    {164.0f, 168.0f, 178.0f},  // 6: HAOU_FIST (Classic 80s Japanese Arena Hard-Rock / Heavy Metal Battle)
    {148.0f, 158.0f, 158.0f},  // 7: LUPIN_FUNK (Acid-Jazz Big-Band Heist; Idle=138, Reach=148, Fever/Rush=158)
    {156.0f, 166.0f, 172.0f},  // 8: SENGOKU_ZAN (戦国和ロック; Idle=144, SP Duel=156, Fever=166, 天下無双 Rush=172)
    {150.0f, 162.0f, 168.0f},  // 9: STELLAR_ANGEL (聖堂交響; Idle=136, Archangel Duel=150, Blessing FEVER=162, STELLAR RUSH=168)
    {156.0f, 170.0f, 178.0f},  // 10: RAIJIN_GOD (雷神EDM; Idle=142, Thunder Duel=156, Zeus FEVER=170, THUNDERBOLT GOD LT RUSH=178)
    {158.0f, 172.0f, 182.0f},  // 11: DRAGON_PHOENIX (龍凰交響; Idle=144, Dragon vs Phoenix Duel=158, Millennium FEVER=172, 90% LT RUSH=182)
    {176.0f, 184.0f, 190.0f},  // 12: VALKYRIE_TRANCE (ヴァルキリー・トランス; Idle=168, Reach=176, Bonus=184, Rush=190)
    {146.0f, 160.0f, 172.0f},  // 13: PHARAOH_SWING (ファラオ楽団; Idle=132, Kruun Suspense=146, 16R Big-Band=160, Treasure Encore=172)
    {152.0f, 168.0f, 180.0f},  // 14: PRISM_AURORA (虹彩ユーロ; Idle=140, Prism Corridor=152, Aurora Fever=168, Prism Rush=180)
    {144.0f, 160.0f, 172.0f},  // 15: ABYSSAL_TIDE (深海DnB; Idle=134, Abyssal Duel=144, Ocean Emperor Fever=160, Abyssal Rush=172)
    {156.0f, 170.0f, 182.0f},  // 16: SOLAR_HYMN (太陽聖歌; Idle=142, Eclipse Duel=156, Solar Fever=170, Zenith Rush=182)
    {146.0f, 158.0f, 168.0f}   // 17: CYBER_KRUUN (電脳クルーン; Idle=132, Orbit Suspense=146, Neon Fever=158, Overdrive Rush=168)
};

constexpr float kLupinIdleBpm = 138.0f;
constexpr float kSengokuIdleBpm = 144.0f;
constexpr float kStellarIdleBpm = 136.0f;
constexpr float kRaijinIdleBpm = 142.0f;
constexpr float kDragonIdleBpm = 144.0f;
constexpr float kValkyrieIdleBpm = 168.0f;
constexpr float kPharaohIdleBpm = 132.0f;
constexpr float kPrismIdleBpm = 140.0f;
constexpr float kAbyssalIdleBpm = 134.0f;
constexpr float kSolarIdleBpm = 142.0f;
constexpr float kCyberKruunIdleBpm = 132.0f;

// Idle ambient pad chords [theme][3] in Hz
constexpr float kIdlePadHz[kNumMachineThemes][3] = {
    {293.665f, 440.000f, 739.989f},  // 0: Dmaj9 (D4, A4, F#5) — Crystal parlor
    {329.628f, 493.883f, 739.989f},  // 1: Em9 (E4, B4, F#5) — Orbital hangar
    {293.665f, 440.000f, 698.456f},  // 2: Dm (D4, A4, F5) — Golden knight cathedral
    {261.626f, 391.995f, 659.255f},  // 3: Cmaj9 (C4, G4, E5) — Ocean sunny lagoon
    {369.994f, 554.365f, 830.609f},  // 4: F#m9 (F#4, C#5, G#5) — Neon cyber skyline
    {349.228f, 659.255f, 783.991f},  // 5: Fmaj9 (F4, E5, G5) — Hanemono warm parlor lounge
    {164.814f, 246.942f, 329.628f},  // 6: E5 power drone (E3, B3, E4) — Haou arena stadium tension
    {293.665f, 349.228f, 523.251f},  // 7: Dm7 (D4, F4, C5) — Acid-jazz heist lounge
    {293.665f, 349.228f, 440.000f},  // 8: Dm Hirajoshi (D4, F4, A4) — Moonlit castle
    {329.628f, 415.305f, 739.989f},  // 9: Emaj9 (E4, G#4, F#5) — Stellar Angel cathedral nave
    {293.665f, 349.228f, 440.000f},  // 10: Dm (D4, F4, A4) — Raijin storm gathering cloud
    {329.628f, 391.995f, 493.883f},  // 11: Em (E4, G4, B4) — Dragon-Phoenix imperial jade palace
    {369.994f, 440.000f, 554.365f},  // 12: F#m (F#4, A4, C#5) — Crimson Valkyrie orbital bay
    {293.665f, 369.994f, 440.000f},  // 13: D Hijaz (D4, F#4, A4) — Royal Pharaoh temple lounge
    {369.994f, 440.000f, 554.365f},  // 14: F#m (F#4, A4, C#5) — Prism Aurora crystal sky
    {277.183f, 329.628f, 415.305f},  // 15: C#m (C#4, E4, G#4) — Abyssal Tide deep-sea trench
    {349.228f, 440.000f, 493.883f},  // 16: F Lydian (F4, A4, B4) — Solar Emperor golden sanctuary
    {391.995f, 466.164f, 659.255f}   // 17: Gm13 (G4, Bb4, E5) — Cyber Kruun neon arcade dome
};

// Idle parlor chime scales [theme][6] in Hz
constexpr float kIdleChimeHz[kNumMachineThemes][6] = {
    {1174.659f, 1318.510f, 1479.978f, 1760.000f, 2217.461f, 2349.318f},  // 0: Dmaj9 sparkle
    {1318.510f, 1975.533f, 1567.982f, 1479.978f, 2349.318f, 1975.533f},  // 1: Em heroic fifths
    {1174.659f,  880.000f, 1396.913f, 1318.510f, 1108.731f, 1760.000f},  // 2: D harmonic minor bell
    {1046.502f, 1174.659f, 1318.510f, 1567.982f, 1760.000f, 2093.005f},  // 3: C major pentatonic marimba
    {1479.978f, 1760.000f, 1975.533f, 2217.461f, 2637.020f, 2959.955f},  // 4: F#m9 cyber glass
    {1046.502f, 1174.659f, 1318.510f, 1396.913f, 1567.982f, 1760.000f},  // 5: Fmaj9 vintage parlor vibraphone chime
    { 659.255f,  783.991f,  880.000f,  987.767f, 1108.731f, 1318.510f},  // 6: E Dorian heroic brass call
    { 587.330f,  698.456f,  880.000f,  987.767f, 1046.502f, 1174.659f},  // 7: D Dorian jazz-funk vibes
    { 587.330f,  659.255f,  698.456f,  880.000f,  932.328f, 1174.659f},  // 8: D Hirajoshi (D, E, F, A, Bb, D)
    { 659.255f,  739.989f,  830.609f,  987.767f, 1318.510f, 1479.978f},  // 9: E Major9 celestial harp
    { 587.330f,  698.456f,  880.000f, 1046.502f, 1174.659f, 1396.913f},  // 10: Dm7 high-voltage lightning chime
    { 659.255f,  783.991f,  880.000f,  987.767f, 1174.659f, 1318.510f},  // 11: E Minor Pentatonic jade palace koto
    { 739.989f,  880.000f,  987.767f, 1108.731f, 1318.510f, 1479.978f},  // 12: F#m / A Major Valkyrie plasma chime
    { 587.330f,  622.254f,  739.989f,  783.991f,  880.000f,  932.328f},  // 13: D Hijaz golden oud chime
    { 739.989f,  880.000f, 1108.731f, 1174.659f, 1318.510f, 1479.978f},  // 14: F#m / A / D / E Hologram Prism bell
    { 554.365f,  659.255f,  830.609f,  987.767f, 1108.731f, 1318.510f},  // 15: C#m / Em bioluminescent sonar bell
    { 698.456f,  783.991f,  880.000f,  987.767f, 1046.502f, 1396.913f},  // 16: F Lydian celestial golden harp
    { 783.991f,  932.328f, 1046.502f, 1174.659f, 1318.510f, 1567.982f}   // 17: G Dorian neon glitch-funk blip
};

constexpr float kIdleChimeInterval[kNumMachineThemes] = {
    2.2f, 2.5f, 2.8f, 1.7f, 1.5f, 1.95f, 2.195f, 1.739f, 1.667f, 1.765f, 1.690f, 1.667f, 1.429f, 1.818f, 1.714f, 1.791f, 1.690f, 1.818f
};

// ============================================================================
// Theme 0: ONIGAKARI_2 (Preserved iconic Eurobeat / Electro-Trance)
// ============================================================================
// Mode 1: SP_BATTLE (142 BPM, D minor: Dm -> Bb -> C -> A7)
constexpr int8_t kBattleBassMidi[4] = {38, 34, 36, 33};  // D2, Bb1, C2, A1
constexpr int8_t kBattleChordMidi[4][3] = {
    {62, 65, 69},  // D4, F4, A4
    {58, 62, 65},  // Bb3, D4, F4
    {60, 64, 67},  // C4, E4, G4
    {57, 61, 64}   // A3, C#4, E4
};

// Mode 2: BONUS (168 BPM, Euphoric Major Eurobeat / J-Anisong in D major: G -> A -> F#m -> Bm)
constexpr int8_t kBonusBassMidi[4] = {43, 45, 42, 47};   // G2, A2, F#2, B2
constexpr int8_t kBonusArpMidi[4][4] = {
    {67, 71, 74, 79},  // G4, B4, D5, G5
    {69, 73, 76, 81},  // A4, C#5, E5, A5
    {66, 69, 73, 78},  // F#4, A4, C#5, F#5
    {71, 74, 78, 83}   // B4, D5, F#5, B5
};
constexpr int8_t kBonusLeadMidi[64] = {
    74, 0, 78, 0, 81, 0, 83, 0, 83, 0, 81, 0, 78, 0, 79, 0,
    76, 0, 81, 0, 85, 0, 85, 0, 83, 0, 81, 0, 76, 0, 81, 0,
    78, 0, 81, 0, 86, 0, 86, 0, 85, 0, 83, 0, 81, 0, 78, 81,
    83, 0, 81, 0, 79, 0, 78, 0, 76, 0, 78, 0, 81, 0, 83, 0
};

// Mode 3: RUSH (176 BPM, Blazing Electro-Trance in F#m / A major: F#m -> D -> A -> E)
constexpr int8_t kRushBassMidi[4] = {42, 38, 45, 40};    // F#2, D2, A2, E2
constexpr int8_t kRushArpMidi[4][4] = {
    {66, 69, 73, 78},  // F#4, A4, C#5, F#5
    {62, 66, 69, 74},  // D4, F#4, A4, D5
    {69, 73, 76, 81},  // A4, C#5, E5, A5
    {64, 68, 71, 76}   // E4, G#4, B4, E5
};
constexpr int8_t kRushLeadMidi[64] = {
    81, 0, 83, 0, 85, 0, 88, 0, 88, 0, 85, 0, 83, 0, 81, 85,
    78, 0, 81, 0, 86, 0, 86, 0, 85, 0, 83, 0, 81, 0, 78, 81,
    76, 0, 81, 83, 85, 0, 88, 0, 90, 0, 88, 0, 85, 0, 83, 0,
    80, 0, 83, 0, 88, 0, 86, 0, 85, 0, 83, 0, 80, 0, 83, 0
};

// ============================================================================
// Theme 1: EVA_IMPACT (Heroic Orchestral / Industrial March & Brass-Fifth Lead)
// ============================================================================
// Battle (136 BPM): Em -> C -> D -> B7
constexpr int8_t kEvaBattleBassMidi[4] = {40, 36, 38, 35};  // E2, C2, D2, B1
constexpr int8_t kEvaBattleChordMidi[4][3] = {
    {64, 67, 71},  // Em: E4, G4, B4
    {60, 64, 67},  // C:  C4, E4, G4
    {62, 66, 69},  // D:  D4, F#4, A4
    {59, 63, 66}   // B7: B3, D#4, F#4
};
// Bonus (152 BPM): Heroic minor->major lift Em -> G -> A / C -> D (8 half-bar slots)
constexpr int8_t kEvaBonusBassMidi[8] = {40, 40, 43, 43, 45, 36, 38, 38};  // E2, G2, A2, C2, D2
constexpr int8_t kEvaBonusArpMidi[8][4] = {
    {64, 67, 71, 76},  // Em
    {64, 67, 71, 76},  // Em
    {67, 71, 74, 79},  // G
    {67, 71, 74, 79},  // G
    {69, 73, 76, 81},  // A
    {60, 64, 67, 72},  // C
    {62, 66, 69, 74},  // D
    {62, 66, 69, 74}   // D
};
constexpr int8_t kEvaBonusLeadMidi[64] = {
    // Bar 0 (Em): Syncopated heroic brass march E5.. G5.. B5. B5. A5. G5. F#5.
    76, 0, 0, 79, 0, 0, 83, 0, 83, 0, 81, 0, 79, 0, 78, 0,
    // Bar 1 (G): Heroic lift G5.. B5.. D6. D6. C6. B5. A5.
    79, 0, 0, 83, 0, 0, 86, 0, 86, 0, 84, 0, 83, 0, 81, 0,
    // Bar 2 (A -> C): Soaring brass surge A5. C#6. E6... C6. G5. C6. E6.
    81, 0, 85, 0, 88, 0, 0, 0, 84, 0, 79, 0, 84, 0, 88, 0,
    // Bar 3 (D): Triumphant Valkyrie climax D6.. A5.. F#6. E6. D6. B5. D6.
    86, 0, 0, 81, 0, 0, 90, 0, 88, 0, 86, 0, 83, 0, 86, 0
};
// Rush (162 BPM): Em -> C -> D -> B7 / heroic lift Em -> G -> C -> D/B7 (8 half-bars)
constexpr int8_t kEvaRushBassMidi[8] = {40, 40, 36, 36, 38, 38, 35, 35};   // E2, C2, D2, B1
constexpr int8_t kEvaRushArpMidi[8][4] = {
    {64, 67, 71, 76},  // Em
    {64, 71, 76, 79},  // Em high
    {60, 64, 67, 72},  // C
    {60, 67, 72, 76},  // C high
    {62, 66, 69, 74},  // D
    {62, 69, 74, 78},  // D high
    {59, 63, 66, 71},  // B7
    {63, 66, 71, 75}   // B7 lift
};
constexpr int8_t kEvaRushLeadMidi[64] = {
    // Bar 0 (Em): E5. B5. E6.. D6. B5. G5. B5.
    76, 0, 83, 0, 88, 0, 0, 86, 83, 0, 79, 0, 83, 0, 86, 0,
    // Bar 1 (C): C6. G5. E6.. D6. C6. B5. G5.
    84, 0, 79, 0, 88, 0, 0, 86, 84, 0, 83, 0, 79, 0, 84, 0,
    // Bar 2 (D): D6. A5. F#6.. E6. D6. A5. F#6.
    86, 0, 81, 0, 90, 0, 0, 88, 86, 0, 81, 0, 86, 0, 90, 0,
    // Bar 3 (B7): F#6.. D#6. B5. D#6. F#6. B6.. A6. F#6.
    90, 0, 87, 0, 83, 0, 87, 0, 90, 0, 95, 0, 93, 0, 90, 0
};

// ============================================================================
// Theme 2: GARO_GOLD (Galloping Symphonic Heavy Metal / Gothic Choir Fanfare)
// ============================================================================
// Battle (154 BPM): Dm -> C -> Bb -> A7 (Dark Royal Phrygian / Harmonic Minor)
constexpr int8_t kGaroBattleBassMidi[4] = {38, 36, 34, 33};  // D2, C2, Bb1, A1
constexpr int8_t kGaroBattleChordMidi[4][3] = {
    {62, 65, 69},  // Dm
    {60, 64, 67},  // C
    {58, 62, 65},  // Bb
    {57, 61, 64}   // A7
};
// Bonus (174 BPM): Dm -> C -> Bb -> Gm -> A7 (8 half-bar slots)
constexpr int8_t kGaroBonusBassMidi[8] = {38, 38, 36, 36, 34, 34, 43, 33};  // D2, C2, Bb1, G2, A1
constexpr int8_t kGaroBonusArpMidi[8][4] = {
    {62, 65, 69, 74},  // Dm
    {62, 69, 74, 77},  // Dm
    {60, 64, 67, 72},  // C
    {60, 67, 72, 76},  // C
    {58, 62, 65, 70},  // Bb
    {58, 65, 70, 74},  // Bb
    {67, 70, 74, 79},  // Gm
    {57, 61, 64, 69}   // A7
};
constexpr int8_t kGaroBonusLeadMidi[64] = {
    // Bar 0 (Dm): D5. F5. A5. A5. Bb5. A5. G5. F5.
    74, 0, 77, 0, 81, 0, 81, 0, 82, 0, 81, 0, 79, 0, 77, 0,
    // Bar 1 (C): E5. G5. C6. C6. Bb5. A5. G5. E5.
    76, 0, 79, 0, 84, 0, 84, 0, 82, 0, 81, 0, 79, 0, 76, 0,
    // Bar 2 (Bb): F5. Bb5. D6. D6. C6. Bb5. A5. G5.
    77, 0, 82, 0, 86, 0, 86, 0, 84, 0, 82, 0, 81, 0, 79, 0,
    // Bar 3 (Gm -> A7): G5. Bb5. D6. Bb5. A5. C#6. E6. C#6.
    79, 0, 82, 0, 86, 0, 82, 0, 81, 0, 85, 0, 88, 0, 85, 0
};
// Rush (182 BPM): Blazing symphonic metal gallop Dm -> C -> Bb -> Gm / A7
constexpr int8_t kGaroRushBassMidi[8] = {38, 38, 36, 36, 34, 43, 33, 33};   // D2, C2, Bb1, G2, A1
constexpr int8_t kGaroRushArpMidi[8][4] = {
    {62, 65, 69, 74},  // Dm
    {65, 69, 74, 77},  // Dm high
    {60, 64, 67, 72},  // C
    {64, 67, 72, 76},  // C high
    {58, 62, 65, 70},  // Bb
    {67, 70, 74, 79},  // Gm
    {57, 61, 64, 69},  // A7
    {61, 64, 69, 73}   // A7 neoclassical turn
};
constexpr int8_t kGaroRushLeadMidi[64] = {
    // Bar 0 (Dm): A5. D6. F6.. E6. D6. C#6. D6.
    81, 0, 86, 0, 89, 0, 89, 88, 86, 0, 85, 0, 86, 0, 88, 0,
    // Bar 1 (C): G5. C6. E6.. D6. C6. Bb5. C6.
    79, 0, 84, 0, 88, 0, 88, 86, 84, 0, 82, 0, 84, 0, 86, 0,
    // Bar 2 (Bb -> Gm): F5. Bb5. D6. F6. G5. Bb5. D6. G6.
    77, 0, 82, 0, 86, 0, 89, 0, 79, 0, 82, 0, 86, 0, 91, 0,
    // Bar 3 (A7): A6.. G6. F6. E6. D6. C#6. E6. A6.
    93, 0, 91, 0, 89, 0, 88, 0, 86, 0, 85, 0, 88, 0, 93, 0
};

// ============================================================================
// Theme 3: OCEAN_PARADISE (Sunny Tropical Steel-Drum / Marimba Samba)
// ============================================================================
// Battle (132 BPM) & Bonus (150 BPM): Sunny C -> F -> G7 -> Am
constexpr int8_t kOceanBattleBassMidi[4] = {36, 41, 43, 45};  // C2, F2, G2, A2
constexpr int8_t kOceanChordMidi[4][3] = {
    {60, 64, 67},  // C
    {65, 69, 72},  // F
    {67, 71, 74},  // G7
    {69, 72, 76}   // Am
};
constexpr int8_t kOceanBonusArpMidi[4][4] = {
    {60, 64, 67, 72},  // C
    {65, 69, 72, 77},  // F
    {67, 71, 74, 77},  // G7
    {69, 72, 76, 81}   // Am
};
constexpr int8_t kOceanBonusLeadMidi[64] = {
    // Bar 0 (C): Bouncy C-major pentatonic steel-drum hook
    79, 0, 76, 79, 81, 0, 79, 0, 84, 0, 81, 79, 76, 0, 79, 0,
    // Bar 1 (F): Sunny tropical marimba lift
    81, 0, 77, 81, 84, 0, 81, 0, 86, 0, 84, 81, 79, 0, 81, 0,
    // Bar 2 (G7): Sparkling island samba syncopation
    83, 0, 79, 83, 86, 0, 84, 0, 83, 0, 81, 79, 86, 0, 83, 0,
    // Bar 3 (Am): Warm hibiscus cadence
    84, 0, 81, 79, 76, 0, 79, 0, 81, 0, 84, 86, 88, 0, 84, 0
};
// Rush (160 BPM): Carnival Samba C -> Am -> F -> G7
constexpr int8_t kOceanRushBassMidi[4] = {36, 45, 41, 43};    // C2, A2, F2, G2
constexpr int8_t kOceanRushArpMidi[4][4] = {
    {60, 64, 67, 72},  // C
    {69, 72, 76, 81},  // Am
    {65, 69, 72, 77},  // F
    {67, 71, 74, 79}   // G7
};
constexpr int8_t kOceanRushLeadMidi[64] = {
    // Bar 0 (C): High carnival steel-pan melody
    84, 0, 88, 84, 91, 0, 88, 84, 86, 88, 91, 0, 93, 0, 91, 0,
    // Bar 1 (Am): Sunlit island jump
    88, 0, 84, 88, 93, 0, 91, 88, 84, 0, 88, 84, 81, 0, 84, 0,
    // Bar 2 (F): Tropical carnival bounce
    89, 0, 86, 89, 93, 0, 91, 89, 88, 0, 86, 84, 88, 0, 89, 0,
    // Bar 3 (G7): Joyful hibiscus climax
    91, 0, 88, 91, 95, 0, 93, 91, 93, 91, 88, 86, 91, 0, 96, 0
};

// ============================================================================
// Theme 4: NEON_CYBER (Hyper-Fast Vocaloid / Futuristic J-Pop Cyber-Trance)
// ============================================================================
// Battle (156 BPM): F#m -> D -> E -> C#m
constexpr int8_t kCyberBattleBassMidi[4] = {42, 38, 40, 37};  // F#2, D2, E2, C#2
constexpr int8_t kCyberBattleChordMidi[4][3] = {
    {66, 69, 73},  // F#m
    {62, 66, 69},  // D
    {64, 68, 71},  // E
    {61, 64, 68}   // C#m
};
// Bonus (178 BPM): Hyper-catchy Vocaloid J-Pop A -> E -> F#m -> D
constexpr int8_t kCyberBonusBassMidi[4] = {45, 40, 42, 38};   // A2, E2, F#2, D2
constexpr int8_t kCyberBonusArpMidi[4][4] = {
    {69, 73, 76, 81},  // A
    {64, 68, 71, 76},  // E
    {66, 69, 73, 78},  // F#m
    {62, 66, 69, 74}   // D
};
constexpr int8_t kCyberBonusLeadMidi[64] = {
    // Bar 0 (A): Sparkling high-octave 16th Vocaloid synth-arp lead
    85, 0, 88, 85, 81, 83, 85, 88, 90, 0, 88, 85, 83, 0, 85, 0,
    // Bar 1 (E): Rapid futuristic melody
    83, 0, 88, 83, 80, 81, 83, 88, 92, 0, 90, 88, 83, 0, 88, 0,
    // Bar 2 (F#m): Hyper-pop synth dance
    81, 0, 85, 81, 78, 80, 81, 85, 90, 0, 88, 85, 81, 83, 85, 0,
    // Bar 3 (D): Ascending neon starburst to A6
    86, 0, 90, 88, 86, 85, 83, 81, 83, 85, 86, 88, 90, 0, 93, 0
};
// Rush (188 BPM): Blazing hyper-speed F#m -> D -> A -> E
constexpr int8_t kCyberRushBassMidi[4] = {42, 38, 45, 40};    // F#2, D2, A2, E2
constexpr int8_t kCyberRushArpMidi[4][4] = {
    {66, 69, 73, 78},  // F#m
    {62, 66, 69, 74},  // D
    {69, 73, 76, 81},  // A
    {64, 68, 71, 76}   // E
};
constexpr int8_t kCyberRushLeadMidi[64] = {
    // Bar 0 (F#m): Blistering 188 BPM high-octave cyber-arp lead
    90, 88, 85, 90, 93, 0, 90, 88, 85, 88, 90, 93, 95, 0, 93, 90,
    // Bar 1 (D): Sparkling cyber cascade
    86, 85, 81, 86, 90, 0, 88, 86, 85, 86, 88, 90, 93, 0, 90, 88,
    // Bar 2 (A): Ecstatic Vocaloid octave leap
    88, 85, 81, 88, 93, 0, 95, 93, 90, 88, 90, 93, 97, 0, 95, 93,
    // Bar 3 (E): Neon laser turnaround
    92, 90, 88, 92, 95, 0, 93, 92, 90, 88, 85, 88, 92, 95, 97, 0
};

// ============================================================================
// Theme 5: HANEMONO_CLASSIC (Retro-Luxury Tokyo Showa-Modern Big-Band Swing)
// ============================================================================
// Battle (138 BPM) & Bonus (158 BPM): Classic F -> D7 -> Gm7 -> C7 Jazz Turnaround
// 16-beat walking upright bass (4 quarter notes/bar with chromatic approaches!)
constexpr int8_t kHaneTurnaroundWalkBass[16] = {
    41, 45, 43, 39,  // Bar 0 (F):   F2 -> A2 -> G2 -> Eb2 (approach to D2)
    38, 42, 45, 44,  // Bar 1 (D7):  D2 -> F#2 -> A2 -> Ab2 (approach to G2)
    43, 41, 38, 37,  // Bar 2 (Gm7): G2 -> F2 -> D2 -> Db2 (approach to C2)
    36, 40, 43, 40   // Bar 3 (C7):  C2 -> E2 -> G2 -> E2 (approach to F2)
};
constexpr int8_t kHaneTurnaroundChordMidi[4][3] = {
    {65, 69, 74},  // F6/9: F4, A4, D5
    {62, 66, 72},  // D7:   D4, F#4, C5
    {62, 65, 70},  // Gm7:  D4, F4, Bb4
    {64, 70, 74}   // C9:   E4, Bb4, D5
};
constexpr int8_t kHaneBonusArpMidi[4][4] = {
    {65, 69, 72, 76},  // Fmaj7: F4, A4, C5, E5
    {62, 66, 69, 72},  // D7:    D4, F#4, A4, C5
    {67, 70, 74, 77},  // Gm7:   G4, Bb4, D5, F5
    {60, 64, 67, 70}   // C7:    C4, E4, G4, Bb4
};
constexpr int8_t kHaneBonusLeadMidi[64] = {
    // Bar 0 (F): Joyful big-band brass & organ swing hook
    77, 0, 81, 0, 84, 0, 86, 0, 84, 0, 81, 0, 77, 0, 81, 0,
    // Bar 1 (D7): Playful Showa parlor horn answer
    81, 0, 78, 0, 74, 0, 78, 0, 81, 0, 84, 0, 83, 0, 81, 0,
    // Bar 2 (Gm7): Swinging brass syncopation
    82, 0, 79, 0, 77, 0, 79, 0, 82, 0, 86, 0, 84, 0, 82, 0,
    // Bar 3 (C7): Upbeat parlor turnaround back to F
    84, 0, 88, 0, 86, 0, 84, 0, 82, 0, 79, 0, 81, 0, 84, 0
};

// Rush (168 BPM): Showtime Big-Band Swing Bb -> Bdim -> F/C -> C7
constexpr int8_t kHaneRushWalkBass[16] = {
    34, 38, 41, 36,  // Bar 0 (Bb):   Bb1 -> D2 -> F2 -> C2 (approach to B1)
    35, 38, 41, 38,  // Bar 1 (Bdim): B1  -> D2 -> F2 -> D2 (approach to C2)
    36, 41, 45, 37,  // Bar 2 (F/C):  C2  -> F2 -> A2 -> Db2 (approach to C2)
    36, 40, 43, 35   // Bar 3 (C7):   C2  -> E2 -> G2 -> B1 (approach to Bb1)
};
constexpr int8_t kHaneRushArpMidi[4][4] = {
    {70, 74, 77, 81},  // Bbmaj7: Bb4, D5, F5, A5
    {71, 74, 77, 80},  // Bdim7:  B4,  D5, F5, Ab5
    {72, 77, 81, 84},  // F/C:    C5,  F5, A5, C6
    {72, 76, 79, 82}   // C7:     C5,  E5, G5, Bb5
};
constexpr int8_t kHaneRushLeadMidi[64] = {
    // Bar 0 (Bb): Showtime Tokyo big-band brass fanfare
    82, 0, 77, 0, 82, 0, 86, 0, 86, 0, 84, 0, 82, 0, 86, 0,
    // Bar 1 (Bdim): Diminished jazz lift
    86, 0, 83, 0, 80, 0, 83, 0, 86, 0, 89, 0, 86, 0, 83, 0,
    // Bar 2 (F/C): Radiant brass shout chorus
    89, 0, 84, 0, 81, 0, 84, 0, 89, 0, 88, 0, 86, 0, 84, 0,
    // Bar 3 (C7): Golden swing climax turnaround
    88, 0, 84, 0, 82, 0, 84, 0, 86, 0, 88, 0, 89, 0, 84, 0
};

// Silver-ball tray cascade ping frequencies (Hz) for Theme 5 SakiBareAlert ("ジャラジャラ!!")
constexpr float kHaneBallCascadeHz[8] = {
    3420.0f, 4680.0f, 5210.0f, 4190.0f, 6120.0f, 4890.0f, 5640.0f, 3950.0f
};

// ============================================================================
// Theme 6: HAOU_FIST (80s Japanese Arena Hard-Rock / Heavy Metal Battle Anthem)
// ============================================================================
// Heroic minor rock progression: E2-E2-G2-A2 / C2-D2-E2 in E Aeolian / Dorian
constexpr int8_t kHaouBattleBassMidi[64] = {
    // Bar 0: Driving E2-E2-G2-A2 chug
    40, 40, 40, 40, 40, 40, 40, 40, 43, 43, 43, 43, 45, 45, 45, 45,
    // Bar 1: Heroic C2-D2-E2 resolution
    36, 36, 36, 36, 38, 38, 38, 38, 40, 40, 40, 40, 40, 40, 38, 40,
    // Bar 2: Rising E2-E2-G2-A2 tension
    40, 40, 40, 40, 40, 40, 40, 40, 43, 43, 43, 43, 45, 45, 47, 45,
    // Bar 3: C2-D2-E2 turnaround
    36, 36, 36, 36, 38, 38, 38, 38, 40, 40, 43, 40, 45, 43, 40, 38
};
constexpr int8_t kHaouBattleLeadMidi[64] = {
    // Bar 0: Heroic arena brass/guitar stabs in E Aeolian
    76, 0, 0, 0, 76, 0, 0, 0, 79, 0, 0, 0, 81, 0, 0, 0,
    // Bar 1: C5 -> D5 -> E5 resolve
    84, 0, 0, 0, 86, 0, 0, 0, 88, 0, 0, 0, 0, 0, 86, 0,
    // Bar 2: Dorian lift (C#6)
    76, 0, 0, 0, 79, 0, 0, 0, 81, 0, 0, 0, 85, 0, 83, 0,
    // Bar 3: Heroic cadence into next loop
    84, 0, 0, 0, 86, 0, 0, 0, 88, 0, 83, 0, 81, 0, 79, 0
};
constexpr int8_t kHaouBonusBassMidi[64] = {
    // Bar 0: E2-E2-G2-A2 anthem riff
    40, 40, 40, 40, 40, 40, 40, 40, 43, 43, 43, 43, 45, 45, 45, 45,
    // Bar 1: C2-D2-E2 heroic minor lift
    36, 36, 36, 36, 38, 38, 38, 38, 40, 40, 40, 40, 40, 40, 38, 40,
    // Bar 2: E2-G2-A2-B2 soaring bridge
    40, 40, 40, 40, 43, 43, 43, 43, 45, 45, 45, 45, 47, 47, 47, 47,
    // Bar 3: C2-D2-E2 climax turnaround
    36, 36, 36, 36, 38, 38, 38, 38, 40, 40, 43, 45, 47, 50, 52, 47
};
constexpr int8_t kHaouBonusLeadMidi[64] = {
    // Bar 0: Soaring E Aeolian / Dorian arena guitar anthem
    76, 0, 0, 76, 79, 0, 81, 0, 83, 0, 0, 83, 86, 0, 85, 0,
    // Bar 1: Heroic resolve to E6
    84, 0, 83, 0, 81, 0, 79, 0, 81, 0, 83, 0, 88, 0, 0, 0,
    // Bar 2: Dorian lift through C#6 -> F#6
    76, 0, 79, 0, 83, 0, 86, 0, 85, 0, 88, 0, 90, 0, 88, 0,
    // Bar 3: Twin-guitar climax soaring to G6
    88, 0, 86, 0, 84, 0, 83, 0, 86, 0, 88, 0, 91, 0, 90, 0
};
constexpr int8_t kHaouRushBassMidi[64] = {
    // Bar 0: Blistering 178 BPM E2-E2-G2-A2 palm-muted chug + octave pops
    40, 40, 40, 52, 40, 40, 40, 52, 43, 43, 43, 55, 45, 45, 45, 57,
    // Bar 1: C2-D2-E2 double-time charge
    36, 36, 36, 48, 38, 38, 38, 50, 40, 40, 40, 52, 40, 52, 43, 45,
    // Bar 2: E2-G2-A2-B2 relentless drive
    40, 40, 40, 52, 43, 43, 43, 55, 45, 45, 45, 57, 47, 47, 47, 59,
    // Bar 3: C2-D2-E2 furious battle fill
    36, 36, 48, 36, 38, 38, 50, 38, 40, 43, 45, 47, 50, 52, 55, 52
};
constexpr int8_t kHaouRushLeadMidi[64] = {
    // Bar 0: Blazing high-octave E Aeolian / Dorian solo hook
    88, 0, 83, 86, 88, 0, 91, 0, 90, 0, 88, 0, 85, 0, 88, 0,
    // Bar 1: Descending cascade -> upward charge
    84, 0, 88, 0, 86, 0, 83, 81, 83, 0, 86, 0, 88, 0, 90, 0,
    // Bar 2: Heroic peak climbing to A6
    91, 0, 88, 0, 86, 0, 85, 86, 88, 0, 91, 0, 93, 0, 91, 0,
    // Bar 3: Victory climax leap to B6
    93, 0, 91, 0, 90, 0, 88, 0, 86, 0, 88, 0, 91, 0, 95, 0
};
constexpr int8_t kHaouArpMidi[4][4] = {
    {64, 71, 76, 79},  // Em
    {60, 67, 72, 76},  // C
    {62, 69, 74, 78},  // D
    {64, 71, 76, 83}   // Em power high
};

// ============================================================================
// Theme 7: LUPIN_FUNK (Tokyo-Parlor Phantom Acid-Jazz / Funk Horn Big-Band Heist)
// ============================================================================
// D minor / D Dorian jazz-funk: 138 BPM Normal / 148 BPM Reach / 158 BPM FEVER & GOLD RUSH
// Half-bar Rhodes electric piano jazz voicings [halfBar][3]
constexpr int8_t kLupinIdleRhodesMidi[8][3] = {
    {65, 69, 76},  // Dm9 (F4, A4, E5)
    {65, 69, 76},  // Dm9
    {65, 71, 76},  // G13 (F4, B4, E5)
    {65, 71, 76},  // G13
    {65, 69, 72},  // Dm7 (F4, A4, C5)
    {65, 69, 72},  // Dm7
    {68, 70, 74},  // Bb13 (Ab4, Bb4, D5)
    {67, 73, 77}   // A7#9 (G4, C#5, F5)
};
constexpr int8_t kLupinBattleRhodesMidi[8][3] = {
    {65, 69, 72},  // Dm7
    {65, 69, 72},  // Dm7
    {65, 70, 74},  // Gm7 (F4, Bb4, D5)
    {65, 70, 74},  // Gm7
    {68, 70, 74},  // Bb7 (Ab4, Bb4, D5)
    {68, 70, 74},  // Bb7
    {67, 73, 77},  // A7#9
    {67, 73, 77}   // A7#9
};
constexpr int8_t kLupinBonusRhodesMidi[8][3] = {
    {65, 69, 76},  // Dm9
    {65, 69, 76},  // Dm9
    {65, 71, 76},  // G13
    {65, 71, 76},  // G13
    {65, 69, 74},  // Bbmaj7 (F4, A4, D5)
    {64, 70, 74},  // C9 (E4, Bb4, D5)
    {67, 73, 77},  // A7#9
    {67, 73, 77}   // A7#9
};
constexpr int8_t kLupinRushRhodesMidi[8][3] = {
    {65, 72, 76},  // Dm9 bright (F4, C5, E5)
    {65, 72, 76},  // Dm9 bright
    {65, 71, 76},  // G13
    {65, 71, 76},  // G13
    {64, 69, 72},  // Fmaj7 (E4, A4, C5)
    {64, 70, 74},  // C9 / Em7b5
    {67, 73, 77},  // A7#9
    {67, 73, 77}   // A7#9
};

// Mode 0 (138 BPM Normal heist groove): Sleek syncopated slap-bass + cool horn stabs
constexpr int8_t kLupinIdleBassMidi[64] = {
    38,  0,  0, 50,  0,  0, 38,  0, 41,  0, 43,  0, 45,  0, 48,  0,
    43,  0,  0, 55,  0,  0, 43,  0, 47,  0, 45,  0, 43,  0, 41,  0,
    38,  0,  0, 50,  0, 38,  0, 50, 45,  0, 48,  0, 50,  0, 45,  0,
    34,  0, 46,  0, 34,  0, 44,  0, 33,  0, 45,  0, 33, 40, 43, 45
};
constexpr int8_t kLupinIdleLeadMidi[64] = {
    74,  0,  0,  0,  0,  0, 77,  0,  0,  0,  0,  0,  0,  0, 81,  0,
     0,  0, 83,  0,  0,  0,  0,  0,  0,  0, 81,  0, 79,  0,  0,  0,
    74,  0,  0,  0,  0,  0, 77,  0,  0, 79,  0,  0, 81,  0,  0,  0,
    82,  0,  0,  0,  0,  0, 81,  0,  0,  0, 77,  0,  0,  0, 76,  0
};
constexpr int8_t kLupinIdleHarmMidi[64] = {
    69,  0,  0,  0,  0,  0, 72,  0,  0,  0,  0,  0,  0,  0, 77,  0,
     0,  0, 77,  0,  0,  0,  0,  0,  0,  0, 76,  0, 71,  0,  0,  0,
    69,  0,  0,  0,  0,  0, 72,  0,  0, 74,  0,  0, 77,  0,  0,  0,
    74,  0,  0,  0,  0,  0, 72,  0,  0,  0, 73,  0,  0,  0, 67,  0
};

// Mode 1 (148 BPM Reach suspense): Urgent heist-chase bassline + tense m7/#9 horn stabs
constexpr int8_t kLupinBattleBassMidi[64] = {
    38,  0, 38, 50,  0, 38, 41,  0, 43,  0, 45, 50,  0, 48, 45,  0,
    43,  0, 43, 55,  0, 43, 46,  0, 48,  0, 50, 55,  0, 53, 50,  0,
    34,  0, 34, 46,  0, 34, 38,  0, 41,  0, 44, 46,  0, 44, 41,  0,
    33,  0, 33, 45,  0, 33, 37,  0, 40,  0, 43, 45, 43, 40, 37, 45
};
constexpr int8_t kLupinBattleLeadMidi[64] = {
    74,  0,  0, 77,  0,  0, 81,  0,  0,  0, 84,  0,  0,  0, 81,  0,
    82,  0,  0, 81,  0,  0, 79,  0,  0,  0, 82,  0,  0,  0, 86,  0,
    86,  0,  0, 84,  0,  0, 82,  0,  0,  0, 80,  0,  0,  0, 82,  0,
    85,  0,  0, 88,  0,  0, 89,  0,  0,  0, 89,  0, 88,  0, 85,  0
};
constexpr int8_t kLupinBattleHarmMidi[64] = {
    69,  0,  0, 72,  0,  0, 77,  0,  0,  0, 77,  0,  0,  0, 74,  0,
    74,  0,  0, 74,  0,  0, 70,  0,  0,  0, 74,  0,  0,  0, 79,  0,
    80,  0,  0, 77,  0,  0, 74,  0,  0,  0, 74,  0,  0,  0, 77,  0,
    79,  0,  0, 81,  0,  0, 85,  0,  0,  0, 85,  0, 79,  0, 79,  0
};

// Mode 2 (158 BPM FEVER Big-Band): Iconic syncopated Phantom acid-jazz horn shout melody
constexpr int8_t kLupinBonusBassMidi[64] = {
    38,  0, 50,  0, 38,  0, 41, 43, 45,  0, 50,  0, 48,  0, 45, 43,
    43,  0, 55,  0, 43,  0, 47, 45, 43,  0, 55,  0, 50,  0, 47, 45,
    34,  0, 46,  0, 34, 38, 41,  0, 36,  0, 48,  0, 36, 40, 43, 48,
    33,  0, 45,  0, 33, 37, 40,  0, 43,  0, 45,  0, 43, 45, 48, 45
};
constexpr int8_t kLupinBonusLeadMidi[64] = {
    74,  0, 77,  0, 79, 81,  0, 79,  0, 77, 74,  0, 81,  0, 84,  0,
    83,  0, 81,  0, 79, 77,  0, 74,  0, 77, 79,  0, 83,  0, 81,  0,
    82,  0, 81,  0, 77,  0, 74,  0, 84,  0, 82,  0, 79,  0, 84,  0,
    85,  0, 84, 81,  0, 84, 86,  0, 89,  0, 88,  0, 85,  0, 81,  0
};
constexpr int8_t kLupinBonusHarmMidi[64] = {
    69,  0, 72,  0, 74, 77,  0, 74,  0, 72, 69,  0, 77,  0, 79,  0,
    77,  0, 76,  0, 71, 71,  0, 69,  0, 71, 74,  0, 77,  0, 76,  0,
    77,  0, 74,  0, 70,  0, 69,  0, 79,  0, 76,  0, 74,  0, 76,  0,
    79,  0, 79, 76,  0, 79, 81,  0, 85,  0, 79,  0, 79,  0, 73,  0
};

// Mode 3 (158 BPM GOLD RUSH Climax): Blazing high-register big-band shout chorus explosion!
constexpr int8_t kLupinRushBassMidi[64] = {
    38, 38, 50,  0, 38, 50, 41, 43, 45,  0, 50, 48, 45, 43, 41, 45,
    43, 43, 55,  0, 43, 55, 47, 45, 43,  0, 55, 53, 50, 47, 45, 43,
    41, 41, 53,  0, 41, 45, 48,  0, 40, 40, 52,  0, 36, 40, 43, 48,
    33, 33, 45,  0, 33, 37, 40, 43, 45,  0, 52, 50, 48, 45, 43, 45
};
constexpr int8_t kLupinRushLeadMidi[64] = {
    86,  0, 84, 81, 86,  0, 89,  0, 88,  0, 86, 84, 81,  0, 84, 86,
    88,  0, 86, 83, 88,  0, 91,  0, 89,  0, 88, 86, 83,  0, 86,  0,
    89,  0, 88, 84, 81,  0, 84,  0, 88,  0, 86, 82, 79,  0, 86,  0,
    89,  0, 88, 85,  0, 89, 91,  0, 93,  0, 91, 89, 88,  0, 85,  0
};
constexpr int8_t kLupinRushHarmMidi[64] = {
    81,  0, 77, 74, 81,  0, 84,  0, 81,  0, 81, 77, 74,  0, 77, 81,
    83,  0, 79, 77, 83,  0, 83,  0, 83,  0, 83, 79, 77,  0, 79,  0,
    84,  0, 81, 77, 76,  0, 77,  0, 82,  0, 79, 76, 74,  0, 79,  0,
    85,  0, 79, 79,  0, 85, 85,  0, 85,  0, 85, 85, 79,  0, 79,  0
};

// ============================================================================
// Theme 8: SENGOKU_ZAN (戦国和ロック / Sengoku Shamisen + O-Daiko + Shakuhachi Metal-Rock)
// ============================================================================
// Scale: D Hirajoshi Japanese pentatonic (D, E, F, A, Bb) over heavy D5 -> Bb5 -> C5 -> A5 power chords!
// Tempo: 144 BPM (Normal Moonlit Castle Stride) / 156 BPM (SP Samurai Duel) /
//        166 BPM (FEVER Battle Triumph) / 172 BPM (天下無双 RUSH Climax)

// Mode 0 (144 BPM Normal Moonlit Castle Stride)
constexpr int8_t kSengokuIdleBassMidi[64] = {
    38,  0,  0, 38,  0,  0, 38,  0, 38,  0,  0, 50,  0,  0, 38,  0,
    34,  0,  0, 34,  0,  0, 34,  0, 34,  0,  0, 46,  0,  0, 34,  0,
    36,  0,  0, 36,  0,  0, 36,  0, 36,  0,  0, 48,  0,  0, 36,  0,
    33,  0,  0, 33,  0,  0, 33,  0, 33,  0, 45,  0, 33,  0, 34, 33
};
constexpr int8_t kSengokuIdleShamMidi[64] = {
    62,  0, 69,  0, 70,  0, 69, 65, 62,  0, 65,  0, 69,  0, 74,  0,
    70,  0, 65,  0, 62,  0, 65, 69, 70,  0, 74,  0, 77,  0, 74,  0,
    64,  0, 69,  0, 74,  0, 76, 74, 69,  0, 65,  0, 64,  0, 69,  0,
    69,  0, 70,  0, 69,  0, 65, 64, 62,  0, 64, 65, 69,  0, 70, 69
};
constexpr int8_t kSengokuIdleFluteMidi[64] = {
    74,  0,  0,  0,  0,  0, 77,  0,  0,  0, 81,  0,  0,  0,  0,  0,
    82,  0,  0,  0,  0,  0, 81,  0, 77,  0,  0,  0, 74,  0,  0,  0,
    76,  0,  0,  0,  0,  0, 74,  0,  0,  0, 81,  0,  0,  0, 86,  0,
    81,  0,  0,  0, 82,  0,  0,  0, 81,  0, 77,  0, 76,  0,  0,  0
};

// Mode 1 (156 BPM SP Samurai Duel)
constexpr int8_t kSengokuBattleBassMidi[64] = {
    38, 38, 38, 38, 38, 38, 38, 50, 38, 38, 38, 38, 38, 38, 41, 40,
    34, 34, 34, 34, 34, 34, 34, 46, 34, 34, 34, 34, 34, 34, 36, 34,
    36, 36, 36, 36, 36, 36, 36, 48, 36, 36, 36, 36, 36, 36, 38, 36,
    33, 33, 33, 33, 33, 33, 33, 45, 33, 33, 34, 33, 33, 45, 46, 45
};
constexpr int8_t kSengokuBattleShamMidi[64] = {
    74, 69, 70, 69, 74, 76, 77, 74, 81, 77, 76, 74, 77, 76, 74, 69,
    70, 65, 70, 74, 77, 74, 70, 74, 82, 81, 77, 74, 77, 74, 70, 65,
    76, 74, 69, 74, 76, 81, 76, 74, 86, 81, 76, 74, 76, 74, 69, 64,
    81, 76, 77, 81, 82, 81, 77, 76, 74, 76, 77, 81, 82, 81, 77, 76
};
constexpr int8_t kSengokuBattleFluteMidi[64] = {
    81,  0,  0, 82, 81,  0, 77,  0, 74,  0,  0, 76, 77,  0, 81,  0,
    82,  0,  0, 86, 82,  0, 81,  0, 77,  0,  0, 74, 77,  0, 81,  0,
    88,  0,  0, 86, 81,  0, 76,  0, 74,  0, 76,  0, 81,  0, 86,  0,
    81,  0, 82,  0, 81,  0, 77,  0, 76,  0, 77,  0, 81,  0, 82,  0
};

// Mode 2 (166 BPM FEVER Battle Triumph)
constexpr int8_t kSengokuBonusBassMidi[64] = {
    38, 38, 50, 38, 38, 38, 50, 38, 38, 38, 50, 38, 38, 41, 45, 38,
    34, 34, 46, 34, 34, 34, 46, 34, 34, 34, 46, 34, 34, 38, 41, 34,
    36, 36, 48, 36, 36, 36, 48, 36, 36, 36, 48, 36, 36, 40, 43, 36,
    33, 33, 45, 33, 33, 33, 45, 33, 33, 34, 33, 45, 46, 45, 41, 40
};
constexpr int8_t kSengokuBonusShamMidi[64] = {
    74, 77, 81, 86, 81, 77, 74, 76, 77, 81, 82, 81, 77, 76, 74, 81,
    82, 77, 74, 70, 74, 77, 82, 86, 89, 86, 82, 81, 77, 74, 77, 81,
    76, 81, 86, 88, 86, 81, 76, 74, 76, 81, 86, 88, 89, 88, 86, 81,
    81, 82, 81, 77, 76, 74, 76, 77, 81, 82, 86, 88, 89, 88, 86, 81
};
constexpr int8_t kSengokuBonusFluteMidi[64] = {
    86,  0, 81,  0, 82,  0, 81,  0, 77,  0, 76,  0, 74,  0, 81,  0,
    82,  0, 86,  0, 89,  0, 86,  0, 82,  0, 81,  0, 77,  0, 81,  0,
    88,  0, 86,  0, 81,  0, 76,  0, 81,  0, 86,  0, 88,  0, 89,  0,
    88,  0, 86,  0, 82,  0, 81,  0, 82,  0, 81,  0, 77,  0, 81,  0
};

// Mode 3 (172 BPM 天下無双 RUSH Blazing War-Drum Climax)
constexpr int8_t kSengokuRushBassMidi[64] = {
    38, 38, 38, 50, 38, 38, 50, 38, 38, 50, 38, 38, 41, 45, 50, 45,
    34, 34, 34, 46, 34, 34, 46, 34, 34, 46, 34, 34, 38, 41, 46, 41,
    36, 36, 36, 48, 36, 36, 48, 36, 36, 48, 36, 36, 40, 43, 48, 43,
    33, 33, 33, 45, 33, 34, 33, 45, 33, 45, 46, 45, 41, 40, 38, 33
};
constexpr int8_t kSengokuRushShamMidi[64] = {
    86, 81, 77, 74, 77, 81, 86, 89, 93, 89, 86, 82, 81, 77, 81, 86,
    82, 86, 89, 94, 93, 89, 86, 82, 81, 82, 86, 89, 93, 89, 86, 82,
    88, 86, 81, 76, 81, 86, 88, 93, 88, 86, 81, 86, 88, 89, 88, 86,
    81, 82, 86, 88, 89, 88, 86, 82, 81, 86, 88, 89, 93, 94, 93, 88
};
constexpr int8_t kSengokuRushFluteMidi[64] = {
    86,  0, 88,  0, 89,  0, 93,  0, 93,  0, 89,  0, 86,  0, 88,  0,
    94,  0, 93,  0, 89,  0, 86,  0, 89,  0, 93,  0, 94,  0, 89,  0,
    88,  0, 86,  0, 81,  0, 86,  0, 88,  0, 93,  0, 89,  0, 88,  0,
    93,  0, 94,  0, 93,  0, 89,  0, 88,  0, 89,  0, 93,  0, 98,  0
};

// ============================================================================
// Theme 9: STELLAR_ANGEL (聖堂交響 / Celestial Cathedral Pipe-Organ + Angelic Choir + Baroque-Trance!)
// ============================================================================
// Keys: E Major (Emaj9 -> C#m7 -> Aadd9 -> B11) in Modes 0/2/3 & C# Harmonic Minor (C#m -> A -> F#m -> G#7) in Mode 1
// Tempo: 136 BPM (Mode 0 Serene Cathedral Organ & Harp Arpeggio) /
//        150 BPM (Mode 1 Archangel Duel Baroque Fugue) /
//        162 BPM (Mode 2 Heaven's Blessing FEVER) /
//        168 BPM (Mode 3 STELLAR INFINITY 88% RUSH Euphoric Trance!)
constexpr int8_t kStellarMajorBassMidi[4] = {40, 37, 33, 35};  // E2, C#2, A1, B1
constexpr int8_t kStellarMajorChoirMidi[4][3] = {
    {68, 71, 78},  // Emaj9 (G#4, B4, F#5)
    {68, 71, 76},  // C#m7  (G#4, B4, E5)
    {69, 71, 76},  // Aadd9 (A4,  B4, E5)
    {66, 69, 76}   // B11   (F#4, A4, E5)
};
constexpr int8_t kStellarRushChoirMidi[4][3] = {
    {71, 76, 78},  // Emaj9 radiant upper choir (B4, E5, F#5)
    {71, 73, 76},  // C#m7  (B4, C#5, E5)
    {73, 76, 81},  // Aadd9 (C#5, E5, A5)
    {71, 76, 78}   // B11   (B4, E5, F#5)
};
constexpr int8_t kStellarMajorHarpMidi[4][8] = {
    {76, 80, 83, 87, 90, 87, 83, 80},  // Emaj9 cascading harp wave
    {73, 76, 80, 83, 88, 83, 80, 76},  // C#m7  cascading harp wave
    {69, 73, 76, 81, 83, 81, 76, 73},  // Aadd9 cascading harp wave
    {71, 76, 78, 81, 88, 83, 81, 78}   // B11   cascading harp wave
};

// Mode 0 (136 BPM Serene Cathedral Organ & Harp Arpeggio)
constexpr int8_t kStellarIdleOrganMidi[64] = {
    76,  0,  0,  0, 78,  0,  0,  0, 80,  0,  0,  0, 83,  0,  0,  0,
    85,  0,  0,  0, 83,  0,  0,  0, 80,  0,  0,  0, 76,  0,  0,  0,
    81,  0,  0,  0, 80,  0,  0,  0, 78,  0,  0,  0, 76,  0,  0,  0,
    78,  0,  0,  0, 81,  0,  0,  0, 83,  0,  0,  0, 80,  0, 78,  0
};

// Mode 1 (150 BPM Archangel Duel Baroque Fugue in C# minor: C#m -> A -> F#m -> G#7)
constexpr int8_t kStellarBattleBassMidi[64] = {
    37,  0, 49,  0, 40,  0, 44,  0, 37,  0, 49,  0, 44,  0, 40, 39,
    33,  0, 45,  0, 37,  0, 40,  0, 33,  0, 45,  0, 40,  0, 37, 35,
    42,  0, 54,  0, 45,  0, 49,  0, 42,  0, 54,  0, 49,  0, 45, 44,
    32,  0, 44,  0, 36,  0, 39,  0, 32,  0, 44,  0, 39,  0, 36, 39
};
constexpr int8_t kStellarBattleChoirMidi[4][3] = {
    {61, 64, 68},  // C#m (C#4, E4, G#4)
    {61, 64, 69},  // A   (C#4, E4, A4)
    {61, 66, 69},  // F#m (C#4, F#4, A4)
    {63, 68, 72}   // G#7 (D#4, G#4, B#4/C5)
};
constexpr int8_t kStellarBattleHarpMidi[4][8] = {
    {73, 76, 80, 85, 80, 76, 80, 85},  // C#m Baroque ostinato
    {69, 73, 76, 81, 76, 73, 76, 81},  // A   Baroque ostinato
    {78, 81, 85, 90, 85, 81, 85, 90},  // F#m Baroque ostinato
    {80, 84, 87, 92, 87, 84, 80, 87}   // G#7 harmonic minor tension
};
constexpr int8_t kStellarBattleOrganMidi[64] = {
    80,  0, 85, 83, 80,  0, 76, 78, 80,  0, 73, 76, 80,  0, 85,  0,
    81,  0, 85, 83, 81,  0, 76, 78, 80,  0, 81,  0, 85,  0, 88,  0,
    90,  0, 88, 85, 81,  0, 85, 88, 90,  0, 85, 81, 78,  0, 81, 85,
    87,  0, 84, 80, 87,  0, 92,  0, 90,  0, 87, 84, 80, 84, 87,  0
};

// Mode 2 (162 BPM Heaven's Blessing FEVER — Radiant E-Major Baroque-Trance Organ Anthem)
constexpr int8_t kStellarBonusOrganMidi[64] = {
    80,  0, 83,  0, 88,  0, 87,  0, 83,  0, 80,  0, 78,  0, 80, 83,
    85,  0, 88,  0, 92,  0, 90,  0, 88,  0, 85,  0, 83,  0, 80,  0,
    81,  0, 83,  0, 85,  0, 88,  0, 90,  0, 88,  0, 85,  0, 83,  0,
    83,  0, 88,  0, 90,  0, 88,  0, 87,  0, 83,  0, 80,  0, 78,  0
};

// Mode 3 (168 BPM STELLAR INFINITY 88% RUSH — High-Altitude Euphoric Cathedral Trance!)
constexpr int8_t kStellarRushOrganMidi[64] = {
    88,  0, 87, 88, 92,  0, 95,  0, 95,  0, 92,  0, 90,  0, 88, 90,
    92,  0, 90, 88, 85,  0, 88, 92, 95,  0, 92,  0, 90,  0, 88,  0,
    93,  0, 92, 90, 88,  0, 90, 92, 93,  0, 95,  0, 97,  0, 95,  0,
    95,  0, 93, 92, 90,  0, 88, 90, 92,  0, 95,  0, 99,  0, 95,  0
};

// Golden Harp upward glissando frequencies in E-Major9 for Theme 9 Celestial SFX
constexpr float kStellarHarpGliss8Hz[8] = {
    659.255f,   // E5
    739.989f,   // F#5
    830.609f,   // G#5
    987.767f,   // B5
    1318.510f,  // E6
    1479.978f,  // F#6
    1661.219f,  // G#6
    1975.533f   // B6
};
constexpr float kStellarHarpGliss9Hz[9] = {
    329.628f,   // E4
    415.305f,   // G#4
    493.883f,   // B4
    659.255f,   // E5
    739.989f,   // F#5
    830.609f,   // G#5
    987.767f,   // B5
    1318.510f,  // E6
    1975.533f   // B6
};

// ============================================================================
// Theme 10: RAIJIN_GOD (雷神EDM / Thunderbolt Electro-Taiko & Hyper-EDM!)
// ============================================================================
// Tempo: 142 BPM (Mode 0 Storm Gathering Dark Electro-Taiko in D Minor) /
//        156 BPM (Mode 1 High-Voltage Thunder Duel in D Phrygian) /
//        170 BPM (Mode 2 Zeus Raijin FEVER Electro-Metal in D Minor / F Major) /
//        178 BPM (Mode 3 THUNDERBOLT GOD 84.5% LT RUSH Hyper-EDM!)

// Mode 0 (142 BPM Storm Gathering Dark Electro-Taiko in D Minor: Dm -> Bb -> Gm -> A7)
constexpr int8_t kRaijinIdleBassMidi[4] = {38, 34, 43, 33};  // D2, Bb1, G2, A1
constexpr int8_t kRaijinIdleChordMidi[4][3] = {
    {62, 65, 69},  // Dm (D4, F4, A4)
    {58, 62, 65},  // Bb (Bb3, D4, F4)
    {62, 67, 70},  // Gm (D4, G4, Bb4)
    {61, 64, 69}   // A7 (C#4, E4, A4)
};
constexpr int8_t kRaijinIdleArpMidi[4][4] = {
    {74, 77, 81, 86},  // Dm
    {70, 74, 77, 82},  // Bb
    {74, 79, 82, 86},  // Gm
    {73, 76, 81, 85}   // A7
};
constexpr int8_t kRaijinIdleLeadMidi[64] = {
    74,  0,  0,  0, 77,  0,  0,  0, 81,  0,  0, 79, 77,  0, 76,  0,
    74,  0,  0,  0, 70,  0,  0,  0, 74,  0,  0, 77, 74,  0,  0,  0,
    79,  0,  0,  0, 77,  0,  0,  0, 74,  0,  0, 70, 74,  0, 77,  0,
    76,  0,  0,  0, 81,  0,  0,  0, 85,  0,  0, 81, 79,  0, 76,  0
};

// Mode 1 (156 BPM High-Voltage Thunder Duel in D Phrygian: Dm -> Eb -> F -> Eb / A7)
constexpr int8_t kRaijinBattleBassMidi[8] = {38, 38, 39, 39, 41, 41, 39, 33};  // D2, Eb2, F2, Eb2->A1
constexpr int8_t kRaijinBattleChordMidi[8][3] = {
    {62, 65, 69},  // Dm
    {62, 65, 69},  // Dm
    {63, 67, 70},  // Eb (Phrygian bII!)
    {63, 67, 70},  // Eb
    {65, 69, 72},  // F
    {65, 69, 72},  // F
    {63, 67, 70},  // Eb
    {61, 64, 69}   // A7 (Phrygian dominant turn)
};
constexpr int8_t kRaijinBattleArpMidi[8][4] = {
    {74, 77, 81, 86},  // Dm
    {74, 75, 81, 86},  // Dm(b9) spark
    {75, 79, 82, 87},  // Eb
    {75, 79, 82, 87},  // Eb
    {77, 81, 84, 89},  // F
    {77, 81, 84, 89},  // F
    {75, 79, 82, 87},  // Eb
    {73, 76, 81, 85}   // A7
};
constexpr int8_t kRaijinBattleLeadMidi[64] = {
    74,  0, 75,  0, 74,  0, 81,  0, 82,  0, 81,  0, 79,  0, 77, 75,
    75,  0, 79,  0, 82,  0, 87,  0, 86,  0, 82,  0, 79,  0, 75,  0,
    77,  0, 81,  0, 84,  0, 89,  0, 88,  0, 84,  0, 81,  0, 77, 81,
    87,  0, 86,  0, 82,  0, 79,  0, 81,  0, 85,  0, 88,  0, 85, 81
};

// Mode 2 (170 BPM Zeus Raijin FEVER Electro-Metal in D Minor / F Major: Dm -> Bb -> F -> C/A7)
constexpr int8_t kRaijinBonusBassMidi[8] = {38, 38, 34, 34, 41, 41, 36, 33};  // D2, Bb1, F2, C2->A1
constexpr int8_t kRaijinBonusChordMidi[8][3] = {
    {62, 65, 69},  // Dm
    {62, 65, 69},  // Dm
    {58, 62, 65},  // Bb
    {58, 62, 65},  // Bb
    {65, 69, 72},  // F Major stadium lift!
    {65, 69, 72},  // F Major
    {60, 64, 67},  // C
    {61, 64, 69}   // A7
};
constexpr int8_t kRaijinBonusArpMidi[8][4] = {
    {74, 77, 81, 86},  // Dm
    {77, 81, 86, 89},  // Dm high
    {70, 74, 77, 82},  // Bb
    {74, 77, 82, 86},  // Bb high
    {77, 81, 84, 89},  // F
    {81, 84, 89, 93},  // F high
    {72, 76, 79, 84},  // C
    {73, 76, 81, 85}   // A7
};
constexpr int8_t kRaijinBonusLeadMidi[64] = {
    81,  0, 86,  0, 89,  0, 89,  0, 88,  0, 86,  0, 84,  0, 81, 84,
    82,  0, 86,  0, 89,  0, 94,  0, 93,  0, 89,  0, 86,  0, 82,  0,
    84,  0, 89,  0, 93,  0, 93,  0, 91,  0, 89,  0, 84,  0, 89, 91,
    91,  0, 88,  0, 84,  0, 88,  0, 93,  0, 91,  0, 88,  0, 85,  0
};

// Mode 3 (178 BPM THUNDERBOLT GOD 84.5% LT RUSH Hyper-EDM: Dm -> Bb -> F -> C)
constexpr int8_t kRaijinRushBassMidi[8] = {38, 38, 34, 34, 41, 41, 36, 36};  // D2, Bb1, F2, C2
constexpr int8_t kRaijinRushChordMidi[8][3] = {
    {62, 65, 69},  // Dm
    {65, 69, 74},  // Dm upper
    {58, 62, 65},  // Bb
    {62, 65, 70},  // Bb upper
    {65, 69, 72},  // F
    {69, 72, 77},  // F upper
    {60, 64, 67},  // C
    {64, 67, 72}   // C upper
};
constexpr int8_t kRaijinRushArpMidi[8][4] = {
    {74, 77, 81, 86},  // Dm
    {77, 81, 86, 89},  // Dm high
    {70, 74, 77, 82},  // Bb
    {74, 77, 82, 86},  // Bb high
    {77, 81, 84, 89},  // F
    {81, 84, 89, 93},  // F high
    {72, 76, 79, 84},  // C
    {76, 79, 84, 88}   // C high
};
constexpr int8_t kRaijinRushLeadMidi[64] = {
    86,  0, 89, 86, 93,  0, 91,  0, 89,  0, 86, 84, 86,  0, 89,  0,
    89,  0, 94, 89, 93,  0, 89,  0, 86,  0, 89, 93, 94,  0, 93,  0,
    93,  0, 89, 93, 96,  0, 96,  0, 93,  0, 91, 89, 93,  0, 96,  0,
    91,  0, 88, 91, 96,  0, 95,  0, 93,  0, 91, 88, 91,  0, 96,  0
};

// Electric lightning arpeggio frequencies (D-minor -> F-major ascent) for Theme 10 SFX
constexpr float kRaijinLightningArp6Hz[6] = {
    587.330f,   // D5
    698.456f,   // F5
    880.000f,   // A5
    1046.502f,  // C6
    1174.659f,  // D6
    1396.913f   // F6
};
constexpr float kRaijinLightningArp7Hz[7] = {
    587.330f,   // D5
    698.456f,   // F5
    880.000f,   // A5
    1046.502f,  // C6
    1174.659f,  // D6
    1396.913f,  // F6
    1760.000f   // A6
};

// ============================================================================
// Theme 11: DRAGON_PHOENIX (龍凰交響 / Imperial Dragon & Phoenix Symphonic-Metal Grand Finale!)
// ============================================================================
// Tempo: 144 BPM (Mode 0 Imperial Jade Palace Koto & Erhu Meditation in E Minor Pentatonic) /
//        158 BPM (Mode 1 Dragon vs Phoenix Duel in E Harmonic Minor) /
//        172 BPM (Mode 2 Millennium Imperial FEVER Symphonic Brass-Metal in E Minor / G Major) /
//        182 BPM (Mode 3 DRAGON PHOENIX 90% LT RUSH Grand Finale Symphony!)

// Mode 0 (144 BPM Imperial Jade Palace Koto & Erhu Meditation in E Minor Pentatonic: Em -> D5 -> G -> A/B)
constexpr int8_t kDragonIdleBassMidi[8] = {40, 40, 38, 38, 43, 43, 45, 35};  // E2, D2, G2, A2->B1
constexpr int8_t kDragonIdleChordMidi[8][3] = {
    {64, 67, 71},  // Em  (E4, G4, B4)
    {64, 71, 74},  // Em7 (E4, B4, D5)
    {62, 69, 74},  // D5  (D4, A4, D5)
    {62, 67, 69},  // Dsus4 (D4, G4, A4)
    {67, 71, 74},  // G   (G4, B4, D5)
    {67, 71, 76},  // G6  (G4, B4, E5)
    {69, 71, 76},  // Asus2 (A4, B4, E5)
    {59, 62, 69}   // Bm7 (B3, D4, A4)
};
constexpr int8_t kDragonIdleKotoMidi[4][8] = {
    {64, 67, 71, 74, 76, 74, 71, 67},  // Em pentatonic jade wave
    {62, 67, 69, 71, 74, 71, 69, 67},  // D5 pentatonic jade wave
    {67, 71, 74, 76, 79, 76, 74, 71},  // G  pentatonic jade wave
    {69, 71, 74, 76, 79, 76, 74, 71}   // A/B pentatonic cadence
};
constexpr int8_t kDragonIdleErhuMidi[64] = {
    76,  0,  0,  0, 79,  0,  0,  0, 83,  0,  0, 81, 79,  0, 76,  0,
    74,  0,  0,  0, 76,  0,  0,  0, 81,  0,  0, 79, 76,  0, 74,  0,
    79,  0,  0,  0, 83,  0,  0,  0, 86,  0,  0, 83, 81,  0, 79,  0,
    81,  0,  0,  0, 83,  0,  0,  0, 86,  0,  0, 83, 79,  0, 76,  0
};

// Mode 1 (158 BPM Dragon vs Phoenix Duel in E Harmonic Minor: Em -> C -> Am -> B7)
constexpr int8_t kDragonBattleBassMidi[8] = {40, 40, 36, 36, 45, 45, 35, 35};  // E2, C2, A2, B1
constexpr int8_t kDragonBattleChordMidi[8][3] = {
    {64, 67, 71},  // Em (E4, G4, B4)
    {67, 71, 76},  // Em upper
    {60, 64, 67},  // C  (C4, E4, G4)
    {64, 67, 72},  // C upper
    {57, 60, 64},  // Am (A3, C4, E4)
    {60, 64, 69},  // Am upper
    {59, 63, 66},  // B7 (B3, D#4, F#4 — Harmonic Minor V!)
    {63, 66, 71}   // B7 upper
};
constexpr int8_t kDragonBattleKotoMidi[8][4] = {
    {76, 79, 83, 88},  // Em
    {76, 78, 83, 88},  // Em(add9)
    {72, 76, 79, 84},  // C
    {76, 79, 84, 88},  // C upper
    {69, 72, 76, 81},  // Am
    {72, 76, 81, 84},  // Am upper
    {71, 75, 78, 83},  // B7 (D#5 harmonic minor!)
    {75, 78, 83, 87}   // B7 climb (D#6!)
};
constexpr int8_t kDragonBattleErhuMidi[64] = {
    76,  0, 78,  0, 79,  0, 83,  0, 84,  0, 83,  0, 79,  0, 78, 76,
    84,  0, 83,  0, 79,  0, 76,  0, 79,  0, 84,  0, 88,  0, 84,  0,
    81,  0, 84,  0, 88,  0, 84,  0, 83,  0, 81,  0, 79,  0, 78,  0,
    83,  0, 87,  0, 90,  0, 87,  0, 83,  0, 87,  0, 91,  0, 87,  0
};

// Mode 2 (172 BPM Millennium Imperial FEVER Symphonic Brass-Metal in E Minor / G Major: Em -> C -> G -> D/B7)
constexpr int8_t kDragonBonusBassMidi[8] = {40, 40, 36, 36, 43, 43, 38, 35};  // E2, C2, G2, D2->B1
constexpr int8_t kDragonBonusChordMidi[8][3] = {
    {64, 67, 71},  // Em
    {67, 71, 76},  // Em upper
    {60, 64, 67},  // C
    {64, 67, 72},  // C upper
    {67, 71, 74},  // G Major imperial lift!
    {71, 74, 79},  // G Major radiant upper
    {62, 66, 69},  // D Major
    {59, 63, 66}   // B7 dramatic return
};
constexpr int8_t kDragonBonusKotoMidi[8][4] = {
    {76, 79, 83, 88},  // Em
    {79, 83, 88, 91},  // Em high
    {72, 76, 79, 84},  // C
    {76, 79, 84, 88},  // C high
    {79, 83, 86, 91},  // G
    {83, 86, 91, 95},  // G high
    {74, 78, 81, 86},  // D
    {75, 78, 83, 87}   // B7 turn
};
constexpr int8_t kDragonBonusErhuMidi[64] = {
    83,  0, 88,  0, 91,  0, 90,  0, 88,  0, 86,  0, 83,  0, 86, 88,
    84,  0, 88,  0, 91,  0, 96,  0, 95,  0, 91,  0, 88,  0, 84,  0,
    86,  0, 91,  0, 95,  0, 95,  0, 93,  0, 91,  0, 86,  0, 91, 93,
    90,  0, 93,  0, 90,  0, 86,  0, 87,  0, 90,  0, 95,  0, 90,  0
};

// Mode 3 (182 BPM DRAGON PHOENIX 90% LT RUSH Grand Finale Symphony: Em -> C -> G -> D)
constexpr int8_t kDragonRushBassMidi[8] = {40, 40, 36, 36, 43, 43, 38, 38};  // E2, C2, G2, D2
constexpr int8_t kDragonRushChordMidi[8][3] = {
    {64, 67, 71},  // Em
    {67, 71, 76},  // Em upper
    {60, 64, 67},  // C
    {64, 67, 72},  // C upper
    {67, 71, 74},  // G
    {71, 74, 79},  // G upper
    {62, 66, 69},  // D
    {66, 69, 74}   // D upper
};
constexpr int8_t kDragonRushKotoMidi[8][4] = {
    {76, 79, 83, 88},  // Em
    {79, 83, 88, 91},  // Em high
    {72, 76, 79, 84},  // C
    {76, 79, 84, 88},  // C high
    {79, 83, 86, 91},  // G
    {83, 86, 91, 95},  // G high
    {74, 78, 81, 86},  // D
    {78, 81, 86, 90}   // D high
};
constexpr int8_t kDragonRushErhuMidi[64] = {
    88,  0, 91, 88, 95,  0, 93,  0, 91,  0, 88, 86, 88,  0, 91,  0,
    91,  0, 96, 91, 95,  0, 91,  0, 88,  0, 91, 95, 96,  0, 95,  0,
    95,  0, 91, 95, 98,  0, 98,  0, 95,  0, 93, 91, 95,  0, 98,  0,
    93,  0, 90, 93, 98,  0, 97,  0, 95,  0, 93, 90, 93,  0, 98,  0
};

// Shimmering Phoenix crystal chime cascade (E-minor pentatonic -> G-major ascent) for Theme 11 SFX
constexpr float kDragonPhoenixChime8Hz[8] = {
    659.255f,   // E5
    783.991f,   // G5
    880.000f,   // A5
    987.767f,   // B5
    1174.659f,  // D6
    1318.510f,  // E6
    1567.982f,  // G6
    1975.533f   // B6
};
// Soaring 5-note pentatonic Koto/Erhu sweep for 12-voice Millennium Symphony Fanfare
constexpr float kDragonKotoSweep5Hz[5] = {
    659.255f,   // E5
    783.991f,   // G5
    880.000f,   // A5
    987.767f,   // B5
    1174.659f   // D6
};
// Soaring 7-note pentatonic Koto/Erhu sweep for Theme 11 GimmickCrash
constexpr float kDragonKotoSweep7Hz[7] = {
    659.255f,   // E5
    783.991f,   // G5
    880.000f,   // A5
    987.767f,   // B5
    1174.659f,  // D6
    1318.510f,  // E6
    1567.982f   // G6
};

// ============================================================================
// Theme 12: VALKYRIE_TRANCE (e 紅蓮・ヴァルキリー 00 — ヴァルキリー・トランス!)
// 168-190 BPM Euphoric Symphonic Eurobeat / Cyber-Trance
// ============================================================================
// Mode 0: 168 BPM Normal Orbital Trance (F#m -> D -> E -> C#m)
constexpr int8_t kValkyrieIdleBassMidi[8] = {42, 42, 38, 38, 40, 40, 37, 37};  // F#2, D2, E2, C#2
constexpr int8_t kValkyrieIdleChordMidi[8][3] = {
    {66, 69, 73},  // F#m (F#4, A4, C#5)
    {69, 73, 78},  // F#m upper
    {62, 66, 69},  // D Major uplift
    {66, 69, 74},  // D Major upper
    {64, 68, 71},  // E Major radiant
    {68, 71, 76},  // E Major upper
    {61, 64, 68},  // C#m orbital tension
    {64, 68, 73}   // C#m upper
};
constexpr int8_t kValkyrieIdleArpMidi[8][4] = {
    {73, 78, 81, 85},  // F#m
    {78, 81, 85, 88},  // F#m high
    {74, 78, 81, 86},  // D
    {78, 81, 86, 90},  // D high
    {76, 80, 83, 88},  // E
    {80, 83, 88, 92},  // E high
    {73, 76, 80, 85},  // C#m
    {76, 80, 85, 88}   // C#m high
};
constexpr int8_t kValkyrieIdleLeadMidi[64] = {
    81,  0,  0,  0, 85,  0,  0,  0, 88,  0,  0, 85, 81,  0, 83,  0,
    86,  0,  0,  0, 85,  0,  0,  0, 81,  0,  0, 78, 81,  0,  0,  0,
    83,  0,  0,  0, 88,  0,  0,  0, 92,  0,  0, 88, 83,  0, 80,  0,
    85,  0,  0,  0, 83,  0,  0,  0, 80,  0,  0, 76, 80,  0, 83,  0
};

// Mode 1: 176 BPM Reach Rising Super-Saw Arp (F#m -> D -> Bm -> C#7 -> Euphoric Lift!)
constexpr int8_t kValkyrieBattleBassMidi[8] = {42, 42, 38, 38, 35, 35, 37, 37};  // F#2, D2, B1, C#2
constexpr int8_t kValkyrieBattleChordMidi[8][3] = {
    {66, 69, 73},  // F#m
    {69, 73, 78},  // F#m high
    {62, 66, 69},  // D Major
    {66, 69, 74},  // D Major high
    {59, 62, 66},  // Bm
    {62, 66, 71},  // Bm high
    {61, 65, 68},  // C#7 (E#/F4 harmonic minor tension!)
    {65, 68, 73}   // C#7 climax lift
};
constexpr int8_t kValkyrieBattleArpMidi[8][4] = {
    {66, 69, 73, 78},  // F#m rising
    {73, 78, 81, 85},  // F#m soaring
    {69, 74, 78, 81},  // D rising
    {74, 78, 81, 86},  // D soaring
    {71, 74, 78, 83},  // Bm rising
    {74, 78, 83, 86},  // Bm soaring
    {73, 77, 80, 85},  // C#7 rising
    {77, 80, 85, 89}   // C#7 hyper-lift
};
constexpr int8_t kValkyrieBattleLeadMidi[64] = {
    85,  0, 81,  0, 78,  0, 81,  0, 85,  0, 88,  0, 85,  0, 81,  0,
    86,  0, 81,  0, 78,  0, 81,  0, 86,  0, 90,  0, 88,  0, 86,  0,
    83,  0, 86,  0, 90,  0, 86,  0, 83,  0, 86,  0, 90,  0, 93,  0,
    89,  0, 85,  0, 80,  0, 85,  0, 89,  0, 92,  0, 97,  0, 92,  0
};

// Mode 2: 184 BPM BONUS Euphoric Trance Drop (D -> E -> F#m -> A/E minor-to-major uplifting drop!)
constexpr int8_t kValkyrieBonusBassMidi[8] = {38, 38, 40, 40, 42, 42, 45, 40};  // D2, E2, F#2, A2->E2
constexpr int8_t kValkyrieBonusChordMidi[8][3] = {
    {62, 66, 69},  // D Major
    {66, 69, 74},  // D Major bright
    {64, 68, 71},  // E Major
    {68, 71, 76},  // E Major bright
    {66, 69, 73},  // F#m heroic
    {69, 73, 78},  // F#m soaring
    {69, 73, 76},  // A Major euphoric resolve!
    {68, 71, 76}   // E/G# uplifting turnaround
};
constexpr int8_t kValkyrieBonusArpMidi[8][4] = {
    {74, 78, 81, 86},  // D
    {78, 81, 86, 90},  // D high
    {76, 80, 83, 88},  // E
    {80, 83, 88, 92},  // E high
    {78, 81, 85, 90},  // F#m
    {81, 85, 90, 93},  // F#m high
    {81, 85, 88, 93},  // A Major
    {80, 83, 88, 92}   // E lift
};
constexpr int8_t kValkyrieBonusLeadMidi[64] = {
    86,  0, 85,  0, 81,  0, 86,  0, 90,  0, 88,  0, 86,  0, 85, 86,
    88,  0, 83,  0, 80,  0, 83,  0, 88,  0, 92,  0, 90,  0, 88,  0,
    90,  0, 88,  0, 85,  0, 81,  0, 85,  0, 88,  0, 90,  0, 93,  0,
    93,  0, 92,  0, 88,  0, 93,  0, 92,  0, 90,  0, 88,  0, 85,  0
};

// Mode 3: 190 BPM RUSH Hyper-Valkyrie Eurobeat (F#m -> D -> A -> E blazing overdrive!)
constexpr int8_t kValkyrieRushBassMidi[8] = {42, 42, 38, 38, 45, 45, 40, 40};  // F#2, D2, A2, E2
constexpr int8_t kValkyrieRushChordMidi[8][3] = {
    {66, 69, 73},  // F#m
    {69, 73, 78},  // F#m bright
    {62, 66, 69},  // D Major
    {66, 69, 74},  // D Major bright
    {69, 73, 76},  // A Major ecstatic!
    {73, 76, 81},  // A Major soaring!
    {64, 68, 71},  // E Major
    {68, 71, 76}   // E Major lift
};
constexpr int8_t kValkyrieRushArpMidi[8][4] = {
    {78, 81, 85, 90},  // F#m
    {81, 85, 90, 93},  // F#m hyper
    {74, 78, 81, 86},  // D
    {78, 81, 86, 90},  // D hyper
    {81, 85, 88, 93},  // A Major
    {85, 88, 93, 97},  // A Major hyper
    {76, 80, 83, 88},  // E
    {80, 83, 88, 92}   // E hyper
};
constexpr int8_t kValkyrieRushLeadMidi[64] = {
    90,  0, 88, 85, 90,  0, 93,  0, 93,  0, 90,  0, 88,  0, 85, 88,
    86,  0, 85, 81, 86,  0, 90,  0, 93,  0, 90,  0, 88,  0, 86,  0,
    93,  0, 92, 88, 93,  0, 97,  0, 97,  0, 95,  0, 93,  0, 92,  0,
    92,  0, 90, 88, 92,  0, 95,  0, 97,  0, 95,  0, 92,  0, 97,  0
};

// Theme 12 (VALKYRIE_TRANCE) plasma-wing / laser-trance SFX frequency tables
constexpr float kValkyrieIgnitionChime6Hz[6] = {
    880.000f,   // A5
    1108.731f,  // C#6
    1318.510f,  // E6
    1479.978f,  // F#6
    1760.000f,  // A6
    2217.461f   // C#7
};
constexpr float kValkyrieFanfareArp5Hz[5] = {
    739.989f,   // F#5
    880.000f,   // A5
    987.767f,   // B5
    1108.731f,  // C#6
    1318.510f   // E6
};
constexpr float kValkyriePlasmaArp7Hz[7] = {
    739.989f,   // F#5
    880.000f,   // A5
    987.767f,   // B5
    1108.731f,  // C#6
    1318.510f,  // E6
    1479.978f,  // F#6
    1760.000f   // A6
};
constexpr float kValkyrieRainbowArp7Hz[7] = {
    880.000f,   // A5
    1108.731f,  // C#6
    1318.510f,  // E6
    1479.978f,  // F#6
    1760.000f,  // A6
    2217.461f,  // C#7
    2637.020f   // E7
};

// ============================================================================
// Theme 13: PHARAOH_SWING (P 羽根モノ・ロイヤルファラオ 16R — ファラオ楽団!)
// 132-172 BPM Exotic Egyptian Hijaz (D Eb F# G A Bb C) Big-Band Swing & Oud Jazz
// ============================================================================
// Mode 0: 132 BPM Royal Temple Lounge Swing (D Hijaz -> EbMaj7 -> Gm7 -> Eb/D7b9)
constexpr int8_t kPharaohIdleWalkBass[16] = {
    38, 42, 45, 43,  // Bar 0 (D Hijaz): D2 -> F#2 -> A2 -> G2
    39, 43, 46, 45,  // Bar 1 (EbMaj7):  Eb2 -> G2 -> Bb2 -> A2
    43, 46, 50, 48,  // Bar 2 (Gm7):     G2 -> Bb2 -> D3 -> C3
    39, 43, 42, 39   // Bar 3 (Eb/D7b9): Eb2 -> G2 -> F#2 -> Eb2 (Hijaz half-step approach to D2!)
};
constexpr int8_t kPharaohIdleChordMidi[4][3] = {
    {62, 66, 69},  // D Hijaz (D4, F#4, A4)
    {63, 67, 70},  // EbMaj7  (Eb4, G4, Bb4)
    {62, 67, 70},  // Gm7     (D4, G4, Bb4)
    {63, 66, 72}   // D7b9    (Eb4, F#4, C5)
};
constexpr int8_t kPharaohIdleOudMidi[64] = {
    // Bar 0 (D Hijaz): Hypnotic Cairo lounge oud motif with Eb <-> F# augmented-2nd leap!
    74,  0, 75,  0, 78,  0, 81,  0, 79,  0, 78,  0, 75,  0, 74,  0,
    // Bar 1 (EbMaj7): Exotic Neapolitan rise
    75,  0, 79,  0, 82,  0, 86,  0, 84,  0, 82,  0, 79,  0, 75,  0,
    // Bar 2 (Gm7): Sultry temple courtyard phrase
    79,  0, 82,  0, 86,  0, 82,  0, 81,  0, 79,  0, 78,  0, 79,  0,
    // Bar 3 (Eb/D7b9): Hijaz turnaround back to D5
    75,  0, 78,  0, 81,  0, 78,  0, 75,  0, 74,  0, 72,  0, 75,  0
};
constexpr int8_t kPharaohIdleHornMidi[64] = {
    78,  0,  0,  0,  0,  0, 81,  0,  0,  0,  0,  0,  0,  0, 75,  0,
     0,  0, 79,  0,  0,  0,  0,  0,  0,  0, 82,  0, 79,  0,  0,  0,
    79,  0,  0,  0,  0,  0, 82,  0,  0,  0, 81,  0, 78,  0,  0,  0,
    84,  0,  0,  0,  0,  0, 81,  0,  0,  0, 78,  0,  0,  0, 75,  0
};
constexpr int8_t kPharaohIdleHornHarmMidi[64] = {
    74,  0,  0,  0,  0,  0, 74,  0,  0,  0,  0,  0,  0,  0, 70,  0,
     0,  0, 75,  0,  0,  0,  0,  0,  0,  0, 75,  0, 74,  0,  0,  0,
    74,  0,  0,  0,  0,  0, 74,  0,  0,  0, 74,  0, 72,  0,  0,  0,
    78,  0,  0,  0,  0,  0, 75,  0,  0,  0, 72,  0,  0,  0, 70,  0
};

// Mode 1: 146 BPM Kruun Suspense Swing (Rising chromatic Hijaz brass stabs + rimshot/darbuka + oud tremolo!)
constexpr int8_t kPharaohBattleWalkBass[16] = {
    38, 39, 42, 45,  // Bar 0: D2 -> Eb2 -> F#2 -> A2
    39, 43, 46, 48,  // Bar 1: Eb2 -> G2 -> Bb2 -> C3
    43, 45, 46, 49,  // Bar 2: G2 -> A2 -> Bb2 -> C#3 (rising chromatic Kruun tension!)
    50, 48, 46, 39   // Bar 3: D3 -> C3 -> Bb2 -> Eb2 (dramatic drop to D2!)
};
constexpr int8_t kPharaohBattleChordMidi[4][3] = {
    {62, 66, 69},  // D Hijaz
    {63, 67, 70},  // Eb Major
    {62, 67, 70},  // Gm7
    {63, 66, 72}   // D7b9 suspense peak
};
constexpr int8_t kPharaohBattleOudTremMidi[64] = {
    // Relentless 16th-note Egyptian oud tremolo climbing Hijaz intervals!
    74, 74, 75, 75, 78, 78, 75, 74, 78, 78, 79, 79, 81, 81, 78, 75,
    75, 75, 79, 79, 82, 82, 79, 75, 82, 82, 84, 84, 82, 82, 79, 78,
    79, 79, 81, 81, 82, 82, 81, 79, 82, 82, 84, 84, 86, 86, 82, 79,
    84, 84, 86, 86, 87, 87, 90, 90, 87, 87, 86, 86, 84, 82, 81, 78
};
constexpr int8_t kPharaohBattleHornMidi[64] = {
    // Rising chromatic Hijaz brass stabs across 4 bars (D5 -> Eb5 -> F#5 -> G5 -> Ab5 -> A5 -> Bb5 -> B5 -> C6 -> C#6 -> D6 -> Eb6 -> F#6!)
    74,  0,  0,  0,  0,  0, 75,  0,  0,  0,  0,  0, 78,  0,  0,  0,
    79,  0,  0,  0,  0,  0, 80,  0,  0,  0,  0,  0, 81,  0,  0,  0,
    82,  0,  0,  0,  0,  0, 83,  0,  0,  0,  0,  0, 84,  0,  0,  0,
    85,  0,  0,  0, 86,  0,  0,  0, 87,  0,  0,  0, 90,  0, 87,  0
};
constexpr int8_t kPharaohBattleHornHarmMidi[64] = {
    69,  0,  0,  0,  0,  0, 70,  0,  0,  0,  0,  0, 72,  0,  0,  0,
    74,  0,  0,  0,  0,  0, 75,  0,  0,  0,  0,  0, 75,  0,  0,  0,
    75,  0,  0,  0,  0,  0, 78,  0,  0,  0,  0,  0, 78,  0,  0,  0,
    79,  0,  0,  0, 81,  0,  0,  0, 82,  0,  0,  0, 84,  0, 81,  0
};

// Mode 2: 160 BPM 16R Pharaoh Big-Band BONUS (Swinging brass horn melody + walking bass + swing ride + oud counter-arp!)
constexpr int8_t kPharaohBonusWalkBass[16] = {
    38, 42, 45, 44,  // Bar 0 (D):   D2 -> F#2 -> A2 -> Ab2 (chromatic jazz walk to Eb/G)
    39, 43, 46, 42,  // Bar 1 (Eb):  Eb2 -> G2 -> Bb2 -> F#2 (chromatic approach to G2)
    43, 46, 50, 48,  // Bar 2 (Gm):  G2 -> Bb2 -> D3 -> C3
    39, 43, 45, 39   // Bar 3 (Eb/D):Eb2 -> G2 -> A2 -> Eb2 (classic Hijaz turnaround to D2!)
};
constexpr int8_t kPharaohBonusChordMidi[4][3] = {
    {62, 66, 69},  // D Hijaz
    {63, 67, 70},  // EbMaj7
    {62, 67, 70},  // Gm7
    {63, 66, 72}   // D7b9 shout
};
constexpr int8_t kPharaohBonusOudArpMidi[4][4] = {
    {74, 75, 78, 81},  // D Hijaz counter-arpeggio (D5, Eb5, F#5, A5)
    {75, 79, 82, 86},  // EbMaj7 counter-arpeggio  (Eb5, G5, Bb5, D6)
    {79, 82, 86, 84},  // Gm7 counter-arpeggio     (G5, Bb5, D6, C6)
    {75, 78, 81, 84}   // D7b9 counter-arpeggio    (Eb5, F#5, A5, C6)
};
constexpr int8_t kPharaohBonusHornMidi[64] = {
    // Bar 0 (D): Swaggering 16R Royal Pharaoh Big-Band Brass Swing Hook!
    74,  0, 78,  0, 81,  0, 82,  0, 81,  0, 78,  0, 75,  0, 78,  0,
    // Bar 1 (Eb): Exotic Neapolitan big-band horn answer!
    79,  0, 82,  0, 86,  0, 84,  0, 82,  0, 79,  0, 75,  0, 79,  0,
    // Bar 2 (Gm): Swinging Cairo ballroom brass riff!
    82,  0, 81,  0, 79,  0, 82,  0, 86,  0, 84,  0, 82,  0, 79,  0,
    // Bar 3 (Eb -> D7b9): Triumphant Hijaz big-band turnaround!
    84,  0, 82,  0, 81,  0, 78,  0, 75,  0, 78,  0, 81,  0, 86,  0
};
constexpr int8_t kPharaohBonusHornHarmMidi[64] = {
    69,  0, 74,  0, 74,  0, 75,  0, 74,  0, 72,  0, 70,  0, 74,  0,
    75,  0, 79,  0, 79,  0, 79,  0, 75,  0, 74,  0, 70,  0, 74,  0,
    74,  0, 74,  0, 74,  0, 79,  0, 79,  0, 79,  0, 74,  0, 74,  0,
    78,  0, 75,  0, 75,  0, 72,  0, 70,  0, 72,  0, 75,  0, 78,  0
};

// Mode 3: 172 BPM Royal Treasure RUSH Encore (Blazing double-time Egyptian big-band brass & oud showcase!)
constexpr int8_t kPharaohRushWalkBass[16] = {
    38, 42, 45, 48,  // Bar 0 (D):   D2 -> F#2 -> A2 -> C3
    39, 43, 46, 45,  // Bar 1 (Eb):  Eb2 -> G2 -> Bb2 -> A2
    43, 46, 50, 48,  // Bar 2 (Gm):  G2 -> Bb2 -> D3 -> C3
    39, 42, 45, 39   // Bar 3 (D7b9):Eb2 -> F#2 -> A2 -> Eb2
};
constexpr int8_t kPharaohRushChordMidi[4][3] = {
    {66, 69, 74},  // D Hijaz high shout (F#4, A4, D5)
    {67, 70, 75},  // EbMaj7 high shout  (G4, Bb4, Eb5)
    {67, 70, 74},  // Gm7 high shout     (G4, Bb4, D5)
    {66, 72, 75}   // D7b9 climax shout  (F#4, C5, Eb5)
};
constexpr int8_t kPharaohRushHornMidi[64] = {
    // Bar 0 (D): High-altitude blazing Royal Treasure Encore shout chorus!
    86,  0, 87,  0, 90,  0, 93,  0, 93,  0, 90,  0, 87,  0, 86,  0,
    // Bar 1 (Eb): Soaring golden pyramid brass fanfare!
    87,  0, 91,  0, 94,  0, 91,  0, 87,  0, 86,  0, 84,  0, 87,  0,
    // Bar 2 (Gm): Double-time big-band brass fire!
    91,  0, 90,  0, 87,  0, 91,  0, 94,  0, 93,  0, 91,  0, 86,  0,
    // Bar 3 (D7b9): Virtuosic Pharaoh climax leap to D7(98) / A6(93)!
    90,  0, 87,  0, 86,  0, 90,  0, 93,  0, 91,  0, 90,  0, 93,  0
};
constexpr int8_t kPharaohRushHornHarmMidi[64] = {
    81,  0, 82,  0, 86,  0, 86,  0, 86,  0, 86,  0, 82,  0, 81,  0,
    82,  0, 86,  0, 87,  0, 86,  0, 82,  0, 81,  0, 79,  0, 82,  0,
    86,  0, 84,  0, 82,  0, 86,  0, 86,  0, 86,  0, 86,  0, 81,  0,
    84,  0, 82,  0, 81,  0, 84,  0, 86,  0, 86,  0, 84,  0, 86,  0
};
constexpr int8_t kPharaohRushOudMidi[64] = {
    // Blazing 16th-note virtuosic D Hijaz oud showcase runs!
    74, 75, 78, 79, 81, 82, 84, 86, 87, 86, 84, 82, 81, 79, 78, 75,
    75, 79, 82, 84, 86, 87, 86, 84, 82, 79, 82, 86, 87, 86, 82, 79,
    79, 82, 86, 87, 90, 87, 86, 82, 79, 81, 82, 84, 86, 84, 82, 79,
    75, 78, 81, 84, 86, 87, 90, 93, 90, 87, 86, 84, 81, 78, 75, 74
};

// Theme 13 (PHARAOH_SWING) Egyptian Hijaz oud & golden gong SFX frequency tables
constexpr float kPharaohOudGliss6Hz[6] = {
    587.330f,   // D5
    622.254f,   // Eb5
    739.989f,   // F#5
    783.991f,   // G5
    880.000f,   // A5
    1174.659f   // D6
};
constexpr float kPharaohOudSweep5Hz[5] = {
    587.330f,   // D5
    622.254f,   // Eb5
    739.989f,   // F#5
    880.000f,   // A5
    1174.659f   // D6
};
constexpr float kPharaohOudGliss7Hz[7] = {
    587.330f,   // D5
    622.254f,   // Eb5
    739.989f,   // F#5
    783.991f,   // G5
    880.000f,   // A5
    932.328f,   // Bb5
    1174.659f   // D6
};
constexpr float kPharaohRainbowArp7Hz[7] = {
    587.330f,   // D5
    622.254f,   // Eb5
    739.989f,   // F#5
    880.000f,   // A5
    932.328f,   // Bb5
    1174.659f,  // D6
    1479.978f   // F#6
};

// ============================================================================
// Theme 14: PRISM_AURORA (e V-ZONE プリズム・オーロラ ∞ — 虹彩ユーロ!)
// 140-180 BPM Uplifting Hologram Prism Euro-Dance / Synth-Pop (F#m / A / D / E)
// ============================================================================
constexpr int8_t kPrismIdleBassMidi[8] = {42, 42, 45, 45, 38, 38, 40, 40};  // F#2, A2, D2, E2
constexpr int8_t kPrismIdleChordMidi[8][3] = {
    {66, 69, 73},  // F#m
    {69, 73, 76},  // A
    {69, 73, 76},  // A
    {69, 73, 76},  // A bright
    {62, 66, 69},  // D
    {66, 69, 74},  // D bright
    {64, 68, 71},  // E
    {68, 71, 76}   // E bright
};
constexpr int8_t kPrismIdleArpMidi[8][4] = {
    {78, 81, 85, 88},  // F#m7 prism sparkle
    {81, 85, 88, 93},  // A prism sparkle
    {76, 81, 85, 88},  // A/E
    {81, 85, 88, 93},  // A high
    {74, 78, 81, 86},  // D
    {78, 81, 86, 90},  // D high
    {76, 80, 83, 88},  // E
    {80, 83, 88, 92}   // E high
};
constexpr int8_t kPrismIdleLeadMidi[64] = {
    81,  0,  0,  0, 85,  0,  0,  0, 88,  0, 85,  0, 81,  0, 83,  0,
    85,  0,  0,  0, 88,  0,  0,  0, 93,  0, 90,  0, 88,  0, 85,  0,
    86,  0,  0,  0, 90,  0,  0,  0, 88,  0, 86,  0, 85,  0, 81,  0,
    83,  0,  0,  0, 88,  0,  0,  0, 92,  0, 88,  0, 85,  0, 83,  0
};

constexpr int8_t kPrismBattleBassMidi[8] = {42, 42, 38, 38, 40, 40, 37, 37};  // F#2, D2, E2, C#2
constexpr int8_t kPrismBattleChordMidi[8][3] = {
    {66, 69, 73},  // F#m
    {69, 73, 78},  // F#m high
    {62, 66, 69},  // D
    {66, 69, 74},  // D high
    {64, 68, 71},  // E
    {68, 71, 76},  // E high
    {61, 65, 68},  // C#7 tension
    {65, 68, 73}   // C#7 lift
};
constexpr int8_t kPrismBattleLeadMidi[64] = {
    85,  0, 81,  0, 85,  0, 88,  0, 90,  0, 88,  0, 85,  0, 81,  0,
    86,  0, 81,  0, 86,  0, 90,  0, 93,  0, 90,  0, 86,  0, 85,  0,
    88,  0, 83,  0, 88,  0, 92,  0, 95,  0, 92,  0, 88,  0, 83,  0,
    89,  0, 85,  0, 89,  0, 92,  0, 97,  0, 95,  0, 92,  0, 89,  0
};

constexpr int8_t kPrismBonusBassMidi[8] = {45, 45, 40, 40, 42, 42, 38, 40};  // A2, E2, F#2, D2->E2
constexpr int8_t kPrismBonusChordMidi[8][3] = {
    {69, 73, 76},  // A Major
    {73, 76, 81},  // A Major high
    {64, 68, 71},  // E Major
    {68, 71, 76},  // E Major high
    {66, 69, 73},  // F#m
    {69, 73, 78},  // F#m high
    {62, 66, 69},  // D Major
    {68, 71, 76}   // E/G# lift
};
constexpr int8_t kPrismBonusLeadMidi[64] = {
    88,  0, 85,  0, 81,  0, 85,  0, 88,  0, 93,  0, 90,  0, 88,  0,
    92,  0, 88,  0, 83,  0, 88,  0, 92,  0, 95,  0, 92,  0, 88,  0,
    90,  0, 88,  0, 85,  0, 81,  0, 85,  0, 88,  0, 90,  0, 93,  0,
    93,  0, 92,  0, 90,  0, 86,  0, 92,  0, 95,  0, 93,  0, 92,  0
};

constexpr int8_t kPrismRushBassMidi[8] = {42, 42, 45, 45, 38, 38, 40, 40};  // F#2, A2, D2, E2
constexpr int8_t kPrismRushLeadMidi[64] = {
    90,  0, 88, 85, 90,  0, 93,  0, 93,  0, 90,  0, 88,  0, 85, 88,
    93,  0, 90, 88, 93,  0, 97,  0, 97,  0, 95,  0, 93,  0, 90,  0,
    90,  0, 88, 86, 90,  0, 93,  0, 95,  0, 93,  0, 90,  0, 88,  0,
    92,  0, 90, 88, 92,  0, 95,  0, 97,  0, 95,  0, 92,  0, 97,  0
};

constexpr float kPrismBellChime6Hz[6] = {
    739.989f,   // F#5
    880.000f,   // A5
    1108.731f,  // C#6
    1174.659f,  // D6
    1318.510f,  // E6
    1760.000f   // A6
};
constexpr float kPrismFanfareArp5Hz[5] = {
    739.989f,   // F#5
    880.000f,   // A5
    1108.731f,  // C#6
    1318.510f,  // E6
    1760.000f   // A6
};
constexpr float kPrismRainbowArp7Hz[7] = {
    880.000f,   // A5
    1108.731f,  // C#6
    1174.659f,  // D6
    1318.510f,  // E6
    1479.978f,  // F#6
    1760.000f,  // A6
    2217.461f   // C#7
};

// ============================================================================
// Theme 15: ABYSSAL_TIDE (P 深淵海皇・アビスタイド Ω — 深海DnB!)
// 134-172 BPM Cinematic Deep-Sea Melodic DnB / Synth-Rock (C#m / A / E / B / G#m)
// ============================================================================
constexpr int8_t kAbyssalIdleBassMidi[8] = {37, 37, 33, 33, 40, 40, 35, 32};  // C#2, A1, E2, B1->G#1
constexpr int8_t kAbyssalIdleChordMidi[8][3] = {
    {61, 64, 68},  // C#m
    {64, 68, 73},  // C#m high
    {57, 61, 64},  // A
    {61, 64, 69},  // A high
    {64, 67, 71},  // Em
    {67, 71, 76},  // Em high
    {59, 63, 66},  // B
    {56, 59, 63}   // G#m
};
constexpr int8_t kAbyssalSonarArpMidi[8][4] = {
    {73, 76, 80, 85},  // C#m sonar
    {76, 80, 85, 88},  // C#m high
    {69, 73, 76, 81},  // A sonar
    {73, 76, 81, 85},  // A high
    {76, 79, 83, 88},  // Em sonar
    {79, 83, 88, 91},  // Em high
    {71, 75, 78, 83},  // B sonar
    {75, 78, 80, 87}   // G#m sonar
};
constexpr int8_t kAbyssalIdleLeadMidi[64] = {
    80,  0,  0,  0, 83,  0,  0,  0, 85,  0,  0, 83, 80,  0, 76,  0,
    81,  0,  0,  0, 85,  0,  0,  0, 88,  0,  0, 85, 81,  0, 76,  0,
    79,  0,  0,  0, 83,  0,  0,  0, 88,  0,  0, 83, 79,  0, 76,  0,
    78,  0,  0,  0, 83,  0,  0,  0, 87,  0,  0, 83, 80,  0, 75,  0
};

constexpr int8_t kAbyssalBattleBassMidi[8] = {37, 37, 40, 40, 33, 33, 32, 32};  // C#2, E2, A1, G#1
constexpr int8_t kAbyssalBattleLeadMidi[64] = {
    85,  0, 80,  0, 83,  0, 85,  0, 88,  0, 85,  0, 83,  0, 80,  0,
    83,  0, 79,  0, 83,  0, 88,  0, 91,  0, 88,  0, 83,  0, 79,  0,
    81,  0, 85,  0, 88,  0, 85,  0, 88,  0, 93,  0, 88,  0, 85,  0,
    87,  0, 83,  0, 80,  0, 83,  0, 87,  0, 92,  0, 95,  0, 87,  0
};

constexpr int8_t kAbyssalBonusBassMidi[8] = {37, 37, 33, 33, 40, 40, 35, 35};  // C#2, A1, E2, B1
constexpr int8_t kAbyssalBonusChordMidi[8][3] = {
    {61, 64, 68},  // C#m
    {64, 68, 73},  // C#m high
    {61, 64, 69},  // A
    {64, 69, 73},  // A high
    {64, 68, 71},  // E Major radiant lift!
    {68, 71, 76},  // E Major high
    {59, 63, 66},  // B Major
    {63, 66, 71}   // B Major high
};
constexpr int8_t kAbyssalBonusLeadMidi[64] = {
    85,  0, 88,  0, 92,  0, 90,  0, 88,  0, 85,  0, 83,  0, 85,  0,
    88,  0, 85,  0, 81,  0, 85,  0, 88,  0, 93,  0, 92,  0, 88,  0,
    88,  0, 92,  0, 95,  0, 95,  0, 92,  0, 88,  0, 87,  0, 88,  0,
    90,  0, 95,  0, 93,  0, 90,  0, 87,  0, 90,  0, 95,  0, 92,  0
};

constexpr int8_t kAbyssalRushBassMidi[8] = {37, 37, 33, 33, 40, 40, 35, 32};  // C#2, A1, E2, B1->G#1
constexpr int8_t kAbyssalRushLeadMidi[64] = {
    88,  0, 85, 88, 92,  0, 95,  0, 95,  0, 92,  0, 88,  0, 85, 88,
    93,  0, 88, 85, 93,  0, 97,  0, 97,  0, 95,  0, 93,  0, 88,  0,
    95,  0, 92, 88, 95,  0, 99,  0, 99,  0, 97,  0, 95,  0, 92,  0,
    95,  0, 93, 90, 95,  0, 99,  0, 99,  0, 95,  0, 92,  0, 97,  0
};

constexpr float kAbyssalSonar6Hz[6] = {
    554.365f,   // C#5
    659.255f,   // E5
    830.609f,   // G#5
    987.767f,   // B5
    1108.731f,  // C#6
    1318.510f   // E6
};
constexpr float kAbyssalFanfare5Hz[5] = {
    554.365f,   // C#5
    659.255f,   // E5
    830.609f,   // G#5
    987.767f,   // B5
    1318.510f   // E6
};
constexpr float kAbyssalRainbow7Hz[7] = {
    659.255f,   // E5
    830.609f,   // G#5
    987.767f,   // B5
    1108.731f,  // C#6
    1318.510f,  // E6
    1661.219f,  // G#6
    1975.533f   // B6
};

// ============================================================================
// Theme 16: SOLAR_HYMN (e V-ZONE 太陽皇・ソーラーエンペラー — 太陽聖歌!)
// 142-182 BPM Radiant Symphonic Solar-Trance / Taiko-Choir Brass (F Lydian: F -> G -> Am -> C)
// ============================================================================
constexpr int8_t kSolarIdleBassMidi[8] = {41, 41, 43, 43, 45, 45, 36, 43};  // F2, G2, A2, C2->G2
constexpr int8_t kSolarIdleChordMidi[8][3] = {
    {65, 69, 71},  // Fmaj7#11 (F4, A4, B4) — radiant Lydian!
    {69, 72, 76},  // Fmaj7 high (A4, C5, E5)
    {67, 71, 74},  // G Major (G4, B4, D5)
    {71, 74, 79},  // G Major high
    {69, 72, 76},  // Am (A4, C5, E5)
    {72, 76, 81},  // Am high
    {67, 72, 76},  // C/G (G4, C5, E5)
    {67, 71, 74}   // G Major lift
};
constexpr int8_t kSolarHarpArpMidi[8][4] = {
    {77, 81, 83, 84},  // F Lydian sparkle (F5, A5, B5, C6)
    {81, 83, 84, 88},  // F Lydian high (A5, B5, C6, E6)
    {79, 83, 86, 91},  // G Major harp (G5, B5, D6, G6)
    {83, 86, 88, 91},  // G6 harp
    {76, 81, 84, 88},  // Am harp (E5, A5, C6, E6)
    {81, 84, 88, 93},  // Am high
    {76, 79, 84, 88},  // C Major harp
    {79, 83, 86, 88}   // Gadd9 harp lift
};
constexpr int8_t kSolarIdleLeadMidi[64] = {
    77,  0,  0,  0, 81,  0,  0,  0, 83,  0, 84,  0, 81,  0, 79,  0,
    79,  0,  0,  0, 83,  0,  0,  0, 86,  0, 84,  0, 83,  0, 79,  0,
    81,  0,  0,  0, 84,  0,  0,  0, 88,  0, 86,  0, 84,  0, 81,  0,
    84,  0,  0,  0, 88,  0,  0,  0, 86,  0, 83,  0, 84,  0, 79,  0
};

constexpr int8_t kSolarBattleBassMidi[8] = {38, 38, 34, 34, 36, 36, 43, 40};  // D2, Bb1, C2, G2->E2
constexpr int8_t kSolarBattleChordMidi[8][3] = {
    {62, 65, 69},  // Dm (D4, F4, A4)
    {65, 69, 74},  // Dm high
    {65, 70, 74},  // Bb (F4, Bb4, D5)
    {70, 74, 77},  // Bb high
    {67, 72, 76},  // C (G4, C5, E5)
    {72, 76, 79},  // C high
    {67, 71, 74},  // G Lydian triumph lift (G4, B4, D5)
    {64, 67, 71}   // Em/G
};
constexpr int8_t kSolarBattleLeadMidi[64] = {
    81,  0, 77,  0, 81,  0, 86,  0, 84,  0, 81,  0, 77,  0, 79,  0,
    82,  0, 77,  0, 82,  0, 86,  0, 89,  0, 86,  0, 82,  0, 81,  0,
    84,  0, 79,  0, 84,  0, 88,  0, 91,  0, 88,  0, 84,  0, 83,  0,
    86,  0, 83,  0, 86,  0, 91,  0, 95,  0, 91,  0, 88,  0, 86,  0
};

constexpr int8_t kSolarBonusBassMidi[8] = {41, 41, 43, 43, 45, 45, 36, 43};  // F2, G2, A2, C2->G2
constexpr int8_t kSolarBonusLeadMidi[64] = {
    84,  0, 81,  0, 84,  0, 88,  0, 89,  0, 88,  0, 84,  0, 83,  0,
    86,  0, 83,  0, 86,  0, 91,  0, 91,  0, 88,  0, 86,  0, 83,  0,
    88,  0, 84,  0, 88,  0, 93,  0, 91,  0, 88,  0, 86,  0, 84,  0,
    88,  0, 91,  0, 95,  0, 91,  0, 88,  0, 86,  0, 83,  0, 84,  0
};

constexpr int8_t kSolarRushBassMidi[8] = {41, 41, 43, 43, 40, 45, 36, 43};  // F2, G2, E2->A2, C2->G2
constexpr int8_t kSolarRushLeadMidi[64] = {
    89,  0, 88, 84, 89,  0, 93,  0, 95,  0, 93,  0, 89,  0, 88, 89,
    91,  0, 88, 86, 91,  0, 95,  0, 95,  0, 91,  0, 88,  0, 86,  0,
    93,  0, 91, 88, 93,  0, 96,  0, 96,  0, 95,  0, 93,  0, 91,  0,
    95,  0, 93, 91, 95,  0, 98,  0, 96,  0, 95,  0, 91,  0, 96,  0
};

constexpr float kSolarHarp6Hz[6] = {
    698.456f,   // F5
    783.991f,   // G5
    880.000f,   // A5
    987.767f,   // B5 (Lydian #4!)
    1046.502f,  // C6
    1396.913f   // F6
};
constexpr float kSolarFanfare5Hz[5] = {
    698.456f,   // F5
    880.000f,   // A5
    987.767f,   // B5 (Lydian shimmer)
    1046.502f,  // C6
    1396.913f   // F6
};
constexpr float kSolarRainbow7Hz[7] = {
    698.456f,   // F5
    783.991f,   // G5
    880.000f,   // A5
    987.767f,   // B5
    1046.502f,  // C6
    1318.510f,  // E6
    1396.913f   // F6
};

// ============================================================================
// Theme 17: CYBER_KRUUN (V-ZONE サイバークルーン DX — 電脳ファンク!)
// 132-168 BPM Futuristic Neon Glitch-Funk Synthwave (G Dorian: Gm9 -> C13 -> Ebmaj7 -> D7#9)
// ============================================================================
constexpr int8_t kCyberKruunIdleBassMidi[64] = {
    43,  0, 55,  0, 43,  0, 46, 48, 50,  0, 55,  0, 53,  0, 50, 46,
    36,  0, 48,  0, 36,  0, 40, 43, 46,  0, 48,  0, 43,  0, 40, 38,
    39,  0, 51,  0, 39,  0, 43, 46, 48,  0, 51,  0, 46,  0, 43, 41,
    38,  0, 50,  0, 38,  0, 42, 45, 48,  0, 50,  0, 48, 46, 45, 42
};
constexpr int8_t kCyberKruunIdleChordMidi[8][3] = {
    {65, 70, 74},  // Gm9 (F4, Bb4, D5)
    {65, 70, 76},  // Gm13 (F4, Bb4, E5)
    {64, 70, 74},  // C9 (E4, Bb4, D5)
    {64, 70, 76},  // C13 (E4, Bb4, E5)
    {67, 70, 74},  // Ebmaj7 (G4, Bb4, D5)
    {67, 70, 77},  // Ebmaj9 (G4, Bb4, F5)
    {66, 72, 77},  // D7#9 (F#4, C5, F5)
    {66, 72, 76}   // D13b9
};
constexpr int8_t kCyberKruunBlipArpMidi[8][4] = {
    {79, 82, 86, 88},  // Gm13 arcade blip (G5, Bb5, D6, E6)
    {82, 86, 88, 91},  // Gm13 high
    {76, 82, 86, 88},  // C13 arcade blip
    {79, 82, 88, 91},  // C13 high
    {79, 82, 86, 91},  // Ebmaj7 blip
    {82, 86, 89, 94},  // Ebmaj9 high
    {78, 84, 86, 91},  // D7#9 glitch blip
    {81, 84, 89, 93}   // D7#9 turnaround
};
constexpr int8_t kCyberKruunIdleLeadMidi[64] = {
    79,  0,  0, 82,  0,  0, 86,  0,  0,  0, 84,  0, 82,  0, 79,  0,
    81,  0,  0, 84,  0,  0, 88,  0,  0,  0, 86,  0, 84,  0, 81,  0,
    82,  0,  0, 86,  0,  0, 89,  0,  0,  0, 86,  0, 82,  0, 79,  0,
    84,  0,  0, 82,  0,  0, 81,  0,  0,  0, 78,  0, 81,  0, 84,  0
};

constexpr int8_t kCyberKruunBattleBassMidi[64] = {
    43, 43, 55,  0, 43, 55, 46, 48, 50,  0, 55, 53, 50, 48, 46, 43,
    39, 39, 51,  0, 39, 51, 43, 46, 48,  0, 51, 48, 46, 43, 41, 39,
    41, 41, 53,  0, 41, 53, 45, 48, 50,  0, 53, 50, 48, 45, 43, 41,
    38, 38, 50,  0, 38, 42, 45, 48, 50, 48, 45, 42, 38, 42, 45, 50
};
constexpr int8_t kCyberKruunBattleLeadMidi[64] = {
    86,  0, 82, 86, 88,  0, 86,  0, 84,  0, 82,  0, 79,  0, 82,  0,
    86,  0, 82, 86, 89,  0, 86,  0, 84,  0, 82,  0, 86,  0, 89,  0,
    89,  0, 86, 84, 81,  0, 84,  0, 86,  0, 89,  0, 91,  0, 89,  0,
    90,  0, 89, 86, 84,  0, 81,  0, 84,  0, 86,  0, 90,  0, 93,  0
};

constexpr int8_t kCyberKruunBonusBassMidi[64] = {
    43,  0, 55, 43, 46,  0, 58, 48, 50,  0, 55, 53, 50,  0, 46, 48,
    36,  0, 48, 36, 40,  0, 52, 43, 46,  0, 48, 46, 43,  0, 40, 43,
    39,  0, 51, 39, 43,  0, 55, 46, 41,  0, 53, 41, 45,  0, 48, 53,
    38,  0, 50, 38, 42, 45, 48,  0, 50,  0, 53, 50, 48, 45, 42, 45
};
constexpr int8_t kCyberKruunBonusLeadMidi[64] = {
    86,  0, 88, 86, 82,  0, 86,  0, 91,  0, 88, 86, 82,  0, 84,  0,
    88,  0, 86, 84, 81,  0, 84,  0, 88,  0, 91, 88, 86,  0, 84,  0,
    89,  0, 86, 82, 86,  0, 89,  0, 91,  0, 89, 86, 84,  0, 89,  0,
    90,  0, 89, 86, 84,  0, 86,  0, 91,  0, 93, 91, 90,  0, 86,  0
};

constexpr int8_t kCyberKruunRushBassMidi[64] = {
    43, 43, 55,  0, 43, 55, 46, 58, 50,  0, 55, 53, 50, 46, 48, 55,
    36, 36, 48,  0, 36, 48, 40, 52, 46,  0, 48, 46, 43, 40, 43, 48,
    39, 39, 51,  0, 39, 51, 43, 46, 41, 41, 53,  0, 41, 45, 48, 53,
    38, 38, 50,  0, 38, 42, 45, 48, 50, 53, 55, 53, 50, 48, 45, 50
};
constexpr int8_t kCyberKruunRushLeadMidi[64] = {
    91,  0, 88, 86, 91,  0, 94,  0, 94,  0, 91, 88, 86,  0, 88, 91,
    93,  0, 91, 88, 93,  0, 96,  0, 96,  0, 93, 91, 88,  0, 91,  0,
    94,  0, 91, 89, 86,  0, 89,  0, 93,  0, 91, 89, 86,  0, 93,  0,
    95,  0, 93, 90, 93,  0, 96,  0, 98,  0, 96, 94, 93,  0, 91,  0
};

constexpr float kCyberKruunBlip6Hz[6] = {
    783.991f,   // G5
    932.328f,   // Bb5
    1046.502f,  // C6
    1174.659f,  // D6
    1318.510f,  // E6
    1567.982f   // G6
};
constexpr float kCyberKruunFanfare5Hz[5] = {
    783.991f,   // G5
    932.328f,   // Bb5
    1174.659f,  // D6
    1318.510f,  // E6
    1567.982f   // G6
};
constexpr float kCyberKruunRainbow7Hz[7] = {
    783.991f,   // G5
    932.328f,   // Bb5
    1046.502f,  // C6
    1174.659f,  // D6
    1318.510f,  // E6
    1396.913f,  // F6
    1567.982f   // G6
};

// Reserve upgrade crystalline prism base arpeggio frequencies (Gmaj9, scaled upward by tier!)
constexpr float kReservePrismArp6Hz[6] = {
    783.991f,   // G5
    987.767f,   // B5
    1174.659f,  // D6
    1479.978f,  // F#6
    1760.000f,  // A6
    2349.318f   // D7
};

// Staggered steel-ball tray dispense shower (16 realistic impacts across 18..468 ms)
constexpr float kTrayDispenseTime[16] = {
    0.018f, 0.044f, 0.066f, 0.092f,
    0.114f, 0.140f, 0.162f, 0.188f,
    0.214f, 0.242f, 0.270f, 0.298f,
    0.330f, 0.366f, 0.408f, 0.456f
};
constexpr float kTrayDispenseHz[16] = {
    3120.0f, 4360.0f, 3680.0f, 5140.0f,
    2940.0f, 4720.0f, 3890.0f, 5580.0f,
    3340.0f, 4960.0f, 4120.0f, 5820.0f,
    3560.0f, 4540.0f, 3980.0f, 5260.0f
};
constexpr float kTrayDispenseSpread[16] = {
    -0.14f, +0.06f, -0.08f, +0.10f,
    -0.12f, +0.04f, -0.04f, +0.12f,
    -0.10f, +0.08f, -0.06f, +0.05f,
    -0.11f, +0.09f, -0.05f, +0.03f
};

inline float fastNoise(uint32_t& state) {
    state = state * 1664525u + 1013904223u;
    return (static_cast<float>((state >> 9) & 0x7FFFFFu) / 4194304.0f) - 1.0f;
}

inline float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

inline float flushDenormal(float x) {
    return (std::fabs(x) < 1.0e-20f) ? 0.0f : x;
}

// High-precision fast sine (max error < 0.0009, handles arbitrary radians, single-cycle range reduction)
inline float fastSin(float x) {
    constexpr float kInvTwoPi = 1.0f / kTwoPi;
    x -= kTwoPi * std::floor((x + constants::kPi) * kInvTwoPi);
    constexpr float kB = 4.0f / constants::kPi;
    constexpr float kC = -4.0f / (constants::kPi * constants::kPi);
    constexpr float kP = 0.225f;
    float y = kB * x + kC * x * std::fabs(x);
    return kP * (y * std::fabs(y) - y) + y;
}

// High-precision [5/4] Pade tanh approximation strictly bounded inside (-0.9995, +0.9995)
inline float fastTanh(float x) {
    if (!(x == x)) return 0.0f;
    if (x < -4.0f) return -0.9990f;
    if (x >  4.0f) return  0.9990f;
    float x2 = x * x;
    float y = x * (945.0f + x2 * (105.0f + x2)) / (945.0f + x2 * (420.0f + 15.0f * x2));
    return clampf(y, -0.9990f, 0.9990f);
}

inline float midiToHz(int32_t midi) {
    // Exact 12-TET octave-4 (MIDI 60..71) frequencies; all other octaves use exact power-of-2 scaling (zero std::exp2!)
    static constexpr float kOctave4Hz[12] = {
        261.625565f, 277.182631f, 293.664768f, 311.126984f,
        329.627557f, 349.228231f, 369.994423f, 391.995436f,
        415.304698f, 440.000000f, 466.163762f, 493.883301f
    };
    int32_t clamped = std::max(0, std::min(127, midi));
    int32_t oct = (clamped / 12) - 5;
    int32_t semi = clamped % 12;
    float hz = kOctave4Hz[semi];
    while (oct > 0) { hz *= 2.0f; --oct; }
    while (oct < 0) { hz *= 0.5f; ++oct; }
    return hz;
}

// Band-limited PolyBLEP correction for clean, alias-free sawtooth synths
inline float polyBlep(float t, float dt) {
    if (dt <= 0.0f) return 0.0f;
    if (t < dt) {
        float x = t / dt;
        return x + x - x * x - 1.0f;
    }
    if (t > 1.0f - dt) {
        float x = (t - 1.0f) / dt;
        return x * x + x + x + 1.0f;
    }
    return 0.0f;
}

inline float blepSaw(float phase01, float inc01) {
    return (2.0f * phase01 - 1.0f) - polyBlep(phase01, inc01);
}

inline float wrap01(float p) {
    if (p >= 1.0f) p -= static_cast<float>(static_cast<int>(p));
    if (p < 0.0f) p += 1.0f;
    return p;
}

inline float wrapTwoPi(float p) {
    if (p >= kTwoPi) {
        p -= kTwoPi * static_cast<float>(static_cast<int>(p * (1.0f / kTwoPi)));
    }
    return p;
}

}  // namespace

void AudioEngine::recomputeSampleRateConstants(float sampleRate) {
    const float sr = (sampleRate >= 8000.0f) ? sampleRate : 48000.0f;
    bgm_.cachedSampleRate = sr;
    const float dt = 1.0f / sr;
    auto expTau = [dt](float tauSec) { return std::exp(-dt / tauSec); };
    auto expMs60 = [sr](float ms) { return std::exp(-6.907755f / (sr * (ms * 0.001f))); };

    // Precompute exact -60 dB voice decay lookup tables (1..512 ms @ 1 ms + 500..4000 ms @ 10 ms)
    decayFastLut_[0] = 0.0f;
    for (int k = 1; k < kDecayFastLutSize; ++k) {
        decayFastLut_[k] = expMs60(static_cast<float>(k));
    }
    for (int k = 0; k < kDecaySlowLutSize; ++k) {
        decaySlowLut_[k] = expMs60(500.0f + static_cast<float>(k) * 10.0f);
    }

    // Precompute exact per-sample multiplicative pitch-envelope & bloom decays for renderVoiceSample()
    dTau022_ = expTau(0.022f);
    dTau025_ = expTau(0.025f);
    dTau028_ = expTau(0.028f);
    dTau030_ = expTau(0.030f);
    dTau032_ = expTau(0.032f);
    dTau036_ = expTau(0.036f);
    dTau055_ = expTau(0.055f);
    dTau060_ = expTau(0.060f);
    dTau065_ = expTau(0.065f);
    dTau068_ = expTau(0.068f);
    dTau072_ = expTau(0.072f);
    dTau075_ = expTau(0.075f);
    dOceanChirp1_ = expTau(0.21f / 3.6f);
    dOceanChirp2_ = expTau(0.36f / 3.4f);
    dRainbowSiren1_ = expTau(0.18f / 3.4f);
    dRainbowSiren2_ = expTau(0.18f / 3.5f);
    dRainbowSiren3_ = expTau(0.26f / 3.6f);
    dTau042_ = expTau(0.042f);
    dTau095_ = expTau(0.095f);

    bgm_.dIdleChime = expTau(0.55f);
    bgm_.dIdleMarimba = expTau(0.26f);
    bgm_.dKickSlow = expTau(0.110f);
    bgm_.dKickTight = expTau(0.088f);
    bgm_.dKickPunch = expTau(0.072f);
    bgm_.dKickJazz = expTau(0.078f);
    bgm_.dKickPitch = expTau(0.018f);
    bgm_.dKickPitchTight = expTau(0.012f);
    bgm_.dSidechain = expTau(0.095f);
    bgm_.dSidechainTight = expTau(0.062f);
    bgm_.dSnareNorm = expTau(0.062f);
    bgm_.dSnareIndustrial = expTau(0.092f);
    bgm_.dSnareRim = expTau(0.024f);
    bgm_.dSnareBrush = expTau(0.044f);
    bgm_.dHatOpen = expMs60(68.0f);
    bgm_.dHatOpenFast = expMs60(62.0f);
    bgm_.dHatClosed = expMs60(20.0f);
    bgm_.dHatTight = expMs60(18.0f);
    bgm_.dHatShaker = expMs60(32.0f);
    bgm_.dRideOpen = expMs60(96.0f);
    bgm_.dRideBrush = expMs60(44.0f);
    bgm_.dBassNorm = expTau(0.120f);
    bgm_.dBassTight = expTau(0.075f);
    bgm_.dBassBouncy = expTau(0.135f);
    bgm_.dBassCyber = expTau(0.062f);
    bgm_.dBassWalk = expTau(0.220f);
    bgm_.dBassFilt = expTau(0.055f);
    bgm_.dBassFiltTight = expTau(0.035f);
    bgm_.dLeadNorm = expTau(0.210f);
    bgm_.dLeadFast = expTau(0.175f);
    bgm_.dLeadMarimba = expTau(0.115f);
    bgm_.dLeadCyber = expTau(0.130f);
    bgm_.dLeadSwing = expTau(0.165f);
    bgm_.dLeadAttack = expTau(0.026f);
    bgm_.dArpNorm = expTau(0.068f);
    bgm_.dArpShort = expTau(0.048f);
    bgm_.dRockKick = expTau(0.080f);
    bgm_.dRockSnare = expTau(0.072f);
    bgm_.dRockChug = expTau(0.090f);
    bgm_.dRockLead = expTau(0.240f);
    bgm_.dRockIdleKick = expTau(0.130f);
    bgm_.dRockIdleSnare = expTau(0.085f);
    bgm_.dRockIdleChord = expTau(0.480f);
    bgm_.dFunkKick = expTau(0.070f);
    bgm_.dFunkSnare = expTau(0.052f);
    bgm_.dFunkSnareTone = expTau(0.022f);
    bgm_.dFunkRide = expMs60(92.0f);
    bgm_.dFunkBass = expTau(0.115f);
    bgm_.dFunkBassSlap = expTau(0.016f);
    bgm_.dFunkHorn = expTau(0.175f);
    bgm_.dFunkHornStab = expTau(0.110f);
    bgm_.dRhodesChord = expTau(0.250f);
    bgm_.dRhodesTine = expTau(0.042f);
    bgm_.dSengokuOdaiko = expTau(0.145f);
    bgm_.dSengokuOdaikoPitch = expTau(0.022f);
    bgm_.dSengokuTaikoHit = expTau(0.010f);
    bgm_.dSengokuShime = expTau(0.055f);
    bgm_.dSengokuShimePitch = expTau(0.014f);
    bgm_.dSengokuRim = expTau(0.018f);
    bgm_.dSengokuSham = expTau(0.095f);
    bgm_.dSengokuShamFast = expTau(0.068f);
    bgm_.dSengokuBachi = expTau(0.006f);
    bgm_.dSengokuShamBend = expTau(0.026f);
    bgm_.dSengokuChug = expTau(0.088f);
    bgm_.dSengokuFlute = expTau(0.320f);
    bgm_.dSengokuFluteFast = expTau(0.220f);
    bgm_.dSengokuFluteAttack = expTau(0.042f);
    bgm_.dStellarOrgan = expTau(0.420f);
    bgm_.dStellarOrganFast = expTau(0.230f);
    bgm_.dStellarOrganAttack = expTau(0.028f);
    bgm_.dStellarChiff = expTau(0.016f);
    bgm_.dStellarHarp = expTau(0.145f);
    bgm_.dStellarHarpFast = expTau(0.095f);
    bgm_.dStellarHarpBright = expTau(0.032f);
    bgm_.dStellarPedal = expTau(0.580f);
    bgm_.dStellarTranceBass = expTau(0.082f);
    bgm_.dStellarTranceKick = expTau(0.080f);
    bgm_.dStellarTimpani = expTau(0.140f);
    bgm_.dRaijinKick = expTau(0.082f);
    bgm_.dRaijinKickPitch = expTau(0.014f);
    bgm_.dRaijinSnare = expTau(0.068f);
    bgm_.dRaijinSnareBody = expTau(0.026f);
    bgm_.dRaijinSnareBodyPitch = expTau(0.012f);
    bgm_.dRaijinReese = expTau(0.145f);
    bgm_.dRaijinReeseFast = expTau(0.088f);
    bgm_.dRaijinSubDrop = expTau(0.038f);
    bgm_.dRaijinLead = expTau(0.215f);
    bgm_.dRaijinLeadFast = expTau(0.148f);
    bgm_.dRaijinFm = expTau(0.044f);
    bgm_.dRaijinArp = expTau(0.072f);
    bgm_.dRaijinArpFast = expTau(0.050f);
    bgm_.dRaijinArpBright = expTau(0.024f);
    bgm_.dDragonKick = expTau(0.078f);
    bgm_.dDragonKickTaiko = expTau(0.150f);
    bgm_.dDragonKickPitch = expTau(0.015f);
    bgm_.dDragonTaikoHit = expTau(0.011f);
    bgm_.dDragonSnare = expTau(0.070f);
    bgm_.dDragonSnareBody = expTau(0.028f);
    bgm_.dDragonSnareBodyPitch = expTau(0.013f);
    bgm_.dDragonGong = expTau(0.460f);
    bgm_.dDragonBass = expTau(0.140f);
    bgm_.dDragonBassFast = expTau(0.088f);
    bgm_.dDragonErhu = expTau(0.300f);
    bgm_.dDragonErhuFast = expTau(0.210f);
    bgm_.dDragonErhuAttack = expTau(0.036f);
    bgm_.dDragonErhuScoop = expTau(0.030f);
    bgm_.dDragonKoto = expTau(0.165f);
    bgm_.dDragonKotoFast = expTau(0.092f);
    bgm_.dDragonKotoBright = expTau(0.034f);
    bgm_.dDragonKotoPluck = expTau(0.008f);
    bgm_.dDragonBrassAttack = expTau(0.048f);
    bgm_.dValkyrieKick = expTau(0.072f);
    bgm_.dValkyrieKickPitch = expTau(0.011f);
    bgm_.dValkyrieSnare = expTau(0.064f);
    bgm_.dValkyrieSnareBody = expTau(0.025f);
    bgm_.dValkyrieSnareBodyPitch = expTau(0.011f);
    bgm_.dValkyrieBass = expTau(0.084f);
    bgm_.dValkyrieBassFast = expTau(0.062f);
    bgm_.dValkyrieLead = expTau(0.205f);
    bgm_.dValkyrieLeadFast = expTau(0.145f);
    bgm_.dValkyrieLeadBright = expTau(0.038f);
    bgm_.dValkyrieStab = expTau(0.175f);
    bgm_.dValkyrieStabShort = expTau(0.095f);
    bgm_.dValkyrieStabBright = expTau(0.028f);
    bgm_.dValkyrieArp = expTau(0.068f);
    bgm_.dValkyrieArpFast = expTau(0.048f);
    bgm_.dValkyrieArpBright = expTau(0.024f);
    bgm_.dPharaohKick = expTau(0.082f);
    bgm_.dPharaohKickPitch = expTau(0.015f);
    bgm_.dPharaohDoum = expTau(0.115f);
    bgm_.dPharaohDoumPitch = expTau(0.018f);
    bgm_.dPharaohTek = expTau(0.032f);
    bgm_.dPharaohTekPitch = expTau(0.008f);
    bgm_.dPharaohSnare = expTau(0.056f);
    bgm_.dPharaohSnareTone = expTau(0.022f);
    bgm_.dPharaohRim = expTau(0.016f);
    bgm_.dPharaohRideOpen = expMs60(105.0f);
    bgm_.dPharaohRideSkip = expMs60(48.0f);
    bgm_.dPharaohBassWalk = expTau(0.210f);
    bgm_.dPharaohBassFast = expTau(0.125f);
    bgm_.dPharaohHorn = expTau(0.200f);
    bgm_.dPharaohHornStab = expTau(0.105f);
    bgm_.dPharaohChord = expTau(0.260f);
    bgm_.dPharaohChordShort = expTau(0.125f);
    bgm_.dPharaohChordBright = expTau(0.042f);
    bgm_.dPharaohOud = expTau(0.145f);
    bgm_.dPharaohOudTrem = expTau(0.064f);
    bgm_.dPharaohOudBright = expTau(0.030f);
    bgm_.dPharaohOudPluck = expTau(0.007f);
    bgm_.dPharaohOudBend = expTau(0.024f);
    bgm_.dIdleKick = expTau(0.095f);
    bgm_.dIdleHat = expMs60(28.0f);
    bgm_.dIdleBass = expTau(0.145f);
    bgm_.dCrash = expTau(0.380f);
    bgm_.dClap = expTau(0.052f);
    bgm_.dWallStab = expTau(0.170f);
    bgm_.dWallSustain = expTau(0.440f);
    bgm_.dWallBright = expTau(0.080f);
    bgm_.dSparkle = expTau(0.095f);
    bgm_.dPrismKick = expTau(0.076f);
    bgm_.dPrismKickPitch = expTau(0.012f);
    bgm_.dPrismSnare = expTau(0.064f);
    bgm_.dPrismSnareBody = expTau(0.025f);
    bgm_.dPrismSnareBodyPitch = expTau(0.011f);
    bgm_.dPrismBass = expTau(0.088f);
    bgm_.dPrismBassFast = expTau(0.066f);
    bgm_.dPrismLead = expTau(0.205f);
    bgm_.dPrismLeadFast = expTau(0.145f);
    bgm_.dPrismLeadBright = expTau(0.036f);
    bgm_.dPrismStab = expTau(0.180f);
    bgm_.dPrismStabShort = expTau(0.098f);
    bgm_.dPrismStabBright = expTau(0.030f);
    bgm_.dPrismBell = expTau(0.082f);
    bgm_.dPrismBellFast = expTau(0.056f);
    bgm_.dPrismBellBright = expTau(0.026f);
    bgm_.dAbyssalKick = expTau(0.082f);
    bgm_.dAbyssalKickPitch = expTau(0.014f);
    bgm_.dAbyssalSnare = expTau(0.068f);
    bgm_.dAbyssalSnareBody = expTau(0.026f);
    bgm_.dAbyssalSnareBodyPitch = expTau(0.012f);
    bgm_.dAbyssalReese = expTau(0.155f);
    bgm_.dAbyssalReeseFast = expTau(0.096f);
    bgm_.dAbyssalSubDrop = expTau(0.038f);
    bgm_.dAbyssalLead = expTau(0.240f);
    bgm_.dAbyssalLeadFast = expTau(0.170f);
    bgm_.dAbyssalLeadBright = expTau(0.042f);
    bgm_.dAbyssalPad = expTau(0.280f);
    bgm_.dAbyssalPadShort = expTau(0.150f);
    bgm_.dAbyssalPadBright = expTau(0.038f);
    bgm_.dAbyssalSonar = expTau(0.115f);
    bgm_.dAbyssalSonarFast = expTau(0.078f);
    bgm_.dAbyssalSonarBright = expTau(0.030f);
    bgm_.dSolarKick = expTau(0.082f);
    bgm_.dSolarKickTaiko = expTau(0.145f);
    bgm_.dSolarKickPitch = expTau(0.015f);
    bgm_.dSolarTaikoHit = expTau(0.011f);
    bgm_.dSolarSnare = expTau(0.066f);
    bgm_.dSolarSnareBody = expTau(0.026f);
    bgm_.dSolarSnareBodyPitch = expTau(0.012f);
    bgm_.dSolarBass = expTau(0.090f);
    bgm_.dSolarBassFast = expTau(0.066f);
    bgm_.dSolarLead = expTau(0.225f);
    bgm_.dSolarLeadFast = expTau(0.160f);
    bgm_.dSolarLeadBright = expTau(0.040f);
    bgm_.dSolarChoir = expTau(0.260f);
    bgm_.dSolarChoirShort = expTau(0.135f);
    bgm_.dSolarChoirBright = expTau(0.036f);
    bgm_.dSolarHarp = expTau(0.130f);
    bgm_.dSolarHarpFast = expTau(0.086f);
    bgm_.dSolarHarpBright = expTau(0.028f);
    bgm_.dCyberKruunKick = expTau(0.074f);
    bgm_.dCyberKruunKickPitch = expTau(0.013f);
    bgm_.dCyberKruunSnare = expTau(0.056f);
    bgm_.dCyberKruunSnareBody = expTau(0.022f);
    bgm_.dCyberKruunSnareBodyPitch = expTau(0.011f);
    bgm_.dCyberKruunBass = expTau(0.112f);
    bgm_.dCyberKruunBassFast = expTau(0.082f);
    bgm_.dCyberKruunBassSlap = expTau(0.017f);
    bgm_.dCyberKruunLead = expTau(0.170f);
    bgm_.dCyberKruunLeadFast = expTau(0.125f);
    bgm_.dCyberKruunLeadBright = expTau(0.030f);
    bgm_.dCyberKruunVoc = expTau(0.180f);
    bgm_.dCyberKruunVocShort = expTau(0.098f);
    bgm_.dCyberKruunVocBright = expTau(0.028f);
    bgm_.dCyberKruunBlip = expTau(0.068f);
    bgm_.dCyberKruunBlipFast = expTau(0.048f);
    bgm_.dCyberKruunBlipBright = expTau(0.022f);
}

float AudioEngine::lookupDecayForMs(float ms) const {
    if (ms <= 1.0f) return decayFastLut_[1];
    if (ms <= 512.0f) {
        const int idx = static_cast<int>(ms);
        if (idx >= 512) return decayFastLut_[512];
        const float frac = ms - static_cast<float>(idx);
        return decayFastLut_[idx] + (decayFastLut_[idx + 1] - decayFastLut_[idx]) * frac;
    }
    const float scaled = (ms - 500.0f) * 0.1f;
    if (scaled >= static_cast<float>(kDecaySlowLutSize - 1)) {
        return decaySlowLut_[kDecaySlowLutSize - 1];
    }
    const int idx = static_cast<int>(scaled);
    const float frac = scaled - static_cast<float>(idx);
    return decaySlowLut_[idx] + (decaySlowLut_[idx + 1] - decaySlowLut_[idx]) * frac;
}

void AudioEngine::BgmSynth::resetSequence() {
    stepIndex = 0;
    stepSamplePos = 0.0f;
    kickPhase = 0.0f;
    kickEnv = 0.0f;
    kickPitchEnv = 0.0f;
    hatEnv = 0.0f;
    snareEnv = 0.0f;
    hatLp = 0.0f;
    snareLp = 0.0f;
    bassEnv = 0.0f;
    bassFilterEnv = 0.0f;
    bassLp = 0.0f;
    leadPhaseFifth = 0.0f;
    leadEnv = 0.0f;
    leadAttackEnv = 0.0f;
    leadLpL = 0.0f;
    leadLpR = 0.0f;
    padEnv = 0.0f;
    padLpL = 0.0f;
    padLpR = 0.0f;
    arpEnv = 0.0f;
    sidechainEnv = 0.0f;
    idleChimeEnv = 0.0f;
    idleTimer = 0.0f;
    bassFifthPhase = 0.0f;
    bassOctPhase = 0.0f;
    rockVibPhase = 0.0f;
    rockIdlePos = 0.0f;
    rockIdleStep = 0;
    rockIdleKickEnv = 0.0f;
    rockIdleKickPitch = 0.0f;
    rockIdleKickPhase = 0.0f;
    rockIdleSnareEnv = 0.0f;
    rockIdleSnareLp = 0.0f;
    rockIdleChordEnv = 0.0f;
    bassAccent = false;
    funkSnareTonePhase = 0.0f;
    funkSnareToneEnv = 0.0f;
    funkRideEnv = 0.0f;
    funkRidePhase1 = 0.0f;
    funkRidePhase2 = 0.0f;
    hornHarmonyFreq = 440.0f;
    hornStabShort = false;
    hornSvfLpL = 0.0f;
    hornSvfBpL = 0.0f;
    hornSvfLpR = 0.0f;
    hornSvfBpR = 0.0f;
    rhodesTineEnv = 0.0f;
    rhodesTremPhase = 0.0f;
    sengokuTaikoHitEnv = 0.0f;
    sengokuTaikoHitLp = 0.0f;
    sengokuShimePhase = 0.0f;
    sengokuShimeEnv = 0.0f;
    sengokuShimePitchEnv = 0.0f;
    sengokuRimPhase1 = 0.0f;
    sengokuRimPhase2 = 0.0f;
    sengokuRimEnv = 0.0f;
    sengokuRimFlip = false;
    sengokuShamPhase = 0.0f;
    sengokuShamFreq = 293.665f;
    sengokuShamEnv = 0.0f;
    sengokuShamBendEnv = 0.0f;
    sengokuShamBendRatio = 0.0f;
    sengokuBachiEnv = 0.0f;
    sengokuBachiPhase = 0.0f;
    sengokuShamLp = 0.0f;
    sengokuBreathLpL = 0.0f;
    sengokuBreathLpR = 0.0f;
    sengokuFluteVibPhase = 0.0f;
    stellarChiffEnv = 0.0f;
    stellarChoirVibPhase = 0.0f;
    stellarChoirF1LpL = 0.0f;
    stellarChoirF1BpL = 0.0f;
    stellarChoirF1LpR = 0.0f;
    stellarChoirF1BpR = 0.0f;
    stellarChoirF2LpL = 0.0f;
    stellarChoirF2BpL = 0.0f;
    stellarChoirF2LpR = 0.0f;
    stellarChoirF2BpR = 0.0f;
    stellarHarpPhase = 0.0f;
    stellarHarpBrightEnv = 0.0f;
    stellarHarpLpL = 0.0f;
    stellarHarpLpR = 0.0f;
    stellarHarpPanStep = 0;
    raijinReesePhaseR = 0.0f;
    raijinSubDropEnv = 0.0f;
    raijinFmCarPhase = 0.0f;
    raijinFmModPhase = 0.0f;
    raijinFmEnv = 0.0f;
    raijinSnareBodyPhase = 0.0f;
    raijinSnareBodyEnv = 0.0f;
    raijinSnareBodyPitch = 0.0f;
    raijinCrackLpL = 0.0f;
    raijinCrackLpR = 0.0f;
    raijinArpPhase = 0.0f;
    raijinArpBrightEnv = 0.0f;
    raijinArpLpL = 0.0f;
    raijinArpLpR = 0.0f;
    raijinArpPanStep = 0;
    dragonTaikoHitEnv = 0.0f;
    dragonTaikoHitLp = 0.0f;
    dragonSnareBodyPhase = 0.0f;
    dragonSnareBodyEnv = 0.0f;
    dragonSnareBodyPitch = 0.0f;
    dragonGongPhase1 = 0.0f;
    dragonGongPhase2 = 0.0f;
    dragonGongEnv = 0.0f;
    dragonErhuVibPhase = 0.0f;
    dragonErhuScoopEnv = 0.0f;
    dragonErhuScoopDir = -1.0f;
    dragonErhuBowLp = 0.0f;
    dragonErhuSvfLpL = 0.0f;
    dragonErhuSvfBpL = 0.0f;
    dragonErhuSvfLpR = 0.0f;
    dragonErhuSvfBpR = 0.0f;
    dragonKotoPhase = 0.0f;
    dragonKotoBrightEnv = 0.0f;
    dragonKotoPluckEnv = 0.0f;
    dragonKotoLpL = 0.0f;
    dragonKotoLpR = 0.0f;
    dragonKotoPanStep = 0;
    dragonBrassAttackEnv = 0.0f;
    valkyrieLeadPhaseC = 0.0f;
    valkyrieVibPhase = 0.0f;
    valkyrieLeadBrightEnv = 0.0f;
    valkyrieBassPhase2 = 0.0f;
    valkyrieHatPhase1 = 0.0f;
    valkyrieHatPhase2 = 0.0f;
    valkyrieHatHpLp = 0.0f;
    valkyrieSnareBodyPhase = 0.0f;
    valkyrieSnareBodyEnv = 0.0f;
    valkyrieSnareBodyPitch = 0.0f;
    valkyrieClapLpL = 0.0f;
    valkyrieClapLpR = 0.0f;
    valkyrieStabPhase1R = 0.0f;
    valkyrieStabPhase2R = 0.0f;
    valkyrieStabPhase3R = 0.0f;
    valkyrieStabBrightEnv = 0.0f;
    valkyrieArpPhaseL = 0.0f;
    valkyrieArpPhaseR = 0.0f;
    valkyrieArpBrightEnv = 0.0f;
    valkyrieArpLpL = 0.0f;
    valkyrieArpLpR = 0.0f;
    valkyrieArpPanStep = 0;
    pharaohDarbukaPhase = 0.0f;
    pharaohDarbukaEnv = 0.0f;
    pharaohDarbukaPitchEnv = 0.0f;
    pharaohDarbukaIsTek = false;
    pharaohDarbukaFlip = false;
    pharaohSnareTonePhase = 0.0f;
    pharaohSnareToneEnv = 0.0f;
    pharaohRimPhase1 = 0.0f;
    pharaohRimPhase2 = 0.0f;
    pharaohRimEnv = 0.0f;
    pharaohRideEnv = 0.0f;
    pharaohRideDecay = dPharaohRideOpen;
    pharaohRidePhase1 = 0.0f;
    pharaohRidePhase2 = 0.0f;
    pharaohRidePhase3 = 0.0f;
    pharaohHornHarmFreq = 440.0f;
    pharaohHornMuted = false;
    pharaohHornStabShort = false;
    pharaohHornVibPhase = 0.0f;
    pharaohHornSvfLpL = 0.0f;
    pharaohHornSvfBpL = 0.0f;
    pharaohHornSvfLpR = 0.0f;
    pharaohHornSvfBpR = 0.0f;
    pharaohChordBrightEnv = 0.0f;
    pharaohChordSvfLpL = 0.0f;
    pharaohChordSvfBpL = 0.0f;
    pharaohChordSvfLpR = 0.0f;
    pharaohChordSvfBpR = 0.0f;
    pharaohOudPhase1 = 0.0f;
    pharaohOudPhase2 = 0.0f;
    pharaohOudBrightEnv = 0.0f;
    pharaohOudPluckEnv = 0.0f;
    pharaohOudBendEnv = 0.0f;
    pharaohOudBendRatio = 0.0f;
    pharaohOudLpL = 0.0f;
    pharaohOudLpR = 0.0f;
    pharaohOudPanStep = 0;
    idleGroovePos = 0.0f;
    idleGrooveStep = 0;
    idleKickPhase = 0.0f;
    idleKickEnv = 0.0f;
    idleKickPitch = 0.0f;
    idleHatEnv = 0.0f;
    idleHatLp = 0.0f;
    idleBassPhase = 0.0f;
    idleBassEnv = 0.0f;
    idleBassLp = 0.0f;
    crashEnv = 0.0f;
    crashPhase1 = 0.0f;
    crashPhase2 = 0.0f;
    crashPhase3 = 0.0f;
    crashLp = 0.0f;
    clapEnv = 0.0f;
    clapLpL = 0.0f;
    clapLpR = 0.0f;
    wallFreq1 = 293.665f;
    wallFreq2 = 369.994f;
    wallFreq3 = 440.000f;
    wallPhase1L = 0.0f;
    wallPhase1R = 0.0f;
    wallPhase2L = 0.0f;
    wallPhase2R = 0.0f;
    wallPhase3L = 0.0f;
    wallPhase3R = 0.0f;
    wallEnv = 0.0f;
    wallBrightEnv = 0.0f;
    wallLpL = 0.0f;
    wallLpR = 0.0f;
    sparklePhaseL = 0.0f;
    sparklePhaseR = 0.0f;
    sparkleEnv = 0.0f;
    busTameLpL = 0.0f;
    busTameLpR = 0.0f;
    prismLeadPhaseC = 0.0f;
    prismVibPhase = 0.0f;
    prismLeadBrightEnv = 0.0f;
    prismBassOctPhase = 0.0f;
    prismSnareBodyPhase = 0.0f;
    prismSnareBodyEnv = 0.0f;
    prismSnareBodyPitch = 0.0f;
    prismClapLpL = 0.0f;
    prismClapLpR = 0.0f;
    prismStabPhase1R = 0.0f;
    prismStabPhase2R = 0.0f;
    prismStabPhase3R = 0.0f;
    prismStabBrightEnv = 0.0f;
    prismBellPhase = 0.0f;
    prismBellBrightEnv = 0.0f;
    prismBellLpL = 0.0f;
    prismBellLpR = 0.0f;
    prismBellPanStep = 0;
    abyssalReesePhaseR = 0.0f;
    abyssalSubDropEnv = 0.0f;
    abyssalLeadPhaseC = 0.0f;
    abyssalLeadVibPhase = 0.0f;
    abyssalLeadBrightEnv = 0.0f;
    abyssalSnareBodyPhase = 0.0f;
    abyssalSnareBodyEnv = 0.0f;
    abyssalSnareBodyPitch = 0.0f;
    abyssalBreakLpL = 0.0f;
    abyssalBreakLpR = 0.0f;
    abyssalPadPhase1R = 0.0f;
    abyssalPadPhase2R = 0.0f;
    abyssalPadPhase3R = 0.0f;
    abyssalPadBrightEnv = 0.0f;
    abyssalSonarPhase = 0.0f;
    abyssalSonarBrightEnv = 0.0f;
    abyssalSonarLpL = 0.0f;
    abyssalSonarLpR = 0.0f;
    abyssalSonarPanStep = 0;
    solarTaikoHitEnv = 0.0f;
    solarTaikoHitLp = 0.0f;
    solarSnareBodyPhase = 0.0f;
    solarSnareBodyEnv = 0.0f;
    solarSnareBodyPitch = 0.0f;
    solarClapLpL = 0.0f;
    solarClapLpR = 0.0f;
    solarBassOctPhase = 0.0f;
    solarLeadPhaseC = 0.0f;
    solarLeadVibPhase = 0.0f;
    solarLeadBrightEnv = 0.0f;
    solarBrassSvfLpL = 0.0f;
    solarBrassSvfBpL = 0.0f;
    solarBrassSvfLpR = 0.0f;
    solarBrassSvfBpR = 0.0f;
    solarChoirPhase1R = 0.0f;
    solarChoirPhase2R = 0.0f;
    solarChoirPhase3R = 0.0f;
    solarChoirBrightEnv = 0.0f;
    solarHarpPhase = 0.0f;
    solarHarpBrightEnv = 0.0f;
    solarHarpLpL = 0.0f;
    solarHarpLpR = 0.0f;
    solarHarpPanStep = 0;
    cyberKruunSnareBodyPhase = 0.0f;
    cyberKruunSnareBodyEnv = 0.0f;
    cyberKruunSnareBodyPitch = 0.0f;
    cyberKruunHatPhase1 = 0.0f;
    cyberKruunHatPhase2 = 0.0f;
    cyberKruunBreakLpL = 0.0f;
    cyberKruunBreakLpR = 0.0f;
    cyberKruunBassOctPhase = 0.0f;
    cyberKruunBassSlapEnv = 0.0f;
    cyberKruunLeadPhaseC = 0.0f;
    cyberKruunLeadVibPhase = 0.0f;
    cyberKruunLeadBrightEnv = 0.0f;
    cyberKruunVocPhase1R = 0.0f;
    cyberKruunVocPhase2R = 0.0f;
    cyberKruunVocPhase3R = 0.0f;
    cyberKruunVocBrightEnv = 0.0f;
    cyberKruunVocSvfLpL = 0.0f;
    cyberKruunVocSvfBpL = 0.0f;
    cyberKruunVocSvfLpR = 0.0f;
    cyberKruunVocSvfBpR = 0.0f;
    cyberKruunVocFormantStep = 0;
    cyberKruunBlipPhase = 0.0f;
    cyberKruunBlipBrightEnv = 0.0f;
    cyberKruunBlipLpL = 0.0f;
    cyberKruunBlipLpR = 0.0f;
    cyberKruunBlipPanStep = 0;
}

AudioEngine::AudioEngine() {
    recomputeSampleRateConstants(sampleRate_);
}

AudioEngine::~AudioEngine() {
    shuttingDown_.store(true, std::memory_order_release);
    std::lock_guard<std::mutex> lock(streamLifecycleMutex_);
    destroyed_ = true;
    running_.store(false, std::memory_order_release);
#ifndef VZONE_HOST_AUDIO_TEST
    if (stream_) {
        stream_->requestStop();
        stream_->close();
        stream_.reset();
    }
#endif
}

#ifndef VZONE_HOST_AUDIO_TEST
bool AudioEngine::openAndStartStreamLocked() {
    auto callbackProxy = std::make_shared<CallbackProxy>(weak_from_this(), this);
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setSampleRate(48000)
        ->setDataCallback(callbackProxy)
        ->setErrorCallback(callbackProxy);

    std::shared_ptr<oboe::AudioStream> newStream;
    oboe::Result result = builder.openStream(newStream);
    if (result != oboe::Result::OK || !newStream) {
        return false;
    }

    sampleRate_ = static_cast<float>(newStream->getSampleRate());
    if (sampleRate_ < 8000.0f) sampleRate_ = 48000.0f;
    recomputeSampleRateConstants(sampleRate_);

    stream_ = std::move(newStream);
    result = stream_->requestStart();
    if (result != oboe::Result::OK) {
        stream_->close();
        stream_.reset();
        running_.store(false, std::memory_order_release);
        return false;
    }

    running_.store(true, std::memory_order_release);
    return true;
}
#endif

bool AudioEngine::start() {
    std::lock_guard<std::mutex> lock(streamLifecycleMutex_);
    if (destroyed_) return false;
    shuttingDown_.store(false, std::memory_order_release);
#ifndef VZONE_HOST_AUDIO_TEST
    if (running_.load(std::memory_order_acquire) && stream_) return true;
    return openAndStartStreamLocked();
#else
    if (running_.load(std::memory_order_acquire)) return true;
    sampleRate_ = 48000.0f;
    recomputeSampleRateConstants(sampleRate_);
    running_.store(true, std::memory_order_release);
    return true;
#endif
}

void AudioEngine::stop() {
    shuttingDown_.store(true, std::memory_order_release);
    std::lock_guard<std::mutex> lock(streamLifecycleMutex_);
    running_.store(false, std::memory_order_release);
#ifndef VZONE_HOST_AUDIO_TEST
    if (stream_) {
        stream_->requestStop();
        stream_->close();
        stream_.reset();
    }
#endif
}

void AudioEngine::setMuted(bool muted) {
    muted_.store(muted, std::memory_order_release);
    if (muted) {
        // Codex P1: Advance epoch so even a rapid mute->unmute between two callbacks clears stale voices!
        muteEpoch_.fetch_add(1u, std::memory_order_release);
    }
}

void AudioEngine::setBgmMode(int32_t mode) {
    int32_t clamped = std::max(0, std::min(4, mode));
    bgmMode_.store(clamped, std::memory_order_relaxed);
}

void AudioEngine::setBgmMuted(bool muted) {
    bgmMuted_.store(muted, std::memory_order_relaxed);
}

void AudioEngine::setMachineTheme(int32_t themeIndex) {
    int32_t clamped = std::max(0, std::min(kNumMachineThemes - 1, themeIndex));
    machineTheme_.store(clamped, std::memory_order_relaxed);
}

void AudioEngine::setBgmTheme(int32_t themeIndex) {
    int32_t clamped = (themeIndex < 0)
        ? -1
        : std::min(kNumMachineThemes - 1, themeIndex);
    bgmTheme_.store(clamped, std::memory_order_relaxed);
}

void AudioEngine::setBgmVolume(float volume) {
    float clamped = std::isfinite(volume) ? clampf(volume, 0.0f, 1.5f) : 1.0f;
    bgmVolume_.store(clamped, std::memory_order_relaxed);
}

void AudioEngine::setSfxVolume(float volume) {
    float clamped = std::isfinite(volume) ? clampf(volume, 0.0f, 1.5f) : 1.0f;
    sfxVolume_.store(clamped, std::memory_order_relaxed);
}

void AudioEngine::triggerLeftShootWarning() {
    static_assert(
        static_cast<uint8_t>(SignatureFx::LeftShootWarning) ==
        static_cast<uint8_t>(MaterialPair::LeftShootWarning),
        "SignatureFx::LeftShootWarning must match MaterialPair::LeftShootWarning"
    );
    CollisionEvent ev{};
    ev.pair = MaterialPair::LeftShootWarning;
    ev.impactSpeed = 3.0f;
    ev.x = 0.0f;
    ev.y = 0.27f;
    ev.z = 0.01f;
    ev.pitchSeed = 0.0f;
    enqueueEvent(ev);
}

void AudioEngine::setKruunOrbitalSpeed(float speedMetersPerSec) {
    kruunSpeedTarget_.store(clampf(speedMetersPerSec, 0.0f, 1.5f), std::memory_order_relaxed);
}

void AudioEngine::enqueueEvent(const CollisionEvent& ev) {
    if (isSignatureFxPair(ev.pair)) {
        uint32_t w = sigWrite_.load(std::memory_order_relaxed);
        uint32_t nextW = (w + 1u) % kSignatureQueueSize;
        if (nextW == sigRead_.load(std::memory_order_acquire)) return;
        signatureQueue_[w] = ev;
        sigWrite_.store(nextW, std::memory_order_release);
    } else if (isPriorityAudioPair(ev.pair)) {
        uint32_t w = scoWrite_.load(std::memory_order_relaxed);
        uint32_t nextW = (w + 1u) % kScoringQueueSize;
        if (nextW == scoRead_.load(std::memory_order_acquire)) return;
        scoringQueue_[w] = ev;
        scoWrite_.store(nextW, std::memory_order_release);
    } else {
        uint32_t w = colWrite_.load(std::memory_order_relaxed);
        uint32_t nextW = (w + 1u) % kQueueSize;
        if (nextW == colRead_.load(std::memory_order_acquire)) return;
        collisionQueue_[w] = ev;
        colWrite_.store(nextW, std::memory_order_release);
    }
}

void AudioEngine::spawnIntoPool(
    Voice* pool,
    int poolSize,
    int& cursor,
    const CollisionEvent& ev,
    int32_t delayFrames
) {
    // 1. Prefer an inactive voice slot
    int chosen = -1;
    for (int i = 0; i < poolSize; ++i) {
        int idx = (cursor + i) % poolSize;
        if (!pool[idx].active) {
            chosen = idx;
            break;
        }
    }
    // 2. If pool is saturated, steal the voice closest to completion (highest elapsed/duration)
    //    so fresh attacks are never clipped before fading tails!
    if (chosen < 0) {
        float bestProgress = -1.0f;
        for (int i = 0; i < poolSize; ++i) {
            const Voice& cand = pool[i];
            if (cand.startDelayFrames > 0) continue;  // Never steal a pending scheduled arpeggio note
            float prog = (cand.duration > 1e-4f) ? (cand.elapsed / cand.duration) : 1.0f;
            if (prog > bestProgress) {
                bestProgress = prog;
                chosen = i;
            }
        }
        if (chosen < 0) chosen = cursor;
    }
    cursor = (chosen + 1) % poolSize;

    Voice& v = pool[chosen];
    v = Voice{};
    v.active = true;
    v.pair = ev.pair;
    v.theme = std::max(0, std::min(kNumMachineThemes - 1, machineTheme_.load(std::memory_order_relaxed)));
    v.startDelayFrames = delayFrames;
    v.noiseState = 2166136261u ^ static_cast<uint32_t>(std::abs(ev.pitchSeed) * 65535.0f + ev.impactSpeed * 1000.0f);

    // True stereo spatial panning from board X in [-0.20, +0.20] m!
    // Left route balls pan left; Right-Shooting Highway (Through/Denchu/Attacker) pans right.
    float pan = clampf(ev.x / 0.20f, -0.88f, 0.88f);
    float angle = (pan + 1.0f) * 0.25f * constants::kPi;
    v.panL = std::cos(angle);
    v.panR = std::sin(angle);

    float velGain = clampf(ev.impactSpeed / 3.2f, 0.08f, 1.0f);
    float seed01 = clampf(ev.pitchSeed, 0.0f, 1.0f);
    float pitchVar = 0.94f + seed01 * 0.12f;

    auto setFreq = [&](float f1, float f2, float f3, float f4 = 0.0f) {
        v.inc1 = kTwoPi * f1 / sampleRate_;
        v.inc2 = kTwoPi * f2 / sampleRate_;
        v.inc3 = kTwoPi * f3 / sampleRate_;
        v.inc4 = kTwoPi * f4 / sampleRate_;
    };
    auto decayForMs = [&](float ms) {
        return lookupDecayForMs(ms);
    };

    switch (ev.pair) {
        case MaterialPair::SteelBrassPin: {
            // High-presence bright steel-on-brass pin ping that sings clearly over loud parlor BGM
            float pinVel = clampf(ev.impactSpeed / 2.6f, 0.24f, 1.0f);
            setFreq(2720.0f * pitchVar, 6180.0f * pitchVar, 9650.0f * pitchVar, 13100.0f * pitchVar);
            v.amp = 0.62f * pinVel;
            v.env1 = 1.0f; v.env2 = 0.86f; v.env3 = 0.66f; v.env4 = 0.46f;
            v.decay1 = decayForMs(38.0f);
            v.decay2 = decayForMs(22.0f);
            v.decay3 = decayForMs(12.0f);
            v.decay4 = decayForMs(7.0f);
            v.duration = 0.060f;
            break;
        }

        case MaterialPair::SteelSteelBall: {
            // Razor-crisp steel-on-steel pachinko ball clack transient
            float ballVel = clampf(ev.impactSpeed / 2.6f, 0.26f, 1.0f);
            setFreq(4380.0f * pitchVar, 8200.0f * pitchVar, 11900.0f * pitchVar, 14600.0f * pitchVar);
            v.amp = 0.70f * ballVel;
            v.env1 = 1.0f; v.env2 = 0.92f; v.env3 = 0.74f; v.env4 = 0.52f;
            v.decay1 = decayForMs(26.0f);
            v.decay2 = decayForMs(16.0f);
            v.decay3 = decayForMs(9.0f);
            v.decay4 = decayForMs(5.0f);
            v.duration = 0.048f;
            break;
        }

        case MaterialPair::SteelGlass:
            setFreq(1380.0f * pitchVar, 3260.0f * pitchVar, 6550.0f * pitchVar);
            v.amp = 0.42f * velGain;
            v.env1 = 1.0f; v.env2 = 0.60f; v.env3 = 0.30f;
            v.decay1 = decayForMs(28.0f);
            v.decay2 = decayForMs(15.0f);
            v.decay3 = decayForMs(8.0f);
            v.duration = 0.045f;
            break;

        case MaterialPair::SteelRail:
            setFreq(1620.0f * pitchVar, 3780.0f * pitchVar, 6350.0f * pitchVar);
            v.amp = 0.32f * velGain;
            v.env1 = 1.0f; v.env2 = 0.52f; v.env3 = 0.26f;
            v.decay1 = decayForMs(26.0f);
            v.decay2 = decayForMs(14.0f);
            v.decay3 = decayForMs(8.0f);
            v.duration = 0.040f;
            break;

        case MaterialPair::SteelAcrylic:
            setFreq(480.0f * pitchVar, 1220.0f * pitchVar, 2420.0f * pitchVar);
            v.amp = 0.30f * velGain;
            v.env1 = 1.0f; v.env2 = 0.44f; v.env3 = 0.22f;
            v.decay1 = decayForMs(22.0f);
            v.decay2 = decayForMs(11.0f);
            v.decay3 = decayForMs(6.0f);
            v.duration = 0.035f;
            break;

        case MaterialPair::SteelWindmill:
            setFreq(1120.0f * pitchVar, 2780.0f * pitchVar, 5150.0f * pitchVar);
            v.amp = 0.40f * velGain;
            v.env1 = 1.0f; v.env2 = 0.70f; v.env3 = 0.36f;
            v.decay1 = decayForMs(20.0f);
            v.decay2 = decayForMs(12.0f);
            v.decay3 = decayForMs(6.0f);
            v.duration = 0.035f;
            break;

        case MaterialPair::SolenoidLaunch:
            setFreq(135.0f + seed01 * 55.0f, 920.0f, 3650.0f);
            v.amp = 0.54f;
            v.env1 = 1.0f; v.env2 = 0.52f; v.env3 = 0.42f;
            v.decay1 = decayForMs(42.0f);
            v.decay2 = decayForMs(16.0f);
            v.decay3 = decayForMs(7.0f);
            v.duration = 0.060f;
            break;

        case MaterialPair::PocketHeso: {
            // Denchu (x > 0.08) gets a crisp bright right-panned variant!
            float denchuLift = (ev.x > 0.08f) ? 1.12246f : 1.0f;
            setFreq(1046.5f * denchuLift, 1567.98f * denchuLift, 2637.02f * denchuLift, 3135.96f * denchuLift);
            v.amp = 0.64f;
            v.env1 = 1.0f; v.env2 = 0.88f; v.env3 = 0.62f; v.env4 = 0.42f;
            v.decay1 = decayForMs(250.0f);
            v.decay2 = decayForMs(210.0f);
            v.decay3 = decayForMs(165.0f);
            v.decay4 = decayForMs(110.0f);
            v.duration = 0.29f;
            break;
        }

        case MaterialPair::PocketVZone:
            if (v.theme == 12) {
                // VALKYRIE_TRANCE: High-tech plasma lock-on cyber-trance chime (A5 -> E6 -> A6 octave bloom!)
                v.inc1 = (880.000f * 0.9955f) / sampleRate_;
                v.inc2 = (880.000f * 1.0045f) / sampleRate_;
                v.amp = 0.84f;
                v.env1 = 1.0f;   // Plasma supersaw lock-on bloom
                v.env2 = 0.94f;  // Rising cyber-chime steps
                v.env3 = 0.88f;  // Radiant A6 stereo halo
                v.env4 = 1.0f;   // Laser FM brightness transient
                v.decay1 = decayForMs(560.0f);
                v.decay2 = decayForMs(480.0f);
                v.decay3 = decayForMs(440.0f);
                v.decay4 = decayForMs(160.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.52f;
                v.duration = 0.60f;
            } else if (v.theme == 13) {
                // PHARAOH_SWING: Royal V-Zone golden Hijaz brass bloom + 3-step oud & zill celebration!
                v.inc1 = (587.330f * 0.9960f) / sampleRate_;  // D5 warm brass L (0..1 phase)
                v.inc2 = (587.330f * 1.0040f) / sampleRate_;  // D5 warm brass R (0..1 phase)
                v.amp = 0.84f;
                v.env1 = 1.0f;   // Warm D-Hijaz brass section bloom
                v.env2 = 0.96f;  // Rising 3-step oud & golden bell chime (D5 -> F#5 -> D6)
                v.env3 = 0.90f;  // Warm darbuka doum + golden zill ring
                v.env4 = 1.0f;   // Brass bell brightness transient
                v.decay1 = decayForMs(580.0f);
                v.decay2 = decayForMs(500.0f);
                v.decay3 = decayForMs(420.0f);
                v.decay4 = decayForMs(170.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.52f;
                v.duration = 0.62f;
            } else if (v.theme == 14) {
                // PRISM_AURORA: Sparkling Hologram Prism V-Zone Crystal Chime (F#5 -> C#6 -> F#6!)
                v.inc1 = (739.989f * 0.9958f) / sampleRate_;
                v.inc2 = (739.989f * 1.0042f) / sampleRate_;
                v.amp = 0.84f;
                v.env1 = 1.0f;
                v.env2 = 0.94f;
                v.env3 = 0.88f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(560.0f);
                v.decay2 = decayForMs(480.0f);
                v.decay3 = decayForMs(440.0f);
                v.decay4 = decayForMs(160.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.54f;
                v.duration = 0.60f;
            } else if (v.theme == 15) {
                // ABYSSAL_TIDE: Bioluminescent Deep-Sea Sonar V-Zone Lock-On (C#5 -> G#5 -> C#6!)
                v.inc1 = (554.365f * 0.9960f) / sampleRate_;
                v.inc2 = (554.365f * 1.0040f) / sampleRate_;
                v.amp = 0.84f;
                v.env1 = 1.0f;
                v.env2 = 0.96f;
                v.env3 = 0.90f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(580.0f);
                v.decay2 = decayForMs(500.0f);
                v.decay3 = decayForMs(440.0f);
                v.decay4 = decayForMs(170.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.54f;
                v.duration = 0.62f;
            } else if (v.theme == 16) {
                // SOLAR_HYMN: Radiant F-Lydian Golden Brass & Celestial Harp V-Zone Lock-On (F5 -> B5 -> F6!)
                v.inc1 = (698.456f * 0.9958f) / sampleRate_;
                v.inc2 = (698.456f * 1.0042f) / sampleRate_;
                v.amp = 0.84f;
                v.env1 = 1.0f;
                v.env2 = 0.96f;
                v.env3 = 0.90f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(580.0f);
                v.decay2 = decayForMs(500.0f);
                v.decay3 = decayForMs(440.0f);
                v.decay4 = decayForMs(170.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.56f;
                v.duration = 0.62f;
            } else if (v.theme == 17) {
                // CYBER_KRUUN: Neon Arcade Kruun Glitch-Funk V-Zone Lock-On (G5 -> D6 -> G6!)
                v.inc1 = (783.991f * 0.9955f) / sampleRate_;
                v.inc2 = (783.991f * 1.0045f) / sampleRate_;
                v.amp = 0.84f;
                v.env1 = 1.0f;
                v.env2 = 0.96f;
                v.env3 = 0.90f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(560.0f);
                v.decay2 = decayForMs(480.0f);
                v.decay3 = decayForMs(420.0f);
                v.decay4 = decayForMs(160.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.56f;
                v.duration = 0.60f;
            } else {
                setFreq(980.0f, 1960.0f, 2940.0f, 3920.0f);
                v.amp = 0.82f;
                v.env1 = 1.0f; v.env2 = 0.92f; v.env3 = 0.78f; v.env4 = 0.56f;
                v.decay1 = decayForMs(560.0f);
                v.decay2 = decayForMs(490.0f);
                v.decay3 = decayForMs(400.0f);
                v.decay4 = decayForMs(260.0f);
                v.sweepRate = 2.5f;
                v.duration = 0.62f;
            }
            break;

        case MaterialPair::SakiBareAlert:
            // Theme-distinct high-dopamine Saki-Bare signature alerts:
            // 0: Onigakari2 — Iconic crystal-FM "ポキューン!!"
            // 1: EvaImpact — Crisp dual-tone harmonic "IMPACT FLASH!!" chime
            // 2: GaroGold — Roaring metallic brass chord burst
            // 3: OceanParadise — Cheerful bright double-chirp "キュイン・キュイン!!" hibiscus sparkle
            // 4: NeonCyber — Laser-chord harmonic sweep
            // 5: HanemonoClassic — Mechanical brass parlor bell + silver-ball cascade ("チーン・ジャラジャラ!!")
            // 6: HaouFist — Heavy stadium thunder gong + blazing electric guitar harmonic dive-up
            // 7: LupinFunk — Mechanical steel trigger-cock click + explosive gold brass horn stab!
            // 8: SengokuZan — Kabuki Hyoshigi double-crack + razor Katana unsheathing sweep + O-Daiko war drum boom!
            // 9: StellarAngel — Shimmering Golden Harp upward glissando + resonant Cathedral Bell chime + warm celestial sub-swell!
            // 10: RaijinGod — Sub-bass thunder thump + crackling electric Tesla-coil plasma arc sweep + high-voltage chime!
            // 11: DragonPhoenix — Seismic Dragon Roar sub-brass rumble + shimmering rising Phoenix crystal chime cascade + imperial gong!
            // 12: ValkyrieTrance — Plasma-Wing Ignition Sweep + thruster sub-booster + A-major laser lock-on chime!
            // 13: PharaohSwing — Egyptian Golden Temple Gong + Darbuka Doum-Tek snap + D Hijaz Oud Glissando + Big-Band Horn Stab!
            v.panL = 0.707f;
            v.panR = 0.707f;
            v.stereoSpread = 0.48f;
            if (v.theme == 1) {
                // EVA_IMPACT: crisp dual-tone harmonic IMPACT FLASH!!
                v.amp = 0.76f;
                v.env1 = 1.0f;   // Industrial sub-impact
                v.env2 = 1.0f;   // Dual-tone fifth harmonic flash
                v.env3 = 0.85f;  // Metallic stereo ring halo
                v.env4 = 1.0f;   // Crisp FM brightness burst
                v.decay1 = decayForMs(220.0f);
                v.decay2 = decayForMs(1500.0f);
                v.decay3 = decayForMs(1700.0f);
                v.decay4 = decayForMs(190.0f);
                v.duration = 0.64f;
            } else if (v.theme == 2) {
                // GARO_GOLD: roaring metallic brass chord burst (D4 + A4 + F5 PolyBLEP brass + sub roar)
                v.amp = 0.76f;
                v.inc2 = 293.665f / sampleRate_;  // D4 brass saw (0..1 phase)
                v.inc3 = 440.000f / sampleRate_;  // A4 brass fifth saw
                v.inc4 = 698.456f / sampleRate_;  // F5 dark minor third saw
                v.env1 = 1.0f;   // Seismic wolf-roar sub
                v.env2 = 1.0f;   // Brass chord roar sustain
                v.env3 = 0.90f;  // Golden blade-ring shimmer
                v.env4 = 1.0f;   // Brass filter opening burst
                v.decay1 = decayForMs(340.0f);
                v.decay2 = decayForMs(1550.0f);
                v.decay3 = decayForMs(950.0f);
                v.decay4 = decayForMs(360.0f);
                v.duration = 0.70f;
            } else if (v.theme == 3) {
                // OCEAN_PARADISE: cheerful bright double-chirp "キュイン・キュイン!!" hibiscus sparkle
                v.amp = 0.72f;
                v.env1 = 0.85f;  // Sunny island pop thump
                v.env2 = 1.0f;   // Double-chirp bright carrier
                v.env3 = 0.82f;  // Hibiscus marimba-bell C-major sparkle
                v.env4 = 1.0f;   // Bright FM sparkle index
                v.decay1 = decayForMs(180.0f);
                v.decay2 = decayForMs(1400.0f);
                v.decay3 = decayForMs(1450.0f);
                v.decay4 = decayForMs(240.0f);
                v.duration = 0.62f;
            } else if (v.theme == 4) {
                // NEON_CYBER: laser-chord harmonic sweep
                v.amp = 0.75f;
                v.env1 = 1.0f;   // Tight cyber sub-drop
                v.env2 = 1.0f;   // Laser harmonic sweep + cyber chord
                v.env3 = 0.88f;  // High-tech stereo shimmer
                v.env4 = 1.0f;   // Laser FM resonance envelope
                v.decay1 = decayForMs(210.0f);
                v.decay2 = decayForMs(1500.0f);
                v.decay3 = decayForMs(1600.0f);
                v.decay4 = decayForMs(220.0f);
                v.duration = 0.65f;
            } else if (v.theme == 5) {
                // HANEMONO_CLASSIC: nostalgic mechanical brass parlor bell + silver-ball cascade ("チーン・ジャラジャラ!!")
                v.amp = 0.76f;
                v.env1 = 1.0f;   // Mechanical bell striker hammer clack
                v.env2 = 1.0f;   // Singing brass parlor bell (F6 + inharmonic partials)
                v.env3 = 0.92f;  // Cascading silver-ball tray shimmer ("ジャラジャラ!!")
                v.env4 = 1.0f;   // Initial striker metallic brightness
                v.decay1 = decayForMs(140.0f);
                v.decay2 = decayForMs(1700.0f);
                v.decay3 = decayForMs(1450.0f);
                v.decay4 = decayForMs(220.0f);
                v.stereoSpread = 0.52f;
                v.duration = 0.72f;
            } else if (v.theme == 6) {
                // HAOU_FIST: Heavy stadium thunder gong + blazing electric guitar harmonic dive-up!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Stadium thunder gong sub-boom
                v.env2 = 1.0f;   // Bronze inharmonic gong resonance
                v.env3 = 1.0f;   // Electric guitar pinch-harmonic scream
                v.env4 = 1.0f;   // Initial bronze strike / overdrive bite
                v.decay1 = decayForMs(420.0f);
                v.decay2 = decayForMs(1750.0f);
                v.decay3 = decayForMs(1600.0f);
                v.decay4 = decayForMs(320.0f);
                v.stereoSpread = 0.55f;
                v.duration = 0.78f;
            } else if (v.theme == 7) {
                // LUPIN_FUNK: Mechanical steel trigger-cock double-click + explosive gold brass horn stab!
                v.amp = 0.78f;
                v.inc2 = 293.665f / sampleRate_;  // D4 trombone punch (0..1 phase)
                v.inc3 = 523.251f / sampleRate_;  // C5 minor-7th alto/trumpet (0..1 phase)
                v.inc4 = 698.456f / sampleRate_;  // F5 sharp-9th/minor-3rd lead brass (0..1 phase)
                v.env1 = 1.0f;   // Brass stab chest-thump sub
                v.env2 = 1.0f;   // Explosive gold brass horn sustain
                v.env3 = 0.92f;  // Brass upper-harmonic sparkle
                v.env4 = 1.0f;   // Brass formant bloom envelope
                v.decay1 = decayForMs(290.0f);
                v.decay2 = decayForMs(1650.0f);
                v.decay3 = decayForMs(980.0f);
                v.decay4 = decayForMs(340.0f);
                v.stereoSpread = 0.54f;
                v.duration = 0.72f;
            } else if (v.theme == 8) {
                // SENGOKU_ZAN: Kabuki Hyoshigi double-crack ("カァッ!!") + Katana steel sweep ("シャキーン!!") + O-Daiko boom!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Thunderous 52 Hz O-Daiko war drum body
                v.env2 = 1.0f;   // Razor Katana steel sweep & tempered blade ring
                v.env3 = 0.92f;  // High forged-steel shimmer halo
                v.env4 = 1.0f;   // Scabbard draw hiss envelope
                v.decay1 = decayForMs(1350.0f);
                v.decay2 = decayForMs(950.0f);
                v.decay3 = decayForMs(780.0f);
                v.decay4 = decayForMs(280.0f);
                v.stereoSpread = 0.56f;
                v.duration = 0.78f;
            } else if (v.theme == 9) {
                // STELLAR_ANGEL: Shimmering Golden Harp upward glissando + resonant Cathedral Bell chime + warm celestial sub-swell!
                v.amp = 0.76f;
                v.env1 = 1.0f;   // Warm E1/E2 celestial cathedral organ-pedal sub-swell
                v.env2 = 1.0f;   // Resonant bronze Cathedral Bell chime sustain
                v.env3 = 0.94f;  // Golden harp glissando shimmer tail
                v.env4 = 1.0f;   // Bell strike brilliance / harmonic sheen
                v.decay1 = decayForMs(1350.0f);
                v.decay2 = decayForMs(1650.0f);
                v.decay3 = decayForMs(1150.0f);
                v.decay4 = decayForMs(340.0f);
                v.stereoSpread = 0.56f;
                v.duration = 0.80f;
            } else if (v.theme == 10) {
                // RAIJIN_GOD: Sub-bass thunder thump + crackling electric Tesla-coil plasma arc sweep + high-voltage chime!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Seismic 34 Hz thunder sub-bass thump
                v.env2 = 1.0f;   // Crackling electric Tesla-coil plasma arc sweep
                v.env3 = 0.94f;  // High-voltage D6/A6 crystalline electric chime halo
                v.env4 = 1.0f;   // Tesla FM plasma bite index
                v.decay1 = decayForMs(460.0f);
                v.decay2 = decayForMs(1250.0f);
                v.decay3 = decayForMs(1600.0f);
                v.decay4 = decayForMs(260.0f);
                v.stereoSpread = 0.58f;
                v.duration = 0.78f;
            } else if (v.theme == 11) {
                // DRAGON_PHOENIX: Seismic Dragon Roar sub-brass rumble + shimmering rising Phoenix crystal chime cascade + imperial gong!
                v.amp = 0.78f;
                v.inc2 = 41.203f / sampleRate_;   // E1 Dragon sub-brass growl saw (0..1 phase)
                v.inc3 = 61.735f / sampleRate_;   // B1 Dragon fifth sub-brass growl saw (0..1 phase)
                v.env1 = 1.0f;   // Seismic Dragon Roar sub-brass chest rumble
                v.env2 = 1.0f;   // Imperial Temple Gong bronze resonance sustain
                v.env3 = 0.96f;  // Shimmering rising Phoenix crystal chime cascade & halo
                v.env4 = 1.0f;   // Gong strike & Dragon brass filter bloom
                v.decay1 = decayForMs(680.0f);
                v.decay2 = decayForMs(1650.0f);
                v.decay3 = decayForMs(1550.0f);
                v.decay4 = decayForMs(340.0f);
                v.stereoSpread = 0.60f;
                v.duration = 0.80f;
            } else if (v.theme == 12) {
                // VALKYRIE_TRANCE: Plasma-Wing Ignition Sweep + thruster sub-booster + A-major laser lock-on chime!
                v.amp = 0.78f;
                v.inc2 = (880.000f * 0.9950f) / sampleRate_;  // A5 stereo supersaw lock-on left (0..1 phase)
                v.inc3 = (880.000f * 1.0050f) / sampleRate_;  // A5 stereo supersaw lock-on right (0..1 phase)
                v.env1 = 1.0f;   // Tight 38 Hz plasma booster sub-drop
                v.env2 = 1.0f;   // Soaring laser-trance plasma ignition sweep (480 -> 2880 Hz)
                v.env3 = 0.96f;  // Rising 6-note Valkyrie plasma lock-on chime & cyber halo
                v.env4 = 1.0f;   // Plasma FM laser sheen & ion air-sweep envelope
                v.decay1 = decayForMs(420.0f);
                v.decay2 = decayForMs(1350.0f);
                v.decay3 = decayForMs(1550.0f);
                v.decay4 = decayForMs(280.0f);
                v.stereoSpread = 0.60f;
                v.duration = 0.78f;
            } else if (v.theme == 13) {
                // PHARAOH_SWING: Egyptian Golden Temple Gong + Darbuka Doum-Tek + 6-note D Hijaz Oud Glissando +
                // explosive Hijaz Big-Band Brass Horn Stab!
                v.amp = 0.78f;
                v.inc2 = 293.665f / sampleRate_;  // D4 brass trombone root (0..1 phase)
                v.inc3 = 369.994f / sampleRate_;  // F#4 Hijaz major 3rd horn (0..1 phase)
                v.inc4 = 622.254f / sampleRate_;  // Eb5 exotic Hijaz flat-9 horn (0..1 phase)
                v.env1 = 1.0f;   // Golden Gong + Darbuka Doum low resonance
                v.env2 = 1.0f;   // Explosive Hijaz Big-Band Brass Horn sustain
                v.env3 = 0.96f;  // 6-note D Hijaz Oud Glissando & golden zill shimmer
                v.env4 = 1.0f;   // Brass bell bloom & gong strike brightness
                v.decay1 = decayForMs(680.0f);
                v.decay2 = decayForMs(1500.0f);
                v.decay3 = decayForMs(1400.0f);
                v.decay4 = decayForMs(320.0f);
                v.stereoSpread = 0.58f;
                v.duration = 0.78f;
            } else if (v.theme == 14) {
                // PRISM_AURORA: Hologram Prism Euro-Dance Saki-Bare — chest-slam sub-drop +
                // crystal prism FM starburst + 6-note F#m/A/D/E aurora bell cascade!
                v.amp = 0.78f;
                v.inc2 = (880.000f * 0.9950f) / sampleRate_;  // A5 stereo supersaw prism bloom L
                v.inc3 = (880.000f * 1.0050f) / sampleRate_;  // A5 stereo supersaw prism bloom R
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(440.0f);
                v.decay2 = decayForMs(1400.0f);
                v.decay3 = decayForMs(1550.0f);
                v.decay4 = decayForMs(290.0f);
                v.stereoSpread = 0.60f;
                v.duration = 0.78f;
            } else if (v.theme == 15) {
                // ABYSSAL_TIDE: Deep-Sea Melodic DnB Saki-Bare — seismic ocean pressure sub-drop +
                // resonant bioluminescent sonar ping + 6-note C#m/Em melodic chime surge!
                v.amp = 0.78f;
                v.inc2 = 69.296f / sampleRate_;  // C#2 deep-sea sub-reese growl L
                v.inc3 = 69.700f / sampleRate_;  // C#2 deep-sea sub-reese growl R
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(560.0f);
                v.decay2 = decayForMs(1450.0f);
                v.decay3 = decayForMs(1580.0f);
                v.decay4 = decayForMs(310.0f);
                v.stereoSpread = 0.60f;
                v.duration = 0.78f;
            } else if (v.theme == 16) {
                // SOLAR_HYMN: Festival Taiko Solar Sub-Slam + Radiant F-Lydian Golden Brass Blast +
                // 6-note ascending celestial harp glissando!
                v.amp = 0.78f;
                v.inc2 = (349.228f * 0.9954f) / sampleRate_;  // F4 Lydian golden brass L
                v.inc3 = (493.883f * 1.0046f) / sampleRate_;  // B4 Lydian #4 shimmer brass R
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(580.0f);
                v.decay2 = decayForMs(1480.0f);
                v.decay3 = decayForMs(1580.0f);
                v.decay4 = decayForMs(310.0f);
                v.stereoSpread = 0.60f;
                v.duration = 0.78f;
            } else if (v.theme == 17) {
                // CYBER_KRUUN: Bouncy Slap-Sub Funk Drop + Vocoder Resonant Neon Stab +
                // 6-note G-Dorian electric arcade glitch-blip surge!
                v.amp = 0.78f;
                v.inc2 = (391.995f * 0.9950f) / sampleRate_;  // G4 vocoder synth stab L
                v.inc3 = (587.330f * 1.0050f) / sampleRate_;  // D5 vocoder synth stab R
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(460.0f);
                v.decay2 = decayForMs(1380.0f);
                v.decay3 = decayForMs(1500.0f);
                v.decay4 = decayForMs(290.0f);
                v.stereoSpread = 0.60f;
                v.duration = 0.78f;
            } else {
                // Theme 0 (flagship): Massive 110->36Hz sub-drop + twin harmonic laser sweep + bright parlor chime ring!
                v.amp = 0.80f;
                v.env1 = 1.0f;   // Sub-bass chest thump envelope
                v.env2 = 1.0f;   // Twin harmonic laser sweep carrier envelope
                v.env3 = 0.92f;  // Loud bright stereo parlor chime ring tail
                v.env4 = 1.0f;   // FM brightness index envelope
                v.decay1 = decayForMs(340.0f);
                v.decay2 = decayForMs(1850.0f);
                v.decay3 = decayForMs(2050.0f);
                v.decay4 = decayForMs(320.0f);
                v.stereoSpread = 0.52f;
                v.duration = 0.78f;
            }
            // Parlor loudness boost across all 18 distinct Saki-Bare signatures
            v.amp = std::min(1.02f, v.amp * 1.28f);
            break;

        case MaterialPair::BlackoutPuchun:
            if (v.theme == 12) {
                // VALKYRIE_TRANCE: High-tech plasma reactor turbine spin-down (1480 Hz -> 38 Hz) + digital breaker snap!
                v.amp = 0.92f;
                v.env1 = 1.0f;   // Plasma turbine spin-down carrier
                v.env2 = 0.88f;  // High-tech harmonic FM turbine whine
                v.env3 = 0.72f;  // Crisp digital arc breaker static snap
                v.env4 = 0.92f;  // FM plasma index collapse
                v.decay1 = decayForMs(180.0f);
                v.decay2 = decayForMs(130.0f);
                v.decay3 = decayForMs(72.0f);
                v.decay4 = decayForMs(95.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.45f;
                v.duration = 0.195f;
            } else if (v.theme == 13) {
                // PHARAOH_SWING: Pharaoh Tomb Seal — Golden Gong choke pitch-drop (1174 Hz -> 36.7 Hz) +
                // crisp Darbuka Tek rim snap + dry desert sand-seal hiss!
                v.amp = 0.92f;
                v.env1 = 1.0f;   // Golden gong / muted-horn choke collapse
                v.env2 = 0.90f;  // Warm 2nd/3rd bronze overtone collapse
                v.env3 = 0.74f;  // Desert sand-seal & darbuka tek crack
                v.env4 = 0.94f;  // Bronze gong choke transient
                v.decay1 = decayForMs(185.0f);
                v.decay2 = decayForMs(135.0f);
                v.decay3 = decayForMs(78.0f);
                v.decay4 = decayForMs(95.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.46f;
                v.duration = 0.195f;
            } else if (v.theme == 14) {
                // PRISM_AURORA: Hologram Prism De-Sync Pitch Drop (1580 Hz -> 38 Hz) + crystal static snap!
                v.amp = 0.92f;
                v.env1 = 1.0f;
                v.env2 = 0.88f;
                v.env3 = 0.72f;
                v.env4 = 0.92f;
                v.decay1 = decayForMs(182.0f);
                v.decay2 = decayForMs(132.0f);
                v.decay3 = decayForMs(74.0f);
                v.decay4 = decayForMs(95.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.46f;
                v.duration = 0.195f;
            } else if (v.theme == 15) {
                // ABYSSAL_TIDE: Deep-Sea Trench Pressure Seal — Sonar Pitch Collapse (1240 Hz -> 34 Hz)!
                v.amp = 0.92f;
                v.env1 = 1.0f;
                v.env2 = 0.90f;
                v.env3 = 0.74f;
                v.env4 = 0.94f;
                v.decay1 = decayForMs(185.0f);
                v.decay2 = decayForMs(135.0f);
                v.decay3 = decayForMs(78.0f);
                v.decay4 = decayForMs(95.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.48f;
                v.duration = 0.195f;
            } else if (v.theme == 16) {
                // SOLAR_HYMN: Solar Eclipse Choke — Golden Temple Gong Pitch Collapse (1396 Hz -> 38 Hz)!
                v.amp = 0.92f;
                v.env1 = 1.0f;
                v.env2 = 0.90f;
                v.env3 = 0.74f;
                v.env4 = 0.94f;
                v.decay1 = decayForMs(185.0f);
                v.decay2 = decayForMs(135.0f);
                v.decay3 = decayForMs(76.0f);
                v.decay4 = decayForMs(95.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.48f;
                v.duration = 0.195f;
            } else if (v.theme == 17) {
                // CYBER_KRUUN: Neon Arcade Power-Down Glitch Collapse (1568 Hz -> 36 Hz) + crisp static snap!
                v.amp = 0.92f;
                v.env1 = 1.0f;
                v.env2 = 0.88f;
                v.env3 = 0.74f;
                v.env4 = 0.92f;
                v.decay1 = decayForMs(182.0f);
                v.decay2 = decayForMs(132.0f);
                v.decay3 = decayForMs(74.0f);
                v.decay4 = decayForMs(95.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.48f;
                v.duration = 0.195f;
            } else {
                // Instant CRT/power-cut "プチュン…": 740 Hz -> 42 Hz pitch-drop + static snap in 180 ms
                v.amp = 0.90f;
                v.env1 = 1.0f;
                v.env2 = 0.72f;
                v.env3 = 0.52f;
                v.decay1 = decayForMs(175.0f);
                v.decay2 = decayForMs(125.0f);
                v.decay3 = decayForMs(75.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.duration = 0.19f;
            }
            break;

        case MaterialPair::RainbowUpgrade: {
            // pitchSeed < 0 -> Explosive triple-chirp "キュイン・キュイン・キュイン!!" siren + payout cascade
            // pitchSeed >= 0 -> Sparkling arpeggio note index (0..6)
            if (v.theme == 12) {
                if (ev.pitchSeed < 0.0f) {
                    v.param = -1.0f;
                    v.amp = 0.88f;
                    v.env1 = 1.0f;   // Twin crossing plasma-slash laser siren
                    v.env2 = 0.94f;  // High-tech harmonic overtone sheen
                    v.env3 = 0.88f;  // Crisp plasma-blade slash & coin cascade shimmer
                    v.env4 = 1.0f;   // Laser FM index bite
                    v.decay1 = decayForMs(680.0f);
                    v.decay2 = decayForMs(580.0f);
                    v.decay3 = decayForMs(460.0f);
                    v.decay4 = decayForMs(240.0f);
                    v.panL = 0.707f;
                    v.panR = 0.707f;
                    v.stereoSpread = 0.56f;
                    v.duration = 0.70f;
                } else {
                    int idx = std::max(0, std::min(6, static_cast<int>(std::lround(ev.pitchSeed))));
                    float f = kValkyrieRainbowArp7Hz[idx];
                    v.param = f;
                    v.inc1 = (f * 0.9955f) / sampleRate_;  // Stereo detuned plasma supersaw L (0..1)
                    v.inc2 = (f * 1.0045f) / sampleRate_;  // Stereo detuned plasma supersaw R (0..1)
                    v.amp = 0.70f;
                    v.env1 = 1.0f;   // Bright plasma-bell supersaw sustain
                    v.env2 = 0.92f;  // Crisp laser pluck harmonic sparkle
                    v.env3 = 0.76f;  // Upper octave trance glint
                    v.env4 = 1.0f;   // FM plasma onset bite
                    v.decay1 = decayForMs(340.0f);
                    v.decay2 = decayForMs(250.0f);
                    v.decay3 = decayForMs(185.0f);
                    v.decay4 = decayForMs(72.0f);
                    v.duration = 0.38f;
                }
            } else if (v.theme == 13) {
                if (ev.pitchSeed < 0.0f) {
                    // PHARAOH_SWING: Exotic Hijaz Double-Glissando Horn & Golden Sistrum Shimmer!
                    v.param = -1.0f;
                    v.amp = 0.88f;
                    v.env1 = 1.0f;   // Rising twin Hijaz brass-horn glissando
                    v.env2 = 0.94f;  // Warm golden octave brass overtone
                    v.env3 = 0.90f;  // Shimmering Egyptian golden sistrum / coin cascade sparkle
                    v.env4 = 1.0f;   // Brass lip-buzz brightness envelope
                    v.decay1 = decayForMs(680.0f);
                    v.decay2 = decayForMs(590.0f);
                    v.decay3 = decayForMs(480.0f);
                    v.decay4 = decayForMs(250.0f);
                    v.panL = 0.707f;
                    v.panR = 0.707f;
                    v.stereoSpread = 0.56f;
                    v.duration = 0.70f;
                } else {
                    // 7-note D Hijaz Golden Oud & Brass Bell Arpeggio (D5 -> Eb5 -> F#5 -> A5 -> Bb5 -> D6 -> F#6!)
                    int idx = std::max(0, std::min(6, static_cast<int>(std::lround(ev.pitchSeed))));
                    float f = kPharaohRainbowArp7Hz[idx];
                    v.param = f;
                    v.inc1 = (f * 0.9982f) / sampleRate_;  // Double-course oud string A (0..1 phase)
                    v.inc2 = (f * 1.0018f) / sampleRate_;  // Double-course oud string B (0..1 phase)
                    v.amp = 0.72f;
                    v.env1 = 1.0f;   // Warm resonant oud double-course sustain
                    v.env2 = 0.92f;  // Golden chime 2x/3x brilliance
                    v.env3 = 0.78f;  // Shimmering zill upper glint
                    v.env4 = 1.0f;   // Crisp risha plectrum pluck onset
                    v.decay1 = decayForMs(350.0f);
                    v.decay2 = decayForMs(260.0f);
                    v.decay3 = decayForMs(195.0f);
                    v.decay4 = decayForMs(68.0f);
                    v.duration = 0.38f;
                }
            } else if (v.theme == 14) {
                if (ev.pitchSeed < 0.0f) {
                    v.param = -1.0f;
                    v.amp = 0.90f;
                    v.env1 = 1.0f;
                    v.env2 = 0.94f;
                    v.env3 = 0.90f;
                    v.env4 = 1.0f;
                    v.decay1 = decayForMs(680.0f);
                    v.decay2 = decayForMs(590.0f);
                    v.decay3 = decayForMs(480.0f);
                    v.decay4 = decayForMs(250.0f);
                    v.panL = 0.707f;
                    v.panR = 0.707f;
                    v.stereoSpread = 0.58f;
                    v.duration = 0.70f;
                } else {
                    int idx = std::max(0, std::min(6, static_cast<int>(std::lround(ev.pitchSeed))));
                    float f = kPrismRainbowArp7Hz[idx];
                    v.param = f;
                    v.inc1 = (f * 0.9955f) / sampleRate_;
                    v.inc2 = (f * 1.0045f) / sampleRate_;
                    v.amp = 0.72f;
                    v.env1 = 1.0f;
                    v.env2 = 0.92f;
                    v.env3 = 0.78f;
                    v.env4 = 1.0f;
                    v.decay1 = decayForMs(345.0f);
                    v.decay2 = decayForMs(255.0f);
                    v.decay3 = decayForMs(190.0f);
                    v.decay4 = decayForMs(72.0f);
                    v.duration = 0.38f;
                }
            } else if (v.theme == 15) {
                if (ev.pitchSeed < 0.0f) {
                    v.param = -1.0f;
                    v.amp = 0.90f;
                    v.env1 = 1.0f;
                    v.env2 = 0.94f;
                    v.env3 = 0.90f;
                    v.env4 = 1.0f;
                    v.decay1 = decayForMs(680.0f);
                    v.decay2 = decayForMs(590.0f);
                    v.decay3 = decayForMs(480.0f);
                    v.decay4 = decayForMs(250.0f);
                    v.panL = 0.707f;
                    v.panR = 0.707f;
                    v.stereoSpread = 0.58f;
                    v.duration = 0.70f;
                } else {
                    int idx = std::max(0, std::min(6, static_cast<int>(std::lround(ev.pitchSeed))));
                    float f = kAbyssalRainbow7Hz[idx];
                    v.param = f;
                    v.inc1 = (f * 0.9960f) / sampleRate_;
                    v.inc2 = (f * 1.0040f) / sampleRate_;
                    v.amp = 0.72f;
                    v.env1 = 1.0f;
                    v.env2 = 0.92f;
                    v.env3 = 0.78f;
                    v.env4 = 1.0f;
                    v.decay1 = decayForMs(350.0f);
                    v.decay2 = decayForMs(260.0f);
                    v.decay3 = decayForMs(195.0f);
                    v.decay4 = decayForMs(72.0f);
                    v.duration = 0.38f;
                }
            } else if (v.theme == 16) {
                if (ev.pitchSeed < 0.0f) {
                    // SOLAR_HYMN: Radiant Twin Lydian Solar-Horn & Taiko Sub-Drop Upgrade Siren!
                    v.param = -1.0f;
                    v.amp = 0.90f;
                    v.env1 = 1.0f;
                    v.env2 = 0.94f;
                    v.env3 = 0.90f;
                    v.env4 = 1.0f;
                    v.decay1 = decayForMs(680.0f);
                    v.decay2 = decayForMs(590.0f);
                    v.decay3 = decayForMs(480.0f);
                    v.decay4 = decayForMs(250.0f);
                    v.panL = 0.707f;
                    v.panR = 0.707f;
                    v.stereoSpread = 0.58f;
                    v.duration = 0.70f;
                } else {
                    int idx = std::max(0, std::min(6, static_cast<int>(std::lround(ev.pitchSeed))));
                    float f = kSolarRainbow7Hz[idx];
                    v.param = f;
                    v.inc1 = (f * 0.9958f) / sampleRate_;
                    v.inc2 = (f * 1.0042f) / sampleRate_;
                    v.amp = 0.72f;
                    v.env1 = 1.0f;
                    v.env2 = 0.92f;
                    v.env3 = 0.78f;
                    v.env4 = 1.0f;
                    v.decay1 = decayForMs(355.0f);
                    v.decay2 = decayForMs(260.0f);
                    v.decay3 = decayForMs(195.0f);
                    v.decay4 = decayForMs(72.0f);
                    v.duration = 0.38f;
                }
            } else if (v.theme == 17) {
                if (ev.pitchSeed < 0.0f) {
                    // CYBER_KRUUN: Dual Electric Arcade Glitch-Funk Siren & Neon Sub-Pop!
                    v.param = -1.0f;
                    v.amp = 0.90f;
                    v.env1 = 1.0f;
                    v.env2 = 0.94f;
                    v.env3 = 0.90f;
                    v.env4 = 1.0f;
                    v.decay1 = decayForMs(680.0f);
                    v.decay2 = decayForMs(585.0f);
                    v.decay3 = decayForMs(470.0f);
                    v.decay4 = decayForMs(245.0f);
                    v.panL = 0.707f;
                    v.panR = 0.707f;
                    v.stereoSpread = 0.58f;
                    v.duration = 0.70f;
                } else {
                    int idx = std::max(0, std::min(6, static_cast<int>(std::lround(ev.pitchSeed))));
                    float f = kCyberKruunRainbow7Hz[idx];
                    v.param = f;
                    v.inc1 = (f * 0.9954f) / sampleRate_;
                    v.inc2 = (f * 1.0046f) / sampleRate_;
                    v.amp = 0.72f;
                    v.env1 = 1.0f;
                    v.env2 = 0.92f;
                    v.env3 = 0.78f;
                    v.env4 = 1.0f;
                    v.decay1 = decayForMs(345.0f);
                    v.decay2 = decayForMs(255.0f);
                    v.decay3 = decayForMs(190.0f);
                    v.decay4 = decayForMs(70.0f);
                    v.duration = 0.38f;
                }
            } else if (ev.pitchSeed < 0.0f) {
                v.param = -1.0f;
                v.amp = 0.90f;
                v.env1 = 1.0f;
                v.env2 = 0.92f;
                v.env3 = 0.85f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(680.0f);
                v.decay2 = decayForMs(580.0f);
                v.decay3 = decayForMs(460.0f);
                v.decay4 = decayForMs(260.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.56f;
                v.duration = 0.72f;
            } else {
                int idx = std::max(0, std::min(6, static_cast<int>(std::lround(ev.pitchSeed))));
                float f = kRainbowArpHz[idx];
                setFreq(f, f * 2.0f, f * 3.004f, f * 2.756f);
                v.param = f;
                v.amp = 0.70f;
                v.env1 = 1.0f;
                v.env2 = 0.90f;
                v.env3 = 0.70f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(340.0f);
                v.decay2 = decayForMs(260.0f);
                v.decay3 = decayForMs(190.0f);
                v.decay4 = decayForMs(75.0f);
                v.duration = 0.38f;
            }
            break;
        }

        case MaterialPair::ShutterSlam:
            if (v.theme == 12) {
                // VALKYRIE_TRANCE: Orbital Hangar Blast-Door Hydraulic Slam + titanium sub + cyber lock-in ping!
                setFreq(554.365f, 1318.510f, 1760.000f, 2637.020f);
                v.amp = 0.76f;
                v.env1 = 1.0f;   // Titanium bulkhead sub-slam
                v.env2 = 0.94f;  // Pneumatic hydraulic air hiss & titanium clang
                v.env3 = 0.86f;  // Dual-stage bulkhead ring
                v.env4 = 0.88f;  // High-tech cyber lock-in confirmation ping
                v.decay1 = decayForMs(185.0f);
                v.decay2 = decayForMs(240.0f);
                v.decay3 = decayForMs(310.0f);
                v.decay4 = decayForMs(220.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.48f;
                v.duration = 0.36f;
            } else if (v.theme == 13) {
                // PHARAOH_SWING: Heavy Pyramid Stone Vault Door Slam + Sandstone Grind + Golden Scarab Gong Ring!
                setFreq(587.330f, 880.000f, 1244.508f, 1479.978f);  // D5, A5, Eb6, F#6 golden tomb ring
                v.amp = 0.76f;
                v.env1 = 1.0f;   // Seismic limestone slab sub-thud
                v.env2 = 0.94f;  // Heavy stone-grind & vault latch clang
                v.env3 = 0.88f;  // Golden scarab lock Hijaz chime ring
                v.env4 = 0.86f;  // High golden gong shimmer overtone
                v.decay1 = decayForMs(210.0f);
                v.decay2 = decayForMs(260.0f);
                v.decay3 = decayForMs(340.0f);
                v.decay4 = decayForMs(240.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.50f;
                v.duration = 0.38f;
            } else if (v.theme == 14) {
                // PRISM_AURORA: Crystal Prism Gate Slam + rainbow harmonic lock ping
                setFreq(739.989f, 1479.978f, 2217.461f, 3520.000f);
                v.amp = 0.76f;
                v.env1 = 1.0f;
                v.env2 = 0.94f;
                v.env3 = 0.88f;
                v.env4 = 0.88f;
                v.decay1 = decayForMs(190.0f);
                v.decay2 = decayForMs(245.0f);
                v.decay3 = decayForMs(320.0f);
                v.decay4 = decayForMs(230.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.50f;
                v.duration = 0.36f;
            } else if (v.theme == 15) {
                // ABYSSAL_TIDE: Deep-Sea Hydro-Bulkhead Slam + resonant sonar ping
                setFreq(554.365f, 1108.731f, 1661.219f, 2637.020f);
                v.amp = 0.76f;
                v.env1 = 1.0f;
                v.env2 = 0.94f;
                v.env3 = 0.88f;
                v.env4 = 0.88f;
                v.decay1 = decayForMs(210.0f);
                v.decay2 = decayForMs(260.0f);
                v.decay3 = decayForMs(335.0f);
                v.decay4 = decayForMs(240.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.50f;
                v.duration = 0.38f;
            } else if (v.theme == 16) {
                // SOLAR_HYMN: Sun Temple Bronze Gate Slam + Lydian golden gong ring
                setFreq(698.456f, 1396.913f, 1975.533f, 2793.826f);
                v.amp = 0.76f;
                v.env1 = 1.0f;
                v.env2 = 0.94f;
                v.env3 = 0.88f;
                v.env4 = 0.88f;
                v.decay1 = decayForMs(205.0f);
                v.decay2 = decayForMs(255.0f);
                v.decay3 = decayForMs(335.0f);
                v.decay4 = decayForMs(240.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.50f;
                v.duration = 0.38f;
            } else if (v.theme == 17) {
                // CYBER_KRUUN: Neon Arcade Shutter Slam + electric glitch-lock chime
                setFreq(783.991f, 1567.982f, 2349.318f, 3135.963f);
                v.amp = 0.76f;
                v.env1 = 1.0f;
                v.env2 = 0.94f;
                v.env3 = 0.88f;
                v.env4 = 0.88f;
                v.decay1 = decayForMs(190.0f);
                v.decay2 = decayForMs(245.0f);
                v.decay3 = decayForMs(320.0f);
                v.decay4 = decayForMs(230.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.50f;
                v.duration = 0.36f;
            } else {
                // Heavy metallic dual-door "ガシャッ!!" clang + metallic resonance ring
                setFreq(412.0f, 1095.0f, 2480.0f, 4310.0f);
                v.amp = 0.72f;
                v.env1 = 1.0f;   // Sub/low mechanical door thud
                v.env2 = 0.92f;  // Mid steel clang
                v.env3 = 0.78f;  // High metallic plate ring
                v.env4 = 0.65f;  // Shimmering latch overtone
                v.decay1 = decayForMs(160.0f);
                v.decay2 = decayForMs(240.0f);
                v.decay3 = decayForMs(290.0f);
                v.decay4 = decayForMs(180.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.40f;
                v.duration = 0.34f;
            }
            v.amp = std::min(0.98f, v.amp * 1.25f);
            break;

        case MaterialPair::LeftShootWarning:
            // Authentic real-machine 2-tone urgent parlor warning chime (880 Hz -> 660 Hz; zero std::exp)
            if (ev.pitchSeed < 0.5f) {
                setFreq(880.0f, 1760.0f, 2640.0f, 3520.0f);
                v.amp = 0.74f;
                v.env1 = 1.0f;
                v.env2 = 0.50f;
                v.env3 = 0.26f;
                v.env4 = 0.14f;
                v.decay1 = decayForMs(96.0f);
                v.decay2 = decayForMs(58.0f);
                v.decay3 = decayForMs(36.0f);
                v.decay4 = decayForMs(24.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.duration = 0.136f;
            } else {
                setFreq(660.0f, 1320.0f, 1980.0f, 2640.0f);
                v.amp = 0.78f;
                v.env1 = 1.0f;
                v.env2 = 0.48f;
                v.env3 = 0.24f;
                v.env4 = 0.12f;
                v.decay1 = decayForMs(155.0f);
                v.decay2 = decayForMs(92.0f);
                v.decay3 = decayForMs(54.0f);
                v.decay4 = decayForMs(34.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.duration = 0.220f;
            }
            break;

        case MaterialPair::PushMashTick: {
            // Rising pitch energy charge synth ("ドクン / ビシッ!"): param 0..1 -> 240 Hz..960 Hz
            float baseF = 240.0f + seed01 * 720.0f;
            v.param = baseF;
            setFreq(88.0f, baseF, baseF * 2.0f, baseF * 3.0f);
            v.amp = 0.66f + seed01 * 0.20f;
            v.env1 = 0.95f;
            v.env2 = 1.0f;
            v.env3 = 0.75f;
            v.env4 = 0.55f;
            v.decay1 = decayForMs(65.0f);
            v.decay2 = decayForMs(95.0f);
            v.decay3 = decayForMs(75.0f);
            v.decay4 = decayForMs(45.0f);
            v.duration = 0.115f;
            break;
        }

        case MaterialPair::ThroughGateZip:
            // Crisp neon high-tech pass-through laser-chime ("シュピッ!"): 1400 Hz -> 2800 Hz, 75 ms
            v.amp = 0.58f;
            v.env1 = 1.0f;
            v.env2 = 0.65f;
            v.env3 = 0.38f;
            v.decay1 = decayForMs(72.0f);
            v.decay2 = decayForMs(52.0f);
            v.decay3 = decayForMs(20.0f);
            v.duration = 0.078f;
            break;

        case MaterialPair::AttackerPayout: {
            // "ピロリン♪" Ascending Major Pentatonic Pitch Ladder (0..15)
            int step = 0;
            if (ev.pitchSeed < 0.0f) {
                // Auto-climb ladder for rapid physics-driven right-attacker captures
                if (samplesSinceAttacker_ > static_cast<int64_t>(sampleRate_ * 1.4f)) {
                    autoAttackerCombo_ = 0;
                } else {
                    autoAttackerCombo_ = std::min(15, autoAttackerCombo_ + 1);
                }
                samplesSinceAttacker_ = 0;
                step = autoAttackerCombo_;
            } else {
                step = std::max(0, std::min(15, static_cast<int>(std::lround(ev.pitchSeed))));
                autoAttackerCombo_ = step;
                samplesSinceAttacker_ = 0;
            }
            float targetF = kAttackerPentatonicHz[step];
            v.param = targetF;
            setFreq(targetF, targetF * 2.0f, targetF * 3.0f, targetF * 2.756f);
            v.amp = 0.64f + (static_cast<float>(step) / 15.0f) * 0.14f;
            v.env1 = 1.0f;
            v.env2 = 0.88f;
            v.env3 = 0.64f;
            v.env4 = 0.92f;
            v.decay1 = decayForMs(195.0f);
            v.decay2 = decayForMs(145.0f);
            v.decay3 = decayForMs(95.0f);
            v.decay4 = decayForMs(42.0f);
            v.duration = 0.22f;
            break;
        }

        case MaterialPair::FeverFanfare: {
            if (ev.pitchSeed < -1.5f && ev.pitchSeed > -5.0f) {
                // Explosive Tokyo Parlor Jackpot Ignition (Themes 0..6):
                // Pneumatic crash + sub-slam + rapid triple "キュインキュインキュイン!!" siren +
                // blinding white-noise riser + shimmering metallic coin/ball payout cascade!
                v.param = -2.0f;
                v.amp = 0.96f;
                v.env1 = 1.0f;   // Seismic cabinet sub-slam + crash
                v.env2 = 1.0f;   // Rapid triple ascending siren chirp
                v.env3 = 0.94f;  // Shimmering coin/ball payout cascade tail
                v.env4 = 1.0f;   // Riser & FM brilliance index
                v.decay1 = decayForMs(780.0f);
                v.decay2 = decayForMs(820.0f);
                v.decay3 = decayForMs(1150.0f);
                v.decay4 = decayForMs(360.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.86f;
                break;
            }
            if (v.theme == 17 && ev.pitchSeed < -20.0f) {
                // CYBER_KRUUN: Electric arcade glitch-funk blip arpeggio voice
                float ckF = -ev.pitchSeed;
                v.param = ev.pitchSeed;
                v.inc1 = (ckF * 0.9954f) / sampleRate_;
                v.inc2 = (ckF * 1.0046f) / sampleRate_;
                v.amp = 0.54f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.decay1 = decayForMs(420.0f);
                v.decay2 = decayForMs(72.0f);
                v.duration = 0.44f;
                break;
            }
            if (v.theme == 17 && ev.pitchSeed < 0.0f) {
                // CYBER_KRUUN: Arcade Kruun glitch power-up laser + breakbeat fill preamble
                v.param = -1.0f;
                v.amp = 0.96f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.92f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(1060.0f);
                v.decay2 = decayForMs(1320.0f);
                v.decay3 = decayForMs(960.0f);
                v.decay4 = decayForMs(240.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.74f;
                break;
            }
            if (v.theme == 17) {
                // CYBER_KRUUN: Electric Arcade Kruun Glitch-Funk Synthwave Fanfare chord!
                float ckChordF = (ev.pitchSeed > 20.0f) ? ev.pitchSeed : 391.995f;
                const bool isCkPickup = (ev.impactSpeed < 2.0f);
                v.param = ckChordF;
                v.inc1 = (ckChordF * 0.9942f) / sampleRate_;
                v.inc2 = (ckChordF * 0.9982f) / sampleRate_;
                v.inc3 = (ckChordF * 1.0018f) / sampleRate_;
                v.inc4 = (ckChordF * 1.0058f) / sampleRate_;
                v.amp = isCkPickup ? 0.52f : 0.56f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.90f;
                v.decay1 = decayForMs(isCkPickup ? 235.0f : 1500.0f);
                v.decay2 = decayForMs(isCkPickup ? 115.0f : 370.0f);
                v.decay3 = decayForMs(isCkPickup ? 175.0f : 1100.0f);
                v.stereoSpread = 0.60f;
                v.duration = isCkPickup ? 0.160f : 0.88f;
                break;
            }
            if (v.theme == 16 && ev.pitchSeed < -20.0f) {
                // SOLAR_HYMN: Shimmering F-Lydian celestial harp arpeggio voice
                float solF = -ev.pitchSeed;
                v.param = ev.pitchSeed;
                v.inc1 = (solF * 0.9958f) / sampleRate_;
                v.inc2 = (solF * 1.0042f) / sampleRate_;
                v.amp = 0.54f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.decay1 = decayForMs(450.0f);
                v.decay2 = decayForMs(78.0f);
                v.duration = 0.46f;
                break;
            }
            if (v.theme == 16 && ev.pitchSeed < 0.0f) {
                // SOLAR_HYMN: Festival Taiko roll + golden sun-gong ignition preamble
                v.param = -1.0f;
                v.amp = 0.96f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.92f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(1120.0f);
                v.decay2 = decayForMs(1380.0f);
                v.decay3 = decayForMs(980.0f);
                v.decay4 = decayForMs(255.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.76f;
                break;
            }
            if (v.theme == 16) {
                // SOLAR_HYMN: Triumphant F-Lydian Golden Solar-Brass & Choir Fanfare chord!
                float solChordF = (ev.pitchSeed > 20.0f) ? ev.pitchSeed : 349.228f;
                const bool isSolPickup = (ev.impactSpeed < 2.0f);
                v.param = solChordF;
                v.inc1 = (solChordF * 0.9938f) / sampleRate_;
                v.inc2 = (solChordF * 0.9980f) / sampleRate_;
                v.inc3 = (solChordF * 1.0020f) / sampleRate_;
                v.inc4 = (solChordF * 1.0062f) / sampleRate_;
                v.amp = isSolPickup ? 0.52f : 0.56f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.90f;
                v.decay1 = decayForMs(isSolPickup ? 240.0f : 1540.0f);
                v.decay2 = decayForMs(isSolPickup ? 120.0f : 385.0f);
                v.decay3 = decayForMs(isSolPickup ? 180.0f : 1140.0f);
                v.stereoSpread = 0.60f;
                v.duration = isSolPickup ? 0.165f : 0.88f;
                break;
            }
            if (v.theme == 15 && ev.pitchSeed < -20.0f) {
                // ABYSSAL_TIDE: Bioluminescent sonar chime arpeggio voice
                float sonarF = -ev.pitchSeed;
                v.param = ev.pitchSeed;
                v.inc1 = (sonarF * 0.9960f) / sampleRate_;
                v.inc2 = (sonarF * 1.0040f) / sampleRate_;
                v.amp = 0.54f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.decay1 = decayForMs(440.0f);
                v.decay2 = decayForMs(75.0f);
                v.duration = 0.45f;
                break;
            }
            if (v.theme == 15 && ev.pitchSeed < 0.0f) {
                // ABYSSAL_TIDE: Deep-sea hydro-pressure drop + sonar sweep preamble
                v.param = -1.0f;
                v.amp = 0.96f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.92f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(1100.0f);
                v.decay2 = decayForMs(1350.0f);
                v.decay3 = decayForMs(980.0f);
                v.decay4 = decayForMs(250.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.76f;
                break;
            }
            if (v.theme == 15) {
                // ABYSSAL_TIDE: C#m -> E-Major Deep-Sea Melodic DnB String-Synth Fanfare chord!
                float abyF = (ev.pitchSeed > 20.0f) ? ev.pitchSeed : 329.628f;
                const bool isCsmPickup = (ev.impactSpeed < 2.0f);
                v.param = abyF;
                v.inc1 = (abyF * 0.9940f) / sampleRate_;
                v.inc2 = (abyF * 0.9982f) / sampleRate_;
                v.inc3 = (abyF * 1.0018f) / sampleRate_;
                v.inc4 = (abyF * 1.0060f) / sampleRate_;
                v.amp = isCsmPickup ? 0.52f : 0.56f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.90f;
                v.decay1 = decayForMs(isCsmPickup ? 240.0f : 1520.0f);
                v.decay2 = decayForMs(isCsmPickup ? 120.0f : 380.0f);
                v.decay3 = decayForMs(isCsmPickup ? 180.0f : 1120.0f);
                v.stereoSpread = 0.60f;
                v.duration = isCsmPickup ? 0.165f : 0.88f;
                break;
            }
            if (v.theme == 14 && ev.pitchSeed < -20.0f) {
                // PRISM_AURORA: Sparkling FM prism bell arpeggio voice
                float prismF = -ev.pitchSeed;
                v.param = ev.pitchSeed;
                v.inc1 = (prismF * 0.9955f) / sampleRate_;
                v.inc2 = (prismF * 1.0045f) / sampleRate_;
                v.amp = 0.54f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.decay1 = decayForMs(420.0f);
                v.decay2 = decayForMs(75.0f);
                v.duration = 0.44f;
                break;
            }
            if (v.theme == 14 && ev.pitchSeed < 0.0f) {
                // PRISM_AURORA: Hologram prism crystal ignition + sub-drop preamble
                v.param = -1.0f;
                v.amp = 0.96f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.92f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(1050.0f);
                v.decay2 = decayForMs(1300.0f);
                v.decay3 = decayForMs(960.0f);
                v.decay4 = decayForMs(240.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.74f;
                break;
            }
            if (v.theme == 14) {
                // PRISM_AURORA: Euphoric F#m -> A-Major Hologram Prism Euro-Dance Fanfare chord!
                float euroF = (ev.pitchSeed > 20.0f) ? ev.pitchSeed : 440.000f;
                const bool isFsmLift = (ev.impactSpeed < 2.0f);
                v.param = euroF;
                v.inc1 = (euroF * 0.9936f) / sampleRate_;
                v.inc2 = (euroF * 0.9978f) / sampleRate_;
                v.inc3 = (euroF * 1.0022f) / sampleRate_;
                v.inc4 = (euroF * 1.0064f) / sampleRate_;
                v.amp = isFsmLift ? 0.52f : 0.56f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.90f;
                v.decay1 = decayForMs(isFsmLift ? 235.0f : 1520.0f);
                v.decay2 = decayForMs(isFsmLift ? 115.0f : 370.0f);
                v.decay3 = decayForMs(isFsmLift ? 175.0f : 1120.0f);
                v.stereoSpread = 0.60f;
                v.duration = isFsmLift ? 0.160f : 0.88f;
                break;
            }
            if (v.theme == 13 && ev.pitchSeed < -20.0f) {
                // PHARAOH_SWING: Soaring exotic D Hijaz double-course Oud glissando voice (pure integer harmonics!)
                float oudF = -ev.pitchSeed;
                v.param = ev.pitchSeed;
                v.inc1 = (oudF * 0.9982f) / sampleRate_;
                v.inc2 = (oudF * 1.0018f) / sampleRate_;
                v.amp = 0.56f;
                v.env1 = 1.0f;   // Warm resonant oud double-course sustain
                v.env2 = 1.0f;   // Crisp risha plectrum brightness decay
                v.decay1 = decayForMs(440.0f);
                v.decay2 = decayForMs(72.0f);
                v.duration = 0.46f;
                break;
            }
            if (v.theme == 13 && ev.pitchSeed < 0.0f) {
                // PHARAOH_SWING: Massive Egyptian Golden Temple Gong + Darbuka Doum-Tek-Ka Roll + Pyramid Vault Unlock!
                v.param = -1.0f;
                v.amp = 0.96f;
                v.env1 = 1.0f;   // Deep pyramid vault & gong sub-fundamental
                v.env2 = 1.0f;   // Golden temple gong bronze shimmer sustain
                v.env3 = 0.94f;  // Driving Darbuka Doum-Tek-Ka roll accents
                v.env4 = 1.0f;   // Mallet strike & golden sistrum sheen
                v.decay1 = decayForMs(1150.0f);
                v.decay2 = decayForMs(1600.0f);
                v.decay3 = decayForMs(920.0f);
                v.decay4 = decayForMs(260.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.76f;
                break;
            }
            if (v.theme == 13) {
                // PHARAOH_SWING: Triumphant Eb -> D Hijaz Big-Band Brass Horn Section Fanfare chord voice!
                float hornF = (ev.pitchSeed > 20.0f) ? ev.pitchSeed : 587.330f;
                const bool isEbPickup = (ev.impactSpeed < 2.0f);
                v.param = hornF;
                v.inc1 = (hornF * 0.9946f) / sampleRate_;
                v.inc2 = (hornF * 0.9984f) / sampleRate_;
                v.inc3 = (hornF * 1.0018f) / sampleRate_;
                v.inc4 = (hornF * 1.0056f) / sampleRate_;
                v.amp = isEbPickup ? 0.52f : 0.56f;
                v.env1 = 1.0f;   // Lush swinging big-band horn section sustain
                v.env2 = 1.0f;   // Golden brass bell filter bloom
                v.env3 = 0.90f;  // Radiant brass octave & sistrum overtone sheen
                v.decay1 = decayForMs(isEbPickup ? 240.0f : 1520.0f);
                v.decay2 = decayForMs(isEbPickup ? 120.0f : 380.0f);
                v.decay3 = decayForMs(isEbPickup ? 175.0f : 1120.0f);
                v.stereoSpread = 0.58f;
                v.duration = isEbPickup ? 0.165f : 0.88f;
                break;
            }
            if (v.theme == 12 && ev.pitchSeed < -20.0f) {
                // VALKYRIE_TRANCE: Soaring laser-trance supersaw pluck arpeggio voice (pure integer harmonics!)
                float laserF = -ev.pitchSeed;
                v.param = ev.pitchSeed;
                v.inc1 = (laserF * 0.9955f) / sampleRate_;
                v.inc2 = (laserF * 1.0045f) / sampleRate_;
                v.amp = 0.54f;
                v.env1 = 1.0f;   // Crisp laser-trance pluck sustain
                v.env2 = 1.0f;   // Fast FM plasma sheen decay
                v.decay1 = decayForMs(420.0f);
                v.decay2 = decayForMs(75.0f);
                v.duration = 0.44f;
                break;
            }
            if (v.theme == 12 && ev.pitchSeed < 0.0f) {
                // VALKYRIE_TRANCE: Plasma-wing afterburner ignition + titanium thruster lock preamble!
                v.param = -1.0f;
                v.amp = 0.96f;
                v.env1 = 1.0f;   // Seismic thruster sub-ignition shockwave
                v.env2 = 1.0f;   // Plasma turbine ignition sweep & roar
                v.env3 = 0.90f;  // Titanium wing-lock shimmer halo
                v.env4 = 1.0f;   // High-tech ignition attack brightness
                v.decay1 = decayForMs(1050.0f);
                v.decay2 = decayForMs(1250.0f);
                v.decay3 = decayForMs(950.0f);
                v.decay4 = decayForMs(240.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.74f;
                break;
            }
            if (v.theme == 12) {
                // VALKYRIE_TRANCE: Euphoric Symphonic Eurobeat-Trance F#m -> A-Major supersaw fanfare chord voice!
                float tranceF = (ev.pitchSeed > 20.0f) ? ev.pitchSeed : 440.000f;
                const bool isFmLift = (ev.impactSpeed < 2.0f);
                v.param = tranceF;
                v.inc1 = (tranceF * 0.9932f) / sampleRate_;
                v.inc2 = (tranceF * 0.9978f) / sampleRate_;
                v.inc3 = (tranceF * 1.0022f) / sampleRate_;
                v.inc4 = (tranceF * 1.0068f) / sampleRate_;
                v.amp = isFmLift ? 0.52f : 0.56f;
                v.env1 = 1.0f;   // Lush euphoric supersaw trance sustain
                v.env2 = 1.0f;   // Bright trance filter opening bloom
                v.env3 = 0.90f;  // High-octave symphonic cyber sheen
                v.decay1 = decayForMs(isFmLift ? 230.0f : 1500.0f);
                v.decay2 = decayForMs(isFmLift ? 115.0f : 360.0f);
                v.decay3 = decayForMs(isFmLift ? 170.0f : 1100.0f);
                v.stereoSpread = 0.60f;
                v.duration = isFmLift ? 0.160f : 0.88f;
                break;
            }
            if (v.theme == 11 && ev.pitchSeed < -20.0f) {
                // DRAGON_PHOENIX: Soaring pentatonic Koto/Guzheng & Erhu upward sweep voice (pure integer harmonics!)
                float kotoF = -ev.pitchSeed;
                v.param = ev.pitchSeed;
                v.inc1 = kotoF / sampleRate_;
                v.amp = 0.54f;
                v.env1 = 1.0f;   // Resonant silk-string Koto/Erhu sustain
                v.env2 = 1.0f;   // Fast ivory-plectrum brightness decay
                v.decay1 = decayForMs(460.0f);
                v.decay2 = decayForMs(75.0f);
                v.duration = 0.46f;
                break;
            }
            if (v.theme == 11 && ev.pitchSeed < 0.0f) {
                // DRAGON_PHOENIX: Massive Imperial Temple Gong + Seismic Dragon Roar sub-shockwave preamble!
                v.param = -1.0f;
                v.inc2 = 41.203f / sampleRate_;  // E1 Dragon sub-brass growl
                v.inc3 = 61.735f / sampleRate_;  // B1 Dragon fifth growl
                v.amp = 0.96f;
                v.env1 = 1.0f;   // Seismic Dragon sub-roar shockwave
                v.env2 = 1.0f;   // Massive bronze Imperial Temple Gong sustain
                v.env3 = 0.92f;  // Shimmering imperial bronze halo
                v.env4 = 1.0f;   // Mallet strike & brass roar onset
                v.decay1 = decayForMs(1150.0f);
                v.decay2 = decayForMs(1650.0f);
                v.decay3 = decayForMs(1250.0f);
                v.decay4 = decayForMs(260.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.78f;
                break;
            }
            if (v.theme == 11) {
                // DRAGON_PHOENIX: Triumphant E-minor -> G-major Millennium Symphony Fanfare brass + string chord voice!
                float symphF = (ev.pitchSeed > 20.0f) ? ev.pitchSeed : 391.995f;
                const bool isEmPickup = (ev.impactSpeed < 2.0f);
                v.param = symphF;
                v.inc1 = (symphF * 0.9942f) / sampleRate_;
                v.inc2 = (symphF * 0.9984f) / sampleRate_;
                v.inc3 = (symphF * 1.0018f) / sampleRate_;
                v.inc4 = (symphF * 1.0062f) / sampleRate_;
                v.amp = isEmPickup ? 0.52f : 0.56f;
                v.env1 = 1.0f;   // Majestic imperial brass & Erhu-string sustain
                v.env2 = 1.0f;   // Brass bell filter bloom
                v.env3 = 0.88f;  // Soaring octave string shimmer
                v.decay1 = decayForMs(isEmPickup ? 240.0f : 1520.0f);
                v.decay2 = decayForMs(isEmPickup ? 120.0f : 380.0f);
                v.decay3 = decayForMs(isEmPickup ? 180.0f : 1120.0f);
                v.stereoSpread = 0.58f;
                v.duration = isEmPickup ? 0.165f : 0.88f;
                break;
            }
            if (v.theme == 10 && ev.pitchSeed < -20.0f) {
                // RAIJIN_GOD: Rapid electric lightning arpeggio bolt voice (pure integer FM harmonics!)
                float boltF = -ev.pitchSeed;
                v.param = ev.pitchSeed;
                v.inc1 = boltF / sampleRate_;
                v.amp = 0.54f;
                v.env1 = 1.0f;   // Electric synth bolt sustain
                v.env2 = 1.0f;   // Fast Tesla plasma FM bite
                v.decay1 = decayForMs(320.0f);
                v.decay2 = decayForMs(65.0f);
                v.duration = 0.34f;
                break;
            }
            if (v.theme == 10 && ev.pitchSeed < 0.0f) {
                // RAIJIN_GOD: Massive twin-channel rolling thunderclap preamble voice!
                v.param = -1.0f;
                v.amp = 0.96f;
                v.env1 = 1.0f;   // Deep twin-channel thunder sub-shockwave
                v.env2 = 1.0f;   // Rolling thunder rumble sustain
                v.env3 = 0.90f;  // High-voltage electric crackle tail
                v.env4 = 1.0f;   // Initial lightning strike snap
                v.decay1 = decayForMs(1050.0f);
                v.decay2 = decayForMs(1200.0f);
                v.decay3 = decayForMs(680.0f);
                v.decay4 = decayForMs(160.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.70f;
                break;
            }
            if (v.theme == 10) {
                // RAIJIN_GOD: Triumphant D-minor -> F-major Zeus Brass-Synth Stadium Fanfare voice!
                float zeusF = (ev.pitchSeed > 20.0f) ? ev.pitchSeed : 349.228f;
                const bool isDmPickup = (ev.impactSpeed < 2.0f);
                v.param = zeusF;
                v.inc1 = (zeusF * 0.9935f) / sampleRate_;
                v.inc2 = (zeusF * 0.9980f) / sampleRate_;
                v.inc3 = (zeusF * 1.0025f) / sampleRate_;
                v.inc4 = (zeusF * 1.0070f) / sampleRate_;
                v.amp = isDmPickup ? 0.52f : 0.56f;
                v.env1 = 1.0f;   // Stadium brass-synth chord sustain
                v.env2 = 1.0f;   // Electric filter & Tesla sheen bloom
                v.env3 = 0.85f;  // Upper harmonic stadium sparkle
                v.decay1 = decayForMs(isDmPickup ? 240.0f : 1450.0f);
                v.decay2 = decayForMs(isDmPickup ? 120.0f : 360.0f);
                v.decay3 = decayForMs(isDmPickup ? 180.0f : 980.0f);
                v.stereoSpread = 0.58f;
                v.duration = isDmPickup ? 0.165f : 0.86f;
                break;
            }
            if (v.theme == 9 && ev.pitchSeed < -20.0f) {
                // STELLAR_ANGEL: Radiant rising Golden Harp glissando voice (pure integer harmonics!)
                float harpF = -ev.pitchSeed;
                v.param = ev.pitchSeed;
                v.inc1 = harpF / sampleRate_;
                v.amp = 0.52f;
                v.env1 = 1.0f;   // Crystalline golden harp sustain
                v.env2 = 1.0f;   // Fast upper-harmonic pluck sparkle
                v.decay1 = decayForMs(620.0f);
                v.decay2 = decayForMs(95.0f);
                v.duration = 0.62f;
                break;
            }
            if (v.theme == 9 && ev.pitchSeed < 0.0f) {
                // STELLAR_ANGEL: Cathedral Tubular Bell Peal (B5 -> G#5 -> E6) + warm celestial sub-swell!
                v.param = -1.0f;
                v.amp = 0.94f;
                v.env1 = 1.0f;   // Deep E1/E2 cathedral organ-pedal sub-swell
                v.env2 = 1.0f;   // Tubular bell sanctuary ring sustain
                v.env3 = 0.90f;  // High cathedral bell halo
                v.env4 = 1.0f;   // Bell mallet strike brightness
                v.decay1 = decayForMs(1400.0f);
                v.decay2 = decayForMs(1650.0f);
                v.decay3 = decayForMs(1200.0f);
                v.decay4 = decayForMs(260.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.54f;
                v.duration = 0.78f;
                break;
            }
            if (v.theme == 9) {
                // STELLAR_ANGEL: Majestic Full-Stop E-Major Pipe Organ (16'+8'+4'+2') & Angelic Choir Hallelujah Chord!
                float organF = (ev.pitchSeed > 20.0f) ? ev.pitchSeed : 329.628f;
                v.param = organF;
                // 16' sub-octave base phase on twin slightly detuned stereo ranks -> all stops exact integers!
                v.inc1 = (organF * 0.5f * 0.9982f) / sampleRate_;
                v.inc2 = (organF * 0.5f * 1.0018f) / sampleRate_;
                v.amp = 0.52f;
                v.env1 = 1.0f;   // Sustained cathedral pipe organ + choir swell
                v.env2 = 1.0f;   // Pipe windchest chiff onset
                v.env3 = 0.85f;  // Angelic choir airy halo
                v.decay1 = decayForMs(1550.0f);
                v.decay2 = decayForMs(65.0f);
                v.decay3 = decayForMs(1350.0f);
                v.stereoSpread = 0.56f;
                v.duration = 0.92f;
                break;
            }
            if (v.theme == 8 && ev.pitchSeed < -20.0f) {
                // SENGOKU_ZAN: Rapid ascending D-Hirajoshi Tsugaru Shamisen battle victory pluck!
                float shamF = -ev.pitchSeed;
                v.param = ev.pitchSeed;
                v.inc1 = shamF / sampleRate_;
                v.inc2 = kTwoPi * 680.0f / sampleRate_;
                v.amp = 0.58f;
                v.env1 = 1.0f;   // Twangy shamisen string decay
                v.env2 = 1.0f;   // Sharp bachi plectrum skin-slap transient
                v.env3 = 1.0f;   // Subtle expressive upward suri pitch bend
                v.decay1 = decayForMs(340.0f);
                v.decay2 = decayForMs(14.0f);
                v.decay3 = decayForMs(42.0f);
                v.duration = 0.36f;
                break;
            }
            if (v.theme == 8 && ev.pitchSeed < 0.0f) {
                // SENGOKU_ZAN: Crossed-katana steel clash + booming accelerating Taiko war-drum roll!
                v.param = -1.0f;
                v.amp = 0.94f;
                v.env1 = 1.0f;   // Final seismic 52 Hz O-Daiko slam sustain
                v.env2 = 1.0f;   // Crossed-katana steel ring decay
                v.env3 = 0.88f;  // High steel clash overtone shimmer
                v.env4 = 1.0f;   // Impact metallic burst
                v.decay1 = decayForMs(1150.0f);
                v.decay2 = decayForMs(420.0f);
                v.decay3 = decayForMs(340.0f);
                v.decay4 = decayForMs(140.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.52f;
                v.duration = 0.58f;
                break;
            }
            if (v.theme == 8) {
                // SENGOKU_ZAN: Soaring breathy Shakuhachi + Wa-Rock battle victory chord sustain!
                float fluteF = (ev.pitchSeed > 20.0f) ? ev.pitchSeed : 587.330f;
                v.param = fluteF;
                v.inc1 = kTwoPi * fluteF / sampleRate_;
                v.inc2 = (fluteF * 0.9960f) / sampleRate_;
                v.inc3 = (fluteF * 1.0040f) / sampleRate_;
                v.amp = 0.54f;
                v.env1 = 1.0f;   // Singing Shakuhachi sustain
                v.env2 = 1.0f;   // Breathy chiff & meri scoop onset
                v.env3 = 0.72f;  // Warm Wa-Rock power-chord harmonic backing
                v.decay1 = decayForMs(1200.0f);
                v.decay2 = decayForMs(140.0f);
                v.decay3 = decayForMs(950.0f);
                v.stereoSpread = 0.50f;
                v.duration = 0.82f;
                break;
            }
            if (v.theme == 7 && ev.pitchSeed < 0.0f) {
                // LUPIN_FUNK: Heavy Bank Vault-Door Lock Slam preamble voice!
                v.param = -1.0f;
                v.amp = 0.96f;
                v.env1 = 1.0f;   // Seismic steel vault sub-slam
                v.env2 = 1.0f;   // Deadbolt steel tumbler pings
                v.env3 = 0.80f;  // Vault chamber iron ring
                v.env4 = 1.0f;   // Impact metallic burst
                v.decay1 = decayForMs(300.0f);
                v.decay2 = decayForMs(210.0f);
                v.decay3 = decayForMs(280.0f);
                v.decay4 = decayForMs(120.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.45f;
                v.duration = 0.28f;
                break;
            }
            // Massive brass-like detuned supersaw chord fanfare!
            // pitchSeed encodes root Hz directly when > 20 Hz, or legacy 0..1 stage selector
            float rootF = 523.251f;
            if (ev.pitchSeed > 20.0f) {
                rootF = ev.pitchSeed;
            } else {
                float stageMul = (ev.pitchSeed < 0.3f) ? 1.0f : (ev.pitchSeed < 0.65f ? 1.2599f : 1.4983f);
                rootF = 523.251f * stageMul;
            }
            v.param = rootF;
            // 4 detuned supersaw oscillators (normalized 0..1 phase increments!)
            v.inc1 = (rootF * 0.9935f) / sampleRate_;   // -11 cents (Left)
            v.inc2 = (rootF * 0.9978f) / sampleRate_;   // -4 cents  (Center-L)
            v.inc3 = (rootF * 1.0029f) / sampleRate_;   // +5 cents  (Center-R)
            v.inc4 = (rootF * 1.0072f) / sampleRate_;   // +12 cents (Right)
            v.amp = (v.theme == 7) ? 0.62f : 0.66f;
            v.env1 = 1.0f;
            v.env2 = 1.0f;
            v.env3 = 0.90f;
            v.decay1 = decayForMs((v.theme == 7) ? 1200.0f : 1280.0f);
            v.decay2 = decayForMs((v.theme == 7) ? 320.0f : 380.0f);  // Brass filter brightness envelope
            v.decay3 = decayForMs(780.0f);
            v.panL = 0.707f;
            v.panR = 0.707f;
            v.stereoSpread = 0.58f;
            v.duration = (v.theme == 7) ? 0.78f : 0.84f;
            break;
        }

        case MaterialPair::GimmickCrash:
            if (v.theme == 6) {
                // HAOU_FIST: Massive iron gauntlet impact sub-boom + twin brass fanfare stab!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Seismic gauntlet chest-thump sub-boom
                v.env2 = 1.0f;   // Iron impact clang / twin brass body
                v.env3 = 0.94f;  // Sustained stadium brass fanfare ring
                v.env4 = 1.0f;   // Bright brass filter opening burst
                v.decay1 = decayForMs(440.0f);
                v.decay2 = decayForMs(1400.0f);
                v.decay3 = decayForMs(1650.0f);
                v.decay4 = decayForMs(420.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.52f;
                v.duration = 0.72f;
            } else if (v.theme == 7) {
                // LUPIN_FUNK: Bank vault-door lock slam + triumphant rising big-band brass fanfare arpeggio!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Seismic vault door lock sub-slam
                v.env2 = 1.0f;   // Heavy steel deadbolt triple-tumbler lock slam
                v.env3 = 0.96f;  // Rising big-band brass fanfare arpeggio sustain
                v.env4 = 1.0f;   // Brass bell filter bloom
                v.decay1 = decayForMs(420.0f);
                v.decay2 = decayForMs(260.0f);
                v.decay3 = decayForMs(1850.0f);
                v.decay4 = decayForMs(520.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.56f;
                v.duration = 0.88f;
            } else if (v.theme == 8) {
                // SENGOKU_ZAN: Crossed-katana steel clash + booming Taiko roll + rising Hirajoshi Shamisen/Shakuhachi flourish!
                v.amp = 0.76f;
                v.env1 = 1.0f;   // Seismic O-Daiko slam sustain
                v.env2 = 1.0f;   // Crossed-katana steel ring
                v.env3 = 0.96f;  // Rising Hirajoshi Shamisen & Shakuhachi battle victory flourish
                v.env4 = 1.0f;   // Blade spark / bachi attack brilliance
                v.decay1 = decayForMs(1450.0f);
                v.decay2 = decayForMs(420.0f);
                v.decay3 = decayForMs(1850.0f);
                v.decay4 = decayForMs(360.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.56f;
                v.duration = 0.94f;
            } else if (v.theme == 9) {
                // STELLAR_ANGEL: Cathedral tubular bell peal + radiant rising 9-note harp glissando +
                // majestic full-stop E-major Pipe Organ & Angelic Choir Hallelujah fanfare!
                v.amp = 0.76f;
                v.env1 = 1.0f;   // Deep E1/E2 cathedral organ-pedal sub-swell
                v.env2 = 1.0f;   // Cathedral tubular bell peal ring
                v.env3 = 0.96f;  // Full-stop E-major Pipe Organ & Choir Hallelujah sustain
                v.env4 = 1.0f;   // Harp / organ brilliance bloom
                v.decay1 = decayForMs(1550.0f);
                v.decay2 = decayForMs(950.0f);
                v.decay3 = decayForMs(1950.0f);
                v.decay4 = decayForMs(420.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.58f;
                v.duration = 0.96f;
            } else if (v.theme == 10) {
                // RAIJIN_GOD: Massive twin-channel rolling thunderclap + rapid electric lightning arpeggio +
                // triumphant D-minor -> F-major Zeus Brass-Synth Stadium Fanfare!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Seismic twin-channel rolling thunder sub-shockwave
                v.env2 = 1.0f;   // Rolling thunder crackle & plasma rumble
                v.env3 = 0.96f;  // Triumphant D-minor -> F-major Zeus Brass-Synth Stadium Fanfare
                v.env4 = 1.0f;   // Brass filter & electric sheen bloom
                v.decay1 = decayForMs(1450.0f);
                v.decay2 = decayForMs(920.0f);
                v.decay3 = decayForMs(1950.0f);
                v.decay4 = decayForMs(440.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.96f;
            } else if (v.theme == 11) {
                // DRAGON_PHOENIX: Massive imperial temple gong + soaring pentatonic Koto/Erhu sweep +
                // triumphant E-minor -> G-major Millennium Symphony Fanfare!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Seismic Dragon sub-roar & gong fundamental shockwave
                v.env2 = 1.0f;   // Massive Imperial Temple Gong bronze shimmer sustain
                v.env3 = 0.96f;  // Triumphant E-minor -> G-major Millennium Symphony Fanfare
                v.env4 = 1.0f;   // Imperial brass bell & Erhu-string brilliance bloom
                v.decay1 = decayForMs(1500.0f);
                v.decay2 = decayForMs(1200.0f);
                v.decay3 = decayForMs(1950.0f);
                v.decay4 = decayForMs(460.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.96f;
            } else if (v.theme == 12) {
                // VALKYRIE_TRANCE: Valkyrie Afterburner Thruster Crash + 7-note ascending plasma laser-arp +
                // euphoric F#m -> A-Major supersaw trance drop chord!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Seismic twin-thruster afterburner sub-ignition
                v.env2 = 1.0f;   // Titanium wing-lock clang & ion thruster roar
                v.env3 = 0.96f;  // Euphoric F#m -> A-Major supersaw trance drop chord
                v.env4 = 1.0f;   // Supersaw filter & plasma sheen bloom
                v.decay1 = decayForMs(1400.0f);
                v.decay2 = decayForMs(950.0f);
                v.decay3 = decayForMs(1900.0f);
                v.decay4 = decayForMs(420.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.96f;
            } else if (v.theme == 13) {
                // PHARAOH_SWING: Massive Pyramid Vault Slam + Darbuka Doum-Tek Roll +
                // 7-note ascending D Hijaz Oud Glissando + Eb -> D Big-Band Brass Horn Fanfare Drop!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Seismic limestone pyramid vault sub-slam
                v.env2 = 1.0f;   // Golden temple gong & Darbuka roll sustain
                v.env3 = 0.96f;  // Triumphant Eb -> D Hijaz Big-Band Brass Fanfare Drop
                v.env4 = 1.0f;   // Golden brass bell & gong brilliance bloom
                v.decay1 = decayForMs(1480.0f);
                v.decay2 = decayForMs(1100.0f);
                v.decay3 = decayForMs(1920.0f);
                v.decay4 = decayForMs(440.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.96f;
            } else if (v.theme == 14) {
                // PRISM_AURORA: Crystal Prism Starburst Crash + 7-note rainbow bell cascade + A-Major Euro-Dance Drop!
                v.amp = 0.80f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(1420.0f);
                v.decay2 = decayForMs(980.0f);
                v.decay3 = decayForMs(1920.0f);
                v.decay4 = decayForMs(440.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.96f;
            } else if (v.theme == 15) {
                // ABYSSAL_TIDE: Deep-Sea Trench Shockwave + 7-note sonar chime cascade + E-Major Melodic DnB Drop!
                v.amp = 0.80f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(1480.0f);
                v.decay2 = decayForMs(1080.0f);
                v.decay3 = decayForMs(1920.0f);
                v.decay4 = decayForMs(450.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.96f;
            } else if (v.theme == 16) {
                // SOLAR_HYMN: Festival Taiko Solar Shockwave + 6-note F-Lydian celestial harp cascade + Golden Brass Drop!
                v.amp = 0.80f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(1480.0f);
                v.decay2 = decayForMs(1060.0f);
                v.decay3 = decayForMs(1920.0f);
                v.decay4 = decayForMs(450.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.96f;
            } else if (v.theme == 17) {
                // CYBER_KRUUN: Neon Arcade Shutter Slam + 6-note G-Dorian glitch-blip cascade + Vocoder Funk Drop!
                v.amp = 0.80f;
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(1440.0f);
                v.decay2 = decayForMs(1020.0f);
                v.decay3 = decayForMs(1900.0f);
                v.decay4 = decayForMs(440.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.60f;
                v.duration = 0.96f;
            } else {
                // Full Tokyo Parlor "ガシャァァン!! ドスン!!" pneumatic slam + gear-clank burst +
                // rising turbine/siren sweep + wide noise crash + seismic cabinet thud + resonant gong shimmer!
                setFreq(293.665f, 742.0f, 1880.0f, 3560.0f);
                v.amp = 0.82f;
                v.env1 = 1.0f;   // Seismic cabinet sub-bass thud
                v.env2 = 0.96f;  // Resonant bronze gong shimmer sustain
                v.env3 = 0.94f;  // Rising turbine sweep & celebratory chord ring
                v.env4 = 1.0f;   // Metallic crash & gear-clank burst brightness
                v.decay1 = decayForMs(680.0f);
                v.decay2 = decayForMs(1350.0f);
                v.decay3 = decayForMs(1550.0f);
                v.decay4 = decayForMs(380.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.58f;
                v.duration = 0.92f;
            }
            v.amp = std::min(1.02f, v.amp * 1.28f);
            break;

        case MaterialPair::GlassShatter:
            if (v.theme == 12) {
                // VALKYRIE_TRANCE: Energy-shield plasma barrier shatter (downward grid collapse + crystalline hex shards!)
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Downward energy-field collapse chirp (3200 -> 420 Hz)
                v.env2 = 0.94f;  // Crystalline hex-grid plasma glints
                v.env3 = 0.88f;  // High-passed electric shatter crackle
                v.env4 = 1.0f;   // Laser FM shard glint
                v.decay1 = decayForMs(210.0f);
                v.decay2 = decayForMs(175.0f);
                v.decay3 = decayForMs(120.0f);
                v.decay4 = decayForMs(85.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.52f;
                v.duration = 0.25f;
            } else if (v.theme == 13) {
                // PHARAOH_SWING: Desert Golden Sandglass & Egyptian Zill Finger-Cymbal Shatter!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Downward golden crystal shatter sweep (2950 -> 370 Hz)
                v.env2 = 0.94f;  // Staggered golden zill & crystal shard glints
                v.env3 = 0.88f;  // Crisp crystalline sand-glass burst
                v.env4 = 1.0f;   // Golden metallic shard brilliance
                v.decay1 = decayForMs(215.0f);
                v.decay2 = decayForMs(185.0f);
                v.decay3 = decayForMs(125.0f);
                v.decay4 = decayForMs(90.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.52f;
                v.duration = 0.26f;
            } else if (v.theme == 14) {
                // PRISM_AURORA: Holographic Prism Glass Prism-Shatter!
                v.amp = 0.78f;
                v.env1 = 1.0f;
                v.env2 = 0.94f;
                v.env3 = 0.88f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(215.0f);
                v.decay2 = decayForMs(180.0f);
                v.decay3 = decayForMs(125.0f);
                v.decay4 = decayForMs(88.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.54f;
                v.duration = 0.25f;
            } else if (v.theme == 15) {
                // ABYSSAL_TIDE: Deep-Sea Hydro-Crystal & Ice Pressure Shatter!
                v.amp = 0.78f;
                v.env1 = 1.0f;
                v.env2 = 0.94f;
                v.env3 = 0.88f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(220.0f);
                v.decay2 = decayForMs(185.0f);
                v.decay3 = decayForMs(130.0f);
                v.decay4 = decayForMs(90.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.54f;
                v.duration = 0.26f;
            } else if (v.theme == 16) {
                // SOLAR_HYMN: Sun-Crystal Golden Halo Shatter!
                v.amp = 0.78f;
                v.env1 = 1.0f;
                v.env2 = 0.94f;
                v.env3 = 0.88f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(218.0f);
                v.decay2 = decayForMs(182.0f);
                v.decay3 = decayForMs(128.0f);
                v.decay4 = decayForMs(88.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.54f;
                v.duration = 0.26f;
            } else if (v.theme == 17) {
                // CYBER_KRUUN: Neon Pixel-Grid Arcade Glass Shatter!
                v.amp = 0.78f;
                v.env1 = 1.0f;
                v.env2 = 0.94f;
                v.env3 = 0.88f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(215.0f);
                v.decay2 = decayForMs(180.0f);
                v.decay3 = decayForMs(125.0f);
                v.decay4 = decayForMs(88.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.54f;
                v.duration = 0.25f;
            } else {
                // Dramatic screen-shatter crystalline burst on 擬似連 (Pseudo-continuation x2/x3!)
                setFreq(2850.0f * pitchVar, 5400.0f * pitchVar, 8600.0f * pitchVar);
                v.amp = 0.74f;
                v.env1 = 1.0f; v.env2 = 0.92f; v.env3 = 0.85f;
                v.decay1 = decayForMs(185.0f);
                v.decay2 = decayForMs(140.0f);
                v.decay3 = decayForMs(100.0f);
                v.duration = 0.23f;
            }
            break;

        case MaterialPair::PushSlam:
            if (v.theme == 7) {
                // LUPIN_FUNK: Crisp mechanical steel trigger-cock click + explosive gold brass horn stab!
                v.amp = 0.76f;
                v.inc2 = 293.665f / sampleRate_;  // D4 trombone punch (0..1 phase)
                v.inc3 = 523.251f / sampleRate_;  // C5 minor-7th horn (0..1 phase)
                v.inc4 = 698.456f / sampleRate_;  // F5 sharp-9th brass stab (0..1 phase)
                v.env1 = 1.0f;   // Tight shockwave sub-punch
                v.env2 = 1.0f;   // Explosive gold brass horn stab sustain
                v.env3 = 0.90f;  // Brass high-harmonic sheen
                v.env4 = 1.0f;   // Brass filter lip-buzz burst
                v.decay1 = decayForMs(220.0f);
                v.decay2 = decayForMs(920.0f);
                v.decay3 = decayForMs(640.0f);
                v.decay4 = decayForMs(220.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.50f;
                v.duration = 0.48f;
            } else if (v.theme == 8) {
                // SENGOKU_ZAN: Kabuki Hyoshigi double-crack + fast Katana unsheathing slash + O-Daiko war drum boom!
                v.amp = 0.76f;
                v.env1 = 1.0f;   // Chest-slamming 52 Hz O-Daiko boom
                v.env2 = 1.0f;   // Fast Katana unsheathing steel slash
                v.env3 = 0.90f;  // Tempered blade high shimmer
                v.env4 = 1.0f;   // Metallic draw hiss
                v.decay1 = decayForMs(920.0f);
                v.decay2 = decayForMs(540.0f);
                v.decay3 = decayForMs(440.0f);
                v.decay4 = decayForMs(190.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.52f;
                v.duration = 0.56f;
            } else if (v.theme == 9) {
                // STELLAR_ANGEL: Immediate warm celestial sub-swell + rapid Golden Harp upward glissando + Cathedral Bell chime!
                v.amp = 0.76f;
                v.env1 = 1.0f;   // Warm E1/E2 celestial sub-swell punch
                v.env2 = 1.0f;   // Resonant Cathedral Bell chime sustain
                v.env3 = 0.92f;  // Golden Harp glissando tail
                v.env4 = 1.0f;   // Bell brilliance transient
                v.decay1 = decayForMs(780.0f);
                v.decay2 = decayForMs(960.0f);
                v.decay3 = decayForMs(720.0f);
                v.decay4 = decayForMs(220.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.54f;
                v.duration = 0.58f;
            } else if (v.theme == 10) {
                // RAIJIN_GOD: Immediate seismic sub-bass thunder thump + crackling Tesla-coil plasma arc sweep + high-voltage chime!
                v.amp = 0.78f;
                v.env1 = 1.0f;   // Instant chest-slamming thunder sub-thump
                v.env2 = 1.0f;   // Crackling Tesla-coil plasma arc sweep
                v.env3 = 0.94f;  // High-voltage D6/A6 electric chime confirmation
                v.env4 = 1.0f;   // Plasma spark FM transient
                v.decay1 = decayForMs(380.0f);
                v.decay2 = decayForMs(760.0f);
                v.decay3 = decayForMs(920.0f);
                v.decay4 = decayForMs(190.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.56f;
                v.duration = 0.56f;
            } else if (v.theme == 11) {
                // DRAGON_PHOENIX: Immediate seismic Dragon Roar sub-brass rumble + Imperial Temple Gong +
                // shimmering rising Phoenix crystal chime cascade!
                v.amp = 0.78f;
                v.inc2 = 41.203f / sampleRate_;   // E1 Dragon sub-brass growl saw
                v.inc3 = 61.735f / sampleRate_;   // B1 Dragon fifth sub-brass growl saw
                v.env1 = 1.0f;   // Instant Dragon Roar sub-brass shockwave
                v.env2 = 1.0f;   // Imperial Temple Gong bronze ring
                v.env3 = 0.96f;  // Shimmering rising Phoenix crystal chime cascade
                v.env4 = 1.0f;   // Gong strike & brass roar bite
                v.decay1 = decayForMs(480.0f);
                v.decay2 = decayForMs(980.0f);
                v.decay3 = decayForMs(980.0f);
                v.decay4 = decayForMs(240.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.58f;
                v.duration = 0.58f;
            } else if (v.theme == 12) {
                // VALKYRIE_TRANCE: Cockpit Overdrive Detonation — instant thruster sub-shockwave +
                // plasma-charge laser chirp + bright A-Major supersaw overdrive stab!
                v.amp = 0.78f;
                v.inc2 = (440.000f * 0.9950f) / sampleRate_;  // A4 supersaw stab (0..1 phase)
                v.inc3 = (554.365f * 1.0050f) / sampleRate_;  // C#5 supersaw stab (0..1 phase)
                v.inc4 = 659.255f / sampleRate_;              // E5 supersaw stab (0..1 phase)
                v.env1 = 1.0f;   // Instant thruster sub-shockwave
                v.env2 = 1.0f;   // Wide stereo A-Major supersaw overdrive stab
                v.env3 = 0.94f;  // Rising plasma-chime confirmation cascade
                v.env4 = 1.0f;   // Bright trance filter & laser bite
                v.decay1 = decayForMs(420.0f);
                v.decay2 = decayForMs(880.0f);
                v.decay3 = decayForMs(860.0f);
                v.decay4 = decayForMs(220.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.58f;
                v.duration = 0.54f;
            } else if (v.theme == 13) {
                // PHARAOH_SWING: Royal Pharaoh Push Slam — instant Darbuka Doum + Golden Gong shockwave +
                // crisp double Darbuka Tek + explosive D Hijaz Big-Band Brass Stab + 5-note Oud Glissando!
                v.amp = 0.78f;
                v.inc2 = (293.665f * 0.9955f) / sampleRate_;  // D4 brass stab (0..1 phase)
                v.inc3 = (369.994f * 1.0045f) / sampleRate_;  // F#4 Hijaz 3rd brass stab (0..1 phase)
                v.inc4 = 523.251f / sampleRate_;              // C5 dominant 7th brass stab (0..1 phase)
                v.env1 = 1.0f;   // Instant Darbuka Doum + Golden Gong sub-shockwave
                v.env2 = 1.0f;   // Wide stereo D Hijaz Big-Band Brass Stab
                v.env3 = 0.96f;  // Rapid 5-note D Hijaz Oud Glissando burst
                v.env4 = 1.0f;   // Golden brass bell lip-buzz bloom
                v.decay1 = decayForMs(440.0f);
                v.decay2 = decayForMs(900.0f);
                v.decay3 = decayForMs(860.0f);
                v.decay4 = decayForMs(230.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.58f;
                v.duration = 0.54f;
            } else if (v.theme == 14) {
                // PRISM_AURORA: Crystal Prism Push Slam — punchy sub-drop + rainbow bell burst + A-Major Euro-Dance stab!
                v.amp = 0.80f;
                v.inc2 = (440.000f * 0.9950f) / sampleRate_;  // A4 Euro-Dance stab
                v.inc3 = (554.365f * 1.0050f) / sampleRate_;  // C#5 Euro-Dance stab
                v.inc4 = 659.255f / sampleRate_;              // E5 Euro-Dance stab
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(420.0f);
                v.decay2 = decayForMs(900.0f);
                v.decay3 = decayForMs(880.0f);
                v.decay4 = decayForMs(230.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.58f;
                v.duration = 0.54f;
            } else if (v.theme == 15) {
                // ABYSSAL_TIDE: Deep-Sea Hydro Push Slam — seismic sub-drop + sonar cascade + E-Major DnB string-synth stab!
                v.amp = 0.80f;
                v.inc2 = (329.628f * 0.9952f) / sampleRate_;  // E4 string-synth stab
                v.inc3 = (415.305f * 1.0048f) / sampleRate_;  // G#4 string-synth stab
                v.inc4 = 493.883f / sampleRate_;              // B4 string-synth stab
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(450.0f);
                v.decay2 = decayForMs(920.0f);
                v.decay3 = decayForMs(900.0f);
                v.decay4 = decayForMs(240.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.58f;
                v.duration = 0.56f;
            } else if (v.theme == 16) {
                // SOLAR_HYMN: Radiant Solar Push Slam — festival taiko sub-drop + F-Lydian brass stab + 5-note harp!
                v.amp = 0.80f;
                v.inc2 = (349.228f * 0.9954f) / sampleRate_;  // F4 Lydian brass stab
                v.inc3 = (440.000f * 1.0046f) / sampleRate_;  // A4 Lydian brass stab
                v.inc4 = 493.883f / sampleRate_;              // B4 Lydian #4 brass stab
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(460.0f);
                v.decay2 = decayForMs(920.0f);
                v.decay3 = decayForMs(900.0f);
                v.decay4 = decayForMs(240.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.58f;
                v.duration = 0.56f;
            } else if (v.theme == 17) {
                // CYBER_KRUUN: Neon Arcade Push Slam — funky slap-sub drop + G-Dorian vocoder stab + 5-note blip!
                v.amp = 0.80f;
                v.inc2 = (391.995f * 0.9950f) / sampleRate_;  // G4 funk synth stab
                v.inc3 = (466.164f * 1.0050f) / sampleRate_;  // Bb4 funk synth stab
                v.inc4 = 659.255f / sampleRate_;              // E5 Dorian 6th funk stab
                v.env1 = 1.0f;
                v.env2 = 1.0f;
                v.env3 = 0.96f;
                v.env4 = 1.0f;
                v.decay1 = decayForMs(420.0f);
                v.decay2 = decayForMs(890.0f);
                v.decay3 = decayForMs(860.0f);
                v.decay4 = decayForMs(225.0f);
                v.panL = 0.707f;
                v.panR = 0.707f;
                v.stereoSpread = 0.58f;
                v.duration = 0.54f;
            } else {
                // Heavy tactile PUSH button detonation slam + punchier chest sub-bass drop + prism chime glint
                setFreq(68.0f, 440.0f, 2200.0f, 2637.02f);
                v.amp = 0.78f;
                v.env1 = 1.0f; v.env2 = 0.88f; v.env3 = 0.76f; v.env4 = 0.82f;
                v.decay1 = decayForMs(280.0f);
                v.decay2 = decayForMs(175.0f);
                v.decay3 = decayForMs(125.0f);
                v.decay4 = decayForMs(210.0f);
                v.duration = 0.32f;
            }
            v.amp = std::min(1.00f, v.amp * 1.24f);
            break;

        case MaterialPair::KruunEnter:
            setFreq(784.0f, 1568.0f, 2349.3f);
            v.amp = 0.54f;
            v.env1 = 1.0f; v.env2 = 0.76f; v.env3 = 0.52f;
            v.decay1 = decayForMs(190.0f);
            v.decay2 = decayForMs(150.0f);
            v.decay3 = decayForMs(100.0f);
            v.duration = 0.22f;
            break;

        case MaterialPair::KruunStageDrop:
            setFreq(540.0f * pitchVar, 1340.0f * pitchVar, 2720.0f * pitchVar);
            v.amp = 0.44f;
            v.env1 = 1.0f; v.env2 = 0.65f; v.env3 = 0.36f;
            v.decay1 = decayForMs(55.0f);
            v.decay2 = decayForMs(30.0f);
            v.decay3 = decayForMs(14.0f);
            v.duration = 0.075f;
            break;

        case MaterialPair::ReachTick: {
            float baseF = 620.0f + seed01 * 520.0f;
            setFreq(baseF, baseF * 2.0f, 110.0f);
            v.amp = 0.62f;
            v.env1 = 1.0f; v.env2 = 0.72f; v.env3 = 0.82f;
            v.decay1 = decayForMs(85.0f);
            v.decay2 = decayForMs(55.0f);
            v.decay3 = decayForMs(65.0f);
            v.duration = 0.10f;
            break;
        }

        case MaterialPair::NailHammerTap:
            setFreq(3180.0f * pitchVar, 6840.0f * pitchVar, 10800.0f * pitchVar);
            v.amp = 0.58f;
            v.env1 = 1.0f; v.env2 = 0.86f; v.env3 = 0.62f;
            v.decay1 = decayForMs(62.0f);
            v.decay2 = decayForMs(35.0f);
            v.decay3 = decayForMs(16.0f);
            v.duration = 0.085f;
            break;

        case MaterialPair::PocketSide:
            setFreq(880.0f, 1318.5f, 2093.0f);
            v.amp = 0.48f;
            v.env1 = 1.0f; v.env2 = 0.74f; v.env3 = 0.46f;
            v.decay1 = decayForMs(145.0f);
            v.decay2 = decayForMs(110.0f);
            v.decay3 = decayForMs(80.0f);
            v.duration = 0.17f;
            break;

        case MaterialPair::PocketOut:
            setFreq(220.0f, 510.0f, 920.0f);
            v.amp = 0.18f;
            v.env1 = 1.0f; v.env2 = 0.40f; v.env3 = 0.14f;
            v.decay1 = decayForMs(35.0f);
            v.decay2 = decayForMs(18.0f);
            v.decay3 = decayForMs(10.0f);
            v.duration = 0.045f;
            break;

        case MaterialPair::BillAcceptWhir:
            // Japanese CR sand bill-validator motorized roller intake ("ウィーーン…ガチャン・ピピッ!"):
            // 280 ms DC stepper-motor whir + paper-feed sweep -> solenoid lock clack -> 1850 Hz -> 2480 Hz dual beep!
            v.amp = 0.78f;
            v.env1 = 1.0f;
            v.env2 = 1.0f;
            v.env3 = 1.0f;
            v.env4 = 1.0f;
            v.decay1 = decayForMs(1600.0f);
            v.decay2 = decayForMs(1600.0f);
            v.decay3 = decayForMs(1600.0f);
            v.decay4 = decayForMs(1600.0f);
            v.duration = 0.480f;
            break;

        case MaterialPair::IcCardSlide:
            // CR sand IC card slot latch click + warm RFID chime (param >= 0.5 -> insert, < 0.5 -> eject)
            v.param = (ev.pitchSeed >= 0.5f) ? 1.0f : 0.0f;
            v.amp = 0.78f;
            v.env1 = 1.0f;
            v.env2 = 1.0f;
            v.env3 = 1.0f;
            v.env4 = 1.0f;
            v.decay1 = decayForMs(1400.0f);
            v.decay2 = decayForMs(1400.0f);
            v.decay3 = decayForMs(1400.0f);
            v.decay4 = decayForMs(1400.0f);
            v.duration = 0.390f;
            break;

        case MaterialPair::BallTrayDispense:
            // 520 ms metallic shower ("ジャラジャラジャラ!!") of 16 staggered steel-ball pings onto upper tray!
            v.amp = 0.80f;
            v.env1 = 1.0f;
            v.env2 = 1.0f;
            v.env3 = 1.0f;
            v.env4 = 1.0f;
            v.decay1 = decayForMs(1800.0f);
            v.decay2 = decayForMs(1800.0f);
            v.decay3 = decayForMs(1800.0f);
            v.decay4 = decayForMs(1800.0f);
            v.duration = 0.540f;
            break;

        case MaterialPair::StaffCallChime:
            // Warm Japanese parlor seat call-lamp dual-tone marimba/bell chime ("ピン・ポーン♪", A5 -> F5 major third!)
            v.amp = 0.76f;
            v.env1 = 1.0f;
            v.env2 = 1.0f;
            v.env3 = 1.0f;
            v.env4 = 1.0f;
            v.decay1 = decayForMs(2400.0f);
            v.decay2 = decayForMs(2400.0f);
            v.decay3 = decayForMs(2400.0f);
            v.decay4 = decayForMs(2400.0f);
            v.panL = 0.707f;
            v.panR = 0.707f;
            v.duration = 0.920f;
            break;

        case MaterialPair::ReserveUpgrade:
            // Electric lightning snap + dazzling ascending crystalline prism arpeggio ("キラーン!!") scaled by tier (0..1)!
            v.param = clampf(ev.pitchSeed, 0.0f, 1.0f);
            v.amp = 0.82f + 0.08f * v.param;
            v.env1 = 1.0f;
            v.env2 = 1.0f;
            v.env3 = 1.0f;
            v.env4 = 1.0f;
            v.decay1 = decayForMs(1600.0f);
            v.decay2 = decayForMs(1600.0f);
            v.decay3 = decayForMs(1600.0f);
            v.decay4 = decayForMs(1600.0f);
            v.panL = 0.707f;
            v.panR = 0.707f;
            v.stereoSpread = 0.58f;
            v.duration = 0.680f;
            break;
    }
}

void AudioEngine::renderVoiceSample(Voice& v, float dt, float& outL, float& outR) {
    if (!v.active) return;
    if (v.startDelayFrames > 0) {
        --v.startDelayFrames;
        return;
    }

    float attackRamp = std::min(1.0f, v.elapsed / 0.0008f);
    float rem = v.duration - v.elapsed;
    float releaseRamp = (rem < 0.006f) ? clampf(rem / 0.006f, 0.0f, 1.0f) : 1.0f;
    float envScale = v.amp * attackRamp * releaseRamp;

    float sampleL = 0.0f;
    float sampleR = 0.0f;

    switch (v.pair) {
        case MaterialPair::SakiBareAlert: {
            if (v.theme == 1) {
                // Theme 1 (EVA_IMPACT): Crisp dual-tone harmonic "IMPACT FLASH!!" chime
                float fSub = 34.0f + 38.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau032_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float sub = fastTanh(1.60f * fastSin(v.phase1)) * v.env1 * 0.56f;

                // Dual-tone step: 0..72ms E5+B5 lock -> 72ms+ blazing B5+E6+B6 heroic fifth flash!
                float fA = (v.elapsed < 0.072f) ? 659.255f : 987.767f;
                float fB = (v.elapsed < 0.072f) ? 987.767f : 1318.510f;
                float fC = 1975.533f;
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fA * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * fB * dt);
                v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * fC * dt);

                float fm = 1.75f * v.env4 * fastSin(v.phase4);
                float flashL = (fastSin(v.phase2 + fm) * 0.44f + fastSin(v.phase3) * 0.40f) * v.env2;
                float flashR = (fastSin(v.phase2 - fm + 0.5f) * 0.40f + fastSin(v.phase3 + 0.35f) * 0.44f) * v.env2;
                float halo = fastSin(v.phase4 + 0.6f * fastSin(v.elapsed * 24.0f)) * v.env3 * 0.24f;

                sampleL = (sub + flashL + halo) * envScale * v.panL;
                sampleR = (sub + flashR - halo * 0.6f) * envScale * v.panR;
            } else if (v.theme == 2) {
                // Theme 2 (GARO_GOLD): Roaring metallic brass chord burst!
                float fSub = 30.0f + 36.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau055_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float sub = fastTanh(1.80f * fastSin(v.phase1)) * v.env1 * 0.56f;

                // Detuned roaring D-minor brass-horn triad (D4 + A4 + F5 PolyBLEP saws)
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3 * 1.003f);
                v.phase4 = wrap01(v.phase4 + v.inc4 * 0.997f);
                float s1 = blepSaw(v.phase2, v.inc2);
                float s2 = blepSaw(v.phase3, v.inc3);
                float s3 = blepSaw(v.phase4, v.inc4);

                float rawBrass = (s1 * 0.42f + s2 * 0.34f + s3 * 0.26f);
                float cutoff = 0.16f + 0.56f * v.env4;
                v.lpState = flushDenormal(v.lpState + cutoff * (rawBrass - v.lpState));
                float brassL = fastTanh((v.lpState + (s2 - s3) * 0.24f) * 1.65f) * v.env2 * 0.58f;
                float brassR = fastTanh((v.lpState - (s2 - s3) * 0.24f) * 1.65f) * v.env2 * 0.58f;

                // Metallic golden blade-ring transient burst
                float blade = (v.elapsed < 0.045f)
                    ? fastNoise(v.noiseState) * (1.0f - v.elapsed / 0.045f) * 0.32f
                    : 0.0f;
                float ring = fastSin(kTwoPi * 1760.0f * v.elapsed) * v.env3 * 0.18f;

                sampleL = (sub + brassL + blade + ring) * envScale * v.panL;
                sampleR = (sub + brassR - blade * 0.8f + ring) * envScale * v.panR;
            } else if (v.theme == 3) {
                // Theme 3 (OCEAN_PARADISE): Cheerful bright double-chirp "キュイン・キュイン!!" hibiscus sparkle
                float fPop = 52.0f + 46.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau028_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fPop * dt);
                float pop = fastSin(v.phase1) * v.env1 * 0.34f;

                // Two rapid bright upward-sweeping hibiscus chirps
                float fChirp = 1120.0f;
                float chirpGate = 1.0f;
                if (v.elapsed < 0.21f) {
                    float u = v.elapsed / 0.21f;
                    fChirp = 1120.0f + 1560.0f * (1.0f - v.pitchEnv2);
                    v.pitchEnv2 = flushDenormal(v.pitchEnv2 * dOceanChirp1_);
                    chirpGate = (u > 0.85f) ? clampf((1.0f - u) / 0.15f, 0.25f, 1.0f) : 1.0f;
                } else {
                    if (v.subStage == 0) {
                        v.subStage = 1;
                        v.pitchEnv2 = 1.0f;
                    }
                    fChirp = 1360.0f + 2060.0f * (1.0f - v.pitchEnv2);
                    v.pitchEnv2 = std::max(0.03337327f, v.pitchEnv2 * dOceanChirp2_);
                    chirpGate = 1.0f;
                }
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fChirp * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fChirp * 1.500f) * dt);
                v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * 2093.005f * dt);

                float fm = 1.35f * v.env4 * fastSin(v.phase3);
                float chirpL = fastSin(v.phase2 + fm) * v.env2 * chirpGate * 0.50f;
                float chirpR = fastSin(v.phase2 - fm + 0.45f) * v.env2 * chirpGate * 0.50f;
                float hibiscusSubPhase = kTwoPi * (2093.005f * 0.75f) * v.elapsed;
                float hibiscus = (fastSin(v.phase4) * 0.6f + fastSin(hibiscusSubPhase) * 0.4f) *
                                 v.env3 * (0.24f + 0.10f * fastSin(v.elapsed * 38.0f));

                sampleL = (pop + chirpL + hibiscus) * envScale * v.panL;
                sampleR = (pop + chirpR + hibiscus * 0.9f) * envScale * v.panR;
            } else if (v.theme == 4) {
                // Theme 4 (NEON_CYBER): Laser-chord harmonic sweep!
                float fSub = 38.0f + 56.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau025_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float sub = fastTanh(1.55f * fastSin(v.phase1)) * v.env1 * 0.50f;

                float sigL = 0.0f;
                float sigR = 0.0f;
                if (v.elapsed < 0.095f) {
                    // Dual opposing cyber-laser sweep (2800->540 Hz + 440->1760 Hz)
                    float u = v.elapsed / 0.095f;
                    float fDown = 540.0f + 2260.0f * (1.0f - u) * (1.0f - u);
                    float fUp = 440.0f + 1320.0f * u * u;
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fDown * dt);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * fUp * dt);
                    v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * (fUp * 2.0f) * dt);
                    float fm = 2.1f * v.env4 * fastSin(v.phase4);
                    sigL = (fastSin(v.phase2 + fm) * 0.46f + fastSin(v.phase3) * 0.36f) * v.env2;
                    sigR = (fastSin(v.phase2 - fm) * 0.36f + fastSin(v.phase3 + 0.5f) * 0.46f) * v.env2;
                } else {
                    // Blooming wide-stereo F#m9/Amaj9 cyber-synth laser chord (F#5, C#6, E6)
                    float t2 = v.elapsed - 0.095f;
                    float vib = 1.0f + 0.008f * fastSin(t2 * 44.0f);
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (739.989f * vib) * dt);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (1108.731f * vib) * dt);
                    v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * (1318.510f * vib) * dt);
                    float fm = 1.4f * v.env4 * fastSin(v.phase4);
                    sigL = (fastSin(v.phase2 + fm) * 0.38f + fastSin(v.phase3) * 0.34f +
                            fastSin(v.phase4 + 0.6f) * 0.26f) * v.env2;
                    sigR = (fastSin(v.phase2 - fm + 0.5f) * 0.34f + fastSin(v.phase3 + 0.9f) * 0.38f +
                            fastSin(v.phase4 - 0.6f) * 0.26f) * v.env3;
                }

                sampleL = (sub + sigL) * envScale * v.panL;
                sampleR = (sub + sigR) * envScale * v.panR;
            } else if (v.theme == 5) {
                // Theme 5 (HANEMONO_CLASSIC): Mechanical brass parlor bell + silver-ball cascade ("チーン・ジャラジャラ!!")
                // 1. Singing brass parlor bell at F6 (1396.913 Hz) with authentic inharmonic partials (2.002x, 2.756x)
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * 1396.913f * dt);
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * 3849.89f * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * 2796.62f * dt);

                float bellFm = 1.55f * v.env4 * fastSin(v.phase2);
                float bellL = (fastSin(v.phase1 + bellFm) * 0.46f +
                               fastSin(v.phase3 + 0.35f) * 0.28f +
                               fastSin(v.phase2) * 0.18f * v.env4) * v.env2;
                float bellR = (fastSin(v.phase1 - bellFm + 0.25f) * 0.46f +
                               fastSin(v.phase3 - 0.35f) * 0.28f +
                               fastSin(v.phase2 + 0.70f) * 0.18f * v.env4) * v.env2;

                // Mechanical brass hammer strike clack (0..18ms)
                float clack = 0.0f;
                if (v.elapsed < 0.018f) {
                    float uClack = 1.0f - (v.elapsed / 0.018f);
                    clack = (fastNoise(v.noiseState) * 0.40f + fastSin(kTwoPi * 155.0f * v.elapsed) * 0.45f) *
                            uClack * uClack * v.env1;
                }

                // 2. Cascading silver-ball tray chime ("ジャラジャラ!!") starting at 65 ms
                float cascL = 0.0f;
                float cascR = 0.0f;
                if (v.elapsed >= 0.065f) {
                    float tCasc = v.elapsed - 0.065f;
                    constexpr float kGrainSec = 0.028f;
                    int grain = static_cast<int>(tCasc / kGrainSec);
                    float u = clampf((tCasc - static_cast<float>(grain) * kGrainSec) / kGrainSec, 0.0f, 1.0f);
                    float oneMinusU = 1.0f - u;
                    float clinkEnv = oneMinusU * oneMinusU * v.env3;

                    float fBall = kHaneBallCascadeHz[grain & 7];
                    v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * fBall * dt);
                    float rawNoise = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.38f * (rawNoise - v.lpState));
                    float steelSpark = (rawNoise - v.lpState) * ((u < 0.22f) ? (1.0f - u / 0.22f) * 0.46f : 0.0f);
                    float ping = (fastSin(v.phase4) * 0.58f +
                                  fastSin(v.phase4 * 2.0f) * 0.28f +
                                  steelSpark) * clinkEnv * 0.62f;

                    float stereoBal = (grain & 1) ? 0.74f : 0.26f;
                    cascL = ping * (1.0f - stereoBal) * 1.45f;
                    cascR = ping * stereoBal * 1.45f;
                }

                sampleL = (clack + bellL + cascL) * envScale * v.panL;
                sampleR = (clack + bellR + cascR) * envScale * v.panR;
            } else if (v.theme == 6) {
                // Theme 6 (HAOU_FIST): Heavy stadium thunder gong + blazing electric guitar harmonic dive-up!
                // 1. Seismic thunder gong sub-boom + inharmonic bronze gong shimmer
                float fSub = 32.0f + 44.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau060_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float sub = fastTanh(1.75f * fastSin(v.phase1)) * v.env1 * 0.58f;

                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * 152.0f * dt);
                // Continuous monotonic phases via elapsed time for inharmonic partials (zero wrap discontinuity!)
                float gongMod = (0.95f + 0.85f * v.env4) * fastSin(kTwoPi * (152.0f * 2.098f) * v.elapsed);
                float gongOvertone = kTwoPi * (152.0f * 1.427f) * v.elapsed;
                float gongBodyL = fastSin(v.phase2 + gongMod) * 0.28f + fastSin(gongOvertone + 0.4f) * 0.16f;
                float gongBodyR = fastSin(v.phase2 - gongMod + 0.5f) * 0.28f + fastSin(gongOvertone - 0.4f) * 0.16f;
                float gongBurst = (v.elapsed < 0.055f)
                    ? fastNoise(v.noiseState) * (1.0f - v.elapsed / 0.055f) * 0.30f
                    : 0.0f;
                float gongL = (gongBodyL * v.env2 + gongBurst) * 0.85f;
                float gongR = (gongBodyR * v.env2 - gongBurst * 0.78f) * 0.85f;

                // 2. Blazing electric guitar pinch-harmonic dive-up (E4 -> E5 -> screaming E6 with vibrato!)
                float gtrL = 0.0f;
                float gtrR = 0.0f;
                if (v.elapsed >= 0.016f) {
                    float tG = v.elapsed - 0.016f;
                    float diveU = clampf(tG / 0.210f, 0.0f, 1.0f);
                    float smoothDive = diveU * diveU * (3.0f - 2.0f * diveU);
                    float vibDepth = 0.011f * clampf((tG - 0.14f) / 0.18f, 0.0f, 1.0f);
                    float vib = 1.0f + vibDepth * fastSin(tG * 38.0f);
                    float fGtr = (329.628f + 988.882f * smoothDive) * vib;  // E4 -> E6

                    float incL = (fGtr * 0.996f) * dt;
                    float incR = (fGtr * 1.004f) * dt;
                    v.phase3 = wrap01(v.phase3 + incL);
                    v.phase4 = wrap01(v.phase4 + incR);

                    float rawL = blepSaw(v.phase3, incL) * 0.70f + fastSin(kTwoPi * v.phase3 * 2.0f) * 0.30f;
                    float rawR = blepSaw(v.phase4, incR) * 0.70f + fastSin(kTwoPi * v.phase4 * 2.0f) * 0.30f;
                    float distL = fastTanh(rawL * 2.25f);
                    float distR = fastTanh(rawR * 2.25f);
                    v.lpState = flushDenormal(v.lpState + 0.34f * (((distL + distR) * 0.5f) - v.lpState));
                    float side = (distL - distR) * 0.42f;
                    float onset = std::min(1.0f, tG / 0.012f);
                    float gGain = v.env3 * onset * 0.44f;
                    gtrL = (v.lpState + side) * gGain;
                    gtrR = (v.lpState - side) * gGain;
                }

                sampleL = (sub + gongL + gtrL) * envScale * v.panL;
                sampleR = (sub + gongR + gtrR) * envScale * v.panR;
            } else if (v.theme == 7) {
                // Theme 7 (LUPIN_FUNK): Mechanical steel trigger-cock click + explosive gold brass horn stab!
                float clickL = 0.0f;
                float clickR = 0.0f;
                // 1. Trigger-cock double-click ("カチッ…ガチャッ!!") using continuous v.elapsed (zero wrap clicks!)
                if (v.elapsed < 0.015f) {
                    float u1 = 1.0f - (v.elapsed / 0.015f);
                    float envC1 = u1 * u1;
                    float steel1 = (fastSin(kTwoPi * 4120.0f * v.elapsed) * 0.44f +
                                    fastSin(kTwoPi * 6840.0f * v.elapsed) * 0.30f +
                                    fastNoise(v.noiseState) * 0.45f) * envC1 * 0.68f;
                    clickL += steel1 * 1.08f;
                    clickR += steel1 * 0.92f;
                }
                if (v.elapsed >= 0.026f && v.elapsed < 0.048f) {
                    float t2 = v.elapsed - 0.026f;
                    float u2 = 1.0f - (t2 / 0.022f);
                    float envC2 = u2 * u2;
                    float steel2 = (fastSin(kTwoPi * 185.0f * t2) * 0.42f +
                                    fastSin(kTwoPi * 2460.0f * t2) * 0.40f +
                                    fastSin(kTwoPi * 5180.0f * t2) * 0.26f +
                                    fastNoise(v.noiseState) * 0.50f) * envC2 * 0.74f;
                    clickL += steel2 * 0.92f;
                    clickR += steel2 * 1.08f;
                }

                // 2. Explosive Gold Brass Horn Stab (D7#9 / Dm9 jazz-funk hit starting cleanly at 48 ms!)
                float hornL = 0.0f;
                float hornR = 0.0f;
                if (v.elapsed >= 0.048f) {
                    float tH = v.elapsed - 0.048f;
                    float stabAttack = std::min(1.0f, tH / 0.009f);
                    float fSub = 36.0f + 56.0f * v.pitchEnv1;
                    v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau036_);
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                    float sub = fastTanh(1.65f * fastSin(v.phase1)) * v.env1 * stabAttack * 0.48f;

                    float i2 = v.inc2;
                    float i3 = v.inc3 * 1.0035f;
                    float i4 = v.inc4 * 0.9965f;
                    v.phase2 = wrap01(v.phase2 + i2);
                    v.phase3 = wrap01(v.phase3 + i3);
                    v.phase4 = wrap01(v.phase4 + i4);
                    float s1 = blepSaw(v.phase2, i2);
                    float s2 = blepSaw(v.phase3, i3);
                    float s3 = blepSaw(v.phase4, i4);
                    // High A5 trumpet sparkle via continuous elapsed time (zero phase discontinuity)
                    float trumpTop = fastSin(kTwoPi * 880.0f * tH) * 0.22f * v.env3;

                    float rawMid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                    float rawSide = (s2 - s3) * 0.30f;
                    float lpCoeff = 0.16f + 0.52f * v.env4;
                    v.lpState = flushDenormal(v.lpState + lpCoeff * (rawMid - v.lpState));
                    float brassBloom = v.env2 * stabAttack * 0.58f;
                    hornL = sub + fastTanh((v.lpState + rawSide + trumpTop) * 1.55f) * brassBloom;
                    hornR = sub + fastTanh((v.lpState - rawSide - trumpTop * 0.8f) * 1.55f) * brassBloom;
                }

                sampleL = (clickL + hornL) * envScale * v.panL;
                sampleR = (clickR + hornR) * envScale * v.panR;
            } else if (v.theme == 8) {
                // Theme 8 (SENGOKU_ZAN): Kabuki Hyoshigi double-crack ("カァッ!!") +
                // Razor-sharp Katana steel unsheathing sweep ("シャキーン!!") + Thunderous 52 Hz O-Daiko boom!
                float hyoL = 0.0f;
                float hyoR = 0.0f;
                // 1. Kabuki Hyoshigi hardwood clapper double-crack (0..22 ms & 34..58 ms, continuous elapsed -> zero clicks!)
                if (v.elapsed < 0.022f) {
                    float uH1 = 1.0f - (v.elapsed / 0.022f);
                    float cH1 = (fastSin(kTwoPi * 1420.0f * v.elapsed) * 0.44f +
                                 fastSin(kTwoPi * 2890.0f * v.elapsed) * 0.34f +
                                 fastSin(kTwoPi * 4360.0f * v.elapsed) * 0.22f +
                                 fastNoise(v.noiseState) * 0.36f) * uH1 * uH1 * 0.72f;
                    hyoL += cH1 * 1.12f;
                    hyoR += cH1 * 0.88f;
                }
                if (v.elapsed >= 0.034f && v.elapsed < 0.058f) {
                    float tH2 = v.elapsed - 0.034f;
                    float uH2 = 1.0f - (tH2 / 0.024f);
                    float cH2 = (fastSin(kTwoPi * 1510.0f * tH2) * 0.44f +
                                 fastSin(kTwoPi * 3040.0f * tH2) * 0.34f +
                                 fastSin(kTwoPi * 4580.0f * tH2) * 0.24f +
                                 fastNoise(v.noiseState) * 0.40f) * uH2 * uH2 * 0.80f;
                    hyoL += cH2 * 0.88f;
                    hyoR += cH2 * 1.14f;
                }

                // 2. Razor-sharp Katana steel unsheathing sweep ("シャキーン!!") starting at 52 ms
                float katL = 0.0f;
                float katR = 0.0f;
                if (v.elapsed >= 0.052f) {
                    float tK = v.elapsed - 0.052f;
                    float kAttack = std::min(1.0f, tK / 0.008f);
                    float uK = clampf(tK / 0.140f, 0.0f, 1.0f);
                    float fBlade = 1650.0f + 3650.0f * uK * (2.0f - uK);  // 1650 -> 5300 Hz razor draw!
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fBlade * dt);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fBlade * 1.4142135f) * dt);
                    v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * 3520.0f * dt);

                    float rawScrape = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.36f * (rawScrape - v.lpState));
                    float steelScrape = (rawScrape - v.lpState) * (1.0f / (1.0f + tK * 15.0f)) * v.env4 * 0.46f;
                    float bladeRing = (fastSin(v.phase2) * 0.40f +
                                       fastSin(v.phase3) * 0.28f +
                                       fastSin(v.phase4) * 0.22f * v.env3) * v.env2 * kAttack * 0.46f;
                    float bladeSide = (fastSin(v.phase3) * 0.18f + steelScrape * 0.45f) * v.env2 * kAttack;
                    katL = bladeRing + steelScrape * 0.75f + bladeSide;
                    katR = bladeRing + steelScrape * 0.75f - bladeSide;
                }

                // 3. Thunderous 52 Hz O-Daiko war drum boom ("ドォォン!!") landing at 105 ms (zero std::exp!)
                float taiko = 0.0f;
                if (v.elapsed >= 0.105f) {
                    float tD = v.elapsed - 0.105f;
                    float dAttack = std::min(1.0f, tD / 0.004f);
                    float pDenom = 1.0f + tD * 28.0f;
                    float fOdaiko = 52.0f + 98.0f / (pDenom * pDenom);
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fOdaiko * dt);
                    float bachiThump = (tD < 0.016f)
                        ? (1.0f - tD / 0.016f) * (1.0f - tD / 0.016f) *
                          (fastSin(kTwoPi * 195.0f * tD) * 0.42f + fastNoise(v.noiseState) * 0.28f)
                        : 0.0f;
                    float hideBody = fastSin(v.phase1) * 0.82f + fastSin(v.phase1 * 2.0f) * 0.20f;
                    taiko = fastTanh(1.72f * (hideBody + bachiThump)) * v.env1 * dAttack * 0.62f;
                }

                sampleL = (hyoL + katL + taiko) * envScale * v.panL;
                sampleR = (hyoR + katR + taiko) * envScale * v.panR;
            } else if (v.theme == 9) {
                // Theme 9 (STELLAR_ANGEL): Shimmering Golden Harp upward glissando +
                // Resonant Cathedral Bell chime + warm celestial sub-swell! (zero std::exp, zero wrap clicks!)
                // 1. Warm E1/E2 celestial cathedral organ-pedal sub-swell
                float subSwell = std::min(1.0f, v.elapsed / 0.045f);
                float subDenom = 1.0f + v.elapsed * 9.0f;
                float fPedal = 41.203f + 41.203f / (subDenom * subDenom);  // Smooth bloom into E1 (41.2 Hz)
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fPedal * dt);
                float sub = fastTanh(1.42f * (fastSin(v.phase1) * 0.78f + fastSin(v.phase1 * 2.0f) * 0.28f)) *
                            v.env1 * subSwell * 0.48f;

                // 2. Shimmering 8-note Golden Harp upward glissando in E-Major9 (0..240 ms, sweeping L -> R)
                float harpL = 0.0f;
                float harpR = 0.0f;
                for (int hIdx = 0; hIdx < 8; ++hIdx) {
                    float tH = v.elapsed - static_cast<float>(hIdx) * 0.028f;
                    if (tH >= 0.0f && tH < 0.420f) {
                        float hAtk = std::min(1.0f, tH / 0.0025f);
                        float hDec = 1.0f / (1.0f + tH * 9.5f);
                        float hBright = 1.0f / (1.0f + tH * 34.0f);
                        float fH = kStellarHarpGliss8Hz[hIdx];
                        float hTone = (fastSin(kTwoPi * fH * tH) * 0.64f +
                                       fastSin(kTwoPi * (fH * 2.0f) * tH) * (0.24f + 0.16f * hBright) +
                                       fastSin(kTwoPi * (fH * 3.0f) * tH) * (0.14f * hBright) +
                                       fastSin(kTwoPi * (fH * 4.0f) * tH) * (0.08f * hBright)) *
                                      hAtk * hDec * hDec * 0.34f;
                        float hPan = 0.18f + (static_cast<float>(hIdx) / 7.0f) * 0.64f;
                        harpL += hTone * (1.0f - hPan) * 1.40f;
                        harpR += hTone * hPan * 1.40f;
                    }
                }

                // 3. Resonant Cathedral Bell chime at E6 (1318.51 Hz) landing at 105 ms with luminous stereo halo!
                float bellL = 0.0f;
                float bellR = 0.0f;
                if (v.elapsed >= 0.105f) {
                    float tB = v.elapsed - 0.105f;
                    float bAtk = std::min(1.0f, tB / 0.003f);
                    float bBright = 1.0f / (1.0f + tB * 18.0f);
                    float bChor = 0.55f * fastSin(kTwoPi * 3.2f * tB);
                    float hum = fastSin(kTwoPi * 659.255f * tB) * 0.28f;          // E5 cathedral hum tone
                    float prime = fastSin(kTwoPi * 1318.510f * tB) * 0.42f;       // E6 prime bell
                    float fifth = fastSin(kTwoPi * 1975.533f * tB + bChor) * 0.22f;  // B6 luminous fifth
                    float nom = fastSin(kTwoPi * 2637.020f * tB - bChor) * (0.20f * bBright);  // E7 nominal
                    float chimeL = (hum + prime + fifth * 1.12f + nom) * v.env2 * bAtk * 0.56f;
                    float chimeR = (hum + prime + fifth * 0.88f - nom * 0.85f) * v.env2 * bAtk * 0.56f;
                    bellL = chimeL;
                    bellR = chimeR;
                }

                sampleL = (sub + harpL * v.env3 + bellL) * envScale * v.panL;
                sampleR = (sub + harpR * v.env3 + bellR) * envScale * v.panR;
            } else if (v.theme == 10) {
                // Theme 10 (RAIJIN_GOD): Sub-bass thunder thump + crackling electric Tesla-coil plasma arc sweep +
                // high-voltage D6/A6 crystalline electric chime! (zero std::exp, zero wrap clicks!)
                // 1. Seismic sub-bass thunder thump (34 Hz + 78 Hz drop)
                float fThump = 34.0f + 78.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau055_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fThump * dt);
                float sub = fastTanh(1.78f * (fastSin(v.phase1) * 0.82f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                            v.env1 * 0.56f;

                // 2. Crackling electric Tesla-coil plasma arc sweep (460 Hz -> 2680 Hz FM arc + filtered stereo crackle)
                float arcU = clampf(v.elapsed / 0.160f, 0.0f, 1.0f);
                float fArc = 460.0f + 2220.0f * arcU * arcU;
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fArc * dt);
                float rawSpark = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.34f * (rawSpark - v.lpState));
                float cracklePulse = 0.55f + 0.45f * fastSin(kTwoPi * 68.0f * v.elapsed);
                float crackleEnv = (v.elapsed < 0.240f) ? (1.0f - v.elapsed / 0.240f) : 0.0f;
                float crackle = fastTanh((rawSpark - v.lpState * 0.55f) * 1.45f) * crackleEnv * cracklePulse * 0.36f;

                float teslaFm = (1.65f * v.env4 + 0.45f) * fastSin(v.phase2 * 2.0f);
                float arcGate = 1.0f / (1.0f + v.elapsed * 9.0f);
                float arcL = (fastSin(v.phase2 + teslaFm) * 0.40f + fastSin(v.phase2 * 3.0f) * 0.16f) * v.env2 * arcGate;
                float arcR = (fastSin(v.phase2 - teslaFm + 0.5f) * 0.40f - fastSin(v.phase2 * 3.0f) * 0.16f) * v.env2 * arcGate;

                // 3. Blazing high-voltage D6 + A6 + D7 crystalline electric chime landing at 78 ms!
                float chimeL = 0.0f;
                float chimeR = 0.0f;
                if (v.elapsed >= 0.078f) {
                    float tCh = v.elapsed - 0.078f;
                    float chAtk = std::min(1.0f, tCh / 0.004f);
                    float chVib = 1.0f + 0.006f * fastSin(kTwoPi * 7.2f * tCh);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (1174.659f * chVib) * dt);  // D6
                    v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * (1760.000f * chVib) * dt);  // A6
                    float fmVolt = (1.80f / (1.0f + tCh * 16.0f)) * fastSin(v.phase3 * 2.0f);
                    float chor = 0.60f * fastSin(kTwoPi * 5.2f * tCh);
                    chimeL = (fastSin(v.phase3 + fmVolt) * 0.44f +
                              fastSin(v.phase4 + chor) * 0.30f +
                              fastSin(v.phase3 * 2.0f) * 0.14f) * v.env3 * chAtk * 0.58f;
                    chimeR = (fastSin(v.phase3 - fmVolt + 0.4f) * 0.44f +
                              fastSin(v.phase4 - chor) * 0.30f +
                              fastSin(v.phase3 * 2.0f + 0.5f) * 0.14f) * v.env3 * chAtk * 0.58f;
                }

                sampleL = (sub + arcL + crackle + chimeL) * envScale * v.panL;
                sampleR = (sub + arcR - crackle * 0.85f + chimeR) * envScale * v.panR;
            } else if (v.theme == 11) {
                // Theme 11 (DRAGON_PHOENIX): Seismic Dragon Roar sub-brass rumble + Imperial Temple Gong +
                // shimmering rising Phoenix crystal chime cascade! (zero std::exp, zero wrap clicks!)
                // 1. Seismic Dragon Roar sub-brass rumble (32 Hz + 76 Hz pitch drop + E1/B1 growling low brass!)
                float fRoar = 32.0f + 76.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau060_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fRoar * dt);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                float roarBrassRaw = blepSaw(v.phase2, v.inc2) * 0.48f + blepSaw(v.phase3, v.inc3) * 0.36f;
                float roarCut = 0.09f + 0.24f * v.env4;
                v.lpState = flushDenormal(v.lpState + roarCut * (roarBrassRaw - v.lpState));
                float roarAtk = std::min(1.0f, v.elapsed / 0.005f);
                float dragonSub = fastTanh(1.75f * (fastSin(v.phase1) * 0.72f +
                                                    fastSin(v.phase1 * 2.0f) * 0.16f +
                                                    v.lpState * 0.65f)) * v.env1 * roarAtk * 0.52f;

                // 2. Resonant Bronze Imperial Temple Gong (continuous t -> exact inharmonic bronze partials, zero clicks!)
                float gongL = 0.0f;
                float gongR = 0.0f;
                if (v.elapsed >= 0.010f) {
                    float tG = v.elapsed - 0.010f;
                    float gAtk = std::min(1.0f, tG / 0.006f);
                    float gBloom = 0.72f + 0.28f * fastSin(kTwoPi * 3.4f * tG);
                    float gBr = 1.0f / (1.0f + tG * 8.5f);
                    float gMallet = (tG < 0.022f)
                        ? (1.0f - tG / 0.022f) * fastNoise(v.noiseState) * 0.26f
                        : 0.0f;
                    float gCore = fastSin(kTwoPi * 82.407f * tG) * 0.34f +
                                  fastSin(kTwoPi * 123.471f * tG) * 0.24f +
                                  fastSin(kTwoPi * 191.20f * tG) * 0.20f;
                    float gShim = fastSin(kTwoPi * 314.80f * tG) * (0.18f * gBr) +
                                  fastSin(kTwoPi * 489.60f * tG) * (0.14f * gBr) +
                                  fastSin(kTwoPi * 728.50f * tG) * (0.10f * gBr);
                    gongL = fastTanh((gCore + gShim * 1.15f + gMallet) * 1.32f) * v.env2 * gAtk * gBloom * 0.44f;
                    gongR = fastTanh((gCore - gShim * 0.92f + gMallet * 0.85f) * 1.32f) * v.env2 * gAtk * gBloom * 0.44f;
                }

                // 3. Shimmering rising 8-note Phoenix crystal chime cascade (55..360 ms, E5 -> B6 sweeping L -> R!)
                float phxL = 0.0f;
                float phxR = 0.0f;
                for (int pIdx = 0; pIdx < 8; ++pIdx) {
                    float tP = v.elapsed - (0.055f + static_cast<float>(pIdx) * 0.036f);
                    if (tP >= 0.0f && tP < 0.380f) {
                        float pAtk = std::min(1.0f, tP / 0.0025f);
                        float pDec = 1.0f / (1.0f + tP * 10.5f);
                        float pBr = 1.0f / (1.0f + tP * 28.0f);
                        float fP = kDragonPhoenixChime8Hz[pIdx];
                        float pFm = (1.35f * pBr) * fastSin(kTwoPi * (fP * 2.0f) * tP);
                        float pSig = (fastSin(kTwoPi * fP * tP + pFm) * 0.60f +
                                      fastSin(kTwoPi * (fP * 2.0f) * tP) * (0.24f * pBr + 0.10f) +
                                      fastSin(kTwoPi * (fP * 3.0f) * tP) * (0.14f * pBr)) *
                                     pAtk * pDec * pDec * 0.34f;
                        float pPan = 0.16f + (static_cast<float>(pIdx) / 7.0f) * 0.68f;
                        phxL += pSig * (1.0f - pPan) * 1.40f;
                        phxR += pSig * pPan * 1.40f;
                    }
                }
                // Radiant Phoenix crystalline E6+B6 high-altitude halo tail landing at 280 ms
                if (v.elapsed >= 0.280f) {
                    float tHalo = v.elapsed - 0.280f;
                    float hAtk = std::min(1.0f, tHalo / 0.014f);
                    float hVib = 1.0f + 0.005f * fastSin(kTwoPi * 6.2f * tHalo);
                    v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * (1318.510f * hVib) * dt);  // E6
                    float hChor = 0.55f * fastSin(kTwoPi * 4.6f * tHalo);
                    float haloL = (fastSin(v.phase4 + hChor) * 0.44f + fastSin(v.phase4 * 2.0f) * 0.16f) * v.env3 * hAtk * 0.34f;
                    float haloR = (fastSin(v.phase4 - hChor + 0.45f) * 0.44f + fastSin(v.phase4 * 2.0f + 0.5f) * 0.16f) * v.env3 * hAtk * 0.34f;
                    phxL += haloL;
                    phxR += haloR;
                }

                sampleL = (dragonSub + gongL + phxL * v.env3) * envScale * v.panL;
                sampleR = (dragonSub + gongR + phxR * v.env3) * envScale * v.panR;
            } else if (v.theme == 12) {
                // Theme 12 (VALKYRIE_TRANCE): Plasma-Wing Ignition Sweep + thruster sub-booster +
                // rising 6-note Valkyrie plasma lock-on chime & cyber-trance halo! (zero std::exp, zero wrap clicks!)
                // 1. Tight plasma booster sub-drop (38 Hz + 86 Hz sweep)
                float fBoost = 38.0f + 86.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau055_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fBoost * dt);
                float boostAtk = std::min(1.0f, v.elapsed / 0.003f);
                float subBoost = fastTanh(1.78f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                                 v.env1 * boostAtk * 0.52f;

                // 2. Soaring laser-trance plasma-wing ignition sweep (480 -> 2880 Hz + ion air sweep)
                float ignU = clampf(v.elapsed / 0.155f, 0.0f, 1.0f);
                float fIgn = 480.0f + 2400.0f * ignU * ignU;
                v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * fIgn * dt);
                float rawIon = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.30f * (rawIon - v.lpState));
                float ionEnv = (v.elapsed < 0.210f) ? (1.0f - v.elapsed / 0.210f) : 0.0f;
                float ionWhoosh = fastTanh((rawIon - v.lpState * 0.50f) * 1.35f) * ionEnv * 0.26f;

                float ignFm = (1.60f * v.env4 + 0.35f) * fastSin(v.phase4 * 2.0f);
                float ignGate = 1.0f / (1.0f + v.elapsed * 8.5f);
                float sweepL = (fastSin(v.phase4 + ignFm) * 0.40f + fastSin(v.phase4 * 3.0f) * 0.14f) * v.env2 * ignGate;
                float sweepR = (fastSin(v.phase4 - ignFm + 0.45f) * 0.40f - fastSin(v.phase4 * 3.0f) * 0.14f) * v.env2 * ignGate;

                // 3. Rising 6-note Valkyrie plasma lock-on chime (50..250 ms, A5 -> C#7 sweeping L -> R!)
                float lockL = 0.0f;
                float lockR = 0.0f;
                for (int cIdx = 0; cIdx < 6; ++cIdx) {
                    float tC = v.elapsed - (0.050f + static_cast<float>(cIdx) * 0.036f);
                    if (tC >= 0.0f && tC < 0.360f) {
                        float cAtk = std::min(1.0f, tC / 0.0025f);
                        float cDec = 1.0f / (1.0f + tC * 10.5f);
                        float cBr = 1.0f / (1.0f + tC * 26.0f);
                        float fC = kValkyrieIgnitionChime6Hz[cIdx];
                        float cFm = (1.40f * cBr) * fastSin(kTwoPi * (fC * 2.0f) * tC);
                        float cSig = (fastSin(kTwoPi * fC * tC + cFm) * 0.62f +
                                      fastSin(kTwoPi * (fC * 2.0f) * tC) * (0.24f * cBr + 0.08f) +
                                      fastSin(kTwoPi * (fC * 3.0f) * tC) * (0.12f * cBr)) *
                                     cAtk * cDec * cDec * 0.34f;
                        float cPan = 0.16f + (static_cast<float>(cIdx) / 5.0f) * 0.68f;
                        lockL += cSig * (1.0f - cPan) * 1.40f;
                        lockR += cSig * cPan * 1.40f;
                    }
                }
                // Lush stereo supersaw A5/A6 cyber lock-on halo landing at 155 ms!
                if (v.elapsed >= 0.155f) {
                    float tH = v.elapsed - 0.155f;
                    float hAtk = std::min(1.0f, tH / 0.012f);
                    v.phase2 = wrap01(v.phase2 + v.inc2);
                    v.phase3 = wrap01(v.phase3 + v.inc3);
                    float sawL = blepSaw(v.phase2, v.inc2);
                    float sawR = blepSaw(v.phase3, v.inc3);
                    float shimmer = fastSin(kTwoPi * v.phase2 * 2.0f) * 0.24f;
                    lockL += fastTanh((sawL * 0.42f + shimmer) * 1.32f) * v.env3 * hAtk * 0.34f;
                    lockR += fastTanh((sawR * 0.42f - shimmer * 0.85f) * 1.32f) * v.env3 * hAtk * 0.34f;
                }

                sampleL = (subBoost + sweepL + ionWhoosh + lockL * v.env3) * envScale * v.panL;
                sampleR = (subBoost + sweepR - ionWhoosh * 0.85f + lockR * v.env3) * envScale * v.panR;
            } else if (v.theme == 13) {
                // Theme 13 (PHARAOH_SWING): Egyptian Golden Temple Gong + Darbuka Doum-Tek snap +
                // 6-note D Hijaz Oud Glissando + explosive Hijaz Big-Band Brass Horn Stab! (zero std::exp, zero wrap clicks!)
                // 1. Egyptian Golden Temple Gong + Darbuka Doum fundamental (73.42 Hz D2 + pitch-drop punch)
                float fDoum = 42.0f + 96.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau036_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDoum * dt);
                float gAtk = std::min(1.0f, v.elapsed / 0.0035f);
                float doumSub = fastTanh(1.78f * (fastSin(v.phase1) * 0.82f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                                v.env1 * gAtk * 0.50f;

                // Continuous-time Golden Temple Gong bronze shimmer + crisp Darbuka Tek snap at 38 ms
                float tG = v.elapsed;
                float gBr = 1.0f / (1.0f + tG * 8.5f);
                float gCore = fastSin(kTwoPi * 73.416f * tG) * 0.28f +
                              fastSin(kTwoPi * 146.832f * tG) * 0.24f +
                              fastSin(kTwoPi * 204.50f * tG) * 0.18f;
                float gShim = fastSin(kTwoPi * 326.00f * tG) * (0.18f * gBr) +
                              fastSin(kTwoPi * 512.00f * tG) * (0.14f * gBr);
                float tekL = 0.0f;
                float tekR = 0.0f;
                if (v.elapsed >= 0.036f && v.elapsed < 0.072f) {
                    float tT = v.elapsed - 0.036f;
                    float uT = 1.0f - (tT / 0.036f);
                    float tekSig = (fastSin(kTwoPi * 485.0f * tT) * 0.44f +
                                    fastSin(kTwoPi * 970.0f * tT) * 0.24f +
                                    fastNoise(v.noiseState) * 0.36f) * uT * uT * 0.62f;
                    tekL = tekSig * 1.14f;
                    tekR = tekSig * 0.86f;
                }
                float gongL = fastTanh((gCore + gShim * 1.12f) * 1.30f) * v.env1 * gAtk * 0.36f + tekL;
                float gongR = fastTanh((gCore - gShim * 0.90f) * 1.30f) * v.env1 * gAtk * 0.36f + tekR;

                // 2. Rapid 6-note exotic D Hijaz Oud Glissando (42..222 ms, D5 -> D6 sweeping L -> R!)
                float oudL = 0.0f;
                float oudR = 0.0f;
                for (int oIdx = 0; oIdx < 6; ++oIdx) {
                    float tO = v.elapsed - (0.042f + static_cast<float>(oIdx) * 0.034f);
                    if (tO >= 0.0f && tO < 0.340f) {
                        float oAtk = std::min(1.0f, tO / 0.0022f);
                        float oDec = 1.0f / (1.0f + tO * 10.5f);
                        float oBr = 1.0f / (1.0f + tO * 28.0f);
                        float fO = kPharaohOudGliss6Hz[oIdx];
                        // Double-course slightly detuned oud pair (pure continuous time -> zero clicks!)
                        float oPair = (fastSin(kTwoPi * (fO * 0.9982f) * tO) + fastSin(kTwoPi * (fO * 1.0018f) * tO)) * 0.32f;
                        float oHarm = fastSin(kTwoPi * (fO * 2.0f) * tO) * (0.24f * oBr + 0.08f) +
                                      fastSin(kTwoPi * (fO * 3.0f) * tO) * (0.14f * oBr);
                        float oSig = fastTanh((oPair + oHarm) * 1.28f) * oAtk * oDec * oDec * 0.38f;
                        float oPan = 0.16f + (static_cast<float>(oIdx) / 5.0f) * 0.68f;
                        oudL += oSig * (1.0f - oPan) * 1.40f;
                        oudR += oSig * oPan * 1.40f;
                    }
                }

                // 3. Explosive Hijaz Big-Band Brass Horn Stab landing at 175 ms (D4 + F#4 + Eb5!)
                float hornL = 0.0f;
                float hornR = 0.0f;
                if (v.elapsed >= 0.175f) {
                    float tH = v.elapsed - 0.175f;
                    float hAtk = std::min(1.0f, tH / 0.009f);
                    float i2 = v.inc2;
                    float i3 = v.inc3 * 1.0032f;
                    float i4 = v.inc4 * 0.9968f;
                    v.phase2 = wrap01(v.phase2 + i2);
                    v.phase3 = wrap01(v.phase3 + i3);
                    v.phase4 = wrap01(v.phase4 + i4);
                    float s1 = blepSaw(v.phase2, i2);
                    float s2 = blepSaw(v.phase3, i3);
                    float s3 = blepSaw(v.phase4, i4);
                    float hMid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                    float hSide = (s2 - s3) * 0.32f;
                    float lpC = 0.18f + 0.46f * v.env4;
                    v.lpState = flushDenormal(v.lpState + lpC * (hMid - v.lpState));
                    float hGain = v.env2 * hAtk * 0.48f;
                    hornL = fastTanh((v.lpState + hSide) * 1.48f) * hGain;
                    hornR = fastTanh((v.lpState - hSide) * 1.48f) * hGain;
                }

                sampleL = (doumSub + gongL + oudL * v.env3 + hornL) * envScale * v.panL;
                sampleR = (doumSub + gongR + oudR * v.env3 + hornR) * envScale * v.panR;
            } else if (v.theme == 14) {
                // Theme 14 (PRISM_AURORA): Hologram Prism Euro-Dance Saki-Bare —
                // chest-slam sub-drop + stereo prism supersaw burst + 6-note F#m/A/D/E aurora bell cascade!
                float fDrop = 36.0f + 86.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau032_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                float pAtk = std::min(1.0f, v.elapsed / 0.003f);
                float sub = fastTanh(1.92f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                            v.env1 * pAtk * 0.54f;

                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                float sL = blepSaw(v.phase2, v.inc2) * 0.42f + fastSin(kTwoPi * v.phase2) * 0.34f;
                float sR = blepSaw(v.phase3, v.inc3) * 0.42f + fastSin(kTwoPi * v.phase3) * 0.34f;
                float lpC = 0.22f + 0.42f * v.env4;
                v.lpState = flushDenormal(v.lpState + lpC * (((sL + sR) * 0.5f) - v.lpState));
                float side = (sL - sR) * 0.5f;
                float prismL = fastTanh((v.lpState + side) * 1.38f) * v.env2 * pAtk * 0.38f;
                float prismR = fastTanh((v.lpState - side) * 1.38f) * v.env2 * pAtk * 0.38f;

                float bellL = 0.0f;
                float bellR = 0.0f;
                for (int bIdx = 0; bIdx < 6; ++bIdx) {
                    float tB = v.elapsed - (0.020f + static_cast<float>(bIdx) * 0.032f);
                    if (tB >= 0.0f && tB < 0.360f) {
                        float bAtk = std::min(1.0f, tB / 0.002f);
                        float bDec = 1.0f / (1.0f + tB * 9.5f);
                        float bBr = 1.0f / (1.0f + tB * 24.0f);
                        float fB = kPrismBellChime6Hz[bIdx];
                        float bFm = (1.35f * bBr) * fastSin(kTwoPi * (fB * 2.0f) * tB);
                        float bSig = (fastSin(kTwoPi * fB * tB + bFm) * 0.60f +
                                      fastSin(kTwoPi * (fB * 2.0f) * tB) * (0.24f * bBr + 0.08f) +
                                      fastSin(kTwoPi * (fB * 3.0f) * tB) * (0.14f * bBr)) *
                                     bAtk * bDec * bDec * 0.36f;
                        float bPan = 0.16f + (static_cast<float>(bIdx) / 5.0f) * 0.68f;
                        bellL += bSig * (1.0f - bPan) * 1.40f;
                        bellR += bSig * bPan * 1.40f;
                    }
                }
                sampleL = (sub + prismL + bellL * v.env3) * envScale * v.panL;
                sampleR = (sub + prismR + bellR * v.env3) * envScale * v.panR;
            } else if (v.theme == 15) {
                // Theme 15 (ABYSSAL_TIDE): Deep-Sea Melodic DnB Saki-Bare —
                // seismic deep-sea pressure sub-reese + sonar sweep + 6-note C#m/Em chime surge!
                float fDrop = 34.0f + 82.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau036_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                float aAtk = std::min(1.0f, v.elapsed / 0.004f);
                float reeseRaw = blepSaw(v.phase2, v.inc2) * 0.45f + blepSaw(v.phase3, v.inc3) * 0.45f;
                v.lpState = flushDenormal(v.lpState + (0.14f + 0.28f * v.env4) * (reeseRaw - v.lpState));
                float sub = fastTanh(1.88f * (fastSin(v.phase1) * 0.78f + v.lpState * 0.56f)) *
                            v.env1 * aAtk * 0.54f;

                float sonarL = 0.0f;
                float sonarR = 0.0f;
                for (int sIdx = 0; sIdx < 6; ++sIdx) {
                    float tS = v.elapsed - (0.024f + static_cast<float>(sIdx) * 0.036f);
                    if (tS >= 0.0f && tS < 0.380f) {
                        float sAtk = std::min(1.0f, tS / 0.0025f);
                        float sDec = 1.0f / (1.0f + tS * 9.0f);
                        float sBr = 1.0f / (1.0f + tS * 22.0f);
                        float fS = kAbyssalSonar6Hz[sIdx];
                        float sSig = (fastSin(kTwoPi * fS * tS) * 0.62f +
                                      fastSin(kTwoPi * (fS * 2.0f) * tS) * (0.22f * sBr + 0.08f) +
                                      fastSin(kTwoPi * (fS * 3.0f) * tS) * (0.12f * sBr)) *
                                     sAtk * sDec * sDec * 0.38f;
                        float sPan = 0.16f + (static_cast<float>(sIdx) / 5.0f) * 0.68f;
                        sonarL += sSig * (1.0f - sPan) * 1.40f;
                        sonarR += sSig * sPan * 1.40f;
                    }
                }
                sampleL = (sub + sonarL * v.env2) * envScale * v.panL;
                sampleR = (sub + sonarR * v.env2) * envScale * v.panR;
            } else if (v.theme == 16) {
                // Theme 16 (SOLAR_HYMN): Festival Taiko Solar Sub-Slam + Radiant F-Lydian Brass Blast + 6-note Harp!
                float fDrop = 38.0f + 84.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau036_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                float solAtk = std::min(1.0f, v.elapsed / 0.0035f);
                float sub = fastTanh(1.94f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                            v.env1 * solAtk * 0.56f;
                float brL = blepSaw(v.phase2, v.inc2) * 0.44f + fastSin(kTwoPi * v.phase2) * 0.34f;
                float brR = blepSaw(v.phase3, v.inc3) * 0.44f + fastSin(kTwoPi * v.phase3) * 0.34f;
                float brCut = 0.20f + 0.40f * v.env4;
                v.lpState = flushDenormal(v.lpState + brCut * (((brL + brR) * 0.5f) - v.lpState));
                float brSide = (brL - brR) * 0.5f;
                float brassL = fastTanh((v.lpState + brSide) * 1.42f) * v.env2 * solAtk * 0.40f;
                float brassR = fastTanh((v.lpState - brSide) * 1.42f) * v.env2 * solAtk * 0.40f;

                float harpL = 0.0f;
                float harpR = 0.0f;
                for (int hIdx = 0; hIdx < 6; ++hIdx) {
                    float tH = v.elapsed - (0.022f + static_cast<float>(hIdx) * 0.032f);
                    if (tH >= 0.0f && tH < 0.380f) {
                        float hAtk = std::min(1.0f, tH / 0.0022f);
                        float hDec = 1.0f / (1.0f + tH * 9.0f);
                        float hBr = 1.0f / (1.0f + tH * 22.0f);
                        float fH = kSolarHarp6Hz[hIdx];
                        float hSig = (fastSin(kTwoPi * fH * tH) * 0.62f +
                                      fastSin(kTwoPi * (fH * 2.0f) * tH) * (0.24f * hBr + 0.08f) +
                                      fastSin(kTwoPi * (fH * 3.0f) * tH) * (0.14f * hBr)) *
                                     hAtk * hDec * hDec * 0.38f;
                        float hPan = 0.16f + (static_cast<float>(hIdx) / 5.0f) * 0.68f;
                        harpL += hSig * (1.0f - hPan) * 1.40f;
                        harpR += hSig * hPan * 1.40f;
                    }
                }
                sampleL = (sub + brassL + harpL * v.env3) * envScale * v.panL;
                sampleR = (sub + brassR + harpR * v.env3) * envScale * v.panR;
            } else if (v.theme == 17) {
                // Theme 17 (CYBER_KRUUN): Bouncy Slap-Sub Funk Drop + Vocoder Resonant Stab + 6-note Glitch Blip!
                float fDrop = 40.0f + 92.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                float ckAtk = std::min(1.0f, v.elapsed / 0.003f);
                float sub = fastTanh(1.90f * (fastSin(v.phase1) * 0.80f + fastSin(v.phase1 * 2.0f) * 0.26f)) *
                            v.env1 * ckAtk * 0.54f;
                float vocMod = 0.65f + 0.35f * fastSin(kTwoPi * 24.0f * v.elapsed);
                float vL = (blepSaw(v.phase2, v.inc2) * 0.44f + fastSin(kTwoPi * v.phase2 * 2.0f) * 0.24f) * vocMod;
                float vR = (blepSaw(v.phase3, v.inc3) * 0.44f + fastSin(kTwoPi * v.phase3 * 2.0f) * 0.24f) * vocMod;
                float vCut = 0.24f + 0.42f * v.env4;
                v.lpState = flushDenormal(v.lpState + vCut * (((vL + vR) * 0.5f) - v.lpState));
                float vSide = (vL - vR) * 0.5f;
                float stabL = fastTanh((v.lpState + vSide) * 1.40f) * v.env2 * ckAtk * 0.40f;
                float stabR = fastTanh((v.lpState - vSide) * 1.40f) * v.env2 * ckAtk * 0.40f;

                float blipL = 0.0f;
                float blipR = 0.0f;
                for (int kIdx = 0; kIdx < 6; ++kIdx) {
                    float tK = v.elapsed - (0.018f + static_cast<float>(kIdx) * 0.030f);
                    if (tK >= 0.0f && tK < 0.340f) {
                        float kAtk = std::min(1.0f, tK / 0.002f);
                        float kDec = 1.0f / (1.0f + tK * 10.5f);
                        float kBr = 1.0f / (1.0f + tK * 24.0f);
                        float fK = kCyberKruunBlip6Hz[kIdx];
                        float kFm = (1.40f * kBr) * fastSin(kTwoPi * (fK * 2.0f) * tK);
                        float kSig = (fastSin(kTwoPi * fK * tK + kFm) * 0.60f +
                                      fastSin(kTwoPi * (fK * 3.0f) * tK) * (0.20f * kBr)) *
                                     kAtk * kDec * kDec * 0.38f;
                        float kPan = 0.16f + (static_cast<float>(kIdx) / 5.0f) * 0.68f;
                        blipL += kSig * (1.0f - kPan) * 1.40f;
                        blipR += kSig * kPan * 1.40f;
                    }
                }
                sampleL = (sub + stabL + blipL * v.env3) * envScale * v.panL;
                sampleR = (sub + stabR + blipR * v.env3) * envScale * v.panR;
            } else {
                // Theme 0 (flagship): Massive 110->36Hz sub-drop + razor-sharp twin harmonic laser sweep (1200->3400Hz) + loud bright parlor chime ring!
                float fSub = 36.0f + 74.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau036_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float sub = fastTanh(2.05f * (fastSin(v.phase1) * 0.86f + fastSin(v.phase1 * 2.0f) * 0.22f)) * v.env1 * 0.72f;

                // Pneumatic parlor alert strike transient (0..22 ms)
                float snap = (v.elapsed < 0.022f)
                    ? (1.0f - v.elapsed / 0.022f) * (fastNoise(v.noiseState) * 0.36f + fastSin(kTwoPi * 1840.0f * v.elapsed) * 0.32f)
                    : 0.0f;

                // Razor-sharp twin harmonic laser sweep: 0..32 ms charge into 1200 Hz -> 3400 Hz screaming twin laser!
                float fLaser = 1200.0f;
                if (v.elapsed < 0.032f) {
                    float u = v.elapsed / 0.032f;
                    fLaser = 720.0f + 480.0f * (u * u);
                } else {
                    float t2 = v.elapsed - 0.032f;
                    float vib = 1.0f + 0.008f * fastSin(t2 * 64.0f);
                    fLaser = (1200.0f + 2200.0f * (1.0f - v.pitchEnv2)) * vib;
                    v.pitchEnv2 = flushDenormal(v.pitchEnv2 * dTau068_);
                }
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fLaser * dt);
                v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * (fLaser * 2.0f) * dt);
                float fmIndex = 2.65f * v.env4 + 0.35f;
                float laserL = fastTanh((fastSin(v.phase2 + fmIndex * fastSin(v.phase4)) * 0.56f +
                                         fastSin(v.phase4) * 0.24f) * 1.38f) * v.env2;
                float laserR = fastTanh((fastSin(v.phase2 - fmIndex * fastSin(v.phase4) + 0.45f) * 0.56f +
                                         fastSin(v.phase4 + 0.65f) * 0.24f) * 1.38f) * v.env2;

                // Loud bright twin-chorus parlor chime ring (D7 2349.32 Hz + A7 3520.00 Hz shimmer!)
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * 2349.318f * dt);
                float chorusMod = 0.85f * fastSin(v.elapsed * 22.0f);
                float chimeAtk = std::min(1.0f, std::max(0.0f, (v.elapsed - 0.025f) / 0.015f));
                float chimeHi = fastSin(kTwoPi * 3520.000f * v.elapsed) * 0.20f;
                float shimL = (fastSin(v.phase3 + chorusMod) * 0.40f + chimeHi) * v.env3 * chimeAtk;
                float shimR = (fastSin(v.phase3 - chorusMod + 0.7f) * 0.40f - chimeHi * 0.85f) * v.env3 * chimeAtk;

                sampleL = fastTanh((sub + snap + laserL + shimL) * 1.18f) * envScale * v.panL;
                sampleR = fastTanh((sub - snap * 0.8f + laserR + shimR) * 1.18f) * envScale * v.panR;
            }
            // Warm parlor bus boost for Themes 1..15 Saki-Bare
            if (v.theme != 0) {
                // Parlor chest-slam sub reinforcement (110 -> 36 Hz) + bright laser-chime presence cut-through
                // across Themes 1..15 while keeping each machine's signature motif dominant!
                float tE = v.elapsed;
                float subDropEnv = (tE < 0.250f) ? (1.0f / (1.0f + tE * 14.0f)) : 0.0f;
                float fDropInst = 36.0f + 74.0f / (1.0f + tE * 26.0f);
                float subPunch = fastSin(kTwoPi * fDropInst * tE) * subDropEnv * 0.34f;
                float swProg = 1.0f - (1.0f / (1.0f + tE * 18.0f));
                float fGlint = 1200.0f + 2200.0f * swProg;
                float glintEnv = std::min(1.0f, tE / 0.012f) * (1.0f / (1.0f + tE * 5.8f)) * 0.24f;
                float glintL = (fastSin(kTwoPi * fGlint * tE) * 0.65f + fastSin(kTwoPi * 2637.02f * tE) * 0.35f) * glintEnv;
                float glintR = (fastSin(kTwoPi * (fGlint * 1.004f) * tE + 0.5f) * 0.65f + fastSin(kTwoPi * 3135.96f * tE) * 0.35f) * glintEnv;
                sampleL = fastTanh((sampleL * 1.18f + (subPunch + glintL) * envScale * v.panL) * 1.12f);
                sampleR = fastTanh((sampleR * 1.18f + (subPunch + glintR) * envScale * v.panR) * 1.12f);
            }
            break;
        }

        case MaterialPair::BlackoutPuchun: {
            if (v.theme == 12) {
                // Theme 12 (VALKYRIE_TRANCE): Plasma reactor turbine spin-down (1480 Hz -> 38 Hz) + digital breaker snap!
                float fDrop = 38.0f + 1442.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau032_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fDrop * 2.0f) * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fDrop * 3.0f) * dt);

                float rawNoise = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.28f * (rawNoise - v.lpState));
                float hpArc = rawNoise - v.lpState;
                float breakerSnap = (v.elapsed < 0.010f)
                    ? (1.0f - v.elapsed / 0.010f) * (hpArc * 0.65f + fastSin(kTwoPi * 3600.0f * v.elapsed) * 0.35f)
                    : 0.0f;

                float fmMod = (1.55f * v.env4) * fastSin(v.phase2);
                float bodyL = (fastSin(v.phase1 + fmMod) * 0.62f + fastSin(v.phase2) * 0.24f + fastSin(v.phase3) * 0.14f) * v.env1;
                float bodyR = (fastSin(v.phase1 - fmMod + 0.35f) * 0.62f + fastSin(v.phase2) * 0.24f - fastSin(v.phase3) * 0.14f) * v.env1;
                float arcTail = hpArc * v.env3 * 0.22f;
                sampleL = fastTanh((bodyL + breakerSnap + arcTail) * 1.38f) * envScale * v.panL;
                sampleR = fastTanh((bodyR + breakerSnap - arcTail * 0.85f) * 1.38f) * envScale * v.panR;
            } else if (v.theme == 13) {
                // Theme 13 (PHARAOH_SWING): Pharaoh Tomb Seal — Golden Gong choke pitch-drop (1174 -> 36.7 Hz) +
                // crisp Darbuka Tek snap + dry desert sand-seal hiss! (zero std::exp, independent phases!)
                float fDrop = 36.708f + 1137.95f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau032_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fDrop * 2.0f) * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fDrop * 3.0f) * dt);

                float rawSand = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.26f * (rawSand - v.lpState));
                float hpSand = rawSand - v.lpState;
                float tekSnap = (v.elapsed < 0.012f)
                    ? (1.0f - v.elapsed / 0.012f) * (hpSand * 0.52f + fastSin(kTwoPi * 520.0f * v.elapsed) * 0.48f)
                    : 0.0f;

                float bronzeMod = (1.30f * v.env4) * fastSin(v.phase2);
                float bodyL = (fastSin(v.phase1 + bronzeMod) * 0.64f + fastSin(v.phase2) * 0.24f + fastSin(v.phase3) * 0.12f) * v.env1;
                float bodyR = (fastSin(v.phase1 - bronzeMod + 0.35f) * 0.64f + fastSin(v.phase2) * 0.24f - fastSin(v.phase3) * 0.12f) * v.env1;
                float sandTail = hpSand * v.env3 * 0.22f;
                sampleL = fastTanh((bodyL + tekSnap + sandTail) * 1.38f) * envScale * v.panL;
                sampleR = fastTanh((bodyR + tekSnap - sandTail * 0.85f) * 1.38f) * envScale * v.panR;
            } else if (v.theme == 14) {
                // Theme 14 (PRISM_AURORA): Hologram Prism De-Sync Pitch Drop (1580 -> 38 Hz) + crystal snap
                float fDrop = 38.0f + 1542.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau032_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fDrop * 2.0f) * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fDrop * 3.0f) * dt);
                float rawN = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.28f * (rawN - v.lpState));
                float hpSnap = rawN - v.lpState;
                float snap = (v.elapsed < 0.010f)
                    ? (1.0f - v.elapsed / 0.010f) * (hpSnap * 0.60f + fastSin(kTwoPi * 3200.0f * v.elapsed) * 0.35f)
                    : 0.0f;
                float fmMod = (1.45f * v.env4) * fastSin(v.phase2);
                float bodyL = (fastSin(v.phase1 + fmMod) * 0.62f + fastSin(v.phase2) * 0.24f + fastSin(v.phase3) * 0.14f) * v.env1;
                float bodyR = (fastSin(v.phase1 - fmMod + 0.35f) * 0.62f + fastSin(v.phase2) * 0.24f - fastSin(v.phase3) * 0.14f) * v.env1;
                float tail = hpSnap * v.env3 * 0.20f;
                sampleL = fastTanh((bodyL + snap + tail) * 1.38f) * envScale * v.panL;
                sampleR = fastTanh((bodyR + snap - tail * 0.85f) * 1.38f) * envScale * v.panR;
            } else if (v.theme == 15) {
                // Theme 15 (ABYSSAL_TIDE): Deep-Sea Trench Pressure Seal — Sonar Collapse (1240 -> 34 Hz)
                float fDrop = 34.0f + 1206.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau032_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fDrop * 2.0f) * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fDrop * 3.0f) * dt);
                float rawN = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.24f * (rawN - v.lpState));
                float hpSnap = rawN - v.lpState;
                float snap = (v.elapsed < 0.012f)
                    ? (1.0f - v.elapsed / 0.012f) * (hpSnap * 0.55f + fastSin(kTwoPi * 720.0f * v.elapsed) * 0.42f)
                    : 0.0f;
                float fmMod = (1.35f * v.env4) * fastSin(v.phase2);
                float bodyL = (fastSin(v.phase1 + fmMod) * 0.64f + fastSin(v.phase2) * 0.24f + fastSin(v.phase3) * 0.12f) * v.env1;
                float bodyR = (fastSin(v.phase1 - fmMod + 0.35f) * 0.64f + fastSin(v.phase2) * 0.24f - fastSin(v.phase3) * 0.12f) * v.env1;
                float tail = hpSnap * v.env3 * 0.22f;
                sampleL = fastTanh((bodyL + snap + tail) * 1.38f) * envScale * v.panL;
                sampleR = fastTanh((bodyR + snap - tail * 0.85f) * 1.38f) * envScale * v.panR;
            } else if (v.theme == 16 || v.theme == 17) {
                // Theme 16 (SOLAR_HYMN) Solar Eclipse Gong Collapse / Theme 17 (CYBER_KRUUN) Arcade Glitch Power-Down
                float fDrop = ((v.theme == 16) ? 38.0f : 36.0f) + ((v.theme == 16) ? 1358.0f : 1532.0f) * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau032_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fDrop * 2.0f) * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fDrop * 3.0f) * dt);
                float rawN = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.26f * (rawN - v.lpState));
                float hpSnap = rawN - v.lpState;
                float snapF = (v.theme == 16) ? 987.77f : 2349.32f;
                float snap = (v.elapsed < 0.011f)
                    ? (1.0f - v.elapsed / 0.011f) * (hpSnap * 0.56f + fastSin(kTwoPi * snapF * v.elapsed) * 0.40f)
                    : 0.0f;
                float fmMod = (1.42f * v.env4) * fastSin(v.phase2);
                float bodyL = (fastSin(v.phase1 + fmMod) * 0.63f + fastSin(v.phase2) * 0.24f + fastSin(v.phase3) * 0.13f) * v.env1;
                float bodyR = (fastSin(v.phase1 - fmMod + 0.35f) * 0.63f + fastSin(v.phase2) * 0.24f - fastSin(v.phase3) * 0.13f) * v.env1;
                float tail = hpSnap * v.env3 * 0.21f;
                sampleL = fastTanh((bodyL + snap + tail) * 1.38f) * envScale * v.panL;
                sampleR = fastTanh((bodyR + snap - tail * 0.85f) * 1.38f) * envScale * v.panR;
            } else {
                // Power-cut pitch-drop: 740 Hz -> 42 Hz + crisp static click in 180 ms
                float fDrop = 42.0f + 698.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau036_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fDrop * 2.02f) * dt);

                float rawNoise = fastNoise(v.noiseState);
                v.lpState += 0.22f * (rawNoise - v.lpState);
                float hpStatic = rawNoise - v.lpState;

                float click = (v.elapsed < 0.008f) ? (1.0f - v.elapsed / 0.008f) * (hpStatic * 0.70f + 0.45f) : 0.0f;
                float body = (std::sin(v.phase1) * 0.72f + std::sin(v.phase2) * 0.28f) * v.env1;
                float grit = hpStatic * v.env3 * 0.18f;

                float mono = std::tanh((body + click + grit) * 1.35f) * envScale;
                sampleL = mono * v.panL;
                sampleR = mono * v.panR;
            }
            break;
        }

        case MaterialPair::RainbowUpgrade: {
            if (v.theme == 12) {
                if (v.param < 0.0f) {
                    // Theme 12 (VALKYRIE_TRANCE): Twin crossing plasma-slash dual laser siren! (zero std::exp, independent phases!)
                    float fLaser = 1320.0f;
                    if (v.elapsed < 0.24f) {
                        fLaser = 1320.0f + 1680.0f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dRainbowSiren1_);
                    } else {
                        if (v.subStage == 0) {
                            v.subStage = 1;
                            v.pitchEnv1 = 1.0f;
                        }
                        fLaser = 1760.0f + 2240.0f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = std::max(0.04076220f, v.pitchEnv1 * dRainbowSiren2_);
                    }
                    // Independent wrapped phases for laser carrier, octave, and fifth harmonic!
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fLaser * dt);
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fLaser * 2.0f) * dt);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fLaser * 1.5f) * dt);
                    float slashAtk = std::min(1.0f, v.elapsed / 0.004f);
                    float fmLaser = (1.65f * v.env4 + 0.30f) * fastSin(v.phase3);
                    float rawN = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.34f * (rawN - v.lpState));
                    float plasmaEdge = (rawN - v.lpState) * v.env3 * 0.18f;
                    float sigL = (fastSin(v.phase1 + fmLaser) * v.env1 * 0.52f +
                                  fastSin(v.phase2 + 0.5f) * v.env2 * 0.30f + plasmaEdge);
                    float sigR = (fastSin(v.phase1 - fmLaser + 0.45f) * v.env1 * 0.52f +
                                  fastSin(v.phase2 - 0.5f) * v.env2 * 0.30f - plasmaEdge * 0.85f);
                    sampleL = fastTanh(sigL * 1.32f) * slashAtk * envScale * v.panL;
                    sampleR = fastTanh(sigR * 1.32f) * slashAtk * envScale * v.panR;
                } else {
                    // Sparkling detuned stereo plasma-supersaw bell arpeggio note (pure integer harmonics!)
                    v.phase1 = wrap01(v.phase1 + v.inc1);
                    v.phase2 = wrap01(v.phase2 + v.inc2);
                    float radL = kTwoPi * v.phase1;
                    float radR = kTwoPi * v.phase2;
                    float arpAtk = std::min(1.0f, v.elapsed / 0.0025f);
                    float fmL = 1.50f * v.env4 * fastSin(radL * 2.0f);
                    float fmR = 1.50f * v.env4 * fastSin(radR * 2.0f);
                    float noteL = (fastSin(radL + fmL) * v.env1 * 0.52f +
                                   blepSaw(v.phase1, v.inc1) * v.env2 * 0.28f +
                                   fastSin(radL * 2.0f) * v.env3 * 0.22f) * 0.50f;
                    float noteR = (fastSin(radR - fmR) * v.env1 * 0.52f +
                                   blepSaw(v.phase2, v.inc2) * v.env2 * 0.28f +
                                   fastSin(radR * 2.0f) * v.env3 * 0.22f) * 0.50f;
                    sampleL = fastTanh(noteL * 1.28f) * arpAtk * envScale * v.panL;
                    sampleR = fastTanh(noteR * 1.28f) * arpAtk * envScale * v.panR;
                }
            } else if (v.theme == 13) {
                if (v.param < 0.0f) {
                    // Theme 13 (PHARAOH_SWING): Exotic Hijaz Double-Glissando Brass Horn & Golden Sistrum Shimmer!
                    float fHornSw = 587.330f;  // D5 -> F#6 then F#5 -> D7
                    if (v.elapsed < 0.24f) {
                        fHornSw = 587.330f + 892.648f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dRainbowSiren1_);
                    } else {
                        if (v.subStage == 0) {
                            v.subStage = 1;
                            v.pitchEnv1 = 1.0f;
                        }
                        fHornSw = 739.989f + 1609.329f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = std::max(0.04076220f, v.pitchEnv1 * dRainbowSiren2_);
                    }
                    // Independent wrapped phases (zero wrap clicks!)
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fHornSw * dt);
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fHornSw * 2.0f) * dt);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fHornSw * 1.5f) * dt);
                    float glissAtk = std::min(1.0f, v.elapsed / 0.005f);
                    float brassFm = (1.35f * v.env4 + 0.28f) * fastSin(v.phase2);
                    // Golden Egyptian sistrum / zill high sparkle
                    float rawZill = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.34f * (rawZill - v.lpState));
                    float sistrum = (rawZill - v.lpState) * (0.55f + 0.45f * fastSin(kTwoPi * 36.0f * v.elapsed)) * v.env3 * 0.22f;
                    float sigL = (fastSin(v.phase1 + brassFm) * v.env1 * 0.54f +
                                  fastSin(v.phase2 + 0.4f) * v.env2 * 0.28f +
                                  fastSin(v.phase3) * v.env2 * 0.14f + sistrum);
                    float sigR = (fastSin(v.phase1 - brassFm + 0.45f) * v.env1 * 0.54f +
                                  fastSin(v.phase2 - 0.4f) * v.env2 * 0.28f -
                                  fastSin(v.phase3) * v.env2 * 0.14f - sistrum * 0.85f);
                    sampleL = fastTanh(sigL * 1.32f) * glissAtk * envScale * v.panL;
                    sampleR = fastTanh(sigR * 1.32f) * glissAtk * envScale * v.panR;
                } else {
                    // 7-note D Hijaz Golden Oud & Brass Bell Arpeggio note (pure integer harmonics on wrapped 0..1 phases!)
                    v.phase1 = wrap01(v.phase1 + v.inc1);
                    v.phase2 = wrap01(v.phase2 + v.inc2);
                    float radA = kTwoPi * v.phase1;
                    float radB = kTwoPi * v.phase2;
                    float oudAtk = std::min(1.0f, v.elapsed / 0.0022f);
                    float pluck = (v.elapsed < 0.005f)
                        ? (1.0f - v.elapsed / 0.005f) * fastNoise(v.noiseState) * 0.24f
                        : 0.0f;
                    float noteL = (fastSin(radA) * 0.52f +
                                   fastSin(radA * 2.0f) * (0.24f + 0.16f * v.env4) +
                                   fastSin(radA * 3.0f) * (0.14f * v.env4) +
                                   blepSaw(v.phase1, v.inc1) * (0.18f * v.env2) + pluck) * 0.56f;
                    float noteR = (fastSin(radB) * 0.52f +
                                   fastSin(radB * 2.0f) * (0.24f + 0.16f * v.env4) +
                                   fastSin(radB * 3.0f) * (0.14f * v.env4) +
                                   blepSaw(v.phase2, v.inc2) * (0.18f * v.env2) - pluck * 0.8f) * 0.56f;
                    sampleL = fastTanh(noteL * 1.28f) * v.env1 * oudAtk * envScale * v.panL;
                    sampleR = fastTanh(noteR * 1.28f) * v.env1 * oudAtk * envScale * v.panR;
                }
            } else if (v.theme == 14) {
                if (v.param < 0.0f) {
                    // Theme 14 (PRISM_AURORA): Sparkling Prism Euro-Dance Siren + Sub-Bass Drop + Rainbow Shimmer!
                    float fLaser = 1396.91f;
                    if (v.elapsed < 0.24f) {
                        fLaser = 1396.91f + 1760.00f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dRainbowSiren1_);
                    } else {
                        if (v.subStage == 0) {
                            v.subStage = 1;
                            v.pitchEnv1 = 1.0f;
                        }
                        fLaser = 1760.00f + 2280.00f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = std::max(0.04076220f, v.pitchEnv1 * dRainbowSiren2_);
                    }
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fLaser * dt);
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fLaser * 2.0f) * dt);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fLaser * 1.5f) * dt);
                    float sAtk = std::min(1.0f, v.elapsed / 0.004f);
                    float subDrop = (v.elapsed < 0.140f)
                        ? fastTanh(1.92f * fastSin(kTwoPi * (36.0f + 78.0f / (1.0f + v.elapsed * 24.0f)) * v.elapsed)) *
                          std::min(1.0f, v.elapsed / 0.003f) * (1.0f / (1.0f + v.elapsed * 15.0f)) * 0.42f
                        : 0.0f;
                    float fmLaser = (1.65f * v.env4 + 0.30f) * fastSin(v.phase3);
                    float rawN = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.34f * (rawN - v.lpState));
                    float chimeTop = fastSin(kTwoPi * 2637.02f * v.elapsed) * v.env3 * 0.18f;
                    float sigL = subDrop + fastSin(v.phase1 + fmLaser) * v.env1 * 0.50f +
                                 fastSin(v.phase2 + 0.5f) * v.env2 * 0.28f + chimeTop + (rawN - v.lpState) * v.env3 * 0.16f;
                    float sigR = subDrop + fastSin(v.phase1 - fmLaser + 0.45f) * v.env1 * 0.50f +
                                 fastSin(v.phase2 - 0.5f) * v.env2 * 0.28f - chimeTop * 0.85f - (rawN - v.lpState) * v.env3 * 0.14f;
                    sampleL = fastTanh(sigL * 1.32f) * sAtk * envScale * v.panL;
                    sampleR = fastTanh(sigR * 1.32f) * sAtk * envScale * v.panR;
                } else {
                    v.phase1 = wrap01(v.phase1 + v.inc1);
                    v.phase2 = wrap01(v.phase2 + v.inc2);
                    float radL = kTwoPi * v.phase1;
                    float radR = kTwoPi * v.phase2;
                    float arpAtk = std::min(1.0f, v.elapsed / 0.0025f);
                    float fmL = 1.50f * v.env4 * fastSin(radL * 2.0f);
                    float fmR = 1.50f * v.env4 * fastSin(radR * 2.0f);
                    float noteL = (fastSin(radL + fmL) * v.env1 * 0.52f +
                                   blepSaw(v.phase1, v.inc1) * v.env2 * 0.28f +
                                   fastSin(radL * 2.0f) * v.env3 * 0.24f) * 0.50f;
                    float noteR = (fastSin(radR - fmR) * v.env1 * 0.52f +
                                   blepSaw(v.phase2, v.inc2) * v.env2 * 0.28f +
                                   fastSin(radR * 2.0f) * v.env3 * 0.24f) * 0.50f;
                    sampleL = fastTanh(noteL * 1.28f) * arpAtk * envScale * v.panL;
                    sampleR = fastTanh(noteR * 1.28f) * arpAtk * envScale * v.panR;
                }
            } else if (v.theme == 15) {
                if (v.param < 0.0f) {
                    // Theme 15 (ABYSSAL_TIDE): Deep-Sea Melodic DnB Sonar Siren + Sub-Bass Drop + Bioluminescent Chime!
                    float fSonar = 1108.73f;
                    if (v.elapsed < 0.24f) {
                        fSonar = 1108.73f + 1528.29f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dRainbowSiren1_);
                    } else {
                        if (v.subStage == 0) {
                            v.subStage = 1;
                            v.pitchEnv1 = 1.0f;
                        }
                        fSonar = 1318.51f + 1998.00f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = std::max(0.04076220f, v.pitchEnv1 * dRainbowSiren2_);
                    }
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSonar * dt);
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fSonar * 2.0f) * dt);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fSonar * 1.5f) * dt);
                    float sAtk = std::min(1.0f, v.elapsed / 0.004f);
                    float subDrop = (v.elapsed < 0.160f)
                        ? fastTanh(1.92f * fastSin(kTwoPi * (34.0f + 76.0f / (1.0f + v.elapsed * 22.0f)) * v.elapsed)) *
                          std::min(1.0f, v.elapsed / 0.003f) * (1.0f / (1.0f + v.elapsed * 14.0f)) * 0.44f
                        : 0.0f;
                    float fmSonar = (1.55f * v.env4 + 0.28f) * fastSin(v.phase3);
                    float rawN = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.30f * (rawN - v.lpState));
                    float chimeTop = fastSin(kTwoPi * 2217.46f * v.elapsed) * v.env3 * 0.18f;
                    float sigL = subDrop + fastSin(v.phase1 + fmSonar) * v.env1 * 0.50f +
                                 fastSin(v.phase2 + 0.4f) * v.env2 * 0.28f + chimeTop + (rawN - v.lpState) * v.env3 * 0.16f;
                    float sigR = subDrop + fastSin(v.phase1 - fmSonar + 0.45f) * v.env1 * 0.50f +
                                 fastSin(v.phase2 - 0.4f) * v.env2 * 0.28f - chimeTop * 0.85f - (rawN - v.lpState) * v.env3 * 0.14f;
                    sampleL = fastTanh(sigL * 1.32f) * sAtk * envScale * v.panL;
                    sampleR = fastTanh(sigR * 1.32f) * sAtk * envScale * v.panR;
                } else {
                    v.phase1 = wrap01(v.phase1 + v.inc1);
                    v.phase2 = wrap01(v.phase2 + v.inc2);
                    float radL = kTwoPi * v.phase1;
                    float radR = kTwoPi * v.phase2;
                    float arpAtk = std::min(1.0f, v.elapsed / 0.0025f);
                    float noteL = (fastSin(radL) * v.env1 * 0.54f +
                                   fastSin(radL * 2.0f) * v.env2 * 0.28f +
                                   blepSaw(v.phase1, v.inc1) * v.env3 * 0.22f) * 0.52f;
                    float noteR = (fastSin(radR) * v.env1 * 0.54f +
                                   fastSin(radR * 2.0f) * v.env2 * 0.28f +
                                   blepSaw(v.phase2, v.inc2) * v.env3 * 0.22f) * 0.52f;
                    sampleL = fastTanh(noteL * 1.28f) * arpAtk * envScale * v.panL;
                    sampleR = fastTanh(noteR * 1.28f) * arpAtk * envScale * v.panR;
                }
            } else if (v.theme == 16) {
                if (v.param < 0.0f) {
                    // Theme 16 (SOLAR_HYMN): Radiant Twin Lydian Solar-Horn & Taiko Sub-Drop Upgrade Siren!
                    float fSolar = 1046.50f;
                    if (v.elapsed < 0.24f) {
                        fSolar = 1046.50f + 1590.52f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dRainbowSiren1_);
                    } else {
                        if (v.subStage == 0) {
                            v.subStage = 1;
                            v.pitchEnv1 = 1.0f;
                        }
                        fSolar = 1396.91f + 2123.09f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = std::max(0.04076220f, v.pitchEnv1 * dRainbowSiren2_);
                    }
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSolar * dt);
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fSolar * 2.0f) * dt);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fSolar * 1.5f) * dt);
                    float sAtk = std::min(1.0f, v.elapsed / 0.004f);
                    float taikoSub = (v.elapsed < 0.165f)
                        ? fastTanh(1.94f * fastSin(kTwoPi * (38.0f + 80.0f / (1.0f + v.elapsed * 22.0f)) * v.elapsed)) *
                          std::min(1.0f, v.elapsed / 0.003f) * (1.0f / (1.0f + v.elapsed * 14.0f)) * 0.46f
                        : 0.0f;
                    float fmSol = (1.50f * v.env4 + 0.28f) * fastSin(v.phase3);
                    float rawN = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.30f * (rawN - v.lpState));
                    float chimeTop = fastSin(kTwoPi * 2793.83f * v.elapsed) * v.env3 * 0.18f;
                    float sigL = taikoSub + fastSin(v.phase1 + fmSol) * v.env1 * 0.50f +
                                 fastSin(v.phase2 + 0.45f) * v.env2 * 0.28f + chimeTop + (rawN - v.lpState) * v.env3 * 0.16f;
                    float sigR = taikoSub + fastSin(v.phase1 - fmSol + 0.45f) * v.env1 * 0.50f +
                                 fastSin(v.phase2 - 0.45f) * v.env2 * 0.28f - chimeTop * 0.85f - (rawN - v.lpState) * v.env3 * 0.14f;
                    sampleL = fastTanh(sigL * 1.32f) * sAtk * envScale * v.panL;
                    sampleR = fastTanh(sigR * 1.32f) * sAtk * envScale * v.panR;
                } else {
                    v.phase1 = wrap01(v.phase1 + v.inc1);
                    v.phase2 = wrap01(v.phase2 + v.inc2);
                    float radL = kTwoPi * v.phase1;
                    float radR = kTwoPi * v.phase2;
                    float arpAtk = std::min(1.0f, v.elapsed / 0.0025f);
                    float noteL = (fastSin(radL) * v.env1 * 0.54f +
                                   fastSin(radL * 2.0f) * v.env2 * 0.28f +
                                   blepSaw(v.phase1, v.inc1) * v.env3 * 0.22f) * 0.52f;
                    float noteR = (fastSin(radR) * v.env1 * 0.54f +
                                   fastSin(radR * 2.0f) * v.env2 * 0.28f +
                                   blepSaw(v.phase2, v.inc2) * v.env3 * 0.22f) * 0.52f;
                    sampleL = fastTanh(noteL * 1.28f) * arpAtk * envScale * v.panL;
                    sampleR = fastTanh(noteR * 1.28f) * arpAtk * envScale * v.panR;
                }
            } else if (v.theme == 17) {
                if (v.param < 0.0f) {
                    // Theme 17 (CYBER_KRUUN): Dual Electric Arcade Glitch-Funk Siren & Neon Sub-Pop!
                    float fCk = 1174.66f;
                    if (v.elapsed < 0.24f) {
                        fCk = 1174.66f + 1625.34f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dRainbowSiren1_);
                    } else {
                        if (v.subStage == 0) {
                            v.subStage = 1;
                            v.pitchEnv1 = 1.0f;
                        }
                        fCk = 1567.98f + 2192.02f * (1.0f - v.pitchEnv1);
                        v.pitchEnv1 = std::max(0.04076220f, v.pitchEnv1 * dRainbowSiren2_);
                    }
                    // Subtle arcade vibrato glitch wobble
                    float ckWob = 1.0f + 0.018f * fastSin(kTwoPi * 34.0f * v.elapsed);
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * (fCk * ckWob) * dt);
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fCk * 2.0f) * dt);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fCk * 1.5f) * dt);
                    float sAtk = std::min(1.0f, v.elapsed / 0.0035f);
                    float slapSub = (v.elapsed < 0.140f)
                        ? fastTanh(1.90f * fastSin(kTwoPi * (40.0f + 86.0f / (1.0f + v.elapsed * 26.0f)) * v.elapsed)) *
                          std::min(1.0f, v.elapsed / 0.003f) * (1.0f / (1.0f + v.elapsed * 15.0f)) * 0.44f
                        : 0.0f;
                    float fmCk = (1.65f * v.env4 + 0.30f) * fastSin(v.phase3);
                    float rawN = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.34f * (rawN - v.lpState));
                    float blipTop = fastSin(kTwoPi * 3135.96f * v.elapsed) * v.env3 * 0.18f;
                    float sigL = slapSub + fastSin(v.phase1 + fmCk) * v.env1 * 0.50f +
                                 fastSin(v.phase2 + 0.5f) * v.env2 * 0.28f + blipTop + (rawN - v.lpState) * v.env3 * 0.16f;
                    float sigR = slapSub + fastSin(v.phase1 - fmCk + 0.45f) * v.env1 * 0.50f +
                                 fastSin(v.phase2 - 0.5f) * v.env2 * 0.28f - blipTop * 0.85f - (rawN - v.lpState) * v.env3 * 0.14f;
                    sampleL = fastTanh(sigL * 1.32f) * sAtk * envScale * v.panL;
                    sampleR = fastTanh(sigR * 1.32f) * sAtk * envScale * v.panR;
                } else {
                    v.phase1 = wrap01(v.phase1 + v.inc1);
                    v.phase2 = wrap01(v.phase2 + v.inc2);
                    float radL = kTwoPi * v.phase1;
                    float radR = kTwoPi * v.phase2;
                    float arpAtk = std::min(1.0f, v.elapsed / 0.0022f);
                    float fmL = 1.45f * v.env4 * fastSin(radL * 2.0f);
                    float fmR = 1.45f * v.env4 * fastSin(radR * 2.0f);
                    float noteL = (fastSin(radL + fmL) * v.env1 * 0.52f +
                                   blepSaw(v.phase1, v.inc1) * v.env2 * 0.28f +
                                   fastSin(radL * 2.0f) * v.env3 * 0.24f) * 0.50f;
                    float noteR = (fastSin(radR - fmR) * v.env1 * 0.52f +
                                   blepSaw(v.phase2, v.inc2) * v.env2 * 0.28f +
                                   fastSin(radR * 2.0f) * v.env3 * 0.24f) * 0.50f;
                    sampleL = fastTanh(noteL * 1.28f) * arpAtk * envScale * v.panL;
                    sampleR = fastTanh(noteR * 1.28f) * arpAtk * envScale * v.panR;
                }
            } else if (v.param < 0.0f) {
                // Iconic rapid-fire triple ascending "キュイン・キュイン・キュイン!!" parlor siren +
                // punchy sub hit + blinding noise riser sheen + shimmering metallic coin/ball payout cascade!
                float fSiren = 1200.0f;
                if (v.elapsed < 0.18f) {
                    fSiren = 1200.0f + 1550.0f * (1.0f - v.pitchEnv1);
                    v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dRainbowSiren1_);
                } else if (v.elapsed < 0.36f) {
                    if (v.subStage == 0) {
                        v.subStage = 1;
                        v.pitchEnv1 = 1.0f;
                    }
                    fSiren = 1480.0f + 1850.0f * (1.0f - v.pitchEnv1);
                    v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dRainbowSiren2_);
                } else {
                    if (v.subStage < 2) {
                        v.subStage = 2;
                        v.pitchEnv1 = 1.0f;
                    }
                    fSiren = 1780.0f + 2280.0f * (1.0f - v.pitchEnv1);
                    v.pitchEnv1 = std::max(0.033f, v.pitchEnv1 * dRainbowSiren3_);
                }
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSiren * dt);
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fSiren * 2.0f) * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fSiren * 1.5f) * dt);
                float fm = (1.65f * v.env4 + 0.35f) * fastSin(v.phase3);

                // Punchy sub-bass ignition hit (0..145 ms) + sparkling rainbow harmonic chime glint!
                float subAtk = std::min(1.0f, v.elapsed / 0.003f);
                float subHit = (v.elapsed < 0.145f)
                    ? fastTanh(2.00f * fastSin(kTwoPi * (35.0f + 79.0f / (1.0f + v.elapsed * 24.0f)) * v.elapsed)) *
                      subAtk * (1.0f / (1.0f + v.elapsed * 14.5f)) * 0.48f
                    : 0.0f;
                float rainbowChime = (fastSin(kTwoPi * 2093.005f * v.elapsed) * 0.16f +
                                      fastSin(kTwoPi * 3135.963f * v.elapsed) * 0.12f) * v.env3;

                // Rising shimmering white-noise & silver-ball payout cascade ("ジャラジャラジャラ!!")
                float rawN = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.30f * (rawN - v.lpState));
                float riserNoise = (rawN - v.lpState) * clampf(v.elapsed / 0.32f, 0.15f, 1.0f) * v.env3 * 0.24f;

                float coinL = 0.0f;
                float coinR = 0.0f;
                if (v.elapsed >= 0.080f) {
                    float tC = v.elapsed - 0.080f;
                    constexpr float kCoinStep = 0.024f;
                    int cGrain = static_cast<int>(tC / kCoinStep);
                    float uC = clampf((tC - static_cast<float>(cGrain) * kCoinStep) / kCoinStep, 0.0f, 1.0f);
                    float decC = (1.0f - uC) * (1.0f - uC) * v.env3 * 0.28f;
                    float fCoin = kHaneBallCascadeHz[cGrain & 7];
                    float cSig = (fastSin(kTwoPi * fCoin * tC) * 0.65f + fastSin(kTwoPi * (fCoin * 1.48f) * tC) * 0.35f) * decC;
                    float cPan = (cGrain & 1) ? 0.72f : 0.28f;
                    coinL = cSig * (1.0f - cPan) * 1.40f;
                    coinR = cSig * cPan * 1.40f;
                }

                float sigL = fastTanh((subHit + fastSin(v.phase1 + fm) * v.env1 * 0.54f +
                                       fastSin(v.phase2 + 0.5f) * v.env2 * 0.30f + rainbowChime + riserNoise + coinL) * 1.25f);
                float sigR = fastTanh((subHit + fastSin(v.phase1 - fm + 0.4f) * v.env1 * 0.54f +
                                       fastSin(v.phase2 - 0.5f) * v.env2 * 0.30f - rainbowChime * 0.85f - riserNoise * 0.85f + coinR) * 1.25f);
                sampleL = sigL * envScale * v.panL;
                sampleR = sigR * envScale * v.panR;
            } else {
                // Sparkling crystal-bell arcade arpeggio note with bright harmonic punch
                v.phase1 = wrapTwoPi(v.phase1 + v.inc1);
                v.phase2 = wrapTwoPi(v.phase2 + v.inc2);
                v.phase3 = wrapTwoPi(v.phase3 + v.inc3);
                v.phase4 = wrapTwoPi(v.phase4 + v.inc4);
                float fm = 1.75f * v.env4 * fastSin(v.phase4);
                float bell = fastTanh((fastSin(v.phase1 + fm) * v.env1 +
                                       fastSin(v.phase2) * v.env2 * 0.62f +
                                       fastSin(v.phase3) * v.env3 * 0.40f) * 0.52f);
                sampleL = bell * envScale * v.panL;
                sampleR = bell * envScale * v.panR;
            }
            break;
        }

        case MaterialPair::ShutterSlam: {
            if (v.theme == 12) {
                // Theme 12 (VALKYRIE_TRANCE): Orbital Hangar Blast-Door Hydraulic Slam + cyber lock-in ping!
                float fBulk = 38.0f + 68.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau028_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fBulk * dt);
                v.phase2 = wrapTwoPi(v.phase2 + v.inc2);  // 1318.51 Hz titanium ring
                v.phase3 = wrapTwoPi(v.phase3 + v.inc3);  // 1760.00 Hz cyber-lock ping
                v.phase4 = wrapTwoPi(v.phase4 + v.inc4);  // 2637.02 Hz lock overtone

                float rawHiss = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.32f * (rawHiss - v.lpState));
                float pneumatic = rawHiss - v.lpState * 0.55f;

                float hydroEnv = 0.0f;
                if (v.elapsed < 0.048f) {
                    hydroEnv += (1.0f - v.elapsed / 0.048f) * 0.68f;
                }
                if (v.elapsed >= 0.020f && v.elapsed < 0.064f) {
                    hydroEnv += (1.0f - (v.elapsed - 0.020f) / 0.044f) * 0.52f;
                }
                float thud = fastTanh(1.70f * fastSin(v.phase1)) * v.env1 * 0.54f;
                float lockPing = 0.0f;
                if (v.elapsed >= 0.032f) {
                    float tLock = v.elapsed - 0.032f;
                    float lAtk = std::min(1.0f, tLock / 0.003f);
                    lockPing = (fastSin(v.phase3) * 0.36f + fastSin(v.phase4) * 0.22f) * v.env4 * lAtk;
                }
                float ringL = fastSin(v.phase2 + 0.75f * fastSin(v.phase3)) * v.env3 * 0.32f + lockPing * 1.08f;
                float ringR = fastSin(v.phase2 - 0.75f * fastSin(v.phase3) + 0.6f) * v.env3 * 0.32f + lockPing * 0.92f;
                float hiss = pneumatic * hydroEnv * 0.48f;
                sampleL = (thud + ringL + hiss) * envScale * v.panL;
                sampleR = (thud + ringR - hiss * 0.85f) * envScale * v.panR;
            } else if (v.theme == 13) {
                // Theme 13 (PHARAOH_SWING): Heavy Pyramid Stone Vault Door Slam + Sandstone Grind + Golden Scarab Gong Ring!
                float fStone = 34.0f + 64.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fStone * dt);
                v.phase2 = wrapTwoPi(v.phase2 + v.inc2);  // A5 880 Hz golden lock chime
                v.phase3 = wrapTwoPi(v.phase3 + v.inc3);  // Eb6 1244.5 Hz Hijaz tension ring
                v.phase4 = wrapTwoPi(v.phase4 + v.inc4);  // F#6 1480 Hz golden gong shimmer

                float rawGrit = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.22f * (rawGrit - v.lpState));
                float stoneGrind = v.lpState * 0.65f + (rawGrit - v.lpState) * 0.35f;

                float slamEnv = 0.0f;
                if (v.elapsed < 0.056f) {
                    slamEnv += (1.0f - v.elapsed / 0.056f) * 0.72f;
                }
                if (v.elapsed >= 0.022f && v.elapsed < 0.072f) {
                    slamEnv += (1.0f - (v.elapsed - 0.022f) / 0.050f) * 0.56f;
                }
                float stoneThud = fastTanh(1.78f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) * v.env1 * 0.56f;
                float scarabRing = 0.0f;
                if (v.elapsed >= 0.026f) {
                    float tLock = v.elapsed - 0.026f;
                    float lAtk = std::min(1.0f, tLock / 0.003f);
                    scarabRing = (fastSin(v.phase2) * 0.34f + fastSin(v.phase3) * 0.24f + fastSin(v.phase4) * 0.20f) * v.env3 * lAtk;
                }
                float ringL = scarabRing * 1.10f + fastSin(v.phase2 + 0.7f * fastSin(v.phase4)) * v.env4 * 0.24f;
                float ringR = scarabRing * 0.90f + fastSin(v.phase2 - 0.7f * fastSin(v.phase4) + 0.6f) * v.env4 * 0.24f;
                float grind = stoneGrind * slamEnv * 0.48f;
                sampleL = (stoneThud + ringL + grind) * envScale * v.panL;
                sampleR = (stoneThud + ringR - grind * 0.82f) * envScale * v.panR;
            } else if (v.theme == 14 || v.theme == 15 || v.theme == 16 || v.theme == 17) {
                // Themes 14..17 (PRISM / ABYSSAL / SOLAR_HYMN / CYBER_KRUUN): Bespoke Bulkhead Gate Slam + harmonic lock chime
                float fBulk = ((v.theme == 14 || v.theme == 17) ? 38.0f : 34.0f) + 70.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau028_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fBulk * dt);
                v.phase2 = wrapTwoPi(v.phase2 + v.inc2);
                v.phase3 = wrapTwoPi(v.phase3 + v.inc3);
                v.phase4 = wrapTwoPi(v.phase4 + v.inc4);
                float rawHiss = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.30f * (rawHiss - v.lpState));
                float air = rawHiss - v.lpState * 0.50f;
                float impactEnv = (v.elapsed < 0.050f) ? (1.0f - v.elapsed / 0.050f) * 0.70f : 0.0f;
                if (v.elapsed >= 0.020f && v.elapsed < 0.068f) {
                    impactEnv += (1.0f - (v.elapsed - 0.020f) / 0.048f) * 0.54f;
                }
                float thud = fastTanh(1.78f * fastSin(v.phase1)) * v.env1 * 0.56f;
                float lockPing = 0.0f;
                if (v.elapsed >= 0.028f) {
                    float lAtk = std::min(1.0f, (v.elapsed - 0.028f) / 0.003f);
                    lockPing = (fastSin(v.phase3) * 0.36f + fastSin(v.phase4) * 0.22f) * v.env3 * lAtk;
                }
                float ringL = fastSin(v.phase2 + 0.7f * fastSin(v.phase3)) * v.env2 * 0.30f + lockPing * 1.08f;
                float ringR = fastSin(v.phase2 - 0.7f * fastSin(v.phase3) + 0.6f) * v.env2 * 0.30f + lockPing * 0.92f;
                float hiss = air * impactEnv * 0.46f;
                sampleL = (thud + ringL + hiss) * envScale * v.panL;
                sampleR = (thud + ringR - hiss * 0.85f) * envScale * v.panR;
            } else {
                // Heavy dual-door metallic slam ("ガシャッ!!")
                float fThud = 42.0f + 54.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau028_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fThud * dt);
                v.phase2 = wrapTwoPi(v.phase2 + v.inc2);
                v.phase3 = wrapTwoPi(v.phase3 + v.inc3);
                v.phase4 = wrapTwoPi(v.phase4 + v.inc4);

                float noise = fastNoise(v.noiseState);
                v.lpState += 0.35f * (noise - v.lpState);
                float metallicNoise = noise - v.lpState * 0.45f;

                // Dual-door stagger burst: main slam at 0ms + heavy steel latch slam at 14ms
                float impactBurst = 0.0f;
                if (v.elapsed < 0.042f) {
                    impactBurst += (1.0f - v.elapsed / 0.042f) * 0.72f;
                }
                if (v.elapsed >= 0.014f && v.elapsed < 0.056f) {
                    impactBurst += (1.0f - (v.elapsed - 0.014f) / 0.042f) * 0.55f;
                }

                float thud = std::tanh(1.6f * std::sin(v.phase1)) * v.env1 * 0.55f;
                float clangL = (std::sin(v.phase2 + 0.9f * std::sin(v.phase3)) * v.env2 * 0.42f +
                                std::sin(v.phase4) * v.env4 * 0.25f);
                float clangR = (std::sin(v.phase2 - 0.9f * std::sin(v.phase3) + 0.7f) * v.env2 * 0.42f +
                                std::sin(v.phase4 + 1.1f) * v.env4 * 0.25f);
                float crash = metallicNoise * impactBurst * 0.55f;

                sampleL = (thud + clangL + crash) * envScale * v.panL;
                sampleR = (thud + clangR - crash * 0.85f) * envScale * v.panR;
            }
            break;
        }

        case MaterialPair::LeftShootWarning: {
            v.phase1 = wrapTwoPi(v.phase1 + v.inc1);
            v.phase2 = wrapTwoPi(v.phase2 + v.inc2);
            v.phase3 = wrapTwoPi(v.phase3 + v.inc3);
            v.phase4 = wrapTwoPi(v.phase4 + v.inc4);
            float atk = std::min(1.0f, v.elapsed / 0.0025f);
            float warnRem = std::max(0.0f, rem);
            float rel = std::min(1.0f, warnRem / 0.006f);
            float chime = (
                fastSin(v.phase1) * v.env1 * 0.62f +
                fastSin(v.phase2) * v.env2 * 0.28f +
                fastSin(v.phase3) * v.env3 * 0.16f +
                fastSin(v.phase4) * v.env4 * 0.08f
            ) * atk * rel;
            float shaped = fastTanh(chime * 1.15f) * envScale;
            sampleL = shaped * v.panL;
            sampleR = shaped * v.panR;
            break;
        }

        case MaterialPair::PushMashTick: {
            // Rising pitch charge synth ("ドクン / ビシッ!")
            float fThump = 48.0f + 40.0f * v.pitchEnv1;
            v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau022_);
            float fZap = v.param * (1.0f + 0.48f * clampf(v.elapsed / 0.085f, 0.0f, 1.0f));
            v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fThump * dt);
            v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fZap * dt);
            v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fZap * 2.0f) * dt);

            float spark = (v.elapsed < 0.009f) ? fastNoise(v.noiseState) * (1.0f - v.elapsed / 0.009f) * 0.45f : 0.0f;
            float thump = std::sin(v.phase1) * v.env1 * 0.48f;
            float zap = std::tanh(1.5f * (std::sin(v.phase2 + 1.1f * v.env4 * std::sin(v.phase3)) * v.env2 * 0.55f +
                                          std::sin(v.phase3) * v.env3 * 0.28f));
            float mono = (thump + zap + spark) * envScale;
            sampleL = mono * v.panL;
            sampleR = mono * v.panR;
            break;
        }

        case MaterialPair::ThroughGateZip: {
            // Crisp neon pass-through laser-chime ("シュピッ!"): 1400 Hz -> 2800 Hz in 75 ms
            float u = clampf(v.elapsed / 0.075f, 0.0f, 1.0f);
            float f = 1400.0f + 1400.0f * u;
            v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * f * dt);
            v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (f * 2.0f) * dt);
            float air = (v.elapsed < 0.012f) ? fastNoise(v.noiseState) * (1.0f - v.elapsed / 0.012f) * 0.22f : 0.0f;
            float mono = (std::sin(v.phase1) * v.env1 * 0.65f +
                          std::sin(v.phase2) * v.env2 * 0.35f + air) * envScale;
            sampleL = mono * v.panL;
            sampleR = mono * v.panR;
            break;
        }

        case MaterialPair::AttackerPayout: {
            // Joyful "ピロリン♪" pentatonic metallic bell with crisp 20ms grace-note lift!
            float pitchMul = (v.elapsed < 0.020f) ? 0.74915f : 1.0f;  // Perfect 4th/5th grace note -> target
            v.phase1 = wrapTwoPi(v.phase1 + v.inc1 * pitchMul);
            v.phase2 = wrapTwoPi(v.phase2 + v.inc2 * pitchMul);
            v.phase3 = wrapTwoPi(v.phase3 + v.inc3 * pitchMul);
            v.phase4 = wrapTwoPi(v.phase4 + v.inc4 * pitchMul);
            float fm = 1.45f * v.env4 * std::sin(v.phase4);
            float mono = (std::sin(v.phase1 + fm) * v.env1 +
                          std::sin(v.phase2) * v.env2 * 0.55f +
                          std::sin(v.phase3) * v.env3 * 0.30f) * 0.44f * envScale;
            sampleL = mono * v.panL;
            sampleR = mono * v.panR;
            break;
        }

        case MaterialPair::FeverFanfare: {
            if (v.param < -1.5f && v.param > -5.0f) {
                // Explosive Tokyo Parlor Jackpot Ignition (Themes 0..6):
                // 1. Huge pneumatic metallic crash + seismic sub-bass slam (118 -> 30 Hz) + sparkling rainbow chime sheen
                float fSub = 30.0f + 88.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau042_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float subAtk = std::min(1.0f, v.elapsed / 0.003f);
                float sub = fastTanh(2.05f * (fastSin(v.phase1) * 0.86f + fastSin(v.phase1 * 2.0f) * 0.24f)) *
                            v.env1 * subAtk * 0.60f;
                float rainbowSheen = (fastSin(kTwoPi * 2093.005f * v.elapsed) * 0.14f +
                                      fastSin(kTwoPi * 3135.963f * v.elapsed) * 0.10f) * v.env3;

                // 2. Rapid-fire triple ascending "キュイン・キュイン・キュイン!!" parlor siren!
                float fSiren = 1280.0f;
                if (v.elapsed < 0.16f) {
                    fSiren = 1280.0f + 1580.0f * (1.0f - v.pitchEnv2);
                    v.pitchEnv2 = flushDenormal(v.pitchEnv2 * dRainbowSiren1_);
                } else if (v.elapsed < 0.32f) {
                    if (v.subStage == 0) {
                        v.subStage = 1;
                        v.pitchEnv2 = 1.0f;
                    }
                    fSiren = 1560.0f + 1940.0f * (1.0f - v.pitchEnv2);
                    v.pitchEnv2 = flushDenormal(v.pitchEnv2 * dRainbowSiren2_);
                } else {
                    if (v.subStage < 2) {
                        v.subStage = 2;
                        v.pitchEnv2 = 1.0f;
                    }
                    fSiren = 1860.0f + 2240.0f * (1.0f - v.pitchEnv2);
                    v.pitchEnv2 = std::max(0.033f, v.pitchEnv2 * dRainbowSiren3_);
                }
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fSiren * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fSiren * 1.5f) * dt);
                float sirenFm = (1.55f * v.env4 + 0.30f) * fastSin(v.phase3);
                float sirenGate = (v.elapsed < 0.56f) ? 1.0f : clampf((0.72f - v.elapsed) / 0.16f, 0.0f, 1.0f);
                float sirenL = fastSin(v.phase2 + sirenFm) * v.env2 * sirenGate * 0.44f;
                float sirenR = fastSin(v.phase2 - sirenFm + 0.45f) * v.env2 * sirenGate * 0.44f;

                // 3. Initial pneumatic crash + blinding white-noise riser building into the chord drop (0..320 ms)
                float rawN = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.28f * (rawN - v.lpState));
                float hpAir = rawN - v.lpState * 0.55f;
                float crashInit = (v.elapsed < 0.070f) ? (1.0f - v.elapsed / 0.070f) * 0.48f : 0.0f;
                float riserEnv = (v.elapsed < 0.320f)
                    ? (v.elapsed / 0.320f) * (v.elapsed / 0.320f) * 0.34f
                    : ((v.elapsed < 0.480f) ? (1.0f - (v.elapsed - 0.320f) / 0.160f) * 0.34f : 0.0f);
                float airBurst = hpAir * (crashInit + riserEnv);

                // 4. Shimmering metallic silver-ball & coin payout cascade ("ジャラジャラジャラ!!")
                float cascL = 0.0f;
                float cascR = 0.0f;
                if (v.elapsed >= 0.140f) {
                    float tC = v.elapsed - 0.140f;
                    constexpr float kGrain = 0.022f;
                    int g = static_cast<int>(tC / kGrain);
                    float u = clampf((tC - static_cast<float>(g) * kGrain) / kGrain, 0.0f, 1.0f);
                    float e = (1.0f - u) * (1.0f - u) * v.env3 * 0.36f;
                    float fBall = kHaneBallCascadeHz[g & 7];
                    float ping = (fastSin(kTwoPi * fBall * tC) * 0.64f + fastSin(kTwoPi * (fBall * 1.52f) * tC) * 0.36f) * e;
                    float panC = (g & 1) ? 0.72f : 0.28f;
                    cascL = ping * (1.0f - panC) * 1.40f;
                    cascR = ping * panC * 1.40f;
                }

                sampleL = fastTanh((sub + sirenL + airBurst + cascL + rainbowSheen) * 1.24f) * envScale * v.panL;
                sampleR = fastTanh((sub + sirenR - airBurst * 0.85f + cascR - rainbowSheen * 0.85f) * 1.24f) * envScale * v.panR;
                break;
            }
            if (v.theme == 17 && v.param < -20.0f) {
                // Theme 17 (CYBER_KRUUN): Electric arcade glitch-funk blip arpeggio voice
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                float radL = kTwoPi * v.phase1;
                float radR = kTwoPi * v.phase2;
                float cAtk = std::min(1.0f, v.elapsed / 0.0022f);
                float fmL = 1.40f * v.env2 * fastSin(radL * 2.0f);
                float fmR = 1.40f * v.env2 * fastSin(radR * 2.0f);
                float sigL = fastTanh((fastSin(radL + fmL) * 0.50f + blepSaw(v.phase1, v.inc1) * (0.34f * v.env2 + 0.14f)) * 1.32f) *
                             v.env1 * cAtk * envScale;
                float sigR = fastTanh((fastSin(radR - fmR) * 0.50f + blepSaw(v.phase2, v.inc2) * (0.34f * v.env2 + 0.14f)) * 1.32f) *
                             v.env1 * cAtk * envScale;
                sampleL = sigL * v.panL;
                sampleR = sigR * v.panR;
                break;
            }
            if (v.theme == 17 && v.param < 0.0f) {
                // Theme 17 (CYBER_KRUUN): Arcade Kruun power-up laser + breakbeat sub preamble
                float fDrop = 36.0f + 86.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau060_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                float cAtk = std::min(1.0f, v.elapsed / 0.0035f);
                float sub = fastTanh(1.90f * (fastSin(v.phase1) * 0.82f + fastSin(v.phase1 * 2.0f) * 0.22f)) *
                            v.env1 * cAtk * 0.56f;
                float swU = clampf(v.elapsed / 0.220f, 0.0f, 1.0f);
                float fLaser = 420.0f + 2360.0f * swU * swU;
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fLaser * dt);
                float fmC = (1.55f * v.env4) * fastSin(v.phase2 * 2.0f);
                float gate = 1.0f / (1.0f + v.elapsed * 7.5f);
                float sigL = fastSin(v.phase2 + fmC) * v.env2 * gate * 0.38f;
                float sigR = fastSin(v.phase2 - fmC + 0.45f) * v.env2 * gate * 0.38f;
                sampleL = (sub + sigL) * envScale * v.panL;
                sampleR = (sub + sigR) * envScale * v.panR;
                break;
            }
            if (v.theme == 17) {
                // Theme 17 (CYBER_KRUUN): Electric Arcade Kruun Glitch-Funk Synthwave Fanfare Chord!
                float vibC = 1.0f + 0.0046f * fastSin(kTwoPi * 6.4f * v.elapsed);
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3 * vibC);
                v.phase4 = wrap01(v.phase4 + v.inc4 * vibC);
                float s1 = blepSaw(v.phase1, v.inc1);
                float s2 = blepSaw(v.phase2, v.inc2);
                float s3 = blepSaw(v.phase3, v.inc3);
                float s4 = blepSaw(v.phase4, v.inc4);
                float subWarm = fastSin(kTwoPi * v.phase1) * 0.24f;
                float vocTop = (fastSin(kTwoPi * v.phase3 * 2.0f) * 0.20f +
                                fastSin(kTwoPi * v.phase4 * 3.0f) * 0.14f) * v.env3;
                float rawL = s1 * 0.34f + s2 * 0.26f + s3 * 0.20f + s4 * 0.16f + subWarm + vocTop;
                float rawR = s4 * 0.34f + s3 * 0.26f + s2 * 0.20f + s1 * 0.16f + subWarm - vocTop * 0.82f;
                float cut = 0.20f + 0.50f * v.env2;
                v.lpState = flushDenormal(v.lpState + cut * (((rawL + rawR) * 0.5f) - v.lpState));
                float side = (rawL - rawR) * 0.5f;
                float atk = std::min(1.0f, v.elapsed / 0.009f);
                sampleL = fastTanh((v.lpState + side * (0.48f + 0.40f * v.env2)) * 1.44f) * v.env1 * atk * envScale * v.panL;
                sampleR = fastTanh((v.lpState - side * (0.48f + 0.40f * v.env2)) * 1.44f) * v.env1 * atk * envScale * v.panR;
                break;
            }
            if (v.theme == 16 && v.param < -20.0f) {
                // Theme 16 (SOLAR_HYMN): Shimmering F-Lydian celestial harp arpeggio voice
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                float radL = kTwoPi * v.phase1;
                float radR = kTwoPi * v.phase2;
                float hAtk = std::min(1.0f, v.elapsed / 0.0025f);
                float sigL = fastTanh((fastSin(radL) * 0.56f + fastSin(radL * 2.0f) * (0.24f * v.env2 + 0.06f) +
                                       fastSin(radL * 3.0f) * (0.14f * v.env2) +
                                       blepSaw(v.phase1, v.inc1) * (0.16f * v.env2)) * 1.28f) * v.env1 * hAtk * envScale;
                float sigR = fastTanh((fastSin(radR) * 0.56f + fastSin(radR * 2.0f) * (0.24f * v.env2 + 0.06f) +
                                       fastSin(radR * 3.0f) * (0.14f * v.env2) +
                                       blepSaw(v.phase2, v.inc2) * (0.16f * v.env2)) * 1.28f) * v.env1 * hAtk * envScale;
                sampleL = sigL * v.panL;
                sampleR = sigR * v.panR;
                break;
            }
            if (v.theme == 16 && v.param < 0.0f) {
                // Theme 16 (SOLAR_HYMN): Festival Taiko roll + golden sun-gong ignition preamble
                float fDrop = 38.0f + 82.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                float sAtk = std::min(1.0f, v.elapsed / 0.004f);
                float taiko = fastTanh(1.94f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                              v.env1 * sAtk * 0.58f;
                // Dual festival taiko roll hit at 110 ms + radiant golden sun-gong bloom
                float taiko2 = 0.0f;
                if (v.elapsed >= 0.110f && v.elapsed < 0.290f) {
                    float tT2 = v.elapsed - 0.110f;
                    taiko2 = fastSin(kTwoPi * (52.0f + 64.0f / (1.0f + tT2 * 28.0f)) * tT2) *
                             std::min(1.0f, tT2 / 0.003f) * (1.0f / (1.0f + tT2 * 14.0f)) * 0.42f;
                }
                float swU = clampf(v.elapsed / 0.240f, 0.0f, 1.0f);
                float fGong = 349.23f + 1626.30f * swU * swU;
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fGong * dt);
                float gate = 1.0f / (1.0f + v.elapsed * 7.2f);
                float sigL = fastSin(v.phase2) * v.env2 * gate * 0.38f;
                float sigR = fastSin(v.phase2 + 0.48f) * v.env2 * gate * 0.38f;
                sampleL = (taiko + taiko2 + sigL) * envScale * v.panL;
                sampleR = (taiko + taiko2 + sigR) * envScale * v.panR;
                break;
            }
            if (v.theme == 16) {
                // Theme 16 (SOLAR_HYMN): Triumphant F-Lydian Golden Solar-Brass & Choir Fanfare Chord!
                float vibS = 1.0f + 0.0040f * fastSin(kTwoPi * 5.4f * v.elapsed);
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3 * vibS);
                v.phase4 = wrap01(v.phase4 + v.inc4 * vibS);
                float s1 = blepSaw(v.phase1, v.inc1);
                float s2 = blepSaw(v.phase2, v.inc2);
                float s3 = blepSaw(v.phase3, v.inc3);
                float s4 = blepSaw(v.phase4, v.inc4);
                float hornCore = fastSin(kTwoPi * v.phase1) * 0.30f;
                float choirHalo = (fastSin(kTwoPi * v.phase3 * 2.0f) * 0.18f +
                                   fastSin(kTwoPi * v.phase4 * 3.0f) * 0.12f) * v.env3;
                float rawL = s1 * 0.34f + s2 * 0.26f + s3 * 0.20f + s4 * 0.16f + hornCore + choirHalo;
                float rawR = s4 * 0.34f + s3 * 0.26f + s2 * 0.20f + s1 * 0.16f + hornCore - choirHalo * 0.82f;
                float cut = 0.17f + 0.48f * v.env2;
                v.lpState = flushDenormal(v.lpState + cut * (((rawL + rawR) * 0.5f) - v.lpState));
                float side = (rawL - rawR) * 0.5f;
                float atk = std::min(1.0f, v.elapsed / 0.011f);
                sampleL = fastTanh((v.lpState + side * (0.46f + 0.38f * v.env2)) * 1.44f) * v.env1 * atk * envScale * v.panL;
                sampleR = fastTanh((v.lpState - side * (0.46f + 0.38f * v.env2)) * 1.44f) * v.env1 * atk * envScale * v.panR;
                break;
            }
            if (v.theme == 15 && v.param < -20.0f) {
                // Theme 15 (ABYSSAL_TIDE): Bioluminescent sonar chime arpeggio voice
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                float radL = kTwoPi * v.phase1;
                float radR = kTwoPi * v.phase2;
                float sAtk = std::min(1.0f, v.elapsed / 0.0025f);
                float sigL = fastTanh((fastSin(radL) * 0.54f + fastSin(radL * 2.0f) * (0.24f * v.env2) +
                                       blepSaw(v.phase1, v.inc1) * (0.20f * v.env2)) * 1.30f) * v.env1 * sAtk * envScale;
                float sigR = fastTanh((fastSin(radR) * 0.54f + fastSin(radR * 2.0f) * (0.24f * v.env2) +
                                       blepSaw(v.phase2, v.inc2) * (0.20f * v.env2)) * 1.30f) * v.env1 * sAtk * envScale;
                sampleL = sigL * v.panL;
                sampleR = sigR * v.panR;
                break;
            }
            if (v.theme == 15 && v.param < 0.0f) {
                // Theme 15 (ABYSSAL_TIDE): Deep-sea hydro-pressure drop + sonar sweep preamble
                float fDrop = 30.0f + 80.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                float dAtk = std::min(1.0f, v.elapsed / 0.004f);
                float sub = fastTanh(1.88f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                            v.env1 * dAtk * 0.56f;
                float swU = clampf(v.elapsed / 0.240f, 0.0f, 1.0f);
                float fSonar = 380.0f + 1840.0f * swU * swU;
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fSonar * dt);
                float rawAir = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.22f * (rawAir - v.lpState));
                float surge = fastTanh((rawAir - v.lpState * 0.45f) * 1.40f) *
                              ((v.elapsed < 0.260f) ? (1.0f - v.elapsed / 0.260f) : 0.0f) * 0.26f;
                float sonarGate = 1.0f / (1.0f + v.elapsed * 7.5f);
                float sigL = fastSin(v.phase2) * v.env2 * sonarGate * 0.36f + surge;
                float sigR = fastSin(v.phase2 + 0.45f) * v.env2 * sonarGate * 0.36f - surge * 0.85f;
                sampleL = (sub + sigL) * envScale * v.panL;
                sampleR = (sub + sigR) * envScale * v.panR;
                break;
            }
            if (v.theme == 15) {
                // Theme 15 (ABYSSAL_TIDE): C#m -> E-Major Deep-Sea Melodic DnB String-Synth Fanfare Chord!
                float vibA = 1.0f + 0.0042f * fastSin(kTwoPi * 5.6f * v.elapsed);
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3 * vibA);
                v.phase4 = wrap01(v.phase4 + v.inc4 * vibA);
                float s1 = blepSaw(v.phase1, v.inc1);
                float s2 = blepSaw(v.phase2, v.inc2);
                float s3 = blepSaw(v.phase3, v.inc3);
                float s4 = blepSaw(v.phase4, v.inc4);
                float subWarm = fastSin(kTwoPi * v.phase1) * 0.26f;
                float sheen = (fastSin(kTwoPi * v.phase3 * 2.0f) * 0.18f + fastSin(kTwoPi * v.phase4 * 3.0f) * 0.10f) * v.env3;
                float rawL = s1 * 0.34f + s2 * 0.26f + s3 * 0.20f + s4 * 0.16f + subWarm + sheen;
                float rawR = s4 * 0.34f + s3 * 0.26f + s2 * 0.20f + s1 * 0.16f + subWarm - sheen * 0.82f;
                float cut = 0.16f + 0.48f * v.env2;
                v.lpState = flushDenormal(v.lpState + cut * (((rawL + rawR) * 0.5f) - v.lpState));
                float side = (rawL - rawR) * 0.5f;
                float atk = std::min(1.0f, v.elapsed / 0.011f);
                sampleL = fastTanh((v.lpState + side * (0.46f + 0.38f * v.env2)) * 1.42f) * v.env1 * atk * envScale * v.panL;
                sampleR = fastTanh((v.lpState - side * (0.46f + 0.38f * v.env2)) * 1.42f) * v.env1 * atk * envScale * v.panR;
                break;
            }
            if (v.theme == 14 && v.param < -20.0f) {
                // Theme 14 (PRISM_AURORA): Sparkling FM prism bell arpeggio voice
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                float radL = kTwoPi * v.phase1;
                float radR = kTwoPi * v.phase2;
                float pAtk = std::min(1.0f, v.elapsed / 0.0025f);
                float fmL = 1.45f * v.env2 * fastSin(radL * 2.0f);
                float fmR = 1.45f * v.env2 * fastSin(radR * 2.0f);
                float sigL = fastTanh((blepSaw(v.phase1, v.inc1) * (0.36f + 0.16f * v.env2) +
                                       fastSin(radL + fmL) * 0.48f +
                                       fastSin(radL * 2.0f) * (0.20f * v.env2)) * 1.32f) * v.env1 * pAtk * envScale;
                float sigR = fastTanh((blepSaw(v.phase2, v.inc2) * (0.36f + 0.16f * v.env2) +
                                       fastSin(radR - fmR) * 0.48f +
                                       fastSin(radR * 2.0f) * (0.20f * v.env2)) * 1.32f) * v.env1 * pAtk * envScale;
                sampleL = sigL * v.panL;
                sampleR = sigR * v.panR;
                break;
            }
            if (v.theme == 14 && v.param < 0.0f) {
                // Theme 14 (PRISM_AURORA): Hologram prism crystal ignition + sub-drop preamble
                float fDrop = 32.0f + 80.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                float pAtk = std::min(1.0f, v.elapsed / 0.004f);
                float sub = fastTanh(1.88f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                            v.env1 * pAtk * 0.56f;
                float swU = clampf(v.elapsed / 0.220f, 0.0f, 1.0f);
                float fPrism = 440.0f + 2200.0f * swU * swU;
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fPrism * dt);
                float fmP = (1.50f * v.env4) * fastSin(v.phase2 * 2.0f);
                float gate = 1.0f / (1.0f + v.elapsed * 7.5f);
                float sigL = fastSin(v.phase2 + fmP) * v.env2 * gate * 0.38f;
                float sigR = fastSin(v.phase2 - fmP + 0.45f) * v.env2 * gate * 0.38f;
                sampleL = (sub + sigL) * envScale * v.panL;
                sampleR = (sub + sigR) * envScale * v.panR;
                break;
            }
            if (v.theme == 14) {
                // Theme 14 (PRISM_AURORA): Euphoric F#m -> A-Major Hologram Prism Euro-Dance Fanfare Chord!
                float vibP = 1.0f + 0.0042f * fastSin(kTwoPi * 6.0f * v.elapsed);
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3 * vibP);
                v.phase4 = wrap01(v.phase4 + v.inc4 * vibP);
                float s1 = blepSaw(v.phase1, v.inc1);
                float s2 = blepSaw(v.phase2, v.inc2);
                float s3 = blepSaw(v.phase3, v.inc3);
                float s4 = blepSaw(v.phase4, v.inc4);
                float subWarm = fastSin(kTwoPi * v.phase1) * 0.24f;
                float rainbowTop = (fastSin(kTwoPi * v.phase3 * 2.0f) * 0.20f +
                                    fastSin(kTwoPi * v.phase4 * 3.0f) * 0.12f) * v.env3;
                float rawL = s1 * 0.34f + s2 * 0.26f + s3 * 0.20f + s4 * 0.16f + subWarm + rainbowTop;
                float rawR = s4 * 0.34f + s3 * 0.26f + s2 * 0.20f + s1 * 0.16f + subWarm - rainbowTop * 0.82f;
                float cut = 0.18f + 0.50f * v.env2;
                v.lpState = flushDenormal(v.lpState + cut * (((rawL + rawR) * 0.5f) - v.lpState));
                float side = (rawL - rawR) * 0.5f;
                float atk = std::min(1.0f, v.elapsed / 0.010f);
                sampleL = fastTanh((v.lpState + side * (0.48f + 0.40f * v.env2)) * 1.42f) * v.env1 * atk * envScale * v.panL;
                sampleR = fastTanh((v.lpState - side * (0.48f + 0.40f * v.env2)) * 1.42f) * v.env1 * atk * envScale * v.panR;
                break;
            }
            if (v.theme == 13 && v.param < -20.0f) {
                // Theme 13 (PHARAOH_SWING): Soaring exotic D Hijaz double-course Oud glissando voice (pure integer harmonics!)
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                float radA = kTwoPi * v.phase1;
                float radB = kTwoPi * v.phase2;
                float pAtk = std::min(1.0f, v.elapsed / 0.0022f);
                float risha = (v.elapsed < 0.005f) ? (1.0f - v.elapsed / 0.005f) * fastNoise(v.noiseState) * 0.22f : 0.0f;
                float sigL = fastTanh((fastSin(radA) * 0.54f +
                                       fastSin(radA * 2.0f) * (0.24f + 0.16f * v.env2) +
                                       fastSin(radA * 3.0f) * (0.14f * v.env2) +
                                       blepSaw(v.phase1, v.inc1) * (0.18f * v.env2) + risha) * 1.28f) * v.env1 * pAtk * envScale;
                float sigR = fastTanh((fastSin(radB) * 0.54f +
                                       fastSin(radB * 2.0f) * (0.24f + 0.16f * v.env2) +
                                       fastSin(radB * 3.0f) * (0.14f * v.env2) +
                                       blepSaw(v.phase2, v.inc2) * (0.18f * v.env2) - risha * 0.8f) * 1.28f) * v.env1 * pAtk * envScale;
                sampleL = sigL * v.panL;
                sampleR = sigR * v.panR;
                break;
            }
            if (v.theme == 13 && v.param < 0.0f) {
                // Theme 13 (PHARAOH_SWING): Massive Egyptian Golden Temple Gong + Darbuka Doum-Tek-Ka Roll + Pyramid Vault Unlock!
                float fVault = 32.0f + 74.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fVault * dt);
                float vAtk = std::min(1.0f, v.elapsed / 0.004f);
                float subVault = fastTanh(1.84f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                                 v.env1 * vAtk * 0.50f;

                // Massive Egyptian Golden Temple Gong bronze shimmer (continuous elapsed -> zero wrap clicks!)
                float tG = v.elapsed;
                float gBr = 1.0f / (1.0f + tG * 8.0f);
                float gCore = fastSin(kTwoPi * 73.416f * tG) * 0.30f +
                              fastSin(kTwoPi * 146.832f * tG) * 0.24f +
                              fastSin(kTwoPi * 204.50f * tG) * 0.18f;
                float gShim = fastSin(kTwoPi * 326.00f * tG) * (0.18f * gBr) +
                              fastSin(kTwoPi * 512.00f * tG) * (0.14f * gBr);
                float gongL = fastTanh((gCore + gShim * 1.15f) * 1.32f) * v.env2 * vAtk * 0.42f;
                float gongR = fastTanh((gCore - gShim * 0.90f) * 1.32f) * v.env2 * vAtk * 0.42f;

                // Driving 4-hit Darbuka Doum-Tek-Ka-Tek ceremonial roll (0, 55, 105, 155 ms)
                float darbL = 0.0f;
                float darbR = 0.0f;
                static constexpr float kRollT[4] = {0.0f, 0.055f, 0.105f, 0.155f};
                static constexpr float kRollHz[4] = {104.0f, 470.0f, 560.0f, 495.0f};
                for (int k = 0; k < 4; ++k) {
                    float tD = v.elapsed - kRollT[k];
                    if (tD >= 0.0f && tD < 0.095f) {
                        float dAtk = std::min(1.0f, tD / 0.002f);
                        float dDec = 1.0f / (1.0f + tD * ((k == 0) ? 14.0f : 32.0f));
                        float dSig = (fastSin(kTwoPi * kRollHz[k] * tD) * 0.54f +
                                      fastSin(kTwoPi * (kRollHz[k] * 2.0f) * tD) * 0.22f +
                                      fastNoise(v.noiseState) * ((k == 0) ? 0.18f : 0.34f)) *
                                     dAtk * dDec * dDec * 0.56f;
                        float dPan = (k & 1) ? 0.64f : 0.36f;
                        darbL += dSig * (1.0f - dPan) * 1.40f;
                        darbR += dSig * dPan * 1.40f;
                    }
                }
                sampleL = (subVault + gongL + darbL * v.env3) * envScale * v.panL;
                sampleR = (subVault + gongR + darbR * v.env3) * envScale * v.panR;
                break;
            }
            if (v.theme == 13) {
                // Theme 13 (PHARAOH_SWING): Triumphant Eb -> D Hijaz Big-Band Brass Horn Section Fanfare Chord!
                float vibP = 1.0f + 0.0048f * fastSin(kTwoPi * 5.4f * v.elapsed);
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3 * vibP);
                v.phase4 = wrap01(v.phase4 + v.inc4 * vibP);

                float s1 = blepSaw(v.phase1, v.inc1);
                float s2 = blepSaw(v.phase2, v.inc2);
                float s3 = blepSaw(v.phase3, v.inc3);
                float s4 = blepSaw(v.phase4, v.inc4);
                float hornCore = fastSin(kTwoPi * v.phase1) * 0.26f;
                float brassSheen = (fastSin(kTwoPi * v.phase3 * 2.0f) * 0.18f +
                                    fastSin(kTwoPi * v.phase4 * 3.0f) * 0.10f) * v.env3;

                float rawL = s1 * 0.34f + s2 * 0.26f + s3 * 0.20f + s4 * 0.16f + hornCore + brassSheen;
                float rawR = s4 * 0.34f + s3 * 0.26f + s2 * 0.20f + s1 * 0.16f + hornCore - brassSheen * 0.80f;
                float cut = 0.16f + 0.46f * v.env2;
                v.lpState = flushDenormal(v.lpState + cut * (((rawL + rawR) * 0.5f) - v.lpState));
                float side = (rawL - rawR) * 0.5f;
                float atk = std::min(1.0f, v.elapsed / 0.011f);
                sampleL = fastTanh((v.lpState + side * (0.44f + 0.38f * v.env2)) * 1.44f) *
                          v.env1 * atk * envScale * v.panL;
                sampleR = fastTanh((v.lpState - side * (0.44f + 0.38f * v.env2)) * 1.44f) *
                          v.env1 * atk * envScale * v.panR;
                break;
            }
            if (v.theme == 12 && v.param < -20.0f) {
                // Theme 12 (VALKYRIE_TRANCE): Soaring laser-trance supersaw pluck arpeggio voice (pure integer harmonics!)
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                float radL = kTwoPi * v.phase1;
                float radR = kTwoPi * v.phase2;
                float pAtk = std::min(1.0f, v.elapsed / 0.0025f);
                float fmL = 1.45f * v.env2 * fastSin(radL * 2.0f);
                float fmR = 1.45f * v.env2 * fastSin(radR * 2.0f);
                float sigL = fastTanh((blepSaw(v.phase1, v.inc1) * (0.38f + 0.16f * v.env2) +
                                       fastSin(radL + fmL) * 0.48f +
                                       fastSin(radL * 2.0f) * (0.18f * v.env2)) * 1.32f) * v.env1 * pAtk * envScale;
                float sigR = fastTanh((blepSaw(v.phase2, v.inc2) * (0.38f + 0.16f * v.env2) +
                                       fastSin(radR - fmR) * 0.48f +
                                       fastSin(radR * 2.0f) * (0.18f * v.env2)) * 1.32f) * v.env1 * pAtk * envScale;
                sampleL = sigL * v.panL;
                sampleR = sigR * v.panR;
                break;
            }
            if (v.theme == 12 && v.param < 0.0f) {
                // Theme 12 (VALKYRIE_TRANCE): Plasma-wing afterburner ignition + titanium thruster lock preamble!
                float fThr = 30.0f + 78.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fThr * dt);
                float tAtk = std::min(1.0f, v.elapsed / 0.004f);
                float subThr = fastTanh(1.85f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                               v.env1 * tAtk * 0.54f;

                // Plasma turbine upward sweep + crisp titanium wing-lock clangs at 0 ms & 34 ms
                float swU = clampf(v.elapsed / 0.220f, 0.0f, 1.0f);
                float fTurb = 340.0f + 2160.0f * swU * swU;
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fTurb * dt);
                float rawAir = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.24f * (rawAir - v.lpState));
                float ionRoar = fastTanh((rawAir - v.lpState * 0.45f) * 1.40f) *
                                ((v.elapsed < 0.260f) ? (1.0f - v.elapsed / 0.260f) : 0.0f) * 0.28f;
                float turbFm = (1.50f * v.env4) * fastSin(v.phase2 * 2.0f);
                float turbGate = 1.0f / (1.0f + v.elapsed * 7.5f);
                float turbL = fastSin(v.phase2 + turbFm) * v.env2 * turbGate * 0.36f + ionRoar;
                float turbR = fastSin(v.phase2 - turbFm + 0.5f) * v.env2 * turbGate * 0.36f - ionRoar * 0.85f;

                float lockL = 0.0f;
                float lockR = 0.0f;
                const float lockT[2] = {0.0f, 0.034f};
                for (int k = 0; k < 2; ++k) {
                    float tL = v.elapsed - lockT[k];
                    if (tL >= 0.0f && tL < 0.140f) {
                        float eL = 1.0f / ((1.0f + tL * 18.0f) * (1.0f + tL * 18.0f));
                        float mSig = (fastSin(kTwoPi * 1760.0f * tL) * 0.36f +
                                      fastSin(kTwoPi * 2637.02f * tL) * 0.26f +
                                      fastSin(kTwoPi * 3520.0f * tL) * 0.18f) * eL * 0.60f;
                        lockL += mSig * ((k == 0) ? 1.15f : 0.85f);
                        lockR += mSig * ((k == 0) ? 0.85f : 1.15f);
                    }
                }
                sampleL = (subThr + turbL + lockL) * envScale * v.panL;
                sampleR = (subThr + turbR + lockR) * envScale * v.panR;
                break;
            }
            if (v.theme == 12) {
                // Theme 12 (VALKYRIE_TRANCE): Euphoric Symphonic Eurobeat-Trance Supersaw Fanfare Chord!
                float vibV = 1.0f + 0.0042f * fastSin(kTwoPi * 6.0f * v.elapsed);
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3 * vibV);
                v.phase4 = wrap01(v.phase4 + v.inc4 * vibV);

                float s1 = blepSaw(v.phase1, v.inc1);
                float s2 = blepSaw(v.phase2, v.inc2);
                float s3 = blepSaw(v.phase3, v.inc3);
                float s4 = blepSaw(v.phase4, v.inc4);
                float subWarm = fastSin(kTwoPi * v.phase1) * 0.24f;
                float cyberSheen = (fastSin(kTwoPi * v.phase3 * 2.0f) * 0.20f +
                                    fastSin(kTwoPi * v.phase4 * 3.0f) * 0.10f) * v.env3;

                float rawL = s1 * 0.34f + s2 * 0.26f + s3 * 0.20f + s4 * 0.16f + subWarm + cyberSheen;
                float rawR = s4 * 0.34f + s3 * 0.26f + s2 * 0.20f + s1 * 0.16f + subWarm - cyberSheen * 0.82f;
                float cut = 0.18f + 0.50f * v.env2;
                v.lpState = flushDenormal(v.lpState + cut * (((rawL + rawR) * 0.5f) - v.lpState));
                float side = (rawL - rawR) * 0.5f;
                float atk = std::min(1.0f, v.elapsed / 0.010f);
                sampleL = fastTanh((v.lpState + side * (0.48f + 0.40f * v.env2)) * 1.42f) *
                          v.env1 * atk * envScale * v.panL;
                sampleR = fastTanh((v.lpState - side * (0.48f + 0.40f * v.env2)) * 1.42f) *
                          v.env1 * atk * envScale * v.panR;
                break;
            }
            if (v.theme == 11 && v.param < -20.0f) {
                // Theme 11 (DRAGON_PHOENIX): Soaring pentatonic Koto/Guzheng & Erhu upward sweep voice (pure integer harmonics!)
                v.phase1 = wrap01(v.phase1 + v.inc1);
                float radK = kTwoPi * v.phase1;
                float kAtk = std::min(1.0f, v.elapsed / 0.0025f);
                float kBody = fastSin(radK) * 0.54f +
                              fastSin(radK * 2.0f) * (0.24f + 0.16f * v.env2) +
                              fastSin(radK * 3.0f) * (0.14f + 0.10f * v.env2) +
                              fastSin(radK * 4.0f) * (0.10f * v.env2) +
                              blepSaw(v.phase1, v.inc1) * (0.22f * v.env2);
                float kSig = fastTanh(kBody * 1.28f) * v.env1 * kAtk * envScale;
                sampleL = kSig * v.panL;
                sampleR = kSig * v.panR;
                break;
            }
            if (v.theme == 11 && v.param < 0.0f) {
                // Theme 11 (DRAGON_PHOENIX): Massive Imperial Temple Gong + Seismic Dragon Roar sub-shockwave!
                float fDrg = 30.0f + 72.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau068_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrg * dt);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                float subRaw = blepSaw(v.phase2, v.inc2) * 0.44f + blepSaw(v.phase3, v.inc3) * 0.34f;
                v.lpState = flushDenormal(v.lpState + (0.10f + 0.20f * v.env4) * (subRaw - v.lpState));
                float dAtk = std::min(1.0f, v.elapsed / 0.005f);
                float subRoar = fastTanh(1.80f * (fastSin(v.phase1) * 0.74f +
                                                  fastSin(v.phase1 * 2.0f) * 0.18f +
                                                  v.lpState * 0.58f)) * v.env1 * dAtk * 0.54f;

                // Massive bronze temple gong partials (continuous elapsed -> zero wrap clicks!)
                float tG = v.elapsed;
                float gBr = 1.0f / (1.0f + tG * 7.5f);
                float gWave = 0.76f + 0.24f * fastSin(kTwoPi * 3.1f * tG);
                float gHit = (tG < 0.024f) ? (1.0f - tG / 0.024f) * fastNoise(v.noiseState) * 0.28f : 0.0f;
                float gCore = fastSin(kTwoPi * 82.407f * tG) * 0.34f +
                              fastSin(kTwoPi * 123.471f * tG) * 0.26f +
                              fastSin(kTwoPi * 189.60f * tG) * 0.20f;
                float gRing = fastSin(kTwoPi * 316.40f * tG) * (0.20f * gBr) +
                              fastSin(kTwoPi * 494.20f * tG) * (0.16f * gBr) +
                              fastSin(kTwoPi * 741.80f * tG) * (0.12f * gBr);
                float gongL = fastTanh((gCore + gRing * 1.16f + gHit) * 1.36f) * v.env2 * dAtk * gWave * 0.48f;
                float gongR = fastTanh((gCore - gRing * 0.94f + gHit * 0.85f) * 1.36f) * v.env2 * dAtk * gWave * 0.48f;
                sampleL = (subRoar + gongL) * envScale * v.panL;
                sampleR = (subRoar + gongR) * envScale * v.panR;
                break;
            }
            if (v.theme == 11) {
                // Theme 11 (DRAGON_PHOENIX): Triumphant E-minor -> G-major Millennium Symphony Brass + Erhu-String Fanfare!
                float vibS = 1.0f + 0.0038f * fastSin(kTwoPi * 5.6f * v.elapsed);
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3 * vibS);
                v.phase4 = wrap01(v.phase4 + v.inc4 * vibS);

                float b1 = blepSaw(v.phase1, v.inc1);
                float b2 = blepSaw(v.phase2, v.inc2);
                float b3 = blepSaw(v.phase3, v.inc3);
                float b4 = blepSaw(v.phase4, v.inc4);
                float hornWarm = fastSin(kTwoPi * v.phase1) * 0.26f + fastSin(kTwoPi * v.phase2 * 2.0f) * 0.14f;
                float erhuTop = (fastSin(kTwoPi * v.phase3 * 2.0f) * 0.18f +
                                 fastSin(kTwoPi * v.phase4 * 3.0f) * 0.10f) * v.env3;

                float mRawL = b1 * 0.34f + b2 * 0.24f + b3 * 0.20f + b4 * 0.16f + hornWarm + erhuTop;
                float mRawR = b4 * 0.34f + b3 * 0.24f + b2 * 0.20f + b1 * 0.16f + hornWarm - erhuTop * 0.80f;
                float mCut = 0.15f + 0.46f * v.env2;
                v.lpState = flushDenormal(v.lpState + mCut * (((mRawL + mRawR) * 0.5f) - v.lpState));
                float mSide = (mRawL - mRawR) * 0.5f;
                float mAtk = std::min(1.0f, v.elapsed / 0.012f);
                sampleL = fastTanh((v.lpState + mSide * (0.44f + 0.38f * v.env2)) * 1.40f) *
                          v.env1 * mAtk * envScale * v.panL;
                sampleR = fastTanh((v.lpState - mSide * (0.44f + 0.38f * v.env2)) * 1.40f) *
                          v.env1 * mAtk * envScale * v.panR;
                break;
            }
            if (v.theme == 10 && v.param < -20.0f) {
                // Theme 10 (RAIJIN_GOD): Rapid electric lightning arpeggio bolt voice (pure integer harmonics!)
                v.phase1 = wrap01(v.phase1 + v.inc1);
                float radE = kTwoPi * v.phase1;
                float boltAtk = std::min(1.0f, v.elapsed / 0.0025f);
                float boltFm = 1.65f * v.env2 * fastSin(radE * 2.0f);
                float boltSaw = blepSaw(v.phase1, v.inc1) * (0.28f * v.env2);
                float boltSig = fastTanh((fastSin(radE + boltFm) * 0.62f +
                                          fastSin(radE * 3.0f) * (0.20f * v.env2) +
                                          boltSaw) * 1.38f) * v.env1 * boltAtk * envScale;
                sampleL = boltSig * v.panL;
                sampleR = boltSig * v.panR;
                break;
            }
            if (v.theme == 10 && v.param < 0.0f) {
                // Theme 10 (RAIJIN_GOD): Massive twin-channel rolling thunderclap preamble!
                float fTh = 28.0f + 68.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fTh * dt);
                float subTh = fastTanh(1.88f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                              v.env1 * 0.56f;

                float nTh = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.14f * (nTh - v.lpState));
                // Twin-channel staggered rolling thunder cracks at 0 ms, 42 ms, 92 ms (continuous t -> zero clicks!)
                float rollL = 0.0f;
                float rollR = 0.0f;
                const float crackTimes[3] = {0.0f, 0.042f, 0.092f};
                const float crackPans[3] = {0.26f, 0.74f, 0.44f};
                for (int cIdx = 0; cIdx < 3; ++cIdx) {
                    float tCr = v.elapsed - crackTimes[cIdx];
                    if (tCr >= 0.0f && tCr < 0.260f) {
                        float cAtk = std::min(1.0f, tCr / 0.004f);
                        float cDec = 1.0f / (1.0f + tCr * 14.0f);
                        float rumble = fastTanh(v.lpState * 2.10f) * 0.56f;
                        float zap = fastSin(kTwoPi * (1480.0f + 520.0f * static_cast<float>(cIdx)) * tCr) *
                                    (0.24f / (1.0f + tCr * 42.0f));
                        float crackSig = (rumble + zap) * cAtk * cDec * 0.68f;
                        rollL += crackSig * (1.0f - crackPans[cIdx]) * 1.42f;
                        rollR += crackSig * crackPans[cIdx] * 1.42f;
                    }
                }
                sampleL = (subTh + rollL * v.env2) * envScale * v.panL;
                sampleR = (subTh + rollR * v.env2) * envScale * v.panR;
                break;
            }
            if (v.theme == 10) {
                // Theme 10 (RAIJIN_GOD): Triumphant D-minor -> F-major Zeus Brass-Synth Stadium Fanfare!
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                v.phase4 = wrap01(v.phase4 + v.inc4);

                float z1 = blepSaw(v.phase1, v.inc1);
                float z2 = blepSaw(v.phase2, v.inc2);
                float z3 = blepSaw(v.phase3, v.inc3);
                float z4 = blepSaw(v.phase4, v.inc4);
                float zSub = fastSin(kTwoPi * v.phase1) * 0.24f;
                float zSpark = fastSin(kTwoPi * v.phase2 * 2.0f + 0.9f * v.env2 * fastSin(kTwoPi * v.phase3 * 2.0f)) *
                               0.18f * v.env3;

                float zRawL = z1 * 0.34f + z2 * 0.26f + z3 * 0.20f + z4 * 0.16f + zSub + zSpark;
                float zRawR = z4 * 0.34f + z3 * 0.26f + z2 * 0.20f + z1 * 0.16f + zSub - zSpark * 0.8f;
                float zCut = 0.16f + 0.48f * v.env2;
                v.lpState = flushDenormal(v.lpState + zCut * (((zRawL + zRawR) * 0.5f) - v.lpState));
                float zSide = (zRawL - zRawR) * 0.5f;
                float zAtk = std::min(1.0f, v.elapsed / 0.011f);
                sampleL = fastTanh((v.lpState + zSide * (0.42f + 0.40f * v.env2)) * 1.42f) *
                          v.env1 * zAtk * envScale * v.panL;
                sampleR = fastTanh((v.lpState - zSide * (0.42f + 0.40f * v.env2)) * 1.42f) *
                          v.env1 * zAtk * envScale * v.panR;
                break;
            }
            if (v.theme == 9 && v.param < -20.0f) {
                // Theme 9 (STELLAR_ANGEL): Radiant Golden Harp glissando voice (pure integer harmonics!)
                v.phase1 = wrap01(v.phase1 + v.inc1);
                float radH = kTwoPi * v.phase1;
                float pluckAtk = std::min(1.0f, v.elapsed / 0.0022f);
                float harpSig = (fastSin(radH) * 0.64f +
                                 fastSin(radH * 2.0f) * (0.22f + 0.16f * v.env2) +
                                 fastSin(radH * 3.0f) * (0.14f * v.env2) +
                                 fastSin(radH * 4.0f) * (0.08f * v.env2)) *
                                v.env1 * pluckAtk * envScale;
                sampleL = harpSig * v.panL;
                sampleR = harpSig * v.panR;
                break;
            }
            if (v.theme == 9 && v.param < 0.0f) {
                // Theme 9 (STELLAR_ANGEL): Cathedral Tubular Bell Peal (B5 -> G#5 -> E6) + Celestial Sub-Swell!
                float subAtk = std::min(1.0f, v.elapsed / 0.040f);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * 41.203f * dt);  // Deep E1 cathedral pedal
                float sub = fastTanh(1.45f * (fastSin(v.phase1) * 0.78f + fastSin(v.phase1 * 2.0f) * 0.28f)) *
                            v.env1 * subAtk * 0.44f;

                float pealL = 0.0f;
                float pealR = 0.0f;
                const float pealTimes[3] = {0.0f, 0.080f, 0.160f};
                const float pealHz[3] = {987.767f, 830.609f, 1318.510f};  // B5 -> G#5 -> E6 sanctuary peal!
                const float pealPans[3] = {0.32f, 0.68f, 0.50f};
                for (int pIdx = 0; pIdx < 3; ++pIdx) {
                    float tP = v.elapsed - pealTimes[pIdx];
                    if (tP >= 0.0f) {
                        float pAtk = std::min(1.0f, tP / 0.003f);
                        float pDec = 1.0f / (1.0f + tP * 4.8f);
                        float pBr = 1.0f / (1.0f + tP * 22.0f);
                        float fB = pealHz[pIdx];
                        float strike = (tP < 0.012f)
                            ? (1.0f - tP / 0.012f) * fastNoise(v.noiseState) * 0.22f
                            : 0.0f;
                        float bellSig = (fastSin(kTwoPi * (fB * 0.5f) * tP) * 0.24f +
                                         fastSin(kTwoPi * fB * tP) * 0.46f +
                                         fastSin(kTwoPi * (fB * 1.5f) * tP) * 0.22f +
                                         fastSin(kTwoPi * (fB * 2.0f) * tP) * (0.18f * pBr) +
                                         strike) * pAtk * pDec * 0.46f;
                        pealL += bellSig * (1.0f - pealPans[pIdx]) * 1.40f;
                        pealR += bellSig * pealPans[pIdx] * 1.40f;
                    }
                }

                sampleL = (sub + pealL * v.env2) * envScale * v.panL;
                sampleR = (sub + pealR * v.env2) * envScale * v.panR;
                break;
            }
            if (v.theme == 9) {
                // Theme 9 (STELLAR_ANGEL): Majestic Full-Stop E-Major Pipe Organ (16'+8'+4'+2') + Angelic Choir Hallelujah Chord!
                v.phase1 = wrap01(v.phase1 + v.inc1);  // Left nave rank (16' base)
                v.phase2 = wrap01(v.phase2 + v.inc2);  // Right nave rank (16' base)
                float radL = kTwoPi * v.phase1;
                float radR = kTwoPi * v.phase2;

                // Full cathedral registration (all exact integer harmonics of 16' base -> zero wrap clicks!)
                float orgL = fastSin(radL) * 0.24f +
                             fastSin(radL * 2.0f) * 0.38f +
                             fastSin(radL * 4.0f) * 0.24f +
                             fastSin(radL * 6.0f) * 0.12f +
                             fastSin(radL * 8.0f) * 0.10f;
                float orgR = fastSin(radR) * 0.24f +
                             fastSin(radR * 2.0f) * 0.38f +
                             fastSin(radR * 4.0f) * 0.24f +
                             fastSin(radR * 6.0f) * 0.12f +
                             fastSin(radR * 8.0f) * 0.10f;

                // Gentle pipe-air chiff + angelic choir airy shimmer
                float rawAir = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.26f * (rawAir - v.lpState));
                float chiff = (rawAir - v.lpState) * (0.20f * v.env2 + 0.04f * v.env3);
                float choirHalo = (fastSin(radL * 2.0f + 0.3f * fastSin(kTwoPi * 5.0f * v.elapsed)) +
                                   fastSin(radR * 4.0f)) * 0.14f * v.env3;
                float swell = std::min(1.0f, v.elapsed / 0.024f);

                sampleL = fastTanh((orgL + choirHalo + chiff) * 1.24f) * v.env1 * swell * envScale * v.panL;
                sampleR = fastTanh((orgR + choirHalo - chiff * 0.8f) * 1.24f) * v.env1 * swell * envScale * v.panR;
                break;
            }
            if (v.theme == 8 && v.param < -20.0f) {
                // Theme 8 (SENGOKU_ZAN): Virtuosic D-Hirajoshi Tsugaru Shamisen battle victory pluck!
                float bendMul = 1.0f - 0.045f * v.env3;
                float incS = v.inc1 * bendMul;
                v.phase1 = wrap01(v.phase1 + incS);
                v.phase2 = wrapTwoPi(v.phase2 + v.inc2);
                float sawS = blepSaw(v.phase1, incS);
                float triS = 1.0f - 4.0f * std::fabs(v.phase1 - 0.5f);
                float radS = kTwoPi * v.phase1;
                float stringRaw = sawS * 0.44f + triS * 0.30f +
                                  fastSin(radS * 2.0f) * 0.16f + fastSin(radS * 3.0f) * 0.10f;
                float bachiSlap = (fastSin(v.phase2) * 0.40f + fastNoise(v.noiseState) * 0.44f) * v.env2 * 0.52f;
                float lpC = 0.16f + 0.42f * (0.45f * v.env1 + 0.55f * v.env2);
                v.lpState = flushDenormal(v.lpState + lpC * (stringRaw - v.lpState));
                float shamSig = fastTanh((v.lpState + bachiSlap) * 1.45f) * v.env1 * envScale;
                sampleL = shamSig * v.panL;
                sampleR = shamSig * v.panR;
                break;
            }
            if (v.theme == 8 && v.param < 0.0f) {
                // Theme 8 (SENGOKU_ZAN): Crossed-Katana Steel Clash + Booming Accelerating Taiko Roll!
                float clashL = 0.0f;
                float clashR = 0.0f;
                // Twin colliding tempered-steel katana blade impacts at 0 ms & 30 ms
                const float clashTimes[2] = {0.0f, 0.030f};
                for (int cIdx = 0; cIdx < 2; ++cIdx) {
                    float tC = v.elapsed - clashTimes[cIdx];
                    if (tC >= 0.0f && tC < 0.180f) {
                        float envC = 1.0f / ((1.0f + tC * 18.0f) * (1.0f + tC * 18.0f));
                        float spark = (tC < 0.018f)
                            ? (1.0f - tC / 0.018f) * fastNoise(v.noiseState) * 0.55f
                            : 0.0f;
                        float steel = (fastSin(kTwoPi * 2180.0f * tC) * 0.34f +
                                       fastSin(kTwoPi * 3690.0f * tC) * 0.28f +
                                       fastSin(kTwoPi * 5480.0f * tC) * 0.20f +
                                       fastSin(kTwoPi * 7120.0f * tC) * 0.14f) * envC * 0.72f;
                        clashL += (steel + spark) * ((cIdx == 0) ? 1.15f : 0.85f);
                        clashR += (steel - spark * 0.85f) * ((cIdx == 0) ? 0.85f : 1.15f);
                    }
                }
                // Accelerating 5-hit Shime/O-Daiko roll (55, 115, 170, 220, 265 ms) + seismic 52 Hz O-Daiko slam (310 ms)!
                float rollSum = 0.0f;
                const float hitTimes[5] = {0.055f, 0.115f, 0.170f, 0.220f, 0.265f};
                const float hitBaseHz[5] = {86.0f, 94.0f, 102.0f, 112.0f, 124.0f};
                for (int hIdx = 0; hIdx < 5; ++hIdx) {
                    float tH = v.elapsed - hitTimes[hIdx];
                    if (tH >= 0.0f && tH < 0.090f) {
                        float uH = 1.0f - (tH / 0.090f);
                        float gainH = 0.32f + static_cast<float>(hIdx) * 0.07f;
                        float skin = fastSin(kTwoPi * (hitBaseHz[hIdx] * tH + 38.0f * tH * uH)) * 0.80f +
                                     fastNoise(v.noiseState) * ((tH < 0.010f) ? (1.0f - tH / 0.010f) * 0.35f : 0.0f);
                        rollSum += fastTanh(skin * 1.55f) * uH * uH * gainH;
                    }
                }
                float slam = 0.0f;
                if (v.elapsed >= 0.310f) {
                    float tSlam = v.elapsed - 0.310f;
                    float sAttack = std::min(1.0f, tSlam / 0.004f);
                    float sDen = 1.0f + tSlam * 28.0f;
                    float fSlam = 52.0f + 104.0f / (sDen * sDen);
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSlam * dt);
                    slam = fastTanh(1.80f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                           v.env1 * sAttack * 0.66f;
                }
                sampleL = (clashL + rollSum * 0.96f + slam) * envScale * v.panL;
                sampleR = (clashR + rollSum * 1.04f + slam) * envScale * v.panR;
                break;
            }
            if (v.theme == 8) {
                // Theme 8 (SENGOKU_ZAN): Soaring Breathy Shakuhachi Flute + Wa-Rock Battle Victory Chord!
                float vibDepth = 0.011f * (1.0f - 0.75f * v.env2);
                float scoop = 1.0f - 0.030f * v.env2;
                float pitchMul = scoop * (1.0f + vibDepth * fastSin(kTwoPi * 5.6f * v.elapsed));
                v.phase1 = wrapTwoPi(v.phase1 + v.inc1 * pitchMul);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);

                float fluteCore = (fastSin(v.phase1) * 0.68f +
                                   fastSin(v.phase1 * 2.0f) * (0.22f + 0.12f * v.env2) +
                                   fastSin(v.phase1 * 3.0f) * 0.08f);
                float rawAir = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.28f * (rawAir - v.lpState));
                float chiff = (v.lpState - rawAir * 0.25f) * (0.10f + 0.30f * v.env2);

                float rockL = blepSaw(v.phase2, v.inc2) * 0.26f * v.env3;
                float rockR = blepSaw(v.phase3, v.inc3) * 0.26f * v.env3;
                float swell = std::min(1.0f, v.elapsed / 0.022f);
                float sigL = fastTanh((fluteCore + chiff + rockL) * 1.25f) * v.env1 * swell;
                float sigR = fastTanh((fluteCore - chiff * 0.75f + rockR) * 1.25f) * v.env1 * swell;
                sampleL = sigL * envScale * v.panL;
                sampleR = sigR * envScale * v.panR;
                break;
            }
            if (v.theme == 7 && v.param < 0.0f) {
                // Theme 7 (LUPIN_FUNK): Heavy Bank Vault-Door Lock Slam preamble!
                float fSub = 25.0f + 64.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau055_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float sub = fastTanh(1.90f * fastSin(v.phase1)) * v.env1 * 0.62f;

                float bolt = 0.0f;
                // Deadbolt triple steel clack at 0 ms, 30 ms, 64 ms (continuous elapsed -> zero wrap clicks!)
                const float boltTimes[3] = {0.0f, 0.030f, 0.064f};
                const float boltFreqs[3] = {1840.0f, 2680.0f, 3420.0f};
                for (int b = 0; b < 3; ++b) {
                    float tb = v.elapsed - boltTimes[b];
                    if (tb >= 0.0f && tb < 0.032f) {
                        float ub = 1.0f - (tb / 0.032f);
                        bolt += (fastSin(kTwoPi * boltFreqs[b] * tb) * 0.42f +
                                 fastSin(kTwoPi * (boltFreqs[b] * 0.5f) * tb) * 0.30f +
                                 fastNoise(v.noiseState) * 0.44f) * ub * ub * 0.58f;
                    }
                }
                float vaultRing = (fastSin(kTwoPi * 312.0f * v.elapsed) * 0.24f +
                                   fastSin(kTwoPi * 748.0f * v.elapsed) * 0.16f) * v.env3;
                sampleL = (sub + bolt * 1.08f + vaultRing) * envScale * v.panL;
                sampleR = (sub - bolt * 0.92f + vaultRing) * envScale * v.panR;
                break;
            }
            // Massive brass-like detuned supersaw chord fanfare (with warm big-band horn bite for Theme 7)
            v.phase1 = wrap01(v.phase1 + v.inc1);
            v.phase2 = wrap01(v.phase2 + v.inc2);
            v.phase3 = wrap01(v.phase3 + v.inc3);
            v.phase4 = wrap01(v.phase4 + v.inc4);

            float s1 = blepSaw(v.phase1, v.inc1);
            float s2 = blepSaw(v.phase2, v.inc2);
            float s3 = blepSaw(v.phase3, v.inc3);
            float s4 = blepSaw(v.phase4, v.inc4);

            float rawL = (s1 * 0.34f + s2 * 0.28f + s3 * 0.20f + s4 * 0.18f);
            float rawR = (s4 * 0.34f + s3 * 0.28f + s2 * 0.20f + s1 * 0.18f);

            // Warm brass filter envelope (bright horn attack -> rich sustained brass + octave sparkle)
            float cutoff = (v.theme == 7) ? (0.16f + 0.50f * v.env2) : (0.20f + 0.54f * v.env2);
            v.lpState = flushDenormal(v.lpState + cutoff * (((rawL + rawR) * 0.5f) - v.lpState));
            float side = (rawL - rawR) * 0.5f;
            float chimeTop = fastSin(kTwoPi * v.phase1 * 2.0f) * 0.20f * v.env3;
            float brassL = fastTanh((v.lpState + side * (0.42f + 0.46f * v.env2) + chimeTop) * 1.48f) * v.env1;
            float brassR = fastTanh((v.lpState - side * (0.42f + 0.46f * v.env2) - chimeTop * 0.8f) * 1.48f) * v.env1;

            // Subtle brass attack swell (9-11 ms)
            float hornAttack = std::min(1.0f, v.elapsed / ((v.theme == 7) ? 0.009f : 0.011f));
            sampleL = brassL * envScale * hornAttack * v.panL;
            sampleR = brassR * envScale * hornAttack * v.panR;
            break;
        }

        case MaterialPair::GimmickCrash: {
            if (v.theme == 6) {
                // Theme 6 (HAOU_FIST): Massive iron gauntlet impact sub-boom + twin brass fanfare stab!
                float fSub = 26.0f + 62.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau072_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float sub = fastTanh(1.90f * fastSin(v.phase1)) * v.env1 * 0.58f;

                // Cast-iron gauntlet impact clang burst (0..80 ms)
                float ironBurst = 0.0f;
                if (v.elapsed < 0.080f) {
                    float u = 1.0f - (v.elapsed / 0.080f);
                    float clang = fastSin(kTwoPi * 290.0f * v.elapsed) * 0.42f +
                                  fastSin(kTwoPi * 712.0f * v.elapsed) * 0.28f;
                    ironBurst = (fastNoise(v.noiseState) * 0.55f + clang * 0.55f) * u * u * 0.62f;
                }

                // Twin brass fanfare double-stab:
                // Hit 1 (0.018..0.145s): E4 + B4 + E5 heroic punch
                // Hit 2 (0.145..0.720s): G4 + E5 + B5 blazing arena brass sustain
                float brassL = 0.0f;
                float brassR = 0.0f;
                if (v.elapsed >= 0.018f) {
                    const bool isSecondStab = (v.elapsed >= 0.145f);
                    float f1 = isSecondStab ? 391.995f : 329.628f;  // G4 / E4
                    float f2 = isSecondStab ? 659.255f : 493.883f;  // E5 / B4
                    float f3 = isSecondStab ? 987.767f : 659.255f;  // B5 / E5
                    float i1 = f1 * dt;
                    float i2 = f2 * dt;
                    float i3 = f3 * dt;
                    float i1L = i1 * 0.996f;
                    float i2R = i2 * 1.004f;
                    v.phase2 = wrap01(v.phase2 + i1L);
                    v.phase3 = wrap01(v.phase3 + i2R);
                    v.phase4 = wrap01(v.phase4 + i3);

                    float s1 = blepSaw(v.phase2, i1L);
                    float s2 = blepSaw(v.phase3, i2R);
                    float s3 = blepSaw(v.phase4, i3);
                    float rawMid = s1 * 0.36f + s2 * 0.38f + s3 * 0.26f;
                    float rawSide = (s1 - s2) * 0.28f;

                    // Click-free envelope gate between stab 1 and stab 2
                    float stabGate = 1.0f;
                    if (!isSecondStab) {
                        float t1 = v.elapsed - 0.018f;
                        stabGate = std::min(1.0f, t1 / 0.008f);
                        if (v.elapsed > 0.136f) {
                            stabGate *= clampf((0.145f - v.elapsed) / 0.009f, 0.0f, 1.0f);
                        }
                        stabGate *= 0.85f;
                    } else {
                        float t2 = v.elapsed - 0.145f;
                        stabGate = std::min(1.0f, t2 / 0.008f) * 1.05f;
                    }

                    float lpCoeff = 0.18f + 0.44f * v.env4;
                    v.lpState = flushDenormal(v.lpState + lpCoeff * (rawMid - v.lpState));
                    float bGain = v.env3 * stabGate * 0.48f;
                    brassL = fastTanh((v.lpState + rawSide) * 1.50f) * bGain;
                    brassR = fastTanh((v.lpState - rawSide) * 1.50f) * bGain;
                }

                sampleL = (sub + ironBurst + brassL) * envScale * v.panL;
                sampleR = (sub - ironBurst * 0.82f + brassR) * envScale * v.panR;
            } else if (v.theme == 7) {
                // Theme 7 (LUPIN_FUNK): Vault-door lock slam + triumphant rising big-band brass fanfare arpeggio!
                float fSub = 24.0f + 60.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau068_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float sub = fastTanh(1.90f * fastSin(v.phase1)) * v.env1 * 0.56f;

                // Heavy vault-door deadbolt triple-tumbler lock slam (0..120 ms)
                float vaultL = 0.0f;
                float vaultR = 0.0f;
                const float lockTimes[3] = {0.0f, 0.032f, 0.068f};
                const float lockFreqs[3] = {1620.0f, 2480.0f, 3360.0f};
                for (int k = 0; k < 3; ++k) {
                    float tk = v.elapsed - lockTimes[k];
                    if (tk >= 0.0f && tk < 0.036f) {
                        float uk = 1.0f - (tk / 0.036f);
                        float clack = (fastSin(kTwoPi * lockFreqs[k] * tk) * 0.40f +
                                       fastSin(kTwoPi * (lockFreqs[k] * 0.5f) * tk) * 0.28f +
                                       fastNoise(v.noiseState) * 0.48f) * uk * uk * 0.56f;
                        vaultL += clack * ((k & 1) ? 0.85f : 1.15f);
                        vaultR += clack * ((k & 1) ? 1.15f : 0.85f);
                    }
                }

                // Triumphant 4-stage rising D-Dorian big-band brass fanfare arpeggio (0.115..0.880 s)
                // Stage 0 (0.115..0.215): D5 + A4 + F4
                // Stage 1 (0.215..0.315): F5 + C5 + A4
                // Stage 2 (0.315..0.415): A5 + E5 + C5
                // Stage 3 (0.415..0.880): D6 + B5 + F#5 (glorious big-band D13 brass climax!)
                float brassL = 0.0f;
                float brassR = 0.0f;
                if (v.elapsed >= 0.115f) {
                    int stage = 3;
                    float noteStart = 0.415f;
                    float noteEnd = 0.880f;
                    if (v.elapsed < 0.215f) {
                        stage = 0; noteStart = 0.115f; noteEnd = 0.215f;
                    } else if (v.elapsed < 0.315f) {
                        stage = 1; noteStart = 0.215f; noteEnd = 0.315f;
                    } else if (v.elapsed < 0.415f) {
                        stage = 2; noteStart = 0.315f; noteEnd = 0.415f;
                    }
                    static constexpr float kArpF1[4] = {349.228f, 440.000f, 523.251f, 739.989f};
                    static constexpr float kArpF2[4] = {440.000f, 523.251f, 659.255f, 987.767f};
                    static constexpr float kArpF3[4] = {587.330f, 698.456f, 880.000f, 1174.659f};

                    float i1 = (kArpF1[stage] * 0.9965f) * dt;
                    float i2 = (kArpF2[stage] * 1.0035f) * dt;
                    float i3 = kArpF3[stage] * dt;
                    v.phase2 = wrap01(v.phase2 + i1);
                    v.phase3 = wrap01(v.phase3 + i2);
                    v.phase4 = wrap01(v.phase4 + i3);

                    float s1 = blepSaw(v.phase2, i1);
                    float s2 = blepSaw(v.phase3, i2);
                    float s3 = blepSaw(v.phase4, i3);
                    float rawMid = s1 * 0.32f + s2 * 0.34f + s3 * 0.34f;
                    float rawSide = (s1 - s2) * 0.28f;

                    float noteAge = v.elapsed - noteStart;
                    float noteRem = noteEnd - v.elapsed;
                    float gate = std::min(1.0f, noteAge / 0.007f);
                    if (stage < 3 && noteRem < 0.008f) {
                        gate *= clampf(noteRem / 0.008f, 0.0f, 1.0f);
                    }
                    float stageGain = (stage == 3) ? 1.08f : (0.78f + static_cast<float>(stage) * 0.08f);
                    if (v.subStage != stage + 1) {
                        v.subStage = stage + 1;
                        v.pitchEnv2 = 1.0f;
                    }
                    float noteBloom = v.pitchEnv2;
                    v.pitchEnv2 = flushDenormal(v.pitchEnv2 * dTau065_);
                    float lpCoeff = 0.16f + 0.44f * (0.45f * v.env4 + 0.55f * noteBloom);
                    v.lpState = flushDenormal(v.lpState + lpCoeff * (rawMid - v.lpState));
                    float bGain = v.env3 * gate * stageGain * 0.48f;
                    brassL = fastTanh((v.lpState + rawSide) * 1.52f) * bGain;
                    brassR = fastTanh((v.lpState - rawSide) * 1.52f) * bGain;
                }

                sampleL = (sub + vaultL + brassL) * envScale * v.panL;
                sampleR = (sub + vaultR + brassR) * envScale * v.panR;
            } else if (v.theme == 8) {
                // Theme 8 (SENGOKU_ZAN): Crossed-Katana Steel Clash + Booming Taiko Roll +
                // Triumphant Rising D-Hirajoshi Shamisen & Shakuhachi Battle Victory Flourish!
                float clashL = 0.0f;
                float clashR = 0.0f;
                // 1. Twin crossed-katana forged steel impacts at 0 ms & 28 ms
                const float kTimes[2] = {0.0f, 0.028f};
                for (int cIdx = 0; cIdx < 2; ++cIdx) {
                    float tC = v.elapsed - kTimes[cIdx];
                    if (tC >= 0.0f && tC < 0.175f) {
                        float envC = 1.0f / ((1.0f + tC * 17.0f) * (1.0f + tC * 17.0f));
                        float spark = (tC < 0.018f)
                            ? (1.0f - tC / 0.018f) * fastNoise(v.noiseState) * 0.56f
                            : 0.0f;
                        float steel = (fastSin(kTwoPi * 2180.0f * tC) * 0.34f +
                                       fastSin(kTwoPi * 3690.0f * tC) * 0.28f +
                                       fastSin(kTwoPi * 5480.0f * tC) * 0.20f +
                                       fastSin(kTwoPi * 7120.0f * tC) * 0.14f) * envC * 0.72f;
                        clashL += (steel + spark) * ((cIdx == 0) ? 1.16f : 0.84f);
                        clashR += (steel - spark * 0.85f) * ((cIdx == 0) ? 0.84f : 1.16f);
                    }
                }

                // 2. Booming 5-hit accelerating Taiko roll (55..270 ms) + seismic 52 Hz O-Daiko slam (315 ms)!
                float taikoMix = 0.0f;
                const float rTimes[5] = {0.055f, 0.120f, 0.175f, 0.225f, 0.270f};
                const float rHz[5] = {84.0f, 92.0f, 102.0f, 112.0f, 124.0f};
                for (int rIdx = 0; rIdx < 5; ++rIdx) {
                    float tR = v.elapsed - rTimes[rIdx];
                    if (tR >= 0.0f && tR < 0.085f) {
                        float uR = 1.0f - (tR / 0.085f);
                        float hitG = 0.30f + static_cast<float>(rIdx) * 0.07f;
                        float skin = fastSin(kTwoPi * (rHz[rIdx] * tR + 36.0f * tR * uR)) * 0.80f +
                                     fastNoise(v.noiseState) * ((tR < 0.010f) ? (1.0f - tR / 0.010f) * 0.34f : 0.0f);
                        taikoMix += fastTanh(skin * 1.55f) * uR * uR * hitG;
                    }
                }
                if (v.elapsed >= 0.315f) {
                    float tS = v.elapsed - 0.315f;
                    float sAtk = std::min(1.0f, tS / 0.004f);
                    float sDen = 1.0f + tS * 28.0f;
                    float fSlam = 52.0f + 100.0f / (sDen * sDen);
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSlam * dt);
                    taikoMix += fastTanh(1.76f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                                v.env1 * sAtk * 0.56f;
                }

                // 3. Triumphant Rising D-Hirajoshi Shamisen & Shakuhachi Battle Victory Flourish (315..940 ms)
                //    Stages 0..3 (70 ms each): D5 -> E5 -> F5 -> A5 rapid Tsugaru Shamisen plucks
                //    Stage 4 (595..940 ms): Soaring D6 + A5 Breathy Shakuhachi + Shamisen victory sustain!
                float vicL = 0.0f;
                float vicR = 0.0f;
                if (v.elapsed >= 0.315f) {
                    static constexpr float kVicShamHz[5] = {587.330f, 659.255f, 698.456f, 880.000f, 1174.659f};
                    int vStage = 4;
                    float vNoteStart = 0.595f;
                    float vNoteEnd = 0.940f;
                    if (v.elapsed < 0.385f) {
                        vStage = 0; vNoteStart = 0.315f; vNoteEnd = 0.385f;
                    } else if (v.elapsed < 0.455f) {
                        vStage = 1; vNoteStart = 0.385f; vNoteEnd = 0.455f;
                    } else if (v.elapsed < 0.525f) {
                        vStage = 2; vNoteStart = 0.455f; vNoteEnd = 0.525f;
                    } else if (v.elapsed < 0.595f) {
                        vStage = 3; vNoteStart = 0.525f; vNoteEnd = 0.595f;
                    }
                    float vAge = v.elapsed - vNoteStart;
                    float vRem = vNoteEnd - v.elapsed;
                    float vGate = std::min(1.0f, vAge / 0.005f);
                    if (vStage < 4 && vRem < 0.007f) {
                        vGate *= clampf(vRem / 0.007f, 0.0f, 1.0f);
                    }

                    // Tsugaru Shamisen pluck on every ascending stage
                    float incSham = kVicShamHz[vStage] * dt;
                    v.phase2 = wrap01(v.phase2 + incSham);
                    float sawSham = blepSaw(v.phase2, incSham);
                    float triSham = 1.0f - 4.0f * std::fabs(v.phase2 - 0.5f);
                    float shamEnv = 1.0f / (1.0f + vAge * 10.5f);
                    float bachi = (vAge < 0.009f)
                        ? (1.0f - vAge / 0.009f) * (fastNoise(v.noiseState) * 0.42f + fastSin(kTwoPi * 680.0f * vAge) * 0.38f)
                        : 0.0f;
                    float shamSig = fastTanh((sawSham * 0.46f + triSham * 0.32f +
                                              fastSin(kTwoPi * v.phase2 * 2.0f) * 0.16f + bachi) * 1.45f) *
                                    shamEnv * vGate * v.env3 * 0.46f;
                    float sPan = (vStage & 1) ? 0.62f : 0.38f;
                    vicL += shamSig * (1.0f - sPan) * 1.4f;
                    vicR += shamSig * sPan * 1.4f;

                    // Stage 4: Soaring Breathy Shakuhachi D6 + A5 climax victory cry!
                    if (vStage == 4) {
                        float fAtk = std::min(1.0f, vAge / 0.022f);
                        float vib = 1.0f + 0.011f * fastSin(kTwoPi * 5.8f * vAge);
                        float scoop = 1.0f - 0.028f / (1.0f + vAge * 36.0f);
                        v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (1174.659f * scoop * vib) * dt);
                        v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * (880.000f * vib) * dt);
                        float rawBreath = fastNoise(v.noiseState);
                        v.lpState = flushDenormal(v.lpState + 0.28f * (rawBreath - v.lpState));
                        float chiff = (v.lpState - rawBreath * 0.25f) * (0.12f + 0.28f / (1.0f + vAge * 24.0f));
                        float fluteD6 = fastSin(v.phase3) * 0.66f + fastSin(v.phase3 * 2.0f) * 0.24f +
                                        fastSin(v.phase3 * 3.0f) * 0.08f;
                        float fluteA5 = fastSin(v.phase4) * 0.42f + fastSin(v.phase4 * 2.0f) * 0.14f;
                        float fluteGain = v.env3 * fAtk * 0.50f;
                        vicL += fastTanh((fluteD6 + fluteA5 * 0.85f + chiff) * 1.25f) * fluteGain;
                        vicR += fastTanh((fluteD6 + fluteA5 * 0.65f - chiff * 0.75f) * 1.25f) * fluteGain;
                    }
                }

                sampleL = (clashL + taikoMix + vicL) * envScale * v.panL;
                sampleR = (clashR + taikoMix + vicR) * envScale * v.panR;
            } else if (v.theme == 9) {
                // Theme 9 (STELLAR_ANGEL): Cathedral tubular bell peal + radiant rising 9-note harp glissando +
                // majestic full-stop E-major Pipe Organ & Angelic Choir Hallelujah fanfare! (zero std::exp!)
                float subAtk = std::min(1.0f, v.elapsed / 0.035f);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * 41.203f * dt);  // E1 cathedral pedal
                float sub = fastTanh(1.48f * (fastSin(v.phase1) * 0.80f + fastSin(v.phase1 * 2.0f) * 0.26f)) *
                            v.env1 * subAtk * 0.42f;

                // 1. Cathedral Tubular Bell Peal (0, 75, 150 ms: B5 -> G#5 -> E6)
                float pealL = 0.0f;
                float pealR = 0.0f;
                const float gPealT[3] = {0.0f, 0.075f, 0.150f};
                const float gPealF[3] = {987.767f, 830.609f, 1318.510f};
                const float gPealPan[3] = {0.30f, 0.70f, 0.50f};
                for (int bIdx = 0; bIdx < 3; ++bIdx) {
                    float tB = v.elapsed - gPealT[bIdx];
                    if (tB >= 0.0f && tB < 0.520f) {
                        float bAtk = std::min(1.0f, tB / 0.003f);
                        float bDec = 1.0f / (1.0f + tB * 5.8f);
                        float bBr = 1.0f / (1.0f + tB * 24.0f);
                        float fB = gPealF[bIdx];
                        float bell = (fastSin(kTwoPi * (fB * 0.5f) * tB) * 0.24f +
                                      fastSin(kTwoPi * fB * tB) * 0.44f +
                                      fastSin(kTwoPi * (fB * 1.5f) * tB) * 0.22f +
                                      fastSin(kTwoPi * (fB * 2.0f) * tB) * (0.18f * bBr)) * bAtk * bDec * 0.42f;
                        pealL += bell * (1.0f - gPealPan[bIdx]) * 1.40f;
                        pealR += bell * gPealPan[bIdx] * 1.40f;
                    }
                }

                // 2. Radiant Rising 9-Note Golden Harp Glissando (80..320 ms, sweeping L -> R)
                float harpL = 0.0f;
                float harpR = 0.0f;
                for (int hIdx = 0; hIdx < 9; ++hIdx) {
                    float tH = v.elapsed - (0.080f + static_cast<float>(hIdx) * 0.030f);
                    if (tH >= 0.0f && tH < 0.400f) {
                        float hAtk = std::min(1.0f, tH / 0.0025f);
                        float hDec = 1.0f / (1.0f + tH * 9.0f);
                        float hBr = 1.0f / (1.0f + tH * 30.0f);
                        float fH = kStellarHarpGliss9Hz[hIdx];
                        float hSig = (fastSin(kTwoPi * fH * tH) * 0.64f +
                                      fastSin(kTwoPi * (fH * 2.0f) * tH) * (0.24f + 0.14f * hBr) +
                                      fastSin(kTwoPi * (fH * 3.0f) * tH) * (0.14f * hBr)) *
                                     hAtk * hDec * hDec * 0.30f;
                        float hPan = 0.16f + (static_cast<float>(hIdx) / 8.0f) * 0.68f;
                        harpL += hSig * (1.0f - hPan) * 1.40f;
                        harpR += hSig * hPan * 1.40f;
                    }
                }

                // 3. Majestic Full-Stop E-Major Pipe Organ & Angelic Choir Hallelujah Fanfare (340..960 ms)
                //    Two-stage triumphant cadence: B11/Aadd9 (340..480 ms) -> Radiant Emaj9 (480..960 ms)!
                float orgChoirL = 0.0f;
                float orgChoirR = 0.0f;
                if (v.elapsed >= 0.340f) {
                    const bool isResolve = (v.elapsed >= 0.480f);
                    float tOrg = v.elapsed - (isResolve ? 0.480f : 0.340f);
                    float oGate = std::min(1.0f, tOrg / 0.016f);
                    if (!isResolve && v.elapsed > 0.468f) {
                        oGate *= clampf((0.480f - v.elapsed) / 0.012f, 0.0f, 1.0f);
                    }
                    // Base 16' frequencies (exact integer multiples for 16'+8'+4'+2' stops -> zero wrap clicks!)
                    float fBase1 = isResolve ? 164.814f : 146.832f;  // E3 (16' of E4) vs lead-in
                    float fBase2 = isResolve ? 207.652f : 184.997f;  // G#3 (16' of G#4) vs F#3
                    float fBase3 = isResolve ? 246.942f : 220.000f;  // B3 (16' of B4) vs A3
                    v.phase2 = wrap01(v.phase2 + fBase1 * dt);
                    v.phase3 = wrap01(v.phase3 + (fBase2 * 0.9985f) * dt);
                    v.phase4 = wrap01(v.phase4 + (fBase3 * 1.0015f) * dt);

                    auto organStop = [](float p01) {
                        float r = kTwoPi * p01;
                        return fastSin(r) * 0.24f + fastSin(r * 2.0f) * 0.38f +
                               fastSin(r * 4.0f) * 0.24f + fastSin(r * 8.0f) * 0.12f;
                    };
                    float o1 = organStop(v.phase2);
                    float o2 = organStop(v.phase3);
                    float o3 = organStop(v.phase4);
                    // Angelic stereo choir halo floating above the organ chord
                    float choirL = (fastSin(kTwoPi * v.phase2 * 4.0f) * 0.22f +
                                    fastSin(kTwoPi * v.phase3 * 4.0f + 0.4f) * 0.20f) * 0.48f;
                    float choirR = (fastSin(kTwoPi * v.phase2 * 4.0f + 0.3f) * 0.22f +
                                    fastSin(kTwoPi * v.phase4 * 4.0f - 0.4f) * 0.20f) * 0.48f;

                    float rawAir = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.24f * (rawAir - v.lpState));
                    float chiff = (rawAir - v.lpState) * (0.14f / (1.0f + tOrg * 28.0f));
                    float fanGain = v.env3 * oGate * (isResolve ? 0.56f : 0.44f);
                    orgChoirL = fastTanh((o1 * 0.42f + o2 * 0.36f + o3 * 0.24f + choirL + chiff) * 1.28f) * fanGain;
                    orgChoirR = fastTanh((o1 * 0.42f + o2 * 0.24f + o3 * 0.36f + choirR - chiff * 0.8f) * 1.28f) * fanGain;
                }

                sampleL = (sub + pealL * v.env2 + harpL + orgChoirL) * envScale * v.panL;
                sampleR = (sub + pealR * v.env2 + harpR + orgChoirR) * envScale * v.panR;
            } else if (v.theme == 10) {
                // Theme 10 (RAIJIN_GOD): Massive twin-channel rolling thunderclap + rapid electric lightning arpeggio +
                // triumphant D-minor -> F-major Zeus Brass-Synth Stadium Fanfare! (zero std::exp, zero wrap clicks!)
                float fTh = 28.0f + 66.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau068_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fTh * dt);
                float sub = fastTanh(1.88f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                            v.env1 * 0.50f;

                // 1. Massive twin-channel rolling thunderclap (0..260 ms)
                float nTh = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.15f * (nTh - v.lpState));
                float thL = 0.0f;
                float thR = 0.0f;
                const float gCrackT[3] = {0.0f, 0.040f, 0.088f};
                const float gCrackPan[3] = {0.24f, 0.76f, 0.46f};
                for (int cIdx = 0; cIdx < 3; ++cIdx) {
                    float tC = v.elapsed - gCrackT[cIdx];
                    if (tC >= 0.0f && tC < 0.250f) {
                        float cAtk = std::min(1.0f, tC / 0.004f);
                        float cDec = 1.0f / (1.0f + tC * 14.0f);
                        float rumble = fastTanh(v.lpState * 2.05f) * 0.54f;
                        float spark = fastSin(kTwoPi * (1520.0f + 480.0f * static_cast<float>(cIdx)) * tC) *
                                      (0.24f / (1.0f + tC * 40.0f));
                        float sig = (rumble + spark) * cAtk * cDec * 0.62f;
                        thL += sig * (1.0f - gCrackPan[cIdx]) * 1.42f;
                        thR += sig * gCrackPan[cIdx] * 1.42f;
                    }
                }

                // 2. Rapid 7-note ascending electric lightning arpeggio (90..360 ms, D5 -> A6 sweeping L -> R!)
                float arpBoltL = 0.0f;
                float arpBoltR = 0.0f;
                for (int bIdx = 0; bIdx < 7; ++bIdx) {
                    float tB = v.elapsed - (0.090f + static_cast<float>(bIdx) * 0.036f);
                    if (tB >= 0.0f && tB < 0.260f) {
                        float bAtk = std::min(1.0f, tB / 0.0025f);
                        float bDec = 1.0f / (1.0f + tB * 12.0f);
                        float bFm = (1.50f / (1.0f + tB * 28.0f)) * fastSin(kTwoPi * (kRaijinLightningArp7Hz[bIdx] * 2.0f) * tB);
                        float fB = kRaijinLightningArp7Hz[bIdx];
                        float bSig = fastTanh((fastSin(kTwoPi * fB * tB + bFm) * 0.66f +
                                               fastSin(kTwoPi * (fB * 3.0f) * tB) * 0.16f) * 1.35f) *
                                     bAtk * bDec * bDec * 0.36f;
                        float bPan = 0.16f + (static_cast<float>(bIdx) / 6.0f) * 0.68f;
                        arpBoltL += bSig * (1.0f - bPan) * 1.40f;
                        arpBoltR += bSig * bPan * 1.40f;
                    }
                }

                // 3. Triumphant D-minor -> F-major Zeus Brass-Synth Stadium Fanfare (350..960 ms)
                //    Stage 0 (350..490 ms): D-minor (D4, F4, A4) -> Stage 1 (490..960 ms): F-Major (F4, A4, C5)!
                float zeusL = 0.0f;
                float zeusR = 0.0f;
                if (v.elapsed >= 0.350f) {
                    const bool isFMajor = (v.elapsed >= 0.490f);
                    float tZ = v.elapsed - (isFMajor ? 0.490f : 0.350f);
                    float zGate = std::min(1.0f, tZ / 0.012f);
                    if (!isFMajor && v.elapsed > 0.478f) {
                        zGate *= clampf((0.490f - v.elapsed) / 0.012f, 0.0f, 1.0f);
                    }
                    float fZ1 = isFMajor ? 349.228f : 293.665f;  // F4 / D4
                    float fZ2 = isFMajor ? 440.000f : 349.228f;  // A4 / F4
                    float fZ3 = isFMajor ? 523.251f : 440.000f;  // C5 / A4
                    float iZ1 = (fZ1 * 0.9960f) * dt;
                    float iZ2 = (fZ2 * 1.0040f) * dt;
                    float iZ3 = fZ3 * dt;
                    v.phase2 = wrap01(v.phase2 + iZ1);
                    v.phase3 = wrap01(v.phase3 + iZ2);
                    v.phase4 = wrap01(v.phase4 + iZ3);

                    float zs1 = blepSaw(v.phase2, iZ1);
                    float zs2 = blepSaw(v.phase3, iZ2);
                    float zs3 = blepSaw(v.phase4, iZ3);
                    float zShimmer = fastSin(kTwoPi * v.phase4 * 2.0f) * (0.20f / (1.0f + tZ * 8.0f));
                    float zMid = zs1 * 0.36f + zs2 * 0.34f + zs3 * 0.30f;
                    float zSide = (zs1 - zs2) * 0.30f + zShimmer;
                    float zGain = v.env3 * zGate * (isFMajor ? 0.56f : 0.44f);
                    zeusL = fastTanh((zMid + zSide) * 1.48f) * zGain;
                    zeusR = fastTanh((zMid - zSide) * 1.48f) * zGain;
                }

                sampleL = (sub + thL * v.env2 + arpBoltL + zeusL) * envScale * v.panL;
                sampleR = (sub + thR * v.env2 + arpBoltR + zeusR) * envScale * v.panR;
            } else if (v.theme == 11) {
                // Theme 11 (DRAGON_PHOENIX): Massive imperial temple gong + soaring pentatonic Koto/Erhu sweep +
                // triumphant E-minor -> G-major Millennium Symphony Fanfare! (zero std::exp, zero wrap clicks!)
                // 1. Massive Imperial Temple Gong + Dragon sub-roar shockwave (0..380 ms)
                float fDrg = 30.0f + 70.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau068_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrg * dt);
                float gAtk = std::min(1.0f, v.elapsed / 0.005f);
                float sub = fastTanh(1.82f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                            v.env1 * gAtk * 0.50f;

                float tG = v.elapsed;
                float gBr = 1.0f / (1.0f + tG * 8.0f);
                float gWave = 0.74f + 0.26f * fastSin(kTwoPi * 3.2f * tG);
                float gStrike = (tG < 0.026f) ? (1.0f - tG / 0.026f) * fastNoise(v.noiseState) * 0.28f : 0.0f;
                float gCore = fastSin(kTwoPi * 82.407f * tG) * 0.34f +
                              fastSin(kTwoPi * 123.471f * tG) * 0.24f +
                              fastSin(kTwoPi * 191.40f * tG) * 0.20f;
                float gShim = fastSin(kTwoPi * 318.20f * tG) * (0.20f * gBr) +
                              fastSin(kTwoPi * 496.50f * tG) * (0.16f * gBr) +
                              fastSin(kTwoPi * 744.00f * tG) * (0.11f * gBr);
                float gongL = fastTanh((gCore + gShim * 1.15f + gStrike) * 1.36f) * v.env2 * gAtk * gWave * 0.44f;
                float gongR = fastTanh((gCore - gShim * 0.92f + gStrike * 0.85f) * 1.36f) * v.env2 * gAtk * gWave * 0.44f;

                // 2. Soaring 7-note E-minor pentatonic Koto/Guzheng & Erhu upward sweep (75..345 ms, E5 -> G6 L -> R!)
                float sweepL = 0.0f;
                float sweepR = 0.0f;
                for (int kIdx = 0; kIdx < 7; ++kIdx) {
                    float tK = v.elapsed - (0.075f + static_cast<float>(kIdx) * 0.036f);
                    if (tK >= 0.0f && tK < 0.280f) {
                        float kAtk = std::min(1.0f, tK / 0.0025f);
                        float kDec = 1.0f / (1.0f + tK * 11.0f);
                        float kBr = 1.0f / (1.0f + tK * 28.0f);
                        float fK = kDragonKotoSweep7Hz[kIdx];
                        float kSig = fastTanh((fastSin(kTwoPi * fK * tK) * 0.58f +
                                               fastSin(kTwoPi * (fK * 2.0f) * tK) * (0.24f + 0.16f * kBr) +
                                               fastSin(kTwoPi * (fK * 3.0f) * tK) * (0.16f * kBr)) * 1.30f) *
                                     kAtk * kDec * kDec * 0.36f;
                        float kPan = 0.16f + (static_cast<float>(kIdx) / 6.0f) * 0.68f;
                        sweepL += kSig * (1.0f - kPan) * 1.40f;
                        sweepR += kSig * kPan * 1.40f;
                    }
                }

                // 3. Triumphant E-minor -> G-major Millennium Symphony Fanfare (340..960 ms)
                //    Stage 0 (340..480 ms): E-minor (E4, G4, B4) -> Stage 1 (480..960 ms): G-Major (G4, B4, D5)!
                float symL = 0.0f;
                float symR = 0.0f;
                if (v.elapsed >= 0.340f) {
                    const bool isGMajor = (v.elapsed >= 0.480f);
                    float tS = v.elapsed - (isGMajor ? 0.480f : 0.340f);
                    float sGate = std::min(1.0f, tS / 0.012f);
                    if (!isGMajor && v.elapsed > 0.468f) {
                        sGate *= clampf((0.480f - v.elapsed) / 0.012f, 0.0f, 1.0f);
                    }
                    float fS1 = isGMajor ? 391.995f : 329.628f;  // G4 / E4
                    float fS2 = isGMajor ? 493.883f : 391.995f;  // B4 / G4
                    float fS3 = isGMajor ? 587.330f : 493.883f;  // D5 / B4
                    float iS1 = (fS1 * 0.9962f) * dt;
                    float iS2 = (fS2 * 1.0038f) * dt;
                    float iS3 = fS3 * dt;
                    v.phase2 = wrap01(v.phase2 + iS1);
                    v.phase3 = wrap01(v.phase3 + iS2);
                    v.phase4 = wrap01(v.phase4 + iS3);

                    float ss1 = blepSaw(v.phase2, iS1);
                    float ss2 = blepSaw(v.phase3, iS2);
                    float ss3 = blepSaw(v.phase4, iS3);
                    float erhuHalo = fastSin(kTwoPi * v.phase4 * 2.0f) * (0.22f / (1.0f + tS * 6.5f));
                    float sMid = ss1 * 0.36f + ss2 * 0.34f + ss3 * 0.30f;
                    float sSide = (ss1 - ss2) * 0.30f + erhuHalo;
                    float sGain = v.env3 * sGate * (isGMajor ? 0.56f : 0.44f);
                    symL = fastTanh((sMid + sSide) * 1.46f) * sGain;
                    symR = fastTanh((sMid - sSide) * 1.46f) * sGain;
                }

                sampleL = (sub + gongL + sweepL + symL) * envScale * v.panL;
                sampleR = (sub + gongR + sweepR + symR) * envScale * v.panR;
            } else if (v.theme == 12) {
                // Theme 12 (VALKYRIE_TRANCE): Valkyrie Afterburner Thruster Crash + 7-note ascending plasma laser-arp +
                // euphoric F#m -> A-Major supersaw trance drop chord! (zero std::exp, zero wrap clicks!)
                // 1. Seismic twin-thruster afterburner sub-ignition + titanium wing-lock clang (0..260 ms)
                float fThr = 30.0f + 78.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fThr * dt);
                float tAtk = std::min(1.0f, v.elapsed / 0.004f);
                float sub = fastTanh(1.86f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                            v.env1 * tAtk * 0.50f;

                float nIon = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.22f * (nIon - v.lpState));
                float thrL = 0.0f;
                float thrR = 0.0f;
                const float lockT[2] = {0.0f, 0.026f};
                for (int k = 0; k < 2; ++k) {
                    float tK = v.elapsed - lockT[k];
                    if (tK >= 0.0f && tK < 0.220f) {
                        float kAtk = std::min(1.0f, tK / 0.003f);
                        float kDec = 1.0f / (1.0f + tK * 14.0f);
                        float ion = fastTanh((nIon - v.lpState * 0.45f) * 1.65f) * 0.46f;
                        float wingClang = (fastSin(kTwoPi * (1480.0f + 420.0f * static_cast<float>(k)) * tK) * 0.34f +
                                           fastSin(kTwoPi * (2960.0f + 560.0f * static_cast<float>(k)) * tK) * 0.20f) *
                                          (1.0f / (1.0f + tK * 26.0f));
                        float sig = (ion + wingClang) * kAtk * kDec * 0.62f;
                        thrL += sig * ((k == 0) ? 1.16f : 0.84f);
                        thrR += sig * ((k == 0) ? 0.84f : 1.16f);
                    }
                }

                // 2. Rapid 7-note ascending plasma-wing laser arpeggio (75..315 ms, F#5 -> A6 sweeping L -> R!)
                float laserL = 0.0f;
                float laserR = 0.0f;
                for (int aIdx = 0; aIdx < 7; ++aIdx) {
                    float tA = v.elapsed - (0.075f + static_cast<float>(aIdx) * 0.036f);
                    if (tA >= 0.0f && tA < 0.260f) {
                        float aAtk = std::min(1.0f, tA / 0.0025f);
                        float aDec = 1.0f / (1.0f + tA * 11.5f);
                        float aBr = 1.0f / (1.0f + tA * 28.0f);
                        float fA = kValkyriePlasmaArp7Hz[aIdx];
                        float aFm = (1.55f * aBr) * fastSin(kTwoPi * (fA * 2.0f) * tA);
                        float aSig = fastTanh((fastSin(kTwoPi * fA * tA + aFm) * 0.62f +
                                               fastSin(kTwoPi * (fA * 2.0f) * tA) * (0.24f * aBr) +
                                               fastSin(kTwoPi * (fA * 3.0f) * tA) * (0.14f * aBr)) * 1.34f) *
                                     aAtk * aDec * aDec * 0.36f;
                        float aPan = 0.16f + (static_cast<float>(aIdx) / 6.0f) * 0.68f;
                        laserL += aSig * (1.0f - aPan) * 1.40f;
                        laserR += aSig * aPan * 1.40f;
                    }
                }

                // 3. Euphoric F#m -> A-Major supersaw trance drop chord (340..960 ms)
                //    Stage 0 (340..475 ms): F#m (F#4, A4, C#5) -> Stage 1 (475..960 ms): A-Major (A4, C#5, E5)!
                float dropL = 0.0f;
                float dropR = 0.0f;
                if (v.elapsed >= 0.340f) {
                    const bool isAMajor = (v.elapsed >= 0.475f);
                    float tD = v.elapsed - (isAMajor ? 0.475f : 0.340f);
                    float dGate = std::min(1.0f, tD / 0.011f);
                    if (!isAMajor && v.elapsed > 0.464f) {
                        dGate *= clampf((0.475f - v.elapsed) / 0.011f, 0.0f, 1.0f);
                    }
                    float fD1 = isAMajor ? 440.000f : 369.994f;  // A4 / F#4
                    float fD2 = isAMajor ? 554.365f : 440.000f;  // C#5 / A4
                    float fD3 = isAMajor ? 659.255f : 554.365f;  // E5 / C#5
                    float iD1 = (fD1 * 0.9955f) * dt;
                    float iD2 = (fD2 * 1.0045f) * dt;
                    float iD3 = fD3 * dt;
                    v.phase2 = wrap01(v.phase2 + iD1);
                    v.phase3 = wrap01(v.phase3 + iD2);
                    v.phase4 = wrap01(v.phase4 + iD3);

                    float ds1 = blepSaw(v.phase2, iD1);
                    float ds2 = blepSaw(v.phase3, iD2);
                    float ds3 = blepSaw(v.phase4, iD3);
                    float octSheen = fastSin(kTwoPi * v.phase4 * 2.0f) * (0.22f / (1.0f + tD * 6.5f));
                    float dMid = ds1 * 0.36f + ds2 * 0.34f + ds3 * 0.30f;
                    float dSide = (ds1 - ds2) * 0.34f + octSheen;
                    float dGain = v.env3 * dGate * (isAMajor ? 0.56f : 0.44f);
                    dropL = fastTanh((dMid + dSide) * 1.48f) * dGain;
                    dropR = fastTanh((dMid - dSide) * 1.48f) * dGain;
                }

                sampleL = (sub + thrL * v.env2 + laserL + dropL) * envScale * v.panL;
                sampleR = (sub + thrR * v.env2 + laserR + dropR) * envScale * v.panR;
            } else if (v.theme == 13) {
                // Theme 13 (PHARAOH_SWING): Massive Pyramid Vault Slam + Darbuka Doum-Tek Roll +
                // 7-note ascending D Hijaz Oud Glissando + Eb -> D Big-Band Brass Horn Fanfare Drop! (zero std::exp!)
                // 1. Seismic limestone pyramid vault slam + golden temple gong strike (0..260 ms)
                float fVault = 32.0f + 72.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fVault * dt);
                float vAtk = std::min(1.0f, v.elapsed / 0.004f);
                float sub = fastTanh(1.86f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                            v.env1 * vAtk * 0.50f;

                float nStone = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.20f * (nStone - v.lpState));
                float vaultL = 0.0f;
                float vaultR = 0.0f;
                static constexpr float kSlamT[3] = {0.0f, 0.045f, 0.082f};
                static constexpr float kSlamHz[3] = {146.832f, 475.0f, 540.0f};
                for (int k = 0; k < 3; ++k) {
                    float tK = v.elapsed - kSlamT[k];
                    if (tK >= 0.0f && tK < 0.220f) {
                        float kAtk = std::min(1.0f, tK / 0.003f);
                        float kDec = 1.0f / (1.0f + tK * ((k == 0) ? 10.0f : 26.0f));
                        float stoneDust = fastTanh(v.lpState * 1.50f) * ((k == 0) ? 0.42f : 0.24f);
                        float gongDarb = (fastSin(kTwoPi * kSlamHz[k] * tK) * 0.40f +
                                          fastSin(kTwoPi * (kSlamHz[k] * 2.0f) * tK) * 0.22f) *
                                         (1.0f / (1.0f + tK * 22.0f));
                        float sig = (stoneDust + gongDarb) * kAtk * kDec * 0.62f;
                        vaultL += sig * ((k & 1) ? 0.84f : 1.16f);
                        vaultR += sig * ((k & 1) ? 1.16f : 0.84f);
                    }
                }

                // 2. Rapid 7-note ascending D Hijaz Oud Glissando (85..310 ms, D5 -> D6 sweeping L -> R!)
                float oudL = 0.0f;
                float oudR = 0.0f;
                for (int aIdx = 0; aIdx < 7; ++aIdx) {
                    float tA = v.elapsed - (0.085f + static_cast<float>(aIdx) * 0.036f);
                    if (tA >= 0.0f && tA < 0.260f) {
                        float aAtk = std::min(1.0f, tA / 0.0022f);
                        float aDec = 1.0f / (1.0f + tA * 11.0f);
                        float aBr = 1.0f / (1.0f + tA * 28.0f);
                        float fA = kPharaohOudGliss7Hz[aIdx];
                        float aPair = (fastSin(kTwoPi * (fA * 0.9982f) * tA) + fastSin(kTwoPi * (fA * 1.0018f) * tA)) * 0.32f;
                        float aHarm = fastSin(kTwoPi * (fA * 2.0f) * tA) * (0.24f * aBr + 0.08f) +
                                      fastSin(kTwoPi * (fA * 3.0f) * tA) * (0.14f * aBr);
                        float aSig = fastTanh((aPair + aHarm) * 1.32f) * aAtk * aDec * aDec * 0.38f;
                        float aPan = 0.16f + (static_cast<float>(aIdx) / 6.0f) * 0.68f;
                        oudL += aSig * (1.0f - aPan) * 1.40f;
                        oudR += aSig * aPan * 1.40f;
                    }
                }

                // 3. Triumphant Eb -> D Hijaz Big-Band Brass Fanfare Drop (325..960 ms)
                //    Stage 0 (325..460 ms): EbMaj7 (Eb4, G4, Bb4) -> Stage 1 (460..960 ms): Radiant D Hijaz (D4, F#4, A4)!
                float hornL = 0.0f;
                float hornR = 0.0f;
                if (v.elapsed >= 0.325f) {
                    const bool isDResolve = (v.elapsed >= 0.460f);
                    float tH = v.elapsed - (isDResolve ? 0.460f : 0.325f);
                    float hGate = std::min(1.0f, tH / 0.011f);
                    if (!isDResolve && v.elapsed > 0.449f) {
                        hGate *= clampf((0.460f - v.elapsed) / 0.011f, 0.0f, 1.0f);
                    }
                    float fH1 = isDResolve ? 293.665f : 311.127f;  // D4 / Eb4
                    float fH2 = isDResolve ? 369.994f : 391.995f;  // F#4 / G4
                    float fH3 = isDResolve ? 440.000f : 466.164f;  // A4 / Bb4
                    float iH1 = (fH1 * 0.9958f) * dt;
                    float iH2 = (fH2 * 1.0042f) * dt;
                    float iH3 = fH3 * dt;
                    v.phase2 = wrap01(v.phase2 + iH1);
                    v.phase3 = wrap01(v.phase3 + iH2);
                    v.phase4 = wrap01(v.phase4 + iH3);

                    float hs1 = blepSaw(v.phase2, iH1);
                    float hs2 = blepSaw(v.phase3, iH2);
                    float hs3 = blepSaw(v.phase4, iH3);
                    float goldHalo = fastSin(kTwoPi * v.phase4 * 2.0f) * (0.20f / (1.0f + tH * 6.5f));
                    float hMid = hs1 * 0.36f + hs2 * 0.34f + hs3 * 0.30f;
                    float hSide = (hs1 - hs2) * 0.32f + goldHalo;
                    float hGain = v.env3 * hGate * (isDResolve ? 0.56f : 0.44f);
                    hornL = fastTanh((hMid + hSide) * 1.48f) * hGain;
                    hornR = fastTanh((hMid - hSide) * 1.48f) * hGain;
                }

                sampleL = (sub + vaultL * v.env2 + oudL + hornL) * envScale * v.panL;
                sampleR = (sub + vaultR * v.env2 + oudR + hornR) * envScale * v.panR;
            } else if (v.theme == 14) {
                // Theme 14 (PRISM_AURORA): Crystal Prism Starburst Crash + 6-note prism bell cascade + A-Major Euro-Dance Drop!
                float fSub = 32.0f + 78.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float pAtk = std::min(1.0f, v.elapsed / 0.004f);
                float sub = fastTanh(1.92f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                            v.env1 * pAtk * 0.54f;

                float bellL = 0.0f;
                float bellR = 0.0f;
                for (int bIdx = 0; bIdx < 6; ++bIdx) {
                    float tB = v.elapsed - (0.040f + static_cast<float>(bIdx) * 0.036f);
                    if (tB >= 0.0f && tB < 0.280f) {
                        float bAtk = std::min(1.0f, tB / 0.002f);
                        float bDec = 1.0f / (1.0f + tB * 10.5f);
                        float fB = kPrismBellChime6Hz[bIdx];
                        float bSig = (fastSin(kTwoPi * fB * tB) * 0.60f +
                                      fastSin(kTwoPi * (fB * 2.0f) * tB) * 0.26f) * bAtk * bDec * bDec * 0.38f;
                        float bPan = 0.16f + (static_cast<float>(bIdx) / 5.0f) * 0.68f;
                        bellL += bSig * (1.0f - bPan) * 1.40f;
                        bellR += bSig * bPan * 1.40f;
                    }
                }

                float dropL = 0.0f;
                float dropR = 0.0f;
                if (v.elapsed >= 0.280f) {
                    const bool isAMaj = (v.elapsed >= 0.420f);
                    float tD = v.elapsed - (isAMaj ? 0.420f : 0.280f);
                    float gate = std::min(1.0f, tD / 0.010f);
                    if (!isAMaj && v.elapsed > 0.409f) {
                        gate *= clampf((0.420f - v.elapsed) / 0.011f, 0.0f, 1.0f);
                    }
                    float f1 = isAMaj ? 440.000f : 369.994f;
                    float f2 = isAMaj ? 554.365f : 440.000f;
                    float f3 = isAMaj ? 659.255f : 554.365f;
                    float i1 = (f1 * 0.9955f) * dt;
                    float i2 = (f2 * 1.0045f) * dt;
                    float i3 = f3 * dt;
                    v.phase2 = wrap01(v.phase2 + i1);
                    v.phase3 = wrap01(v.phase3 + i2);
                    v.phase4 = wrap01(v.phase4 + i3);
                    float s1 = blepSaw(v.phase2, i1);
                    float s2 = blepSaw(v.phase3, i2);
                    float s3 = blepSaw(v.phase4, i3);
                    float mid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                    float side = (s1 - s2) * 0.32f;
                    float gain = v.env3 * gate * (isAMaj ? 0.56f : 0.44f);
                    dropL = fastTanh((mid + side) * 1.48f) * gain;
                    dropR = fastTanh((mid - side) * 1.48f) * gain;
                }
                sampleL = (sub + bellL * v.env2 + dropL) * envScale * v.panL;
                sampleR = (sub + bellR * v.env2 + dropR) * envScale * v.panR;
            } else if (v.theme == 15) {
                // Theme 15 (ABYSSAL_TIDE): Deep-Sea Trench Shockwave + 6-note sonar chime cascade + E-Major Melodic DnB Drop!
                float fSub = 30.0f + 76.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float aAtk = std::min(1.0f, v.elapsed / 0.004f);
                float sub = fastTanh(1.92f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                            v.env1 * aAtk * 0.56f;

                float sonarL = 0.0f;
                float sonarR = 0.0f;
                for (int sIdx = 0; sIdx < 6; ++sIdx) {
                    float tS = v.elapsed - (0.045f + static_cast<float>(sIdx) * 0.038f);
                    if (tS >= 0.0f && tS < 0.290f) {
                        float sAtk = std::min(1.0f, tS / 0.0022f);
                        float sDec = 1.0f / (1.0f + tS * 10.0f);
                        float fS = kAbyssalSonar6Hz[sIdx];
                        float sSig = (fastSin(kTwoPi * fS * tS) * 0.62f +
                                      fastSin(kTwoPi * (fS * 2.0f) * tS) * 0.24f) * sAtk * sDec * sDec * 0.38f;
                        float sPan = 0.16f + (static_cast<float>(sIdx) / 5.0f) * 0.68f;
                        sonarL += sSig * (1.0f - sPan) * 1.40f;
                        sonarR += sSig * sPan * 1.40f;
                    }
                }

                float dropL = 0.0f;
                float dropR = 0.0f;
                if (v.elapsed >= 0.300f) {
                    const bool isEMaj = (v.elapsed >= 0.440f);
                    float tD = v.elapsed - (isEMaj ? 0.440f : 0.300f);
                    float gate = std::min(1.0f, tD / 0.011f);
                    if (!isEMaj && v.elapsed > 0.429f) {
                        gate *= clampf((0.440f - v.elapsed) / 0.011f, 0.0f, 1.0f);
                    }
                    float f1 = isEMaj ? 329.628f : 277.183f;
                    float f2 = isEMaj ? 415.305f : 329.628f;
                    float f3 = isEMaj ? 493.883f : 415.305f;
                    float i1 = (f1 * 0.9958f) * dt;
                    float i2 = (f2 * 1.0042f) * dt;
                    float i3 = f3 * dt;
                    v.phase2 = wrap01(v.phase2 + i1);
                    v.phase3 = wrap01(v.phase3 + i2);
                    v.phase4 = wrap01(v.phase4 + i3);
                    float s1 = blepSaw(v.phase2, i1);
                    float s2 = blepSaw(v.phase3, i2);
                    float s3 = blepSaw(v.phase4, i3);
                    float mid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                    float side = (s1 - s2) * 0.32f;
                    float gain = v.env3 * gate * (isEMaj ? 0.56f : 0.44f);
                    dropL = fastTanh((mid + side) * 1.48f) * gain;
                    dropR = fastTanh((mid - side) * 1.48f) * gain;
                }
                sampleL = (sub + sonarL * v.env2 + dropL) * envScale * v.panL;
                sampleR = (sub + sonarR * v.env2 + dropR) * envScale * v.panR;
            } else if (v.theme == 16) {
                // Theme 16 (SOLAR_HYMN): Festival Taiko Solar Shockwave + 6-note F-Lydian harp cascade + Golden Brass Drop!
                float fSub = 36.0f + 80.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float solAtk = std::min(1.0f, v.elapsed / 0.004f);
                float sub = fastTanh(1.94f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                            v.env1 * solAtk * 0.56f;

                float harpL = 0.0f;
                float harpR = 0.0f;
                for (int hIdx = 0; hIdx < 6; ++hIdx) {
                    float tH = v.elapsed - (0.042f + static_cast<float>(hIdx) * 0.036f);
                    if (tH >= 0.0f && tH < 0.290f) {
                        float hAtk = std::min(1.0f, tH / 0.0022f);
                        float hDec = 1.0f / (1.0f + tH * 10.0f);
                        float fH = kSolarHarp6Hz[hIdx];
                        float hSig = (fastSin(kTwoPi * fH * tH) * 0.62f +
                                      fastSin(kTwoPi * (fH * 2.0f) * tH) * 0.26f) * hAtk * hDec * hDec * 0.38f;
                        float hPan = 0.16f + (static_cast<float>(hIdx) / 5.0f) * 0.68f;
                        harpL += hSig * (1.0f - hPan) * 1.40f;
                        harpR += hSig * hPan * 1.40f;
                    }
                }

                float dropL = 0.0f;
                float dropR = 0.0f;
                if (v.elapsed >= 0.290f) {
                    const bool isFLyd = (v.elapsed >= 0.430f);
                    float tD = v.elapsed - (isFLyd ? 0.430f : 0.290f);
                    float gate = std::min(1.0f, tD / 0.010f);
                    if (!isFLyd && v.elapsed > 0.419f) {
                        gate *= clampf((0.430f - v.elapsed) / 0.011f, 0.0f, 1.0f);
                    }
                    float f1 = isFLyd ? 349.228f : 391.995f;  // G -> F Lydian
                    float f2 = isFLyd ? 440.000f : 493.883f;
                    float f3 = isFLyd ? 493.883f : 587.330f;
                    float i1 = (f1 * 0.9958f) * dt;
                    float i2 = (f2 * 1.0042f) * dt;
                    float i3 = f3 * dt;
                    v.phase2 = wrap01(v.phase2 + i1);
                    v.phase3 = wrap01(v.phase3 + i2);
                    v.phase4 = wrap01(v.phase4 + i3);
                    float s1 = blepSaw(v.phase2, i1);
                    float s2 = blepSaw(v.phase3, i2);
                    float s3 = blepSaw(v.phase4, i3);
                    float mid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                    float side = (s1 - s2) * 0.32f;
                    float gain = v.env3 * gate * (isFLyd ? 0.56f : 0.44f);
                    dropL = fastTanh((mid + side) * 1.48f) * gain;
                    dropR = fastTanh((mid - side) * 1.48f) * gain;
                }
                sampleL = (sub + harpL * v.env2 + dropL) * envScale * v.panL;
                sampleR = (sub + harpR * v.env2 + dropR) * envScale * v.panR;
            } else if (v.theme == 17) {
                // Theme 17 (CYBER_KRUUN): Neon Arcade Shutter Slam + 6-note G-Dorian glitch-blip cascade + Vocoder Funk Drop!
                float fSub = 38.0f + 86.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau060_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float ckAtk = std::min(1.0f, v.elapsed / 0.0035f);
                float sub = fastTanh(1.92f * (fastSin(v.phase1) * 0.82f + fastSin(v.phase1 * 2.0f) * 0.22f)) *
                            v.env1 * ckAtk * 0.54f;

                float blipL = 0.0f;
                float blipR = 0.0f;
                for (int kIdx = 0; kIdx < 6; ++kIdx) {
                    float tK = v.elapsed - (0.038f + static_cast<float>(kIdx) * 0.034f);
                    if (tK >= 0.0f && tK < 0.270f) {
                        float kAtk = std::min(1.0f, tK / 0.002f);
                        float kDec = 1.0f / (1.0f + tK * 11.0f);
                        float fK = kCyberKruunBlip6Hz[kIdx];
                        float kSig = (fastSin(kTwoPi * fK * tK) * 0.60f +
                                      fastSin(kTwoPi * (fK * 2.0f) * tK) * 0.28f) * kAtk * kDec * kDec * 0.38f;
                        float kPan = 0.16f + (static_cast<float>(kIdx) / 5.0f) * 0.68f;
                        blipL += kSig * (1.0f - kPan) * 1.40f;
                        blipR += kSig * kPan * 1.40f;
                    }
                }

                float dropL = 0.0f;
                float dropR = 0.0f;
                if (v.elapsed >= 0.280f) {
                    const bool isGMaj = (v.elapsed >= 0.420f);
                    float tD = v.elapsed - (isGMaj ? 0.420f : 0.280f);
                    float gate = std::min(1.0f, tD / 0.010f);
                    if (!isGMaj && v.elapsed > 0.409f) {
                        gate *= clampf((0.420f - v.elapsed) / 0.011f, 0.0f, 1.0f);
                    }
                    float f1 = isGMaj ? 391.995f : 349.228f;  // F9 -> Gmaj9
                    float f2 = isGMaj ? 493.883f : 440.000f;
                    float f3 = isGMaj ? 659.255f : 587.330f;
                    float i1 = (f1 * 0.9954f) * dt;
                    float i2 = (f2 * 1.0046f) * dt;
                    float i3 = f3 * dt;
                    v.phase2 = wrap01(v.phase2 + i1);
                    v.phase3 = wrap01(v.phase3 + i2);
                    v.phase4 = wrap01(v.phase4 + i3);
                    float s1 = blepSaw(v.phase2, i1);
                    float s2 = blepSaw(v.phase3, i2);
                    float s3 = blepSaw(v.phase4, i3);
                    float vocPulse = 0.80f + 0.20f * fastSin(kTwoPi * 20.0f * tD);
                    float mid = (s1 * 0.36f + s2 * 0.34f + s3 * 0.30f) * vocPulse;
                    float side = (s1 - s2) * 0.32f;
                    float gain = v.env3 * gate * (isGMaj ? 0.56f : 0.44f);
                    dropL = fastTanh((mid + side) * 1.48f) * gain;
                    dropR = fastTanh((mid - side) * 1.48f) * gain;
                }
                sampleL = (sub + blipL * v.env2 + dropL) * envScale * v.panL;
                sampleR = (sub + blipR * v.env2 + dropR) * envScale * v.panR;
            } else {
                // Full Tokyo Parlor "ガシャァァン!! ドスン!!" Mechanical Yakumono Slam:
                // 1. Seismic sub-bass cabinet thud (118 -> 28 Hz) + twin pneumatic slam!
                float fSub = 28.0f + 90.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau065_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                float sub = fastTanh(2.05f * (fastSin(v.phase1) * 0.86f + fastSin(v.phase1 * 2.0f) * 0.24f)) * v.env1 * 0.64f;

                // 2. Rapid 5-shot metallic gear-clank & steel deadbolt burst (0, 24, 52, 86, 124 ms)
                float gearL = 0.0f;
                float gearR = 0.0f;
                static constexpr float kGearT[5] = {0.0f, 0.024f, 0.052f, 0.086f, 0.124f};
                static constexpr float kGearHz[5] = {1480.0f, 2360.0f, 1890.0f, 3120.0f, 2740.0f};
                for (int gIdx = 0; gIdx < 5; ++gIdx) {
                    float tG = v.elapsed - kGearT[gIdx];
                    if (tG >= 0.0f && tG < 0.042f) {
                        float uG = 1.0f - (tG / 0.042f);
                        float clank = (fastSin(kTwoPi * kGearHz[gIdx] * tG) * 0.44f +
                                       fastSin(kTwoPi * (kGearHz[gIdx] * 1.414f) * tG) * 0.30f +
                                       fastNoise(v.noiseState) * 0.42f) * uG * uG * 0.56f;
                        float gPan = (gIdx & 1) ? 0.72f : 0.28f;
                        gearL += clank * (1.0f - gPan) * 1.40f;
                        gearR += clank * gPan * 1.40f;
                    }
                }

                // 3. Wide pneumatic noise crash + blinding white-noise riser & screaming turbine sweep (40..360 ms)
                float rawN = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.26f * (rawN - v.lpState));
                float wideNoise = rawN - v.lpState * 0.35f;
                float crashEnv = (v.elapsed < 0.095f) ? (1.0f - v.elapsed / 0.095f) * 0.62f : 0.0f;
                float riserEnv = (v.elapsed >= 0.060f && v.elapsed < 0.360f)
                    ? ((v.elapsed - 0.060f) / 0.300f) * 0.36f
                    : ((v.elapsed >= 0.360f && v.elapsed < 0.520f) ? (1.0f - (v.elapsed - 0.360f) / 0.160f) * 0.34f : 0.0f);
                float burst = wideNoise * (crashEnv + riserEnv);

                float turbL = 0.0f;
                float turbR = 0.0f;
                if (v.elapsed >= 0.040f && v.elapsed < 0.440f) {
                    float tSw = v.elapsed - 0.040f;
                    float uSw = clampf(tSw / 0.320f, 0.0f, 1.0f);
                    float fTurb = 420.0f + 2520.0f * (uSw * uSw);
                    v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * fTurb * dt);
                    float tEnv = std::min(1.0f, tSw / 0.012f) * ((tSw > 0.320f) ? clampf((0.400f - tSw) / 0.080f, 0.0f, 1.0f) : 1.0f);
                    float fmT = 1.40f * v.env4 * fastSin(v.phase4 * 2.0f);
                    turbL = fastSin(v.phase4 + fmT) * tEnv * 0.34f;
                    turbR = fastSin(v.phase4 - fmT + 0.5f) * tEnv * 0.34f;
                }

                // 4. Massive resonant bronze gong shimmer + celebratory metallic chord bloom!
                v.phase2 = wrapTwoPi(v.phase2 + v.inc2);
                v.phase3 = wrapTwoPi(v.phase3 + v.inc3);
                float gongWave = 0.78f + 0.22f * fastSin(kTwoPi * 3.8f * v.elapsed);
                float gongL = (fastSin(v.phase2 + 1.25f * fastSin(v.phase3)) * v.env2 * 0.42f +
                               fastSin(kTwoPi * 1174.659f * v.elapsed) * v.env3 * 0.20f +
                               fastSin(kTwoPi * 2349.318f * v.elapsed) * v.env3 * 0.14f) * gongWave;
                float gongR = (fastSin(v.phase2 - 1.25f * fastSin(v.phase3) + 0.8f) * v.env2 * 0.42f +
                               fastSin(kTwoPi * 1479.978f * v.elapsed) * v.env3 * 0.20f +
                               fastSin(kTwoPi * 2959.955f * v.elapsed) * v.env3 * 0.14f) * gongWave;

                sampleL = fastTanh((sub + gearL + burst + turbL + gongL) * 1.22f) * envScale * v.panL;
                sampleR = fastTanh((sub + gearR - burst * 0.82f + turbR + gongR) * 1.22f) * envScale * v.panR;
            }
            if (v.theme >= 6 && v.elapsed < 0.220f) {
                // Inject physical pneumatic cabinet slam + rapid metallic gear-clank burst onto Themes 6..15 too!
                float slamDecay = 1.0f - (v.elapsed / 0.220f);
                float clankNoise = fastNoise(v.noiseState) * ((v.elapsed < 0.065f) ? (1.0f - v.elapsed / 0.065f) * 0.38f : 0.0f);
                float gBurst = 0.0f;
                static constexpr float kG6T[3] = {0.0f, 0.028f, 0.062f};
                static constexpr float kG6Hz[3] = {1680.0f, 2540.0f, 3380.0f};
                for (int gi = 0; gi < 3; ++gi) {
                    float tg = v.elapsed - kG6T[gi];
                    if (tg >= 0.0f && tg < 0.036f) {
                        float ug = 1.0f - (tg / 0.036f);
                        gBurst += (fastSin(kTwoPi * kG6Hz[gi] * tg) * 0.55f + fastSin(kTwoPi * (kG6Hz[gi] * 1.5f) * tg) * 0.35f) * ug * ug * 0.36f;
                    }
                }
                float mechSub = fastSin(kTwoPi * (30.0f + 86.0f * slamDecay) * v.elapsed) * slamDecay * slamDecay * 0.34f;
                sampleL = fastTanh((sampleL * 1.18f + (mechSub + gBurst + clankNoise) * envScale * v.panL) * 1.10f);
                sampleR = fastTanh((sampleR * 1.18f + (mechSub + gBurst - clankNoise * 0.82f) * envScale * v.panR) * 1.10f);
            } else if (v.theme >= 6) {
                sampleL = fastTanh(sampleL * 1.24f);
                sampleR = fastTanh(sampleR * 1.24f);
            }
            break;
        }

        case MaterialPair::PushSlam: {
            if (v.theme == 7) {
                // Theme 7 (LUPIN_FUNK): Rapid mechanical steel trigger-cock click + explosive gold brass horn stab!
                float clickL = 0.0f;
                float clickR = 0.0f;
                if (v.elapsed < 0.012f) {
                    float u1 = 1.0f - (v.elapsed / 0.012f);
                    float c1 = (fastSin(kTwoPi * 4350.0f * v.elapsed) * 0.46f +
                                fastSin(kTwoPi * 7100.0f * v.elapsed) * 0.28f +
                                fastNoise(v.noiseState) * 0.44f) * u1 * u1 * 0.72f;
                    clickL += c1 * 1.08f;
                    clickR += c1 * 0.92f;
                }
                if (v.elapsed >= 0.016f && v.elapsed < 0.032f) {
                    float t2 = v.elapsed - 0.016f;
                    float u2 = 1.0f - (t2 / 0.016f);
                    float c2 = (fastSin(kTwoPi * 2620.0f * t2) * 0.44f +
                                fastSin(kTwoPi * 5420.0f * t2) * 0.26f +
                                fastNoise(v.noiseState) * 0.48f) * u2 * u2 * 0.74f;
                    clickL += c2 * 0.92f;
                    clickR += c2 * 1.08f;
                }

                float hornL = 0.0f;
                float hornR = 0.0f;
                if (v.elapsed >= 0.024f) {
                    float tH = v.elapsed - 0.024f;
                    float attack = std::min(1.0f, tH / 0.007f);
                    float fSub = 44.0f + 78.0f * v.pitchEnv1;
                    v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSub * dt);
                    float sub = fastTanh(1.75f * fastSin(v.phase1)) * v.env1 * attack * 0.54f;

                    float i2 = v.inc2;
                    float i3 = v.inc3 * 1.0035f;
                    float i4 = v.inc4 * 0.9965f;
                    v.phase2 = wrap01(v.phase2 + i2);
                    v.phase3 = wrap01(v.phase3 + i3);
                    v.phase4 = wrap01(v.phase4 + i4);
                    float s1 = blepSaw(v.phase2, i2);
                    float s2 = blepSaw(v.phase3, i3);
                    float s3 = blepSaw(v.phase4, i4);

                    float rawMid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                    float rawSide = (s2 - s3) * 0.30f;
                    float lpCoeff = 0.18f + 0.54f * v.env4;
                    v.lpState = flushDenormal(v.lpState + lpCoeff * (rawMid - v.lpState));
                    float hornGain = v.env2 * attack * 0.56f;
                    hornL = sub + fastTanh((v.lpState + rawSide) * 1.60f) * hornGain;
                    hornR = sub + fastTanh((v.lpState - rawSide) * 1.60f) * hornGain;
                }

                sampleL = (clickL + hornL) * envScale * v.panL;
                sampleR = (clickR + hornR) * envScale * v.panR;
            } else if (v.theme == 8) {
                // Theme 8 (SENGOKU_ZAN): Rapid Kabuki Hyoshigi double-crack ("カァッ!!") +
                // Blazing Katana steel slash sweep ("シャキーン!!") + Immediate 52 Hz O-Daiko war drum boom!
                float hyoL = 0.0f;
                float hyoR = 0.0f;
                if (v.elapsed < 0.016f) {
                    float uP1 = 1.0f - (v.elapsed / 0.016f);
                    float cP1 = (fastSin(kTwoPi * 1460.0f * v.elapsed) * 0.44f +
                                 fastSin(kTwoPi * 2960.0f * v.elapsed) * 0.34f +
                                 fastSin(kTwoPi * 4480.0f * v.elapsed) * 0.22f +
                                 fastNoise(v.noiseState) * 0.38f) * uP1 * uP1 * 0.74f;
                    hyoL += cP1 * 1.10f;
                    hyoR += cP1 * 0.90f;
                }
                if (v.elapsed >= 0.018f && v.elapsed < 0.036f) {
                    float tP2 = v.elapsed - 0.018f;
                    float uP2 = 1.0f - (tP2 / 0.018f);
                    float cP2 = (fastSin(kTwoPi * 1560.0f * tP2) * 0.44f +
                                 fastSin(kTwoPi * 3140.0f * tP2) * 0.34f +
                                 fastSin(kTwoPi * 4720.0f * tP2) * 0.24f +
                                 fastNoise(v.noiseState) * 0.42f) * uP2 * uP2 * 0.82f;
                    hyoL += cP2 * 0.90f;
                    hyoR += cP2 * 1.12f;
                }

                float katL = 0.0f;
                float katR = 0.0f;
                if (v.elapsed >= 0.022f) {
                    float tK = v.elapsed - 0.022f;
                    float kAtk = std::min(1.0f, tK / 0.006f);
                    float uK = clampf(tK / 0.090f, 0.0f, 1.0f);
                    float fBlade = 1850.0f + 3750.0f * uK * (2.0f - uK);  // 1850 -> 5600 Hz swift slash!
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fBlade * dt);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fBlade * 1.4142135f) * dt);
                    v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * 3951.0f * dt);

                    float rawScrape = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.38f * (rawScrape - v.lpState));
                    float scrape = (rawScrape - v.lpState) * (1.0f / (1.0f + tK * 18.0f)) * v.env4 * 0.46f;
                    float ring = (fastSin(v.phase2) * 0.40f +
                                  fastSin(v.phase3) * 0.28f +
                                  fastSin(v.phase4) * 0.22f * v.env3) * v.env2 * kAtk * 0.46f;
                    float side = (fastSin(v.phase3) * 0.18f + scrape * 0.45f) * v.env2 * kAtk;
                    katL = ring + scrape * 0.72f + side;
                    katR = ring + scrape * 0.72f - side;
                }

                float taiko = 0.0f;
                if (v.elapsed >= 0.040f) {
                    float tD = v.elapsed - 0.040f;
                    float dAtk = std::min(1.0f, tD / 0.004f);
                    float pDen = 1.0f + tD * 30.0f;
                    float fOdaiko = 52.0f + 104.0f / (pDen * pDen);
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fOdaiko * dt);
                    float hit = (tD < 0.014f)
                        ? (1.0f - tD / 0.014f) * (1.0f - tD / 0.014f) *
                          (fastSin(kTwoPi * 205.0f * tD) * 0.42f + fastNoise(v.noiseState) * 0.28f)
                        : 0.0f;
                    float hide = fastSin(v.phase1) * 0.82f + fastSin(v.phase1 * 2.0f) * 0.20f;
                    taiko = fastTanh(1.76f * (hide + hit)) * v.env1 * dAtk * 0.64f;
                }

                sampleL = (hyoL + katL + taiko) * envScale * v.panL;
                sampleR = (hyoR + katR + taiko) * envScale * v.panR;
            } else if (v.theme == 9) {
                // Theme 9 (STELLAR_ANGEL): Immediate warm celestial sub-swell + rapid Golden Harp
                // upward glissando + resonant Cathedral Bell chime! (zero std::exp, zero wrap clicks!)
                float subAtk = std::min(1.0f, v.elapsed / 0.008f);
                float subDen = 1.0f + v.elapsed * 16.0f;
                float fPed = 41.203f + 56.0f / (subDen * subDen);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fPed * dt);
                float sub = fastTanh(1.52f * (fastSin(v.phase1) * 0.80f + fastSin(v.phase1 * 2.0f) * 0.26f)) *
                            v.env1 * subAtk * 0.52f;

                // Rapid 7-note Golden Harp upward glissando (0..144 ms, L -> R)
                float harpL = 0.0f;
                float harpR = 0.0f;
                for (int hIdx = 0; hIdx < 7; ++hIdx) {
                    float tH = v.elapsed - static_cast<float>(hIdx) * 0.022f;
                    if (tH >= 0.0f && tH < 0.320f) {
                        float hAtk = std::min(1.0f, tH / 0.002f);
                        float hDec = 1.0f / (1.0f + tH * 11.5f);
                        float hBr = 1.0f / (1.0f + tH * 36.0f);
                        float fH = kStellarHarpGliss8Hz[hIdx + 1];  // F#5 -> B6 bright celestial push sparkle!
                        float hSig = (fastSin(kTwoPi * fH * tH) * 0.64f +
                                      fastSin(kTwoPi * (fH * 2.0f) * tH) * (0.24f + 0.16f * hBr) +
                                      fastSin(kTwoPi * (fH * 3.0f) * tH) * (0.14f * hBr)) *
                                     hAtk * hDec * hDec * 0.34f;
                        float hPan = 0.20f + (static_cast<float>(hIdx) / 6.0f) * 0.60f;
                        harpL += hSig * (1.0f - hPan) * 1.40f;
                        harpR += hSig * hPan * 1.40f;
                    }
                }

                // Resonant Cathedral Bell chime striking at 22 ms (E6 + B6 sanctuary resonance)
                float bellL = 0.0f;
                float bellR = 0.0f;
                if (v.elapsed >= 0.022f) {
                    float tB = v.elapsed - 0.022f;
                    float bAtk = std::min(1.0f, tB / 0.0025f);
                    float bBr = 1.0f / (1.0f + tB * 20.0f);
                    float bChor = 0.50f * fastSin(kTwoPi * 3.6f * tB);
                    float hum = fastSin(kTwoPi * 659.255f * tB) * 0.26f;
                    float prime = fastSin(kTwoPi * 1318.510f * tB) * 0.44f;
                    float fifth = fastSin(kTwoPi * 1975.533f * tB + bChor) * 0.24f;
                    float nom = fastSin(kTwoPi * 2637.020f * tB - bChor) * (0.20f * bBr);
                    bellL = (hum + prime + fifth * 1.12f + nom) * v.env2 * bAtk * 0.56f;
                    bellR = (hum + prime + fifth * 0.88f - nom * 0.85f) * v.env2 * bAtk * 0.56f;
                }

                sampleL = (sub + harpL * v.env3 + bellL) * envScale * v.panL;
                sampleR = (sub + harpR * v.env3 + bellR) * envScale * v.panR;
            } else if (v.theme == 10) {
                // Theme 10 (RAIJIN_GOD): Immediate seismic sub-bass thunder thump + crackling Tesla-coil
                // plasma arc sweep + high-voltage D6/A6 electric confirmation chime! (zero std::exp!)
                float fThump = 38.0f + 86.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fThump * dt);
                float sub = fastTanh(1.85f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                            v.env1 * 0.58f;

                float arcU = clampf(v.elapsed / 0.110f, 0.0f, 1.0f);
                float fArc = 620.0f + 2480.0f * arcU * arcU;
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * fArc * dt);
                float rawSpark = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.36f * (rawSpark - v.lpState));
                float crackleEnv = (v.elapsed < 0.160f) ? (1.0f - v.elapsed / 0.160f) : 0.0f;
                float crackle = fastTanh((rawSpark - v.lpState * 0.50f) * 1.48f) *
                                crackleEnv * (0.58f + 0.42f * fastSin(kTwoPi * 76.0f * v.elapsed)) * 0.38f;

                float fmArc = (1.75f * v.env4 + 0.40f) * fastSin(v.phase2 * 2.0f);
                float arcGate = 1.0f / (1.0f + v.elapsed * 12.0f);
                float arcL = fastSin(v.phase2 + fmArc) * v.env2 * arcGate * 0.42f;
                float arcR = fastSin(v.phase2 - fmArc + 0.5f) * v.env2 * arcGate * 0.42f;

                float chimeL = 0.0f;
                float chimeR = 0.0f;
                if (v.elapsed >= 0.024f) {
                    float tCh = v.elapsed - 0.024f;
                    float chAtk = std::min(1.0f, tCh / 0.003f);
                    v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * 1174.659f * dt);  // D6
                    v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * 1760.000f * dt);  // A6
                    float fmCh = (1.60f / (1.0f + tCh * 18.0f)) * fastSin(v.phase3 * 2.0f);
                    chimeL = (fastSin(v.phase3 + fmCh) * 0.44f + fastSin(v.phase4) * 0.30f) * v.env3 * chAtk * 0.56f;
                    chimeR = (fastSin(v.phase3 - fmCh + 0.45f) * 0.44f + fastSin(v.phase4 + 0.55f) * 0.30f) * v.env3 * chAtk * 0.56f;
                }

                sampleL = (sub + arcL + crackle + chimeL) * envScale * v.panL;
                sampleR = (sub + arcR - crackle * 0.85f + chimeR) * envScale * v.panR;
            } else if (v.theme == 11) {
                // Theme 11 (DRAGON_PHOENIX): Immediate Seismic Dragon Roar sub-brass rumble +
                // Imperial Temple Gong + rapid shimmering rising Phoenix crystal chime cascade! (zero std::exp!)
                float fRoar = 36.0f + 84.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau032_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fRoar * dt);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                float roarBrassRaw = blepSaw(v.phase2, v.inc2) * 0.48f + blepSaw(v.phase3, v.inc3) * 0.34f;
                v.lpState = flushDenormal(v.lpState + (0.12f + 0.24f * v.env4) * (roarBrassRaw - v.lpState));
                float roarAtk = std::min(1.0f, v.elapsed / 0.004f);
                float subRoar = fastTanh(1.82f * (fastSin(v.phase1) * 0.76f +
                                                  fastSin(v.phase1 * 2.0f) * 0.18f +
                                                  v.lpState * 0.56f)) * v.env1 * roarAtk * 0.54f;

                // Instant Imperial Temple Gong bronze strike
                float tG = v.elapsed;
                float gBr = 1.0f / (1.0f + tG * 10.5f);
                float gHit = (tG < 0.016f) ? (1.0f - tG / 0.016f) * fastNoise(v.noiseState) * 0.26f : 0.0f;
                float gCore = fastSin(kTwoPi * 82.407f * tG) * 0.32f +
                              fastSin(kTwoPi * 123.471f * tG) * 0.24f +
                              fastSin(kTwoPi * 191.20f * tG) * 0.18f;
                float gShim = fastSin(kTwoPi * 316.00f * tG) * (0.18f * gBr) +
                              fastSin(kTwoPi * 492.00f * tG) * (0.14f * gBr);
                float gongL = fastTanh((gCore + gShim * 1.15f + gHit) * 1.32f) * v.env2 * roarAtk * 0.42f;
                float gongR = fastTanh((gCore - gShim * 0.90f + gHit * 0.85f) * 1.32f) * v.env2 * roarAtk * 0.42f;

                // Rapid 7-note shimmering rising Phoenix crystal chime cascade (18..162 ms, G5 -> B6!)
                float phxL = 0.0f;
                float phxR = 0.0f;
                for (int pIdx = 0; pIdx < 7; ++pIdx) {
                    float tP = v.elapsed - (0.018f + static_cast<float>(pIdx) * 0.022f);
                    if (tP >= 0.0f && tP < 0.300f) {
                        float pAtk = std::min(1.0f, tP / 0.0022f);
                        float pDec = 1.0f / (1.0f + tP * 11.5f);
                        float pBr = 1.0f / (1.0f + tP * 32.0f);
                        float fP = kDragonPhoenixChime8Hz[pIdx + 1];  // G5 -> B6 bright Phoenix burst!
                        float pFm = (1.30f * pBr) * fastSin(kTwoPi * (fP * 2.0f) * tP);
                        float pSig = (fastSin(kTwoPi * fP * tP + pFm) * 0.62f +
                                      fastSin(kTwoPi * (fP * 2.0f) * tP) * (0.22f * pBr + 0.08f) +
                                      fastSin(kTwoPi * (fP * 3.0f) * tP) * (0.12f * pBr)) *
                                     pAtk * pDec * pDec * 0.34f;
                        float pPan = 0.18f + (static_cast<float>(pIdx) / 6.0f) * 0.64f;
                        phxL += pSig * (1.0f - pPan) * 1.40f;
                        phxR += pSig * pPan * 1.40f;
                    }
                }
                if (v.elapsed >= 0.032f) {
                    float tHalo = v.elapsed - 0.032f;
                    float hAtk = std::min(1.0f, tHalo / 0.004f);
                    v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * 1318.510f * dt);  // E6 Phoenix confirmation ring
                    float hSig = (fastSin(v.phase4) * 0.44f + fastSin(v.phase4 * 2.0f) * 0.18f) * v.env3 * hAtk * 0.36f;
                    phxL += hSig * 1.06f;
                    phxR += hSig * 0.94f;
                }

                sampleL = (subRoar + gongL + phxL * v.env3) * envScale * v.panL;
                sampleR = (subRoar + gongR + phxR * v.env3) * envScale * v.panR;
            } else if (v.theme == 12) {
                // Theme 12 (VALKYRIE_TRANCE): Cockpit Overdrive Detonation — instant thruster sub-shockwave +
                // rapid plasma-charge chirp + wide stereo A-Major supersaw overdrive stab! (zero std::exp!)
                float fPush = 38.0f + 88.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fPush * dt);
                float pAtk = std::min(1.0f, v.elapsed / 0.003f);
                float sub = fastTanh(1.86f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                            v.env1 * pAtk * 0.54f;

                // Rapid plasma-charge laser chirp (0..95 ms, continuous elapsed -> zero clicks!)
                float chirp = 0.0f;
                if (v.elapsed < 0.095f) {
                    float uC = v.elapsed / 0.095f;
                    float cEnv = (1.0f - uC) * std::min(1.0f, v.elapsed / 0.0025f);
                    float phaseC = kTwoPi * (740.0f * v.elapsed + 1250.0f * v.elapsed * uC);
                    chirp = fastSin(phaseC + 1.2f * cEnv * fastSin(phaseC * 2.0f)) * cEnv * 0.40f;
                }

                // Wide stereo A-Major supersaw overdrive stab (A4 + C#5 + E5)
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                v.phase4 = wrap01(v.phase4 + v.inc4);
                float s1 = blepSaw(v.phase2, v.inc2);
                float s2 = blepSaw(v.phase3, v.inc3);
                float s3 = blepSaw(v.phase4, v.inc4);
                float rawMid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                float rawSide = (s1 - s2) * 0.32f;
                float lpC = 0.20f + 0.52f * v.env4;
                v.lpState = flushDenormal(v.lpState + lpC * (rawMid - v.lpState));
                float stabL = fastTanh((v.lpState + rawSide) * 1.48f) * v.env2 * pAtk * 0.44f;
                float stabR = fastTanh((v.lpState - rawSide) * 1.48f) * v.env2 * pAtk * 0.44f;

                // Rising 5-note cyber-chime confirmation burst (16..104 ms)
                float chL = 0.0f;
                float chR = 0.0f;
                for (int cIdx = 0; cIdx < 5; ++cIdx) {
                    float tC = v.elapsed - (0.016f + static_cast<float>(cIdx) * 0.022f);
                    if (tC >= 0.0f && tC < 0.280f) {
                        float cAtk = std::min(1.0f, tC / 0.002f);
                        float cDec = 1.0f / (1.0f + tC * 12.0f);
                        float fC = kValkyrieIgnitionChime6Hz[cIdx + 1];
                        float cSig = (fastSin(kTwoPi * fC * tC) * 0.64f +
                                      fastSin(kTwoPi * (fC * 2.0f) * tC) * 0.24f) * cAtk * cDec * cDec * 0.30f;
                        float cPan = 0.20f + (static_cast<float>(cIdx) / 4.0f) * 0.60f;
                        chL += cSig * (1.0f - cPan) * 1.40f;
                        chR += cSig * cPan * 1.40f;
                    }
                }

                sampleL = (sub + chirp + stabL + chL * v.env3) * envScale * v.panL;
                sampleR = (sub - chirp * 0.85f + stabR + chR * v.env3) * envScale * v.panR;
            } else if (v.theme == 13) {
                // Theme 13 (PHARAOH_SWING): Royal Pharaoh Push Slam — instant Darbuka Doum + Golden Gong shockwave +
                // crisp double Darbuka Tek + wide stereo D Hijaz Big-Band Brass Stab + 5-note Oud Glissando! (zero std::exp!)
                float fDoumP = 42.0f + 86.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDoumP * dt);
                float pAtk = std::min(1.0f, v.elapsed / 0.003f);
                float sub = fastTanh(1.84f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.18f)) *
                            v.env1 * pAtk * 0.54f;

                // Crisp double Darbuka Tek-Ka accent (0 ms & 18 ms)
                float tekL = 0.0f;
                float tekR = 0.0f;
                for (int tk = 0; tk < 2; ++tk) {
                    float tTk = v.elapsed - static_cast<float>(tk) * 0.018f;
                    if (tTk >= 0.0f && tTk < 0.030f) {
                        float uTk = 1.0f - (tTk / 0.030f);
                        float fTk = (tk == 0) ? 470.0f : 560.0f;
                        float tkSig = (fastSin(kTwoPi * fTk * tTk) * 0.48f +
                                       fastSin(kTwoPi * (fTk * 2.0f) * tTk) * 0.22f +
                                       fastNoise(v.noiseState) * 0.34f) * uTk * uTk * 0.64f;
                        tekL += tkSig * ((tk == 0) ? 1.14f : 0.86f);
                        tekR += tkSig * ((tk == 0) ? 0.86f : 1.14f);
                    }
                }

                // Wide stereo D Hijaz Big-Band Brass Stab (D4 + F#4 + C5)
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                v.phase4 = wrap01(v.phase4 + v.inc4);
                float s1 = blepSaw(v.phase2, v.inc2);
                float s2 = blepSaw(v.phase3, v.inc3);
                float s3 = blepSaw(v.phase4, v.inc4);
                float rawMid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                float rawSide = (s1 - s2) * 0.32f;
                float lpC = 0.18f + 0.50f * v.env4;
                v.lpState = flushDenormal(v.lpState + lpC * (rawMid - v.lpState));
                float stabL = fastTanh((v.lpState + rawSide) * 1.48f) * v.env2 * pAtk * 0.46f;
                float stabR = fastTanh((v.lpState - rawSide) * 1.48f) * v.env2 * pAtk * 0.46f;

                // Rapid 5-note D Hijaz Oud Glissando burst (16..104 ms, Eb5 -> D6 sweeping L -> R!)
                float oudL = 0.0f;
                float oudR = 0.0f;
                for (int oIdx = 0; oIdx < 5; ++oIdx) {
                    float tO = v.elapsed - (0.016f + static_cast<float>(oIdx) * 0.022f);
                    if (tO >= 0.0f && tO < 0.280f) {
                        float oAtk = std::min(1.0f, tO / 0.002f);
                        float oDec = 1.0f / (1.0f + tO * 12.0f);
                        float fO = kPharaohOudGliss6Hz[oIdx + 1];
                        float oSig = (fastSin(kTwoPi * fO * tO) * 0.62f +
                                      fastSin(kTwoPi * (fO * 2.0f) * tO) * 0.24f) * oAtk * oDec * oDec * 0.32f;
                        float oPan = 0.20f + (static_cast<float>(oIdx) / 4.0f) * 0.60f;
                        oudL += oSig * (1.0f - oPan) * 1.40f;
                        oudR += oSig * oPan * 1.40f;
                    }
                }

                sampleL = (sub + tekL + stabL + oudL * v.env3) * envScale * v.panL;
                sampleR = (sub + tekR + stabR + oudR * v.env3) * envScale * v.panR;
            } else if (v.theme == 14) {
                // Theme 14 (PRISM_AURORA): Crystal Prism Push Slam — punchy sub-drop + A-Major Euro-Dance stab + 5-note bell!
                float fPush = 36.0f + 88.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fPush * dt);
                float pAtk = std::min(1.0f, v.elapsed / 0.003f);
                float sub = fastTanh(1.90f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                            v.env1 * pAtk * 0.56f;
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                v.phase4 = wrap01(v.phase4 + v.inc4);
                float s1 = blepSaw(v.phase2, v.inc2);
                float s2 = blepSaw(v.phase3, v.inc3);
                float s3 = blepSaw(v.phase4, v.inc4);
                float rawMid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                float rawSide = (s1 - s2) * 0.32f;
                v.lpState = flushDenormal(v.lpState + (0.20f + 0.50f * v.env4) * (rawMid - v.lpState));
                float stabL = fastTanh((v.lpState + rawSide) * 1.48f) * v.env2 * pAtk * 0.44f;
                float stabR = fastTanh((v.lpState - rawSide) * 1.48f) * v.env2 * pAtk * 0.44f;
                float bellL = 0.0f;
                float bellR = 0.0f;
                for (int cIdx = 0; cIdx < 5; ++cIdx) {
                    float tC = v.elapsed - (0.014f + static_cast<float>(cIdx) * 0.022f);
                    if (tC >= 0.0f && tC < 0.280f) {
                        float cAtk = std::min(1.0f, tC / 0.002f);
                        float cDec = 1.0f / (1.0f + tC * 12.0f);
                        float fC = kPrismBellChime6Hz[cIdx + 1];
                        float cSig = (fastSin(kTwoPi * fC * tC) * 0.62f + fastSin(kTwoPi * (fC * 2.0f) * tC) * 0.26f) *
                                     cAtk * cDec * cDec * 0.32f;
                        float cPan = 0.20f + (static_cast<float>(cIdx) / 4.0f) * 0.60f;
                        bellL += cSig * (1.0f - cPan) * 1.40f;
                        bellR += cSig * cPan * 1.40f;
                    }
                }
                sampleL = (sub + stabL + bellL * v.env3) * envScale * v.panL;
                sampleR = (sub + stabR + bellR * v.env3) * envScale * v.panR;
            } else if (v.theme == 15) {
                // Theme 15 (ABYSSAL_TIDE): Deep-Sea Hydro Push Slam — seismic sub-drop + E-Major DnB stab + 5-note sonar!
                float fPush = 34.0f + 86.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau032_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fPush * dt);
                float pAtk = std::min(1.0f, v.elapsed / 0.003f);
                float sub = fastTanh(1.90f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                            v.env1 * pAtk * 0.56f;
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                v.phase4 = wrap01(v.phase4 + v.inc4);
                float s1 = blepSaw(v.phase2, v.inc2);
                float s2 = blepSaw(v.phase3, v.inc3);
                float s3 = blepSaw(v.phase4, v.inc4);
                float rawMid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                float rawSide = (s1 - s2) * 0.32f;
                v.lpState = flushDenormal(v.lpState + (0.18f + 0.48f * v.env4) * (rawMid - v.lpState));
                float stabL = fastTanh((v.lpState + rawSide) * 1.48f) * v.env2 * pAtk * 0.44f;
                float stabR = fastTanh((v.lpState - rawSide) * 1.48f) * v.env2 * pAtk * 0.44f;
                float sonarL = 0.0f;
                float sonarR = 0.0f;
                for (int cIdx = 0; cIdx < 5; ++cIdx) {
                    float tC = v.elapsed - (0.014f + static_cast<float>(cIdx) * 0.022f);
                    if (tC >= 0.0f && tC < 0.280f) {
                        float cAtk = std::min(1.0f, tC / 0.002f);
                        float cDec = 1.0f / (1.0f + tC * 11.5f);
                        float fC = kAbyssalSonar6Hz[cIdx + 1];
                        float cSig = (fastSin(kTwoPi * fC * tC) * 0.64f + fastSin(kTwoPi * (fC * 2.0f) * tC) * 0.24f) *
                                     cAtk * cDec * cDec * 0.32f;
                        float cPan = 0.20f + (static_cast<float>(cIdx) / 4.0f) * 0.60f;
                        sonarL += cSig * (1.0f - cPan) * 1.40f;
                        sonarR += cSig * cPan * 1.40f;
                    }
                }
                sampleL = (sub + stabL + sonarL * v.env3) * envScale * v.panL;
                sampleR = (sub + stabR + sonarR * v.env3) * envScale * v.panR;
            } else if (v.theme == 16 || v.theme == 17) {
                // Theme 16 (SOLAR_HYMN) Taiko + F-Lydian Brass Push Slam / Theme 17 (CYBER_KRUUN) Slap-Sub + Vocoder Push Slam
                float fPush = ((v.theme == 16) ? 38.0f : 40.0f) + 86.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fPush * dt);
                float pAtk = std::min(1.0f, v.elapsed / 0.003f);
                float sub = fastTanh(1.92f * (fastSin(v.phase1) * 0.84f + fastSin(v.phase1 * 2.0f) * 0.20f)) *
                            v.env1 * pAtk * 0.56f;
                v.phase2 = wrap01(v.phase2 + v.inc2);
                v.phase3 = wrap01(v.phase3 + v.inc3);
                v.phase4 = wrap01(v.phase4 + v.inc4);
                float s1 = blepSaw(v.phase2, v.inc2);
                float s2 = blepSaw(v.phase3, v.inc3);
                float s3 = blepSaw(v.phase4, v.inc4);
                float rawMid = s1 * 0.36f + s2 * 0.34f + s3 * 0.30f;
                float rawSide = (s1 - s2) * 0.32f;
                v.lpState = flushDenormal(v.lpState + (0.20f + 0.48f * v.env4) * (rawMid - v.lpState));
                float stabL = fastTanh((v.lpState + rawSide) * 1.48f) * v.env2 * pAtk * 0.44f;
                float stabR = fastTanh((v.lpState - rawSide) * 1.48f) * v.env2 * pAtk * 0.44f;
                const float* chTable = (v.theme == 16) ? kSolarHarp6Hz : kCyberKruunBlip6Hz;
                float chL = 0.0f;
                float chR = 0.0f;
                for (int cIdx = 0; cIdx < 5; ++cIdx) {
                    float tC = v.elapsed - (0.014f + static_cast<float>(cIdx) * 0.022f);
                    if (tC >= 0.0f && tC < 0.280f) {
                        float cAtk = std::min(1.0f, tC / 0.002f);
                        float cDec = 1.0f / (1.0f + tC * 11.5f);
                        float fC = chTable[cIdx + 1];
                        float cSig = (fastSin(kTwoPi * fC * tC) * 0.64f + fastSin(kTwoPi * (fC * 2.0f) * tC) * 0.24f) *
                                     cAtk * cDec * cDec * 0.32f;
                        float cPan = 0.20f + (static_cast<float>(cIdx) / 4.0f) * 0.60f;
                        chL += cSig * (1.0f - cPan) * 1.40f;
                        chR += cSig * cPan * 1.40f;
                    }
                }
                sampleL = (sub + stabL + chL * v.env3) * envScale * v.panL;
                sampleR = (sub + stabR + chR * v.env3) * envScale * v.panR;
            } else {
                // Punchier sub-bass drop + sparkling harmonic rainbow chime glint
                float fDrop = 34.0f + 78.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fDrop * dt);
                v.phase2 = wrapTwoPi(v.phase2 + v.inc2);
                v.phase3 = wrapTwoPi(v.phase3 + v.inc3);
                v.phase4 = wrapTwoPi(v.phase4 + v.inc4);
                float pAtk = std::min(1.0f, v.elapsed / 0.003f);
                float subPunch = fastTanh(1.90f * fastSin(v.phase1)) * v.env1 * 0.56f;
                float midClick = (fastSin(v.phase2) * v.env2 * 0.36f + fastSin(v.phase3) * v.env3 * 0.24f);
                float glint = fastSin(v.phase4) * v.env4 * 0.20f;
                float sample = fastTanh((subPunch + midClick + glint) * 1.24f) * pAtk * envScale;
                sampleL = sample * v.panL;
                sampleR = sample * v.panR;
            }
            break;
        }

        case MaterialPair::BillAcceptWhir: {
            // Japanese CR sand bill-validator motorized roller intake ("ウィーーン…ガチャン・ピピッ!"):
            // 0..280 ms: DC stepper-motor whir + filtered paper-feed friction sweep
            // 268..314 ms: Solenoid roller lock/stacker clack ("ガチャン")
            // 320..380 ms & 392..468 ms: Crisp dual-beep acceptance confirmation (1850 Hz -> 2480 Hz)
            float tE = v.elapsed;
            float sig = 0.0f;

            // Stage 1: 280 ms DC stepper-motor whir + paper-feed friction
            if (tE < 0.284f) {
                float mAtk = std::min(1.0f, tE / 0.012f);
                float mRel = (tE > 0.264f) ? clampf((0.284f - tE) / 0.020f, 0.0f, 1.0f) : 1.0f;
                float spinUp = std::min(1.0f, tE / 0.036f);
                float ripple = 1.0f + 0.035f * fastSin(kTwoPi * 42.0f * tE);
                float fMotor = (128.0f + 34.0f * spinUp) * ripple;
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fMotor * dt);
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fMotor * 3.0f) * dt);
                float motorHum = (fastSin(v.phase1) * 0.42f +
                                  fastSin(v.phase1 * 2.0f) * 0.26f +
                                  fastSin(v.phase2) * 0.16f +
                                  fastSin(v.phase1 * 4.0f) * 0.10f) * 0.46f;

                float rawPaper = fastNoise(v.noiseState);
                float feedSweep = 0.18f + 0.28f * clampf(tE / 0.250f, 0.0f, 1.0f);
                v.lpState = flushDenormal(v.lpState + feedSweep * (rawPaper - v.lpState));
                float paperFeed = v.lpState * 0.36f;
                sig += (motorHum + paperFeed) * mAtk * mRel;
            }

            // Stage 2: Mechanical stacker latch clack ("ガチャン") at 268 ms
            if (tE >= 0.268f && tE < 0.318f) {
                float tLk = tE - 0.268f;
                float lkAtk = std::min(1.0f, tLk / 0.002f);
                float lkRel = (tLk > 0.042f) ? clampf((0.050f - tLk) / 0.008f, 0.0f, 1.0f) : 1.0f;
                float lkDec = 1.0f / (1.0f + tLk * 52.0f);
                float rawLk = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.36f * (rawLk - v.lpState));
                float lkNoise = v.lpState * (1.0f / (1.0f + tLk * 95.0f)) * 0.26f;
                float clack = (fastSin(kTwoPi * 185.0f * tLk) * 0.44f +
                               fastSin(kTwoPi * 1420.0f * tLk) * 0.26f + lkNoise) * lkAtk * lkRel * lkDec * lkDec * 0.56f;
                sig += clack;
            }

            // Stage 3: Crisp dual-beep acceptance confirmation (1850 Hz -> 2480 Hz)
            if (tE >= 0.320f && tE < 0.382f) {
                float tB1 = tE - 0.320f;
                float b1Atk = std::min(1.0f, tB1 / 0.003f);
                float b1Rel = (tB1 > 0.052f) ? clampf((0.062f - tB1) / 0.010f, 0.0f, 1.0f) : 1.0f;
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * 1850.0f * dt);
                sig += (fastSin(v.phase3) * 0.78f + fastSin(v.phase3 * 2.0f) * 0.16f) * b1Atk * b1Rel * 0.52f;
            }
            if (tE >= 0.392f && tE < 0.474f) {
                float tB2 = tE - 0.392f;
                float b2Atk = std::min(1.0f, tB2 / 0.003f);
                float b2Rel = (tB2 > 0.068f) ? clampf((0.082f - tB2) / 0.014f, 0.0f, 1.0f) : 1.0f;
                v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * 2480.0f * dt);
                sig += (fastSin(v.phase4) * 0.80f + fastSin(v.phase4 * 2.0f) * 0.18f) * b2Atk * b2Rel * 0.56f;
            }

            float shaped = fastTanh(sig * 1.18f) * envScale;
            sampleL = shaped * v.panL;
            sampleR = shaped * v.panR;
            break;
        }

        case MaterialPair::IcCardSlide: {
            // CR sand IC card slot latch click + warm RFID chime:
            // v.param >= 0.5 -> inserted (ascending C6 -> G6 "ピロン♪")
            // v.param <  0.5 -> ejected  (mechanical eject clack + descending E6 -> A5 return tone)
            const bool isInserted = (v.param >= 0.5f);
            float tE = v.elapsed;
            float sig = 0.0f;

            if (isInserted) {
                // Card slide-in plastic brush (0..42 ms) + slot latch click at 30 ms
                if (tE < 0.042f) {
                    float slAtk = std::min(1.0f, tE / 0.004f);
                    float slRel = (tE > 0.032f) ? clampf((0.042f - tE) / 0.010f, 0.0f, 1.0f) : 1.0f;
                    float rawSl = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.32f * (rawSl - v.lpState));
                    sig += v.lpState * slAtk * slRel * 0.28f;
                }
                if (tE >= 0.030f && tE < 0.072f) {
                    float tCl = tE - 0.030f;
                    float cAtk = std::min(1.0f, tCl / 0.0018f);
                    float cRel = (tCl > 0.035f) ? clampf((0.042f - tCl) / 0.007f, 0.0f, 1.0f) : 1.0f;
                    float cDec = 1.0f / (1.0f + tCl * 62.0f);
                    sig += (fastSin(kTwoPi * 245.0f * tCl) * 0.48f +
                            fastSin(kTwoPi * 2280.0f * tCl) * 0.30f) * cAtk * cRel * cDec * cDec * 0.52f;
                }
                // Warm RFID ascending two-note "ピロン♪" (C6 1046.50 Hz -> G6 1567.98 Hz)
                if (tE >= 0.076f && tE < 0.230f) {
                    float tN1 = tE - 0.076f;
                    float n1Atk = std::min(1.0f, tN1 / 0.003f);
                    float n1Rel = (tN1 > 0.138f) ? clampf((0.154f - tN1) / 0.016f, 0.0f, 1.0f) : 1.0f;
                    float n1Dec = 1.0f / (1.0f + tN1 * 12.0f);
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * 1046.502f * dt);
                    sig += (fastSin(v.phase1) * 0.72f + fastSin(v.phase1 * 2.0f) * 0.20f) * n1Atk * n1Rel * n1Dec * 0.52f;
                }
                if (tE >= 0.152f && tE < 0.386f) {
                    float tN2 = tE - 0.152f;
                    float n2Atk = std::min(1.0f, tN2 / 0.003f);
                    float n2Rel = (tN2 > 0.214f) ? clampf((0.234f - tN2) / 0.020f, 0.0f, 1.0f) : 1.0f;
                    float n2Dec = 1.0f / (1.0f + tN2 * 8.5f);
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * 1567.982f * dt);
                    sig += (fastSin(v.phase2) * 0.74f + fastSin(v.phase2 * 2.0f) * 0.22f) * n2Atk * n2Rel * n2Dec * 0.56f;
                }
            } else {
                // Mechanical eject solenoid release clack (0 ms) + plastic spring stop (36 ms)
                if (tE < 0.045f) {
                    float eAtk = std::min(1.0f, tE / 0.002f);
                    float eRel = (tE > 0.038f) ? clampf((0.045f - tE) / 0.007f, 0.0f, 1.0f) : 1.0f;
                    float eDec = 1.0f / (1.0f + tE * 58.0f);
                    float rawEj = fastNoise(v.noiseState);
                    v.lpState = flushDenormal(v.lpState + 0.34f * (rawEj - v.lpState));
                    sig += (fastSin(kTwoPi * 195.0f * tE) * 0.50f +
                            fastSin(kTwoPi * 1740.0f * tE) * 0.28f +
                            v.lpState * 0.26f) * eAtk * eRel * eDec * eDec * 0.58f;
                }
                if (tE >= 0.036f && tE < 0.078f) {
                    float tSt = tE - 0.036f;
                    float sAtk = std::min(1.0f, tSt / 0.002f);
                    float sRel = (tSt > 0.035f) ? clampf((0.042f - tSt) / 0.007f, 0.0f, 1.0f) : 1.0f;
                    float sDec = 1.0f / (1.0f + tSt * 64.0f);
                    sig += (fastSin(kTwoPi * 310.0f * tSt) * 0.42f +
                            fastSin(kTwoPi * 2650.0f * tSt) * 0.26f) * sAtk * sRel * sDec * sDec * 0.46f;
                }
                // Warm descending return chime (E6 1318.51 Hz -> A5 880.00 Hz)
                if (tE >= 0.072f && tE < 0.224f) {
                    float tR1 = tE - 0.072f;
                    float r1Atk = std::min(1.0f, tR1 / 0.003f);
                    float r1Rel = (tR1 > 0.136f) ? clampf((0.152f - tR1) / 0.016f, 0.0f, 1.0f) : 1.0f;
                    float r1Dec = 1.0f / (1.0f + tR1 * 12.5f);
                    v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * 1318.510f * dt);
                    sig += (fastSin(v.phase1) * 0.72f + fastSin(v.phase1 * 2.0f) * 0.20f) * r1Atk * r1Rel * r1Dec * 0.50f;
                }
                if (tE >= 0.148f && tE < 0.386f) {
                    float tR2 = tE - 0.148f;
                    float r2Atk = std::min(1.0f, tR2 / 0.003f);
                    float r2Rel = (tR2 > 0.218f) ? clampf((0.238f - tR2) / 0.020f, 0.0f, 1.0f) : 1.0f;
                    float r2Dec = 1.0f / (1.0f + tR2 * 8.5f);
                    v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * 880.000f * dt);
                    sig += (fastSin(v.phase2) * 0.74f + fastSin(v.phase2 * 2.0f) * 0.18f) * r2Atk * r2Rel * r2Dec * 0.54f;
                }
            }

            float shaped = fastTanh(sig * 1.18f) * envScale;
            sampleL = shaped * v.panL;
            sampleR = shaped * v.panR;
            break;
        }

        case MaterialPair::BallTrayDispense: {
            // 520 ms metallic steel-ball dispense shower ("ジャラジャラジャラ!!") onto upper stainless tray!
            float tE = v.elapsed;
            float trayL = 0.0f;
            float trayR = 0.0f;

            // Stainless dispenser nozzle solenoid gate open clack (0..48 ms)
            if (tE < 0.048f) {
                float gAtk = std::min(1.0f, tE / 0.002f);
                float gRel = (tE > 0.041f) ? clampf((0.048f - tE) / 0.007f, 0.0f, 1.0f) : 1.0f;
                float gDec = 1.0f / (1.0f + tE * 54.0f);
                float gateSig = (fastSin(kTwoPi * 165.0f * tE) * 0.44f +
                                 fastSin(kTwoPi * 1180.0f * tE) * 0.28f) * gAtk * gRel * gDec * gDec * 0.46f;
                trayL += gateSig;
                trayR += gateSig;
            }

            // Subtle stainless-chute rolling ball-train rattle bed (20..485 ms)
            if (tE >= 0.020f && tE < 0.485f) {
                float rAtk = std::min(1.0f, (tE - 0.020f) / 0.025f);
                float rRel = (tE > 0.420f) ? clampf((0.485f - tE) / 0.065f, 0.0f, 1.0f) : 1.0f;
                float rawBed = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.38f * (rawBed - v.lpState));
                float flutter = 0.62f + 0.38f * fastSin(kTwoPi * 38.0f * tE);
                float chuteBed = v.lpState * flutter * rAtk * rRel * 0.16f;
                trayL += chuteBed * 1.08f;
                trayR += chuteBed * 0.92f;
            }

            // 16 rapid staggered steel-ball-on-stainless-tray pings ("ジャラジャラジャラ!!")
            for (int bIdx = 0; bIdx < 16; ++bIdx) {
                float tB = tE - kTrayDispenseTime[bIdx];
                if (tB >= 0.0f && tB < 0.088f) {
                    float bAtk = std::min(1.0f, tB / 0.0018f);
                    float bRel = (tB > 0.080f) ? clampf((0.088f - tB) / 0.008f, 0.0f, 1.0f) : 1.0f;
                    float bDec = 1.0f / (1.0f + tB * 34.0f);
                    float bBright = 1.0f / (1.0f + tB * 64.0f);
                    float fBall = kTrayDispenseHz[bIdx];
                    float ping = (fastSin(kTwoPi * fBall * tB) * 0.56f +
                                  fastSin(kTwoPi * (fBall * 1.54f) * tB) * (0.26f * bBright + 0.06f) +
                                  fastSin(kTwoPi * (fBall * 2.08f) * tB) * (0.12f * bBright)) *
                                 bAtk * bRel * bDec * bDec * 0.38f;
                    // Slight stereo tray scatter while preserving overall left-center panning (x = -0.18f)
                    float scatter = kTrayDispenseSpread[bIdx];
                    trayL += ping * (1.0f - scatter);
                    trayR += ping * (1.0f + scatter);
                }
            }

            // Blend tray stereo width with left-center pan (ensuring crisp left bias & natural stainless tray bloom)
            float panGainL = v.panL * 0.88f + 0.12f;
            float panGainR = v.panR * 0.82f + 0.34f;
            sampleL = fastTanh(trayL * 1.18f) * envScale * panGainL;
            sampleR = fastTanh(trayR * 1.18f) * envScale * panGainR;
            break;
        }

        case MaterialPair::StaffCallChime: {
            // Authentic warm Japanese parlor seat call-lamp dual-tone marimba/bell chime ("ピン・ポーン♪"):
            // Note 1 (0..420 ms): A5 (880.00 Hz) warm felt-mallet marimba/bell
            // Note 2 (220..920 ms): F5 (698.46 Hz, warm major third down) with soft resonant stereo tail!
            float tE = v.elapsed;
            float chimeL = 0.0f;
            float chimeR = 0.0f;

            // Note 1: "ピン" (A5 880.00 Hz)
            if (tE < 0.420f) {
                float atk1 = std::min(1.0f, tE / 0.004f);
                float rel1 = (tE > 0.396f) ? clampf((0.420f - tE) / 0.024f, 0.0f, 1.0f) : 1.0f;
                float dec1 = 1.0f / (1.0f + tE * 7.8f);
                float mallet1 = 1.0f / (1.0f + tE * 46.0f);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * 879.0f * dt);
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * 881.0f * dt);
                float tone1L = (fastSin(v.phase1) * 0.72f +
                                fastSin(v.phase1 * 2.0f) * (0.18f * dec1 + 0.04f) +
                                fastSin(v.phase1 * 4.0f) * (0.10f * mallet1)) * atk1 * rel1 * dec1 * 0.56f;
                float tone1R = (fastSin(v.phase2) * 0.72f +
                                fastSin(v.phase2 * 2.0f) * (0.18f * dec1 + 0.04f) +
                                fastSin(v.phase2 * 4.0f) * (0.10f * mallet1)) * atk1 * rel1 * dec1 * 0.56f;
                chimeL += tone1L;
                chimeR += tone1R;
            }

            // Note 2: "ポーン♪" (F5 698.456 Hz, major third down with warm resonant tail)
            if (tE >= 0.220f) {
                float t2 = tE - 0.220f;
                float atk2 = std::min(1.0f, t2 / 0.0045f);
                float dec2 = 1.0f / (1.0f + t2 * 3.8f);
                float mallet2 = 1.0f / (1.0f + t2 * 40.0f);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * 697.55f * dt);
                v.phase4 = wrapTwoPi(v.phase4 + kTwoPi * 699.36f * dt);
                float tone2L = (fastSin(v.phase3) * 0.76f +
                                fastSin(v.phase3 * 2.0f) * (0.18f * dec2 + 0.05f) +
                                fastSin(v.phase3 * 4.0f) * (0.09f * mallet2)) * atk2 * dec2 * 0.62f;
                float tone2R = (fastSin(v.phase4) * 0.76f +
                                fastSin(v.phase4 * 2.0f) * (0.18f * dec2 + 0.05f) +
                                fastSin(v.phase4 * 4.0f) * (0.09f * mallet2)) * atk2 * dec2 * 0.62f;
                chimeL += tone2L;
                chimeR += tone2R;
            }

            sampleL = fastTanh(chimeL * 1.15f) * envScale * v.panL;
            sampleR = fastTanh(chimeR * 1.15f) * envScale * v.panR;
            break;
        }

        case MaterialPair::ReserveUpgrade: {
            // Electric lightning snap + dazzling ascending crystalline prism arpeggio ("キラーン!!")
            // Pitch & harmonic brilliance scale upward with tier (v.param in 0.0..1.0: Green -> Red -> Gold/Rainbow)!
            float tE = v.elapsed;
            float tier = clampf(v.param, 0.0f, 1.0f);
            float tierPitch = 1.0f + 0.335f * tier;

            // Stage 1 (0..68 ms): Electric lightning snap ("バチッ!") + tactile sub pop
            float snapL = 0.0f;
            float snapR = 0.0f;
            if (tE < 0.068f) {
                float sAtk = std::min(1.0f, tE / 0.0025f);
                float sRel = (tE > 0.060f) ? clampf((0.068f - tE) / 0.008f, 0.0f, 1.0f) : 1.0f;
                float sDec = 1.0f / (1.0f + tE * 46.0f);
                float fZap = (640.0f + 1680.0f * v.pitchEnv1) * tierPitch;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau025_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fZap * dt);
                float rawArc = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.34f * (rawArc - v.lpState));
                float arcCrack = v.lpState * sDec * 0.32f;
                float subPop = fastSin(kTwoPi * (48.0f + 68.0f * sDec) * tE) * sDec * 0.42f;
                float zap = fastSin(v.phase1 + (0.85f * sDec) * fastSin(v.phase1 * 2.0f)) * sDec * 0.34f;
                snapL = (subPop + zap + arcCrack) * sAtk * sRel;
                snapR = (subPop + zap - arcCrack * 0.85f) * sAtk * sRel;
            }

            // Stage 2 (24..680 ms): 6-note dazzling ascending crystalline prism arpeggio ("キラーン!!")
            float prismL = 0.0f;
            float prismR = 0.0f;
            for (int pIdx = 0; pIdx < 6; ++pIdx) {
                float tP = tE - (0.024f + static_cast<float>(pIdx) * 0.028f);
                if (tP >= 0.0f && tP < 0.480f) {
                    float pAtk = std::min(1.0f, tP / 0.0028f);
                    float pRel = (tP > 0.460f) ? clampf((0.480f - tP) / 0.020f, 0.0f, 1.0f) : 1.0f;
                    float pDec = 1.0f / (1.0f + tP * 7.0f);
                    float pBr = 1.0f / (1.0f + tP * 20.0f);
                    float fP = kReservePrismArp6Hz[pIdx] * tierPitch;
                    float fmP = ((0.72f + 0.30f * tier) * pBr) * fastSin(kTwoPi * (fP * 2.0f) * tP);
                    float h3Amp = (fP < 2200.0f) ? ((0.08f + 0.07f * tier) * pBr) : 0.0f;
                    float pSig = (fastSin(kTwoPi * fP * tP + fmP) * 0.62f +
                                  fastSin(kTwoPi * (fP * 2.0f) * tP) * ((0.18f + 0.09f * tier) * pBr + 0.06f) +
                                  fastSin(kTwoPi * (fP * 3.0f) * tP) * h3Amp) *
                                 pAtk * pRel * pDec * pDec * 0.36f;
                    float pPan = 0.16f + (static_cast<float>(pIdx) / 5.0f) * 0.68f;
                    prismL += pSig * (1.0f - pPan) * 1.40f;
                    prismR += pSig * pPan * 1.40f;
                }
            }

            // Stage 3 (140..680 ms): Radiant high-tier crystalline shimmer halo
            float haloL = 0.0f;
            float haloR = 0.0f;
            if (tE >= 0.140f) {
                float tH = tE - 0.140f;
                float hAtk = std::min(1.0f, tH / 0.018f);
                float hDec = 1.0f / (1.0f + tH * 4.8f);
                float fHalo = 1567.982f * tierPitch;
                v.phase2 = wrapTwoPi(v.phase2 + kTwoPi * (fHalo * 0.997f) * dt);
                v.phase3 = wrapTwoPi(v.phase3 + kTwoPi * (fHalo * 1.003f) * dt);
                float hGain = (0.15f + 0.14f * tier) * hAtk * hDec;
                haloL = (fastSin(v.phase2) * 0.72f + fastSin(v.phase2 * 1.5f) * 0.28f) * hGain;
                haloR = (fastSin(v.phase3) * 0.72f + fastSin(v.phase3 * 1.5f) * 0.28f) * hGain;
            }

            sampleL = fastTanh((snapL + prismL + haloL) * 1.22f) * envScale * v.panL;
            sampleR = fastTanh((snapR + prismR + haloR) * 1.22f) * envScale * v.panR;
            break;
        }

        default: {
            if (v.theme == 12 && v.pair == MaterialPair::GlassShatter) {
                // Theme 12 (VALKYRIE_TRANCE): Energy-Shield Plasma Barrier Shatter! (zero std::exp, zero wrap clicks!)
                float fGrid = 420.0f + 2780.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fGrid * dt);
                float gridFm = (1.50f * v.env4) * fastSin(v.phase1 * 2.0f);
                float gridDrop = fastSin(v.phase1 + gridFm) * v.env1 * 0.38f;

                // Staggered crystalline hex-shield plasma shards (continuous elapsed -> zero wrap clicks!)
                static constexpr float kShardHz[4] = {2637.020f, 3520.000f, 4434.922f, 5274.041f};
                float shardL = 0.0f;
                float shardR = 0.0f;
                for (int sIdx = 0; sIdx < 4; ++sIdx) {
                    float tS = v.elapsed - static_cast<float>(sIdx) * 0.011f;
                    if (tS >= 0.0f && tS < 0.160f) {
                        float sAtk = std::min(1.0f, tS / 0.0018f);
                        float sDec = 1.0f / (1.0f + tS * 19.0f);
                        float sTone = (fastSin(kTwoPi * kShardHz[sIdx] * tS) * 0.62f +
                                       fastSin(kTwoPi * (kShardHz[sIdx] * 2.0f) * tS) * 0.26f) * sAtk * sDec * 0.34f;
                        float sPan = (sIdx & 1) ? 0.72f : 0.28f;
                        shardL += sTone * (1.0f - sPan) * 1.40f;
                        shardR += sTone * sPan * 1.40f;
                    }
                }
                float rawSh = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.38f * (rawSh - v.lpState));
                float elecBurst = (rawSh - v.lpState) * ((v.elapsed < 0.065f) ? (1.0f - v.elapsed / 0.065f) : 0.0f) * 0.42f;
                sampleL = fastTanh((gridDrop + shardL * v.env2 + elecBurst) * 1.32f) * envScale * v.panL;
                sampleR = fastTanh((gridDrop + shardR * v.env2 - elecBurst * 0.85f) * 1.32f) * envScale * v.panR;
                break;
            }
            if (v.theme == 12 && v.pair == MaterialPair::PocketVZone) {
                // Theme 12 (VALKYRIE_TRANCE): V-Zone Plasma Lock-On Cyber-Trance Chime (A5 -> E6 -> A6)!
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                float vAtk = std::min(1.0f, v.elapsed / 0.005f);
                float sL = blepSaw(v.phase1, v.inc1) * 0.36f + fastSin(kTwoPi * v.phase1) * 0.32f;
                float sR = blepSaw(v.phase2, v.inc2) * 0.36f + fastSin(kTwoPi * v.phase2) * 0.32f;
                v.lpState = flushDenormal(v.lpState + (0.22f + 0.34f * v.env4) * (((sL + sR) * 0.5f) - v.lpState));
                float side = (sL - sR) * 0.5f;

                static constexpr float kVZoneStepsHz[3] = {880.000f, 1318.510f, 1760.000f};  // A5, E6, A6
                float arpL = 0.0f;
                float arpR = 0.0f;
                for (int vIdx = 0; vIdx < 3; ++vIdx) {
                    float tV = v.elapsed - static_cast<float>(vIdx) * 0.055f;
                    if (tV >= 0.0f && tV < 0.420f) {
                        float aAtk = std::min(1.0f, tV / 0.003f);
                        float aDec = 1.0f / (1.0f + tV * 7.5f);
                        float fV = kVZoneStepsHz[vIdx];
                        float vFm = (1.35f / (1.0f + tV * 24.0f)) * fastSin(kTwoPi * (fV * 2.0f) * tV);
                        float vSig = (fastSin(kTwoPi * fV * tV + vFm) * 0.62f +
                                      fastSin(kTwoPi * (fV * 2.0f) * tV) * 0.24f) * aAtk * aDec * 0.42f;
                        float vPan = 0.26f + static_cast<float>(vIdx) * 0.24f;
                        arpL += vSig * (1.0f - vPan) * 1.40f;
                        arpR += vSig * vPan * 1.40f;
                    }
                }
                sampleL = fastTanh(((v.lpState + side) * v.env1 * 0.52f + arpL * v.env2) * 1.32f) * vAtk * envScale * v.panL;
                sampleR = fastTanh(((v.lpState - side) * v.env1 * 0.52f + arpR * v.env2) * 1.32f) * vAtk * envScale * v.panR;
                break;
            }
            if (v.theme == 13 && v.pair == MaterialPair::GlassShatter) {
                // Theme 13 (PHARAOH_SWING): Desert Golden Sandglass & Egyptian Zill Finger-Cymbal Shatter! (zero std::exp!)
                float fSand = 370.0f + 2580.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fSand * dt);
                float sandFm = (1.35f * v.env4) * fastSin(v.phase1 * 2.0f);
                float sandDrop = fastSin(v.phase1 + sandFm) * v.env1 * 0.36f;

                // Staggered golden zill & desert crystal shards (continuous elapsed -> zero wrap clicks!)
                static constexpr float kZillHz[4] = {1479.978f, 2349.318f, 3135.963f, 4698.636f};
                float zillL = 0.0f;
                float zillR = 0.0f;
                for (int zIdx = 0; zIdx < 4; ++zIdx) {
                    float tZ = v.elapsed - static_cast<float>(zIdx) * 0.012f;
                    if (tZ >= 0.0f && tZ < 0.175f) {
                        float zAtk = std::min(1.0f, tZ / 0.0018f);
                        float zDec = 1.0f / (1.0f + tZ * 17.5f);
                        float zTone = (fastSin(kTwoPi * kZillHz[zIdx] * tZ) * 0.58f +
                                       fastSin(kTwoPi * (kZillHz[zIdx] * 2.0f) * tZ) * 0.28f) * zAtk * zDec * 0.36f;
                        float zPan = (zIdx & 1) ? 0.72f : 0.28f;
                        zillL += zTone * (1.0f - zPan) * 1.40f;
                        zillR += zTone * zPan * 1.40f;
                    }
                }
                float rawCr = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.36f * (rawCr - v.lpState));
                float crystalBurst = (rawCr - v.lpState) * ((v.elapsed < 0.068f) ? (1.0f - v.elapsed / 0.068f) : 0.0f) * 0.42f;
                sampleL = fastTanh((sandDrop + zillL * v.env2 + crystalBurst) * 1.32f) * envScale * v.panL;
                sampleR = fastTanh((sandDrop + zillR * v.env2 - crystalBurst * 0.85f) * 1.32f) * envScale * v.panR;
                break;
            }
            if (v.theme == 13 && v.pair == MaterialPair::PocketVZone) {
                // Theme 13 (PHARAOH_SWING): Royal V-Zone Hijaz Brass Bloom + 3-step Oud & Golden Zill Celebration (D5 -> F#5 -> D6)!
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                float vAtk = std::min(1.0f, v.elapsed / 0.006f);
                float bL = blepSaw(v.phase1, v.inc1) * 0.36f + fastSin(kTwoPi * v.phase1) * 0.34f;
                float bR = blepSaw(v.phase2, v.inc2) * 0.36f + fastSin(kTwoPi * v.phase2) * 0.34f;
                v.lpState = flushDenormal(v.lpState + (0.20f + 0.32f * v.env4) * (((bL + bR) * 0.5f) - v.lpState));
                float side = (bL - bR) * 0.5f;

                // Celebratory warm Darbuka Doum thump on entry (continuous elapsed!)
                float doumPop = (v.elapsed < 0.140f)
                    ? fastSin(kTwoPi * 98.0f * v.elapsed) * (1.0f / (1.0f + v.elapsed * 20.0f)) * v.env3 * 0.36f
                    : 0.0f;

                static constexpr float kPharaohVZoneHz[3] = {587.330f, 739.989f, 1174.659f};  // D5, F#5, D6
                float oudArpL = 0.0f;
                float oudArpR = 0.0f;
                for (int vIdx = 0; vIdx < 3; ++vIdx) {
                    float tV = v.elapsed - static_cast<float>(vIdx) * 0.056f;
                    if (tV >= 0.0f && tV < 0.440f) {
                        float aAtk = std::min(1.0f, tV / 0.0025f);
                        float aDec = 1.0f / (1.0f + tV * 7.5f);
                        float fV = kPharaohVZoneHz[vIdx];
                        float vSig = (fastSin(kTwoPi * (fV * 0.9982f) * tV) * 0.34f +
                                      fastSin(kTwoPi * (fV * 1.0018f) * tV) * 0.34f +
                                      fastSin(kTwoPi * (fV * 2.0f) * tV) * 0.24f) * aAtk * aDec * 0.44f;
                        float vPan = 0.24f + static_cast<float>(vIdx) * 0.26f;
                        oudArpL += vSig * (1.0f - vPan) * 1.40f;
                        oudArpR += vSig * vPan * 1.40f;
                    }
                }
                sampleL = fastTanh(((v.lpState + side) * v.env1 * 0.50f + doumPop + oudArpL * v.env2) * 1.32f) * vAtk * envScale * v.panL;
                sampleR = fastTanh(((v.lpState - side) * v.env1 * 0.50f + doumPop + oudArpR * v.env2) * 1.32f) * vAtk * envScale * v.panR;
                break;
            }
            if ((v.theme == 14 || v.theme == 15 || v.theme == 16 || v.theme == 17) && v.pair == MaterialPair::GlassShatter) {
                float fGrid = ((v.theme == 14 || v.theme == 17) ? 440.0f : ((v.theme == 16) ? 392.0f : 370.0f)) + 2780.0f * v.pitchEnv1;
                v.pitchEnv1 = flushDenormal(v.pitchEnv1 * dTau030_);
                v.phase1 = wrapTwoPi(v.phase1 + kTwoPi * fGrid * dt);
                float gridDrop = fastSin(v.phase1 + (1.45f * v.env4) * fastSin(v.phase1 * 2.0f)) * v.env1 * 0.36f;
                static constexpr float kPrismShardHz[4] = {2217.46f, 2959.96f, 3520.00f, 4434.92f};
                static constexpr float kAbyssalShardHz[4] = {1661.22f, 2217.46f, 2637.02f, 3322.44f};
                static constexpr float kSolarShardHz[4] = {1975.53f, 2793.83f, 3520.00f, 4186.01f};
                static constexpr float kCyberKruunShardHz[4] = {2349.32f, 3135.96f, 3951.07f, 4698.64f};
                const float* sTable = (v.theme == 14) ? kPrismShardHz
                    : ((v.theme == 15) ? kAbyssalShardHz : ((v.theme == 16) ? kSolarShardHz : kCyberKruunShardHz));
                float shardL = 0.0f;
                float shardR = 0.0f;
                for (int sIdx = 0; sIdx < 4; ++sIdx) {
                    float tS = v.elapsed - static_cast<float>(sIdx) * 0.011f;
                    if (tS >= 0.0f && tS < 0.165f) {
                        float sAtk = std::min(1.0f, tS / 0.0018f);
                        float sDec = 1.0f / (1.0f + tS * 18.5f);
                        float sTone = (fastSin(kTwoPi * sTable[sIdx] * tS) * 0.62f +
                                       fastSin(kTwoPi * (sTable[sIdx] * 2.0f) * tS) * 0.26f) * sAtk * sDec * 0.34f;
                        float sPan = (sIdx & 1) ? 0.72f : 0.28f;
                        shardL += sTone * (1.0f - sPan) * 1.40f;
                        shardR += sTone * sPan * 1.40f;
                    }
                }
                float rawSh = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.36f * (rawSh - v.lpState));
                float burst = (rawSh - v.lpState) * ((v.elapsed < 0.065f) ? (1.0f - v.elapsed / 0.065f) : 0.0f) * 0.42f;
                sampleL = fastTanh((gridDrop + shardL * v.env2 + burst) * 1.32f) * envScale * v.panL;
                sampleR = fastTanh((gridDrop + shardR * v.env2 - burst * 0.85f) * 1.32f) * envScale * v.panR;
                break;
            }
            if ((v.theme == 14 || v.theme == 15 || v.theme == 16 || v.theme == 17) && v.pair == MaterialPair::PocketVZone) {
                v.phase1 = wrap01(v.phase1 + v.inc1);
                v.phase2 = wrap01(v.phase2 + v.inc2);
                float vAtk = std::min(1.0f, v.elapsed / 0.005f);
                float sL = blepSaw(v.phase1, v.inc1) * 0.36f + fastSin(kTwoPi * v.phase1) * 0.34f;
                float sR = blepSaw(v.phase2, v.inc2) * 0.36f + fastSin(kTwoPi * v.phase2) * 0.34f;
                v.lpState = flushDenormal(v.lpState + (0.20f + 0.34f * v.env4) * (((sL + sR) * 0.5f) - v.lpState));
                float side = (sL - sR) * 0.5f;
                static constexpr float kPrismVzHz[3] = {739.989f, 1108.731f, 1479.978f};
                static constexpr float kAbyssalVzHz[3] = {554.365f, 830.609f, 1108.731f};
                static constexpr float kSolarVzHz[3] = {698.456f, 987.767f, 1396.913f};
                static constexpr float kCyberKruunVzHz[3] = {783.991f, 1174.659f, 1567.982f};
                const float* vTable = (v.theme == 14) ? kPrismVzHz
                    : ((v.theme == 15) ? kAbyssalVzHz : ((v.theme == 16) ? kSolarVzHz : kCyberKruunVzHz));
                float arpL = 0.0f;
                float arpR = 0.0f;
                for (int vIdx = 0; vIdx < 3; ++vIdx) {
                    float tV = v.elapsed - static_cast<float>(vIdx) * 0.055f;
                    if (tV >= 0.0f && tV < 0.420f) {
                        float aAtk = std::min(1.0f, tV / 0.003f);
                        float aDec = 1.0f / (1.0f + tV * 7.5f);
                        float fV = vTable[vIdx];
                        float vSig = (fastSin(kTwoPi * fV * tV) * 0.62f + fastSin(kTwoPi * (fV * 2.0f) * tV) * 0.24f) *
                                     aAtk * aDec * 0.42f;
                        float vPan = 0.26f + static_cast<float>(vIdx) * 0.24f;
                        arpL += vSig * (1.0f - vPan) * 1.40f;
                        arpR += vSig * vPan * 1.40f;
                    }
                }
                sampleL = fastTanh(((v.lpState + side) * v.env1 * 0.52f + arpL * v.env2) * 1.32f) * vAtk * envScale * v.panL;
                sampleR = fastTanh(((v.lpState - side) * v.env1 * 0.52f + arpR * v.env2) * 1.32f) * vAtk * envScale * v.panR;
                break;
            }
            // Standard modal + kinetic percussion / chime renderer
            if (v.sweepRate > 0.0f) {
                float rise = 1.0f + std::min(1.55f, v.elapsed * v.sweepRate);
                float vib = 1.0f + 0.028f * fastSin(v.elapsed * 70.0f);
                float pitchMul = rise * vib;
                v.phase1 = wrapTwoPi(v.phase1 + v.inc1 * pitchMul);
                v.phase2 = wrapTwoPi(v.phase2 + v.inc2 * pitchMul);
                v.phase3 = wrapTwoPi(v.phase3 + v.inc3 * pitchMul);
                if (v.inc4 > 0.0f) v.phase4 = wrapTwoPi(v.phase4 + v.inc4 * pitchMul);
            } else {
                v.phase1 = wrapTwoPi(v.phase1 + v.inc1);
                v.phase2 = wrapTwoPi(v.phase2 + v.inc2);
                v.phase3 = wrapTwoPi(v.phase3 + v.inc3);
                if (v.inc4 > 0.0f) v.phase4 = wrapTwoPi(v.phase4 + v.inc4);
            }

            float sample = (
                fastSin(v.phase1) * v.env1 +
                fastSin(v.phase2) * v.env2 +
                fastSin(v.phase3) * v.env3 +
                ((v.inc4 > 0.0f) ? (fastSin(v.phase4) * v.env4 * 0.72f) : 0.0f)
            ) * 0.50f;

            const bool isMetallicBallHit = (v.pair == MaterialPair::SteelBrassPin || v.pair == MaterialPair::SteelSteelBall);
            if ((v.elapsed < 0.0032f && !isPriorityAudioPair(v.pair)) ||
                (v.elapsed < 0.055f && v.pair == MaterialPair::GlassShatter)) {
                float win = (v.pair == MaterialPair::GlassShatter) ? 0.055f : 0.0032f;
                float clickEnv = 1.0f - (v.elapsed / win);
                float rawClick = fastNoise(v.noiseState);
                v.lpState = flushDenormal(v.lpState + 0.45f * (rawClick - v.lpState));
                float crispClick = isMetallicBallHit ? (rawClick - v.lpState * 0.65f) : rawClick;
                sample += crispClick * clickEnv * (win > 0.01f ? 0.50f : (isMetallicBallHit ? 0.48f : 0.30f));
            }

            sample *= envScale;
            sampleL = sample * v.panL;
            sampleR = sample * v.panR;
            break;
        }
    }

    outL += sampleL;
    outR += sampleR;

    v.env1 *= v.decay1;
    v.env2 *= v.decay2;
    v.env3 *= v.decay3;
    v.env4 *= v.decay4;
    v.elapsed += dt;
    if (v.elapsed >= v.duration || (v.env1 < 0.0007f && v.env2 < 0.0007f && v.env3 < 0.0007f)) {
        v.active = false;
    }
}

void AudioEngine::triggerBgmStep(int32_t mode, int32_t theme, int32_t step) {
    const int32_t bar = (step >> 4) & 3;
    const int32_t halfBar = (step >> 3) & 7;
    const int32_t beatStep = step & 15;
    const int32_t step64 = step & 63;

    // ========================================================================
    // Theme 0: ONIGAKARI_2 (Preserved iconic Eurobeat / Electro-Trance)
    // ========================================================================
    if (theme == 0) {
        if (mode == 1) {
            // Mode 1: SP_BATTLE (142 BPM dramatic D-minor heartbeat + tension string riser)
            if (beatStep == 0 || beatStep == 3 || beatStep == 8 || beatStep == 11) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 1.0f : 0.72f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.75f : 0.45f;
            }
            if ((beatStep & 1) == 0 || beatStep == 15) {
                bgm_.bassFreq = midiToHz(kBattleBassMidi[bar]);
                bgm_.bassEnv = (beatStep % 4 == 0) ? 0.92f : 0.65f;
                bgm_.bassFilterEnv = 0.85f;
            }
            if (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 14 || beatStep == 15) {
                bgm_.hatEnv = (beatStep == 15) ? 0.55f : 0.34f;
                bgm_.hatDecay = bgm_.dHatShaker;
            }
            if (beatStep == 0) {
                bgm_.padFreq1 = midiToHz(kBattleChordMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kBattleChordMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kBattleChordMidi[bar][2]);
                bgm_.padEnv = 0.85f;
            }
            if (beatStep >= 8 && (beatStep & 1) == 0) {
                int chordIdx = (beatStep - 8) / 2;
                int8_t note = kBattleChordMidi[bar][chordIdx % 3] + ((chordIdx >= 3) ? 12 : 0);
                bgm_.arpFreq = midiToHz(note);
                bgm_.arpEnv = 0.50f + static_cast<float>(bar) * 0.12f;
            }
        } else if (mode == 2) {
            // Mode 2: BONUS (168 BPM euphoric major Eurobeat / J-Anisong)
            if ((beatStep & 3) == 0) {
                bgm_.kickEnv = 1.0f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 0.90f;
            }
            if (beatStep == 4 || beatStep == 12) {
                bgm_.snareEnv = 0.72f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            if (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 14) {
                bgm_.hatEnv = 0.55f;
                bgm_.hatDecay = bgm_.dHatOpen;
            } else if ((beatStep & 1) == 1) {
                bgm_.hatEnv = 0.22f;
                bgm_.hatDecay = bgm_.dHatClosed;
            }
            if ((beatStep & 1) == 0) {
                int32_t bassMidi = kBonusBassMidi[bar] + ((beatStep & 2) ? 12 : 0);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep & 2) ? 0.92f : 0.75f;
                bgm_.bassFilterEnv = 1.0f;
            }
            int8_t leadMidi = kBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.95f;
                bgm_.leadAttackEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kBonusArpMidi[bar][beatStep & 3] + 12);
            bgm_.arpEnv = 0.42f;
        } else if (mode == 3) {
            // Mode 3: RUSH (176 BPM blazing adrenaline Electro-Trance!)
            if ((beatStep & 3) == 0) {
                bgm_.kickEnv = 1.05f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 0.95f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
                bgm_.snareEnv = 0.78f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            if (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 14) {
                bgm_.hatEnv = 0.60f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = 0.26f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kRushBassMidi[bar] + ((beatStep % 4 == 2) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.42f : 0.96f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.35f : 1.0f;

            int8_t leadMidi = kRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.0f;
                bgm_.leadAttackEnv = 1.0f;
            }
            int arpOctave = (beatStep & 4) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kRushArpMidi[bar][beatStep & 3] + arpOctave);
            bgm_.arpEnv = 0.48f;
        }
        return;
    }

    // ========================================================================
    // Theme 1: EVA_IMPACT (Heroic Orchestral / Industrial March & Brass-Fifth)
    // ========================================================================
    if (theme == 1) {
        if (mode == 1) {
            // 136 BPM Em -> C -> D -> B7 syncopated military march
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 1.05f : 0.78f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.72f : 0.40f;
            }
            // Punchy industrial snare on 2 & 4 + snare march roll on bar 3 end
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.88f : 0.62f;
                bgm_.snareDecay = bgm_.dSnareIndustrial;
            }
            if (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 14) {
                bgm_.hatEnv = 0.42f;
                bgm_.hatDecay = bgm_.dHatClosed;
            }
            // Heavy syncopated sub-bass pulse
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 10 || beatStep == 12 || beatStep == 14) {
                bgm_.bassFreq = midiToHz(kEvaBattleBassMidi[bar]);
                bgm_.bassEnv = (beatStep == 0 || beatStep == 8) ? 1.0f : 0.78f;
                bgm_.bassFilterEnv = 0.80f;
            }
            // Orchestral minor string pad
            if (beatStep == 0) {
                bgm_.padFreq1 = midiToHz(kEvaBattleChordMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kEvaBattleChordMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kEvaBattleChordMidi[bar][2]);
                bgm_.padEnv = 0.90f;
            }
            // Dramatic heroic brass-fifth horn stabs on beats 0 & 6
            if (beatStep == 0 || beatStep == 6) {
                int8_t stabNote = kEvaBattleChordMidi[bar][(beatStep == 0) ? 0 : 2] + 12;
                bgm_.leadFreq = midiToHz(stabNote);
                bgm_.leadEnv = (beatStep == 0) ? 0.80f : 0.64f;
                bgm_.leadAttackEnv = 1.0f;
            }
            if (beatStep >= 8 && (beatStep & 1) == 0) {
                int cIdx = (beatStep - 8) / 2;
                bgm_.arpFreq = midiToHz(kEvaBattleChordMidi[bar][cIdx % 3] + 12);
                bgm_.arpEnv = 0.42f + static_cast<float>(bar) * 0.10f;
            }
        } else if (mode == 2) {
            // 152 BPM Heroic minor->major lift: Em -> G -> A / C -> D
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 12 || beatStep == 14) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 1.05f : 0.80f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.82f : 0.50f;
            }
            // Cracking industrial snare on 2 & 4 + heroic military roll
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep >= 13)) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.92f : 0.58f;
                bgm_.snareDecay = bgm_.dSnareIndustrial;
            }
            if ((beatStep & 1) == 0) {
                bgm_.hatEnv = (beatStep & 2) ? 0.48f : 0.25f;
                bgm_.hatDecay = (beatStep & 2) ? bgm_.dHatOpen : bgm_.dHatClosed;
            }
            // Heavy industrial sub-bass pulse
            if (beatStep == 0 || beatStep == 2 || beatStep == 3 || beatStep == 6 ||
                beatStep == 8 || beatStep == 10 || beatStep == 12 || beatStep == 14) {
                int32_t bassMidi = kEvaBonusBassMidi[halfBar] + ((beatStep == 14) ? 12 : 0);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep == 0 || beatStep == 8) ? 1.0f : 0.80f;
                bgm_.bassFilterEnv = 0.92f;
            }
            // Soaring heroic brass-fifth lead
            int8_t leadMidi = kEvaBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.0f;
                bgm_.leadAttackEnv = 1.0f;
            }
            if ((beatStep & 1) == 0) {
                bgm_.arpFreq = midiToHz(kEvaBonusArpMidi[halfBar][(beatStep >> 1) & 3] + 12);
                bgm_.arpEnv = 0.42f;
            }
        } else if (mode == 3) {
            // 162 BPM Valkyrie Impact Rush: Em -> C -> D -> B7
            if ((beatStep & 1) == 0 || beatStep == 3 || beatStep == 11) {
                bool accent = (beatStep == 0 || beatStep == 6 || beatStep == 8 || beatStep == 12);
                bgm_.kickEnv = accent ? 1.08f : 0.72f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = accent ? 0.85f : 0.45f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = 0.96f;
                bgm_.snareDecay = bgm_.dSnareIndustrial;
            }
            bgm_.hatEnv = (beatStep & 2) ? 0.54f : 0.24f;
            bgm_.hatDecay = (beatStep & 2) ? bgm_.dHatOpenFast : bgm_.dHatTight;

            int32_t bassMidi = kEvaRushBassMidi[halfBar] + ((beatStep == 6 || beatStep == 14) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep & 1) ? 0.68f : 0.98f;
            bgm_.bassFilterEnv = (beatStep & 1) ? 0.55f : 1.0f;

            int8_t leadMidi = kEvaRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kEvaRushArpMidi[halfBar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = 0.44f;
        }
        return;
    }

    // ========================================================================
    // Theme 2: GARO_GOLD (Galloping Symphonic Metal / Gothic Choir Fanfare)
    // ========================================================================
    if (theme == 2) {
        // Galloping 16th-note double-kick pattern: X . X X | X . X X | X . X X | X . X X
        const bool isGallopKick = (beatStep % 4 != 1);
        if (mode == 1) {
            // 154 BPM Dark Royal Phrygian / Harmonic Minor Battle: Dm -> C -> Bb -> A7
            if (beatStep == 0 || beatStep == 2 || beatStep == 3 || beatStep == 4 ||
                beatStep == 8 || beatStep == 10 || beatStep == 11 || beatStep == 12 || beatStep == 14 || beatStep == 15) {
                bgm_.kickEnv = (beatStep % 4 == 0) ? 1.05f : 0.76f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep % 4 == 0) ? 0.65f : 0.30f;
            }
            if (beatStep == 4 || beatStep == 12) {
                bgm_.snareEnv = 0.84f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            if ((beatStep & 1) == 0) {
                bgm_.hatEnv = (beatStep % 4 == 0) ? 0.46f : 0.30f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            }
            // Palm-muted galloping metal pedal bass
            if (isGallopKick) {
                bgm_.bassFreq = midiToHz(kGaroBattleBassMidi[bar]);
                bgm_.bassEnv = (beatStep % 4 == 0) ? 1.0f : 0.80f;
                bgm_.bassFilterEnv = 0.95f;
            }
            if (beatStep == 0) {
                bgm_.padFreq1 = midiToHz(kGaroBattleChordMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kGaroBattleChordMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kGaroBattleChordMidi[bar][2]);
                bgm_.padEnv = 0.92f;
            }
            if ((beatStep & 1) == 0) {
                int8_t note = kGaroBattleChordMidi[bar][(beatStep >> 1) % 3] + ((beatStep >= 8) ? 12 : 0);
                bgm_.arpFreq = midiToHz(note);
                bgm_.arpEnv = 0.46f;
            }
        } else if (mode == 2) {
            // 174 BPM Epic Galloping Metal Bonus: Dm -> C -> Bb -> Gm -> A7
            if (isGallopKick) {
                bgm_.kickEnv = (beatStep % 4 == 0) ? 1.05f : 0.78f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep % 4 == 0) ? 0.68f : 0.32f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep >= 13)) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.88f : 0.62f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            if ((beatStep & 1) == 0) {
                bgm_.hatEnv = 0.48f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            }
            // Relentless galloping metal bass
            if (isGallopKick) {
                int32_t bassMidi = kGaroBonusBassMidi[halfBar] + ((beatStep == 14) ? 12 : 0);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep % 4 == 0) ? 1.0f : 0.84f;
                bgm_.bassFilterEnv = 1.0f;
            }
            // Gothic choir / symphonic metal pad undertone
            if (beatStep == 0) {
                bgm_.padFreq1 = midiToHz(kGaroBonusArpMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kGaroBonusArpMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kGaroBonusArpMidi[halfBar][2]);
                bgm_.padEnv = 0.62f;
            }
            int8_t leadMidi = kGaroBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.0f;
                bgm_.leadAttackEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kGaroBonusArpMidi[halfBar][beatStep & 3] + 12);
            bgm_.arpEnv = 0.44f;
        } else if (mode == 3) {
            // 182 BPM GOD SLAYER Blazing Double-Kick Symphonic Metal Rush
            if (isGallopKick || (bar == 3 && beatStep >= 12)) {
                bgm_.kickEnv = (beatStep % 4 == 0) ? 1.08f : 0.82f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep % 4 == 0) ? 0.72f : 0.35f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
                bgm_.snareEnv = 0.92f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            bgm_.hatEnv = ((beatStep & 1) == 0) ? 0.52f : 0.24f;
            bgm_.hatDecay = ((beatStep & 1) == 0) ? bgm_.dHatOpenFast : bgm_.dHatTight;

            int32_t bassMidi = kGaroRushBassMidi[halfBar] + ((beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = isGallopKick ? 0.98f : 0.50f;
            bgm_.bassFilterEnv = 1.0f;

            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kGaroRushArpMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kGaroRushArpMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kGaroRushArpMidi[halfBar][2]);
                bgm_.padEnv = 0.65f;
            }
            int8_t leadMidi = kGaroRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kGaroRushArpMidi[halfBar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = 0.48f;
        }
        return;
    }

    // ========================================================================
    // Theme 3: OCEAN_PARADISE (Sunny Tropical Steel-Drum / Marimba Samba)
    // ========================================================================
    if (theme == 3) {
        if (mode == 1) {
            // 132 BPM Upbeat Island Samba: C -> F -> G7 -> Am
            if (beatStep == 0 || beatStep == 3 || beatStep == 4 || beatStep == 8 || beatStep == 11 || beatStep == 12) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 0.92f : 0.64f;
                bgm_.kickPitchEnv = 0.85f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.40f : 0.20f;
            }
            // Tropical clave/rimshot syncopation
            if (beatStep == 3 || beatStep == 6 || beatStep == 10 || beatStep == 12) {
                bgm_.snareEnv = 0.56f;
                bgm_.snareDecay = bgm_.dSnareRim;
            }
            // Offbeat sunny tropical shaker on every 16th (accented on offbeat 8ths!)
            bgm_.hatEnv = (beatStep % 4 == 2) ? 0.64f : ((beatStep % 2 == 0) ? 0.34f : 0.22f);
            bgm_.hatDecay = bgm_.dHatShaker;

            // Warm bouncy samba bass (dotted-8th / quarter bounce)
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                int32_t bassMidi = kOceanBattleBassMidi[bar] + ((beatStep == 6 || beatStep == 14) ? 7 : 0);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep == 0 || beatStep == 8) ? 0.95f : 0.72f;
                bgm_.bassFilterEnv = 0.65f;
            }
            if (beatStep == 0) {
                bgm_.padFreq1 = midiToHz(kOceanChordMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kOceanChordMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kOceanChordMidi[bar][2]);
                bgm_.padEnv = 0.70f;
            }
            // Playful island marimba chord bounce
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 10 || beatStep == 14) {
                int8_t note = kOceanBonusArpMidi[bar][(beatStep / 3) & 3] + 12;
                bgm_.arpFreq = midiToHz(note);
                bgm_.arpEnv = 0.56f;
            }
        } else if (mode == 2) {
            // 150 BPM Sunny Ocean Fever Samba: C -> F -> G7 -> Am
            if (beatStep == 0 || beatStep == 3 || beatStep == 4 || beatStep == 7 ||
                beatStep == 8 || beatStep == 11 || beatStep == 12 || beatStep == 15) {
                bgm_.kickEnv = (beatStep % 4 == 0) ? 0.96f : 0.60f;
                bgm_.kickPitchEnv = 0.85f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep % 4 == 0) ? 0.45f : 0.20f;
            }
            // Crisp island rim/snare samba accent
            if (beatStep == 3 || beatStep == 6 || beatStep == 10 || beatStep == 12 || beatStep == 14) {
                bgm_.snareEnv = (beatStep == 12) ? 0.64f : 0.48f;
                bgm_.snareDecay = bgm_.dSnareRim;
            }
            // Driving offbeat tropical shaker
            bgm_.hatEnv = (beatStep % 4 == 2) ? 0.70f : ((beatStep & 1) == 0 ? 0.36f : 0.24f);
            bgm_.hatDecay = bgm_.dHatShaker;

            // Warm bouncy tropical bass (root -> 5th -> octave samba bounce!)
            if (beatStep == 0 || beatStep == 3 || beatStep == 4 || beatStep == 8 || beatStep == 11 || beatStep == 12) {
                int32_t offset = (beatStep == 3 || beatStep == 11) ? 7 : ((beatStep == 12) ? 12 : 0);
                bgm_.bassFreq = midiToHz(kOceanBattleBassMidi[bar] + offset);
                bgm_.bassEnv = (beatStep % 4 == 0) ? 0.96f : 0.76f;
                bgm_.bassFilterEnv = 0.70f;
            }
            // Bright sunny C-major pentatonic steel-drum / marimba-bell lead!
            int8_t leadMidi = kOceanBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.0f;
                bgm_.leadAttackEnv = 1.0f;
            }
            // Syncopated island chord strum arpeggio
            if (beatStep == 0 || beatStep == 2 || beatStep == 3 || beatStep == 6 ||
                beatStep == 8 || beatStep == 10 || beatStep == 11 || beatStep == 14) {
                bgm_.arpFreq = midiToHz(kOceanBonusArpMidi[bar][beatStep & 3] + 12);
                bgm_.arpEnv = 0.50f;
            }
        } else if (mode == 3) {
            // 160 BPM Carnival Lagoon Samba Rush: C -> Am -> F -> G7
            if (beatStep == 0 || beatStep == 3 || beatStep == 4 || beatStep == 7 ||
                beatStep == 8 || beatStep == 11 || beatStep == 12 || beatStep == 15) {
                bgm_.kickEnv = (beatStep % 4 == 0) ? 1.0f : 0.68f;
                bgm_.kickPitchEnv = 0.90f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep % 4 == 0) ? 0.50f : 0.22f;
            }
            if (beatStep == 2 || beatStep == 4 || beatStep == 7 || beatStep == 10 || beatStep == 12 || beatStep == 14) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.68f : 0.46f;
                bgm_.snareDecay = bgm_.dSnareRim;
            }
            bgm_.hatEnv = (beatStep % 4 == 2) ? 0.76f : ((beatStep & 1) == 0 ? 0.40f : 0.28f);
            bgm_.hatDecay = bgm_.dHatShaker;

            if ((beatStep & 1) == 0 || beatStep == 3 || beatStep == 11) {
                int32_t offset = (beatStep == 3 || beatStep == 11) ? 7 : ((beatStep & 2) ? 12 : 0);
                bgm_.bassFreq = midiToHz(kOceanRushBassMidi[bar] + offset);
                bgm_.bassEnv = (beatStep % 4 == 0) ? 0.96f : 0.78f;
                bgm_.bassFilterEnv = 0.76f;
            }
            int8_t leadMidi = kOceanRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kOceanRushArpMidi[bar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = 0.52f;
        }
        return;
    }

    // ========================================================================
    // Theme 4: NEON_CYBER (Hyper-Fast Vocaloid / J-Pop Cyber-Synth Trance)
    // ========================================================================
    if (theme == 4) {
        if (mode == 1) {
            // 156 BPM Cyber Battle: F#m -> D -> E -> C#m
            if ((beatStep & 3) == 0 || beatStep == 14) {
                bgm_.kickEnv = (beatStep == 14) ? 0.78f : 1.02f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 14) ? 0.55f : 0.96f;
            }
            if (beatStep == 4 || beatStep == 12) {
                bgm_.snareEnv = 0.76f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            bgm_.hatEnv = (beatStep % 4 == 2) ? 0.56f : 0.28f;
            bgm_.hatDecay = (beatStep % 4 == 2) ? bgm_.dHatOpenFast : bgm_.dHatTight;

            // Super-tight neon sidechain saw bass
            int32_t bassMidi = kCyberBattleBassMidi[bar] + ((beatStep & 1) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.52f : 0.98f;
            bgm_.bassFilterEnv = 1.0f;

            if (beatStep == 0) {
                bgm_.padFreq1 = midiToHz(kCyberBattleChordMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kCyberBattleChordMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kCyberBattleChordMidi[bar][2]);
                bgm_.padEnv = 0.78f;
            }
            // High-octave 16th cyber-arp shimmer
            bgm_.arpFreq = midiToHz(kCyberBattleChordMidi[bar][beatStep % 3] + ((beatStep & 2) ? 24 : 12));
            bgm_.arpEnv = 0.56f;
        } else if (mode == 2) {
            // 178 BPM Hyper-Catchy Vocaloid J-Pop Cyber Bonus: A -> E -> F#m -> D
            if ((beatStep & 3) == 0) {
                bgm_.kickEnv = 1.05f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 1.0f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 15)) {
                bgm_.snareEnv = 0.80f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.60f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = 0.28f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Super-tight pumping neon sidechain octave saw bass
            int32_t bassMidi = kCyberBonusBassMidi[bar] + ((beatStep & 1) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.38f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.40f : 1.0f;

            // Sparkling high-octave 16th Vocaloid synth-arp lead
            int8_t leadMidi = kCyberBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.98f;
                bgm_.leadAttackEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kCyberBonusArpMidi[bar][beatStep & 3] + ((beatStep & 2) ? 24 : 12));
            bgm_.arpEnv = 0.52f;
        } else if (mode == 3) {
            // 188 BPM Hyper-Speed Cyber-Trance Rush: F#m -> D -> A -> E
            if ((beatStep & 3) == 0 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = 1.08f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 1.0f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = 0.84f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            bgm_.hatEnv = (beatStep % 4 == 2) ? 0.64f : 0.30f;
            bgm_.hatDecay = (beatStep % 4 == 2) ? bgm_.dHatOpenFast : bgm_.dHatTight;

            int32_t bassMidi = kCyberRushBassMidi[bar] + ((beatStep % 4 == 1 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.34f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.35f : 1.0f;

            int8_t leadMidi = kCyberRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kCyberRushArpMidi[bar][beatStep & 3] + ((beatStep & 1) ? 24 : 12));
            bgm_.arpEnv = 0.56f;
        }
        return;
    }

    // ========================================================================
    // Theme 6: HAOU_FIST (164 BPM 80s Japanese Arena Hard-Rock / Heavy Metal)
    // ========================================================================
    if (theme == 6) {
        if (mode == 1) {
            // 164 BPM SP_BATTLE: Driving palm-muted E2-E2-G2-A2 / C2-D2-E2 riff + double-kick bursts
            const bool isKick = (beatStep == 0 || beatStep == 2 || beatStep == 3 ||
                                 beatStep == 6 || beatStep == 8 || beatStep == 10 ||
                                 beatStep == 11 || beatStep == 14 ||
                                 (bar == 3 && beatStep >= 12));
            if (isKick) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 1.06f : 0.80f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.72f : 0.36f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
                bgm_.snareEnv = 0.90f;
                bgm_.snareDecay = bgm_.dRockSnare;
            }
            if ((beatStep & 1) == 0) {
                const bool offbeat = ((beatStep & 2) != 0);
                bgm_.hatEnv = offbeat ? 0.50f : 0.34f;
                bgm_.hatDecay = offbeat ? bgm_.dHatOpenFast : bgm_.dHatTight;
            }
            // Driving palm-muted distorted power-chord bass/guitar chug
            bgm_.bassFreq = midiToHz(kHaouBattleBassMidi[step64]);
            bgm_.bassAccent = (beatStep == 0 || beatStep == 4 || beatStep == 8 || beatStep == 12 ||
                               (bar == 1 && (beatStep == 0 || beatStep == 4 || beatStep == 8)));
            bgm_.bassEnv = bgm_.bassAccent ? 1.02f : 0.78f;
            bgm_.bassFilterEnv = bgm_.bassAccent ? 1.0f : 0.42f;

            if ((beatStep & 3) == 0) {
                int32_t chordRoot = kHaouBattleBassMidi[step64];
                if (chordRoot > 47) chordRoot -= 12;
                bgm_.padFreq1 = midiToHz(chordRoot + 24);
                bgm_.padFreq2 = midiToHz(chordRoot + 31);
                bgm_.padFreq3 = midiToHz(chordRoot + 36);
                bgm_.padEnv = 0.84f;
            }
            int8_t leadMidi = kHaouBattleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.94f;
                bgm_.leadAttackEnv = 1.0f;
            }
            if ((beatStep & 1) == 0) {
                bgm_.arpFreq = midiToHz(kHaouArpMidi[bar][(beatStep >> 1) & 3] + 12);
                bgm_.arpEnv = 0.34f;
            }
        } else if (mode == 2) {
            // 168 BPM BONUS: Full arena hard-rock anthem with soaring E Aeolian/Dorian lead
            const bool isKick = (beatStep == 0 || beatStep == 1 || beatStep == 2 || beatStep == 3 ||
                                 beatStep == 6 || beatStep == 8 || beatStep == 9 || beatStep == 10 ||
                                 beatStep == 11 || beatStep == 14 ||
                                 ((bar == 1 || bar == 3) && beatStep >= 12));
            if (isKick) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 1.08f : 0.78f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.76f : 0.34f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.96f : 0.68f;
                bgm_.snareDecay = bgm_.dRockSnare;
            }
            if ((beatStep & 1) == 0) {
                bgm_.hatEnv = ((beatStep & 2) != 0) ? 0.56f : 0.36f;
                bgm_.hatDecay = ((beatStep & 2) != 0) ? bgm_.dHatOpenFast : bgm_.dHatTight;
            }
            bgm_.bassFreq = midiToHz(kHaouBonusBassMidi[step64]);
            bgm_.bassAccent = ((beatStep & 3) == 0);
            bgm_.bassEnv = bgm_.bassAccent ? 1.02f : 0.80f;
            bgm_.bassFilterEnv = bgm_.bassAccent ? 1.0f : 0.45f;

            if ((beatStep & 3) == 0) {
                int32_t chordRoot = kHaouBonusBassMidi[step64];
                if (chordRoot > 47) chordRoot -= 12;
                bgm_.padFreq1 = midiToHz(chordRoot + 24);
                bgm_.padFreq2 = midiToHz(chordRoot + 31);
                bgm_.padFreq3 = midiToHz(chordRoot + 36);
                bgm_.padEnv = 0.58f;
            }
            int8_t leadMidi = kHaouBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kHaouArpMidi[bar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = 0.38f;
        } else if (mode == 3) {
            // 178 BPM RUSH: Relentless 16th double-kick battle frenzy & high-octave lead
            const bool isKick = (beatStep != 4 && beatStep != 5 && beatStep != 12 && beatStep != 13) ||
                                (bar == 3 && beatStep >= 13);
            if (isKick) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 1.08f : 0.80f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.78f : 0.32f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
                bgm_.snareEnv = 1.0f;
                bgm_.snareDecay = bgm_.dRockSnare;
            }
            bgm_.hatEnv = ((beatStep & 1) == 0) ? 0.58f : 0.28f;
            bgm_.hatDecay = ((beatStep & 1) == 0) ? bgm_.dHatOpenFast : bgm_.dHatTight;

            bgm_.bassFreq = midiToHz(kHaouRushBassMidi[step64]);
            bgm_.bassAccent = ((beatStep & 3) == 0 || (beatStep & 3) == 3);
            bgm_.bassEnv = bgm_.bassAccent ? 1.02f : 0.84f;
            bgm_.bassFilterEnv = bgm_.bassAccent ? 1.0f : 0.52f;

            if ((beatStep & 3) == 0) {
                int32_t chordRoot = kHaouRushBassMidi[step64];
                if (chordRoot > 47) chordRoot -= 12;
                bgm_.padFreq1 = midiToHz(chordRoot + 24);
                bgm_.padFreq2 = midiToHz(chordRoot + 31);
                bgm_.padFreq3 = midiToHz(chordRoot + 36);
                bgm_.padEnv = 0.62f;
            }
            int8_t leadMidi = kHaouRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kHaouArpMidi[bar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = 0.42f;
        }
        return;
    }

    // ========================================================================
    // Theme 7: LUPIN_FUNK (Tokyo-Parlor Phantom Acid-Jazz / Funk Horn Big-Band)
    // ========================================================================
    if (theme == 7) {
        const int8_t* bassTbl = kLupinIdleBassMidi;
        const int8_t* leadTbl = kLupinIdleLeadMidi;
        const int8_t* harmTbl = kLupinIdleHarmMidi;
        const int8_t (*rhodesTbl)[3] = kLupinIdleRhodesMidi;
        if (mode == 1) {
            bassTbl = kLupinBattleBassMidi;
            leadTbl = kLupinBattleLeadMidi;
            harmTbl = kLupinBattleHarmMidi;
            rhodesTbl = kLupinBattleRhodesMidi;
        } else if (mode == 2) {
            bassTbl = kLupinBonusBassMidi;
            leadTbl = kLupinBonusLeadMidi;
            harmTbl = kLupinBonusHarmMidi;
            rhodesTbl = kLupinBonusRhodesMidi;
        } else if (mode == 3) {
            bassTbl = kLupinRushBassMidi;
            leadTbl = kLupinRushLeadMidi;
            harmTbl = kLupinRushHarmMidi;
            rhodesTbl = kLupinRushRhodesMidi;
        }

        // 1. Punchy syncopated funk kick
        bool isKick = false;
        if (mode == 0) {
            isKick = (beatStep == 0 || beatStep == 6 || beatStep == 10 || (bar == 3 && beatStep == 14));
        } else if (mode == 1) {
            isKick = (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 10 || beatStep == 14);
        } else if (mode == 2) {
            isKick = (beatStep == 0 || beatStep == 6 || beatStep == 8 || beatStep == 10 || beatStep == 14);
        } else {
            isKick = (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 10 || beatStep == 14);
        }
        if (isKick) {
            const bool downbeat = (beatStep == 0 || beatStep == 8);
            bgm_.kickEnv = downbeat ? ((mode == 0) ? 0.90f : 1.02f) : ((mode == 0) ? 0.68f : 0.80f);
            bgm_.kickPitchEnv = 0.96f;
            bgm_.kickPhase = 0.0f;
            bgm_.sidechainEnv = downbeat ? 0.38f : 0.20f;
        }

        // 2. Cracking funk snare on 2 & 4 + crisp syncopated ghost notes + bar-3 big-band fill
        const bool isBackbeat = (beatStep == 4 || beatStep == 12);
        const bool isGhost = (beatStep == 7 || beatStep == 15);
        const bool isFill = (bar == 3 && mode >= 2 && (beatStep == 14 || beatStep == 15));
        if (isBackbeat || isGhost || isFill) {
            float snareBase = (mode == 0) ? 0.72f : ((mode == 3) ? 0.96f : 0.86f);
            bgm_.snareEnv = isBackbeat ? snareBase : (isFill ? (snareBase * 0.72f) : (snareBase * 0.34f));
            bgm_.snareDecay = bgm_.dFunkSnare;
            bgm_.funkSnareToneEnv = isBackbeat ? 0.82f : (isFill ? 0.56f : 0.24f);
            bgm_.funkSnareTonePhase = 0.0f;
        }

        // 3. Crisp swung jazz-funk ride cymbal ("ting, ting-a-ting") + tight 16th hi-hat groove
        const bool isRideHit = (beatStep == 0 || beatStep == 4 || beatStep == 6 ||
                                beatStep == 8 || beatStep == 12 || beatStep == 14) ||
                               (mode == 3 && (beatStep == 2 || beatStep == 10));
        if (isRideHit) {
            const bool isSkip = (beatStep == 6 || beatStep == 14);
            const float rideScale = (mode == 0) ? 0.68f : ((mode == 3) ? 1.0f : 0.86f);
            bgm_.funkRideEnv = (isSkip ? 0.56f : ((beatStep == 4 || beatStep == 12) ? 0.84f : 0.72f)) * rideScale;
        }
        // Tight 16th funk hi-hat pocket on every step
        const bool isOpenHat = (beatStep == 2 || beatStep == 10) && (mode >= 1);
        bgm_.hatEnv = isOpenHat ? 0.50f : (((beatStep & 1) == 0) ? 0.34f : 0.20f);
        if (mode == 0) bgm_.hatEnv *= 0.78f;
        bgm_.hatDecay = isOpenHat ? bgm_.dHatOpenFast : bgm_.dHatTight;

        // 4. Punchy slap-bass syncopated funk line (warm fundamental + snappy 2nd/3rd slap pop!)
        int8_t bassMidi = bassTbl[step64];
        if (bassMidi > 0) {
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassAccent = (bassMidi >= 46 || beatStep == 3 || beatStep == 7 || beatStep == 11 || beatStep == 14);
            bgm_.bassEnv = bgm_.bassAccent ? 1.0f : 0.88f;
            bgm_.bassFilterEnv = bgm_.bassAccent ? 1.0f : 0.68f;
        }

        // 5. Iconic Phantom brass horn section stabs (syncopated minor-7th / sharp-9th horn riffs!)
        int8_t leadMidi = leadTbl[step64];
        if (leadMidi > 0) {
            bgm_.leadFreq = midiToHz(leadMidi);
            int8_t harmMidi = harmTbl[step64];
            bgm_.hornHarmonyFreq = (harmMidi > 0) ? midiToHz(harmMidi) : (bgm_.leadFreq * 0.7491535f);
            bgm_.leadEnv = (mode == 0) ? 0.78f : ((mode == 1) ? 0.92f : ((mode == 2) ? 1.0f : 1.06f));
            bgm_.leadAttackEnv = 1.0f;
            int8_t next1 = leadTbl[(step64 + 1) & 63];
            int8_t next2 = leadTbl[(step64 + 2) & 63];
            bgm_.hornStabShort = (next1 > 0 || next2 > 0 || (mode == 0 && beatStep != 0));
        }

        // 6. Shimmering Rhodes electric piano chord voicings on the off-beats!
        const bool isRhodesOffbeat = (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 14) ||
                                     (mode >= 2 && bar >= 2 && beatStep == 3);
        if (isRhodesOffbeat) {
            bgm_.padFreq1 = midiToHz(rhodesTbl[halfBar][0]);
            bgm_.padFreq2 = midiToHz(rhodesTbl[halfBar][1]);
            bgm_.padFreq3 = midiToHz(rhodesTbl[halfBar][2]);
            bgm_.padEnv = (beatStep == 2 || beatStep == 10) ? 0.90f : 0.74f;
            bgm_.rhodesTineEnv = 1.0f;
        }
        return;
    }

    // ========================================================================
    // Theme 8: SENGOKU_ZAN (戦国和ロック / Shamisen + O-Daiko + Shakuhachi Metal-Rock)
    // ========================================================================
    if (theme == 8) {
        const int8_t* bassTbl = kSengokuIdleBassMidi;
        const int8_t* shamTbl = kSengokuIdleShamMidi;
        const int8_t* fluteTbl = kSengokuIdleFluteMidi;
        if (mode == 1) {
            bassTbl = kSengokuBattleBassMidi;
            shamTbl = kSengokuBattleShamMidi;
            fluteTbl = kSengokuBattleFluteMidi;
        } else if (mode == 2) {
            bassTbl = kSengokuBonusBassMidi;
            shamTbl = kSengokuBonusShamMidi;
            fluteTbl = kSengokuBonusFluteMidi;
        } else if (mode == 3) {
            bassTbl = kSengokuRushBassMidi;
            shamTbl = kSengokuRushShamMidi;
            fluteTbl = kSengokuRushFluteMidi;
        }

        // 1. Thunderous 52 Hz O-Daiko War Drum (大太鼓)
        bool isOdaiko = false;
        if (mode == 0) {
            // Moonlit festival stride: "ド・ドン… ド・ドン…"
            isOdaiko = (beatStep == 0 || beatStep == 3 || beatStep == 8 || beatStep == 11 ||
                        (bar == 3 && beatStep == 14));
        } else if (mode == 1) {
            // Samurai duel war-drum march
            isOdaiko = (beatStep == 0 || beatStep == 2 || beatStep == 3 || beatStep == 8 ||
                        beatStep == 10 || beatStep == 11 || (bar == 3 && beatStep >= 13));
        } else if (mode == 2) {
            // Heroic FEVER battle drum drive
            isOdaiko = (beatStep == 0 || beatStep == 2 || beatStep == 3 || beatStep == 6 ||
                        beatStep == 8 || beatStep == 10 || beatStep == 11 || beatStep == 14 ||
                        (bar == 3 && beatStep >= 12));
        } else {
            // 天下無双 RUSH blazing double-strike war-drum barrage!
            isOdaiko = (beatStep != 4 && beatStep != 5 && beatStep != 12 && beatStep != 13) ||
                       (bar == 3 && beatStep >= 13);
        }
        if (isOdaiko) {
            const bool strongBeat = (beatStep == 0 || beatStep == 8);
            bgm_.kickEnv = strongBeat ? ((mode == 0) ? 0.96f : 1.08f) : ((mode == 0) ? 0.74f : 0.84f);
            bgm_.kickPitchEnv = 1.0f;
            bgm_.kickPhase = 0.0f;
            bgm_.sengokuTaikoHitEnv = strongBeat ? 1.0f : 0.72f;
            bgm_.sidechainEnv = strongBeat ? ((mode == 0) ? 0.28f : 0.44f) : 0.20f;
        }

        // 2. Crisp Shime-Daiko (締太鼓) backbeat & bar-3 festival roll
        const bool isShimeMain = (beatStep == 4 || beatStep == 12);
        const bool isShimeRoll = (bar == 3 && mode >= 1 && (beatStep == 14 || beatStep == 15)) ||
                                 (mode == 3 && (beatStep == 7 || beatStep == 15));
        if (isShimeMain || isShimeRoll) {
            float shimeScale = (mode == 0) ? 0.68f : ((mode == 3) ? 1.0f : 0.88f);
            bgm_.sengokuShimeEnv = isShimeMain ? shimeScale : (shimeScale * 0.72f);
            bgm_.sengokuShimePitchEnv = 1.0f;
            bgm_.sengokuShimePhase = 0.0f;
            bgm_.snareEnv = isShimeMain ? (shimeScale * 0.82f) : (shimeScale * 0.56f);
            bgm_.snareDecay = bgm_.dSengokuShime;
        }

        // 3. Crisp high-pitched wooden rim "ka-ka!" (縁打ち) accents
        bool isRim = false;
        if (mode == 0) {
            isRim = (beatStep == 6 || beatStep == 7 || beatStep == 14 || beatStep == 15);
        } else if (mode == 1) {
            isRim = (beatStep == 5 || beatStep == 6 || beatStep == 13 || beatStep == 14);
        } else {
            isRim = (beatStep == 2 || beatStep == 6 || beatStep == 7 || beatStep == 10 || beatStep == 14 || beatStep == 15);
        }
        if (isRim) {
            bgm_.sengokuRimEnv = (beatStep == 6 || beatStep == 14) ? 0.92f : 0.74f;
            bgm_.sengokuRimFlip = !bgm_.sengokuRimFlip;
        }
        // Subtle crisp metal-rock hi-hat shimmer in SP/FEVER/RUSH
        if (mode >= 1 && ((beatStep & 1) == 0)) {
            const bool offHat = ((beatStep & 2) != 0);
            bgm_.hatEnv = offHat ? ((mode == 3) ? 0.42f : 0.34f) : 0.22f;
            bgm_.hatDecay = offHat ? bgm_.dHatOpenFast : bgm_.dHatTight;
        }

        // 4. Heavy Wa-Rock D5 / Bb5 / C5 / A5 Distorted Power-Chord Chug
        int8_t bassMidi = bassTbl[step64];
        if (bassMidi > 0) {
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassAccent = (beatStep == 0 || beatStep == 8 || bassMidi >= 45 ||
                               (mode == 0 && (beatStep == 3 || beatStep == 11)));
            bgm_.bassEnv = bgm_.bassAccent ? ((mode == 0) ? 0.88f : 1.02f) : 0.80f;
            bgm_.bassFilterEnv = bgm_.bassAccent ? 1.0f : 0.46f;
        }

        // 5. Tsugaru Shamisen (津軽三味線) Rapid Driving D-Hirajoshi Arpeggios & Suri Bends!
        int8_t shamMidi = shamTbl[step64];
        if (shamMidi > 0) {
            bgm_.sengokuShamFreq = midiToHz(shamMidi);
            const bool accentedPluck = ((beatStep & 3) == 0 || beatStep == 6 || beatStep == 14);
            bgm_.sengokuShamEnv = accentedPluck ? 1.0f : 0.82f;
            bgm_.sengokuBachiEnv = accentedPluck ? 1.0f : 0.72f;
            bgm_.sengokuBachiPhase = 0.0f;
            // Classic Tsugaru Shamisen upward half-step suri bend into F (65/77/89) or Bb (70/82/94)
            const int32_t pc = shamMidi % 12;
            if ((pc == 5 || pc == 10) && ((beatStep & 1) == 0)) {
                bgm_.sengokuShamBendEnv = 1.0f;
                bgm_.sengokuShamBendRatio = -0.0561f;  // ~1 semitone upward slide
            } else {
                bgm_.sengokuShamBendEnv = 0.0f;
                bgm_.sengokuShamBendRatio = 0.0f;
            }
        }

        // 6. Breathy Shakuhachi Flute (尺八) Soaring D-Hirajoshi Lead!
        int8_t fluteMidi = fluteTbl[step64];
        if (fluteMidi > 0) {
            bgm_.leadFreq = midiToHz(fluteMidi);
            bgm_.leadEnv = (mode == 0) ? 0.84f : ((mode == 1) ? 0.96f : ((mode == 2) ? 1.02f : 1.06f));
            bgm_.leadAttackEnv = 1.0f;
        }
        return;
    }

    // ========================================================================
    // Theme 9: STELLAR_ANGEL (聖堂交響 / Cathedral Pipe Organ + Angelic Choir + Baroque-Trance!)
    // ========================================================================
    if (theme == 9) {
        if (mode == 0) {
            // Mode 0: 136 BPM Serene Cathedral Organ & Harp Arpeggio (Emaj9 -> C#m7 -> Aadd9 -> B11)
            if (beatStep == 0 || beatStep == 8) {
                bgm_.bassFreq = midiToHz(kStellarMajorBassMidi[bar]);
                bgm_.bassEnv = (beatStep == 0) ? 0.88f : 0.62f;
                bgm_.bassFilterEnv = 0.55f;
            }
            if (beatStep == 0) {
                bgm_.padFreq1 = midiToHz(kStellarMajorChoirMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kStellarMajorChoirMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kStellarMajorChoirMidi[bar][2]);
                bgm_.padEnv = 0.86f;
            }
            int8_t organMidi = kStellarIdleOrganMidi[step64];
            if (organMidi > 0) {
                bgm_.leadFreq = midiToHz(organMidi);
                bgm_.leadEnv = 0.84f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.stellarChiffEnv = 0.72f;
            }
            // Serene sparkling 8th-note crystalline celestial harp arpeggios
            if ((beatStep & 1) == 0) {
                int harpIdx = (beatStep >> 1) & 7;
                bgm_.arpFreq = midiToHz(kStellarMajorHarpMidi[bar][harpIdx]);
                bgm_.arpEnv = (beatStep == 0 || beatStep == 8) ? 0.76f : 0.58f;
                bgm_.stellarHarpBrightEnv = 0.88f;
                bgm_.stellarHarpPanStep = harpIdx;
            }
        } else if (mode == 1) {
            // Mode 1: 150 BPM Archangel Duel Baroque Fugue (C#m -> A -> F#m -> G#7)
            if (beatStep == 0 || beatStep == 4 || beatStep == 8 || beatStep == 12 ||
                (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                const bool down = (beatStep == 0 || beatStep == 8);
                bgm_.kickEnv = down ? 0.96f : 0.72f;
                bgm_.kickPitchEnv = 0.90f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = down ? 0.50f : 0.25f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 15)) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.68f : 0.52f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            if ((beatStep & 1) == 0) {
                bgm_.hatEnv = ((beatStep & 2) != 0) ? 0.42f : 0.24f;
                bgm_.hatDecay = ((beatStep & 2) != 0) ? bgm_.dHatOpenFast : bgm_.dHatTight;
            }
            int8_t bassMidi = kStellarBattleBassMidi[step64];
            if (bassMidi > 0) {
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep == 0 || beatStep == 8) ? 0.96f : 0.78f;
                bgm_.bassFilterEnv = 0.85f;
            }
            if (beatStep == 0) {
                bgm_.padFreq1 = midiToHz(kStellarBattleChoirMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kStellarBattleChoirMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kStellarBattleChoirMidi[bar][2]);
                bgm_.padEnv = 0.84f;
            }
            int8_t organMidi = kStellarBattleOrganMidi[step64];
            if (organMidi > 0) {
                bgm_.leadFreq = midiToHz(organMidi);
                bgm_.leadEnv = 0.98f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.stellarChiffEnv = 0.92f;
            }
            // Driving 16th-note Baroque fugue harp ostinato
            bgm_.arpFreq = midiToHz(kStellarBattleHarpMidi[bar][beatStep & 7]);
            bgm_.arpEnv = ((beatStep & 3) == 0) ? 0.68f : 0.48f;
            bgm_.stellarHarpBrightEnv = 0.95f;
            bgm_.stellarHarpPanStep = beatStep & 7;
        } else if (mode == 2) {
            // Mode 2: 162 BPM Heaven's Blessing FEVER (E-Major Baroque-Trance: Emaj9 -> C#m7 -> Aadd9 -> B11)
            if ((beatStep & 3) == 0) {
                bgm_.kickEnv = 1.04f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 0.95f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
                bgm_.snareEnv = 0.76f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.58f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 0) ? 0.24f : 0.30f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Rolling sidechained uplifting octave trance bass
            int32_t bassMidi = kStellarMajorBassMidi[bar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.36f : 0.98f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.40f : 1.0f;

            if (beatStep == 0) {
                bgm_.padFreq1 = midiToHz(kStellarMajorChoirMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kStellarMajorChoirMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kStellarMajorChoirMidi[bar][2]);
                bgm_.padEnv = 0.88f;
            }
            int8_t organMidi = kStellarBonusOrganMidi[step64];
            if (organMidi > 0) {
                bgm_.leadFreq = midiToHz(organMidi);
                bgm_.leadEnv = 1.0f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.stellarChiffEnv = 0.95f;
            }
            // Cascading 16th-note crystalline harp & uplifting trance pluck!
            int harpOct = (beatStep >= 8) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kStellarMajorHarpMidi[bar][beatStep & 7] + harpOct);
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.72f : 0.56f;
            bgm_.stellarHarpBrightEnv = 1.0f;
            bgm_.stellarHarpPanStep = beatStep & 7;
        } else if (mode == 3) {
            // Mode 3: 168 BPM STELLAR INFINITY 88% RUSH Euphoric Trance!
            if ((beatStep & 3) == 0 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = 1.08f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 1.0f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = 0.82f;
                bgm_.snareDecay = bgm_.dSnareNorm;
            }
            // Bright shimmering euphoric 16th hi-hats
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.66f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.36f : 0.24f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Blazing sidechained 16th euphoric uplifting trance bass
            int32_t bassMidi = kStellarMajorBassMidi[bar] + ((beatStep % 4 == 1 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.32f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.36f : 1.0f;

            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kStellarRushChoirMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kStellarRushChoirMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kStellarRushChoirMidi[bar][2]);
                bgm_.padEnv = 0.92f;
            }
            int8_t organMidi = kStellarRushOrganMidi[step64];
            if (organMidi > 0) {
                bgm_.leadFreq = midiToHz(organMidi);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.stellarChiffEnv = 1.0f;
            }
            // Sparkling high-octave 16th celestial harp + uplifting trance pluck cascade!
            int harpOct = (beatStep & 4) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kStellarMajorHarpMidi[bar][beatStep & 7] + harpOct);
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.78f : 0.62f;
            bgm_.stellarHarpBrightEnv = 1.0f;
            bgm_.stellarHarpPanStep = beatStep & 7;
        }
        return;
    }

    // ========================================================================
    // Theme 13: PHARAOH_SWING (ファラオ楽団 / 132-172 BPM Exotic Egyptian Hijaz Big-Band Swing & Oud Jazz!)
    // ========================================================================
    if (theme == 13) {
        const int32_t walkIdx = (bar << 2) | (beatStep >> 2);
        if (mode == 0) {
            // Mode 0: 132 BPM Royal Temple Lounge Swing (D Hijaz warm brass mute chords + plucked oud motif + walking double bass)
            if (beatStep == 0 || beatStep == 8) {
                bgm_.kickEnv = (beatStep == 0) ? 0.80f : 0.66f;
                bgm_.kickPitchEnv = 0.78f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 0.24f;
            }
            // Soft lounge Darbuka Maqsoum pulse (Doum on 0/6, Tek on 4/10/14)
            if (beatStep == 0 || beatStep == 6 || beatStep == 4 || beatStep == 10 || beatStep == 14) {
                const bool isTek = (beatStep == 4 || beatStep == 10 || beatStep == 14);
                bgm_.pharaohDarbukaIsTek = isTek;
                bgm_.pharaohDarbukaEnv = isTek ? 0.50f : 0.62f;
                bgm_.pharaohDarbukaPitchEnv = 0.90f;
                bgm_.pharaohDarbukaPhase = 0.0f;
                bgm_.pharaohDarbukaFlip = !bgm_.pharaohDarbukaFlip;
            }
            // Soft brushed jazz snare on beats 2 & 4
            if (beatStep == 4 || beatStep == 12) {
                bgm_.snareEnv = 0.56f;
                bgm_.snareDecay = bgm_.dPharaohSnare;
                bgm_.pharaohSnareToneEnv = 0.42f;
                bgm_.pharaohSnareTonePhase = 0.0f;
            }
            // Classic lounge swing ride ("spang-spang-a-lang") + hi-hat foot chick on 2 & 4
            if (beatStep == 0 || beatStep == 4 || beatStep == 6 || beatStep == 8 || beatStep == 12 || beatStep == 14) {
                const bool isSkip = (beatStep == 6 || beatStep == 14);
                bgm_.pharaohRideEnv = isSkip ? 0.50f : ((beatStep == 4 || beatStep == 12) ? 0.72f : 0.60f);
                bgm_.pharaohRideDecay = isSkip ? bgm_.dPharaohRideSkip : bgm_.dPharaohRideOpen;
            }
            if (beatStep == 4 || beatStep == 12) {
                bgm_.hatEnv = 0.34f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Walking upright double-bass on every quarter note
            if ((beatStep & 3) == 0) {
                bgm_.bassFreq = midiToHz(kPharaohIdleWalkBass[walkIdx]);
                bgm_.bassEnv = (beatStep == 0 || beatStep == 8) ? 0.94f : 0.82f;
                bgm_.bassFilterEnv = 0.80f;
            }
            // Warm muted brass lounge chords (D Hijaz -> EbMaj7 -> Gm7 -> D7b9)
            if (beatStep == 0 || beatStep == 6 || beatStep == 10) {
                bgm_.padFreq1 = midiToHz(kPharaohIdleChordMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kPharaohIdleChordMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kPharaohIdleChordMidi[bar][2]);
                bgm_.padEnv = (beatStep == 0) ? 0.86f : 0.68f;
                bgm_.pharaohChordBrightEnv = (beatStep == 0) ? 0.82f : 0.68f;
            }
            // Subtle warm muted brass horn calls answering the oud motif
            int8_t hornMidi = kPharaohIdleHornMidi[step64];
            if (hornMidi > 0) {
                bgm_.leadFreq = midiToHz(hornMidi);
                int8_t harmMidi = kPharaohIdleHornHarmMidi[step64];
                bgm_.pharaohHornHarmFreq = (harmMidi > 0) ? midiToHz(harmMidi) : (bgm_.leadFreq * 0.7491535f);
                bgm_.leadEnv = 0.74f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.pharaohHornMuted = true;
                bgm_.pharaohHornStabShort = (beatStep != 0);
            }
            // Lyrical plucked double-course Oud Hijaz motif!
            int8_t oudMidi = kPharaohIdleOudMidi[step64];
            if (oudMidi > 0) {
                bgm_.arpFreq = midiToHz(oudMidi);
                bgm_.arpEnv = (beatStep == 0 || beatStep == 8) ? 0.84f : 0.70f;
                bgm_.pharaohOudBrightEnv = 0.90f;
                bgm_.pharaohOudPluckEnv = 0.88f;
                const int32_t pc = oudMidi % 12;
                if ((pc == 3 || pc == 6) && ((beatStep & 3) == 2)) {
                    bgm_.pharaohOudBendEnv = 1.0f;
                    bgm_.pharaohOudBendRatio = -0.0285f;  // Subtle exotic quarter-tone Hijaz slide
                } else {
                    bgm_.pharaohOudBendEnv = 0.0f;
                    bgm_.pharaohOudBendRatio = 0.0f;
                }
                bgm_.pharaohOudPanStep = (beatStep >> 1) & 7;
            }
        } else if (mode == 1) {
            // Mode 1: 146 BPM Kruun Suspense Swing (Rising chromatic Hijaz brass stabs + rimshot/darbuka pulse + oud tremolo!)
            if (beatStep == 0 || beatStep == 6 || beatStep == 8 || beatStep == 14) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 0.92f : 0.70f;
                bgm_.kickPitchEnv = 0.90f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.34f : 0.20f;
            }
            // Driving Egyptian Baladi / Maqsoum Darbuka pulse (Doum on 0/3/8, crisp Tek/Ka on 2/6/10/12/14)
            const bool isDoum = (beatStep == 0 || beatStep == 3 || beatStep == 8);
            const bool isTek = (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 12 || beatStep == 14 ||
                                (bar == 3 && beatStep == 15));
            if (isDoum || isTek) {
                bgm_.pharaohDarbukaIsTek = !isDoum;
                bgm_.pharaohDarbukaEnv = isDoum ? 0.88f : 0.78f;
                bgm_.pharaohDarbukaPitchEnv = 1.0f;
                bgm_.pharaohDarbukaPhase = 0.0f;
                bgm_.pharaohDarbukaFlip = !bgm_.pharaohDarbukaFlip;
            }
            // Crisp Kruun suspense snare rimshots on 2 & 4 + accelerating bar-3 rimshot roll!
            const bool isRimMain = (beatStep == 4 || beatStep == 12);
            const bool isRimRoll = (bar == 3 && (beatStep == 13 || beatStep == 14 || beatStep == 15));
            if (isRimMain || isRimRoll) {
                bgm_.pharaohRimEnv = isRimMain ? 0.96f : (0.64f + static_cast<float>(beatStep - 13) * 0.10f);
                bgm_.snareEnv = isRimMain ? 0.70f : 0.52f;
                bgm_.snareDecay = bgm_.dPharaohSnare;
                bgm_.pharaohSnareToneEnv = isRimMain ? 0.62f : 0.44f;
                bgm_.pharaohSnareTonePhase = 0.0f;
            }
            // Tense swung ride cymbal + crisp hi-hat chick on 2 & 4
            if (beatStep == 0 || beatStep == 4 || beatStep == 6 || beatStep == 8 || beatStep == 12 || beatStep == 14) {
                const bool isSkip = (beatStep == 6 || beatStep == 14);
                bgm_.pharaohRideEnv = isSkip ? 0.58f : ((beatStep == 4 || beatStep == 12) ? 0.80f : 0.66f);
                bgm_.pharaohRideDecay = isSkip ? bgm_.dPharaohRideSkip : bgm_.dPharaohRideOpen;
            }
            if (beatStep == 4 || beatStep == 12) {
                bgm_.hatEnv = 0.44f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Prowling chromatic walking upright bass
            if ((beatStep & 3) == 0 || beatStep == 14) {
                int32_t bassMidi = kPharaohBattleWalkBass[walkIdx] + ((beatStep == 14) ? 12 : 0);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep == 14) ? 0.62f : ((beatStep == 0 || beatStep == 8) ? 0.96f : 0.86f);
                bgm_.bassFilterEnv = 0.88f;
            }
            // Tense muted brass chord punches on 0, 6, 12
            if (beatStep == 0 || beatStep == 6 || beatStep == 12) {
                bgm_.padFreq1 = midiToHz(kPharaohBattleChordMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kPharaohBattleChordMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kPharaohBattleChordMidi[bar][2]);
                bgm_.padEnv = (beatStep == 0) ? 0.88f : 0.76f;
                bgm_.pharaohChordBrightEnv = 0.95f;
            }
            // Rising chromatic Hijaz brass stabs (muted bars 0..2 -> blazing open brass on bar 3 climax!)
            int8_t hornMidi = kPharaohBattleHornMidi[step64];
            if (hornMidi > 0) {
                bgm_.leadFreq = midiToHz(hornMidi);
                int8_t harmMidi = kPharaohBattleHornHarmMidi[step64];
                bgm_.pharaohHornHarmFreq = (harmMidi > 0) ? midiToHz(harmMidi) : (bgm_.leadFreq * 0.7491535f);
                bgm_.leadEnv = 0.94f + static_cast<float>(bar) * 0.03f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.pharaohHornMuted = (bar < 3);
                bgm_.pharaohHornStabShort = true;
            }
            // Relentless 16th-note Egyptian Oud Tremolo!
            int8_t oudMidi = kPharaohBattleOudTremMidi[step64];
            if (oudMidi > 0) {
                bgm_.arpFreq = midiToHz(oudMidi);
                bgm_.arpEnv = ((beatStep & 1) == 0) ? 0.78f : 0.60f;
                bgm_.pharaohOudBrightEnv = ((beatStep & 1) == 0) ? 0.96f : 0.78f;
                bgm_.pharaohOudPluckEnv = ((beatStep & 1) == 0) ? 0.92f : 0.66f;
                bgm_.pharaohOudBendEnv = 0.0f;
                bgm_.pharaohOudBendRatio = 0.0f;
                bgm_.pharaohOudPanStep = beatStep & 7;
            }
        } else if (mode == 2) {
            // Mode 2: 160 BPM 16R Pharaoh Big-Band BONUS (Full swinging brass horn section + walking bass + swing ride + oud counter-arp!)
            if (beatStep == 0 || beatStep == 4 || beatStep == 8 || beatStep == 12 || beatStep == 14) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 0.96f : 0.66f;
                bgm_.kickPitchEnv = 0.86f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.36f : 0.18f;
            }
            // Lively Darbuka swing accents (Doum on 0/8, crisp Tek on 6/14)
            if (beatStep == 0 || beatStep == 6 || beatStep == 8 || beatStep == 14) {
                const bool isTek = (beatStep == 6 || beatStep == 14);
                bgm_.pharaohDarbukaIsTek = isTek;
                bgm_.pharaohDarbukaEnv = isTek ? 0.70f : 0.74f;
                bgm_.pharaohDarbukaPitchEnv = 0.96f;
                bgm_.pharaohDarbukaPhase = 0.0f;
                bgm_.pharaohDarbukaFlip = !bgm_.pharaohDarbukaFlip;
            }
            // Cracking brass-shell jazz snare on 2 & 4 + bar-3 big-band fill
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 10 || beatStep == 14))) {
                const bool isMain = (beatStep == 4 || beatStep == 12);
                bgm_.snareEnv = isMain ? 0.84f : 0.60f;
                bgm_.snareDecay = bgm_.dPharaohSnare;
                bgm_.pharaohSnareToneEnv = isMain ? 0.82f : 0.52f;
                bgm_.pharaohSnareTonePhase = 0.0f;
                bgm_.pharaohRimEnv = isMain ? 0.38f : 0.56f;
            }
            // Crisp swinging big-band ride cymbal ("spang-spang-a-lang") + crisp hi-hat chick on 2 & 4
            if (beatStep == 0 || beatStep == 4 || beatStep == 6 || beatStep == 8 || beatStep == 12 || beatStep == 14) {
                const bool isSkip = (beatStep == 6 || beatStep == 14);
                bgm_.pharaohRideEnv = isSkip ? 0.68f : ((beatStep == 4 || beatStep == 12) ? 0.92f : 0.78f);
                bgm_.pharaohRideDecay = isSkip ? bgm_.dPharaohRideSkip : bgm_.dPharaohRideOpen;
            }
            if (beatStep == 4 || beatStep == 12) {
                bgm_.hatEnv = 0.48f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Swinging walking upright double-bass (quarter notes + swung ghost octave pickup on step 14!)
            if ((beatStep & 3) == 0 || beatStep == 14) {
                int32_t bassMidi = kPharaohBonusWalkBass[walkIdx] + ((beatStep == 14) ? 12 : 0);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep == 14) ? 0.60f : ((beatStep == 0 || beatStep == 8) ? 0.98f : 0.88f);
                bgm_.bassFilterEnv = (beatStep == 14) ? 0.66f : 0.88f;
            }
            // Punchy big-band brass section comping chords on swung off-beats
            if (beatStep == 0 || beatStep == 6 || beatStep == 10 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kPharaohBonusChordMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kPharaohBonusChordMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kPharaohBonusChordMidi[bar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 6) ? 0.86f : 0.74f;
                bgm_.pharaohChordBrightEnv = 0.94f;
            }
            // Full swinging open Big-Band Brass Horn Section melody!
            int8_t hornMidi = kPharaohBonusHornMidi[step64];
            if (hornMidi > 0) {
                bgm_.leadFreq = midiToHz(hornMidi);
                int8_t harmMidi = kPharaohBonusHornHarmMidi[step64];
                bgm_.pharaohHornHarmFreq = (harmMidi > 0) ? midiToHz(harmMidi) : (bgm_.leadFreq * 0.7491535f);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.pharaohHornMuted = false;
                bgm_.pharaohHornStabShort = (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 14);
            }
            // Sparkling Egyptian Oud counter-arpeggio answering the horn phrases!
            if (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 14 || beatStep == 15) {
                int32_t arpNoteIdx = (beatStep == 15) ? 3 : ((beatStep >> 2) & 3);
                int32_t oudNote = kPharaohBonusOudArpMidi[bar][arpNoteIdx] + ((beatStep == 15) ? 12 : 0);
                bgm_.arpFreq = midiToHz(oudNote);
                bgm_.arpEnv = (beatStep == 15) ? 0.64f : 0.78f;
                bgm_.pharaohOudBrightEnv = 0.96f;
                bgm_.pharaohOudPluckEnv = 0.92f;
                const int32_t pc = oudNote % 12;
                if (pc == 3 || pc == 6) {
                    bgm_.pharaohOudBendEnv = 0.85f;
                    bgm_.pharaohOudBendRatio = -0.0285f;
                } else {
                    bgm_.pharaohOudBendEnv = 0.0f;
                    bgm_.pharaohOudBendRatio = 0.0f;
                }
                bgm_.pharaohOudPanStep = (beatStep >> 1) & 7;
            }
        } else if (mode == 3) {
            // Mode 3: 172 BPM Royal Treasure RUSH Encore (Blazing double-time Egyptian big-band brass & oud showcase!)
            if ((beatStep & 3) == 0 || beatStep == 6 || beatStep == 14) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 1.02f : 0.72f;
                bgm_.kickPitchEnv = 0.92f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.42f : 0.22f;
            }
            // Blazing double-time Darbuka fireworks (Doum on 0/3/8/11, rapid Tek/Ka on 2/6/10/14/15)
            const bool isDoum = (beatStep == 0 || beatStep == 3 || beatStep == 8 || beatStep == 11);
            const bool isTek = (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 14 || beatStep == 15);
            if (isDoum || isTek) {
                bgm_.pharaohDarbukaIsTek = !isDoum;
                bgm_.pharaohDarbukaEnv = isDoum ? 0.86f : 0.82f;
                bgm_.pharaohDarbukaPitchEnv = 1.0f;
                bgm_.pharaohDarbukaPhase = 0.0f;
                bgm_.pharaohDarbukaFlip = !bgm_.pharaohDarbukaFlip;
            }
            // Fiery big-band brass snare & rimshot encore accents
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 10 || beatStep >= 13))) {
                const bool isMain = (beatStep == 4 || beatStep == 12);
                bgm_.snareEnv = isMain ? 0.92f : 0.68f;
                bgm_.snareDecay = bgm_.dPharaohSnare;
                bgm_.pharaohSnareToneEnv = isMain ? 0.88f : 0.60f;
                bgm_.pharaohSnareTonePhase = 0.0f;
                bgm_.pharaohRimEnv = isMain ? 0.56f : 0.74f;
            }
            // Sizzling double-time big-band swing ride cymbal on every 8th note + crisp hi-hat chick
            if ((beatStep & 1) == 0) {
                const bool isQuarter = ((beatStep & 3) == 0);
                bgm_.pharaohRideEnv = isQuarter ? ((beatStep == 4 || beatStep == 12) ? 0.96f : 0.82f) : 0.70f;
                bgm_.pharaohRideDecay = isQuarter ? bgm_.dPharaohRideOpen : bgm_.dPharaohRideSkip;
            }
            if (beatStep == 4 || beatStep == 12 || beatStep == 2 || beatStep == 10) {
                bgm_.hatEnv = (beatStep == 4 || beatStep == 12) ? 0.52f : 0.30f;
                bgm_.hatDecay = (beatStep == 4 || beatStep == 12) ? bgm_.dHatTight : bgm_.dHatOpenFast;
            }
            // Blazing double-time walking upright double-bass (root walk on quarters + octave bounce on swung upbeats!)
            if ((beatStep & 1) == 0) {
                const bool isQuarter = ((beatStep & 3) == 0);
                int32_t bassMidi = kPharaohRushWalkBass[walkIdx] + (isQuarter ? 0 : 12);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = isQuarter ? 0.98f : 0.66f;
                bgm_.bassFilterEnv = isQuarter ? 0.92f : 0.72f;
            }
            // High-energy Egyptian big-band brass section shout chord punches!
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kPharaohRushChordMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kPharaohRushChordMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kPharaohRushChordMidi[bar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.92f : 0.78f;
                bgm_.pharaohChordBrightEnv = 1.0f;
            }
            // High-altitude blazing Royal Treasure Big-Band Brass Shout Chorus!
            int8_t hornMidi = kPharaohRushHornMidi[step64];
            if (hornMidi > 0) {
                bgm_.leadFreq = midiToHz(hornMidi);
                int8_t harmMidi = kPharaohRushHornHarmMidi[step64];
                bgm_.pharaohHornHarmFreq = (harmMidi > 0) ? midiToHz(harmMidi) : (bgm_.leadFreq * 0.7491535f);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.pharaohHornMuted = false;
                bgm_.pharaohHornStabShort = (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 14);
            }
            // Virtuosic blazing 16th-note D Hijaz Oud showcase runs!
            int8_t oudMidi = kPharaohRushOudMidi[step64];
            if (oudMidi > 0) {
                bgm_.arpFreq = midiToHz(oudMidi);
                bgm_.arpEnv = ((beatStep & 3) == 0) ? 0.84f : 0.68f;
                bgm_.pharaohOudBrightEnv = 1.0f;
                bgm_.pharaohOudPluckEnv = ((beatStep & 1) == 0) ? 0.96f : 0.72f;
                const int32_t pc = oudMidi % 12;
                if ((pc == 3 || pc == 6) && ((beatStep & 3) == 0)) {
                    bgm_.pharaohOudBendEnv = 0.85f;
                    bgm_.pharaohOudBendRatio = -0.0285f;
                } else {
                    bgm_.pharaohOudBendEnv = 0.0f;
                    bgm_.pharaohOudBendRatio = 0.0f;
                }
                bgm_.pharaohOudPanStep = beatStep & 7;
            }
        }
        return;
    }

    // ========================================================================
    // Theme 12: VALKYRIE_TRANCE (ヴァルキリー・トランス / 168-190 BPM Euphoric Symphonic Eurobeat / Cyber-Trance!)
    // ========================================================================
    if (theme == 12) {
        if (mode == 0) {
            // Mode 0: 168 BPM Normal Orbital Trance (F#m -> D -> E -> C#m)
            // Punchy four-on-the-floor orbital trance kick
            if ((beatStep & 3) == 0) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 0.94f : 0.84f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 0.62f;
            }
            // Crisp trance clap/snare on beats 2 & 4
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.68f : 0.46f;
                bgm_.snareDecay = bgm_.dValkyrieSnare;
                bgm_.valkyrieSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.68f : 0.42f;
                bgm_.valkyrieSnareBodyPitch = 0.90f;
                bgm_.valkyrieSnareBodyPhase = 0.0f;
            }
            // Crisp 16th-note high-passed metallic hi-hat pattern
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.50f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.30f : 0.20f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Driving offbeat octave trance bassline
            int32_t bassMidi = kValkyrieIdleBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.42f : ((beatStep % 4 == 2) ? 0.98f : 0.78f);
            bgm_.bassFilterEnv = (beatStep % 4 == 2) ? 0.95f : 0.68f;
            // Bright uplifting orbital chord stabs on beat 1 & beat 3 (plus syncopated step 6/14)
            if (beatStep == 0 || beatStep == 6 || beatStep == 8 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kValkyrieIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kValkyrieIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kValkyrieIdleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.80f : 0.62f;
                bgm_.valkyrieStabBrightEnv = (beatStep == 0 || beatStep == 8) ? 0.90f : 0.72f;
            }
            // Lush 3-oscillator supersaw orbital lead motif
            int8_t leadMidi = kValkyrieIdleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.86f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.valkyrieLeadBrightEnv = 0.88f;
            }
            // Shimmering 16th-note orbital crystal trance arp
            if ((beatStep & 1) == 0 || (beatStep % 4 == 3)) {
                bgm_.arpFreq = midiToHz(kValkyrieIdleArpMidi[halfBar][beatStep & 3]);
                bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.60f : 0.46f;
                bgm_.valkyrieArpBrightEnv = 0.92f;
                bgm_.valkyrieArpPanStep = beatStep & 7;
            }
        } else if (mode == 1) {
            // Mode 1: 176 BPM Reach Rising Super-Saw Arp (F#m -> D -> Bm -> C#7 rising orbital pre-drop!)
            const bool reachKick = ((beatStep & 3) == 0) ||
                                   (bar == 3 && ((beatStep & 1) == 0));
            if (reachKick) {
                bgm_.kickEnv = ((beatStep & 3) == 0) ? 1.04f : 0.82f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = ((beatStep & 3) == 0) ? 0.84f : 0.44f;
            }
            // Accelerating pre-drop snare roll on bar 3!
            const bool reachSnare = (beatStep == 4 || beatStep == 12) ||
                                    (bar == 3 && (beatStep >= 8 && ((beatStep & 1) == 0 || beatStep >= 13)));
            if (reachSnare) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.88f : (0.58f + static_cast<float>(beatStep - 8) * 0.04f);
                bgm_.snareDecay = bgm_.dValkyrieSnare;
                bgm_.valkyrieSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.90f : 0.64f;
                bgm_.valkyrieSnareBodyPitch = 1.0f;
                bgm_.valkyrieSnareBodyPhase = 0.0f;
            }
            // Relentless 16th-note high-passed metallic hi-hat
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.58f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.34f : 0.24f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Driving offbeat octave trance bassline
            int32_t bassMidi = kValkyrieBattleBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.40f : 0.98f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.48f : 1.0f;
            // Syncopated rising minor-to-major uplifting chord stabs
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kValkyrieBattleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kValkyrieBattleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kValkyrieBattleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.88f : 0.72f;
                bgm_.valkyrieStabBrightEnv = 0.96f;
            }
            int8_t leadMidi = kValkyrieBattleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.96f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.valkyrieLeadBrightEnv = 0.98f;
            }
            // Signature Reach Rising 16th Super-Saw Arp climbing upward with bar tension!
            int32_t arpClimbOct = (beatStep >= 8) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kValkyrieBattleArpMidi[halfBar][beatStep & 3] + arpClimbOct);
            bgm_.arpEnv = ((beatStep & 3) == 0 || (beatStep & 3) == 2) ? 0.78f : 0.64f;
            bgm_.valkyrieArpBrightEnv = 1.0f;
            bgm_.valkyrieArpPanStep = beatStep & 7;
        } else if (mode == 2) {
            // Mode 2: 184 BPM BONUS Euphoric Trance Drop (D -> E -> F#m -> A/E uplifting minor-to-major anthem!)
            if ((beatStep & 3) == 0 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = ((beatStep & 3) == 0) ? 1.06f : 0.84f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = ((beatStep & 3) == 0) ? 0.96f : 0.50f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.94f : 0.72f;
                bgm_.snareDecay = bgm_.dValkyrieSnare;
                bgm_.valkyrieSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.94f : 0.68f;
                bgm_.valkyrieSnareBodyPitch = 1.0f;
                bgm_.valkyrieSnareBodyPhase = 0.0f;
            }
            // Crisp 16th-note high-passed metallic hi-hat
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.64f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.36f : 0.26f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Driving offbeat octave trance bassline (root on 0/1 -> +12 octave punch on 2/3!)
            int32_t bassMidi = kValkyrieBonusBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.38f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.42f : 1.0f;
            // Bright euphoric minor-to-major uplifting supersaw chord stabs!
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kValkyrieBonusChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kValkyrieBonusChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kValkyrieBonusChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.92f : 0.78f;
                bgm_.valkyrieStabBrightEnv = 1.0f;
            }
            // Soaring lush 3-oscillator detuned supersaw trance lead melody!
            int8_t leadMidi = kValkyrieBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.valkyrieLeadBrightEnv = 1.0f;
            }
            // Sparkling 16th-note euphoric trance pluck arpeggio
            bgm_.arpFreq = midiToHz(kValkyrieBonusArpMidi[halfBar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.68f : 0.54f;
            bgm_.valkyrieArpBrightEnv = 1.0f;
            bgm_.valkyrieArpPanStep = beatStep & 7;
        } else if (mode == 3) {
            // Mode 3: 190 BPM RUSH Hyper-Valkyrie Eurobeat (F#m -> D -> A -> E blazing cyber-eurobeat climax!)
            if ((beatStep & 3) == 0 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.kickEnv = 1.08f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 1.0f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 13 || beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.98f : 0.78f;
                bgm_.snareDecay = bgm_.dValkyrieSnare;
                bgm_.valkyrieSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 1.0f : 0.74f;
                bgm_.valkyrieSnareBodyPitch = 1.0f;
                bgm_.valkyrieSnareBodyPhase = 0.0f;
            }
            // Blistering 190 BPM crisp 16th-note high-passed metallic hi-hat
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.68f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.38f : 0.28f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Classic hyper-Eurobeat alternating offbeat octave bassline (root, +12, root, +12!)
            int32_t bassMidi = kValkyrieRushBassMidi[halfBar] + ((beatStep & 1) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.36f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.40f : 1.0f;
            // High-energy ecstatic uplifting trance chord stabs!
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kValkyrieRushChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kValkyrieRushChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kValkyrieRushChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.96f : 0.82f;
                bgm_.valkyrieStabBrightEnv = 1.0f;
            }
            // High-altitude blazing 3-oscillator supersaw Eurobeat lead hook!
            int8_t leadMidi = kValkyrieRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.valkyrieLeadBrightEnv = 1.0f;
            }
            // Hyper-speed 16th-note octave-leaping plasma-trance arpeggio
            int32_t rushArpOct = (beatStep & 2) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kValkyrieRushArpMidi[halfBar][beatStep & 3] + rushArpOct);
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.72f : 0.58f;
            bgm_.valkyrieArpBrightEnv = 1.0f;
            bgm_.valkyrieArpPanStep = beatStep & 7;
        }
        return;
    }

    // ========================================================================
    // Theme 11: DRAGON_PHOENIX (龍凰交響 / Imperial Dragon & Phoenix Symphonic-Metal!)
    // ========================================================================
    if (theme == 11) {
        if (mode == 0) {
            // Mode 0: 144 BPM Imperial Jade Palace Koto & Erhu Meditation in E Minor Pentatonic (Em -> D5 -> G -> A/B)
            if (beatStep == 0 || beatStep == 6 || beatStep == 8 || (bar == 3 && beatStep == 14)) {
                const bool strong = (beatStep == 0 || beatStep == 8);
                bgm_.kickEnv = strong ? 0.88f : 0.64f;
                bgm_.kickPitchEnv = 0.88f;
                bgm_.kickPhase = 0.0f;
                bgm_.dragonTaikoHitEnv = strong ? 0.78f : 0.50f;
                bgm_.sidechainEnv = strong ? 0.34f : 0.18f;
            }
            if (beatStep == 4 || beatStep == 12) {
                bgm_.snareEnv = 0.46f;
                bgm_.snareDecay = bgm_.dDragonSnare;
                bgm_.dragonSnareBodyEnv = 0.52f;
                bgm_.dragonSnareBodyPitch = 0.85f;
                bgm_.dragonSnareBodyPhase = 0.0f;
            }
            if (beatStep == 0 && (bar == 0 || bar == 2)) {
                bgm_.dragonGongEnv = 0.42f;
            }
            if ((beatStep & 1) == 0) {
                bgm_.hatEnv = ((beatStep & 2) != 0) ? 0.28f : 0.16f;
                bgm_.hatDecay = ((beatStep & 2) != 0) ? bgm_.dHatShaker : bgm_.dHatTight;
            }
            if (beatStep == 0 || beatStep == 8) {
                bgm_.bassFreq = midiToHz(kDragonIdleBassMidi[halfBar]);
                bgm_.bassEnv = 0.92f;
                bgm_.bassFilterEnv = 0.78f;
                bgm_.bassAccent = (beatStep == 0);
                bgm_.padFreq1 = midiToHz(kDragonIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kDragonIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kDragonIdleChordMidi[halfBar][2]);
                bgm_.padEnv = 0.78f;
                bgm_.dragonBrassAttackEnv = 0.85f;
            }
            int8_t erhuMidi = kDragonIdleErhuMidi[step64];
            if (erhuMidi > 0) {
                bgm_.leadFreq = midiToHz(erhuMidi);
                bgm_.leadEnv = 0.90f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.dragonErhuScoopEnv = 1.0f;
                bgm_.dragonErhuScoopDir = ((step64 & 8) == 0) ? -1.0f : 1.0f;
            }
            // Flowing 8th-note Imperial Jade Palace Koto / Guzheng arpeggio
            if ((beatStep & 1) == 0) {
                int32_t kIdx = (beatStep >> 1) & 7;
                bgm_.arpFreq = midiToHz(kDragonIdleKotoMidi[bar][kIdx]);
                bgm_.arpEnv = ((kIdx & 3) == 0) ? 0.76f : 0.58f;
                bgm_.dragonKotoBrightEnv = 1.0f;
                bgm_.dragonKotoPluckEnv = 0.92f;
                bgm_.dragonKotoPanStep = kIdx;
            }
        } else if (mode == 1) {
            // Mode 1: 158 BPM Dragon vs Phoenix Duel in E Harmonic Minor (Em -> C -> Am -> B7)
            const bool duelKick = (beatStep == 0 || beatStep == 2 || beatStep == 4 || beatStep == 8 ||
                                   beatStep == 10 || beatStep == 12 || beatStep == 14 || (bar == 3 && beatStep == 15));
            if (duelKick) {
                const bool down = (beatStep == 0 || beatStep == 4 || beatStep == 8 || beatStep == 12);
                bgm_.kickEnv = down ? 1.02f : 0.78f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                if (beatStep == 0 || beatStep == 8) bgm_.dragonTaikoHitEnv = 0.88f;
                bgm_.sidechainEnv = down ? 0.68f : 0.34f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.88f : 0.62f;
                bgm_.snareDecay = bgm_.dDragonSnare;
                bgm_.dragonSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.92f : 0.60f;
                bgm_.dragonSnareBodyPitch = 1.0f;
                bgm_.dragonSnareBodyPhase = 0.0f;
            }
            if (beatStep == 0 && (bar == 0 || bar == 3)) {
                bgm_.dragonGongEnv = 0.52f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.52f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 0) ? 0.24f : 0.30f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Driving symphonic-metal galloping bass & power fifths
            if ((beatStep & 1) == 0 || beatStep == 15) {
                int32_t bassMidi = kDragonBattleBassMidi[halfBar] + ((beatStep == 6 || beatStep == 14) ? 12 : 0);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep % 4 == 0) ? 0.96f : 0.82f;
                bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 1.0f : 0.76f;
                bgm_.bassAccent = (beatStep == 0 || beatStep == 8);
            }
            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kDragonBattleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kDragonBattleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kDragonBattleChordMidi[halfBar][2]);
                bgm_.padEnv = 0.86f;
                bgm_.dragonBrassAttackEnv = 1.0f;
            }
            int8_t erhuMidi = kDragonBattleErhuMidi[step64];
            if (erhuMidi > 0) {
                bgm_.leadFreq = midiToHz(erhuMidi);
                bgm_.leadEnv = 0.98f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.dragonErhuScoopEnv = 1.0f;
                bgm_.dragonErhuScoopDir = ((beatStep & 4) == 0) ? -1.0f : 1.0f;
            }
            // Rapid 16th-note E Harmonic Minor Koto/Guzheng duel flurry
            bgm_.arpFreq = midiToHz(kDragonBattleKotoMidi[halfBar][beatStep & 3]);
            bgm_.arpEnv = ((beatStep & 3) == 0) ? 0.72f : 0.56f;
            bgm_.dragonKotoBrightEnv = 1.0f;
            bgm_.dragonKotoPluckEnv = 0.95f;
            bgm_.dragonKotoPanStep = beatStep & 7;
        } else if (mode == 2) {
            // Mode 2: 172 BPM Millennium Imperial FEVER Symphonic Brass-Metal in E Minor / G Major (Em -> C -> G -> D/B7)
            const bool feverDoubleKick = ((beatStep & 1) == 0) ||
                                         ((bar == 1 || bar == 3) && (beatStep == 13 || beatStep == 15));
            if (feverDoubleKick) {
                const bool down = ((beatStep & 3) == 0);
                bgm_.kickEnv = down ? 1.06f : 0.80f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                if (beatStep == 0 || beatStep == 8) bgm_.dragonTaikoHitEnv = 0.94f;
                bgm_.sidechainEnv = down ? 0.84f : 0.36f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
                bgm_.snareEnv = 0.94f;
                bgm_.snareDecay = bgm_.dDragonSnare;
                bgm_.dragonSnareBodyEnv = 0.96f;
                bgm_.dragonSnareBodyPitch = 1.0f;
                bgm_.dragonSnareBodyPhase = 0.0f;
            }
            if (beatStep == 0 && (bar == 0 || bar == 2)) {
                bgm_.dragonGongEnv = 0.56f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.58f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.32f : 0.24f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Thundering symphonic brass-metal bassline
            int32_t bassMidi = kDragonBonusBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.86f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.88f : 1.0f;
            bgm_.bassAccent = (beatStep == 0 || beatStep == 8);

            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kDragonBonusChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kDragonBonusChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kDragonBonusChordMidi[halfBar][2]);
                bgm_.padEnv = 0.92f;
                bgm_.dragonBrassAttackEnv = 1.0f;
            }
            int8_t erhuMidi = kDragonBonusErhuMidi[step64];
            if (erhuMidi > 0) {
                bgm_.leadFreq = midiToHz(erhuMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.dragonErhuScoopEnv = 0.95f;
                bgm_.dragonErhuScoopDir = -1.0f;
            }
            // Sparkling 16th-note Imperial Guzheng arpeggio
            bgm_.arpFreq = midiToHz(kDragonBonusKotoMidi[halfBar][beatStep & 3]);
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.72f : 0.58f;
            bgm_.dragonKotoBrightEnv = 1.0f;
            bgm_.dragonKotoPluckEnv = 0.96f;
            bgm_.dragonKotoPanStep = beatStep & 7;
        } else if (mode == 3) {
            // Mode 3: 182 BPM DRAGON PHOENIX 90% LT RUSH Grand Finale Symphony! (Em -> C -> G -> D)
            // Blistering symphonic power-metal double-kick assault + seismic Imperial Taiko downbeats!
            const bool rushDoubleKick = ((beatStep & 1) == 0) ||
                                        (beatStep == 3 || beatStep == 11 || (bar == 3 && beatStep >= 13));
            if (rushDoubleKick) {
                const bool down = ((beatStep & 3) == 0);
                bgm_.kickEnv = down ? 1.08f : 0.84f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                if (beatStep == 0) bgm_.dragonTaikoHitEnv = 1.0f;
                bgm_.sidechainEnv = down ? 0.92f : 0.42f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = 0.98f;
                bgm_.snareDecay = bgm_.dDragonSnare;
                bgm_.dragonSnareBodyEnv = 1.0f;
                bgm_.dragonSnareBodyPitch = 1.0f;
                bgm_.dragonSnareBodyPhase = 0.0f;
            }
            if (beatStep == 0 && (bar == 0 || bar == 2)) {
                bgm_.dragonGongEnv = 0.62f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.62f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.34f : 0.26f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kDragonRushBassMidi[halfBar] + ((beatStep % 4 == 1 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.82f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.84f : 1.0f;
            bgm_.bassAccent = ((beatStep & 3) == 0);

            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kDragonRushChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kDragonRushChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kDragonRushChordMidi[halfBar][2]);
                bgm_.padEnv = 0.96f;
                bgm_.dragonBrassAttackEnv = 1.0f;
            }
            int8_t erhuMidi = kDragonRushErhuMidi[step64];
            if (erhuMidi > 0) {
                bgm_.leadFreq = midiToHz(erhuMidi);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.dragonErhuScoopEnv = 0.90f;
                bgm_.dragonErhuScoopDir = -1.0f;
            }
            // High-altitude golden Guzheng / Koto 16th cascade!
            int dragonKotoOct = (beatStep & 2) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kDragonRushKotoMidi[halfBar][beatStep & 3] + dragonKotoOct);
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.74f : 0.60f;
            bgm_.dragonKotoBrightEnv = 1.0f;
            bgm_.dragonKotoPluckEnv = 1.0f;
            bgm_.dragonKotoPanStep = beatStep & 7;
        }
        return;
    }

    // ========================================================================
    // Theme 10: RAIJIN_GOD (雷神EDM / Thunderbolt Electro-Taiko & Hyper-EDM!)
    // ========================================================================
    if (theme == 10) {
        if (mode == 0) {
            // Mode 0: 142 BPM Storm Gathering Dark Electro-Taiko in D Minor (Dm -> Bb -> Gm -> A7)
            if (beatStep == 0 || beatStep == 3 || beatStep == 8 || beatStep == 11 ||
                (bar == 3 && beatStep == 14)) {
                const bool strong = (beatStep == 0 || beatStep == 8);
                bgm_.kickEnv = strong ? 0.96f : 0.74f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = strong ? 0.68f : 0.34f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 15)) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.76f : 0.52f;
                bgm_.snareDecay = bgm_.dRaijinSnare;
                bgm_.raijinSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.80f : 0.48f;
                bgm_.raijinSnareBodyPitch = 1.0f;
                bgm_.raijinSnareBodyPhase = 0.0f;
            }
            if ((beatStep & 1) == 0) {
                const bool offHat = ((beatStep & 2) != 0);
                bgm_.hatEnv = offHat ? 0.42f : 0.22f;
                bgm_.hatDecay = offHat ? bgm_.dHatOpenFast : bgm_.dHatTight;
            }
            // Deep dark D-minor Sub-Drop Reese/808 bass
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                int32_t bassMidi = kRaijinIdleBassMidi[bar] + ((beatStep == 14) ? 12 : 0);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep == 0 || beatStep == 8) ? 0.98f : 0.76f;
                bgm_.bassFilterEnv = (beatStep == 0 || beatStep == 8) ? 0.92f : 0.68f;
                if (beatStep == 0) bgm_.raijinSubDropEnv = 0.85f;
            }
            if (beatStep == 0) {
                bgm_.padFreq1 = midiToHz(kRaijinIdleChordMidi[bar][0]);
                bgm_.padFreq2 = midiToHz(kRaijinIdleChordMidi[bar][1]);
                bgm_.padFreq3 = midiToHz(kRaijinIdleChordMidi[bar][2]);
                bgm_.padEnv = 0.74f;
            }
            int8_t leadMidi = kRaijinIdleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.82f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.raijinFmEnv = 0.85f;
            }
            if ((beatStep & 1) == 0) {
                bgm_.arpFreq = midiToHz(kRaijinIdleArpMidi[bar][(beatStep >> 1) & 3]);
                bgm_.arpEnv = ((beatStep & 3) == 0) ? 0.56f : 0.40f;
                bgm_.raijinArpBrightEnv = 0.90f;
                bgm_.raijinArpPanStep = (beatStep >> 1) & 7;
            }
        } else if (mode == 1) {
            // Mode 1: 156 BPM High-Voltage Thunder Duel in D Phrygian (Dm -> Eb -> F -> Eb/A7)
            const bool duelKick = (beatStep == 0 || beatStep == 4 || beatStep == 8 || beatStep == 10 ||
                                   beatStep == 12 || beatStep == 14 || (bar == 3 && beatStep == 15));
            if (duelKick) {
                const bool down = (beatStep == 0 || beatStep == 4 || beatStep == 8 || beatStep == 12);
                bgm_.kickEnv = down ? 1.04f : 0.78f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = down ? 0.82f : 0.42f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.88f : 0.62f;
                bgm_.snareDecay = bgm_.dRaijinSnare;
                bgm_.raijinSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.92f : 0.58f;
                bgm_.raijinSnareBodyPitch = 1.0f;
                bgm_.raijinSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.56f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 0) ? 0.24f : 0.30f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Driving D-Phrygian Reese / 808 Bass
            if ((beatStep & 1) == 0 || beatStep == 15) {
                int32_t bassMidi = kRaijinBattleBassMidi[halfBar] + ((beatStep == 6 || beatStep == 14) ? 12 : 0);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep % 4 == 0) ? 0.56f : 0.98f;
                bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.60f : 1.0f;
                if (beatStep == 0 || beatStep == 8) bgm_.raijinSubDropEnv = 0.95f;
            }
            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kRaijinBattleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kRaijinBattleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kRaijinBattleChordMidi[halfBar][2]);
                bgm_.padEnv = 0.82f;
            }
            int8_t leadMidi = kRaijinBattleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.98f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.raijinFmEnv = 1.0f;
            }
            // Shimmering 16th-note Phrygian electric arpeggio
            bgm_.arpFreq = midiToHz(kRaijinBattleArpMidi[halfBar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.64f : 0.48f;
            bgm_.raijinArpBrightEnv = 1.0f;
            bgm_.raijinArpPanStep = beatStep & 7;
        } else if (mode == 2) {
            // Mode 2: 170 BPM Zeus Raijin FEVER Electro-Metal in D Minor / F Major (Dm -> Bb -> F -> C/A7)
            const bool feverKick = ((beatStep & 3) == 0) ||
                                   ((bar == 1 || bar == 3) && (beatStep == 14 || beatStep == 15));
            if (feverKick) {
                const bool down = ((beatStep & 3) == 0);
                bgm_.kickEnv = down ? 1.06f : 0.82f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = down ? 0.94f : 0.50f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
                bgm_.snareEnv = 0.94f;
                bgm_.snareDecay = bgm_.dRaijinSnare;
                bgm_.raijinSnareBodyEnv = 0.96f;
                bgm_.raijinSnareBodyPitch = 1.0f;
                bgm_.raijinSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.62f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.34f : 0.24f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Rolling sidechained Reese/808 octave electro-metal bass
            int32_t bassMidi = kRaijinBonusBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.40f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.45f : 1.0f;
            if (beatStep == 0 || beatStep == 8) bgm_.raijinSubDropEnv = 1.0f;

            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kRaijinBonusChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kRaijinBonusChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kRaijinBonusChordMidi[halfBar][2]);
                bgm_.padEnv = 0.78f;
            }
            int8_t leadMidi = kRaijinBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.raijinFmEnv = 1.0f;
            }
            // High-voltage 16th-note electric lightning arpeggio
            bgm_.arpFreq = midiToHz(kRaijinBonusArpMidi[halfBar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.68f : 0.54f;
            bgm_.raijinArpBrightEnv = 1.0f;
            bgm_.raijinArpPanStep = beatStep & 7;
        } else if (mode == 3) {
            // Mode 3: 178 BPM THUNDERBOLT GOD 84.5% LT RUSH Hyper-EDM! (Dm -> Bb -> F -> C)
            if ((beatStep & 3) == 0 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.kickEnv = 1.08f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 1.0f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = 0.98f;
                bgm_.snareDecay = bgm_.dRaijinSnare;
                bgm_.raijinSnareBodyEnv = 1.0f;
                bgm_.raijinSnareBodyPitch = 1.0f;
                bgm_.raijinSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.66f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.36f : 0.26f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            // Blistering Hyper-EDM pumping Reese/808 sub-drop bass
            int32_t bassMidi = kRaijinRushBassMidi[halfBar] + ((beatStep % 4 == 1 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.36f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.38f : 1.0f;
            if (beatStep == 0 || beatStep == 8) bgm_.raijinSubDropEnv = 1.0f;

            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kRaijinRushChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kRaijinRushChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kRaijinRushChordMidi[halfBar][2]);
                bgm_.padEnv = 0.82f;
            }
            int8_t leadMidi = kRaijinRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.raijinFmEnv = 1.0f;
            }
            // Sparkling high-octave 16th-note Hyper-EDM lightning arpeggio!
            int raijinArpOct = (beatStep & 2) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kRaijinRushArpMidi[halfBar][beatStep & 3] + raijinArpOct);
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.72f : 0.58f;
            bgm_.raijinArpBrightEnv = 1.0f;
            bgm_.raijinArpPanStep = beatStep & 7;
        }
        return;
    }

    // ========================================================================
    // Theme 5: HANEMONO_CLASSIC (Retro-Luxury Tokyo Big-Band Brass / Swing!)
    // ========================================================================
    const int32_t walkBeatIdx = (bar << 2) | (beatStep >> 2);
    if (mode == 1) {
        // 138 BPM Showa-Modern Parlor Jazz Swing: F -> D7 -> Gm7 -> C7
        // Acoustic feathered jazz kick on beats 1 & 3 (plus subtle swing skip on bar 3)
        if (beatStep == 0 || beatStep == 8 || (bar == 3 && beatStep == 14)) {
            bgm_.kickEnv = (beatStep == 0) ? 0.88f : 0.68f;
            bgm_.kickPitchEnv = 0.78f;
            bgm_.kickPhase = 0.0f;
            bgm_.sidechainEnv = (beatStep == 0) ? 0.34f : 0.22f;
        }
        // Snappy jazz brush snare / rim comping on 2 & 4 + Charleston accent
        if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
            bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.62f : 0.45f;
            bgm_.snareDecay = bgm_.dSnareBrush;
        }
        // Classic "spang-spang-a-lang" brushed ride / hi-hat swing rhythm!
        if (beatStep == 0 || beatStep == 4 || beatStep == 6 || beatStep == 8 || beatStep == 12 || beatStep == 14) {
            bool isSkip = (beatStep == 6 || beatStep == 14);
            bgm_.hatEnv = isSkip ? 0.50f : ((beatStep == 4 || beatStep == 12) ? 0.68f : 0.56f);
            bgm_.hatDecay = isSkip ? bgm_.dRideBrush : bgm_.dRideOpen;
        }
        // Walking upright acoustic double-bass on every quarter note!
        if ((beatStep & 3) == 0) {
            bgm_.bassFreq = midiToHz(kHaneTurnaroundWalkBass[walkBeatIdx]);
            bgm_.bassEnv = (beatStep == 0 || beatStep == 8) ? 0.96f : 0.84f;
            bgm_.bassFilterEnv = 0.78f;
        }
        // Warm jazz chord organ/brass pad
        if (beatStep == 0) {
            bgm_.padFreq1 = midiToHz(kHaneTurnaroundChordMidi[bar][0]);
            bgm_.padFreq2 = midiToHz(kHaneTurnaroundChordMidi[bar][1]);
            bgm_.padFreq3 = midiToHz(kHaneTurnaroundChordMidi[bar][2]);
            bgm_.padEnv = 0.78f;
        }
        // Syncopated Charleston big-band horn stabs on beat 1 & swung "and of 2"
        if (beatStep == 0 || beatStep == 6) {
            int8_t stabNote = kHaneTurnaroundChordMidi[bar][(beatStep == 0) ? 2 : 1] + 12;
            bgm_.leadFreq = midiToHz(stabNote);
            bgm_.leadEnv = (beatStep == 0) ? 0.76f : 0.64f;
            bgm_.leadAttackEnv = 1.0f;
        }
        // Swung parlor vibraphone comping notes
        if (beatStep == 2 || beatStep == 6 || beatStep == 10 || beatStep == 14) {
            bgm_.arpFreq = midiToHz(kHaneBonusArpMidi[bar][(beatStep >> 2) & 3] + 12);
            bgm_.arpEnv = 0.48f;
        }
    } else if (mode == 2) {
        // 158 BPM Upbeat Tokyo Parlor Big-Band Swing Bonus: F -> D7 -> Gm7 -> C7
        if (beatStep == 0 || beatStep == 4 || beatStep == 8 || beatStep == 12 || beatStep == 14) {
            bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 0.92f : 0.62f;
            bgm_.kickPitchEnv = 0.82f;
            bgm_.kickPhase = 0.0f;
            bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.38f : 0.20f;
        }
        if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 10 || beatStep == 14))) {
            bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.70f : 0.50f;
            bgm_.snareDecay = bgm_.dSnareBrush;
        }
        // Full swinging big-band ride cymbal + crisp brushed hi-hat
        if (beatStep == 0 || beatStep == 4 || beatStep == 6 || beatStep == 8 || beatStep == 12 || beatStep == 14) {
            bool isSkip = (beatStep == 6 || beatStep == 14);
            bgm_.hatEnv = isSkip ? 0.56f : ((beatStep == 4 || beatStep == 12) ? 0.74f : 0.60f);
            bgm_.hatDecay = isSkip ? bgm_.dRideBrush : bgm_.dRideOpen;
        }
        // Swinging walking upright bass (quarter notes + subtle swung ghost pickup on step 14)
        if ((beatStep & 3) == 0 || beatStep == 14) {
            int32_t bassMidi = kHaneTurnaroundWalkBass[walkBeatIdx] + ((beatStep == 14) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep == 14) ? 0.52f : ((beatStep == 0 || beatStep == 8) ? 0.98f : 0.86f);
            bgm_.bassFilterEnv = (beatStep == 14) ? 0.60f : 0.85f;
        }
        int8_t leadMidi = kHaneBonusLeadMidi[step64];
        if (leadMidi > 0) {
            bgm_.leadFreq = midiToHz(leadMidi);
            bgm_.leadEnv = 0.96f;
            bgm_.leadAttackEnv = 1.0f;
        }
        if (beatStep == 0 || beatStep == 6 || beatStep == 10 || beatStep == 14) {
            bgm_.arpFreq = midiToHz(kHaneBonusArpMidi[bar][(beatStep >> 2) & 3] + 12);
            bgm_.arpEnv = 0.46f;
        }
    } else if (mode == 3) {
        // 168 BPM Showtime Big-Band Brass Rush: Bb -> Bdim -> F/C -> C7
        if ((beatStep & 3) == 0 || beatStep == 6 || beatStep == 14) {
            bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 0.96f : 0.66f;
            bgm_.kickPitchEnv = 0.85f;
            bgm_.kickPhase = 0.0f;
            bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.42f : 0.24f;
        }
        if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 10 || beatStep == 14))) {
            bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.76f : 0.56f;
            bgm_.snareDecay = bgm_.dSnareBrush;
        }
        // High-energy showtime double-swing brushed ride & hi-hat
        if ((beatStep & 1) == 0) {
            bool isQuarter = ((beatStep & 3) == 0);
            bgm_.hatEnv = isQuarter ? ((beatStep == 4 || beatStep == 12) ? 0.78f : 0.64f) : 0.54f;
            bgm_.hatDecay = isQuarter ? bgm_.dRideOpen : bgm_.dRideBrush;
        }
        // Driving showtime walking upright bass (Bb -> Bdim -> F/C -> C7)
        if ((beatStep & 3) == 0 || beatStep == 6 || beatStep == 14) {
            int32_t bassMidi = kHaneRushWalkBass[walkBeatIdx] + ((beatStep == 6 || beatStep == 14) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = ((beatStep & 3) == 0) ? 0.98f : 0.56f;
            bgm_.bassFilterEnv = ((beatStep & 3) == 0) ? 0.90f : 0.65f;
        }
        int8_t leadMidi = kHaneRushLeadMidi[step64];
        if (leadMidi > 0) {
            bgm_.leadFreq = midiToHz(leadMidi);
            bgm_.leadEnv = 1.0f;
            bgm_.leadAttackEnv = 1.0f;
        }
        if ((beatStep & 1) == 0) {
            bgm_.arpFreq = midiToHz(kHaneRushArpMidi[bar][(beatStep >> 1) & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = 0.46f;
        }
        return;
    }

    // ========================================================================
    // Theme 14: PRISM_AURORA (虹彩ユーロ / 140-180 BPM Hologram Prism Euro-Dance)
    // ========================================================================
    if (theme == 14) {
        if (mode == 0) {
            // Mode 0: 140 BPM Hologram Prism Euro-Dance Groove (F#m -> A -> D -> E)
            if ((beatStep & 3) == 0) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 0.94f : 0.82f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 0.62f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.68f : 0.46f;
                bgm_.snareDecay = bgm_.dPrismSnare;
                bgm_.prismSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.68f : 0.44f;
                bgm_.prismSnareBodyPitch = 0.92f;
                bgm_.prismSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.50f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.28f : 0.18f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kPrismIdleBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.44f : 0.96f;
            bgm_.bassFilterEnv = (beatStep % 4 == 2) ? 0.94f : 0.68f;
            if (beatStep == 0 || beatStep == 6 || beatStep == 8 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kPrismIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kPrismIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kPrismIdleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.80f : 0.62f;
                bgm_.prismStabBrightEnv = (beatStep == 0 || beatStep == 8) ? 0.90f : 0.72f;
            }
            int8_t leadMidi = kPrismIdleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.86f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.prismLeadBrightEnv = 0.88f;
            }
            if ((beatStep & 1) == 0 || (beatStep % 4 == 3)) {
                bgm_.arpFreq = midiToHz(kPrismIdleArpMidi[halfBar][beatStep & 3]);
                bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.60f : 0.46f;
                bgm_.prismBellBrightEnv = 0.94f;
                bgm_.prismBellPanStep = beatStep & 7;
            }
        } else if (mode == 1) {
            // Mode 1: 152 BPM Prism Corridor SP Reach (F#m -> D -> E -> C#7)
            const bool reachKick = ((beatStep & 3) == 0) || (bar == 3 && ((beatStep & 1) == 0));
            if (reachKick) {
                bgm_.kickEnv = ((beatStep & 3) == 0) ? 1.04f : 0.80f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = ((beatStep & 3) == 0) ? 0.84f : 0.44f;
            }
            const bool reachSnare = (beatStep == 4 || beatStep == 12) ||
                                    (bar == 3 && (beatStep >= 8 && ((beatStep & 1) == 0 || beatStep >= 13)));
            if (reachSnare) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.88f : 0.68f;
                bgm_.snareDecay = bgm_.dPrismSnare;
                bgm_.prismSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.88f : 0.64f;
                bgm_.prismSnareBodyPitch = 1.0f;
                bgm_.prismSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.58f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.34f : 0.24f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kPrismBattleBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.40f : 0.98f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.48f : 1.0f;
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kPrismBattleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kPrismBattleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kPrismBattleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.88f : 0.72f;
                bgm_.prismStabBrightEnv = 0.96f;
            }
            int8_t leadMidi = kPrismBattleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.96f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.prismLeadBrightEnv = 0.98f;
            }
            int32_t arpOct = (beatStep >= 8) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kPrismIdleArpMidi[halfBar][beatStep & 3] + arpOct);
            bgm_.arpEnv = ((beatStep & 3) == 0 || (beatStep & 3) == 2) ? 0.76f : 0.62f;
            bgm_.prismBellBrightEnv = 1.0f;
            bgm_.prismBellPanStep = beatStep & 7;
        } else if (mode == 2) {
            // Mode 2: 168 BPM Aurora Euphoric Euro-Dance BONUS (A -> E -> F#m -> D/E)
            if ((beatStep & 3) == 0 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = ((beatStep & 3) == 0) ? 1.06f : 0.84f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = ((beatStep & 3) == 0) ? 0.96f : 0.50f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.94f : 0.72f;
                bgm_.snareDecay = bgm_.dPrismSnare;
                bgm_.prismSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.94f : 0.68f;
                bgm_.prismSnareBodyPitch = 1.0f;
                bgm_.prismSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.64f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.36f : 0.26f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kPrismBonusBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.38f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.42f : 1.0f;
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kPrismBonusChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kPrismBonusChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kPrismBonusChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.92f : 0.78f;
                bgm_.prismStabBrightEnv = 1.0f;
            }
            int8_t leadMidi = kPrismBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.prismLeadBrightEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kPrismIdleArpMidi[halfBar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.68f : 0.56f;
            bgm_.prismBellBrightEnv = 1.0f;
            bgm_.prismBellPanStep = beatStep & 7;
        } else if (mode == 3) {
            // Mode 3: 180 BPM PRISM AURORA INFINITY 87% RUSH (F#m -> A -> D -> E)
            if ((beatStep & 3) == 0 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.kickEnv = 1.08f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 1.0f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 13 || beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.96f : 0.76f;
                bgm_.snareDecay = bgm_.dPrismSnare;
                bgm_.prismSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.98f : 0.74f;
                bgm_.prismSnareBodyPitch = 1.0f;
                bgm_.prismSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.66f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.38f : 0.28f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kPrismRushBassMidi[halfBar] + ((beatStep & 1) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.36f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.40f : 1.0f;
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kPrismIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kPrismIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kPrismIdleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.96f : 0.82f;
                bgm_.prismStabBrightEnv = 1.0f;
            }
            int8_t leadMidi = kPrismRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.prismLeadBrightEnv = 1.0f;
            }
            int32_t rushOct = (beatStep & 2) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kPrismIdleArpMidi[halfBar][beatStep & 3] + rushOct);
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.72f : 0.58f;
            bgm_.prismBellBrightEnv = 1.0f;
            bgm_.prismBellPanStep = beatStep & 7;
        }
        return;
    }

    // ========================================================================
    // Theme 15: ABYSSAL_TIDE (深海DnB / 134-172 BPM Deep-Sea Melodic DnB)
    // ========================================================================
    if (theme == 15) {
        if (mode == 0) {
            // Mode 0: 134 BPM Deep-Sea Melodic Breakbeat (C#m -> A -> Em -> B/G#m)
            // Classic two-step DnB breakbeat kick (0 and syncopated 10!)
            if (beatStep == 0 || beatStep == 10 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = (beatStep == 0) ? 0.94f : 0.78f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0) ? 0.64f : 0.36f;
            }
            // Crisp DnB two-step snare on 4 & 12 + ghost snare on 7 & 15
            if (beatStep == 4 || beatStep == 12 || beatStep == 7 || beatStep == 15) {
                const bool mainSnare = (beatStep == 4 || beatStep == 12);
                bgm_.snareEnv = mainSnare ? 0.78f : 0.38f;
                bgm_.snareDecay = bgm_.dAbyssalSnare;
                bgm_.abyssalSnareBodyEnv = mainSnare ? 0.80f : 0.36f;
                bgm_.abyssalSnareBodyPitch = mainSnare ? 1.0f : 0.75f;
                bgm_.abyssalSnareBodyPhase = 0.0f;
            }
            if ((beatStep & 1) == 0) {
                bgm_.hatEnv = ((beatStep & 2) != 0) ? 0.42f : 0.24f;
                bgm_.hatDecay = ((beatStep & 2) != 0) ? bgm_.dHatOpenFast : bgm_.dHatTight;
            }
            // Rolling deep-sea sub-reese bassline
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 10 || beatStep == 14) {
                bgm_.bassFreq = midiToHz(kAbyssalIdleBassMidi[halfBar]);
                bgm_.bassEnv = (beatStep == 0 || beatStep == 8) ? 0.98f : 0.78f;
                bgm_.bassFilterEnv = (beatStep == 0 || beatStep == 8) ? 0.90f : 0.68f;
                if (beatStep == 0) bgm_.abyssalSubDropEnv = 0.85f;
            }
            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kAbyssalIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kAbyssalIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kAbyssalIdleChordMidi[halfBar][2]);
                bgm_.padEnv = 0.80f;
                bgm_.abyssalPadBrightEnv = 0.84f;
            }
            int8_t leadMidi = kAbyssalIdleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.88f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.abyssalLeadBrightEnv = 0.90f;
            }
            if ((beatStep & 1) == 0) {
                bgm_.arpFreq = midiToHz(kAbyssalSonarArpMidi[halfBar][(beatStep >> 1) & 3]);
                bgm_.arpEnv = ((beatStep & 3) == 0) ? 0.62f : 0.44f;
                bgm_.abyssalSonarBrightEnv = 0.92f;
                bgm_.abyssalSonarPanStep = (beatStep >> 1) & 7;
            }
        } else if (mode == 1) {
            // Mode 1: 144 BPM Abyssal Trench Duel (C#m -> Em -> A -> G#m)
            if (beatStep == 0 || beatStep == 3 || beatStep == 10 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 10) ? 1.04f : 0.80f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 10) ? 0.80f : 0.42f;
            }
            if (beatStep == 4 || beatStep == 12 || beatStep == 7 || beatStep == 15 || (bar == 3 && beatStep >= 13)) {
                const bool mainSnare = (beatStep == 4 || beatStep == 12);
                bgm_.snareEnv = mainSnare ? 0.90f : 0.56f;
                bgm_.snareDecay = bgm_.dAbyssalSnare;
                bgm_.abyssalSnareBodyEnv = mainSnare ? 0.94f : 0.58f;
                bgm_.abyssalSnareBodyPitch = 1.0f;
                bgm_.abyssalSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.54f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 0) ? 0.24f : 0.30f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            if ((beatStep & 1) == 0 || beatStep == 15) {
                int32_t bassMidi = kAbyssalBattleBassMidi[halfBar] + ((beatStep == 6 || beatStep == 14) ? 12 : 0);
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassEnv = (beatStep % 4 == 0) ? 0.84f : 0.98f;
                bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.88f : 1.0f;
                if (beatStep == 0 || beatStep == 8) bgm_.abyssalSubDropEnv = 0.95f;
            }
            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kAbyssalIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kAbyssalIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kAbyssalIdleChordMidi[halfBar][2]);
                bgm_.padEnv = 0.88f;
                bgm_.abyssalPadBrightEnv = 0.94f;
            }
            int8_t leadMidi = kAbyssalBattleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.98f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.abyssalLeadBrightEnv = 0.98f;
            }
            bgm_.arpFreq = midiToHz(kAbyssalSonarArpMidi[halfBar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.66f : 0.50f;
            bgm_.abyssalSonarBrightEnv = 1.0f;
            bgm_.abyssalSonarPanStep = beatStep & 7;
        } else if (mode == 2) {
            // Mode 2: 160 BPM Ocean Emperor FEVER (C#m -> A -> E -> B)
            if (beatStep == 0 || beatStep == 6 || beatStep == 10 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 10) ? 1.06f : 0.84f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 10) ? 0.90f : 0.50f;
            }
            if (beatStep == 4 || beatStep == 12 || beatStep == 7 || beatStep == 15 || (bar == 3 && beatStep == 14)) {
                const bool mainSnare = (beatStep == 4 || beatStep == 12);
                bgm_.snareEnv = mainSnare ? 0.96f : 0.64f;
                bgm_.snareDecay = bgm_.dAbyssalSnare;
                bgm_.abyssalSnareBodyEnv = mainSnare ? 0.98f : 0.66f;
                bgm_.abyssalSnareBodyPitch = 1.0f;
                bgm_.abyssalSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.62f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.34f : 0.24f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kAbyssalBonusBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.60f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.68f : 1.0f;
            if (beatStep == 0 || beatStep == 8) bgm_.abyssalSubDropEnv = 1.0f;
            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kAbyssalBonusChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kAbyssalBonusChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kAbyssalBonusChordMidi[halfBar][2]);
                bgm_.padEnv = 0.92f;
                bgm_.abyssalPadBrightEnv = 1.0f;
            }
            int8_t leadMidi = kAbyssalBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.abyssalLeadBrightEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kAbyssalSonarArpMidi[halfBar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.70f : 0.56f;
            bgm_.abyssalSonarBrightEnv = 1.0f;
            bgm_.abyssalSonarPanStep = beatStep & 7;
        } else if (mode == 3) {
            // Mode 3: 172 BPM ABYSSAL TIDE OMEGA 85% RUSH (High-Speed Melodic DnB!)
            if (beatStep == 0 || beatStep == 6 || beatStep == 10 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.kickEnv = 1.08f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 0.96f;
            }
            if (beatStep == 4 || beatStep == 12 || beatStep == 7 || beatStep == 15 || (bar == 3 && (beatStep == 13 || beatStep == 14))) {
                const bool mainSnare = (beatStep == 4 || beatStep == 12);
                bgm_.snareEnv = mainSnare ? 0.98f : 0.72f;
                bgm_.snareDecay = bgm_.dAbyssalSnare;
                bgm_.abyssalSnareBodyEnv = mainSnare ? 1.0f : 0.72f;
                bgm_.abyssalSnareBodyPitch = 1.0f;
                bgm_.abyssalSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.66f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.36f : 0.28f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kAbyssalRushBassMidi[halfBar] + ((beatStep % 4 == 1 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.56f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.62f : 1.0f;
            if (beatStep == 0 || beatStep == 8) bgm_.abyssalSubDropEnv = 1.0f;
            if (beatStep == 0 || beatStep == 8) {
                bgm_.padFreq1 = midiToHz(kAbyssalBonusChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kAbyssalBonusChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kAbyssalBonusChordMidi[halfBar][2]);
                bgm_.padEnv = 0.96f;
                bgm_.abyssalPadBrightEnv = 1.0f;
            }
            int8_t leadMidi = kAbyssalRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.abyssalLeadBrightEnv = 1.0f;
            }
            int32_t rushOct = (beatStep & 2) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kAbyssalSonarArpMidi[halfBar][beatStep & 3] + rushOct);
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.74f : 0.60f;
            bgm_.abyssalSonarBrightEnv = 1.0f;
            bgm_.abyssalSonarPanStep = beatStep & 7;
        }
        return;
    }

    // ========================================================================
    // Theme 16: SOLAR_HYMN (太陽聖歌 / 142-182 BPM Symphonic Solar-Trance & Taiko-Choir Brass)
    // ========================================================================
    if (theme == 16) {
        if (mode == 0) {
            // Mode 0: 142 BPM Golden Solar Sanctuary Groove (F Lydian: F -> G -> Am -> C/G)
            if ((beatStep & 3) == 0 || beatStep == 6 || beatStep == 14) {
                bgm_.kickEnv = ((beatStep & 3) == 0) ? 0.96f : 0.72f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.solarTaikoHitEnv = ((beatStep & 3) == 0) ? 0.92f : 0.62f;
                bgm_.sidechainEnv = ((beatStep & 3) == 0) ? 0.64f : 0.34f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && beatStep == 14)) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.72f : 0.50f;
                bgm_.snareDecay = bgm_.dSolarSnare;
                bgm_.solarSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.74f : 0.48f;
                bgm_.solarSnareBodyPitch = 0.94f;
                bgm_.solarSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.48f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.28f : 0.18f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kSolarIdleBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.50f : 0.96f;
            bgm_.bassFilterEnv = (beatStep % 4 == 2) ? 0.92f : 0.70f;
            if (beatStep == 0 || beatStep == 6 || beatStep == 8 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kSolarIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kSolarIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kSolarIdleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.84f : 0.66f;
                bgm_.solarChoirBrightEnv = (beatStep == 0 || beatStep == 8) ? 0.90f : 0.72f;
            }
            int8_t leadMidi = kSolarIdleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.88f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.solarLeadBrightEnv = 0.90f;
            }
            if ((beatStep & 1) == 0 || (beatStep % 4 == 3)) {
                bgm_.arpFreq = midiToHz(kSolarHarpArpMidi[halfBar][beatStep & 3]);
                bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.62f : 0.48f;
                bgm_.solarHarpBrightEnv = 0.94f;
                bgm_.solarHarpPanStep = beatStep & 7;
            }
        } else if (mode == 1) {
            // Mode 1: 156 BPM Solar Eclipse Duel (Dm -> Bb -> C -> G Lydian lift)
            const bool taikoKick = ((beatStep & 3) == 0) || (bar == 3 && ((beatStep & 1) == 0));
            if (taikoKick) {
                bgm_.kickEnv = ((beatStep & 3) == 0) ? 1.04f : 0.82f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.solarTaikoHitEnv = 1.0f;
                bgm_.sidechainEnv = ((beatStep & 3) == 0) ? 0.82f : 0.46f;
            }
            const bool duelSnare = (beatStep == 4 || beatStep == 12) ||
                                   (bar == 3 && (beatStep >= 8 && ((beatStep & 1) == 0 || beatStep >= 13)));
            if (duelSnare) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.88f : 0.68f;
                bgm_.snareDecay = bgm_.dSolarSnare;
                bgm_.solarSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.90f : 0.66f;
                bgm_.solarSnareBodyPitch = 1.0f;
                bgm_.solarSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.58f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.34f : 0.24f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kSolarBattleBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.44f : 0.98f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.52f : 1.0f;
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kSolarBattleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kSolarBattleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kSolarBattleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.90f : 0.74f;
                bgm_.solarChoirBrightEnv = 0.96f;
            }
            int8_t leadMidi = kSolarBattleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.98f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.solarLeadBrightEnv = 0.98f;
            }
            int32_t arpOct = (beatStep >= 8) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kSolarHarpArpMidi[halfBar][beatStep & 3] + arpOct);
            bgm_.arpEnv = ((beatStep & 3) == 0 || (beatStep & 3) == 2) ? 0.74f : 0.60f;
            bgm_.solarHarpBrightEnv = 1.0f;
            bgm_.solarHarpPanStep = beatStep & 7;
        } else if (mode == 2) {
            // Mode 2: 170 BPM Solar Emperor FEVER (F Lydian: F -> G -> Am -> C/G)
            if ((beatStep & 3) == 0 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = ((beatStep & 3) == 0) ? 1.06f : 0.86f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.solarTaikoHitEnv = 1.0f;
                bgm_.sidechainEnv = ((beatStep & 3) == 0) ? 0.94f : 0.52f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.94f : 0.72f;
                bgm_.snareDecay = bgm_.dSolarSnare;
                bgm_.solarSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.94f : 0.70f;
                bgm_.solarSnareBodyPitch = 1.0f;
                bgm_.solarSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.64f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.36f : 0.26f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kSolarBonusBassMidi[halfBar] + ((beatStep % 4 == 2 || beatStep % 4 == 3) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.42f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.46f : 1.0f;
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kSolarIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kSolarIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kSolarIdleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.94f : 0.80f;
                bgm_.solarChoirBrightEnv = 1.0f;
            }
            int8_t leadMidi = kSolarBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.solarLeadBrightEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kSolarHarpArpMidi[halfBar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.70f : 0.58f;
            bgm_.solarHarpBrightEnv = 1.0f;
            bgm_.solarHarpPanStep = beatStep & 7;
        } else if (mode == 3) {
            // Mode 3: 182 BPM SOLAR ZENITH RUSH (Blazing Festival Taiko & Symphonic Solar-Trance!)
            if ((beatStep & 3) == 0 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.kickEnv = 1.08f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.solarTaikoHitEnv = 1.0f;
                bgm_.sidechainEnv = 0.98f;
            }
            if (beatStep == 4 || beatStep == 12 || (bar == 3 && (beatStep == 13 || beatStep == 14 || beatStep == 15))) {
                bgm_.snareEnv = (beatStep == 4 || beatStep == 12) ? 0.96f : 0.76f;
                bgm_.snareDecay = bgm_.dSolarSnare;
                bgm_.solarSnareBodyEnv = (beatStep == 4 || beatStep == 12) ? 0.98f : 0.74f;
                bgm_.solarSnareBodyPitch = 1.0f;
                bgm_.solarSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.66f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.38f : 0.28f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int32_t bassMidi = kSolarRushBassMidi[halfBar] + ((beatStep & 1) ? 12 : 0);
            bgm_.bassFreq = midiToHz(bassMidi);
            bgm_.bassEnv = (beatStep % 4 == 0) ? 0.40f : 1.0f;
            bgm_.bassFilterEnv = (beatStep % 4 == 0) ? 0.44f : 1.0f;
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kSolarIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kSolarIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kSolarIdleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.96f : 0.84f;
                bgm_.solarChoirBrightEnv = 1.0f;
            }
            int8_t leadMidi = kSolarRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.solarLeadBrightEnv = 1.0f;
            }
            int32_t rushOct = (beatStep & 2) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kSolarHarpArpMidi[halfBar][beatStep & 3] + rushOct);
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.74f : 0.60f;
            bgm_.solarHarpBrightEnv = 1.0f;
            bgm_.solarHarpPanStep = beatStep & 7;
        }
        return;
    }

    // ========================================================================
    // Theme 17: CYBER_KRUUN (電脳クルーン / 132-168 BPM Futuristic Neon Glitch-Funk Synthwave)
    // ========================================================================
    if (theme == 17) {
        if (mode == 0) {
            // Mode 0: 132 BPM Neon Glitch-Funk Kruun Lounge (Gm9 -> C13 -> Ebmaj7 -> D7#9)
            if (beatStep == 0 || beatStep == 6 || beatStep == 10 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 10) ? 0.94f : 0.78f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0) ? 0.58f : 0.34f;
            }
            if (beatStep == 4 || beatStep == 12 || beatStep == 7 || beatStep == 15) {
                const bool mainSn = (beatStep == 4 || beatStep == 12);
                bgm_.snareEnv = mainSn ? 0.76f : 0.36f;
                bgm_.snareDecay = bgm_.dCyberKruunSnare;
                bgm_.cyberKruunSnareBodyEnv = mainSn ? 0.78f : 0.34f;
                bgm_.cyberKruunSnareBodyPitch = mainSn ? 1.0f : 0.74f;
                bgm_.cyberKruunSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.52f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.30f : 0.22f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int8_t bassMidi = kCyberKruunIdleBassMidi[step64];
            if (bassMidi > 0) {
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassAccent = (bassMidi >= 48);
                bgm_.bassEnv = bgm_.bassAccent ? 0.98f : 0.88f;
                bgm_.bassFilterEnv = bgm_.bassAccent ? 1.0f : 0.76f;
                bgm_.cyberKruunBassSlapEnv = bgm_.bassAccent ? 1.0f : 0.62f;
            }
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 10 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kCyberKruunIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kCyberKruunIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kCyberKruunIdleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 6) ? 0.84f : 0.68f;
                bgm_.cyberKruunVocBrightEnv = 0.94f;
                bgm_.cyberKruunVocFormantStep = (bgm_.cyberKruunVocFormantStep + 1) & 3;
            }
            int8_t leadMidi = kCyberKruunIdleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.86f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.cyberKruunLeadBrightEnv = 0.92f;
            }
            if ((beatStep & 1) == 0 || beatStep == 15) {
                bgm_.arpFreq = midiToHz(kCyberKruunBlipArpMidi[halfBar][beatStep & 3]);
                bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.58f : 0.44f;
                bgm_.cyberKruunBlipBrightEnv = 0.94f;
                bgm_.cyberKruunBlipPanStep = beatStep & 7;
            }
        } else if (mode == 1) {
            // Mode 1: 146 BPM Kruun Orbit Glitch-Funk Suspense (Gm9 -> Ebmaj7 -> F9 -> D7#9)
            if (beatStep == 0 || beatStep == 3 || beatStep == 8 || beatStep == 10 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = (beatStep == 0 || beatStep == 8) ? 1.02f : 0.82f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = (beatStep == 0 || beatStep == 8) ? 0.78f : 0.44f;
            }
            if (beatStep == 4 || beatStep == 12 || beatStep == 7 || beatStep == 15 || (bar == 3 && beatStep >= 13)) {
                const bool mainSn = (beatStep == 4 || beatStep == 12);
                bgm_.snareEnv = mainSn ? 0.90f : 0.58f;
                bgm_.snareDecay = bgm_.dCyberKruunSnare;
                bgm_.cyberKruunSnareBodyEnv = mainSn ? 0.92f : 0.56f;
                bgm_.cyberKruunSnareBodyPitch = 1.0f;
                bgm_.cyberKruunSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.60f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.36f : 0.26f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int8_t bassMidi = kCyberKruunBattleBassMidi[step64];
            if (bassMidi > 0) {
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassAccent = (bassMidi >= 48);
                bgm_.bassEnv = 0.98f;
                bgm_.bassFilterEnv = bgm_.bassAccent ? 1.0f : 0.82f;
                bgm_.cyberKruunBassSlapEnv = bgm_.bassAccent ? 1.0f : 0.70f;
            }
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kCyberKruunIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kCyberKruunIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kCyberKruunIdleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.90f : 0.74f;
                bgm_.cyberKruunVocBrightEnv = 0.98f;
                bgm_.cyberKruunVocFormantStep = (bgm_.cyberKruunVocFormantStep + 1) & 3;
            }
            int8_t leadMidi = kCyberKruunBattleLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 0.96f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.cyberKruunLeadBrightEnv = 0.98f;
            }
            bgm_.arpFreq = midiToHz(kCyberKruunBlipArpMidi[halfBar][beatStep & 3] + ((beatStep >= 8) ? 12 : 0));
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.68f : 0.54f;
            bgm_.cyberKruunBlipBrightEnv = 1.0f;
            bgm_.cyberKruunBlipPanStep = beatStep & 7;
        } else if (mode == 2) {
            // Mode 2: 158 BPM Neon Glitch-Funk 16R FEVER
            if ((beatStep & 3) == 0 || beatStep == 10 || (bar == 3 && beatStep == 14)) {
                bgm_.kickEnv = ((beatStep & 3) == 0) ? 1.06f : 0.86f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = ((beatStep & 3) == 0) ? 0.88f : 0.48f;
            }
            if (beatStep == 4 || beatStep == 12 || beatStep == 7 || beatStep == 15 || (bar == 3 && beatStep == 14)) {
                const bool mainSn = (beatStep == 4 || beatStep == 12);
                bgm_.snareEnv = mainSn ? 0.96f : 0.64f;
                bgm_.snareDecay = bgm_.dCyberKruunSnare;
                bgm_.cyberKruunSnareBodyEnv = mainSn ? 0.96f : 0.64f;
                bgm_.cyberKruunSnareBodyPitch = 1.0f;
                bgm_.cyberKruunSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.64f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.38f : 0.26f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int8_t bassMidi = kCyberKruunBonusBassMidi[step64];
            if (bassMidi > 0) {
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassAccent = (bassMidi >= 48);
                bgm_.bassEnv = 1.0f;
                bgm_.bassFilterEnv = bgm_.bassAccent ? 1.0f : 0.86f;
                bgm_.cyberKruunBassSlapEnv = bgm_.bassAccent ? 1.0f : 0.74f;
            }
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kCyberKruunIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kCyberKruunIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kCyberKruunIdleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.94f : 0.80f;
                bgm_.cyberKruunVocBrightEnv = 1.0f;
                bgm_.cyberKruunVocFormantStep = (bgm_.cyberKruunVocFormantStep + 1) & 3;
            }
            int8_t leadMidi = kCyberKruunBonusLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.02f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.cyberKruunLeadBrightEnv = 1.0f;
            }
            bgm_.arpFreq = midiToHz(kCyberKruunBlipArpMidi[halfBar][beatStep & 3] + ((beatStep & 4) ? 12 : 0));
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.70f : 0.56f;
            bgm_.cyberKruunBlipBrightEnv = 1.0f;
            bgm_.cyberKruunBlipPanStep = beatStep & 7;
        } else if (mode == 3) {
            // Mode 3: 168 BPM CYBER KRUUN OVERDRIVE RUSH
            if ((beatStep & 3) == 0 || beatStep == 10 || (bar == 3 && (beatStep == 14 || beatStep == 15))) {
                bgm_.kickEnv = 1.08f;
                bgm_.kickPitchEnv = 1.0f;
                bgm_.kickPhase = 0.0f;
                bgm_.sidechainEnv = 0.94f;
            }
            if (beatStep == 4 || beatStep == 12 || beatStep == 7 || beatStep == 15 || (bar == 3 && (beatStep == 13 || beatStep == 14))) {
                const bool mainSn = (beatStep == 4 || beatStep == 12);
                bgm_.snareEnv = mainSn ? 0.98f : 0.72f;
                bgm_.snareDecay = bgm_.dCyberKruunSnare;
                bgm_.cyberKruunSnareBodyEnv = mainSn ? 1.0f : 0.72f;
                bgm_.cyberKruunSnareBodyPitch = 1.0f;
                bgm_.cyberKruunSnareBodyPhase = 0.0f;
            }
            if (beatStep % 4 == 2) {
                bgm_.hatEnv = 0.68f;
                bgm_.hatDecay = bgm_.dHatOpenFast;
            } else {
                bgm_.hatEnv = ((beatStep & 1) == 1) ? 0.40f : 0.28f;
                bgm_.hatDecay = bgm_.dHatTight;
            }
            int8_t bassMidi = kCyberKruunRushBassMidi[step64];
            if (bassMidi > 0) {
                bgm_.bassFreq = midiToHz(bassMidi);
                bgm_.bassAccent = (bassMidi >= 48);
                bgm_.bassEnv = 1.0f;
                bgm_.bassFilterEnv = 1.0f;
                bgm_.cyberKruunBassSlapEnv = bgm_.bassAccent ? 1.0f : 0.78f;
            }
            if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
                bgm_.padFreq1 = midiToHz(kCyberKruunIdleChordMidi[halfBar][0]);
                bgm_.padFreq2 = midiToHz(kCyberKruunIdleChordMidi[halfBar][1]);
                bgm_.padFreq3 = midiToHz(kCyberKruunIdleChordMidi[halfBar][2]);
                bgm_.padEnv = (beatStep == 0 || beatStep == 8) ? 0.96f : 0.82f;
                bgm_.cyberKruunVocBrightEnv = 1.0f;
                bgm_.cyberKruunVocFormantStep = (bgm_.cyberKruunVocFormantStep + 1) & 3;
            }
            int8_t leadMidi = kCyberKruunRushLeadMidi[step64];
            if (leadMidi > 0) {
                bgm_.leadFreq = midiToHz(leadMidi);
                bgm_.leadEnv = 1.04f;
                bgm_.leadAttackEnv = 1.0f;
                bgm_.cyberKruunLeadBrightEnv = 1.0f;
            }
            int32_t rushOct = (beatStep & 2) ? 12 : 0;
            bgm_.arpFreq = midiToHz(kCyberKruunBlipArpMidi[halfBar][beatStep & 3] + rushOct);
            bgm_.arpEnv = ((beatStep & 3) == 2) ? 0.74f : 0.60f;
            bgm_.cyberKruunBlipBrightEnv = 1.0f;
            bgm_.cyberKruunBlipPanStep = beatStep & 7;
        }
        return;
    }
}

void AudioEngine::triggerParlorHyperLayer(int32_t mode, int32_t theme, int32_t step) {
    if (mode < 1 || mode > 3) return;
    const int32_t bar = (step >> 4) & 3;
    const int32_t halfBar = (step >> 3) & 7;
    const int32_t beatStep = step & 15;
    const int32_t step64 = step & 63;

    // 1. Resolve exact current 3-note chord harmony for EVERY theme so the supersaw brass/chord wall
    //    never clashes with any of the 16 unique musical genres or keys!
    auto setWallTriad = [&](int8_t m1, int8_t m2, int8_t m3) {
        bgm_.wallFreq1 = midiToHz(m1);
        bgm_.wallFreq2 = midiToHz(m2);
        bgm_.wallFreq3 = midiToHz(m3);
    };

    if (theme == 0 && mode == 2) {
        setWallTriad(kBonusArpMidi[bar][0], kBonusArpMidi[bar][1], kBonusArpMidi[bar][2]);
    } else if (theme == 0 && mode == 3) {
        setWallTriad(kRushArpMidi[bar][0], kRushArpMidi[bar][1], kRushArpMidi[bar][2]);
    } else if (theme == 1 && mode == 2) {
        setWallTriad(kEvaBonusArpMidi[halfBar][0], kEvaBonusArpMidi[halfBar][1], kEvaBonusArpMidi[halfBar][2]);
    } else if (theme == 1 && mode == 3) {
        setWallTriad(kEvaRushArpMidi[halfBar][0], kEvaRushArpMidi[halfBar][1], kEvaRushArpMidi[halfBar][2]);
    } else if (theme == 3 && mode == 2) {
        setWallTriad(kOceanBonusArpMidi[bar][0], kOceanBonusArpMidi[bar][1], kOceanBonusArpMidi[bar][2]);
    } else if (theme == 3 && mode == 3) {
        setWallTriad(kOceanRushArpMidi[bar][0], kOceanRushArpMidi[bar][1], kOceanRushArpMidi[bar][2]);
    } else if (theme == 4 && mode == 2) {
        setWallTriad(kCyberBonusArpMidi[bar][0], kCyberBonusArpMidi[bar][1], kCyberBonusArpMidi[bar][2]);
    } else if (theme == 4 && mode == 3) {
        setWallTriad(kCyberRushArpMidi[bar][0], kCyberRushArpMidi[bar][1], kCyberRushArpMidi[bar][2]);
    } else if (theme == 5 && mode == 2) {
        setWallTriad(kHaneBonusArpMidi[bar][0], kHaneBonusArpMidi[bar][1], kHaneBonusArpMidi[bar][2]);
    } else if (theme == 5 && mode == 3) {
        setWallTriad(kHaneRushArpMidi[bar][0], kHaneRushArpMidi[bar][1], kHaneRushArpMidi[bar][2]);
    } else if (theme == 8) {
        // Sengoku D Hirajoshi progression: Dm -> Bb -> C -> A5
        static constexpr int8_t kSengokuWallMidi[4][3] = {
            {62, 65, 69},  // Dm
            {58, 62, 65},  // Bb
            {60, 64, 67},  // C
            {57, 64, 69}   // A5
        };
        setWallTriad(kSengokuWallMidi[bar][0], kSengokuWallMidi[bar][1], kSengokuWallMidi[bar][2]);
    } else {
        // Themes 2, 6, 7, 9..17 (and Mode 1 of Themes 0..5) populate padFreq1/2/3 directly
        bgm_.wallFreq1 = (bgm_.padFreq1 > 80.0f) ? bgm_.padFreq1 : (bgm_.bassFreq * 4.0f);
        bgm_.wallFreq2 = (bgm_.padFreq2 > 80.0f) ? bgm_.padFreq2 : (bgm_.wallFreq1 * 1.25f);
        bgm_.wallFreq3 = (bgm_.padFreq3 > 80.0f) ? bgm_.padFreq3 : (bgm_.wallFreq1 * 1.4983f);
    }

    if (mode == 1) {
        // REACH / SP_BATTLE: Frantic tension with rising drum fills & urgent syncopated brass stabs!
        if (step64 == 0 || step64 == 32) {
            bgm_.crashEnv = 0.78f;
        }
        // Accelerating rising snare/clap drum fills on Bar 1 end & all of Bar 3 second half!
        if (beatStep == 4 || beatStep == 12) {
            bgm_.clapEnv = std::max(bgm_.clapEnv, 0.58f);
        }
        if ((bar == 1 && (beatStep == 12 || beatStep == 14 || beatStep == 15)) ||
            (bar == 3 && beatStep >= 8)) {
            float fillRamp = (bar == 3)
                ? (0.50f + 0.50f * (static_cast<float>(beatStep - 8) / 7.0f))
                : 0.72f;
            bgm_.snareEnv = std::max(bgm_.snareEnv, fillRamp * 0.92f);
            bgm_.clapEnv = std::max(bgm_.clapEnv, fillRamp * 0.85f);
            if (bar == 3 && beatStep >= 12) {
                bgm_.kickEnv = std::max(bgm_.kickEnv, 0.88f);
                bgm_.kickPitchEnv = 1.0f;
            }
        }
        // Urgent syncopated tension stabs climbing in brightness across bars 0 -> 3
        if (beatStep == 0 || beatStep == 3 || beatStep == 6 || beatStep == 8 || beatStep == 11 || beatStep == 14) {
            float barTension = 0.70f + 0.10f * static_cast<float>(bar);
            bgm_.wallEnv = barTension;
            bgm_.wallBrightEnv = clampf(0.55f + 0.15f * static_cast<float>(bar), 0.55f, 1.0f);
        }
        if ((beatStep & 1) == 0 && bar >= 2) {
            bgm_.sparkleEnv = 0.42f + 0.14f * static_cast<float>(bar - 2);
        }
    } else {
        // BONUS (mode 2) & RUSH (mode 3): FULL TOKYO PARLOR "ドンガラガッシャン!!" EUPHORIA!
        const bool isRush = (mode == 3);
        // Explosive crashing cymbals on Bar 0 & Bar 2 downbeats (+ Bar 1 & Bar 3 hits in RUSH!)
        if (step64 == 0 || step64 == 32 || (isRush && (step64 == 16 || step64 == 48))) {
            bgm_.crashEnv = isRush ? 1.0f : 0.90f;
        }
        // Punchy stereo layered parlor clap on beats 2 & 4 + Bar 3 climax drum fill!
        if (beatStep == 4 || beatStep == 12) {
            bgm_.clapEnv = isRush ? 0.96f : 0.86f;
        }
        if (bar == 3 && beatStep >= 12) {
            float fillBoost = 0.75f + 0.08f * static_cast<float>(beatStep - 12);
            bgm_.snareEnv = std::max(bgm_.snareEnv, fillBoost);
            bgm_.clapEnv = std::max(bgm_.clapEnv, fillBoost);
            if (isRush && beatStep == 14) {
                bgm_.kickEnv = std::max(bgm_.kickEnv, 0.95f);
                bgm_.kickPitchEnv = 1.0f;
            }
        }
        // Thick pumping supersaw brass/chord fanfare hits on downbeats + energetic offbeat chord pumps!
        if (beatStep == 0) {
            bgm_.wallEnv = (bar == 0 || bar == 2) ? 1.0f : 0.90f;
            bgm_.wallBrightEnv = 1.0f;
        } else if (beatStep == 2 || beatStep == 6 || beatStep == 8 || beatStep == 10 || beatStep == 14) {
            bgm_.wallEnv = isRush ? 0.88f : 0.78f;
            bgm_.wallBrightEnv = (beatStep == 8) ? 0.92f : 0.72f;
        }
        // Hyper-energetic 16th-note sparkling arcade high-arp shimmer!
        bgm_.sparkleEnv = ((beatStep & 1) == 0) ? (isRush ? 0.82f : 0.68f) : (isRush ? 0.54f : 0.38f);
    }
}

void AudioEngine::renderBgmSample(
    int32_t targetMode,
    int32_t targetTheme,
    bool bgmMuted,
    bool signatureActive,
    float dt,
    float& outL,
    float& outR
) {
    targetTheme = std::max(0, std::min(kNumMachineThemes - 1, targetTheme));

    // Smooth click-free theme & live mode switching: ramp gain smoothly to zero before resetting
    // sequence phase & filter states, preventing any waveform seam click at high parlor BGM loudness!
    if (targetTheme != bgm_.activeTheme) {
        bgm_.pendingTheme = targetTheme;
    } else {
        bgm_.pendingTheme = -1;
    }

    const bool isFreezeTarget = (targetMode == static_cast<int32_t>(BgmMode::SilenceFreeze));
    if (!isFreezeTarget && targetMode != bgm_.activeMode) {
        bgm_.pendingMode = targetMode;
    } else {
        bgm_.pendingMode = -1;
    }

    const bool switchingTheme = (bgm_.pendingTheme >= 0 && bgm_.pendingTheme != bgm_.activeTheme);
    const bool switchingMode = (!switchingTheme && bgm_.pendingMode >= 0 && bgm_.pendingMode != bgm_.activeMode);

    if ((switchingTheme || switchingMode) && bgm_.gainSmoothed <= 0.0005f) {
        bgm_.gainSmoothed = 0.0f;
        bgm_.resetSequence();
        if (switchingTheme) {
            bgm_.activeTheme = bgm_.pendingTheme;
            bgm_.pendingTheme = -1;
        }
        bgm_.activeMode = isFreezeTarget ? targetMode : ((bgm_.pendingMode >= 0) ? bgm_.pendingMode : targetMode);
        bgm_.pendingMode = -1;
        const bool idleSequenced = (bgm_.activeTheme >= 7 && bgm_.activeTheme < kNumMachineThemes);
        if ((bgm_.activeMode >= 1 && bgm_.activeMode <= 3) || (bgm_.activeMode == 0 && idleSequenced)) {
            triggerBgmStep(bgm_.activeMode, bgm_.activeTheme, 0);
            triggerParlorHyperLayer(bgm_.activeMode, bgm_.activeTheme, 0);
            bgm_.stepIndex = 1;
        }
    } else if (!switchingTheme && !switchingMode && isFreezeTarget) {
        bgm_.activeMode = targetMode;
    }

    const int32_t theme = bgm_.activeTheme;
    const int32_t renderMode = (bgm_.activeMode >= 0) ? bgm_.activeMode : targetMode;
    const bool stillSwitching = (bgm_.pendingTheme >= 0 && bgm_.pendingTheme != bgm_.activeTheme) ||
                                (bgm_.pendingMode >= 0 && bgm_.pendingMode != bgm_.activeMode);

    // High-energy Tokyo Parlor BGM gain staging (4x-6x louder than v2.0.2!):
    // - IDLE:  lively & crisp parlor groove (~0.09-0.13 RMS)
    // - REACH: frantic tension (~0.15-0.21 RMS)
    // - BONUS: explosive parlor euphoria (~0.21-0.28 RMS)
    // - RUSH:  maximum adrenaline euphoria (~0.24-0.31 RMS)
    float targetGain = 0.0f;
    if (!bgmMuted && !stillSwitching) {
        switch (renderMode) {
            case 0:
                targetGain = (theme >= 7)
                    ? ((theme == 8 || theme == 10) ? 0.58f : 0.68f)
                    : 0.45f;
                break;
            case 1: targetGain = (theme == 8 || theme == 10) ? 0.76f : 0.86f; break;
            case 2: targetGain = (theme == 8 || theme == 10) ? 0.86f : 0.96f; break;
            case 3: targetGain = (theme == 8 || theme == 10) ? 0.92f : 1.00f; break;
            case 4:
            default: targetGain = 0.0f; break;
        }
    }

    // Smooth click-free gain slew: 3 ms for FREEZE/mute, 6 ms for live mode/theme crossfade, 35 ms musical fade-in
    float slewStep = 1.0f / (sampleRate_ * 0.035f);
    if (bgmMuted || isFreezeTarget) {
        slewStep = 1.0f / (sampleRate_ * 0.003f);
    } else if (stillSwitching) {
        slewStep = 1.0f / (sampleRate_ * 0.006f);
    }

    if (bgm_.gainSmoothed < targetGain) {
        bgm_.gainSmoothed = std::min(targetGain, bgm_.gainSmoothed + slewStep);
    } else if (bgm_.gainSmoothed > targetGain) {
        bgm_.gainSmoothed = std::max(targetGain, bgm_.gainSmoothed - slewStep);
    }

    // Snappy automatic FX ducking so Saki-bare / GimmickCrash / FeverFanfare explode right over loud parlor BGM
    float duckTarget = signatureActive ? 0.46f : 1.0f;
    float duckCoeff = signatureActive ? (dt / 0.006f) : (dt / 0.180f);
    bgm_.duckSmoothed += (duckTarget - bgm_.duckSmoothed) * clampf(duckCoeff, 0.0f, 1.0f);

    float masterBgmGain = bgm_.gainSmoothed * bgm_.duckSmoothed;
    if (masterBgmGain < 0.0001f) {
        return;
    }

    // Use renderMode below so fade-out finishes on the outgoing mode cleanly before switching
    targetMode = renderMode;

    // Mode 0: IDLE — lively, crisp Tokyo parlor lounge grooves (Themes 7..15 run full rhythmic sequences below)
    if (targetMode == 0 && theme < 7) {
        if (theme == 6) {
            // HAOU_FIST IDLE: Punchy half-time (82 BPM) stadium stomp + E5 power-chord crunch + brass call
            const float stompStepSamples = (sampleRate_ * 60.0f) / (82.0f * 2.0f);  // 8th-note steps at 82 BPM
            bgm_.rockIdlePos += 1.0f;
            if (bgm_.rockIdlePos >= stompStepSamples) {
                bgm_.rockIdlePos -= stompStepSamples;
                const int32_t s = bgm_.rockIdleStep & 7;
                if (s == 0 || s == 1 || s == 4 || (s == 7 && (bgm_.rockIdleStep & 8))) {
                    bgm_.rockIdleKickEnv = (s == 0 || s == 4) ? 1.0f : 0.80f;
                    bgm_.rockIdleKickPitch = 1.0f;
                    bgm_.rockIdleKickPhase = 0.0f;
                    if (s == 0 || s == 4) {
                        bgm_.rockIdleChordEnv = 0.85f;
                    }
                }
                if (s == 2 || s == 6) {
                    bgm_.rockIdleSnareEnv = 0.72f;
                }
                bgm_.rockIdleStep = (bgm_.rockIdleStep + 1) & 15;
            }

            // Deep half-time stadium stomp kick
            float stomp = 0.0f;
            if (bgm_.rockIdleKickEnv > 0.001f) {
                float fStomp = 42.0f + 92.0f * bgm_.rockIdleKickPitch;
                bgm_.rockIdleKickPhase = wrapTwoPi(bgm_.rockIdleKickPhase + kTwoPi * fStomp * dt);
                stomp = fastTanh(1.85f * fastSin(bgm_.rockIdleKickPhase)) * bgm_.rockIdleKickEnv * 0.65f;
                bgm_.rockIdleKickEnv *= bgm_.dRockIdleKick;
                bgm_.rockIdleKickPitch *= bgm_.dKickPitch;
            } else {
                bgm_.rockIdleKickEnv = 0.0f;
            }

            // Warm gated arena clap/tom thump
            float clapL = 0.0f;
            float clapR = 0.0f;
            if (bgm_.rockIdleSnareEnv > 0.001f) {
                float n = fastNoise(bgm_.noiseState);
                bgm_.rockIdleSnareLp = flushDenormal(bgm_.rockIdleSnareLp + 0.18f * (n - bgm_.rockIdleSnareLp));
                float clap = fastTanh(bgm_.rockIdleSnareLp * 1.55f) * bgm_.rockIdleSnareEnv * 0.44f;
                clapL = clap * 0.94f;
                clapR = clap * 1.06f;
                bgm_.rockIdleSnareEnv *= bgm_.dRockIdleSnare;
            } else {
                bgm_.rockIdleSnareEnv = 0.0f;
            }

            // Rich E5 arena power-chord tension crunch
            bgm_.lfoPhase = wrapTwoPi(bgm_.lfoPhase + kTwoPi * 0.25f * dt);
            float drift = 0.5f + 0.5f * fastSin(bgm_.lfoPhase);
            bgm_.idlePhase1 = wrapTwoPi(bgm_.idlePhase1 + kTwoPi * kIdlePadHz[6][0] * dt);
            bgm_.idlePhase2 = wrapTwoPi(bgm_.idlePhase2 + kTwoPi * kIdlePadHz[6][1] * dt);
            bgm_.idlePhase3 = wrapTwoPi(bgm_.idlePhase3 + kTwoPi * kIdlePadHz[6][2] * dt);
            float droneAmp = 0.34f + 0.28f * bgm_.rockIdleChordEnv;
            float droneL = fastTanh((fastSin(bgm_.idlePhase1) * 0.48f +
                                     fastSin(bgm_.idlePhase2 + 0.2f * drift) * 0.34f +
                                     fastSin(bgm_.idlePhase3) * 0.24f * (0.4f + 0.6f * drift)) * 1.65f) * droneAmp;
            float droneR = fastTanh((fastSin(bgm_.idlePhase1 + 0.35f) * 0.48f +
                                     fastSin(bgm_.idlePhase2 - 0.2f * drift) * 0.34f +
                                     fastSin(bgm_.idlePhase3 + 0.7f) * 0.24f * (0.4f + 0.6f * (1.0f - drift))) * 1.65f) * droneAmp;
            bgm_.rockIdleChordEnv *= bgm_.dRockIdleChord;

            // Lively heroic E Dorian brass-horn call
            bgm_.idleTimer += dt;
            if (bgm_.idleTimer >= (kIdleChimeInterval[6] * 0.55f)) {
                bgm_.idleTimer -= (kIdleChimeInterval[6] * 0.55f);
                bgm_.idleChimeFreq = kIdleChimeHz[6][bgm_.idleNoteIdx % 6];
                bgm_.idleNoteIdx = (bgm_.idleNoteIdx + 1) % 6;
                bgm_.idleChimeEnv = 0.54f;
            }
            float callL = 0.0f;
            float callR = 0.0f;
            if (bgm_.idleChimeEnv > 0.001f) {
                bgm_.idleChimePhase = wrapTwoPi(bgm_.idleChimePhase + kTwoPi * bgm_.idleChimeFreq * dt);
                float c = fastTanh((fastSin(bgm_.idleChimePhase) * 0.68f +
                                    fastSin(bgm_.idleChimePhase * 2.0f) * 0.24f +
                                    fastSin(bgm_.idleChimePhase * 3.0f) * 0.12f) * 1.45f) * bgm_.idleChimeEnv;
                float p = (bgm_.idleNoteIdx & 1) ? 0.64f : 0.36f;
                callL = c * (1.0f - p) * 1.35f;
                callR = c * p * 1.35f;
                bgm_.idleChimeEnv *= bgm_.dIdleChime;
            } else {
                bgm_.idleChimeEnv = 0.0f;
            }

            float rawL = (stomp + clapL + droneL + callL) * masterBgmGain;
            float rawR = (stomp + clapR + droneR + callR) * masterBgmGain;
            outL += fastTanh(rawL * 1.18f);
            outR += fastTanh(rawR * 1.18f);
            return;
        }

        // Themes 0..5 IDLE: Lively, crisp Tokyo parlor lounge groove (beats + pulsing floor bass + shimmering pad + active chime arps!)
        static constexpr float kIdleLoungeBpm[6] = {132.0f, 124.0f, 128.0f, 126.0f, 138.0f, 128.0f};
        const float loungeStepSamples = (sampleRate_ * 60.0f) / (kIdleLoungeBpm[theme] * 4.0f);  // 16th notes
        bgm_.idleGroovePos += 1.0f;
        if (bgm_.idleGroovePos >= loungeStepSamples) {
            bgm_.idleGroovePos -= loungeStepSamples;
            const int32_t gStep = bgm_.idleGrooveStep & 15;
            const bool kickHit = (theme == 3)
                ? (gStep == 0 || gStep == 3 || gStep == 8 || gStep == 11)
                : ((gStep & 3) == 0);
            if (kickHit) {
                bgm_.idleKickEnv = (gStep == 0 || gStep == 8) ? 0.88f : 0.72f;
                bgm_.idleKickPitch = 1.0f;
                bgm_.idleKickPhase = 0.0f;
            }
            if ((gStep & 1) == 0) {
                bgm_.idleHatEnv = (gStep & 2) ? 0.56f : 0.26f;
            }
            if (gStep == 0 || gStep == 2 || gStep == 6 || gStep == 8 || gStep == 10 || gStep == 14) {
                bgm_.idleBassEnv = (gStep == 0 || gStep == 8) ? 0.90f : 0.68f;
            }
            if (gStep == 0 || gStep == 4 || gStep == 6 || gStep == 10 || gStep == 12 || gStep == 14) {
                bgm_.idleChimeFreq = kIdleChimeHz[theme][bgm_.idleNoteIdx % 6];
                bgm_.idleNoteIdx = (bgm_.idleNoteIdx + 1) % 6;
                bgm_.idleChimeEnv = (gStep == 0 || gStep == 12) ? 0.58f : 0.42f;
            }
            bgm_.idleGrooveStep = (bgm_.idleGrooveStep + 1) & 15;
        }

        // Soft punchy parlor lounge kick
        float lKick = 0.0f;
        if (bgm_.idleKickEnv > 0.001f) {
            float fk = 48.0f + 86.0f * bgm_.idleKickPitch;
            bgm_.idleKickPhase = wrapTwoPi(bgm_.idleKickPhase + kTwoPi * fk * dt);
            lKick = fastTanh(1.65f * fastSin(bgm_.idleKickPhase)) * bgm_.idleKickEnv * 0.48f;
            bgm_.idleKickEnv *= bgm_.dIdleKick;
            bgm_.idleKickPitch *= bgm_.dKickPitch;
        } else {
            bgm_.idleKickEnv = 0.0f;
        }

        // Crisp parlor hi-hat / shaker pulse
        float lHatL = 0.0f;
        float lHatR = 0.0f;
        if (bgm_.idleHatEnv > 0.001f) {
            float nH = fastNoise(bgm_.noiseState);
            bgm_.idleHatLp = flushDenormal(bgm_.idleHatLp + 0.34f * (nH - bgm_.idleHatLp));
            float hSig = (nH - bgm_.idleHatLp) * bgm_.idleHatEnv * 0.18f;
            lHatL = hSig * 0.86f;
            lHatR = hSig * 1.14f;
            bgm_.idleHatEnv *= bgm_.dIdleHat;
        } else {
            bgm_.idleHatEnv = 0.0f;
        }

        // Warm rhythmic floor bass locked 2 octaves below the theme's pad root
        float lBass = 0.0f;
        if (bgm_.idleBassEnv > 0.001f) {
            float fBass = kIdlePadHz[theme][0] * 0.25f;
            float incB = fBass * dt;
            bgm_.idleBassPhase = wrap01(bgm_.idleBassPhase + incB);
            float bRaw = fastSin(kTwoPi * bgm_.idleBassPhase) * 0.65f + blepSaw(bgm_.idleBassPhase, incB) * 0.42f;
            bgm_.idleBassLp = flushDenormal(bgm_.idleBassLp + 0.14f * (bRaw - bgm_.idleBassLp));
            lBass = fastTanh(bgm_.idleBassLp * 1.45f) * bgm_.idleBassEnv * 0.44f;
            bgm_.idleBassEnv *= bgm_.dIdleBass;
        } else {
            bgm_.idleBassEnv = 0.0f;
        }

        float lfoRate = (theme == 4) ? 0.38f : ((theme == 3) ? 0.28f : 0.22f);
        bgm_.lfoPhase = wrapTwoPi(bgm_.lfoPhase + kTwoPi * lfoRate * dt);
        float drift = 0.5f + 0.5f * fastSin(bgm_.lfoPhase);

        bgm_.idlePhase1 = wrapTwoPi(bgm_.idlePhase1 + kTwoPi * kIdlePadHz[theme][0] * dt);
        bgm_.idlePhase2 = wrapTwoPi(bgm_.idlePhase2 + kTwoPi * kIdlePadHz[theme][1] * dt);
        bgm_.idlePhase3 = wrapTwoPi(bgm_.idlePhase3 + kTwoPi * kIdlePadHz[theme][2] * dt);

        float padPump = 1.0f - 0.28f * bgm_.idleKickEnv;
        float padL = 0.0f;
        float padR = 0.0f;
        if (theme == 2) {
            // Gothic cathedral organ/choir shimmer
            padL = (fastSin(bgm_.idlePhase1) * 0.40f + fastSin(bgm_.idlePhase1 * 2.0f) * 0.16f +
                    fastSin(bgm_.idlePhase2 + 0.3f * drift) * 0.32f +
                    fastSin(bgm_.idlePhase3) * 0.24f * (0.4f + 0.6f * drift)) * 0.52f * padPump;
            padR = (fastSin(bgm_.idlePhase1 + 0.4f) * 0.40f + fastSin(bgm_.idlePhase1 * 2.0f) * 0.16f +
                    fastSin(bgm_.idlePhase2 - 0.3f * drift) * 0.32f +
                    fastSin(bgm_.idlePhase3 + 1.0f) * 0.24f * (0.4f + 0.6f * (1.0f - drift))) * 0.52f * padPump;
        } else if (theme == 4) {
            // Neon cyber glassy FM pad shimmer
            float fm = 0.42f * drift * fastSin(bgm_.idlePhase3);
            padL = (fastSin(bgm_.idlePhase1 + fm) * 0.40f +
                    fastSin(bgm_.idlePhase2) * 0.32f +
                    fastSin(bgm_.idlePhase3) * 0.24f * (0.4f + 0.6f * drift)) * 0.52f * padPump;
            padR = (fastSin(bgm_.idlePhase1 - fm + 0.5f) * 0.40f +
                    fastSin(bgm_.idlePhase2 + 0.4f) * 0.32f +
                    fastSin(bgm_.idlePhase3 + 1.2f) * 0.24f * (0.4f + 0.6f * (1.0f - drift))) * 0.52f * padPump;
        } else if (theme == 5) {
            // Warm vintage Fmaj9 lounge organ / vibraphone pad with gentle stereo tremolo
            float tremL = 0.86f + 0.14f * fastSin(bgm_.lfoPhase * 6.0f);
            float tremR = 0.86f + 0.14f * fastSin(bgm_.lfoPhase * 6.0f + 1.5708f);
            padL = (fastSin(bgm_.idlePhase1) * 0.40f + fastSin(bgm_.idlePhase1 * 2.0f) * 0.16f +
                    fastSin(bgm_.idlePhase2 + 0.25f * drift) * 0.30f +
                    fastSin(bgm_.idlePhase3) * 0.24f * (0.55f + 0.45f * drift)) * 0.52f * tremL * padPump;
            padR = (fastSin(bgm_.idlePhase1 + 0.35f) * 0.40f + fastSin(bgm_.idlePhase1 * 2.0f) * 0.16f +
                    fastSin(bgm_.idlePhase2 - 0.25f * drift) * 0.30f +
                    fastSin(bgm_.idlePhase3 + 0.85f) * 0.24f * (0.55f + 0.45f * (1.0f - drift))) * 0.52f * tremR * padPump;
        } else {
            padL = (fastSin(bgm_.idlePhase1) * 0.44f +
                    fastSin(bgm_.idlePhase2 + 0.4f * drift) * 0.34f +
                    fastSin(bgm_.idlePhase3) * 0.22f * (0.4f + 0.6f * drift)) * 0.52f * padPump;
            padR = (fastSin(bgm_.idlePhase1 + 0.5f) * 0.44f +
                    fastSin(bgm_.idlePhase2 - 0.4f * drift) * 0.34f +
                    fastSin(bgm_.idlePhase3 + 1.1f) * 0.22f * (0.4f + 0.6f * (1.0f - drift))) * 0.52f * padPump;
        }

        float chimeL = 0.0f;
        float chimeR = 0.0f;
        if (bgm_.idleChimeEnv > 0.001f) {
            bgm_.idleChimePhase = wrapTwoPi(bgm_.idleChimePhase + kTwoPi * bgm_.idleChimeFreq * dt);
            float c = 0.0f;
            if (theme == 3) {
                // Ocean marimba droplet (fundamental + woody 2nd overtone)
                c = (fastSin(bgm_.idleChimePhase) * 0.78f +
                     fastSin(bgm_.idleChimePhase * 2.0f) * 0.24f) * bgm_.idleChimeEnv;
                bgm_.idleChimeEnv *= bgm_.dIdleMarimba;
            } else if (theme == 1) {
                // Heroic fifth sonar ping
                c = (fastSin(bgm_.idleChimePhase) * 0.68f +
                     fastSin(bgm_.idleChimePhase * 1.4983f) * 0.34f) * bgm_.idleChimeEnv;
                bgm_.idleChimeEnv *= bgm_.dIdleMarimba;
            } else if (theme == 4) {
                // Cyber crystal FM blip
                c = fastSin(bgm_.idleChimePhase + 0.7f * bgm_.idleChimeEnv * fastSin(bgm_.idleChimePhase * 2.0f)) * bgm_.idleChimeEnv;
                bgm_.idleChimeEnv *= bgm_.dIdleMarimba;
            } else if (theme == 5) {
                // Warm vintage Showa parlor brass-bell / vibraphone chime
                c = (fastSin(bgm_.idleChimePhase) * 0.68f +
                     fastSin(bgm_.idleChimePhase * 2.0f) * 0.24f +
                     fastSin(bgm_.idleChimePhase * 3.0f) * 0.12f * bgm_.idleChimeEnv) * bgm_.idleChimeEnv;
                bgm_.idleChimeEnv *= bgm_.dIdleMarimba;
            } else {
                c = (fastSin(bgm_.idleChimePhase) * 0.76f + fastSin(bgm_.idleChimePhase * 2.0f) * 0.24f) * bgm_.idleChimeEnv;
                bgm_.idleChimeEnv *= bgm_.dIdleMarimba;
            }
            float p = (bgm_.idleNoteIdx & 1) ? 0.66f : 0.34f;
            chimeL = c * (1.0f - p) * 1.35f;
            chimeR = c * p * 1.35f;
        } else {
            bgm_.idleChimeEnv = 0.0f;
        }

        float rawL = (lKick + lBass + lHatL + padL + chimeL) * masterBgmGain;
        float rawR = (lKick + lBass + lHatR + padR + chimeR) * masterBgmGain;
        bgm_.busTameLpL = flushDenormal(bgm_.busTameLpL + 0.58f * (rawL - bgm_.busTameLpL));
        bgm_.busTameLpR = flushDenormal(bgm_.busTameLpR + 0.58f * (rawR - bgm_.busTameLpR));
        outL += fastTanh(bgm_.busTameLpL * 1.14f);
        outR += fastTanh(bgm_.busTameLpR * 1.14f);
        return;
    }

    // Active rhythmic modes (1 = SP_BATTLE, 2 = BONUS, 3 = RUSH; plus Mode 0 sequences for Themes 7..11)
    const int32_t modeIdx = std::max(0, std::min(2, targetMode - 1));
    float bpm = kThemeBpm[theme][modeIdx];
    if (targetMode == 0 && theme == 7) {
        bpm = kLupinIdleBpm;
    } else if (targetMode == 0 && theme == 8) {
        bpm = kSengokuIdleBpm;
    } else if (targetMode == 0 && theme == 9) {
        bpm = kStellarIdleBpm;
    } else if (targetMode == 0 && theme == 10) {
        bpm = kRaijinIdleBpm;
    } else if (targetMode == 0 && theme == 11) {
        bpm = kDragonIdleBpm;
    } else if (targetMode == 0 && theme == 12) {
        bpm = kValkyrieIdleBpm;
    } else if (targetMode == 0 && theme == 13) {
        bpm = kPharaohIdleBpm;
    } else if (targetMode == 0 && theme == 14) {
        bpm = kPrismIdleBpm;
    } else if (targetMode == 0 && theme == 15) {
        bpm = kAbyssalIdleBpm;
    } else if (targetMode == 0 && theme == 16) {
        bpm = kSolarIdleBpm;
    } else if (targetMode == 0 && theme == 17) {
        bpm = kCyberKruunIdleBpm;
    }
    const float samplesPer16th = (sampleRate_ * 60.0f) / (bpm * 4.0f);
    // Authentic swing grooves preserving exact mean BPM:
    // - Theme 5: 62/38 swung 8th division
    // - Theme 7: 56/44 swung 16th Tokyo acid-jazz funk pocket
    // - Theme 13: 60/40 swung 8th Egyptian Big-Band Swing pocket
    // - Theme 17: 54/46 swung 16th neon glitch-funk arcade pocket
    float stepDuration = samplesPer16th;
    if (theme == 5) {
        const int32_t prevStep = (bgm_.stepIndex - 1) & 3;
        stepDuration = samplesPer16th * ((prevStep & 2) ? 0.76f : 1.24f);
    } else if (theme == 7) {
        const int32_t prevStep = (bgm_.stepIndex - 1) & 1;
        stepDuration = samplesPer16th * (prevStep ? 0.88f : 1.12f);
    } else if (theme == 13) {
        const int32_t prevStep = (bgm_.stepIndex - 1) & 3;
        stepDuration = samplesPer16th * ((prevStep & 2) ? 0.80f : 1.20f);
    } else if (theme == 17) {
        const int32_t prevStep = (bgm_.stepIndex - 1) & 1;
        stepDuration = samplesPer16th * (prevStep ? 0.92f : 1.08f);
    }

    bgm_.stepSamplePos += 1.0f;
    if (bgm_.stepSamplePos >= stepDuration) {
        bgm_.stepSamplePos -= stepDuration;
        triggerBgmStep(targetMode, theme, bgm_.stepIndex);
        triggerParlorHyperLayer(targetMode, theme, bgm_.stepIndex);
        bgm_.stepIndex = (bgm_.stepIndex + 1) & 63;
    }

    // 1. Theme-Tailored Kick Drum
    float kick = 0.0f;
    if (bgm_.kickEnv > 0.001f) {
        float baseKick = (targetMode == 1) ? 42.0f : 47.0f;
        float sweepKick = (targetMode == 3) ? 128.0f : 110.0f;
        float kickDecay = (targetMode == 3) ? bgm_.dKickTight : bgm_.dKickSlow;
        float pitchDecay = bgm_.dKickPitch;
        float drive = 1.65f;

        if (theme == 1) {
            baseKick = 38.0f;
            sweepKick = 105.0f;
            drive = 1.85f;
        } else if (theme == 2) {
            baseKick = 46.0f;
            sweepKick = 148.0f;
            kickDecay = bgm_.dKickPunch;
            pitchDecay = bgm_.dKickPitchTight;
            drive = 1.75f;
        } else if (theme == 3) {
            baseKick = 56.0f;
            sweepKick = 68.0f;
            drive = 1.25f;
        } else if (theme == 4) {
            baseKick = 48.0f;
            sweepKick = 155.0f;
            kickDecay = bgm_.dKickPunch;
            pitchDecay = bgm_.dKickPitchTight;
            drive = 1.70f;
        } else if (theme == 5) {
            baseKick = 52.0f;
            sweepKick = 58.0f;
            kickDecay = bgm_.dKickJazz;
            drive = 1.18f;
        } else if (theme == 6) {
            baseKick = 44.0f;
            sweepKick = 152.0f;
            kickDecay = bgm_.dRockKick;
            pitchDecay = bgm_.dKickPitchTight;
            drive = 1.85f;
        } else if (theme == 7) {
            baseKick = 46.0f;
            sweepKick = 118.0f;
            kickDecay = bgm_.dFunkKick;
            pitchDecay = bgm_.dKickPitchTight;
            drive = 1.52f;
        } else if (theme == 8) {
            // SENGOKU_ZAN: Deep thunderous 52 Hz chest-shaking O-Daiko festival war drum!
            baseKick = 52.0f;
            sweepKick = 88.0f;
            kickDecay = bgm_.dSengokuOdaiko;
            pitchDecay = bgm_.dSengokuOdaikoPitch;
            drive = 1.62f;
        } else if (theme == 9) {
            // STELLAR_ANGEL: Baroque timpani in Mode 1 / punchy euphoric 4-on-the-floor trance kick in FEVER & RUSH!
            if (targetMode == 1) {
                baseKick = 48.0f;
                sweepKick = 74.0f;
                kickDecay = bgm_.dStellarTimpani;
                pitchDecay = bgm_.dKickPitch;
                drive = 1.38f;
            } else {
                baseKick = 45.0f;
                sweepKick = 138.0f;
                kickDecay = bgm_.dStellarTranceKick;
                pitchDecay = bgm_.dKickPitchTight;
                drive = 1.62f;
            }
        } else if (theme == 10) {
            // RAIJIN_GOD: Punchy Taiko/Electro Hybrid Kick — deep 44 Hz seismic sub + tight 154 Hz punch drop!
            baseKick = (targetMode == 0) ? 46.0f : 44.0f;
            sweepKick = (targetMode == 0) ? 124.0f : 154.0f;
            kickDecay = (targetMode == 0) ? bgm_.dKickSlow : bgm_.dRaijinKick;
            pitchDecay = bgm_.dRaijinKickPitch;
            drive = 1.78f;
        } else if (theme == 11) {
            // DRAGON_PHOENIX: Thundering Double-Kick & Imperial Palace Taiko Hybrid!
            baseKick = (targetMode == 0) ? 50.0f : 44.0f;
            sweepKick = (targetMode == 0) ? 94.0f : 148.0f;
            kickDecay = (targetMode == 0) ? bgm_.dDragonKickTaiko : bgm_.dDragonKick;
            pitchDecay = bgm_.dDragonKickPitch;
            drive = (targetMode == 0) ? 1.56f : 1.80f;
        } else if (theme == 12) {
            // VALKYRIE_TRANCE: Punchy Four-on-the-Floor Eurobeat / Cyber-Trance Kick!
            baseKick = 46.0f;
            sweepKick = (targetMode >= 2) ? 168.0f : 150.0f;
            kickDecay = bgm_.dValkyrieKick;
            pitchDecay = bgm_.dValkyrieKickPitch;
            drive = (targetMode >= 2) ? 1.82f : 1.72f;
        } else if (theme == 13) {
            // PHARAOH_SWING: Warm Feathered Acoustic Big-Band Jazz Kick!
            baseKick = 50.0f;
            sweepKick = 68.0f;
            kickDecay = bgm_.dPharaohKick;
            pitchDecay = bgm_.dPharaohKickPitch;
            drive = 1.32f;
        } else if (theme == 14) {
            // PRISM_AURORA: Crisp Punchy Euro-Dance 4-on-the-Floor Kick
            baseKick = 46.0f;
            sweepKick = (targetMode >= 2) ? 164.0f : 146.0f;
            kickDecay = bgm_.dPrismKick;
            pitchDecay = bgm_.dPrismKickPitch;
            drive = (targetMode >= 2) ? 1.80f : 1.70f;
        } else if (theme == 15) {
            // ABYSSAL_TIDE: Deep-Sea Melodic DnB Sub-Kick
            baseKick = 42.0f;
            sweepKick = (targetMode >= 2) ? 152.0f : 134.0f;
            kickDecay = bgm_.dAbyssalKick;
            pitchDecay = bgm_.dAbyssalKickPitch;
            drive = 1.78f;
        } else if (theme == 16) {
            // SOLAR_HYMN: Pounding Festival Taiko Sub-Kick Hybrid!
            baseKick = (targetMode == 0) ? 48.0f : 44.0f;
            sweepKick = (targetMode == 0) ? 104.0f : 150.0f;
            kickDecay = (targetMode == 0) ? bgm_.dSolarKickTaiko : bgm_.dSolarKick;
            pitchDecay = bgm_.dSolarKickPitch;
            drive = (targetMode == 0) ? 1.62f : 1.80f;
        } else if (theme == 17) {
            // CYBER_KRUUN: Punchy Tight Glitch-Funk Synthwave Kick!
            baseKick = 46.0f;
            sweepKick = (targetMode >= 2) ? 148.0f : 128.0f;
            kickDecay = bgm_.dCyberKruunKick;
            pitchDecay = bgm_.dCyberKruunKickPitch;
            drive = 1.68f;
        }

        float fKick = baseKick + sweepKick * bgm_.kickPitchEnv;
        bgm_.kickPhase = wrapTwoPi(bgm_.kickPhase + kTwoPi * fKick * dt);
        float click = (bgm_.kickPitchEnv > 0.72f) ? (bgm_.kickPitchEnv - 0.72f) * 1.4f : 0.0f;
        float clickAmt = (theme == 17) ? 0.46f : ((theme == 16) ? ((targetMode == 0) ? 0.28f : 0.48f) : ((theme == 15) ? 0.48f : ((theme == 14) ? 0.52f : ((theme == 13) ? 0.18f : ((theme == 12) ? 0.54f : ((theme == 11) ? ((targetMode == 0) ? 0.24f : 0.50f) : ((theme == 10) ? 0.44f : ((theme == 6) ? 0.56f : ((theme == 2 || theme == 4) ? 0.52f : ((theme == 3 || theme == 5) ? 0.14f : ((theme == 7) ? 0.36f : ((theme == 8) ? 0.24f : 0.35f))))))))))));
        if (theme == 8) {
            float taikoHit = 0.0f;
            if (bgm_.sengokuTaikoHitEnv > 0.001f) {
                float rawHit = fastNoise(bgm_.noiseState);
                bgm_.sengokuTaikoHitLp = flushDenormal(bgm_.sengokuTaikoHitLp + 0.18f * (rawHit - bgm_.sengokuTaikoHitLp));
                taikoHit = bgm_.sengokuTaikoHitLp * bgm_.sengokuTaikoHitEnv * 0.42f;
                bgm_.sengokuTaikoHitEnv *= bgm_.dSengokuTaikoHit;
            } else {
                bgm_.sengokuTaikoHitEnv = 0.0f;
            }
            float hideBody = fastSin(bgm_.kickPhase) * 0.84f + fastSin(bgm_.kickPhase * 2.0f) * 0.20f;
            kick = fastTanh(drive * (hideBody + click * clickAmt + taikoHit)) * bgm_.kickEnv * 0.58f;
        } else if (theme == 10) {
            float electroTaikoBody = fastSin(bgm_.kickPhase) * 0.84f + fastSin(bgm_.kickPhase * 2.0f) * 0.18f;
            kick = fastTanh(drive * (electroTaikoBody + click * clickAmt)) * bgm_.kickEnv * 0.58f;
        } else if (theme == 11) {
            float imperialHit = 0.0f;
            if (bgm_.dragonTaikoHitEnv > 0.001f) {
                float rawTaiko = fastNoise(bgm_.noiseState);
                bgm_.dragonTaikoHitLp = flushDenormal(bgm_.dragonTaikoHitLp + 0.18f * (rawTaiko - bgm_.dragonTaikoHitLp));
                imperialHit = bgm_.dragonTaikoHitLp * bgm_.dragonTaikoHitEnv * 0.38f;
                bgm_.dragonTaikoHitEnv *= bgm_.dDragonTaikoHit;
            } else {
                bgm_.dragonTaikoHitEnv = 0.0f;
            }
            float dragonBody = fastSin(bgm_.kickPhase) * 0.84f + fastSin(bgm_.kickPhase * 2.0f) * 0.20f;
            kick = fastTanh(drive * (dragonBody + click * clickAmt + imperialHit)) * bgm_.kickEnv * 0.58f;
        } else if (theme == 16) {
            float solarHit = 0.0f;
            if (bgm_.solarTaikoHitEnv > 0.001f) {
                float rawSolTaiko = fastNoise(bgm_.noiseState);
                bgm_.solarTaikoHitLp = flushDenormal(bgm_.solarTaikoHitLp + 0.18f * (rawSolTaiko - bgm_.solarTaikoHitLp));
                solarHit = bgm_.solarTaikoHitLp * bgm_.solarTaikoHitEnv * 0.40f;
                bgm_.solarTaikoHitEnv *= bgm_.dSolarTaikoHit;
            } else {
                bgm_.solarTaikoHitEnv = 0.0f;
            }
            float solarBody = fastSin(bgm_.kickPhase) * 0.84f + fastSin(bgm_.kickPhase * 2.0f) * 0.20f;
            kick = fastTanh(drive * (solarBody + click * clickAmt + solarHit)) * bgm_.kickEnv * 0.58f;
        } else {
            kick = fastTanh(drive * (fastSin(bgm_.kickPhase) + click * clickAmt)) * bgm_.kickEnv * 0.56f;
        }
        bgm_.kickEnv *= kickDecay;
        bgm_.kickPitchEnv *= pitchDecay;
    } else {
        bgm_.kickEnv = 0.0f;
        bgm_.sengokuTaikoHitEnv = 0.0f;
        bgm_.dragonTaikoHitEnv = 0.0f;
        bgm_.solarTaikoHitEnv = 0.0f;
    }

    // Sidechain pump factor (deepest on Neon Cyber, Raijin Hyper-EDM, Stellar Trance, Valkyrie, Prism & Solar-Trance)
    float sidechainDepth = (theme == 17)
        ? ((targetMode >= 2) ? 0.36f : 0.24f)
        : ((theme == 16)
            ? ((targetMode >= 2) ? 0.54f : 0.36f)
            : ((theme == 15)
        ? ((targetMode >= 2) ? 0.52f : 0.36f)
        : ((theme == 14)
            ? ((targetMode >= 2) ? 0.56f : 0.38f)
            : ((theme == 13)
        ? 0.22f
        : ((theme == 12)
            ? ((targetMode >= 2) ? 0.58f : 0.40f)
            : ((theme == 11)
                ? ((targetMode >= 2) ? 0.44f : 0.28f)
                : ((theme == 10)
                    ? ((targetMode >= 2) ? 0.56f : 0.36f)
                    : ((theme == 9)
                        ? ((targetMode >= 2) ? 0.50f : 0.18f)
                        : ((theme == 6 || theme == 8) ? 0.34f : ((theme == 4) ? 0.62f : ((theme == 5) ? 0.16f : ((theme == 3 || theme == 7) ? 0.22f : 0.42f))))))))))));
    float pump = 1.0f - sidechainDepth * bgm_.sidechainEnv;
    bgm_.sidechainEnv *= (theme == 4 || theme == 6 || (theme == 9 && targetMode >= 2) || (theme == 10 && targetMode >= 2) || (theme == 11 && targetMode >= 2) || theme == 12 || theme == 14 || theme == 15 || theme == 16 || theme == 17) ? bgm_.dSidechainTight : bgm_.dSidechain;
    if (bgm_.sidechainEnv < 1e-5f) bgm_.sidechainEnv = 0.0f;

    // 2. Crisp Hi-Hat / Tropical Shaker / Brushed & Funk Jazz Ride / Shime-Daiko / Themes 10..17 Kits
    float percL = 0.0f;
    float percR = 0.0f;
    const bool sengokuPercActive = (theme == 8 && (bgm_.sengokuShimeEnv > 0.001f || bgm_.sengokuRimEnv > 0.001f));
    const bool raijinPercActive = (theme == 10 && bgm_.raijinSnareBodyEnv > 0.001f);
    const bool dragonPercActive = (theme == 11 && (bgm_.dragonSnareBodyEnv > 0.001f || bgm_.dragonGongEnv > 0.001f));
    const bool valkyriePercActive = (theme == 12 && bgm_.valkyrieSnareBodyEnv > 0.001f);
    const bool prismPercActive = (theme == 14 && bgm_.prismSnareBodyEnv > 0.001f);
    const bool abyssalPercActive = (theme == 15 && bgm_.abyssalSnareBodyEnv > 0.001f);
    const bool solarPercActive = (theme == 16 && bgm_.solarSnareBodyEnv > 0.001f);
    const bool cyberKruunPercActive = (theme == 17 && bgm_.cyberKruunSnareBodyEnv > 0.001f);
    const bool pharaohPercActive = (theme == 13 && (bgm_.pharaohDarbukaEnv > 0.001f ||
                                                    bgm_.pharaohSnareToneEnv > 0.001f ||
                                                    bgm_.pharaohRimEnv > 0.001f ||
                                                    bgm_.pharaohRideEnv > 0.001f));
    if (bgm_.hatEnv > 0.001f || bgm_.snareEnv > 0.001f ||
        (theme == 7 && (bgm_.funkRideEnv > 0.001f || bgm_.funkSnareToneEnv > 0.001f)) ||
        sengokuPercActive || raijinPercActive || dragonPercActive || valkyriePercActive ||
        prismPercActive || abyssalPercActive || solarPercActive || cyberKruunPercActive || pharaohPercActive) {
        float n = fastNoise(bgm_.noiseState);
        float hatCoeff = (theme == 3) ? 0.22f : ((theme == 5 || theme == 7) ? 0.26f : ((theme == 13) ? 0.28f : ((theme == 12 || theme == 14 || theme == 17) ? 0.42f : 0.32f)));
        bgm_.hatLp = flushDenormal(bgm_.hatLp + hatCoeff * (n - bgm_.hatLp));
        float hpHat = n - bgm_.hatLp;
        float hatGain = (theme == 3) ? 0.28f : ((theme == 5) ? 0.30f : ((theme == 7 || theme == 8 || theme == 11 || theme == 13) ? 0.22f : 0.24f));
        float hat = hpHat * bgm_.hatEnv * hatGain;
        if (theme == 12 && bgm_.hatEnv > 0.001f) {
            // VALKYRIE_TRANCE: Crisp 16th-note high-passed metallic hi-hat (dual independent phases + HP noise!)
            bgm_.valkyrieHatPhase1 = wrapTwoPi(bgm_.valkyrieHatPhase1 + kTwoPi * 6180.0f * dt);
            bgm_.valkyrieHatPhase2 = wrapTwoPi(bgm_.valkyrieHatPhase2 + kTwoPi * 9240.0f * dt);
            float rawMetalHat = hpHat * 0.68f +
                                (fastSin(bgm_.valkyrieHatPhase1) * 0.22f + fastSin(bgm_.valkyrieHatPhase2) * 0.18f);
            bgm_.valkyrieHatHpLp = flushDenormal(bgm_.valkyrieHatHpLp + 0.36f * (rawMetalHat - bgm_.valkyrieHatHpLp));
            float crispHpMetal = rawMetalHat - bgm_.valkyrieHatHpLp;
            hat = crispHpMetal * bgm_.hatEnv * 0.26f;
        } else if (theme == 17 && bgm_.hatEnv > 0.001f) {
            // CYBER_KRUUN: Crisp breakbeat metallic arcade hi-hat
            bgm_.cyberKruunHatPhase1 = wrapTwoPi(bgm_.cyberKruunHatPhase1 + kTwoPi * 5840.0f * dt);
            bgm_.cyberKruunHatPhase2 = wrapTwoPi(bgm_.cyberKruunHatPhase2 + kTwoPi * 8760.0f * dt);
            float ckHat = hpHat * 0.72f + (fastSin(bgm_.cyberKruunHatPhase1) * 0.18f + fastSin(bgm_.cyberKruunHatPhase2) * 0.14f);
            hat = ckHat * bgm_.hatEnv * 0.26f;
        }
        bgm_.hatEnv *= bgm_.hatDecay;

        float snareCoeff = (theme == 1) ? 0.26f : ((theme == 3) ? 0.42f : ((theme == 5) ? 0.34f : ((theme >= 7) ? 0.30f : 0.18f)));
        bgm_.snareLp = flushDenormal(bgm_.snareLp + snareCoeff * (n - bgm_.snareLp));
        float bpSnare = bgm_.snareLp - bgm_.hatLp * ((theme == 1) ? 0.20f : ((theme >= 7) ? 0.26f : 0.35f));
        float snareGain = (theme == 1) ? 0.42f : ((theme == 3 || theme == 5) ? 0.32f : ((theme >= 7) ? 0.38f : 0.36f));
        float snare = bpSnare * bgm_.snareEnv * snareGain;
        float raijinCrackL = 0.0f;
        float raijinCrackR = 0.0f;
        if (theme == 1) {
            snare = fastTanh(snare * 1.5f);  // Industrial metallic crack!
        } else if (theme == 6) {
            snare = fastTanh(snare * 1.65f) * 1.12f;  // Punchy 80s gated arena rock snare!
        } else if (theme == 7) {
            // Crisp brass-shell piccolo funk snare: tonal shell ping + snappy snare wire crack!
            float snareTone = 0.0f;
            if (bgm_.funkSnareToneEnv > 0.001f) {
                bgm_.funkSnareTonePhase = wrapTwoPi(bgm_.funkSnareTonePhase + kTwoPi * 198.0f * dt);
                snareTone = fastSin(bgm_.funkSnareTonePhase) * bgm_.funkSnareToneEnv * 0.24f;
                bgm_.funkSnareToneEnv *= bgm_.dFunkSnareTone;
            } else {
                bgm_.funkSnareToneEnv = 0.0f;
            }
            snare = fastTanh((snare + snareTone) * 1.38f);
        } else if (theme == 8) {
            // SENGOKU_ZAN: Taut high-pitched Shime-Daiko (締太鼓) skin crack!
            float shimeTone = 0.0f;
            if (bgm_.sengokuShimeEnv > 0.001f) {
                float fShime = 215.0f + 115.0f * bgm_.sengokuShimePitchEnv;
                bgm_.sengokuShimePhase = wrapTwoPi(bgm_.sengokuShimePhase + kTwoPi * fShime * dt);
                shimeTone = (fastSin(bgm_.sengokuShimePhase) * 0.78f +
                             fastSin(bgm_.sengokuShimePhase * 2.0f) * 0.22f) * bgm_.sengokuShimeEnv * 0.32f;
                bgm_.sengokuShimeEnv *= bgm_.dSengokuShime;
                bgm_.sengokuShimePitchEnv *= bgm_.dSengokuShimePitch;
            } else {
                bgm_.sengokuShimeEnv = 0.0f;
            }
            snare = fastTanh((snare * 0.90f + shimeTone) * 1.48f);
        } else if (theme == 10) {
            // RAIJIN_GOD: Punchy Thunder-Crack Electro Snare (210 Hz pitch-drop punch + stereo filtered crack!)
            float bodyHit = 0.0f;
            if (bgm_.raijinSnareBodyEnv > 0.001f) {
                float fBody = 178.0f + 142.0f * bgm_.raijinSnareBodyPitch;
                bgm_.raijinSnareBodyPhase = wrapTwoPi(bgm_.raijinSnareBodyPhase + kTwoPi * fBody * dt);
                bodyHit = fastSin(bgm_.raijinSnareBodyPhase) * bgm_.raijinSnareBodyEnv * 0.34f;
                bgm_.raijinSnareBodyEnv *= bgm_.dRaijinSnareBody;
                bgm_.raijinSnareBodyPitch *= bgm_.dRaijinSnareBodyPitch;
            } else {
                bgm_.raijinSnareBodyEnv = 0.0f;
            }
            float nR = fastNoise(bgm_.noiseState);
            bgm_.raijinCrackLpL = flushDenormal(bgm_.raijinCrackLpL + 0.32f * (n - bgm_.raijinCrackLpL));
            bgm_.raijinCrackLpR = flushDenormal(bgm_.raijinCrackLpR + 0.32f * (nR - bgm_.raijinCrackLpR));
            raijinCrackL = fastTanh((bgm_.raijinCrackLpL - bgm_.hatLp * 0.35f) * 1.45f) * bgm_.snareEnv * 0.22f;
            raijinCrackR = fastTanh((bgm_.raijinCrackLpR - bgm_.hatLp * 0.35f) * 1.45f) * bgm_.snareEnv * 0.22f;
            snare = fastTanh((snare * 0.85f + bodyHit) * 1.52f);
        } else if (theme == 11) {
            // DRAGON_PHOENIX: Heavy Imperial Symphonic-Metal Snare & Tanggu Tom Body!
            float dBodyHit = 0.0f;
            if (bgm_.dragonSnareBodyEnv > 0.001f) {
                float fDBody = 186.0f + 132.0f * bgm_.dragonSnareBodyPitch;
                bgm_.dragonSnareBodyPhase = wrapTwoPi(bgm_.dragonSnareBodyPhase + kTwoPi * fDBody * dt);
                dBodyHit = (fastSin(bgm_.dragonSnareBodyPhase) * 0.80f +
                            fastSin(bgm_.dragonSnareBodyPhase * 2.0f) * 0.20f) * bgm_.dragonSnareBodyEnv * 0.34f;
                bgm_.dragonSnareBodyEnv *= bgm_.dDragonSnareBody;
                bgm_.dragonSnareBodyPitch *= bgm_.dDragonSnareBodyPitch;
            } else {
                bgm_.dragonSnareBodyEnv = 0.0f;
            }
            snare = fastTanh((snare * 0.90f + dBodyHit) * 1.50f);
        } else if (theme == 12) {
            // VALKYRIE_TRANCE: Crisp Layered Eurobeat-Trance Snare & Stereo Clap!
            float vBodyHit = 0.0f;
            if (bgm_.valkyrieSnareBodyEnv > 0.001f) {
                float fVBody = 192.0f + 148.0f * bgm_.valkyrieSnareBodyPitch;
                bgm_.valkyrieSnareBodyPhase = wrapTwoPi(bgm_.valkyrieSnareBodyPhase + kTwoPi * fVBody * dt);
                vBodyHit = fastSin(bgm_.valkyrieSnareBodyPhase) * bgm_.valkyrieSnareBodyEnv * 0.30f;
                bgm_.valkyrieSnareBodyEnv *= bgm_.dValkyrieSnareBody;
                bgm_.valkyrieSnareBodyPitch *= bgm_.dValkyrieSnareBodyPitch;
            } else {
                bgm_.valkyrieSnareBodyEnv = 0.0f;
            }
            float nClapR = fastNoise(bgm_.noiseState);
            bgm_.valkyrieClapLpL = flushDenormal(bgm_.valkyrieClapLpL + 0.34f * (n - bgm_.valkyrieClapLpL));
            bgm_.valkyrieClapLpR = flushDenormal(bgm_.valkyrieClapLpR + 0.34f * (nClapR - bgm_.valkyrieClapLpR));
            raijinCrackL = fastTanh((bgm_.valkyrieClapLpL - bgm_.hatLp * 0.30f) * 1.40f) * bgm_.snareEnv * 0.22f;
            raijinCrackR = fastTanh((bgm_.valkyrieClapLpR - bgm_.hatLp * 0.30f) * 1.40f) * bgm_.snareEnv * 0.22f;
            snare = fastTanh((snare * 0.84f + vBodyHit) * 1.46f);
        } else if (theme == 13) {
            // PHARAOH_SWING: Brass-shell jazz snare + crisp Kruun rimshot + authentic Egyptian Darbuka (Doum / Tek)!
            float pSnareTone = 0.0f;
            if (bgm_.pharaohSnareToneEnv > 0.001f) {
                bgm_.pharaohSnareTonePhase = wrapTwoPi(bgm_.pharaohSnareTonePhase + kTwoPi * 188.0f * dt);
                pSnareTone = fastSin(bgm_.pharaohSnareTonePhase) * bgm_.pharaohSnareToneEnv * 0.24f;
                bgm_.pharaohSnareToneEnv *= bgm_.dPharaohSnareTone;
            } else {
                bgm_.pharaohSnareToneEnv = 0.0f;
            }
            float pRim = 0.0f;
            if (bgm_.pharaohRimEnv > 0.001f) {
                bgm_.pharaohRimPhase1 = wrapTwoPi(bgm_.pharaohRimPhase1 + kTwoPi * 1380.0f * dt);
                bgm_.pharaohRimPhase2 = wrapTwoPi(bgm_.pharaohRimPhase2 + kTwoPi * 2760.0f * dt);
                pRim = (fastSin(bgm_.pharaohRimPhase1) * 0.42f +
                        fastSin(bgm_.pharaohRimPhase2) * 0.26f +
                        hpHat * 0.34f) * bgm_.pharaohRimEnv * 0.32f;
                bgm_.pharaohRimEnv *= bgm_.dPharaohRim;
            } else {
                bgm_.pharaohRimEnv = 0.0f;
            }
            if (bgm_.pharaohDarbukaEnv > 0.001f) {
                const bool isTek = bgm_.pharaohDarbukaIsTek;
                float fDarb = isTek
                    ? (460.0f + 340.0f * bgm_.pharaohDarbukaPitchEnv)
                    : (98.0f + 92.0f * bgm_.pharaohDarbukaPitchEnv);
                bgm_.pharaohDarbukaPhase = wrapTwoPi(bgm_.pharaohDarbukaPhase + kTwoPi * fDarb * dt);
                float darbSig = isTek
                    ? ((fastSin(bgm_.pharaohDarbukaPhase) * 0.50f +
                        fastSin(bgm_.pharaohDarbukaPhase * 2.0f) * 0.24f +
                        hpHat * 0.36f) * bgm_.pharaohDarbukaEnv * 0.28f)
                    : ((fastSin(bgm_.pharaohDarbukaPhase) * 0.80f +
                        fastSin(bgm_.pharaohDarbukaPhase * 2.0f) * 0.20f) * bgm_.pharaohDarbukaEnv * 0.34f);
                raijinCrackL = fastTanh(darbSig * 1.38f) * (bgm_.pharaohDarbukaFlip ? 1.16f : 0.84f);
                raijinCrackR = fastTanh(darbSig * 1.38f) * (bgm_.pharaohDarbukaFlip ? 0.84f : 1.16f);
                bgm_.pharaohDarbukaEnv *= isTek ? bgm_.dPharaohTek : bgm_.dPharaohDoum;
                bgm_.pharaohDarbukaPitchEnv *= isTek ? bgm_.dPharaohTekPitch : bgm_.dPharaohDoumPitch;
            } else {
                bgm_.pharaohDarbukaEnv = 0.0f;
            }
            snare = fastTanh((snare * 0.88f + pSnareTone + pRim) * 1.38f);
        } else if (theme == 14) {
            // PRISM_AURORA: Crisp Euro-Dance Snare & Stereo Clap
            float pBody = 0.0f;
            if (bgm_.prismSnareBodyEnv > 0.001f) {
                float fPBody = 194.0f + 146.0f * bgm_.prismSnareBodyPitch;
                bgm_.prismSnareBodyPhase = wrapTwoPi(bgm_.prismSnareBodyPhase + kTwoPi * fPBody * dt);
                pBody = fastSin(bgm_.prismSnareBodyPhase) * bgm_.prismSnareBodyEnv * 0.30f;
                bgm_.prismSnareBodyEnv *= bgm_.dPrismSnareBody;
                bgm_.prismSnareBodyPitch *= bgm_.dPrismSnareBodyPitch;
            } else {
                bgm_.prismSnareBodyEnv = 0.0f;
            }
            float nClapR = fastNoise(bgm_.noiseState);
            bgm_.prismClapLpL = flushDenormal(bgm_.prismClapLpL + 0.34f * (n - bgm_.prismClapLpL));
            bgm_.prismClapLpR = flushDenormal(bgm_.prismClapLpR + 0.34f * (nClapR - bgm_.prismClapLpR));
            raijinCrackL = fastTanh((bgm_.prismClapLpL - bgm_.hatLp * 0.30f) * 1.40f) * bgm_.snareEnv * 0.22f;
            raijinCrackR = fastTanh((bgm_.prismClapLpR - bgm_.hatLp * 0.30f) * 1.40f) * bgm_.snareEnv * 0.22f;
            snare = fastTanh((snare * 0.84f + pBody) * 1.46f);
        } else if (theme == 15) {
            // ABYSSAL_TIDE: Punchy Two-Step DnB Breakbeat Snare!
            float aBody = 0.0f;
            if (bgm_.abyssalSnareBodyEnv > 0.001f) {
                float fABody = 186.0f + 140.0f * bgm_.abyssalSnareBodyPitch;
                bgm_.abyssalSnareBodyPhase = wrapTwoPi(bgm_.abyssalSnareBodyPhase + kTwoPi * fABody * dt);
                aBody = fastSin(bgm_.abyssalSnareBodyPhase) * bgm_.abyssalSnareBodyEnv * 0.34f;
                bgm_.abyssalSnareBodyEnv *= bgm_.dAbyssalSnareBody;
                bgm_.abyssalSnareBodyPitch *= bgm_.dAbyssalSnareBodyPitch;
            } else {
                bgm_.abyssalSnareBodyEnv = 0.0f;
            }
            float nBreakR = fastNoise(bgm_.noiseState);
            bgm_.abyssalBreakLpL = flushDenormal(bgm_.abyssalBreakLpL + 0.32f * (n - bgm_.abyssalBreakLpL));
            bgm_.abyssalBreakLpR = flushDenormal(bgm_.abyssalBreakLpR + 0.32f * (nBreakR - bgm_.abyssalBreakLpR));
            raijinCrackL = fastTanh((bgm_.abyssalBreakLpL - bgm_.hatLp * 0.34f) * 1.46f) * bgm_.snareEnv * 0.24f;
            raijinCrackR = fastTanh((bgm_.abyssalBreakLpR - bgm_.hatLp * 0.34f) * 1.46f) * bgm_.snareEnv * 0.24f;
            snare = fastTanh((snare * 0.88f + aBody) * 1.50f);
        } else if (theme == 16) {
            // SOLAR_HYMN: Crisp Festival Shime-Snare & Stereo Solar Clap!
            float sBody = 0.0f;
            if (bgm_.solarSnareBodyEnv > 0.001f) {
                float fSBody = 202.0f + 136.0f * bgm_.solarSnareBodyPitch;
                bgm_.solarSnareBodyPhase = wrapTwoPi(bgm_.solarSnareBodyPhase + kTwoPi * fSBody * dt);
                sBody = (fastSin(bgm_.solarSnareBodyPhase) * 0.80f +
                         fastSin(bgm_.solarSnareBodyPhase * 2.0f) * 0.20f) * bgm_.solarSnareBodyEnv * 0.32f;
                bgm_.solarSnareBodyEnv *= bgm_.dSolarSnareBody;
                bgm_.solarSnareBodyPitch *= bgm_.dSolarSnareBodyPitch;
            } else {
                bgm_.solarSnareBodyEnv = 0.0f;
            }
            float nSolR = fastNoise(bgm_.noiseState);
            bgm_.solarClapLpL = flushDenormal(bgm_.solarClapLpL + 0.34f * (n - bgm_.solarClapLpL));
            bgm_.solarClapLpR = flushDenormal(bgm_.solarClapLpR + 0.34f * (nSolR - bgm_.solarClapLpR));
            raijinCrackL = fastTanh((bgm_.solarClapLpL - bgm_.hatLp * 0.30f) * 1.42f) * bgm_.snareEnv * 0.22f;
            raijinCrackR = fastTanh((bgm_.solarClapLpR - bgm_.hatLp * 0.30f) * 1.42f) * bgm_.snareEnv * 0.22f;
            snare = fastTanh((snare * 0.86f + sBody) * 1.48f);
        } else if (theme == 17) {
            // CYBER_KRUUN: Tight Glitch-Funk Breakbeat Snare!
            float ckBody = 0.0f;
            if (bgm_.cyberKruunSnareBodyEnv > 0.001f) {
                float fCkBody = 212.0f + 152.0f * bgm_.cyberKruunSnareBodyPitch;
                bgm_.cyberKruunSnareBodyPhase = wrapTwoPi(bgm_.cyberKruunSnareBodyPhase + kTwoPi * fCkBody * dt);
                ckBody = fastSin(bgm_.cyberKruunSnareBodyPhase) * bgm_.cyberKruunSnareBodyEnv * 0.32f;
                bgm_.cyberKruunSnareBodyEnv *= bgm_.dCyberKruunSnareBody;
                bgm_.cyberKruunSnareBodyPitch *= bgm_.dCyberKruunSnareBodyPitch;
            } else {
                bgm_.cyberKruunSnareBodyEnv = 0.0f;
            }
            float nCkR = fastNoise(bgm_.noiseState);
            bgm_.cyberKruunBreakLpL = flushDenormal(bgm_.cyberKruunBreakLpL + 0.36f * (n - bgm_.cyberKruunBreakLpL));
            bgm_.cyberKruunBreakLpR = flushDenormal(bgm_.cyberKruunBreakLpR + 0.36f * (nCkR - bgm_.cyberKruunBreakLpR));
            raijinCrackL = fastTanh((bgm_.cyberKruunBreakLpL - bgm_.hatLp * 0.32f) * 1.44f) * bgm_.snareEnv * 0.22f;
            raijinCrackR = fastTanh((bgm_.cyberKruunBreakLpR - bgm_.hatLp * 0.32f) * 1.44f) * bgm_.snareEnv * 0.22f;
            snare = fastTanh((snare * 0.86f + ckBody) * 1.46f);
        }
        bgm_.snareEnv *= bgm_.snareDecay;

        float rideL = 0.0f;
        float rideR = 0.0f;
        if (theme == 7 && bgm_.funkRideEnv > 0.001f) {
            // Swung jazz-funk ride cymbal: dual independent metallic shimmer oscillators + crisp high sizzle
            bgm_.funkRidePhase1 = wrapTwoPi(bgm_.funkRidePhase1 + kTwoPi * 3120.0f * dt);
            bgm_.funkRidePhase2 = wrapTwoPi(bgm_.funkRidePhase2 + kTwoPi * 4690.0f * dt);
            float rideBell = (fastSin(bgm_.funkRidePhase1) * 0.20f +
                              fastSin(bgm_.funkRidePhase2) * 0.16f +
                              hpHat * 0.68f) * bgm_.funkRideEnv * 0.24f;
            rideL = rideBell * 0.78f;
            rideR = rideBell * 1.22f;
            bgm_.funkRideEnv *= bgm_.dFunkRide;
        } else if (theme == 7) {
            bgm_.funkRideEnv = 0.0f;
        } else if (theme == 8 && bgm_.sengokuRimEnv > 0.001f) {
            // SENGOKU_ZAN: Crisp oak-on-oak Taiko wooden rim "ka-ka!" (縁打ち) accents
            bgm_.sengokuRimPhase1 = wrapTwoPi(bgm_.sengokuRimPhase1 + kTwoPi * 1240.0f * dt);
            bgm_.sengokuRimPhase2 = wrapTwoPi(bgm_.sengokuRimPhase2 + kTwoPi * 2580.0f * dt);
            float rimSig = (fastSin(bgm_.sengokuRimPhase1) * 0.44f +
                            fastSin(bgm_.sengokuRimPhase2) * 0.32f +
                            hpHat * 0.38f) * bgm_.sengokuRimEnv * 0.30f;
            rideL = rimSig * (bgm_.sengokuRimFlip ? 1.18f : 0.82f);
            rideR = rimSig * (bgm_.sengokuRimFlip ? 0.82f : 1.18f);
            bgm_.sengokuRimEnv *= bgm_.dSengokuRim;
        } else if (theme == 8) {
            bgm_.sengokuRimEnv = 0.0f;
        } else if (theme == 11 && bgm_.dragonGongEnv > 0.001f) {
            // DRAGON_PHOENIX: Imperial bronze temple gong / cymbal shimmer accent (dual independent phases!)
            bgm_.dragonGongPhase1 = wrapTwoPi(bgm_.dragonGongPhase1 + kTwoPi * 164.814f * dt);  // E3 bronze core
            bgm_.dragonGongPhase2 = wrapTwoPi(bgm_.dragonGongPhase2 + kTwoPi * 387.50f * dt);   // Inharmonic bronze shimmer
            float gongAccent = (fastSin(bgm_.dragonGongPhase1) * 0.36f +
                                fastSin(bgm_.dragonGongPhase2) * 0.24f +
                                hpHat * 0.34f) * bgm_.dragonGongEnv * 0.24f;
            rideL = gongAccent * 1.12f;
            rideR = gongAccent * 0.88f;
            bgm_.dragonGongEnv *= bgm_.dDragonGong;
        } else if (theme == 11) {
            bgm_.dragonGongEnv = 0.0f;
        } else if (theme == 13 && bgm_.pharaohRideEnv > 0.001f) {
            // PHARAOH_SWING: Crisp 3-mode bronze big-band swing ride cymbal (3 independent wrapped phases + stick sizzle!)
            bgm_.pharaohRidePhase1 = wrapTwoPi(bgm_.pharaohRidePhase1 + kTwoPi * 3420.0f * dt);
            bgm_.pharaohRidePhase2 = wrapTwoPi(bgm_.pharaohRidePhase2 + kTwoPi * 5180.0f * dt);
            bgm_.pharaohRidePhase3 = wrapTwoPi(bgm_.pharaohRidePhase3 + kTwoPi * 7640.0f * dt);
            float swingRide = (fastSin(bgm_.pharaohRidePhase1) * 0.18f +
                               fastSin(bgm_.pharaohRidePhase2) * 0.15f +
                               fastSin(bgm_.pharaohRidePhase3) * 0.12f +
                               hpHat * 0.64f) * bgm_.pharaohRideEnv * 0.25f;
            rideL = swingRide * 0.76f;
            rideR = swingRide * 1.24f;
            bgm_.pharaohRideEnv *= bgm_.pharaohRideDecay;
        } else if (theme == 13) {
            bgm_.pharaohRideEnv = 0.0f;
        }

        percL = hat * 0.85f + snare * 1.05f + rideL + raijinCrackL;
        percR = hat * 1.15f + snare * 0.95f + rideR + raijinCrackR;
    } else {
        bgm_.hatEnv = 0.0f;
        bgm_.snareEnv = 0.0f;
        bgm_.funkRideEnv = 0.0f;
        bgm_.funkSnareToneEnv = 0.0f;
        bgm_.sengokuShimeEnv = 0.0f;
        bgm_.sengokuRimEnv = 0.0f;
        bgm_.raijinSnareBodyEnv = 0.0f;
        bgm_.dragonSnareBodyEnv = 0.0f;
        bgm_.dragonGongEnv = 0.0f;
        bgm_.valkyrieSnareBodyEnv = 0.0f;
        bgm_.pharaohDarbukaEnv = 0.0f;
        bgm_.pharaohSnareToneEnv = 0.0f;
        bgm_.pharaohRimEnv = 0.0f;
        bgm_.pharaohRideEnv = 0.0f;
        bgm_.prismSnareBodyEnv = 0.0f;
        bgm_.abyssalSnareBodyEnv = 0.0f;
        bgm_.solarSnareBodyEnv = 0.0f;
        bgm_.cyberKruunSnareBodyEnv = 0.0f;
    }

    // 3. Theme-Tailored Bass Synth
    float bass = 0.0f;
    float bassSide = 0.0f;
    if (bgm_.bassEnv > 0.001f) {
        float inc = bgm_.bassFreq * dt;
        bgm_.bassPhase = wrap01(bgm_.bassPhase + inc);
        bgm_.bassSubPhase = wrapTwoPi(bgm_.bassSubPhase + kTwoPi * bgm_.bassFreq * dt);
        float saw = blepSaw(bgm_.bassPhase, inc);
        float sub = fastSin(bgm_.bassSubPhase);

        if (theme == 6 || theme == 8) {
            // HAOU_FIST & SENGOKU_ZAN: Driving palm-muted distorted power-chord chug (root + P5 + octave!)
            float fifthInc = (bgm_.bassFreq * 1.498307f) * dt;
            float octInc = (bgm_.bassFreq * 2.0f) * dt;
            bgm_.bassFifthPhase = wrap01(bgm_.bassFifthPhase + fifthInc);
            bgm_.bassOctPhase = wrap01(bgm_.bassOctPhase + octInc);

            float fifthSaw = blepSaw(bgm_.bassFifthPhase, fifthInc);
            float octSaw = blepSaw(bgm_.bassOctPhase, octInc);
            float chord = saw * 0.48f + fifthSaw * 0.36f + octSaw * 0.22f;
            float distDrive = (theme == 8)
                ? (bgm_.bassAccent ? 2.55f : 2.05f)
                : (bgm_.bassAccent ? 2.45f : 1.95f);
            float driven = fastTanh(chord * distDrive);
            float cabCutoff = bgm_.bassAccent
                ? (0.14f + 0.34f * bgm_.bassFilterEnv)
                : (0.08f + 0.20f * bgm_.bassFilterEnv);
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cabCutoff * (driven - bgm_.bassLp));
            float rockLevel = (theme == 8 && targetMode == 0) ? 0.38f : 0.48f;
            bass = (sub * 0.36f + bgm_.bassLp * 0.66f) * bgm_.bassEnv * pump * rockLevel;
            bassSide = (fifthSaw - octSaw) * bgm_.bassFilterEnv * bgm_.bassEnv * ((theme == 8) ? 0.07f : 0.06f);
            bgm_.bassEnv *= (theme == 8) ? bgm_.dSengokuChug : bgm_.dRockChug;
            bgm_.bassFilterEnv *= bgm_.bassAccent ? bgm_.dBassFilt : bgm_.dBassFiltTight;
        } else if (theme == 7) {
            // LUPIN_FUNK: Punchy slap-bass (warm fundamental + snappy 2nd/3rd integer harmonic transient!)
            float h2 = fastSin(bgm_.bassSubPhase * 2.0f);
            float h3 = fastSin(bgm_.bassSubPhase * 3.0f);
            float slapEnv = bgm_.bassFilterEnv;
            float popBoost = bgm_.bassAccent ? 1.28f : 0.85f;
            float slapHarm = (h2 * 0.34f + h3 * 0.24f) * (0.28f + 0.72f * slapEnv) * popBoost;
            float stringSnap = saw * (bgm_.bassAccent ? 0.46f : 0.22f) * slapEnv;
            float rawBass = sub * 0.62f + slapHarm + stringSnap;
            float cutoff = 0.09f + (bgm_.bassAccent ? 0.44f : 0.26f) * slapEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cutoff * (rawBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.32f) * bgm_.bassEnv * pump * 0.54f;
            bgm_.bassEnv *= bgm_.dFunkBass;
            bgm_.bassFilterEnv *= bgm_.dFunkBassSlap;
        } else if (theme == 3) {
            float tri = 1.0f - 4.0f * std::fabs(bgm_.bassPhase - 0.5f);
            float rawBass = sub * 0.68f + tri * 0.36f;
            float cutoff = 0.08f + 0.18f * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cutoff * (rawBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.15f) * bgm_.bassEnv * pump * 0.50f;
            bgm_.bassEnv *= bgm_.dBassBouncy;
            bgm_.bassFilterEnv *= bgm_.dBassFilt;
        } else if (theme == 5) {
            // Hanemono Classic: Warm acoustic walking upright double-bass (woody body + finger-pluck harmonic)
            float tri = 1.0f - 4.0f * std::fabs(bgm_.bassPhase - 0.5f);
            float woodPluck = fastSin(bgm_.bassSubPhase * 2.0f) * 0.22f * bgm_.bassFilterEnv;
            float rawBass = sub * 0.72f + tri * 0.24f + woodPluck;
            float cutoff = 0.06f + 0.20f * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cutoff * (rawBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.18f) * bgm_.bassEnv * pump * 0.54f;
            bgm_.bassEnv *= bgm_.dBassWalk;
            bgm_.bassFilterEnv *= bgm_.dBassFilt;
        } else if (theme == 1) {
            float rawBass = saw * 0.48f + sub * 0.62f;
            float cutoff = 0.06f + 0.24f * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cutoff * (rawBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.55f) * bgm_.bassEnv * pump * 0.50f;
            bgm_.bassEnv *= bgm_.dBassNorm;
            bgm_.bassFilterEnv *= bgm_.dBassFilt;
        } else if (theme == 2) {
            float rawBass = saw * 0.78f + sub * 0.34f;
            float cutoff = 0.11f + 0.40f * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cutoff * (rawBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.80f) * bgm_.bassEnv * pump * 0.48f;
            bgm_.bassEnv *= bgm_.dBassTight;
            bgm_.bassFilterEnv *= bgm_.dBassFiltTight;
        } else if (theme == 4) {
            float rawBass = saw * 0.74f + sub * 0.38f;
            float cutoff = 0.10f + 0.44f * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cutoff * (rawBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.45f) * bgm_.bassEnv * pump * 0.48f;
            bgm_.bassEnv *= bgm_.dBassCyber;
            bgm_.bassFilterEnv *= bgm_.dBassFiltTight;
        } else if (theme == 9) {
            // STELLAR_ANGEL: Mode 0 pure 16'+8' Cathedral Pipe Organ Pedal / Mode 1 Baroque Pedal /
            // Modes 2 & 3 crisp sidechained euphoric uplifting trance bass!
            if (targetMode == 0) {
                float organPedal = sub * 0.66f + fastSin(bgm_.bassSubPhase * 2.0f) * 0.26f +
                                   fastSin(bgm_.bassSubPhase * 4.0f) * 0.08f;
                bgm_.bassLp = flushDenormal(bgm_.bassLp + 0.14f * (organPedal - bgm_.bassLp));
                bass = fastTanh(bgm_.bassLp * 1.18f) * bgm_.bassEnv * 0.50f;
                bgm_.bassEnv *= bgm_.dStellarPedal;
                bgm_.bassFilterEnv *= bgm_.dBassFilt;
            } else if (targetMode == 1) {
                float baroquePedal = sub * 0.56f + saw * 0.42f + fastSin(bgm_.bassSubPhase * 2.0f) * 0.18f;
                float cutoff = 0.08f + 0.24f * bgm_.bassFilterEnv;
                bgm_.bassLp = flushDenormal(bgm_.bassLp + cutoff * (baroquePedal - bgm_.bassLp));
                bass = fastTanh(bgm_.bassLp * 1.32f) * bgm_.bassEnv * pump * 0.48f;
                bgm_.bassEnv *= bgm_.dBassNorm;
                bgm_.bassFilterEnv *= bgm_.dBassFilt;
            } else {
                float tranceBass = saw * 0.72f + sub * 0.44f;
                float cutoff = 0.10f + 0.40f * bgm_.bassFilterEnv;
                bgm_.bassLp = flushDenormal(bgm_.bassLp + cutoff * (tranceBass - bgm_.bassLp));
                bass = fastTanh(bgm_.bassLp * 1.44f) * bgm_.bassEnv * pump * 0.48f;
                bgm_.bassEnv *= bgm_.dStellarTranceBass;
                bgm_.bassFilterEnv *= bgm_.dBassFiltTight;
            }
        } else if (theme == 10) {
            // RAIJIN_GOD: Deep Sub-Drop Reese / 808 Bass (detuned twin Reese saws + gliding 808 sub!)
            float dropMul = 1.0f + 0.24f * bgm_.raijinSubDropEnv;
            float incReeseR = (bgm_.bassFreq * 1.0068f) * dt;
            bgm_.raijinReesePhaseR = wrap01(bgm_.raijinReesePhaseR + incReeseR);
            float sawReeseR = blepSaw(bgm_.raijinReesePhaseR, incReeseR);
            // Smooth gliding 808 sub-drop body (reuses continuous bassSubPhase with extra glide offset)
            if (bgm_.raijinSubDropEnv > 0.001f) {
                bgm_.bassSubPhase = wrapTwoPi(bgm_.bassSubPhase + kTwoPi * (bgm_.bassFreq * (dropMul - 1.0f)) * dt);
                bgm_.raijinSubDropEnv *= bgm_.dRaijinSubDrop;
            } else {
                bgm_.raijinSubDropEnv = 0.0f;
            }
            float sub808 = fastSin(bgm_.bassSubPhase);
            float reeseMid = (saw + sawReeseR) * 0.50f;
            float rawReese = sub808 * 0.56f + reeseMid * 0.54f;
            float reeseCut = 0.08f + (targetMode >= 2 ? 0.36f : 0.26f) * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + reeseCut * (rawReese - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.68f) * bgm_.bassEnv * pump * 0.52f;
            bassSide = (saw - sawReeseR) * bgm_.bassFilterEnv * bgm_.bassEnv * pump * 0.11f;
            bgm_.bassEnv *= (targetMode >= 2) ? bgm_.dRaijinReeseFast : bgm_.dRaijinReese;
            bgm_.bassFilterEnv *= bgm_.dBassFiltTight;
        } else if (theme == 11) {
            // DRAGON_PHOENIX: Mode 0 Imperial bowed cello/tuba sub-pedal / Modes 1..3 symphonic-metal power-fifth & sub drive!
            if (targetMode == 0) {
                float celloBody = sub * 0.62f + saw * 0.28f + fastSin(bgm_.bassSubPhase * 2.0f) * 0.16f;
                bgm_.bassLp = flushDenormal(bgm_.bassLp + (0.09f + 0.14f * bgm_.bassFilterEnv) * (celloBody - bgm_.bassLp));
                bass = fastTanh(bgm_.bassLp * 1.24f) * bgm_.bassEnv * pump * 0.48f;
                bgm_.bassEnv *= bgm_.dDragonBass;
                bgm_.bassFilterEnv *= bgm_.dBassFilt;
            } else {
                float dFifthInc = (bgm_.bassFreq * 1.498307f) * dt;
                float dOctInc = (bgm_.bassFreq * 2.0f) * dt;
                bgm_.bassFifthPhase = wrap01(bgm_.bassFifthPhase + dFifthInc);
                bgm_.bassOctPhase = wrap01(bgm_.bassOctPhase + dOctInc);
                float dFifthSaw = blepSaw(bgm_.bassFifthPhase, dFifthInc);
                float dOctSaw = blepSaw(bgm_.bassOctPhase, dOctInc);
                float metalStack = saw * 0.48f + dFifthSaw * 0.34f + dOctSaw * 0.20f;
                float drivenMetal = fastTanh(metalStack * (bgm_.bassAccent ? 2.35f : 1.90f));
                float metalCut = 0.10f + (bgm_.bassAccent ? 0.32f : 0.22f) * bgm_.bassFilterEnv;
                bgm_.bassLp = flushDenormal(bgm_.bassLp + metalCut * (drivenMetal - bgm_.bassLp));
                bass = (sub * 0.42f + bgm_.bassLp * 0.62f) * bgm_.bassEnv * pump * 0.50f;
                bassSide = (dFifthSaw - dOctSaw) * bgm_.bassFilterEnv * bgm_.bassEnv * 0.06f;
                bgm_.bassEnv *= (targetMode >= 2) ? bgm_.dDragonBassFast : bgm_.dDragonBass;
                bgm_.bassFilterEnv *= bgm_.dBassFiltTight;
            }
        } else if (theme == 12) {
            // VALKYRIE_TRANCE: Driving Offbeat Octave Eurobeat / Cyber-Trance Bassline!
            // Tight PolyBLEP saw + subtly detuned stereo partner saw (independent wrapped 0..1 phase) + punchy clean sub!
            float incB2 = (bgm_.bassFreq * 1.0042f) * dt;
            bgm_.valkyrieBassPhase2 = wrap01(bgm_.valkyrieBassPhase2 + incB2);
            float sawB2 = blepSaw(bgm_.valkyrieBassPhase2, incB2);
            float rawTranceBass = sub * 0.44f + (saw + sawB2) * 0.38f;
            float tranceBassCut = 0.11f + ((targetMode >= 2) ? 0.44f : 0.34f) * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + tranceBassCut * (rawTranceBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.54f) * bgm_.bassEnv * pump * 0.50f;
            bassSide = (saw - sawB2) * bgm_.bassFilterEnv * bgm_.bassEnv * pump * 0.09f;
            bgm_.bassEnv *= (targetMode >= 2) ? bgm_.dValkyrieBassFast : bgm_.dValkyrieBass;
            bgm_.bassFilterEnv *= bgm_.dBassFiltTight;
        } else if (theme == 13) {
            // PHARAOH_SWING: Warm Acoustic Walking Upright Double Bass (wooden chamber + finger-pluck integer harmonics!)
            float tri = 1.0f - 4.0f * std::fabs(bgm_.bassPhase - 0.5f);
            float fingerPluck = (fastSin(bgm_.bassSubPhase * 2.0f) * 0.24f +
                                 fastSin(bgm_.bassSubPhase * 3.0f) * 0.10f) * bgm_.bassFilterEnv;
            float rawWalk = sub * 0.68f + tri * 0.24f + fingerPluck;
            float walkCut = 0.07f + 0.22f * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + walkCut * (rawWalk - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.24f) * bgm_.bassEnv * pump * 0.54f;
            bgm_.bassEnv *= (targetMode == 3) ? bgm_.dPharaohBassFast : bgm_.dPharaohBassWalk;
            bgm_.bassFilterEnv *= bgm_.dBassFilt;
        } else if (theme == 14) {
            // PRISM_AURORA: Driving Euro-Dance Octave Saw Bass
            float incB2 = (bgm_.bassFreq * 1.0044f) * dt;
            bgm_.prismBassOctPhase = wrap01(bgm_.prismBassOctPhase + incB2);
            float sawB2 = blepSaw(bgm_.prismBassOctPhase, incB2);
            float rawBass = sub * 0.44f + (saw + sawB2) * 0.38f;
            float cut = 0.11f + ((targetMode >= 2) ? 0.44f : 0.34f) * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cut * (rawBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.54f) * bgm_.bassEnv * pump * 0.50f;
            bassSide = (saw - sawB2) * bgm_.bassFilterEnv * bgm_.bassEnv * pump * 0.09f;
            bgm_.bassEnv *= (targetMode >= 2) ? bgm_.dPrismBassFast : bgm_.dPrismBass;
            bgm_.bassFilterEnv *= bgm_.dBassFiltTight;
        } else if (theme == 15) {
            // ABYSSAL_TIDE: Rolling Deep-Sea Sub-Reese Bassline
            float dropMul = 1.0f + 0.22f * bgm_.abyssalSubDropEnv;
            float incReeseR = (bgm_.bassFreq * 1.0066f) * dt;
            bgm_.abyssalReesePhaseR = wrap01(bgm_.abyssalReesePhaseR + incReeseR);
            float sawReeseR = blepSaw(bgm_.abyssalReesePhaseR, incReeseR);
            if (bgm_.abyssalSubDropEnv > 0.001f) {
                bgm_.bassSubPhase = wrapTwoPi(bgm_.bassSubPhase + kTwoPi * (bgm_.bassFreq * (dropMul - 1.0f)) * dt);
                bgm_.abyssalSubDropEnv *= bgm_.dAbyssalSubDrop;
            } else {
                bgm_.abyssalSubDropEnv = 0.0f;
            }
            float sub808 = fastSin(bgm_.bassSubPhase);
            float reeseMid = (saw + sawReeseR) * 0.50f;
            float rawReese = sub808 * 0.56f + reeseMid * 0.52f;
            float cut = 0.08f + ((targetMode >= 2) ? 0.36f : 0.26f) * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cut * (rawReese - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.66f) * bgm_.bassEnv * pump * 0.52f;
            bassSide = (saw - sawReeseR) * bgm_.bassFilterEnv * bgm_.bassEnv * pump * 0.11f;
            bgm_.bassEnv *= (targetMode >= 2) ? bgm_.dAbyssalReeseFast : bgm_.dAbyssalReese;
            bgm_.bassFilterEnv *= bgm_.dBassFiltTight;
        } else if (theme == 16) {
            // SOLAR_HYMN: Radiant Symphonic Solar-Trance Octave Bass
            float incSol2 = (bgm_.bassFreq * 1.0046f) * dt;
            bgm_.solarBassOctPhase = wrap01(bgm_.solarBassOctPhase + incSol2);
            float sawSol2 = blepSaw(bgm_.solarBassOctPhase, incSol2);
            float rawSolBass = sub * 0.48f + (saw + sawSol2) * 0.36f;
            float cutSol = 0.10f + ((targetMode >= 2) ? 0.42f : 0.32f) * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cutSol * (rawSolBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.54f) * bgm_.bassEnv * pump * 0.50f;
            bassSide = (saw - sawSol2) * bgm_.bassFilterEnv * bgm_.bassEnv * pump * 0.09f;
            bgm_.bassEnv *= (targetMode >= 2) ? bgm_.dSolarBassFast : bgm_.dSolarBass;
            bgm_.bassFilterEnv *= bgm_.dBassFiltTight;
        } else if (theme == 17) {
            // CYBER_KRUUN: Bouncy Slap-Synth Funk Bassline (punchy fundamental + resonant FM/harmonic slap pop!)
            float incCkOct = (bgm_.bassFreq * 2.0f) * dt;
            bgm_.cyberKruunBassOctPhase = wrap01(bgm_.cyberKruunBassOctPhase + incCkOct);
            float h2 = fastSin(bgm_.bassSubPhase * 2.0f);
            float h3 = fastSin(bgm_.bassSubPhase * 3.0f);
            float slapE = bgm_.cyberKruunBassSlapEnv;
            float popBoost = bgm_.bassAccent ? 1.30f : 0.88f;
            float slapHarm = (h2 * 0.32f + h3 * 0.24f) * (0.28f + 0.72f * slapE) * popBoost;
            float synthSnap = (saw * 0.40f + blepSaw(bgm_.cyberKruunBassOctPhase, incCkOct) * 0.24f) * slapE;
            float rawCkBass = sub * 0.58f + slapHarm + synthSnap;
            float cutCk = 0.10f + (bgm_.bassAccent ? 0.44f : 0.28f) * bgm_.bassFilterEnv;
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cutCk * (rawCkBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.44f) * bgm_.bassEnv * pump * 0.54f;
            bassSide = (saw - blepSaw(bgm_.cyberKruunBassOctPhase, incCkOct)) * slapE * bgm_.bassEnv * 0.07f;
            bgm_.bassEnv *= (targetMode >= 2) ? bgm_.dCyberKruunBassFast : bgm_.dCyberKruunBass;
            bgm_.bassFilterEnv *= bgm_.dBassFiltTight;
            bgm_.cyberKruunBassSlapEnv *= bgm_.dCyberKruunBassSlap;
            if (bgm_.cyberKruunBassSlapEnv < 1e-4f) bgm_.cyberKruunBassSlapEnv = 0.0f;
        } else {
            float rawBass = saw * 0.65f + sub * 0.45f;
            float cutoff = (targetMode == 3)
                ? (0.08f + 0.38f * bgm_.bassFilterEnv)
                : (0.07f + 0.28f * bgm_.bassFilterEnv);
            bgm_.bassLp = flushDenormal(bgm_.bassLp + cutoff * (rawBass - bgm_.bassLp));
            bass = fastTanh(bgm_.bassLp * 1.35f) * bgm_.bassEnv * pump * 0.48f;
            bgm_.bassEnv *= (targetMode == 3) ? bgm_.dBassTight : bgm_.dBassNorm;
            bgm_.bassFilterEnv *= bgm_.dBassFilt;
        }
    } else {
        bgm_.bassEnv = 0.0f;
    }

    // 4. Theme-Distinct Lead Synth (Modes 2 & 3, plus Theme 1/5/6 Battle leads, and Themes 7..15 all modes)
    float leadL = 0.0f;
    float leadR = 0.0f;
    const bool allowLead = (targetMode == 2 || targetMode == 3 ||
                            ((theme == 1 || theme == 5 || theme == 6) && targetMode == 1) ||
                            theme >= 7);
    if (bgm_.leadEnv > 0.001f && allowLead) {
        if (theme == 17) {
            // CYBER_KRUUN: Electric Arcade Glitch-Funk Lead (detuned synthwave saws + crisp FM arcade bite!)
            bgm_.cyberKruunLeadVibPhase = wrapTwoPi(bgm_.cyberKruunLeadVibPhase + kTwoPi * 6.4f * dt);
            float vibOnset = 1.0f - 0.78f * bgm_.leadAttackEnv;
            float fLeadC = bgm_.leadFreq * (1.0f + (0.0068f * vibOnset) * fastSin(bgm_.cyberKruunLeadVibPhase));
            float incCL = (fLeadC * 0.9946f) * dt;
            float incCC = fLeadC * dt;
            float incCR = (fLeadC * 1.0054f) * dt;
            float incCSub = (fLeadC * 0.5f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incCL);
            bgm_.cyberKruunLeadPhaseC = wrap01(bgm_.cyberKruunLeadPhaseC + incCC);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incCR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incCSub);
            float radC = kTwoPi * bgm_.cyberKruunLeadPhaseC;
            float fmArcade = fastSin(radC + (1.20f * bgm_.cyberKruunLeadBrightEnv) * fastSin(radC * 2.0f)) * 0.34f;
            float sL = blepSaw(bgm_.leadPhaseL, incCL);
            float sC = blepSaw(bgm_.cyberKruunLeadPhaseC, incCC);
            float sR = blepSaw(bgm_.leadPhaseR, incCR);
            float sSub = blepSaw(bgm_.leadPhaseSub, incCSub) * 0.22f;
            float rawL = sL * 0.36f + sC * 0.26f + sR * 0.14f + fmArcade + sSub;
            float rawR = sR * 0.36f + sC * 0.26f + sL * 0.14f + fmArcade + sSub;
            float cut = 0.22f + 0.38f * bgm_.cyberKruunLeadBrightEnv;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + cut * (rawL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + cut * (rawR - bgm_.leadLpR));
            float gain = bgm_.leadEnv * ((targetMode == 0) ? 0.36f : (0.38f + 0.08f * pump));
            leadL = fastTanh(bgm_.leadLpL * 1.40f) * gain;
            leadR = fastTanh(bgm_.leadLpR * 1.40f) * gain;
            bgm_.leadEnv *= (targetMode == 3) ? bgm_.dCyberKruunLeadFast : bgm_.dCyberKruunLead;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
            bgm_.cyberKruunLeadBrightEnv *= bgm_.dCyberKruunLeadBright;
            if (bgm_.cyberKruunLeadBrightEnv < 1e-4f) bgm_.cyberKruunLeadBrightEnv = 0.0f;
        } else if (theme == 16) {
            // SOLAR_HYMN: Majestic Lydian Golden Brass-Choir SVF Lead!
            bgm_.solarLeadVibPhase = wrapTwoPi(bgm_.solarLeadVibPhase + kTwoPi * 5.4f * dt);
            float vibOnset = 1.0f - 0.78f * bgm_.leadAttackEnv;
            float fLeadS = bgm_.leadFreq * (1.0f + (0.0056f * vibOnset) * fastSin(bgm_.solarLeadVibPhase));
            float incSL = (fLeadS * 0.9946f) * dt;
            float incSC = fLeadS * dt;
            float incSR = (fLeadS * 1.0054f) * dt;
            float incSSub = (fLeadS * 0.5f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incSL);
            bgm_.solarLeadPhaseC = wrap01(bgm_.solarLeadPhaseC + incSC);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incSR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incSSub);
            float sL = blepSaw(bgm_.leadPhaseL, incSL);
            float sC = blepSaw(bgm_.solarLeadPhaseC, incSC);
            float sR = blepSaw(bgm_.leadPhaseR, incSR);
            float sSub = fastSin(kTwoPi * bgm_.leadPhaseSub) * 0.28f;
            float rawL = sL * 0.42f + sC * 0.34f + sR * 0.16f + sSub;
            float rawR = sR * 0.42f + sC * 0.34f + sL * 0.16f + sSub;
            // Warm golden horn formant Chamberlin SVF
            float brHz = 1120.0f + 1280.0f * bgm_.solarLeadBrightEnv;
            float svfF = clampf(kTwoPi * brHz * dt, 0.05f, 0.44f);
            constexpr float qSol = 0.66f;
            float hpL = rawL - bgm_.solarBrassSvfLpL - qSol * bgm_.solarBrassSvfBpL;
            bgm_.solarBrassSvfBpL = flushDenormal(bgm_.solarBrassSvfBpL + svfF * hpL);
            bgm_.solarBrassSvfLpL = flushDenormal(bgm_.solarBrassSvfLpL + svfF * bgm_.solarBrassSvfBpL);
            float hpR = rawR - bgm_.solarBrassSvfLpR - qSol * bgm_.solarBrassSvfBpR;
            bgm_.solarBrassSvfBpR = flushDenormal(bgm_.solarBrassSvfBpR + svfF * hpR);
            bgm_.solarBrassSvfLpR = flushDenormal(bgm_.solarBrassSvfLpR + svfF * bgm_.solarBrassSvfBpR);
            float brassL = bgm_.solarBrassSvfLpL * 0.66f + bgm_.solarBrassSvfBpL * 0.44f;
            float brassR = bgm_.solarBrassSvfLpR * 0.66f + bgm_.solarBrassSvfBpR * 0.44f;
            float gain = bgm_.leadEnv * ((targetMode == 0) ? 0.38f : (0.40f + 0.08f * pump));
            leadL = fastTanh(brassL * 1.44f) * gain;
            leadR = fastTanh(brassR * 1.44f) * gain;
            bgm_.leadEnv *= (targetMode == 3) ? bgm_.dSolarLeadFast : bgm_.dSolarLead;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
            bgm_.solarLeadBrightEnv *= bgm_.dSolarLeadBright;
            if (bgm_.solarLeadBrightEnv < 1e-4f) bgm_.solarLeadBrightEnv = 0.0f;
        } else if (theme == 15) {
            // ABYSSAL_TIDE: Soaring Deep-Sea Melodic DnB String-Synth & Bioluminescent Lead
            bgm_.abyssalLeadVibPhase = wrapTwoPi(bgm_.abyssalLeadVibPhase + kTwoPi * 5.6f * dt);
            float vibOnset = 1.0f - 0.76f * bgm_.leadAttackEnv;
            float fLeadA = bgm_.leadFreq * (1.0f + (0.0064f * vibOnset) * fastSin(bgm_.abyssalLeadVibPhase));
            float incAL = (fLeadA * 0.9942f) * dt;
            float incAC = fLeadA * dt;
            float incAR = (fLeadA * 1.0058f) * dt;
            float incASub = (fLeadA * 0.5f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incAL);
            bgm_.abyssalLeadPhaseC = wrap01(bgm_.abyssalLeadPhaseC + incAC);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incAR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incASub);
            float sL = blepSaw(bgm_.leadPhaseL, incAL);
            float sC = blepSaw(bgm_.abyssalLeadPhaseC, incAC);
            float sR = blepSaw(bgm_.leadPhaseR, incAR);
            float sSub = blepSaw(bgm_.leadPhaseSub, incASub) * 0.24f;
            float bellTop = fastSin(kTwoPi * bgm_.abyssalLeadPhaseC * 2.0f) * (0.16f * bgm_.abyssalLeadBrightEnv);
            float rawL = sL * 0.44f + sC * 0.34f + sR * 0.16f + sSub + bellTop;
            float rawR = sR * 0.44f + sC * 0.34f + sL * 0.16f + sSub - bellTop * 0.85f;
            float cut = 0.20f + 0.34f * bgm_.abyssalLeadBrightEnv;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + cut * (rawL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + cut * (rawR - bgm_.leadLpR));
            float gain = bgm_.leadEnv * ((targetMode == 0) ? 0.36f : (0.38f + 0.08f * pump));
            leadL = fastTanh(bgm_.leadLpL * 1.38f) * gain;
            leadR = fastTanh(bgm_.leadLpR * 1.38f) * gain;
            bgm_.leadEnv *= (targetMode == 3) ? bgm_.dAbyssalLeadFast : bgm_.dAbyssalLead;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
            bgm_.abyssalLeadBrightEnv *= bgm_.dAbyssalLeadBright;
            if (bgm_.abyssalLeadBrightEnv < 1e-4f) bgm_.abyssalLeadBrightEnv = 0.0f;
        } else if (theme == 14) {
            // PRISM_AURORA: Uplifting Hologram Prism Euro-Dance 3-Oscillator Supersaw Lead
            bgm_.prismVibPhase = wrapTwoPi(bgm_.prismVibPhase + kTwoPi * 6.0f * dt);
            float vibOnset = 1.0f - 0.78f * bgm_.leadAttackEnv;
            float fLeadP = bgm_.leadFreq * (1.0f + (0.0066f * vibOnset) * fastSin(bgm_.prismVibPhase));
            float incPL = (fLeadP * 0.9938f) * dt;
            float incPC = fLeadP * dt;
            float incPR = (fLeadP * 1.0062f) * dt;
            float incPSub = (fLeadP * 0.5f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incPL);
            bgm_.prismLeadPhaseC = wrap01(bgm_.prismLeadPhaseC + incPC);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incPR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incPSub);
            float sL = blepSaw(bgm_.leadPhaseL, incPL);
            float sC = blepSaw(bgm_.prismLeadPhaseC, incPC);
            float sR = blepSaw(bgm_.leadPhaseR, incPR);
            float sSub = blepSaw(bgm_.leadPhaseSub, incPSub) * ((targetMode >= 2) ? 0.22f : 0.14f);
            float prismTop = fastSin(kTwoPi * bgm_.prismLeadPhaseC * 2.0f) * (0.16f * bgm_.prismLeadBrightEnv);
            float rawL = sL * 0.46f + sC * 0.34f + sR * 0.16f + sSub + prismTop;
            float rawR = sR * 0.46f + sC * 0.34f + sL * 0.16f + sSub - prismTop * 0.85f;
            float cut = 0.24f + 0.34f * bgm_.prismLeadBrightEnv;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + cut * (rawL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + cut * (rawR - bgm_.leadLpR));
            float gain = bgm_.leadEnv * ((targetMode == 0) ? 0.34f : (0.36f + 0.10f * pump));
            leadL = fastTanh(bgm_.leadLpL * 1.38f) * gain;
            leadR = fastTanh(bgm_.leadLpR * 1.38f) * gain;
            bgm_.leadEnv *= (targetMode == 3) ? bgm_.dPrismLeadFast : bgm_.dPrismLead;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
            bgm_.prismLeadBrightEnv *= bgm_.dPrismLeadBright;
            if (bgm_.prismLeadBrightEnv < 1e-4f) bgm_.prismLeadBrightEnv = 0.0f;
        } else if (theme == 13) {
            // PHARAOH_SWING: Exotic Egyptian Big-Band Brass Horn Section (Harmon-mute in Lounge/Kruun ->
            // Full blazing open Big-Band Horn Section in 16R BONUS & RUSH Encore, via unconditionally stable SVF!)
            bgm_.pharaohHornVibPhase = wrapTwoPi(bgm_.pharaohHornVibPhase + kTwoPi * 5.4f * dt);
            float vibOnset = 1.0f - 0.78f * bgm_.leadAttackEnv;
            float vibMul = 1.0f + (0.0062f * vibOnset) * fastSin(bgm_.pharaohHornVibPhase);
            float fLeadP = bgm_.leadFreq * vibMul;
            float fHarmP = bgm_.pharaohHornHarmFreq * vibMul;

            float incPL = (fLeadP * 0.9960f) * dt;
            float incPR = (fLeadP * 1.0040f) * dt;
            float incPSub = (fLeadP * 0.5f) * dt;
            float incPHarm = fHarmP * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incPL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incPR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incPSub);
            bgm_.leadPhaseFifth = wrap01(bgm_.leadPhaseFifth + incPHarm);

            float sTrL = blepSaw(bgm_.leadPhaseL, incPL);
            float sTrR = blepSaw(bgm_.leadPhaseR, incPR);
            float sBone = blepSaw(bgm_.leadPhaseSub, incPSub) * (bgm_.pharaohHornMuted ? 0.14f : 0.28f);
            float sHarm = blepSaw(bgm_.leadPhaseFifth, incPHarm);

            float rawPL = sTrL * 0.44f + sBone + sHarm * 0.34f;
            float rawPR = sTrR * 0.44f + sBone + sHarm * 0.30f;

            // Unconditionally stable 2-pole Chamberlin SVF: Harmon-mute nasal buzz vs open golden big-band bell!
            float formantHz = bgm_.pharaohHornMuted
                ? (1180.0f + 960.0f * bgm_.leadAttackEnv)
                : (940.0f + 1620.0f * bgm_.leadAttackEnv);
            float svfF = clampf(kTwoPi * formantHz * dt, 0.04f, 0.48f);
            float svfDamp = bgm_.pharaohHornMuted ? 0.52f : 0.64f;

            float hpL = rawPL - bgm_.pharaohHornSvfLpL - svfDamp * bgm_.pharaohHornSvfBpL;
            bgm_.pharaohHornSvfBpL = flushDenormal(bgm_.pharaohHornSvfBpL + svfF * hpL);
            bgm_.pharaohHornSvfLpL = flushDenormal(bgm_.pharaohHornSvfLpL + svfF * bgm_.pharaohHornSvfBpL);

            float hpR = rawPR - bgm_.pharaohHornSvfLpR - svfDamp * bgm_.pharaohHornSvfBpR;
            bgm_.pharaohHornSvfBpR = flushDenormal(bgm_.pharaohHornSvfBpR + svfF * hpR);
            bgm_.pharaohHornSvfLpR = flushDenormal(bgm_.pharaohHornSvfLpR + svfF * bgm_.pharaohHornSvfBpR);

            float lpMix = bgm_.pharaohHornMuted ? 0.38f : 0.68f;
            float bpMix = bgm_.pharaohHornMuted ? 0.68f : 0.48f;
            float hornL = fastTanh((bgm_.pharaohHornSvfLpL * lpMix + bgm_.pharaohHornSvfBpL * bpMix) * 1.40f);
            float hornR = fastTanh((bgm_.pharaohHornSvfLpR * lpMix + bgm_.pharaohHornSvfBpR * bpMix) * 1.40f);

            float leadGainP = bgm_.leadEnv * ((targetMode == 0) ? 0.34f : (0.40f + 0.04f * pump));
            leadL = hornL * leadGainP;
            leadR = hornR * leadGainP;
            bgm_.leadEnv *= bgm_.pharaohHornStabShort ? bgm_.dPharaohHornStab : bgm_.dPharaohHorn;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
        } else if (theme == 12) {
            // VALKYRIE_TRANCE: Lush Detuned 3-Oscillator Supersaw Trance Lead (independent wrapped 0..1 phases!)
            // Smooth 6.0 Hz euphoric trance vibrato + wide stereo 3-osc PolyBLEP supersaw + warm octave-below support!
            bgm_.valkyrieVibPhase = wrapTwoPi(bgm_.valkyrieVibPhase + kTwoPi * 6.0f * dt);
            float vibOnset = 1.0f - 0.78f * bgm_.leadAttackEnv;
            float fLeadV = bgm_.leadFreq * (1.0f + (0.0068f * vibOnset) * fastSin(bgm_.valkyrieVibPhase));

            float incVL = (fLeadV * 0.9938f) * dt;   // Osc 1: -10.8 cents (independent phase)
            float incVC = fLeadV * dt;               // Osc 2: center      (independent phase)
            float incVR = (fLeadV * 1.0062f) * dt;   // Osc 3: +10.7 cents (independent phase)
            float incVSub = (fLeadV * 0.5f) * dt;    // Symphonic sub-octave reinforcement
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incVL);
            bgm_.valkyrieLeadPhaseC = wrap01(bgm_.valkyrieLeadPhaseC + incVC);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incVR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incVSub);

            float sVL = blepSaw(bgm_.leadPhaseL, incVL);
            float sVC = blepSaw(bgm_.valkyrieLeadPhaseC, incVC);
            float sVR = blepSaw(bgm_.leadPhaseR, incVR);
            float sVSub = blepSaw(bgm_.leadPhaseSub, incVSub) * ((targetMode >= 2) ? 0.22f : 0.14f);
            float cyberTop = fastSin(kTwoPi * bgm_.valkyrieLeadPhaseC * 2.0f) * (0.14f * bgm_.valkyrieLeadBrightEnv);

            float rawVL = sVL * 0.46f + sVC * 0.34f + sVR * 0.16f + sVSub + cyberTop;
            float rawVR = sVR * 0.46f + sVC * 0.34f + sVL * 0.16f + sVSub - cyberTop * 0.85f;
            float lpCutV = 0.24f + 0.34f * bgm_.valkyrieLeadBrightEnv;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + lpCutV * (rawVL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + lpCutV * (rawVR - bgm_.leadLpR));

            float leadGainV = bgm_.leadEnv * ((targetMode == 0) ? 0.34f : (0.36f + 0.10f * pump));
            leadL = fastTanh(bgm_.leadLpL * 1.38f) * leadGainV;
            leadR = fastTanh(bgm_.leadLpR * 1.38f) * leadGainV;

            bgm_.leadEnv *= (targetMode == 3) ? bgm_.dValkyrieLeadFast : bgm_.dValkyrieLead;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
            bgm_.valkyrieLeadBrightEnv *= bgm_.dValkyrieLeadBright;
            if (bgm_.valkyrieLeadBrightEnv < 1e-4f) bgm_.valkyrieLeadBrightEnv = 0.0f;
        } else if (theme == 11) {
            // DRAGON_PHOENIX: Expressive Vibrato Erhu / Symphonic String Lead!
            // Singing bowed-string timbre (pure integer harmonics + bowed PolyBLEP saw + rosin bow chiff +
            // delayed expressive 5.8 Hz Erhu vibrato + graceful hua-yin scoop + stereo wooden soundbox SVF!)
            bgm_.dragonErhuVibPhase = wrapTwoPi(bgm_.dragonErhuVibPhase + kTwoPi * 5.8f * dt);
            float vibOnset = 1.0f - 0.80f * bgm_.leadAttackEnv;
            float erhuVib = 1.0f + (0.0115f * vibOnset) * fastSin(bgm_.dragonErhuVibPhase);
            float erhuScoop = 1.0f + (bgm_.dragonErhuScoopDir * 0.028f * bgm_.dragonErhuScoopEnv);
            float fErhu = bgm_.leadFreq * erhuScoop * erhuVib;

            float incEL = (fErhu * 0.9978f) * dt;
            float incER = (fErhu * 1.0022f) * dt;
            float incESub = (fErhu * 0.5f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incEL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incER);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incESub);

            float radEL = kTwoPi * bgm_.leadPhaseL;
            float radER = kTwoPi * bgm_.leadPhaseR;
            float bowBloom = 1.0f - 0.58f * bgm_.leadAttackEnv;
            float erhuVoiceL = fastSin(radEL) * 0.42f +
                               fastSin(radEL * 2.0f) * 0.24f +
                               fastSin(radEL * 3.0f) * 0.14f +
                               blepSaw(bgm_.leadPhaseL, incEL) * (0.34f + 0.12f * bowBloom);
            float erhuVoiceR = fastSin(radER) * 0.42f +
                               fastSin(radER * 2.0f) * 0.24f +
                               fastSin(radER * 3.0f) * 0.14f +
                               blepSaw(bgm_.leadPhaseR, incER) * (0.34f + 0.12f * bowBloom);
            // Symphonic string octave-below ensemble reinforcement in FEVER & RUSH
            float symphSub = (targetMode >= 2) ? (blepSaw(bgm_.leadPhaseSub, incESub) * 0.20f) : 0.0f;

            // Delicate rosin bow-hair onset chiff
            float nBow = fastNoise(bgm_.noiseState);
            bgm_.dragonErhuBowLp = flushDenormal(bgm_.dragonErhuBowLp + 0.28f * (nBow - bgm_.dragonErhuBowLp));
            float rosin = (bgm_.dragonErhuBowLp - nBow * 0.35f) * (0.04f + 0.18f * bgm_.leadAttackEnv);

            // Unconditionally stable Chamberlin SVF python-skin wooden soundbox resonance (~1.55 kHz)
            float svfF = clampf(kTwoPi * (1420.0f + 420.0f * bowBloom) * dt, 0.06f, 0.40f);
            constexpr float qErhu = 0.66f;
            float inEL = erhuVoiceL + symphSub + rosin;
            float inER = erhuVoiceR + symphSub - rosin * 0.75f;

            float hpEL = inEL - bgm_.dragonErhuSvfLpL - qErhu * bgm_.dragonErhuSvfBpL;
            bgm_.dragonErhuSvfBpL = flushDenormal(bgm_.dragonErhuSvfBpL + svfF * hpEL);
            bgm_.dragonErhuSvfLpL = flushDenormal(bgm_.dragonErhuSvfLpL + svfF * bgm_.dragonErhuSvfBpL);

            float hpER = inER - bgm_.dragonErhuSvfLpR - qErhu * bgm_.dragonErhuSvfBpR;
            bgm_.dragonErhuSvfBpR = flushDenormal(bgm_.dragonErhuSvfBpR + svfF * hpER);
            bgm_.dragonErhuSvfLpR = flushDenormal(bgm_.dragonErhuSvfLpR + svfF * bgm_.dragonErhuSvfBpR);

            float outEL = bgm_.dragonErhuSvfLpL * 0.56f + bgm_.dragonErhuSvfBpL * 0.52f;
            float outER = bgm_.dragonErhuSvfLpR * 0.56f + bgm_.dragonErhuSvfBpR * 0.52f;
            float erhuGain = bgm_.leadEnv * (0.55f + 0.45f * bowBloom) *
                             ((targetMode == 0) ? 0.36f : (0.38f + 0.08f * pump));
            leadL = fastTanh(outEL * 1.32f) * erhuGain;
            leadR = fastTanh(outER * 1.32f) * erhuGain;

            bgm_.leadEnv *= (targetMode == 3) ? bgm_.dDragonErhuFast : bgm_.dDragonErhu;
            bgm_.leadAttackEnv *= bgm_.dDragonErhuAttack;
            bgm_.dragonErhuScoopEnv *= bgm_.dDragonErhuScoop;
            if (bgm_.dragonErhuScoopEnv < 1e-4f) bgm_.dragonErhuScoopEnv = 0.0f;
        } else if (theme == 10) {
            // RAIJIN_GOD: High-Voltage Saw-FM Tesla Lead!
            // Stereo detuned PolyBLEP supersaw + pure-integer 2x/3x FM plasma spark + stadium sub reinforcement!
            float incL = (bgm_.leadFreq * 0.9946f) * dt;
            float incR = (bgm_.leadFreq * 1.0054f) * dt;
            float incSub = (bgm_.leadFreq * 0.5f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incSub);
            bgm_.raijinFmCarPhase = wrapTwoPi(bgm_.raijinFmCarPhase + kTwoPi * bgm_.leadFreq * dt);
            bgm_.raijinFmModPhase = wrapTwoPi(bgm_.raijinFmModPhase + kTwoPi * (bgm_.leadFreq * 2.0f) * dt);

            float fmIdx = 1.45f * bgm_.raijinFmEnv + 0.25f;
            float teslaFmL = fastSin(bgm_.raijinFmCarPhase + fmIdx * fastSin(bgm_.raijinFmModPhase)) * 0.36f;
            float teslaFmR = fastSin(bgm_.raijinFmCarPhase - fmIdx * fastSin(bgm_.raijinFmModPhase) + 0.35f) * 0.36f;
            float subSaw = blepSaw(bgm_.leadPhaseSub, incSub) * ((targetMode >= 2) ? 0.26f : 0.16f);

            float rawLeadL = blepSaw(bgm_.leadPhaseL, incL) * 0.52f + teslaFmL + subSaw;
            float rawLeadR = blepSaw(bgm_.leadPhaseR, incR) * 0.52f + teslaFmR + subSaw;
            float lpCut = 0.22f + 0.28f * bgm_.raijinFmEnv;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + lpCut * (rawLeadL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + lpCut * (rawLeadR - bgm_.leadLpR));

            float leadGain = bgm_.leadEnv * ((targetMode == 0) ? 0.32f : (0.36f + 0.10f * pump));
            leadL = fastTanh(bgm_.leadLpL * 1.44f) * leadGain;
            leadR = fastTanh(bgm_.leadLpR * 1.44f) * leadGain;
            bgm_.leadEnv *= (targetMode == 3) ? bgm_.dRaijinLeadFast : bgm_.dRaijinLead;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
            bgm_.raijinFmEnv *= bgm_.dRaijinFm;
            if (bgm_.raijinFmEnv < 1e-4f) bgm_.raijinFmEnv = 0.0f;
        } else if (theme == 9) {
            // STELLAR_ANGEL: Majestic Cathedral Pipe Organ (16' + 8' + 4' + 2-2/3' + 2' stops)
            // Twin slightly detuned 16'-base nave ranks: ALL pipe stops are EXACT integer multiples -> zero wrap clicks!
            float incL = (bgm_.leadFreq * 0.5f * 0.9982f) * dt;
            float incR = (bgm_.leadFreq * 0.5f * 1.0018f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incR);
            float radL = kTwoPi * bgm_.leadPhaseL;
            float radR = kTwoPi * bgm_.leadPhaseR;

            // Registration brightness rises gracefully from Serene Mode 0 -> Baroque Duel -> FEVER -> RUSH!
            const float w16 = (targetMode == 0) ? 0.24f : 0.26f;
            const float w8  = 0.40f;
            const float w4  = (targetMode == 0) ? 0.20f : 0.28f;
            const float w223 = (targetMode >= 1) ? ((targetMode >= 2) ? 0.14f : 0.10f) : 0.04f;
            const float w2  = (targetMode == 0) ? 0.08f : ((targetMode == 3) ? 0.18f : 0.14f);

            float pipeL = fastSin(radL) * w16 +
                          fastSin(radL * 2.0f) * w8 +
                          fastSin(radL * 4.0f) * w4 +
                          fastSin(radL * 6.0f) * w223 +
                          fastSin(radL * 8.0f) * w2;
            float pipeR = fastSin(radR) * w16 +
                          fastSin(radR * 2.0f) * w8 +
                          fastSin(radR * 4.0f) * w4 +
                          fastSin(radR * 6.0f) * w223 +
                          fastSin(radR * 8.0f) * w2;

            // Gentle windchest pipe-air chiff attack transient
            float chiff = 0.0f;
            if (bgm_.stellarChiffEnv > 0.001f) {
                chiff = fastNoise(bgm_.noiseState) * bgm_.stellarChiffEnv * 0.14f;
                bgm_.stellarChiffEnv *= bgm_.dStellarChiff;
            } else {
                bgm_.stellarChiffEnv = 0.0f;
            }

            float windBloom = 1.0f - 0.52f * bgm_.leadAttackEnv;
            float orgLpCoeff = (targetMode == 0) ? 0.24f : ((targetMode == 3) ? 0.42f : 0.34f);
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + orgLpCoeff * ((pipeL + chiff) - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + orgLpCoeff * ((pipeR - chiff * 0.75f) - bgm_.leadLpR));

            float organPump = (targetMode >= 2) ? (0.86f + 0.14f * pump) : 1.0f;
            float organGain = bgm_.leadEnv * windBloom * organPump * ((targetMode == 0) ? 0.36f : 0.40f);
            leadL = fastTanh(bgm_.leadLpL * 1.24f) * organGain;
            leadR = fastTanh(bgm_.leadLpR * 1.24f) * organGain;
            bgm_.leadEnv *= (targetMode == 0) ? bgm_.dStellarOrgan : bgm_.dStellarOrganFast;
            bgm_.leadAttackEnv *= bgm_.dStellarOrganAttack;
        } else if (theme == 8) {
            // SENGOKU_ZAN: Expressive Breathy Shakuhachi Flute (尺八)
            // Warm singing sine + 2nd/3rd integer harmonics + filtered breath-noise chiff + meri scoop & vibrato!
            bgm_.sengokuFluteVibPhase = wrapTwoPi(bgm_.sengokuFluteVibPhase + kTwoPi * 5.4f * dt);
            float vibDepth = 0.011f * (1.0f - 0.78f * bgm_.leadAttackEnv);
            float scoop = 1.0f - 0.032f * bgm_.leadAttackEnv;
            float fFlute = bgm_.leadFreq * scoop * (1.0f + vibDepth * fastSin(bgm_.sengokuFluteVibPhase));
            bgm_.leadPhaseL = wrapTwoPi(bgm_.leadPhaseL + kTwoPi * fFlute * dt);

            float breathBloom = 1.0f - bgm_.leadAttackEnv;
            float tone = fastSin(bgm_.leadPhaseL) * 0.72f +
                         fastSin(bgm_.leadPhaseL * 2.0f) * (0.18f + 0.14f * breathBloom) +
                         fastSin(bgm_.leadPhaseL * 3.0f) * 0.08f;

            // Filtered stereo breath-noise chiff (onset air rush + delicate sustained breath stream)
            float nAirL = fastNoise(bgm_.noiseState);
            float nAirR = fastNoise(bgm_.noiseState);
            bgm_.sengokuBreathLpL = flushDenormal(bgm_.sengokuBreathLpL + 0.24f * (nAirL - bgm_.sengokuBreathLpL));
            bgm_.sengokuBreathLpR = flushDenormal(bgm_.sengokuBreathLpR + 0.24f * (nAirR - bgm_.sengokuBreathLpR));
            float chiffAmt = 0.08f + 0.24f * bgm_.leadAttackEnv;
            float airL = (bgm_.sengokuBreathLpL - nAirL * 0.22f) * chiffAmt;
            float airR = (bgm_.sengokuBreathLpR - nAirR * 0.22f) * chiffAmt;

            float fluteGain = bgm_.leadEnv * ((targetMode == 0) ? 0.36f : 0.42f);
            leadL = fastTanh((tone + airL) * 1.22f) * fluteGain;
            leadR = fastTanh((tone + airR) * 1.22f) * fluteGain;
            bgm_.leadEnv *= (targetMode == 3) ? bgm_.dSengokuFluteFast : bgm_.dSengokuFlute;
            bgm_.leadAttackEnv *= bgm_.dSengokuFluteAttack;
        } else if (theme == 7) {
            // LUPIN_FUNK: Iconic brass horn section stabs (detuned warm saw + trombone sub +
            // minor-7th/sharp-9th harmonized horn voice + 2-pole mellow SVF brass formant filter!)
            float incL = (bgm_.leadFreq * 0.9960f) * dt;
            float incR = (bgm_.leadFreq * 1.0040f) * dt;
            float incSub = (bgm_.leadFreq * 0.5f) * dt;
            float incHarm = bgm_.hornHarmonyFreq * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incSub);
            bgm_.leadPhaseFifth = wrap01(bgm_.leadPhaseFifth + incHarm);

            float sTrumpL = blepSaw(bgm_.leadPhaseL, incL);
            float sTrumpR = blepSaw(bgm_.leadPhaseR, incR);
            float sTrombone = blepSaw(bgm_.leadPhaseSub, incSub);
            float sHarmHorn = blepSaw(bgm_.leadPhaseFifth, incHarm);

            float rawL = sTrumpL * 0.44f + sTrombone * 0.24f + sHarmHorn * 0.34f;
            float rawR = sTrumpR * 0.44f + sTrombone * 0.24f + sHarmHorn * 0.30f;

            // Unconditionally stable 2-pole Chamberlin SVF mellow brass formant filter
            float formantHz = 1020.0f + 1380.0f * bgm_.leadAttackEnv;
            float svfF = clampf(kTwoPi * formantHz * dt, 0.04f, 0.50f);
            constexpr float svfDamp = 0.68f;

            float hpL = rawL - bgm_.hornSvfLpL - svfDamp * bgm_.hornSvfBpL;
            bgm_.hornSvfBpL = flushDenormal(bgm_.hornSvfBpL + svfF * hpL);
            bgm_.hornSvfLpL = flushDenormal(bgm_.hornSvfLpL + svfF * bgm_.hornSvfBpL);

            float hpR = rawR - bgm_.hornSvfLpR - svfDamp * bgm_.hornSvfBpR;
            bgm_.hornSvfBpR = flushDenormal(bgm_.hornSvfBpR + svfF * hpR);
            bgm_.hornSvfLpR = flushDenormal(bgm_.hornSvfLpR + svfF * bgm_.hornSvfBpR);

            float hornL = fastTanh((bgm_.hornSvfLpL * 0.72f + bgm_.hornSvfBpL * 0.42f) * 1.38f);
            float hornR = fastTanh((bgm_.hornSvfLpR * 0.72f + bgm_.hornSvfBpR * 0.42f) * 1.38f);
            float leadGain = bgm_.leadEnv * (0.40f + 0.04f * pump);
            leadL = hornL * leadGain;
            leadR = hornR * leadGain;
            bgm_.leadEnv *= bgm_.hornStabShort ? bgm_.dFunkHornStab : bgm_.dFunkHorn;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
        } else if (theme == 6) {
            // HAOU_FIST: Soaring heroic synth-brass / arena twin-lead guitar with tasteful vibrato!
            bgm_.rockVibPhase = wrapTwoPi(bgm_.rockVibPhase + kTwoPi * 5.8f * dt);
            float vibDepth = 0.0085f * (1.0f - 0.72f * bgm_.leadAttackEnv);
            float vib = 1.0f + vibDepth * fastSin(bgm_.rockVibPhase);
            float fLead = bgm_.leadFreq * vib;
            float incL = (fLead * 0.9945f) * dt;
            float incR = (fLead * 1.0055f) * dt;
            float incSub = (fLead * 0.5f) * dt;
            float incOct = (fLead * 2.0f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incSub);
            bgm_.leadPhaseFifth = wrap01(bgm_.leadPhaseFifth + incOct);

            float subBrass = blepSaw(bgm_.leadPhaseSub, incSub) * 0.30f;
            float harmonicEdge = blepSaw(bgm_.leadPhaseFifth, incOct) * (0.14f + 0.14f * bgm_.leadAttackEnv);
            float sL = fastTanh((blepSaw(bgm_.leadPhaseL, incL) * 0.58f + subBrass + harmonicEdge) * 1.65f);
            float sR = fastTanh((blepSaw(bgm_.leadPhaseR, incR) * 0.58f + subBrass + harmonicEdge * 0.92f) * 1.65f);
            float lpCoeff = 0.22f + 0.24f * bgm_.leadAttackEnv;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + lpCoeff * (sL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + lpCoeff * (sR - bgm_.leadLpR));

            float leadGain = bgm_.leadEnv * (0.38f + 0.06f * pump);
            leadL = bgm_.leadLpL * leadGain;
            leadR = bgm_.leadLpR * leadGain;
            bgm_.leadEnv *= (targetMode == 3) ? bgm_.dLeadFast : bgm_.dRockLead;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
        } else if (theme == 3) {
            // Ocean Paradise: Bright Tropical Steel-Drum / Marimba-Bell Lead!
            float inc1 = kTwoPi * bgm_.leadFreq * dt;
            float inc2 = kTwoPi * (bgm_.leadFreq * 2.0f) * dt;
            float inc3 = kTwoPi * (bgm_.leadFreq * 3.004f) * dt;
            bgm_.leadPhaseL = wrapTwoPi(bgm_.leadPhaseL + inc1);
            bgm_.leadPhaseR = wrapTwoPi(bgm_.leadPhaseR + inc2);
            bgm_.leadPhaseFifth = wrapTwoPi(bgm_.leadPhaseFifth + inc3);

            float mallet = 1.15f * bgm_.leadAttackEnv * fastSin(bgm_.leadPhaseR);
            float panL = fastSin(bgm_.leadPhaseL + mallet) * 0.62f +
                         fastSin(bgm_.leadPhaseR + 0.25f) * (0.26f + 0.20f * bgm_.leadAttackEnv) +
                         fastSin(bgm_.leadPhaseFifth) * 0.16f * bgm_.leadAttackEnv;
            float panR = fastSin(bgm_.leadPhaseL - mallet + 0.30f) * 0.62f +
                         fastSin(bgm_.leadPhaseR - 0.25f) * (0.26f + 0.20f * bgm_.leadAttackEnv) +
                         fastSin(bgm_.leadPhaseFifth + 0.50f) * 0.16f * bgm_.leadAttackEnv;
            float leadGain = bgm_.leadEnv * 0.44f;
            leadL = panL * leadGain;
            leadR = panR * leadGain;
            bgm_.leadEnv *= bgm_.dLeadMarimba;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
        } else if (theme == 1) {
            // Theme 1 (Valkyrie Impact): Soaring Brass-Fifth Heroic Horn Lead!
            float incL = (bgm_.leadFreq * 0.9950f) * dt;
            float incR = (bgm_.leadFreq * 1.0050f) * dt;
            float incSub = (bgm_.leadFreq * 0.5f) * dt;
            float incFifth = (bgm_.leadFreq * 1.498307f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incSub);
            bgm_.leadPhaseFifth = wrap01(bgm_.leadPhaseFifth + incFifth);

            float fifthSaw = blepSaw(bgm_.leadPhaseFifth, incFifth) * 0.26f;
            float subSaw = blepSaw(bgm_.leadPhaseSub, incSub) * 0.30f;
            float sL = blepSaw(bgm_.leadPhaseL, incL) * 0.58f + subSaw + fifthSaw;
            float sR = blepSaw(bgm_.leadPhaseR, incR) * 0.58f + subSaw - fifthSaw * 0.85f;
            float lpCoeff = 0.18f + 0.24f * bgm_.leadAttackEnv;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + lpCoeff * (sL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + lpCoeff * (sR - bgm_.leadLpR));

            float leadGain = bgm_.leadEnv * (0.36f + 0.08f * pump);
            leadL = fastTanh(bgm_.leadLpL * 1.30f) * leadGain;
            leadR = fastTanh(bgm_.leadLpR * 1.30f) * leadGain;
            bgm_.leadEnv *= bgm_.dLeadNorm;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
        } else if (theme == 2) {
            // Theme 2: Gothic Choir / Symphonic Heavy Metal Lead!
            float incL = (bgm_.leadFreq * 0.9930f) * dt;
            float incR = (bgm_.leadFreq * 1.0070f) * dt;
            float incSub = (bgm_.leadFreq * 0.5f) * dt;
            float incOct = (bgm_.leadFreq * 2.0f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incSub);
            bgm_.leadPhaseFifth = wrap01(bgm_.leadPhaseFifth + incOct);

            float sL = blepSaw(bgm_.leadPhaseL, incL) * 0.58f +
                       blepSaw(bgm_.leadPhaseSub, incSub) * 0.28f +
                       blepSaw(bgm_.leadPhaseFifth, incOct) * 0.20f;
            float sR = blepSaw(bgm_.leadPhaseR, incR) * 0.58f +
                       blepSaw(bgm_.leadPhaseSub, incSub) * 0.28f +
                       blepSaw(bgm_.leadPhaseFifth, incOct) * 0.20f;
            float lpCoeff = 0.36f;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + lpCoeff * (sL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + lpCoeff * (sR - bgm_.leadLpR));

            float leadGain = bgm_.leadEnv * 0.38f;
            leadL = fastTanh(bgm_.leadLpL * 1.55f) * leadGain;
            leadR = fastTanh(bgm_.leadLpR * 1.55f) * leadGain;
            bgm_.leadEnv *= bgm_.dLeadFast;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
        } else if (theme == 4) {
            // Neon Cyber: Sparkling High-Octave Vocaloid / Futuristic Cyber-Synth Lead!
            float incL = (bgm_.leadFreq * 0.9965f) * dt;
            float incR = (bgm_.leadFreq * 1.0035f) * dt;
            float incSparkle = kTwoPi * (bgm_.leadFreq * 2.0f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incR);
            bgm_.leadPhaseFifth = wrapTwoPi(bgm_.leadPhaseFifth + incSparkle);

            float pulseL = (bgm_.leadPhaseL < 0.32f) ? 0.72f : -0.72f;
            float pulseR = (bgm_.leadPhaseR < 0.32f) ? 0.72f : -0.72f;
            float sparkle = fastSin(bgm_.leadPhaseFifth + 0.9f * bgm_.leadAttackEnv * fastSin(bgm_.leadPhaseFifth * 1.5f)) * 0.36f;

            float sL = blepSaw(bgm_.leadPhaseL, incL) * 0.42f + pulseL * 0.34f + sparkle;
            float sR = blepSaw(bgm_.leadPhaseR, incR) * 0.42f + pulseR * 0.34f - sparkle * 0.8f;
            float lpCoeff = 0.42f;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + lpCoeff * (sL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + lpCoeff * (sR - bgm_.leadLpR));

            float leadGain = bgm_.leadEnv * (0.34f + 0.12f * pump);
            leadL = bgm_.leadLpL * leadGain;
            leadR = bgm_.leadLpR * leadGain;
            bgm_.leadEnv *= bgm_.dLeadCyber;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
        } else if (theme == 5) {
            // Hanemono Classic: Bright Warm Big-Band Brass-Horn / Vintage Electric-Organ Swing Lead!
            float incL = (bgm_.leadFreq * 0.9962f) * dt;
            float incR = (bgm_.leadFreq * 1.0038f) * dt;
            float incSub = (bgm_.leadFreq * 0.5f) * dt;
            float incOrg = kTwoPi * bgm_.leadFreq * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incSub);
            bgm_.leadPhaseFifth = wrapTwoPi(bgm_.leadPhaseFifth + incOrg);

            // Warm vintage organ drawbars (8' + 4' harmonic) blended with detuned big-band brass horn saws
            float organTone = fastSin(bgm_.leadPhaseFifth) * 0.36f +
                              fastSin(bgm_.leadPhaseFifth * 2.0f) * 0.24f;
            float subHorn = blepSaw(bgm_.leadPhaseSub, incSub) * 0.24f;
            float sL = blepSaw(bgm_.leadPhaseL, incL) * 0.44f + subHorn + organTone;
            float sR = blepSaw(bgm_.leadPhaseR, incR) * 0.44f + subHorn + organTone * 0.92f;
            float lpCoeff = 0.20f + 0.30f * bgm_.leadAttackEnv;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + lpCoeff * (sL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + lpCoeff * (sR - bgm_.leadLpR));

            float leadGain = bgm_.leadEnv * 0.40f;
            leadL = fastTanh(bgm_.leadLpL * 1.24f) * leadGain;
            leadR = fastTanh(bgm_.leadLpR * 1.24f) * leadGain;
            bgm_.leadEnv *= bgm_.dLeadSwing;
            bgm_.leadAttackEnv *= bgm_.dLeadAttack;
        } else {
            // Theme 0 (ONIGAKARI_2): Preserved Stereo Detuned Supersaw Lead
            float incL = (bgm_.leadFreq * 0.9942f) * dt;
            float incR = (bgm_.leadFreq * 1.0058f) * dt;
            float incSub = (bgm_.leadFreq * 0.5f) * dt;
            bgm_.leadPhaseL = wrap01(bgm_.leadPhaseL + incL);
            bgm_.leadPhaseR = wrap01(bgm_.leadPhaseR + incR);
            bgm_.leadPhaseSub = wrap01(bgm_.leadPhaseSub + incSub);

            float sL = blepSaw(bgm_.leadPhaseL, incL) * 0.68f + blepSaw(bgm_.leadPhaseSub, incSub) * 0.28f;
            float sR = blepSaw(bgm_.leadPhaseR, incR) * 0.68f + blepSaw(bgm_.leadPhaseSub, incSub) * 0.28f;
            float lpCoeff = (targetMode == 3) ? 0.34f : 0.28f;
            bgm_.leadLpL = flushDenormal(bgm_.leadLpL + lpCoeff * (sL - bgm_.leadLpL));
            bgm_.leadLpR = flushDenormal(bgm_.leadLpR + lpCoeff * (sR - bgm_.leadLpR));

            float leadGain = bgm_.leadEnv * (0.34f + 0.10f * pump);
            leadL = bgm_.leadLpL * leadGain;
            leadR = bgm_.leadLpR * leadGain;
            bgm_.leadEnv *= (targetMode == 3) ? bgm_.dLeadFast : bgm_.dLeadNorm;
        }
    } else {
        bgm_.leadEnv = 0.0f;
    }

    // 5. Tension String / Orchestral / Gothic Choir / Vintage Jazz Organ Pad / Phantom Rhodes / Stellar Choir / Raijin Storm / Dragon Imperial Brass / Valkyrie / Pharaoh / Prism / Abyssal Pads
    float padL = 0.0f;
    float padR = 0.0f;
    const bool allowPad = (targetMode == 1 || theme == 2 || theme == 6 || theme == 7 || theme >= 9);
    if (allowPad && bgm_.padEnv > 0.001f) {
        if (theme == 17) {
            // CYBER_KRUUN: Vocoder-like Resonant Filter Chord Stabs (cycling vowel formants via Chamberlin SVF!)
            float i1L = (bgm_.padFreq1 * 0.9954f) * dt;
            float i1R = (bgm_.padFreq1 * 1.0046f) * dt;
            float i2L = (bgm_.padFreq2 * 0.9956f) * dt;
            float i2R = (bgm_.padFreq2 * 1.0044f) * dt;
            float i3L = (bgm_.padFreq3 * 0.9958f) * dt;
            float i3R = (bgm_.padFreq3 * 1.0042f) * dt;
            bgm_.padPhase1 = wrap01(bgm_.padPhase1 + i1L);
            bgm_.cyberKruunVocPhase1R = wrap01(bgm_.cyberKruunVocPhase1R + i1R);
            bgm_.padPhase2 = wrap01(bgm_.padPhase2 + i2L);
            bgm_.cyberKruunVocPhase2R = wrap01(bgm_.cyberKruunVocPhase2R + i2R);
            bgm_.padPhase3 = wrap01(bgm_.padPhase3 + i3L);
            bgm_.cyberKruunVocPhase3R = wrap01(bgm_.cyberKruunVocPhase3R + i3R);
            float stL = blepSaw(bgm_.padPhase1, i1L) * 0.36f + blepSaw(bgm_.padPhase2, i2L) * 0.34f + blepSaw(bgm_.padPhase3, i3L) * 0.30f;
            float stR = blepSaw(bgm_.cyberKruunVocPhase1R, i1R) * 0.36f + blepSaw(bgm_.cyberKruunVocPhase2R, i2R) * 0.34f + blepSaw(bgm_.cyberKruunVocPhase3R, i3R) * 0.30f;
            static constexpr float kVocFormantHz[4] = {740.0f, 1180.0f, 1520.0f, 960.0f};
            float vocHz = kVocFormantHz[bgm_.cyberKruunVocFormantStep & 3] + 820.0f * bgm_.cyberKruunVocBrightEnv;
            float svfFV = clampf(kTwoPi * vocHz * dt, 0.05f, 0.44f);
            constexpr float qVoc = 0.46f;
            float hpVL = stL - bgm_.cyberKruunVocSvfLpL - qVoc * bgm_.cyberKruunVocSvfBpL;
            bgm_.cyberKruunVocSvfBpL = flushDenormal(bgm_.cyberKruunVocSvfBpL + svfFV * hpVL);
            bgm_.cyberKruunVocSvfLpL = flushDenormal(bgm_.cyberKruunVocSvfLpL + svfFV * bgm_.cyberKruunVocSvfBpL);
            float hpVR = stR - bgm_.cyberKruunVocSvfLpR - qVoc * bgm_.cyberKruunVocSvfBpR;
            bgm_.cyberKruunVocSvfBpR = flushDenormal(bgm_.cyberKruunVocSvfBpR + svfFV * hpVR);
            bgm_.cyberKruunVocSvfLpR = flushDenormal(bgm_.cyberKruunVocSvfLpR + svfFV * bgm_.cyberKruunVocSvfBpR);
            float vocL = bgm_.cyberKruunVocSvfBpL * 0.62f + bgm_.cyberKruunVocSvfLpL * 0.46f;
            float vocR = bgm_.cyberKruunVocSvfBpR * 0.62f + bgm_.cyberKruunVocSvfLpR * 0.46f;
            float gain = bgm_.padEnv * (0.72f + 0.28f * pump) * ((targetMode == 0) ? 0.34f : 0.38f);
            padL = fastTanh(vocL * 1.40f) * gain;
            padR = fastTanh(vocR * 1.40f) * gain;
            bgm_.padEnv *= (targetMode >= 2) ? bgm_.dCyberKruunVocShort : bgm_.dCyberKruunVoc;
            bgm_.cyberKruunVocBrightEnv *= bgm_.dCyberKruunVocBright;
            if (bgm_.padEnv < 1e-4f) bgm_.padEnv = 0.0f;
            if (bgm_.cyberKruunVocBrightEnv < 1e-4f) bgm_.cyberKruunVocBrightEnv = 0.0f;
        } else if (theme == 16) {
            // SOLAR_HYMN: Majestic Lydian Golden Brass & Solar Choir Chord Pads!
            float i1L = (bgm_.padFreq1 * 0.9956f) * dt;
            float i1R = (bgm_.padFreq1 * 1.0044f) * dt;
            float i2L = (bgm_.padFreq2 * 0.9958f) * dt;
            float i2R = (bgm_.padFreq2 * 1.0042f) * dt;
            float i3L = (bgm_.padFreq3 * 0.9960f) * dt;
            float i3R = (bgm_.padFreq3 * 1.0040f) * dt;
            bgm_.padPhase1 = wrap01(bgm_.padPhase1 + i1L);
            bgm_.solarChoirPhase1R = wrap01(bgm_.solarChoirPhase1R + i1R);
            bgm_.padPhase2 = wrap01(bgm_.padPhase2 + i2L);
            bgm_.solarChoirPhase2R = wrap01(bgm_.solarChoirPhase2R + i2R);
            bgm_.padPhase3 = wrap01(bgm_.padPhase3 + i3L);
            bgm_.solarChoirPhase3R = wrap01(bgm_.solarChoirPhase3R + i3R);
            float stL = blepSaw(bgm_.padPhase1, i1L) * 0.34f + blepSaw(bgm_.padPhase2, i2L) * 0.32f +
                        blepSaw(bgm_.padPhase3, i3L) * 0.28f + fastSin(kTwoPi * bgm_.padPhase1) * 0.16f;
            float stR = blepSaw(bgm_.solarChoirPhase1R, i1R) * 0.34f + blepSaw(bgm_.solarChoirPhase2R, i2R) * 0.32f +
                        blepSaw(bgm_.solarChoirPhase3R, i3R) * 0.28f + fastSin(kTwoPi * bgm_.solarChoirPhase1R) * 0.16f;
            float cut = 0.14f + 0.42f * bgm_.solarChoirBrightEnv;
            bgm_.padLpL = flushDenormal(bgm_.padLpL + cut * (stL - bgm_.padLpL));
            bgm_.padLpR = flushDenormal(bgm_.padLpR + cut * (stR - bgm_.padLpR));
            float gain = bgm_.padEnv * (0.66f + 0.34f * pump) * ((targetMode == 0) ? 0.32f : 0.36f);
            padL = fastTanh(bgm_.padLpL * 1.38f) * gain;
            padR = fastTanh(bgm_.padLpR * 1.38f) * gain;
            bgm_.padEnv *= (targetMode >= 2) ? bgm_.dSolarChoirShort : bgm_.dSolarChoir;
            bgm_.solarChoirBrightEnv *= bgm_.dSolarChoirBright;
            if (bgm_.padEnv < 1e-4f) bgm_.padEnv = 0.0f;
            if (bgm_.solarChoirBrightEnv < 1e-4f) bgm_.solarChoirBrightEnv = 0.0f;
        } else if (theme == 15) {
            // ABYSSAL_TIDE: Soaring Stereo String-Synth Pads
            float i1L = (bgm_.padFreq1 * 0.9958f) * dt;
            float i1R = (bgm_.padFreq1 * 1.0042f) * dt;
            float i2L = (bgm_.padFreq2 * 0.9960f) * dt;
            float i2R = (bgm_.padFreq2 * 1.0040f) * dt;
            float i3L = (bgm_.padFreq3 * 0.9962f) * dt;
            float i3R = (bgm_.padFreq3 * 1.0038f) * dt;
            bgm_.padPhase1 = wrap01(bgm_.padPhase1 + i1L);
            bgm_.abyssalPadPhase1R = wrap01(bgm_.abyssalPadPhase1R + i1R);
            bgm_.padPhase2 = wrap01(bgm_.padPhase2 + i2L);
            bgm_.abyssalPadPhase2R = wrap01(bgm_.abyssalPadPhase2R + i2R);
            bgm_.padPhase3 = wrap01(bgm_.padPhase3 + i3L);
            bgm_.abyssalPadPhase3R = wrap01(bgm_.abyssalPadPhase3R + i3R);
            float stL = blepSaw(bgm_.padPhase1, i1L) * 0.36f + blepSaw(bgm_.padPhase2, i2L) * 0.34f + blepSaw(bgm_.padPhase3, i3L) * 0.30f;
            float stR = blepSaw(bgm_.abyssalPadPhase1R, i1R) * 0.36f + blepSaw(bgm_.abyssalPadPhase2R, i2R) * 0.34f + blepSaw(bgm_.abyssalPadPhase3R, i3R) * 0.30f;
            float cut = 0.14f + 0.38f * bgm_.abyssalPadBrightEnv;
            bgm_.padLpL = flushDenormal(bgm_.padLpL + cut * (stL - bgm_.padLpL));
            bgm_.padLpR = flushDenormal(bgm_.padLpR + cut * (stR - bgm_.padLpR));
            float gain = bgm_.padEnv * (0.66f + 0.34f * pump) * ((targetMode == 0) ? 0.32f : 0.36f);
            padL = fastTanh(bgm_.padLpL * 1.34f) * gain;
            padR = fastTanh(bgm_.padLpR * 1.34f) * gain;
            bgm_.padEnv *= (targetMode >= 2) ? bgm_.dAbyssalPadShort : bgm_.dAbyssalPad;
            bgm_.abyssalPadBrightEnv *= bgm_.dAbyssalPadBright;
            if (bgm_.padEnv < 1e-4f) bgm_.padEnv = 0.0f;
            if (bgm_.abyssalPadBrightEnv < 1e-4f) bgm_.abyssalPadBrightEnv = 0.0f;
        } else if (theme == 14) {
            // PRISM_AURORA: Euphoric Euro-Dance Prism Chord Stabs
            float i1L = (bgm_.padFreq1 * 0.9955f) * dt;
            float i1R = (bgm_.padFreq1 * 1.0045f) * dt;
            float i2L = (bgm_.padFreq2 * 0.9958f) * dt;
            float i2R = (bgm_.padFreq2 * 1.0042f) * dt;
            float i3L = (bgm_.padFreq3 * 0.9960f) * dt;
            float i3R = (bgm_.padFreq3 * 1.0040f) * dt;
            bgm_.padPhase1 = wrap01(bgm_.padPhase1 + i1L);
            bgm_.prismStabPhase1R = wrap01(bgm_.prismStabPhase1R + i1R);
            bgm_.padPhase2 = wrap01(bgm_.padPhase2 + i2L);
            bgm_.prismStabPhase2R = wrap01(bgm_.prismStabPhase2R + i2R);
            bgm_.padPhase3 = wrap01(bgm_.padPhase3 + i3L);
            bgm_.prismStabPhase3R = wrap01(bgm_.prismStabPhase3R + i3R);
            float stL = blepSaw(bgm_.padPhase1, i1L) * 0.36f + blepSaw(bgm_.padPhase2, i2L) * 0.34f + blepSaw(bgm_.padPhase3, i3L) * 0.30f;
            float stR = blepSaw(bgm_.prismStabPhase1R, i1R) * 0.36f + blepSaw(bgm_.prismStabPhase2R, i2R) * 0.34f + blepSaw(bgm_.prismStabPhase3R, i3R) * 0.30f;
            float cut = 0.14f + 0.44f * bgm_.prismStabBrightEnv;
            bgm_.padLpL = flushDenormal(bgm_.padLpL + cut * (stL - bgm_.padLpL));
            bgm_.padLpR = flushDenormal(bgm_.padLpR + cut * (stR - bgm_.padLpR));
            float gain = bgm_.padEnv * (0.64f + 0.36f * pump) * ((targetMode == 0) ? 0.30f : 0.36f);
            padL = fastTanh(bgm_.padLpL * 1.36f) * gain;
            padR = fastTanh(bgm_.padLpR * 1.36f) * gain;
            bgm_.padEnv *= (targetMode >= 2) ? bgm_.dPrismStabShort : bgm_.dPrismStab;
            bgm_.prismStabBrightEnv *= bgm_.dPrismStabBright;
            if (bgm_.padEnv < 1e-4f) bgm_.padEnv = 0.0f;
            if (bgm_.prismStabBrightEnv < 1e-4f) bgm_.prismStabBrightEnv = 0.0f;
        } else if (theme == 13) {
            // PHARAOH_SWING: Warm Cup-Mute Brass Lounge Chords & Big-Band Section Comping Chords (SVF brass warmth!)
            float iC1 = (bgm_.padFreq1 * 0.9972f) * dt;
            float iC2 = (bgm_.padFreq2 * 1.0028f) * dt;
            float iC3 = bgm_.padFreq3 * dt;
            bgm_.padPhase1 = wrap01(bgm_.padPhase1 + iC1);
            bgm_.padPhase2 = wrap01(bgm_.padPhase2 + iC2);
            bgm_.padPhase3 = wrap01(bgm_.padPhase3 + iC3);

            float br1 = blepSaw(bgm_.padPhase1, iC1) * 0.56f + fastSin(kTwoPi * bgm_.padPhase1) * 0.44f;
            float br2 = blepSaw(bgm_.padPhase2, iC2) * 0.56f + fastSin(kTwoPi * bgm_.padPhase2) * 0.44f;
            float br3 = blepSaw(bgm_.padPhase3, iC3) * 0.56f + fastSin(kTwoPi * bgm_.padPhase3) * 0.44f;
            float rawCL = (br1 * 0.36f + br2 * 0.42f + br3 * 0.24f);
            float rawCR = (br1 * 0.36f + br2 * 0.24f + br3 * 0.42f);

            float chHz = (targetMode <= 1)
                ? (860.0f + 780.0f * bgm_.pharaohChordBrightEnv)
                : (980.0f + 1120.0f * bgm_.pharaohChordBrightEnv);
            float svfFC = clampf(kTwoPi * chHz * dt, 0.04f, 0.44f);
            constexpr float qChord = 0.64f;

            float hpCL = rawCL - bgm_.pharaohChordSvfLpL - qChord * bgm_.pharaohChordSvfBpL;
            bgm_.pharaohChordSvfBpL = flushDenormal(bgm_.pharaohChordSvfBpL + svfFC * hpCL);
            bgm_.pharaohChordSvfLpL = flushDenormal(bgm_.pharaohChordSvfLpL + svfFC * bgm_.pharaohChordSvfBpL);

            float hpCR = rawCR - bgm_.pharaohChordSvfLpR - qChord * bgm_.pharaohChordSvfBpR;
            bgm_.pharaohChordSvfBpR = flushDenormal(bgm_.pharaohChordSvfBpR + svfFC * hpCR);
            bgm_.pharaohChordSvfLpR = flushDenormal(bgm_.pharaohChordSvfLpR + svfFC * bgm_.pharaohChordSvfBpR);

            float lpW = (targetMode <= 1) ? 0.50f : 0.66f;
            float bpW = (targetMode <= 1) ? 0.56f : 0.44f;
            float chordGain = bgm_.padEnv * (0.78f + 0.22f * pump) * ((targetMode == 0) ? 0.34f : 0.32f);
            padL = fastTanh((bgm_.pharaohChordSvfLpL * lpW + bgm_.pharaohChordSvfBpL * bpW) * 1.32f) * chordGain;
            padR = fastTanh((bgm_.pharaohChordSvfLpR * lpW + bgm_.pharaohChordSvfBpR * bpW) * 1.32f) * chordGain;

            bgm_.padEnv *= (targetMode >= 2) ? bgm_.dPharaohChordShort : bgm_.dPharaohChord;
            bgm_.pharaohChordBrightEnv *= bgm_.dPharaohChordBright;
            if (bgm_.padEnv < 1e-4f) bgm_.padEnv = 0.0f;
            if (bgm_.pharaohChordBrightEnv < 1e-4f) bgm_.pharaohChordBrightEnv = 0.0f;
        } else if (theme == 12) {
            // VALKYRIE_TRANCE: Bright Euphoric Minor-to-Major Uplifting Chord Stabs!
            // 3-note stereo detuned supersaw chord stack (6 independent wrapped 0..1 phases, zero phase discontinuities!)
            float i1L = (bgm_.padFreq1 * 0.9955f) * dt;
            float i1R = (bgm_.padFreq1 * 1.0045f) * dt;
            float i2L = (bgm_.padFreq2 * 0.9958f) * dt;
            float i2R = (bgm_.padFreq2 * 1.0042f) * dt;
            float i3L = (bgm_.padFreq3 * 0.9960f) * dt;
            float i3R = (bgm_.padFreq3 * 1.0040f) * dt;

            bgm_.padPhase1 = wrap01(bgm_.padPhase1 + i1L);
            bgm_.valkyrieStabPhase1R = wrap01(bgm_.valkyrieStabPhase1R + i1R);
            bgm_.padPhase2 = wrap01(bgm_.padPhase2 + i2L);
            bgm_.valkyrieStabPhase2R = wrap01(bgm_.valkyrieStabPhase2R + i2R);
            bgm_.padPhase3 = wrap01(bgm_.padPhase3 + i3L);
            bgm_.valkyrieStabPhase3R = wrap01(bgm_.valkyrieStabPhase3R + i3R);

            float stL = (blepSaw(bgm_.padPhase1, i1L) * 0.36f +
                         blepSaw(bgm_.padPhase2, i2L) * 0.34f +
                         blepSaw(bgm_.padPhase3, i3L) * 0.30f);
            float stR = (blepSaw(bgm_.valkyrieStabPhase1R, i1R) * 0.36f +
                         blepSaw(bgm_.valkyrieStabPhase2R, i2R) * 0.34f +
                         blepSaw(bgm_.valkyrieStabPhase3R, i3R) * 0.30f);

            float stabCut = 0.14f + 0.44f * bgm_.valkyrieStabBrightEnv;
            bgm_.padLpL = flushDenormal(bgm_.padLpL + stabCut * (stL - bgm_.padLpL));
            bgm_.padLpR = flushDenormal(bgm_.padLpR + stabCut * (stR - bgm_.padLpR));

            float stabPump = 0.62f + 0.38f * pump;
            float stabGain = bgm_.padEnv * stabPump * ((targetMode == 0) ? 0.30f : 0.36f);
            padL = fastTanh(bgm_.padLpL * 1.36f) * stabGain;
            padR = fastTanh(bgm_.padLpR * 1.36f) * stabGain;

            bgm_.padEnv *= (targetMode >= 2) ? bgm_.dValkyrieStabShort : bgm_.dValkyrieStab;
            bgm_.valkyrieStabBrightEnv *= bgm_.dValkyrieStabBright;
            if (bgm_.padEnv < 1e-4f) bgm_.padEnv = 0.0f;
            if (bgm_.valkyrieStabBrightEnv < 1e-4f) bgm_.valkyrieStabBrightEnv = 0.0f;
        } else if (theme == 11) {
            // DRAGON_PHOENIX: Majestic Imperial Brass & Symphonic String Chord Pads!
            // 3-voice stereo brass stack (PolyBLEP brass saws + warm French horn fundamentals) with heroic brass bell bloom!
            float iB1 = (bgm_.padFreq1 * 0.9975f) * dt;
            float iB2 = (bgm_.padFreq2 * 1.0025f) * dt;
            float iB3 = bgm_.padFreq3 * dt;
            bgm_.padPhase1 = wrap01(bgm_.padPhase1 + iB1);
            bgm_.padPhase2 = wrap01(bgm_.padPhase2 + iB2);
            bgm_.padPhase3 = wrap01(bgm_.padPhase3 + iB3);

            float br1 = blepSaw(bgm_.padPhase1, iB1) * 0.56f + fastSin(kTwoPi * bgm_.padPhase1) * 0.44f;
            float br2 = blepSaw(bgm_.padPhase2, iB2) * 0.56f + fastSin(kTwoPi * bgm_.padPhase2) * 0.44f;
            float br3 = blepSaw(bgm_.padPhase3, iB3) * 0.56f + fastSin(kTwoPi * bgm_.padPhase3) * 0.44f;
            float rawBrassL = (br1 * 0.38f + br2 * 0.42f + br3 * 0.24f);
            float rawBrassR = (br1 * 0.38f + br2 * 0.24f + br3 * 0.42f);

            float brassBloom = 1.0f - 0.65f * bgm_.dragonBrassAttackEnv;
            float brassCut = (targetMode == 0)
                ? (0.08f + 0.08f * brassBloom)
                : (0.11f + 0.20f * brassBloom);
            bgm_.padLpL = flushDenormal(bgm_.padLpL + brassCut * (rawBrassL - bgm_.padLpL));
            bgm_.padLpR = flushDenormal(bgm_.padLpR + brassCut * (rawBrassR - bgm_.padLpR));

            float brassPump = (targetMode >= 2) ? (0.64f + 0.36f * pump) : 1.0f;
            float brassGain = bgm_.padEnv * brassPump * ((targetMode == 0) ? 0.30f : 0.36f);
            padL = fastTanh(bgm_.padLpL * 1.32f) * brassGain;
            padR = fastTanh(bgm_.padLpR * 1.32f) * brassGain;
            bgm_.dragonBrassAttackEnv *= bgm_.dDragonBrassAttack;
            if (bgm_.dragonBrassAttackEnv < 1e-4f) bgm_.dragonBrassAttackEnv = 0.0f;
        } else if (theme == 9) {
            // STELLAR_ANGEL: Angelic Ethereal Choir Pad (3-voice pure integer harmonic vocal stack ->
            // stereo dual-formant Chamberlin SVF breathing "Ah / Ooh" cathedral vowels!)
            bgm_.stellarChoirVibPhase = wrapTwoPi(bgm_.stellarChoirVibPhase + kTwoPi * 4.9f * dt);
            bgm_.lfoPhase = wrapTwoPi(bgm_.lfoPhase + kTwoPi * 0.22f * dt);
            float choirVib = 1.0f + 0.0045f * fastSin(bgm_.stellarChoirVibPhase);
            float vowelMorph = 0.5f + 0.5f * fastSin(bgm_.lfoPhase);  // Smoothly breathes Ooh <-> Ah

            float i1 = (bgm_.padFreq1 * choirVib) * dt;
            float i2 = (bgm_.padFreq2 * (choirVib * 0.9985f)) * dt;
            float i3 = (bgm_.padFreq3 * (choirVib * 1.0015f)) * dt;
            bgm_.padPhase1 = wrap01(bgm_.padPhase1 + i1);
            bgm_.padPhase2 = wrap01(bgm_.padPhase2 + i2);
            bgm_.padPhase3 = wrap01(bgm_.padPhase3 + i3);

            auto choirVoice = [](float p01, float inc01) {
                float r = kTwoPi * p01;
                return fastSin(r) * 0.44f +
                       fastSin(r * 2.0f) * 0.26f +
                       fastSin(r * 3.0f) * 0.14f +
                       blepSaw(p01, inc01) * 0.22f;
            };
            float v1 = choirVoice(bgm_.padPhase1, i1);
            float v2 = choirVoice(bgm_.padPhase2, i2);
            float v3 = choirVoice(bgm_.padPhase3, i3);
            float choirInL = (v1 * 0.36f + v2 * 0.44f + v3 * 0.22f);
            float choirInR = (v1 * 0.36f + v2 * 0.22f + v3 * 0.44f);

            // Unconditionally stable dual-formant Chamberlin SVF ("Ooh" 520/1080 Hz <-> "Ah" 760/1380 Hz)
            float f1Hz = 520.0f + 240.0f * vowelMorph;
            float f2Hz = 1080.0f + 300.0f * vowelMorph;
            float svfF1 = clampf(kTwoPi * f1Hz * dt, 0.03f, 0.38f);
            float svfF2 = clampf(kTwoPi * f2Hz * dt, 0.05f, 0.44f);
            constexpr float qDamp1 = 0.62f;
            constexpr float qDamp2 = 0.58f;

            float hp1L = choirInL - bgm_.stellarChoirF1LpL - qDamp1 * bgm_.stellarChoirF1BpL;
            bgm_.stellarChoirF1BpL = flushDenormal(bgm_.stellarChoirF1BpL + svfF1 * hp1L);
            bgm_.stellarChoirF1LpL = flushDenormal(bgm_.stellarChoirF1LpL + svfF1 * bgm_.stellarChoirF1BpL);

            float hp1R = choirInR - bgm_.stellarChoirF1LpR - qDamp1 * bgm_.stellarChoirF1BpR;
            bgm_.stellarChoirF1BpR = flushDenormal(bgm_.stellarChoirF1BpR + svfF1 * hp1R);
            bgm_.stellarChoirF1LpR = flushDenormal(bgm_.stellarChoirF1LpR + svfF1 * bgm_.stellarChoirF1BpR);

            float hp2L = choirInL - bgm_.stellarChoirF2LpL - qDamp2 * bgm_.stellarChoirF2BpL;
            bgm_.stellarChoirF2BpL = flushDenormal(bgm_.stellarChoirF2BpL + svfF2 * hp2L);
            bgm_.stellarChoirF2LpL = flushDenormal(bgm_.stellarChoirF2LpL + svfF2 * bgm_.stellarChoirF2BpL);

            float hp2R = choirInR - bgm_.stellarChoirF2LpR - qDamp2 * bgm_.stellarChoirF2BpR;
            bgm_.stellarChoirF2BpR = flushDenormal(bgm_.stellarChoirF2BpR + svfF2 * hp2R);
            bgm_.stellarChoirF2LpR = flushDenormal(bgm_.stellarChoirF2LpR + svfF2 * bgm_.stellarChoirF2BpR);

            float vocalL = bgm_.stellarChoirF1BpL * 0.56f + bgm_.stellarChoirF2BpL * 0.34f + bgm_.stellarChoirF1LpL * 0.24f;
            float vocalR = bgm_.stellarChoirF1BpR * 0.56f + bgm_.stellarChoirF2BpR * 0.34f + bgm_.stellarChoirF1LpR * 0.24f;
            float choirPump = (targetMode >= 2) ? (0.58f + 0.42f * pump) : 1.0f;
            float choirGain = bgm_.padEnv * choirPump * ((targetMode == 0) ? 0.44f : 0.36f);
            padL = fastTanh(vocalL * 1.25f) * choirGain;
            padR = fastTanh(vocalR * 1.25f) * choirGain;
        } else if (theme == 7) {
            // LUPIN_FUNK: Shimmering Rhodes electric piano off-beat chord voicings
            // Pure integer harmonics (1x, 2x, 3x on wrapped 0..1 phase -> zero wrap discontinuity!)
            // + warm suitcase stereo auto-pan tremolo!
            float i1 = bgm_.padFreq1 * dt;
            float i2 = bgm_.padFreq2 * dt;
            float i3 = bgm_.padFreq3 * dt;
            bgm_.padPhase1 = wrap01(bgm_.padPhase1 + i1);
            bgm_.padPhase2 = wrap01(bgm_.padPhase2 + i2);
            bgm_.padPhase3 = wrap01(bgm_.padPhase3 + i3);
            bgm_.rhodesTremPhase = wrapTwoPi(bgm_.rhodesTremPhase + kTwoPi * 4.8f * dt);

            float tine = bgm_.rhodesTineEnv;
            auto rhodesVoice = [tine](float p01) {
                float rad = kTwoPi * p01;
                return fastSin(rad) * 0.72f +
                       fastSin(rad * 2.0f) * (0.18f + 0.16f * tine) +
                       fastSin(rad * 3.0f) * (0.14f * tine);
            };
            float chord = (rhodesVoice(bgm_.padPhase1) +
                           rhodesVoice(bgm_.padPhase2) +
                           rhodesVoice(bgm_.padPhase3)) * 0.34f;
            float trem = fastSin(bgm_.rhodesTremPhase);
            float rhodesGain = bgm_.padEnv * (0.34f + 0.04f * pump);
            padL = chord * (0.82f + 0.18f * trem) * rhodesGain;
            padR = chord * (0.82f - 0.18f * trem) * rhodesGain;
            bgm_.padEnv *= bgm_.dRhodesChord;
            bgm_.rhodesTineEnv *= bgm_.dRhodesTine;
            if (bgm_.padEnv < 1e-4f) bgm_.padEnv = 0.0f;
            if (bgm_.rhodesTineEnv < 1e-4f) bgm_.rhodesTineEnv = 0.0f;
        } else {
            float barProgress = static_cast<float>(bgm_.stepIndex) / 64.0f;
            float i1 = bgm_.padFreq1 * dt;
            float i2 = bgm_.padFreq2 * dt;
            float i3 = bgm_.padFreq3 * dt;
            bgm_.padPhase1 = wrap01(bgm_.padPhase1 + i1);
            bgm_.padPhase2 = wrap01(bgm_.padPhase2 + i2 * 1.003f);
            bgm_.padPhase3 = wrap01(bgm_.padPhase3 + i3 * 0.997f);

            float rawL = (blepSaw(bgm_.padPhase1, i1) + blepSaw(bgm_.padPhase2, i2) * 0.85f) * 0.35f;
            float rawR = (blepSaw(bgm_.padPhase1, i1) + blepSaw(bgm_.padPhase3, i3) * 0.85f) * 0.35f;
            float riserCutoff = (theme == 5)
                ? 0.11f
                : ((targetMode == 1) ? (0.05f + 0.22f * barProgress) : 0.12f);
            bgm_.padLpL = flushDenormal(bgm_.padLpL + riserCutoff * (rawL - bgm_.padLpL));
            bgm_.padLpR = flushDenormal(bgm_.padLpR + riserCutoff * (rawR - bgm_.padLpR));

            float padGain = (theme == 5)
                ? 0.34f
                : ((targetMode == 1) ? 0.42f : 0.26f);
            padL = bgm_.padLpL * bgm_.padEnv * pump * padGain;
            padR = bgm_.padLpR * bgm_.padEnv * pump * padGain;
        }
    }

    // 6. Sparkling 16th-Note Arpeggio / Vibraphone / Theme 8 Shamisen / Theme 9 Harp / Theme 10 Electric Arp / Theme 11 Koto / Theme 12 Arp / Theme 13 Oud / Theme 14 Prism FM Bell / Theme 15 Sonar Bell
    float arpL = 0.0f;
    float arpR = 0.0f;
    if (theme == 17 && bgm_.arpEnv > 0.001f) {
        // CYBER_KRUUN: Electric Arcade Glitch-Funk Blip Arpeggios
        float incK = bgm_.arpFreq * dt;
        bgm_.cyberKruunBlipPhase = wrap01(bgm_.cyberKruunBlipPhase + incK);
        float radK = kTwoPi * bgm_.cyberKruunBlipPhase;
        float brK = bgm_.cyberKruunBlipBrightEnv;
        float fmK = (1.15f * brK) * fastSin(radK * 2.0f);
        float rawK = fastSin(radK + fmK) * 0.56f +
                     fastSin(radK * 3.0f) * (0.16f * brK) +
                     blepSaw(bgm_.cyberKruunBlipPhase, incK) * (0.26f * brK);
        float cutK = 0.22f + 0.44f * brK;
        bgm_.cyberKruunBlipLpL = flushDenormal(bgm_.cyberKruunBlipLpL + cutK * (rawK - bgm_.cyberKruunBlipLpL));
        bgm_.cyberKruunBlipLpR = flushDenormal(bgm_.cyberKruunBlipLpR + (cutK * 0.90f) * (rawK - bgm_.cyberKruunBlipLpR));
        float kPan = 0.20f + (static_cast<float>(bgm_.cyberKruunBlipPanStep & 7) / 7.0f) * 0.60f;
        float gainK = bgm_.arpEnv * (0.76f + 0.24f * pump) * ((targetMode == 0) ? 0.30f : 0.34f);
        arpL = fastTanh(bgm_.cyberKruunBlipLpL * 1.26f) * (1.0f - kPan) * 1.40f * gainK;
        arpR = fastTanh(bgm_.cyberKruunBlipLpR * 1.26f) * kPan * 1.40f * gainK;
        bgm_.arpEnv *= (targetMode >= 2) ? bgm_.dCyberKruunBlipFast : bgm_.dCyberKruunBlip;
        bgm_.cyberKruunBlipBrightEnv *= bgm_.dCyberKruunBlipBright;
        if (bgm_.arpEnv < 1e-4f) bgm_.arpEnv = 0.0f;
        if (bgm_.cyberKruunBlipBrightEnv < 1e-4f) bgm_.cyberKruunBlipBrightEnv = 0.0f;
    } else if (theme == 16 && bgm_.arpEnv > 0.001f) {
        // SOLAR_HYMN: Shimmering 16th Celestial Harp Arpeggios
        float incH = bgm_.arpFreq * dt;
        bgm_.solarHarpPhase = wrap01(bgm_.solarHarpPhase + incH);
        float radH = kTwoPi * bgm_.solarHarpPhase;
        float brH = bgm_.solarHarpBrightEnv;
        float rawH = fastSin(radH) * 0.62f +
                     fastSin(radH * 2.0f) * (0.24f + 0.14f * brH) +
                     fastSin(radH * 3.0f) * (0.14f * brH) +
                     blepSaw(bgm_.solarHarpPhase, incH) * (0.14f * brH);
        float cutH = 0.18f + 0.42f * brH;
        bgm_.solarHarpLpL = flushDenormal(bgm_.solarHarpLpL + cutH * (rawH - bgm_.solarHarpLpL));
        bgm_.solarHarpLpR = flushDenormal(bgm_.solarHarpLpR + (cutH * 0.92f) * (rawH - bgm_.solarHarpLpR));
        float hPan = 0.18f + (static_cast<float>(bgm_.solarHarpPanStep & 7) / 7.0f) * 0.64f;
        float gainH = bgm_.arpEnv * (0.74f + 0.26f * pump) * ((targetMode == 0) ? 0.34f : 0.36f);
        arpL = fastTanh(bgm_.solarHarpLpL * 1.24f) * (1.0f - hPan) * 1.40f * gainH;
        arpR = fastTanh(bgm_.solarHarpLpR * 1.24f) * hPan * 1.40f * gainH;
        bgm_.arpEnv *= (targetMode >= 2) ? bgm_.dSolarHarpFast : bgm_.dSolarHarp;
        bgm_.solarHarpBrightEnv *= bgm_.dSolarHarpBright;
        if (bgm_.arpEnv < 1e-4f) bgm_.arpEnv = 0.0f;
        if (bgm_.solarHarpBrightEnv < 1e-4f) bgm_.solarHarpBrightEnv = 0.0f;
    } else if (theme == 15 && bgm_.arpEnv > 0.001f) {
        // ABYSSAL_TIDE: Bioluminescent Sonar Bell Lead/Arp
        float incS = bgm_.arpFreq * dt;
        bgm_.abyssalSonarPhase = wrap01(bgm_.abyssalSonarPhase + incS);
        float radS = kTwoPi * bgm_.abyssalSonarPhase;
        float br = bgm_.abyssalSonarBrightEnv;
        float rawS = fastSin(radS) * 0.60f +
                     fastSin(radS * 2.0f) * (0.24f + 0.14f * br) +
                     fastSin(radS * 3.0f) * (0.14f * br) +
                     blepSaw(bgm_.abyssalSonarPhase, incS) * (0.16f * br);
        float cut = 0.18f + 0.42f * br;
        bgm_.abyssalSonarLpL = flushDenormal(bgm_.abyssalSonarLpL + cut * (rawS - bgm_.abyssalSonarLpL));
        bgm_.abyssalSonarLpR = flushDenormal(bgm_.abyssalSonarLpR + (cut * 0.92f) * (rawS - bgm_.abyssalSonarLpR));
        float sPan = 0.20f + (static_cast<float>(bgm_.abyssalSonarPanStep & 7) / 7.0f) * 0.60f;
        float gain = bgm_.arpEnv * (0.74f + 0.26f * pump) * ((targetMode == 0) ? 0.34f : 0.34f);
        arpL = fastTanh(bgm_.abyssalSonarLpL * 1.24f) * (1.0f - sPan) * 1.40f * gain;
        arpR = fastTanh(bgm_.abyssalSonarLpR * 1.24f) * sPan * 1.40f * gain;
        bgm_.arpEnv *= (targetMode >= 2) ? bgm_.dAbyssalSonarFast : bgm_.dAbyssalSonar;
        bgm_.abyssalSonarBrightEnv *= bgm_.dAbyssalSonarBright;
        if (bgm_.arpEnv < 1e-4f) bgm_.arpEnv = 0.0f;
        if (bgm_.abyssalSonarBrightEnv < 1e-4f) bgm_.abyssalSonarBrightEnv = 0.0f;
    } else if (theme == 14 && bgm_.arpEnv > 0.001f) {
        // PRISM_AURORA: Sparkling 16th FM Prism Bell Arp
        float incB = bgm_.arpFreq * dt;
        bgm_.prismBellPhase = wrap01(bgm_.prismBellPhase + incB);
        float radB = kTwoPi * bgm_.prismBellPhase;
        float br = bgm_.prismBellBrightEnv;
        float fmBell = (1.10f * br) * fastSin(radB * 2.0f);
        float rawB = fastSin(radB + fmBell) * 0.56f +
                     fastSin(radB * 2.0f) * (0.20f + 0.12f * br) +
                     blepSaw(bgm_.prismBellPhase, incB) * (0.24f * br);
        float cut = 0.20f + 0.42f * br;
        bgm_.prismBellLpL = flushDenormal(bgm_.prismBellLpL + cut * (rawB - bgm_.prismBellLpL));
        bgm_.prismBellLpR = flushDenormal(bgm_.prismBellLpR + (cut * 0.90f) * (rawB - bgm_.prismBellLpR));
        float bPan = 0.20f + (static_cast<float>(bgm_.prismBellPanStep & 7) / 7.0f) * 0.60f;
        float gain = bgm_.arpEnv * (0.74f + 0.26f * pump) * ((targetMode == 0) ? 0.30f : 0.34f);
        arpL = fastTanh(bgm_.prismBellLpL * 1.26f) * (1.0f - bPan) * 1.40f * gain;
        arpR = fastTanh(bgm_.prismBellLpR * 1.26f) * bPan * 1.40f * gain;
        bgm_.arpEnv *= (targetMode >= 2) ? bgm_.dPrismBellFast : bgm_.dPrismBell;
        bgm_.prismBellBrightEnv *= bgm_.dPrismBellBright;
        if (bgm_.arpEnv < 1e-4f) bgm_.arpEnv = 0.0f;
        if (bgm_.prismBellBrightEnv < 1e-4f) bgm_.prismBellBrightEnv = 0.0f;
    } else if (theme == 13 && bgm_.arpEnv > 0.001f) {
        // PHARAOH_SWING: Exotic Double-Course Plucked Egyptian Oud (paired slightly detuned strings on independent
        // wrapped 0..1 phases, pure integer harmonics 1x..4x, risha plectrum transient & Hijaz micro-ornament bend!)
        float fOud = bgm_.arpFreq * (1.0f + bgm_.pharaohOudBendRatio * bgm_.pharaohOudBendEnv);
        float incO1 = (fOud * 0.9984f) * dt;
        float incO2 = (fOud * 1.0016f) * dt;
        bgm_.pharaohOudPhase1 = wrap01(bgm_.pharaohOudPhase1 + incO1);
        bgm_.pharaohOudPhase2 = wrap01(bgm_.pharaohOudPhase2 + incO2);
        float radO1 = kTwoPi * bgm_.pharaohOudPhase1;
        float radO2 = kTwoPi * bgm_.pharaohOudPhase2;
        float oBr = bgm_.pharaohOudBrightEnv;

        float str1 = fastSin(radO1) * 0.52f +
                     fastSin(radO1 * 2.0f) * (0.24f + 0.14f * oBr) +
                     fastSin(radO1 * 3.0f) * (0.12f + 0.10f * oBr) +
                     fastSin(radO1 * 4.0f) * (0.08f * oBr) +
                     blepSaw(bgm_.pharaohOudPhase1, incO1) * (0.16f * oBr);
        float str2 = fastSin(radO2) * 0.52f +
                     fastSin(radO2 * 2.0f) * (0.24f + 0.14f * oBr) +
                     fastSin(radO2 * 3.0f) * (0.12f + 0.10f * oBr) +
                     fastSin(radO2 * 4.0f) * (0.08f * oBr) +
                     blepSaw(bgm_.pharaohOudPhase2, incO2) * (0.16f * oBr);

        float rishaPluck = 0.0f;
        if (bgm_.pharaohOudPluckEnv > 0.001f) {
            rishaPluck = fastNoise(bgm_.noiseState) * bgm_.pharaohOudPluckEnv * 0.16f;
            bgm_.pharaohOudPluckEnv *= bgm_.dPharaohOudPluck;
        } else {
            bgm_.pharaohOudPluckEnv = 0.0f;
        }

        float oudLpCut = 0.16f + 0.42f * oBr;
        bgm_.pharaohOudLpL = flushDenormal(bgm_.pharaohOudLpL + oudLpCut * ((str1 + rishaPluck) - bgm_.pharaohOudLpL));
        bgm_.pharaohOudLpR = flushDenormal(bgm_.pharaohOudLpR + (oudLpCut * 0.94f) * ((str2 - rishaPluck * 0.7f) - bgm_.pharaohOudLpR));

        float oPan = 0.20f + (static_cast<float>(bgm_.pharaohOudPanStep & 7) / 7.0f) * 0.60f;
        float oudGain = bgm_.arpEnv * (0.82f + 0.18f * pump) * ((targetMode == 0) ? 0.38f : ((targetMode == 3) ? 0.36f : 0.34f));
        arpL = fastTanh(bgm_.pharaohOudLpL * 1.26f) * (1.0f - oPan) * 1.40f * oudGain;
        arpR = fastTanh(bgm_.pharaohOudLpR * 1.26f) * oPan * 1.40f * oudGain;

        bgm_.arpEnv *= (targetMode == 1 || targetMode == 3) ? bgm_.dPharaohOudTrem : bgm_.dPharaohOud;
        bgm_.pharaohOudBrightEnv *= bgm_.dPharaohOudBright;
        bgm_.pharaohOudBendEnv *= bgm_.dPharaohOudBend;
        if (bgm_.arpEnv < 1e-4f) bgm_.arpEnv = 0.0f;
        if (bgm_.pharaohOudBrightEnv < 1e-4f) bgm_.pharaohOudBrightEnv = 0.0f;
        if (bgm_.pharaohOudBendEnv < 1e-4f) bgm_.pharaohOudBendEnv = 0.0f;
    } else if (theme == 12 && bgm_.arpEnv > 0.001f) {
        // VALKYRIE_TRANCE: Rising Stereo Detuned Super-Saw 16th-Note Trance Arpeggio!
        float incAL = (bgm_.arpFreq * 0.9952f) * dt;
        float incAR = (bgm_.arpFreq * 1.0048f) * dt;
        bgm_.valkyrieArpPhaseL = wrap01(bgm_.valkyrieArpPhaseL + incAL);
        bgm_.valkyrieArpPhaseR = wrap01(bgm_.valkyrieArpPhaseR + incAR);
        float brV = bgm_.valkyrieArpBrightEnv;
        float radAL = kTwoPi * bgm_.valkyrieArpPhaseL;
        float radAR = kTwoPi * bgm_.valkyrieArpPhaseR;

        float rawArpL = blepSaw(bgm_.valkyrieArpPhaseL, incAL) * (0.56f + 0.14f * brV) +
                        fastSin(radAL) * 0.28f + fastSin(radAL * 2.0f) * (0.18f * brV);
        float rawArpR = blepSaw(bgm_.valkyrieArpPhaseR, incAR) * (0.56f + 0.14f * brV) +
                        fastSin(radAR) * 0.28f + fastSin(radAR * 2.0f) * (0.18f * brV);
        float arpCut = (targetMode == 1)
            ? (0.16f + 0.44f * brV + 0.12f * (static_cast<float>(bgm_.stepIndex) / 64.0f))
            : (0.18f + 0.42f * brV);
        bgm_.valkyrieArpLpL = flushDenormal(bgm_.valkyrieArpLpL + arpCut * (rawArpL - bgm_.valkyrieArpLpL));
        bgm_.valkyrieArpLpR = flushDenormal(bgm_.valkyrieArpLpR + arpCut * (rawArpR - bgm_.valkyrieArpLpR));

        float vPan = 0.20f + (static_cast<float>(bgm_.valkyrieArpPanStep & 7) / 7.0f) * 0.60f;
        float arpPump = 0.72f + 0.28f * pump;
        float arpGain = bgm_.arpEnv * arpPump * ((targetMode == 1) ? 0.36f : ((targetMode == 0) ? 0.28f : 0.32f));
        arpL = fastTanh(bgm_.valkyrieArpLpL * 1.28f) * (1.0f - vPan) * 1.40f * arpGain;
        arpR = fastTanh(bgm_.valkyrieArpLpR * 1.28f) * vPan * 1.40f * arpGain;

        bgm_.arpEnv *= (targetMode >= 2) ? bgm_.dValkyrieArpFast : bgm_.dValkyrieArp;
        bgm_.valkyrieArpBrightEnv *= bgm_.dValkyrieArpBright;
        if (bgm_.arpEnv < 1e-4f) bgm_.arpEnv = 0.0f;
        if (bgm_.valkyrieArpBrightEnv < 1e-4f) bgm_.valkyrieArpBrightEnv = 0.0f;
    } else if (theme == 11 && bgm_.arpEnv > 0.001f) {
        // DRAGON_PHOENIX: Plucked Resonant Koto / Guzheng Arpeggios!
        // Silk/nylon string integer harmonics (1x..5x) + crisp ivory plectrum transient + soundboard stereo sweep!
        float incK = bgm_.arpFreq * dt;
        bgm_.dragonKotoPhase = wrap01(bgm_.dragonKotoPhase + incK);
        float radK = kTwoPi * bgm_.dragonKotoPhase;
        float kBr = bgm_.dragonKotoBrightEnv;

        float kotoString = fastSin(radK) * 0.50f +
                           fastSin(radK * 2.0f) * (0.24f + 0.14f * kBr) +
                           fastSin(radK * 3.0f) * (0.14f + 0.10f * kBr) +
                           fastSin(radK * 4.0f) * (0.10f * kBr) +
                           fastSin(radK * 5.0f) * (0.06f * kBr) +
                           blepSaw(bgm_.dragonKotoPhase, incK) * (0.20f * kBr);
        float ivoryPluck = 0.0f;
        if (bgm_.dragonKotoPluckEnv > 0.001f) {
            ivoryPluck = fastNoise(bgm_.noiseState) * bgm_.dragonKotoPluckEnv * 0.18f;
            bgm_.dragonKotoPluckEnv *= bgm_.dDragonKotoPluck;
        } else {
            bgm_.dragonKotoPluckEnv = 0.0f;
        }

        float kLp = 0.16f + 0.44f * kBr;
        bgm_.dragonKotoLpL = flushDenormal(bgm_.dragonKotoLpL + kLp * ((kotoString + ivoryPluck) - bgm_.dragonKotoLpL));
        bgm_.dragonKotoLpR = flushDenormal(bgm_.dragonKotoLpR + (kLp * 0.92f) * ((kotoString - ivoryPluck * 0.7f) - bgm_.dragonKotoLpR));

        float kPan = 0.18f + (static_cast<float>(bgm_.dragonKotoPanStep & 7) / 7.0f) * 0.64f;
        float kotoPump = (targetMode >= 2) ? (0.74f + 0.26f * pump) : 1.0f;
        float kotoGain = bgm_.arpEnv * kotoPump * ((targetMode == 0) ? 0.36f : 0.34f);
        arpL = fastTanh(bgm_.dragonKotoLpL * 1.24f) * (1.0f - kPan) * 1.40f * kotoGain;
        arpR = fastTanh(bgm_.dragonKotoLpR * 1.24f) * kPan * 1.40f * kotoGain;

        bgm_.arpEnv *= (targetMode >= 2) ? bgm_.dDragonKotoFast : bgm_.dDragonKoto;
        bgm_.dragonKotoBrightEnv *= bgm_.dDragonKotoBright;
        if (bgm_.arpEnv < 1e-4f) bgm_.arpEnv = 0.0f;
        if (bgm_.dragonKotoBrightEnv < 1e-4f) bgm_.dragonKotoBrightEnv = 0.0f;
    } else if (theme == 10 && bgm_.arpEnv > 0.001f) {
        // RAIJIN_GOD: Shimmering 16th-Note Electric Arpeggio (pure integer FM bell/saw pluck + stereo ping-pong!)
        float incA = bgm_.arpFreq * dt;
        bgm_.raijinArpPhase = wrap01(bgm_.raijinArpPhase + incA);
        float radA = kTwoPi * bgm_.raijinArpPhase;
        float br = bgm_.raijinArpBrightEnv;
        float arpFm = (1.15f * br) * fastSin(radA * 2.0f);
        float rawArp = fastSin(radA + arpFm) * 0.56f +
                       fastSin(radA * 3.0f) * (0.18f * br) +
                       blepSaw(bgm_.raijinArpPhase, incA) * (0.28f * br);
        float arpLp = 0.20f + 0.42f * br;
        bgm_.raijinArpLpL = flushDenormal(bgm_.raijinArpLpL + arpLp * (rawArp - bgm_.raijinArpLpL));
        bgm_.raijinArpLpR = flushDenormal(bgm_.raijinArpLpR + (arpLp * 0.90f) * (rawArp - bgm_.raijinArpLpR));

        float aPan = 0.20f + (static_cast<float>(bgm_.raijinArpPanStep & 7) / 7.0f) * 0.60f;
        float arpPump = 0.72f + 0.28f * pump;
        float arpGain = bgm_.arpEnv * arpPump * ((targetMode == 0) ? 0.30f : 0.34f);
        arpL = fastTanh(bgm_.raijinArpLpL * 1.25f) * (1.0f - aPan) * 1.40f * arpGain;
        arpR = fastTanh(bgm_.raijinArpLpR * 1.25f) * aPan * 1.40f * arpGain;

        bgm_.arpEnv *= (targetMode >= 2) ? bgm_.dRaijinArpFast : bgm_.dRaijinArp;
        bgm_.raijinArpBrightEnv *= bgm_.dRaijinArpBright;
        if (bgm_.arpEnv < 1e-4f) bgm_.arpEnv = 0.0f;
        if (bgm_.raijinArpBrightEnv < 1e-4f) bgm_.raijinArpBrightEnv = 0.0f;
    } else if (theme == 9 && bgm_.arpEnv > 0.001f) {
        // STELLAR_ANGEL: Crystalline Celestial Harp + Uplifting Trance Pluck (pure integer harmonics!)
        float incH = bgm_.arpFreq * dt;
        bgm_.stellarHarpPhase = wrap01(bgm_.stellarHarpPhase + incH);
        float radH = kTwoPi * bgm_.stellarHarpPhase;
        float br = bgm_.stellarHarpBrightEnv;

        float harpBody = fastSin(radH) * 0.58f +
                         fastSin(radH * 2.0f) * (0.22f + 0.16f * br) +
                         fastSin(radH * 3.0f) * (0.14f * br) +
                         fastSin(radH * 4.0f) * (0.08f * br);
        // Add crisp euphoric uplifting trance pluck edge in FEVER & RUSH!
        float trancePluck = (targetMode >= 2) ? (blepSaw(bgm_.stellarHarpPhase, incH) * (0.30f * br)) : 0.0f;
        float rawHarp = harpBody + trancePluck;
        float hLp = 0.18f + 0.46f * br;
        bgm_.stellarHarpLpL = flushDenormal(bgm_.stellarHarpLpL + hLp * (rawHarp - bgm_.stellarHarpLpL));
        bgm_.stellarHarpLpR = flushDenormal(bgm_.stellarHarpLpR + (hLp * 0.92f) * (rawHarp - bgm_.stellarHarpLpR));

        // Sweeping stereo sanctuary cascade across the 8-note harp wave
        float hPan = 0.22f + (static_cast<float>(bgm_.stellarHarpPanStep & 7) / 7.0f) * 0.56f;
        float harpPump = (targetMode >= 2) ? (0.72f + 0.28f * pump) : 1.0f;
        float harpGain = bgm_.arpEnv * harpPump * ((targetMode == 0) ? 0.36f : ((targetMode == 3) ? 0.34f : 0.32f));
        arpL = bgm_.stellarHarpLpL * (1.0f - hPan) * 1.40f * harpGain;
        arpR = bgm_.stellarHarpLpR * hPan * 1.40f * harpGain;

        bgm_.arpEnv *= (targetMode == 0) ? bgm_.dStellarHarp : bgm_.dStellarHarpFast;
        bgm_.stellarHarpBrightEnv *= bgm_.dStellarHarpBright;
        if (bgm_.arpEnv < 1e-4f) bgm_.arpEnv = 0.0f;
        if (bgm_.stellarHarpBrightEnv < 1e-4f) bgm_.stellarHarpBrightEnv = 0.0f;
    } else if (theme == 8 && (bgm_.sengokuShamEnv > 0.001f || bgm_.sengokuBachiEnv > 0.001f)) {
        // Tsugaru Shamisen: sharp bachi plectrum skin-slap transient + twangy saw/triangle sawari resonance + suri bends!
        float fSham = bgm_.sengokuShamFreq * (1.0f + bgm_.sengokuShamBendRatio * bgm_.sengokuShamBendEnv);
        float incSham = fSham * dt;
        bgm_.sengokuShamPhase = wrap01(bgm_.sengokuShamPhase + incSham);
        float sawSham = blepSaw(bgm_.sengokuShamPhase, incSham);
        float triSham = 1.0f - 4.0f * std::fabs(bgm_.sengokuShamPhase - 0.5f);
        float radSham = kTwoPi * bgm_.sengokuShamPhase;
        float stringBody = sawSham * 0.44f + triSham * 0.30f +
                           fastSin(radSham * 2.0f) * 0.16f + fastSin(radSham * 3.0f) * 0.10f;

        float bachiSlap = 0.0f;
        if (bgm_.sengokuBachiEnv > 0.001f) {
            bgm_.sengokuBachiPhase = wrapTwoPi(bgm_.sengokuBachiPhase + kTwoPi * 680.0f * dt);
            bachiSlap = (fastSin(bgm_.sengokuBachiPhase) * 0.40f +
                         fastNoise(bgm_.noiseState) * 0.46f) * bgm_.sengokuBachiEnv * 0.56f;
            bgm_.sengokuBachiEnv *= bgm_.dSengokuBachi;
        } else {
            bgm_.sengokuBachiEnv = 0.0f;
        }

        float shamCutoff = 0.18f + 0.46f * (0.45f * bgm_.sengokuShamEnv + 0.55f * bgm_.sengokuBachiEnv);
        bgm_.sengokuShamLp = flushDenormal(bgm_.sengokuShamLp + shamCutoff * (stringBody - bgm_.sengokuShamLp));
        float shamOut = fastTanh((bgm_.sengokuShamLp + bachiSlap) * 1.44f) * bgm_.sengokuShamEnv *
                        ((targetMode == 0) ? 0.38f : 0.36f);
        float shamPan = (bgm_.stepIndex & 1) ? 0.62f : 0.38f;
        arpL = shamOut * (1.0f - shamPan) * 1.42f;
        arpR = shamOut * shamPan * 1.42f;

        bgm_.sengokuShamEnv *= (targetMode == 3) ? bgm_.dSengokuShamFast : bgm_.dSengokuSham;
        bgm_.sengokuShamBendEnv *= bgm_.dSengokuShamBend;
        if (bgm_.sengokuShamEnv < 1e-4f) bgm_.sengokuShamEnv = 0.0f;
        if (bgm_.sengokuShamBendEnv < 1e-4f) bgm_.sengokuShamBendEnv = 0.0f;
    } else if (bgm_.arpEnv > 0.001f) {
        bgm_.arpPhase = wrapTwoPi(bgm_.arpPhase + kTwoPi * bgm_.arpFreq * dt);
        float a = 0.0f;
        if (theme == 3) {
            a = (fastSin(bgm_.arpPhase) * 0.80f + fastSin(bgm_.arpPhase * 2.0f) * 0.20f) * bgm_.arpEnv * 0.26f;
        } else if (theme == 4) {
            a = fastSin(bgm_.arpPhase + 0.75f * bgm_.arpEnv * fastSin(bgm_.arpPhase * 2.0f)) * bgm_.arpEnv * 0.24f;
        } else if (theme == 5) {
            // Warm vintage parlor vibraphone / electric-piano chord sparkle
            a = (fastSin(bgm_.arpPhase) * 0.76f + fastSin(bgm_.arpPhase * 2.0f) * 0.24f) * bgm_.arpEnv * 0.25f;
        } else {
            a = (fastSin(bgm_.arpPhase) * 0.72f + fastSin(bgm_.arpPhase * 2.0f) * 0.28f) * bgm_.arpEnv * 0.22f;
        }
        float pan = (bgm_.stepIndex & 1) ? 0.68f : 0.32f;
        arpL = a * (1.0f - pan);
        arpR = a * pan;
        bgm_.arpEnv *= (theme == 4) ? bgm_.dArpShort : bgm_.dArpNorm;
    } else {
        bgm_.arpEnv = 0.0f;
    }

    // 7. Tokyo Parlor "ドンガラガッシャン!!" Hyper-Energy Bus Layer (Modes 1..3 across ALL 16 themes!):
    //    - Crashing metallic bronze cymbals on bar downbeats
    //    - Punchy stereo layered handclap / snare-crack on beats 2 & 4 + rising REACH fills
    //    - Thick octave-stacked detuned supersaw brass / euphoric chord wall heavily sidechain-pumped
    //    - Sparkling high-octave arcade lead/arp shimmer cutting crisply through mobile speakers
    float hyperL = 0.0f;
    float hyperR = 0.0f;
    if (targetMode >= 1 && targetMode <= 3) {
        // 7a. Crashing Parlor Cymbal
        if (bgm_.crashEnv > 0.001f) {
            bgm_.crashPhase1 = wrapTwoPi(bgm_.crashPhase1 + kTwoPi * 3240.0f * dt);
            bgm_.crashPhase2 = wrapTwoPi(bgm_.crashPhase2 + kTwoPi * 4680.0f * dt);
            bgm_.crashPhase3 = wrapTwoPi(bgm_.crashPhase3 + kTwoPi * 6120.0f * dt);
            float nCr = fastNoise(bgm_.noiseState);
            bgm_.crashLp = flushDenormal(bgm_.crashLp + 0.30f * (nCr - bgm_.crashLp));
            float airyCrash = bgm_.crashLp * 0.52f + (nCr - bgm_.crashLp) * 0.28f;
            float bronze = fastSin(bgm_.crashPhase1) * 0.24f +
                           fastSin(bgm_.crashPhase2) * 0.18f +
                           fastSin(bgm_.crashPhase3) * 0.12f;
            float crSig = (bronze + airyCrash * 0.48f) * bgm_.crashEnv * ((targetMode == 3) ? 0.26f : 0.22f);
            hyperL += crSig * 1.10f;
            hyperR += crSig * 0.90f;
            bgm_.crashEnv *= bgm_.dCrash;
        } else {
            bgm_.crashEnv = 0.0f;
        }

        // 7b. Layered Stereo Parlor Handclap / Snare-Crack
        if (bgm_.clapEnv > 0.001f) {
            float nCL = fastNoise(bgm_.noiseState);
            float nCR = fastNoise(bgm_.noiseState);
            bgm_.clapLpL = flushDenormal(bgm_.clapLpL + 0.24f * (nCL - bgm_.clapLpL));
            bgm_.clapLpR = flushDenormal(bgm_.clapLpR + 0.24f * (nCR - bgm_.clapLpR));
            float clL = fastTanh(bgm_.clapLpL * 1.65f) * bgm_.clapEnv * 0.26f;
            float clR = fastTanh(bgm_.clapLpR * 1.65f) * bgm_.clapEnv * 0.26f;
            hyperL += clL;
            hyperR += clR;
            bgm_.clapEnv *= bgm_.dClap;
        } else {
            bgm_.clapEnv = 0.0f;
        }

        // 7c. Thick Octave-Stacked Detuned Supersaw Brass / Euphoric Chord Wall (heavy sidechain pump!)
        if (bgm_.wallEnv > 0.001f) {
            float i1L = (bgm_.wallFreq1 * 0.9956f) * dt;
            float i1R = (bgm_.wallFreq1 * 1.0044f) * dt;
            float i2L = (bgm_.wallFreq2 * 0.9958f) * dt;
            float i2R = (bgm_.wallFreq2 * 1.0042f) * dt;
            float i3L = (bgm_.wallFreq3 * 0.9960f) * dt;
            float i3R = (bgm_.wallFreq3 * 1.0040f) * dt;
            bgm_.wallPhase1L = wrap01(bgm_.wallPhase1L + i1L);
            bgm_.wallPhase1R = wrap01(bgm_.wallPhase1R + i1R);
            bgm_.wallPhase2L = wrap01(bgm_.wallPhase2L + i2L);
            bgm_.wallPhase2R = wrap01(bgm_.wallPhase2R + i2R);
            bgm_.wallPhase3L = wrap01(bgm_.wallPhase3L + i3L);
            bgm_.wallPhase3R = wrap01(bgm_.wallPhase3R + i3R);

            float wRawL = blepSaw(bgm_.wallPhase1L, i1L) * 0.38f +
                          blepSaw(bgm_.wallPhase2L, i2L) * 0.34f +
                          blepSaw(bgm_.wallPhase3L, i3L) * 0.28f +
                          fastSin(kTwoPi * bgm_.wallPhase1L) * 0.18f;
            float wRawR = blepSaw(bgm_.wallPhase1R, i1R) * 0.38f +
                          blepSaw(bgm_.wallPhase2R, i2R) * 0.34f +
                          blepSaw(bgm_.wallPhase3R, i3R) * 0.28f +
                          fastSin(kTwoPi * bgm_.wallPhase1R) * 0.18f;
            float wCut = 0.14f + 0.36f * bgm_.wallBrightEnv;
            bgm_.wallLpL = flushDenormal(bgm_.wallLpL + wCut * (wRawL - bgm_.wallLpL));
            bgm_.wallLpR = flushDenormal(bgm_.wallLpR + wCut * (wRawR - bgm_.wallLpR));

            // Deep sidechain duck on kick hits -> huge roaring offbeat chord swell!
            float wallPump = 1.0f - 0.62f * bgm_.sidechainEnv;
            float wallLevel = (targetMode == 3) ? 0.36f : ((targetMode == 2) ? 0.34f : 0.29f);
            // Respect acoustic/cultural genres subtly so every theme's lead stays unmistakably distinct
            if (theme == 3 || theme == 5 || theme == 7 || theme == 8 || theme == 9 || theme == 13 || theme == 17) {
                wallLevel *= 0.84f;
            }
            float wGain = bgm_.wallEnv * wallPump * wallLevel;
            hyperL += fastTanh(bgm_.wallLpL * 1.48f) * wGain;
            hyperR += fastTanh(bgm_.wallLpR * 1.48f) * wGain;

            bgm_.wallEnv *= (targetMode == 1) ? bgm_.dWallStab : bgm_.dWallSustain;
            bgm_.wallBrightEnv *= bgm_.dWallBright;
            if (bgm_.wallEnv < 1e-4f) bgm_.wallEnv = 0.0f;
            if (bgm_.wallBrightEnv < 1e-4f) bgm_.wallBrightEnv = 0.0f;
        } else {
            bgm_.wallEnv = 0.0f;
        }

        // 7d. Sparkling High-Octave Arcade Shimmer (16th-note top sparkle doubling arp/lead)
        if (bgm_.sparkleEnv > 0.001f) {
            float fSp = (bgm_.arpFreq > 120.0f) ? bgm_.arpFreq : ((bgm_.leadFreq > 120.0f) ? bgm_.leadFreq * 2.0f : 1174.66f);
            if (fSp < 620.0f) fSp *= 2.0f;
            if (fSp > 2800.0f) fSp *= 0.5f;
            bgm_.sparklePhaseL = wrapTwoPi(bgm_.sparklePhaseL + kTwoPi * (fSp * 0.997f) * dt);
            bgm_.sparklePhaseR = wrapTwoPi(bgm_.sparklePhaseR + kTwoPi * (fSp * 1.003f) * dt);
            float spL = (fastSin(bgm_.sparklePhaseL) * 0.72f + fastSin(bgm_.sparklePhaseL * 2.0f) * 0.28f);
            float spR = (fastSin(bgm_.sparklePhaseR) * 0.72f + fastSin(bgm_.sparklePhaseR * 2.0f) * 0.28f);
            float spPan = (bgm_.stepIndex & 1) ? 0.68f : 0.32f;
            float spGain = bgm_.sparkleEnv * ((targetMode == 3) ? 0.16f : ((targetMode == 2) ? 0.14f : 0.11f));
            hyperL += spL * (1.0f - spPan) * 1.40f * spGain;
            hyperR += spR * spPan * 1.40f * spGain;
            bgm_.sparkleEnv *= bgm_.dSparkle;
        } else {
            bgm_.sparkleEnv = 0.0f;
        }
    }

    // Warm Tokyo Parlor BGM Bus Punch & silky high-frequency edge smoothing (keeps RMS punchy & clicks=0)
    float preBusL = (kick * 1.20f + bass * 1.20f + bassSide + percL * 0.92f + leadL * 1.26f + padL * 1.18f + arpL * 1.16f + hyperL) * masterBgmGain;
    float preBusR = (kick * 1.20f + bass * 1.20f - bassSide + percR * 0.92f + leadR * 1.26f + padR * 1.18f + arpR * 1.16f + hyperR) * masterBgmGain;
    bgm_.busTameLpL = flushDenormal(bgm_.busTameLpL + 0.29f * (preBusL - bgm_.busTameLpL));
    bgm_.busTameLpR = flushDenormal(bgm_.busTameLpR + 0.29f * (preBusR - bgm_.busTameLpR));
    float busDrive = (targetMode == 3) ? 1.56f : ((targetMode == 2) ? 1.48f : ((targetMode == 1) ? 1.38f : 1.18f));
    float mixL = fastTanh(bgm_.busTameLpL * busDrive) * ((targetMode >= 2) ? 0.90f : 0.86f);
    float mixR = fastTanh(bgm_.busTameLpR * busDrive) * ((targetMode >= 2) ? 0.90f : 0.86f);
    outL += mixL;
    outR += mixR;
}

void AudioEngine::renderAudioFrames(float* out, int32_t numFrames) {
    if (!out || numFrames <= 0) return;
    const bool muted = muted_.load(std::memory_order_acquire);
    const uint32_t currentMuteEpoch = muteEpoch_.load(std::memory_order_acquire);
    const bool epochAdvanced = (currentMuteEpoch != seenMuteEpoch_);
    if (epochAdvanced) {
        seenMuteEpoch_ = currentMuteEpoch;
        // Clear all active one-shot voices immediately even if mute->unmute happened between callbacks!
        for (auto& v : collisionVoices_) v.active = false;
        for (auto& v : scoringVoices_) v.active = false;
        for (auto& v : signatureVoices_) v.active = false;
        kruunSpeedSmoothed_ = 0.0f;
        autoAttackerCombo_ = 0;
        bgm_.gainSmoothed = 0.0f;
        bgm_.duckSmoothed = 1.0f;
        bgm_.resetSequence();
        bgm_.activeMode = -1;
        bgm_.pendingMode = -1;
        dcPrevInL_ = 0.0f;
        dcPrevOutL_ = 0.0f;
        dcPrevInR_ = 0.0f;
        dcPrevOutR_ = 0.0f;
        unmuteRamp_ = 0.0f;
    }
    const bool suppressQueued = muted || epochAdvanced;

    const int32_t activeMachineTheme = std::max(0, std::min(kNumMachineThemes - 1, machineTheme_.load(std::memory_order_relaxed)));

    // 1. Drain Signature FX queue (dedicated 24-voice bank: NEVER stolen by pins or balls!)
    {
        uint32_t r = sigRead_.load(std::memory_order_relaxed);
        uint32_t w = sigWrite_.load(std::memory_order_acquire);
        while (r != w) {
            if (!suppressQueued) {
                const auto& ev = signatureQueue_[r];
                if (ev.pair == MaterialPair::FeverFanfare) {
                    if (activeMachineTheme == 7) {
                        // LUPIN_FUNK: Bank vault-door lock slam (0 ms) + triumphant rising big-band brass
                        // fanfare arpeggio (D5 -> F5 -> A5 -> C6 -> blazing D6/9 big-band chord!)
                        CollisionEvent vaultSlam = ev;
                        vaultSlam.pitchSeed = -1.0f;
                        vaultSlam.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, vaultSlam, 0);

                        const float roots[7] = {587.330f, 698.456f, 880.000f, 1046.502f, 1174.659f, 987.767f, 1318.510f};
                        const float delaysMs[7] = {105.0f, 185.0f, 265.0f, 345.0f, 435.0f, 435.0f, 435.0f};
                        const float pansX[7] = {-0.08f, -0.03f, +0.03f, +0.08f, 0.0f, -0.11f, +0.11f};
                        for (int i = 0; i < 7; ++i) {
                            CollisionEvent note = ev;
                            note.pitchSeed = roots[i];
                            note.x = pansX[i];
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * delaysMs[i] * 0.001f);
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, note, dFrames);
                        }
                    } else if (activeMachineTheme == 8) {
                        // SENGOKU_ZAN: Crossed-katana steel clash + booming Taiko roll (0 ms) +
                        // rapid ascending D-Hirajoshi Tsugaru Shamisen run + soaring Shakuhachi battle victory chord!
                        CollisionEvent katanaTaiko = ev;
                        katanaTaiko.pitchSeed = -1.0f;
                        katanaTaiko.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, katanaTaiko, 0);

                        // 6 rapid ascending D-Hirajoshi Tsugaru Shamisen plucks (negative Hz selects Shamisen voice)
                        const float shamHz[6] = {587.330f, 659.255f, 698.456f, 880.000f, 932.328f, 1174.659f};
                        const float shamDelaysMs[6] = {135.0f, 190.0f, 245.0f, 300.0f, 355.0f, 410.0f};
                        const float shamPansX[6] = {-0.10f, -0.06f, -0.02f, +0.02f, +0.06f, +0.10f};
                        for (int i = 0; i < 6; ++i) {
                            CollisionEvent pluck = ev;
                            pluck.pitchSeed = -shamHz[i];
                            pluck.x = shamPansX[i];
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * shamDelaysMs[i] * 0.001f);
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, pluck, dFrames);
                        }

                        // 4 soaring Breathy Shakuhachi + Wa-Rock D-Hirajoshi battle victory chord voices
                        const float chordHz[4] = {1174.659f, 880.000f, 698.456f, 587.330f};
                        const float chordPansX[4] = {0.0f, -0.09f, +0.09f, 0.0f};
                        int32_t chordDelay = static_cast<int32_t>(sampleRate_ * 0.425f);
                        for (int i = 0; i < 4; ++i) {
                            CollisionEvent fluteNote = ev;
                            fluteNote.pitchSeed = chordHz[i];
                            fluteNote.x = chordPansX[i];
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, fluteNote, chordDelay);
                        }
                    } else if (activeMachineTheme == 9) {
                        // STELLAR_ANGEL: Cathedral tubular bell peal (0 ms) + radiant rising 9-note harp glissando +
                        // majestic 5-voice full-stop E-major Pipe Organ & Angelic Choir Hallelujah fanfare! (15 <= 24 voices)
                        CollisionEvent bellPeal = ev;
                        bellPeal.pitchSeed = -1.0f;
                        bellPeal.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, bellPeal, 0);

                        // 9 radiant rising E-Major9 golden harp glissando strings sweeping L -> R (70..350 ms)
                        for (int i = 0; i < 9; ++i) {
                            CollisionEvent harpNote = ev;
                            harpNote.pitchSeed = -kStellarHarpGliss9Hz[i];
                            harpNote.x = -0.14f + (static_cast<float>(i) / 8.0f) * 0.28f;
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * (0.070f + static_cast<float>(i) * 0.035f));
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, harpNote, dFrames);
                        }

                        // 5 majestic full-stop E-Major Pipe Organ & Angelic Choir Hallelujah chord voices (385 ms)
                        const float hallelujahHz[5] = {164.814f, 246.942f, 329.628f, 415.305f, 493.883f};  // E3, B3, E4, G#4, B4
                        const float hallelujahPansX[5] = {0.0f, -0.10f, +0.10f, -0.05f, +0.05f};
                        int32_t chordDelay = static_cast<int32_t>(sampleRate_ * 0.385f);
                        for (int i = 0; i < 5; ++i) {
                            CollisionEvent organNote = ev;
                            organNote.pitchSeed = hallelujahHz[i];
                            organNote.x = hallelujahPansX[i];
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, organNote, chordDelay);
                        }
                    } else if (activeMachineTheme == 10) {
                        // RAIJIN_GOD: Massive twin-channel rolling thunderclap (1 voice) + rapid 6-note electric
                        // lightning arpeggio (6 voices) + D-minor -> F-major Zeus Brass-Synth Stadium Fanfare (2+4 voices)
                        // = 13 voices total (<= 14 voices, cleanly inside the 24-voice Signature FX pool!)
                        CollisionEvent thunderClap = ev;
                        thunderClap.pitchSeed = -1.0f;
                        thunderClap.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, thunderClap, 0);

                        // 6 rapid electric lightning arpeggio bolts sweeping L -> R (65..315 ms)
                        for (int i = 0; i < 6; ++i) {
                            CollisionEvent bolt = ev;
                            bolt.pitchSeed = -kRaijinLightningArp6Hz[i];
                            bolt.x = -0.14f + (static_cast<float>(i) / 5.0f) * 0.28f;
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * (0.065f + static_cast<float>(i) * 0.050f));
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, bolt, dFrames);
                        }

                        // 2 D-minor dramatic brass-synth pickup voices (315 ms; impactSpeed=1.0f selects short pickup)
                        const float dmPickupHz[2] = {293.665f, 440.000f};  // D4, A4
                        const float dmPickupPan[2] = {-0.08f, +0.08f};
                        int32_t dmDelay = static_cast<int32_t>(sampleRate_ * 0.315f);
                        for (int i = 0; i < 2; ++i) {
                            CollisionEvent dmNote = ev;
                            dmNote.pitchSeed = dmPickupHz[i];
                            dmNote.x = dmPickupPan[i];
                            dmNote.impactSpeed = 1.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, dmNote, dmDelay);
                        }

                        // 4 triumphant F-major Zeus Brass-Synth Stadium Fanfare resolve voices (445 ms)
                        const float zeusFMajHz[4] = {349.228f, 440.000f, 523.251f, 698.456f};  // F4, A4, C5, F5
                        const float zeusFMajPan[4] = {-0.11f, -0.04f, +0.04f, +0.11f};
                        int32_t fMajDelay = static_cast<int32_t>(sampleRate_ * 0.445f);
                        for (int i = 0; i < 4; ++i) {
                            CollisionEvent fNote = ev;
                            fNote.pitchSeed = zeusFMajHz[i];
                            fNote.x = zeusFMajPan[i];
                            fNote.impactSpeed = 3.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, fNote, fMajDelay);
                        }
                    } else if (activeMachineTheme == 11) {
                        // DRAGON_PHOENIX: Massive Imperial Temple Gong + Dragon Roar (1 voice) +
                        // soaring 5-note pentatonic Koto/Erhu sweep (5 voices) +
                        // triumphant E-minor -> G-major Millennium Symphony Fanfare (2+4 voices)
                        // = 12 voices total (strictly inside 24-voice Signature FX bank!)
                        CollisionEvent imperialGong = ev;
                        imperialGong.pitchSeed = -1.0f;
                        imperialGong.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, imperialGong, 0);

                        // 5 soaring E-minor pentatonic Koto/Erhu upward sweep voices (65..265 ms, L -> R)
                        for (int i = 0; i < 5; ++i) {
                            CollisionEvent sweepNote = ev;
                            sweepNote.pitchSeed = -kDragonKotoSweep5Hz[i];
                            sweepNote.x = -0.14f + (static_cast<float>(i) / 4.0f) * 0.28f;
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * (0.065f + static_cast<float>(i) * 0.050f));
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, sweepNote, dFrames);
                        }

                        // 2 dramatic E-minor Imperial Brass-String pickup voices (295 ms; impactSpeed=1.0f selects short pickup)
                        const float emPickupHz[2] = {329.628f, 493.883f};  // E4, B4
                        const float emPickupPan[2] = {-0.08f, +0.08f};
                        int32_t emDelay = static_cast<int32_t>(sampleRate_ * 0.295f);
                        for (int i = 0; i < 2; ++i) {
                            CollisionEvent emNote = ev;
                            emNote.pitchSeed = emPickupHz[i];
                            emNote.x = emPickupPan[i];
                            emNote.impactSpeed = 1.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, emNote, emDelay);
                        }

                        // 4 triumphant G-major Millennium Symphony Fanfare resolve voices (425 ms)
                        const float gMajMillenniumHz[4] = {391.995f, 493.883f, 587.330f, 783.991f};  // G4, B4, D5, G5
                        const float gMajMillenniumPan[4] = {-0.11f, -0.04f, +0.04f, +0.11f};
                        int32_t gMajDelay = static_cast<int32_t>(sampleRate_ * 0.425f);
                        for (int i = 0; i < 4; ++i) {
                            CollisionEvent gNote = ev;
                            gNote.pitchSeed = gMajMillenniumHz[i];
                            gNote.x = gMajMillenniumPan[i];
                            gNote.impactSpeed = 3.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, gNote, gMajDelay);
                        }
                    } else if (activeMachineTheme == 12) {
                        // VALKYRIE_TRANCE: Plasma-wing afterburner ignition preamble (1 voice) +
                        // soaring 5-note laser-trance supersaw pluck sweep (5 voices) +
                        // euphoric F#m -> A-Major symphonic eurobeat-trance supersaw fanfare (2+4 voices)
                        // = 12 voices total (strictly inside 24-voice Signature FX bank!)
                        CollisionEvent thrusterIntro = ev;
                        thrusterIntro.pitchSeed = -1.0f;
                        thrusterIntro.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, thrusterIntro, 0);

                        // 5 soaring laser-trance supersaw pluck sweep voices (60..240 ms, L -> R)
                        for (int i = 0; i < 5; ++i) {
                            CollisionEvent laserNote = ev;
                            laserNote.pitchSeed = -kValkyrieFanfareArp5Hz[i];
                            laserNote.x = -0.14f + (static_cast<float>(i) / 4.0f) * 0.28f;
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * (0.060f + static_cast<float>(i) * 0.045f));
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, laserNote, dFrames);
                        }

                        // 2 dramatic F#m uplifting eurobeat lift voices (275 ms; impactSpeed=1.0f selects short lift)
                        const float fmLiftHz[2] = {369.994f, 554.365f};  // F#4, C#5
                        const float fmLiftPan[2] = {-0.08f, +0.08f};
                        int32_t fmDelay = static_cast<int32_t>(sampleRate_ * 0.275f);
                        for (int i = 0; i < 2; ++i) {
                            CollisionEvent fmNote = ev;
                            fmNote.pitchSeed = fmLiftHz[i];
                            fmNote.x = fmLiftPan[i];
                            fmNote.impactSpeed = 1.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, fmNote, fmDelay);
                        }

                        // 4 radiant A-Major euphoric symphonic eurobeat-trance supersaw resolve voices (400 ms)
                        const float aMajTranceHz[4] = {440.000f, 554.365f, 659.255f, 880.000f};  // A4, C#5, E5, A5
                        const float aMajTrancePan[4] = {-0.11f, -0.04f, +0.04f, +0.11f};
                        int32_t aMajDelay = static_cast<int32_t>(sampleRate_ * 0.400f);
                        for (int i = 0; i < 4; ++i) {
                            CollisionEvent aNote = ev;
                            aNote.pitchSeed = aMajTranceHz[i];
                            aNote.x = aMajTrancePan[i];
                            aNote.impactSpeed = 3.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, aNote, aMajDelay);
                        }
                    } else if (activeMachineTheme == 13) {
                        // PHARAOH_SWING: Massive Egyptian Golden Temple Gong + Darbuka Roll (1 voice) +
                        // soaring 5-note D Hijaz Oud Glissando (5 voices) +
                        // triumphant Eb -> D Hijaz Royal Pharaoh Big-Band Horn Fanfare (2+4 voices)
                        // = 12 voices total (strictly inside 24-voice Signature FX bank!)
                        CollisionEvent gongDarbukaIntro = ev;
                        gongDarbukaIntro.pitchSeed = -1.0f;
                        gongDarbukaIntro.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, gongDarbukaIntro, 0);

                        // 5 soaring exotic D Hijaz double-course Oud glissando voices (60..240 ms, L -> R)
                        for (int i = 0; i < 5; ++i) {
                            CollisionEvent oudNote = ev;
                            oudNote.pitchSeed = -kPharaohOudSweep5Hz[i];
                            oudNote.x = -0.14f + (static_cast<float>(i) / 4.0f) * 0.28f;
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * (0.060f + static_cast<float>(i) * 0.045f));
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, oudNote, dFrames);
                        }

                        // 2 dramatic Eb Major (bII) Hijaz Big-Band Brass pickup voices (280 ms; impactSpeed=1.0f)
                        const float ebPickupHz[2] = {311.127f, 466.164f};  // Eb4, Bb4
                        const float ebPickupPan[2] = {-0.08f, +0.08f};
                        int32_t ebDelay = static_cast<int32_t>(sampleRate_ * 0.280f);
                        for (int i = 0; i < 2; ++i) {
                            CollisionEvent ebNote = ev;
                            ebNote.pitchSeed = ebPickupHz[i];
                            ebNote.x = ebPickupPan[i];
                            ebNote.impactSpeed = 1.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, ebNote, ebDelay);
                        }

                        // 4 blazing D Major / Hijaz Royal Pharaoh Big-Band Horn Fanfare resolve voices (410 ms)
                        const float pharaohDHornHz[4] = {293.665f, 369.994f, 440.000f, 587.330f};  // D4, F#4, A4, D5
                        const float pharaohDHornPan[4] = {-0.11f, -0.04f, +0.04f, +0.11f};
                        int32_t dHornDelay = static_cast<int32_t>(sampleRate_ * 0.410f);
                        for (int i = 0; i < 4; ++i) {
                            CollisionEvent dNote = ev;
                            dNote.pitchSeed = pharaohDHornHz[i];
                            dNote.x = pharaohDHornPan[i];
                            dNote.impactSpeed = 3.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, dNote, dHornDelay);
                        }
                    } else if (activeMachineTheme == 14) {
                        // PRISM_AURORA: Hologram Prism Crystal Ignition (1) + 5-note F#m/A/D/E Prism Bell Sweep (5) +
                        // F#m -> A-Major Euphoric Euro-Dance Fanfare (2+4 = 12 voices total!)
                        CollisionEvent prismIntro = ev;
                        prismIntro.pitchSeed = -1.0f;
                        prismIntro.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, prismIntro, 0);

                        for (int i = 0; i < 5; ++i) {
                            CollisionEvent bellNote = ev;
                            bellNote.pitchSeed = -kPrismFanfareArp5Hz[i];
                            bellNote.x = -0.14f + (static_cast<float>(i) / 4.0f) * 0.28f;
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * (0.060f + static_cast<float>(i) * 0.045f));
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, bellNote, dFrames);
                        }

                        const float fsmPickupHz[2] = {369.994f, 554.365f};
                        const float fsmPickupPan[2] = {-0.08f, +0.08f};
                        int32_t fsmDelay = static_cast<int32_t>(sampleRate_ * 0.275f);
                        for (int i = 0; i < 2; ++i) {
                            CollisionEvent pNote = ev;
                            pNote.pitchSeed = fsmPickupHz[i];
                            pNote.x = fsmPickupPan[i];
                            pNote.impactSpeed = 1.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, pNote, fsmDelay);
                        }

                        const float aMajEuroHz[4] = {440.000f, 554.365f, 659.255f, 880.000f};
                        const float aMajEuroPan[4] = {-0.11f, -0.04f, +0.04f, +0.11f};
                        int32_t aDelay = static_cast<int32_t>(sampleRate_ * 0.400f);
                        for (int i = 0; i < 4; ++i) {
                            CollisionEvent aNote = ev;
                            aNote.pitchSeed = aMajEuroHz[i];
                            aNote.x = aMajEuroPan[i];
                            aNote.impactSpeed = 3.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, aNote, aDelay);
                        }
                    } else if (activeMachineTheme == 15) {
                        // ABYSSAL_TIDE: Deep-Sea Hydro Drop (1) + 5-note C#m/Em Sonar Chime Sweep (5) +
                        // C#m -> E-Major Melodic DnB Fanfare (2+4 = 12 voices total!)
                        CollisionEvent abyssIntro = ev;
                        abyssIntro.pitchSeed = -1.0f;
                        abyssIntro.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, abyssIntro, 0);

                        for (int i = 0; i < 5; ++i) {
                            CollisionEvent sonarNote = ev;
                            sonarNote.pitchSeed = -kAbyssalFanfare5Hz[i];
                            sonarNote.x = -0.14f + (static_cast<float>(i) / 4.0f) * 0.28f;
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * (0.060f + static_cast<float>(i) * 0.046f));
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, sonarNote, dFrames);
                        }

                        const float csmPickupHz[2] = {277.183f, 415.305f};
                        const float csmPickupPan[2] = {-0.08f, +0.08f};
                        int32_t csmDelay = static_cast<int32_t>(sampleRate_ * 0.285f);
                        for (int i = 0; i < 2; ++i) {
                            CollisionEvent pNote = ev;
                            pNote.pitchSeed = csmPickupHz[i];
                            pNote.x = csmPickupPan[i];
                            pNote.impactSpeed = 1.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, pNote, csmDelay);
                        }

                        const float eMajDnbHz[4] = {329.628f, 415.305f, 493.883f, 659.255f};
                        const float eMajDnbPan[4] = {-0.11f, -0.04f, +0.04f, +0.11f};
                        int32_t eDelay = static_cast<int32_t>(sampleRate_ * 0.415f);
                        for (int i = 0; i < 4; ++i) {
                            CollisionEvent eNote = ev;
                            eNote.pitchSeed = eMajDnbHz[i];
                            eNote.x = eMajDnbPan[i];
                            eNote.impactSpeed = 3.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, eNote, eDelay);
                        }
                    } else if (activeMachineTheme == 16) {
                        // SOLAR_HYMN: Festival Taiko + Sun Gong (1) + 5-note F-Lydian Celestial Harp Sweep (5) +
                        // G -> F-Lydian Solar Choir-Brass Stadium Fanfare (2+4 = 12 voices total!)
                        CollisionEvent solarIntro = ev;
                        solarIntro.pitchSeed = -1.0f;
                        solarIntro.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, solarIntro, 0);

                        for (int i = 0; i < 5; ++i) {
                            CollisionEvent harpNote = ev;
                            harpNote.pitchSeed = -kSolarFanfare5Hz[i];
                            harpNote.x = -0.14f + (static_cast<float>(i) / 4.0f) * 0.28f;
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * (0.060f + static_cast<float>(i) * 0.045f));
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, harpNote, dFrames);
                        }

                        const float gPickupHz[2] = {391.995f, 493.883f};  // G4, B4
                        const float gPickupPan[2] = {-0.08f, +0.08f};
                        int32_t gDelay = static_cast<int32_t>(sampleRate_ * 0.280f);
                        for (int i = 0; i < 2; ++i) {
                            CollisionEvent pNote = ev;
                            pNote.pitchSeed = gPickupHz[i];
                            pNote.x = gPickupPan[i];
                            pNote.impactSpeed = 1.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, pNote, gDelay);
                        }

                        const float fLydSolarHz[4] = {349.228f, 440.000f, 523.251f, 698.456f};  // F4, A4, C5, F5
                        const float fLydSolarPan[4] = {-0.11f, -0.04f, +0.04f, +0.11f};
                        int32_t fDelay = static_cast<int32_t>(sampleRate_ * 0.410f);
                        for (int i = 0; i < 4; ++i) {
                            CollisionEvent fNote = ev;
                            fNote.pitchSeed = fLydSolarHz[i];
                            fNote.x = fLydSolarPan[i];
                            fNote.impactSpeed = 3.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, fNote, fDelay);
                        }
                    } else if (activeMachineTheme == 17) {
                        // CYBER_KRUUN: Arcade Kruun Glitch Laser Intro (1) + 5-note G-Dorian Blip Sweep (5) +
                        // F -> G-Major9 Electric Arcade Kruun Funk Fanfare (2+4 = 12 voices total!)
                        CollisionEvent ckIntro = ev;
                        ckIntro.pitchSeed = -1.0f;
                        ckIntro.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, ckIntro, 0);

                        for (int i = 0; i < 5; ++i) {
                            CollisionEvent blipNote = ev;
                            blipNote.pitchSeed = -kCyberKruunFanfare5Hz[i];
                            blipNote.x = -0.14f + (static_cast<float>(i) / 4.0f) * 0.28f;
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * (0.058f + static_cast<float>(i) * 0.044f));
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, blipNote, dFrames);
                        }

                        const float fPickupHz[2] = {349.228f, 523.251f};  // F4, C5
                        const float fPickupPan[2] = {-0.08f, +0.08f};
                        int32_t fDelay = static_cast<int32_t>(sampleRate_ * 0.275f);
                        for (int i = 0; i < 2; ++i) {
                            CollisionEvent pNote = ev;
                            pNote.pitchSeed = fPickupHz[i];
                            pNote.x = fPickupPan[i];
                            pNote.impactSpeed = 1.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, pNote, fDelay);
                        }

                        const float gMajFunkHz[4] = {391.995f, 493.883f, 587.330f, 783.991f};  // G4, B4, D5, G5
                        const float gMajFunkPan[4] = {-0.11f, -0.04f, +0.04f, +0.11f};
                        int32_t gDelay = static_cast<int32_t>(sampleRate_ * 0.400f);
                        for (int i = 0; i < 4; ++i) {
                            CollisionEvent gNote = ev;
                            gNote.pitchSeed = gMajFunkHz[i];
                            gNote.x = gMajFunkPan[i];
                            gNote.impactSpeed = 3.0f;
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, gNote, gDelay);
                        }
                    } else {
                        // Explosive Parlor Jackpot Ignition (0 ms): pneumatic crash + sub-slam +
                        // rapid triple "キュインキュインキュイン!!" siren + noise riser + coin/ball cascade!
                        CollisionEvent ignition = ev;
                        ignition.pitchSeed = -2.0f;
                        ignition.x = 0.0f;
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, ignition, 0);

                        // 4-stage triumphant detuned brass supersaw fanfare (C5 -> E5 -> G5 -> massive C6+E6+G6 chord!)
                        const float roots[6] = {523.251f, 659.255f, 783.991f, 1046.502f, 1318.510f, 1567.982f};
                        const float delaysMs[6] = {80.0f, 175.0f, 270.0f, 365.0f, 365.0f, 365.0f};
                        const float pansX[6] = {0.0f, -0.05f, +0.05f, 0.0f, -0.10f, +0.10f};
                        for (int i = 0; i < 6; ++i) {
                            CollisionEvent note = ev;
                            note.pitchSeed = roots[i];
                            note.x = pansX[i];
                            int32_t dFrames = static_cast<int32_t>(sampleRate_ * delaysMs[i] * 0.001f);
                            spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, note, dFrames);
                        }
                    }
                } else if (ev.pair == MaterialPair::RainbowUpgrade) {
                    // 7-note sparkling arcade arpeggio (C6-E6-G6-B6-C7-E7-G7) sweeping L -> R
                    // PLUS metallic double-chirp "キュイン・キュイン!!" siren shimmer!
                    for (int i = 0; i < 7; ++i) {
                        CollisionEvent arp = ev;
                        arp.pitchSeed = static_cast<float>(i);
                        arp.x = -0.14f + (static_cast<float>(i) / 6.0f) * 0.28f;
                        int32_t dFrames = static_cast<int32_t>(sampleRate_ * (static_cast<float>(i) * 0.046f));
                        spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, arp, dFrames);
                    }
                    CollisionEvent siren = ev;
                    siren.pitchSeed = -1.0f;
                    siren.x = 0.0f;
                    spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, siren, 0);
                } else if (ev.pair == MaterialPair::LeftShootWarning) {
                    // Authentic 2-tone urgent parlor warning chime: 880 Hz (0 ms) -> 660 Hz (+140 ms)
                    CollisionEvent tone1 = ev;
                    tone1.pitchSeed = 0.0f;
                    tone1.x = 0.0f;
                    spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, tone1, 0);

                    CollisionEvent tone2 = ev;
                    tone2.pitchSeed = 1.0f;
                    tone2.x = 0.0f;
                    int32_t dFrames = static_cast<int32_t>(sampleRate_ * 0.140f);
                    spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, tone2, dFrames);
                } else {
                    spawnIntoPool(signatureVoices_.data(), kSignatureVoices, nextSignatureIdx_, ev, 0);
                }
            }
            r = (r + 1u) % kSignatureQueueSize;
        }
        sigRead_.store(r, std::memory_order_release);
    }

    // 2. Drain Scoring/Kinetic priority queue (Solenoid, Heso, Denchu, Through-Gate, Attacker, Kruun, PushMash)
    {
        uint32_t r = scoRead_.load(std::memory_order_relaxed);
        uint32_t w = scoWrite_.load(std::memory_order_acquire);
        int32_t stagger = 0;
        while (r != w) {
            if (!suppressQueued) {
                spawnIntoPool(scoringVoices_.data(), kScoringVoices, nextScoringIdx_, scoringQueue_[r], stagger);
                stagger = std::min(numFrames / 2, stagger + 20);
            }
            r = (r + 1u) % kScoringQueueSize;
        }
        scoRead_.store(r, std::memory_order_release);
    }

    // 3. Drain Collision queue (brass pins, ball-on-ball clacks, glass, rails, windmills) with micro-stagger
    {
        uint32_t r = colRead_.load(std::memory_order_relaxed);
        uint32_t w = colWrite_.load(std::memory_order_acquire);
        int32_t stagger = 0;
        while (r != w) {
            if (!suppressQueued) {
                spawnIntoPool(collisionVoices_.data(), kCollisionVoices, nextCollisionIdx_, collisionQueue_[r], stagger);
                stagger = std::min(std::max(0, numFrames - 1), stagger + 32);
            }
            r = (r + 1u) % kQueueSize;
        }
        colRead_.store(r, std::memory_order_release);
    }

    if (muted) {
        if (!wasMuted_) {
            // Clear all active one-shot SFX voices & queued delayed notes so unmuting never replays zombie fanfares!
            for (auto& v : collisionVoices_) v.active = false;
            for (auto& v : scoringVoices_) v.active = false;
            for (auto& v : signatureVoices_) v.active = false;
            kruunSpeedSmoothed_ = 0.0f;
            autoAttackerCombo_ = 0;
            bgm_.gainSmoothed = 0.0f;
            bgm_.duckSmoothed = 1.0f;
            bgm_.resetSequence();
            bgm_.activeMode = -1;
            dcPrevInL_ = 0.0f;
            dcPrevOutL_ = 0.0f;
            dcPrevInR_ = 0.0f;
            dcPrevOutR_ = 0.0f;
            muteFadeL_ = lastOutL_;
            muteFadeR_ = lastOutR_;
            muteFadeEnv_ = (std::fabs(lastOutL_) > 1e-6f || std::fabs(lastOutR_) > 1e-6f) ? 1.0f : 0.0f;
            unmuteRamp_ = 0.0f;
            wasMuted_ = true;
        }
        if (muteFadeEnv_ > 0.0f) {
            const float fadeStep = 1.0f / std::max(1.0f, sampleRate_ * 0.002f);
            for (int32_t frame = 0; frame < numFrames; ++frame) {
                muteFadeEnv_ = std::max(0.0f, muteFadeEnv_ - fadeStep);
                float l = muteFadeL_ * muteFadeEnv_;
                float r = muteFadeR_ * muteFadeEnv_;
                out[frame * 2 + 0] = l;
                out[frame * 2 + 1] = r;
                lastOutL_ = l;
                lastOutR_ = r;
            }
            if (muteFadeEnv_ <= 0.0f) {
                muteFadeL_ = 0.0f;
                muteFadeR_ = 0.0f;
            }
        } else {
            std::fill(out, out + numFrames * 2, 0.0f);
            lastOutL_ = 0.0f;
            lastOutR_ = 0.0f;
        }
        return;
    }

    if (wasMuted_) {
        wasMuted_ = false;
        muteFadeEnv_ = 0.0f;
        muteFadeL_ = 0.0f;
        muteFadeR_ = 0.0f;
    }

    const float dt = 1.0f / sampleRate_;
    const float targetOrbital = kruunSpeedTarget_.load(std::memory_order_relaxed);
    const int32_t targetBgmMode = bgmMode_.load(std::memory_order_relaxed);
    // Decoupled Jukebox override: bgmTheme_ >= 0 overrides BGM only; machine SFX always reads machineTheme_
    const int32_t bgmThemeOverride = bgmTheme_.load(std::memory_order_relaxed);
    const int32_t effectiveBgmTheme = (bgmThemeOverride >= 0)
        ? std::min(kNumMachineThemes - 1, bgmThemeOverride)
        : activeMachineTheme;
    const bool bgmMuted = bgmMuted_.load(std::memory_order_relaxed);
    const float targetBgmVol = clampf(bgmVolume_.load(std::memory_order_relaxed), 0.0f, 1.5f);
    const float targetSfxVol = clampf(sfxVolume_.load(std::memory_order_relaxed), 0.0f, 1.5f);
    const float volSlewCoeff = clampf(dt / 0.004f, 0.001f, 1.0f);

    // Compact active voice indices once per block (zero heap alloc, skips inactive slots per sample!)
    int activeCol[kCollisionVoices];
    int activeColCount = 0;
    for (int i = 0; i < kCollisionVoices; ++i) {
        if (collisionVoices_[i].active) activeCol[activeColCount++] = i;
    }
    int activeSco[kScoringVoices];
    int activeScoCount = 0;
    for (int i = 0; i < kScoringVoices; ++i) {
        if (scoringVoices_[i].active) activeSco[activeScoCount++] = i;
    }
    int activeSig[kSignatureVoices];
    int activeSigCount = 0;
    bool signatureActive = false;
    for (int i = 0; i < kSignatureVoices; ++i) {
        if (signatureVoices_[i].active) {
            activeSig[activeSigCount++] = i;
            if (signatureVoices_[i].startDelayFrames == 0) {
                signatureActive = true;
            }
        }
    }
    const bool duckBgmForSignature = signatureActive && (targetSfxVol > 0.001f);
    const float unmuteStep = 1.0f / std::max(1.0f, sampleRate_ * 0.003f);

    for (int32_t frame = 0; frame < numFrames; ++frame) {
        ++samplesSinceAttacker_;
        float bgmL = 0.0f;
        float bgmR = 0.0f;
        float sfxL = 0.0f;
        float sfxR = 0.0f;

        // Layer A: Real-time 16-Theme Pachinko BGM Synth (uses effectiveBgmTheme strictly)
        renderBgmSample(targetBgmMode, effectiveBgmTheme, bgmMuted, duckBgmForSignature, dt, bgmL, bgmR);

        // Layer B: Spatialized physical collisions
        for (int i = 0; i < activeColCount; ++i) {
            auto& v = collisionVoices_[activeCol[i]];
            if (v.active) renderVoiceSample(v, dt, sfxL, sfxR);
        }

        // Layer C: Spatialized kinetic & scoring events (Through-Gate, Denchu, Attacker Ladder, Solenoid)
        for (int i = 0; i < activeScoCount; ++i) {
            auto& v = scoringVoices_[activeSco[i]];
            if (v.active) renderVoiceSample(v, dt, sfxL, sfxR);
        }

        // Layer D: Dedicated high-priority Signature FX Bank (Saki-bare, Blackout, Rainbow, Shutter, Fanfare)
        for (int i = 0; i < activeSigCount; ++i) {
            auto& v = signatureVoices_[activeSig[i]];
            if (v.active) renderVoiceSample(v, dt, sfxL, sfxR);
        }

        // Layer E: Continuous physical Kruun saucer orbital rolling resonance ("whirrrr...")
        kruunSpeedSmoothed_ += (targetOrbital - kruunSpeedSmoothed_) * 0.0018f;
        if (kruunSpeedSmoothed_ > 0.02f) {
            float gain = clampf(kruunSpeedSmoothed_ * 0.14f, 0.0f, 0.11f);
            float f1 = 190.0f + kruunSpeedSmoothed_ * 340.0f;
            float f2 = 480.0f + kruunSpeedSmoothed_ * 720.0f;
            kruunRollPhase1_ = wrapTwoPi(kruunRollPhase1_ + kTwoPi * f1 * dt);
            kruunRollPhase2_ = wrapTwoPi(kruunRollPhase2_ + kTwoPi * f2 * dt);
            float tex = 0.65f + 0.35f * fastNoise(kruunNoiseState_);
            float roll = (fastSin(kruunRollPhase1_) * 0.6f + fastSin(kruunRollPhase2_) * 0.4f) * tex * gain;
            sfxL += roll * 0.72f;
            sfxR += roll * 0.72f;
        } else if (kruunSpeedSmoothed_ < 1e-6f) {
            kruunSpeedSmoothed_ = 0.0f;
        }

        // Lock-free independent BGM & SFX volume mixer (click-free 4 ms glide)
        bgmVolSmoothed_ += (targetBgmVol - bgmVolSmoothed_) * volSlewCoeff;
        sfxVolSmoothed_ += (targetSfxVol - sfxVolSmoothed_) * volSlewCoeff;
        if (std::fabs(targetBgmVol - bgmVolSmoothed_) < 1e-5f) bgmVolSmoothed_ = targetBgmVol;
        if (std::fabs(targetSfxVol - sfxVolSmoothed_) < 1e-5f) sfxVolSmoothed_ = targetSfxVol;

        float sumL = sfxL * sfxVolSmoothed_ + bgmL * bgmVolSmoothed_;
        float sumR = sfxR * sfxVolSmoothed_ + bgmR * bgmVolSmoothed_;

        // Master 1-pole stereo DC blocker (zero DC offset, denormal-safe) + warm tanh soft clipper
        float dcL = flushDenormal(sumL - dcPrevInL_ + 0.995f * dcPrevOutL_);
        dcPrevInL_ = sumL;
        dcPrevOutL_ = dcL;

        float dcR = flushDenormal(sumR - dcPrevInR_ + 0.995f * dcPrevOutR_);
        dcPrevInR_ = sumR;
        dcPrevOutR_ = dcR;

        if (unmuteRamp_ < 1.0f) {
            unmuteRamp_ = std::min(1.0f, unmuteRamp_ + unmuteStep);
        }
        float finalL = fastTanh(dcL * 0.94f) * unmuteRamp_;
        float finalR = fastTanh(dcR * 0.94f) * unmuteRamp_;
        out[frame * 2 + 0] = finalL;
        out[frame * 2 + 1] = finalR;
        lastOutL_ = finalL;
        lastOutR_ = finalR;
    }
}

#ifndef VZONE_HOST_AUDIO_TEST
oboe::DataCallbackResult AudioEngine::onAudioReady(
    oboe::AudioStream* /*audioStream*/,
    void* audioData,
    int32_t numFrames
) {
    renderAudioFrames(static_cast<float*>(audioData), numFrames);
    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) {
    if (shuttingDown_.load(std::memory_order_acquire)) {
        running_.store(false, std::memory_order_release);
        return;
    }
    std::lock_guard<std::mutex> lock(streamLifecycleMutex_);
    if (destroyed_ || shuttingDown_.load(std::memory_order_acquire)) {
        running_.store(false, std::memory_order_release);
        return;
    }
    if (stream_ && stream_.get() == stream) {
        running_.store(false, std::memory_order_release);
        stream_.reset();
        if (error == oboe::Result::ErrorDisconnected) {
            openAndStartStreamLocked();
        }
    }
}
#else
void AudioEngine::renderTestFrames(float* interleavedStereoOut, int32_t numFrames) {
    renderAudioFrames(interleavedStereoOut, numFrames);
}

void AudioEngine::onHostErrorAfterCloseForTest() {
    if (shuttingDown_.load(std::memory_order_acquire)) {
        running_.store(false, std::memory_order_release);
        return;
    }
    std::lock_guard<std::mutex> lock(streamLifecycleMutex_);
    if (destroyed_ || shuttingDown_.load(std::memory_order_acquire)) {
        running_.store(false, std::memory_order_release);
        return;
    }
    running_.store(false, std::memory_order_release);
}
#endif

}  // namespace vzone
