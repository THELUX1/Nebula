package com.nebula.reader.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.reader.NebulaConfig
import com.nebula.reader.data.MainTab
import com.nebula.reader.data.SeenWorkUpdate
import com.nebula.reader.data.Work
import com.nebula.reader.data.sortedForGenre
import com.nebula.reader.ui.components.WorkStatusBadge
import com.nebula.reader.ui.theme.LocalNebulaColors

@Composable
fun CatalogScreen(
    tab: MainTab,
    works: List<Work>,
    onOpenSeries: (String) -> Unit,
    readChapters: Map<String, Int> = emptyMap(),
    seenWorkUpdates: Map<String, SeenWorkUpdate> = emptyMap()
) {
    val colors = LocalNebulaColors.current
    var selectedType by rememberSaveable { mutableStateOf("Todos") }

    val title = when (tab) {
        MainTab.RANKING -> "Rankings"
        MainTab.CHAPTERS -> "Últimos capítulos"
        else -> "Explorar series"
    }

    val filtered = remember(works, selectedType, tab) {
        val base = if (tab == MainTab.CHAPTERS) {
            works.filter { !it.isFinished }
                .sortedByDescending { it.lastChapterUpdateMillis }
        } else {
            works
        }
        if (selectedType == "Todos") base else base.filter { it.type.equals(selectedType, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = title,
            color = colors.text,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 26.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(NebulaConfig.CATALOG_TYPES) { type ->
                val active = selectedType == type
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (active) colors.gold else Color.Transparent,
                    border = BorderStroke(1.dp, if (active) colors.gold else colors.line),
                    modifier = Modifier.clickable { selectedType = type }
                ) {
                    Text(
                        text = type,
                        color = if (active) Color(0xFF1A130A) else colors.muted,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        val nowMillis = remember(filtered.size) { System.currentTimeMillis() }
        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No hay series en esta categoría.", color = colors.muted, fontSize = 13.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(filtered, key = { it.id }) { work ->
                    SeriesGridCard(
                        work = work,
                        onClick = { onOpenSeries(work.id) },
                        showUpdateBadge = work.hasRecentChapterUpdate(
                            nowMillis = nowMillis,
                            readChapters = readChapters,
                            seenUpdates = seenWorkUpdates
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun RankingScreen(
    works: List<Work>,
    onOpenSeries: (String) -> Unit
) {
    val colors = LocalNebulaColors.current
    var sortBy by rememberSaveable { mutableStateOf("rating") }

    val topByRating = remember(works) { works.sortedByDescending { it.rating } }
    val sortedList = remember(works, sortBy) {
        if (sortBy == "chapters") {
            works.sortedByDescending { it.chaptersCount }
        } else {
            topByRating
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp)
    ) {
        item {
            Text(
                text = "EL PULSO DE LA COMUNIDAD",
                color = colors.gold2,
                fontSize = 9.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = buildAnnotatedString {
                    append("Ranking")
                    withStyle(SpanStyle(color = colors.gold2, fontStyle = FontStyle.Italic)) {
                        append(" Nébula.")
                    }
                },
                color = colors.text,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 38.sp
            )
            Spacer(Modifier.height(6.dp))
            Text("Las historias que están dejando huella.", color = colors.muted, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("rating" to "Mejor valoradas", "chapters" to "Más capítulos").forEach { (key, label) ->
                    val active = sortBy == key
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = if (active) colors.gold else Color.Transparent,
                        border = BorderStroke(1.dp, if (active) colors.gold else colors.line),
                        modifier = Modifier.clickable { sortBy = key }
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color(0xFF1A130A) else colors.muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        // Top 3 Podium
        if (topByRating.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    topByRating.take(3).forEachIndexed { idx, work ->
                        val isFirst = idx == 0
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isFirst) colors.gold.copy(alpha = 0.6f) else colors.line
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenSeries(work.id) }
                        ) {
                            Column(
                                modifier = Modifier.padding(
                                    horizontal = 6.dp,
                                    vertical = if (isFirst) 14.dp else 10.dp
                                ),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = (idx + 1).toString().padStart(2, '0'),
                                    color = colors.gold2,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (isFirst) 20.sp else 17.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                WorkCoverImage(
                                    coverId = work.cover,
                                    contentDescription = work.title,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.72f)
                                        .clip(RoundedCornerShape(9.dp))
                                )
                                Spacer(Modifier.height(7.dp))
                                Text(
                                    text = work.title,
                                    color = colors.text,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "★ ${work.avgRatingLabel} · ${work.type}",
                                    color = colors.gold2,
                                    fontSize = 9.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(26.dp))
                Text(
                    text = "CLASIFICACIÓN",
                    color = colors.gold2,
                    fontSize = 8.sp,
                    letterSpacing = 1.8.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Top de la biblioteca",
                    color = colors.text,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 22.sp
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        itemsIndexed(sortedList, key = { _, w -> "rank_${w.id}" }) { idx, work ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clickable { onOpenSeries(work.id) }
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = (idx + 1).toString().padStart(2, '0'),
                        color = colors.gold2,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.width(26.dp)
                    )
                    WorkCoverImage(
                        coverId = work.cover,
                        contentDescription = work.title,
                        modifier = Modifier
                            .width(42.dp)
                            .height(56.dp)
                            .clip(RoundedCornerShape(7.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = work.title,
                            color = colors.text,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${work.type} · ${work.genres.take(2).joinToString(" / ")}",
                            color = colors.muted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (work.status.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            WorkStatusBadge(
                                status = work.status,
                                compact = true
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (sortBy == "chapters") "${work.chaptersCount} cap." else "★ ${work.avgRatingLabel}",
                        color = colors.gold2,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun HistoryScreen(
    historyIds: List<String>,
    works: List<Work>,
    onOpenSeries: (String) -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalNebulaColors.current
    val list = remember(historyIds, works) {
        historyIds.mapNotNull { id -> works.find { it.id == id } }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = "← Volver",
            color = colors.muted,
            fontSize = 12.sp,
            modifier = Modifier.clickable(onClick = onBack).padding(vertical = 6.dp)
        )
        Text(
            text = "TU ESPACIO PERSONAL",
            color = colors.gold2,
            fontSize = 9.sp,
            letterSpacing = 2.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Seguir leyendo.",
            color = colors.text,
            fontFamily = FontFamily.Serif,
            fontSize = 34.sp
        )
        Text("Tus historias recientes, siempre a mano.", color = colors.muted, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))

        if (list.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Todavía no has comenzado ninguna historia.", color = colors.muted, fontSize = 13.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(bottom = 104.dp),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(list, key = { it.id }) { work ->
                    SeriesGridCard(work = work, onClick = { onOpenSeries(work.id) })
                }
            }
        }
    }
}

@Composable
fun GenreScreen(
    genre: String,
    works: List<Work>,
    onOpenSeries: (String) -> Unit,
    onBackHome: () -> Unit,
    readChapters: Map<String, Int> = emptyMap(),
    seenWorkUpdates: Map<String, SeenWorkUpdate> = emptyMap()
) {
    val colors = LocalNebulaColors.current
    val list = remember(genre, works) {
        works
            .filter { w -> w.genres.any { it.equals(genre, ignoreCase = true) } }
            .sortedForGenre()
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "COLECCIÓN TEMÁTICA",
                    color = colors.gold2,
                    fontSize = 9.sp,
                    letterSpacing = 1.8.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = genre,
                    color = colors.text,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 28.sp
                )
            }
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier.clickable(onClick = onBackHome)
            ) {
                Text(
                    text = "Volver al inicio",
                    color = colors.muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        val nowMillis = remember(list.size) { System.currentTimeMillis() }
        if (list.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Pronto habrá más series en este género.", color = colors.muted, fontSize = 13.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(bottom = 104.dp),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(list, key = { it.id }) { work ->
                    SeriesGridCard(
                        work = work,
                        onClick = { onOpenSeries(work.id) },
                        showUpdateBadge = work.hasRecentChapterUpdate(
                            nowMillis = nowMillis,
                            readChapters = readChapters,
                            seenUpdates = seenWorkUpdates
                        )
                    )
                }
            }
        }
    }
}
