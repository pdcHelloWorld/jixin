package com.example.viewmodel

import com.example.model.OrderItem

fun orderSelectionKey(order: OrderItem): String {
    return if (order.id.isNotBlank()) {
        order.id
    } else {
        "${order.orderNo}_${order.createTimeText}_${order.senderName}"
    }
}

enum class RangePillDirection {
    /** Floating near top-left: selects from top clear order DOWN to anchor below. */
    DOWN_TO_HERE,

    /** Floating near bottom-left: selects from anchor above DOWN to bottom clear order. */
    UP_TO_HERE
}

data class RangeSelectPillState(
    val direction: RangePillDirection,
    val targetKey: String
)

/**
 * Checkbox circle vertical bounds of a visible order card in viewport-local pixels.
 */
data class VisibleOrderCheckboxBound(
    val key: String,
    val index: Int,
    val checkboxTopPx: Float,
    val checkboxBottomPx: Float
)

/**
 * Pure helper computing inclusive range keys between [anchorKey] and [targetKey]
 * within [orderedKeys]. Returns empty set when either key is absent.
 */
fun computeOrderSelectionRange(
    orderedKeys: List<String>,
    anchorKey: String?,
    targetKey: String
): Set<String> {
    if (orderedKeys.isEmpty() || anchorKey.isNullOrBlank()) return emptySet()
    val anchorIndex = orderedKeys.indexOf(anchorKey)
    val targetIndex = orderedKeys.indexOf(targetKey)
    if (anchorIndex < 0 || targetIndex < 0) return emptySet()
    val start = minOf(anchorIndex, targetIndex)
    val end = maxOf(anchorIndex, targetIndex)
    return orderedKeys.subList(start, end + 1).toSet()
}

/**
 * Resolves the WeChat-style floating "选择到这里" pill strictly using each visible
 * order card's checkbox circle bounds relative to the pill's visual edge:
 *
 * - For [RangePillDirection.UP_TO_HERE] (bottom-left pill): only orders whose checkbox
 *   circle sits **completely above** [upPillTopPx] (and not scrolled off the top edge)
 *   are eligible; picks the lowest eligible order above the arrow.
 * - For [RangePillDirection.DOWN_TO_HERE] (top-left pill): only orders whose checkbox
 *   circle sits **completely below** [downPillBottomPx] (and above [bottomBarTopPx])
 *   are eligible; picks the highest eligible order below the arrow.
 *
 * Any order whose checkbox circle is covered or overlapped by the arrow pill or the
 * bottom action bar is excluded.
 */
fun resolveRangeSelectPillForBounds(
    orderedKeys: List<String>,
    selectedKeys: Set<String>,
    anchorKey: String?,
    visibleBounds: List<VisibleOrderCheckboxBound>,
    downPillBottomPx: Float,
    upPillTopPx: Float,
    bottomBarTopPx: Float
): RangeSelectPillState? {
    if (orderedKeys.isEmpty() || visibleBounds.isEmpty() || anchorKey.isNullOrBlank()) return null
    val anchorIdx = orderedKeys.indexOf(anchorKey)
    if (anchorIdx < 0) return null

    val rawFirstIdx = visibleBounds.minOf { it.index }
    val rawLastIdx = visibleBounds.maxOf { it.index }

    val eligibleAboveUpPill = visibleBounds
        .filter { it.index > anchorIdx && it.checkboxTopPx >= 0f && it.checkboxBottomPx <= upPillTopPx }
        .maxByOrNull { it.index }

    val eligibleBelowDownPill = visibleBounds
        .filter {
            it.index < anchorIdx &&
                it.checkboxTopPx >= downPillBottomPx &&
                it.checkboxBottomPx <= bottomBarTopPx
        }
        .minByOrNull { it.index }

    val upUnselectedCount = if (eligibleAboveUpPill != null) {
        ((anchorIdx + 1)..eligibleAboveUpPill.index).count { orderedKeys[it] !in selectedKeys }
    } else {
        0
    }
    val downUnselectedCount = if (eligibleBelowDownPill != null) {
        (eligibleBelowDownPill.index until anchorIdx).count { orderedKeys[it] !in selectedKeys }
    } else {
        0
    }

    val anchorAboveViewport = anchorIdx < rawFirstIdx
    val anchorBelowViewport = anchorIdx > rawLastIdx

    // Keep pill responsive when user scrolls past anchor or when unselected orders remain before the pill
    val canShowUp = eligibleAboveUpPill != null && upUnselectedCount > 0 &&
        (anchorAboveViewport || (rawLastIdx - anchorIdx) >= 2 || (eligibleAboveUpPill.index - anchorIdx) >= 2)
    val canShowDown = eligibleBelowDownPill != null && downUnselectedCount > 0 &&
        (anchorBelowViewport || (anchorIdx - rawFirstIdx) >= 2 || (anchorIdx - eligibleBelowDownPill.index) >= 2)

    return when {
        canShowDown && anchorBelowViewport -> RangeSelectPillState(
            direction = RangePillDirection.DOWN_TO_HERE,
            targetKey = eligibleBelowDownPill!!.key
        )
        canShowUp && anchorAboveViewport -> RangeSelectPillState(
            direction = RangePillDirection.UP_TO_HERE,
            targetKey = eligibleAboveUpPill!!.key
        )
        canShowDown && canShowUp -> if (downUnselectedCount > upUnselectedCount) {
            RangeSelectPillState(
                direction = RangePillDirection.DOWN_TO_HERE,
                targetKey = eligibleBelowDownPill!!.key
            )
        } else {
            RangeSelectPillState(
                direction = RangePillDirection.UP_TO_HERE,
                targetKey = eligibleAboveUpPill!!.key
            )
        }
        canShowDown -> RangeSelectPillState(
            direction = RangePillDirection.DOWN_TO_HERE,
            targetKey = eligibleBelowDownPill!!.key
        )
        canShowUp -> RangeSelectPillState(
            direction = RangePillDirection.UP_TO_HERE,
            targetKey = eligibleAboveUpPill!!.key
        )
        else -> null
    }
}
