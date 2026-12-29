#pragma once

#include <atomic>
#include <array>
#include <cstdint>
#include <memory>
#include <mutex>
#ifndef VZONE_HOST_AUDIO_TEST
#include <oboe/Oboe.h>
#endif
#include "physics_types.hpp"

namespace vzone {

enum class BgmMode : int32_t {
    Idle = 0,
    SpBattle = 1,
    Bonus = 2,
    Rush = 3,
    SilenceFreeze = 4
};

enum class MachineTheme : int32_t {
    Onigakari2 = 0,
    EvaImpact = 1,
    GaroGold = 2,
    OceanParadise = 3,
    NeonCyber = 4,
    HanemonoClassic = 5,
    HaouFist = 6,
    LupinFunk = 7,
    SengokuZan = 8,
    StellarAngel = 9,
    RaijinGod = 10,
    DragonPhoenix = 11,
    ValkyrieTrance = 12,
    PharaohSwing = 13,
    PrismEuro = 14,
    AbyssalWave = 15,
    SolarHymn = 16,
    CyberKruun = 17,
    CosmicLeviathan = 18,
    MidnightCasino = 19,
    ChronosOverdrive = 20,
    GoldTowerDestiny = 21,
    TelemetryProtocol = 22
};

constexpr int32_t kMachineThemeChronosOverdrive = 20;
constexpr int32_t kMachineThemeGoldTowerDestiny = 21;
constexpr int32_t kMachineThemeTelemetryProtocol = 22;
constexpr int32_t kMachineThemeCount = 23;

enum class SignatureFx : uint8_t {
    LeftShootWarning = 26
};

// Low-latency procedural pachinko sound & real-time 22-theme BGM synthesizer:
// - 3-tier lock-free voice banks (zero dynamic allocations on audio thread):
//   * 28 collision voices (spatialized brass pins, steel clacks, glass taps, rails, windmills)
//   * 14 scoring/kinetic voices (solenoid, Heso, Denchu, Through-Gate zip, Attacker combo ladder,
//     Kruun chimes, Reach ticks, Push mash charge ticks, Nail Lab hammer taps, CR sand bill intake,
//     IC card slot latch/RFID chimes, upper tray steel-ball dispense shower, parlor staff call chime,
//     4-tier StepUpChime arpeggios, electromagnetic pinball BumperKick thwack + bell ring)
//   * 24 dedicated Signature FX voices (NEVER stolen by pins/balls: theme-specific Saki-bare
//     alerts, Blackout "プチュン…", Rainbow Upgrade "キュインキュイン!!", Reserve Upgrade "キラーン!!",
//     ZenkaitenFanfare 2.6s symphonic freeze fanfare, Shutter Slam "ガシャッ!!", Fanfare across all
//     22 original VZone themes including ChronosOverdrive Clockwork Trance-Orchestra &
//     GoldTowerDestiny Parlor Symphony, Gimmick Crash, Glass Shatter, Push Slam, V-Zone)
// - Real-time lock-free step-sequenced 22-theme BGM synth (IDLE / SP_BATTLE / BONUS / RUSH /
//   3ms SILENCE_FREEZE), toggleable procedural Tokyo Parlor Hall Ambience layer, decoupled
//   machineTheme (SFX) vs bgmTheme (Jukebox override), independent BGM/SFX volume mixers,
//   click-free theme crossfade, automatic FX ducking, clean zombie-free master mute, DC blocking,
//   denormal protection, and soft clipping.
class AudioEngine : public std::enable_shared_from_this<AudioEngine>
#ifndef VZONE_HOST_AUDIO_TEST
                    , public oboe::AudioStreamDataCallback
                    , public oboe::AudioStreamErrorCallback
#endif
{
public:
    // Codex P0-1: Shared-ownership Oboe callback proxy holding weak_ptr<AudioEngine> so detached
    // Oboe disconnect callbacks NEVER touch freed AudioEngine memory after nativeDestroy()!
#ifndef VZONE_HOST_AUDIO_TEST
    class CallbackProxy final : public oboe::AudioStreamDataCallback,
                                public oboe::AudioStreamErrorCallback {
    public:
        CallbackProxy(std::weak_ptr<AudioEngine> weak, AudioEngine* /*unused*/)
            : weak_(std::move(weak)) {}

        oboe::DataCallbackResult onAudioReady(
            oboe::AudioStream* audioStream,
            void* audioData,
            int32_t numFrames
        ) override {
            // Lock-free atomic weak_ptr promotion guarantees production/test parity & zero UAF!
            if (auto eng = weak_.lock()) {
                return eng->onAudioReady(audioStream, audioData, numFrames);
            }
            return oboe::DataCallbackResult::Stop;
        }

        void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override {
            if (auto eng = weak_.lock()) {
                eng->onErrorAfterClose(stream, error);
            }
        }

    private:
        std::weak_ptr<AudioEngine> weak_;
    };
#else
    class CallbackProxy final {
    public:
        CallbackProxy(std::weak_ptr<AudioEngine> weak, AudioEngine* raw)
            : weak_(std::move(weak)), raw_(raw) {}

        bool isEngineAlive() const { return !weak_.expired(); }

        // Host-test mirror of Oboe onErrorAfterClose: locks weak_ptr first and never touches
        // freed memory once std::shared_ptr<AudioEngine> has been reset!
        bool notifyErrorAfterClose() {
            if (auto eng = weak_.lock()) {
                if (eng.get() == raw_) {
                    eng->onHostErrorAfterCloseForTest();
                }
                return true;
            }
            return false;
        }

        bool renderIfAlive(float* interleavedStereoOut, int32_t numFrames) {
            if (auto eng = weak_.lock()) {
                if (eng.get() == raw_) {
                    eng->renderTestFrames(interleavedStereoOut, numFrames);
                }
                return true;
            }
            return false;
        }

    private:
        std::weak_ptr<AudioEngine> weak_;
        AudioEngine* raw_;
    };
#endif

    AudioEngine();
#ifndef VZONE_HOST_AUDIO_TEST
    ~AudioEngine() override;
#else
    ~AudioEngine();
#endif

    bool start();
    void stop();
    void setMuted(bool muted);
    bool isMuted() const { return muted_.load(std::memory_order_relaxed); }

    void setBgmMode(int32_t mode);
    int32_t bgmMode() const { return bgmMode_.load(std::memory_order_relaxed); }
    void setBgmMuted(bool muted);
    bool isBgmMuted() const { return bgmMuted_.load(std::memory_order_relaxed); }
    void setMachineTheme(int32_t themeIndex);
    int32_t machineTheme() const { return machineTheme_.load(std::memory_order_relaxed); }
    // -1 = follow machineTheme_, 0..21 = explicit Jukebox BGM override (never alters machine SFX)
    void setBgmTheme(int32_t themeIndex);
    int32_t bgmTheme() const { return bgmTheme_.load(std::memory_order_relaxed); }
    // Independent lock-free volume mixers clamped to [0.0, 1.5]
    void setBgmVolume(float volume);
    float bgmVolume() const { return bgmVolume_.load(std::memory_order_relaxed); }
    void setSfxVolume(float volume);
    float sfxVolume() const { return sfxVolume_.load(std::memory_order_relaxed); }
    // Toggleable procedural real-parlor hall ambience layer (lock-free, click-free ramp)
    void setParlorAmbienceEnabled(bool enabled);
    bool isParlorAmbienceEnabled() const { return parlorAmbienceEnabled_.load(std::memory_order_relaxed); }

    void enqueueEvent(const CollisionEvent& ev);
    void triggerLeftShootWarning();
    void triggerStepUpChime(float levelNorm);
    void triggerBumperKick(float boardX = 0.0f, float impactSpeed = 2.5f);
    void setKruunOrbitalSpeed(float speedMetersPerSec);

#ifndef VZONE_HOST_AUDIO_TEST
    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames
    ) override;

    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;
#else
    // Host-testable entry point running the exact same DSP pipeline as Oboe onAudioReady()
    void renderTestFrames(float* interleavedStereoOut, int32_t numFrames);
    std::shared_ptr<CallbackProxy> createCallbackProxyForTest() {
        return std::make_shared<CallbackProxy>(weak_from_this(), this);
    }
    void onHostErrorAfterCloseForTest();
#endif

private:
    static constexpr int kCollisionVoices = 28;
    static constexpr int kScoringVoices = 14;
    static constexpr int kSignatureVoices = 24;
    static constexpr int kDecayFastLutSize = 513;  // 0..512 ms (1 ms resolution)
    static constexpr int kDecaySlowLutSize = 351;  // 500..4000 ms (10 ms resolution)

    static constexpr int kQueueSize = 128;
    static constexpr int kScoringQueueSize = 64;
    static constexpr int kSignatureQueueSize = 32;

    struct Voice {
        bool active = false;
        MaterialPair pair = MaterialPair::SteelBrassPin;
        int32_t theme = 0;
        float phase1 = 0.0f;
        float phase2 = 0.0f;
        float phase3 = 0.0f;
        float phase4 = 0.0f;
        float inc1 = 0.0f;
        float inc2 = 0.0f;
        float inc3 = 0.0f;
        float inc4 = 0.0f;
        float amp = 0.0f;
        float decay1 = 0.998f;
        float decay2 = 0.996f;
        float decay3 = 0.994f;
        float decay4 = 0.995f;
        float env1 = 0.0f;
        float env2 = 0.0f;
        float env3 = 0.0f;
        float env4 = 0.0f;
        float panL = 0.707f;
        float panR = 0.707f;
        float stereoSpread = 0.0f;
        float sweepRate = 0.0f;
        float param = 0.0f;
        float elapsed = 0.0f;
        float duration = 0.1f;
        int32_t startDelayFrames = 0;
        uint32_t noiseState = 1u;
        float lpState = 0.0f;
        float pitchEnv1 = 1.0f;
        float pitchEnv2 = 1.0f;
        int32_t subStage = 0;
    };

    struct BgmSynth {
        int32_t activeMode = 0;
        int32_t pendingMode = -1;
        int32_t activeTheme = 0;
        int32_t pendingTheme = -1;
        int32_t stepIndex = 0;
        float stepSamplePos = 0.0f;
        float gainSmoothed = 0.0f;
        float duckSmoothed = 1.0f;
        float lfoPhase = 0.0f;

        // Kick drum
        float kickPhase = 0.0f;
        float kickEnv = 0.0f;
        float kickPitchEnv = 0.0f;
        float sidechainEnv = 0.0f;

        // Snare / Clap & Hi-hat
        float hatEnv = 0.0f;
        float hatDecay = 0.995f;
        float snareEnv = 0.0f;
        float snareDecay = 0.999f;
        float hatLp = 0.0f;
        float snareLp = 0.0f;
        uint32_t noiseState = 0x9E3779B9u;

        // Bass synth (PolyBLEP saw / warm sine + 1-pole resonant-style LP filter)
        float bassPhase = 0.0f;
        float bassSubPhase = 0.0f;
        float bassFreq = 55.0f;
        float bassEnv = 0.0f;
        float bassFilterEnv = 0.0f;
        float bassLp = 0.0f;

        // Stereo detuned supersaw / brass-fifth / choir / marimba / cyber Lead
        float leadPhaseL = 0.0f;
        float leadPhaseR = 0.0f;
        float leadPhaseSub = 0.0f;
        float leadPhaseFifth = 0.0f;
        float leadFreq = 440.0f;
        float leadEnv = 0.0f;
        float leadAttackEnv = 0.0f;
        float leadLpL = 0.0f;
        float leadLpR = 0.0f;

        // Pad / Tension String / Choir / Sparkling Arpeggio
        float padPhase1 = 0.0f;
        float padPhase2 = 0.0f;
        float padPhase3 = 0.0f;
        float padFreq1 = 293.66f;
        float padFreq2 = 349.23f;
        float padFreq3 = 440.0f;
        float padEnv = 0.0f;
        float padLpL = 0.0f;
        float padLpR = 0.0f;

        float arpPhase = 0.0f;
        float arpFreq = 880.0f;
        float arpEnv = 0.0f;

        // Idle parlor crystal shimmer & lively lounge groove (Themes 0..5)
        float idlePhase1 = 0.0f;
        float idlePhase2 = 0.0f;
        float idlePhase3 = 0.0f;
        float idleChimePhase = 0.0f;
        float idleChimeEnv = 0.0f;
        float idleChimeFreq = 1174.66f;
        float idleTimer = 0.0f;
        int32_t idleNoteIdx = 0;
        float idleGroovePos = 0.0f;
        int32_t idleGrooveStep = 0;
        float idleKickPhase = 0.0f;
        float idleKickEnv = 0.0f;
        float idleKickPitch = 0.0f;
        float idleHatEnv = 0.0f;
        float idleHatLp = 0.0f;
        float idleBassPhase = 0.0f;
        float idleBassEnv = 0.0f;
        float idleBassLp = 0.0f;

        // Tokyo Parlor Hyper-Energy BGM layers (crash cymbal, layered clap, sidechain-pumped supersaw brass/chord wall, arcade sparkle)
        float crashEnv = 0.0f;
        float crashPhase1 = 0.0f;
        float crashPhase2 = 0.0f;
        float crashPhase3 = 0.0f;
        float crashLp = 0.0f;
        float clapEnv = 0.0f;
        float clapLpL = 0.0f;
        float clapLpR = 0.0f;
        float wallFreq1 = 293.665f;
        float wallFreq2 = 369.994f;
        float wallFreq3 = 440.000f;
        float wallPhase1L = 0.0f;
        float wallPhase1R = 0.0f;
        float wallPhase2L = 0.0f;
        float wallPhase2R = 0.0f;
        float wallPhase3L = 0.0f;
        float wallPhase3R = 0.0f;
        float wallEnv = 0.0f;
        float wallBrightEnv = 0.0f;
        float wallLpL = 0.0f;
        float wallLpR = 0.0f;
        float sparklePhaseL = 0.0f;
        float sparklePhaseR = 0.0f;
        float sparkleEnv = 0.0f;
        float busTameLpL = 0.0f;
        float busTameLpR = 0.0f;

        // Theme 6 (HAOU_FIST) arena power-chord, lead vibrato & half-time idle stomp state
        float bassFifthPhase = 0.0f;
        float bassOctPhase = 0.0f;
        float rockVibPhase = 0.0f;
        float rockIdlePos = 0.0f;
        int32_t rockIdleStep = 0;
        float rockIdleKickEnv = 0.0f;
        float rockIdleKickPitch = 0.0f;
        float rockIdleKickPhase = 0.0f;
        float rockIdleSnareEnv = 0.0f;
        float rockIdleSnareLp = 0.0f;
        float rockIdleChordEnv = 0.0f;
        bool bassAccent = false;

        // Theme 7 (LUPIN_FUNK) acid-jazz slap bass, brass horn formant SVF, Rhodes & funk kit state
        float funkSnareTonePhase = 0.0f;
        float funkSnareToneEnv = 0.0f;
        float funkRideEnv = 0.0f;
        float funkRidePhase1 = 0.0f;
        float funkRidePhase2 = 0.0f;
        float hornHarmonyFreq = 440.0f;
        bool hornStabShort = false;
        float hornSvfLpL = 0.0f;
        float hornSvfBpL = 0.0f;
        float hornSvfLpR = 0.0f;
        float hornSvfBpR = 0.0f;
        float rhodesTineEnv = 0.0f;
        float rhodesTremPhase = 0.0f;

        // Theme 8 (SENGOKU_ZAN) Tsugaru Shamisen, O-Daiko/Shime-Daiko/Rim & Breathy Shakuhachi state
        float sengokuTaikoHitEnv = 0.0f;
        float sengokuTaikoHitLp = 0.0f;
        float sengokuShimePhase = 0.0f;
        float sengokuShimeEnv = 0.0f;
        float sengokuShimePitchEnv = 0.0f;
        float sengokuRimPhase1 = 0.0f;
        float sengokuRimPhase2 = 0.0f;
        float sengokuRimEnv = 0.0f;
        bool sengokuRimFlip = false;
        float sengokuShamPhase = 0.0f;
        float sengokuShamFreq = 293.665f;
        float sengokuShamEnv = 0.0f;
        float sengokuShamBendEnv = 0.0f;
        float sengokuShamBendRatio = 0.0f;
        float sengokuBachiEnv = 0.0f;
        float sengokuBachiPhase = 0.0f;
        float sengokuShamLp = 0.0f;
        float sengokuBreathLpL = 0.0f;
        float sengokuBreathLpR = 0.0f;
        float sengokuFluteVibPhase = 0.0f;

        // Theme 9 (STELLAR_ANGEL) Cathedral Pipe Organ (16'+8'+4'+2'), Angelic Choir SVF & Crystalline Harp state
        float stellarChiffEnv = 0.0f;
        float stellarChoirVibPhase = 0.0f;
        float stellarChoirF1LpL = 0.0f;
        float stellarChoirF1BpL = 0.0f;
        float stellarChoirF1LpR = 0.0f;
        float stellarChoirF1BpR = 0.0f;
        float stellarChoirF2LpL = 0.0f;
        float stellarChoirF2BpL = 0.0f;
        float stellarChoirF2LpR = 0.0f;
        float stellarChoirF2BpR = 0.0f;
        float stellarHarpPhase = 0.0f;
        float stellarHarpBrightEnv = 0.0f;
        float stellarHarpLpL = 0.0f;
        float stellarHarpLpR = 0.0f;
        int32_t stellarHarpPanStep = 0;

        // Theme 10 (RAIJIN_GOD) Thunderbolt Electro-Taiko / Hyper-EDM state:
        // High-Voltage Saw-FM Tesla Lead, Deep Sub-Drop Reese/808 Bass, 16th Electric Arp & Thunder-Crack Snare
        float raijinReesePhaseR = 0.0f;
        float raijinSubDropEnv = 0.0f;
        float raijinFmCarPhase = 0.0f;
        float raijinFmModPhase = 0.0f;
        float raijinFmEnv = 0.0f;
        float raijinSnareBodyPhase = 0.0f;
        float raijinSnareBodyEnv = 0.0f;
        float raijinSnareBodyPitch = 0.0f;
        float raijinCrackLpL = 0.0f;
        float raijinCrackLpR = 0.0f;
        float raijinArpPhase = 0.0f;
        float raijinArpBrightEnv = 0.0f;
        float raijinArpLpL = 0.0f;
        float raijinArpLpR = 0.0f;
        int32_t raijinArpPanStep = 0;

        // Theme 11 (DRAGON_PHOENIX) Imperial Dragon & Phoenix Symphonic-Metal state:
        // Expressive Vibrato Erhu/String Lead, Plucked Resonant Koto/Guzheng Arpeggios,
        // Majestic Imperial Brass Chord Pads, and Thundering Double-Kick & Imperial Taiko Percussion
        float dragonTaikoHitEnv = 0.0f;
        float dragonTaikoHitLp = 0.0f;
        float dragonSnareBodyPhase = 0.0f;
        float dragonSnareBodyEnv = 0.0f;
        float dragonSnareBodyPitch = 0.0f;
        float dragonGongPhase1 = 0.0f;
        float dragonGongPhase2 = 0.0f;
        float dragonGongEnv = 0.0f;
        float dragonErhuVibPhase = 0.0f;
        float dragonErhuScoopEnv = 0.0f;
        float dragonErhuScoopDir = -1.0f;
        float dragonErhuBowLp = 0.0f;
        float dragonErhuSvfLpL = 0.0f;
        float dragonErhuSvfBpL = 0.0f;
        float dragonErhuSvfLpR = 0.0f;
        float dragonErhuSvfBpR = 0.0f;
        float dragonKotoPhase = 0.0f;
        float dragonKotoBrightEnv = 0.0f;
        float dragonKotoPluckEnv = 0.0f;
        float dragonKotoLpL = 0.0f;
        float dragonKotoLpR = 0.0f;
        int32_t dragonKotoPanStep = 0;
        float dragonBrassAttackEnv = 0.0f;

        // Theme 12 (VALKYRIE_TRANCE) 168-190 BPM Euphoric Symphonic Eurobeat / Cyber-Trance state:
        // Lush 3-Oscillator Detuned Supersaw Trance Lead (independent phases), Driving Offbeat
        // Octave Trance Bass, Crisp 16th High-Passed Metallic Hi-Hat & Trance Snare/Clap,
        // Bright Euphoric Minor-to-Major Uplifting Chord Stabs & Rising Stereo Supersaw Arp
        float valkyrieLeadPhaseC = 0.0f;
        float valkyrieVibPhase = 0.0f;
        float valkyrieLeadBrightEnv = 0.0f;
        float valkyrieBassPhase2 = 0.0f;
        float valkyrieHatPhase1 = 0.0f;
        float valkyrieHatPhase2 = 0.0f;
        float valkyrieHatHpLp = 0.0f;
        float valkyrieSnareBodyPhase = 0.0f;
        float valkyrieSnareBodyEnv = 0.0f;
        float valkyrieSnareBodyPitch = 0.0f;
        float valkyrieClapLpL = 0.0f;
        float valkyrieClapLpR = 0.0f;
        float valkyrieStabPhase1R = 0.0f;
        float valkyrieStabPhase2R = 0.0f;
        float valkyrieStabPhase3R = 0.0f;
        float valkyrieStabBrightEnv = 0.0f;
        float valkyrieArpPhaseL = 0.0f;
        float valkyrieArpPhaseR = 0.0f;
        float valkyrieArpBrightEnv = 0.0f;
        float valkyrieArpLpL = 0.0f;
        float valkyrieArpLpR = 0.0f;
        int32_t valkyrieArpPanStep = 0;

        // Theme 13 (PHARAOH_SWING) 132-172 BPM Exotic Egyptian Hijaz Big-Band Swing & Oud Jazz state:
        // Darbuka (Doum/Tek), Jazz Snare & Rimshot, Crisp 3-Mode Swing Ride Cymbal,
        // Muted/Open Big-Band Brass Horn Section SVF, Warm Muted Brass Chord SVF, and Double-Course Oud!
        float pharaohDarbukaPhase = 0.0f;
        float pharaohDarbukaEnv = 0.0f;
        float pharaohDarbukaPitchEnv = 0.0f;
        bool pharaohDarbukaIsTek = false;
        bool pharaohDarbukaFlip = false;
        float pharaohSnareTonePhase = 0.0f;
        float pharaohSnareToneEnv = 0.0f;
        float pharaohRimPhase1 = 0.0f;
        float pharaohRimPhase2 = 0.0f;
        float pharaohRimEnv = 0.0f;
        float pharaohRideEnv = 0.0f;
        float pharaohRideDecay = 0.9985f;
        float pharaohRidePhase1 = 0.0f;
        float pharaohRidePhase2 = 0.0f;
        float pharaohRidePhase3 = 0.0f;
        float pharaohHornHarmFreq = 440.0f;
        bool pharaohHornMuted = false;
        bool pharaohHornStabShort = false;
        float pharaohHornVibPhase = 0.0f;
        float pharaohHornSvfLpL = 0.0f;
        float pharaohHornSvfBpL = 0.0f;
        float pharaohHornSvfLpR = 0.0f;
        float pharaohHornSvfBpR = 0.0f;
        float pharaohChordBrightEnv = 0.0f;
        float pharaohChordSvfLpL = 0.0f;
        float pharaohChordSvfBpL = 0.0f;
        float pharaohChordSvfLpR = 0.0f;
        float pharaohChordSvfBpR = 0.0f;
        float pharaohOudPhase1 = 0.0f;
        float pharaohOudPhase2 = 0.0f;
        float pharaohOudBrightEnv = 0.0f;
        float pharaohOudPluckEnv = 0.0f;
        float pharaohOudBendEnv = 0.0f;
        float pharaohOudBendRatio = 0.0f;
        float pharaohOudLpL = 0.0f;
        float pharaohOudLpR = 0.0f;
        int32_t pharaohOudPanStep = 0;

        // Theme 14 (PRISM_AURORA) 140-180 BPM Hologram Prism Euro-Dance / Synth-Pop state:
        // Uplifting F#m/A/D/E euphoric stabs, octave driving bass, sparkling 16th FM prism bell arps,
        // crisp Euro-Dance clap/snare body & wide stereo 3-oscillator Euro-Dance lead
        float prismLeadPhaseC = 0.0f;
        float prismVibPhase = 0.0f;
        float prismLeadBrightEnv = 0.0f;
        float prismBassOctPhase = 0.0f;
        float prismSnareBodyPhase = 0.0f;
        float prismSnareBodyEnv = 0.0f;
        float prismSnareBodyPitch = 0.0f;
        float prismClapLpL = 0.0f;
        float prismClapLpR = 0.0f;
        float prismStabPhase1R = 0.0f;
        float prismStabPhase2R = 0.0f;
        float prismStabPhase3R = 0.0f;
        float prismStabBrightEnv = 0.0f;
        float prismBellPhase = 0.0f;
        float prismBellBrightEnv = 0.0f;
        float prismBellLpL = 0.0f;
        float prismBellLpR = 0.0f;
        int32_t prismBellPanStep = 0;

        // Theme 15 (ABYSSAL_TIDE) 134-172 BPM Deep-Sea Melodic DnB / Synth-Rock state:
        // C#m/Em rolling sub-reese bassline, syncopated breakbeat kick-snare drive,
        // bioluminescent sonar bell lead/arp, and soaring stereo string-synth pads
        float abyssalReesePhaseR = 0.0f;
        float abyssalSubDropEnv = 0.0f;
        float abyssalLeadPhaseC = 0.0f;
        float abyssalLeadVibPhase = 0.0f;
        float abyssalLeadBrightEnv = 0.0f;
        float abyssalSnareBodyPhase = 0.0f;
        float abyssalSnareBodyEnv = 0.0f;
        float abyssalSnareBodyPitch = 0.0f;
        float abyssalBreakLpL = 0.0f;
        float abyssalBreakLpR = 0.0f;
        float abyssalPadPhase1R = 0.0f;
        float abyssalPadPhase2R = 0.0f;
        float abyssalPadPhase3R = 0.0f;
        float abyssalPadBrightEnv = 0.0f;
        float abyssalSonarPhase = 0.0f;
        float abyssalSonarBrightEnv = 0.0f;
        float abyssalSonarLpL = 0.0f;
        float abyssalSonarLpR = 0.0f;
        int32_t abyssalSonarPanStep = 0;

        // Theme 16 (SOLAR_HYMN) 142-182 BPM Radiant Symphonic Solar-Trance / Taiko-Choir Brass state:
        // Majestic F-Lydian golden brass SVF lead, pounding festival taiko sub-kicks,
        // wide solar choir-brass chord pads & shimmering 16th celestial harp arpeggios
        float solarTaikoHitEnv = 0.0f;
        float solarTaikoHitLp = 0.0f;
        float solarSnareBodyPhase = 0.0f;
        float solarSnareBodyEnv = 0.0f;
        float solarSnareBodyPitch = 0.0f;
        float solarClapLpL = 0.0f;
        float solarClapLpR = 0.0f;
        float solarBassOctPhase = 0.0f;
        float solarLeadPhaseC = 0.0f;
        float solarLeadVibPhase = 0.0f;
        float solarLeadBrightEnv = 0.0f;
        float solarBrassSvfLpL = 0.0f;
        float solarBrassSvfBpL = 0.0f;
        float solarBrassSvfLpR = 0.0f;
        float solarBrassSvfBpR = 0.0f;
        float solarChoirPhase1R = 0.0f;
        float solarChoirPhase2R = 0.0f;
        float solarChoirPhase3R = 0.0f;
        float solarChoirBrightEnv = 0.0f;
        float solarHarpPhase = 0.0f;
        float solarHarpBrightEnv = 0.0f;
        float solarHarpLpL = 0.0f;
        float solarHarpLpR = 0.0f;
        int32_t solarHarpPanStep = 0;

        // Theme 17 (CYBER_KRUUN) 132-168 BPM Futuristic Neon Glitch-Funk Synthwave state:
        // Bouncy slap-synth bassline, vocoder-like resonant filter stabs, crisp breakbeat hats,
        // and electric arcade Kruun glitch-funk lead & blip arpeggios
        float cyberKruunSnareBodyPhase = 0.0f;
        float cyberKruunSnareBodyEnv = 0.0f;
        float cyberKruunSnareBodyPitch = 0.0f;
        float cyberKruunHatPhase1 = 0.0f;
        float cyberKruunHatPhase2 = 0.0f;
        float cyberKruunBreakLpL = 0.0f;
        float cyberKruunBreakLpR = 0.0f;
        float cyberKruunBassOctPhase = 0.0f;
        float cyberKruunBassSlapEnv = 0.0f;
        float cyberKruunLeadPhaseC = 0.0f;
        float cyberKruunLeadVibPhase = 0.0f;
        float cyberKruunLeadBrightEnv = 0.0f;
        float cyberKruunVocPhase1R = 0.0f;
        float cyberKruunVocPhase2R = 0.0f;
        float cyberKruunVocPhase3R = 0.0f;
        float cyberKruunVocBrightEnv = 0.0f;
        float cyberKruunVocSvfLpL = 0.0f;
        float cyberKruunVocSvfBpL = 0.0f;
        float cyberKruunVocSvfLpR = 0.0f;
        float cyberKruunVocSvfBpR = 0.0f;
        int32_t cyberKruunVocFormantStep = 0;
        float cyberKruunBlipPhase = 0.0f;
        float cyberKruunBlipBrightEnv = 0.0f;
        float cyberKruunBlipLpL = 0.0f;
        float cyberKruunBlipLpR = 0.0f;
        int32_t cyberKruunBlipPanStep = 0;

        // Theme 18 (COSMIC_LEVIATHAN) 146-180 BPM Epic Cosmic Space-Trance Orchestral Symphony state:
        // Deep orchestral timpani/space-trance kick, soaring wide Lydian-minor crystal arpeggios,
        // lush stereo brass-pad chords, and cosmic horn-supersaw symphony lead
        float cosmicTimpaniHitEnv = 0.0f;
        float cosmicTimpaniHitLp = 0.0f;
        float cosmicSnareBodyPhase = 0.0f;
        float cosmicSnareBodyEnv = 0.0f;
        float cosmicSnareBodyPitch = 0.0f;
        float cosmicClapLpL = 0.0f;
        float cosmicClapLpR = 0.0f;
        float cosmicBassOctPhase = 0.0f;
        float cosmicLeadPhaseC = 0.0f;
        float cosmicLeadVibPhase = 0.0f;
        float cosmicLeadBrightEnv = 0.0f;
        float cosmicHornSvfLpL = 0.0f;
        float cosmicHornSvfBpL = 0.0f;
        float cosmicHornSvfLpR = 0.0f;
        float cosmicHornSvfBpR = 0.0f;
        float cosmicPadPhase1R = 0.0f;
        float cosmicPadPhase2R = 0.0f;
        float cosmicPadPhase3R = 0.0f;
        float cosmicPadBrightEnv = 0.0f;
        float cosmicArpPhaseL = 0.0f;
        float cosmicArpPhaseR = 0.0f;
        float cosmicArpBrightEnv = 0.0f;
        float cosmicArpLpL = 0.0f;
        float cosmicArpLpR = 0.0f;
        int32_t cosmicArpPanStep = 0;

        // Theme 19 (MIDNIGHT_CASINO) 132-168 BPM Tokyo VIP Casino Electro-Swing Jazz state:
        // Swung snare/hi-hat/ride drive, bouncy walking brass bass, big-band brass section lead,
        // jazz comping chords, and shimmering roulette-bell vibraphone arpeggios
        float casinoSnareBodyPhase = 0.0f;
        float casinoSnareBodyEnv = 0.0f;
        float casinoSnareBodyPitch = 0.0f;
        float casinoClapLpL = 0.0f;
        float casinoClapLpR = 0.0f;
        float casinoHatPhase1 = 0.0f;
        float casinoHatPhase2 = 0.0f;
        float casinoRideEnv = 0.0f;
        float casinoRideDecay = 0.9985f;
        float casinoRidePhase1 = 0.0f;
        float casinoRidePhase2 = 0.0f;
        float casinoBassBrassPhase = 0.0f;
        float casinoBassBarkEnv = 0.0f;
        float casinoLeadPhaseC = 0.0f;
        float casinoLeadVibPhase = 0.0f;
        float casinoLeadBrightEnv = 0.0f;
        float casinoHornHarmFreq = 523.251f;
        float casinoHornSvfLpL = 0.0f;
        float casinoHornSvfBpL = 0.0f;
        float casinoHornSvfLpR = 0.0f;
        float casinoHornSvfBpR = 0.0f;
        float casinoChordPhase1R = 0.0f;
        float casinoChordPhase2R = 0.0f;
        float casinoChordPhase3R = 0.0f;
        float casinoChordBrightEnv = 0.0f;
        float casinoChordSvfLpL = 0.0f;
        float casinoChordSvfBpL = 0.0f;
        float casinoChordSvfLpR = 0.0f;
        float casinoChordSvfBpR = 0.0f;
        float casinoBellPhase = 0.0f;
        float casinoBellBrightEnv = 0.0f;
        float casinoBellLpL = 0.0f;
        float casinoBellLpR = 0.0f;
        int32_t casinoBellPanStep = 0;

        // Theme 20 (CHRONOS_OVERDRIVE) 148-180 BPM Clockwork Trance-Orchestra state:
        // Crisp metallic pendulum/clock-tick 16th percussive accent, driving sub-octave emerald bassline,
        // dramatic A harmonic minor string-brass chords & soaring clockwork trance-orchestra lead
        float chronosTickPhase1 = 0.0f;
        float chronosTickPhase2 = 0.0f;
        float chronosTickEnv = 0.0f;
        bool chronosTickHigh = true;
        bool chronosTickFlip = false;
        float chronosSnareBodyPhase = 0.0f;
        float chronosSnareBodyEnv = 0.0f;
        float chronosSnareBodyPitch = 0.0f;
        float chronosClapLpL = 0.0f;
        float chronosClapLpR = 0.0f;
        float chronosBassOctPhase = 0.0f;
        float chronosBassDetunePhase = 0.0f;
        float chronosLeadPhaseC = 0.0f;
        float chronosLeadVibPhase = 0.0f;
        float chronosLeadBrightEnv = 0.0f;
        float chronosLeadSvfLpL = 0.0f;
        float chronosLeadSvfBpL = 0.0f;
        float chronosLeadSvfLpR = 0.0f;
        float chronosLeadSvfBpR = 0.0f;
        float chronosChordPhase1R = 0.0f;
        float chronosChordPhase2R = 0.0f;
        float chronosChordPhase3R = 0.0f;
        float chronosChordBrightEnv = 0.0f;
        float chronosChordSvfLpL = 0.0f;
        float chronosChordSvfBpL = 0.0f;
        float chronosChordSvfLpR = 0.0f;
        float chronosChordSvfBpR = 0.0f;
        float chronosArpPhaseL = 0.0f;
        float chronosArpPhaseR = 0.0f;
        float chronosArpBrightEnv = 0.0f;
        float chronosArpLpL = 0.0f;
        float chronosArpLpR = 0.0f;
        int32_t chronosArpPanStep = 0;

        // Theme 21 (GOLD_TOWER_DESTINY) 138-176 BPM Dramatic Parlor Symphony for 2-Tier Kruun Tower state:
        // Resonant concert timpani rolls, intense 16th staccato orchestral string ostinato,
        // lush symphonic string-horn bed & triumphant golden brass fanfare on BONUS/RUSH
        float destinyTimpaniPhase = 0.0f;
        float destinyTimpaniFreq = 97.999f;
        float destinyTimpaniEnv = 0.0f;
        float destinyTimpaniPitchEnv = 0.0f;
        float destinyTimpHitEnv = 0.0f;
        float destinyTimpHitLp = 0.0f;
        bool destinyTimpFlip = false;
        float destinySnareBodyPhase = 0.0f;
        float destinySnareBodyEnv = 0.0f;
        float destinySnareBodyPitch = 0.0f;
        float destinyCymLpL = 0.0f;
        float destinyCymLpR = 0.0f;
        float destinyBassPhase2 = 0.0f;
        float destinyLeadPhaseC = 0.0f;
        float destinyLeadVibPhase = 0.0f;
        float destinyLeadBrightEnv = 0.0f;
        float destinyBrassHarmFreq = 587.330f;
        float destinyBrassSvfLpL = 0.0f;
        float destinyBrassSvfBpL = 0.0f;
        float destinyBrassSvfLpR = 0.0f;
        float destinyBrassSvfBpR = 0.0f;
        float destinyPadPhase1R = 0.0f;
        float destinyPadPhase2R = 0.0f;
        float destinyPadPhase3R = 0.0f;
        float destinyPadBrightEnv = 0.0f;
        float destinyOstPhaseL = 0.0f;
        float destinyOstPhaseR = 0.0f;
        float destinyOstBrightEnv = 0.0f;
        float destinyOstBowEnv = 0.0f;
        float destinyOstLpL = 0.0f;
        float destinyOstLpR = 0.0f;
        int32_t destinyOstPanStep = 0;

        // Cached per-sample decay multipliers (updated once per sample rate; zero std::exp in hot loop)
        float cachedSampleRate = 0.0f;
        float dIdleChime = 0.9999f;
        float dIdleMarimba = 0.9998f;
        float dKickSlow = 0.9998f;
        float dKickTight = 0.9997f;
        float dKickPunch = 0.9996f;
        float dKickJazz = 0.9997f;
        float dKickPitch = 0.9988f;
        float dKickPitchTight = 0.9982f;
        float dSidechain = 0.9997f;
        float dSidechainTight = 0.9996f;
        float dSnareNorm = 0.9996f;
        float dSnareIndustrial = 0.9997f;
        float dSnareRim = 0.9992f;
        float dSnareBrush = 0.9995f;
        float dHatOpen = 0.9978f;
        float dHatOpenFast = 0.9976f;
        float dHatClosed = 0.9928f;
        float dHatTight = 0.9920f;
        float dHatShaker = 0.9955f;
        float dRideOpen = 0.9984f;
        float dRideBrush = 0.9964f;
        float dBassNorm = 0.9998f;
        float dBassTight = 0.9997f;
        float dBassBouncy = 0.9998f;
        float dBassCyber = 0.9996f;
        float dBassWalk = 0.9999f;
        float dBassFilt = 0.9996f;
        float dBassFiltTight = 0.9994f;
        float dLeadNorm = 0.9999f;
        float dLeadFast = 0.9998f;
        float dLeadMarimba = 0.9998f;
        float dLeadCyber = 0.9998f;
        float dLeadSwing = 0.9998f;
        float dLeadAttack = 0.9992f;
        float dArpNorm = 0.9997f;
        float dArpShort = 0.9995f;
        float dRockKick = 0.9997f;
        float dRockSnare = 0.9996f;
        float dRockChug = 0.9997f;
        float dRockLead = 0.9999f;
        float dRockIdleKick = 0.9998f;
        float dRockIdleSnare = 0.9997f;
        float dRockIdleChord = 0.9999f;
        float dFunkKick = 0.9997f;
        float dFunkSnare = 0.9996f;
        float dFunkSnareTone = 0.9991f;
        float dFunkRide = 0.9984f;
        float dFunkBass = 0.9998f;
        float dFunkBassSlap = 0.9987f;
        float dFunkHorn = 0.9999f;
        float dFunkHornStab = 0.9998f;
        float dRhodesChord = 0.9999f;
        float dRhodesTine = 0.9995f;
        float dSengokuOdaiko = 0.9998f;
        float dSengokuOdaikoPitch = 0.9990f;
        float dSengokuTaikoHit = 0.9979f;
        float dSengokuShime = 0.9996f;
        float dSengokuShimePitch = 0.9985f;
        float dSengokuRim = 0.9988f;
        float dSengokuSham = 0.9997f;
        float dSengokuShamFast = 0.9996f;
        float dSengokuBachi = 0.9965f;
        float dSengokuShamBend = 0.9992f;
        float dSengokuChug = 0.9997f;
        float dSengokuFlute = 0.9999f;
        float dSengokuFluteFast = 0.9999f;
        float dSengokuFluteAttack = 0.9995f;
        float dStellarOrgan = 0.9999f;
        float dStellarOrganFast = 0.9998f;
        float dStellarOrganAttack = 0.9994f;
        float dStellarChiff = 0.9985f;
        float dStellarHarp = 0.9997f;
        float dStellarHarpFast = 0.9996f;
        float dStellarHarpBright = 0.9992f;
        float dStellarPedal = 0.9999f;
        float dStellarTranceBass = 0.9997f;
        float dStellarTranceKick = 0.9997f;
        float dStellarTimpani = 0.9998f;
        float dRaijinKick = 0.9997f;
        float dRaijinKickPitch = 0.9985f;
        float dRaijinSnare = 0.9996f;
        float dRaijinSnareBody = 0.9992f;
        float dRaijinSnareBodyPitch = 0.9982f;
        float dRaijinReese = 0.9998f;
        float dRaijinReeseFast = 0.9997f;
        float dRaijinSubDrop = 0.9994f;
        float dRaijinLead = 0.9999f;
        float dRaijinLeadFast = 0.9998f;
        float dRaijinFm = 0.9995f;
        float dRaijinArp = 0.9997f;
        float dRaijinArpFast = 0.9995f;
        float dRaijinArpBright = 0.9991f;
        float dDragonKick = 0.9997f;
        float dDragonKickTaiko = 0.9998f;
        float dDragonKickPitch = 0.9985f;
        float dDragonTaikoHit = 0.9980f;
        float dDragonSnare = 0.9996f;
        float dDragonSnareBody = 0.9992f;
        float dDragonSnareBodyPitch = 0.9983f;
        float dDragonGong = 0.9999f;
        float dDragonBass = 0.9998f;
        float dDragonBassFast = 0.9997f;
        float dDragonErhu = 0.9999f;
        float dDragonErhuFast = 0.9999f;
        float dDragonErhuAttack = 0.9994f;
        float dDragonErhuScoop = 0.9992f;
        float dDragonKoto = 0.9998f;
        float dDragonKotoFast = 0.9996f;
        float dDragonKotoBright = 0.9992f;
        float dDragonKotoPluck = 0.9974f;
        float dDragonBrassAttack = 0.9995f;
        float dValkyrieKick = 0.9997f;
        float dValkyrieKickPitch = 0.9982f;
        float dValkyrieSnare = 0.9996f;
        float dValkyrieSnareBody = 0.9992f;
        float dValkyrieSnareBodyPitch = 0.9982f;
        float dValkyrieBass = 0.9997f;
        float dValkyrieBassFast = 0.9996f;
        float dValkyrieLead = 0.9999f;
        float dValkyrieLeadFast = 0.9998f;
        float dValkyrieLeadBright = 0.9993f;
        float dValkyrieStab = 0.9998f;
        float dValkyrieStabShort = 0.9996f;
        float dValkyrieStabBright = 0.9991f;
        float dValkyrieArp = 0.9997f;
        float dValkyrieArpFast = 0.9995f;
        float dValkyrieArpBright = 0.9991f;
        float dPharaohKick = 0.9997f;
        float dPharaohKickPitch = 0.9986f;
        float dPharaohDoum = 0.9998f;
        float dPharaohDoumPitch = 0.9988f;
        float dPharaohTek = 0.9993f;
        float dPharaohTekPitch = 0.9974f;
        float dPharaohSnare = 0.9996f;
        float dPharaohSnareTone = 0.9991f;
        float dPharaohRim = 0.9987f;
        float dPharaohRideOpen = 0.9986f;
        float dPharaohRideSkip = 0.9968f;
        float dPharaohBassWalk = 0.9999f;
        float dPharaohBassFast = 0.9998f;
        float dPharaohHorn = 0.9999f;
        float dPharaohHornStab = 0.9998f;
        float dPharaohChord = 0.9999f;
        float dPharaohChordShort = 0.9998f;
        float dPharaohChordBright = 0.9995f;
        float dPharaohOud = 0.9998f;
        float dPharaohOudTrem = 0.9996f;
        float dPharaohOudBright = 0.9993f;
        float dPharaohOudPluck = 0.9970f;
        float dPharaohOudBend = 0.9991f;
        float dIdleKick = 0.9997f;
        float dIdleHat = 0.9945f;
        float dIdleBass = 0.9998f;
        float dCrash = 0.9999f;
        float dClap = 0.9994f;
        float dWallStab = 0.9997f;
        float dWallSustain = 0.9999f;
        float dWallBright = 0.9992f;
        float dSparkle = 0.9996f;
        float dPrismKick = 0.9997f;
        float dPrismKickPitch = 0.9982f;
        float dPrismSnare = 0.9996f;
        float dPrismSnareBody = 0.9992f;
        float dPrismSnareBodyPitch = 0.9982f;
        float dPrismBass = 0.9997f;
        float dPrismBassFast = 0.9996f;
        float dPrismLead = 0.9999f;
        float dPrismLeadFast = 0.9998f;
        float dPrismLeadBright = 0.9993f;
        float dPrismStab = 0.9998f;
        float dPrismStabShort = 0.9996f;
        float dPrismStabBright = 0.9992f;
        float dPrismBell = 0.9997f;
        float dPrismBellFast = 0.9996f;
        float dPrismBellBright = 0.9991f;
        float dAbyssalKick = 0.9997f;
        float dAbyssalKickPitch = 0.9984f;
        float dAbyssalSnare = 0.9996f;
        float dAbyssalSnareBody = 0.9992f;
        float dAbyssalSnareBodyPitch = 0.9982f;
        float dAbyssalReese = 0.9998f;
        float dAbyssalReeseFast = 0.9997f;
        float dAbyssalSubDrop = 0.9994f;
        float dAbyssalLead = 0.9999f;
        float dAbyssalLeadFast = 0.9998f;
        float dAbyssalLeadBright = 0.9994f;
        float dAbyssalPad = 0.9999f;
        float dAbyssalPadShort = 0.9997f;
        float dAbyssalPadBright = 0.9993f;
        float dAbyssalSonar = 0.9997f;
        float dAbyssalSonarFast = 0.9996f;
        float dAbyssalSonarBright = 0.9992f;
        float dSolarKick = 0.9997f;
        float dSolarKickTaiko = 0.9998f;
        float dSolarKickPitch = 0.9984f;
        float dSolarTaikoHit = 0.9980f;
        float dSolarSnare = 0.9996f;
        float dSolarSnareBody = 0.9992f;
        float dSolarSnareBodyPitch = 0.9982f;
        float dSolarBass = 0.9997f;
        float dSolarBassFast = 0.9996f;
        float dSolarLead = 0.9999f;
        float dSolarLeadFast = 0.9998f;
        float dSolarLeadBright = 0.9994f;
        float dSolarChoir = 0.9999f;
        float dSolarChoirShort = 0.9997f;
        float dSolarChoirBright = 0.9993f;
        float dSolarHarp = 0.9997f;
        float dSolarHarpFast = 0.9996f;
        float dSolarHarpBright = 0.9992f;
        float dCyberKruunKick = 0.9997f;
        float dCyberKruunKickPitch = 0.9983f;
        float dCyberKruunSnare = 0.9996f;
        float dCyberKruunSnareBody = 0.9992f;
        float dCyberKruunSnareBodyPitch = 0.9982f;
        float dCyberKruunBass = 0.9998f;
        float dCyberKruunBassFast = 0.9997f;
        float dCyberKruunBassSlap = 0.9988f;
        float dCyberKruunLead = 0.9998f;
        float dCyberKruunLeadFast = 0.9997f;
        float dCyberKruunLeadBright = 0.9992f;
        float dCyberKruunVoc = 0.9998f;
        float dCyberKruunVocShort = 0.9996f;
        float dCyberKruunVocBright = 0.9992f;
        float dCyberKruunBlip = 0.9996f;
        float dCyberKruunBlipFast = 0.9995f;
        float dCyberKruunBlipBright = 0.9991f;
        float dCosmicKick = 0.9997f;
        float dCosmicKickTimp = 0.9998f;
        float dCosmicKickPitch = 0.9984f;
        float dCosmicTimpHit = 0.9980f;
        float dCosmicSnare = 0.9996f;
        float dCosmicSnareBody = 0.9992f;
        float dCosmicSnareBodyPitch = 0.9982f;
        float dCosmicBass = 0.9997f;
        float dCosmicBassFast = 0.9996f;
        float dCosmicLead = 0.9999f;
        float dCosmicLeadFast = 0.9998f;
        float dCosmicLeadBright = 0.9994f;
        float dCosmicPad = 0.9999f;
        float dCosmicPadShort = 0.9997f;
        float dCosmicPadBright = 0.9993f;
        float dCosmicArp = 0.9997f;
        float dCosmicArpFast = 0.9996f;
        float dCosmicArpBright = 0.9992f;
        float dCasinoKick = 0.9997f;
        float dCasinoKickPitch = 0.9984f;
        float dCasinoSnare = 0.9996f;
        float dCasinoSnareBody = 0.9992f;
        float dCasinoSnareBodyPitch = 0.9982f;
        float dCasinoRideOpen = 0.9985f;
        float dCasinoRideSkip = 0.9968f;
        float dCasinoBassWalk = 0.9999f;
        float dCasinoBassFast = 0.9998f;
        float dCasinoBassBark = 0.9989f;
        float dCasinoLead = 0.9999f;
        float dCasinoLeadFast = 0.9998f;
        float dCasinoLeadBright = 0.9994f;
        float dCasinoChord = 0.9999f;
        float dCasinoChordShort = 0.9997f;
        float dCasinoChordBright = 0.9993f;
        float dCasinoBell = 0.9997f;
        float dCasinoBellFast = 0.9996f;
        float dCasinoBellBright = 0.9992f;
        float dChronosKick = 0.9997f;
        float dChronosKickPitch = 0.9983f;
        float dChronosTick = 0.9985f;
        float dChronosSnare = 0.9996f;
        float dChronosSnareBody = 0.9992f;
        float dChronosSnareBodyPitch = 0.9982f;
        float dChronosBass = 0.9997f;
        float dChronosBassFast = 0.9996f;
        float dChronosLead = 0.9999f;
        float dChronosLeadFast = 0.9998f;
        float dChronosLeadBright = 0.9993f;
        float dChronosChord = 0.9999f;
        float dChronosChordShort = 0.9997f;
        float dChronosChordBright = 0.9993f;
        float dChronosArp = 0.9997f;
        float dChronosArpFast = 0.9995f;
        float dChronosArpBright = 0.9991f;
        float dDestinyKick = 0.9997f;
        float dDestinyKickPitch = 0.9984f;
        float dDestinyTimpani = 0.9998f;
        float dDestinyTimpaniRoll = 0.9996f;
        float dDestinyTimpaniPitch = 0.9986f;
        float dDestinyTimpHit = 0.9980f;
        float dDestinySnare = 0.9996f;
        float dDestinySnareBody = 0.9992f;
        float dDestinySnareBodyPitch = 0.9983f;
        float dDestinyBass = 0.9999f;
        float dDestinyBassFast = 0.9998f;
        float dDestinyLead = 0.9999f;
        float dDestinyLeadFast = 0.9998f;
        float dDestinyLeadBright = 0.9994f;
        float dDestinyPad = 0.9999f;
        float dDestinyPadShort = 0.9998f;
        float dDestinyPadBright = 0.9994f;
        float dDestinyOst = 0.9996f;
        float dDestinyOstFast = 0.9995f;
        float dDestinyOstBright = 0.9991f;
        float dDestinyOstBow = 0.9974f;

        void resetSequence();
    };

    struct DistantPingResonator {
        bool active = false;
        float phase = 0.0f;
        float inc = 0.0f;
        float env = 0.0f;
        float decay = 0.998f;
        float panL = 0.707f;
        float panR = 0.707f;
    };

    struct ParlorAmbienceState {
        float gainSmoothed = 0.0f;
        uint32_t rngState = 0x565A3301u;
        float lpL = 0.0f;
        float lpR = 0.0f;
        float lp2L = 0.0f;
        float lp2R = 0.0f;
        float hpL = 0.0f;
        float hpR = 0.0f;
        int32_t nextPingCountdown = 1800;
        std::array<DistantPingResonator, 4> pings{};

        // Sample-rate constants populated exclusively in recomputeSampleRateConstants()
        float gainSlewUp = 0.0004f;
        float gainSlewDown = 0.0014f;
        float murmurLp1Coeff = 0.060f;
        float murmurLp2Coeff = 0.020f;
        float murmurHpCoeff = 0.005f;
        std::array<float, 4> pingDecayPresets{0.9950f, 0.9966f, 0.9975f, 0.9982f};
        int32_t minPingIntervalFrames = 1440;
        int32_t pingIntervalRangeFrames = 5280;

        void reset();
    };

    void recomputeSampleRateConstants(float sampleRate);
    float lookupDecayForMs(float ms) const;
    void renderAudioFrames(float* interleavedStereoOut, int32_t numFrames);
    void renderParlorAmbienceSample(bool ambienceWanted, float dt, float& outL, float& outR);
#ifndef VZONE_HOST_AUDIO_TEST
    bool openAndStartStreamLocked();
#endif
    void spawnIntoPool(Voice* pool, int poolSize, int& cursor, const CollisionEvent& ev, int32_t delayFrames);
    void renderVoiceSample(Voice& v, float dt, float& outL, float& outR);
    void renderBgmSample(
        int32_t targetMode,
        int32_t targetTheme,
        bool bgmMuted,
        bool signatureActive,
        float dt,
        float& outL,
        float& outR
    );
    void triggerBgmStep(int32_t mode, int32_t theme, int32_t step);
    void triggerParlorHyperLayer(int32_t mode, int32_t theme, int32_t step);

    // Exclusively protects start(), stop(), ~AudioEngine(), and onErrorAfterClose()
    // NEVER locked inside onAudioReady() (which remains 100% lock-free & zero-alloc).
    std::mutex streamLifecycleMutex_;
#ifndef VZONE_HOST_AUDIO_TEST
    std::shared_ptr<oboe::AudioStream> stream_;
#endif
    bool destroyed_ = false;
    std::atomic<bool> shuttingDown_{false};

    std::array<Voice, kCollisionVoices> collisionVoices_{};
    std::array<Voice, kScoringVoices> scoringVoices_{};
    std::array<Voice, kSignatureVoices> signatureVoices_{};
    int nextCollisionIdx_ = 0;
    int nextScoringIdx_ = 0;
    int nextSignatureIdx_ = 0;

    std::array<CollisionEvent, kQueueSize> collisionQueue_{};
    std::atomic<uint32_t> colWrite_{0};
    std::atomic<uint32_t> colRead_{0};

    std::array<CollisionEvent, kScoringQueueSize> scoringQueue_{};
    std::atomic<uint32_t> scoWrite_{0};
    std::atomic<uint32_t> scoRead_{0};

    std::array<CollisionEvent, kSignatureQueueSize> signatureQueue_{};
    std::atomic<uint32_t> sigWrite_{0};
    std::atomic<uint32_t> sigRead_{0};

    BgmSynth bgm_{};
    ParlorAmbienceState parlorAmbience_{};

    // Automatic Right Attacker pentatonic combo ladder state (audio thread only)
    int32_t autoAttackerCombo_ = 0;
    int64_t samplesSinceAttacker_ = 1000000;

    // Kruun saucer rolling resonance state
    std::atomic<float> kruunSpeedTarget_{0.0f};
    float kruunSpeedSmoothed_ = 0.0f;
    float kruunRollPhase1_ = 0.0f;
    float kruunRollPhase2_ = 0.0f;
    uint32_t kruunNoiseState_ = 0x13579BDFu;

    // Master stereo DC blocker & smoothed independent volume mixer state (audio thread only)
    float dcPrevInL_ = 0.0f;
    float dcPrevOutL_ = 0.0f;
    float dcPrevInR_ = 0.0f;
    float dcPrevOutR_ = 0.0f;
    float bgmVolSmoothed_ = 1.0f;
    float sfxVolSmoothed_ = 1.0f;

    // Clean master mute state (audio thread only — epoch invalidates even brief inter-callback mute pulses!)
    uint32_t seenMuteEpoch_ = 0;
    bool wasMuted_ = false;
    float muteFadeL_ = 0.0f;
    float muteFadeR_ = 0.0f;
    float muteFadeEnv_ = 0.0f;
    float unmuteRamp_ = 1.0f;
    float lastOutL_ = 0.0f;
    float lastOutR_ = 0.0f;

    std::atomic<int32_t> bgmMode_{0};
    std::atomic<bool> bgmMuted_{false};
    std::atomic<int32_t> machineTheme_{0};
    std::atomic<int32_t> bgmTheme_{-1};
    std::atomic<float> bgmVolume_{1.0f};
    std::atomic<float> sfxVolume_{1.0f};
    std::atomic<bool> parlorAmbienceEnabled_{true};
    std::atomic<bool> muted_{false};
    std::atomic<uint32_t> muteEpoch_{0};
    std::atomic<bool> running_{false};
    float sampleRate_ = 48000.0f;

    // Precomputed sample-rate-dependent voice decay LUTs & pitch-envelope multipliers
    // (populated exclusively by recomputeSampleRateConstants(); zero std::exp in onAudioReady!)
    std::array<float, kDecayFastLutSize> decayFastLut_{};
    std::array<float, kDecaySlowLutSize> decaySlowLut_{};
    float dTau022_ = 0.999f;
    float dTau025_ = 0.999f;
    float dTau028_ = 0.999f;
    float dTau030_ = 0.999f;
    float dTau032_ = 0.999f;
    float dTau036_ = 0.999f;
    float dTau055_ = 0.999f;
    float dTau060_ = 0.999f;
    float dTau065_ = 0.999f;
    float dTau068_ = 0.999f;
    float dTau072_ = 0.999f;
    float dTau075_ = 0.999f;
    float dOceanChirp1_ = 0.999f;
    float dOceanChirp2_ = 0.999f;
    float dRainbowSiren1_ = 0.999f;
    float dRainbowSiren2_ = 0.999f;
    float dRainbowSiren3_ = 0.999f;
    float dTau042_ = 0.999f;
    float dTau095_ = 0.999f;
};

}  // namespace vzone
