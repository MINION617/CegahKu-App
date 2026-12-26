package id.cegahku.app.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.unit.dp
import id.cegahku.app.data.AccountRepository
import id.cegahku.app.data.model.Gender
import id.cegahku.app.data.tryServer
import id.cegahku.app.ui.components.MutedText
import id.cegahku.app.ui.sos.EmergencyCallButton
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Diisi sekali setelah mendaftar. Data lahir boleh kosong; rentangnya sama dengan batas di database. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChildFormScreen() {
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val oldest = today.minusMonths(AccountRepository.MAX_CHILD_AGE_MONTHS.toLong())
    var name by rememberSaveable { mutableStateOf("") }
    var birthDate by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var gender by rememberSaveable { mutableStateOf<Gender?>(null) }
    var weight by rememberSaveable { mutableStateOf("") }
    var length by rememberSaveable { mutableStateOf("") }
    var weeks by rememberSaveable { mutableStateOf("") }
    var pickDate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun submit() {
        val w = weight.replace(',', '.').toDoubleOrNull()
        val l = length.replace(',', '.').toDoubleOrNull()
        val g = weeks.toIntOrNull()
        val date = birthDate
        val sex = gender
        when {
            name.isBlank() -> error = "Isi nama anak."
            date == null -> error = "Pilih tanggal lahir."
            sex == null -> error = "Pilih jenis kelamin."
            weight.isNotBlank() && (w == null || w !in 0.3..8.0) -> error = "Isi berat lahir dalam kg, antara 0,3 dan 8."
            length.isNotBlank() && (l == null || l !in 20.0..70.0) -> error = "Isi panjang lahir antara 20 dan 70 cm."
            weeks.isNotBlank() && (g == null || g !in 20..45) -> error = "Isi usia kehamilan antara 20 dan 45 minggu."
            else -> scope.launch {
                busy = true
                error = tryServer { AccountRepository.addChild(name.trim(), date, sex, w, l, g) }
                busy = false
            }
        }
    }

    AccountPage("Data anak", "Dipakai untuk menghitung umur dan kurva pertumbuhan.") {
        FormField(name, { name = it }, "Nama anak", KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth()) {
            Text(birthDate?.let { "Lahir " + it.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("id-ID"))) } ?: "Pilih tanggal lahir")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = gender == Gender.LakiLaki, onClick = { gender = Gender.LakiLaki }, label = { Text("Laki-laki") })
            FilterChip(selected = gender == Gender.Perempuan, onClick = { gender = Gender.Perempuan }, label = { Text("Perempuan") })
        }
        MutedText("Data lahir ada di buku KIA. Kosongkan bila tidak tahu.")
        val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        FormField(weight, { weight = it }, "Berat lahir (kg)", decimal)
        FormField(length, { length = it }, "Panjang lahir (cm)", decimal)
        FormField(weeks, { weeks = it }, "Usia kehamilan saat lahir (minggu)", KeyboardOptions(keyboardType = KeyboardType.Number))
        ErrorText(error)
        Button(onClick = ::submit, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Menyimpan…" else "Simpan") }
        SignOutButton()
        EmergencyCallButton()
    }

    if (pickDate) {
        val state = rememberDatePickerState(
            yearRange = oldest.year..today.year,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis.toUtcDate() in oldest..today
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = { state.selectedDateMillis?.let { birthDate = it.toUtcDate() }; pickDate = false }) { Text("Pilih") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Batal") } },
        ) { DatePicker(state) }
    }
}

/** DatePicker selalu memakai tengah malam UTC. */
private fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
