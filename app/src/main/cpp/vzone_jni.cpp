#include <jni.h>
#include <algorithm>
#include <array>
#include <cstdint>
#include <mutex>
#include <vector>

#include "audio_engine.hpp"
#include "physics_world.hpp"

namespace {

struct NativeEngineState {
    std::mutex mutex;
    vzone::PhysicsWorld world;
    vzone::AudioEngine audio;
    std::array<float, vzone::constants::kMaxActiveBalls * 7> ballScratch{};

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
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeTriggerFx(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jint fxKind,
    jfloat param
) {
    auto* state = fromHandle(handle);
    if (!state) return;
    vzone::CollisionEvent ev;
    ev.impactSpeed = 3.0f;
    ev.x = 0.0f;
    ev.y = 0.27f;
    ev.z = 0.01f;
    ev.pitchSeed = std::max(0.0f, std::min(1.0f, param));
    switch (fxKind) {
        case 1: ev.pair = vzone::MaterialPair::SakiBareAlert; break;
        case 2: ev.pair = vzone::MaterialPair::FeverFanfare; break;
        case 3: ev.pair = vzone::MaterialPair::ReachTick; break;
        case 4: ev.pair = vzone::MaterialPair::NailHammerTap; break;
        case 5: ev.pair = vzone::MaterialPair::GimmickCrash; break;
        case 6: ev.pair = vzone::MaterialPair::GlassShatter; break;
        case 7: ev.pair = vzone::MaterialPair::PushSlam; break;
        default: return;
    }
    state->audio.enqueueEvent(ev);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetDenchuOpen(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jboolean open
) {
    auto* state = fromHandle(handle);
    if (!state) return;
    std::lock_guard<std::mutex> lock(state->mutex);
    state->world.setDenchuOpen(open == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetAttackerOpen(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jboolean open
) {
    auto* state = fromHandle(handle);
    if (!state) return;
    std::lock_guard<std::mutex> lock(state->mutex);
    state->world.setAttackerOpen(open == JNI_TRUE);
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
    state->audio.setKruunOrbitalSpeed(0.0f);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetNailLabOffsets(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jfloat inochiDeltaMm,
    jfloat michiDeltaMm,
    jfloat yoriDeltaMm,
    jfloat rightWarpDeltaMm
) {
    auto* state = fromHandle(handle);
    if (!state) return;
    std::lock_guard<std::mutex> lock(state->mutex);
    state->world.setNailLabOffsetsMm(inochiDeltaMm, michiDeltaMm, yoriDeltaMm, rightWarpDeltaMm);
}

// Steps physics and populates:
// - ballTransformsOut: [x,y,z,qx,qy,qz,qw]*activeCount (zero heap allocation!)
// - telemetryOut (34 floats):
//   [0..13]: credits, ballsFired, activeBalls, hesoHits, vZoneHits, sideHits, outCount,
//            handlePower, lastLaunchSpeed, gateAngle, leftMillAngle, rightMillAngle, vZoneGlow, hesoGlow
//   [14..20]: frameLaunchCount, frameHesoCount, frameVZoneCount, frameSideCount,
//             frameMaxPinImpact, frameMaxPinImpactX, frameMaxPinImpactY
//   [21..25]: kruunCount, kruunActiveBalls, kruunGlow, frameKruunEntries, frameAttackerEntries
//   [26..33]: throughGlow, denchuGlow, attackerGlow, frameThroughEntries, frameDenchuEntries,
//             denchuHits, attackerHits, throughHits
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
    if (!state || !ballTransformsOut || !telemetryOut) return 0;

    jsize maxFloats = env->GetArrayLength(ballTransformsOut);
    int maxBalls = std::min(vzone::constants::kMaxActiveBalls, static_cast<int>(maxFloats / 7));
    if (maxBalls <= 0 || env->GetArrayLength(telemetryOut) < 34) return 0;

    int activeCount = 0;
    vzone::TelemetrySnapshot snap{};
    vzone::FrameEventCounts counts{};

    {
        std::lock_guard<std::mutex> lock(state->mutex);
        state->world.step(deltaSeconds);
        snap = state->world.telemetry();
        counts = state->world.drainFrameCounts();
        activeCount = state->world.writeActiveBallTransforms(state->ballScratch.data(), maxBalls);
        state->audio.setKruunOrbitalSpeed(counts.maxKruunOrbitalSpeed);
    }

    if (activeCount > 0) {
        env->SetFloatArrayRegion(ballTransformsOut, 0, activeCount * 7, state->ballScratch.data());
    }

    float t[34] = {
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
        static_cast<float>(counts.launches),
        static_cast<float>(counts.hesoEntries),
        static_cast<float>(counts.vZoneEntries),
        static_cast<float>(counts.sideEntries),
        counts.maxPinImpact,
        counts.maxPinImpactX,
        counts.maxPinImpactY,
        static_cast<float>(snap.kruunCount),
        static_cast<float>(snap.kruunActiveBalls),
        snap.kruunGlow,
        static_cast<float>(counts.kruunEntries),
        static_cast<float>(counts.attackerEntries),
        snap.throughGlow,
        snap.denchuGlow,
        snap.attackerGlow,
        static_cast<float>(counts.throughEntries),
        static_cast<float>(counts.denchuEntries),
        static_cast<float>(snap.denchuHits),
        static_cast<float>(snap.attackerHits),
        static_cast<float>(snap.throughHits)
    };
    env->SetFloatArrayRegion(telemetryOut, 0, 34, t);
    return activeCount;
}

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

JNIEXPORT jfloatArray JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeGetVGate(JNIEnv* env, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return env->NewFloatArray(0);
    std::lock_guard<std::mutex> lock(state->mutex);
    const auto& g = state->world.board().vGate;
    float buf[4] = {g.pivotX, g.pivotY, g.armLength, g.halfThickness};
    jfloatArray arr = env->NewFloatArray(4);
    env->SetFloatArrayRegion(arr, 0, 4, buf);
    return arr;
}

}  // extern "C"
