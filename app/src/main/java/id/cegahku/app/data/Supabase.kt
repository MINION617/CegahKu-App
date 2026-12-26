package id.cegahku.app.data

import id.cegahku.app.BuildConfig
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.realtime.Realtime
import kotlinx.coroutines.CancellationException
import java.io.IOException

val supabaseConfigured = BuildConfig.SUPABASE_URL.isNotEmpty() && BuildConfig.SUPABASE_KEY.isNotEmpty()

val supabase by lazy {
    createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY) {
        install(Auth)
        install(Postgrest)
        install(Realtime)
    }
}

/** Menjalankan aksi ke server. Hasilnya null bila berhasil, atau pesan kesalahan untuk pengguna. */
suspend fun tryServer(block: suspend () -> Unit): String? = try {
    block()
    null
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    errorText(e)
}

private fun errorText(e: Exception): String = when {
    e is AuthRestException -> when (e.errorCode) {
        AuthErrorCode.InvalidCredentials -> "Email atau kata sandi salah."
        AuthErrorCode.UserAlreadyExists, AuthErrorCode.EmailExists -> "Email ini sudah terdaftar. Silakan masuk."
        AuthErrorCode.WeakPassword -> "Kata sandi terlalu lemah."
        AuthErrorCode.EmailNotConfirmed -> "Email belum dikonfirmasi. Buka tautan di email Anda dulu."
        AuthErrorCode.OverRequestRateLimit, AuthErrorCode.OverEmailSendRateLimit -> "Terlalu banyak percobaan. Coba lagi beberapa menit lagi."
        else -> "Akun tidak bisa diproses. Periksa email dan kata sandi."
    }
    // P0001 = raise exception di SQL, pesannya sudah berbahasa Indonesia.
    e is PostgrestRestException && e.code == "P0001" -> e.error
    e is NotPatientException -> "Akun ini bukan akun pasien atau sudah dinonaktifkan. Tenaga kesehatan dan admin masuk lewat website."
    e is IOException -> "Tidak bisa terhubung ke server. Periksa internet Anda."
    else -> "Terjadi kesalahan di server. Coba lagi."
}
