package id.cegahku.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.cegahku.app.data.model.AnswerLevel
import id.cegahku.app.data.model.CheckQuestion
import id.cegahku.app.data.model.Consultation
import id.cegahku.app.data.model.ConsultationStatus
import id.cegahku.app.data.model.HealthWorker
import id.cegahku.app.data.model.Message
import id.cegahku.app.data.model.Recommendation
import id.cegahku.app.data.model.SosAlert
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Konsultasi, chat, dan SOS dari Supabase.
 *
 * Alur yang dipakai (sesuai arahan dosen):
 * pasien mengisi cek gejala dan asupan -> SPK dihitung di database, hasilnya hanya terlihat tenaga kesehatan
 * -> nakes meninjau dan mengirim rekomendasi -> baru chat terbuka. Pasien hanya menerima teks rekomendasi.
 */
object ConsultationRepository {

    /** Terbaru dulu. */
    var consultations by mutableStateOf<List<Consultation>>(emptyList())
        private set

    /** SOS terakhir akun ini, termasuk yang sudah selesai. */
    var sos by mutableStateOf<SosAlert?>(null)
        private set

    /** Disimpan di akun, jadi pilihan ini tidak kembali ke awal saat aplikasi dibuka lagi. */
    var shareData by mutableStateOf(true)
        private set

    private val loading = Mutex()

    /** Dipanggil saat keluar supaya percakapan akun lama tidak terlihat akun berikutnya. */
    fun clear() {
        consultations = emptyList()
        sos = null
        shareData = true
    }

    // Bergantian, supaya jawaban server yang lama tidak menimpa yang lebih baru.
    suspend fun load() = loading.withLock {
        val user = supabase.auth.currentUserOrNull() ?: error("Belum masuk")
        shareData = user.userMetadata?.get(SHARE_KEY)?.jsonPrimitive?.booleanOrNull ?: true
        // shortcut: seluruh isi chat dimuat ulang tiap ada perubahan, ambil per halaman bila satu akun punya ratusan pesan.
        consultations = supabase.from("konsultasi").select(CONSULTATION_COLUMNS) { order("masuk", Order.DESCENDING) }
            .decodeList<ConsultationRow>().map { it.toConsultation(user.id) }
        sos = supabase.from("sos").select(SOS_COLUMNS) {
            order("waktu", Order.DESCENDING)
            limit(1)
        }.decodeSingleOrNull<SosRow>()?.toAlert()
    }

    /** Memuat ulang setiap kali nakes atau rumah sakit mengubah sesuatu, dan setiap kali koneksi tersambung lagi. */
    suspend fun listen() {
        val channel = supabase.channel("pasien")
        val changes = merge(
            channel.postgresChangeFlow<PostgresAction>("public") { table = "konsultasi" },
            channel.postgresChangeFlow<PostgresAction>("public") { table = "pesan" },
            channel.postgresChangeFlow<PostgresAction>("public") { table = "sos" },
            channel.status.filter { it == RealtimeChannel.Status.SUBSCRIBED },
        )
        try {
            coroutineScope {
                launch { changes.conflate().collect { tryServer { load() } } }
                channel.subscribe()
            }
        } finally {
            withContext(NonCancellable) { supabase.realtime.removeChannel(channel) }
        }
    }

    fun find(id: String): Consultation? = consultations.firstOrNull { it.id == id }

    /** Percakapan yang sudah terbuka (rekomendasi sudah diterima) dengan tenaga kesehatan ini. */
    fun openWith(worker: HealthWorker): Consultation? =
        consultations.firstOrNull { it.worker.id == worker.id && it.status != ConsultationStatus.Selesai && it.recommendation != null }

    /** Rekomendasi terbaru dulu. Hanya teks dan pengirimnya, tanpa skor atau kategori risiko. */
    fun recommendations(): List<Pair<Consultation, Recommendation>> =
        consultations.mapNotNull { c -> c.recommendation?.let { rec -> c to rec } }

    /** Pertanyaan dikelola tenaga kesehatan di website, dan database menolak cek yang jawabannya tidak lengkap. */
    suspend fun questions(): List<CheckQuestion> =
        supabase.from("variabel").select(Columns.list("var_kode", "pertanyaan", "kelompok")) {
            filter {
                eq("diisi_oleh", "pasien")
                filterNot("pertanyaan", FilterOperator.IS, null)
            }
            order("kelompok", Order.DESCENDING)
            order("var_kode", Order.ASCENDING)
        }.decodeList()

    /** Mengirim cek dan mengembalikan id konsultasinya. [clientId] yang sama tidak membuat konsultasi ganda. */
    suspend fun submitCheck(childId: String, answers: Map<String, AnswerLevel>, note: String, clientId: String): String {
        val id = supabase.postgrest.rpc("kirim_cek", buildJsonObject {
            put("p_anak", childId)
            putJsonObject("p_jawaban") { answers.forEach { (code, level) -> put(code, level.cf) } }
            put("p_keluhan", note)
            put("p_izin", shareData)
            put("p_client_id", clientId)
        }).decodeAs<String>()
        // Cek sudah tersimpan. Bila memuat ulang gagal, layar chat menyusul lewat real-time.
        tryServer { load() }
        return id
    }

    suspend fun sendMessage(consultationId: String, text: String, clientId: String) {
        supabase.postgrest.rpc("kirim_pesan", buildJsonObject {
            put("p_konsul", consultationId)
            put("p_isi", text)
            put("p_client_id", clientId)
        })
        tryServer { load() }
    }

    /** Berlaku juga untuk konsultasi yang sedang berjalan, bukan hanya yang berikutnya. */
    suspend fun changeShareData(share: Boolean) {
        val userId = supabase.auth.currentUserOrNull()?.id ?: error("Belum masuk")
        supabase.from("konsultasi").update({ set("izin_berbagi_data", share) }) { filter { eq("pasien_id", userId) } }
        supabase.auth.updateUser { data = buildJsonObject { put(SHARE_KEY, share) } }
        load()
    }

    /** Database memilih rumah sakit terdekat, dan mengembalikan SOS yang masih berjalan bila sudah ada. */
    suspend fun sendSos(condition: String, latitude: Double?, longitude: Double?, clientId: String) {
        sos = supabase.postgrest.rpc("kirim_sos", buildJsonObject {
            put("p_kondisi", condition)
            put("p_lat", latitude)
            put("p_lng", longitude)
            put("p_client_id", clientId)
        }).decodeAs<SosRow>().toAlert()
        tryServer { load() }
    }

    private const val SHARE_KEY = "izin_berbagi_data"
    private val CONSULTATION_COLUMNS = Columns.raw(
        "konsul_id,nakes_id,keluhan,status,izin_berbagi_data,rekomendasi(isi,waktu_kirim),pesan(pesan_id,pengirim_id,isi,waktu)",
    )
    private val SOS_COLUMNS = Columns.raw("sos_id,kondisi,status,rumah_sakit(nama)")
}

private val indonesian = Locale.forLanguageTag("id-ID")

private fun localTime(iso: String, pattern: String): String =
    OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern, indonesian))

@Serializable
private data class ConsultationRow(
    @SerialName("konsul_id") val id: String,
    @SerialName("nakes_id") val workerId: String,
    @SerialName("keluhan") val note: String?,
    @SerialName("status") val status: String,
    @SerialName("izin_berbagi_data") val sharesData: Boolean,
    @SerialName("rekomendasi") val recommendation: RecommendationRow?,
    @SerialName("pesan") val messages: List<MessageRow>,
) {
    fun toConsultation(userId: String): Consultation {
        val worker = AccountRepository.workers.firstOrNull { it.id == workerId } ?: HealthWorker(workerId, "Tenaga kesehatan", "", false)
        return Consultation(
            id = id,
            worker = worker,
            topic = note?.take(40) ?: "Cek gejala dan asupan",
            messages = messages.sortedBy { it.id }.map { Message(it.senderId == userId, it.senderId == null, it.text, localTime(it.time, "d MMM, HH.mm")) },
            status = when (status) {
                "tinjau" -> ConsultationStatus.Ditinjau
                "menunggu" -> ConsultationStatus.Menunggu
                "dibalas" -> ConsultationStatus.Dibalas
                else -> ConsultationStatus.Selesai
            },
            sharesData = sharesData,
            recommendation = recommendation?.let { Recommendation(it.text, worker.name, worker.role, localTime(it.time, "d MMM yyyy")) },
        )
    }
}

@Serializable
private data class RecommendationRow(@SerialName("isi") val text: String, @SerialName("waktu_kirim") val time: String)

@Serializable
private data class MessageRow(
    @SerialName("pesan_id") val id: Long,
    @SerialName("pengirim_id") val senderId: String?,
    @SerialName("isi") val text: String,
    @SerialName("waktu") val time: String,
)

@Serializable
private data class SosRow(
    @SerialName("sos_id") val id: String,
    @SerialName("kondisi") val condition: String,
    @SerialName("status") val status: String,
    @SerialName("rumah_sakit") val hospital: HospitalRow? = null,
) {
    fun toAlert() = SosAlert(id, condition, status, hospital?.name)
}

@Serializable
private data class HospitalRow(@SerialName("nama") val name: String)
