package com.example

import com.example.data.AppUpdateManager
import com.example.data.OrderApiClient
import com.example.data.OrderJsonParser
import com.example.model.AnalyticsPartyRole
import com.example.model.AnalyticsRankSortMetric
import com.example.model.AnalyticsRegionFilter
import com.example.model.AnalyticsTimePreset
import com.example.model.AnalyticsTimeRanges
import com.example.model.AnalyticsTrendGranularity
import com.example.model.BatchTimePreset
import com.example.model.BatchTimeRange
import com.example.model.OrderItem
import com.example.model.TimeFilterState
import com.example.model.TimePreset
import com.example.model.TrackingResult
import com.example.model.TrackingTraceNode
import com.example.ui.components.ActiveTabDoubleTapTracker
import com.example.ui.components.splitOrderDateTime
import com.example.util.BeijingTime
import com.example.viewmodel.BatchTrackingCoordinator
import com.example.viewmodel.DataAnalyticsCoordinator
import com.example.viewmodel.TimeFilterUtils
import com.example.viewmodel.TrackingTraceCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class OrderParserAndFilterTest {

    @Test
    fun parseOrderListResponse_handlesPhpFlexibleTypesAndLogisticsSplitting() {
        val sampleJson = """
            {
              "code": 1,
              "show": 0,
              "msg": "",
              "data": {
                "count": 2,
                "lists": [
                  {
                    "id": 1001,
                    "order_no": "YX20261216001",
                    "create_time": "2026-12-16 14:30:00",
                    "price": "15.50",
                    "area_province": "广东省",
                    "order_status": 3,
                    "status_name": "已发货",
                    "out_delive_no": "XA12345678944，XA98765432144",
                    "addressInfo": {
                      "name": "张三",
                      "re_name": "李四",
                      "area_province": "广东省"
                    }
                  },
                  {
                    "id": "1002",
                    "create_time": "2026-12-16 10:00:00",
                    "price": 12,
                    "province": "广东省",
                    "order_status": "2",
                    "status_name": "准备中",
                    "sender_name": "王五",
                    "receiver_name": "赵六",
                    "addressInfo": []
                  }
                ]
              }
            }
        """.trimIndent()

        val page = OrderJsonParser.parseOrderListResponse(sampleJson)
        assertFalse(page.isAuthError)
        assertEquals(2, page.count)
        assertEquals(2, page.orders.size)

        val shipped = page.orders[0]
        assertEquals("1001", shipped.id)
        assertEquals("张三", shipped.senderName)
        assertEquals("李四", shipped.receiverName)
        assertEquals("广东省", shipped.province)
        assertEquals(15.50, shipped.price, 0.001)
        assertEquals("已发货", shipped.statusName)
        assertTrue(shipped.isShipped)
        assertEquals(listOf("XA12345678944", "XA98765432144"), shipped.listLogisticsNumbers)

        val pending = page.orders[1]
        assertEquals("1002", pending.id)
        assertEquals("王五", pending.senderName)
        assertEquals("赵六", pending.receiverName)
        assertEquals("广东省", pending.province)
        assertEquals(12.0, pending.price, 0.001)
        assertTrue(pending.isPending)
        assertFalse(pending.isShipped)
    }

    @Test
    fun trackingHighlightRange_matchesUserscriptFiveDigitCheckSegment() {
        val range = OrderJsonParser.trackingHighlightRange("XA12345678944")
        assertNotNull(range)
        assertEquals("56789", "XA12345678944".substring(range!!))
        assertNull(OrderJsonParser.trackingHighlightRange("平信"))
    }

    @Test
    fun applyTimeFilter_filtersHourlyCustomRangeInclusively() {
        val sampleJson = """
            {
              "code": 1,
              "data": {
                "count": 3,
                "lists": [
                  {"id": 1, "create_time": "2026-12-16 09:59:59", "area_province": "广东省", "price": 10, "status_name": "待发货", "name": "A", "re_name": "B"},
                  {"id": 2, "create_time": "2026-12-16 10:45:00", "area_province": "广东省", "price": 20, "status_name": "待发货", "name": "C", "re_name": "D"},
                  {"id": 3, "create_time": "2026-12-16 12:00:00", "area_province": "广东省", "price": 30, "status_name": "待发货", "name": "E", "re_name": "F"}
                ]
              }
            }
        """.trimIndent()

        val orders = OrderJsonParser.parseOrderListResponse(sampleJson).orders
        val startMs = OrderJsonParser.parseDateTimeMs("2026-12-16 10:00:00")
        val endMs = OrderJsonParser.parseDateTimeMs("2026-12-16 11:00:00")

        val filtered = TimeFilterUtils.applyTimeFilter(
            orders = orders,
            filter = TimeFilterState(
                preset = TimePreset.CUSTOM,
                customStartMs = startMs,
                customEndMs = endMs
            )
        )
        assertEquals(1, filtered.size)
        assertEquals("2", filtered.first().id)
    }

    @Test
    fun extractTokenFromLoginJson_rejectsErrorCodeZeroAndAcceptsValidCodes() {
        val errorJson = """{"code":0,"msg":"账号或密码错误","data":"invalid_error_payload"}"""
        assertNull(OrderJsonParser.extractTokenFromLoginJson(errorJson))

        val validObjJson = """{"code":1,"msg":"登录成功","data":{"token":"Bearer abcdef123456"}}"""
        assertEquals("abcdef123456", OrderJsonParser.extractTokenFromLoginJson(validObjJson))

        val valid200Json = """{"code":200,"msg":"ok","data":{"access_token":"xyz987654321"}}"""
        assertEquals("xyz987654321", OrderJsonParser.extractTokenFromLoginJson(valid200Json))
    }

    @Test
    fun beijingTime_isIndependentOfDeviceDefaultTimezone() {
        val originalTz = TimeZone.getDefault()
        try {
            // Simulate a phone set to US Pacific Time (UTC-8)
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))

            // 2026-12-18 00:00:00 Beijing Time == 2026-12-17 16:00:00 UTC
            val beijingMidnight = BeijingTime.parseDateTimeMs("2026-12-18 00:00:00")
            val beijingAfternoon = BeijingTime.parseDateTimeMs("2026-12-18 14:30:05")
            assertNotNull(beijingMidnight)
            assertNotNull(beijingAfternoon)
            assertEquals("2026-12-18 00:00:00", BeijingTime.formatFullDateTime(beijingMidnight!!))
            assertEquals("2026-12-18 14:30:05", BeijingTime.formatFullDateTime(beijingAfternoon!!))
            assertEquals(beijingMidnight, TimeFilterUtils.startOfDayMs(beijingAfternoon))
            assertEquals(14, TimeFilterUtils.extractHourOfDay(beijingAfternoon, 0))

            // Analytics "今天" preset must start at Beijing 00:00:00 even on UTC-8 device
            val todayRange = AnalyticsTimeRanges.forPreset(AnalyticsTimePreset.TODAY, beijingAfternoon)
            assertEquals(beijingMidnight, todayRange.startMs)
            assertEquals(beijingAfternoon, todayRange.endMs)
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun batchTrackingRefreshRangeForReload_advancesRelativePresetsAndPreservesCustom() {
        val t1 = BeijingTime.parseDateTimeMs("2026-12-18 10:00:00")!!
        val t2 = BeijingTime.parseDateTimeMs("2026-12-18 16:30:00")!!
        val beijingDayStart = BeijingTime.startOfDayMs(t2)

        val todayInitial = BatchTrackingCoordinator.buildPresetRange(BatchTimePreset.TODAY, t1)
        val todayRefreshed = BatchTrackingCoordinator.refreshRangeForReload(todayInitial, t2)
        assertEquals(beijingDayStart, todayRefreshed.startMs)
        assertEquals(t2, todayRefreshed.endMs)

        val last6hInitial = BatchTrackingCoordinator.buildPresetRange(BatchTimePreset.LAST_6H, t1)
        val last6hRefreshed = BatchTrackingCoordinator.refreshRangeForReload(last6hInitial, t2)
        assertEquals(t2 - 6L * BeijingTime.HOUR_MS, last6hRefreshed.startMs)
        assertEquals(t2, last6hRefreshed.endMs)

        val customRange = BatchTimeRange(
            preset = BatchTimePreset.CUSTOM,
            startMs = t1,
            endMs = t1 + BeijingTime.HOUR_MS,
            displayLabel = "custom"
        )
        val customRefreshed = BatchTrackingCoordinator.refreshRangeForReload(customRange, t2)
        assertEquals(customRange, customRefreshed)

        val anchorRange = BatchTimeRange(
            preset = BatchTimePreset.AFTER_ORDER,
            startMs = t1,
            endMs = t1 + BeijingTime.HOUR_MS,
            displayLabel = "anchor"
        )
        val anchorRefreshed = BatchTrackingCoordinator.refreshRangeForReload(anchorRange, t2)
        assertEquals(t1, anchorRefreshed.startMs)
        assertEquals(t2, anchorRefreshed.endMs)
    }

    @Test
    fun appUpdateManager_validatesApkMagicHeaderAndRejectsMirrorHtml() {
        val validApkHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        val htmlPayload = "<!DOCTYPE html><html><body>Rate limit</body></html>".toByteArray()

        assertTrue(AppUpdateManager.isValidApkHeader(validApkHeader, validApkHeader.size))
        assertFalse(AppUpdateManager.isValidApkHeader(htmlPayload, htmlPayload.size))
        assertFalse(AppUpdateManager.isValidApkHeader(byteArrayOf(0x50, 0x4B), 2))

        assertTrue(AppUpdateManager.isSuspiciousNonApkContentType("text/html; charset=utf-8"))
        assertTrue(AppUpdateManager.isSuspiciousNonApkContentType("application/json"))
        assertTrue(AppUpdateManager.isSuspiciousNonApkContentType("text/plain"))
        assertFalse(AppUpdateManager.isSuspiciousNonApkContentType("application/vnd.android.package-archive"))
        assertFalse(AppUpdateManager.isSuspiciousNonApkContentType("application/octet-stream"))
        assertFalse(AppUpdateManager.isSuspiciousNonApkContentType(null))
    }

    @Test
    fun analyticsSinglePassComputation_matchesTotalsRankingsAndBeijingBuckets() {
        val originalTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))

            val t1 = BeijingTime.parseDateTimeMs("2026-12-18 09:15:00")!!
            val t2 = BeijingTime.parseDateTimeMs("2026-12-18 09:45:00")!!
            val t3 = BeijingTime.parseDateTimeMs("2026-12-18 14:20:00")!!
            val range = AnalyticsTimeRanges.forPreset(AnalyticsTimePreset.TODAY, t3)

            val orders = listOf(
                OrderItem(
                    id = "1", orderNo = "O1", senderName = "张三", receiverName = "甲",
                    createTimeText = "2026-12-18 09:15:00", createTimeMs = t1,
                    province = "广东", price = 10.0, statusName = "已发货",
                    orderStatusCode = "3", isShipped = true, isPending = false
                ),
                OrderItem(
                    id = "2", orderNo = "O2", senderName = "张三", receiverName = "乙",
                    createTimeText = "2026-12-18 09:45:00", createTimeMs = t2,
                    province = "广东省", price = 20.0, statusName = "待发货",
                    orderStatusCode = "2", isShipped = false, isPending = true
                ),
                OrderItem(
                    id = "3", orderNo = "O3", senderName = "李四", receiverName = "丙",
                    createTimeText = "2026-12-18 14:20:00", createTimeMs = t3,
                    province = "浙江省", price = 45.0, statusName = "已发货",
                    orderStatusCode = "3", isShipped = true, isPending = false
                )
            )

            val computed = DataAnalyticsCoordinator.computeAnalytics(
                allOrders = orders,
                range = range,
                region = AnalyticsRegionFilter.All,
                provinceSortMetric = AnalyticsRankSortMetric.TOTAL_AMOUNT,
                partyRole = AnalyticsPartyRole.SENDER,
                partySortMetric = AnalyticsRankSortMetric.ORDER_COUNT
            )

            assertEquals(3, computed.summary.orderCount)
            assertEquals(75.0, computed.summary.totalAmount, 0.001)
            assertEquals(25.0, computed.summary.avgPrice, 0.001)
            assertEquals(2, computed.summary.gdCount)
            assertEquals(1, computed.summary.nonGdCount)
            assertEquals(AnalyticsTrendGranularity.HOURLY, computed.trendGranularity)

            // Province sorted by TOTAL_AMOUNT: 浙江省 (45) > 广东省 (30)
            assertEquals("浙江省", computed.provinceBreakdown.first().provinceName)
            assertEquals(45.0, computed.provinceBreakdown.first().totalAmount, 0.001)

            // Party sorted by ORDER_COUNT: 张三/广东省 (2) > 李四/浙江省 (1)
            assertEquals("张三", computed.partyRanking.first().name)
            assertEquals(2, computed.partyRanking.first().orderCount)

            // Beijing-time hourly buckets must place orders at 09时 (2) and 14时 (1)
            val hour09 = computed.trendBuckets.firstOrNull { it.key == "2026-12-18-09" }
            val hour14 = computed.trendBuckets.firstOrNull { it.key == "2026-12-18-14" }
            assertNotNull(hour09)
            assertNotNull(hour14)
            assertEquals(2, hour09!!.orderCount)
            assertEquals(30.0, hour09.totalAmount, 0.001)
            assertEquals(1, hour14!!.orderCount)
            assertEquals(45.0, hour14.totalAmount, 0.001)
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun trackingTraceCache_enforcesMaxEntriesWithLruEviction() {
        val cache = TrackingTraceCache(ttlMs = 60_000L, maxEntries = 2)
        val now = System.currentTimeMillis()
        fun makeResult(no: String) = TrackingResult(
            trackingNumber = no,
            statusLabel = "运输中",
            traces = listOf(TrackingTraceNode("2026-12-18 10:00", "已揽收")),
            fetchedAtMs = now
        )

        cache.put(makeResult("XA001"))
        cache.put(makeResult("XA002"))
        // Touch XA001 so XA002 becomes least recently used
        assertNotNull(cache.getFresh("XA001"))
        cache.put(makeResult("XA003"))

        assertNotNull(cache.getFresh("XA001"))
        assertNull(cache.getFresh("XA002"))
        assertNotNull(cache.getFresh("XA003"))
    }

    @Test
    fun orderApiClient_evictIdleConnections_dispatchesOffCallerThreadSafely() {
        val apiClient = OrderApiClient()
        // Must not throw or block the caller (Main) thread even when invoked repeatedly
        apiClient.evictIdleConnections()
        apiClient.evictIdleConnections()
        assertNotNull(apiClient.baseClient)
    }

    @Test
    fun activeTabDoubleTapTracker_onlyTriggersWhenDoubleTappingCurrentlyActiveTab() {
        val tracker = ActiveTabDoubleTapTracker(doubleTapTimeoutMs = 400L)

        // While on tab 0 (待发货): double-tapping tab 0 triggers jump-to-top
        assertFalse(tracker.onTap(tappedIndex = 0, activeIndex = 0, uptimeMs = 1000L))
        assertTrue(tracker.onTap(tappedIndex = 0, activeIndex = 0, uptimeMs = 1220L))
        // Immediate 3rd tap must not re-trigger without another pair
        assertFalse(tracker.onTap(tappedIndex = 0, activeIndex = 0, uptimeMs = 1350L))

        // While on tab 0: tapping inactive tab 1 switches tab (tap 1), so a quick follow-up tap
        // on tab 1 is only the first tap on tab 1 and must NOT trigger double-tap yet
        assertFalse(tracker.onTap(tappedIndex = 1, activeIndex = 0, uptimeMs = 2000L))
        assertFalse(tracker.onTap(tappedIndex = 1, activeIndex = 1, uptimeMs = 2150L))
        // A second tap while already on tab 1 within timeout DOES trigger
        assertTrue(tracker.onTap(tappedIndex = 1, activeIndex = 1, uptimeMs = 2380L))

        // Taps exceeding timeout must not trigger
        assertFalse(tracker.onTap(tappedIndex = 1, activeIndex = 1, uptimeMs = 3000L))
        assertFalse(tracker.onTap(tappedIndex = 1, activeIndex = 1, uptimeMs = 3500L))

        // Reset (e.g. horizontal scrub) clears pending tap
        tracker.reset()
        assertFalse(tracker.onTap(tappedIndex = 1, activeIndex = 1, uptimeMs = 3600L))
    }

    @Test
    fun splitOrderDateTime_splitsDateAndClockCleanlyForTwoLineLayout() {
        assertEquals("2026-12-28" to "14:20:51", splitOrderDateTime("2026-12-28 14:20:51"))
        assertEquals("2026-12-28" to "14:20:51", splitOrderDateTime("  2026-12-28T14:20:51  "))
        assertNull(splitOrderDateTime("2026-12-28"))
        assertNull(splitOrderDateTime("—"))
        assertNull(splitOrderDateTime(""))
    }
}
