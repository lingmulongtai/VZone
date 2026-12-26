#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <memory>
#include <mutex>
#include <vector>

#include "audio_engine.hpp"
#include "physics_world.hpp"

namespace {

struct NativeEngineState {
    std::mutex mutex;
    vzone::PhysicsWorld world;
    vzone::AudioEngine audio;
    std::vector<vzone::CollisionEvent> drainedEvents;

    NativeEngineState() {
        world.setEventCallback([this](const vzone::CollisionEvent& ev) {
            audio.enqueueEvent(ev);
        });
    }
};

NativeEngineState* fromHandle(jlong handle) {
    return reinterpret_cast<NativeEngineState*>(handle);
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeCreate(JNIEnv* /*env*/, jclass /*cls*/) {
    auto* state = new NativeEngineState();
    return reinterpret_cast<jlong>(state);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeDestroy(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio.stop();
    delete state;
}

JNIEXPORT jboolean JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeStartAudio(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return JNI_FALSE;
    return state->audio.start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeStopAudio(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio.stop();
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetMuted(JNIEnv* /*env*/, jclass /*cls*/, jlong handle, jboolean muted) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio.setMuted(muted == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetHandle(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jfloat power,
    jboolean shooting
) {
    auto* state = fromHandle(handle);
    if (!state) return;
    std::lock_guard<std::mutex> lock(state->mutex);
    state->world.setHandleState(power, shooting == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeFireOnce(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jfloat powerOverride
) {
    auto* state = fromHandle(handle);
    if (!state) return JNI_FALSE;
    std::lock_guard<std::mutex> lock(state->mutex);
    return state->world.fireBall(powerOverride) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeReset(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return;
    std::lock_guard<std::mutex> lock(state->mutex);
    state->world.reset();
}

// Steps physics and populates ballTransforms [x,y,z,qx,qy,qz,qw]*N, telemetryOut (14 floats),
// and hapticFlags bitmask in telemetryOut[13]. Returns active ball count.
JNIEXPORT jint JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeStepAndRead(
    JNIEnv* env,
    jclass /*cls*/,
    jlong handle,
    jfloat deltaSeconds,
    jfloatArray ballTransformsOut,
    jfloatArray telemetryOut
) {
    auto* state = fromHandle(handle);
    if (!state) return 0;

    int activeCount = 0;
    vzone::TelemetrySnapshot snap{};
    int32_t eventFlags = 0;
    float maxPinImpact = 0.0f;

    {
        std::lock_guard<std::mutex> lock(state->mutex);
        state->world.step(deltaSeconds);
        snap = state->world.telemetry();

        jsize maxFloats = env->GetArrayLength(ballTransformsOut);
        int maxBalls = static_cast<int>(maxFloats / 7);
        if (maxBalls > 0) {
            std::vector<float> tmp(static_cast<size_t>(maxBalls) * 7);
            activeCount = state->world.writeActiveBallTransforms(tmp.data(), maxBalls);
            if (activeCount > 0) {
                env->SetFloatArrayRegion(ballTransformsOut, 0, activeCount * 7, tmp.data());
            }
        }

        state->world.drainEvents(state->drainedEvents);
        for (const auto& ev : state->drainedEvents) {
            switch (ev.pair) {
                case vzone::MaterialPair::SolenoidLaunch:
                    eventFlags |= (1 << 0);
                    break;
                case vzone::MaterialPair::PocketHeso:
                    eventFlags |= (1 << 1);
                    break;
                case vzone::MaterialPair::PocketVZone:
                    eventFlags |= (1 << 2);
                    break;
                case vzone::MaterialPair::PocketSide:
                    eventFlags |= (1 << 3);
                    break;
                case vzone::MaterialPair::SteelBrassPin:
                case vzone::MaterialPair::SteelSteelBall:
                    maxPinImpact = std::max(maxPinImpact, ev.impactSpeed);
                    break;
                default:
                    break;
            }
        }
    }

    if (telemetryOut && env->GetArrayLength(telemetryOut) >= 15) {
        float t[15] = {
            static_cast<float>(snap.credits),
            static_cast<float>(snap.ballsFired),
            static_cast<float>(snap.activeBalls),
            static_cast<float>(snap.hesoHits),
            static_cast<float>(snap.vZoneHits),
            static_cast<float>(snap.sideHits),
            static_cast<float>(snap.outCount),
            snap.handlePower,
            snap.lastLaunchSpeed,
            snap.gateAngle,
            snap.leftWindmillAngle,
            snap.rightWindmillAngle,
            snap.vZoneGlow,
            snap.hesoGlow,
            static_cast<float>(eventFlags)
        };
        env->SetFloatArrayRegion(telemetryOut, 0, 15, t);
    }
    (void)maxPinImpact;
    return activeCount;
}

// Returns packed pin coordinates [x, y, shaftRadius, headRadius, group]*N
JNIEXPORT jfloatArray JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeGetPins(JNIEnv* env, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return env->NewFloatArray(0);
    std::lock_guard<std::mutex> lock(state->mutex);
    const auto& pins = state->world.board().pins;
    std::vector<float> buf;
    buf.reserve(pins.size() * 5);
    for (const auto& p : pins) {
        buf.push_back(p.x);
        buf.push_back(p.y);
        buf.push_back(p.shaftRadius);
        buf.push_back(p.headRadius);
        buf.push_back(static_cast<float>(p.group));
    }
    jfloatArray arr = env->NewFloatArray(static_cast<jsize>(buf.size()));
    if (!buf.empty()) {
        env->SetFloatArrayRegion(arr, 0, static_cast<jsize>(buf.size()), buf.data());
    }
    return arr;
}

// Returns packed rail segments [ax, ay, bx, by, halfThickness, kind]*N
JNIEXPORT jfloatArray JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeGetRails(JNIEnv* env, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return env->NewFloatArray(0);
    std::lock_guard<std::mutex> lock(state->mutex);
    const auto& rails = state->world.board().rails;
    std::vector<float> buf;
    buf.reserve(rails.size() * 6);
    for (const auto& r : rails) {
        buf.push_back(r.ax);
        buf.push_back(r.ay);
        buf.push_back(r.bx);
        buf.push_back(r.by);
        buf.push_back(r.halfThickness);
        buf.push_back(static_cast<float>(r.kind));
    }
    jfloatArray arr = env->NewFloatArray(static_cast<jsize>(buf.size()));
    if (!buf.empty()) {
        env->SetFloatArrayRegion(arr, 0, static_cast<jsize>(buf.size()), buf.data());
    }
    return arr;
}

// Returns packed windmill centers [x, y, radius, hubRadius]*N
JNIEXPORT jfloatArray JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeGetWindmills(JNIEnv* env, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return env->NewFloatArray(0);
    std::lock_guard<std::mutex> lock(state->mutex);
    const auto& wms = state->world.board().windmills;
    std::vector<float> buf;
    buf.reserve(wms.size() * 4);
    for (const auto& wm : wms) {
        buf.push_back(wm.x);
        buf.push_back(wm.y);
        buf.push_back(wm.radius);
        buf.push_back(wm.hubRadius);
    }
    jfloatArray arr = env->NewFloatArray(static_cast<jsize>(buf.size()));
    if (!buf.empty()) {
        env->SetFloatArrayRegion(arr, 0, static_cast<jsize>(buf.size()), buf.data());
    }
    return arr;
}

// Returns packed pockets [x, y, captureRadius, kind]*N
JNIEXPORT jfloatArray JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeGetPockets(JNIEnv* env, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return env->NewFloatArray(0);
    std::lock_guard<std::mutex> lock(state->mutex);
    const auto& pockets = state->world.board().pockets;
    std::vector<float> buf;
    buf.reserve(pockets.size() * 4);
    for (const auto& p : pockets) {
        buf.push_back(p.x);
        buf.push_back(p.y);
        buf.push_back(p.captureRadius);
        buf.push_back(static_cast<float>(p.kind));
    }
    jfloatArray arr = env->NewFloatArray(static_cast<jsize>(buf.size()));
    if (!buf.empty()) {
        env->SetFloatArrayRegion(arr, 0, static_cast<jsize>(buf.size()), buf.data());
    }
    return arr;
}

}  // extern "C"
