package com.example

import com.example.data.AppUpdateManager
import com.example.data.ChangelogParser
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
import com.example.model.ChinaProvinces
import com.example.model.MarkdownBlock
import com.example.model.OrderItem
import com.example.model.ProvinceScope
import com.example.model.TimeFilterState
import com.example.model.TimePreset
import com.example.model.TrackingResult
import com.example.model.TrackingTraceNode
import com.example.ui.components.ActiveTabDoubleTapTracker
import com.example.ui.components.splitOrderDateTime
import com.example.util.BeijingTime
import com.example.viewmodel.BatchTrackingCoordinator
import com.example.viewmodel.DataAnalyticsCoordinator
import com.example.viewmodel.RangePillDirection
import com.example.viewmodel.TimeFilterUtils
import com.example.viewmodel.TrackingTraceCache
import com.example.viewmodel.VisibleOrderCheckboxBound
import com.example.viewmodel.computeOrderSelectionRange
import com.example.viewmodel.resolveRangeSelectPillForBounds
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
    fun appUpdateManager_parsesAtomFeedAndRedirectTagFallback() {
        assertEquals(
            "v1.3.2",
            AppUpdateManager.extractReleaseTagFromLocation(
                "https://github.com/pdcHelloWorld/jixin/releases/tag/v1.3.2"
            )
        )
        assertEquals(
            "v1.3.2-rc1",
            AppUpdateManager.extractReleaseTagFromLocation("/pdcHelloWorld/jixin/releases/tag/v1.3.2-rc1?ref=latest")
        )
        assertNull(AppUpdateManager.extractReleaseTagFromLocation("https://github.com/pdcHelloWorld/jixin/releases"))

        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/1/v1.3.2</id>
                <updated>2026-12-30T09:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/pdcHelloWorld/jixin/releases/tag/v1.3.2"/>
                <title>邮信订单 v1.3.2</title>
                <content type="html">&lt;ul&gt;&lt;li&gt;修复更新检测限流问题&lt;/li&gt;&lt;li&gt;A &amp;amp; B 优化&lt;/li&gt;&lt;/ul&gt;</content>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/1/v1.3.1</id>
                <link rel="alternate" type="text/html" href="https://github.com/pdcHelloWorld/jixin/releases/tag/v1.3.1"/>
                <title>邮信订单 v1.3.1</title>
              </entry>
            </feed>
        """.trimIndent()

        val parsed = AppUpdateManager.parseReleasesAtomXml(atomXml)
        assertNotNull(parsed)
        assertEquals("v1.3.2", parsed!!.tagName)
        assertEquals("1.3.2", parsed.versionName)
        assertEquals("邮信订单 v1.3.2", parsed.releaseName)
        assertEquals("youxin-orders-v1.3.2.apk", parsed.apkName)
        assertEquals(
            "https://github.com/pdcHelloWorld/jixin/releases/download/v1.3.2/youxin-orders-v1.3.2.apk",
            parsed.apkDownloadUrl
        )
        assertEquals("2026-12-30T09:00:00Z", parsed.publishedAt)
        assertTrue(parsed.body.contains("修复更新检测限流问题"))
        assertTrue(parsed.body.contains("A & B 优化"))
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

    @Test
    fun orderSelectionRange_handlesBothDirectionsAndMissingKeys() {
        val keys = listOf("o0", "o1", "o2", "o3", "o4", "o5")
        assertEquals(setOf("o1", "o2", "o3", "o4"), computeOrderSelectionRange(keys, "o1", "o4"))
        assertEquals(setOf("o1", "o2", "o3", "o4"), computeOrderSelectionRange(keys, "o4", "o1"))
        assertEquals(setOf("o2"), computeOrderSelectionRange(keys, "o2", "o2"))
        assertEquals(emptySet<String>(), computeOrderSelectionRange(keys, "missing", "o2"))
        assertEquals(emptySet<String>(), computeOrderSelectionRange(keys, "o2", "missing"))
        assertEquals(emptySet<String>(), computeOrderSelectionRange(emptyList(), "o0", "o1"))
    }

    @Test
    fun resolveRangeSelectPillForBounds_excludesOccludedCheckboxesAndMatchesScreenshotScenario() {
        val keys = (0..10).map { "o$it" }
        // Viewport: 0..1000, down pill bottom: 120, up pill top: 760, bottom bar top: 840
        // Simulate screenshot:
        // o4 (anchor, selected): checkbox 320..364
        // o5 (fully above up pill): checkbox 560..604 -> ELIGIBLE
        // o6 (overlapped by up pill at 760): checkbox 730..774 -> EXCLUDED
        // o7 (behind bottom bar): checkbox 900..944 -> EXCLUDED
        val screenshotBounds = listOf(
            VisibleOrderCheckboxBound("o3", 3, 120f, 164f),
            VisibleOrderCheckboxBound("o4", 4, 320f, 364f),
            VisibleOrderCheckboxBound("o5", 5, 560f, 604f),
            VisibleOrderCheckboxBound("o6", 6, 730f, 774f),
            VisibleOrderCheckboxBound("o7", 7, 900f, 944f)
        )
        val upPill = resolveRangeSelectPillForBounds(
            orderedKeys = keys,
            selectedKeys = setOf("o3", "o4"),
            anchorKey = "o4",
            visibleBounds = screenshotBounds,
            downPillBottomPx = 120f,
            upPillTopPx = 760f,
            bottomBarTopPx = 840f
        )
        assertNotNull(upPill)
        assertEquals(RangePillDirection.UP_TO_HERE, upPill!!.direction)
        assertEquals("o5", upPill.targetKey)

        // Once o5 is also selected, o6 & o7 remain occluded so pill must hide
        val hiddenAfterSelectingO5 = resolveRangeSelectPillForBounds(
            orderedKeys = keys,
            selectedKeys = setOf("o3", "o4", "o5"),
            anchorKey = "o5",
            visibleBounds = screenshotBounds,
            downPillBottomPx = 120f,
            upPillTopPx = 760f,
            bottomBarTopPx = 840f
        )
        assertNull(hiddenAfterSelectingO5)

        // Scrolling UP (anchor o10 below viewport):
        // o1 (overlapped by down pill bottom 120): checkbox 95..139 -> EXCLUDED
        // o2 (fully below down pill bottom 120): checkbox 260..304 -> ELIGIBLE
        val scrollingUpBounds = listOf(
            VisibleOrderCheckboxBound("o1", 1, 95f, 139f),
            VisibleOrderCheckboxBound("o2", 2, 260f, 304f),
            VisibleOrderCheckboxBound("o3", 3, 460f, 504f)
        )
        val downPill = resolveRangeSelectPillForBounds(
            orderedKeys = keys,
            selectedKeys = setOf("o10"),
            anchorKey = "o10",
            visibleBounds = scrollingUpBounds,
            downPillBottomPx = 120f,
            upPillTopPx = 760f,
            bottomBarTopPx = 840f
        )
        assertNotNull(downPill)
        assertEquals(RangePillDirection.DOWN_TO_HERE, downPill!!.direction)
        assertEquals("o2", downPill.targetKey)
    }

    @Test
    fun batchTrackingRefreshRangeForReload_preservesSelectedOrdersPreset() {
        val t1 = BeijingTime.parseDateTimeMs("2026-12-18 10:00:00")!!
        val t2 = BeijingTime.parseDateTimeMs("2026-12-18 16:30:00")!!
        val selectedRange = BatchTimeRange(
            preset = BatchTimePreset.SELECTED_ORDERS,
            startMs = t1,
            endMs = t1 + BeijingTime.HOUR_MS,
            displayLabel = "手动选择 3 单"
        )
        assertEquals(selectedRange, BatchTrackingCoordinator.refreshRangeForReload(selectedRange, t2))
    }

    @Test
    fun parseOrderTypeBadgeLabel_extractsCompactWriteAndPenLabels() {
        assertEquals("在线填写", OrderJsonParser.resolveOrderTypeBadgeLabel("write", "寄信-在线填写"))
        assertEquals("在线填写", OrderJsonParser.resolveOrderTypeBadgeLabel("write", ""))
        assertEquals("钢笔代写", OrderJsonParser.resolveOrderTypeBadgeLabel("pen", ""))
        assertEquals("钢笔", OrderJsonParser.resolveOrderTypeBadgeLabel("pen", "寄信-钢笔"))
        assertEquals("手写拍照", OrderJsonParser.resolveOrderTypeBadgeLabel("hand", ""))
        assertEquals("", OrderJsonParser.resolveOrderTypeBadgeLabel("", ""))

        val sampleJson = """
            {
              "code": 1,
              "data": {
                "count": 2,
                "lists": [
                  {"id": 1, "order_type": "write", "order_name": "寄信-在线填写", "create_time": "2026-12-29 10:00:00", "area_province": "广东省", "price": 10, "status_name": "已发货", "name": "A", "re_name": "B"},
                  {"id": 2, "order_type": "pen", "create_time": "2026-12-29 11:00:00", "area_province": "广东省", "price": 20, "status_name": "待发货", "name": "C", "re_name": "D"}
                ]
              }
            }
        """.trimIndent()
        val orders = OrderJsonParser.parseOrderListResponse(sampleJson).orders
        assertEquals("write", orders[0].orderType)
        assertEquals("在线填写", orders[0].orderTypeLabel)
        assertEquals("pen", orders[1].orderType)
        assertEquals("钢笔代写", orders[1].orderTypeLabel)
    }

    @Test
    fun changelogParser_splitsMarkdownMergesAtomDatesAndParsesBlocks() {
        val sampleMd = """
            # 邮信订单更新日志

            ## v1.3.2

            - **更新日志时间线**：支持 `Markdown` 渲染
              - 右侧动态滑动轨道
            > 提示：免 API 配额

            ### 细节
            ```
            GET /releases.atom
            ```

            ## v1.3.1 - 2026-12-28

            - 修复箭头偶发消失
        """.trimIndent()

        val mdReleases = ChangelogParser.parseReleaseNotesMarkdown(sampleMd)
        assertEquals(2, mdReleases.size)
        assertEquals("v1.3.2", mdReleases[0].tagName)
        assertEquals("1.3.2", mdReleases[0].versionName)
        assertEquals("2026-12-28", mdReleases[1].dateLabel)

        val blocks = mdReleases[0].blocks
        assertTrue(blocks[0] is MarkdownBlock.BulletItem)
        assertEquals(0, (blocks[0] as MarkdownBlock.BulletItem).indentLevel)
        assertTrue(blocks[1] is MarkdownBlock.BulletItem)
        assertEquals(1, (blocks[1] as MarkdownBlock.BulletItem).indentLevel)
        assertTrue(blocks[2] is MarkdownBlock.BlockQuote)
        assertTrue(blocks[3] is MarkdownBlock.Heading)
        assertTrue(blocks[4] is MarkdownBlock.CodeBlock)

        val sampleAtom = """
            <feed>
              <entry>
                <title>v1.3.2</title>
                <link rel="alternate" href="https://github.com/pdcHelloWorld/jixin/releases/tag/v1.3.2"/>
                <updated>2026-12-29T18:30:00Z</updated>
                <content type="html">&lt;p&gt;Release 1.3.2&lt;/p&gt;</content>
              </entry>
              <entry>
                <title>v1.3.3</title>
                <link rel="alternate" href="https://github.com/pdcHelloWorld/jixin/releases/tag/v1.3.3"/>
                <updated>2026-12-30T02:00:00Z</updated>
                <content type="html">&lt;ul&gt;&lt;li&gt;&lt;strong&gt;远端新增&lt;/strong&gt;&lt;/li&gt;&lt;/ul&gt;</content>
              </entry>
            </feed>
        """.trimIndent()

        val atomEntries = ChangelogParser.parseReleasesAtomTimeline(sampleAtom)
        assertEquals(2, atomEntries.size)
        assertEquals("v1.3.3", atomEntries[0].tagName)
        assertEquals("2026-12-30", atomEntries[0].dateLabel)
        // 2026-12-29T18:30:00Z == 2026-12-30 02:30:00 Beijing Time
        assertEquals("2026-12-30", atomEntries[1].dateLabel)

        val merged = ChangelogParser.mergeChangelogSources(mdReleases, atomEntries)
        assertEquals(3, merged.size)
        assertEquals("v1.3.3", merged[0].tagName)
        assertEquals("v1.3.2", merged[1].tagName)
        assertEquals("2026-12-30", merged[1].dateLabel)
        assertEquals("v1.3.1", merged[2].tagName)
        assertEquals("2026-12-28", merged[2].dateLabel)
    }

    @Test
    fun changelogParser_parsesFullJsonAndPaginatedHtmlTimelines() {
        val sampleJson = """
            [
              {
                "tag_name": "v1.3.1",
                "name": "邮信订单 v1.3.1",
                "published_at": "2026-12-28T16:20:00Z",
                "body": "- 修复箭头",
                "html_url": "https://github.com/pdcHelloWorld/jixin/releases/tag/v1.3.1",
                "draft": false
              },
              {
                "tag_name": "v1.1.0",
                "name": "邮信订单 v1.1.0",
                "published_at": "2026-12-10T04:00:00Z",
                "body": "- 初版更新",
                "draft": false
              },
              {
                "tag_name": "v9.9.9-draft",
                "published_at": "2026-12-30T00:00:00Z",
                "draft": true
              }
            ]
        """.trimIndent()

        val jsonEntries = ChangelogParser.parseReleasesJsonTimeline(sampleJson)
        assertEquals(2, jsonEntries.size)
        assertEquals("v1.3.1", jsonEntries[0].tagName)
        // 2026-12-28T16:20:00Z == 2026-12-29 00:20:00 Beijing Time
        assertEquals("2026-12-29", jsonEntries[0].dateLabel)
        assertEquals("v1.1.0", jsonEntries[1].tagName)
        assertEquals("2026-12-10", jsonEntries[1].dateLabel)

        val sampleReleasesHtml = """
            <section aria-labelledby="hd-1">
              <a href="/pdcHelloWorld/jixin/releases/tag/v1.1.3">邮信订单 v1.1.3</a>
              <relative-time datetime="2026-12-15T09:00:00Z">Dec 15, 2026</relative-time>
            </section>
            <section aria-labelledby="hd-2">
              <a href="/pdcHelloWorld/jixin/releases/tag/v1.0">邮信订单 v1.0</a>
              <relative-time datetime="2026-12-01T08:00:00Z">Dec 1, 2026</relative-time>
            </section>
            <a rel="next" href="/pdcHelloWorld/jixin/releases?page=2">Next</a>
        """.trimIndent()

        val htmlEntries = ChangelogParser.parseReleasesHtmlTimeline(sampleReleasesHtml)
        assertEquals(2, htmlEntries.size)
        assertEquals("v1.1.3", htmlEntries[0].tagName)
        assertEquals("2026-12-15", htmlEntries[0].dateLabel)
        assertEquals("v1.0", htmlEntries[1].tagName)
        assertEquals("2026-12-01", htmlEntries[1].dateLabel)
        assertTrue(ChangelogParser.hasNextReleasesPage(sampleReleasesHtml, 1))
        assertFalse(ChangelogParser.hasNextReleasesPage(sampleReleasesHtml, 2))

        val sampleTagsHtml = """
            <div class="Box-row">
              <a href="/pdcHelloWorld/jixin/releases/tag/v1.2.0">v1.2.0</a>
              <relative-time datetime="2026-12-18T12:00:00Z">Dec 18, 2026</relative-time>
            </div>
        """.trimIndent()

        val tagEntries = ChangelogParser.parseReleasesHtmlTimeline(sampleTagsHtml)
        assertEquals(1, tagEntries.size)
        assertEquals("v1.2.0", tagEntries[0].tagName)
        assertEquals("2026-12-18", tagEntries[0].dateLabel)

        val combined = ChangelogParser.mergeTimelineEntries(jsonEntries, htmlEntries, tagEntries)
        assertEquals(5, combined.size)
        assertEquals(listOf("v1.3.1", "v1.2.0", "v1.1.3", "v1.1.0", "v1.0"), combined.map { it.tagName })
    }

    @Test
    fun guangdongAndGuangxiScope_matchesBothProvincesAndExcludesOthers() {
        assertTrue(OrderJsonParser.matchesProvinceScope("广东省", ProvinceScope.GUANGDONG))
        assertTrue(OrderJsonParser.matchesProvinceScope("广东", ProvinceScope.GUANGDONG))
        assertTrue(OrderJsonParser.matchesProvinceScope("广西壮族自治区", ProvinceScope.GUANGDONG))
        assertTrue(OrderJsonParser.matchesProvinceScope("广西", ProvinceScope.GUANGDONG))
        assertFalse(OrderJsonParser.matchesProvinceScope("浙江省", ProvinceScope.GUANGDONG))

        assertFalse(OrderJsonParser.matchesProvinceScope("广东省", ProvinceScope.NON_GUANGDONG))
        assertFalse(OrderJsonParser.matchesProvinceScope("广西壮族自治区", ProvinceScope.NON_GUANGDONG))
        assertTrue(OrderJsonParser.matchesProvinceScope("浙江省", ProvinceScope.NON_GUANGDONG))

        assertTrue(ChinaProvinces.matchesFilter("广东省", AnalyticsRegionFilter.Guangdong))
        assertTrue(ChinaProvinces.matchesFilter("广西壮族自治区", AnalyticsRegionFilter.Guangdong))
        assertTrue(ChinaProvinces.matchesFilter("广西", AnalyticsRegionFilter.Guangdong))
        assertFalse(ChinaProvinces.matchesFilter("湖南省", AnalyticsRegionFilter.Guangdong))

        assertFalse(ChinaProvinces.matchesFilter("广西壮族自治区", AnalyticsRegionFilter.NonGuangdong))
        assertTrue(ChinaProvinces.matchesFilter("湖南省", AnalyticsRegionFilter.NonGuangdong))

        assertEquals("广东和广西", AnalyticsRegionFilter.Guangdong.displayLabel())
        assertEquals("非广东和广西", AnalyticsRegionFilter.NonGuangdong.displayLabel())
        assertEquals("广东", ChinaProvinces.shortName("广东省"))
        assertEquals("广西", ChinaProvinces.shortName("广西壮族自治区"))
    }
}
