// Edge Function: manage-accounts
// Operasi akun yang membutuhkan service_role (tidak pernah ada di aplikasi Android):
//   create         -> super_admin menambah akun
//   change_email   -> pemilik akun (wajib kata sandi saat ini) atau admin/super_admin
//   reset_password -> super_admin mengatur kata sandi sementara akun lain
// Identitas pemanggil dibaca dari JWT oleh Supabase Auth, dan haknya diperiksa di database.
// Tanpa dependensi, sehingga bisa juga ditempel lewat Dashboard > Edge Functions.

type Json = Record<string, unknown>;

class HttpError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

const URL_BASE = Deno.env.get("SUPABASE_URL")!;

// Proyek lama memakai SUPABASE_*_KEY, proyek baru memakai kumpulan key berbentuk JSON.
function readKey(legacy: string, keySet: string): string {
  const raw = Deno.env.get(keySet);
  if (raw) {
    try {
      const keys = JSON.parse(raw) as Record<string, string>;
      const key = keys.default ?? Object.values(keys)[0];
      if (key) return key;
    } catch {
      // Lanjut ke key lama.
    }
  }
  return Deno.env.get(legacy) ?? "";
}

const PUBLIC_KEY = readKey("SUPABASE_ANON_KEY", "SUPABASE_PUBLISHABLE_KEYS");
const SECRET_KEY = readKey("SUPABASE_SERVICE_ROLE_KEY", "SUPABASE_SECRET_KEYS");

const ROLES = ["warga", "petugas", "admin", "super_admin"];
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function call(path: string, method: string, key: string, token: string | null, body?: Json) {
  const headers: Record<string, string> = { apikey: key, "Content-Type": "application/json" };
  // Key format baru (sb_...) bukan JWT, jadi tidak boleh dikirim sebagai Bearer.
  if (token) headers.Authorization = `Bearer ${token}`;
  else if (!key.startsWith("sb_")) headers.Authorization = `Bearer ${key}`;
  return fetch(`${URL_BASE}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

const asAdmin = (path: string, method: string, body?: Json) => call(path, method, SECRET_KEY, null, body);
const asCaller = (token: string, path: string, method: string, body?: Json) =>
  call(path, method, PUBLIC_KEY, token, body);

async function readJson(res: Response): Promise<Json> {
  try {
    return (await res.json()) as Json;
  } catch {
    return {};
  }
}

function text(body: Json, key: string): string {
  const value = body[key];
  return typeof value === "string" ? value.trim() : "";
}

function requireEmail(body: Json): string {
  const email = text(body, "email").toLowerCase();
  if (!EMAIL.test(email) || email.length > 254) throw new HttpError(400, "Format email tidak valid.");
  return email;
}

function requirePassword(body: Json): string {
  const password = typeof body.password === "string" ? body.password : "";
  if (password.length < 8 || password.length > 72) {
    throw new HttpError(400, "Kata sandi harus 8 sampai 72 karakter.");
  }
  return password;
}

function requireUserId(body: Json): string {
  const id = text(body, "user_id");
  if (!UUID.test(id)) throw new HttpError(400, "ID pengguna tidak valid.");
  return id;
}

function authError(status: number, err: Json, fallback: string): HttpError {
  const detail = `${err.error_code ?? ""} ${err.msg ?? err.message ?? ""}`.toLowerCase();
  // Auth meneruskan pelanggaran UNIQUE dari Postgres apa adanya (kode 23505).
  if (detail.includes("profiles_phone_number_key") || detail.includes("database error")) {
    return new HttpError(409, "Nomor HP sudah dipakai akun lain.");
  }
  if (detail.includes("email_exists") || detail.includes("already been registered") || detail.includes("users_email")) {
    return new HttpError(409, "Email sudah dipakai akun lain.");
  }
  if (detail.includes("weak_password")) return new HttpError(400, "Kata sandi terlalu lemah.");
  console.error("auth admin error", status, err.error_code ?? "unknown");
  return new HttpError(502, fallback);
}

interface Profile {
  id: string;
  full_name: string;
  role: string;
}

async function getProfile(id: string): Promise<Profile | null> {
  const res = await asAdmin(`/rest/v1/profiles?select=id,full_name,role&id=eq.${id}`, "GET");
  if (!res.ok) throw new HttpError(502, "Gagal membaca profil.");
  return ((await res.json()) as Profile[])[0] ?? null;
}

async function audit(actor: Profile, action: string, targetId: string, details: string) {
  const res = await asAdmin("/rest/v1/audit_logs", "POST", {
    actor_id: actor.id,
    actor_name: actor.full_name,
    actor_role: actor.role,
    action,
    entity_type: "profiles",
    entity_id: targetId,
    details,
    status: "SUCCESS",
  });
  // Perubahan akun sudah terjadi, jadi kegagalan log dicatat dan tidak dilaporkan sebagai gagal.
  if (!res.ok) console.error("audit insert failed", res.status);
}

async function canManage(token: string, userId: string): Promise<boolean> {
  const res = await asCaller(token, "/rest/v1/rpc/can_manage_profile", "POST", { p_user_id: userId });
  return res.ok && (await res.json()) === true;
}

async function createAccount(actor: Profile, token: string, body: Json): Promise<Json> {
  if (actor.role !== "super_admin") throw new HttpError(403, "Hanya super admin yang dapat menambah akun.");

  const email = requireEmail(body);
  const password = requirePassword(body);
  const fullName = text(body, "full_name");
  const phone = text(body, "phone_number").replace(/[\s()-]/g, "").replace(/^0/, "+62").replace(/^62/, "+62");
  const address = text(body, "address");
  const role = text(body, "role");
  const rwUnitId = text(body, "rw_unit_id");

  if (!fullName || fullName.length > 100) throw new HttpError(400, "Nama wajib diisi (maksimal 100 karakter).");
  if (!/^\+628\d{7,12}$/.test(phone)) throw new HttpError(400, "Nomor HP tidak valid.");
  if (!address || address.length > 300) throw new HttpError(400, "Alamat wajib diisi (maksimal 300 karakter).");
  if (!ROLES.includes(role)) throw new HttpError(400, "Role tidak valid.");
  if (rwUnitId || role === "warga" || role === "petugas") {
    if (!UUID.test(rwUnitId)) throw new HttpError(400, "Unit RW wajib dipilih.");
    const res = await asCaller(token, `/rest/v1/rw_units?select=id&is_active=is.true&id=eq.${rwUnitId}`, "GET");
    if (!res.ok || ((await res.json()) as unknown[]).length === 0) {
      throw new HttpError(400, "Unit RW tidak ditemukan atau tidak aktif.");
    }
  }

  // Trigger handle_new_user membuat profil dengan role warga.
  const created = await asAdmin("/auth/v1/admin/users", "POST", {
    email,
    password,
    email_confirm: true,
    user_metadata: { full_name: fullName, phone_number: phone, address, rw_unit_id: rwUnitId },
  });
  const user = await readJson(created);
  if (!created.ok) throw authError(created.status, user, "Gagal membuat akun.");
  const id = String(user.id);

  if (role !== "warga") {
    // Memakai token pemanggil: database memeriksa ulang bahwa ia super_admin.
    const res = await asCaller(token, "/rest/v1/rpc/set_user_role", "POST", { p_user_id: id, p_role: role });
    if (!res.ok) {
      const removed = await asAdmin(`/auth/v1/admin/users/${id}`, "DELETE");
      if (!removed.ok) console.error("rollback delete failed", id, removed.status);
      throw new HttpError(502, "Gagal mengatur role. Akun tidak jadi dibuat.");
    }
  }

  await audit(actor, "CREATE_ACCOUNT", id, `Menambah akun ${fullName} dengan role ${role}`);
  return { user_id: id };
}

async function changeEmail(actor: Profile, token: string, callerEmail: string, body: Json): Promise<Json> {
  const userId = requireUserId(body);
  const email = requireEmail(body);
  if (!(await canManage(token, userId))) throw new HttpError(403, "Anda tidak berhak mengubah email akun ini.");

  if (userId === actor.id) {
    // Email menentukan siapa yang bisa reset kata sandi, jadi pemilik harus membuktikan diri lagi.
    const current = typeof body.current_password === "string" ? body.current_password : "";
    if (!current) throw new HttpError(400, "Masukkan kata sandi saat ini untuk mengganti email.");
    const check = await call("/auth/v1/token?grant_type=password", "POST", PUBLIC_KEY, null, {
      email: callerEmail,
      password: current,
    });
    const session = await readJson(check);
    if (check.status === 429) throw new HttpError(429, "Terlalu banyak percobaan. Tunggu beberapa saat.");
    if (!check.ok) throw new HttpError(400, "Kata sandi saat ini salah.");
    await asCaller(String(session.access_token), "/auth/v1/logout?scope=local", "POST");
  }

  const res = await asAdmin(`/auth/v1/admin/users/${userId}`, "PUT", { email, email_confirm: true });
  const updated = await readJson(res);
  if (!res.ok) throw authError(res.status, updated, "Gagal mengubah email.");

  const target = await getProfile(userId);
  await audit(actor, "CHANGE_EMAIL", userId, `Mengubah email ${target?.full_name ?? userId} menjadi ${email}`);
  return { user_id: userId };
}

async function resetPassword(actor: Profile, body: Json): Promise<Json> {
  if (actor.role !== "super_admin") throw new HttpError(403, "Hanya super admin yang dapat mereset kata sandi.");
  const userId = requireUserId(body);
  const password = requirePassword(body);
  if (userId === actor.id) throw new HttpError(400, "Gunakan menu Lupa Kata Sandi untuk akun sendiri.");
  const target = await getProfile(userId);
  if (!target) throw new HttpError(404, "Akun tidak ditemukan.");

  const res = await asAdmin(`/auth/v1/admin/users/${userId}`, "PUT", { password });
  const updated = await readJson(res);
  if (!res.ok) throw authError(res.status, updated, "Gagal mereset kata sandi.");
  await audit(actor, "RESET_PASSWORD", userId, `Mereset kata sandi ${target.full_name}`);
  return { user_id: userId };
}

async function handle(req: Request): Promise<Json> {
  if (req.method !== "POST") throw new HttpError(405, "Metode tidak didukung.");
  const token = (req.headers.get("Authorization") ?? "").replace(/^Bearer\s+/i, "");
  if (!token) throw new HttpError(401, "Silakan masuk terlebih dahulu.");

  const userRes = await asCaller(token, "/auth/v1/user", "GET");
  if (!userRes.ok) throw new HttpError(401, "Sesi berakhir. Silakan masuk kembali.");
  const user = await readJson(userRes);
  const actor = await getProfile(String(user.id));
  if (!actor) throw new HttpError(403, "Profil akun tidak ditemukan.");

  let body: Json;
  try {
    body = (await req.json()) as Json;
  } catch {
    throw new HttpError(400, "Data tidak valid.");
  }

  switch (body?.action) {
    case "create":
      return await createAccount(actor, token, body);
    case "change_email":
      return await changeEmail(actor, token, String(user.email ?? ""), body);
    case "reset_password":
      return await resetPassword(actor, body);
    default:
      throw new HttpError(400, "Aksi tidak dikenal.");
  }
}

Deno.serve(async (req) => {
  try {
    return Response.json(await handle(req));
  } catch (err) {
    if (err instanceof HttpError) return Response.json({ message: err.message }, { status: err.status });
    console.error("unexpected error", err instanceof Error ? err.message : "unknown");
    return Response.json({ message: "Terjadi kesalahan pada server." }, { status: 500 });
  }
});
