package com.prismpdf.studio.ui.signature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.prismpdf.studio.core.glass.PrismPrimaryButton
import com.prismpdf.studio.ui.components.PrismFilterChip
import com.prismpdf.studio.ui.components.PrismIconButton
import com.prismpdf.studio.ui.components.prismTextFieldColors
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.data.PointNorm
import com.prismpdf.studio.data.SavedSignature
import java.util.UUID

/**
 * Draw or type reusable signatures locally — never requires cloud or external accounts.
 */
@Composable
fun SignaturePadDialog(
    savedSignatures: List<SavedSignature>,
    onDismiss: () -> Unit,
    onUseSignature: (SavedSignature, Boolean) -> Unit,
    onDeleteSignature: (String) -> Unit
) {
    val colors = PrismTheme.colors
    var mode by remember { mutableIntStateOf(0) } // 0 = Draw, 1 = Type
    var typedName by remember { mutableStateOf("") }
    var selectedColor by remember { mutableLongStateOf(0xFF0F172AL) }
    val strokes = remember { mutableStateListOf<List<PointNorm>>() }
    var activeStroke by remember { mutableStateOf<List<PointNorm>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

    val inkPalette = listOf(0xFF0F172AL, 0xFF0A66D6L, 0xFF1E3A8AL, 0xFFDC2626L)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PrismSpacing.screen),
            shape = PrismShapes.dialog,
            color = colors.surfaceElevated,
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.padding(PrismSpacing.md)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Signature",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                    PrismIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Close signature pad",
                        onClick = onDismiss
                    )
                }

                Spacer(Modifier.height(PrismSpacing.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)) {
                    PrismFilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        label = "Draw"
                    )
                    PrismFilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        label = "Type"
                    )
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        inkPalette.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (selectedColor == hex) 2.5.dp else 1.dp,
                                        color = if (selectedColor == hex) colors.accent else colors.hairline,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColor = hex }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(PrismSpacing.sm))

                if (mode == 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(172.dp)
                            .clip(PrismShapes.card)
                            .background(Color.White)
                            .border(1.dp, colors.hairline, PrismShapes.card)
                            .onSizeChanged { canvasSize = it }
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        val p = PointNorm(
                                            (offset.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                            (offset.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        )
                                        activeStroke = listOf(p)
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val p = PointNorm(
                                            (change.position.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                            (change.position.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        )
                                        activeStroke = activeStroke + p
                                    },
                                    onDragEnd = {
                                        if (activeStroke.size >= 2) strokes.add(activeStroke)
                                        activeStroke = emptyList()
                                    }
                                )
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            // Subtle baseline rule
                            val baseY = size.height * 0.78f
                            drawLine(
                                color = Color(0x220F172A),
                                start = Offset(24f, baseY),
                                end = Offset(size.width - 24f, baseY),
                                strokeWidth = 2f
                            )
                            val drawColor = Color(selectedColor)
                            (strokes + listOfNotNull(activeStroke.takeIf { it.isNotEmpty() })).forEach { stroke ->
                                if (stroke.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(stroke.first().x * size.width, stroke.first().y * size.height)
                                        stroke.drop(1).forEach {
                                            lineTo(it.x * size.width, it.y * size.height)
                                        }
                                    }
                                    drawPath(
                                        path = path,
                                        color = drawColor,
                                        style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                        if (strokes.isEmpty() && activeStroke.isEmpty()) {
                            Text(
                                text = "Sign here with finger or stylus",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0x88475569),
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            enabled = strokes.isNotEmpty(),
                            onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }
                        ) {
                            androidx.compose.material3.Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Undo stroke")
                        }
                        TextButton(enabled = strokes.isNotEmpty(), onClick = { strokes.clear() }) {
                            Text("Clear")
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = typedName,
                        onValueChange = { typedName = it },
                        label = { Text("Full name") },
                        singleLine = true,
                        colors = prismTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(PrismSpacing.xs))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(88.dp)
                            .clip(PrismShapes.card)
                            .background(Color.White)
                            .border(1.dp, colors.hairline, PrismShapes.card),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = typedName.ifBlank { "Your Signature" },
                            fontSize = 28.sp,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Medium,
                            color = Color(selectedColor)
                        )
                    }
                }

                if (savedSignatures.isNotEmpty()) {
                    Spacer(Modifier.height(PrismSpacing.sm))
                    Text(
                        text = "Saved signatures",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                    Spacer(Modifier.height(PrismSpacing.fine))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)) {
                        items(savedSignatures, key = { it.id }) { sig ->
                            Row(
                                modifier = Modifier
                                    .clip(PrismShapes.control)
                                    .background(colors.surface)
                                    .border(1.dp, colors.hairline, PrismShapes.control),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = sig.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary,
                                    fontStyle = FontStyle.Italic,
                                    modifier = Modifier
                                        .clickable { onUseSignature(sig, false) }
                                        .padding(start = PrismSpacing.sm, end = PrismSpacing.xs, top = 12.dp, bottom = 12.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable { onDeleteSignature(sig.id) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    androidx.compose.material3.Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete saved signature ${sig.label}",
                                        tint = colors.textTertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(PrismSpacing.md))
                val canSave = (mode == 0 && strokes.isNotEmpty()) || (mode == 1 && typedName.isNotBlank())
                PrismPrimaryButton(
                    text = "Place signature on page",
                    enabled = canSave,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val sig = SavedSignature(
                            id = UUID.randomUUID().toString(),
                            label = if (mode == 1) typedName.trim() else "Signature ${savedSignatures.size + 1}",
                            pathPoints = if (mode == 0) strokes.toList() else emptyList(),
                            typedText = if (mode == 1) typedName.trim() else "",
                            colorHex = selectedColor
                        )
                        onUseSignature(sig, true)
                    }
                )
            }
        }
    }
}
