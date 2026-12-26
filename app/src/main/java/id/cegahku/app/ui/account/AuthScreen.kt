package id.cegahku.app.ui.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import id.cegahku.app.data.AccountRepository
import id.cegahku.app.data.tryServer
import id.cegahku.app.ui.components.MutedText
import id.cegahku.app.ui.sos.EmergencyCallButton
import kotlinx.coroutines.launch

/** Masuk dan daftar akun pasien. Akun nakes dibuat admin rumah sakit dan dipakai di website. */
@Composable
fun AuthScreen() {
    val scope = rememberCoroutineScope()
    var register by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var village by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun submit() {
        message = when {
            register && (name.isBlank() || village.isBlank() || address.isBlank()) -> "Isi nama, desa, dan alamat."
            register && phone.count { it.isDigit() } < 9 -> "Isi nomor HP yang bisa dihubungi."
            '@' !in email -> "Isi alamat email yang benar."
            password.length < 6 -> "Kata sandi minimal 6 karakter."
            else -> null
        }
        if (message != null) return
        scope.launch {
            busy = true
            var needsConfirmation = false
            message = tryServer {
                if (register) {
                    needsConfirmation = !AccountRepository.signUp(name.trim(), phone.trim(), village.trim(), address.trim(), email.trim(), password)
                } else {
                    AccountRepository.signIn(email.trim(), password)
                }
            }
            if (needsConfirmation) {
                register = false
                message = "Akun dibuat. Buka tautan konfirmasi di email Anda, lalu masuk."
            }
            busy = false
        }
    }

    AccountPage(
        title = if (register) "Daftar CegahKu" else "Masuk CegahKu",
        subtitle = "Untuk ibu dan orang tua anak usia 0 sampai 5 tahun.",
    ) {
        if (register) {
            val words = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
            FormField(name, { name = it }, "Nama lengkap ibu", words)
            FormField(phone, { phone = it }, "Nomor HP", KeyboardOptions(keyboardType = KeyboardType.Phone))
            FormField(village, { village = it }, "Desa", words)
            FormField(address, { address = it }, "Alamat lengkap", words)
            MutedText("Nomor HP dan alamat dipakai rumah sakit saat Anda menekan SOS.")
        }
        FormField(email, { email = it }, "Email", KeyboardOptions(keyboardType = KeyboardType.Email))
        FormField(password, { password = it }, "Kata sandi", KeyboardOptions(keyboardType = KeyboardType.Password), PasswordVisualTransformation())
        ErrorText(message)
        Button(onClick = ::submit, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Memproses…" else if (register) "Daftar" else "Masuk")
        }
        TextButton(onClick = { register = !register; message = null }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (register) "Sudah punya akun? Masuk" else "Belum punya akun? Daftar")
        }
        EmergencyCallButton()
    }
}
