# Auva Listen Together — Cloudflare Workers + Durable Objects

Backend Dengar Bersama / Listen Together untuk Auva, pengganti backend Go di
Render Free (`backend/`, `bitchord-listen-together.onrender.com`).

**Masalah yang diselesaikan:** server Render Free tidur setelah 15 menit idle
dan state party hanya ada di memori proses — party hilang saat instance
spin-down, dan client harus menunggu cold start. Di sini tiap party adalah
satu Durable Object dengan state persisten di storage SQLite: tidak ada
spin-down, tidak ada kehilangan state, dan party tetap hidup selama ada
anggotanya.

**Status: BELUM DEPLOY.** Kode di sini lengkap, tapi belum ada akun Cloudflare,
belum ada Worker yang terbit, dan default `LISTEN_TOGETHER_SERVER` di aplikasi
sengaja TIDAK diubah. Lihat `docs/LISTEN-TOGETHER-CLOUDFLARE.md` (root repo)
untuk panduan deploy.

## Arsitektur

```
Client Android ──HTTPS/WSS──> Worker (src/index.ts)
   │                              │  routing + rate limit per IP + alokasi kode
   │                              ├─ /api/parties/*, /ws/parties/*, /invite/*
   │                              │     └─> PartyDO, idFromName(kode party)
   │                              └─ /api/presence, /api/stats/*
   │                                    └─> PresenceDO (satu instance global)
   │
   │   1 Durable Object = 1 party. State (anggota, playback, antrean)
   │   disimpan di DO storage (SQLite) pada SETIAP mutasi — bukan memori.
   │   Socket WebSocket memakai hibernation API: DO tidur saat idle dan
   │   bangun saat ada pesan masuk, alarm, atau socket menutup.
```

| File | Isi |
|---|---|
| `src/index.ts` | Worker entry: routing, CORS, rate limit per IP, `POST /api/parties` (alokasi kode), teruskan ke DO. |
| `src/party-do.ts` | `PartyDO`: REST party + WebSocket + invite + alarm heartbeat/sapu. |
| `src/party.ts` | Logika party murni (tanpa API Cloudflare): join/rejoin, playback, antrean, control, frame wire. |
| `src/protocol.ts` | Konstanta protokol, validasi, kode party, token, helper JSON/error. |
| `src/presence-do.ts` | `PresenceDO`: penghitung "aplikasi terbuka" + badge SVG. |
| `src/invite.ts` | Halaman landing invite web (`/invite/{code}`). |
| `src/env.ts` | Tipe `Env` (binding + vars). |
| `wrangler.toml` | Nama Worker, binding DO, migrasi SQLite, vars. |

## Pemetaan endpoint: Go lama → Worker/DO baru

| Go (Render) | Baru | Keterangan |
|---|---|---|
| `GET /` | Worker langsung | `{service, backend, serverMs}` — **tanpa** `members`/`parties` (lihat perbedaan). |
| `GET /healthz` | Worker langsung | `{ok: true, serverMs}` — dipakai client untuk cek online/offline (`probeHealthWithLatency` mencari `"ok":true`). |
| `GET /api/time` | Worker langsung | `{serverMs}`. |
| `POST /api/parties` | Worker + PartyDO (`/__internal__/create`) | Worker alokasi kode (coba ulang maks. 12x), DO membuat party + anggota pertama. → `201 {code, token, you, party}`. |
| `POST /api/parties/{code}/join` | PartyDO | Rejoin pakai token di header `Authorization` (bukan body). |
| `GET /api/parties/{code}` | PartyDO | Butuh Bearer token. |
| `GET /api/parties/{code}/preview` | PartyDO | Tanpa auth; hanya nama/avatar/kepenuhan. |
| `POST /api/parties/{code}/leave` | PartyDO | Butuh Bearer token; kirim `bye{reason:"left"}` ke socket yang pergi. |
| `GET /ws/parties/{code}` | PartyDO | Upgrade WebSocket; token via header `Authorization` (Android) atau subprotocol `bitchord.v1, bitchord.token.<hex>` (browser). |
| `GET /invite/{code}` | PartyDO | Halaman HTML invite (branding Auva). |
| `POST /api/presence` | PresenceDO | Validasi + aturan Origin sama seperti Go. |
| `GET /api/stats/live` | PresenceDO | `{online, android, pc, browser, updatedAt}`, `Cache-Control: public, max-age=15`. |
| `GET /api/stats/live/badge.svg` | PresenceDO | SVG badge — geometri disalin dari Go. |

## Pemetaan frame WebSocket

Semua nama type, nama action, dan nama field SAMA PERSIS dengan Go
(`protocol.go`, `main.go`) dan model Kotlin (`PartyModels.kt`). Client Android
tidak perlu berubah.

### Server → client

| Frame | Isi | Status |
|---|---|---|
| `welcome` | `{you, party, serverMs}` | ✅ sama |
| `state` | `{playback, serverMs}` | ✅ sama (playback: `seq, track, queueSeq, queueIndex, queueLength, isPlaying, positionMs, anchorMs, effectivePositionMs, updatedBy, startedBy, startedByName, autoplayEnabled, updatedAtMs`) |
| `queue` | `{queue: {seq, index, items}, serverMs}` | ✅ sama |
| `members` | `{members, maxMembers, hostOnlyControl, serverMs}` | ✅ sama (anggota terurut waktu join) |
| `pong` | `{clientMs, serverMs}` | ✅ sama (`clientMs` digemakan apa adanya) |
| `error` | `{error, message}` | ✅ sama (semua kode error Go dipakai ulang) |
| `bye` | `{reason, message?}` | ✅ sama, + `reason: "party_ended"` baru (lihat perbedaan) |
| `activity` | `{action, by, detail, atMs}` | ✅ sama (teks detail disalin dari Go) |

### Client → server

| Frame | Penanganan | Status |
|---|---|---|
| `ping {clientMs}` | Balas `pong` | ✅ |
| `sync` | Kirim `state` ke pengirim | ✅ |
| `syncQueue` | Kirim `queue` ke pengirim | ✅ |
| `report {positionMs, isPlaying}` | Cek drift > 1500 ms → `console.log` (Go: log server) | ✅ |
| `control {action, ...}` | Semua 15 action di bawah | ✅ |

### Control actions

| Action | Field | Status |
|---|---|---|
| `play` | `positionMs?` | ✅ (lead 350 ms) |
| `pause` | `positionMs?` | ✅ |
| `seek` | `positionMs` (wajib) | ✅ |
| `setTrack` | `track, positionMs, isPlaying, queueIndex?` | ✅ (nearest-index, `startedBy`) |
| `setQueue` | `queue, queueIndex` | ✅ (potong histori + maks. 25 mendatang) |
| `queueAdd` | `track` (tunggal) atau `tracks`, `playNext` | ✅ (dedupe AutoPlay, `queue_full`) |
| `queueRemove` | `videoId` atau `index` | ✅ (tidak bisa hapus lagu aktif) |
| `queueClear` | — | ✅ |
| `queueMove` | `fromIndex, toIndex, videoId?` | ✅ (resolusi via `videoId`, hanya area mendatang) |
| `next` / `previous` | — | ✅ (`end_of_queue` / `start_of_queue`) |
| `kick` | `memberId` | ✅ host-only; target terima `bye{reason:"kicked"}` + socket ditutup |
| `setMaxMembers` | `maxMembers` (2–10) | ✅ host-only |
| `setAutoplay` | `enabled` | ✅ |
| `setHostOnlyControl` | `enabled` | ✅ host-only |

**Tidak ada frame yang tidak bisa dipetakan.** Semua frame dan action Go ada
padanannya di sini. Yang tidak dipetakan hanyalah hal di luar protokol
(lihat "Perbedaan yang disengaja").

## Aturan main yang dipertahankan

- Kode party 6 karakter, alfabet tanpa I/L/O; normalisasi I/L→1, O→0.
- Anggota dihitung per device; host = anggota pertama; host pindah saat host pergi.
- Rejoin butuh token (perbandingan waktu-konstan); token TIDAK dirotasi.
- `hostOnlyControl` membatasi 12 action ke host; `kick`/`setMaxMembers`/
  `setHostOnlyControl` selalu host-only.
- Playhead = `positionMs` pada `anchorMs` + lead 350 ms saat play/seek/setTrack.
- `seq` naik tiap perubahan playback, `queueSeq` tiap perubahan antrean;
  client mengabaikan state dengan `seq` lebih tua.
- Antrean tidak ikut di frame `state` — hanya `queueSeq`/`queueIndex`/
  `queueLength`; daftar lengkap hanya di snapshot, frame `queue`, dan `syncQueue`.
- Grace putus 45 dtk, party kosong dihapus setelah 120 dtk, umur maks. 12 jam.
- Rate limit: 2 pembuatan party/menit/IP, 25 control/dtk/anggota,
  30 frame/dtk/anggota, body 16 KB, frame WS 16 KB.
- Token tidak pernah lewat URL; subprotocol browser dijawab `bitchord.v1`
  tanpa menggema token.

## Perbedaan yang disengaja dari backend Go

1. **`GET /` tanpa `members`/`parties`.** Tidak ada registry global di
   Workers Free tanpa koordinasi antar-DO. Client tidak memakai endpoint ini.
2. **Tanpa batas global 50 party (`JAM_MAX_PARTIES`).** Tiap party adalah DO
   sendiri; tidak ada penghitung global yang murah. Abuse dibatasi rate limit
   pembuatan (2/menit/IP) + TTL party (kosong 120 dtk, umur 12 jam). Kalau
   nanti butuh, tambahkan RegistryDO — bukan bagian dari tugas ini.
3. **Pengalihan host deterministik.** Go memilih survivor lewat iterasi map
   (acak); di sini anggota yang paling dulu join. Client hanya membaca flag
   `isHost`, jadi tidak ada dampak protokol.
4. **Frame `members` terurut waktu join.** Go memakai urutan map (acak);
   snapshot Go sendiri sudah terurut — di sini konsisten di keduanya.
5. **`bye` dengan `reason: "party_ended"`.** Go menutup socket party yang
   kedaluwarsa tanpa kabar, sehingga client retry WS selamanya ke party yang
   sudah tidak ada. Di sini dikirim `bye` dulu supaya client keluar bersih
   lewat jalur `bye` yang sudah ditanganinya. Client lama (yang tidak kenal
   reason ini) tetap keluar karena `bye` apa pun memicu `leaveParty()`.
6. **Socket lama tidak menandai anggota putus.** Di Go, penutupan socket lama
   (saat reconnect) sempat menandai anggota sebagai putus meski socket barunya
   sudah hidup. Di sini `webSocketClose` memeriksa dulu apakah masih ada
   socket lain untuk anggota yang sama.
7. **Jam dinding, bukan monotonik.** Go memakai jam monotonik sejak start
   proses (kebal langkah mundur NTP); Workers hanya punya `Date.now()`.
   Sinkronisasi playhead memakai selisih antar frame, jadi langkah kecil
   tidak merusak posisi.
8. **Rate limit per-isolat.** Tabel rate limit Go global per proses; di
   Workers tiap isolate punya tabelnya sendiri (best-effort).
9. **Broadcast sekuensial.** Go memakai fan-out goroutine karena satu socket
   lambat bisa menahan yang lain; di Workers `ws.send()` non-blocking dan
   murah, jadi tidak perlu.
10. **Halaman invite bermerek Auva** (judul, aksen `#FA2D48`, tautan rilis
    Auva). Skema deep link tetap `bitchord://` karena intent-filter Android
    masih memakai skema itu (mengubahnya butuh perubahan manifest — di luar
    cakupan backend).

## Batasan Free plan Cloudflare yang relevan

Angka di bawah dicek 7 Des 2026 dari halaman harga resmi Cloudflare
(`developers.cloudflare.com/workers/platform/pricing`) — **verifikasi ulang
saat deploy**, karena Cloudflare mengubah harga/limit dari waktu ke waktu.
Tidak ada kartu kredit yang diminta untuk Free plan; pemakaian lewat batas
membuat request gagal sampai reset 00:00 UTC, bukan menimbulkan tagihan.

| Item | Free plan | Catatan |
|---|---|---|
| Worker requests | 100.000 / hari | Termasuk tiap REST + tiap upgrade WS (1x per socket). CPU maks. 10 ms per invocation — handler di sini jauh di bawah itu. |
| Durable Objects requests | 100.000 / hari | Termasuk HTTP ke DO, pesan WebSocket (masuk/keluar), dan pemanggilan alarm. |
| Durable Objects duration | 13.000 GB-s / hari | Tiap objek ditagih 128 MB: 1 objek aktif 1 jam = 460,8 GB-s → ~28 objek-jam/hari. Objek yang hibernasi (idle, socket tertidur) TIDAK ditagih durasi. |
| Durable Objects storage (SQLite) | 5 GB | Hanya SQLite-backed DO yang tersedia di Free; KV-backed butuh Paid. State satu party hanya kilobyte. |
| Workers Paid (bila nanti perlu) | $5/bln | 10 jt request/bln, DO 1 jt request/bln + $0,15/jt berikutnya. |

### Anggaran kasar (konservatif — pesan WS masuk DAN keluar dihitung)

Satu party 5 anggota aktif 1 jam menghabiskan ±6.700 request DO:

| Sumber | Per jam |
|---|---|
| Alarm heartbeat (tiap 5 dtk) | 720 |
| Ping masuk (tiap 15 dtk × 5 anggota) | 1.200 |
| Pong keluar (× 5 anggota) | 1.200 |
| Broadcast `state` (tiap 5 dtk × 5 anggota) | 3.600 |
| **Total** | **±6.720** |

Jadi jatah 100.000/hari ≈ **±15 jam party 5-anggota per hari** (atau
proporsional: party 2 anggota ≈ 2,5x lebih hemat). Presence menambah ±288
request/hari per install yang terbuka (1 ping/5 menit) — kecil. Kalau
pemakaian mendekati batas, naikkan `HEARTBEAT_MS` di `wrangler.toml`
(mis. 10.000) untuk memotong hampir separuh pemakaian heartbeat — dengan
harga client lebih lambat menyadari frame yang hilang.

Perlu dicatat: angka di atas memakai hitungan konservatif. Kalau Cloudflare
ternyata hanya menghitung pesan WS masuk (bukan keluar), pemakaian nyata
bisa ~40% lebih rendah. Cek dasbor Cloudflare setelah deploy pertama untuk
angka sebenarnya.

## Menjalankan & memeriksa (tanpa deploy)

```bash
cd backend/cloudflare
npm install
npm run check    # tsc --noEmit — cek tipe saja, tanpa deploy
npx wrangler dev # jalankan lokal (DO memakai storage lokal Miniflare)
```

Uji lokal (di terminal lain saat `wrangler dev` jalan, default
`http://localhost:8787`):

```bash
# Health check — harus {"ok":true,...}
curl -s localhost:8787/healthz

# Buat party (ganti userId/deviceId sesukamu)
curl -s -X POST localhost:8787/api/parties \
  -H 'Content-Type: application/json' \
  -d '{"userId":"u1","deviceId":"d1","displayName":"Tes"}'

# WebSocket: pakai token dari respons di atas (wscat: npm i -g wscat)
wscat -c "ws://localhost:8787/ws/parties/<KODE>" \
  -H "Authorization: Bearer <TOKEN>"
# lalu kirim: {"type":"ping","clientMs":1700000000000}
# harus dibalas: {"type":"pong","clientMs":1700000000000,"serverMs":...}
```

## Deploy

Lihat `docs/LISTEN-TOGETHER-CLOUDFLARE.md` di root repo — panduan langkah
demi langkah untuk user (buat akun gratis → `wrangler deploy` → tempel URL ke
aplikasi). Ringkasnya: `npx wrangler deploy`, catat URL
`https://auva-listen-together.<subdomain>.workers.dev`, lalu masukkan URL itu
sebagai custom server di layar Dengar Bersama (atau sebagai default build
nanti — itu urusan koordinator, bukan langkah deploy ini).

## Yang belum terverifikasi

- **Kode belum pernah di-typecheck/di-deploy.** `npm run check` dan
  `wrangler dev` harus dijalankan saat deploy pertama (butuh Node + akun
  Cloudflare user). Verifikasi di sini hanya silang manual terhadap
  `protocol.go`, `party.go`, `main.go`, `ListenTogether.kt`, dan
  `PartyModels.kt`.
- **Angka limit Free plan** dicek dari halaman harga resmi 7 Des 2026
  (lihat tabel di atas) — verifikasi ulang saat deploy.
- **Perilaku hibernation + `serializeAttachment`** mengikuti dokumentasi
  Cloudflare; belum diuji dengan socket nyata (butuh deploy).
- **Hitungan anggaran request** adalah estimasi konservatif (lihat atas);
  angka nyata hanya terlihat di dasbor Cloudflare setelah dipakai.
