package id.cegahku.app.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import id.cegahku.app.data.AccountRepository
import id.cegahku.app.data.ConsultationRepository
import id.cegahku.app.data.supabase
import id.cegahku.app.data.supabaseConfigured
import id.cegahku.app.data.tryServer
import id.cegahku.app.ui.components.MutedText
import id.cegahku.app.ui.components.SoftCard
import id.cegahku.app.ui.sos.EmergencyCallButton
import id.cegahku.app.ui.theme.AppBackground
import id.cegahku.app.ui.theme.SosRed
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.launch

/** Menentukan layar pertama: masuk atau daftar, isi data anak, atau isi aplikasi. */
@Composable
fun AccountGate(content: @Composable () -> Unit) {
    if (!supabaseConfigured) {
        AccountPage("Supabase belum diatur") {
            Text("Isi SUPABASE_URL dan SUPABASE_KEY di local.properties, lalu build ulang.")
        }
        return
    }
    val session by supabase.auth.sessionStatus.collectAsState()
    when (session) {
        SessionStatus.Initializing -> LoadingPage()
        is SessionStatus.NotAuthenticated -> {
            LaunchedEffect(Unit) {
                AccountRepository.clear()
                ConsultationRepository.clear()
            }
            AuthScreen()
        }
        // RefreshFailure = internet putus saat memperbarui sesi. Pengguna tetap masuk.
        is SessionStatus.Authenticated, is SessionStatus.RefreshFailure -> SignedIn(content)
    }
}

@Composable
private fun SignedIn(content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    // Dimuat ulang tiap aplikasi dibuka lagi, karena data ibu bisa baru saja diubah nakes.
    LifecycleResumeEffect(attempt) {
        val job = scope.launch {
            error = tryServer {
                AccountRepository.load()
                ConsultationRepository.load()
            }
            // Tetap didengarkan saat internet putus, supaya data menyusul begitu tersambung lagi.
            if (AccountRepository.mother != null) tryServer { ConsultationRepository.listen() }
        }
        onPauseOrDispose { job.cancel() }
    }

    when {
        AccountRepository.mother != null && AccountRepository.child != null -> content()
        AccountRepository.mother != null -> ChildFormScreen()
        error != null -> AccountPage("Data belum bisa dimuat") {
            Text(error.orEmpty())
            Button(onClick = { error = null; attempt++ }, modifier = Modifier.fillMaxWidth()) { Text("Coba lagi") }
            SignOutButton()
            EmergencyCallButton()
        }
        else -> LoadingPage()
    }
}

@Composable
fun SignOutButton() {
    val scope = rememberCoroutineScope()
    OutlinedButton(onClick = { scope.launch { AccountRepository.signOut() } }, modifier = Modifier.fillMaxWidth()) { Text("Keluar") }
}

@Composable
private fun LoadingPage() {
    Box(Modifier.fillMaxSize().background(AppBackground), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/** Kerangka layar di luar navigasi utama: judul dan satu kartu isi. */
@Composable
internal fun AccountPage(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(AppBackground).safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        subtitle?.let { MutedText(it) }
        SoftCard(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = keyboardOptions, visualTransformation = visualTransformation, modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun ErrorText(text: String?) {
    text?.let { Text(it, color = SosRed, style = MaterialTheme.typography.bodySmall) }
}
