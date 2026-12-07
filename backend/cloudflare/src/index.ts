/**
 * Worker entry — routing HTTP + WebSocket ke Durable Object yang tepat.
 *
 * Arsitektur:
 *   Client Android ──HTTPS/WSS──> Worker ini (routing + rate limit IP)
 *        ├─ REST party / WS / invite ──> PartyDO (idFromName(kode party))
 *        └─ presence / stats        ──> PresenceDO (satu instance global)
 *
 * Worker ini TIDAK menyimpan state party apa pun: semua state ada di DO
 * storage. Yang ia lakukan hanya: validasi ringan, rate limit per IP,
 * alokasi kode party, dan meneruskan request ke DO yang tepat.
 *
 * Kompatibilitas: semua path dan bentuk respons SAMA dengan backend Go
 * (backend/main.go), supaya client Android yang sudah ada tidak berubah.
 * Satu-satunya endpoint yang sengaja berbeda: GET / tidak lagi mengembalikan
 * jumlah party/member live — di Workers tidak ada registry global tanpa
 * koordinasi antar-DO (lihat README).
 */
import * as P from "./protocol";
import { PartyDO } from "./party-do";
import { PresenceDO, presenceStub } from "./presence-do";
import type { Env } from "./env";

export { PartyDO, PresenceDO };

// ---------------------------------------------------------------------------
// Rate limit per IP — in-memory per isolate (best-effort).
//
// PERBEDAAN dari Go: Go memegang satu tabel rate limit untuk SELURUH proses.
// Workers menjalankan banyak isolate di banyak lokasi; tiap isolate punya
// tabelnya sendiri. Untuk batas seketat 2 pembuatan/menit, ini berarti
// penyerang yang berpindah isolate bisa lolos beberapa kali — tapi batas ini
// memang pengaman kasar, bukan pertahanan utama (pembuatan party juga butuh
// identitas dan party kedaluwarsa sendiri). Jangan andalkan ini sebagai
// satu-satunya kontrol abuse.
// ---------------------------------------------------------------------------
interface WindowEntry {
  start: number;
  count: number;
}

const createWindows = new Map<string, WindowEntry>();
const presenceWindows = new Map<string, WindowEntry>();
const MAX_WINDOW_ENTRIES = 10_000;

function allow(
  table: Map<string, WindowEntry>,
  key: string,
  limit: number,
  windowMs = 60_000,
): boolean {
  if (limit <= 0) return true;
  const now = Date.now();
  const entry = table.get(key);
  if (!entry || now - entry.start >= windowMs) {
    if (!entry && table.size >= MAX_WINDOW_ENTRIES) return false;
    table.set(key, { start: now, count: 1 });
    return true;
  }
  if (entry.count >= limit) return false;
  entry.count += 1;
  return true;
}

/**
 * IP client. Di balik Cloudflare, CF-Connecting-IP adalah sumber yang bisa
 * dipercaya (ditulis edge, bukan client). Fallback: entri TERAKHIR
 * X-Forwarded-For yang tidak kosong — sama seperti forwardedClientIP di Go
 * (entri pertama adalah yang ditulis penyerang).
 */
function clientIP(request: Request): string {
  const cf = request.headers.get("CF-Connecting-IP");
  if (cf && cf.trim() !== "") return cf.trim();
  const xff = request.headers.get("X-Forwarded-For") ?? "";
  const parts = xff.split(",");
  for (let i = parts.length - 1; i >= 0; i--) {
    const candidate = parts[i].trim();
    if (candidate !== "") return candidate;
  }
  return "unknown";
}

// ---------------------------------------------------------------------------
// CORS — sama seperti corsMiddleware di Go: hanya origin yang diizinkan yang
// mendapat header; client native tidak mengirim Origin.
// ---------------------------------------------------------------------------
function allowedOrigins(env: Env): string[] {
  return (env.ALLOWED_ORIGINS ?? "")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
}

function withCors(
  response: Response,
  request: Request,
  env: Env,
  extra: Record<string, string> = {},
): Response {
  const origin = request.headers.get("Origin") ?? "";
  const headers = new Headers(response.headers);
  if (origin !== "" && allowedOrigins(env).includes(origin)) {
    headers.set("Access-Control-Allow-Origin", origin);
    headers.set("Vary", "Origin");
    headers.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
    headers.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
  }
  for (const [k, v] of Object.entries(extra)) headers.set(k, v);
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}

// ---------------------------------------------------------------------------
// Worker
// ---------------------------------------------------------------------------
export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const path = url.pathname;

    // Preflight — Go: 204, atau 403 bila origin tidak diizinkan.
    if (request.method === "OPTIONS") {
      const origin = request.headers.get("Origin") ?? "";
      if (origin !== "" && !allowedOrigins(env).includes(origin)) {
        return P.jsonError(403, "origin_not_allowed", "origin not allowed");
      }
      return withCors(new Response(null, { status: 204 }), request, env);
    }

    // Root & health — dipakai client untuk cek server online/offline
    // (ListenTogether.probeHealthWithLatency memanggil GET /healthz dan
    // mencari "\"ok\":true" di body).
    if (path === "/" && request.method === "GET") {
      return withCors(
        P.jsonResponse(200, {
          service: "auva-listen-together",
          backend: "cloudflare-workers",
          serverMs: P.nowMs(),
        }),
        request,
        env,
      );
    }
    if (path === "/healthz" && request.method === "GET") {
      return withCors(
        P.jsonResponse(200, { ok: true, serverMs: P.nowMs() }),
        request,
        env,
      );
    }
    if (path === "/api/time" && request.method === "GET") {
      return withCors(
        P.jsonResponse(200, { serverMs: P.nowMs() }),
        request,
        env,
      );
    }

    // Buat party.
    if (path === "/api/parties" && request.method === "POST") {
      return withCors(await handleCreateParty(request, env), request, env);
    }

    // Semua rute party (REST + WebSocket + invite) diteruskan ke PartyDO
    // yang dialamatkan oleh kode party yang sudah dinormalisasi.
    const partyRoute = path.match(
      /^\/(api\/parties|ws\/parties|invite)\/([A-Za-z0-9-]+)(\/.*)?$/,
    );
    if (partyRoute) {
      const code = P.normaliseCode(partyRoute[2]);
      const stub = env.PARTY_DO.get(env.PARTY_DO.idFromName(code));
      const res = await stub.fetch(request);
      if (res.status === 101) {
        // Respons upgrade WebSocket TIDAK BOLEH dibungkus ulang dengan
        // `new Response(res.body, ...)` — socket-nya hidup di properti
        // `webSocket` respons itu, dan membungkus ulang akan menghilangkannya.
        // CORS tidak berlaku untuk handshake WebSocket; teruskan apa adanya.
        return res;
      }
      return withCors(res, request, env);
    }

    // Presence & statistik live — satu PresenceDO global.
    if (path === "/api/presence" && request.method === "POST") {
      if (!allow(presenceWindows, clientIP(request), P.PRESENCE_PINGS_PER_MINUTE)) {
        return withCors(
          P.jsonError(
            429,
            "rate_limited",
            "Too many presence pings from this address.",
          ),
          request,
          env,
        );
      }
      const res = await presenceStub(env).fetch(request);
      return withCors(res, request, env);
    }
    if (path === "/api/stats/live" && request.method === "GET") {
      const res = await presenceStub(env).fetch(request);
      // Go: publik untuk siapa pun (badge README), cache 15 detik.
      return withCors(res, request, env, {
        "Access-Control-Allow-Origin": "*",
        "Cache-Control": "public, max-age=15",
      });
    }
    if (path === "/api/stats/live/badge.svg" && request.method === "GET") {
      const res = await presenceStub(env).fetch(request);
      return withCors(res, request, env, {
        "Access-Control-Allow-Origin": "*",
      });
    }

    return withCors(P.jsonError(404, "not_found", "Not found."), request, env);
  },
};

/**
 * POST /api/parties — port handleCreateParty (main.go).
 *
 * Alokasi kode dilakukan di sini (bukan di DO) supaya bentrok kode bisa
 * dicoba ulang: Worker membangkitkan kode, meminta DO itu membuat party;
 * kalau DO menjawab 409 code_taken, Worker mencoba kode lain — maksimal 12x,
 * sama seperti Go.
 */
async function handleCreateParty(request: Request, env: Env): Promise<Response> {
  const limit =
    Number(env.CREATE_RATE_PER_MINUTE ?? "") || P.CREATE_RATE_PER_MINUTE;
  if (!allow(createWindows, clientIP(request), limit)) {
    return P.jsonError(
      429,
      "create_rate_limited",
      "You can create up to two parties per minute. Please try again shortly.",
    );
  }

  const read = await P.readJsonBody(request);
  if (!read.ok) return read.response;
  const v = P.validateJoinRequest(read.value);
  if (!v.ok) return P.jsonError(422, "validation_error", v.message);
  const join = v.value;

  for (let i = 0; i < P.CREATE_CODE_ATTEMPTS; i++) {
    const code = P.newCode();
    const stub = env.PARTY_DO.get(env.PARTY_DO.idFromName(code));
    const res = await stub.fetch(
      new Request("https://party-do/__internal__/create", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          code,
          join: { ...join, maxMembers: join.maxMembers ?? P.DEFAULT_MAX_MEMBERS },
        }),
      }),
    );
    if (res.status === 409) continue; // Kode bentrok — coba kode baru.
    return res; // 201 sukses, atau error lain diteruskan apa adanya.
  }
  return P.jsonError(503, "code_exhausted", "Could not allocate a party code.");
}
