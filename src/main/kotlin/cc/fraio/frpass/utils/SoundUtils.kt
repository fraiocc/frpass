package cc.fraio.frpass.utils

import org.bukkit.NamespacedKey
import org.bukkit.Registry
import org.bukkit.Sound
import org.bukkit.entity.Player
import java.util.concurrent.ConcurrentHashMap

object SoundUtils {

    private val soundCache = ConcurrentHashMap<String, Sound>()
    private val invalidSounds = ConcurrentHashMap.newKeySet<String>()

    fun play(player: Player, soundName: String?, volume: Float = 1f, pitch: Float = 1f) {
        if (soundName.isNullOrBlank() || !player.isOnline) return
        val sound = resolveSound(soundName) ?: return
        player.playSound(player.location, sound, volume, pitch)
    }

    private fun resolveSound(raw: String): Sound? {
        val key = raw.trim()
        if (invalidSounds.contains(key)) return null
        soundCache[key]?.let { return it }

        val resolved = resolveFromRegistry(key) ?: resolveLegacyEnum(key)
        if (resolved != null) {
            soundCache[key] = resolved
        } else {
            invalidSounds.add(key)
        }
        return resolved
    }

    private fun resolveFromRegistry(key: String): Sound? {
        val lower = key.lowercase()
        if (!lower.contains('.') && !lower.contains(':')) return null
        val namespacedKey = if (lower.contains(':')) NamespacedKey.fromString(lower) else NamespacedKey.minecraft(lower)
        return namespacedKey?.let { Registry.SOUNDS.get(it) }
    }

    @Suppress("DEPRECATION")
    private fun resolveLegacyEnum(key: String): Sound? {
        return try {
            Sound.valueOf(key.uppercase())
        } catch (_: Exception) {
            null
        }
    }
}
