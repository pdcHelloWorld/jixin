package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.MarkdownBlock
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily

private val INLINE_TOKEN_REGEX = Regex(
    """\*\*(.+?)\*\*|`([^`]+)`|\[([^\]]+)]\((https?://[^)\s]+)\)|(?<!\*)\*([^*\n]+)\*(?!\*)"""
)

/**
 * Renders parsed [MarkdownBlock] items natively in Jetpack Compose with clean,
 * minimalist hierarchy aligned to the app's Material 3 light/dark palette.
 */
@Composable
fun MarkdownBlocksView(
    blocks: List<MarkdownBlock>,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val codeBg = primaryColor.copy(alpha = 0.09f)
    val codeTextColor = primaryColor
    val quoteBarColor = primaryColor.copy(alpha = 0.55f)
    val quoteSurface = extColors.routeSurface

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val annotated = remember(block.text, primaryColor, onSurface, codeBg) {
                        buildInlineMarkdownAnnotatedString(
                            raw = block.text,
                            boldColor = onSurface,
                            codeBackground = codeBg,
                            codeColor = codeTextColor,
                            linkColor = primaryColor
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(13.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(primaryColor.copy(alpha = 0.72f))
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = when (block.level) {
                                    3 -> 14.5.sp
                                    else -> 13.5.sp
                                },
                                lineHeight = 20.sp
                            ),
                            color = onSurface
                        )
                    }
                }

                is MarkdownBlock.BulletItem -> {
                    val annotated = remember(block.text, primaryColor, onSurface, codeBg) {
                        buildInlineMarkdownAnnotatedString(
                            raw = block.text,
                            boldColor = onSurface,
                            codeBackground = codeBg,
                            codeColor = codeTextColor,
                            linkColor = primaryColor
                        )
                    }
                    val startPadding = when (block.indentLevel) {
                        0 -> 0.dp
                        1 -> 15.dp
                        else -> 28.dp
                    }
                    val textStyle = if (block.indentLevel == 0) {
                        MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 20.5.sp
                        )
                    } else {
                        MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.8.sp,
                            lineHeight = 19.5.sp
                        )
                    }
                    val textColor = if (block.indentLevel == 0) {
                        onSurface.copy(alpha = 0.90f)
                    } else {
                        onSurfaceVariant
                    }

                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = startPadding)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .width(10.dp)
                        ) {
                            when (block.indentLevel) {
                                0 -> Box(
                                    modifier = Modifier
                                        .size(4.5.dp)
                                        .clip(CircleShape)
                                        .background(primaryColor.copy(alpha = 0.85f))
                                )
                                1 -> Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(onSurfaceVariant.copy(alpha = 0.50f))
                                )
                                else -> Box(
                                    modifier = Modifier
                                        .width(5.dp)
                                        .height(1.5.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(onSurfaceVariant.copy(alpha = 0.45f))
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = annotated,
                            style = textStyle,
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.Paragraph -> {
                    val annotated = remember(block.text, primaryColor, onSurface, codeBg) {
                        buildInlineMarkdownAnnotatedString(
                            raw = block.text,
                            boldColor = onSurface,
                            codeBackground = codeBg,
                            codeColor = codeTextColor,
                            linkColor = primaryColor
                        )
                    }
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 20.5.sp
                        ),
                        color = onSurface.copy(alpha = 0.88f),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is MarkdownBlock.BlockQuote -> {
                    val annotated = remember(block.text, primaryColor, onSurface, codeBg) {
                        buildInlineMarkdownAnnotatedString(
                            raw = block.text,
                            boldColor = onSurface,
                            codeBackground = codeBg,
                            codeColor = codeTextColor,
                            linkColor = primaryColor
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(quoteSurface)
                            .padding(vertical = 8.dp, horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(18.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(quoteBarColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.6.sp,
                                lineHeight = 19.sp
                            ),
                            color = onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = quoteSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = block.code,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = MonoCodeFontFamily,
                                fontSize = 11.8.sp,
                                lineHeight = 17.5.sp
                            ),
                            color = onSurface.copy(alpha = 0.88f),
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

internal fun buildInlineMarkdownAnnotatedString(
    raw: String,
    boldColor: Color,
    codeBackground: Color,
    codeColor: Color,
    linkColor: Color
): AnnotatedString {
    return buildAnnotatedString {
        var cursor = 0
        for (match in INLINE_TOKEN_REGEX.findAll(raw)) {
            if (match.range.first > cursor) {
                append(raw.substring(cursor, match.range.first))
            }
            val boldContent = match.groups[1]?.value
            val codeContent = match.groups[2]?.value
            val linkLabel = match.groups[3]?.value
            val linkUrl = match.groups[4]?.value
            val italicContent = match.groups[5]?.value

            when {
                boldContent != null -> {
                    val start = length
                    append(boldContent)
                    addStyle(
                        style = SpanStyle(
                            fontWeight = FontWeight.SemiBold,
                            color = boldColor
                        ),
                        start = start,
                        end = length
                    )
                }

                codeContent != null -> {
                    val start = length
                    append(" $codeContent ")
                    addStyle(
                        style = SpanStyle(
                            fontFamily = MonoCodeFontFamily,
                            fontSize = 11.5.sp,
                            background = codeBackground,
                            color = codeColor
                        ),
                        start = start,
                        end = length
                    )
                }

                linkLabel != null && linkUrl != null -> {
                    val start = length
                    append(linkLabel)
                    addLink(
                        url = LinkAnnotation.Url(
                            url = linkUrl,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                        ),
                        start = start,
                        end = length
                    )
                }

                italicContent != null -> {
                    val start = length
                    append(italicContent)
                    addStyle(
                        style = SpanStyle(fontStyle = FontStyle.Italic),
                        start = start,
                        end = length
                    )
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < raw.length) {
            append(raw.substring(cursor))
        }
    }
}
