package com.vzone.pachinko.game

enum class MachineId(val themeIndex: Int, val isHanemono: Boolean = false) {
    ONIGAKARI_2(0),
    EVA_IMPACT(1),
    GARO_GOLD(2),
    OCEAN_PARADISE(3),
    NEON_CYBER(4),
    HANEMONO_CLASSIC(5, isHanemono = true),
    HAOU_FIST(6),
    LUPIN_TRIGGER(7),
    SENGOKU_ZAN(8),
    STELLAR_ANGEL(9),
    RAIJIN_GOD(10),
    DRAGON_PHOENIX(11),
    CRIMSON_VALKYRIE(12),
    ROYAL_PHARAOH(13, isHanemono = true)
}

enum class RushStyle(val label: String, val desc: String) {
    FAST_BLITZ("高速即当り", "脳が震える超高速消化"),
    MERIHARI_SAKIBARE("先バレ特化", "ポキューン告知で即悶絶"),
    COUNTDOWN_THRILL("カウントダウン", "3・2・1 の激震告知")
}

data class CabinetThemeColors(
    val armorPrimary: FloatArray,      // Main lower 3D armor (Pearl White / Eva Violet / 24K Gold / Aqua Pearl / Cyber Chrome)
    val armorAccent: FloatArray,       // Secondary angular inlays ONLY (chassis/speaker skirt stays obsidian!)
    val upperFrame: FloatArray,        // Upper ornate circular bezel & wings
    val gimmickMetal: FloatArray,      // Signature 3D drop-down centerpiece gimmick color
    val handleKnob: FloatArray,        // 3D rotary handle finish
    val ledIdleA: FloatArray,          // Idle LED wing gradient A
    val ledIdleB: FloatArray,          // Idle LED wing gradient B
    val pushCoreIdle: FloatArray,      // 3D Crystal PUSH tower idle core glow
    val throughColor: FloatArray,      // Right-highway Through-Gate accent
    val denchuColor: FloatArray,       // Right-highway Denchu wing accent
    val hesoColor: FloatArray,         // Center Heso pocket cup accent
    val accentHex: Long,               // Compose UI primary accent
    val secondaryHex: Long             // Compose UI secondary accent
)

data class MachineDefinition(
    val id: MachineId,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    val typeTag: String,               // "LT / 12000", "V-ST 81%", "LT 9000", "甘デジ 1/99", "神速 85%"
    val specBadge: String,
    val authenticNormalProb: Float,
    val practiceNormalProb: Float,
    val authenticRushProb: Float,
    val practiceRushProb: Float,
    val stSpins: Int,
    val rushEntryRate: Float,
    val sakiBareCallout: String,
    val cutInCallout: String,
    val spReachTitle: String,
    val rushTitle: String,
    val bonusTiers: List<Int>,
    val prefersMashPush: Boolean,
    val hasFishSwarm: Boolean = false,
    val theme: CabinetThemeColors
) {
    /** Exact ST continuation probability: 1 - (1 - authenticRushProb)^stSpins. */
    val authenticContinuationRate: Float
        get() {
            val missProb = (1.0 - authenticRushProb.toDouble()).coerceIn(0.0, 1.0)
            return (1.0 - Math.pow(missProb, stSpins.toDouble())).toFloat()
        }
}

/**
 * 14-Machine Flagship Parlor Floor Catalog ("VZone パチンコ島"):
 * Each machine ships its own 3D drop-down gimmick geometry, bespoke playfield backplate artwork,
 * distinct 3D cabinet PBR colorway, unique LCD cinema & cut-ins, and authentic Japanese pachinko spec!
 */
object PachinkoMachineCatalog {
    val machines: List<MachineDefinition> = listOf(
        MachineDefinition(
            id = MachineId.ONIGAKARI_2,
            title = "e Re:鬼がかり 2",
            shortTitle = "鬼がかり2",
            subtitle = "GRAPHICA 白金枠 · 先バレ＆超12000",
            typeTag = "LT 12000",
            specBadge = "1/349 · ST144 · 最大12000",
            authenticNormalProb = 1f / 349.9f,
            practiceNormalProb = 1f / 16f,
            // 1 - (1 - 1/98.0)^144 = 77.17% authentic e Re:Zero 2 ST144 continuation rate!
            authenticRushProb = 1f / 98.0f,
            practiceRushProb = 1f / 4.2f,
            stSpins = 144,
            rushEntryRate = 0.55f,
            sakiBareCallout = "ポキューン!! 先バレ発生!!",
            cutInCallout = "鬼がかってますね!!",
            spReachTitle = "白鯨攻略戦 SPリーチ",
            rushTitle = "脳が震える RUSH",
            bonusTiers = listOf(1500, 3000, 6000, 12000),
            prefersMashPush = false,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.93f, 0.95f, 0.98f),
                armorAccent = floatArrayOf(0.055f, 0.060f, 0.082f),
                upperFrame = floatArrayOf(0.96f, 0.80f, 0.42f),
                gimmickMetal = floatArrayOf(0.98f, 0.76f, 0.26f),
                handleKnob = floatArrayOf(0.93f, 0.95f, 0.98f),
                ledIdleA = floatArrayOf(0.52f, 0.84f, 1.0f),
                ledIdleB = floatArrayOf(0.95f, 0.36f, 0.96f),
                pushCoreIdle = floatArrayOf(0.76f, 0.86f, 1.0f),
                throughColor = floatArrayOf(0.24f, 0.90f, 1.0f),
                denchuColor = floatArrayOf(0.98f, 0.22f, 0.78f),
                hesoColor = floatArrayOf(0.94f, 0.14f, 0.34f),
                accentHex = 0xFFFF3666,
                secondaryHex = 0xFFFFC847
            )
        ),
        MachineDefinition(
            id = MachineId.EVA_IMPACT,
            title = "e 蒼穹のヴァルキリー IMPACT",
            shortTitle = "ヴァルキリー",
            subtitle = "初号機バイオレット枠 · 王道V-ST 81%",
            typeTag = "V-ST 81%",
            specBadge = "1/319 · ST163 · ALL1500",
            authenticNormalProb = 1f / 319.7f,
            practiceNormalProb = 1f / 14f,
            // 1 - (1 - 1/98.5)^163 = 81.05% exact V-ST163 continuation rate!
            authenticRushProb = 1f / 98.5f,
            practiceRushProb = 1f / 3.8f,
            stSpins = 163,
            rushEntryRate = 0.70f,
            sakiBareCallout = "IMPACT FLASH!! 確定告知!!",
            cutInCallout = "ATフィールド全開!!",
            spReachTitle = "使徒迎撃 · 最終決戦 SP",
            rushTitle = "暴走 IMPACT RUSH",
            bonusTiers = listOf(1500, 3000, 4500),
            prefersMashPush = false,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.24f, 0.11f, 0.46f),
                armorAccent = floatArrayOf(0.10f, 0.92f, 0.38f),
                upperFrame = floatArrayOf(0.30f, 0.16f, 0.56f),
                gimmickMetal = floatArrayOf(0.16f, 0.96f, 0.44f),
                handleKnob = floatArrayOf(0.22f, 0.92f, 0.42f),
                ledIdleA = floatArrayOf(0.16f, 1.0f, 0.42f),
                ledIdleB = floatArrayOf(0.68f, 0.22f, 1.0f),
                pushCoreIdle = floatArrayOf(0.22f, 1.0f, 0.48f),
                throughColor = floatArrayOf(0.20f, 1.0f, 0.46f),
                denchuColor = floatArrayOf(0.74f, 0.24f, 1.0f),
                hesoColor = floatArrayOf(1.0f, 0.54f, 0.10f),
                accentHex = 0xFF28FF72,
                secondaryHex = 0xFFB85CFF
            )
        ),
        MachineDefinition(
            id = MachineId.GARO_GOLD,
            title = "P 黄金牙狼 GOD SLAYER",
            shortTitle = "黄金牙狼",
            subtitle = "極限24Kフルゴールド枠 · 魔戒剣連打LT",
            typeTag = "LT 9000",
            specBadge = "1/399 LT · ALL3000〜9000",
            authenticNormalProb = 1f / 399.0f,
            practiceNormalProb = 1f / 13f,
            // 1 - (1 - 1/72.5)^120 = 81.11% authentic LT ST120 continuation rate!
            authenticRushProb = 1f / 72.5f,
            practiceRushProb = 1f / 4.0f,
            stSpins = 120,
            rushEntryRate = 0.62f,
            sakiBareCallout = "魔戒フラッシュ!! 黄金騎士召喚!!",
            cutInCallout = "陰我を断ち斬る!!",
            spReachTitle = "黄金騎士 vs 暗黒神獣 SP",
            rushTitle = "極限 魔戒 GOD RUSH",
            bonusTiers = listOf(3000, 6000, 9000),
            prefersMashPush = true,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.96f, 0.74f, 0.20f),
                armorAccent = floatArrayOf(0.32f, 0.04f, 0.08f),
                upperFrame = floatArrayOf(1.0f, 0.80f, 0.24f),
                gimmickMetal = floatArrayOf(1.0f, 0.84f, 0.22f),
                handleKnob = floatArrayOf(1.0f, 0.78f, 0.22f),
                ledIdleA = floatArrayOf(1.0f, 0.78f, 0.14f),
                ledIdleB = floatArrayOf(1.0f, 0.12f, 0.20f),
                pushCoreIdle = floatArrayOf(1.0f, 0.74f, 0.16f),
                throughColor = floatArrayOf(1.0f, 0.80f, 0.20f),
                denchuColor = floatArrayOf(1.0f, 0.18f, 0.24f),
                hesoColor = floatArrayOf(1.0f, 0.24f, 0.12f),
                accentHex = 0xFFFFD036,
                secondaryHex = 0xFFFF2442
            )
        ),
        MachineDefinition(
            id = MachineId.OCEAN_PARADISE,
            title = "P 沖海ラグーン・マリンFEVER",
            shortTitle = "沖海マリン",
            subtitle = "南国パールブルー枠 · 甘デジ＆魚群予告!!",
            typeTag = "甘デジ 1/99",
            specBadge = "1/99 · 確変75% · 魚群＆キュイン",
            authenticNormalProb = 1f / 99.9f,
            practiceNormalProb = 1f / 10f,
            // 1 - (1 - 1/51.0)^70 = 75.00% exact Ama-Deji ST70 continuation rate!
            authenticRushProb = 1f / 51.0f,
            practiceRushProb = 1f / 3.2f,
            stSpins = 70,
            rushEntryRate = 0.75f,
            sakiBareCallout = "キュイン!! ハイビスカス一発告知!!",
            cutInCallout = "魚群到来!! 大チャンス!!",
            spReachTitle = "サンゴ礁ワリン＆魚群 SP",
            rushTitle = "南国パラダイス RUSH",
            bonusTiers = listOf(1000, 1500, 3000),
            prefersMashPush = false,
            hasFishSwarm = true,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.14f, 0.74f, 0.94f),
                armorAccent = floatArrayOf(1.0f, 0.44f, 0.14f),
                upperFrame = floatArrayOf(0.24f, 0.84f, 0.98f),
                gimmickMetal = floatArrayOf(1.0f, 0.88f, 0.72f),
                handleKnob = floatArrayOf(1.0f, 0.56f, 0.20f),
                ledIdleA = floatArrayOf(0.14f, 0.94f, 1.0f),
                ledIdleB = floatArrayOf(1.0f, 0.52f, 0.18f),
                pushCoreIdle = floatArrayOf(0.42f, 0.96f, 1.0f),
                throughColor = floatArrayOf(0.22f, 0.96f, 1.0f),
                denchuColor = floatArrayOf(1.0f, 0.54f, 0.18f),
                hesoColor = floatArrayOf(1.0f, 0.34f, 0.56f),
                accentHex = 0xFF1CE8FF,
                secondaryHex = 0xFFFF7A26
            )
        ),
        MachineDefinition(
            id = MachineId.NEON_CYBER,
            title = "P 機動戦姫 NEON CYBERPUNK",
            shortTitle = "機動戦姫",
            subtitle = "クローム×ネオンシアン枠 · 神速継続85%",
            typeTag = "神速 85%",
            specBadge = "1/199 · 継続85% · 絶唱連打",
            authenticNormalProb = 1f / 199.8f,
            practiceNormalProb = 1f / 12f,
            // 1 - (1 - 1/52.7)^99 = 85.00% exact ST99 continuation rate!
            authenticRushProb = 1f / 52.7f,
            practiceRushProb = 1f / 3.4f,
            stSpins = 99,
            rushEntryRate = 0.65f,
            sakiBareCallout = "OVERDRIVE!! 絶唱アラート!!",
            cutInCallout = "絶唱覚醒!! シンクロ率400%!!",
            spReachTitle = "星天ライブ · 絶唱限界突破 SP",
            rushTitle = "神速 OVERDRIVE RUSH",
            bonusTiers = listOf(1500, 3000, 6000),
            prefersMashPush = true,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.76f, 0.84f, 0.94f),
                armorAccent = floatArrayOf(1.0f, 0.12f, 0.58f),
                upperFrame = floatArrayOf(0.22f, 0.88f, 1.0f),
                gimmickMetal = floatArrayOf(0.24f, 0.94f, 1.0f),
                handleKnob = floatArrayOf(1.0f, 0.20f, 0.64f),
                ledIdleA = floatArrayOf(0.12f, 0.96f, 1.0f),
                ledIdleB = floatArrayOf(1.0f, 0.14f, 0.68f),
                pushCoreIdle = floatArrayOf(0.24f, 0.96f, 1.0f),
                throughColor = floatArrayOf(0.18f, 0.98f, 1.0f),
                denchuColor = floatArrayOf(1.0f, 0.16f, 0.66f),
                hesoColor = floatArrayOf(1.0f, 0.18f, 0.62f),
                accentHex = 0xFF00F0FF,
                secondaryHex = 0xFFFF2496
            )
        ),
        MachineDefinition(
            id = MachineId.HANEMONO_CLASSIC,
            title = "P 羽根モノ・V-ZONE クラシック",
            shortTitle = "羽根Vクラ",
            subtitle = "マホガニー×アンティーク真鍮枠 · 16R物理V役物",
            typeTag = "羽根モノ V",
            specBadge = "1/28 物理V · 16R連チャン · 4800発",
            authenticNormalProb = 1f / 28.0f,
            practiceNormalProb = 1f / 8f,
            authenticRushProb = 1f / 12.0f,
            practiceRushProb = 1f / 2.8f,
            stSpins = 32,
            rushEntryRate = 0.80f,
            sakiBareCallout = "チーン!! V役物全開!!",
            cutInCallout = "Vゾーン入賞大チャンス!!",
            spReachTitle = "黄金羽根・3穴クルーン決戦",
            rushTitle = "レトロ豪華 16R 連チャン!!",
            bonusTiers = listOf(1200, 2400, 4800),
            prefersMashPush = false,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.46f, 0.14f, 0.16f),
                armorAccent = floatArrayOf(0.92f, 0.72f, 0.26f),
                upperFrame = floatArrayOf(0.88f, 0.66f, 0.24f),
                gimmickMetal = floatArrayOf(0.96f, 0.76f, 0.28f),
                handleKnob = floatArrayOf(0.92f, 0.74f, 0.30f),
                ledIdleA = floatArrayOf(1.0f, 0.78f, 0.28f),
                ledIdleB = floatArrayOf(0.18f, 0.88f, 0.56f),
                pushCoreIdle = floatArrayOf(1.0f, 0.82f, 0.36f),
                throughColor = floatArrayOf(0.24f, 0.92f, 0.60f),
                denchuColor = floatArrayOf(1.0f, 0.72f, 0.22f),
                hesoColor = floatArrayOf(0.94f, 0.22f, 0.24f),
                accentHex = 0xFFFFC247,
                secondaryHex = 0xFF2BE88A
            )
        ),
        MachineDefinition(
            id = MachineId.HAOU_FIST,
            title = "e 覇王・北斗拳王 BATTLE",
            shortTitle = "覇王拳王",
            subtitle = "紅蓮鉄鋼×七星クローム枠 · 84%バトルループ",
            typeTag = "BATTLE 84%",
            specBadge = "1/319 · 84%バトル · 最大4500発",
            authenticNormalProb = 1f / 319.7f,
            practiceNormalProb = 1f / 11f,
            // 1 - (1 - 1/70.35)^128 = 84.0% authentic Battle Loop continuation rate!
            authenticRushProb = 1f / 70.35f,
            practiceRushProb = 1f / 3.2f,
            stSpins = 128,
            rushEntryRate = 0.66f,
            sakiBareCallout = "七星烈火フラッシュ!! 覇王降臨!!",
            cutInCallout = "我が拳に一片の悔いなし!!",
            spReachTitle = "覇王決戦 · 昇天奥義 SP",
            rushTitle = "極限 BATTLE MODE 84%",
            bonusTiers = listOf(1500, 3000, 4500),
            prefersMashPush = true,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.16f, 0.14f, 0.18f),
                armorAccent = floatArrayOf(0.94f, 0.14f, 0.12f),
                upperFrame = floatArrayOf(0.84f, 0.18f, 0.14f),
                gimmickMetal = floatArrayOf(1.0f, 0.56f, 0.14f),
                handleKnob = floatArrayOf(0.92f, 0.16f, 0.14f),
                ledIdleA = floatArrayOf(1.0f, 0.24f, 0.10f),
                ledIdleB = floatArrayOf(1.0f, 0.78f, 0.16f),
                pushCoreIdle = floatArrayOf(1.0f, 0.36f, 0.14f),
                throughColor = floatArrayOf(1.0f, 0.62f, 0.16f),
                denchuColor = floatArrayOf(1.0f, 0.16f, 0.16f),
                hesoColor = floatArrayOf(1.0f, 0.34f, 0.10f),
                accentHex = 0xFFFF3D24,
                secondaryHex = 0xFFFFB020
            )
        ),
        MachineDefinition(
            id = MachineId.LUPIN_TRIGGER,
            title = "P 怪盗ルパン・トリガー GOLD",
            shortTitle = "怪盗ルパン",
            subtitle = "ミッドナイト翠玉×24K金庫枠 · トリガー81%",
            typeTag = "TRIGGER 81%",
            specBadge = "1/319 · ST100 · 最大4500発",
            authenticNormalProb = 1f / 319.7f,
            practiceNormalProb = 1f / 11f,
            // 1 - (1 - 1/60.5)^100 = 81.1% exact ST100 continuation rate!
            authenticRushProb = 1f / 60.5f,
            practiceRushProb = 1f / 3.4f,
            stSpins = 100,
            rushEntryRate = 0.72f,
            sakiBareCallout = "TRIGGER FLASH!! 黄金の金庫解錠!!",
            cutInCallout = "お宝は頂戴したぜ!!",
            spReachTitle = "モンテカルロ大金庫 · 脱出 SP",
            rushTitle = "GOLDEN HEIST RUSH 81%",
            bonusTiers = listOf(1500, 3000, 4500),
            prefersMashPush = true,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.06f, 0.24f, 0.18f),
                armorAccent = floatArrayOf(0.98f, 0.80f, 0.24f),
                upperFrame = floatArrayOf(0.10f, 0.36f, 0.26f),
                gimmickMetal = floatArrayOf(0.18f, 0.94f, 0.58f),
                handleKnob = floatArrayOf(0.98f, 0.80f, 0.22f),
                ledIdleA = floatArrayOf(0.14f, 0.96f, 0.58f),
                ledIdleB = floatArrayOf(1.0f, 0.82f, 0.20f),
                pushCoreIdle = floatArrayOf(0.20f, 0.98f, 0.62f),
                throughColor = floatArrayOf(0.18f, 0.96f, 0.62f),
                denchuColor = floatArrayOf(1.0f, 0.78f, 0.18f),
                hesoColor = floatArrayOf(1.0f, 0.24f, 0.34f),
                accentHex = 0xFF1CE896,
                secondaryHex = 0xFFFFD046
            )
        ),
        MachineDefinition(
            id = MachineId.SENGOKU_ZAN,
            title = "e 戦国・天下無双 斬",
            shortTitle = "戦国無双",
            subtitle = "黒漆蒔絵×朱鳥居枠 · 抜刀斬撃ST 82%",
            typeTag = "天下 82%",
            specBadge = "1/319 · ST130 · 最大6000発",
            authenticNormalProb = 1f / 319.7f,
            practiceNormalProb = 1f / 11f,
            // 1 - (1 - 1/76.2)^130 = 82.05% exact ST130 continuation rate!
            authenticRushProb = 1f / 76.2f,
            practiceRushProb = 1f / 3.3f,
            stSpins = 130,
            rushEntryRate = 0.70f,
            sakiBareCallout = "抜刀一閃!! 天下無双フラッシュ!!",
            cutInCallout = "いざ参らん!! 天下統一の刻!!",
            spReachTitle = "本能寺炎上 · 一騎討ち SP",
            rushTitle = "天下無双 斬 RUSH 82%",
            bonusTiers = listOf(1500, 3000, 6000),
            prefersMashPush = true,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.08f, 0.06f, 0.09f),
                armorAccent = floatArrayOf(0.94f, 0.14f, 0.18f),
                upperFrame = floatArrayOf(0.92f, 0.70f, 0.22f),
                gimmickMetal = floatArrayOf(0.98f, 0.80f, 0.28f),
                handleKnob = floatArrayOf(0.70f, 0.05f, 0.08f),
                ledIdleA = floatArrayOf(1.0f, 0.18f, 0.30f),
                ledIdleB = floatArrayOf(1.0f, 0.78f, 0.22f),
                pushCoreIdle = floatArrayOf(1.0f, 0.34f, 0.44f),
                throughColor = floatArrayOf(1.0f, 0.76f, 0.22f),
                denchuColor = floatArrayOf(1.0f, 0.18f, 0.32f),
                hesoColor = floatArrayOf(0.96f, 0.14f, 0.24f),
                accentHex = 0xFFFF2848,
                secondaryHex = 0xFFFFCA3A
            )
        ),
        MachineDefinition(
            id = MachineId.STELLAR_ANGEL,
            title = "e 蒼星・アークエンジェル ∞",
            shortTitle = "蒼星天使∞",
            subtitle = "白金聖堂×蒼玉ローズゴールド枠 · LT継続88%",
            typeTag = "LT 88%",
            specBadge = "1/319 · ST150 · 継続88% 9000発",
            authenticNormalProb = 1f / 319.7f,
            practiceNormalProb = 1f / 10f,
            // 1 - (1 - 1/70.8)^150 = 88.16% exact ST150 high-continuation Lucky Trigger!
            authenticRushProb = 1f / 70.8f,
            practiceRushProb = 1f / 3.0f,
            stSpins = 150,
            rushEntryRate = 0.65f,
            sakiBareCallout = "SERAPH CHIME!! 蒼星の福音告知!!",
            cutInCallout = "六翼覚醒!! 永遠の祝福を!!",
            spReachTitle = "星天大聖堂 · 六翼降臨 SP",
            rushTitle = "STELLAR INFINITY RUSH 88%",
            bonusTiers = listOf(1500, 3000, 6000, 9000),
            prefersMashPush = false,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.92f, 0.94f, 0.99f),
                armorAccent = floatArrayOf(0.14f, 0.44f, 0.96f),
                upperFrame = floatArrayOf(0.94f, 0.72f, 0.62f),
                gimmickMetal = floatArrayOf(0.96f, 0.84f, 0.72f),
                handleKnob = floatArrayOf(0.18f, 0.48f, 0.96f),
                ledIdleA = floatArrayOf(0.28f, 0.68f, 1.0f),
                ledIdleB = floatArrayOf(1.0f, 0.56f, 0.76f),
                pushCoreIdle = floatArrayOf(0.52f, 0.80f, 1.0f),
                throughColor = floatArrayOf(0.32f, 0.76f, 1.0f),
                denchuColor = floatArrayOf(1.0f, 0.52f, 0.74f),
                hesoColor = floatArrayOf(0.24f, 0.58f, 1.0f),
                accentHex = 0xFF3E9BFF,
                secondaryHex = 0xFFFF88B8
            )
        ),
        MachineDefinition(
            id = MachineId.RAIJIN_GOD,
            title = "P 雷神・サンダーボルト GOD",
            shortTitle = "雷神GOD",
            subtitle = "黒曜雷神×電撃シアン×黄金雷鼓枠 · LT 84.5%",
            typeTag = "雷神 84%",
            specBadge = "1/319 · ST120 · 継続84.5% 7500発",
            authenticNormalProb = 1f / 319.7f,
            practiceNormalProb = 1f / 10f,
            // 1 - (1 - 1/64.8)^120 = 84.53% exact ST120 continuation rate!
            authenticRushProb = 1f / 64.8f,
            practiceRushProb = 1f / 3.1f,
            stSpins = 120,
            rushEntryRate = 0.68f,
            sakiBareCallout = "THUNDER STRIKE!! 雷神落雷フラッシュ!!",
            cutInCallout = "天界震動!! 雷神サンダーボルト降臨!!",
            spReachTitle = "黒曜雷神殿 · 天雷降臨 SP",
            rushTitle = "THUNDERBOLT GOD RUSH 84.5%",
            bonusTiers = listOf(1500, 3000, 4500, 7500),
            prefersMashPush = true,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.08f, 0.09f, 0.14f),
                armorAccent = floatArrayOf(0.10f, 0.86f, 1.0f),
                upperFrame = floatArrayOf(0.95f, 0.78f, 0.24f),
                gimmickMetal = floatArrayOf(0.98f, 0.82f, 0.28f),
                handleKnob = floatArrayOf(0.10f, 0.78f, 0.98f),
                ledIdleA = floatArrayOf(0.12f, 0.92f, 1.0f),
                ledIdleB = floatArrayOf(0.76f, 0.28f, 1.0f),
                pushCoreIdle = floatArrayOf(0.22f, 0.92f, 1.0f),
                throughColor = floatArrayOf(0.18f, 0.94f, 1.0f),
                denchuColor = floatArrayOf(0.80f, 0.30f, 1.0f),
                hesoColor = floatArrayOf(0.16f, 0.88f, 1.0f),
                accentHex = 0xFF1CE8FF,
                secondaryHex = 0xFFC054FF
            )
        ),
        MachineDefinition(
            id = MachineId.DRAGON_PHOENIX,
            title = "e V-ZONE 龍凰・ミレニアム Ω",
            shortTitle = "龍凰Ω",
            subtitle = "皇帝翡翠×紅蓮鳳凰×純24K金枠 · LT継続90%",
            typeTag = "Ω 90%",
            specBadge = "1/319.7 · ST160 · 継続90% 10500発",
            authenticNormalProb = 1f / 319.7f,
            practiceNormalProb = 1f / 9f,
            // 1 - (1 - 1/70.0)^160 = 90.00% exact Grand Milestone ST160 Lucky Trigger!
            authenticRushProb = 1f / 70.0f,
            practiceRushProb = 1f / 2.8f,
            stSpins = 160,
            rushEntryRate = 0.68f,
            sakiBareCallout = "DRAGON ROAR!! 龍凰覚醒フラッシュ!!",
            cutInCallout = "天地開闢!! 龍凰ミレニアム降臨!!",
            spReachTitle = "皇帝天宮 · 龍凰双絶 SP",
            rushTitle = "MILLENNIUM Ω RUSH 90%",
            bonusTiers = listOf(1500, 3000, 6000, 10500),
            prefersMashPush = true,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.08f, 0.05f, 0.06f),
                armorAccent = floatArrayOf(0.14f, 0.88f, 0.62f),
                upperFrame = floatArrayOf(0.96f, 0.78f, 0.24f),
                gimmickMetal = floatArrayOf(0.98f, 0.82f, 0.28f),
                handleKnob = floatArrayOf(0.86f, 0.14f, 0.16f),
                ledIdleA = floatArrayOf(0.16f, 0.94f, 0.66f),
                ledIdleB = floatArrayOf(1.0f, 0.24f, 0.22f),
                pushCoreIdle = floatArrayOf(0.24f, 0.96f, 0.70f),
                throughColor = floatArrayOf(0.18f, 0.94f, 0.68f),
                denchuColor = floatArrayOf(1.0f, 0.26f, 0.22f),
                hesoColor = floatArrayOf(0.98f, 0.22f, 0.18f),
                accentHex = 0xFF28F0A8,
                secondaryHex = 0xFFFF3E38
            )
        ),
        MachineDefinition(
            id = MachineId.CRIMSON_VALKYRIE,
            title = "e 紅蓮・ヴァルキリー 00",
            shortTitle = "紅蓮00",
            subtitle = "真紅ルビー×プラチナチタン枠 · LT 1/399.9",
            typeTag = "紅蓮 86%",
            specBadge = "1/399.9 · ST144 · 継続86.5% 6000発",
            authenticNormalProb = 1f / 399.9f,
            practiceNormalProb = 1f / 9f,
            // 1 - (1 - 1/72.42)^144 = 86.50% exact ST144 Lucky Trigger continuation rate!
            authenticRushProb = 1f / 72.42f,
            practiceRushProb = 1f / 2.9f,
            stSpins = 144,
            rushEntryRate = 0.65f,
            sakiBareCallout = "VALKYRIE IGNITION!! 紅蓮オーバードライブ!!",
            cutInCallout = "蒼穹貫通!! 紅蓮ヴァルキリー 00 覚醒!!",
            spReachTitle = "軌道要塞 · 紅蓮ヴァルキリー最終決戦 SP",
            rushTitle = "CRIMSON VALKYRIE RUSH 86.5%",
            bonusTiers = listOf(1500, 3000, 4500, 6000),
            prefersMashPush = true,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.86f, 0.89f, 0.94f),
                armorAccent = floatArrayOf(0.92f, 0.08f, 0.22f),
                upperFrame = floatArrayOf(0.84f, 0.87f, 0.93f),
                gimmickMetal = floatArrayOf(0.95f, 0.14f, 0.28f),
                handleKnob = floatArrayOf(0.64f, 0.04f, 0.12f),
                ledIdleA = floatArrayOf(1.0f, 0.14f, 0.30f),
                ledIdleB = floatArrayOf(0.84f, 0.92f, 1.0f),
                pushCoreIdle = floatArrayOf(1.0f, 0.18f, 0.34f),
                throughColor = floatArrayOf(1.0f, 0.20f, 0.36f),
                denchuColor = floatArrayOf(0.86f, 0.94f, 1.0f),
                hesoColor = floatArrayOf(0.98f, 0.16f, 0.30f),
                accentHex = 0xFFFF244E,
                secondaryHex = 0xFFD8E8FF
            )
        ),
        MachineDefinition(
            id = MachineId.ROYAL_PHARAOH,
            title = "P 羽根モノ・ロイヤルファラオ 16R",
            shortTitle = "ファラオ16R",
            subtitle = "王宮ラピス蒼玉×24K古代金枠 · 3穴クルーン物理V",
            typeTag = "羽根ファラオ",
            specBadge = "1/24 物理V · 16R連チャン · 4800発",
            authenticNormalProb = 1f / 24.0f,
            practiceNormalProb = 1f / 8f,
            authenticRushProb = 1f / 11.0f,
            practiceRushProb = 1f / 2.6f,
            stSpins = 32,
            rushEntryRate = 0.82f,
            sakiBareCallout = "PHARAOH GATE!! 王宮羽根全開!!",
            cutInCallout = "黄金神殿クルーン!! V入賞大チャンス!!",
            spReachTitle = "太陽神の宝物殿 · 3穴クルーン決戦",
            rushTitle = "ROYAL PHARAOH 16R RUSH!!",
            bonusTiers = listOf(1200, 2400, 4800),
            prefersMashPush = false,
            theme = CabinetThemeColors(
                armorPrimary = floatArrayOf(0.08f, 0.14f, 0.34f),
                armorAccent = floatArrayOf(0.08f, 0.78f, 0.84f),
                upperFrame = floatArrayOf(0.95f, 0.76f, 0.22f),
                gimmickMetal = floatArrayOf(0.98f, 0.80f, 0.24f),
                handleKnob = floatArrayOf(0.88f, 0.66f, 0.18f),
                ledIdleA = floatArrayOf(1.0f, 0.80f, 0.24f),
                ledIdleB = floatArrayOf(0.14f, 0.88f, 0.94f),
                pushCoreIdle = floatArrayOf(0.18f, 0.90f, 0.96f),
                throughColor = floatArrayOf(0.16f, 0.92f, 0.96f),
                denchuColor = floatArrayOf(1.0f, 0.78f, 0.24f),
                hesoColor = floatArrayOf(0.96f, 0.74f, 0.20f),
                accentHex = 0xFFFFC83D,
                secondaryHex = 0xFF1EE8F5
            )
        )
    )

    fun byId(id: MachineId): MachineDefinition = machines.first { it.id == id }
}
