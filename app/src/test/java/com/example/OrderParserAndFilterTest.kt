package com.example

import com.example.data.OrderJsonParser
import com.example.model.TimeFilterState
import com.example.model.TimePreset
import com.example.viewmodel.TimeFilterUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
}
