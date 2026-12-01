package cc.fraio.frpass.managers

import cc.fraio.frpass.FrPass
import cc.fraio.frpass.utils.ItemBuilder
import cc.fraio.frpass.utils.sendMsg
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.function.Consumer

class TicketManager(private val plugin: FrPass) {

    val ticketKey = NamespacedKey(plugin, "premium_ticket")

    fun getTicketItem(): ItemStack {
        val config = plugin.configManager.config
        val matStr = config.getString("premium-ticket.material", "PAPER") ?: "PAPER"
        val name = config.getString("premium-ticket.name", "&e&lPremium Pass Ticket") ?: "&e&lPremium Pass Ticket"
        val lore = config.getStringList("premium-ticket.lore")
        val modelData = config.getInt("premium-ticket.custom-model-data", 0)
        val glow = config.getBoolean("premium-ticket.glow", true)

        val item = ItemBuilder.fromIdentifier(matStr, Material.PAPER)
            .setName(name)
            .setLore(lore)
            .setCustomModelData(modelData)
            .setGlow(glow)
            .build()

        val meta = item.itemMeta
        if (meta != null) {
            meta.persistentDataContainer.set(ticketKey, PersistentDataType.BYTE, 1.toByte())
            item.itemMeta = meta
        }

        return item
    }

    fun giveTicket(player: Player, amount: Int = 1) {
        if (amount <= 0) return
        plugin.foliaLib.scheduler.runAtEntity(player, Consumer { _ ->
            if (!player.isOnline) return@Consumer
            val ticket = getTicketItem()
            val (given, pending) = addItemsFitting(player, ticket, amount)

            if (given > 0) {
                player.sendMsg("messages.ticket-received", "%amount%" to given.toString())
            }

            if (pending > 0) {
                val pd = plugin.playerDataManager.getPlayer(player.uniqueId)
                if (pd != null) {
                    pd.pendingTickets += pending
                    plugin.playerDataManager.savePlayer(player.uniqueId)
                    player.sendMsg("messages.ticket-queued", "%amount%" to pending.toString())
                } else {
                    dropStacks(player, ticket, pending)
                }
            }
        })
    }

    fun processPendingTickets(player: Player) {
        val pd = plugin.playerDataManager.getPlayer(player.uniqueId) ?: return
        if (pd.pendingTickets <= 0) return

        val ticket = getTicketItem()
        val (given, _) = addItemsFitting(player, ticket, pd.pendingTickets)
        if (given > 0) {
            pd.pendingTickets = (pd.pendingTickets - given).coerceAtLeast(0)
            plugin.playerDataManager.savePlayer(player.uniqueId)
            player.sendMsg("messages.ticket-dequeued", "%amount%" to given.toString())
        }
    }

    private fun addItemsFitting(player: Player, template: ItemStack, total: Int): Pair<Int, Int> {
        val maxStack = template.maxStackSize.coerceAtLeast(1)
        var remaining = total
        var given = 0

        while (remaining > 0) {
            val toAdd = remaining.coerceAtMost(maxStack)
            val stack = template.clone().apply { this.amount = toAdd }
            val leftovers = player.inventory.addItem(stack)
            if (leftovers.isEmpty()) {
                given += toAdd
                remaining -= toAdd
            } else {
                val notAdded = leftovers.values.sumOf { it.amount }
                val added = toAdd - notAdded
                given += added
                remaining -= added
                break
            }
        }
        return Pair(given, remaining)
    }

    private fun dropStacks(player: Player, template: ItemStack, total: Int) {
        val maxStack = template.maxStackSize.coerceAtLeast(1)
        var remaining = total
        while (remaining > 0) {
            val toDrop = remaining.coerceAtMost(maxStack)
            val stack = template.clone().apply { this.amount = toDrop }
            player.world.dropItemNaturally(player.location, stack)
            remaining -= toDrop
        }
    }
}
