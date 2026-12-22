// Tes end-to-end akun & profil lewat API asli (Auth, PostgREST, Edge Function) untuk 4 role.
// Hanya untuk Supabase LOKAL yang baru diisi setup_complete.sql. Lihat docs/bootstrap.md.
//   API_URL=http://127.0.0.1:54321 ANON_KEY=... MAIL_URL=http://127.0.0.1:54324 node supabase/tests/e2e_accounts.mjs
const API = process.env.API_URL, KEY = process.env.ANON_KEY, MAIL = process.env.MAIL_URL;
if (!["127.0.0.1", "localhost"].includes(new URL(API).hostname)) throw new Error("Hanya untuk Supabase lokal.");
const PASS = "BsbTest!2026", run = Date.now().toString().slice(-7);
let ok = 0; const bad = [];
const check = (name, cond, info) => { cond ? ok++ : bad.push(name); console.log(`${cond ? "PASS" : "FAIL"}  ${name}${cond ? "" : "  -> " + JSON.stringify(info)}`); };
async function http(path, { token, method = "POST", body, prefer } = {}) {
  const r = await fetch(API + path, { method, headers: { apikey: KEY, "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}), ...(prefer ? { Prefer: prefer } : {}) }, body: body && JSON.stringify(body) });
  const t = await r.text(); let j; try { j = JSON.parse(t); } catch { j = t; } return { s: r.status, j };
}
const login = (email, password = PASS) => http("/auth/v1/token?grant_type=password", { body: { email, password } });
const rpc = (fn, token, body = {}) => http(`/rest/v1/rpc/${fn}`, { token, body });
const manage = (token, body) => http("/functions/v1/manage-accounts", { token, body });
const profile = async (token, id) => (await http(`/rest/v1/profiles?select=*&id=eq.${id}`, { token, method: "GET" })).j[0];

const A = {};
for (const r of ["warga", "petugas", "admin", "superadmin"]) {
  const l = await login(`${r}.test@bsb.id`); check(`login ${r}`, l.s === 200, l);
  A[r] = { id: l.j.user?.id, t: l.j.access_token, email: `${r}.test@bsb.id` };
  A[r].p = await profile(A[r].t, A[r].id); check(`${r} membaca profil sendiri`, A[r].p?.id === A[r].id, A[r].p);
}
const { warga: W, petugas: P, admin: G, superadmin: S } = A;
const units = (await http("/rest/v1/rw_units?select=id,name&order=name", { method: "GET", token: W.t })).j;
const upd = (who, target, over = {}) => rpc("update_profile", who.t, { p_user_id: target.id, p_full_name: target.p.full_name, p_phone_number: target.p.phone_number, p_address: target.p.address, p_rw_unit_id: target.p.rw_unit_id, ...over });

// 1. Tambah akun
const acc = (n, role, o = {}) => ({ action: "create", email: `${n}.${run}@bsb.id`, password: "AwalSandi#1", full_name: `Akun ${n}`, phone_number: `0812${run}${n.length % 10}`, address: "Jl. Uji 1", role, rw_unit_id: units[0].id, ...o });
for (const [n, who] of [["warga", W], ["petugas", P], ["admin", G]]) { const r = await manage(who.t, acc("tolak", "warga")); check(`${n} TIDAK bisa tambah akun`, r.s === 403, r); }
check("tanpa login TIDAK bisa tambah akun", (await manage(null, acc("tolak", "warga"))).s === 401);
check("token anon key TIDAK bisa tambah akun", (await manage(KEY, acc("tolak", "warga"))).s === 401);
const N = {};
for (const [n, role] of [["w", "warga"], ["pp", "petugas"], ["aaa", "admin"], ["ssss", "super_admin"]]) {
  const r = await manage(S.t, acc(n, role)); check(`superadmin menambah akun ${role}`, r.s === 200, r);
  const l = await login(`${n}.${run}@bsb.id`, "AwalSandi#1"); const p = l.j.user && await profile(l.j.access_token, l.j.user.id);
  check(`akun ${role} baru bisa login dengan role benar`, p?.role === role && p.rw_unit_id === units[0].id && p.phone_number.startsWith("+628"), p ?? l);
  N[role] = { id: l.j.user?.id, t: l.j.access_token, p, email: `${n}.${run}@bsb.id` };
}
check("email ganda ditolak", (await manage(S.t, acc("w", "warga", { phone_number: "081299990000" }))).s === 409);
const dup = await manage(S.t, acc("lain", "warga", { phone_number: N.warga.p.phone_number })); check("no HP ganda ditolak", dup.s === 409, dup);
check("role ngawur ditolak", (await manage(S.t, acc("x9", "root"))).s === 400);
check("kata sandi pendek ditolak", (await manage(S.t, acc("x9", "warga", { password: "123" }))).s === 400);

// 2. Edit profil
for (const [n, who] of Object.entries(A)) { const r = await upd(who, who, { p_full_name: `Nama ${n}`, p_rw_unit_id: units[1].id }); who.p = await profile(who.t, who.id); check(`${n} mengubah nama & unit sendiri`, r.s === 204 && who.p.full_name === `Nama ${n}` && who.p.rw_unit_id === units[1].id, r); }
check("admin mengubah profil warga", (await upd(G, N.warga, { p_full_name: "Diubah Admin", p_phone_number: `0813${run}9` })).s === 204 && (await profile(G.t, N.warga.id)).full_name === "Diubah Admin");
check("admin mengubah profil petugas", (await upd(G, N.petugas, { p_address: "Jl. Baru" })).s === 204);
check("superadmin mengubah profil admin", (await upd(S, N.admin, { p_full_name: "Diubah SA" })).s === 204);
for (const [n, who, target] of [["warga->warga", W, N.warga], ["warga->superadmin", W, S], ["petugas->warga", P, N.warga], ["admin->admin", G, N.admin], ["admin->superadmin", G, S]]) { const b = await profile(S.t, target.id); const r = await upd(who, target, { p_full_name: "Dibajak" }); check(`${n} edit profil DITOLAK`, r.s === 403 && (await profile(S.t, target.id)).full_name === b.full_name, r); }
check("anon edit profil DITOLAK", (await rpc("update_profile", null, { p_user_id: W.id, p_full_name: "x", p_phone_number: "081200000000", p_address: "x" })).s === 401);
check("no HP milik orang lain ditolak", (await upd(W, W, { p_phone_number: P.p.phone_number })).s === 400);
check("no HP tidak valid ditolak", (await upd(W, W, { p_phone_number: "123" })).s === 400);
check("unit palsu ditolak", (await upd(W, W, { p_rw_unit_id: crypto.randomUUID() })).s === 400);

// 3. Eskalasi role & tulis langsung ke tabel
for (const [n, who] of [["warga", W], ["petugas", P], ["admin", G]]) {
  for (const body of [{ role: "super_admin" }, { current_balance: 9e6 }, { full_name: "x" }]) { const r = await http(`/rest/v1/profiles?id=eq.${who.id}`, { method: "PATCH", token: who.t, body, prefer: "return=representation" }); check(`${n} PATCH langsung ${Object.keys(body)} DITOLAK`, r.s === 403, r); }
  check(`${n} set_user_role DITOLAK`, (await rpc("set_user_role", who.t, { p_user_id: who.id, p_role: "super_admin" })).s >= 400);
  await http("/auth/v1/user", { method: "PUT", token: who.t, body: { data: { role: "super_admin" } } });
  check(`${n} role tetap setelah semua percobaan`, (await profile(S.t, who.id)).role === who.p.role && (await profile(S.t, who.id)).current_balance === who.p.current_balance);
}
const su = await http("/auth/v1/signup", { body: { email: `reg.${run}@bsb.id`, password: "Daftar#123", data: { full_name: "Reg", phone_number: `+62814${run}1`, role: "super_admin", rw_unit_id: units[0].id } } });
const reg = await http(`/rest/v1/profiles?select=role&phone_number=eq.%2B62814${run}1`, { method: "GET", token: S.t }); check("registrasi dengan role titipan tetap warga", su.s === 200 && reg.j[0]?.role === "warga", [su.s, reg]);

// 4. Email
check("warga hanya melihat 0 email akun", (await rpc("list_account_emails", W.t)).j.length === 0);
check("petugas hanya melihat 0 email akun", (await rpc("list_account_emails", P.t)).j.length === 0);
check("admin melihat email akun", (await rpc("list_account_emails", G.t)).j.some((x) => x.email === W.email));
const mail = (t, id, email, pw) => manage(t, { action: "change_email", user_id: id, email, current_password: pw });
check("ganti email sendiri tanpa sandi DITOLAK", (await mail(W.t, W.id, `b1.${run}@bsb.id`)).s === 400);
check("ganti email sendiri dengan sandi salah DITOLAK", (await mail(W.t, W.id, `b1.${run}@bsb.id`, "salah-salah")).s === 400);
check("warga ganti email orang lain DITOLAK", (await mail(W.t, N.warga.id, `b2.${run}@bsb.id`, PASS)).s === 403);
check("admin ganti email superadmin DITOLAK", (await mail(G.t, S.id, `b3.${run}@bsb.id`)).s === 403);
const taken = await mail(W.t, W.id, P.email, PASS); check("email milik orang lain ditolak", taken.s === 409, taken);
W.email = `wargabaru.${run}@bsb.id`; const ce = await mail(W.t, W.id, W.email, PASS);
check("warga ganti email sendiri", ce.s === 200 && (await login(W.email)).s === 200 && (await login("warga.test@bsb.id")).s === 400, ce);
check("sesi warga tetap aktif setelah ganti email", (await profile(W.t, W.id))?.id === W.id);
check("admin ganti email warga", (await mail(G.t, N.warga.id, `viaadmin.${run}@bsb.id`)).s === 200 && (await login(`viaadmin.${run}@bsb.id`, "AwalSandi#1")).s === 200);

// 5. Kata sandi
const rp = (t, id) => manage(t, { action: "reset_password", user_id: id, password: "Reset#2026" });
check("admin reset sandi DITOLAK", (await rp(G.t, N.warga.id)).s === 403); check("warga reset sandi DITOLAK", (await rp(W.t, N.warga.id)).s === 403);
check("superadmin reset sandi petugas", (await rp(S.t, N.petugas.id)).s === 200 && (await login(N.petugas.email, "Reset#2026")).s === 200 && (await login(N.petugas.email, "AwalSandi#1")).s === 400);
for (const [n, who] of Object.entries(A)) {
  await http("/auth/v1/recover", { body: { email: who.email } }); let otp;
  for (let i = 0; i < 20 && !otp; i++) { await new Promise((r) => setTimeout(r, 250)); const l = await (await fetch(`${MAIL}/api/v1/search?query=${encodeURIComponent("to:" + who.email)}`)).json(); for (const m of l.messages ?? []) { const b = await (await fetch(`${MAIL}/api/v1/message/${m.ID}`)).json(); otp ??= (b.HTML + b.Text).match(/\b\d{6}\b/)?.[0]; } }
  check(`${n}: OTP salah ditolak`, (await http("/auth/v1/verify", { body: { type: "recovery", email: who.email, token: otp === "000000" ? "111111" : "000000" } })).s === 403);
  const v = await http("/auth/v1/verify", { body: { type: "recovery", email: who.email, token: otp } });
  const u = await http("/auth/v1/user", { method: "PUT", token: v.j.access_token, body: { password: `Lupa#${n}2026` } });
  check(`${n}: lupa kata sandi lewat OTP email`, u.s === 200 && (await login(who.email, `Lupa#${n}2026`)).s === 200 && (await login(who.email)).s === 400, [otp, v.s, u.s]);
}
// 6. Audit
const logs = (await http("/rest/v1/audit_logs?select=action", { method: "GET", token: S.t })).j.map((x) => x.action);
for (const a of ["CREATE_ACCOUNT", "UPDATE_PROFILE", "CHANGE_EMAIL", "RESET_PASSWORD", "UPDATE_ROLE"]) check(`audit log ${a} tercatat`, logs.includes(a));
check("admin gudang tidak bisa membaca audit log", (await http("/rest/v1/audit_logs?select=action", { method: "GET", token: G.t })).j.length === 0);
console.log(`\n${ok} lulus, ${bad.length} gagal`); if (bad.length) { console.log(bad.join("\n")); process.exit(1); }
