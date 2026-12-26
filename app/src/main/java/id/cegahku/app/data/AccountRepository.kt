package id.cegahku.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.cegahku.app.data.model.Child
import id.cegahku.app.data.model.Gender
import id.cegahku.app.data.model.GrowthRecord
import id.cegahku.app.data.model.HealthWorker
import id.cegahku.app.data.model.Mother
import id.cegahku.app.data.model.MotherPhase
import id.cegahku.app.domain.WhoGrowthCalculator
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

/** Akun, data ibu, data anak, dan pengukuran dari Supabase. Hak aksesnya dicek di database (RLS). */
object AccountRepository {

    /** Pemantauan anak dibatasi sampai usia 5 tahun, karena setelah itu pencegahan stunting sudah terlambat. */
    const val MAX_CHILD_AGE_MONTHS = 60

    /** Null sebelum data akun dimuat. */
    var mother by mutableStateOf<Mother?>(null)
        private set
    var child by mutableStateOf<Child?>(null)
        private set
    var growth by mutableStateOf<List<GrowthRecord>>(emptyList())
        private set
    var workers by mutableStateOf<List<HealthWorker>>(emptyList())
        private set

    suspend fun signIn(email: String, password: String) {
        supabase.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    /** False bila akun dibuat tetapi email harus dikonfirmasi dulu sebelum bisa masuk. */
    suspend fun signUp(name: String, phone: String, village: String, address: String, email: String, password: String): Boolean {
        supabase.auth.signUpWith(Email) {
            this.email = email
            this.password = password
            data = buildJsonObject {
                put("nama", name)
                put("no_hp", phone)
                put("desa", village)
                put("alamat", address)
            }
        }
        return supabase.auth.currentSessionOrNull() != null
    }

    suspend fun signOut() {
        try {
            supabase.auth.signOut()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Tanpa internet pun sesi di HP ini harus tetap terhapus.
            supabase.auth.clearSession()
        }
    }

    /** Dipanggil saat keluar supaya data akun lama tidak terlihat akun berikutnya. */
    fun clear() {
        mother = null
        child = null
        growth = emptyList()
        workers = emptyList()
    }

    suspend fun load() {
        val userId = supabase.auth.currentUserOrNull()?.id ?: error("Belum masuk")
        val user = supabase.from("users").select(ACCOUNT_COLUMNS) { filter { eq("user_id", userId) } }.decodeSingle<UserRow>()
        val nurses = supabase.postgrest.rpc("daftar_nakes").decodeList<WorkerRow>()
            .map { HealthWorker(it.id, it.name, it.role.orEmpty(), it.online) }

        workers = nurses
        // shortcut: UI baru menampilkan satu anak (yang termuda), tambah pemilih anak bila ibu punya lebih dari satu balita.
        val row = user.mother?.children?.maxByOrNull { it.birthDate }
        child = row?.toChild()
        growth = row?.growth.orEmpty().map { it.toRecord() }.sortedBy { it.ageMonths }
        mother = user.mother?.let { m ->
            Mother(
                name = user.name,
                heightCm = m.heightCm,
                lilaCm = m.lilaCm,
                phase = MotherPhase.entries.firstOrNull { it.name.lowercase() == m.phase },
                hbGdl = m.hbGdl,
                disease = m.disease,
                recordedBy = nurses.firstOrNull { it.id == m.recordedBy }?.name,
            )
        } ?: throw NotPatientException()
    }

    suspend fun addChild(name: String, birthDate: LocalDate, gender: Gender, birthWeightKg: Double?, birthLengthCm: Double?, gestationWeeks: Int?) {
        val body = buildJsonObject {
            put("nama", name)
            put("tgl_lahir", birthDate.toString())
            put("jenis_kelamin", if (gender == Gender.LakiLaki) "L" else "P")
            put("berat_lahir", birthWeightKg)
            put("panjang_lahir", birthLengthCm)
            put("usia_kehamilan", gestationWeeks)
        }
        child = supabase.from("anak").insert(body) { select() }.decodeSingle<ChildRow>().toChild()
    }

    fun canAddGrowth(): Boolean = child?.let { it.ageMonths <= MAX_CHILD_AGE_MONTHS } ?: false

    /** Database menerima satu pengukuran per bulan usia, jadi catatan kedua di bulan yang sama adalah koreksi. */
    fun thisMonth(): GrowthRecord? = growth.lastOrNull()?.takeIf { it.ageMonths == child?.ageMonths }

    suspend fun saveGrowth(weightKg: Double, heightCm: Double) {
        val c = child ?: return
        val existing = thisMonth()
        val body = buildJsonObject {
            put("berat_kg", weightKg)
            put("tinggi_cm", heightCm)
            // Dipakai database hanya selama tabel standar_who masih kosong.
            put("z_tbu", WhoGrowthCalculator.heightForAgeZ(c.gender, c.ageMonths, heightCm))
            if (existing == null) {
                put("anak_id", c.id)
                put("tanggal", LocalDate.now().toString())
            }
        }
        val table = supabase.from("pengukuran")
        val saved = if (existing == null) {
            table.insert(body) { select() }
        } else {
            table.update(body) {
                select()
                filter { eq("ukur_id", existing.id) }
            }
        }.decodeSingle<GrowthRow>().toRecord()
        growth = (growth.filter { it.id != saved.id } + saved).sortedBy { it.ageMonths }
    }

    private const val CHILD_COLUMNS = "anak_id,nama,tgl_lahir,jenis_kelamin,berat_lahir,panjang_lahir,usia_kehamilan"

    // profil_ibu punya dua relasi ke users (pemilik dan pengisi), jadi relasinya harus disebut.
    private val ACCOUNT_COLUMNS = Columns.raw(
        "nama,profil_ibu!profil_ibu_user_id_fkey(tinggi_cm,lila_cm,hb,fase_ibu,penyakit,diisi_oleh," +
            "anak($CHILD_COLUMNS,pengukuran(ukur_id,umur_bulan,berat_kg,tinggi_cm,z_tbu)))",
    )
}

/** Akun nakes dan admin tidak punya profil ibu. Mereka memakai website. */
class NotPatientException : Exception()

@Serializable
private data class UserRow(
    @SerialName("nama") val name: String,
    @SerialName("profil_ibu") val mother: MotherRow? = null,
)

@Serializable
private data class MotherRow(
    @SerialName("tinggi_cm") val heightCm: Double?,
    @SerialName("lila_cm") val lilaCm: Double?,
    @SerialName("hb") val hbGdl: Double?,
    @SerialName("fase_ibu") val phase: String?,
    @SerialName("penyakit") val disease: String?,
    @SerialName("diisi_oleh") val recordedBy: String?,
    @SerialName("anak") val children: List<ChildRow> = emptyList(),
)

@Serializable
private data class ChildRow(
    @SerialName("anak_id") val id: String,
    @SerialName("nama") val name: String,
    @SerialName("tgl_lahir") val birthDate: String,
    @SerialName("jenis_kelamin") val gender: String,
    @SerialName("berat_lahir") val birthWeightKg: Double?,
    @SerialName("panjang_lahir") val birthLengthCm: Double?,
    @SerialName("usia_kehamilan") val gestationWeeks: Int?,
    @SerialName("pengukuran") val growth: List<GrowthRow> = emptyList(),
) {
    fun toChild() = Child(
        id, name, if (gender == "L") Gender.LakiLaki else Gender.Perempuan, LocalDate.parse(birthDate),
        birthWeightKg, birthLengthCm, gestationWeeks,
    )
}

@Serializable
private data class GrowthRow(
    @SerialName("ukur_id") val id: String,
    @SerialName("umur_bulan") val ageMonths: Int,
    @SerialName("berat_kg") val weightKg: Double,
    @SerialName("tinggi_cm") val heightCm: Double,
    @SerialName("z_tbu") val z: Double?,
) {
    fun toRecord() = GrowthRecord(id, ageMonths, weightKg, heightCm, z)
}

@Serializable
private data class WorkerRow(
    @SerialName("user_id") val id: String,
    @SerialName("nama") val name: String,
    @SerialName("profesi") val role: String?,
    val online: Boolean,
)
