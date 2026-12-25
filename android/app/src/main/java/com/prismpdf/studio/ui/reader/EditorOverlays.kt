package com.prismpdf.studio.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.prismpdf.studio.data.EditOpKind
import com.prismpdf.studio.data.PdfEditOp
import com.prismpdf.studio.data.PointNorm
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders live non-destructive EditJournal overlays accurately over a PDF page in normalized [0..1]
 * space so overlays remain razor sharp at any zoom level and commit identically to PDF points on save.
 */
@Composable
fun PageEditOverlayCanvas(
    ops: List<PdfEditOp>,
    activeInkPoints: List<PointNorm>,
    activeInkColor: Long,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        ops.forEach { op ->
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
                    drawRect(
                        color = Color(op.bgColorHex),
                        topLeft = Offset(left - 2f, top - 2f),
                        size = Size(bw + 4f, bh + 4f)
                    )
                    if (op.text.isNotBlank()) {
                        drawText(
                            textMeasurer = textMeasurer,
                            text = op.text,
                            topLeft = Offset(left, top),
                            style = TextStyle(
                                color = col,
                                fontSize = (op.fontSizeSp * (w / 612f)).coerceIn(7f, 44f).sp
                            )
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
                        drawText(
                            textMeasurer = textMeasurer,
                            text = op.text,
                            topLeft = Offset(left + 4f, top + 4f),
                            style = TextStyle(
                                color = col,
                                fontSize = (op.fontSizeSp * (w / 612f)).coerceIn(8f, 44f).sp
                            )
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
                    if (op.points.size >= 2) {
                        val path = Path().apply {
                            moveTo(op.points.first().x * w, op.points.first().y * h)
                            op.points.drop(1).forEach { pt -> lineTo(pt.x * w, pt.y * h) }
                        }
                        drawPath(
                            path = path,
                            color = col,
                            style = Stroke(width = op.strokeWidth * 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    } else if (op.text.isNotBlank()) {
                        drawText(
                            textMeasurer = textMeasurer,
                            text = op.text,
                            topLeft = Offset(left, top),
                            style = TextStyle(
                                color = col,
                                fontSize = (op.fontSizeSp * (w / 612f)).coerceIn(10f, 38f).sp,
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
