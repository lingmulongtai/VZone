#include <jni.h>
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <mutex>
#include <vector>

#include "audio_engine.hpp"
#include "medal_world.hpp"
#include "physics_world.hpp"

namespace {

constexpr jint kFxSakiBare = 1;
constexpr jint kFxFeverFanfare = 2;
constexpr jint kFxReachTick = 3;
constexpr jint kFxNailHammer = 4;
constexpr jint kFxGimmickCrash = 5;
constexpr jint kFxGlassShatter = 6;
constexpr jint kFxPushSlam = 7;
constexpr jint kFxBlackoutPuchun = 8;
constexpr jint kFxRainbowUpgrade = 9;
constexpr jint kFxShutterSlam = 10;
constexpr jint kFxPushMash = 11;
constexpr jint kFxThroughZip = 12;
constexpr jint kFxAttackerCombo = 13;
constexpr jint kFxLeftShootWarning = 14;
constexpr jint kFxBillAcceptWhir = 15;
constexpr jint kFxIcCardSlide = 16;
constexpr jint kFxBallTrayDispense = 17;
constexpr jint kFxStaffCallChime = 18;
constexpr jint kFxReserveUpgrade = 19;
constexpr jint kFxZenkaitenFanfare = 20;
constexpr jint kFxStepUpChime = 21;
constexpr jint kFxBumperKick = 22;
constexpr jint kFxTelemetryNodePing = 23;
constexpr jint kFxTelemetryDoublingPulse = 24;
constexpr jint kFxTelemetryStaticBurst = 25;
constexpr jint kFxTelemetryConduitWhoosh = 26;
constexpr jint kFxTelemetryRushSlam = 27;
constexpr jint kFxTelemetryBridgeSync = 28;
constexpr jint kMaxMachineTheme = vzone::kMachineThemeTelemetryProtocol;

struct NativeEngineState {
    std::mutex mutex;
    vzone::PhysicsWorld world;
    // Codex P0-1: Shared ownership enables weak_ptr inside Oboe CallbackProxy (zero UAF on async disconnect!)
    std::shared_ptr<vzone::AudioEngine> audio = std::make_shared<vzone::AudioEngine>();
    std::array<float, vzone::constants::kMaxActiveBalls * 7> ballScratch{};

    NativeEngineState() {
        auto audioRef = audio;
        world.setEventCallback([audioRef](const vzone::CollisionEvent& ev) {
            audioRef->enqueueEvent(ev);
        });
    }
};

struct NativeMedalSim {
    std::mutex mutex;
    vzone::MedalWorld world;
    // Shared ownership required by AudioEngine::enable_shared_from_this / Oboe CallbackProxy
    std::shared_ptr<vzone::AudioEngine> audio = std::make_shared<vzone::AudioEngine>();
    std::array<float, vzone::MedalWorld::MAX_MEDALS * vzone::MedalWorld::kFloatsPerBody> bodyScratch{};
    std::vector<vzone::MedalAudioEvent> audioScratch;
    uint32_t pitchCounter = 0;

    NativeMedalSim() {
        audioScratch.resize(vzone::medal_constants::kMaxAudioEvents);
        audio->setMachineTheme(19);
        audio->setBgmMuted(true);
        audio->setParlorAmbienceEnabled(false);
    }
};

NativeEngineState* fromHandle(jlong handle) {
    return reinterpret_cast<NativeEngineState*>(handle);
}

NativeMedalSim* fromMedalHandle(jlong handle) {
    return reinterpret_cast<NativeMedalSim*>(handle);
}

inline float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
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
    state->audio->stop();
    delete state;
}

JNIEXPORT jboolean JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeStartAudio(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return JNI_FALSE;
    return state->audio->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeStopAudio(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio->stop();
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetMuted(JNIEnv* /*env*/, jclass /*cls*/, jlong handle, jboolean muted) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio->setMuted(muted == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetBgmMode(JNIEnv* /*env*/, jclass /*cls*/, jlong handle, jint mode) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio->setBgmMode(mode);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetBgmMuted(JNIEnv* /*env*/, jclass /*cls*/, jlong handle, jboolean muted) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio->setBgmMuted(muted == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetMachineTheme(JNIEnv* /*env*/, jclass /*cls*/, jlong handle, jint themeIndex) {
    auto* state = fromHandle(handle);
    if (!state) return;
    jint clamped = std::max(static_cast<jint>(0), std::min(kMaxMachineTheme, themeIndex));
    state->audio->setMachineTheme(clamped);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetBgmTheme(JNIEnv* /*env*/, jclass /*cls*/, jlong handle, jint themeIndex) {
    auto* state = fromHandle(handle);
    if (!state) return;
    jint clamped = (themeIndex < 0) ? -1 : std::min(kMaxMachineTheme, themeIndex);
    state->audio->setBgmTheme(clamped);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetBgmVolume(JNIEnv* /*env*/, jclass /*cls*/, jlong handle, jfloat volume) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio->setBgmVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetSfxVolume(JNIEnv* /*env*/, jclass /*cls*/, jlong handle, jfloat volume) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio->setSfxVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetParlorAmbienceEnabled(JNIEnv* /*env*/, jclass /*cls*/, jlong handle, jboolean enabled) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio->setParlorAmbienceEnabled(enabled == JNI_TRUE);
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
        case kFxSakiBare:       ev.pair = vzone::MaterialPair::SakiBareAlert; break;
        case kFxFeverFanfare:   ev.pair = vzone::MaterialPair::FeverFanfare; break;
        case kFxReachTick:      ev.pair = vzone::MaterialPair::ReachTick; break;
        case kFxNailHammer:     ev.pair = vzone::MaterialPair::NailHammerTap; break;
        case kFxGimmickCrash:   ev.pair = vzone::MaterialPair::GimmickCrash; break;
        case kFxGlassShatter:   ev.pair = vzone::MaterialPair::GlassShatter; break;
        case kFxPushSlam:       ev.pair = vzone::MaterialPair::PushSlam; break;
        case kFxBlackoutPuchun: ev.pair = vzone::MaterialPair::BlackoutPuchun; break;
        case kFxRainbowUpgrade: ev.pair = vzone::MaterialPair::RainbowUpgrade; break;
        case kFxShutterSlam:    ev.pair = vzone::MaterialPair::ShutterSlam; break;
        case kFxPushMash:       ev.pair = vzone::MaterialPair::PushMashTick; break;
        case kFxThroughZip:
            ev.pair = vzone::MaterialPair::ThroughGateZip;
            ev.x = 0.148f;  // Right-Shooting Highway stereo pan
            break;
        case kFxAttackerCombo:
            ev.pair = vzone::MaterialPair::AttackerPayout;
            ev.x = 0.126f;  // 58 mm Right Attacker stereo pan
            ev.pitchSeed = std::max(0.0f, std::min(15.0f, param));
            break;
        case kFxLeftShootWarning:
            ev.pair = vzone::MaterialPair::LeftShootWarning;
            ev.pitchSeed = 0.0f;
            break;
        case kFxBillAcceptWhir:
            ev.pair = vzone::MaterialPair::BillAcceptWhir;
            ev.x = -0.31f;  // Left CR sand unit bill validator
            break;
        case kFxIcCardSlide:
            ev.pair = vzone::MaterialPair::IcCardSlide;
            ev.x = -0.31f;  // Left CR sand unit IC card slot
            ev.pitchSeed = (param >= 0.5f) ? 1.0f : 0.0f;
            break;
        case kFxBallTrayDispense:
            ev.pair = vzone::MaterialPair::BallTrayDispense;
            ev.x = -0.18f;  // Slightly left-center stainless dispense nozzle -> upper ball tray
            break;
        case kFxStaffCallChime:
            ev.pair = vzone::MaterialPair::StaffCallChime;
            ev.x = 0.0f;
            break;
        case kFxReserveUpgrade:
            ev.pair = vzone::MaterialPair::ReserveUpgrade;
            ev.x = 0.0f;
            ev.pitchSeed = std::max(0.0f, std::min(1.0f, param));
            break;
        case kFxZenkaitenFanfare:
            ev.pair = vzone::MaterialPair::ZenkaitenFanfare;
            ev.x = 0.0f;
            break;
        case kFxStepUpChime:
            state->audio->triggerStepUpChime(param);
            return;
        case kFxBumperKick:
            state->audio->triggerBumperKick(0.0f, param);
            return;
        case kFxTelemetryNodePing:
            ev.pair = vzone::MaterialPair::TelemetryNodePing;
            ev.x = 0.0f;
            break;
        case kFxTelemetryDoublingPulse:
            ev.pair = vzone::MaterialPair::TelemetryDoublingPulse;
            ev.x = 0.0f;
            break;
        case kFxTelemetryStaticBurst:
            ev.pair = vzone::MaterialPair::TelemetryStaticBurst;
            ev.x = 0.0f;
            break;
        case kFxTelemetryConduitWhoosh:
            ev.pair = vzone::MaterialPair::TelemetryConduitWhoosh;
            ev.x = 0.0f;
            break;
        case kFxTelemetryRushSlam:
            ev.pair = vzone::MaterialPair::TelemetryRushSlam;
            ev.x = 0.0f;
            break;
        case kFxTelemetryBridgeSync:
            ev.pair = vzone::MaterialPair::TelemetryBridgeSync;
            ev.x = 0.0f;
            break;
        default: return;
    }
    state->audio->enqueueEvent(ev);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeTriggerLeftShootWarningAudio(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle
) {
    auto* state = fromHandle(handle);
    if (!state) return;
    state->audio->triggerLeftShootWarning();
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetBoardMode(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jint mode
) {
    auto* state = fromHandle(handle);
    if (!state) return;
    std::lock_guard<std::mutex> lock(state->mutex);
    state->world.setBoardMode(static_cast<int32_t>(mode));
    state->audio->setKruunOrbitalSpeed(0.0f);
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
    state->audio->setKruunOrbitalSpeed(0.0f);
    state->audio->setBgmMode(0);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeAddCredits(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jint delta
) {
    auto* state = fromHandle(handle);
    if (!state) return;
    std::lock_guard<std::mutex> lock(state->mutex);
    state->world.addCredits(static_cast<int32_t>(delta));
}

JNIEXPORT jlong JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeGetCreditsLong(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle
) {
    auto* state = fromHandle(handle);
    if (!state) return 0;
    std::lock_guard<std::mutex> lock(state->mutex);
    return static_cast<jlong>(state->world.credits());
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeAddCreditsLong(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jlong delta
) {
    auto* state = fromHandle(handle);
    if (!state) return;
    std::lock_guard<std::mutex> lock(state->mutex);
    state->world.addCredits64(static_cast<int64_t>(delta));
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_nativebridge_VZoneNative_nativeSetAutoRefill(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jboolean enabled
) {
    auto* state = fromHandle(handle);
    if (!state) return;
    std::lock_guard<std::mutex> lock(state->mutex);
    state->world.setAutoRefill(enabled == JNI_TRUE);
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
// - telemetryOut (35 floats legacy, 37/39/42 floats extended):
//   [0..13]: credits, ballsFired, activeBalls, hesoHits, vZoneHits, sideHits, outCount,
//            handlePower, lastLaunchSpeed, gateAngle, leftMillAngle, rightMillAngle, vZoneGlow, hesoGlow
//   [14..20]: frameLaunchCount, frameHesoCount, frameVZoneCount, frameSideCount,
//             frameMaxPinImpact, frameMaxPinImpactX, frameMaxPinImpactY
//   [21..25]: kruunCount, kruunActiveBalls, kruunGlow, frameKruunEntries, frameAttackerEntries
//   [26..33]: throughGlow, denchuGlow, attackerGlow, frameThroughEntries, frameDenchuEntries,
//             denchuHits, attackerHits, throughHits
//   [34]: wingOpenAngle
//   [35..36] (optional when array len >= 37): frameRightHighwayDrops, rightHighwayDrops
//   [37..38] (optional when array len >= 39): thirdWindmillAngle, rouletteWheelAngle
//   [39..41] (optional when array len >= 42): frameBumperHits, bumperGlow, frameUpperKruunDrops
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
    jsize telemetryLen = env->GetArrayLength(telemetryOut);
    if (maxBalls <= 0 || telemetryLen < 35) return 0;

    int activeCount = 0;
    vzone::TelemetrySnapshot snap{};
    vzone::FrameEventCounts counts{};

    {
        std::lock_guard<std::mutex> lock(state->mutex);
        state->world.step(deltaSeconds);
        snap = state->world.telemetry();
        counts = state->world.drainFrameCounts();
        activeCount = state->world.writeActiveBallTransforms(state->ballScratch.data(), maxBalls);
        state->audio->setKruunOrbitalSpeed(counts.maxKruunOrbitalSpeed);
    }

    if (activeCount > 0) {
        env->SetFloatArrayRegion(ballTransformsOut, 0, activeCount * 7, state->ballScratch.data());
    }

    float t[42] = {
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
        static_cast<float>(snap.throughHits),
        snap.wingOpenAngle,
        static_cast<float>(counts.rightHighwayDrops),
        static_cast<float>(snap.rightHighwayDrops),
        snap.thirdWindmillAngle,
        snap.rouletteWheelAngle,
        static_cast<float>(counts.bumperHits),
        snap.bumperGlow,
        static_cast<float>(counts.upperKruunDrops)
    };
    jsize writeLen = (telemetryLen >= 42) ? 42 : ((telemetryLen >= 39) ? 39 : ((telemetryLen >= 37) ? 37 : 35));
    env->SetFloatArrayRegion(telemetryOut, 0, writeLen, t);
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

// =============================================================================
// VZone 3D Arcade Medal Pusher JNI Bridge (com.vzone.pachinko.medal.MedalPusherNative)
// =============================================================================

JNIEXPORT jlong JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeCreate(JNIEnv* /*env*/, jclass /*cls*/) {
    auto* sim = new NativeMedalSim();
    return reinterpret_cast<jlong>(sim);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeDestroy(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* sim = fromMedalHandle(handle);
    if (!sim) return;
    sim->audio->stop();
    delete sim;
}

JNIEXPORT jboolean JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeStartAudio(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* sim = fromMedalHandle(handle);
    if (!sim) return JNI_FALSE;
    return sim->audio->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeStopAudio(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* sim = fromMedalHandle(handle);
    if (!sim) return;
    sim->audio->stop();
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeSetMuted(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jboolean muted
) {
    auto* sim = fromMedalHandle(handle);
    if (!sim) return;
    sim->audio->setMuted(muted == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeReset(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* sim = fromMedalHandle(handle);
    if (!sim) return;
    std::lock_guard<std::mutex> lock(sim->mutex);
    sim->world.reset();
}

JNIEXPORT jboolean JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeDropMedal(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jfloat aimNorm
) {
    auto* sim = fromMedalHandle(handle);
    if (!sim) return JNI_FALSE;
    std::lock_guard<std::mutex> lock(sim->mutex);
    return sim->world.dropMedal(aimNorm) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeSpawnTowerBonus(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* sim = fromMedalHandle(handle);
    if (!sim) return;
    std::lock_guard<std::mutex> lock(sim->mutex);
    sim->world.spawnTowerBonus();
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeTriggerJackpotShower(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jint count
) {
    auto* sim = fromMedalHandle(handle);
    if (!sim) return;
    std::lock_guard<std::mutex> lock(sim->mutex);
    sim->world.triggerJackpotShower(static_cast<int>(count));
}

JNIEXPORT void JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeAddCredits(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle,
    jlong delta
) {
    auto* sim = fromMedalHandle(handle);
    if (!sim) return;
    std::lock_guard<std::mutex> lock(sim->mutex);
    sim->world.addCredits(static_cast<int64_t>(delta));
}

JNIEXPORT jlong JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeGetCreditsLong(JNIEnv* /*env*/, jclass /*cls*/, jlong handle) {
    auto* sim = fromMedalHandle(handle);
    if (!sim) return 0;
    std::lock_guard<std::mutex> lock(sim->mutex);
    return static_cast<jlong>(sim->world.telemetry().credits);
}

JNIEXPORT jint JNICALL
Java_com_vzone_pachinko_medal_MedalPusherNative_nativeStepAndRead(
    JNIEnv* env,
    jclass /*cls*/,
    jlong handle,
    jfloat dt,
    jfloatArray bodiesOut,
    jfloatArray telemetryOut
) {
    auto* sim = fromMedalHandle(handle);
    if (!sim || !bodiesOut || !telemetryOut) return 0;

    jsize maxFloats = env->GetArrayLength(bodiesOut);
    int maxBodies = std::min(
        vzone::MedalWorld::MAX_MEDALS,
        static_cast<int>(maxFloats / vzone::MedalWorld::kFloatsPerBody)
    );
    jsize telemetryLen = env->GetArrayLength(telemetryOut);
    if (maxBodies <= 0 || telemetryLen < 15) return 0;

    int activeCount = 0;
    vzone::MedalTelemetry snap{};

    {
        std::lock_guard<std::mutex> lock(sim->mutex);
        sim->world.step(dt);

        int evCount = sim->world.drainAudioEvents(
            sim->audioScratch.data(),
            static_cast<int>(sim->audioScratch.size())
        );
        for (int i = 0; i < evCount; ++i) {
            const auto& mev = sim->audioScratch[static_cast<size_t>(i)];
            ++sim->pitchCounter;
            float seed = static_cast<float>((sim->pitchCounter * 2654435761u) & 0xFFFFu) / 65535.0f;
            float stereoX = clampf(mev.panX, -1.0f, 1.0f) * 0.20f;

            switch (mev.kind) {
                case vzone::MedalAudioEvent::kCoinClink: {
                    vzone::CollisionEvent cev{};
                    cev.pair = vzone::MaterialPair::SteelBrassPin;
                    cev.impactSpeed = clampf(mev.impactSpeed * 1.4f, 0.5f, 4.5f);
                    cev.x = stereoX;
                    cev.y = 0.25f;
                    cev.z = 0.0f;
                    cev.pitchSeed = seed;
                    sim->audio->enqueueEvent(cev);
                    break;
                }
                case vzone::MedalAudioEvent::kStainlessClack: {
                    vzone::CollisionEvent cev{};
                    cev.pair = vzone::MaterialPair::SteelSteelBall;
                    cev.impactSpeed = clampf(mev.impactSpeed * 1.3f, 0.5f, 4.2f);
                    cev.x = stereoX;
                    cev.y = 0.20f;
                    cev.z = 0.0f;
                    cev.pitchSeed = seed;
                    sim->audio->enqueueEvent(cev);
                    break;
                }
                case vzone::MedalAudioEvent::kPayoutDrop: {
                    vzone::CollisionEvent chuteEv{};
                    chuteEv.pair = vzone::MaterialPair::PocketSide;
                    chuteEv.impactSpeed = 2.8f;
                    chuteEv.x = stereoX;
                    chuteEv.y = 0.12f;
                    chuteEv.z = 0.0f;
                    chuteEv.pitchSeed = seed;
                    sim->audio->enqueueEvent(chuteEv);

                    vzone::CollisionEvent clinkEv{};
                    clinkEv.pair = vzone::MaterialPair::SteelBrassPin;
                    clinkEv.impactSpeed = 3.2f;
                    clinkEv.x = stereoX;
                    clinkEv.y = 0.14f;
                    clinkEv.z = 0.0f;
                    clinkEv.pitchSeed = std::fmod(seed + 0.37f, 1.0f);
                    sim->audio->enqueueEvent(clinkEv);
                    break;
                }
                case vzone::MedalAudioEvent::kCheckerWin: {
                    sim->audio->triggerStepUpChime(0.65f);
                    break;
                }
                case vzone::MedalAudioEvent::kJackpotFanfare: {
                    vzone::CollisionEvent fanfare{};
                    fanfare.pair = vzone::MaterialPair::FeverFanfare;
                    fanfare.impactSpeed = 3.5f;
                    fanfare.x = 0.0f;
                    fanfare.y = 0.27f;
                    fanfare.z = 0.01f;
                    fanfare.pitchSeed = 0.5f;
                    sim->audio->enqueueEvent(fanfare);
                    break;
                }
                default:
                    break;
            }
        }

        activeCount = sim->world.readBodies(sim->bodyScratch.data(), maxBodies);
        snap = sim->world.telemetry();
    }

    if (activeCount > 0) {
        env->SetFloatArrayRegion(
            bodiesOut,
            0,
            activeCount * vzone::MedalWorld::kFloatsPerBody,
            sim->bodyScratch.data()
        );
    }

    float t[15] = {
        static_cast<float>(snap.credits),
        static_cast<float>(snap.activeBodies),
        static_cast<float>(snap.totalDropped),
        static_cast<float>(snap.totalPaidOut),
        static_cast<float>(snap.framePayoutMedals),
        static_cast<float>(snap.framePayoutCount),
        static_cast<float>(snap.frameCheckerHits),
        static_cast<float>(snap.jackpotPool),
        snap.pusherZ,
        static_cast<float>(snap.slotDigit0),
        static_cast<float>(snap.slotDigit1),
        static_cast<float>(snap.slotDigit2),
        static_cast<float>(snap.slotPhase),
        snap.slotGlow,
        static_cast<float>(snap.towerRemainingCount)
    };
    env->SetFloatArrayRegion(telemetryOut, 0, 15, t);
    return activeCount;
}

}  // extern "C"
