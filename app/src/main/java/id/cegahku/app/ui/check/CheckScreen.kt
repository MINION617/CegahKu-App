package id.cegahku.app.ui.check

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.cegahku.app.data.AccountRepository
import id.cegahku.app.data.ConsultationRepository
import id.cegahku.app.data.model.AnswerLevel
import id.cegahku.app.data.model.CheckQuestion
import id.cegahku.app.data.tryServer
import id.cegahku.app.ui.account.ErrorText
import id.cegahku.app.ui.components.MutedText
import id.cegahku.app.ui.components.SoftCard
import id.cegahku.app.ui.theme.AppBackground
import id.cegahku.app.ui.theme.Blue
import id.cegahku.app.ui.theme.BlueDark
import id.cegahku.app.ui.theme.BlueSoft
import id.cegahku.app.ui.theme.CardWhite
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Cek gejala dan asupan: orang tua menjawab pertanyaan tentang gejala, riwayat penyakit, lingkungan, dan asupan makan anak.
 * Data ibu (tinggi, LILA, Hb, penyakit, risiko) tidak diisi di sini karena diisi tenaga kesehatan.
 * Jawaban dikirim ke tenaga kesehatan; hasilnya berupa rekomendasi, bukan diagnosis.
 */
@Composable
fun CheckScreen(onBack: () -> Unit, onSubmitted: (String) -> Unit) {
    val repo = ConsultationRepository
    val child = AccountRepository.child ?: return
    val hasWorker = AccountRepository.workers.isNotEmpty()
    val answers = remember { mutableStateMapOf<String, AnswerLevel>() }
    var note by remember { mutableStateOf("") }
    var questions by remember { mutableStateOf<List<CheckQuestion>>(emptyList()) }
    var attempt by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    // Tetap sama saat dikirim ulang, jadi sinyal yang putus tidak membuat konsultasi ganda.
    val clientId = rememberSaveable { UUID.randomUUID().toString() }
    val scope = rememberCoroutineScope()
    val total = questions.size

    LaunchedEffect(attempt) { error = tryServer { questions = repo.questions() } }

    Column(Modifier.fillMaxSize().background(AppBackground).windowInsetsPadding(WindowInsets.statusBars).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali") }
            Text("Cek gejala dan asupan", style = MaterialTheme.typography.titleMedium)
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SoftCard(Modifier.fillMaxWidth()) {
                    Text("Untuk ${child.name} · ${child.ageMonths} bulan", style = MaterialTheme.typography.titleSmall)
                    MutedText("Jawaban dikirim ke tenaga kesehatan untuk ditinjau. Setelah rekomendasi diterima, chat dengan tenaga kesehatan terbuka.")
                    MutedText(
                        if (repo.shareData) "Kurva pertumbuhan ${child.name} ikut dibagikan. Bisa diubah di Profil."
                        else "Kurva pertumbuhan ${child.name} tidak dibagikan. Bisa diubah di Profil.",
                    )
                    MutedText("Data ibu (tinggi, LILA, Hb, penyakit) diisi oleh tenaga kesehatan, jadi tidak perlu Anda isi.")
                }
            }
            questions.groupBy { it.group }.forEach { (group, items) ->
                item(key = "group-$group") {
                    Text(group, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                }
                items(items, key = { it.id }) { q ->
                    QuestionCard(text = q.text, selected = answers[q.id], onSelect = { answers[q.id] = it })
                }
            }
            item {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(MAX_NOTE) },
                    label = { Text("Keluhan lain (boleh dikosongkan)") },
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CardWhite,
                        unfocusedContainerColor = CardWhite,
                        focusedBorderColor = Blue,
                        unfocusedBorderColor = BlueSoft,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4,
                )
            }
        }
        Column(
            Modifier.fillMaxWidth().background(CardWhite).navigationBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ErrorText(error)
            if (questions.isEmpty()) {
                Button(onClick = { attempt++ }, enabled = error != null, modifier = Modifier.fillMaxWidth()) {
                    Text(if (error != null) "Coba lagi" else "Memuat pertanyaan…")
                }
            } else {
                Button(
                    onClick = {
                        sending = true
                        scope.launch {
                            var id = ""
                            error = tryServer { id = repo.submitCheck(child.id, answers.toMap(), note.trim(), clientId) }
                            sending = false
                            if (error == null) onSubmitted(id)
                        }
                    },
                    enabled = answers.size == total && hasWorker && !sending,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            sending -> "Mengirim…"
                            answers.size == total -> "Kirim ke tenaga kesehatan"
                            else -> "Jawab semua pertanyaan (${answers.size}/$total)"
                        },
                    )
                }
            }
            if (!hasWorker) MutedText("Belum ada tenaga kesehatan yang aktif, jadi cek belum bisa dikirim.")
            MutedText("Hasilnya berupa rekomendasi dari tenaga kesehatan, bukan diagnosis.")
        }
    }
}

/** Keluhan jadi pesan pertama di chat, dan database membatasi satu pesan 4000 huruf. */
private const val MAX_NOTE = 4000

@Composable
private fun QuestionCard(text: String, selected: AnswerLevel?, onSelect: (AnswerLevel) -> Unit) {
    SoftCard(Modifier.fillMaxWidth()) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnswerLevel.values().forEach { level ->
                val on = selected == level
                Surface(shape = RoundedCornerShape(12.dp), color = if (on) Blue else BlueSoft, onClick = { onSelect(level) }) {
                    Text(
                        level.label,
                        color = if (on) CardWhite else BlueDark,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
