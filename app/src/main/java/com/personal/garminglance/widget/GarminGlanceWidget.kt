package com.personal.garminglance.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.personal.garminglance.R
import com.personal.garminglance.data.AppStateStore
import com.personal.garminglance.data.MetricFormatter
import com.personal.garminglance.data.TileValue
import com.personal.garminglance.data.UnitSystem
import com.personal.garminglance.data.WidgetConfig
import com.personal.garminglance.data.WidgetRenderState
import com.personal.garminglance.data.WidgetTileConfig
import com.personal.garminglance.worker.GarminSyncWorker

class GarminGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, MEDIUM_SIZE, EXPANDED_SIZE),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(context).getAppWidgetId(id)
        }.getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)

        val appState = AppStateStore(context).getState()
        val config = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            appState.configFor(appWidgetId)
        } else null
        val renderState = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            appState.stateFor(appWidgetId) ?: WidgetRenderState(appWidgetId)
        } else WidgetRenderState(AppWidgetManager.INVALID_APPWIDGET_ID)
        val unitSystem = appState.settings.unitSystem
        val palette = WidgetPaletteProvider.resolve(context, appState.settings.useWallpaperColors)

        provideContent {
            val size = LocalSize.current
            val isCompact = size.height < MEDIUM_SIZE.height
            val maxStaticRows = when {
                size.height >= EXPANDED_SIZE.height -> 3
                size.height >= MEDIUM_SIZE.height -> 2
                else -> 1
            }

            val editIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                // Unique URI prevents multi-widget PendingIntent EXTRA collisions on Android.
                data = android.net.Uri.parse("garminglance://widget/$appWidgetId")
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }

            WidgetRoot(
                appWidgetId = appWidgetId,
                config = config,
                renderState = renderState,
                unitSystem = unitSystem,
                palette = palette,
                isCompact = isCompact,
                maxStaticRows = maxStaticRows,
                editIntent = editIntent,
            )
        }
    }

    suspend fun updateAllSafe(context: Context) {
        runCatching { updateAll(context) }
    }

    companion object {
        val COMPACT_SIZE = DpSize(250.dp, 110.dp)
        val MEDIUM_SIZE = DpSize(250.dp, 180.dp)
        val EXPANDED_SIZE = DpSize(320.dp, 260.dp)
    }
}

val WIDGET_ID_PARAM = ActionParameters.Key<Int>("app_widget_id")

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val widgetId = parameters[WIDGET_ID_PARAM] ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val store = AppStateStore(context)
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            store.update { current ->
                val prev = current.stateFor(widgetId) ?: WidgetRenderState(widgetId)
                current.copy(widgetStates = current.widgetStates + (widgetId.toString() to prev.copy(isRefreshing = true)))
            }
        }
        GarminGlanceWidget().updateAllSafe(context)
        GarminSyncWorker.enqueueImmediate(context, widgetId)
    }
}

@Composable
private fun WidgetRoot(
    appWidgetId: Int,
    config: WidgetConfig?,
    renderState: WidgetRenderState,
    unitSystem: UnitSystem,
    palette: WidgetColorPalette,
    isCompact: Boolean,
    maxStaticRows: Int,
    editIntent: Intent,
) {
    val outerPad = if (isCompact) 9.dp else 12.dp
    val gridGap = if (isCompact) 6.dp else 8.dp
    val scrollRowHeight = if (isCompact) 68.dp else 76.dp

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(palette.background)
            .cornerRadius(22.dp)
            .padding(outerPad),
    ) {
        WidgetHeader(
            appWidgetId = appWidgetId,
            title = config?.title.orEmpty(),
            renderState = renderState,
            isCompact = isCompact,
            editIntent = editIntent,
        )

        Spacer(modifier = GlanceModifier.height(if (isCompact) 6.dp else 8.dp))

        val tiles = config?.tiles.orEmpty()
        if (tiles.isEmpty()) {
            EmptyWidgetState(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight(),
                isCompact = isCompact,
                editIntent = editIntent,
            )
        } else {
            val rows = tiles.chunked(2)
            if (rows.size <= maxStaticRows) {
                StaticTileGrid(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight(),
                    rows = rows,
                    renderState = renderState,
                    unitSystem = unitSystem,
                    isCompact = isCompact,
                    gridGap = gridGap,
                    editIntent = editIntent,
                )
            } else {
                ScrollableTileGrid(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight(),
                    rows = rows,
                    renderState = renderState,
                    unitSystem = unitSystem,
                    isCompact = isCompact,
                    gridGap = gridGap,
                    rowHeight = scrollRowHeight,
                    editIntent = editIntent,
                )
            }
        }
    }
}

@Composable
private fun EmptyWidgetState(
    modifier: GlanceModifier,
    isCompact: Boolean,
    editIntent: Intent,
) {
    Box(
        modifier = modifier
            .background(ImageProvider(R.drawable.widget_card_bg))
            .cornerRadius(14.dp)
            .clickable(actionStartActivity(editIntent))
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Tap to select metrics",
                style = TextStyle(
                    color = ColorProvider(WidgetColors.ValueText),
                    fontSize = if (isCompact) 13.sp else 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(3.dp))
            Text(
                text = "Choose fields & custom time frames",
                style = TextStyle(
                    color = ColorProvider(WidgetColors.LabelText),
                    fontSize = if (isCompact) 10.sp else 12.sp,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StaticTileGrid(
    modifier: GlanceModifier,
    rows: List<List<WidgetTileConfig>>,
    renderState: WidgetRenderState,
    unitSystem: UnitSystem,
    isCompact: Boolean,
    gridGap: Dp,
    editIntent: Intent,
) {
    Column(modifier = modifier) {
        rows.forEachIndexed { idx, rowTiles ->
            if (idx > 0) {
                Spacer(modifier = GlanceModifier.height(gridGap))
            }
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight(),
            ) {
                rowTiles.forEachIndexed { colIdx, tile ->
                    if (colIdx > 0) {
                        Spacer(modifier = GlanceModifier.width(gridGap))
                    }
                    // IMPORTANT: Use fillMaxHeight(), NEVER fillMaxSize(), alongside defaultWeight() in a Row!
                    MetricTileCard(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .fillMaxHeight(),
                        tile = tile,
                        tileValue = renderState.valuesByTileId[tile.id],
                        unitSystem = unitSystem,
                        isCompact = isCompact,
                        isStale = renderState.isStale,
                        editIntent = editIntent,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScrollableTileGrid(
    modifier: GlanceModifier,
    rows: List<List<WidgetTileConfig>>,
    renderState: WidgetRenderState,
    unitSystem: UnitSystem,
    isCompact: Boolean,
    gridGap: Dp,
    rowHeight: Dp,
    editIntent: Intent,
) {
    LazyColumn(modifier = modifier) {
        itemsIndexed(rows) { idx, rowTiles ->
            Column(modifier = GlanceModifier.fillMaxWidth()) {
                if (idx > 0) {
                    Spacer(modifier = GlanceModifier.height(gridGap))
                }
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(rowHeight),
                ) {
                    rowTiles.forEachIndexed { colIdx, tile ->
                        if (colIdx > 0) {
                            Spacer(modifier = GlanceModifier.width(gridGap))
                        }
                        // IMPORTANT: Use fillMaxHeight() (bounded by rowHeight), NEVER fillMaxSize(), inside Row with defaultWeight()!
                        MetricTileCard(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .fillMaxHeight(),
                            tile = tile,
                            tileValue = renderState.valuesByTileId[tile.id],
                            unitSystem = unitSystem,
                            isCompact = isCompact,
                            isStale = renderState.isStale,
                            editIntent = editIntent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetHeader(
    appWidgetId: Int,
    title: String,
    renderState: WidgetRenderState,
    isCompact: Boolean,
    editIntent: Intent,
) {
    val dotColor = when {
        renderState.needsNewKey -> WidgetColors.Error
        renderState.isRefreshing -> WidgetColors.Distance
        renderState.isStale -> WidgetColors.Warning
        renderState.lastUpdatedEpochMillis != null -> WidgetColors.Steps
        else -> WidgetColors.Muted
    }

    val badge = renderState.lastSourceBadge?.let { "$it " } ?: ""
    val statusText = when {
        renderState.isRefreshing -> "Updating…"
        renderState.needsNewKey -> "Key rejected • tap edit"
        renderState.lastUpdatedEpochMillis == null -> title.ifBlank { "Garmin Glance" }
        title.isNotBlank() && !renderState.isStale -> "$title • $badge${renderState.formattedLastUpdated().removePrefix("Updated ")}"
        else -> "$badge${renderState.formattedLastUpdated()}"
    }

    val btnSize = if (isCompact) 24.dp else 28.dp
    val iconSize = if (isCompact) 13.dp else 15.dp

    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .size(7.dp)
                .background(dotColor)
                .cornerRadius(4.dp),
        ) {}

        Spacer(modifier = GlanceModifier.width(6.dp))

        Text(
            text = statusText,
            style = TextStyle(
                color = ColorProvider(
                    if (renderState.needsNewKey) WidgetColors.Error else WidgetColors.MetaText
                ),
                fontSize = if (isCompact) 11.sp else 12.sp,
                fontWeight = if (renderState.needsNewKey || renderState.isStale) FontWeight.Medium else FontWeight.Normal,
            ),
            maxLines = 1,
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(actionStartActivity(editIntent)),
        )

        Spacer(modifier = GlanceModifier.width(6.dp))

        Box(
            modifier = GlanceModifier
                .size(btnSize)
                .background(ImageProvider(R.drawable.widget_refresh_bg))
                .cornerRadius(14.dp)
                .clickable(actionStartActivity(editIntent)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_edit),
                contentDescription = "Edit widget",
                modifier = GlanceModifier.size(iconSize),
            )
        }

        Spacer(modifier = GlanceModifier.width(5.dp))

        Box(
            modifier = GlanceModifier
                .size(btnSize)
                .background(ImageProvider(R.drawable.widget_refresh_bg))
                .cornerRadius(14.dp)
                .clickable(
                    actionRunCallback<RefreshWidgetAction>(
                        actionParametersOf(WIDGET_ID_PARAM to appWidgetId)
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_refresh),
                contentDescription = "Refresh Garmin metrics",
                modifier = GlanceModifier.size(iconSize),
            )
        }
    }
}

@Composable
private fun MetricTileCard(
    modifier: GlanceModifier,
    tile: WidgetTileConfig,
    tileValue: TileValue?,
    unitSystem: UnitSystem,
    isCompact: Boolean,
    isStale: Boolean,
    editIntent: Intent,
) {
    val formatted = MetricFormatter.format(
        metric = tile.metric,
        numericValue = tileValue?.numericValue,
        textValue = tileValue?.textValue,
        unitSystem = unitSystem,
    )
    val accent = Color(tile.metric.accentHex)
    val subtitleText = tileValue?.subtitle?.takeIf { it.isNotBlank() } ?: "No data"
    val progress = tileValue?.progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .background(ImageProvider(R.drawable.widget_card_bg))
            .cornerRadius(14.dp)
            .clickable(actionStartActivity(editIntent))
            .padding(horizontal = if (isCompact) 9.dp else 11.dp, vertical = if (isCompact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(MetricIconMapper.iconFor(tile.metric)),
                contentDescription = tile.effectiveLabel(),
                modifier = GlanceModifier.size(if (isCompact) 11.dp else 13.dp),
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
            Text(
                text = tile.effectiveLabel(),
                style = TextStyle(
                    color = ColorProvider(WidgetColors.LabelText),
                    fontSize = if (isCompact) 9.sp else 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }

        Spacer(modifier = GlanceModifier.height(if (isCompact) 2.dp else 3.dp))

        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = formatted.value,
                style = TextStyle(
                    color = ColorProvider(if (isStale) WidgetColors.StaleValueText else WidgetColors.ValueText),
                    fontSize = when {
                        formatted.value.length >= 9 -> if (isCompact) 15.sp else 18.sp
                        formatted.value.length >= 6 -> if (isCompact) 17.sp else 21.sp
                        else -> if (isCompact) 20.sp else 24.sp
                    },
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            if (formatted.unit.isNotEmpty()) {
                Text(
                    text = formatted.unit,
                    style = TextStyle(
                        color = ColorProvider(accent),
                        fontSize = if (isCompact) 10.sp else 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.padding(bottom = if (isCompact) 1.dp else 2.dp),
                )
            }
        }

        Text(
            text = subtitleText,
            style = TextStyle(
                color = ColorProvider(WidgetColors.LabelText),
                fontSize = if (isCompact) 9.sp else 11.sp,
            ),
            maxLines = 1,
        )

        if (progress != null) {
            Spacer(modifier = GlanceModifier.height(if (isCompact) 2.dp else 3.dp))
            LinearProgressIndicator(
                progress = progress,
                color = ColorProvider(if (isStale) WidgetColors.Warning else accent),
                backgroundColor = ColorProvider(WidgetColors.ProgressTrack),
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(if (isCompact) 4.dp else 5.dp)
                    .cornerRadius(4.dp),
            )
        }
    }
}

private object WidgetColors {
    val ValueText = Color(0xFFF4F7FB)
    val StaleValueText = Color(0xFFBFC8D6)
    val LabelText = Color(0xFF8B96A8)
    val MetaText = Color(0xFF9BA6B8)
    val Distance = Color(0xFF38BDF8)
    val Steps = Color(0xFF34D399)
    val Warning = Color(0xFFF59E0B)
    val Error = Color(0xFFF87171)
    val Muted = Color(0xFF64748B)
    val ProgressTrack = Color(0xFF263042)
}
