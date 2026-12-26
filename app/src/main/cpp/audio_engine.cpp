#include "audio_engine.hpp"

#include <algorithm>
#include <cmath>

namespace vzone {

namespace {
constexpr float kTwoPi = 6.28318530717958647692f;

inline float fastNoise(uint32_t& state) {
    state = state * 1664525u + 1013904223u;
    return (static_cast<float>((state >> 9) & 0x7FFFFFu) / 4194304.0f) - 1.0f;
}

inline float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}
}  // namespace

AudioEngine::AudioEngine() = default;

AudioEngine::~AudioEngine() {
    stop();
}

bool AudioEngine::start() {
    std::lock_guard<std::mutex> lock(lifecycleMutex_);
    if (running_.load(std::memory_order_acquire) && stream_) return true;

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setSampleRate(48000)
        ->setDataCallback(this)
        ->setErrorCallback(this);

    oboe::Result result = builder.openStream(stream_);
    if (result != oboe::Result::OK || !stream_) {
        stream_.reset();
        return false;
    }

    sampleRate_ = static_cast<float>(stream_->getSampleRate());
    if (sampleRate_ < 8000.0f) sampleRate_ = 48000.0f;

    result = stream_->requestStart();
    if (result != oboe::Result::OK) {
        stream_->close();
        stream_.reset();
        return false;
    }

    running_.store(true, std::memory_order_release);
    return true;
}

void AudioEngine::stop() {
    std::lock_guard<std::mutex> lock(lifecycleMutex_);
    running_.store(false, std::memory_order_release);
    if (stream_) {
        stream_->requestStop();
        stream_->close();
        stream_.reset();
    }
}

void AudioEngine::setMuted(bool muted) {
    muted_.store(muted, std::memory_order_relaxed);
}

void AudioEngine::setKruunOrbitalSpeed(float speedMetersPerSec) {
    kruunSpeedTarget_.store(clampf(speedMetersPerSec, 0.0f, 1.5f), std::memory_order_relaxed);
}

void AudioEngine::enqueueEvent(const CollisionEvent& ev) {
    if (isPriorityAudioPair(ev.pair)) {
        uint32_t w = priWrite_.load(std::memory_order_relaxed);
        uint32_t nextW = (w + 1u) % kPriorityQueueSize;
        if (nextW == priRead_.load(std::memory_order_acquire)) return;
        priorityQueue_[w] = ev;
        priWrite_.store(nextW, std::memory_order_release);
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
    int chosen = -1;
    for (int i = 0; i < poolSize; ++i) {
        int idx = (cursor + i) % poolSize;
        if (!pool[idx].active) {
            chosen = idx;
            break;
        }
    }
    if (chosen < 0) {
        chosen = cursor;
    }
    cursor = (chosen + 1) % poolSize;

    Voice& v = pool[chosen];
    v = Voice{};
    v.active = true;
    v.pair = ev.pair;
    v.startDelayFrames = delayFrames;
    v.noiseState = 2166136261u ^ static_cast<uint32_t>(ev.pitchSeed * 65535.0f + ev.impactSpeed * 1000.0f);

    float pan = clampf(ev.x / 0.22f, -0.75f, 0.75f);
    float angle = (pan + 1.0f) * 0.25f * constants::kPi;
    v.panL = std::cos(angle);
    v.panR = std::sin(angle);

    float velGain = clampf(ev.impactSpeed / 3.2f, 0.08f, 1.0f);
    float pitchVar = 0.94f + ev.pitchSeed * 0.12f;

    auto setFreq = [&](float f1, float f2, float f3) {
        v.inc1 = kTwoPi * f1 / sampleRate_;
        v.inc2 = kTwoPi * f2 / sampleRate_;
        v.inc3 = kTwoPi * f3 / sampleRate_;
    };
    auto decayForMs = [&](float ms) {
        return std::exp(-6.907755f / (sampleRate_ * (ms * 0.001f)));
    };

    switch (ev.pair) {
        case MaterialPair::SteelBrassPin:
            setFreq(2450.0f * pitchVar, 5780.0f * pitchVar, 9150.0f * pitchVar);
            v.amp = 0.24f * velGain;
            v.env1 = 1.0f; v.env2 = 0.72f; v.env3 = 0.45f;
            v.decay1 = decayForMs(34.0f);
            v.decay2 = decayForMs(19.0f);
            v.decay3 = decayForMs(9.0f);
            v.duration = 0.055f;
            break;

        case MaterialPair::SteelSteelBall:
            setFreq(4200.0f * pitchVar, 7950.0f * pitchVar, 12400.0f * pitchVar);
            v.amp = 0.30f * velGain;
            v.env1 = 1.0f; v.env2 = 0.85f; v.env3 = 0.60f;
            v.decay1 = decayForMs(24.0f);
            v.decay2 = decayForMs(14.0f);
            v.decay3 = decayForMs(7.0f);
            v.duration = 0.045f;
            break;

        case MaterialPair::SteelGlass:
            setFreq(1320.0f * pitchVar, 3180.0f * pitchVar, 6400.0f * pitchVar);
            v.amp = 0.20f * velGain;
            v.env1 = 1.0f; v.env2 = 0.55f; v.env3 = 0.25f;
            v.decay1 = decayForMs(28.0f);
            v.decay2 = decayForMs(15.0f);
            v.decay3 = decayForMs(8.0f);
            v.duration = 0.045f;
            break;

        case MaterialPair::SteelRail:
            setFreq(1580.0f * pitchVar, 3650.0f * pitchVar, 6100.0f * pitchVar);
            v.amp = 0.13f * velGain;
            v.env1 = 1.0f; v.env2 = 0.45f; v.env3 = 0.20f;
            v.decay1 = decayForMs(26.0f);
            v.decay2 = decayForMs(14.0f);
            v.decay3 = decayForMs(8.0f);
            v.duration = 0.040f;
            break;

        case MaterialPair::SteelAcrylic:
            setFreq(460.0f * pitchVar, 1180.0f * pitchVar, 2340.0f * pitchVar);
            v.amp = 0.14f * velGain;
            v.env1 = 1.0f; v.env2 = 0.40f; v.env3 = 0.18f;
            v.decay1 = decayForMs(22.0f);
            v.decay2 = decayForMs(11.0f);
            v.decay3 = decayForMs(6.0f);
            v.duration = 0.035f;
            break;

        case MaterialPair::SteelWindmill:
            setFreq(1050.0f * pitchVar, 2680.0f * pitchVar, 4900.0f * pitchVar);
            v.amp = 0.18f * velGain;
            v.env1 = 1.0f; v.env2 = 0.65f; v.env3 = 0.30f;
            v.decay1 = decayForMs(20.0f);
            v.decay2 = decayForMs(12.0f);
            v.decay3 = decayForMs(6.0f);
            v.duration = 0.035f;
            break;

        case MaterialPair::SolenoidLaunch:
            setFreq(135.0f + ev.pitchSeed * 55.0f, 890.0f, 3400.0f);
            v.amp = 0.28f;
            v.env1 = 1.0f; v.env2 = 0.45f; v.env3 = 0.35f;
            v.decay1 = decayForMs(42.0f);
            v.decay2 = decayForMs(16.0f);
            v.decay3 = decayForMs(7.0f);
            v.duration = 0.060f;
            break;

        case MaterialPair::PocketHeso:
            setFreq(1046.5f, 1567.98f, 2637.02f);
            v.amp = 0.36f;
            v.env1 = 1.0f; v.env2 = 0.85f; v.env3 = 0.55f;
            v.decay1 = decayForMs(240.0f);
            v.decay2 = decayForMs(200.0f);
            v.decay3 = decayForMs(160.0f);
            v.duration = 0.28f;
            break;

        case MaterialPair::PocketVZone:
            setFreq(980.0f, 1960.0f, 2940.0f);
            v.amp = 0.48f;
            v.env1 = 1.0f; v.env2 = 0.90f; v.env3 = 0.70f;
            v.decay1 = decayForMs(560.0f);
            v.decay2 = decayForMs(490.0f);
            v.decay3 = decayForMs(400.0f);
            v.sweepRate = 2.5f;
            v.duration = 0.62f;
            break;

        case MaterialPair::SakiBareAlert:
            // Authentic Onigakari "PO-KYUIN!!" addictive punchy bass pop + bright soaring 2-tone crystal chime!
            setFreq(110.0f, 1567.98f, 3135.96f);
            v.amp = 0.68f;
            v.env1 = 1.0f; v.env2 = 1.0f; v.env3 = 0.82f;
            v.decay1 = decayForMs(190.0f);
            v.decay2 = decayForMs(460.0f);
            v.decay3 = decayForMs(380.0f);
            v.sweepRate = 1.45f;
            v.duration = 0.52f;
            break;

        case MaterialPair::GimmickCrash:
            // Giant 3D mechanical drop-down Yakumono SLAM ("GASHAAAAN!!")
            setFreq(62.0f, 290.0f, 1850.0f);
            v.amp = 0.72f;
            v.env1 = 1.0f; v.env2 = 0.90f; v.env3 = 0.85f;
            v.decay1 = decayForMs(360.0f);
            v.decay2 = decayForMs(220.0f);
            v.decay3 = decayForMs(140.0f);
            v.duration = 0.42f;
            break;

        case MaterialPair::GlassShatter:
            // Dramatic screen-shatter crystalline burst on 擬似連 (Pseudo-continuation x2/x3!)
            setFreq(2850.0f * pitchVar, 5400.0f * pitchVar, 8600.0f * pitchVar);
            v.amp = 0.45f;
            v.env1 = 1.0f; v.env2 = 0.92f; v.env3 = 0.85f;
            v.decay1 = decayForMs(180.0f);
            v.decay2 = decayForMs(140.0f);
            v.decay3 = decayForMs(100.0f);
            v.duration = 0.22f;
            break;

        case MaterialPair::PushSlam:
            // Heavy tactile PUSH button detonation slam + sub-bass shockwave
            setFreq(74.0f, 440.0f, 2200.0f);
            v.amp = 0.64f;
            v.env1 = 1.0f; v.env2 = 0.80f; v.env3 = 0.65f;
            v.decay1 = decayForMs(240.0f);
            v.decay2 = decayForMs(140.0f);
            v.decay3 = decayForMs(90.0f);
            v.duration = 0.28f;
            break;

        case MaterialPair::AttackerPayout:
            // Rapid-fire joyful right-shooting BONUS Attacker payout chime ("ピロリン!")
            setFreq(1318.5f * pitchVar, 1975.5f * pitchVar, 2637.0f * pitchVar);
            v.amp = 0.40f;
            v.env1 = 1.0f; v.env2 = 0.85f; v.env3 = 0.60f;
            v.decay1 = decayForMs(140.0f);
            v.decay2 = decayForMs(115.0f);
            v.decay3 = decayForMs(85.0f);
            v.duration = 0.16f;
            break;

        case MaterialPair::FeverFanfare: {
            // 3-stage ascending golden arpeggio chord (pitchSeed selects stage 0=C5, 1=G5, 2=C6+E6)
            float stageMul = (ev.pitchSeed < 0.3f) ? 1.0f : (ev.pitchSeed < 0.65f ? 1.2599f : 1.4983f);
            setFreq(523.25f * stageMul, 659.25f * stageMul, 1046.5f * stageMul);
            v.amp = 0.42f;
            v.env1 = 1.0f; v.env2 = 0.92f; v.env3 = 0.80f;
            v.decay1 = decayForMs(480.0f);
            v.decay2 = decayForMs(420.0f);
            v.decay3 = decayForMs(360.0f);
            v.sweepRate = 0.18f;
            v.duration = 0.52f;
            break;
        }

        case MaterialPair::KruunEnter:
            // Resonant crystal-dish chime announcing Kruun entry!
            setFreq(784.0f, 1568.0f, 2349.3f);
            v.amp = 0.30f;
            v.env1 = 1.0f; v.env2 = 0.72f; v.env3 = 0.45f;
            v.decay1 = decayForMs(190.0f);
            v.decay2 = decayForMs(150.0f);
            v.decay3 = decayForMs(100.0f);
            v.duration = 0.22f;
            break;

        case MaterialPair::KruunStageDrop:
            // Hollow acrylic chute clack onto Lower Stage
            setFreq(540.0f * pitchVar, 1340.0f * pitchVar, 2720.0f * pitchVar);
            v.amp = 0.24f;
            v.env1 = 1.0f; v.env2 = 0.60f; v.env3 = 0.30f;
            v.decay1 = decayForMs(55.0f);
            v.decay2 = decayForMs(30.0f);
            v.decay3 = decayForMs(14.0f);
            v.duration = 0.075f;
            break;

        case MaterialPair::ReachTick: {
            // Crisp rising heartbeat suspense tick during slow Reach reel countdown
            float step = clampf(ev.pitchSeed, 0.0f, 1.0f);
            float baseF = 620.0f + step * 520.0f;
            setFreq(baseF, baseF * 2.0f, 110.0f);
            v.amp = 0.34f;
            v.env1 = 1.0f; v.env2 = 0.65f; v.env3 = 0.75f;
            v.decay1 = decayForMs(85.0f);
            v.decay2 = decayForMs(55.0f);
            v.decay3 = decayForMs(65.0f);
            v.duration = 0.10f;
            break;
        }

        case MaterialPair::NailHammerTap:
            // Authentic brass-nail tuning hammer "Kink!" metallic tap
            setFreq(3180.0f * pitchVar, 6840.0f * pitchVar, 10800.0f * pitchVar);
            v.amp = 0.34f;
            v.env1 = 1.0f; v.env2 = 0.82f; v.env3 = 0.55f;
            v.decay1 = decayForMs(62.0f);
            v.decay2 = decayForMs(35.0f);
            v.decay3 = decayForMs(16.0f);
            v.duration = 0.085f;
            break;

        case MaterialPair::PocketSide:
            setFreq(880.0f, 1318.5f, 2093.0f);
            v.amp = 0.26f;
            v.env1 = 1.0f; v.env2 = 0.70f; v.env3 = 0.40f;
            v.decay1 = decayForMs(145.0f);
            v.decay2 = decayForMs(110.0f);
            v.decay3 = decayForMs(80.0f);
            v.duration = 0.17f;
            break;

        case MaterialPair::PocketOut:
            setFreq(220.0f, 510.0f, 920.0f);
            v.amp = 0.10f;
            v.env1 = 1.0f; v.env2 = 0.35f; v.env3 = 0.10f;
            v.decay1 = decayForMs(35.0f);
            v.decay2 = decayForMs(18.0f);
            v.decay3 = decayForMs(10.0f);
            v.duration = 0.045f;
            break;
    }
}

float AudioEngine::renderVoiceSample(Voice& v, float dt, float& outL, float& outR) {
    if (!v.active) return 0.0f;
    if (v.startDelayFrames > 0) {
        --v.startDelayFrames;
        return 0.0f;
    }

    float pitchMul = 1.0f;
    if (v.sweepRate > 0.0f) {
        if (v.pair == MaterialPair::SakiBareAlert) {
            pitchMul = 1.0f + std::min(0.65f, v.elapsed * v.sweepRate);
            v.phase1 += v.inc1;
            v.phase2 += v.inc2 * pitchMul;
            v.phase3 += v.inc3 * pitchMul;
        } else {
            float rise = 1.0f + std::min(1.55f, v.elapsed * v.sweepRate);
            float vib = 1.0f + 0.028f * std::sin(v.elapsed * 70.0f);
            pitchMul = rise * vib;
            v.phase1 += v.inc1 * pitchMul;
            v.phase2 += v.inc2 * pitchMul;
            v.phase3 += v.inc3 * pitchMul;
        }
    } else {
        v.phase1 += v.inc1;
        v.phase2 += v.inc2;
        v.phase3 += v.inc3;
    }

    if (v.phase1 > kTwoPi) v.phase1 -= kTwoPi;
    if (v.phase2 > kTwoPi) v.phase2 -= kTwoPi;
    if (v.phase3 > kTwoPi) v.phase3 -= kTwoPi;

    float sample = (
        std::sin(v.phase1) * v.env1 +
        std::sin(v.phase2) * v.env2 +
        std::sin(v.phase3) * v.env3
    ) * 0.45f;

    float attackRamp = std::min(1.0f, v.elapsed / 0.0006f);
    if ((v.elapsed < 0.0022f && !isPriorityAudioPair(v.pair)) ||
        (v.elapsed < 0.055f && (v.pair == MaterialPair::GimmickCrash || v.pair == MaterialPair::GlassShatter))) {
        float win = (v.pair == MaterialPair::GimmickCrash || v.pair == MaterialPair::GlassShatter) ? 0.055f : 0.0022f;
        float clickEnv = 1.0f - (v.elapsed / win);
        sample += fastNoise(v.noiseState) * clickEnv * (win > 0.01f ? 0.45f : 0.28f);
    }

    float rem = v.duration - v.elapsed;
    float releaseRamp = (rem < 0.004f) ? clampf(rem / 0.004f, 0.0f, 1.0f) : 1.0f;

    sample *= v.amp * attackRamp * releaseRamp;
    outL += sample * v.panL;
    outR += sample * v.panR;

    v.env1 *= v.decay1;
    v.env2 *= v.decay2;
    v.env3 *= v.decay3;
    v.elapsed += dt;
    if (v.elapsed >= v.duration || (v.env1 < 0.0008f && v.env2 < 0.0008f)) {
        v.active = false;
    }
    return sample;
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
    oboe::AudioStream* /*audioStream*/,
    void* audioData,
    int32_t numFrames
) {
    auto* out = static_cast<float*>(audioData);

    // 1. Drain priority queue (scoring, Saki-bare, 3-stage FEVER arpeggio, Reach ticks, Nail hammer)
    {
        uint32_t r = priRead_.load(std::memory_order_relaxed);
        uint32_t w = priWrite_.load(std::memory_order_acquire);
        int32_t stagger = 0;
        while (r != w) {
            if (!muted_.load(std::memory_order_relaxed)) {
                const auto& ev = priorityQueue_[r];
                if (ev.pair == MaterialPair::FeverFanfare) {
                    // Automatically schedule 3-note ascending golden fanfare arpeggio!
                    CollisionEvent s0 = ev; s0.pitchSeed = 0.1f;
                    CollisionEvent s1 = ev; s1.pitchSeed = 0.5f;
                    CollisionEvent s2 = ev; s2.pitchSeed = 0.9f;
                    int32_t step1 = static_cast<int32_t>(sampleRate_ * 0.095f);
                    int32_t step2 = static_cast<int32_t>(sampleRate_ * 0.195f);
                    spawnIntoPool(priorityVoices_.data(), kPriorityVoices, nextPriorityIdx_, s0, 0);
                    spawnIntoPool(priorityVoices_.data(), kPriorityVoices, nextPriorityIdx_, s1, step1);
                    spawnIntoPool(priorityVoices_.data(), kPriorityVoices, nextPriorityIdx_, s2, step2);
                } else {
                    spawnIntoPool(priorityVoices_.data(), kPriorityVoices, nextPriorityIdx_, ev, stagger);
                    stagger = std::min(numFrames / 2, stagger + 24);
                }
            }
            r = (r + 1u) % kPriorityQueueSize;
        }
        priRead_.store(r, std::memory_order_release);
    }

    // 2. Drain collision queue with micro-stagger
    {
        uint32_t r = colRead_.load(std::memory_order_relaxed);
        uint32_t w = colWrite_.load(std::memory_order_acquire);
        int32_t stagger = 0;
        while (r != w) {
            if (!muted_.load(std::memory_order_relaxed)) {
                spawnIntoPool(collisionVoices_.data(), kCollisionVoices, nextCollisionIdx_, collisionQueue_[r], stagger);
                stagger = std::min(std::max(0, numFrames - 1), stagger + 32);
            }
            r = (r + 1u) % kQueueSize;
        }
        colRead_.store(r, std::memory_order_release);
    }

    if (muted_.load(std::memory_order_relaxed)) {
        std::fill(out, out + numFrames * 2, 0.0f);
        return oboe::DataCallbackResult::Continue;
    }

    const float dt = 1.0f / sampleRate_;
    const float targetOrbital = kruunSpeedTarget_.load(std::memory_order_relaxed);

    for (int32_t frame = 0; frame < numFrames; ++frame) {
        float sumL = 0.0f;
        float sumR = 0.0f;

        for (auto& v : collisionVoices_) {
            if (v.active) renderVoiceSample(v, dt, sumL, sumR);
        }
        for (auto& v : priorityVoices_) {
            if (v.active) renderVoiceSample(v, dt, sumL, sumR);
        }

        // Continuous physical Kruun saucer orbital rolling resonance ("whirrrr...")
        kruunSpeedSmoothed_ += (targetOrbital - kruunSpeedSmoothed_) * 0.0018f;
        if (kruunSpeedSmoothed_ > 0.02f) {
            float gain = clampf(kruunSpeedSmoothed_ * 0.14f, 0.0f, 0.11f);
            float f1 = 190.0f + kruunSpeedSmoothed_ * 340.0f;
            float f2 = 480.0f + kruunSpeedSmoothed_ * 720.0f;
            kruunRollPhase1_ += kTwoPi * f1 * dt;
            kruunRollPhase2_ += kTwoPi * f2 * dt;
            if (kruunRollPhase1_ > kTwoPi) kruunRollPhase1_ -= kTwoPi;
            if (kruunRollPhase2_ > kTwoPi) kruunRollPhase2_ -= kTwoPi;
            float tex = 0.65f + 0.35f * fastNoise(kruunNoiseState_);
            float roll = (std::sin(kruunRollPhase1_) * 0.6f + std::sin(kruunRollPhase2_) * 0.4f) * tex * gain;
            sumL += roll * 0.72f;
            sumR += roll * 0.72f;
        }

        out[frame * 2 + 0] = std::tanh(sumL * 0.85f);
        out[frame * 2 + 1] = std::tanh(sumR * 0.85f);
    }

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* /*stream*/, oboe::Result /*error*/) {
    running_.store(false, std::memory_order_release);
}

}  // namespace vzone
