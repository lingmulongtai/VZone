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
    if (running_.load(std::memory_order_acquire)) return true;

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

void AudioEngine::enqueueEvent(const CollisionEvent& ev) {
    uint32_t w = writeIdx_.load(std::memory_order_relaxed);
    uint32_t nextW = (w + 1u) % kQueueSize;
    if (nextW == readIdx_.load(std::memory_order_acquire)) {
        return;  // Queue full; drop oldest-tail gracefully without blocking physics
    }
    queue_[w] = ev;
    writeIdx_.store(nextW, std::memory_order_release);
}

void AudioEngine::spawnVoice(const CollisionEvent& ev) {
    Voice& v = voices_[nextVoiceIdx_];
    nextVoiceIdx_ = (nextVoiceIdx_ + 1) % kMaxVoices;

    v = Voice{};
    v.active = true;
    v.pair = ev.pair;
    v.noiseState = 2166136261u ^ static_cast<uint32_t>(ev.pitchSeed * 65535.0f + ev.impactSpeed * 1000.0f);

    // Subtle stereo panning across board width (-0.20..+0.20 m)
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
            // Signature crisp brass pin ping: bright upper partials + micro click
            setFreq(2450.0f * pitchVar, 5780.0f * pitchVar, 9150.0f * pitchVar);
            v.amp = 0.26f * velGain;
            v.env1 = 1.0f;
            v.env2 = 0.72f;
            v.env3 = 0.45f;
            v.decay1 = decayForMs(34.0f);
            v.decay2 = decayForMs(19.0f);
            v.decay3 = decayForMs(9.0f);
            v.duration = 0.055f;
            break;

        case MaterialPair::SteelSteelBall:
            // Hardened chrome steel-on-steel clack: ultra-short high-Q metallic ring
            setFreq(4200.0f * pitchVar, 7950.0f * pitchVar, 12400.0f * pitchVar);
            v.amp = 0.34f * velGain;
            v.env1 = 1.0f;
            v.env2 = 0.85f;
            v.env3 = 0.60f;
            v.decay1 = decayForMs(24.0f);
            v.decay2 = decayForMs(14.0f);
            v.decay3 = decayForMs(7.0f);
            v.duration = 0.045f;
            break;

        case MaterialPair::SteelGlass:
            // Sharp hollow tempered glass clink
            setFreq(1320.0f * pitchVar, 3180.0f * pitchVar, 6400.0f * pitchVar);
            v.amp = 0.22f * velGain;
            v.env1 = 1.0f;
            v.env2 = 0.55f;
            v.env3 = 0.25f;
            v.decay1 = decayForMs(28.0f);
            v.decay2 = decayForMs(15.0f);
            v.decay3 = decayForMs(8.0f);
            v.duration = 0.045f;
            break;

        case MaterialPair::SteelRail:
            // Steel guide rail contact: warmer metallic ring + slight friction transient
            setFreq(1580.0f * pitchVar, 3650.0f * pitchVar, 6100.0f * pitchVar);
            v.amp = 0.14f * velGain;
            v.env1 = 1.0f;
            v.env2 = 0.45f;
            v.env3 = 0.20f;
            v.decay1 = decayForMs(26.0f);
            v.decay2 = decayForMs(14.0f);
            v.decay3 = decayForMs(8.0f);
            v.duration = 0.040f;
            break;

        case MaterialPair::SteelAcrylic:
            // Damped polycarbonate/acrylic board & yakumono thud
            setFreq(460.0f * pitchVar, 1180.0f * pitchVar, 2340.0f * pitchVar);
            v.amp = 0.15f * velGain;
            v.env1 = 1.0f;
            v.env2 = 0.40f;
            v.env3 = 0.18f;
            v.decay1 = decayForMs(22.0f);
            v.decay2 = decayForMs(11.0f);
            v.decay3 = decayForMs(6.0f);
            v.duration = 0.035f;
            break;

        case MaterialPair::SteelWindmill:
            // Crisp plastic/acrylic windmill blade tick
            setFreq(1050.0f * pitchVar, 2680.0f * pitchVar, 4900.0f * pitchVar);
            v.amp = 0.20f * velGain;
            v.env1 = 1.0f;
            v.env2 = 0.65f;
            v.env3 = 0.30f;
            v.decay1 = decayForMs(20.0f);
            v.decay2 = decayForMs(12.0f);
            v.decay3 = decayForMs(6.0f);
            v.duration = 0.035f;
            break;

        case MaterialPair::SolenoidLaunch:
            // Real pachinko spring hammer snap + solenoid low thump
            setFreq(135.0f + ev.pitchSeed * 55.0f, 890.0f, 3400.0f);
            v.amp = 0.30f;
            v.env1 = 1.0f;
            v.env2 = 0.45f;
            v.env3 = 0.35f;
            v.decay1 = decayForMs(42.0f);
            v.decay2 = decayForMs(16.0f);
            v.decay3 = decayForMs(7.0f);
            v.duration = 0.060f;
            break;

        case MaterialPair::PocketHeso:
            // Satisfying bright start-pocket chime (C6 + G6 + E7 shimmer)
            setFreq(1046.5f, 1567.98f, 2637.02f);
            v.amp = 0.38f;
            v.env1 = 1.0f;
            v.env2 = 0.85f;
            v.env3 = 0.55f;
            v.decay1 = decayForMs(240.0f);
            v.decay2 = decayForMs(200.0f);
            v.decay3 = decayForMs(160.0f);
            v.duration = 0.28f;
            break;

        case MaterialPair::PocketVZone:
            // Iconic pachinko V-Zone "Kyuin!" upward frequency sweep + golden bell shimmer
            setFreq(980.0f, 1960.0f, 2940.0f);
            v.amp = 0.48f;
            v.env1 = 1.0f;
            v.env2 = 0.90f;
            v.env3 = 0.70f;
            v.decay1 = decayForMs(520.0f);
            v.decay2 = decayForMs(460.0f);
            v.decay3 = decayForMs(380.0f);
            v.sweepRate = 2.6f;  // Rising harmonic shimmer
            v.duration = 0.58f;
            break;

        case MaterialPair::PocketSide:
            // Crisp double bell for general pocket entry
            setFreq(880.0f, 1318.5f, 2093.0f);
            v.amp = 0.28f;
            v.env1 = 1.0f;
            v.env2 = 0.70f;
            v.env3 = 0.40f;
            v.decay1 = decayForMs(145.0f);
            v.decay2 = decayForMs(110.0f);
            v.decay3 = decayForMs(80.0f);
            v.duration = 0.17f;
            break;

        case MaterialPair::PocketOut:
            // Soft deep drop into out chute
            setFreq(220.0f, 510.0f, 920.0f);
            v.amp = 0.10f;
            v.env1 = 1.0f;
            v.env2 = 0.35f;
            v.env3 = 0.10f;
            v.decay1 = decayForMs(35.0f);
            v.decay2 = decayForMs(18.0f);
            v.decay3 = decayForMs(10.0f);
            v.duration = 0.045f;
            break;
    }
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
    oboe::AudioStream* /*audioStream*/,
    void* audioData,
    int32_t numFrames
) {
    auto* out = static_cast<float*>(audioData);

    // Drain pending collision events into active synth voices
    uint32_t r = readIdx_.load(std::memory_order_relaxed);
    uint32_t w = writeIdx_.load(std::memory_order_acquire);
    while (r != w) {
        if (!muted_.load(std::memory_order_relaxed)) {
            spawnVoice(queue_[r]);
        }
        r = (r + 1u) % kQueueSize;
    }
    readIdx_.store(r, std::memory_order_release);

    if (muted_.load(std::memory_order_relaxed)) {
        std::fill(out, out + numFrames * 2, 0.0f);
        return oboe::DataCallbackResult::Continue;
    }

    const float dt = 1.0f / sampleRate_;
    for (int32_t frame = 0; frame < numFrames; ++frame) {
        float sumL = 0.0f;
        float sumR = 0.0f;

        for (auto& v : voices_) {
            if (!v.active) continue;

            float pitchMul = 1.0f;
            if (v.sweepRate > 0.0f) {
                // Rising pitch sweep + gentle vibrato for Kyuin! V-Zone celebration
                float rise = 1.0f + std::min(1.65f, v.elapsed * v.sweepRate);
                float vib = 1.0f + 0.035f * std::sin(v.elapsed * 75.0f);
                pitchMul = rise * vib;
            }

            v.phase1 += v.inc1 * pitchMul;
            v.phase2 += v.inc2 * pitchMul;
            v.phase3 += v.inc3 * pitchMul;
            if (v.phase1 > kTwoPi) v.phase1 -= kTwoPi;
            if (v.phase2 > kTwoPi) v.phase2 -= kTwoPi;
            if (v.phase3 > kTwoPi) v.phase3 -= kTwoPi;

            float sample = (
                std::sin(v.phase1) * v.env1 +
                std::sin(v.phase2) * v.env2 +
                std::sin(v.phase3) * v.env3
            ) * 0.45f;

            // Crisp micro-attack transient burst (< 2.5 ms) for realistic hard-contact click
            if (v.elapsed < 0.0025f && v.pair != MaterialPair::PocketVZone && v.pair != MaterialPair::PocketHeso) {
                float attackEnv = 1.0f - (v.elapsed / 0.0025f);
                sample += fastNoise(v.noiseState) * attackEnv * 0.35f;
            }

            sample *= v.amp;
            sumL += sample * v.panL;
            sumR += sample * v.panR;

            v.env1 *= v.decay1;
            v.env2 *= v.decay2;
            v.env3 *= v.decay3;
            v.elapsed += dt;
            if (v.elapsed >= v.duration || (v.env1 < 0.001f && v.env2 < 0.001f)) {
                v.active = false;
            }
        }

        // Soft limiter prevents clipping during intense multi-ball pin cascades
        out[frame * 2 + 0] = std::tanh(sumL);
        out[frame * 2 + 1] = std::tanh(sumR);
    }

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* /*stream*/, oboe::Result /*error*/) {
    running_.store(false, std::memory_order_release);
}

}  // namespace vzone
