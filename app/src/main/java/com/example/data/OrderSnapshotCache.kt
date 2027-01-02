package com.example.data

import android.content.Context
import com.example.model.OrderItem
import com.example.model.OrderTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PersistedOrderSnapshot(
    val account: String,
    val tabs: Map<OrderTab, CachedScopeOrders>,
    val logisticsByOrderId: Map<String, ParsedLogistics>
)

/**
 * Lightweight atomic JSON snapshot cache stored in app-private filesDir.
 * Enables instant cold-start rendering (Stale-While-Revalidate) with zero extra dependencies,
 * isolated per account and capped in size for fast ~15ms deserialization.
 */
class OrderSnapshotCache(private val context: Context) {

    companion object {
        private const val SNAPSHOT_FILE_NAME = "youxin_orders_snapshot_v1.json"
        private const val MAX_PERSISTED_LOGISTICS_ENTRIES = 600
    }

    private val ioMutex = Mutex()

    private fun snapshotFile(): File = File(context.filesDir, SNAPSHOT_FILE_NAME)

    suspend fun load(expectedAccount: String): PersistedOrderSnapshot? = withContext(Dispatchers.IO) {
        val cleanExpected = expectedAccount.trim()
        ioMutex.withLock {
            val file = snapshotFile()
            if (!file.exists() || !file.isFile) return@withLock null
            runCatching {
                val raw = file.readText(Charsets.UTF_8)
                if (raw.isBlank()) return@runCatching null
                val root = JSONObject(raw)
                val savedAccount = root.optString("account", "").trim()
                if (cleanExpected.isNotBlank() && savedAccount.isNotBlank() && savedAccount != cleanExpected) {
                    return@runCatching null
                }

                val tabsObj = root.optJSONObject("tabs") ?: JSONObject()
                val parsedTabs = LinkedHashMap<OrderTab, CachedScopeOrders>()
                for (tab in OrderTab.entries) {
                    val tabJson = tabsObj.optJSONObject(tab.name) ?: continue
                    val fetchedAtMs = tabJson.optLong("fetchedAtMs", 0L)
                    if (fetchedAtMs <= 0L) continue
                    val windowStartMs = if (tabJson.has("windowStartMs") && !tabJson.isNull("windowStartMs")) {
                        tabJson.optLong("windowStartMs")
                    } else null
                    val windowEndMs = if (tabJson.has("windowEndMs") && !tabJson.isNull("windowEndMs")) {
                        tabJson.optLong("windowEndMs")
                    } else null
                    val ordersArr = tabJson.optJSONArray("orders") ?: JSONArray()
                    val orders = ArrayList<OrderItem>(ordersArr.length())
                    for (i in 0 until ordersArr.length()) {
                        val obj = ordersArr.optJSONObject(i) ?: continue
                        orders.add(decodeOrderItem(obj))
                    }
                    parsedTabs[tab] = CachedScopeOrders(
                        fetchedAtMs = fetchedAtMs,
                        windowStartMs = windowStartMs,
                        windowEndMs = windowEndMs,
                        orders = orders
                    )
                }

                // Upgrade migration from <=1.4.2 where "准备中" and "待发货" shared PENDING_SHIPMENT
                if (OrderTab.PREPARING !in parsedTabs) {
                    parsedTabs[OrderTab.PENDING_SHIPMENT]?.let { legacyPending ->
                        val (preparingOrders, awaitingOrders) = legacyPending.orders.partition { it.isPreparing }
                        parsedTabs[OrderTab.PREPARING] = legacyPending.copy(orders = preparingOrders)
                        parsedTabs[OrderTab.PENDING_SHIPMENT] = legacyPending.copy(orders = awaitingOrders)
                    }
                }

                val logisticsObj = root.optJSONObject("logistics") ?: JSONObject()
                val parsedLogistics = LinkedHashMap<String, ParsedLogistics>()
                val keys = logisticsObj.keys()
                while (keys.hasNext()) {
                    val orderId = keys.next()
                    val entryObj = logisticsObj.optJSONObject(orderId) ?: continue
                    val numsArr = entryObj.optJSONArray("numbers") ?: JSONArray()
                    val numbers = ArrayList<String>(numsArr.length())
                    for (i in 0 until numsArr.length()) {
                        val s = numsArr.optString(i, "").trim()
                        if (s.isNotBlank()) numbers.add(s)
                    }
                    parsedLogistics[orderId] = ParsedLogistics(
                        numbers = numbers,
                        rawNote = entryObj.optString("rawNote", "")
                    )
                }

                if (parsedTabs.isEmpty() && parsedLogistics.isEmpty()) {
                    null
                } else {
                    PersistedOrderSnapshot(
                        account = savedAccount,
                        tabs = parsedTabs,
                        logisticsByOrderId = parsedLogistics
                    )
                }
            }.getOrNull()
        }
    }

    suspend fun save(
        account: String,
        tabs: Map<OrderTab, CachedScopeOrders>,
        logisticsByOrderId: Map<String, ParsedLogistics>
    ) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            runCatching {
                val root = JSONObject()
                root.put("account", account.trim())
                root.put("savedAtMs", System.currentTimeMillis())

                val tabsObj = JSONObject()
                for ((tab, cached) in tabs) {
                    val tabJson = JSONObject()
                    tabJson.put("fetchedAtMs", cached.fetchedAtMs)
                    if (cached.windowStartMs != null) tabJson.put("windowStartMs", cached.windowStartMs)
                    if (cached.windowEndMs != null) tabJson.put("windowEndMs", cached.windowEndMs)
                    val ordersArr = JSONArray()
                    for (order in cached.orders) {
                        ordersArr.put(encodeOrderItem(order))
                    }
                    tabJson.put("orders", ordersArr)
                    tabsObj.put(tab.name, tabJson)
                }
                root.put("tabs", tabsObj)

                val logisticsObj = JSONObject()
                val cappedEntries = if (logisticsByOrderId.size > MAX_PERSISTED_LOGISTICS_ENTRIES) {
                    logisticsByOrderId.entries.toList().takeLast(MAX_PERSISTED_LOGISTICS_ENTRIES)
                } else {
                    logisticsByOrderId.entries.toList()
                }
                for ((orderId, parsed) in cappedEntries) {
                    val entryObj = JSONObject()
                    val numsArr = JSONArray()
                    parsed.numbers.forEach { numsArr.put(it) }
                    entryObj.put("numbers", numsArr)
                    entryObj.put("rawNote", parsed.rawNote)
                    logisticsObj.put(orderId, entryObj)
                }
                root.put("logistics", logisticsObj)

                val jsonText = root.toString()
                val target = snapshotFile()
                val tmp = File(context.filesDir, "$SNAPSHOT_FILE_NAME.tmp")
                tmp.writeText(jsonText, Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(jsonText, Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            runCatching {
                val file = snapshotFile()
                if (file.exists()) file.delete()
                val tmp = File(context.filesDir, "$SNAPSHOT_FILE_NAME.tmp")
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    private fun encodeOrderItem(item: OrderItem): JSONObject = JSONObject().apply {
        put("id", item.id)
        put("orderNo", item.orderNo)
        put("senderName", item.senderName)
        put("receiverName", item.receiverName)
        put("createTimeText", item.createTimeText)
        if (item.createTimeMs != null) put("createTimeMs", item.createTimeMs)
        put("province", item.province)
        put("price", item.price)
        put("statusName", item.statusName)
        put("orderStatusCode", item.orderStatusCode)
        put("isShipped", item.isShipped)
        put("isPending", item.isPending)
        if (item.listLogisticsNumbers.isNotEmpty()) {
            val arr = JSONArray()
            item.listLogisticsNumbers.forEach { arr.put(it) }
            put("listLogisticsNumbers", arr)
        }
        if (item.listLogisticsRawNote.isNotBlank()) {
            put("listLogisticsRawNote", item.listLogisticsRawNote)
        }
        if (item.orderType.isNotBlank()) {
            put("orderType", item.orderType)
        }
        if (item.orderTypeLabel.isNotBlank()) {
            put("orderTypeLabel", item.orderTypeLabel)
        }
    }

    private fun decodeOrderItem(obj: JSONObject): OrderItem {
        val numsArr = obj.optJSONArray("listLogisticsNumbers")
        val nums = if (numsArr != null && numsArr.length() > 0) {
            List(numsArr.length()) { idx -> numsArr.optString(idx, "").trim() }.filter { it.isNotBlank() }
        } else {
            emptyList()
        }
        val createTimeMs = if (obj.has("createTimeMs") && !obj.isNull("createTimeMs")) {
            obj.optLong("createTimeMs")
        } else {
            null
        }
        return OrderItem(
            id = obj.optString("id", ""),
            orderNo = obj.optString("orderNo", ""),
            senderName = obj.optString("senderName", ""),
            receiverName = obj.optString("receiverName", ""),
            createTimeText = obj.optString("createTimeText", ""),
            createTimeMs = createTimeMs,
            province = obj.optString("province", ""),
            price = obj.optDouble("price", 0.0),
            statusName = obj.optString("statusName", ""),
            orderStatusCode = obj.optString("orderStatusCode", ""),
            isShipped = obj.optBoolean("isShipped", false),
            isPending = obj.optBoolean("isPending", false),
            listLogisticsNumbers = nums,
            listLogisticsRawNote = obj.optString("listLogisticsRawNote", ""),
            orderType = obj.optString("orderType", ""),
            orderTypeLabel = obj.optString("orderTypeLabel", "")
        )
    }
}
