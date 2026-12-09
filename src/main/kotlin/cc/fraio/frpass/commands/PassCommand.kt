package cc.fraio.frpass.commands

import cc.fraio.frpass.FrPass
import cc.fraio.frpass.hooks.VaultHook
import cc.fraio.frpass.utils.msg
import cc.fraio.frpass.utils.sendMsg
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player

class PassCommand(private val plugin: FrPass) : CommandExecutor, TabCompleter {

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<out String>): Boolean {
        if (sender !is Player) {
            sender.sendMsg("messages.only-players")
            return true
        }

        if (args.isNotEmpty() && args[0].equals("gift", ignoreCase = true)) {
            handleGift(sender, args)
            return true
        }

        if (args.isNotEmpty() && args[0].equals("top", ignoreCase = true)) {
            handleTop(sender)
            return true
        }

        if (plugin.playerDataManager.getPlayer(sender.uniqueId) == null) {
            sender.sendMsg("messages.data-loading")
            return true
        }

        plugin.menuManager.openMainMenu(sender)
        return true
    }

    private fun handleTop(sender: Player) {
        if (plugin.configManager.config.getBoolean("leaderboard.menu-enabled", true)) {
            plugin.menuManager.openLeaderboardMenu(sender)
            return
        }

        val entries = plugin.leaderboardManager.entries
        if (entries.isEmpty()) {
            sender.sendMsg("messages.top-empty")
            return
        }
        sender.sendMsg("messages.top-header")
        entries.forEachIndexed { index, entry ->
            sender.sendMessage(
                sender.msg(
                    "messages.top-line",
                    "%rank%" to (index + 1).toString(),
                    "%name%" to entry.name,
                    "%tier%" to entry.level.toString(),
                    "%xp%" to entry.xp.toString()
                )
            )
        }
    }

    private fun handleGift(sender: Player, args: Array<out String>) {
        val config = plugin.configManager.config
        
        if (!config.getBoolean("gift.enabled", true)) {
            sender.sendMsg("messages.gift-disabled")
            return
        }

        val perm = config.getString("gift.permission", "frpass.gift") ?: "frpass.gift"
        if (!sender.hasPermission(perm)) {
            sender.sendMsg("messages.gift-no-permission")
            return
        }

        if (args.size < 2) {
            sender.sendMsg("messages.gift-usage")
            return
        }

        val targetName = args[1]
        val target = Bukkit.getPlayerExact(targetName)
        if (target == null || !target.isOnline) {
            sender.sendMsg("messages.player-not-found")
            return
        }

        if (target.uniqueId == sender.uniqueId) {
            sender.sendMsg("messages.gift-cannot-gift-self")
            return
        }

        val senderData = plugin.playerDataManager.getPlayer(sender.uniqueId)
        if (senderData == null || !senderData.premium) {
            sender.sendMsg("messages.gift-not-premium")
            return
        }

        val targetData = plugin.playerDataManager.getPlayer(target.uniqueId)
        if (targetData == null) {
            sender.sendMsg("messages.player-not-found")
            return
        }

        if (targetData.premium) {
            sender.sendMsg("messages.gift-target-already-premium", "%player%" to target.name)
            return
        }

        val minLevel = config.getInt("gift.cost.level", 0)
        if (senderData.level < minLevel) {
            sender.sendMsg("messages.gift-not-enough-level", "%level%" to minLevel.toString())
            return
        }

        val requiredXp = config.getInt("gift.cost.xp", 0)
        if (senderData.xp < requiredXp) {
            sender.sendMsg("messages.gift-not-enough-xp", "%amount%" to requiredXp.toString())
            return
        }

        val requiredMoney = config.getDouble("gift.cost.money", 0.0)
        if (requiredMoney > 0.0) {
            val eco = VaultHook.economy
            if (eco == null || !eco.has(sender, requiredMoney)) {
                sender.sendMsg("messages.gift-not-enough-money", "%amount%" to requiredMoney.toString())
                return
            }
            val res = eco.withdrawPlayer(sender, requiredMoney)
            if (!res.transactionSuccess()) {
                sender.sendMsg("messages.gift-not-enough-money", "%amount%" to requiredMoney.toString())
                return
            }
        }

        if (requiredXp > 0) {
            senderData.xp -= requiredXp
        }

        val transferPremium = config.getBoolean("gift.transfer-premium", true)
        if (transferPremium) {
            senderData.premium = false
        }
        if (transferPremium || requiredXp > 0) {
            plugin.playerDataManager.savePlayer(sender.uniqueId)
        }

        targetData.premium = true
        plugin.playerDataManager.savePlayer(target.uniqueId)
        plugin.webhookManager.sendPremiumUnlock(target.name, "Gift from ${sender.name}")

        sender.sendMsg("messages.gift-sent", "%player%" to target.name)
        target.sendMsg("messages.gift-received", "%player%" to sender.name)
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<out String>): List<String> {
        if (args.size == 1) {
            return listOf("gift", "top").filter { it.startsWith(args[0], ignoreCase = true) }
        }
        if (args.size == 2 && args[0].equals("gift", ignoreCase = true)) {
            return Bukkit.getOnlinePlayers().map { it.name }.filter { it.startsWith(args[1], ignoreCase = true) }
        }
        return emptyList()
    }
}
