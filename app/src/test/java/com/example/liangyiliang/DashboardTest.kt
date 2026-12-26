package com.example.liangyiliang

import com.example.liangyiliang.game.data.GameStats
import com.example.liangyiliang.game.profile.Achievements
import com.example.liangyiliang.ui.home.FavoriteTools
import com.example.liangyiliang.ui.home.ModuleType
import org.junit.Assert.*
import org.junit.Test

class DashboardTest {
    @Test fun firstLaunchAndExplicitEmptyAreDistinct() {
        assertEquals("decibel,level,compass,light", FavoriteTools.encode(FavoriteTools.decode(null)))
        assertTrue(FavoriteTools.decode(FavoriteTools.encode(emptyList())).isEmpty())
    }

    @Test fun orderSurvivesUnknownAndDuplicateKeys() {
        val decoded = FavoriteTools.decode("torch,lab,torch,unknown,environment,light")
        assertEquals(listOf(ModuleType.TORCH, ModuleType.ENV_CHECK, ModuleType.LIGHT), decoded)
        assertEquals("light,environment,torch", FavoriteTools.encode(decoded.reversed()))
    }

    @Test fun roundTripKeepsEightDistinctToolsWithoutLab() {
        val tools = ModuleType.entries.reversed()
        val saved = FavoriteTools.encode(tools + tools)
        val restored = FavoriteTools.decode(saved)
        assertEquals(8, restored.size)
        assertEquals(tools - ModuleType.SENSOR_LAB, restored)
    }

    @Test fun earnedBadgesPrecedePendingBadgesWithStableTies() {
        fun ids(stats: GameStats) = Achievements.featured(stats).map { it.id }
        assertEquals(listOf("first_play", "clear_all", "three_star"), ids(GameStats()))
        val first = GameStats(plays = 1, levelsCleared = 1, stars = 1)
        assertEquals(listOf("first_play", "clear_1", "clear_all"), ids(first))
        assertEquals(listOf("first_play", "three_star", "clear_1"), ids(first.copy(stars = 3, threeStars = 1)))
    }
}
