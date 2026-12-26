package id.cegahku.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.cegahku.app.data.model.AnswerLevel
import id.cegahku.app.data.model.CheckQuestion
import id.cegahku.app.data.model.Consultation
import id.cegahku.app.data.model.ConsultationStatus
import id.cegahku.app.data.model.HealthWorker
import id.cegahku.app.data.model.Message
import id.cegahku.app.data.model.MotherPhase
import id.cegahku.app.data.model.Recommendation
import id.cegahku.app.domain.GrowthStatus
import id.cegahku.app.domain.WhoGrowthCalculator
import id.cegahku.app.domain.status
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Konsultasi masih simulasi di dalam aplikasi sampai kirim_cek dan chat disambungkan ke Supabase.
 * Akun, data ibu, anak, pengukuran, dan daftar nakes sudah asli: lihat AccountRepository.
 *
 * Alur yang dipakai (sesuai arahan dosen):
 * pasien mengisi cek gejala dan asupan -> sistem pendukung keputusan di website tenaga kesehatan menghitung
 * -> nakes meninjau dan mengirim rekomendasi -> baru chat terbuka. Pasien hanya menerima teks rekomendasi.
 */
object DemoRepository {

    var shareDataInConsultation by mutableStateOf(true)

    /** Pertanyaan yang dijawab orang tua. Id sama dengan variabel di basis aturan website. */
    val checkQuestions = listOf(
        CheckQuestion("P1", "Gejala dan riwayat penyakit anak", "Anak sering diare dalam beberapa bulan terakhir"),
        CheckQuestion("P2", "Gejala dan riwayat penyakit anak", "Anak sering batuk pilek atau ISPA berulang"),
        CheckQuestion("P3", "Gejala dan riwayat penyakit anak", "Anak pernah cacingan"),
        CheckQuestion("L1", "Lingkungan rumah", "Air minum atau jamban di rumah belum layak"),
        CheckQuestion("G1", "Asupan makan anak", "Anak tidak mendapat ASI saja pada 6 bulan pertama"),
        CheckQuestion("G2", "Asupan makan anak", "Anak makan kurang dari 3 kali sehari"),
        CheckQuestion("G3", "Asupan makan anak", "Lauk hewani (telur, ikan, ayam, daging) kurang dari sekali sehari"),
        CheckQuestion("G4", "Asupan makan anak", "Makanan anak kurang beragam (kurang dari 5 kelompok pangan)"),
        CheckQuestion("G5", "Asupan makan anak", "Nafsu makan anak rendah atau susah makan"),
    )

    val consultations = mutableStateListOf<Consultation>()

    private fun nowText() = LocalTime.now().format(DateTimeFormatter.ofPattern("HH.mm"))

    /** Dipanggil saat keluar supaya percakapan akun lama tidak terlihat akun berikutnya. */
    fun clear() = consultations.clear()

    fun findConsultation(id: String): Consultation? = consultations.firstOrNull { it.id == id }

    /** Percakapan yang sudah terbuka (rekomendasi sudah diterima) dengan tenaga kesehatan ini. */
    fun openConsultationFor(worker: HealthWorker): Consultation? =
        consultations.firstOrNull { it.worker.id == worker.id && it.status != ConsultationStatus.Selesai && it.recommendation != null }

    /** Pesan hanya bisa dikirim setelah tenaga kesehatan mengirim rekomendasi. */
    fun sendMessage(consultationId: String, text: String) {
        val c = findConsultation(consultationId) ?: return
        if (c.locked) return
        c.messages.add(Message(true, text, nowText()))
        c.status = ConsultationStatus.Menunggu
    }

    /** Null bila belum ada tenaga kesehatan. Chat terkunci sampai rekomendasi diterima. */
    fun submitCheck(answers: Map<String, AnswerLevel>, note: String): String? {
        val worker = AccountRepository.workers.firstOrNull { it.online } ?: AccountRepository.workers.firstOrNull() ?: return null
        val id = "k-" + System.currentTimeMillis()
        val messages = mutableStateListOf<Message>()
        if (note.isNotBlank()) messages.add(Message(true, note.trim(), nowText()))
        val topic = if (note.isBlank()) "Cek gejala dan asupan" else note.trim().take(40)
        consultations.add(0, Consultation(id, worker, topic, messages, ConsultationStatus.Ditinjau, answers))
        return id
    }

    /** Rekomendasi terbaru dulu. Hanya teks dan pengirimnya, tanpa skor atau kategori risiko. */
    fun recommendations(): List<Pair<Consultation, Recommendation>> =
        consultations.mapNotNull { c -> c.recommendation?.let { rec -> c to rec } }

    /**
     * Khusus prototipe: meniru tenaga kesehatan yang meninjau hasil di website lalu mengirim rekomendasi.
     * Di sistem sungguhan rekomendasi datang dari website tenaga kesehatan (Supabase), bukan dari sini.
     */
    fun simulateRecommendation(consultationId: String) {
        val c = findConsultation(consultationId) ?: return
        if (c.recommendation != null) return
        c.recommendation = draftRecommendation(c)
        c.status = ConsultationStatus.Dibalas
        c.messages.add(Message(false, "Rekomendasi sudah saya kirim. Silakan tanya di sini kalau ada yang kurang jelas.", nowText()))
    }

    private fun level(c: Consultation, id: String): Double = c.answers[id]?.cf ?: 0.0

    private fun draftRecommendation(c: Consultation): Recommendation {
        val points = mutableListOf<String>()
        val titles = mutableListOf<String>()

        if (listOf("G2", "G3", "G4", "G5").any { level(c, it) > 0.0 }) {
            titles.add("Perbaiki asupan makan anak")
            points.add("Beri protein hewani (telur, ikan, hati ayam, daging) setiap hari. Atur makan 3 kali utama dan 2 kali selingan, dan tambah ragam pangan sampai 5 kelompok atau lebih.")
        }
        if (listOf("P1", "P2", "P3", "L1").any { level(c, it) > 0.0 }) {
            titles.add("Jaga kebersihan dan kesehatan anak")
            points.add("Cuci tangan dengan sabun, pakai air bersih dan jamban sehat. Saat anak sakit tetap beri makan sedikit-sedikit tapi sering, dan periksakan ke puskesmas bila diare atau batuk tidak membaik.")
        }
        if (AccountRepository.growth.lastOrNull()?.status == GrowthStatus.PerluPerhatian) {
            titles.add("Periksakan anak ke puskesmas")
            points.add("Sebaiknya anak diperiksa langsung di puskesmas atau rumah sakit. Tenaga kesehatan akan membantu bila perlu rujukan.")
        } else if (WhoGrowthCalculator.isSlowing(AccountRepository.growth)) {
            titles.add("Pantau pertumbuhan lebih dekat")
            points.add("Timbang dan ukur panjang badan anak tiap bulan di posyandu supaya pertumbuhannya terpantau lebih dekat.")
        }
        if (points.isEmpty()) {
            titles.add("Pertumbuhan sesuai, lanjutkan")
            points.add("Pertumbuhan anak sesuai. Lanjutkan makan beragam dan ukur anak tiap bulan.")
        }
        val mother = AccountRepository.mother
        val motherAdvice =
            when (mother?.phase) {
                MotherPhase.Hamil -> "Selama hamil tambah porsi makan dan lauk protein (telur, ikan, tempe), makan sayur dan buah, dan minum tablet tambah darah sesuai anjuran."
                MotherPhase.Nifas -> "Masa nifas butuh makan lebih sering dengan protein dan zat besi (hati ayam, telur, sayur hijau) serta cukup minum."
                MotherPhase.Menyusui -> "Saat menyusui, tambah porsi makan, protein, dan sayur hijau, minum cukup, dan minum tablet tambah darah sesuai anjuran bidan atau dokter."
                null -> null
            }
        motherAdvice?.let { points.add(it) }
        val body = "Ibu ${mother?.name?.substringBefore(" ")}, berikut saran untuk ${AccountRepository.child?.name}:\n" + points.joinToString("\n") { "• $it" }
        return Recommendation(titles.first(), body, c.worker.name, c.worker.role, "Hari ini")
    }
}
