package id.cegahku.app.ui.growth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import id.cegahku.app.data.AccountRepository
import id.cegahku.app.data.model.GrowthRecord
import id.cegahku.app.data.tryServer
import id.cegahku.app.domain.GrowthStatus
import id.cegahku.app.domain.WhoGrowthCalculator
import id.cegahku.app.domain.status
import id.cegahku.app.ui.components.GrowthChart
import id.cegahku.app.ui.components.MascotPose
import id.cegahku.app.ui.components.MascotStage
import id.cegahku.app.ui.components.MutedText
import id.cegahku.app.ui.components.SoftCard
import id.cegahku.app.ui.components.StatusChip
import id.cegahku.app.ui.home.fmt
import id.cegahku.app.ui.theme.SosRed
import id.cegahku.app.ui.theme.StatusAmber
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GrowthScreen(onConsult: () -> Unit) {
    val repo = AccountRepository
    val child = repo.child ?: return
    val records = repo.growth
    val latest = records.lastOrNull()
    val status = latest?.status
    val thisMonth = repo.thisMonth()
    val slowing = WhoGrowthCalculator.isSlowing(records)

    var showDialog by remember { mutableStateOf(false) }
    var justMeasured by remember { mutableStateOf(false) }
    LaunchedEffect(justMeasured) {
        if (justMeasured) { delay(3500); justMeasured = false }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column {
                Text("Pertumbuhan ${child.name}", style = MaterialTheme.typography.headlineMedium)
                MutedText("Tinggi dan berat badan menurut umur, standar WHO. Dipantau sampai usia 5 tahun.")
                if (!repo.canAddGrowth()) {
                    MutedText("Anak sudah mencapai batas pemantauan aplikasi (${AccountRepository.MAX_CHILD_AGE_MONTHS} bulan).")
                }
            }
        }
        item {
            SoftCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (status != null) StatusChip(status)
                        Text(status?.friendly ?: if (latest == null) "Belum ada pengukuran" else "Status belum bisa dihitung", style = MaterialTheme.typography.titleMedium)
                        if (latest != null) {
                            Text("${fmt(latest.heightCm)} cm · ${fmt(latest.weightKg)} kg · ${latest.ageMonths} bulan", style = MaterialTheme.typography.bodyMedium)
                            if (status == null) MutedText("Standar WHO untuk umur ini belum tersedia. Tanyakan hasil ukur ke tenaga kesehatan.")
                        }
                        if (slowing) {
                            Text("Kurva melambat dua bulan berturut-turut.", color = StatusAmber, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    MascotStage(
                        pose = if (justMeasured) MascotPose.Ukur else MascotPose.forStatus(status),
                        playIntro = false,
                        modifier = Modifier.width(130.dp).height(170.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { showDialog = true }, enabled = repo.canAddGrowth(), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (thisMonth == null) "Catat bulan ini" else "Ubah bulan ini")
                    }
                    if (status == GrowthStatus.PerluPerhatian) {
                        Button(
                            onClick = onConsult,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SosRed),
                        ) { Text("Cek gejala dan asupan") }
                    }
                }
            }
        }
        item {
            SoftCard(Modifier.fillMaxWidth()) {
                Text("Kurva z-score", style = MaterialTheme.typography.titleSmall)
                if (records.any { it.zHeightForAge != null }) GrowthChart(records, Modifier.fillMaxWidth().height(200.dp))
                else MutedText("Kurva muncul setelah ada pengukuran yang bisa dihitung.")
                MutedText("Kurva ini menunjukkan tren tinggi badan. Penilaian dan rekomendasi diberikan oleh tenaga kesehatan.")
            }
        }
        item { Text("Riwayat pengukuran", style = MaterialTheme.typography.titleMedium) }
        items(records.reversed()) { r ->
            SoftCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Bulan ke-${r.ageMonths}", style = MaterialTheme.typography.titleSmall)
                        MutedText("${fmt(r.heightCm)} cm · ${fmt(r.weightKg)} kg" + r.zHeightForAge?.let { " · z ${fmt(it)}" }.orEmpty())
                    }
                    r.status?.let { StatusChip(it) }
                }
            }
        }
    }

    if (showDialog) {
        MeasureDialog(
            existing = thisMonth,
            onDismiss = { showDialog = false },
            onSaved = {
                showDialog = false
                justMeasured = true
            },
        )
    }
}

@Composable
private fun MeasureDialog(existing: GrowthRecord?, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var weight by remember { mutableStateOf(existing?.let { fmt(it.weightKg) }.orEmpty()) }
    var height by remember { mutableStateOf(existing?.let { fmt(it.heightCm) }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Catat pertumbuhan" else "Ubah pengukuran bulan ini") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = height, onValueChange = { height = it; error = null },
                    label = { Text("Tinggi / panjang (cm)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = weight, onValueChange = { weight = it; error = null },
                    label = { Text("Berat (kg)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                error?.let { Text(it, color = SosRed, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                val h = height.replace(',', '.').toDoubleOrNull()
                val w = weight.replace(',', '.').toDoubleOrNull()
                when {
                    h == null || h !in 40.0..130.0 -> error = "Isi tinggi antara 40 dan 130 cm."
                    w == null || w !in 2.0..30.0 -> error = "Isi berat antara 2 dan 30 kg."
                    else -> scope.launch {
                        saving = true
                        error = tryServer { AccountRepository.saveGrowth(w, h) }
                        saving = false
                        if (error == null) onSaved()
                    }
                }
            }) { Text(if (saving) "Menyimpan…" else "Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
