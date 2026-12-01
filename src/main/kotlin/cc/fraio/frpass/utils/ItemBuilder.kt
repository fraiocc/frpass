package cc.fraio.frpass.utils

import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

class ItemBuilder {
    private var item: ItemStack
    private var meta: ItemMeta?

    constructor(material: Material) {
        this.item = ItemStack(material)
        this.meta = item.itemMeta
    }

    constructor(itemStack: ItemStack) {
        this.item = itemStack.clone()
        this.meta = this.item.itemMeta
    }

    fun setName(name: String, player: Player? = null): ItemBuilder {
        if (name.isNotEmpty()) {
            meta?.displayName(ColorUtils.toItemComponent(player, name))
        }
        return this
    }

    fun setLore(lore: List<String>, player: Player? = null): ItemBuilder {
        if (lore.isNotEmpty()) {
            meta?.lore(ColorUtils.toItemComponents(player, lore))
        }
        return this
    }

    fun setCustomModelData(data: Int): ItemBuilder {
        if (data > 0) {
            meta?.setCustomModelData(data)
        }
        return this
    }

    fun setGlow(glow: Boolean): ItemBuilder {
        if (glow) {
            meta?.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true)
            meta?.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS)
        }
        return this
    }

    fun build(): ItemStack {
        item.itemMeta = meta
        return item
    }

    companion object {
        private var nexoItemFromIdMethod: Method? = null
        private var nexoIdFromItemMethod: Method? = null
        private var nexoBuildMethod: Method? = null
        @Volatile private var nexoInitialized = false
        private val cachedNexoStacks = ConcurrentHashMap<String, ItemStack>()
        private val missedNexoIds = ConcurrentHashMap.newKeySet<String>()

        fun clearCache() {
            cachedNexoStacks.clear()
            missedNexoIds.clear()
            nexoInitialized = false
        }

        private fun initNexoReflection() {
            if (nexoInitialized) return
            nexoInitialized = true
            try {
                if (Bukkit.getPluginManager().isPluginEnabled("Nexo")) {
                    val nexoItemsClass = Class.forName("com.nexomc.nexo.api.NexoItems")
                    nexoItemFromIdMethod = nexoItemsClass.getMethod("itemFromId", String::class.java)
                    nexoIdFromItemMethod = runCatching { nexoItemsClass.getMethod("idFromItem", ItemStack::class.java) }.getOrNull()
                }
            } catch (_: Throwable) {}
        }

        fun getNexoId(item: ItemStack?): String? {
            if (item == null || item.type.isAir) return null
            initNexoReflection()
            val method = nexoIdFromItemMethod ?: return null
            return try {
                val id = method.invoke(null, item) as? String
                id?.takeIf { it.isNotBlank() }?.let { "nexo:$it" }
            } catch (_: Throwable) {
                null
            }
        }

        fun fromIdentifier(identifier: String, defaultMaterial: Material = Material.STONE): ItemBuilder {
            val id = identifier.trim()

            initNexoReflection()
            val getMethod = nexoItemFromIdMethod
            if (getMethod != null && !missedNexoIds.contains(id)) {
                val cached = cachedNexoStacks[id]
                if (cached != null) {
                    return ItemBuilder(cached.clone())
                }

                try {
                    val nexoId = if (id.startsWith("nexo:", ignoreCase = true)) id.substring(5) else id
                    val nexoBuilder = getMethod.invoke(null, nexoId)
                    if (nexoBuilder != null) {
                        val buildM = nexoBuildMethod ?: nexoBuilder.javaClass.getMethod("build").also { nexoBuildMethod = it }
                        val stack = buildM.invoke(nexoBuilder) as? ItemStack
                        if (stack != null) {
                            cachedNexoStacks[id] = stack.clone()
                            return ItemBuilder(stack)
                        }
                    }
                    missedNexoIds.add(id)
                } catch (_: Throwable) {
                    missedNexoIds.add(id)
                }
            }

            val mat = Material.matchMaterial(id) ?: defaultMaterial
            return ItemBuilder(mat)
        }
    }
}
