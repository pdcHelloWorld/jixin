package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.OrderAddressInfo
import com.example.model.OrderDetail
import com.example.model.OrderLetterContent
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.viewmodel.TimeFilterUtils
import java.util.Locale

@Composable
internal fun DetailSectionCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val extColors = LocalYouxinColors.current
    // Exact concentric geometry: R_outer (22dp) - inset (12dp) = R_inner (10dp)
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        shadowElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (trailing != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    trailing()
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
fun OrderDetailHeroCard(
    detail: OrderDetail,
    onCopyText: (label: String, text: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val context = LocalContext.current
    val (statusBg, statusText, statusDot) = when {
        detail.orderStatusCode == "3" || detail.statusName.contains("已发货") || detail.statusName.contains("已完成") ->
            Triple(extColors.shippedBg, extColors.shippedText, extColors.shippedDot)
        detail.statusName.contains("准备") ->
            Triple(extColors.preparingBg, extColors.preparingText, extColors.preparingDot)
        else ->
            Triple(extColors.pendingBg, extColors.pendingText, extColors.pendingDot)
    }

    // Exact concentric geometry: R_outer (22dp) - inset (12dp) = R_inner (10dp)
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        shadowElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("order_detail_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            // Top Row: Status + Order Type Chip | Prominent Total Price
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = statusBg
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(statusDot)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = detail.statusName.ifBlank { "未知状态" },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = statusText
                            )
                        }
                    }

                    if (detail.orderName.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extColors.routeSurface,
                            border = BorderStroke(0.5.dp, extColors.cardBorder)
                        ) {
                            Text(
                                text = detail.orderName,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "¥",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = extColors.priceAccent,
                        modifier = Modifier.padding(bottom = 2.dp, end = 1.dp)
                    )
                    Text(
                        text = String.format(Locale.CHINA, "%.2f", detail.totalPrice),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = extColors.priceAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = extColors.cardBorder, thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(10.dp))

            // Core Metadata Rows
            MetaInfoRow(
                label = stringResource(R.string.label_detail_order_no),
                value = detail.orderNo.ifBlank { "—" },
                isMonospace = true,
                onCopy = if (detail.orderNo.isNotBlank()) {
                    { onCopyText("订单编号", detail.orderNo) }
                } else null
            )

            if (detail.createTime.isNotBlank()) {
                MetaInfoRow(
                    label = stringResource(R.string.label_detail_create_time),
                    value = detail.createTime,
                    isMonospace = true
                )
            }

            if (detail.payTime.isNotBlank()) {
                MetaInfoRow(
                    label = stringResource(R.string.label_detail_pay_time),
                    value = detail.payTime,
                    isMonospace = true
                )
            }

            if (detail.outDeliveryNo.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.label_detail_tracking_no),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            SelectionContainer {
                                Text(
                                    text = detail.groupedDeliveryNo.ifBlank { detail.outDeliveryNo },
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = MonoCodeFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.4.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (detail.groupedDeliveryNo.isNotBlank() && detail.groupedDeliveryNo != detail.outDeliveryNo) {
                                Text(
                                    text = detail.outDeliveryNo,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoCodeFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { onCopyText("物流单号", detail.outDeliveryNo) },
                            modifier = Modifier.testTag("detail_copy_tracking_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.ContentCopy,
                                contentDescription = stringResource(R.string.action_copy_logistics),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Ordering User Info Strip
            if (detail.user.hasAnyInfo) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extColors.routeSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (detail.user.avatarUrl.isNotBlank()) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(detail.user.avatarUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = detail.user.nickname.ifBlank { "用户头像" },
                                contentScale = ContentScale.Crop,
                                error = {
                                    Icon(
                                        imageVector = Icons.Rounded.AccountCircle,
                                        contentDescription = null,
                                        tint = extColors.mutedText,
                                        modifier = Modifier.size(36.dp)
                                    )
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(extColors.cardBorder)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = extColors.mutedText,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "下单用户",
                                style = MaterialTheme.typography.labelSmall,
                                color = extColors.mutedText
                            )
                            Text(
                                text = detail.user.nickname.ifBlank { "微信用户" },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (detail.user.userMoney.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(0.5.dp, extColors.cardBorder)
                            ) {
                                Text(
                                    text = "${stringResource(R.string.label_detail_user_balance)} ¥${detail.user.userMoney}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaInfoRow(
    label: String,
    value: String,
    isMonospace: Boolean = false,
    onCopy: (() -> Unit)? = null
) {
    val extColors = LocalYouxinColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = extColors.mutedText,
            modifier = Modifier.width(70.dp)
        )
        SelectionContainer(modifier = Modifier.weight(1f)) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = if (isMonospace) MonoCodeFontFamily else MaterialTheme.typography.bodySmall.fontFamily,
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onCopy != null) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onCopy),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.ContentCopy,
                    contentDescription = stringResource(R.string.action_copy),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
fun OrderAddressCard(
    address: OrderAddressInfo,
    onCopyText: (label: String, text: String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!address.hasReceiver && !address.hasSender) return
    val extColors = LocalYouxinColors.current

    DetailSectionCard(
        title = stringResource(R.string.label_detail_section_address),
        icon = AppIcons.LocalShipping,
        modifier = modifier.testTag("order_detail_address_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (address.hasReceiver) {
                AddressPartyRow(
                    badgeText = stringResource(R.string.label_receiver_short),
                    roleLabel = stringResource(R.string.label_detail_receiver),
                    badgeBg = extColors.receiverBadgeBg,
                    badgeFg = extColors.receiverBadgeText,
                    name = address.receiverName,
                    phone = address.receiverPhone,
                    detailAddress = address.receiverDetail,
                    showConnectorBelow = address.hasSender,
                    onCopy = {
                        val combined = listOf(address.receiverName, address.receiverPhone, address.receiverDetail)
                            .filter { it.isNotBlank() }
                            .joinToString("\n")
                        if (combined.isNotBlank()) onCopyText("收件人信息", combined)
                    }
                )
            }
            if (address.hasSender) {
                AddressPartyRow(
                    badgeText = stringResource(R.string.label_sender_short),
                    roleLabel = stringResource(R.string.label_detail_sender),
                    badgeBg = extColors.senderBadgeBg,
                    badgeFg = extColors.senderBadgeText,
                    name = address.senderName,
                    phone = address.senderPhone,
                    detailAddress = address.senderDetail,
                    showConnectorBelow = false,
                    onCopy = {
                        val combined = listOf(address.senderName, address.senderPhone, address.senderDetail)
                            .filter { it.isNotBlank() }
                            .joinToString("\n")
                        if (combined.isNotBlank()) onCopyText("寄件人信息", combined)
                    }
                )
            }
        }
    }
}

@Composable
private fun AddressPartyRow(
    badgeText: String,
    roleLabel: String,
    badgeBg: Color,
    badgeFg: Color,
    name: String,
    phone: String,
    detailAddress: String,
    showConnectorBelow: Boolean,
    onCopy: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        // Left vertical postal timeline badge + connector
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(30.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = badgeFg
                )
            }
            if (showConnectorBelow) {
                Box(
                    modifier = Modifier
                        .padding(vertical = 4.dp)
                        .width(1.5.dp)
                        .weight(1f)
                        .fillMaxHeight()
                        .background(extColors.cardBorder)
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (showConnectorBelow) 16.dp else 2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = name.ifBlank { "—" },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (phone.isNotBlank()) {
                            SelectionContainer {
                                Text(
                                    text = phone,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = MonoCodeFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    if (detailAddress.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        SelectionContainer {
                            Text(
                                text = detailAddress,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${roleLabel}地址未填写",
                            style = MaterialTheme.typography.bodySmall,
                            color = extColors.mutedText
                        )
                    }
                }

                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.testTag("copy_address_$badgeText")
                ) {
                    Icon(
                        imageVector = AppIcons.ContentCopy,
                        contentDescription = "复制${roleLabel}信息",
                        tint = extColors.mutedText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun OrderMessagesCard(
    orderRemarks: String,
    envelopeMessage: String,
    modifier: Modifier = Modifier
) {
    if (orderRemarks.isBlank() && envelopeMessage.isBlank()) return
    val extColors = LocalYouxinColors.current

    DetailSectionCard(
        title = stringResource(R.string.label_detail_section_messages),
        icon = AppIcons.ChatBubbleOutline,
        modifier = modifier.testTag("order_detail_messages_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (orderRemarks.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extColors.routeSurface,
                    border = BorderStroke(0.5.dp, extColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(R.string.label_detail_order_remarks),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        SelectionContainer {
                            Text(
                                text = orderRemarks,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (envelopeMessage.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extColors.pendingBg.copy(alpha = 0.55f),
                    border = BorderStroke(0.5.dp, extColors.pendingDot.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(R.string.label_detail_envelope_message),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = extColors.pendingText
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        SelectionContainer {
                            Text(
                                text = envelopeMessage,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = stringResource(R.string.label_detail_envelope_tip),
                            style = MaterialTheme.typography.labelSmall,
                            color = extColors.mutedText
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OrderLetterPaperCard(
    letter: OrderLetterContent,
    isPenOrder: Boolean,
    onCopyLetter: (String) -> Unit,
    onPreviewStationery: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!letter.hasLetterText && letter.backgroundImageUrl.isBlank()) return
    val extColors = LocalYouxinColors.current
    var expanded by remember(letter.body) { mutableStateOf(false) }
    val isLongLetter = letter.body.length > 360 || letter.body.count { it == '\n' } > 11

    val fullCopyText = remember(letter) {
        buildString {
            if (letter.salutation.isNotBlank()) append(letter.salutation).append("\n")
            if (letter.body.isNotBlank()) append(letter.body).append("\n")
            if (letter.signature.isNotBlank()) append(letter.signature).append("\n")
            if (letter.dateText.isNotBlank()) append(letter.dateText)
        }.trim()
    }

    DetailSectionCard(
        title = if (isPenOrder) "钢笔代写信件" else stringResource(R.string.label_detail_section_letter),
        icon = AppIcons.Description,
        modifier = modifier.testTag("order_detail_letter_card"),
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (letter.backgroundImageUrl.isNotBlank()) {
                    CompactActionChip(
                        label = stringResource(R.string.action_preview_stationery),
                        onClick = { onPreviewStationery(letter.backgroundImageUrl) },
                        testTag = "preview_stationery_button"
                    )
                }
                if (fullCopyText.isNotBlank()) {
                    CompactActionChip(
                        label = stringResource(R.string.action_copy_letter),
                        onClick = { onCopyLetter(fullCopyText) },
                        testTag = "copy_letter_button"
                    )
                }
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (letter.templateName.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = extColors.routeSurface,
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    Text(
                        text = "信纸模板：${letter.templateName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            if (letter.hasLetterText) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extColors.routeSurface.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, extColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SelectionContainer {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 15.dp, vertical = 14.dp)
                        ) {
                            if (letter.salutation.isNotBlank()) {
                                Text(
                                    text = letter.salutation,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            if (letter.body.isNotBlank()) {
                                Text(
                                    text = letter.body,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        lineHeight = 23.sp,
                                        letterSpacing = 0.2.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = if (!isLongLetter || expanded) Int.MAX_VALUE else 12,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (letter.signature.isNotBlank() || letter.dateText.isNotBlank()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (letter.signature.isNotBlank()) {
                                        Text(
                                            text = letter.signature,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.End
                                        )
                                    }
                                    if (letter.dateText.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = letter.dateText,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = MonoCodeFontFamily
                                            ),
                                            color = extColors.mutedText,
                                            textAlign = TextAlign.End
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isLongLetter) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { expanded = !expanded }
                            .padding(top = 6.dp)
                            .testTag("toggle_letter_expand_button"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (expanded) {
                                stringResource(R.string.action_collapse_letter)
                            } else {
                                stringResource(R.string.action_expand_letter)
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactActionChip(
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
fun OrderFeeReceiptCard(
    detail: OrderDetail,
    modifier: Modifier = Modifier
) {
    if (!detail.hasFeeDetails) return
    val extColors = LocalYouxinColors.current

    DetailSectionCard(
        title = stringResource(R.string.label_detail_section_fees),
        icon = AppIcons.ReceiptLong,
        modifier = modifier.testTag("order_detail_fee_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            detail.feeItems.forEach { fee ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = fee.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (fee.subtitle.isNotBlank()) {
                            Text(
                                text = fee.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = extColors.mutedText
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    val amountPrefix = if (fee.isDiscount && fee.amount > 0.0) "-¥" else "¥"
                    val formattedAmount = String.format(Locale.CHINA, "%.2f", kotlin.math.abs(fee.amount))
                    Text(
                        text = "$amountPrefix$formattedAmount",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (fee.isDiscount) extColors.shippedText else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (detail.goodsFeeItems.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extColors.routeSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "商品费用",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        detail.goodsFeeItems.forEach { goods ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = goods.title,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "¥${String.format(Locale.CHINA, "%.2f", goods.unitPrice)} × ${goods.quantity}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = extColors.mutedText
                                    )
                                }
                                Text(
                                    text = TimeFilterUtils.formatMoney(goods.subtotal),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                color = extColors.cardBorder,
                thickness = 0.8.dp,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.label_detail_total_fee),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "¥",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = extColors.priceAccent,
                        modifier = Modifier.padding(bottom = 2.dp, end = 1.dp)
                    )
                    Text(
                        text = String.format(Locale.CHINA, "%.2f", detail.totalPrice),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = extColors.priceAccent
                    )
                }
            }
        }
    }
}
