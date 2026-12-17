package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.OrderDetail
import com.example.model.OrderDetailUiState
import com.example.model.ProvinceScope
import com.example.ui.components.LightboxGalleryState
import com.example.ui.components.OrderAddressCard
import com.example.ui.components.OrderDetailHeroCard
import com.example.ui.components.OrderFeeReceiptCard
import com.example.ui.components.OrderImageLightbox
import com.example.ui.components.OrderLetterPaperCard
import com.example.ui.components.OrderMediaGallerySection
import com.example.ui.components.OrderMessagesCard
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors

@Composable
fun OrderDetailScreen(
    state: OrderDetailUiState,
    provinceScope: ProvinceScope,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit
) {
    BackHandler(onBack = onBack)

    val extColors = LocalYouxinColors.current
    var activeLightbox by remember { mutableStateOf<LightboxGalleryState?>(null) }

    val previewOrder = when (state) {
        is OrderDetailUiState.Loading -> state.previewOrder
        is OrderDetailUiState.Success -> state.previewOrder
        is OrderDetailUiState.Error -> state.previewOrder
        OrderDetailUiState.Closed -> null
    }
    val detailData = (state as? OrderDetailUiState.Success)?.detail
    val isBusy = state is OrderDetailUiState.Loading || (state as? OrderDetailUiState.Success)?.isRefreshing == true

    val headerSubtitle = remember(detailData, previewOrder) {
        val sender = detailData?.address?.senderName?.takeIf { it.isNotBlank() }
            ?: previewOrder?.senderName?.takeUnless { it == "—" }.orEmpty()
        val typeOrName = detailData?.orderName?.takeIf { it.isNotBlank() }
            ?: previewOrder?.statusName.orEmpty()
        when {
            sender.isNotBlank() && typeOrName.isNotBlank() -> "【$sender】$typeOrName"
            sender.isNotBlank() -> sender
            typeOrName.isNotBlank() -> typeOrName
            else -> ""
        }
    }

    val isGuangdong = provinceScope == ProvinceScope.GUANGDONG
    val headerStart = if (isGuangdong) extColors.headerStart else Color(0xFF102A4C)
    val headerMid = if (isGuangdong) extColors.headerMid else Color(0xFF16436E)
    val headerEnd = if (isGuangdong) extColors.headerEnd else Color(0xFF1F637F)

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier
            .fillMaxSize()
            .testTag("order_detail_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Signature Maritime/Indigo Top App Bar
            Surface(
                shadowElevation = 4.dp,
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(headerStart, headerMid, headerEnd),
                                start = Offset(0f, 0f),
                                end = Offset(1000f, 520f)
                            )
                        )
                        .drawBehind {
                            drawCircle(
                                color = Color.White.copy(alpha = 0.06f),
                                radius = size.height * 0.72f,
                                center = Offset(size.width * 0.92f, size.height * 0.2f)
                            )
                        }
                        .padding(top = statusTop + 4.dp, bottom = 10.dp, start = 4.dp, end = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("order_detail_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                tint = Color.White
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.title_order_detail),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (headerSubtitle.isNotBlank()) {
                                Text(
                                    text = headerSubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.84f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = onRefresh,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("order_detail_refresh_button")
                        ) {
                            if (isBusy) {
                                val spinTransition = rememberInfiniteTransition(label = "detail_refresh_spin")
                                val refreshAngle = spinTransition.animateFloat(
                                    initialValue = 0f,
                                    targetValue = 360f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(durationMillis = 900, easing = LinearEasing),
                                        repeatMode = RepeatMode.Restart
                                    ),
                                    label = "detail_refresh_angle"
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_refresh),
                                    tint = Color.White,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .rotate(refreshAngle.value)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_refresh),
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (isBusy && detailData != null) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isWide = maxWidth >= 720.dp
                val bottomPad = navBottom + 28.dp

                when (state) {
                    is OrderDetailUiState.Loading -> {
                        OrderDetailSkeletonBody(
                            bottomPadding = bottomPad,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 760.dp)
                                .align(Alignment.TopCenter)
                        )
                    }

                    is OrderDetailUiState.Error -> {
                        OrderDetailErrorCard(
                            message = state.message,
                            onRetry = onRefresh,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(horizontal = 20.dp, vertical = 32.dp)
                        )
                    }

                    is OrderDetailUiState.Success -> {
                        if (isWide) {
                            OrderDetailWideLayout(
                                detail = state.detail,
                                bottomPadding = bottomPad,
                                onCopyText = onCopyText,
                                onOpenLightbox = { activeLightbox = it },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 1120.dp)
                                    .align(Alignment.TopCenter)
                            )
                        } else {
                            OrderDetailPhoneLayout(
                                detail = state.detail,
                                bottomPadding = bottomPad,
                                onCopyText = onCopyText,
                                onOpenLightbox = { activeLightbox = it },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 720.dp)
                                    .align(Alignment.TopCenter)
                            )
                        }
                    }

                    OrderDetailUiState.Closed -> Unit
                }
            }
        }
    }

    activeLightbox?.let { gallery ->
        OrderImageLightbox(
            gallery = gallery,
            onDismiss = { activeLightbox = null }
        )
    }
}

@Composable
private fun OrderDetailPhoneLayout(
    detail: OrderDetail,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onCopyText: (label: String, text: String) -> Unit,
    onOpenLightbox: (LightboxGalleryState) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 14.dp,
            bottom = bottomPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
    ) {
        item(key = "hero") {
            OrderDetailHeroCard(
                detail = detail,
                onCopyText = onCopyText
            )
        }

        if (detail.address.hasReceiver || detail.address.hasSender) {
            item(key = "address") {
                OrderAddressCard(
                    address = detail.address,
                    onCopyText = onCopyText
                )
            }
        }

        if (detail.hasMessages) {
            item(key = "messages") {
                OrderMessagesCard(
                    orderRemarks = detail.orderRemarks,
                    envelopeMessage = detail.envelopeMessage
                )
            }
        }

        if (detail.letterContent.hasLetterText || detail.letterContent.backgroundImageUrl.isNotBlank()) {
            item(key = "letter") {
                OrderLetterPaperCard(
                    letter = detail.letterContent,
                    isPenOrder = detail.orderType == "pen",
                    onCopyLetter = { text -> onCopyText("信件正文", text) },
                    onPreviewStationery = { url ->
                        onOpenLightbox(
                            LightboxGalleryState(
                                title = detail.letterContent.templateName.ifBlank { "信纸背景" },
                                imageUrls = listOf(url),
                                initialIndex = 0
                            )
                        )
                    }
                )
            }
        }

        if (detail.mediaGroups.isNotEmpty() || detail.uploadFiles.isNotEmpty()) {
            item(key = "media") {
                OrderMediaGallerySection(
                    mediaGroups = detail.mediaGroups,
                    uploadFiles = detail.uploadFiles,
                    onOpenLightbox = onOpenLightbox,
                    onCopyFileUrl = { name, url -> onCopyText(name, url) }
                )
            }
        }

        if (detail.hasFeeDetails) {
            item(key = "fees") {
                OrderFeeReceiptCard(detail = detail)
            }
        }
    }
}

@Composable
private fun OrderDetailWideLayout(
    detail: OrderDetail,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onCopyText: (label: String, text: String) -> Unit,
    onOpenLightbox: (LightboxGalleryState) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasRightContent = detail.letterContent.hasLetterText ||
        detail.letterContent.backgroundImageUrl.isNotBlank() ||
        detail.mediaGroups.isNotEmpty() ||
        detail.uploadFiles.isNotEmpty()

    if (!hasRightContent) {
        OrderDetailPhoneLayout(
            detail = detail,
            bottomPadding = bottomPadding,
            onCopyText = onCopyText,
            onOpenLightbox = onOpenLightbox,
            modifier = modifier
        )
        return
    }

    Row(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Left Column: Core Info, Addresses, Messages, Fee Breakdown
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OrderDetailHeroCard(detail = detail, onCopyText = onCopyText)
            if (detail.address.hasReceiver || detail.address.hasSender) {
                OrderAddressCard(address = detail.address, onCopyText = onCopyText)
            }
            if (detail.hasMessages) {
                OrderMessagesCard(
                    orderRemarks = detail.orderRemarks,
                    envelopeMessage = detail.envelopeMessage
                )
            }
            if (detail.hasFeeDetails) {
                OrderFeeReceiptCard(detail = detail)
            }
        }

        // Right Column: Letter Content & All Image Galleries
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (detail.letterContent.hasLetterText || detail.letterContent.backgroundImageUrl.isNotBlank()) {
                OrderLetterPaperCard(
                    letter = detail.letterContent,
                    isPenOrder = detail.orderType == "pen",
                    onCopyLetter = { text -> onCopyText("信件正文", text) },
                    onPreviewStationery = { url ->
                        onOpenLightbox(
                            LightboxGalleryState(
                                title = detail.letterContent.templateName.ifBlank { "信纸背景" },
                                imageUrls = listOf(url),
                                initialIndex = 0
                            )
                        )
                    }
                )
            }
            if (detail.mediaGroups.isNotEmpty() || detail.uploadFiles.isNotEmpty()) {
                OrderMediaGallerySection(
                    mediaGroups = detail.mediaGroups,
                    uploadFiles = detail.uploadFiles,
                    onOpenLightbox = onOpenLightbox,
                    onCopyFileUrl = { name, url -> onCopyText(name, url) }
                )
            }
        }
    }
}

@Composable
private fun OrderDetailSkeletonBody(
    bottomPadding: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val pulse = rememberInfiniteTransition(label = "detail_skeleton_pulse")
    val alpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "detail_skeleton_alpha"
    )

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = bottomPadding)
            .alpha(alpha),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        listOf(168.dp, 154.dp, 196.dp, 130.dp).forEach { blockHeight ->
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(blockHeight)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(120.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(extColors.cardBorder)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(extColors.routeSurface)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(extColors.routeSurface)
                    )
                }
            }
        }
    }
}

@Composable
private fun OrderDetailErrorCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = modifier.widthIn(max = 460.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "订单详情加载失败",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("order_detail_retry_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.action_retry))
            }
        }
    }
}
