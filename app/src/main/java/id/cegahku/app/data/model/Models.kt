package id.cegahku.app.data.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import java.time.LocalDate
import java.time.Period

enum class Gender { LakiLaki, Perempuan }

enum class MotherPhase(val label: String) { Hamil("Hamil"), Nifas("Nifas"), Menyusui("Menyusui") }

/** Data ibu diisi dan diperbarui oleh tenaga kesehatan. Ibu hanya bisa melihat. Null = belum diisi. */
data class Mother(
    val name: String,
    val heightCm: Double?,
    val lilaCm: Double?,
    val phase: MotherPhase?,
    val hbGdl: Double?,
    val disease: String?,
    val recordedBy: String?,
) {
    /** Batasnya sama dengan variabel I1 sampai I3 di basis aturan. */
    val risks: List<String> = buildList {
        if (heightCm != null && heightCm < 150) add("Tinggi ibu kurang dari 150 cm")
        if (lilaCm != null && lilaCm < 23.5) add("LILA kurang dari 23,5 cm")
        if (hbGdl != null && hbGdl < 11) add("Hb kurang dari 11 g/dL (anemia)")
    }
}

data class Child(
    val id: String,
    val name: String,
    val gender: Gender,
    val birthDate: LocalDate,
    val birthWeightKg: Double?,
    val birthLengthCm: Double?,
    val gestationWeeks: Int?,
) {
    val ageMonths: Int get() = Period.between(birthDate, LocalDate.now()).toTotalMonths().toInt()
}

/** Satu kali pengukuran bulanan. zHeightForAge null bila standar WHO untuk umur itu belum tersedia. */
data class GrowthRecord(
    val id: String,
    val ageMonths: Int,
    val weightKg: Double,
    val heightCm: Double,
    val zHeightForAge: Double?,
)

data class HealthWorker(
    val id: String,
    val name: String,
    val role: String,
    val online: Boolean,
) {
    val initials: String get() = initialsOf(name)
}

/** Inisial dari dua kata pertama, tanpa gelar seperti "dr.". */
fun initialsOf(name: String): String =
    name.split(" ").filter { it.isNotBlank() && !it.endsWith(".") }.take(2).joinToString("") { it.take(1).uppercase() }

data class Message(
    val fromMe: Boolean,
    val text: String,
    val time: String,
)

/** Tingkat jawaban pada cek gejala dan asupan. Nilai keyakinan (cf) dipakai sistem pendukung keputusan di sisi tenaga kesehatan. */
enum class AnswerLevel(val label: String, val cf: Double) {
    Tidak("Tidak", 0.0),
    Kadang("Kadang", 0.4),
    Ya("Ya", 1.0),
}

data class CheckQuestion(val id: String, val group: String, val text: String)

/** Rekomendasi yang dikirim tenaga kesehatan setelah meninjau hasil. Pasien tidak menerima skor atau kategori risiko. */
data class Recommendation(
    val title: String,
    val text: String,
    val byName: String,
    val byRole: String,
    val date: String,
)

enum class ConsultationStatus(val label: String) {
    Ditinjau("Menunggu tinjauan nakes"),
    Menunggu("Menunggu balasan"),
    Dibalas("Sudah dibalas"),
    Selesai("Selesai"),
}

class Consultation(
    val id: String,
    val worker: HealthWorker,
    val topic: String,
    val messages: SnapshotStateList<Message>,
    status: ConsultationStatus,
    val answers: Map<String, AnswerLevel> = emptyMap(),
    recommendation: Recommendation? = null,
) {
    /** Disimpan sebagai state supaya layar ikut berubah saat status berganti. */
    var status by mutableStateOf(status)
    var recommendation by mutableStateOf(recommendation)

    /** Chat terkunci sampai tenaga kesehatan mengirim rekomendasi. */
    val locked: Boolean get() = status == ConsultationStatus.Ditinjau
}
