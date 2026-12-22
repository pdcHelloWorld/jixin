package com.example.data

import com.example.model.TrackingResult
import com.example.model.TrackingTraceNode
import org.json.JSONArray
import org.json.JSONObject

object ChinaPostTraceParser {

    private val TIME_PATTERN = Regex("""\d{4}[-/.年]\d{1,2}[-/.月]\d{1,2}(?:日)?(?:\s+\d{1,2}:\d{2}(?::\d{2})?)?""")
    private val SHORT_TIME_PATTERN = Regex("""\d{2}-\d{2}\s+\d{2}:\d{2}(?::\d{2})?""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private val TIME_KEYS = listOf(
        "opTime", "optime", "op_time",
        "acceptTime", "accept_time",
        "traceTime", "trace_time",
        "occurTime", "occur_time",
        "createTime", "create_time",
        "scanTime", "scan_time",
        "dateTime", "datetime", "time", "date", "opDate", "acceptDate"
    )

    private val DESC_KEYS = listOf(
        "opDesc", "op_desc", "traceDesc", "trace_desc",
        "remark", "desc", "description", "context",
        "content", "detail", "info", "opInfo", "op_info",
        "statusDesc", "status_desc", "traceInfo", "opName", "op_name",
        "action", "message", "note"
    )

    private val LOCATION_KEYS = listOf(
        "opOrgCity", "opOrgName", "opOrgProvName",
        "acceptAddress", "accept_address",
        "city", "cityName", "orgName", "location", "address", "station"
    )

    private val STATUS_KEYS = listOf(
        "opCode", "opName", "statusName", "status_name",
        "mailStatus", "stateDesc", "traceStatus", "status"
    )

    /**
     * Parses raw JSON payloads intercepted from China Post XHR/fetch responses.
     * Returns null if the payload is unrelated (e.g., config, dictionary, or login metadata).
     */
    fun parseFromInterceptedJson(trackingNumber: String, rawJson: String): TrackingResult? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || (!trimmed.startsWith("{") && !trimmed.startsWith("["))) return null

        val root: Any = runCatching {
            if (trimmed.startsWith("{")) JSONObject(trimmed) else JSONArray(trimmed)
        }.getOrNull() ?: return null

        val candidateArrays = mutableListOf<List<TrackingTraceNode>>()
        collectTraceLists(root, depth = 0, out = candidateArrays)

        val bestList = candidateArrays.maxByOrNull { it.size } ?: return null
        if (bestList.isEmpty()) return null

        val cleaned = deduplicateAndNormalize(bestList)
        if (cleaned.isEmpty()) return null

        return TrackingResult(
            trackingNumber = trackingNumber,
            statusLabel = inferStatusLabel(cleaned),
            traces = cleaned
        )
    }

    /**
     * Parses structured DOM-scraped trace payload from the JS bridge:
     * JSON array of { "time": "...", "desc": "...", "location": "...", "status": "..." }
     */
    fun parseFromDomPayload(trackingNumber: String, domJson: String): TrackingResult? {
        val trimmed = domJson.trim()
        if (!trimmed.startsWith("[")) return null
        val arr = runCatching { JSONArray(trimmed) }.getOrNull() ?: return null
        val nodes = mutableListOf<TrackingTraceNode>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val time = obj.optString("time", "").trim()
            val desc = obj.optString("desc", "").trim()
            val loc = obj.optString("location", "").trim()
            val tag = obj.optString("status", "").trim()
            if (desc.length >= 4 && (time.isNotBlank() || desc.contains("邮件") || desc.contains("揽收") || desc.contains("派") || desc.contains("签收") || desc.contains("到达") || desc.contains("离开"))) {
                nodes.add(
                    TrackingTraceNode(
                        time = time,
                        description = desc,
                        location = loc,
                        statusTag = tag
                    )
                )
            }
        }
        val cleaned = deduplicateAndNormalize(nodes)
        if (cleaned.isEmpty()) return null
        return TrackingResult(
            trackingNumber = trackingNumber,
            statusLabel = inferStatusLabel(cleaned),
            traces = cleaned
        )
    }

    enum class JsonNoticeKind {
        NO_TRACE,
        ABNORMAL
    }

    data class ExplicitJsonNotice(
        val kind: JsonNoticeKind,
        val message: String
    )

    private val ANOMALY_RULES: List<Pair<Regex, String>> = listOf(
        Regex("退回|原路退回|退件|退寄") to "物流异常：邮件已退回/退件",
        Regex("拒收|拒绝签收") to "物流异常：收件人拒收",
        Regex("未妥投|无法投递|投递失败|派送失败") to "物流异常：投递失败/未妥投",
        Regex("疑难|滞留|扣留|截留") to "物流异常：疑难件/滞留中",
        Regex("地址不详|联系不上|电话无人接听|无法联系") to "物流异常：地址不详或无法联系",
        Regex("破损|遗失|丢失|短少") to "物流异常：邮件破损或遗失",
        Regex("异常") to "物流异常：邮政标注异常状态"
    )

    /**
     * Checks if the latest trace node indicates a postal delivery anomaly.
     */
    fun detectPostalAnomalyReason(result: TrackingResult): String? {
        val latest = result.traces.firstOrNull() ?: return null
        val combined = "${latest.statusTag} ${latest.description}"
        // Ignore benign phrases like "无异常" or "正常"
        val sanitized = combined.replace("无异常", "")
        for ((regex, label) in ANOMALY_RULES) {
            if (regex.containsMatchIn(sanitized)) {
                return label
            }
        }
        return null
    }

    /**
     * Inspects an intercepted JSON payload to distinguish between an explicit "no trace yet"
     * response and a real failure (phone-tail mismatch or graphics CAPTCHA).
     */
    fun extractNoticeFromJson(
        rawJson: String,
        phoneTail: String = com.example.model.TrackingSettings.DEFAULT_CHINA_POST_PHONE_TAIL
    ): ExplicitJsonNotice? {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) return null
        val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
        val msg = listOf("msg", "message", "errorMsg", "errMsg", "retMsg", "desc")
            .map { root.optString(it, "").trim() }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

        val isFailureTailMsg = (msg.contains("尾号") || msg.contains("手机号") || msg.contains("后四位") || msg.contains("后4位")) &&
            (msg.contains("错") || msg.contains("不正确") || msg.contains("不匹配") || msg.contains("不一致") || msg.contains("失败") || msg.contains("有误"))

        if (isFailureTailMsg) {
            return ExplicitJsonNotice(
                kind = JsonNoticeKind.ABNORMAL,
                message = "寄件人/收件人手机尾号 $phoneTail 校验未通过：$msg"
            )
        }
        if (msg.contains("图形验证") || msg.contains("滑块") || msg.contains("拼图") || msg.contains("人机验证")) {
            return ExplicitJsonNotice(
                kind = JsonNoticeKind.ABNORMAL,
                message = "中国邮政要求进行图形/滑块验证，请点击「跳转查询界面」手动完成验证。"
            )
        }
        if (msg.contains("暂无物流") || msg.contains("无物流信息") || msg.contains("未查到物流") ||
            msg.contains("未查询到") || msg.contains("暂无轨迹") || msg.contains("无轨迹")
        ) {
            return ExplicitJsonNotice(
                kind = JsonNoticeKind.NO_TRACE,
                message = "暂未查询到该单号的物流轨迹（可能刚发货尚未上网）"
            )
        }
        return null
    }

    /**
     * Checks if an intercepted JSON payload explicitly reports an error such as phone-tail mismatch
     * or empty tracking history.
     */
    fun extractExplicitErrorFromJson(rawJson: String): String? {
        return extractNoticeFromJson(rawJson)?.message
    }

    private fun collectTraceLists(
        node: Any?,
        depth: Int,
        out: MutableList<List<TrackingTraceNode>>
    ) {
        if (node == null || depth > 8) return
        when (node) {
            is JSONArray -> {
                val parsed = tryParseTraceArray(node)
                if (parsed.isNotEmpty()) {
                    out.add(parsed)
                }
                for (i in 0 until node.length()) {
                    collectTraceLists(node.opt(i), depth + 1, out)
                }
            }
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = node.opt(key)
                    if (child is String && (child.trim().startsWith("{") || child.trim().startsWith("["))) {
                        val nested = runCatching {
                            if (child.trim().startsWith("{")) JSONObject(child) else JSONArray(child)
                        }.getOrNull()
                        if (nested != null) {
                            collectTraceLists(nested, depth + 1, out)
                        }
                    } else {
                        collectTraceLists(child, depth + 1, out)
                    }
                }
            }
        }
    }

    private fun tryParseTraceArray(array: JSONArray): List<TrackingTraceNode> {
        if (array.length() == 0) return emptyList()
        val parsed = mutableListOf<TrackingTraceNode>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val time = firstNonBlankField(item, TIME_KEYS)
            var desc = firstNonBlankField(item, DESC_KEYS)
            val location = firstNonBlankField(item, LOCATION_KEYS)
            val statusTag = firstNonBlankField(item, STATUS_KEYS)

            if (desc.isBlank() && location.isNotBlank() && statusTag.isNotBlank()) {
                desc = "【$location】$statusTag"
            }

            // Must look like a genuine logistics trace entry: valid timestamp AND meaningful description
            val looksLikeTime = time.isNotBlank() &&
                (TIME_PATTERN.containsMatchIn(time) || SHORT_TIME_PATTERN.containsMatchIn(time))
            val looksLikeDesc = desc.length >= 4 && desc != time

            if (looksLikeTime && looksLikeDesc) {
                val fullDesc = if (location.isNotBlank() && !desc.contains(location) && location.length <= 24) {
                    "【$location】$desc"
                } else {
                    desc
                }
                parsed.add(
                    TrackingTraceNode(
                        time = time,
                        description = fullDesc,
                        location = location,
                        statusTag = statusTag
                    )
                )
            }
        }
        return parsed
    }

    private fun firstNonBlankField(obj: JSONObject, keys: List<String>): String {
        for (key in keys) {
            val raw = obj.opt(key)
            if (raw != null && raw !== JSONObject.NULL) {
                val str = raw.toString().trim()
                if (str.isNotBlank() && str != "null") return str
            }
        }
        return ""
    }

    private fun deduplicateAndNormalize(nodes: List<TrackingTraceNode>): List<TrackingTraceNode> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<TrackingTraceNode>()
        for (node in nodes) {
            val cleanTime = node.time.replace("T", " ").trim()
            val cleanDesc = WHITESPACE_REGEX.replace(node.description, " ").trim()
            if (cleanDesc.isBlank()) continue
            val key = "${cleanTime}|${cleanDesc}"
            if (seen.add(key)) {
                result.add(node.copy(time = cleanTime, description = cleanDesc))
            }
        }
        // Sort newest-first if timestamps are comparable ISO-like strings; preserve order otherwise
        val allHaveComparableTimes = result.size >= 2 && result.all { TIME_PATTERN.containsMatchIn(it.time) }
        return if (allHaveComparableTimes) {
            val firstTime = result.first().time
            val lastTime = result.last().time
            if (firstTime < lastTime) result.reversed() else result
        } else {
            result
        }
    }

    private fun inferStatusLabel(traces: List<TrackingTraceNode>): String {
        val latest = traces.firstOrNull() ?: return "物流查询"
        val combined = "${latest.statusTag} ${latest.description}"
        return when {
            combined.contains("签收") || combined.contains("妥投") || combined.contains("代收") -> "已签收"
            combined.contains("派送") || combined.contains("派投") || combined.contains("投递") || combined.contains("正在投") -> "派送中"
            combined.contains("到达") || combined.contains("抵达") -> "已到达"
            combined.contains("发往") || combined.contains("离开") || combined.contains("封发") || combined.contains("运输") -> "运输中"
            combined.contains("揽收") || combined.contains("收寄") -> "已揽收"
            else -> "运输更新"
        }
    }
}
