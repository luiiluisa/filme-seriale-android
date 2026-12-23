package ro.pdm.filmeseriale.film.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import ro.pdm.filmeseriale.AppContainer
import ro.pdm.filmeseriale.film.data.FilmLocation

private const val TILE_SIZE = 256
private data class Tile(val column: Int, val row: Int)

@Composable
fun ViewingMap(location: FilmLocation, showPin: Boolean, onPick: (FilmLocation) -> Unit) {
    val context = LocalContext.current
    var zoom by rememberSaveable { mutableIntStateOf(15) }
    var attempt by remember { mutableIntStateOf(0) }
    var noBrowser by remember { mutableStateOf(false) }
    val pickLocation by rememberUpdatedState(onPick)
    Column {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(280.dp).background(Color(0xFFE9E9E9)).clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            val width = maxWidth.value.toDouble()
            val height = maxHeight.value.toDouble()
            val dimension = 1 shl zoom
            val latitude = Math.toRadians(location.latitude.coerceIn(-85.0511, 85.0511))
            val worldSize = dimension * TILE_SIZE.toDouble()
            val left = (location.longitude + 180.0) / 360.0 * worldSize - width / 2
            val top = (1 - asinh(tan(latitude)) / PI) / 2 * worldSize - height / 2
            val bounds = remember(left, top, width, height, dimension) {
                buildList {
                    for (row in floor(top / TILE_SIZE).toInt()..floor((top + height) / TILE_SIZE).toInt()) {
                        if (row !in 0 until dimension) continue
                        for (column in floor(left / TILE_SIZE).toInt()..floor((left + width) / TILE_SIZE).toInt()) {
                            add(Tile(column, row))
                        }
                    }
                }
            }
            var images by remember(bounds, zoom, attempt) { mutableStateOf<Map<Tile, ImageBitmap>?>(null) }
            LaunchedEffect(bounds, zoom, attempt) {
                images = coroutineScope {
                    bounds.map { tile ->
                        async {
                            val x = Math.floorMod(tile.column, dimension)
                            AppContainer.mapTileSource.tile(zoom, x, tile.row)
                                ?.let { tile to it.asImageBitmap() }
                        }
                    }.awaitAll().filterNotNull().toMap()
                }
            }
            val loaded = images
            if (loaded == null) {
                CircularProgressIndicator()
            } else if (loaded.isEmpty()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Harta nu s-a putut încărca.")
                    TextButton(onClick = { attempt++ }) { Text("Reîncearcă harta") }
                }
            } else {
                Canvas(
                    Modifier.fillMaxSize()
                        .pointerInput(left, top, width, worldSize) {
                            detectTapGestures { point ->
                                val scale = width / size.width
                                val x = left + point.x * scale
                                val y = (top + point.y * scale).coerceIn(0.0, worldSize)
                                val longitude = ((x / worldSize % 1 + 1) % 1) * 360 - 180
                                val latitude = Math.toDegrees(atan(sinh(PI * (1 - 2 * y / worldSize))))
                                pickLocation(FilmLocation(latitude, longitude))
                            }
                        }
                        .semantics {
                            contentDescription = if (showPin) "Hartă OpenStreetMap cu pinul locației"
                            else "Hartă OpenStreetMap"
                        },
                ) {
                    val scale = size.width / width
                    val tileSize = ceil(TILE_SIZE * scale).toInt()
                    loaded.forEach { (tile, image) ->
                        drawImage(
                            image,
                            dstOffset = IntOffset(
                                ((tile.column * TILE_SIZE - left) * scale).roundToInt(),
                                ((tile.row * TILE_SIZE - top) * scale).roundToInt(),
                            ),
                            dstSize = IntSize(tileSize, tileSize),
                        )
                    }
                    if (showPin) {
                        val pin = center - Offset(0f, 9.dp.toPx())
                        drawLine(Color(0xFFB91C1C), pin, center + Offset(0f, 5.dp.toPx()), 4.dp.toPx())
                        drawCircle(Color.White, 9.dp.toPx(), pin)
                        drawCircle(Color(0xFFB91C1C), 7.dp.toPx(), pin)
                    }
                }
            }
            Row(
                Modifier.align(Alignment.TopEnd).background(MaterialTheme.colorScheme.surface),
            ) {
                TextButton(onClick = { zoom-- }, enabled = zoom > 12) { Text("−") }
                TextButton(onClick = { zoom++ }, enabled = zoom < 18) { Text("+") }
            }
            Text(
                "© OpenStreetMap contributors",
                Modifier.align(Alignment.BottomEnd).background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 4.dp),
                style = MaterialTheme.typography.labelSmall,
            )
        }
        if (showPin) TextButton(onClick = {
            val marker = "mlat=${location.latitude}&mlon=${location.longitude}"
            val center = "map=$zoom/${location.latitude}/${location.longitude}"
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/?$marker#$center")))
            } catch (_: ActivityNotFoundException) {
                noBrowser = true
            }
        }) { Text("Deschide în OpenStreetMap") }
        if (noBrowser) Text("Nu există un browser disponibil.")
    }
}
