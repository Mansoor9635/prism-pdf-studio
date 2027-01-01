package com.prismpdf.studio.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.data.EditOpKind
import com.prismpdf.studio.data.PdfEditOp
import com.prismpdf.studio.data.PointNorm
import com.prismpdf.studio.pdf.DetectedTextBlock
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

fun resolveComposeFontFamily(family: String): FontFamily = when (family.lowercase()) {
    "serif" -> FontFamily.Serif
    "mono" -> FontFamily.Monospace
    else -> FontFamily.SansSerif
}

/**
 * State for the live on-page Sejda-style inline text editor positioned directly over the PDF page.
 */
data class InlineTextEditorState(
    val pageIndex: Int,
    val existingOpId: String? = null,
    val isReplace: Boolean,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val baselineNorm: Float,
    val pageWidthPt: Float,
    val originalText: String,
    val text: String,
    val fontSizePt: Float,
    val fontFamily: String,
    val fontDisplayName: String,
    val bold: Boolean,
    val italic: Boolean,
    val colorHex: Long,
    val bgColorHex: Long
)

/**
 * Renders live non-destructive EditJournal overlays AND Sejda-style dashed selectable outlines
 * for existing PDF text blocks when `showTextBlockOutlines` is enabled.
 *
 * Uses exact PDF-point-to-pixel conversion (`px / (density * fontScale)`) so text overlays
 * ALWAYS match the underlying PDF text scale at every DPI and zoom level.
 */
@Composable
fun PageEditOverlayCanvas(
    ops: List<PdfEditOp>,
    detectedBlocks: List<DetectedTextBlock>,
    showTextBlockOutlines: Boolean,
    editingOpId: String?,
    editingReplaceBox: DetectedTextBlock?,
    activeInkPoints: List<PointNorm>,
    activeInkColor: Long,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val dashEffect = remember(density.density) {
        val dash = with(density) { 4.dp.toPx() }
        val gap = with(density) { 3.dp.toPx() }
        PathEffect.dashPathEffect(floatArrayOf(dash, gap), 0f)
    }
    val activeAccent = PrismTheme.colors.accent

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas
        val blockStrokePx = 1.dp.toPx()
        val editStrokePx = 1.2.dp.toPx()

        fun pdfPtToSp(pt: Float, pageWidthPt: Float): androidx.compose.ui.unit.TextUnit {
            val px = pt * (w / pageWidthPt.coerceAtLeast(100f))
            // Divide by density * fontScale so Android accessibility scaling doesn't distort PDF geometry
            return (px / (density.density * density.fontScale).coerceAtLeast(0.5f)).coerceIn(4f, 160f).sp
        }

        // 1. Density-scaled Sejda-style clickable outlines around every detected text span
        if (showTextBlockOutlines) {
            detectedBlocks.forEach { block ->
                val isCurrentlyEditing = editingReplaceBox?.id == block.id
                if (isCurrentlyEditing) return@forEach
                val bx = block.left * w
                val by = block.top * h
                val bw = ((block.right - block.left) * w).coerceAtLeast(8f)
                val bh = ((block.bottom - block.top) * h).coerceAtLeast(8f)
                drawRoundRect(
                    color = activeAccent.copy(alpha = 0.08f),
                    topLeft = Offset(bx - 2f, by - 1f),
                    size = Size(bw + 4f, bh + 2f),
                    cornerRadius = CornerRadius(3f, 3f)
                )
                drawRoundRect(
                    color = activeAccent.copy(alpha = 0.68f),
                    topLeft = Offset(bx - 2f, by - 1f),
                    size = Size(bw + 4f, bh + 2f),
                    cornerRadius = CornerRadius(3f, 3f),
                    style = Stroke(width = blockStrokePx, pathEffect = dashEffect)
                )
            }
        }

        // 2. Render committed EditJournal overlays (skip the one currently open in live inline editor)
        ops.forEach { op ->
            if (editingOpId != null && op.id == editingOpId) return@forEach
            val col = Color(op.colorHex).copy(alpha = op.opacity.coerceIn(0.08f, 1f))
            val left = op.left * w
            val top = op.top * h
            val right = op.right * w
            val bottom = op.bottom * h
            val bw = (right - left).coerceAtLeast(4f)
            val bh = (bottom - top).coerceAtLeast(4f)

            when (op.kind) {
                EditOpKind.HIGHLIGHT -> {
                    drawRect(
                        color = col.copy(alpha = 0.35f),
                        topLeft = Offset(left, top),
                        size = Size(bw, bh)
                    )
                }
                EditOpKind.UNDERLINE -> {
                    drawLine(
                        color = col,
                        start = Offset(left, bottom),
                        end = Offset(right, bottom),
                        strokeWidth = op.strokeWidth * 1.4f,
                        cap = StrokeCap.Round
                    )
                }
                EditOpKind.STRIKEOUT -> {
                    val midY = (top + bottom) / 2f
                    drawLine(
                        color = col,
                        start = Offset(left, midY),
                        end = Offset(right, midY),
                        strokeWidth = op.strokeWidth * 1.4f,
                        cap = StrokeCap.Round
                    )
                }
                EditOpKind.WHITEOUT -> {
                    drawRect(
                        color = Color(op.bgColorHex),
                        topLeft = Offset(left, top),
                        size = Size(bw, bh)
                    )
                }
                EditOpKind.TEXT_REPLACE -> {
                    // Exact sampled background cover erasing the original PDF glyphs seamlessly
                    drawRect(
                        color = Color(op.bgColorHex),
                        topLeft = Offset(left - 2f, top - 1.5f),
                        size = Size(bw + 4f, bh + 3f)
                    )
                    if (op.text.isNotBlank()) {
                        val spSize = pdfPtToSp(op.fontSizeSp, op.pageWidthPt)
                        val pxSize = op.fontSizeSp * (w / op.pageWidthPt.coerceAtLeast(100f))
                        val drawTop = if (op.baselineNorm > 0f) {
                            (op.baselineNorm * h) - (pxSize * 0.92f)
                        } else top
                        drawText(
                            textMeasurer = textMeasurer,
                            text = op.text,
                            topLeft = Offset(left, drawTop.coerceAtLeast(0f)),
                            style = TextStyle(
                                color = col,
                                fontSize = spSize,
                                fontFamily = resolveComposeFontFamily(op.fontFamily),
                                fontWeight = if (op.bold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (op.italic) FontStyle.Italic else FontStyle.Normal
                            )
                        )
                    }
                    if (showTextBlockOutlines) {
                        drawRoundRect(
                            color = activeAccent.copy(alpha = 0.80f),
                            topLeft = Offset(left - 2f, top - 1.5f),
                            size = Size(bw + 4f, bh + 3f),
                            cornerRadius = CornerRadius(3f, 3f),
                            style = Stroke(width = editStrokePx, pathEffect = dashEffect)
                        )
                    }
                }
                EditOpKind.TEXT_ADD, EditOpKind.STAMP -> {
                    if (op.kind == EditOpKind.STAMP) {
                        drawRect(
                            color = col,
                            topLeft = Offset(left, top),
                            size = Size(bw.coerceAtLeast(80f), bh.coerceAtLeast(28f)),
                            style = Stroke(width = 3f)
                        )
                    }
                    if (op.text.isNotBlank()) {
                        val spSize = pdfPtToSp(op.fontSizeSp, op.pageWidthPt)
                        drawText(
                            textMeasurer = textMeasurer,
                            text = op.text,
                            topLeft = Offset(left + if (op.kind == EditOpKind.STAMP) 4f else 0f, top + if (op.kind == EditOpKind.STAMP) 4f else 0f),
                            style = TextStyle(
                                color = col,
                                fontSize = spSize,
                                fontFamily = resolveComposeFontFamily(op.fontFamily),
                                fontWeight = if (op.bold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (op.italic) FontStyle.Italic else FontStyle.Normal
                            )
                        )
                    }
                    if (showTextBlockOutlines && op.kind == EditOpKind.TEXT_ADD) {
                        drawRoundRect(
                            color = activeAccent.copy(alpha = 0.72f),
                            topLeft = Offset(left - 2f, top - 1.5f),
                            size = Size(bw + 4f, bh + 3f),
                            cornerRadius = CornerRadius(3f, 3f),
                            style = Stroke(width = blockStrokePx, pathEffect = dashEffect)
                        )
                    }
                }
                EditOpKind.NOTE -> {
                    drawRect(
                        color = Color(0xFFFDE047),
                        topLeft = Offset(left, top),
                        size = Size(28f, 28f)
                    )
                    drawRect(
                        color = Color(0xFFCA8A04),
                        topLeft = Offset(left, top),
                        size = Size(28f, 28f),
                        style = Stroke(width = 1.5f)
                    )
                }
                EditOpKind.RECT -> {
                    drawRect(
                        color = col,
                        topLeft = Offset(left, top),
                        size = Size(bw, bh),
                        style = Stroke(width = op.strokeWidth * 1.4f)
                    )
                }
                EditOpKind.ELLIPSE -> {
                    drawOval(
                        color = col,
                        topLeft = Offset(left, top),
                        size = Size(bw, bh),
                        style = Stroke(width = op.strokeWidth * 1.4f)
                    )
                }
                EditOpKind.ARROW -> {
                    val start = Offset(left, top)
                    val end = Offset(right, bottom)
                    drawLine(col, start, end, strokeWidth = op.strokeWidth * 1.4f, cap = StrokeCap.Round)
                    val ang = atan2(end.y - start.y, end.x - start.x)
                    val head = 16f
                    drawLine(
                        col,
                        end,
                        Offset(end.x - head * cos(ang - 0.5f), end.y - head * sin(ang - 0.5f)),
                        strokeWidth = op.strokeWidth * 1.4f
                    )
                    drawLine(
                        col,
                        end,
                        Offset(end.x - head * cos(ang + 0.5f), end.y - head * sin(ang + 0.5f)),
                        strokeWidth = op.strokeWidth * 1.4f
                    )
                }
                EditOpKind.INK, EditOpKind.SIGNATURE -> {
                    val allStrokes: List<List<PointNorm>> = when {
                        op.strokes.isNotEmpty() -> op.strokes
                        op.points.size >= 2 -> listOf(op.points)
                        else -> emptyList()
                    }
                    if (allStrokes.isNotEmpty()) {
                        allStrokes.forEach { stroke ->
                            if (stroke.size >= 2) {
                                val path = Path().apply {
                                    moveTo(stroke.first().x * w, stroke.first().y * h)
                                    stroke.drop(1).forEach { pt -> lineTo(pt.x * w, pt.y * h) }
                                }
                                drawPath(
                                    path = path,
                                    color = col,
                                    style = Stroke(width = op.strokeWidth * 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    } else if (op.text.isNotBlank()) {
                        drawText(
                            textMeasurer = textMeasurer,
                            text = op.text,
                            topLeft = Offset(left, top),
                            style = TextStyle(
                                color = col,
                                fontSize = pdfPtToSp(op.fontSizeSp, op.pageWidthPt),
                                fontStyle = FontStyle.Italic
                            )
                        )
                    }
                }
            }
        }

        if (activeInkPoints.size >= 2) {
            val path = Path().apply {
                moveTo(activeInkPoints.first().x * w, activeInkPoints.first().y * h)
                activeInkPoints.drop(1).forEach { pt -> lineTo(pt.x * w, pt.y * h) }
            }
            drawPath(
                path = path,
                color = Color(activeInkColor),
                style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

/**
 * True Sejda-style direct on-page inline text editor positioned directly over the tapped PDF span,
 * with live sampled background cover, matching font/bold/italic/size/color, and floating toolbar.
 */
@Composable
fun InlineTextEditorOverlay(
    state: InlineTextEditorState,
    cardSize: IntSize,
    onChange: (InlineTextEditorState) -> Unit,
    onCommit: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit
) {
    if (cardSize.width <= 1 || cardSize.height <= 1) return
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(state.pageIndex, state.left, state.top, state.existingOpId) {
        runCatching { focusRequester.requestFocus() }
    }

    val w = cardSize.width.toFloat()
    val h = cardSize.height.toFloat()
    val leftPx = (state.left * w).roundToInt()
    val topPx = (state.top * h).roundToInt()
    val fontPx = state.fontSizePt * (w / state.pageWidthPt.coerceAtLeast(100f))
    val fontSp = (fontPx / (density.density * density.fontScale).coerceAtLeast(0.5f)).coerceIn(5f, 120f).sp
    val boxMinW = with(density) { ((state.right - state.left) * w).coerceAtLeast(80f).toDp() }
    val boxMaxW = with(density) { (w - leftPx - 8f).coerceAtLeast(80f).toDp() }
    val boxMinH = with(density) { ((state.bottom - state.top) * h).coerceAtLeast(fontPx * 1.25f).toDp() }

    val drawTopPx = if (state.isReplace && state.baselineNorm > 0f) {
        ((state.baselineNorm * h) - (fontPx * 0.96f)).roundToInt().coerceAtLeast(0)
    } else topPx

    val textStyle = TextStyle(
        color = Color(state.colorHex),
        fontSize = fontSp,
        fontFamily = resolveComposeFontFamily(state.fontFamily),
        fontWeight = if (state.bold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (state.italic) FontStyle.Italic else FontStyle.Normal
    )

    // 1. Sampled background cover box erasing original PDF glyphs beneath the live cursor
    if (state.isReplace) {
        val coverW = with(density) { (((state.right - state.left) * w) + 6f).toDp() }
        val coverH = with(density) { (((state.bottom - state.top) * h) + 4f).toDp() }
        Box(
            modifier = Modifier
                .offset { IntOffset((leftPx - 3).coerceAtLeast(0), (topPx - 2).coerceAtLeast(0)) }
                .width(coverW)
                .height(coverH)
                .background(Color(state.bgColorHex))
        )
    }

    val bgLum = run {
        val r = ((state.bgColorHex shr 16) and 0xFFL) / 255.0
        val g = ((state.bgColorHex shr 8) and 0xFFL) / 255.0
        val b = (state.bgColorHex and 0xFFL) / 255.0
        0.2126 * r + 0.7152 * g + 0.0722 * b
    }
    val activeBorderColor = if (bgLum < 0.45) Color(0xCCFFFFFF) else PrismTheme.colors.accent

    // 2. Direct on-page live BasicTextField right at the PDF text coordinates
    Box(
        modifier = Modifier
            .offset { IntOffset((leftPx - 3).coerceAtLeast(0), (drawTopPx - 2).coerceAtLeast(0)) }
            .widthIn(min = boxMinW.coerceAtLeast(72.dp), max = boxMaxW)
            .shadow(2.dp, PrismShapes.fineRadiusCompat())
            .background(Color(state.bgColorHex).copy(alpha = if (state.isReplace) 0.98f else 0.94f))
            .border(2.dp, activeBorderColor, PrismShapes.fineRadiusCompat())
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .focusRequester(focusRequester)
    ) {
        BasicTextField(
            value = state.text,
            onValueChange = { onChange(state.copy(text = it)) },
            textStyle = textStyle,
            cursorBrush = SolidColor(Color(state.colorHex)),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (state.text.isEmpty()) {
                        Text(
                            text = if (state.isReplace) "Empty" else "Type text…",
                            style = textStyle.copy(color = Color(state.colorHex).copy(alpha = 0.45f))
                        )
                    }
                    innerTextField()
                }
            },
            modifier = Modifier
                .widthIn(min = boxMinW.coerceAtLeast(64.dp), max = boxMaxW)
                .let { if (boxMinH > 0.dp) it else it }
        )
    }
}

private fun PrismShapes.fineRadiusCompat() = androidx.compose.foundation.shape.RoundedCornerShape(3.dp)

/**
 * Compact non-clipping formatting bar anchored cleanly above the keyboard while editing PDF text inline.
 * All primary controls fit on one 360dp row; tapping the active color dot expands a swatch strip above.
 */
@Composable
fun InlineTextFormatBar(
    state: InlineTextEditorState,
    onChange: (InlineTextEditorState) -> Unit,
    onCommit: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = PrismTheme.colors
    val families = listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono")
    val palette = listOf(0xFF0F172AL, 0xFF475569L, 0xFFFFFFFFL, 0xFF0A66D6L, 0xFFDC2626L, 0xFF15803DL, 0xFFEA580CL, 0xFF7C3AEDL)
    var colorPickerOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(PrismSpacing.fine)
    ) {
        AnimatedVisibility(
            visible = colorPickerOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(PrismShapes.card)
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.hairline, PrismShapes.card)
                    .padding(horizontal = PrismSpacing.sm, vertical = PrismSpacing.xs),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                palette.forEach { hex ->
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (state.colorHex == hex) 2.5.dp else 1.dp,
                                color = if (state.colorHex == hex) colors.accent else colors.textTertiary.copy(alpha = 0.45f),
                                shape = CircleShape
                            )
                            .clickable {
                                onChange(state.copy(colorHex = hex))
                                colorPickerOpen = false
                            }
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PrismShapes.card)
                .background(colors.surfaceElevated)
                .border(1.dp, colors.hairline, PrismShapes.card)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Cancel text edit",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onCancel)
                        .padding(4.dp)
                )

                val curFamilyLabel = families.firstOrNull { it.first == state.fontFamily }?.second ?: state.fontDisplayName.take(6)
                Box(
                    modifier = Modifier
                        .clip(PrismShapes.control)
                        .background(colors.accentSubtle)
                        .clickable {
                            val idx = families.indexOfFirst { it.first == state.fontFamily }.coerceAtLeast(0)
                            val next = families[(idx + 1) % families.size]
                            onChange(state.copy(fontFamily = next.first, fontDisplayName = next.second))
                        }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = curFamilyLabel,
                        color = colors.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }

                Icon(
                    Icons.Rounded.FormatBold,
                    contentDescription = "Toggle bold",
                    tint = if (state.bold) colors.accent else colors.textPrimary,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (state.bold) colors.accentSubtle else Color.Transparent)
                        .clickable { onChange(state.copy(bold = !state.bold)) }
                        .padding(4.dp)
                )
                Icon(
                    Icons.Rounded.FormatItalic,
                    contentDescription = "Toggle italic",
                    tint = if (state.italic) colors.accent else colors.textPrimary,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (state.italic) colors.accentSubtle else Color.Transparent)
                        .clickable { onChange(state.copy(italic = !state.italic)) }
                        .padding(4.dp)
                )

                Icon(
                    Icons.Rounded.Remove,
                    contentDescription = "Decrease font size",
                    tint = colors.textPrimary,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable { onChange(state.copy(fontSizePt = (state.fontSizePt - 1f).coerceAtLeast(5f))) }
                        .padding(3.dp)
                )
                Text(
                    text = "${state.fontSizePt.roundToInt()}",
                    color = colors.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = "Increase font size",
                    tint = colors.textPrimary,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable { onChange(state.copy(fontSizePt = (state.fontSizePt + 1f).coerceAtMost(96f))) }
                        .padding(3.dp)
                )

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (colorPickerOpen) colors.accentSubtle else Color.Transparent)
                        .clickable { colorPickerOpen = !colorPickerOpen },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color(state.colorHex))
                            .border(1.5.dp, if (colorPickerOpen) colors.accent else colors.textTertiary.copy(alpha = 0.45f), CircleShape)
                    )
                }

                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete text",
                    tint = colors.danger,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDelete)
                        .padding(4.dp)
                )
            }

            Box(
                modifier = Modifier
                    .clip(PrismShapes.pill)
                    .background(colors.accent)
                    .clickable(onClick = onCommit)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("Done", color = colors.onAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}
