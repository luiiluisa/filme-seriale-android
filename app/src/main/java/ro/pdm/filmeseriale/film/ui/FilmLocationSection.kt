package ro.pdm.filmeseriale.film.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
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

@Composable
fun FilmLocationSection(
    location: FilmLocation?,
    enabled: Boolean,
    locating: Boolean,
    message: String?,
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
    OutlinedButton(onClick = onLocate, enabled = enabled && !locating) {
        Text(if (locating) "Se caută locația…" else "Folosește locația telefonului")
    }
    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (location != null) {
        AnimatedLocation(visible = sensor != Proximity.NEAR) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    String.format(Locale.ROOT, "%.5f, %.5f", location.latitude, location.longitude),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { showMap = true }) { Text("Arată pe hartă") }
            }
        }
        if (showMap) {
            Dialog(onDismissRequest = { showMap = false }) {
                Surface(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Locația vizionării", style = MaterialTheme.typography.titleLarge)
                        AnimatedLocation(visible = sensor != Proximity.NEAR) {
                            ViewingMap(location)
                        }
                        if (sensor == Proximity.NEAR) {
                            Text("Îndepărtează telefonul pentru a vedea harta.")
                        }
                        TextButton(onClick = { showMap = false }, modifier = Modifier.align(Alignment.End)) {
                            Text("Închide")
                        }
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

