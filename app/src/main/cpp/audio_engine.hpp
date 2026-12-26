#pragma once

#include <atomic>
#include <array>
#include <cstdint>
#include <memory>
#include <mutex>
#include <oboe/Oboe.h>
#include "physics_types.hpp"

namespace vzone {

// Low-latency procedural modal & kinetic synthesizer driven directly by physics events:
// - 28 collision voices (brass pin pings, steel clacks, glass clinks, rails, windmills)
// - 8 priority voices (solenoid, pockets, Saki-bare sub-bass slam, 3-stage FEVER arpeggio,
//   Kruun drop chimes, Reach heartbeat ticks, 0.1mm Nail Lab hammer taps)
// - Continuous velocity-modulated Kruun bowl orbital rolling shimmer!
class AudioEngine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    bool start();
    void stop();
    void setMuted(bool muted);
    bool isMuted() const { return muted_.load(std::memory_order_relaxed); }

    void enqueueEvent(const CollisionEvent& ev);
    void setKruunOrbitalSpeed(float speedMetersPerSec);

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames
    ) override;

    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    static constexpr int kCollisionVoices = 28;
    static constexpr int kPriorityVoices = 10;
    static constexpr int kQueueSize = 128;
    static constexpr int kPriorityQueueSize = 32;

    struct Voice {
        bool active = false;
        MaterialPair pair = MaterialPair::SteelBrassPin;
        float phase1 = 0.0f;
        float phase2 = 0.0f;
        float phase3 = 0.0f;
        float inc1 = 0.0f;
        float inc2 = 0.0f;
        float inc3 = 0.0f;
        float amp = 0.0f;
        float decay1 = 0.998f;
        float decay2 = 0.996f;
        float decay3 = 0.994f;
        float env1 = 0.0f;
        float env2 = 0.0f;
        float env3 = 0.0f;
        float panL = 0.707f;
        float panR = 0.707f;
        float sweepRate = 0.0f;
        float elapsed = 0.0f;
        float duration = 0.1f;
        int32_t startDelayFrames = 0;
        uint32_t noiseState = 1u;
    };

    void spawnIntoPool(Voice* pool, int poolSize, int& cursor, const CollisionEvent& ev, int32_t delayFrames);
    float renderVoiceSample(Voice& v, float dt, float& outL, float& outR);

    std::mutex lifecycleMutex_;
    std::shared_ptr<oboe::AudioStream> stream_;

    std::array<Voice, kCollisionVoices> collisionVoices_{};
    std::array<Voice, kPriorityVoices> priorityVoices_{};
    int nextCollisionIdx_ = 0;
    int nextPriorityIdx_ = 0;

    std::array<CollisionEvent, kQueueSize> collisionQueue_{};
    std::atomic<uint32_t> colWrite_{0};
    std::atomic<uint32_t> colRead_{0};

    std::array<CollisionEvent, kPriorityQueueSize> priorityQueue_{};
    std::atomic<uint32_t> priWrite_{0};
    std::atomic<uint32_t> priRead_{0};

    std::atomic<float> kruunSpeedTarget_{0.0f};
    float kruunSpeedSmoothed_ = 0.0f;
    float kruunRollPhase1_ = 0.0f;
    float kruunRollPhase2_ = 0.0f;
    uint32_t kruunNoiseState_ = 0x13579BDFu;

    std::atomic<bool> muted_{false};
    std::atomic<bool> running_{false};
    float sampleRate_ = 48000.0f;
};

}  // namespace vzone
