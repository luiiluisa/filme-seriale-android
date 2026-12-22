package ro.pdm.filmeseriale.film.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import ro.pdm.filmeseriale.film.data.FilmLocation
import ro.pdm.filmeseriale.film.location.Proximity
import ro.pdm.filmeseriale.film.location.ProximitySensorMonitor
import java.util.Locale

private val defaultMapCenter = FilmLocation(46.77120, 23.58990)

@Composable
fun FilmLocationSection(
    location: FilmLocation?,
    selectedLocation: FilmLocation?,
    enabled: Boolean,
    locating: Boolean,
    message: String?,
    onSelect: (FilmLocation?) -> Unit,
    onSaveLocation: () -> Unit,
    onLocate: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val monitor = remember(context) { ProximitySensorMonitor(context) }
    val sensor by remember(monitor, lifecycle) { monitor.state.flowWithLifecycle(lifecycle) }
        .collectAsState(initial = Proximity.FAR)
    var showMap by rememberSaveable { mutableStateOf(false) }

    Text("Locația vizionării", style = MaterialTheme.typography.titleMedium)
    Text(
        when (sensor) {
            Proximity.NEAR -> "Proximitate: aproape · Locație ascunsă"
            Proximity.FAR -> "Proximitate: departe"
            Proximity.UNAVAILABLE -> "Senzor de proximitate indisponibil"
        },
        style = MaterialTheme.typography.bodySmall,
    )
    AnimatedLocation(visible = sensor != Proximity.NEAR) {
        Column {
            if (location != null) {
                Text(
                    String.format(Locale.ROOT, "%.5f, %.5f", location.latitude, location.longitude),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TextButton(
                enabled = enabled,
                onClick = {
                    onSelect(location)
                    showMap = true
                },
            ) { Text("Arată pe hartă") }
        }
    }
    if (showMap) {
        Dialog(onDismissRequest = { if (!locating) showMap = false }) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Text("Locația vizionării", style = MaterialTheme.typography.titleLarge)
                    AnimatedLocation(visible = sensor != Proximity.NEAR) {
                        Column {
                            Text("Atinge harta pentru a alege un punct.")
                            ViewingMap(
                                location = selectedLocation ?: defaultMapCenter,
                                showPin = selectedLocation != null,
                                onPick = { if (!locating) onSelect(it) },
                            )
                            OutlinedButton(onClick = onLocate, enabled = !locating) {
                                Text(if (locating) "Se caută locația…" else "Folosește locația telefonului")
                            }
                            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            Button(
                                enabled = selectedLocation != null && !locating,
                                onClick = {
                                    onSaveLocation()
                                    showMap = false
                                },
                            ) { Text("Salvează această locație") }
                        }
                    }
                    if (sensor == Proximity.NEAR) {
                        Text("Îndepărtează telefonul pentru a vedea harta.")
                    }
                    TextButton(onClick = { showMap = false }, enabled = !locating, modifier = Modifier.align(Alignment.End)) {
                        Text("Închide")
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedLocation(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(420)) + expandVertically(tween(420)),
        exit = fadeOut(tween(420)) + shrinkVertically(tween(420)),
    ) { content() }
}

