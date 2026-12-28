package com.example.liangyiliang.game.profile

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 玩家钱包与个性化资产：金币余额、已拥有皮肤、当前皮肤、已发奖成就。
 *
 * 成绩表里的 coins 是“每局产出/累计获得”的流水（只增），
 * 这里的 [balance] 是可消费余额：对局与成就奖励增加，购买皮肤减少。
 * 用独立 SharedPreferences 持久化，不改动测量库与游戏成绩表结构。
 */
class GameProfile(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private val _balance = MutableStateFlow(prefs.getInt(KEY_BALANCE, 0))
    val balance: StateFlow<Int> = _balance.asStateFlow()

    val selectedSkinId: String
        get() = prefs.getString(KEY_SELECTED_SKIN, SKIN_DEFAULT) ?: SKIN_DEFAULT

    fun addCoins(amount: Int) {
        if (amount <= 0) return
        val next = _balance.value + amount
        prefs.edit().putInt(KEY_BALANCE, next).apply()
        _balance.value = next
    }

    val walletSeeded: Boolean get() = prefs.getBoolean(KEY_SEEDED, false)

    /** 首次升级到带钱包版本时，把历史累计金币一次性迁入余额。 */
    fun seedIfFirst(historicalEarned: Int) {
        if (walletSeeded) return
        val current = _balance.value
        val migrated = maxOf(current, historicalEarned)
        prefs.edit()
            .putBoolean(KEY_SEEDED, true)
            .putInt(KEY_BALANCE, migrated)
            .apply()
        _balance.value = migrated
    }

    fun ownsSkin(id: String): Boolean = ownedSkins().contains(id)

    fun ownedSkins(): Set<String> =
        prefs.getStringSet(KEY_OWNED_SKINS, setOf(SKIN_DEFAULT))?.toSet() ?: setOf(SKIN_DEFAULT)

    fun buySkin(id: String, price: Int): Boolean {
        if (ownsSkin(id)) return true
        if (price < 0 || _balance.value < price) return false
        val next = _balance.value - price
        val updated = ownedSkins().toMutableSet().apply { add(id) }
        prefs.edit().putStringSet(KEY_OWNED_SKINS, updated)
            .putString(KEY_SELECTED_SKIN, id).putInt(KEY_BALANCE, next).apply()
        _balance.value = next
        return true
    }

    fun selectSkin(id: String) {
        if (!ownsSkin(id)) return
        prefs.edit().putString(KEY_SELECTED_SKIN, id).apply()
    }

    fun claimedAchievements(): Set<String> =
        prefs.getStringSet(KEY_CLAIMED_ACH, emptySet())?.toSet() ?: emptySet()

    fun grantAchievements(earned: List<Achievement>): List<Achievement> {
        val claimed = claimedAchievements().toMutableSet()
        val fresh = earned.filter { claimed.add(it.id) }
        if (fresh.isEmpty()) return emptyList()
        val next = _balance.value + fresh.sumOf { it.reward }
        prefs.edit().putStringSet(KEY_CLAIMED_ACH, claimed).putInt(KEY_BALANCE, next).apply()
        _balance.value = next
        return fresh
    }

    companion object {
        private const val PREF_NAME = "game_profile"
        private const val KEY_BALANCE = "coin_balance"
        private const val KEY_SEEDED = "wallet_seeded_v1"
        private const val KEY_OWNED_SKINS = "owned_skins"
        private const val KEY_SELECTED_SKIN = "selected_skin"
        private const val KEY_CLAIMED_ACH = "claimed_achievements"
        const val SKIN_DEFAULT = "classic"
    }
}
