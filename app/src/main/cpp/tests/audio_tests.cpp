#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <iomanip>
#include <iostream>
#include <memory>
#include <string>
#include <vector>

#include "audio_engine.hpp"

// Codex P1: Always-active test assertion macro (never stripped out by -DNDEBUG!)
#define VZONE_CHECK(cond)                                                               \
    do {                                                                                \
        if (!(cond)) {                                                                  \
            std::cerr << "[FAIL] " << __FILE__ << ":" << __LINE__ << ": " #cond "\n";   \
            std::abort();                                                               \
        }                                                                               \
    } while (0)

using namespace vzone;

namespace {

constexpr int32_t kSampleRate = 48000;
constexpr int32_t kBlockFrames = 192;
constexpr float kPeakCeiling = 0.9995f;

struct RenderStats {
    int64_t nonFinite = 0;
    float peak = 0.0f;
    double sumSq = 0.0;
    double sumSqL = 0.0;
    double sumSqR = 0.0;
    double sumL = 0.0;
    double sumR = 0.0;
    int64_t totalSamples = 0;
    float maxSampleDelta = 0.0f;

    float rms() const {
        if (totalSamples <= 0) return 0.0f;
        return static_cast<float>(std::sqrt(sumSq / static_cast<double>(totalSamples)));
    }

    float rmsL() const {
        if (totalSamples <= 0) return 0.0f;
        return static_cast<float>(std::sqrt(sumSqL / static_cast<double>(totalSamples / 2)));
    }

    float rmsR() const {
        if (totalSamples <= 0) return 0.0f;
        return static_cast<float>(std::sqrt(sumSqR / static_cast<double>(totalSamples / 2)));
    }

    float maxAbsDcOffset() const {
        if (totalSamples <= 0) return 0.0f;
        const double frames = static_cast<double>(totalSamples / 2);
        return static_cast<float>(std::max(std::fabs(sumL / frames), std::fabs(sumR / frames)));
    }
};

RenderStats renderAndMeasure(
    AudioEngine& engine,
    int32_t totalFrames,
    std::vector<float>* outInterleaved = nullptr,
    float initPrevL = 0.0f,
    float initPrevR = 0.0f
) {
    RenderStats stats{};
    std::vector<float> block(static_cast<size_t>(kBlockFrames) * 2u, 0.0f);
    if (outInterleaved) {
        outInterleaved->clear();
        outInterleaved->reserve(static_cast<size_t>(totalFrames) * 2u);
    }

    float prevL = initPrevL;
    float prevR = initPrevR;
    int32_t rendered = 0;
    while (rendered < totalFrames) {
        const int32_t chunk = std::min(kBlockFrames, totalFrames - rendered);
        engine.renderTestFrames(block.data(), chunk);
        for (int32_t f = 0; f < chunk; ++f) {
            const float l = block[static_cast<size_t>(f) * 2u + 0u];
            const float r = block[static_cast<size_t>(f) * 2u + 1u];
            if (!std::isfinite(l)) ++stats.nonFinite;
            if (!std::isfinite(r)) ++stats.nonFinite;

            const float absL = std::fabs(l);
            const float absR = std::fabs(r);
            if (absL > stats.peak) stats.peak = absL;
            if (absR > stats.peak) stats.peak = absR;

            const double lSq = static_cast<double>(l) * static_cast<double>(l);
            const double rSq = static_cast<double>(r) * static_cast<double>(r);
            stats.sumSq += lSq + rSq;
            stats.sumSqL += lSq;
            stats.sumSqR += rSq;
            stats.sumL += static_cast<double>(l);
            stats.sumR += static_cast<double>(r);
            stats.totalSamples += 2;

            const float dL = std::fabs(l - prevL);
            const float dR = std::fabs(r - prevR);
            if (dL > stats.maxSampleDelta) stats.maxSampleDelta = dL;
            if (dR > stats.maxSampleDelta) stats.maxSampleDelta = dR;
            prevL = l;
            prevR = r;

            if (outInterleaved) {
                outInterleaved->push_back(l);
                outInterleaved->push_back(r);
            }
        }
        rendered += chunk;
    }
    return stats;
}

CollisionEvent makeFxEvent(MaterialPair pair, float pitchSeed = 0.5f, float x = 0.0f) {
    CollisionEvent ev{};
    ev.pair = pair;
    ev.impactSpeed = 3.0f;
    ev.x = x;
    ev.y = 0.27f;
    ev.z = 0.01f;
    ev.pitchSeed = pitchSeed;
    return ev;
}

void testAll18ThemesAnd4BgmModes() {
    constexpr int32_t kNumThemes = 18;
    constexpr int32_t kNumModes = 4;
    constexpr int32_t kDurationFrames = (kSampleRate * 3) / 2;  // 1.5 s = 72,000 frames

    float globalMaxPeak = 0.0f;
    float globalMinRms = 1e9f;
    float globalMaxDelta = 0.0f;
    float globalMaxDc = 0.0f;
    float modeMinRms[4] = {1e9f, 1e9f, 1e9f, 1e9f};
    float modeMaxRms[4] = {0.0f, 0.0f, 0.0f, 0.0f};
    int32_t worstDeltaTheme = -1;
    int32_t worstDeltaMode = -1;
    int32_t minRmsTheme = -1;
    int32_t minRmsMode = -1;
    int32_t comboCount = 0;

    for (int32_t theme = 0; theme < kNumThemes; ++theme) {
        for (int32_t mode = 0; mode < kNumModes; ++mode) {
            auto engine = std::make_shared<AudioEngine>();
            VZONE_CHECK(engine->start());
            engine->setMachineTheme(theme);
            engine->setBgmTheme(-1);
            engine->setBgmMode(mode);
            engine->setBgmMuted(false);
            engine->setMuted(false);
            engine->setBgmVolume(1.0f);
            engine->setSfxVolume(1.0f);

            const RenderStats st = renderAndMeasure(*engine, kDurationFrames);
            const float rms = st.rms();
            const float dcOffset = st.maxAbsDcOffset();

            if (st.nonFinite != 0 || st.peak >= kPeakCeiling || rms <= 0.07f ||
                st.maxSampleDelta >= 0.35f || dcOffset >= 0.005f) {
                std::cerr << "[FAIL] theme=" << theme << " mode=" << mode
                          << " nonFinite=" << st.nonFinite
                          << " peak=" << st.peak
                          << " rms=" << rms
                          << " maxDelta=" << st.maxSampleDelta
                          << " dcOffset=" << dcOffset << "\n";
            }
            VZONE_CHECK(st.nonFinite == 0);
            VZONE_CHECK(st.peak < kPeakCeiling);
            VZONE_CHECK(rms > 0.07f);
            if (mode == 1) {
                VZONE_CHECK(rms >= 0.12f);
            } else if (mode >= 2) {
                // Genuine Tokyo parlor loudness on BONUS & RUSH across all 18 themes (strictly >= 0.08, targeting 0.20..0.32!)
                VZONE_CHECK(rms >= 0.18f);
            }
            VZONE_CHECK(st.maxSampleDelta < 0.35f);
            VZONE_CHECK(dcOffset < 0.005f);

            if (st.peak > globalMaxPeak) globalMaxPeak = st.peak;
            if (dcOffset > globalMaxDc) globalMaxDc = dcOffset;
            if (rms < modeMinRms[mode]) modeMinRms[mode] = rms;
            if (rms > modeMaxRms[mode]) modeMaxRms[mode] = rms;
            if (rms < globalMinRms) {
                globalMinRms = rms;
                minRmsTheme = theme;
                minRmsMode = mode;
            }
            if (st.maxSampleDelta > globalMaxDelta) {
                globalMaxDelta = st.maxSampleDelta;
                worstDeltaTheme = theme;
                worstDeltaMode = mode;
            }
            ++comboCount;
        }
    }

    VZONE_CHECK(comboCount == 72);
    VZONE_CHECK(modeMinRms[2] >= 0.08f && modeMinRms[3] >= 0.08f);
    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testAll18ThemesAnd4BgmModes (" << comboCount << "/72 combos"
              << ", maxPeak=" << globalMaxPeak
              << ", IDLE=[" << modeMinRms[0] << ".." << modeMaxRms[0] << "]"
              << ", REACH=[" << modeMinRms[1] << ".." << modeMaxRms[1] << "]"
              << ", BONUS=[" << modeMinRms[2] << ".." << modeMaxRms[2] << "]"
              << ", RUSH=[" << modeMinRms[3] << ".." << modeMaxRms[3] << "]"
              << ", minRms=" << globalMinRms << " [t" << minRmsTheme << "/m" << minRmsMode << "]"
              << ", maxDelta=" << globalMaxDelta << " [t" << worstDeltaTheme << "/m" << worstDeltaMode << "]"
              << ", maxDc=" << globalMaxDc << ")\n";
}

void testAllSignatureFxAcrossAll18Themes() {
    struct FxCase {
        MaterialPair pair;
        const char* name;
        int32_t measureFrames;
        int32_t tailFrames;
    };
    const FxCase fxCases[10] = {
        {MaterialPair::SakiBareAlert,    "SakiBare",         kSampleRate * 8 / 10,  kSampleRate * 4 / 10},
        {MaterialPair::GimmickCrash,     "GimmickCrash",     kSampleRate * 10 / 10, kSampleRate * 4 / 10},
        {MaterialPair::FeverFanfare,     "FeverFanfare",     kSampleRate * 13 / 10, kSampleRate * 4 / 10},
        {MaterialPair::BlackoutPuchun,   "BlackoutPuchun",   kSampleRate * 2 / 10,  kSampleRate * 2 / 10},
        {MaterialPair::RainbowUpgrade,   "RainbowUpgrade",   kSampleRate * 8 / 10,  kSampleRate * 4 / 10},
        {MaterialPair::PushSlam,         "PushSlam",         kSampleRate * 5 / 10,  kSampleRate * 3 / 10},
        {MaterialPair::ShutterSlam,      "ShutterSlam",      kSampleRate * 4 / 10,  kSampleRate * 2 / 10},
        {MaterialPair::GlassShatter,     "GlassShatter",     kSampleRate * 4 / 10,  kSampleRate * 2 / 10},
        {MaterialPair::PocketVZone,      "PocketVZone",      kSampleRate * 5 / 10,  kSampleRate * 2 / 10},
        {MaterialPair::LeftShootWarning, "LeftShootWarning", kSampleRate * 4 / 10,  kSampleRate * 2 / 10}
    };

    float globalMaxPeak = 0.0f;
    float globalMinRms = 1e9f;
    int32_t comboCount = 0;

    for (int32_t theme = 0; theme < 18; ++theme) {
        for (const auto& fx : fxCases) {
            auto engine = std::make_shared<AudioEngine>();
            VZONE_CHECK(engine->start());
            engine->setMachineTheme(theme);
            engine->setBgmMuted(true);
            engine->setMuted(false);
            engine->setSfxVolume(1.0f);

            if (fx.pair == MaterialPair::LeftShootWarning) {
                engine->triggerLeftShootWarning();
            } else {
                engine->enqueueEvent(makeFxEvent(fx.pair));
            }
            const RenderStats activeStats = renderAndMeasure(*engine, fx.measureFrames);
            const RenderStats tailStats = renderAndMeasure(*engine, fx.tailFrames);

            const int64_t nonFinite = activeStats.nonFinite + tailStats.nonFinite;
            const float peak = std::max(activeStats.peak, tailStats.peak);
            const float rms = activeStats.rms();

            if (nonFinite != 0 || peak > kPeakCeiling || rms <= 0.005f) {
                std::cerr << "[FAIL] SFX theme=" << theme << " fx=" << fx.name
                          << " nonFinite=" << nonFinite
                          << " peak=" << peak
                          << " rms=" << rms << "\n";
            }
            VZONE_CHECK(nonFinite == 0);
            VZONE_CHECK(peak < kPeakCeiling);
            VZONE_CHECK(rms > 0.02f);
            if (fx.pair == MaterialPair::SakiBareAlert ||
                fx.pair == MaterialPair::GimmickCrash ||
                fx.pair == MaterialPair::FeverFanfare ||
                fx.pair == MaterialPair::RainbowUpgrade) {
                VZONE_CHECK(rms >= 0.06f);
            }

            if (peak > globalMaxPeak) globalMaxPeak = peak;
            if (rms < globalMinRms) globalMinRms = rms;
            ++comboCount;
        }
    }

    // Explicit 2-tone (880 Hz -> 660 Hz) cadence & mute-suppression verification for triggerLeftShootWarning()
    {
        auto warnEng = std::make_shared<AudioEngine>();
        VZONE_CHECK(warnEng->start());
        warnEng->setBgmMuted(true);
        warnEng->setMuted(false);
        warnEng->setSfxVolume(1.0f);
        warnEng->triggerLeftShootWarning();

        const RenderStats tone1 = renderAndMeasure(*warnEng, (kSampleRate * 14) / 100);  // 0..140 ms (880 Hz)
        const RenderStats tone2 = renderAndMeasure(*warnEng, (kSampleRate * 22) / 100);  // 140..360 ms (660 Hz)
        VZONE_CHECK(tone1.nonFinite == 0 && tone2.nonFinite == 0);
        VZONE_CHECK(tone1.peak <= kPeakCeiling && tone2.peak <= kPeakCeiling);
        VZONE_CHECK(tone1.maxSampleDelta < 0.35f && tone2.maxSampleDelta < 0.35f);
        VZONE_CHECK(tone1.rms() > 0.02f);
        VZONE_CHECK(tone2.rms() > 0.02f);

        warnEng->setMuted(true);
        renderAndMeasure(*warnEng, kBlockFrames * 2);
        warnEng->triggerLeftShootWarning();
        const RenderStats mutedWarn = renderAndMeasure(*warnEng, (kSampleRate * 4) / 10);
        VZONE_CHECK(mutedWarn.nonFinite == 0);
        VZONE_CHECK(mutedWarn.peak == 0.0f);
    }

    VZONE_CHECK(comboCount == 180);
    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testAllSignatureFxAcrossAll18Themes (" << comboCount << "/180 combos"
              << ", maxPeak=" << globalMaxPeak
              << ", minRms=" << globalMinRms << ")\n";
}

void testMuteEpochExactSilenceAndNoZombieReplay() {
    auto engine = std::make_shared<AudioEngine>();
    VZONE_CHECK(engine->start());
    engine->setMachineTheme(13);
    engine->setBgmTheme(13);
    engine->setBgmMode(3);  // 172 BPM PHARAOH_SWING Royal Treasure RUSH Encore
    engine->setBgmMuted(false);
    engine->setMuted(false);
    engine->setBgmVolume(1.0f);
    engine->setSfxVolume(1.0f);

    // 1. Trigger loud FeverFanfare + Rush BGM and confirm audible playback
    engine->enqueueEvent(makeFxEvent(MaterialPair::FeverFanfare));
    const RenderStats preMute = renderAndMeasure(*engine, kSampleRate / 10);  // 100 ms
    VZONE_CHECK(preMute.nonFinite == 0);
    VZONE_CHECK(preMute.rms() > 0.05f);

    // 2. Toggle mute ON -> brief 2 ms anti-click fade block, then bit-exact 0.0f silence!
    engine->setMuted(true);
    const RenderStats fadeOut = renderAndMeasure(*engine, kBlockFrames * 2);  // 8 ms covers 2 ms mute fade
    VZONE_CHECK(fadeOut.nonFinite == 0);

    // Queue another FeverFanfare while muted; must be suppressed completely
    engine->enqueueEvent(makeFxEvent(MaterialPair::FeverFanfare));
    const RenderStats mutedWindow = renderAndMeasure(*engine, kSampleRate / 2);  // 500 ms
    VZONE_CHECK(mutedWindow.nonFinite == 0);
    VZONE_CHECK(mutedWindow.peak == 0.0f);

    // 3. Inter-callback mute->unmute pulse test:
    //    Mute BGM so ONLY SFX can produce output, launch delayed FeverFanfare + pre-pulse GimmickCrash,
    //    then fire setMuted(true) + setMuted(false) BETWEEN audio callbacks -> ZERO zombie replay!
    engine->setMuted(false);
    engine->setBgmMuted(true);
    engine->enqueueEvent(makeFxEvent(MaterialPair::FeverFanfare));
    engine->enqueueEvent(makeFxEvent(MaterialPair::SakiBareAlert));
    const RenderStats beforePulse = renderAndMeasure(*engine, kBlockFrames * 4);  // 16 ms (delayed voices still pending!)
    VZONE_CHECK(beforePulse.rms() > 0.02f);

    // Enqueue a fresh event right before an inter-callback mute/unmute pulse
    engine->enqueueEvent(makeFxEvent(MaterialPair::GimmickCrash));
    engine->setMuted(true);
    engine->setMuted(false);

    // Render 1.2s (long enough to span every delayed fanfare note at 315 ms / 445 ms) -> MUST be exact 0.0f!
    const RenderStats afterPulse = renderAndMeasure(*engine, (kSampleRate * 12) / 10);
    VZONE_CHECK(afterPulse.nonFinite == 0);
    VZONE_CHECK(afterPulse.peak == 0.0f);

    // 4. Confirm new SFX triggered AFTER the pulse recovers cleanly
    engine->enqueueEvent(makeFxEvent(MaterialPair::SakiBareAlert));
    const RenderStats recovered = renderAndMeasure(*engine, kSampleRate / 2);
    VZONE_CHECK(recovered.nonFinite == 0);
    VZONE_CHECK(recovered.peak <= kPeakCeiling);
    VZONE_CHECK(recovered.rms() > 0.05f);

    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testMuteEpochExactSilenceAndNoZombieReplay (mutedPeak=" << mutedWindow.peak
              << ", postPulsePeak=" << afterPulse.peak
              << ", recoveredRms=" << recovered.rms() << ")\n";
}

void testDecoupledMachineSfxVsBgmThemeAndVolumeMixers() {
    constexpr int32_t kSettleFrames = kSampleRate / 20;  // 50 ms volume glide settle
    constexpr int32_t kMeasureFrames = kSampleRate / 2;  // 500 ms

    // A. Independent volume mixers on decoupled (machineTheme=17, bgmTheme=5) + strict 0..17 clamping (-1 follow preserved!)
    auto engine = std::make_shared<AudioEngine>();
    VZONE_CHECK(engine->start());
    engine->setMachineTheme(99);
    VZONE_CHECK(engine->machineTheme() == 17);
    engine->setMachineTheme(-3);
    VZONE_CHECK(engine->machineTheme() == 0);
    engine->setBgmTheme(99);
    VZONE_CHECK(engine->bgmTheme() == 17);
    engine->setBgmTheme(-5);
    VZONE_CHECK(engine->bgmTheme() == -1);
    engine->setMachineTheme(17);
    engine->setBgmTheme(5);
    engine->setBgmMode(2);
    engine->setBgmMuted(false);
    engine->setMuted(false);
    VZONE_CHECK(engine->machineTheme() == 17);
    VZONE_CHECK(engine->bgmTheme() == 5);

    // Bus check 1: bgmVolume=0, sfxVolume=1 -> BGM silent, SFX full!
    engine->setBgmVolume(0.0f);
    engine->setSfxVolume(1.0f);
    renderAndMeasure(*engine, kSettleFrames);
    const RenderStats bgmZeroNoSfx = renderAndMeasure(*engine, kMeasureFrames);
    VZONE_CHECK(bgmZeroNoSfx.nonFinite == 0);
    VZONE_CHECK(bgmZeroNoSfx.peak < 1e-4f);

    engine->enqueueEvent(makeFxEvent(MaterialPair::SakiBareAlert));
    std::vector<float> sfxTheme15Buf;
    const RenderStats bgmZeroWithSfx = renderAndMeasure(*engine, kMeasureFrames, &sfxTheme15Buf);
    VZONE_CHECK(bgmZeroWithSfx.nonFinite == 0);
    VZONE_CHECK(bgmZeroWithSfx.peak <= kPeakCeiling);
    VZONE_CHECK(bgmZeroWithSfx.rms() > 0.05f);

    // Bus check 2: bgmVolume=1, sfxVolume=0 -> BGM full, SFX completely muted & does NOT duck BGM!
    auto bgmRef = std::make_shared<AudioEngine>();
    auto bgmWithMutedSfx = std::make_shared<AudioEngine>();
    VZONE_CHECK(bgmRef->start());
    VZONE_CHECK(bgmWithMutedSfx->start());
    for (auto* eng : {bgmRef.get(), bgmWithMutedSfx.get()}) {
        eng->setMachineTheme(17);
        eng->setBgmTheme(5);
        eng->setBgmMode(2);
        eng->setBgmMuted(false);
        eng->setMuted(false);
        eng->setBgmVolume(1.0f);
        eng->setSfxVolume(0.0f);
        renderAndMeasure(*eng, kSettleFrames);
    }
    bgmWithMutedSfx->enqueueEvent(makeFxEvent(MaterialPair::SakiBareAlert));
    std::vector<float> bgmRefBuf;
    std::vector<float> bgmMutedSfxBuf;
    const RenderStats bgmOnlyStats = renderAndMeasure(*bgmRef, kMeasureFrames, &bgmRefBuf);
    const RenderStats bgmWithSfx0Stats = renderAndMeasure(*bgmWithMutedSfx, kMeasureFrames, &bgmMutedSfxBuf);
    VZONE_CHECK(bgmOnlyStats.rms() > 0.03f);
    VZONE_CHECK(bgmWithSfx0Stats.rms() > 0.03f);

    float maxSfxLeak = 0.0f;
    for (size_t i = 0; i < bgmRefBuf.size(); ++i) {
        const float d = std::fabs(bgmRefBuf[i] - bgmMutedSfxBuf[i]);
        if (d > maxSfxLeak) maxSfxLeak = d;
    }
    VZONE_CHECK(maxSfxLeak < 1e-4f);

    // B. Prove machineTheme=15 SFX is unaffected by bgmTheme=5 (differs from machineTheme=5 SFX)
    auto sfxTheme5 = std::make_shared<AudioEngine>();
    VZONE_CHECK(sfxTheme5->start());
    sfxTheme5->setMachineTheme(5);
    sfxTheme5->setBgmTheme(5);
    sfxTheme5->setBgmMode(2);
    sfxTheme5->setBgmVolume(0.0f);
    sfxTheme5->setSfxVolume(1.0f);
    renderAndMeasure(*sfxTheme5, kSettleFrames);
    sfxTheme5->enqueueEvent(makeFxEvent(MaterialPair::SakiBareAlert));
    std::vector<float> sfxTheme5Buf;
    renderAndMeasure(*sfxTheme5, kMeasureFrames, &sfxTheme5Buf);

    double sfxDiffSq = 0.0;
    for (size_t i = 0; i < sfxTheme15Buf.size(); ++i) {
        const double d = static_cast<double>(sfxTheme15Buf[i]) - static_cast<double>(sfxTheme5Buf[i]);
        sfxDiffSq += d * d;
    }
    const float sfxDiffRms = static_cast<float>(std::sqrt(sfxDiffSq / static_cast<double>(sfxTheme15Buf.size())));
    VZONE_CHECK(sfxDiffRms > 0.05f);

    // C. Prove bgmTheme=5 overrides BGM away from machineTheme=17 (differs from bgmTheme=-1 follow)
    auto bgmFollow17 = std::make_shared<AudioEngine>();
    VZONE_CHECK(bgmFollow17->start());
    bgmFollow17->setMachineTheme(17);
    bgmFollow17->setBgmTheme(-1);
    bgmFollow17->setBgmMode(2);
    bgmFollow17->setBgmVolume(1.0f);
    bgmFollow17->setSfxVolume(0.0f);
    renderAndMeasure(*bgmFollow17, kSettleFrames);
    std::vector<float> bgmFollow17Buf;
    renderAndMeasure(*bgmFollow17, kMeasureFrames, &bgmFollow17Buf);

    double bgmDiffSq = 0.0;
    for (size_t i = 0; i < bgmRefBuf.size(); ++i) {
        const double d = static_cast<double>(bgmRefBuf[i]) - static_cast<double>(bgmFollow17Buf[i]);
        bgmDiffSq += d * d;
    }
    const float bgmDiffRms = static_cast<float>(std::sqrt(bgmDiffSq / static_cast<double>(bgmRefBuf.size())));
    VZONE_CHECK(bgmDiffRms > 0.03f);

    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testDecoupledMachineSfxVsBgmThemeAndVolumeMixers (bgmOnlyRms=" << bgmOnlyStats.rms()
              << ", sfxOnlyRms=" << bgmZeroWithSfx.rms()
              << ", maxSfxLeak=" << maxSfxLeak
              << ", sfxDiffRms=" << sfxDiffRms
              << ", bgmDiffRms=" << bgmDiffRms << ")\n";
}

void test24VoiceRapidStressAndPeakCeiling() {
    const int32_t stressThemes[9] = {9, 10, 11, 12, 13, 14, 15, 16, 17};
    float worstPeak = 0.0f;
    float minStressRms = 1e9f;

    for (int32_t theme : stressThemes) {
        auto engine = std::make_shared<AudioEngine>();
        VZONE_CHECK(engine->start());
        engine->setMachineTheme(theme);
        engine->setBgmTheme(theme);
        engine->setBgmMode(3);  // Max-energy Rush BGM
        engine->setBgmMuted(false);
        engine->setMuted(false);
        engine->setBgmVolume(1.5f);
        engine->setSfxVolume(1.5f);
        engine->setKruunOrbitalSpeed(1.2f);

        // Rapid double-trigger FeverFanfare + RainbowUpgrade + GimmickCrash + collision storm!
        engine->enqueueEvent(makeFxEvent(MaterialPair::FeverFanfare));
        engine->enqueueEvent(makeFxEvent(MaterialPair::RainbowUpgrade));
        engine->enqueueEvent(makeFxEvent(MaterialPair::GimmickCrash));
        engine->enqueueEvent(makeFxEvent(MaterialPair::SakiBareAlert));
        engine->enqueueEvent(makeFxEvent(MaterialPair::ShutterSlam));
        engine->enqueueEvent(makeFxEvent(MaterialPair::PushSlam));
        engine->enqueueEvent(makeFxEvent(MaterialPair::PocketVZone));
        for (int i = 0; i < 20; ++i) {
            engine->enqueueEvent(makeFxEvent(
                MaterialPair::SteelBrassPin,
                static_cast<float>(i) / 20.0f,
                -0.16f + static_cast<float>(i) * 0.016f
            ));
        }

        // Render 3 blocks (~12 ms), then double-trigger FeverFanfare + RainbowUpgrade + GimmickCrash again!
        const RenderStats burst1 = renderAndMeasure(*engine, kBlockFrames * 3);
        engine->enqueueEvent(makeFxEvent(MaterialPair::FeverFanfare));
        engine->enqueueEvent(makeFxEvent(MaterialPair::RainbowUpgrade));
        engine->enqueueEvent(makeFxEvent(MaterialPair::GimmickCrash));
        for (int i = 0; i < 10; ++i) {
            engine->enqueueEvent(makeFxEvent(MaterialPair::AttackerPayout, static_cast<float>(i), 0.126f));
        }

        const RenderStats burst2 = renderAndMeasure(*engine, (kSampleRate * 3) / 2);  // 1.5 s
        const int64_t nonFinite = burst1.nonFinite + burst2.nonFinite;
        const float peak = std::max(burst1.peak, burst2.peak);
        const float rms = burst2.rms();

        VZONE_CHECK(nonFinite == 0);
        VZONE_CHECK(peak < kPeakCeiling);
        VZONE_CHECK(rms > 0.18f);

        if (peak > worstPeak) worstPeak = peak;
        if (rms < minStressRms) minStressRms = rms;
    }

    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] test24VoiceRapidStressAndPeakCeiling (worstPeak=" << worstPeak
              << ", minRms=" << minStressRms << ")\n";
}

void testSharedPtrWeakCallbackLifecycleSafeAfterDestroy() {
    auto engine = std::make_shared<AudioEngine>();
    VZONE_CHECK(engine->start());
    auto proxy = engine->createCallbackProxyForTest();
    std::weak_ptr<AudioEngine> observer = engine;

    VZONE_CHECK(proxy != nullptr);
    VZONE_CHECK(proxy->isEngineAlive());
    VZONE_CHECK(!observer.expired());

    // While alive, callback proxy dispatches safely
    std::vector<float> buf(static_cast<size_t>(kBlockFrames) * 2u, 0.0f);
    VZONE_CHECK(proxy->renderIfAlive(buf.data(), kBlockFrames));
    VZONE_CHECK(proxy->notifyErrorAfterClose());

    // Simulate nativeDestroy(): stop() + reset shared_ptr<AudioEngine>
    engine->stop();
    engine.reset();

    // weak_ptr MUST expire immediately upon destroy
    VZONE_CHECK(observer.expired());
    VZONE_CHECK(!proxy->isEngineAlive());

    // Delayed async Oboe disconnect / error callback after destroy MUST NOT UAF and returns false safely!
    const bool handledAfterDestroy = proxy->notifyErrorAfterClose();
    VZONE_CHECK(!handledAfterDestroy);

    std::fill(buf.begin(), buf.end(), 0.0f);
    const bool renderedAfterDestroy = proxy->renderIfAlive(buf.data(), kBlockFrames);
    VZONE_CHECK(!renderedAfterDestroy);
    for (float s : buf) {
        VZONE_CHECK(s == 0.0f);
    }

    std::cout << "[PASS] testSharedPtrWeakCallbackLifecycleSafeAfterDestroy (expired=true, postDestroyHandled=false)\n";
}

void testModeSwitchContinuityAndFullCycle() {
    // Test live mode transitions 0->1->2->3->0 + full 64-step sweeps on Themes 9..17
    // (including 142 BPM SolarHymn & 132 BPM CyberKruun!)
    float worstDelta = 0.0f;
    float worstPeak = 0.0f;
    for (int32_t theme : {9, 10, 11, 12, 13, 14, 15, 16, 17}) {
        auto engine = std::make_shared<AudioEngine>();
        VZONE_CHECK(engine->start());
        engine->setMachineTheme(theme);
        engine->setBgmTheme(theme);
        engine->setBgmMuted(false);
        engine->setMuted(false);
        engine->setBgmVolume(1.0f);

        const int32_t modes[5] = {0, 1, 2, 3, 0};
        std::vector<float> seg;
        float prevL = 0.0f;
        float prevR = 0.0f;
        for (int m = 0; m < 5; ++m) {
            engine->setBgmMode(modes[m]);
            // First mode sweeps full 64-step sequence (7.4s for 132-134 BPM themes, 6.9s for 140-168 BPM themes); subsequent transitions 0.6s
            const int32_t frames = (m == 0 && (theme == 13 || theme == 15 || theme == 17))
                ? (kSampleRate * 74 / 10)
                : ((m == 0 && (theme == 10 || theme == 11 || theme == 12 || theme == 14 || theme == 16)) ? (kSampleRate * 69 / 10) : (kSampleRate * 6 / 10));
            const RenderStats st = renderAndMeasure(*engine, frames, &seg, prevL, prevR);
            VZONE_CHECK(st.nonFinite == 0);
            VZONE_CHECK(st.peak < kPeakCeiling);
            VZONE_CHECK(st.rms() > 0.07f);
            if (!seg.empty() && m > 0) {
                const float seamDelta = std::max(std::fabs(seg[0] - prevL), std::fabs(seg[1] - prevR));
                if (seamDelta > worstDelta) worstDelta = seamDelta;
            }
            if (st.maxSampleDelta > worstDelta) worstDelta = st.maxSampleDelta;
            if (st.peak > worstPeak) worstPeak = st.peak;
            if (seg.size() >= 2) {
                prevL = seg[seg.size() - 2];
                prevR = seg[seg.size() - 1];
            }
        }
    }
    VZONE_CHECK(worstDelta < 0.35f);
    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testModeSwitchContinuityAndFullCycle (worstPeak=" << worstPeak
              << ", worstDelta=" << worstDelta << ")\n";
}

void testPinPingsAndBallClacksCutThroughPresence() {
    auto engine = std::make_shared<AudioEngine>();
    VZONE_CHECK(engine->start());
    engine->setMachineTheme(0);
    engine->setBgmMuted(true);
    engine->setMuted(false);
    engine->setSfxVolume(1.0f);

    engine->enqueueEvent(makeFxEvent(MaterialPair::SteelBrassPin, 0.5f, -0.05f));
    const RenderStats pinStats = renderAndMeasure(*engine, kSampleRate / 10);  // 100 ms
    VZONE_CHECK(pinStats.nonFinite == 0);
    VZONE_CHECK(pinStats.peak < kPeakCeiling);
    VZONE_CHECK(pinStats.peak >= 0.30f);
    VZONE_CHECK(pinStats.rms() >= 0.020f);
    VZONE_CHECK(pinStats.maxAbsDcOffset() < 0.005f);

    engine->enqueueEvent(makeFxEvent(MaterialPair::SteelSteelBall, 0.7f, +0.05f));
    const RenderStats ballStats = renderAndMeasure(*engine, kSampleRate / 10);  // 100 ms
    VZONE_CHECK(ballStats.nonFinite == 0);
    VZONE_CHECK(ballStats.peak < kPeakCeiling);
    VZONE_CHECK(ballStats.peak >= 0.32f);
    VZONE_CHECK(ballStats.rms() >= 0.020f);
    VZONE_CHECK(ballStats.maxAbsDcOffset() < 0.005f);

    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testPinPingsAndBallClacksCutThroughPresence (pinPeak=" << pinStats.peak
              << ", pinRms=" << pinStats.rms()
              << ", ballPeak=" << ballStats.peak
              << ", ballRms=" << ballStats.rms() << ")\n";
}

void testParlorSandAndReserveUpgradeSfx() {
    auto makeCleanEngine = []() {
        auto eng = std::make_shared<AudioEngine>();
        VZONE_CHECK(eng->start());
        eng->setMachineTheme(16);
        eng->setBgmMuted(true);
        eng->setMuted(false);
        eng->setSfxVolume(1.0f);
        return eng;
    };

    float maxPeak = 0.0f;
    float maxDc = 0.0f;
    float maxDelta = 0.0f;
    auto checkCommon = [&](const RenderStats& st, const char* label) {
        if (st.nonFinite != 0 || st.peak >= kPeakCeiling || st.maxAbsDcOffset() >= 0.005f || st.maxSampleDelta >= 0.35f) {
            std::cerr << "[FAIL] " << label
                      << " nonFinite=" << st.nonFinite
                      << " peak=" << st.peak
                      << " rms=" << st.rms()
                      << " rmsL=" << st.rmsL()
                      << " rmsR=" << st.rmsR()
                      << " maxDelta=" << st.maxSampleDelta
                      << " dc=" << st.maxAbsDcOffset() << "\n";
        }
        VZONE_CHECK(st.nonFinite == 0);
        VZONE_CHECK(st.peak < kPeakCeiling);
        VZONE_CHECK(st.maxAbsDcOffset() < 0.005f);
        VZONE_CHECK(st.maxSampleDelta < 0.35f);
        maxPeak = std::max(maxPeak, st.peak);
        maxDc = std::max(maxDc, st.maxAbsDcOffset());
        maxDelta = std::max(maxDelta, st.maxSampleDelta);
    };

    // 1. BillAcceptWhir (left sand unit x = -0.31f): 280 ms motor whir + stacker clack + dual beep (1850 -> 2480 Hz)
    {
        auto eng = makeCleanEngine();
        eng->enqueueEvent(makeFxEvent(MaterialPair::BillAcceptWhir, 0.5f, -0.31f));
        const RenderStats whirPart = renderAndMeasure(*eng, (kSampleRate * 28) / 100);  // 0..280 ms
        const RenderStats beepPart = renderAndMeasure(*eng, (kSampleRate * 24) / 100);  // 280..520 ms
        checkCommon(whirPart, "BillAcceptWhir/whir");
        checkCommon(beepPart, "BillAcceptWhir/beep");
        VZONE_CHECK(whirPart.rms() > 0.03f);
        VZONE_CHECK(beepPart.rms() > 0.03f);
        VZONE_CHECK(whirPart.rmsL() > whirPart.rmsR() * 4.0f);
        VZONE_CHECK(beepPart.rmsL() > beepPart.rmsR() * 4.0f);
    }

    // 2. IcCardSlide insert (1.0f) & eject (0.0f) panned to left sand unit (x = -0.31f)
    std::vector<float> icInsertBuf;
    std::vector<float> icEjectBuf;
    {
        auto engIns = makeCleanEngine();
        engIns->enqueueEvent(makeFxEvent(MaterialPair::IcCardSlide, 1.0f, -0.31f));
        const RenderStats insSt = renderAndMeasure(*engIns, (kSampleRate * 42) / 100, &icInsertBuf);
        checkCommon(insSt, "IcCardSlide/insert");
        VZONE_CHECK(insSt.rms() > 0.03f);
        VZONE_CHECK(insSt.rmsL() > insSt.rmsR() * 4.0f);

        auto engEj = makeCleanEngine();
        engEj->enqueueEvent(makeFxEvent(MaterialPair::IcCardSlide, 0.0f, -0.31f));
        const RenderStats ejSt = renderAndMeasure(*engEj, (kSampleRate * 42) / 100, &icEjectBuf);
        checkCommon(ejSt, "IcCardSlide/eject");
        VZONE_CHECK(ejSt.rms() > 0.03f);
        VZONE_CHECK(ejSt.rmsL() > ejSt.rmsR() * 4.0f);

        double diffSq = 0.0;
        for (size_t i = 0; i < icInsertBuf.size(); ++i) {
            const double d = static_cast<double>(icInsertBuf[i]) - static_cast<double>(icEjectBuf[i]);
            diffSq += d * d;
        }
        const float diffRms = static_cast<float>(std::sqrt(diffSq / static_cast<double>(icInsertBuf.size())));
        VZONE_CHECK(diffRms > 0.03f);
    }

    // 3. BallTrayDispense (520 ms metallic shower, left-center x = -0.18f)
    {
        auto eng = makeCleanEngine();
        eng->enqueueEvent(makeFxEvent(MaterialPair::BallTrayDispense, 0.5f, -0.18f));
        const RenderStats traySt = renderAndMeasure(*eng, (kSampleRate * 56) / 100);
        checkCommon(traySt, "BallTrayDispense");
        VZONE_CHECK(traySt.rms() > 0.03f);
        VZONE_CHECK(traySt.rmsL() > traySt.rmsR() * 1.4f);
    }

    // 4. StaffCallChime (warm parlor major-third "ピン・ポーン♪", centered x = 0.0f)
    {
        auto eng = makeCleanEngine();
        eng->enqueueEvent(makeFxEvent(MaterialPair::StaffCallChime, 0.5f, 0.0f));
        const RenderStats pingSt = renderAndMeasure(*eng, (kSampleRate * 22) / 100);  // 0..220 ms "ピン"
        const RenderStats pongSt = renderAndMeasure(*eng, (kSampleRate * 74) / 100);  // 220..960 ms "ポーン♪"
        checkCommon(pingSt, "StaffCallChime/ping");
        checkCommon(pongSt, "StaffCallChime/pong");
        VZONE_CHECK(pingSt.rms() > 0.03f);
        VZONE_CHECK(pongSt.rms() > 0.03f);
        VZONE_CHECK(std::fabs(pongSt.rmsL() - pongSt.rmsR()) < 0.02f);
    }

    // 5. ReserveUpgrade (tier 0.0 Green -> 0.5 Red -> 1.0 Gold/Rainbow, ascending crystalline prism arpeggio)
    {
        std::vector<float> tier0Buf;
        std::vector<float> tier1Buf;
        for (int t = 0; t < 3; ++t) {
            const float tier = static_cast<float>(t) * 0.5f;
            auto eng = makeCleanEngine();
            eng->enqueueEvent(makeFxEvent(MaterialPair::ReserveUpgrade, tier, 0.0f));
            std::vector<float>* capture = (t == 0) ? &tier0Buf : ((t == 2) ? &tier1Buf : nullptr);
            const RenderStats upSt = renderAndMeasure(*eng, (kSampleRate * 72) / 100, capture);
            checkCommon(upSt, "ReserveUpgrade");
            VZONE_CHECK(upSt.rms() > 0.04f);
        }
        double diffSq = 0.0;
        for (size_t i = 0; i < tier0Buf.size(); ++i) {
            const double d = static_cast<double>(tier0Buf[i]) - static_cast<double>(tier1Buf[i]);
            diffSq += d * d;
        }
        const float tierDiffRms = static_cast<float>(std::sqrt(diffSq / static_cast<double>(tier0Buf.size())));
        VZONE_CHECK(tierDiffRms > 0.03f);
    }

    // 6. Simultaneous full-volume parlor stress (all 5 new SFX + Rush BGM on SolarHymn & CyberKruun)
    for (int32_t theme : {16, 17}) {
        auto eng = std::make_shared<AudioEngine>();
        VZONE_CHECK(eng->start());
        eng->setMachineTheme(theme);
        eng->setBgmTheme(theme);
        eng->setBgmMode(3);
        eng->setBgmMuted(false);
        eng->setMuted(false);
        eng->setBgmVolume(1.5f);
        eng->setSfxVolume(1.5f);
        eng->enqueueEvent(makeFxEvent(MaterialPair::BillAcceptWhir, 0.5f, -0.31f));
        eng->enqueueEvent(makeFxEvent(MaterialPair::IcCardSlide, 1.0f, -0.31f));
        eng->enqueueEvent(makeFxEvent(MaterialPair::BallTrayDispense, 0.5f, -0.18f));
        eng->enqueueEvent(makeFxEvent(MaterialPair::StaffCallChime, 0.5f, 0.0f));
        eng->enqueueEvent(makeFxEvent(MaterialPair::ReserveUpgrade, 1.0f, 0.0f));
        const RenderStats burst = renderAndMeasure(*eng, kSampleRate);
        VZONE_CHECK(burst.nonFinite == 0);
        VZONE_CHECK(burst.peak < kPeakCeiling);
        maxPeak = std::max(maxPeak, burst.peak);
    }

    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testParlorSandAndReserveUpgradeSfx (5 SFX + insert/eject + 3 reserve tiers + stress"
              << ", maxPeak=" << maxPeak
              << ", maxDelta=" << maxDelta
              << ", maxDc=" << maxDc << ")\n";
}

}  // namespace

int main() {
    testAll18ThemesAnd4BgmModes();
    testAllSignatureFxAcrossAll18Themes();
    testMuteEpochExactSilenceAndNoZombieReplay();
    testDecoupledMachineSfxVsBgmThemeAndVolumeMixers();
    test24VoiceRapidStressAndPeakCeiling();
    testSharedPtrWeakCallbackLifecycleSafeAfterDestroy();
    testModeSwitchContinuityAndFullCycle();
    testPinPingsAndBallClacksCutThroughPresence();
    testParlorSandAndReserveUpgradeSfx();
    std::cout << "ALL 9/9 VZONE HOST AUDIO & LIFECYCLE REGRESSION TESTS PASSED!\n";
    return 0;
}
