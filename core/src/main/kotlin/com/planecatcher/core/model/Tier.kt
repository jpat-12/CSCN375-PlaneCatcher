package com.planecatcher.core.model

/**
 * Rarity tiers and their catch points.
 * R3: final-version point system (Common 10, Uncommon 20, Rare 50, Epic 75, Legendary 100).
 */
enum class Tier(val displayName: String, val points: Int) {
    COMMON("Common", 10),
    UNCOMMON("Uncommon", 20),
    RARE("Rare", 50),
    EPIC("Epic", 75),
    LEGENDARY("Legendary", 100);

    fun atLeast(other: Tier): Boolean = ordinal >= other.ordinal

    companion object {
        fun fromName(name: String?): Tier? =
            entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) }
    }
}
