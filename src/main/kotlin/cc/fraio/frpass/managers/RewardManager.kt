package cc.fraio.frpass.managers

import cc.fraio.frpass.FrPass
import cc.fraio.frpass.hooks.VaultHook
import cc.fraio.frpass.utils.ColorUtils
import cc.fraio.frpass.utils.ItemBuilder
import cc.fraio.frpass.utils.SoundUtils
import net.kyori.adventure.title.Title
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import java.time.Duration
import java.util.function.Consumer

class RewardManager(private val plugin: FrPass) {

    fun giveRewards(player: Player, rewards: List<String>) {
        for (reward in rewards) {
            val typeEnd = reward.indexOf(']')
            if (reward.startsWith("[") && typeEnd != -1) {
                val type = reward.substring(1, typeEnd).uppercase()
                val content = reward.substring(typeEnd + 1).trim()
                
                when (type) {
                    "COMMAND" -> executeCommandReward(player, content)
                    "PLAYER_COMMAND" -> executePlayerCommandReward(player, content)
                    "MESSAGE" -> executeMessageReward(player, content)
                    "BROADCAST" -> executeBroadcastReward(player, content)
                    "SOUND" -> executeSoundReward(player, content)
                    "TITLE" -> executeTitleReward(player, content)
                    "MONEY" -> executeMoneyReward(player, content)
                    "XP" -> executeXpReward(player, content)
                    "ITEM" -> executeItemReward(player, content)
                    else -> plugin.logger.warning("Unknown reward type '$type' in reward: '$reward'")
                }
            }
        }
    }

    private fun executeCommandReward(player: Player, content: String) {
        val cmd = content.replace("%player%", player.name).removePrefix("/")
        plugin.foliaLib.scheduler.runNextTick(Consumer { _ ->
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd)
        })
    }

    private fun executePlayerCommandReward(player: Player, content: String) {
        val cmd = content.replace("%player%", player.name).removePrefix("/")
        plugin.foliaLib.scheduler.runAtEntity(player, Consumer { _ ->
            if (player.isOnline) {
                player.performCommand(cmd)
            }
        })
    }

    private fun executeMessageReward(player: Player, content: String) {
        val msg = content.replace("%player%", player.name)
        player.sendMessage(ColorUtils.toComponent(player, msg))
    }

    private fun executeBroadcastReward(player: Player, content: String) {
        val formatted = ColorUtils.toComponent(player, content.replace("%player%", player.name))
        for (online in Bukkit.getOnlinePlayers()) {
            online.sendMessage(formatted)
        }
        Bukkit.getConsoleSender().sendMessage(formatted)
    }

    private fun executeSoundReward(player: Player, content: String) {
        val parts = content.split(" ").filter { it.isNotBlank() }
        if (parts.isEmpty()) return
        val soundName = parts[0].uppercase()
        val volume = parts.getOrNull(1)?.toFloatOrNull() ?: 1f
        val pitch = parts.getOrNull(2)?.toFloatOrNull() ?: 1f

        plugin.foliaLib.scheduler.runAtEntity(player, Consumer { _ ->
            SoundUtils.play(player, soundName, volume, pitch)
        })
    }

    private fun executeTitleReward(player: Player, content: String) {
        val replaced = content.replace("%player%", player.name)
        val parts = replaced.split("|", limit = 2)
        val title = ColorUtils.toComponent(player, parts[0].trim())
        val subtitle = if (parts.size > 1) ColorUtils.toComponent(player, parts[1].trim()) else net.kyori.adventure.text.Component.empty()
        val times = Title.Times.times(Duration.ofMillis(500), Duration.ofMillis(3500), Duration.ofMillis(1000))

        plugin.foliaLib.scheduler.runAtEntity(player, Consumer { _ ->
            if (player.isOnline) {
                player.showTitle(Title.title(title, subtitle, times))
            }
        })
    }

    private fun executeMoneyReward(player: Player, content: String) {
        val amount = content.toDoubleOrNull() ?: return
        val eco = VaultHook.economy
        if (eco == null) {
            plugin.logger.warning("Vault economy is not hooked, but [MONEY] reward was triggered ($content).")
            return
        }
        plugin.foliaLib.scheduler.runNextTick(Consumer { _ ->
            eco.depositPlayer(player, amount)
        })
    }

    private fun executeXpReward(player: Player, content: String) {
        val amount = content.toIntOrNull() ?: return
        plugin.foliaLib.scheduler.runAtEntity(player, Consumer { _ ->
            if (player.isOnline) {
                player.giveExp(amount)
            }
        })
    }

    private fun executeItemReward(player: Player, content: String) {
        val tokens = parseRewardTokens(content)
        if (tokens.isEmpty()) return

        val rawToken = tokens[0]
        val lastColon = rawToken.lastIndexOf(':')
        val (materialStr, amount) = if (lastColon != -1 && rawToken.substring(lastColon + 1).toIntOrNull() != null) {
            val mat = rawToken.substring(0, lastColon)
            val amt = rawToken.substring(lastColon + 1).toIntOrNull() ?: 1
            mat to amt
        } else {
            rawToken to 1
        }

        val builder = ItemBuilder.fromIdentifier(materialStr, Material.AIR)
        
        for (i in 1 until tokens.size) {
            val token = tokens[i]
            when {
                token.startsWith("name:", ignoreCase = true) -> {
                    val name = token.substring(5).removeSurrounding("\"").replace("_", " ")
                    builder.setName(name, player)
                }
                token.startsWith("lore:", ignoreCase = true) -> {
                    val rawLore = token.substring(5).removeSurrounding("\"")
                    val loreLines = rawLore.split("|").map { it.replace("_", " ") }
                    builder.setLore(loreLines, player)
                }
                token.startsWith("custom-model-data:", ignoreCase = true) -> {
                    val modelData = token.substring(18).toIntOrNull() ?: 0
                    builder.setCustomModelData(modelData)
                }
            }
        }

        val item = builder.build()
        if (item.type.isAir) return
        item.amount = amount

        plugin.foliaLib.scheduler.runAtEntity(player, Consumer { _ ->
            if (!player.isOnline) return@Consumer
            val leftover = player.inventory.addItem(item)
            if (leftover.isNotEmpty()) {
                for (dropItem in leftover.values) {
                    player.world.dropItemNaturally(player.location, dropItem)
                }
            }
        })
    }

    private fun parseRewardTokens(input: String): List<String> {
        val tokens = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false

        for (ch in input) {
            if (ch == '"') {
                inQuotes = !inQuotes
                sb.append(ch)
            } else if (ch == ' ' && !inQuotes) {
                if (sb.isNotEmpty()) {
                    tokens.add(sb.toString())
                    sb.clear()
                }
            } else {
                sb.append(ch)
            }
        }
        if (sb.isNotEmpty()) {
            tokens.add(sb.toString())
        }
        return tokens
    }
}
