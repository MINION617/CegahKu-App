-- ============================================================
-- CegahKu: database Supabase (PostgreSQL)
-- Jalankan SEKALI di proyek Supabase baru: SQL Editor > tempel semua > Run.
-- Semua berjalan dalam satu transaksi: kalau ada yang gagal, tidak ada yang tersimpan.
-- ============================================================
begin;

-- ------------------------------------------------------------
-- 1. TABEL
-- ------------------------------------------------------------
create table rumah_sakit (
  rs_id   uuid primary key default gen_random_uuid(),
  nama    text not null,
  alamat  text,
  lat     double precision,
  lng     double precision
);

-- Satu baris per akun. user_id sama dengan id di Supabase Auth.
create table users (
  user_id  uuid primary key references auth.users(id) on delete cascade,
  rs_id    uuid references rumah_sakit,
  nama     text not null default '',
  email    text,
  no_hp    text,
  desa     text,
  alamat   text,
  role     text not null default 'pasien' check (role in ('pasien','nakes','admin')),
  profesi  text,
  boleh_kelola_aturan boolean not null default false,
  aktif    boolean not null default true,
  online   boolean not null default false,
  dibuat   timestamptz not null default now()
);

-- Diisi tenaga kesehatan. Ibu hanya melihat.
create table profil_ibu (
  ibu_id     uuid primary key default gen_random_uuid(),
  user_id    uuid not null unique references users on delete cascade,
  diisi_oleh uuid references users,
  tinggi_cm  numeric(5,1) check (tinggi_cm between 120 and 200),
  lila_cm    numeric(4,1) check (lila_cm between 10 and 60),
  hb         numeric(4,1) check (hb between 3 and 25),
  ttd_rutin  boolean,
  jarak_hamil_bln int check (jarak_hamil_bln >= 0),
  usia       int check (usia between 10 and 60),
  fase_ibu   text check (fase_ibu in ('hamil','nifas','menyusui')),
  tgl_persalinan date,
  penyakit   text,
  diperbarui timestamptz
);

create table anak (
  anak_id        uuid primary key default gen_random_uuid(),
  ibu_id         uuid not null references profil_ibu on delete cascade,
  nama           text not null,
  tgl_lahir      date not null,
  jenis_kelamin  text not null check (jenis_kelamin in ('L','P')),
  berat_lahir    numeric(4,2) check (berat_lahir between 0.3 and 8),     -- kg
  panjang_lahir  numeric(4,1) check (panjang_lahir between 20 and 70),   -- cm
  usia_kehamilan int check (usia_kehamilan between 20 and 45),           -- minggu
  penyakit_kronis text                                                   -- diisi nakes
);

create table pengukuran (
  ukur_id    uuid primary key default gen_random_uuid(),
  anak_id    uuid not null references anak on delete cascade,
  tanggal    date not null default current_date,
  umur_bulan int not null,                                               -- diisi trigger
  berat_kg   numeric(4,1) not null check (berat_kg between 1 and 45),
  tinggi_cm  numeric(4,1) not null check (tinggi_cm between 30 and 140),
  z_tbu      numeric(5,2),
  z_bbu      numeric(5,2),
  unique (anak_id, umur_bulan)
);

-- Tabel LMS WHO. Isi dari tabel resmi WHO sebelum dipakai sungguhan.
create table standar_who (
  ukuran        text not null check (ukuran in ('tbu','bbu')),           -- tinggi/umur, berat/umur
  jenis_kelamin text not null check (jenis_kelamin in ('L','P')),
  umur_bulan    int  not null check (umur_bulan between 0 and 60),
  l numeric not null, m numeric not null, s numeric not null,
  primary key (ukuran, jenis_kelamin, umur_bulan)
);

-- Basis pengetahuan SPK
create table variabel (
  var_kode   text primary key check (var_kode ~ '^[A-Z][A-Z0-9]{0,3}$'),
  label      text not null,
  pertanyaan text,                                                       -- teks di aplikasi pasien
  kelompok   text not null,
  diisi_oleh text not null check (diisi_oleh in ('pasien','ukur','lahir','nakes'))
);
create table aturan (
  aturan_id  text primary key,
  jika       text[] not null check (cardinality(jika) > 0),
  maka       text not null check (maka in ('MA','MI','ML','MB','RS','RJ')),
  cf_pakar   numeric(3,2) not null check (cf_pakar between 0.05 and 1),
  aktif      boolean not null default true
);
create table teks_rekomendasi (
  kode text primary key,
  isi  text not null
);
create table versi_aturan (
  id    int primary key default 1 check (id = 1),
  versi int not null default 1
);

create table konsultasi (
  konsul_id  uuid primary key default gen_random_uuid(),
  pasien_id  uuid not null references users,
  anak_id    uuid not null references anak,
  nakes_id   uuid not null references users,
  keluhan    text,
  status     text not null default 'tinjau' check (status in ('tinjau','menunggu','dibalas','selesai')),
  izin_berbagi_data boolean not null default true,
  masuk      timestamptz not null default now(),
  diperbarui timestamptz not null default now(),
  client_id  uuid unique                                                 -- mencegah kiriman ganda
);
create table jawaban (
  konsul_id uuid not null references konsultasi on delete cascade,
  var_kode  text not null references variabel,
  cf_user   numeric(3,2) not null check (cf_user between 0 and 1),
  primary key (konsul_id, var_kode)
);
-- Dipisah dari konsultasi supaya pasien tidak pernah bisa membaca CF dan kategori.
create table hasil_spk (
  konsul_id    uuid primary key references konsultasi on delete cascade,
  ukur_id      uuid references pengukuran on delete set null,
  versi_aturan int not null,
  cf_rs        numeric(5,4) not null,
  cf_rj        numeric(5,4) not null,
  kategori     text not null check (kategori in ('tinggi','sedang','rendah')),
  kategori_rj  text check (kategori_rj in ('tinggi','sedang','rendah')),
  penyebab     text[] not null,
  nilai        jsonb not null,
  fakta        jsonb not null,
  aturan_terpakai jsonb not null,
  draf         text not null,
  dihitung     timestamptz not null default now()
);
create table rekomendasi (
  konsul_id   uuid primary key references konsultasi on delete cascade,
  nakes_id    uuid not null references users,
  isi         text not null check (length(isi) between 1 and 5000),
  waktu_kirim timestamptz not null default now()
);
create table pesan (
  pesan_id    bigint generated always as identity primary key,
  konsul_id   uuid not null references konsultasi on delete cascade,
  pengirim_id uuid references users,                                     -- null = pesan sistem
  isi         text not null check (length(isi) between 1 and 4000),
  waktu       timestamptz not null default now(),
  client_id   uuid unique
);
create table catatan_konsultasi (
  catatan_id bigint generated always as identity primary key,
  konsul_id  uuid not null references konsultasi on delete cascade,
  nakes_id   uuid not null default auth.uid() references users,
  isi        text not null,
  waktu      timestamptz not null default now()
);

-- Nama dan kontak disalin, karena admin RS tidak boleh membuka data anak dan ibu.
create table rujukan (
  rujukan_id  uuid primary key default gen_random_uuid(),
  konsul_id   uuid not null references konsultasi,
  rs_id       uuid not null references rumah_sakit,
  nakes_id    uuid not null references users,
  nama_anak   text not null,
  usia_bulan  int not null,
  nama_ibu    text not null,
  kontak      text,
  poli_tujuan text not null check (poli_tujuan in ('Poli Anak','Poli Gizi Klinik','Poli Kandungan')),
  urgensi     text not null check (urgensi in ('Biasa','Segera')),
  alasan      text not null,
  status      text not null default 'Menunggu' check (status in ('Menunggu','Pendaftaran siap','Pasien tiba')),
  waktu       timestamptz not null default now()
);
create table sos (
  sos_id    uuid primary key default gen_random_uuid(),
  pasien_id uuid not null references users,
  rs_id     uuid not null references rumah_sakit,
  admin_id  uuid references users,
  nama      text not null,
  kontak    text,
  alamat    text,
  desa      text,
  kondisi   text not null check (kondisi in ('Persalinan','Kejadian darurat')),
  catatan   text,
  lat       double precision,
  lng       double precision,
  status    text not null default 'Baru'
            check (status in ('Baru','Diterima','Ambulans berangkat','Pasien dijemput','Selesai')),
  waktu     timestamptz not null default now(),
  selesai   timestamptz,
  client_id uuid unique
);
create table log_status_sos (
  log_id bigint generated always as identity primary key,
  sos_id uuid not null references sos on delete cascade,
  status text not null,
  oleh   uuid references users,
  waktu  timestamptz not null default now()
);

-- ------------------------------------------------------------
-- 2. INDEKS (supaya daftar, chat, dan pengecekan akses cepat)
-- ------------------------------------------------------------
create index on users (rs_id) where role <> 'pasien';
create index on anak (ibu_id);
create index on pengukuran (anak_id, tanggal desc);
create index on konsultasi (nakes_id, status, masuk);
create index on konsultasi (pasien_id, masuk desc);
create index on konsultasi (anak_id);
create index on pesan (konsul_id, pesan_id desc);
create index on catatan_konsultasi (konsul_id);
create index on rujukan (rs_id, waktu desc);
create index on rujukan (nakes_id, waktu desc);
create index on rujukan (konsul_id);
create index on sos (rs_id, status, waktu desc);
create index on sos (pasien_id, waktu desc);
create index on log_status_sos (sos_id);

-- ------------------------------------------------------------
-- 3. FUNGSI BANTU
-- ------------------------------------------------------------
-- Peran akun yang sedang login. Akun nonaktif menghasilkan null, jadi semua aksesnya tertutup.
create function peran() returns text
language sql stable security definer set search_path = public, pg_temp as
$$ select role from users where user_id = auth.uid() and aktif $$;

create function rs_saya() returns uuid
language sql stable security definer set search_path = public, pg_temp as
$$ select rs_id from users where user_id = auth.uid() and aktif $$;

create function boleh_aturan() returns boolean
language sql stable security definer set search_path = public, pg_temp as
$$ select exists (select 1 from users where user_id = auth.uid() and aktif and role = 'nakes' and boleh_kelola_aturan) $$;

create function ibu_saya() returns uuid
language sql stable security definer set search_path = public, pg_temp as
$$ select p.ibu_id from profil_ibu p join users u using (user_id) where u.user_id = auth.uid() and u.aktif $$;

create function anak_milik_saya(p_anak uuid) returns boolean
language sql stable security definer set search_path = public, pg_temp as
$$ select exists (select 1 from anak where anak_id = p_anak and ibu_id = ibu_saya()) $$;

-- Nakes memegang pasien ini lewat konsultasi.
create function pasien_saya(p_user uuid) returns boolean
language sql stable security definer set search_path = public, pg_temp as
$$ select peran() = 'nakes' and exists (select 1 from konsultasi where nakes_id = auth.uid() and pasien_id = p_user) $$;

create function anak_pasien_saya(p_anak uuid, p_perlu_izin boolean) returns boolean
language sql stable security definer set search_path = public, pg_temp as
$$ select peran() = 'nakes' and exists (select 1 from konsultasi
     where nakes_id = auth.uid() and anak_id = p_anak and (izin_berbagi_data or not p_perlu_izin)) $$;

create function konsul_saya(p_konsul uuid, p_hanya_nakes boolean default false) returns boolean
language sql stable security definer set search_path = public, pg_temp as
$$ select exists (select 1 from konsultasi where konsul_id = p_konsul
     and ((nakes_id = auth.uid() and peran() = 'nakes')
       or (not p_hanya_nakes and pasien_id = auth.uid() and peran() = 'pasien'))) $$;

create function umur_bulan(p_lahir date, p_pada date default current_date) returns int
language sql stable set search_path = public, pg_temp as
$$ select (extract(year from age(p_pada, p_lahir)) * 12 + extract(month from age(p_pada, p_lahir)))::int $$;

-- Z-score metode LMS. Null bila tabel WHO untuk umur itu belum diisi.
create function z_who(p_ukuran text, p_jk text, p_umur int, p_nilai numeric) returns numeric
language sql stable set search_path = public, pg_temp as
$$ select round(case when l = 0 then ln(p_nilai / m) / s else (power(p_nilai / m, l) - 1) / (l * s) end, 2)
   from standar_who where ukuran = p_ukuran and jenis_kelamin = p_jk and umur_bulan = p_umur $$;

create function kategori_cf(p_cf numeric) returns text
language sql immutable set search_path = public, pg_temp as
$$ select case when p_cf >= 0.8 then 'tinggi' when p_cf >= 0.5 then 'sedang' else 'rendah' end $$;

-- ------------------------------------------------------------
-- 4. TRIGGER
-- ------------------------------------------------------------
-- Akun baru selalu jadi pasien. Peran nakes hanya lewat Edge Function kelola-akun,
-- dan admin hanya lewat SQL Editor, jadi pendaftar tidak bisa mengangkat dirinya sendiri.
create function buat_profil_user() returns trigger
language plpgsql security definer set search_path = public, pg_temp as $$
begin
  insert into users (user_id, email, nama, no_hp, desa, alamat)
  values (new.id, new.email, coalesce(new.raw_user_meta_data->>'nama', ''),
          new.raw_user_meta_data->>'no_hp', new.raw_user_meta_data->>'desa', new.raw_user_meta_data->>'alamat');
  insert into profil_ibu (user_id) values (new.id);
  return new;
end $$;
create trigger setelah_daftar after insert on auth.users
for each row execute function buat_profil_user();

create function lengkapi_pengukuran() returns trigger
language plpgsql security definer set search_path = public, pg_temp as $$
declare a anak;
begin
  select * into a from anak where anak_id = new.anak_id;
  if new.tanggal < a.tgl_lahir or new.tanggal > current_date + 1 then
    raise exception 'Tanggal pengukuran tidak benar.';
  end if;
  new.umur_bulan := umur_bulan(a.tgl_lahir, new.tanggal);
  if new.umur_bulan > 60 then
    raise exception 'Pemantauan hanya sampai usia 60 bulan.';
  end if;
  -- Pakai tabel WHO bila sudah diisi. Bila belum, pakai nilai kiriman aplikasi.
  new.z_tbu := coalesce(z_who('tbu', a.jenis_kelamin, new.umur_bulan, new.tinggi_cm), new.z_tbu);
  new.z_bbu := coalesce(z_who('bbu', a.jenis_kelamin, new.umur_bulan, new.berat_kg), new.z_bbu);
  return new;
end $$;
create trigger sebelum_ukur before insert or update on pengukuran
for each row execute function lengkapi_pengukuran();

create function cek_aturan() returns trigger
language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if new.maka = any (new.jika) then
    raise exception 'Kesimpulan tidak boleh menjadi syaratnya sendiri.';
  end if;
  if exists (select 1 from unnest(new.jika) x
             where x not in ('MA','MI','ML','MB') and not exists (select 1 from variabel where var_kode = x)) then
    raise exception 'Ada syarat yang tidak terdaftar sebagai variabel.';
  end if;
  return new;
end $$;
create trigger sebelum_aturan before insert or update on aturan
for each row execute function cek_aturan();

create function cek_hapus_variabel() returns trigger
language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if exists (select 1 from aturan where old.var_kode = any (jika)) then
    raise exception 'Variabel % masih dipakai aturan.', old.var_kode;
  end if;
  return old;
end $$;
create trigger sebelum_hapus_variabel before delete on variabel
for each row execute function cek_hapus_variabel();

create function naikkan_versi() returns trigger
language plpgsql security definer set search_path = public, pg_temp as $$
begin
  update versi_aturan set versi = versi + 1 where id = 1;
  return null;
end $$;
create trigger versi_variabel after insert or update or delete on variabel
for each statement execute function naikkan_versi();
create trigger versi_aturan_spk after insert or update or delete on aturan
for each statement execute function naikkan_versi();
create trigger versi_teks after insert or update or delete on teks_rekomendasi
for each statement execute function naikkan_versi();

-- ------------------------------------------------------------
-- 5. SPK: forward chaining + certainty factor (sama dengan js/spk.js)
-- ------------------------------------------------------------
create function hitung_spk(p_konsul uuid) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
declare
  k konsultasi; a anak; ib profil_ibu; nama_ibu text;
  u pengukuran[]; n int;
  f jsonb := '{}'; val jsonb; hasil jsonb; berikut jsonb; pakai jsonb;
  r aturan; mn numeric; c numeric; lama numeric;
  rs numeric; rj numeric; sebab text[]; baris text[] := '{}'; ada_saran boolean; t text; m text;
begin
  select * into strict k from konsultasi where konsul_id = p_konsul;
  select * into a from anak where anak_id = k.anak_id;
  select * into ib from profil_ibu where ibu_id = a.ibu_id;
  select nama into nama_ibu from users where user_id = k.pasien_id;
  select array_agg(p order by p.tanggal) into u from pengukuran p where p.anak_id = k.anak_id;
  n := coalesce(cardinality(u), 0);

  -- Fakta dari hasil ukur, data lahir, dan data ibu (CF 1)
  if n > 0 then
    if u[n].z_tbu < -3 then f := f || '{"A1":1}';
    elsif u[n].z_tbu < -2 then f := f || '{"A2":1}';
    elsif u[n].z_tbu < -1 then f := f || '{"A3":1}'; end if;
    if u[n].z_bbu < -2 then f := f || '{"A5":1}'; end if;
  end if;
  if n >= 3 and u[n].tinggi_cm - u[n-2].tinggi_cm < 1 then f := f || '{"A4":1}'; end if;
  if a.berat_lahir < 2.5      then f := f || '{"B1":1}'; end if;
  if a.panjang_lahir < 48     then f := f || '{"B2":1}'; end if;
  if a.usia_kehamilan < 37    then f := f || '{"B3":1}'; end if;
  if ib.tinggi_cm < 150       then f := f || '{"I1":1}'; end if;
  if ib.lila_cm < 23.5        then f := f || '{"I2":1}'; end if;
  if ib.hb < 11               then f := f || '{"I3":1}'; end if;
  if ib.ttd_rutin = false     then f := f || '{"I4":1}'; end if;
  if ib.jarak_hamil_bln < 24  then f := f || '{"I5":1}'; end if;
  if ib.usia < 20 or ib.usia > 35 then f := f || '{"I6":1}'; end if;
  if nullif(trim(a.penyakit_kronis), '') is not null then f := f || '{"P4":1}'; end if;
  -- Jawaban pasien
  select f || coalesce(jsonb_object_agg(var_kode, cf_user), '{}') into f
  from jawaban where konsul_id = p_konsul and cf_user > 0;

  -- Ulangi sampai tidak ada kesimpulan baru
  val := f;
  for i in 1..8 loop
    hasil := '{}'; pakai := '[]';
    for r in select * from aturan
             where aktif and (maka <> 'RJ' or ib.fase_ibu = 'hamil') order by aturan_id loop
      select min(coalesce((val->>x)::numeric, 0)) into mn from unnest(r.jika) x;
      continue when mn <= 0;
      c := mn * r.cf_pakar;
      pakai := pakai || jsonb_build_object('id', r.aturan_id, 'jika', r.jika, 'maka', r.maka,
                                           'cf_pakar', r.cf_pakar, 'cf', round(c, 4));
      lama := coalesce((hasil->>r.maka)::numeric, 0);
      hasil := hasil || jsonb_build_object(r.maka, round(lama + c * (1 - lama), 10));
    end loop;
    berikut := f || hasil;
    exit when berikut = val;
    val := berikut;
  end loop;

  rs := coalesce((val->>'RS')::numeric, 0);
  rj := coalesce((val->>'RJ')::numeric, 0);
  select coalesce(array_agg(x order by (val->>x)::numeric desc, o), '{}') into sebab
  from unnest(array['MA','MI','ML','MB']) with ordinality q(x, o) where (val->>x)::numeric > 0;

  -- Draf rekomendasi: bahasa orang tua, tanpa angka dan kategori
  foreach m in array array['MA','MI','ML','MB'] loop
    if (val->>m)::numeric >= 0.5 then
      select isi into t from teks_rekomendasi where kode = m;
      if t is not null then baris := baris || t; end if;
    end if;
  end loop;
  ada_saran := cardinality(baris) > 0;
  select isi into t from teks_rekomendasi where kode = 'ibu.' || ib.fase_ibu;
  if t is not null then baris := baris || ('Untuk ibu: ' || t); end if;
  if rj >= 0.5 then
    select isi into t from teks_rekomendasi where kode = 'RJ';
    if t is not null then baris := baris || t; ada_saran := true; end if;
  end if;
  if rs >= 0.8 then
    select isi into t from teks_rekomendasi where kode = 'tinggi';
    if t is not null then baris := baris || t; end if;
  elsif rs < 0.5 and not ada_saran then
    select isi into t from teks_rekomendasi where kode = 'rendah';
    if t is not null then baris := t || baris; end if;
  end if;

  insert into hasil_spk as h (konsul_id, ukur_id, versi_aturan, cf_rs, cf_rj, kategori, kategori_rj,
                              penyebab, nilai, fakta, aturan_terpakai, draf)
  values (p_konsul, case when n > 0 then u[n].ukur_id end, (select versi from versi_aturan), rs, rj,
          kategori_cf(rs), case when rj > 0 then kategori_cf(rj) end, sebab, val, f, pakai,
          'Ibu ' || split_part(nama_ibu, ' ', 1) || ', berikut saran gizi untuk ' || a.nama || ':' || E'\n'
          -- Tanpa saran, string_agg menghasilkan null. Draf cukup berisi pembuka, nakes yang melengkapi.
          || coalesce((select string_agg('- ' || b, E'\n' order by o) from unnest(baris) with ordinality z(b, o)), ''))
  on conflict (konsul_id) do update set
    ukur_id = excluded.ukur_id, versi_aturan = excluded.versi_aturan, cf_rs = excluded.cf_rs, cf_rj = excluded.cf_rj,
    kategori = excluded.kategori, kategori_rj = excluded.kategori_rj, penyebab = excluded.penyebab,
    nilai = excluded.nilai, fakta = excluded.fakta, aturan_terpakai = excluded.aturan_terpakai,
    draf = excluded.draf, dihitung = now();
end $$;

-- ------------------------------------------------------------
-- 6. FUNGSI YANG DIPANGGIL APLIKASI DAN WEBSITE (RPC)
-- ------------------------------------------------------------
-- Pasien: daftar nakes yang aktif, dan nakes yang pernah menangani saya
create function daftar_nakes() returns table (user_id uuid, nama text, profesi text, online boolean)
language sql stable security definer set search_path = public, pg_temp as
$$ select u.user_id, u.nama, u.profesi, u.online and u.aktif from users u
   where peran() is not null and u.role = 'nakes'
     and (u.aktif or exists (select 1 from konsultasi k where k.nakes_id = u.user_id and k.pasien_id = auth.uid()))
   order by 4 desc, 2 $$;

-- Pasien: kirim cek gejala dan asupan. p_jawaban contoh: {"P1":0.4,"G3":1}
create function kirim_cek(p_anak uuid, p_jawaban jsonb, p_keluhan text default null,
                          p_izin boolean default true, p_client_id uuid default null) returns uuid
language plpgsql security definer set search_path = public, pg_temp as $$
declare v_id uuid; v_nakes uuid; v_lahir date;
begin
  if peran() is distinct from 'pasien' or not anak_milik_saya(p_anak) then
    raise exception 'Anda tidak punya akses ke data anak ini.' using errcode = '42501';
  end if;
  select konsul_id into v_id from konsultasi where client_id = p_client_id and pasien_id = auth.uid();
  if found then return v_id; end if;

  select tgl_lahir into v_lahir from anak where anak_id = p_anak;
  if umur_bulan(v_lahir) > 60 then raise exception 'Pemantauan hanya sampai usia 60 bulan.'; end if;
  if exists (select 1 from variabel where diisi_oleh = 'pasien' and pertanyaan is not null
             and not coalesce(p_jawaban, '{}') ? var_kode) then
    raise exception 'Semua pertanyaan harus dijawab.';
  end if;

  -- Nakes online dengan konsultasi berjalan paling sedikit
  select u.user_id into v_nakes from users u where u.role = 'nakes' and u.aktif
  order by u.online desc,
           (select count(*) from konsultasi k where k.nakes_id = u.user_id and k.status <> 'selesai'), u.dibuat
  limit 1;
  if v_nakes is null then raise exception 'Belum ada tenaga kesehatan yang aktif.'; end if;

  insert into konsultasi (pasien_id, anak_id, nakes_id, keluhan, izin_berbagi_data, client_id)
  values (auth.uid(), p_anak, v_nakes, nullif(trim(p_keluhan), ''), p_izin, p_client_id)
  returning konsul_id into v_id;
  insert into jawaban (konsul_id, var_kode, cf_user)
  select v_id, j.key, j.value::numeric from jsonb_each_text(p_jawaban) j
  join variabel v on v.var_kode = j.key and v.diisi_oleh = 'pasien';
  if nullif(trim(p_keluhan), '') is not null then
    insert into pesan (konsul_id, pengirim_id, isi) values (v_id, auth.uid(), trim(p_keluhan));
  end if;
  perform hitung_spk(v_id);
  return v_id;
end $$;

-- Nakes: kirim rekomendasi. Baru setelah ini chat terbuka.
create function kirim_rekomendasi(p_konsul uuid, p_isi text) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
declare v_status text;
begin
  if not konsul_saya(p_konsul, true) then raise exception 'Bukan pasien Anda.' using errcode = '42501'; end if;
  select status into v_status from konsultasi where konsul_id = p_konsul for update;
  if v_status <> 'tinjau' then raise exception 'Rekomendasi sudah pernah dikirim.'; end if;
  insert into rekomendasi (konsul_id, nakes_id, isi) values (p_konsul, auth.uid(), trim(p_isi));
  insert into pesan (konsul_id, isi) values (p_konsul, 'Rekomendasi gizi sudah dikirim. Chat konsultasi terbuka.');
  update konsultasi set status = 'dibalas', diperbarui = now() where konsul_id = p_konsul;
end $$;

-- Pasien dan nakes: kirim pesan. p_client_id dibuat di HP, jadi aman dikirim ulang saat sinyal putus.
create function kirim_pesan(p_konsul uuid, p_isi text, p_client_id uuid default gen_random_uuid()) returns pesan
language plpgsql security definer set search_path = public, pg_temp as $$
declare v_status text; p pesan;
begin
  if not konsul_saya(p_konsul) then raise exception 'Anda tidak punya akses ke chat ini.' using errcode = '42501'; end if;
  select * into p from pesan where client_id = p_client_id and pengirim_id = auth.uid();
  if found then return p; end if;
  select status into v_status from konsultasi where konsul_id = p_konsul for update;
  if v_status = 'tinjau' then raise exception 'Chat terbuka setelah tenaga kesehatan mengirim rekomendasi.'; end if;
  if v_status = 'selesai' then raise exception 'Konsultasi ini sudah selesai.'; end if;
  insert into pesan (konsul_id, pengirim_id, isi, client_id)
  values (p_konsul, auth.uid(), trim(p_isi), p_client_id) returning * into p;
  update konsultasi set status = case when peran() = 'nakes' then 'dibalas' else 'menunggu' end, diperbarui = now()
  where konsul_id = p_konsul;
  return p;
end $$;

create function selesaikan_konsultasi(p_konsul uuid) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if not konsul_saya(p_konsul, true) then raise exception 'Bukan pasien Anda.' using errcode = '42501'; end if;
  update konsultasi set status = 'selesai', diperbarui = now() where konsul_id = p_konsul and status in ('menunggu','dibalas');
  if not found then raise exception 'Kirim rekomendasi dulu, atau konsultasi sudah selesai.'; end if;
end $$;

-- Nakes: simpan data ibu, lalu SPK yang belum dikirim dihitung ulang.
-- p_data: {"tinggi_cm":147,"lila_cm":22.8,"hb":10.6,"ttd_rutin":false,"jarak_hamil_bln":30,"usia":27,
--          "fase_ibu":"menyusui","tgl_persalinan":null,"penyakit":"Hipertensi"}. Kunci "penyakit_kronis" (untuk anak) boleh ditambahkan.
create function simpan_data_ibu(p_konsul uuid, p_data jsonb) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
declare k konsultasi; x uuid;
begin
  if not konsul_saya(p_konsul, true) then raise exception 'Bukan pasien Anda.' using errcode = '42501'; end if;
  select * into k from konsultasi where konsul_id = p_konsul;
  update profil_ibu set
    tinggi_cm = (p_data->>'tinggi_cm')::numeric, lila_cm = (p_data->>'lila_cm')::numeric, hb = (p_data->>'hb')::numeric,
    ttd_rutin = (p_data->>'ttd_rutin')::boolean, jarak_hamil_bln = (p_data->>'jarak_hamil_bln')::int,
    usia = (p_data->>'usia')::int, fase_ibu = nullif(p_data->>'fase_ibu', ''),
    tgl_persalinan = (p_data->>'tgl_persalinan')::date, penyakit = nullif(trim(p_data->>'penyakit'), ''), diisi_oleh = auth.uid(), diperbarui = now()
  where user_id = k.pasien_id;
  if p_data ? 'penyakit_kronis' then
    update anak set penyakit_kronis = nullif(trim(p_data->>'penyakit_kronis'), '') where anak_id = k.anak_id;
  end if;
  for x in select konsul_id from konsultasi where pasien_id = k.pasien_id and status = 'tinjau' loop
    perform hitung_spk(x);
  end loop;
end $$;

create function buat_rujukan(p_konsul uuid, p_poli text, p_urgensi text, p_alasan text, p_rs uuid default null) returns uuid
language plpgsql security definer set search_path = public, pg_temp as $$
declare k konsultasi; v_id uuid;
begin
  if not konsul_saya(p_konsul, true) then raise exception 'Bukan pasien Anda.' using errcode = '42501'; end if;
  select * into k from konsultasi where konsul_id = p_konsul;
  if k.status = 'selesai' then raise exception 'Konsultasi ini sudah selesai.'; end if;
  insert into rujukan (konsul_id, rs_id, nakes_id, nama_anak, usia_bulan, nama_ibu, kontak, poli_tujuan, urgensi, alasan)
  select p_konsul, coalesce(p_rs, rs_saya()), auth.uid(), a.nama, umur_bulan(a.tgl_lahir), u.nama, u.no_hp, p_poli, p_urgensi, trim(p_alasan)
  from anak a, users u where a.anak_id = k.anak_id and u.user_id = k.pasien_id
  returning rujukan_id into v_id;
  insert into pesan (konsul_id, isi) values (p_konsul, 'Rujukan ke ' || p_poli || ' (' || lower(p_urgensi) || ') dikirim ke rumah sakit.');
  return v_id;
end $$;

-- Pasien: kirim SOS ke rumah sakit terdekat. Aman ditekan atau dikirim ulang.
create function kirim_sos(p_kondisi text, p_lat double precision default null, p_lng double precision default null,
                          p_catatan text default null, p_client_id uuid default gen_random_uuid()) returns sos
language plpgsql security definer set search_path = public, pg_temp as $$
declare s sos; v_rs uuid; u users;
begin
  if peran() is distinct from 'pasien' then raise exception 'Hanya pasien yang bisa mengirim SOS.' using errcode = '42501'; end if;
  select * into u from users where user_id = auth.uid() for update;   -- kunci, supaya tekan ganda tidak jadi dua SOS
  select * into s from sos where pasien_id = u.user_id
    and (client_id = p_client_id or (status <> 'Selesai' and waktu > now() - interval '2 hours'))
  order by waktu desc limit 1;
  if found then return s; end if;
  select rs_id into v_rs from rumah_sakit
  order by power(lat - p_lat, 2) + power((lng - p_lng) * cos(radians(p_lat)), 2) nulls last, nama limit 1;
  if v_rs is null then raise exception 'Belum ada rumah sakit terdaftar. Telepon 112.'; end if;
  insert into sos (pasien_id, rs_id, nama, kontak, alamat, desa, kondisi, catatan, lat, lng, client_id)
  values (u.user_id, v_rs, u.nama, u.no_hp, u.alamat, u.desa, p_kondisi, p_catatan, p_lat, p_lng, p_client_id)
  returning * into s;
  insert into log_status_sos (sos_id, status, oleh) values (s.sos_id, 'Baru', auth.uid());
  return s;
end $$;

-- Admin: majukan status SOS satu langkah. Klik ganda tidak melompati langkah.
create function majukan_sos(p_sos uuid, p_status text) returns sos
language plpgsql security definer set search_path = public, pg_temp as $$
declare s sos; alur text[] := array['Baru','Diterima','Ambulans berangkat','Pasien dijemput','Selesai'];
begin
  select * into s from sos where sos_id = p_sos and rs_id = rs_saya() for update;
  if not found or peran() is distinct from 'admin' then raise exception 'SOS ini bukan untuk rumah sakit Anda.' using errcode = '42501'; end if;
  if s.status = p_status then return s; end if;
  if array_position(alur, p_status) is distinct from array_position(alur, s.status) + 1 then
    raise exception 'Status harus maju satu langkah dari "%".', s.status;
  end if;
  update sos set status = p_status, admin_id = coalesce(admin_id, auth.uid()),
                 selesai = case when p_status = 'Selesai' then now() end
  where sos_id = p_sos returning * into s;
  insert into log_status_sos (sos_id, status, oleh) values (p_sos, p_status, auth.uid());
  return s;
end $$;

-- Admin: ubah data, izin, dan status aktif nakes di rumah sakitnya
create function atur_akun_nakes(p_user uuid, p_nama text, p_profesi text, p_izin boolean, p_aktif boolean) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if peran() is distinct from 'admin' then raise exception 'Hanya admin.' using errcode = '42501'; end if;
  update users set nama = trim(p_nama), profesi = p_profesi, boleh_kelola_aturan = p_izin, aktif = p_aktif,
                   online = online and p_aktif
  where user_id = p_user and role = 'nakes' and rs_id = rs_saya();
  if not found then raise exception 'Akun nakes tidak ditemukan di rumah sakit Anda.'; end if;
end $$;

-- Hanya untuk Edge Function kelola-akun (service_role)
create function jadikan_nakes(p_user uuid, p_rs uuid, p_nama text, p_profesi text, p_izin boolean) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
begin
  update users set role = 'nakes', rs_id = p_rs, nama = trim(p_nama), profesi = p_profesi, boleh_kelola_aturan = p_izin
  where user_id = p_user;
  delete from profil_ibu where user_id = p_user;
end $$;

-- Hanya lewat SQL Editor: menjadikan akun yang sudah mendaftar sebagai admin rumah sakit
create function jadikan_admin(p_email text, p_rs uuid) returns void
language plpgsql security definer set search_path = public, pg_temp as $$
begin
  update users set role = 'admin', rs_id = p_rs, profesi = 'Admin registrasi' where email = lower(p_email);
  if not found then raise exception 'Akun % belum mendaftar.', p_email; end if;
  delete from profil_ibu where user_id = (select user_id from users where email = lower(p_email));
end $$;

-- ------------------------------------------------------------
-- 7. HAK AKSES
-- ------------------------------------------------------------
alter table rumah_sakit        enable row level security;
alter table users              enable row level security;
alter table profil_ibu         enable row level security;
alter table anak               enable row level security;
alter table pengukuran         enable row level security;
alter table standar_who        enable row level security;
alter table variabel           enable row level security;
alter table aturan             enable row level security;
alter table teks_rekomendasi   enable row level security;
alter table versi_aturan       enable row level security;
alter table konsultasi         enable row level security;
alter table jawaban            enable row level security;
alter table hasil_spk          enable row level security;
alter table rekomendasi        enable row level security;
alter table pesan              enable row level security;
alter table catatan_konsultasi enable row level security;
alter table rujukan            enable row level security;
alter table sos                enable row level security;
alter table log_status_sos     enable row level security;

alter table anak alter column ibu_id set default ibu_saya();

-- Tutup semuanya dulu, lalu buka yang perlu saja
revoke all on all tables    in schema public from anon, authenticated;
revoke all on all functions in schema public from public, anon, authenticated;
grant usage on schema public to authenticated, service_role;
grant all on all tables    in schema public to service_role;
grant all on all sequences in schema public to service_role;
grant execute on all functions in schema public to service_role;

grant select on all tables in schema public to authenticated;            -- baris yang terlihat diatur policy
grant update (nama, no_hp, desa, alamat, online) on users to authenticated;
grant insert (nama, tgl_lahir, jenis_kelamin, berat_lahir, panjang_lahir, usia_kehamilan),
      update (nama, tgl_lahir, jenis_kelamin, berat_lahir, panjang_lahir, usia_kehamilan) on anak to authenticated;
grant insert (anak_id, tanggal, berat_kg, tinggi_cm, z_tbu, z_bbu),
      update (berat_kg, tinggi_cm, z_tbu, z_bbu) on pengukuran to authenticated;
grant update (izin_berbagi_data) on konsultasi to authenticated;
grant insert (konsul_id, isi) on catatan_konsultasi to authenticated;
grant insert, update, delete on variabel, aturan, teks_rekomendasi to authenticated;

grant execute on function peran(), rs_saya(), boleh_aturan(), ibu_saya(), anak_milik_saya(uuid), pasien_saya(uuid),
  anak_pasien_saya(uuid, boolean), konsul_saya(uuid, boolean), daftar_nakes(),
  kirim_cek(uuid, jsonb, text, boolean, uuid), kirim_rekomendasi(uuid, text), kirim_pesan(uuid, text, uuid),
  selesaikan_konsultasi(uuid), simpan_data_ibu(uuid, jsonb), buat_rujukan(uuid, text, text, text, uuid),
  kirim_sos(text, double precision, double precision, text, uuid), majukan_sos(uuid, text),
  atur_akun_nakes(uuid, text, text, boolean, boolean) to authenticated;

-- Referensi umum
create policy lihat on rumah_sakit for select to authenticated using ((select peran()) is not null);
create policy lihat on standar_who for select to authenticated using ((select peran()) is not null);
create policy lihat on variabel    for select to authenticated using ((select peran()) is not null);

-- Akun: diri sendiri, pasien yang dipegang nakes, dan nakes di RS admin
create policy lihat on users for select to authenticated using (
  user_id = (select auth.uid())
  or ((select peran()) = 'nakes' and role = 'pasien' and pasien_saya(user_id))
  or ((select peran()) = 'admin' and role = 'nakes' and rs_id = (select rs_saya())));
create policy ubah_sendiri on users for update to authenticated
  using (user_id = (select auth.uid()) and (select peran()) is not null) with check (user_id = (select auth.uid()));

create policy lihat on profil_ibu for select to authenticated using (
  ibu_id = (select ibu_saya()) or ((select peran()) = 'nakes' and pasien_saya(user_id)));
create policy lihat on anak for select to authenticated using (
  ibu_id = (select ibu_saya()) or ((select peran()) = 'nakes' and anak_pasien_saya(anak_id, false)));
create policy tambah on anak for insert to authenticated with check (ibu_id = (select ibu_saya()));
create policy ubah on anak for update to authenticated
  using (ibu_id = (select ibu_saya())) with check (ibu_id = (select ibu_saya()));

create policy lihat on pengukuran for select to authenticated using (
  anak_milik_saya(anak_id) or ((select peran()) = 'nakes' and anak_pasien_saya(anak_id, true)));
create policy tambah on pengukuran for insert to authenticated with check (anak_milik_saya(anak_id));
create policy ubah on pengukuran for update to authenticated using (anak_milik_saya(anak_id)) with check (anak_milik_saya(anak_id));

-- Konsultasi: pasien pemiliknya dan nakes pemegangnya
create policy lihat on konsultasi for select to authenticated using (
  (pasien_id = (select auth.uid()) and (select peran()) = 'pasien')
  or (nakes_id = (select auth.uid()) and (select peran()) = 'nakes'));
create policy ubah_izin on konsultasi for update to authenticated
  using (pasien_id = (select auth.uid()) and (select peran()) = 'pasien') with check (pasien_id = (select auth.uid()));
create policy lihat on jawaban     for select to authenticated using (konsul_saya(konsul_id));
create policy lihat on rekomendasi for select to authenticated using (konsul_saya(konsul_id));
create policy lihat on pesan       for select to authenticated using (konsul_saya(konsul_id));

-- Hanya nakes: hasil SPK dan catatan tidak pernah terlihat pasien
create policy lihat  on hasil_spk          for select to authenticated using (konsul_saya(konsul_id, true));
create policy lihat  on catatan_konsultasi for select to authenticated using (konsul_saya(konsul_id, true));
create policy tambah on catatan_konsultasi for insert to authenticated
  with check (konsul_saya(konsul_id, true) and nakes_id = (select auth.uid()));

-- Basis aturan: dibaca nakes, diubah nakes berizin
create policy lihat on aturan           for select to authenticated using ((select peran()) = 'nakes');
create policy lihat on teks_rekomendasi for select to authenticated using ((select peran()) = 'nakes');
create policy lihat on versi_aturan     for select to authenticated using ((select peran()) = 'nakes');
create policy kelola on variabel         for all to authenticated using ((select boleh_aturan())) with check ((select boleh_aturan()));
create policy kelola on aturan           for all to authenticated using ((select boleh_aturan())) with check ((select boleh_aturan()));
create policy kelola on teks_rekomendasi for all to authenticated using ((select boleh_aturan())) with check ((select boleh_aturan()));

create policy lihat on rujukan for select to authenticated using (
  (nakes_id = (select auth.uid()) and (select peran()) = 'nakes')
  or ((select peran()) = 'admin' and rs_id = (select rs_saya())));
create policy lihat on sos for select to authenticated using (
  (pasien_id = (select auth.uid()) and (select peran()) = 'pasien')
  or ((select peran()) = 'admin' and rs_id = (select rs_saya())));
create policy lihat on log_status_sos for select to authenticated using (
  exists (select 1 from sos s where s.sos_id = log_status_sos.sos_id));

-- ------------------------------------------------------------
-- 8. REAL-TIME: hanya chat, status konsultasi, dan SOS
-- ------------------------------------------------------------
alter publication supabase_realtime add table pesan, konsultasi, sos;

-- ------------------------------------------------------------
-- 9. DATA AWAL (nilai CF masih contoh, perlu divalidasi tenaga kesehatan)
-- ------------------------------------------------------------
-- Ganti dengan rumah sakit di kecamatan kalian, termasuk koordinatnya.
insert into rumah_sakit (nama, alamat, lat, lng) values ('RS Mitra Sehat (contoh)', 'Alamat contoh', -7.80, 110.36);

insert into versi_aturan values (1, 1);
insert into variabel (var_kode, label, pertanyaan, kelompok, diisi_oleh) values
  ('A1', 'TB/U kurang dari −3 SD', null, 'Antropometri', 'ukur'),
  ('A2', 'TB/U −3 sampai kurang dari −2 SD', null, 'Antropometri', 'ukur'),
  ('A3', 'TB/U −2 sampai kurang dari −1 SD', null, 'Antropometri', 'ukur'),
  ('A4', 'Tinggi tidak naik 2 bulan', null, 'Antropometri', 'ukur'),
  ('A5', 'BB/U kurang dari −2 SD', null, 'Antropometri', 'ukur'),
  ('B1', 'BBLR (berat lahir kurang dari 2.500 g)', null, 'Riwayat lahir', 'lahir'),
  ('B2', 'Panjang lahir kurang dari 48 cm', null, 'Riwayat lahir', 'lahir'),
  ('B3', 'Prematur (kurang dari 37 minggu)', null, 'Riwayat lahir', 'lahir'),
  ('P1', 'Diare berulang', 'Anak sering diare dalam beberapa bulan terakhir', 'Penyakit anak', 'pasien'),
  ('P2', 'ISPA berulang', 'Anak sering batuk pilek atau ISPA berulang', 'Penyakit anak', 'pasien'),
  ('P3', 'Cacingan', 'Anak pernah cacingan', 'Penyakit anak', 'pasien'),
  ('P4', 'Penyakit kronis (diisi tenaga kesehatan)', null, 'Penyakit anak', 'nakes'),
  ('L1', 'Air atau jamban tidak layak', 'Air minum atau jamban di rumah belum layak', 'Lingkungan', 'pasien'),
  ('G1', 'Tidak ASI eksklusif', 'Anak tidak mendapat ASI saja pada 6 bulan pertama', 'Asupan anak', 'pasien'),
  ('G2', 'Frekuensi makan kurang', 'Anak makan kurang dari 3 kali sehari', 'Asupan anak', 'pasien'),
  ('G3', 'Protein hewani kurang dari 1 kali sehari', 'Lauk hewani (telur, ikan, ayam, daging) kurang dari sekali sehari', 'Asupan anak', 'pasien'),
  ('G4', 'Keragaman pangan kurang dari 5 kelompok', 'Makanan anak kurang beragam (kurang dari 5 kelompok pangan)', 'Asupan anak', 'pasien'),
  ('G5', 'Nafsu makan rendah', 'Nafsu makan anak rendah atau susah makan', 'Asupan anak', 'pasien'),
  ('I1', 'Tinggi ibu kurang dari 150 cm', null, 'Data ibu', 'nakes'),
  ('I2', 'LILA kurang dari 23,5 cm (KEK)', null, 'Data ibu', 'nakes'),
  ('I3', 'Anemia (Hb kurang dari 11 g/dL)', null, 'Data ibu', 'nakes'),
  ('I4', 'Tablet tambah darah tidak rutin', null, 'Data ibu', 'nakes'),
  ('I5', 'Jarak kehamilan kurang dari 24 bulan', null, 'Data ibu', 'nakes'),
  ('I6', 'Usia ibu kurang dari 20 atau lebih dari 35 tahun', null, 'Data ibu', 'nakes');
insert into aturan (aturan_id, jika, maka, cf_pakar) values
  ('R01', '{G3}', 'MA', 0.70),
  ('R02', '{G2}', 'MA', 0.60),
  ('R03', '{G4}', 'MA', 0.60),
  ('R04', '{G1}', 'MA', 0.40),
  ('R05', '{G5}', 'MA', 0.50),
  ('R06', '{P1}', 'MI', 0.70),
  ('R07', '{P2}', 'MI', 0.50),
  ('R08', '{P3}', 'MI', 0.60),
  ('R09', '{P4}', 'MI', 0.80),
  ('R10', '{L1}', 'MI', 0.40),
  ('R11', '{B1}', 'ML', 0.70),
  ('R12', '{B2}', 'ML', 0.70),
  ('R13', '{B3}', 'ML', 0.50),
  ('R14', '{I1}', 'MB', 0.50),
  ('R15', '{I2}', 'MB', 0.70),
  ('R16', '{I3}', 'MB', 0.60),
  ('R20', '{A1}', 'RS', 1.00),
  ('R21', '{A2}', 'RS', 0.90),
  ('R22', '{A3}', 'RS', 0.50),
  ('R23', '{A4}', 'RS', 0.60),
  ('R24', '{MA}', 'RS', 0.60),
  ('R25', '{MI}', 'RS', 0.50),
  ('R26', '{ML}', 'RS', 0.40),
  ('R27', '{MB}', 'RS', 0.30),
  ('R28', '{MA,MI}', 'RS', 0.80),
  ('R29', '{A5}', 'RS', 0.40),
  ('R30', '{I2}', 'RJ', 0.70),
  ('R31', '{I3}', 'RJ', 0.60),
  ('R32', '{I4}', 'RJ', 0.40),
  ('R33', '{I1}', 'RJ', 0.40),
  ('R34', '{I5}', 'RJ', 0.40),
  ('R35', '{I6}', 'RJ', 0.30);
insert into teks_rekomendasi (kode, isi) values
  ('MA', 'Beri protein hewani (telur, ikan, hati ayam, daging) setiap hari. Atur makan 3 kali utama dan 2 kali selingan, dan tambah ragam pangan sampai 5 kelompok atau lebih.'),
  ('MI', 'Jaga kebersihan: cuci tangan dengan sabun, pakai air bersih dan jamban sehat. Saat anak sakit tetap beri makan sedikit-sedikit tapi sering, dan periksakan ke puskesmas bila diare atau batuk tidak membaik.'),
  ('ML', 'Timbang dan ukur panjang badan anak tiap bulan di posyandu supaya pertumbuhannya terpantau lebih dekat.'),
  ('MB', 'Ibu perlu menjaga gizinya sendiri: makan lebih beragam dan minum tablet tambah darah sesuai anjuran bidan atau dokter.'),
  ('RJ', 'Kehamilan ibu perlu pemantauan lebih dekat. Periksakan kehamilan secara rutin ke bidan atau dokter.'),
  ('tinggi', 'Sebaiknya anak diperiksa langsung di puskesmas atau rumah sakit. Tenaga kesehatan akan membantu bila perlu rujukan.'),
  ('rendah', 'Pertumbuhan anak sesuai. Lanjutkan makan beragam dan ukur anak tiap bulan.'),
  ('ibu.hamil', 'Selama hamil tambah porsi makan dan lauk protein (telur, ikan, tempe), makan sayur dan buah, dan minum tablet tambah darah sesuai anjuran.'),
  ('ibu.nifas', 'Masa nifas butuh makan lebih sering dengan protein dan zat besi (hati ayam, telur, sayur hijau) serta cukup minum.'),
  ('ibu.menyusui', 'Saat menyusui tambah porsi makan dan minum, makan lauk protein dan sayur buah setiap hari, dan beri ASI eksklusif sampai 6 bulan.');
update versi_aturan set versi = 1;

commit;
