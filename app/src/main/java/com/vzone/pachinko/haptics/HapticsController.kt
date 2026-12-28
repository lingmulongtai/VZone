package com.vzone.pachinko.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi

/**
 * Heavy-duty tactile haptic controller translating pachinko cabinet mechanics into full-strength
 * Android VibrationEffect.Composition primitives (API 30+/31+) with high-impact waveform fallbacks
 * for genuine chassis rumble across all Android actuators.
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

    /**
     * High-intensity parlor cabinet haptics ("爆振ゴリゴリモード").
     * Enabled by default for heavy multi-primitive mechanical punch and chassis rumble.
     */
    @Volatile
    var turboHaptics: Boolean = true

    private fun activeVibrator(): Vibrator? {
        if (!enabled) return null
        val v = vibrator ?: return null
        return if (v.hasVibrator()) v else null
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun supportsPrimitives(v: Vibrator, vararg primitives: Int): Boolean {
        return v.areAllPrimitivesSupported(*primitives)
    }

    private fun vibrateHeavy(
        v: Vibrator,
        api31Primitives: IntArray,
        buildApi31: () -> VibrationEffect,
        api30Primitives: IntArray,
        buildApi30: () -> VibrationEffect,
        fallbackTimings: LongArray,
        fallbackAmplitudes: IntArray
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            api31Primitives.isNotEmpty() &&
            supportsPrimitives(v, *api31Primitives)
        ) {
            v.vibrate(buildApi31())
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            api30Primitives.isNotEmpty() &&
            supportsPrimitives(v, *api30Primitives)
        ) {
            v.vibrate(buildApi30())
        } else {
            v.vibrate(VibrationEffect.createWaveform(fallbackTimings, fallbackAmplitudes, -1))
        }
    }

    fun onSolenoidLaunch(power: Float) {
        val v = activeVibrator() ?: return
        val p = power.coerceIn(0f, 1f)
        if (turboHaptics) {
            val lowScale = (0.76f + p * 0.24f).coerceIn(0.76f, 1.0f)
            val clickScale = (0.72f + p * 0.28f).coerceIn(0.72f, 1.0f)
            val amp1 = (205 + (p * 50f).toInt()).coerceIn(205, 255)
            val amp2 = (175 + (p * 75f).toInt()).coerceIn(175, 250)
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, lowScale)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clickScale, 8)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clickScale)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, lowScale, 8)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 15, 6, 12),
                fallbackAmplitudes = intArrayOf(0, amp1, 0, amp2)
            )
        } else {
            val scale = (0.30f + p * 0.38f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                supportsPrimitives(v, VibrationEffect.Composition.PRIMITIVE_TICK)
            ) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale)
                    .compose()
                v.vibrate(effect)
            } else {
                v.vibrate(VibrationEffect.createOneShot(12L, (scale * 165).toInt().coerceIn(35, 185)))
            }
        }
    }

    fun onHesoEntry() {
        val v = activeVibrator() ?: return
        if (turboHaptics) {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 14)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 16)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 16)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 18)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 28, 16, 38, 14, 26),
                fallbackAmplitudes = intArrayOf(0, 245, 0, 255, 0, 235)
            )
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                supportsPrimitives(
                    v,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                )
            ) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.55f, 22)
                    .compose()
                v.vibrate(effect)
            } else {
                v.vibrate(VibrationEffect.createOneShot(28L, 195))
            }
        }
    }

    fun onSidePocketEntry() {
        val v = activeVibrator() ?: return
        if (turboHaptics) {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.90f, 14)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.85f, 14)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 24, 12, 20),
                fallbackAmplitudes = intArrayOf(0, 235, 0, 205)
            )
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                supportsPrimitives(v, VibrationEffect.Composition.PRIMITIVE_CLICK)
            ) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.55f)
                    .compose()
                v.vibrate(effect)
            } else {
                v.vibrate(VibrationEffect.createOneShot(18L, 140))
            }
        }
    }

    fun onSakiBareAlert() {
        val v = activeVibrator() ?: return
        if (turboHaptics) {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_SPIN,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1.0f, 22)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 34)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 16)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 20)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1.0f, 26)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 24)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 1.0f, 24)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 26)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 75, 20, 58, 18, 115, 22, 90),
                fallbackAmplitudes = intArrayOf(0, 255, 0, 250, 0, 255, 0, 255)
            )
        } else {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.90f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.90f, 65)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.85f, 85)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.90f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.85f, 65)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 45, 55, 70),
                fallbackAmplitudes = intArrayOf(0, 235, 0, 225)
            )
        }
    }

    fun onKruunEntry() {
        val v = activeVibrator() ?: return
        if (turboHaptics) {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_SPIN,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 0.95f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 22)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.90f, 22)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 30, 14, 38),
                fallbackAmplitudes = intArrayOf(0, 220, 0, 245)
            )
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                supportsPrimitives(v, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE)
            ) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.72f)
                    .compose()
                v.vibrate(effect)
            } else {
                v.vibrate(VibrationEffect.createOneShot(22L, 165))
            }
        }
    }

    fun onReachHeartbeat(progress: Float) {
        val v = activeVibrator() ?: return
        val p = progress.coerceIn(0f, 1f)
        if (turboHaptics) {
            val thudScale = (0.72f + p * 0.28f).coerceIn(0.72f, 1.0f)
            val tickScale = (0.68f + p * 0.32f).coerceIn(0.68f, 1.0f)
            val amp1 = (190 + (p * 65f).toInt()).coerceIn(190, 255)
            val amp2 = (170 + (p * 85f).toInt()).coerceIn(170, 255)
            val dur1 = (28L + (p * 26f).toLong())
            val dur2 = (22L + (p * 24f).toLong())
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_SPIN,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi31 = {
                    val comp = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, thudScale)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, tickScale, 36)
                    if (p >= 0.55f) {
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, thudScale, 20)
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 14)
                    }
                    comp.compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, thudScale)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, tickScale, 36)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, dur1, 30, dur2),
                fallbackAmplitudes = intArrayOf(0, amp1, 0, amp2)
            )
        } else {
            val scale = (0.35f + p * 0.55f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                supportsPrimitives(v, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            ) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale)
                    .compose()
                v.vibrate(effect)
            } else {
                v.vibrate(VibrationEffect.createOneShot(14L, (scale * 190).toInt().coerceIn(40, 210)))
            }
        }
    }

    fun onNailHammerTap() {
        val v = activeVibrator() ?: return
        if (turboHaptics) {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.88f, 10)
                        .compose()
                },
                api30Primitives = intArrayOf(VibrationEffect.Composition.PRIMITIVE_CLICK),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 16, 10, 14),
                fallbackAmplitudes = intArrayOf(0, 240, 0, 195)
            )
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                supportsPrimitives(v, VibrationEffect.Composition.PRIMITIVE_CLICK)
            ) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.75f)
                    .compose()
                v.vibrate(effect)
            } else {
                v.vibrate(VibrationEffect.createOneShot(12L, 170))
            }
        }
    }

    /** Crisp double-buzz parlor warning pulse when shooting right during normal play. */
    fun onLeftShootWarning() {
        val v = activeVibrator() ?: return
        if (turboHaptics) {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_THUD
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 118)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.95f, 18)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 120)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 44, 96, 58),
                fallbackAmplitudes = intArrayOf(0, 255, 0, 255)
            )
        } else {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.75f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.85f, 140)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.75f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f, 140)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 24, 116, 36),
                fallbackAmplitudes = intArrayOf(0, 175, 0, 195)
            )
        }
    }

    fun onVZoneFever() {
        val v = activeVibrator() ?: return
        if (turboHaptics) {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_SPIN,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 20)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 16)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1.0f, 20)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 22)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 22)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 20)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 1.0f, 26)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1.0f, 24)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 22)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 22)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 24)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 22)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 1.0f, 28)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 24)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 74, 18, 94, 20, 68, 18, 132, 20, 106, 18, 175),
                fallbackAmplitudes = intArrayOf(0, 255, 0, 255, 0, 250, 0, 255, 0, 255, 0, 255)
            )
        } else {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.88f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.92f, 36)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f, 44)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.92f, 52)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 0.88f, 60)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.88f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.92f, 42)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 0.88f, 56)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 52, 32, 68, 32, 98),
                fallbackAmplitudes = intArrayOf(0, 225, 0, 248, 0, 248)
            )
        }
    }

    /** Violent mechanical double-slam + gear rattle when cabinet yakumono drops into lock. */
    fun onGimmickSlam() {
        val v = activeVibrator() ?: return
        if (turboHaptics) {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_SPIN,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 10)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 22)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 1.0f, 14)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 12)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 14)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.95f, 14)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.95f, 12)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 20)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_FALL
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 1.0f, 14)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 22)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 16)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 88, 18, 104, 16, 24, 12, 26, 12, 28, 16, 80),
                fallbackAmplitudes = intArrayOf(0, 255, 0, 255, 0, 225, 0, 238, 0, 215, 0, 255)
            )
        } else {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.85f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.80f, 28)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.80f, 26)
                        .compose()
                },
                api30Primitives = intArrayOf(VibrationEffect.Composition.PRIMITIVE_CLICK),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.80f, 30)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 44, 24, 52),
                fallbackAmplitudes = intArrayOf(0, 215, 0, 225)
            )
        }
    }

    /** Escalating heavy click + thud punch on every PUSH mash hit as charge gauge rises [0..1]. */
    fun onPushMashHit(gauge: Float) {
        val v = activeVibrator() ?: return
        val g = gauge.coerceIn(0f, 1f)
        if (turboHaptics) {
            val clickScale = (0.86f + g * 0.14f).coerceIn(0.86f, 1.0f)
            val thudScale = (0.70f + g * 0.30f).coerceIn(0.70f, 1.0f)
            val amp1 = (205 + (g * 50f).toInt()).coerceIn(205, 255)
            val amp2 = (185 + (g * 70f).toInt()).coerceIn(185, 255)
            val dur1 = (20L + (g * 22f).toLong())
            val dur2 = (18L + (g * 26f).toLong())
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                ),
                buildApi31 = {
                    val comp = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clickScale)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, thudScale, 10)
                    if (g >= 0.45f) {
                        comp.addPrimitive(
                            VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                            (0.78f + g * 0.22f).coerceIn(0.78f, 1.0f),
                            12
                        )
                    }
                    if (g >= 0.78f) {
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 14)
                    }
                    comp.compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                ),
                buildApi30 = {
                    val comp = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clickScale)
                    if (g >= 0.50f) {
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, thudScale, 12)
                    }
                    comp.compose()
                },
                fallbackTimings = longArrayOf(0, dur1, 10, dur2),
                fallbackAmplitudes = intArrayOf(0, amp1, 0, amp2)
            )
        } else {
            val scale = (0.45f + g * 0.40f).coerceIn(0.45f, 0.85f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                supportsPrimitives(v, VibrationEffect.Composition.PRIMITIVE_CLICK)
            ) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale)
                    .compose()
                v.vibrate(effect)
            } else {
                v.vibrate(VibrationEffect.createOneShot(14L, (scale * 200).toInt().coerceIn(80, 200)))
            }
        }
    }

    /** Surging impact ramp + explosion slam on 1500 -> 3000 -> 6000 -> 12000 bonus tier upgrades. */
    fun onBonusUpgradeTier() {
        val v = activeVibrator() ?: return
        if (turboHaptics) {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_SPIN,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.92f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.98f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 16)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 16)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1.0f, 20)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 20)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1.0f, 20)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 1.0f, 22)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 24)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 14)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.95f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 18)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 20)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 20)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 1.0f, 24)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 22)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 32, 12, 44, 12, 58, 14, 138, 18, 118, 16, 102),
                fallbackAmplitudes = intArrayOf(0, 215, 0, 240, 0, 255, 0, 255, 0, 255, 0, 255)
            )
        } else {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.85f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.92f, 34)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f, 26)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.85f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.92f, 34)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 36, 22, 66),
                fallbackAmplitudes = intArrayOf(0, 215, 0, 245)
            )
        }
    }

    /** Crisp white-rainbow detonation pulse on GIMMICK_CRASH & BONUS_UPGRADE step transitions. */
    fun onRainbowImpact() {
        val v = activeVibrator() ?: return
        if (turboHaptics) {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_SPIN,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 12)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1.0f, 16)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 14)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 18)
                        .compose()
                },
                api30Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 16)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f, 20)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 48, 14, 64, 14, 52),
                fallbackAmplitudes = intArrayOf(0, 255, 0, 255, 0, 245)
            )
        } else {
            vibrateHeavy(
                v = v,
                api31Primitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                buildApi31 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.85f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f, 18)
                        .compose()
                },
                api30Primitives = intArrayOf(VibrationEffect.Composition.PRIMITIVE_CLICK),
                buildApi30 = {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f)
                        .compose()
                },
                fallbackTimings = longArrayOf(0, 32, 16, 36),
                fallbackAmplitudes = intArrayOf(0, 210, 0, 220)
            )
        }
    }
}
