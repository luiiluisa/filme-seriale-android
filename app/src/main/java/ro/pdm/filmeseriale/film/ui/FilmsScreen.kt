package ro.pdm.filmeseriale.film.ui

import android.Manifest
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.work.WorkInfo
import java.util.Date
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import ro.pdm.filmeseriale.AppContainer
import ro.pdm.filmeseriale.auth.UserSession
import ro.pdm.filmeseriale.film.data.Film
import ro.pdm.filmeseriale.request
import ro.pdm.filmeseriale.requestMessage
import ro.pdm.filmeseriale.sync.FilmSyncWorker
import ro.pdm.filmeseriale.sync.SyncNotifications

class FilmsViewModel(private val session: UserSession) : ViewModel() {
    private val reloads = Channel<Unit>(Channel.CONFLATED)
    private val repository = AppContainer.filmRepository
    private val scheduler = AppContainer.syncScheduler
    val lastSync = AppContainer.preferences.lastSync(session.username)
    val work = scheduler.observe(session.username)
    var online by mutableStateOf(AppContainer.networkMonitor.currentStatus())
        private set
    var films by mutableStateOf<List<Film>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        syncInBackground()
        viewModelScope.launch {
            for (event in reloads) {
                loading = true
                error = null
                request { repository.refresh(session) }
                    .onFailure { error = it.requestMessage() }
                loading = false
            }
        }
        viewModelScope.launch {
            repository.observe(session.username).collect { films = it }
        }
        viewModelScope.launch {
            repository.changes(session).collect { loadFilms() }
        }
        viewModelScope.launch {
            AppContainer.networkMonitor.isOnline.collect { connected ->
                online = connected
            }
        }
    }

    fun loadFilms() {
        reloads.trySend(Unit)
    }

    fun syncInBackground() {
        scheduler.enqueue(session.username)
    }

    fun cancelSync() {
        scheduler.cancel(session.username)
    }

    companion object {
        fun factory(session: UserSession) = viewModelFactory { initializer { FilmsViewModel(session) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmsScreen(
    session: UserSession,
    onFilmClick: (String) -> Unit,
    onAdd: () -> Unit,
    onLogout: () -> Unit,
    model: FilmsViewModel = viewModel(factory = FilmsViewModel.factory(session)),
) {
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    val lastSync by model.lastSync.collectAsState(initial = null)
    val work by model.work.collectAsState(initial = null)
    LaunchedEffect(Unit) {
        if (!askedForNotifications && SyncNotifications.needsPermission(context)) {
            askedForNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Filme și seriale")
                        Text(session.username, style = MaterialTheme.typography.labelMedium)
                    }
                },
                actions = { TextButton(onClick = onLogout) { Text("Ieșire") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(text = { Text("Adaugă") }, icon = { Text("+") }, onClick = onAdd)
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(if (model.online) "Online" else "Offline · Date salvate pe telefon")
                lastSync?.let { timestamp ->
                    val date = Date(timestamp)
                    val formatted = DateFormat.getDateFormat(context).format(date) +
                        " " + DateFormat.getTimeFormat(context).format(date)
                    Text("Ultima sincronizare: $formatted", style = MaterialTheme.typography.bodySmall)
                }
                SyncJobStatus(work, model::syncInBackground, model::cancelSync)
            }
            if (model.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            val error = model.error
            if (error != null && model.online) {
                Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = model::loadFilms) { Text("Reîncearcă") }
            } else if (!model.loading && model.films.isEmpty()) {
                val emptyMessage = if (model.online) "Lista ta este goală. Adaugă un film sau un serial."
                else "Nu sunt titluri salvate. Conectează-te pentru a încărca lista."
                Text(emptyMessage, Modifier.padding(16.dp))
            }
            FilmList(model.films, onFilmClick)
        }
    }
}

@Composable
private fun SyncJobStatus(work: WorkInfo?, onStart: () -> Unit, onCancel: () -> Unit) {
    val description = when (work?.state) {
        WorkInfo.State.RUNNING -> work.progress.getString(FilmSyncWorker.PHASE) ?: "Se sincronizează…"
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> "Sincronizare în așteptare…"
        WorkInfo.State.SUCCEEDED -> "Sincronizare terminată · ${work.outputData.getInt(FilmSyncWorker.COUNT, 0)} titluri"
        WorkInfo.State.FAILED -> work.outputData.getString(FilmSyncWorker.ERROR) ?: "Sincronizarea a eșuat."
        WorkInfo.State.CANCELLED -> "Sincronizare anulată."
        null -> null
    }
    description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    if (work?.state == WorkInfo.State.RUNNING) {
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
    }
    if (work != null && !work.state.isFinished) {
        TextButton(onClick = onCancel) { Text("Anulează sincronizarea") }
    } else {
        TextButton(onClick = onStart) { Text("Sincronizează din nou") }
    }
}

@Composable
private fun FilmList(films: List<Film>, onFilmClick: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
        items(films, key = { it._id }) { film ->
            ListItem(
                headlineContent = { Text(film.title) },
                supportingContent = {
                    val kind = if (film.kind == "film") "Film" else "Serial"
                    val status = if (film.watched) "Vizionat" else "Nevizionat"
                    Text("$kind · ${film.rating}/5 · $status")
                },
                modifier = Modifier.clickable { onFilmClick(film._id) },
            )
            HorizontalDivider()
        }
    }
}
