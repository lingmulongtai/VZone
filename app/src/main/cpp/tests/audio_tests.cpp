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

void testAll22ThemesAnd4BgmModes() {
    constexpr int32_t kNumThemes = kMachineThemeCount;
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
                // Genuine Tokyo parlor loudness on BONUS & RUSH across all 22 themes (strictly >= 0.08, targeting 0.20..0.32!)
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

    VZONE_CHECK(comboCount == kNumThemes * kNumModes);
    VZONE_CHECK(modeMinRms[2] >= 0.08f && modeMinRms[3] >= 0.08f);
    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testAll23ThemesAnd4BgmModes (" << comboCount << "/" << (kNumThemes * kNumModes) << " combos"
              << ", maxPeak=" << globalMaxPeak
              << ", IDLE=[" << modeMinRms[0] << ".." << modeMaxRms[0] << "]"
              << ", REACH=[" << modeMinRms[1] << ".." << modeMaxRms[1] << "]"
              << ", BONUS=[" << modeMinRms[2] << ".." << modeMaxRms[2] << "]"
              << ", RUSH=[" << modeMinRms[3] << ".." << modeMaxRms[3] << "]"
              << ", minRms=" << globalMinRms << " [t" << minRmsTheme << "/m" << minRmsMode << "]"
              << ", maxDelta=" << globalMaxDelta << " [t" << worstDeltaTheme << "/m" << worstDeltaMode << "]"
              << ", maxDc=" << globalMaxDc << ")\n";
}

void testAllSignatureFxAcrossAll22Themes() {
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

    for (int32_t theme = 0; theme < kMachineThemeCount; ++theme) {
        for (const auto& fx : fxCases) {
            auto engine = std::make_shared<AudioEngine>();
            VZONE_CHECK(engine->start());
            engine->setMachineTheme(theme);
            engine->setBgmMuted(true);
            engine->setParlorAmbienceEnabled(false);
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

    VZONE_CHECK(comboCount == kMachineThemeCount * 10);
    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testAllSignatureFxAcrossAll23Themes (" << comboCount << "/" << (kMachineThemeCount * 10) << " combos"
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
    //    Mute BGM & disable parlor ambience so ONLY SFX can produce output, launch delayed FeverFanfare + pre-pulse GimmickCrash,
    //    then fire setMuted(true) + setMuted(false) BETWEEN audio callbacks -> ZERO zombie replay!
    engine->setMuted(false);
    engine->setBgmMuted(true);
    engine->setParlorAmbienceEnabled(false);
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

    // A. Independent volume mixers on decoupled (machineTheme=21, bgmTheme=5) + strict 0..21 clamping (-1 follow preserved!)
    auto engine = std::make_shared<AudioEngine>();
    VZONE_CHECK(engine->start());
    engine->setParlorAmbienceEnabled(false);
    engine->setMachineTheme(99);
    VZONE_CHECK(engine->machineTheme() == kMachineThemeTelemetryProtocol);
    engine->setMachineTheme(-3);
    VZONE_CHECK(engine->machineTheme() == 0);
    engine->setBgmTheme(99);
    VZONE_CHECK(engine->bgmTheme() == kMachineThemeTelemetryProtocol);
    engine->setBgmTheme(-5);
    VZONE_CHECK(engine->bgmTheme() == -1);
    engine->setMachineTheme(kMachineThemeGoldTowerDestiny);
    engine->setBgmTheme(5);
    engine->setBgmMode(2);
    engine->setBgmMuted(false);
    engine->setMuted(false);
    VZONE_CHECK(engine->machineTheme() == kMachineThemeGoldTowerDestiny);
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
        eng->setParlorAmbienceEnabled(false);
        eng->setMachineTheme(kMachineThemeGoldTowerDestiny);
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

    // B. Prove machineTheme=19 SFX is unaffected by bgmTheme=5 (differs from machineTheme=5 SFX)
    auto sfxTheme5 = std::make_shared<AudioEngine>();
    VZONE_CHECK(sfxTheme5->start());
    sfxTheme5->setParlorAmbienceEnabled(false);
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

    // C. Prove bgmTheme=5 overrides BGM away from machineTheme=21 (differs from bgmTheme=-1 follow)
    auto bgmFollow21 = std::make_shared<AudioEngine>();
    VZONE_CHECK(bgmFollow21->start());
    bgmFollow21->setParlorAmbienceEnabled(false);
    bgmFollow21->setMachineTheme(kMachineThemeGoldTowerDestiny);
    bgmFollow21->setBgmTheme(-1);
    bgmFollow21->setBgmMode(2);
    bgmFollow21->setBgmVolume(1.0f);
    bgmFollow21->setSfxVolume(0.0f);
    renderAndMeasure(*bgmFollow21, kSettleFrames);
    std::vector<float> bgmFollow21Buf;
    renderAndMeasure(*bgmFollow21, kMeasureFrames, &bgmFollow21Buf);

    double bgmDiffSq = 0.0;
    for (size_t i = 0; i < bgmRefBuf.size(); ++i) {
        const double d = static_cast<double>(bgmRefBuf[i]) - static_cast<double>(bgmFollow21Buf[i]);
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
    const int32_t stressThemes[13] = {9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21};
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
        engine->setParlorAmbienceEnabled(true);
        engine->setBgmVolume(1.5f);
        engine->setSfxVolume(1.5f);
        engine->setKruunOrbitalSpeed(1.2f);

        // Rapid double-trigger ZenkaitenFanfare + FeverFanfare + RainbowUpgrade + GimmickCrash + collision storm!
        engine->enqueueEvent(makeFxEvent(MaterialPair::ZenkaitenFanfare));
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
    // Test live mode transitions 0->1->2->3->0 + full 64-step sweeps on Themes 9..21
    // (including 148 BPM ChronosOverdrive & 138 BPM GoldTowerDestiny!)
    float worstDelta = 0.0f;
    float worstPeak = 0.0f;
    for (int32_t theme : {9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21}) {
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
            // First mode sweeps full 64-step sequence (7.4s for 132-138 BPM themes, 6.9s for 140-168 BPM themes); subsequent transitions 0.6s
            const int32_t frames = (m == 0 && (theme == 13 || theme == 15 || theme == 17 || theme == 19 || theme == 21))
                ? (kSampleRate * 74 / 10)
                : ((m == 0 && (theme == 10 || theme == 11 || theme == 12 || theme == 14 || theme == 16 || theme == 18 || theme == 20)) ? (kSampleRate * 69 / 10) : (kSampleRate * 6 / 10));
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
    engine->setParlorAmbienceEnabled(false);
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
        eng->setParlorAmbienceEnabled(false);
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

    // 6. Simultaneous full-volume parlor stress (all 5 new SFX + Rush BGM on Themes 16..21)
    for (int32_t theme : {16, 17, 18, 19, 20, 21}) {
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

void testZenkaitenFanfareSymphonicArc() {
    // Test 10: Dedicated 2.6s symphonic orchestral ZenkaitenFanfare verification
    auto eng = std::make_shared<AudioEngine>();
    VZONE_CHECK(eng->start());
    eng->setMachineTheme(18);
    eng->setBgmMuted(true);
    eng->setParlorAmbienceEnabled(false);
    eng->setMuted(false);
    eng->setSfxVolume(1.0f);

    eng->enqueueEvent(makeFxEvent(MaterialPair::ZenkaitenFanfare, 0.5f, 0.0f));

    std::vector<float> s1Buf;
    std::vector<float> s2Buf;
    std::vector<float> s3Buf;
    // Stage 1 (0.00..0.50 s): Celestial opening sub pedal + golden harp/bell ascending arpeggio
    const RenderStats st1 = renderAndMeasure(*eng, (kSampleRate * 50) / 100, &s1Buf);
    // Stage 2 (0.50..1.05 s): Rising arpeggio + timpani roll + warm harmonic brass swell
    const float p1L = s1Buf.size() >= 2 ? s1Buf[s1Buf.size() - 2] : 0.0f;
    const float p1R = s1Buf.size() >= 2 ? s1Buf[s1Buf.size() - 1] : 0.0f;
    const RenderStats st2 = renderAndMeasure(*eng, (kSampleRate * 55) / 100, &s2Buf, p1L, p1R);
    // Stage 3 (1.05..2.60 s): Radiant Dmaj7 / octave symphonic climax chord & cathedral bell halo
    const float p2L = s2Buf.size() >= 2 ? s2Buf[s2Buf.size() - 2] : 0.0f;
    const float p2R = s2Buf.size() >= 2 ? s2Buf[s2Buf.size() - 1] : 0.0f;
    const RenderStats st3 = renderAndMeasure(*eng, (kSampleRate * 155) / 100, &s3Buf, p2L, p2R);
    // Post-tail settle (2.60..2.90 s): must decay cleanly to near-silence with zero clicks!
    renderAndMeasure(*eng, (kSampleRate * 10) / 100);
    const RenderStats tail = renderAndMeasure(*eng, (kSampleRate * 20) / 100);

    const float peak = std::max(st1.peak, std::max(st2.peak, st3.peak));
    const float maxDc = std::max(st1.maxAbsDcOffset(), std::max(st2.maxAbsDcOffset(), st3.maxAbsDcOffset()));
    const float maxDelta = std::max(st1.maxSampleDelta, std::max(st2.maxSampleDelta, st3.maxSampleDelta));

    VZONE_CHECK(st1.nonFinite == 0 && st2.nonFinite == 0 && st3.nonFinite == 0 && tail.nonFinite == 0);
    VZONE_CHECK(peak < kPeakCeiling);
    VZONE_CHECK(maxDc < 0.005f);
    VZONE_CHECK(maxDelta < 0.35f);
    VZONE_CHECK(st1.rms() >= 0.06f);
    VZONE_CHECK(st2.rms() >= 0.07f);
    VZONE_CHECK(st3.rms() >= 0.08f);
    VZONE_CHECK(st3.rmsL() >= 0.06f && st3.rmsR() >= 0.06f);
    VZONE_CHECK(tail.peak < 1e-4f);

    // Confirm genuine wide stereo symphonic field (L != R)
    double stereoDiffSq = 0.0;
    const size_t stereoFrames = s3Buf.size() / 2;
    for (size_t f = 0; f < stereoFrames; ++f) {
        const double d = static_cast<double>(s3Buf[f * 2]) - static_cast<double>(s3Buf[f * 2 + 1]);
        stereoDiffSq += d * d;
    }
    const float stereoDiffRms = static_cast<float>(std::sqrt(stereoDiffSq / static_cast<double>(stereoFrames)));
    VZONE_CHECK(stereoDiffRms > 0.015f);

    // Double-trigger ZenkaitenFanfare under max-volume Rush BGM + ParlorAmbience on Themes 18..21
    float stressPeak = peak;
    for (int32_t theme : {18, 19, 20, 21}) {
        auto sEng = std::make_shared<AudioEngine>();
        VZONE_CHECK(sEng->start());
        sEng->setMachineTheme(theme);
        sEng->setBgmTheme(theme);
        sEng->setBgmMode(3);
        sEng->setBgmMuted(false);
        sEng->setParlorAmbienceEnabled(true);
        sEng->setMuted(false);
        sEng->setBgmVolume(1.5f);
        sEng->setSfxVolume(1.5f);
        sEng->enqueueEvent(makeFxEvent(MaterialPair::ZenkaitenFanfare));
        renderAndMeasure(*sEng, kBlockFrames * 6);
        sEng->enqueueEvent(makeFxEvent(MaterialPair::ZenkaitenFanfare));
        const RenderStats stStress = renderAndMeasure(*sEng, (kSampleRate * 16) / 10);
        VZONE_CHECK(stStress.nonFinite == 0);
        VZONE_CHECK(stStress.peak < kPeakCeiling);
        VZONE_CHECK(stStress.maxAbsDcOffset() < 0.005f);
        stressPeak = std::max(stressPeak, stStress.peak);
    }

    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testZenkaitenFanfareSymphonicArc (s1Rms=" << st1.rms()
              << ", s2Rms=" << st2.rms()
              << ", s3Rms=" << st3.rms()
              << ", stereoDiffRms=" << stereoDiffRms
              << ", tailPeak=" << tail.peak
              << ", peak=" << peak
              << ", stressPeak=" << stressPeak
              << ", maxDelta=" << maxDelta
              << ", maxDc=" << maxDc << ")\n";
}

void testParlorAmbienceToggleAndSilenceFreeze() {
    // Test 11: Procedural Real-Parlor Hall Ambience Layer toggle, SilenceFreeze fade, stereo width & sfxVolume scaling
    auto eng = std::make_shared<AudioEngine>();
    VZONE_CHECK(eng->start());
    VZONE_CHECK(eng->isParlorAmbienceEnabled());

    eng->setMachineTheme(19);
    eng->setBgmMuted(true);
    eng->setBgmMode(0);
    eng->setMuted(false);
    eng->setSfxVolume(1.0f);

    // 1. Settle 100 ms fade-in, then measure 2.0 s solo ParlorAmbience (BGM muted)
    renderAndMeasure(*eng, kSampleRate / 10);
    std::vector<float> ambBuf;
    const RenderStats ambOn = renderAndMeasure(*eng, kSampleRate * 2, &ambBuf);
    const float ambRms = ambOn.rms();
    VZONE_CHECK(ambOn.nonFinite == 0);
    VZONE_CHECK(ambOn.peak < kPeakCeiling);
    VZONE_CHECK(ambRms >= 0.014f && ambRms <= 0.032f);
    VZONE_CHECK(ambOn.rmsL() >= 0.012f && ambOn.rmsR() >= 0.012f);
    VZONE_CHECK(ambOn.maxSampleDelta < 0.15f);
    VZONE_CHECK(ambOn.maxAbsDcOffset() < 0.005f);

    // Confirm genuine stereo parlor field (decorrelated murmur + stereo-panned distant neighbor pings)
    double lrDiffSq = 0.0;
    const size_t ambFrames = ambBuf.size() / 2;
    for (size_t f = 0; f < ambFrames; ++f) {
        const double d = static_cast<double>(ambBuf[f * 2]) - static_cast<double>(ambBuf[f * 2 + 1]);
        lrDiffSq += d * d;
    }
    const float lrDiffRms = static_cast<float>(std::sqrt(lrDiffSq / static_cast<double>(ambFrames)));
    VZONE_CHECK(lrDiffRms > 0.008f);

    // 2. Toggle ParlorAmbience OFF -> smooth click-free fade to near-silence!
    const float lastOnL = ambBuf.size() >= 2 ? ambBuf[ambBuf.size() - 2] : 0.0f;
    const float lastOnR = ambBuf.size() >= 2 ? ambBuf[ambBuf.size() - 1] : 0.0f;
    eng->setParlorAmbienceEnabled(false);
    VZONE_CHECK(!eng->isParlorAmbienceEnabled());
    const RenderStats fadeOff = renderAndMeasure(*eng, kSampleRate / 20, nullptr, lastOnL, lastOnR);  // 50 ms
    VZONE_CHECK(fadeOff.nonFinite == 0);
    VZONE_CHECK(fadeOff.maxSampleDelta < 0.15f);
    const RenderStats steadyOff = renderAndMeasure(*eng, kSampleRate / 2);  // 500 ms
    VZONE_CHECK(steadyOff.nonFinite == 0);
    VZONE_CHECK(steadyOff.peak < 1e-4f);

    // 3. Re-enable ParlorAmbience -> smoothly recovers!
    eng->setParlorAmbienceEnabled(true);
    VZONE_CHECK(eng->isParlorAmbienceEnabled());
    renderAndMeasure(*eng, kSampleRate / 10);
    std::vector<float> reEnabledBuf;
    const RenderStats reEnabled = renderAndMeasure(*eng, kSampleRate / 2, &reEnabledBuf);
    VZONE_CHECK(reEnabled.nonFinite == 0);
    VZONE_CHECK(reEnabled.rms() >= 0.014f && reEnabled.rms() <= 0.032f);

    // 4. Enter BgmMode::SilenceFreeze (4) -> smoothly fades ambience to near-silence!
    const float preFreezeL = reEnabledBuf.size() >= 2 ? reEnabledBuf[reEnabledBuf.size() - 2] : 0.0f;
    const float preFreezeR = reEnabledBuf.size() >= 2 ? reEnabledBuf[reEnabledBuf.size() - 1] : 0.0f;
    eng->setBgmMode(static_cast<int32_t>(BgmMode::SilenceFreeze));
    const RenderStats freezeFade = renderAndMeasure(*eng, kSampleRate / 20, nullptr, preFreezeL, preFreezeR);
    VZONE_CHECK(freezeFade.nonFinite == 0);
    VZONE_CHECK(freezeFade.maxSampleDelta < 0.15f);
    const RenderStats freezeSilent = renderAndMeasure(*eng, kSampleRate / 2);
    VZONE_CHECK(freezeSilent.nonFinite == 0);
    VZONE_CHECK(freezeSilent.peak < 1e-4f);

    // 5. Exit SilenceFreeze -> smoothly returns; sfxVolume = 0.0f silences cleanly!
    eng->setBgmMode(static_cast<int32_t>(BgmMode::Idle));
    renderAndMeasure(*eng, kSampleRate / 10);
    const RenderStats postFreeze = renderAndMeasure(*eng, kSampleRate / 2);
    VZONE_CHECK(postFreeze.nonFinite == 0);
    VZONE_CHECK(postFreeze.rms() >= 0.014f && postFreeze.rms() <= 0.032f);

    eng->setSfxVolume(0.0f);
    renderAndMeasure(*eng, kSampleRate / 20);
    const RenderStats sfxZero = renderAndMeasure(*eng, kSampleRate / 2);
    VZONE_CHECK(sfxZero.nonFinite == 0);
    VZONE_CHECK(sfxZero.peak < 1e-4f);

    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testParlorAmbienceToggleAndSilenceFreeze (onRms=" << ambRms
              << ", lrDiffRms=" << lrDiffRms
              << ", offPeak=" << steadyOff.peak
              << ", freezePeak=" << freezeSilent.peak
              << ", sfx0Peak=" << sfxZero.peak
              << ", fadeDelta=" << std::max(fadeOff.maxSampleDelta, freezeFade.maxSampleDelta) << ")\n";
}

void testStepUpChime4TiersAndBumperKick() {
    // Test 12: Verify all 4 Step-Up levels (0.25, 0.50, 0.75, 1.00) produce distinct escalating RMS &
    // high-frequency spectral energy, BumperKick produces crisp transient punch & stereo pan, zero clipping
    // (< 0.9995f), zero DC (< 0.005f), and zero tail leak!
    auto makeCleanEngine = []() {
        auto eng = std::make_shared<AudioEngine>();
        VZONE_CHECK(eng->start());
        eng->setMachineTheme(kMachineThemeChronosOverdrive);
        eng->setBgmMuted(true);
        eng->setParlorAmbienceEnabled(false);
        eng->setMuted(false);
        eng->setSfxVolume(1.0f);
        return eng;
    };

    auto computeHfSpectralEnergy = [](const std::vector<float>& interleaved) {
        if (interleaved.size() < 4) return 0.0f;
        const size_t frames = interleaved.size() / 2;
        double sumDiffSq = 0.0;
        for (size_t f = 1; f < frames; ++f) {
            const double dL = static_cast<double>(interleaved[f * 2 + 0]) - static_cast<double>(interleaved[(f - 1) * 2 + 0]);
            const double dR = static_cast<double>(interleaved[f * 2 + 1]) - static_cast<double>(interleaved[(f - 1) * 2 + 1]);
            sumDiffSq += dL * dL + dR * dR;
        }
        return static_cast<float>(std::sqrt(sumDiffSq / static_cast<double>((frames - 1) * 2)));
    };

    auto computeDiffRms = [](const std::vector<float>& a, const std::vector<float>& b) {
        const size_t n = std::min(a.size(), b.size());
        if (n == 0) return 0.0f;
        double sumSq = 0.0;
        for (size_t i = 0; i < n; ++i) {
            const double d = static_cast<double>(a[i]) - static_cast<double>(b[i]);
            sumSq += d * d;
        }
        return static_cast<float>(std::sqrt(sumSq / static_cast<double>(n)));
    };

    float maxPeak = 0.0f;
    float maxDc = 0.0f;
    float maxDelta = 0.0f;
    float maxTailPeak = 0.0f;

    // 1. StepUpChime 4-tier escalation (0.25 -> 0.50 -> 0.75 -> 1.00)
    const float levels[4] = {0.25f, 0.50f, 0.75f, 1.00f};
    float tierRms[4] = {0.0f, 0.0f, 0.0f, 0.0f};
    float tierHf[4] = {0.0f, 0.0f, 0.0f, 0.0f};
    std::vector<float> tierBufs[4];

    constexpr int32_t kStepUpWindowFrames = (kSampleRate * 68) / 100;  // 680 ms spans all 4 tiers identically
    for (int t = 0; t < 4; ++t) {
        auto eng = makeCleanEngine();
        eng->triggerStepUpChime(levels[t]);
        const RenderStats st = renderAndMeasure(*eng, kStepUpWindowFrames, &tierBufs[t]);
        // Settle DC blocker (120 ms) then verify zero tail leak (200 ms)
        renderAndMeasure(*eng, (kSampleRate * 12) / 100);
        const RenderStats tail = renderAndMeasure(*eng, (kSampleRate * 20) / 100);

        VZONE_CHECK(st.nonFinite == 0 && tail.nonFinite == 0);
        VZONE_CHECK(st.peak < kPeakCeiling);
        VZONE_CHECK(st.maxAbsDcOffset() < 0.005f);
        VZONE_CHECK(st.maxSampleDelta < 0.35f);
        VZONE_CHECK(tail.peak < 1e-4f);

        tierRms[t] = st.rms();
        tierHf[t] = computeHfSpectralEnergy(tierBufs[t]);
        VZONE_CHECK(tierRms[t] > 0.025f);
        VZONE_CHECK(tierHf[t] > 0.004f);

        maxPeak = std::max(maxPeak, st.peak);
        maxDc = std::max(maxDc, st.maxAbsDcOffset());
        maxDelta = std::max(maxDelta, st.maxSampleDelta);
        maxTailPeak = std::max(maxTailPeak, tail.peak);
    }

    // Strictly escalating RMS energy and high-frequency spectral richness across SU1 < SU2 < SU3 < SU4!
    for (int t = 0; t < 3; ++t) {
        if (!(tierRms[t + 1] > tierRms[t] * 1.15f && tierHf[t + 1] > tierHf[t] * 1.10f)) {
            std::cerr << "[FAIL] StepUpChime escalation tier " << t << "->" << (t + 1)
                      << " rms=" << tierRms[t] << "->" << tierRms[t + 1]
                      << " hf=" << tierHf[t] << "->" << tierHf[t + 1] << "\n";
        }
        VZONE_CHECK(tierRms[t + 1] > tierRms[t] * 1.15f);
        VZONE_CHECK(tierHf[t + 1] > tierHf[t] * 1.10f);
        VZONE_CHECK(computeDiffRms(tierBufs[t], tierBufs[t + 1]) > 0.04f);
    }

    // Also verify enqueueEvent(MaterialPair::StepUpChime) parity with triggerStepUpChime()
    {
        auto engEv = makeCleanEngine();
        engEv->enqueueEvent(makeFxEvent(MaterialPair::StepUpChime, 0.75f, 0.0f));
        std::vector<float> evBuf;
        const RenderStats evSt = renderAndMeasure(*engEv, kStepUpWindowFrames, &evBuf);
        VZONE_CHECK(evSt.nonFinite == 0 && evSt.peak < kPeakCeiling);
        VZONE_CHECK(std::fabs(evSt.rms() - tierRms[2]) < 1e-4f);
    }

    // 2. BumperKick (collision-driven Left/Right pan + direct 0-arg triggerBumperKick() center punch)
    float bumperPunchPeak = 0.0f;
    float leftPanRatio = 0.0f;
    float rightPanRatio = 0.0f;
    {
        // Left bumper collision (x = -0.15 m)
        auto engL = makeCleanEngine();
        engL->enqueueEvent(makeFxEvent(MaterialPair::BumperKick, 0.5f, -0.15f));
        const RenderStats punchL = renderAndMeasure(*engL, (kSampleRate * 25) / 1000);   // First 25 ms transient punch
        const RenderStats bodyL = renderAndMeasure(*engL, (kSampleRate * 225) / 1000);   // 25..250 ms metallic bell ring
        renderAndMeasure(*engL, (kSampleRate * 12) / 100);
        const RenderStats tailL = renderAndMeasure(*engL, (kSampleRate * 18) / 100);

        VZONE_CHECK(punchL.nonFinite == 0 && bodyL.nonFinite == 0 && tailL.nonFinite == 0);
        VZONE_CHECK(punchL.peak < kPeakCeiling && bodyL.peak < kPeakCeiling);
        VZONE_CHECK(punchL.peak >= 0.35f);
        VZONE_CHECK(punchL.rms() >= 0.10f);
        VZONE_CHECK(bodyL.rms() >= 0.04f);
        VZONE_CHECK(punchL.rmsL() > punchL.rmsR() * 3.0f);
        VZONE_CHECK(bodyL.rmsL() > bodyL.rmsR() * 3.0f);
        const double fullFramesL = static_cast<double>((punchL.totalSamples + bodyL.totalSamples) / 2);
        const float fullDcL = static_cast<float>(std::max(
            std::fabs((punchL.sumL + bodyL.sumL) / fullFramesL),
            std::fabs((punchL.sumR + bodyL.sumR) / fullFramesL)
        ));
        VZONE_CHECK(fullDcL < 0.005f);
        VZONE_CHECK(punchL.maxSampleDelta < 0.35f && bodyL.maxSampleDelta < 0.35f);
        VZONE_CHECK(tailL.peak < 1e-4f);

        bumperPunchPeak = punchL.peak;
        leftPanRatio = punchL.rmsL() / std::max(1e-6f, punchL.rmsR());
        maxPeak = std::max(maxPeak, std::max(punchL.peak, bodyL.peak));
        maxDc = std::max(maxDc, fullDcL);
        maxDelta = std::max(maxDelta, std::max(punchL.maxSampleDelta, bodyL.maxSampleDelta));
        maxTailPeak = std::max(maxTailPeak, tailL.peak);

        // Right bumper direct triggerBumperKick(+0.15f, 3.0f)
        auto engR = makeCleanEngine();
        engR->triggerBumperKick(+0.15f, 3.0f);
        const RenderStats fullR = renderAndMeasure(*engR, (kSampleRate * 25) / 100);
        renderAndMeasure(*engR, (kSampleRate * 12) / 100);
        const RenderStats tailR = renderAndMeasure(*engR, (kSampleRate * 18) / 100);

        VZONE_CHECK(fullR.nonFinite == 0 && tailR.nonFinite == 0);
        VZONE_CHECK(fullR.peak < kPeakCeiling && fullR.peak >= 0.35f);
        VZONE_CHECK(fullR.rmsR() > fullR.rmsL() * 3.0f);
        VZONE_CHECK(fullR.maxAbsDcOffset() < 0.005f);
        VZONE_CHECK(fullR.maxSampleDelta < 0.35f);
        VZONE_CHECK(tailR.peak < 1e-4f);

        rightPanRatio = fullR.rmsR() / std::max(1e-6f, fullR.rmsL());
        maxPeak = std::max(maxPeak, fullR.peak);
        maxDc = std::max(maxDc, fullR.maxAbsDcOffset());
        maxDelta = std::max(maxDelta, fullR.maxSampleDelta);
        maxTailPeak = std::max(maxTailPeak, tailR.peak);

        // Center direct 0-arg triggerBumperKick()
        auto engC = makeCleanEngine();
        engC->triggerBumperKick();
        const RenderStats fullC = renderAndMeasure(*engC, (kSampleRate * 25) / 100);
        renderAndMeasure(*engC, (kSampleRate * 12) / 100);
        const RenderStats tailC = renderAndMeasure(*engC, (kSampleRate * 18) / 100);
        VZONE_CHECK(fullC.nonFinite == 0 && tailC.nonFinite == 0);
        VZONE_CHECK(fullC.peak < kPeakCeiling && fullC.peak >= 0.30f);
        VZONE_CHECK(std::fabs(fullC.rmsL() - fullC.rmsR()) < 0.015f);
        VZONE_CHECK(fullC.maxAbsDcOffset() < 0.005f);
        VZONE_CHECK(tailC.peak < 1e-4f);
    }

    // 3. Mute suppression & max-volume Rush BGM stress on Themes 20 & 21
    {
        auto mEng = makeCleanEngine();
        mEng->setMuted(true);
        renderAndMeasure(*mEng, kBlockFrames * 2);
        mEng->triggerStepUpChime(1.0f);
        mEng->triggerBumperKick(0.0f, 3.0f);
        const RenderStats mutedSt = renderAndMeasure(*mEng, kSampleRate / 2);
        VZONE_CHECK(mutedSt.nonFinite == 0 && mutedSt.peak == 0.0f);
    }
    for (int32_t theme : {kMachineThemeChronosOverdrive, kMachineThemeGoldTowerDestiny}) {
        auto sEng = std::make_shared<AudioEngine>();
        VZONE_CHECK(sEng->start());
        sEng->setMachineTheme(theme);
        sEng->setBgmTheme(theme);
        sEng->setBgmMode(3);
        sEng->setBgmMuted(false);
        sEng->setParlorAmbienceEnabled(true);
        sEng->setMuted(false);
        sEng->setBgmVolume(1.5f);
        sEng->setSfxVolume(1.5f);
        sEng->triggerStepUpChime(1.0f);
        sEng->triggerBumperKick(-0.14f, 3.5f);
        sEng->triggerBumperKick(+0.14f, 3.5f);
        const RenderStats stressSt = renderAndMeasure(*sEng, kSampleRate);
        VZONE_CHECK(stressSt.nonFinite == 0);
        VZONE_CHECK(stressSt.peak < kPeakCeiling);
        VZONE_CHECK(stressSt.maxAbsDcOffset() < 0.005f);
        maxPeak = std::max(maxPeak, stressSt.peak);
    }

    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testStepUpChime4TiersAndBumperKick (SU_RMS=["
              << tierRms[0] << "<" << tierRms[1] << "<" << tierRms[2] << "<" << tierRms[3]
              << "], SU_HF=["
              << tierHf[0] << "<" << tierHf[1] << "<" << tierHf[2] << "<" << tierHf[3]
              << "], bumperPunchPeak=" << bumperPunchPeak
              << ", panL=" << leftPanRatio << "x, panR=" << rightPanRatio << "x"
              << ", maxPeak=" << maxPeak
              << ", maxDelta=" << maxDelta
              << ", maxDc=" << maxDc
              << ", maxTail=" << maxTailPeak << ")\n";
}

void testTelemetryMicrosoundIdmAndGlitchSfx() {
    auto makeCleanTelemetryEngine = []() {
        auto eng = std::make_shared<AudioEngine>();
        VZONE_CHECK(eng->start());
        eng->setMachineTheme(kMachineThemeTelemetryProtocol);
        eng->setBgmTheme(kMachineThemeTelemetryProtocol);
        eng->setBgmMuted(true);
        eng->setParlorAmbienceEnabled(false);
        eng->setMuted(false);
        eng->setSfxVolume(1.0f);
        eng->setBgmVolume(1.0f);
        return eng;
    };

    struct TelFxCase {
        MaterialPair pair;
        const char* name;
        float param;
        int32_t activeFrames;
        int32_t tailFrames;
    };
    const TelFxCase cases[6] = {
        {MaterialPair::TelemetryNodePing,      "NodePing",      0.80f, (kSampleRate * 18) / 100, (kSampleRate * 12) / 100},
        {MaterialPair::TelemetryDoublingPulse, "DoublingPulse", 0.75f, (kSampleRate * 30) / 100, (kSampleRate * 15) / 100},
        {MaterialPair::TelemetryStaticBurst,   "StaticBurst",   0.90f, (kSampleRate * 28) / 100, (kSampleRate * 15) / 100},
        {MaterialPair::TelemetryConduitWhoosh, "ConduitWhoosh", 0.60f, (kSampleRate * 46) / 100, (kSampleRate * 18) / 100},
        {MaterialPair::TelemetryRushSlam,      "RushSlam",      1.00f, (kSampleRate * 78) / 100, (kSampleRate * 20) / 100},
        {MaterialPair::TelemetryBridgeSync,    "BridgeSync",    0.85f, (kSampleRate * 17) / 100, (kSampleRate * 12) / 100}
    };

    float worstPeak = 0.0f;
    float worstDelta = 0.0f;
    float worstDc = 0.0f;
    float minRms = 1e9f;
    for (const auto& c : cases) {
        auto eng = makeCleanTelemetryEngine();
        eng->enqueueEvent(makeFxEvent(c.pair, c.param));
        const RenderStats act = renderAndMeasure(*eng, c.activeFrames);
        const RenderStats tail = renderAndMeasure(*eng, c.tailFrames);
        const float rms = act.rms();
        if (act.nonFinite != 0 || tail.nonFinite != 0 || act.peak >= kPeakCeiling ||
            rms < 0.02f || act.maxSampleDelta >= 0.35f || act.maxAbsDcOffset() >= 0.005f || tail.peak >= 1e-4f) {
            std::cerr << "[FAIL] TelemetryFX " << c.name
                      << " peak=" << act.peak << " rms=" << rms
                      << " delta=" << act.maxSampleDelta << " dc=" << act.maxAbsDcOffset()
                      << " tail=" << tail.peak << "\n";
        }
        VZONE_CHECK(act.nonFinite == 0 && tail.nonFinite == 0);
        VZONE_CHECK(act.peak < kPeakCeiling);
        VZONE_CHECK(rms >= 0.02f);
        VZONE_CHECK(act.maxSampleDelta < 0.35f);
        VZONE_CHECK(act.maxAbsDcOffset() < 0.005f);
        VZONE_CHECK(tail.peak < 1e-4f);
        worstPeak = std::max(worstPeak, act.peak);
        worstDelta = std::max(worstDelta, act.maxSampleDelta);
        worstDc = std::max(worstDc, act.maxAbsDcOffset());
        minRms = std::min(minRms, rms);
    }

    // Stress test: Horizon RUSH (mode 3) + simultaneous StaticBurst + RushSlam at 1.5x gain
    {
        auto sEng = makeCleanTelemetryEngine();
        sEng->setBgmMode(3);
        sEng->setBgmMuted(false);
        sEng->setBgmVolume(1.5f);
        sEng->setSfxVolume(1.5f);
        sEng->enqueueEvent(makeFxEvent(MaterialPair::TelemetryStaticBurst, 1.0f));
        sEng->enqueueEvent(makeFxEvent(MaterialPair::TelemetryRushSlam, 1.0f));
        const RenderStats st = renderAndMeasure(*sEng, kSampleRate);
        VZONE_CHECK(st.nonFinite == 0 && st.peak < kPeakCeiling && st.maxAbsDcOffset() < 0.005f);
        worstPeak = std::max(worstPeak, st.peak);
    }

    std::cout << std::fixed << std::setprecision(5)
              << "[PASS] testTelemetryMicrosoundIdmAndGlitchSfx (6/6 SFX + RUSH stress"
              << ", minRms=" << minRms << ", maxPeak=" << worstPeak
              << ", maxDelta=" << worstDelta << ", maxDc=" << worstDc << ")\n";
}

}  // namespace

int main() {
    testAll22ThemesAnd4BgmModes();
    testAllSignatureFxAcrossAll22Themes();
    testMuteEpochExactSilenceAndNoZombieReplay();
    testDecoupledMachineSfxVsBgmThemeAndVolumeMixers();
    test24VoiceRapidStressAndPeakCeiling();
    testSharedPtrWeakCallbackLifecycleSafeAfterDestroy();
    testModeSwitchContinuityAndFullCycle();
    testPinPingsAndBallClacksCutThroughPresence();
    testParlorSandAndReserveUpgradeSfx();
    testZenkaitenFanfareSymphonicArc();
    testParlorAmbienceToggleAndSilenceFreeze();
    testStepUpChime4TiersAndBumperKick();
    testTelemetryMicrosoundIdmAndGlitchSfx();
    std::cout << "ALL 13/13 VZONE HOST AUDIO & LIFECYCLE REGRESSION TESTS PASSED!\n";
    return 0;
}
