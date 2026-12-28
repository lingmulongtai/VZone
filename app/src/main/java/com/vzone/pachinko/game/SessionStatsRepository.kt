package com.vzone.pachinko.game

import android.content.Context
import android.content.SharedPreferences

enum class ParlorTrophy(
    val title: String,
    val desc: String,
    val badgeIcon: String,
    val accentHex: Long
) {
    FIRST_HIT("初大当り達成", "初めての大当りを獲得", "★", 0xFFFFD046),
    TEN_THOUSAND_BALLS("万発突破!!", "持ち玉 10,000発 到達", "万", 0xFFFF466E),
    MEGA_12000("超12000 制覇", "超12000 BONUSを獲得", "極", 0xFF9C4DFF),
    HANEMONO_V_ZONE("物理V入賞!!", "3穴クルーン物理V入賞", "V", 0xFF2BE88A),
    FIVE_CHAIN("5連チャン突破", "RUSH 5連チャン達成", "連", 0xFF00E5FF),
    ALL_7_MACHINES("全22機種制覇", "全22機種すべてに着席", "王", 0xFFFF7A26)
}

data class MachineLifetimeRecord(
    val totalJackpots: Int = 0,
    val totalSpins: Int = 0,
    val maxCombo: Int = 0,
    val maxBonusBalls: Int = 0
)

/**
 * Lightweight local persistence for VZone parlor records & user custom settings:
 * Stores per-machine lifetime jackpots, spins, max rush combo, and max single bonus,
 * plus last seated machine and custom toggles so the parlor remembers your history across launches.
 */
class SessionStatsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): GameCustomSettings {
        val machineName = prefs.getString(KEY_MACHINE, MachineId.ONIGAKARI_2.name)
        val machineId = runCatching { MachineId.valueOf(machineName ?: "") }.getOrDefault(MachineId.ONIGAKARI_2)
        val specName = prefs.getString(KEY_SPEC, MachineSpecMode.ONIGAKARI_349.name)
        val specMode = runCatching { MachineSpecMode.valueOf(specName ?: "") }.getOrDefault(MachineSpecMode.ONIGAKARI_349)
        val rushName = prefs.getString(KEY_RUSH_STYLE, RushStyle.FAST_BLITZ.name)
        val rushStyle = runCatching { RushStyle.valueOf(rushName ?: "") }.getOrDefault(RushStyle.FAST_BLITZ)
        val reliabilityName = prefs.getString(KEY_SAKIBARE_RELIABILITY, SakiBareReliability.STANDARD_40.name)
        val sakiBareReliability = runCatching { SakiBareReliability.valueOf(reliabilityName ?: "") }
            .getOrDefault(SakiBareReliability.STANDARD_40)
        return GameCustomSettings(
            machineId = machineId,
            specMode = specMode,
            rushStyle = rushStyle,
            sakiBareEnabled = prefs.getBoolean(KEY_SAKIBARE, true),
            ochiburuEnabled = prefs.getBoolean(KEY_OCHIBURU, true),
            bgmEnabled = prefs.getBoolean(KEY_BGM, true),
            sakiBareReliability = sakiBareReliability
        )
    }

    fun saveSettings(settings: GameCustomSettings) {
        prefs.edit()
            .putString(KEY_MACHINE, settings.machineId.name)
            .putString(KEY_SPEC, settings.specMode.name)
            .putString(KEY_RUSH_STYLE, settings.rushStyle.name)
            .putBoolean(KEY_SAKIBARE, settings.sakiBareEnabled)
            .putBoolean(KEY_OCHIBURU, settings.ochiburuEnabled)
            .putBoolean(KEY_BGM, settings.bgmEnabled)
            .putString(KEY_SAKIBARE_RELIABILITY, settings.sakiBareReliability.name)
            .apply()
    }

    fun loadGyroEnabled(): Boolean = prefs.getBoolean(KEY_GYRO, true)

    fun saveGyroEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GYRO, enabled).apply()
    }

    fun loadTurboHaptics(): Boolean = prefs.getBoolean(KEY_TURBO_HAPTICS, true)

    fun saveTurboHaptics(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TURBO_HAPTICS, enabled).apply()
    }

    fun loadBgmOverrideIndex(): Int =
        prefs.getInt(KEY_BGM_OVERRIDE, -1).coerceIn(-1, MachineId.entries.lastIndex)

    fun saveBgmOverrideIndex(index: Int) {
        prefs.edit().putInt(KEY_BGM_OVERRIDE, index.coerceIn(-1, MachineId.entries.lastIndex)).apply()
    }

    fun loadBgmVolume(): Float = prefs.getFloat(KEY_BGM_VOL, 1.0f).coerceIn(0f, 1.5f)

    fun saveBgmVolume(vol: Float) {
        prefs.edit().putFloat(KEY_BGM_VOL, vol.coerceIn(0f, 1.5f)).apply()
    }

    fun loadSfxVolume(): Float = prefs.getFloat(KEY_SFX_VOL, 1.0f).coerceIn(0f, 1.5f)

    fun saveSfxVolume(vol: Float) {
        prefs.edit().putFloat(KEY_SFX_VOL, vol.coerceIn(0f, 1.5f)).apply()
    }

    fun loadParlorAmbienceEnabled(): Boolean = prefs.getBoolean(KEY_PARLOR_AMBIENCE, true)

    fun saveParlorAmbienceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PARLOR_AMBIENCE, enabled).apply()
    }

    fun loadTrajectoryGuideEnabled(): Boolean = prefs.getBoolean(KEY_TRAJECTORY_GUIDE, false)

    fun saveTrajectoryGuideEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TRAJECTORY_GUIDE, enabled).apply()
    }

    fun loadUnlockedTrophies(): Set<ParlorTrophy> {
        val raw = prefs.getStringSet(KEY_TROPHIES, emptySet()).orEmpty()
        val parsed = raw.mapNotNull { name -> runCatching { ParlorTrophy.valueOf(name) }.getOrNull() }.toMutableSet()
        // Codex P1: Full-island crown strictly requires seating ALL current catalog machines;
        // migrate persisted set too so later seating the 9th machine triggers unlockTrophy() cleanly!
        if (ParlorTrophy.ALL_7_MACHINES in parsed) {
            val seated = prefs.getStringSet(KEY_SEATED_MACHINES, emptySet()).orEmpty()
            val allSeated = MachineId.entries.all { it.name in seated }
            if (!allSeated) {
                parsed.remove(ParlorTrophy.ALL_7_MACHINES)
                prefs.edit().putStringSet(KEY_TROPHIES, parsed.map { it.name }.toSet()).apply()
            }
        }
        return parsed
    }

    fun unlockTrophy(trophy: ParlorTrophy): Boolean {
        val cur = prefs.getStringSet(KEY_TROPHIES, emptySet()).orEmpty().toMutableSet()
        if (!cur.add(trophy.name)) return false
        prefs.edit().putStringSet(KEY_TROPHIES, cur).apply()
        return true
    }

    fun loadSeatedMachines(): Set<MachineId> {
        val raw = prefs.getStringSet(KEY_SEATED_MACHINES, emptySet()).orEmpty()
        return raw.mapNotNull { name -> runCatching { MachineId.valueOf(name) }.getOrNull() }.toSet()
    }

    fun recordMachineSeated(machineId: MachineId): Set<MachineId> {
        val cur = prefs.getStringSet(KEY_SEATED_MACHINES, emptySet()).orEmpty().toMutableSet()
        cur.add(machineId.name)
        prefs.edit().putStringSet(KEY_SEATED_MACHINES, cur).apply()
        return cur.mapNotNull { name -> runCatching { MachineId.valueOf(name) }.getOrNull() }.toSet()
    }

    fun loadRecord(machineId: MachineId): MachineLifetimeRecord {
        val p = "rec_${machineId.name}_"
        return MachineLifetimeRecord(
            totalJackpots = prefs.getInt("${p}bb", 0),
            totalSpins = prefs.getInt("${p}spins", 0),
            maxCombo = prefs.getInt("${p}maxCombo", 0),
            maxBonusBalls = prefs.getInt("${p}maxBonus", 0)
        )
    }

    fun loadAllRecords(): Map<MachineId, MachineLifetimeRecord> =
        MachineId.entries.associateWith { loadRecord(it) }

    fun recordJackpot(machineId: MachineId, combo: Int, bonusBalls: Int): MachineLifetimeRecord {
        val cur = loadRecord(machineId)
        val next = cur.copy(
            totalJackpots = cur.totalJackpots + 1,
            maxCombo = maxOf(cur.maxCombo, combo),
            maxBonusBalls = maxOf(cur.maxBonusBalls, bonusBalls)
        )
        saveRecord(machineId, next)
        return next
    }

    fun addSpins(machineId: MachineId, delta: Int): MachineLifetimeRecord {
        if (delta <= 0) return loadRecord(machineId)
        val cur = loadRecord(machineId)
        val next = cur.copy(totalSpins = cur.totalSpins + delta)
        saveRecord(machineId, next)
        return next
    }

    private fun saveRecord(machineId: MachineId, rec: MachineLifetimeRecord) {
        val p = "rec_${machineId.name}_"
        prefs.edit()
            .putInt("${p}bb", rec.totalJackpots)
            .putInt("${p}spins", rec.totalSpins)
            .putInt("${p}maxCombo", rec.maxCombo)
            .putInt("${p}maxBonus", rec.maxBonusBalls)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "vzone_parlor_records_v1"
        private const val KEY_MACHINE = "last_machine"
        private const val KEY_SPEC = "spec_mode"
        private const val KEY_RUSH_STYLE = "rush_style"
        private const val KEY_SAKIBARE = "sakibare"
        private const val KEY_SAKIBARE_RELIABILITY = "sakibare_reliability"
        private const val KEY_OCHIBURU = "ochiburu"
        private const val KEY_BGM = "bgm"
        private const val KEY_GYRO = "gyro"
        private const val KEY_TURBO_HAPTICS = "turbo_haptics"
        private const val KEY_BGM_OVERRIDE = "bgm_override_idx"
        private const val KEY_BGM_VOL = "bgm_volume"
        private const val KEY_SFX_VOL = "sfx_volume"
        private const val KEY_TROPHIES = "unlocked_trophies"
        private const val KEY_SEATED_MACHINES = "seated_machines"
        private const val KEY_PARLOR_AMBIENCE = "parlor_ambience"
        private const val KEY_TRAJECTORY_GUIDE = "trajectory_guide"
    }
}
