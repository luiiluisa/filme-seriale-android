package ro.pdm.filmeseriale

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.compose.*
import kotlinx.coroutines.launch
import ro.pdm.filmeseriale.auth.LoginScreen
import ro.pdm.filmeseriale.film.ui.FilmScreen
import ro.pdm.filmeseriale.film.ui.FilmsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { FilmsNavHost() } }
    }
}

@Composable
private fun FilmsNavHost() {
    val restoredSession by AppContainer.authRepository.session.collectAsState(initial = null)
    val session = restoredSession
    if (session == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    val scope = rememberCoroutineScope()
    // Each session owns its navigation stack and ViewModels.
    key(session) {
        val nav = rememberNavController()
        NavHost(nav, startDestination = if (session.isAuthenticated) "films" else "login") {
            composable("login") { LoginScreen() }
            composable("films") {
                FilmsScreen(
                    session = session,
                    onFilmClick = { nav.navigate("films/$it") },
                    onAdd = { nav.navigate("new-film") },
                    onLogout = {
                        scope.launch {
                            AppContainer.authRepository.logout()
                            AppContainer.syncScheduler.cancel(session.username)
                        }
                    },
                )
            }
            composable("films/{id}") { entry ->
                FilmScreen(entry.arguments?.getString("id"), onClose = { nav.popBackStack() })
            }
            composable("new-film") {
                FilmScreen(null, onClose = { nav.popBackStack() })
            }
        }
    }
}
