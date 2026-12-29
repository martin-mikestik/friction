package dev.martin.friction.engine

/** One kind of thing you own. Only tokens exist so far; more kinds go into [Inventory.items]. */
data class InventoryItem(val id: String, val name: String, val count: Int, val description: String)

object Inventory {
    const val TOKENS = "tokens"

    /** Everything you own, in display order. Kinds you have none of are still listed. */
    fun items(wallet: Wallet): List<InventoryItem> = listOf(
        InventoryItem(TOKENS, "Tokens", wallet.balance, "Earned in reward apps and by surrendering; spent in Pay tasks."),
    )
}
