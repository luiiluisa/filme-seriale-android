package ro.pdm.filmeseriale.film.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import ro.pdm.filmeseriale.AppContainer
import ro.pdm.filmeseriale.film.data.FilmInput
import ro.pdm.filmeseriale.film.data.FilmLocation
import ro.pdm.filmeseriale.request
import ro.pdm.filmeseriale.requestMessage
import java.text.SimpleDateFormat
import java.util.Locale

data class FilmForm(
    val title: String = "",
    val kind: String = "film",
    val rating: String = "",
    val releaseDate: String = "",
    val watched: Boolean = false,
    val location: FilmLocation? = null,
)

class FilmViewModel(private val id: String?) : ViewModel() {
    var form by mutableStateOf(FilmForm())
    var ready by mutableStateOf(id == null)
        private set
    var pending by mutableStateOf(false)
        private set
    var completed by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var locating by mutableStateOf(false)
        private set
    var locationMessage by mutableStateOf<String?>(null)
        private set
    var selectedLocation by mutableStateOf<FilmLocation?>(null)
        private set

    init {
        load()
    }

    fun load() {
        val filmId = id ?: return
        if (pending) return
        pending = true
        error = null
        viewModelScope.launch {
            request { AppContainer.filmRepository.read(filmId) }
                .onSuccess {
                    form = FilmForm(it.title, it.kind, it.rating.toString(), it.releaseDate, it.watched, it.location)
                    ready = true
                }
                .onFailure { error = it.requestMessage() }
            pending = false
        }
    }

    fun save() {
        if (!ready || pending || completed || locating) return
        val rating = form.rating.replace(',', '.').toDoubleOrNull()
        val date = form.releaseDate.trim()
        val validDate = date.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) &&
            runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }.parse(date)
            }.isSuccess && date.take(4).toInt() >= 100

        error = when {
            form.title.isBlank() -> "Introdu titlul."
            rating == null || rating !in 1.0..5.0 -> "Nota trebuie să fie între 1 și 5."
            !validDate -> "Introdu o dată validă în formatul AAAA-LL-ZZ."
            else -> null
        }
        if (error != null || rating == null) return

        val input = FilmInput(form.title.trim(), form.kind, rating, date, form.watched, form.location)
        pending = true
        viewModelScope.launch {
            request { AppContainer.filmRepository.save(id, input) }
                .onSuccess { completed = true }
                .onFailure { error = it.requestMessage() }
            pending = false
        }
    }

    fun locate() {
        if (!ready || pending || completed || locating) return
        locating = true
        locationMessage = null
        viewModelScope.launch {
            try {
                val location = AppContainer.filmLocationSource.current()
                if (location != null) selectedLocation = location
                else locationMessage = "Locația nu este disponibilă. Activează locația și încearcă din nou."
            } catch (_: SecurityException) {
                locationDenied()
            } finally {
                locating = false
            }
        }
    }

    fun locationDenied() {
        locationMessage = "Permite accesul la locație pentru a o atașa titlului."
    }

    fun selectLocation(location: FilmLocation?) {
        selectedLocation = location
        locationMessage = null
    }

    fun saveLocation() {
        val location = selectedLocation ?: return
        form = form.copy(location = location)
    }

    fun delete() {
        val filmId = id ?: return
        if (!ready || pending || completed) return
        error = null
        pending = true
        viewModelScope.launch {
            request { AppContainer.filmRepository.delete(filmId) }
                .onSuccess { completed = true }
                .onFailure { error = it.requestMessage() }
            pending = false
        }
    }

    companion object {
        fun factory(id: String?) = viewModelFactory { initializer { FilmViewModel(id) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmScreen(id: String?, onClose: () -> Unit) {
    val model: FilmViewModel = viewModel(factory = FilmViewModel.factory(id))
    val form = model.form
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (AppContainer.filmLocationSource.hasPermission()) model.locate()
        else model.locationDenied()
    }
    LaunchedEffect(model.completed) { if (model.completed) onClose() }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Ștergi acest titlu?") },
            text = { Text("Titlul va fi eliminat din lista ta.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    model.delete()
                }) { Text("Șterge", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Anulează") }
            },
        )
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (id == null) "Adaugă un titlu" else "Editează titlul") },
            navigationIcon = { TextButton(onClick = onClose, enabled = !model.pending) { Text("Înapoi") } },
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (model.pending) LinearProgressIndicator(Modifier.fillMaxWidth())
            model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (!model.ready && !model.pending) {
                Button(onClick = model::load) { Text("Reîncearcă") }
            }
            if (model.ready) {
                val enabled = !model.pending && !model.completed && !model.locating
                OutlinedTextField(
                    form.title, { model.form = form.copy(title = it) }, Modifier.fillMaxWidth(),
                    enabled = enabled, label = { Text("Titlu") }, singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(form.kind == "film", { model.form = form.copy(kind = "film") },
                        label = { Text("Film") }, enabled = enabled)
                    FilterChip(form.kind == "serial", { model.form = form.copy(kind = "serial") },
                        label = { Text("Serial") }, enabled = enabled)
                }
                OutlinedTextField(
                    form.rating, { model.form = form.copy(rating = it) }, Modifier.fillMaxWidth(),
                    enabled = enabled, label = { Text("Notă (1–5)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    form.releaseDate, { model.form = form.copy(releaseDate = it) }, Modifier.fillMaxWidth(),
                    enabled = enabled, label = { Text("Data lansării (AAAA-LL-ZZ)") }, singleLine = true,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(form.watched, { model.form = form.copy(watched = it) }, enabled = enabled)
                    Text("Vizionat")
                }
                FilmLocationSection(
                    location = form.location,
                    selectedLocation = model.selectedLocation,
                    enabled = enabled,
                    locating = model.locating,
                    message = model.locationMessage,
                    onSelect = model::selectLocation,
                    onSaveLocation = model::saveLocation,
                    onLocate = {
                        if (AppContainer.filmLocationSource.hasPermission()) model.locate()
                        else locationPermission.launch(arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ))
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = model::save, enabled = enabled) { Text("Salvează") }
                    if (id != null) {
                        TextButton(onClick = { confirmDelete = true }, enabled = enabled) {
                            Text("Șterge", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}
