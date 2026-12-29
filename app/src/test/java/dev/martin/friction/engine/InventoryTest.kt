package dev.martin.friction.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InventoryTest {
    @Test
    fun listsTokensEvenWhenEmpty() {
        assertEquals(listOf(0), Inventory.items(Wallet()).map { it.count })
        val items = Inventory.items(Wallet(balance = 7))
        assertEquals(Inventory.TOKENS, items.single().id)
        assertEquals(7, items.single().count)
    }

    @Test
    fun inventoryOnlyDuringDecisionTasks() {
        val shown = TaskTypes.all.map { it.id }.filter { TaskTypes.showsInventory(it) }.toSet()
        assertEquals(setOf(TaskTypes.PAY, TaskTypes.SURRENDER, TaskTypes.DICE), shown)
        for (bored in listOf(TaskTypes.WAIT, TaskTypes.UNCERTAIN, TaskTypes.STILL, TaskTypes.PRESS)) {
            assertFalse(TaskTypes.showsInventory(bored))
        }
        assertTrue(TaskTypes.showsInventory(TaskTypes.PAY))
    }
}
