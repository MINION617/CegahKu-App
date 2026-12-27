package id.cegahku.app.ui.profile

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import id.cegahku.app.ui.components.SectionHeader
import id.cegahku.app.ui.theme.InkMuted

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale
import id.cegahku.app.R
import id.cegahku.app.data.AccountRepository
import id.cegahku.app.data.ConsultationRepository
import id.cegahku.app.data.model.Gender
import id.cegahku.app.data.tryServer
import id.cegahku.app.ui.account.ErrorText
import id.cegahku.app.ui.account.SignOutButton
import id.cegahku.app.ui.components.MutedText
import id.cegahku.app.ui.components.SoftCard
import id.cegahku.app.ui.home.fmt
import id.cegahku.app.ui.theme.CardWhite
import id.cegahku.app.ui.theme.SurfaceMuted
import id.cegahku.app.ui.theme.Blue
import id.cegahku.app.ui.theme.StatusAmber

@Composable
fun ProfileScreen() {
    val repo = ConsultationRepository
    // Data ibu diubah nakes di website dan tidak dikirim lewat real-time, jadi diambil lagi tiap Profil dibuka.
    LaunchedEffect(Unit) { tryServer { AccountRepository.load() } }
    val m = AccountRepository.mother ?: return
    val c = AccountRepository.child ?: return
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var shareError by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Text("Profil", style = MaterialTheme.typography.headlineMedium) }
        item { SectionHeader("Bagian ibu") }
        item {
            val rows = buildList<Pair<String, String>> {
                add("Tinggi badan" to measure(m.heightCm, "cm"))
                add("LILA" to measure(m.lilaCm, "cm"))
                add("Hb" to measure(m.hbGdl, "g/dL"))
                add("Penyakit" to (m.disease ?: "Tidak ada catatan"))
            }
            PersonCard(R.drawable.maskot_ibu, listOfNotNull("Ibu", m.phase?.label).joinToString(" · "), m.name, rows)
        }
        if (m.risks.isNotEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardWhite).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Faktor risiko yang dicatat tenaga kesehatan", color = StatusAmber, style = MaterialTheme.typography.labelLarge)
                    m.risks.forEach { r -> Text("• $r", style = MaterialTheme.typography.bodySmall) }
                    MutedText("Pantau pertumbuhan ${c.name} setiap bulan.")
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = InkMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                MutedText("Data ibu diisi dan diperbarui oleh ${m.recordedBy ?: "tenaga kesehatan"}. Ibu hanya bisa melihat, tidak bisa mengubah.")
            }
        }
        item { SectionHeader("Bagian anak") }
        item {
            PersonCard(
                R.drawable.maskot_anak, "Anak", c.name,
                listOf(
                    "Jenis kelamin" to if (c.gender == Gender.LakiLaki) "Laki-laki" else "Perempuan",
                    "Tanggal lahir" to c.birthDate.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("id-ID"))),
                    "Berat lahir" to measure(c.birthWeightKg, "kg"),
                    "Panjang lahir" to measure(c.birthLengthCm, "cm"),
                    "Usia kehamilan" to (c.gestationWeeks?.let { "$it minggu" } ?: NOT_FILLED),
                    "Batas pemantauan" to "5 tahun (${AccountRepository.MAX_CHILD_AGE_MONTHS} bulan)",
                ),
            )
        }
        item {
            SoftCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Bagikan data saat konsultasi", style = MaterialTheme.typography.titleSmall)
                        MutedText("Tenaga kesehatan yang Anda ajak bicara bisa melihat kurva pertumbuhan. Data lahir selalu terlihat.")
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = repo.shareData,
                        onCheckedChange = {
                            saving = true
                            scope.launch {
                                shareError = tryServer { repo.changeShareData(it) }
                                saving = false
                            }
                        },
                        enabled = !saving,
                        colors = SwitchDefaults.colors(checkedTrackColor = Blue),
                    )
                }
                ErrorText(shareError)
            }
        }
        item { SignOutButton() }
    }
}

private const val NOT_FILLED = "Belum diisi"

private fun measure(value: Double?, unit: String) = value?.let { "${fmt(it)} $unit" } ?: NOT_FILLED

@Composable
private fun PersonCard(@DrawableRes image: Int, role: String, name: String, rows: List<Pair<String, String>>) {
    SoftCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 84.dp, height = 112.dp).clip(RoundedCornerShape(18.dp)).background(SurfaceMuted), contentAlignment = Alignment.BottomCenter) {
                Image(painterResource(image), contentDescription = role, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(top = 8.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MutedText(role)
                Text(name, style = MaterialTheme.typography.titleMedium)
                rows.forEach { (k, v) ->
                    Row { MutedText("$k: "); Text(v, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        Spacer(Modifier.height(0.dp))
    }
}
