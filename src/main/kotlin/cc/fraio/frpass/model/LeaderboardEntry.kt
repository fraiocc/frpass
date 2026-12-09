package cc.fraio.frpass.model

import com.destroystokyo.paper.profile.PlayerProfile
import java.util.UUID

data class LeaderboardEntry(
    val uuid: UUID,
    val name: String,
    val level: Int,
    val xp: Int,
    val profile: PlayerProfile? = null
)
