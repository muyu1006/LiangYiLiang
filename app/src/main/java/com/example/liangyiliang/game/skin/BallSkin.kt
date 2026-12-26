package com.example.liangyiliang.game.skin

/** 皮肤的动态特效类型，渲染层据此叠加不同的辉光 / 粒子表现。 */
enum class SkinEffect {
    CLASSIC,
    NEON,
    LAVA,
    OCEAN,
    RAINBOW,
    GALAXY,
    GOLD,
    CYBER
}

/**
 * 小球皮肤。颜色均为不透明 ARGB；[effect] 决定是否启用彩虹流转、
 * 熔岩脉动、星空闪烁等动态效果。
 */
data class BallSkin(
    val id: String,
    val name: String,
    val description: String,
    val price: Int,
    val topColor: Int,
    val bottomColor: Int,
    val glowColor: Int,
    val trailColor: Int,
    val effect: SkinEffect
)

object BallSkins {

    val classic = BallSkin(
        id = "classic",
        name = "经典青碧",
        description = "清爽的原厂配色",
        price = 0,
        topColor = 0xFF6FF3E6.toInt(),
        bottomColor = 0xFF0E9E8C.toInt(),
        glowColor = 0xFF35E0CF.toInt(),
        trailColor = 0xFF7FF5E8.toInt(),
        effect = SkinEffect.CLASSIC
    )

    private val neonPink = BallSkin(
        id = "neon_pink",
        name = "霓虹甜心",
        description = "高饱和粉紫霓虹光",
        price = 120,
        topColor = 0xFFFFB3E6.toInt(),
        bottomColor = 0xFFD61F89.toInt(),
        glowColor = 0xFFFF4FD8.toInt(),
        trailColor = 0xFFFF8AD8.toInt(),
        effect = SkinEffect.NEON
    )

    private val lava = BallSkin(
        id = "lava",
        name = "熔岩烈焰",
        description = "脉动的岩浆与火星",
        price = 200,
        topColor = 0xFFFFE08A.toInt(),
        bottomColor = 0xFFE23A1E.toInt(),
        glowColor = 0xFFFF7A18.toInt(),
        trailColor = 0xFFFFB347.toInt(),
        effect = SkinEffect.LAVA
    )

    private val ocean = BallSkin(
        id = "ocean",
        name = "深海冰晶",
        description = "冰凉深蓝与气泡尾迹",
        price = 260,
        topColor = 0xFFB6F1FF.toInt(),
        bottomColor = 0xFF1F6FE0.toInt(),
        glowColor = 0xFF4FC3FF.toInt(),
        trailColor = 0xFF8BE9FF.toInt(),
        effect = SkinEffect.OCEAN
    )

    private val rainbow = BallSkin(
        id = "rainbow",
        name = "彩虹旋风",
        description = "滚动天空同款流光溢彩",
        price = 380,
        topColor = 0xFFFFFFFF.toInt(),
        bottomColor = 0xFFB14BFF.toInt(),
        glowColor = 0xFFFFD166.toInt(),
        trailColor = 0xFFFFD166.toInt(),
        effect = SkinEffect.RAINBOW
    )

    private val galaxy = BallSkin(
        id = "galaxy",
        name = "星空银河",
        description = "把整片银河装进小球",
        price = 500,
        topColor = 0xFFE0CCFF.toInt(),
        bottomColor = 0xFF4B21B8.toInt(),
        glowColor = 0xFF9B6BFF.toInt(),
        trailColor = 0xFFC9A7FF.toInt(),
        effect = SkinEffect.GALAXY
    )

    private val cyber = BallSkin(
        id = "cyber",
        name = "赛博光轮",
        description = "青与紫的电子脉冲环",
        price = 600,
        topColor = 0xFFD2FEFF.toInt(),
        bottomColor = 0xFF7A2BFF.toInt(),
        glowColor = 0xFF00F0FF.toInt(),
        trailColor = 0xFF7CF9FF.toInt(),
        effect = SkinEffect.CYBER
    )

    private val gold = BallSkin(
        id = "gold",
        name = "黄金传说",
        description = "限定鎏金外观与闪耀星芒",
        price = 888,
        topColor = 0xFFFFF6C8.toInt(),
        bottomColor = 0xFFE0930F.toInt(),
        glowColor = 0xFFFFD700.toInt(),
        trailColor = 0xFFFFE680.toInt(),
        effect = SkinEffect.GOLD
    )

    val all: List<BallSkin> = listOf(
        classic, neonPink, lava, ocean, rainbow, galaxy, cyber, gold
    )

    fun byId(id: String?): BallSkin =
        all.firstOrNull { it.id == id } ?: classic
}
