package com.mgss.haunteddorm.game.config

import android.content.Context
import androidx.core.content.edit
import com.mgss.haunteddorm.game.model.MetaBonuses
import com.mgss.haunteddorm.game.model.PlayerRole

enum class HoneyBadgerUpgradeType(
    val key: String,
    val title: String,
    val descPerLevel: String,
    val maxLevel: Int,
    val baseCost: Int,
    val costStep: Int
) {
    INITIAL_GOLD("hb_initial_gold", "摸金启动", "开局额外 +20 金币 / 级", 5, 30, 30),
    DOOR_HP("hb_door_hp", "铁门加固", "宿舍门最大血量 +12% / 级", 5, 35, 35),
    TURRET_DMG("hb_turret_dmg", "炮台调校", "炮台基础伤害 +10% / 级", 5, 40, 40),
    ENERGY_DISCOUNT("hb_energy_disc", "黑科技折扣", "科技建筑电力消耗 -8% / 级", 5, 45, 45);

    fun costForNextLevel(currentLevel: Int): Int? {
        if (currentLevel >= maxLevel) return null
        return baseCost + currentLevel * costStep
    }
}

interface KeyValueStore {
    fun getInt(key: String, defaultValue: Int): Int
    fun putInt(key: String, value: Int)
    fun getString(key: String, defaultValue: String): String
    fun putString(key: String, value: String)
}

class InMemoryKeyValueStore : KeyValueStore {
    private val ints = mutableMapOf<String, Int>()
    private val strings = mutableMapOf<String, String>()
    override fun getInt(key: String, defaultValue: Int): Int = ints[key] ?: defaultValue
    override fun putInt(key: String, value: Int) { ints[key] = value }
    override fun getString(key: String, defaultValue: String): String = strings[key] ?: defaultValue
    override fun putString(key: String, value: String) { strings[key] = value }
}

class SharedPrefsKeyValueStore(context: Context) : KeyValueStore {
    private val prefs = context.applicationContext.getSharedPreferences("mgss_meta_store", Context.MODE_PRIVATE)
    override fun getInt(key: String, defaultValue: Int): Int = prefs.getInt(key, defaultValue)
    override fun putInt(key: String, value: Int) { prefs.edit { putInt(key, value) } }
    override fun getString(key: String, defaultValue: String): String = prefs.getString(key, defaultValue) ?: defaultValue
    override fun putString(key: String, value: String) { prefs.edit { putString(key, value) } }
}

/**
 * 局外持久化进度（蜜獾币、战绩、已选角色与策略、永久强化）。
 */
class MetaProgressStore(private val store: KeyValueStore) {

    companion object {
        private const val KEY_COINS = "honey_badger_coins"
        private const val KEY_GAMES_PLAYED = "games_played"
        private const val KEY_GAMES_WON = "games_won"
        private const val KEY_PLAYER_ROLE = "selected_player_role"
        private const val KEY_AVATAR = "selected_avatar"
        private const val KEY_SURVIVOR_STRAT = "survivor_strategy_id"
        private const val KEY_GHOST_STRAT = "ghost_strategy_id"
        private const val KEY_RULES_POLICY = "rules_policy_id"
        private const val KEY_MUTED = "sound_muted"
        private const val KEY_PREFER_3D = "prefer_3d_mode"
        private const val KEY_BGM_ENABLED = "sound_bgm_enabled"
        private const val KEY_SFX_ENABLED = "sound_sfx_enabled"
        private const val KEY_BGM_VOLUME = "sound_bgm_volume"
        private const val KEY_SFX_VOLUME = "sound_sfx_volume"
        private const val DEFAULT_STARTER_COINS = 120
    }

    var honeyBadgerCoins: Int
        get() = store.getInt(KEY_COINS, DEFAULT_STARTER_COINS)
        set(value) = store.putInt(KEY_COINS, value.coerceAtLeast(0))

    var gamesPlayed: Int
        get() = store.getInt(KEY_GAMES_PLAYED, 0)
        set(value) = store.putInt(KEY_GAMES_PLAYED, value.coerceAtLeast(0))

    var gamesWon: Int
        get() = store.getInt(KEY_GAMES_WON, 0)
        set(value) = store.putInt(KEY_GAMES_WON, value.coerceAtLeast(0))

    var selectedPlayerRole: PlayerRole
        get() {
            val savedRole = try {
                store.getString(KEY_PLAYER_ROLE, PlayerRole.SURVIVOR.name)
            } catch (_: ClassCastException) {
                PlayerRole.SURVIVOR.name
            }
            return if (savedRole == PlayerRole.GHOST.name) PlayerRole.GHOST else PlayerRole.SURVIVOR
        }
        set(value) = store.putString(
            KEY_PLAYER_ROLE,
            if (value == PlayerRole.GHOST) PlayerRole.GHOST.name else PlayerRole.SURVIVOR.name
        )

    var selectedAvatarIndex: Int
        get() = store.getInt(KEY_AVATAR, 0).coerceIn(0, 2)
        set(value) = store.putInt(KEY_AVATAR, value.coerceIn(0, 2))

    var selectedSurvivorStrategyId: String
        get() = store.getString(KEY_SURVIVOR_STRAT, "classic")
        set(value) = store.putString(KEY_SURVIVOR_STRAT, value)

    var selectedGhostStrategyId: String
        get() = store.getString(KEY_GHOST_STRAT, "classic_ghost")
        set(value) = store.putString(KEY_GHOST_STRAT, value)

    var selectedRulesPolicyId: String
        get() = store.getString(KEY_RULES_POLICY, "classic_rules")
        set(value) = store.putString(KEY_RULES_POLICY, value)

    var isMuted: Boolean
        get() = store.getInt(KEY_MUTED, 0) == 1
        set(value) = store.putInt(KEY_MUTED, if (value) 1 else 0)

    var prefer3DMode: Boolean
        get() = store.getInt(KEY_PREFER_3D, 1) == 1
        set(value) = store.putInt(KEY_PREFER_3D, if (value) 1 else 0)

    var isBgmEnabled: Boolean
        get() = store.getInt(KEY_BGM_ENABLED, 1) == 1
        set(value) = store.putInt(KEY_BGM_ENABLED, if (value) 1 else 0)

    var isSfxEnabled: Boolean
        get() = store.getInt(KEY_SFX_ENABLED, 1) == 1
        set(value) = store.putInt(KEY_SFX_ENABLED, if (value) 1 else 0)

    var bgmVolumePercent: Int
        get() = store.getInt(KEY_BGM_VOLUME, 75).coerceIn(0, 100)
        set(value) = store.putInt(KEY_BGM_VOLUME, value.coerceIn(0, 100))

    var sfxVolumePercent: Int
        get() = store.getInt(KEY_SFX_VOLUME, 90).coerceIn(0, 100)
        set(value) = store.putInt(KEY_SFX_VOLUME, value.coerceIn(0, 100))

    fun upgradeLevel(type: HoneyBadgerUpgradeType): Int =
        store.getInt(type.key, 0).coerceIn(0, type.maxLevel)

    fun tryPurchaseUpgrade(type: HoneyBadgerUpgradeType): Boolean {
        val current = upgradeLevel(type)
        val cost = type.costForNextLevel(current) ?: return false
        val coins = honeyBadgerCoins
        if (coins < cost) return false
        honeyBadgerCoins = coins - cost
        store.putInt(type.key, current + 1)
        return true
    }

    fun recordMatchResult(won: Boolean, rewardCoins: Int) {
        gamesPlayed += 1
        if (won) gamesWon += 1
        honeyBadgerCoins += rewardCoins.coerceAtLeast(0)
    }

    fun computeMetaBonuses(): MetaBonuses {
        val goldLv = upgradeLevel(HoneyBadgerUpgradeType.INITIAL_GOLD)
        val doorLv = upgradeLevel(HoneyBadgerUpgradeType.DOOR_HP)
        val turretLv = upgradeLevel(HoneyBadgerUpgradeType.TURRET_DMG)
        val energyLv = upgradeLevel(HoneyBadgerUpgradeType.ENERGY_DISCOUNT)
        return MetaBonuses(
            initialGoldBonus = goldLv * 20,
            doorHpMultiplier = 1f + doorLv * 0.12f,
            turretDamageMultiplier = 1f + turretLv * 0.10f,
            energyCostMultiplier = (1f - energyLv * 0.08f).coerceAtLeast(0.5f)
        )
    }
}
