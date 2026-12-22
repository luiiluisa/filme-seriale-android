package ro.pdm.filmeseriale.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import ro.pdm.filmeseriale.AppContainer
import ro.pdm.filmeseriale.request
import ro.pdm.filmeseriale.requestMessage

class LoginViewModel : ViewModel() {
    var pending by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun login(username: String, password: String) {
        if (pending) return
        pending = true
        error = null
        viewModelScope.launch {
            request { AppContainer.authRepository.login(username, password) }
                .onFailure { error = it.requestMessage() }
            pending = false
        }
    }
}

@Composable
fun LoginScreen(model: LoginViewModel = viewModel()) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Scaffold { padding ->
        Column(
            Modifier.padding(padding).padding(24.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Filme și seriale", style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(
                username, { username = it }, Modifier.fillMaxWidth(),
                label = { Text("Utilizator") }, singleLine = true,
            )
            OutlinedTextField(
                password, { password = it }, Modifier.fillMaxWidth(),
                label = { Text("Parolă") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = { model.login(username, password) },
                enabled = !model.pending && username.isNotBlank() && password.isNotEmpty(),
            ) {
                Text(if (model.pending) "Se conectează…" else "Autentificare")
            }
        }
    }
}
