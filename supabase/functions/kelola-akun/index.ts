// Edge Function "kelola-akun": admin rumah sakit membuat, mengganti sandi, dan menghapus akun nakes.
// Berjalan di server karena butuh kunci rahasia, yang tidak boleh ada di website.
// Ubah nama, profesi, izin, dan status aktif tidak lewat sini: pakai rpc atur_akun_nakes.
import { withSupabase } from "npm:@supabase/server@1";

const balas = (isi: unknown, status = 200) => Response.json(isi, { status });

export default {
  fetch: withSupabase({ auth: "user" }, async (req, ctx) => {
    const db = ctx.supabase;          // hak akses akun yang memanggil
    const kuasa = ctx.supabaseAdmin;  // melewati semua hak akses, pakai seperlunya

    const { data: peran } = await db.rpc("peran");
    const { data: rs } = await db.rpc("rs_saya");
    if (peran !== "admin" || !rs) return balas({ error: "Hanya admin rumah sakit." }, 403);

    const b = await req.json().catch(() => ({}));

    if (b.aksi === "buat") {
      if (!b.nama?.trim() || !b.email || !b.profesi || String(b.password ?? "").length < 6) {
        return balas({ error: "Nama, email, profesi, dan sandi minimal 6 karakter wajib diisi." }, 400);
      }
      const { data, error } = await kuasa.auth.admin.createUser({
        email: b.email, password: b.password, email_confirm: true, user_metadata: { nama: b.nama },
      });
      if (error) return balas({ error: error.message }, 400);
      const { error: gagal } = await kuasa.rpc("jadikan_nakes", {
        p_user: data.user.id, p_rs: rs, p_nama: b.nama, p_profesi: b.profesi, p_izin: b.izin === true,
      });
      if (gagal) {
        await kuasa.auth.admin.deleteUser(data.user.id);
        return balas({ error: gagal.message }, 500);
      }
      return balas({ user_id: data.user.id });
    }

    // Aksi lain hanya untuk nakes di rumah sakit admin ini
    const { data: nakes } = await db.from("users").select("user_id")
      .eq("user_id", b.user_id ?? "").eq("role", "nakes").maybeSingle();
    if (!nakes) return balas({ error: "Akun nakes tidak ditemukan." }, 404);

    if (b.aksi === "sandi") {
      if (String(b.password ?? "").length < 6) return balas({ error: "Sandi minimal 6 karakter." }, 400);
      const { error } = await kuasa.auth.admin.updateUserById(b.user_id, { password: b.password });
      return error ? balas({ error: error.message }, 400) : balas({ ok: true });
    }
    if (b.aksi === "hapus") {
      // Database menolak bila nakes masih punya konsultasi atau rujukan
      const { error } = await kuasa.auth.admin.deleteUser(b.user_id);
      return error
        ? balas({ error: "Akun masih memegang konsultasi atau rujukan. Nonaktifkan saja." }, 409)
        : balas({ ok: true });
    }
    return balas({ error: "Aksi tidak dikenal." }, 400);
  }),
};
