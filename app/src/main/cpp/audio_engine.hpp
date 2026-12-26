#pragma once

#include <atomic>
#include <array>
#include <cstdint>
#include <memory>
#include <mutex>
#include <oboe/Oboe.h>
#include "physics_types.hpp"

namespace vzone {

// Low-latency procedural modal synthesizer driven directly by physics CollisionEvents.
// Separates high-priority jackpot/Saki-bare/pocket voices from collision voices so
// intense brass-pin cascades can NEVER steal or drop scoring/dopamine audio!
class AudioEngine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    bool start();
    void stop();
    void setMuted(bool muted);
    bool isMuted() const { return muted_.load(std::memory_order_relaxed); }

    // Lock-free enqueue from physics or UI thread (routes automatically to priority vs collision queue)
    void enqueueEvent(const CollisionEvent& ev);

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames
    ) override;

    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    static constexpr int kCollisionVoices = 28;
    static constexpr int kPriorityVoices = 8;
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
        int32_t startDelayFrames = 0;  // Stagger simultaneous triggers to preserve crisp percussion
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

    // Independent lock-free SPSC ring buffers
    std::array<CollisionEvent, kQueueSize> collisionQueue_{};
    std::atomic<uint32_t> colWrite_{0};
    std::atomic<uint32_t> colRead_{0};

    std::array<CollisionEvent, kPriorityQueueSize> priorityQueue_{};
    std::atomic<uint32_t> priWrite_{0};
    std::atomic<uint32_t> priRead_{0};

    std::atomic<bool> muted_{false};
    std::atomic<bool> running_{false};
    float sampleRate_ = 48000.0f;
};

}  // namespace vzone
