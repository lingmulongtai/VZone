package com.vzone.pachinko.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Tactile haptic controller translating pachinko mechanical events into crisp Android
 * VibrationEffect.Composition primitives (API 30+) with clean API 29 one-shot fallbacks.
 */
class HapticsController(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        mgr?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile
    var enabled: Boolean = true

    fun onSolenoidLaunch(power: Float) {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val scale = (0.28f + power.coerceIn(0f, 1f) * 0.38f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale)
                .compose()
            v.vibrate(effect)
        } else {
            v.vibrate(VibrationEffect.createOneShot(12L, (scale * 160).toInt().coerceIn(30, 180)))
        }
    }

    fun onHesoEntry() {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.55f, 22)
                .compose()
            v.vibrate(effect)
        } else {
            v.vibrate(VibrationEffect.createOneShot(28L, 195))
        }
    }

    fun onSidePocketEntry() {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.55f)
                .compose()
            v.vibrate(effect)
        } else {
            v.vibrate(VibrationEffect.createOneShot(18L, 140))
        }
    }

    fun onSakiBareAlert() {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 65)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.95f, 85)
                .compose()
            v.vibrate(effect)
        } else {
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 45, 55, 70), intArrayOf(0, 255, 0, 240), -1))
        }
    }

    fun onKruunEntry() {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.72f)
                .compose()
            v.vibrate(effect)
        } else {
            v.vibrate(VibrationEffect.createOneShot(22L, 165))
        }
    }

    fun onReachHeartbeat(progress: Float) {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val scale = (0.35f + progress.coerceIn(0f, 1f) * 0.55f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale)
                .compose()
            v.vibrate(effect)
        } else {
            v.vibrate(VibrationEffect.createOneShot(14L, (scale * 190).toInt().coerceIn(40, 210)))
        }
    }

    fun onNailHammerTap() {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.75f)
                .compose()
            v.vibrate(effect)
        } else {
            v.vibrate(VibrationEffect.createOneShot(12L, 170))
        }
    }

    fun onLeftShootWarning() {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.75f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.85f, 140)
                .compose()
            v.vibrate(effect)
        } else {
            v.vibrate(
                VibrationEffect.createWaveform(
                    longArrayOf(0, 24, 116, 36),
                    intArrayOf(0, 175, 0, 195),
                    -1
                )
            )
        }
    }

    fun onVZoneFever() {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.9f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 40)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 50)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 55)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 1.0f, 65)
                .compose()
            v.vibrate(effect)
        } else {
            v.vibrate(
                VibrationEffect.createWaveform(
                    longArrayOf(0, 50, 35, 65, 35, 95),
                    intArrayOf(0, 220, 0, 255, 0, 255),
                    -1
                )
            )
        }
    }
}
