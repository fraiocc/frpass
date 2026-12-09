package cc.fraio.frpass.managers

import cc.fraio.frpass.FrPass
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.io.InputStreamReader
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.util.function.Consumer

class WebhookManager(private val plugin: FrPass) {

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    @Volatile
    private var config: YamlConfiguration = YamlConfiguration()

    fun load() {
        val file = File(plugin.dataFolder, "webhook.yml")
        if (!file.exists() && plugin.configManager.config.getBoolean("settings.generate-default-files", true)) {
            file.parentFile?.mkdirs()
            plugin.saveResource("webhook.yml", false)
        }
        val loaded = if (file.exists()) YamlConfiguration.loadConfiguration(file) else YamlConfiguration()
        plugin.getResource("webhook.yml")?.use { defaultStream ->
            val defaults = YamlConfiguration.loadConfiguration(InputStreamReader(defaultStream, Charsets.UTF_8))
            loaded.setDefaults(defaults)
        }
        config = loaded
    }

    fun sendTierUp(playerName: String, tier: Int) {
        val minTier = config.getInt("events.tier-up.min-tier", 10)
        if (tier < minTier) return
        sendEvent("tier-up", "%player%" to playerName, "%tier%" to tier.toString())
    }

    fun sendQuestComplete(playerName: String, questName: String, xp: Int) {
        sendEvent("quest-complete", "%player%" to playerName, "%quest%" to questName, "%xp%" to xp.toString())
    }

    fun sendAllQuestsComplete(playerName: String, bonusXp: Int) {
        sendEvent("all-quests-complete", "%player%" to playerName, "%xp%" to bonusXp.toString())
    }

    fun sendPremiumUnlock(playerName: String, source: String) {
        sendEvent("premium-unlock", "%player%" to playerName, "%source%" to source)
    }

    fun sendBoostStart(multiplier: Double, duration: String) {
        sendEvent("boost-start", "%multiplier%" to multiplier.toString(), "%duration%" to duration)
    }

    private fun sendEvent(eventKey: String, vararg placeholders: Pair<String, String>) {
        if (!config.getBoolean("enabled", false)) return
        val url = config.getString("url", "")?.trim().orEmpty()
        if (url.isEmpty() || url.contains("YOUR_WEBHOOK_ID")) return
        if (!config.getBoolean("events.$eventKey.enabled", false)) return

        val replace = { raw: String ->
            var text = raw
            for (p in placeholders) {
                text = text.replace(p.first, p.second)
            }
            stripFormatting(text)
        }

        val title = replace(config.getString("events.$eventKey.title", "") ?: "")
        val description = replace(config.getString("events.$eventKey.description", "") ?: "")
        val footerText = replace(config.getString("events.$eventKey.footer", "") ?: "")
        val colorHex = config.getString("events.$eventKey.color", "#55FF55") ?: "#55FF55"
        val colorInt = colorHex.removePrefix("#").toIntOrNull(16) ?: 0x55FF55

        val embed = JsonObject().apply {
            if (title.isNotEmpty()) addProperty("title", title)
            if (description.isNotEmpty()) addProperty("description", description)
            addProperty("color", colorInt)
            addProperty("timestamp", Instant.now().toString())
            if (footerText.isNotEmpty()) {
                add("footer", JsonObject().apply { addProperty("text", footerText) })
            }
        }

        val payload = JsonObject().apply {
            val username = config.getString("username", "FrPass")?.takeIf { it.isNotBlank() }
            val avatar = config.getString("avatar-url", "")?.takeIf { it.isNotBlank() }
            if (username != null) addProperty("username", username)
            if (avatar != null) addProperty("avatar_url", avatar)
            add("embeds", JsonArray().apply { add(embed) })
        }

        plugin.foliaLib.scheduler.runAsync(Consumer { _ ->
            try {
                val request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload.toString()))
                    .build()
                val response = httpClient.send(request, HttpResponse.BodyHandlers.discarding())
                if (response.statusCode() !in 200..299) {
                    plugin.logger.warning("[Webhook] Discord returned HTTP ${response.statusCode()} for event '$eventKey'.")
                }
            } catch (e: Exception) {
                plugin.logger.warning("[Webhook] Failed to send '$eventKey': ${e.message}")
            }
        })
    }

    private fun stripFormatting(text: String): String {
        return text
            .replace(Regex("&#[A-Fa-f0-9]{6}"), "")
            .replace(Regex("[&§][0-9a-fk-orA-FK-OR]"), "")
            .replace(Regex("<[^>]+>"), "")
    }
}
