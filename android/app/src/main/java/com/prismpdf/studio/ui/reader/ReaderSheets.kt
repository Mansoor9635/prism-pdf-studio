package com.prismpdf.studio.ui.reader

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Comment
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.core.glass.PrismCard
import com.prismpdf.studio.ui.components.PrismFilterChip
import com.prismpdf.studio.ui.components.PrismIconButton
import com.prismpdf.studio.ui.components.prismTextFieldColors
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.data.AnnotationSummary
import com.prismpdf.studio.data.BookmarkItem
import com.prismpdf.studio.data.SearchMatch
import com.prismpdf.studio.pdf.PdfRenderEngine

enum class ReaderSheetTab(val label: String) {
    THUMBNAILS("Pages"),
    BOOKMARKS("Bookmarks"),
    SEARCH("Search"),
    COMMENTS("Comments")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderNavigatorSheet(
    activeTab: ReaderSheetTab,
    onSelectTab: (ReaderSheetTab) -> Unit,
    engine: PdfRenderEngine?,
    pageCount: Int,
    currentPage: Int,
    bookmarks: List<BookmarkItem>,
    annotations: List<AnnotationSummary>,
    searchQuery: String,
    searchResults: List<SearchMatch>,
    isSearching: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onExecuteSearch: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onRotatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onDeleteJournalAnnotation: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = PrismTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = PrismShapes.sheet,
        containerColor = colors.surfaceElevated,
        scrimColor = colors.shadowColor
    ) {
        ReaderNavigatorContent(
            activeTab = activeTab,
            onSelectTab = onSelectTab,
            engine = engine,
            pageCount = pageCount,
            currentPage = currentPage,
            bookmarks = bookmarks,
            annotations = annotations,
            searchQuery = searchQuery,
            searchResults = searchResults,
            isSearching = isSearching,
            onSearchQueryChange = onSearchQueryChange,
            onExecuteSearch = onExecuteSearch,
            onJumpToPage = {
                onJumpToPage(it)
                onDismiss()
            },
            onRotatePage = onRotatePage,
            onDeletePage = onDeletePage,
            onDeleteJournalAnnotation = onDeleteJournalAnnotation,
            onClose = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .height(540.dp)
        )
    }
}

@Composable
fun ReaderNavigatorContent(
    activeTab: ReaderSheetTab,
    onSelectTab: (ReaderSheetTab) -> Unit,
    engine: PdfRenderEngine?,
    pageCount: Int,
    currentPage: Int,
    bookmarks: List<BookmarkItem>,
    annotations: List<AnnotationSummary>,
    searchQuery: String,
    searchResults: List<SearchMatch>,
    isSearching: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onExecuteSearch: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onRotatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onDeleteJournalAnnotation: (String) -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null
) {
    val colors = PrismTheme.colors
    Column(modifier = modifier.padding(horizontal = PrismSpacing.screen)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Document",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            if (onClose != null) {
                PrismIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close panel",
                    onClick = onClose
                )
            }
        }
        Spacer(Modifier.height(PrismSpacing.xs))
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
        ) {
            items(ReaderSheetTab.entries, key = { it.name }) { tab ->
                PrismFilterChip(
                    selected = activeTab == tab,
                    onClick = { onSelectTab(tab) },
                    label = tab.label
                )
            }
        }
        Spacer(Modifier.height(PrismSpacing.sm))

        when (activeTab) {
            ReaderSheetTab.THUMBNAILS -> {
                val pages = remember(pageCount) { (0 until pageCount).toList() }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    contentPadding = PaddingValues(bottom = PrismSpacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(PrismSpacing.xs),
                    modifier = Modifier.weight(1f)
                ) {
                    items(pages, key = { it }) { pageIdx ->
                        PageThumbnailTile(
                            engine = engine,
                            pageIndex = pageIdx,
                            selected = pageIdx == currentPage,
                            onJump = { onJumpToPage(pageIdx) },
                            onRotate = { onRotatePage(pageIdx) },
                            onDelete = if (pageCount > 1) ({ onDeletePage(pageIdx) }) else null
                        )
                    }
                }
            }

            ReaderSheetTab.BOOKMARKS -> {
                if (bookmarks.isEmpty()) {
                    EmptyTabMessage(Icons.Rounded.BookmarkBorder, "No bookmarks in this PDF yet.")
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                    ) {
                        items(bookmarks) { bm ->
                            PrismCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onJumpToPage(bm.pageIndex) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = (12 + bm.level * 16).dp,
                                            end = 12.dp,
                                            top = 12.dp,
                                            bottom = 12.dp
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = bm.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.textPrimary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "p.${bm.pageIndex + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.accent
                                    )
                                }
                            }
                        }
                    }
                }
            }

            ReaderSheetTab.SEARCH -> {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search text in PDF...") },
                    singleLine = true,
                    colors = prismTextFieldColors(),
                    trailingIcon = {
                        if (isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.accent)
                        } else {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "Run search",
                                tint = colors.accent,
                                modifier = Modifier.clickable { onExecuteSearch() }
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onExecuteSearch() }),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(PrismSpacing.xs))
                if (searchResults.isEmpty() && !isSearching) {
                    EmptyTabMessage(
                        Icons.Rounded.Search,
                        if (searchQuery.isBlank()) "Type a keyword to search off the UI thread." else "No matches found for \"$searchQuery\"."
                    )
                } else {
                    Text(
                        text = "${searchResults.size} matches",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textTertiary
                    )
                    Spacer(Modifier.height(PrismSpacing.xs))
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                    ) {
                        items(searchResults) { match ->
                            PrismCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onJumpToPage(match.pageIndex) }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Page ${match.pageIndex + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.accent
                                    )
                                    Text(
                                        text = match.snippet,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            ReaderSheetTab.COMMENTS -> {
                if (annotations.isEmpty()) {
                    EmptyTabMessage(Icons.Rounded.Comment, "No comments or annotations yet.")
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                    ) {
                        items(annotations, key = { it.id }) { ann ->
                            PrismCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onJumpToPage(ann.pageIndex) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${ann.typeLabel} • Page ${ann.pageIndex + 1}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.accent
                                        )
                                        Text(
                                            text = ann.previewText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (ann.fromJournal) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete annotation",
                                            tint = colors.danger,
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clickable { onDeleteJournalAnnotation(ann.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageThumbnailTile(
    engine: PdfRenderEngine?,
    pageIndex: Int,
    selected: Boolean,
    onJump: () -> Unit,
    onRotate: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val colors = PrismTheme.colors
    var bmp by remember(engine, pageIndex) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(engine, pageIndex) {
        bmp = engine?.renderPage(pageIndex, targetWidthPx = 220, isThumbnail = true)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.77f)
                .clip(PrismShapes.thumb)
                .background(Color.White)
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) colors.accent else colors.hairline,
                    shape = PrismShapes.thumb
                )
                .clickable(onClick = onJump),
            contentAlignment = Alignment.Center
        ) {
            val current = bmp
            if (current != null && !current.isRecycled) {
                Image(
                    bitmap = current.asImageBitmap(),
                    contentDescription = "Page ${pageIndex + 1}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.GridView, contentDescription = null, tint = colors.textTertiary)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${pageIndex + 1}",
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) colors.accent else colors.textSecondary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(PrismShapes.control)
                        .clickable(onClick = onRotate),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.RotateRight,
                        contentDescription = "Rotate page ${pageIndex + 1}",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (onDelete != null) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(PrismShapes.control)
                            .clickable(onClick = onDelete),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete page ${pageIndex + 1}",
                            tint = colors.danger.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyTabMessage(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    val colors = PrismTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = PrismSpacing.xl),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(PrismSpacing.xs))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        }
    }
}
