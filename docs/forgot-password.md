# Konfigurasi Lupa Kata Sandi (Alur OTP Tanpa Deep Link)

Fitur **Lupa Kata Sandi** pada aplikasi Bank Sampah Bersinar menggunakan alur **OTP 6 digit via email** (tanpa deep link) melalui endpoint Supabase GoTrue (`/auth/v1`).

## 1. Pengaturan Template Email di Supabase Dashboard
Buka **Supabase Dashboard → Authentication → Email Templates → Reset Password**, lalu pastikan isi template menampilkan `{{ .Token }}` (kode OTP 6 digit) agar pengguna dapat menyalin dan memasukkannya di layar verifikasi aplikasi:

- **Subject**:
  ```text
  Kode Reset Kata Sandi - Bank Sampah Bersinar
  ```
- **Body (HTML)**:
  ```html
  <h2>Reset Kata Sandi</h2>
  <p>Gunakan kode OTP 6 digit berikut pada aplikasi Bank Sampah Bersinar untuk mengatur ulang kata sandi Anda:</p>
  <p style="font-size: 28px; font-weight: bold; letter-spacing: 6px;">{{ .Token }}</p>
  <p>Jangan bagikan kode ini kepada siapa pun. Jika Anda tidak merasa meminta reset kata sandi, abaikan email ini.</p>
  ```

## 2. Rekomendasi Custom SMTP
- **SMTP bawaan Supabase** memiliki batasan pengiriman yang sangat ketat dan hanya cocok untuk uji coba terbatas.
- Untuk lingkungan produksi atau pengujian intensif, aktifkan **Custom SMTP** pada **Project Settings → Authentication → SMTP Settings** (mis. Resend, SendGrid, Postmark, atau Brevo) agar email OTP terkirim cepat dan tidak terkena rate limit.

## 3. Alur API GoTrue di Aplikasi Android
1. **Kirim OTP**: `POST /auth/v1/recover` dengan body `{"email": "..."}`.
   - Aplikasi selalu menampilkan pesan generik: *"Jika email terdaftar, kode OTP telah dikirim ke kotak masuk Anda."* (mencegah enumerasi akun).
   - Tombol kirim ulang memiliki cooldown **60 detik**.
2. **Verifikasi OTP**: `POST /auth/v1/verify` dengan body `{"type": "recovery", "email": "...", "token": "<6-digit>"}`.
   - Mengembalikan `access_token` sementara khusus sesi pemulihan. Bila kata sandi baru ditolak karena lemah, token ini dipakai lagi sehingga pengguna tidak perlu meminta kode baru.
   - Aplikasi menerima kode 6–8 digit, sesuai pengaturan **OTP length** di proyek Supabase.
3. **Perbarui Kata Sandi**: `PUT /auth/v1/user` dengan header `Authorization: Bearer <recovery_access_token>` dan body `{"password": "<sandi_baru_min_8_karakter>"}`.
   - Setelah berhasil, aplikasi membersihkan sesi/token recovery (`logout`) dan mengarahkan pengguna kembali ke layar Login untuk masuk dengan kata sandi baru.

## 4. Akun Tanpa Kotak Masuk Asli
Akun uji `*.test@bsb.id` tidak memiliki kotak masuk, jadi OTP-nya tidak dapat diterima di proyek hosted. Gunakan akun dengan email asli untuk menguji alur ini, atau **Super Admin → Akun & Role → Reset Kata Sandi** untuk mengatur kata sandi baru langsung (lewat Edge Function `manage-accounts`, tercatat di audit log).
