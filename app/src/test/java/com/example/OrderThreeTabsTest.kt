package com.example

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.CachedScopeOrders
import com.example.data.OrderSnapshotCache
import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.ui.components.FloatingLiquidOrderTabBar
import com.example.ui.theme.YouxinOrdersTheme
import com.example.util.BeijingTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class OrderThreeTabsTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun makeOrder(
        id: String,
        statusName: String,
        isPending: Boolean,
        isShipped: Boolean
    ): OrderItem = OrderItem(
        id = id,
        orderNo = "YX$id",
        senderName = "寄件人$id",
        receiverName = "收件人$id",
        createTimeText = "2026-12-31 12:00:00",
        createTimeMs = BeijingTime.parseDateTimeMs("2026-12-31 12:00:00"),
        province = "广东省",
        price = 18.0,
        statusName = statusName,
        orderStatusCode = if (isShipped) "3" else "2",
        isShipped = isShipped,
        isPending = isPending
    )

    @Test
    fun orderTabEntries_areOrderedPreparingPendingShipped() {
        assertEquals(
            listOf(OrderTab.PREPARING, OrderTab.PENDING_SHIPMENT, OrderTab.RECENT_SHIPPED),
            OrderTab.entries
        )
    }

    @Test
    fun orderItem_partitionsPreparingAwaitingAndShippedMutuallyExclusively() {
        val preparing = makeOrder("1", statusName = "准备中", isPending = true, isShipped = false)
        val awaitingExplicit = makeOrder("2", statusName = "待发货", isPending = true, isShipped = false)
        val awaitingPaid = makeOrder("3", statusName = "已支付", isPending = true, isShipped = false)
        val shipped = makeOrder("4", statusName = "已发货", isPending = false, isShipped = true)

        assertTrue(preparing.isPending)
        assertTrue(preparing.isPreparing)
        assertFalse(preparing.isAwaitingShipment)
        assertFalse(preparing.isShipped)

        assertTrue(awaitingExplicit.isPending)
        assertFalse(awaitingExplicit.isPreparing)
        assertTrue(awaitingExplicit.isAwaitingShipment)

        assertTrue(awaitingPaid.isPending)
        assertFalse(awaitingPaid.isPreparing)
        assertTrue(awaitingPaid.isAwaitingShipment)

        assertFalse(shipped.isPreparing)
        assertFalse(shipped.isAwaitingShipment)
        assertTrue(shipped.isShipped)
    }

    @Test
    fun snapshotCache_migratesLegacyPendingTabIntoPreparingAndPendingShipment(): Unit = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val cache = OrderSnapshotCache(context)
        cache.clear()

        val preparing = makeOrder("101", statusName = "准备中", isPending = true, isShipped = false)
        val awaiting = makeOrder("102", statusName = "待发货", isPending = true, isShipped = false)
        val shipped = makeOrder("103", statusName = "已发货", isPending = false, isShipped = true)

        // Simulate legacy <=1.4.2 snapshot containing only PENDING_SHIPMENT (mixed) and RECENT_SHIPPED
        cache.save(
            account = "test_user",
            tabs = mapOf(
                OrderTab.PENDING_SHIPMENT to CachedScopeOrders(
                    fetchedAtMs = 1_700_000_000_000L,
                    windowStartMs = null,
                    windowEndMs = null,
                    orders = listOf(preparing, awaiting)
                ),
                OrderTab.RECENT_SHIPPED to CachedScopeOrders(
                    fetchedAtMs = 1_700_000_000_000L,
                    windowStartMs = 1_699_900_000_000L,
                    windowEndMs = 1_700_000_000_000L,
                    orders = listOf(shipped)
                )
            ),
            logisticsByOrderId = emptyMap()
        )

        val loaded = cache.load("test_user")
        assertNotNull(loaded)
        assertEquals(listOf("101"), loaded!!.tabs[OrderTab.PREPARING]?.orders?.map { it.id })
        assertEquals(listOf("102"), loaded.tabs[OrderTab.PENDING_SHIPMENT]?.orders?.map { it.id })
        assertEquals(listOf("103"), loaded.tabs[OrderTab.RECENT_SHIPPED]?.orders?.map { it.id })
        cache.clear()
    }

    @Test
    fun floatingLiquidOrderTabBar_displaysThreeAbbreviatedTabsAndDispatchesSelection() {
        var selected: OrderTab = OrderTab.PENDING_SHIPMENT
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent {
            YouxinOrdersTheme {
                FloatingLiquidOrderTabBar(
                    backdrop = null,
                    selectedTab = selected,
                    tabPositionProvider = { OrderTab.entries.indexOf(selected).toFloat() },
                    tabCounts = mapOf(
                        OrderTab.PREPARING to 4,
                        OrderTab.PENDING_SHIPMENT to 19,
                        OrderTab.RECENT_SHIPPED to 82
                    ),
                    onSelectTab = { selected = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tab_preparing").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_pending_shipment").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_recent_shipped").assertIsDisplayed()

        composeRule.onNodeWithText("准备中").assertIsDisplayed()
        composeRule.onNodeWithText("待发货").assertIsDisplayed()
        composeRule.onNodeWithText("已发货").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_preparing").performClick()
        assertEquals(OrderTab.PREPARING, selected)

        composeRule.onNodeWithTag("tab_recent_shipped").performClick()
        assertEquals(OrderTab.RECENT_SHIPPED, selected)

        controller.destroy()
    }
}
