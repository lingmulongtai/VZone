#pragma once

#include <atomic>
#include <array>
#include <cstdint>
#include <memory>
#include <oboe/Oboe.h>
#include "physics_types.hpp"

namespace vzone {

// Low-latency procedural modal synthesizer driven directly by physics CollisionEvents.
// Runs lock-free on Oboe's high-priority audio callback thread.
class AudioEngine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    bool start();
    void stop();
    void setMuted(bool muted);
    bool isMuted() const { return muted_.load(std::memory_order_relaxed); }

    // Lock-free enqueue from physics/simulation thread.
    void enqueueEvent(const CollisionEvent& ev);

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames
    ) override;

    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    static constexpr int kMaxVoices = 36;
    static constexpr int kQueueSize = 128;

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
        float sweepRate = 0.0f;  // For V-Zone Kyuin! shimmer
        float elapsed = 0.0f;
        float duration = 0.1f;
        uint32_t noiseState = 1u;
    };

    void spawnVoice(const CollisionEvent& ev);

    std::shared_ptr<oboe::AudioStream> stream_;
    std::array<Voice, kMaxVoices> voices_{};
    int nextVoiceIdx_ = 0;

    // Single-producer single-consumer lock-free ring buffer
    std::array<CollisionEvent, kQueueSize> queue_{};
    std::atomic<uint32_t> writeIdx_{0};
    std::atomic<uint32_t> readIdx_{0};

    std::atomic<bool> muted_{false};
    std::atomic<bool> running_{false};
    float sampleRate_ = 48000.0f;
};

}  // namespace vzone
