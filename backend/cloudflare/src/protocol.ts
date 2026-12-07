/**
 * Protokol wire Dengar Bersama / Listen Together — cerminan 1:1 dari backend Go.
 *
 * Sumber kebenaran:
 * - backend/protocol/protocol.go  (nama frame, nama action, validasi JoinRequest)
 * - backend/party/party.go        (Track, PlaybackState, Member, Party)
 * - backend/config/config.go      (nilai default semua batas)
 * - backend/main.go                (bentuk frame, kode error, endpoint REST)
 * - shared/.../PartyModels.kt      (bentuk JSON yang dibaca client Android)
 * - app/.../ListenTogether.kt      (apa yang dikirim/dibaca client)
 *
 * Aturan main: JANGAN ubah nama field, nama type frame, atau nama action di
 * sini. Client Android membaca JSON ini apa adanya (kotlinx.serialization,
 * ignoreUnknownKeys = true) — field yang hilang dibaca sebagai default, field
 * yang berubah nama dibaca sebagai tidak ada.
 */

// ---------------------------------------------------------------------------
// Frame: server -> client
// ---------------------------------------------------------------------------
export const FRAME_WELCOME = "welcome";
export const FRAME_STATE = "state";
export const FRAME_QUEUE = "queue";
export const FRAME_MEMBERS = "members";
export const FRAME_PONG = "pong";
export const FRAME_ERROR = "error";
export const FRAME_BYE = "bye";
export const FRAME_ACTIVITY = "activity";

// ---------------------------------------------------------------------------
// Frame: client -> server
// ---------------------------------------------------------------------------
export const FRAME_PING = "ping";
export const FRAME_CONTROL = "control";
export const FRAME_SYNC = "sync";
export const FRAME_SYNC_QUEUE = "syncQueue";
export const FRAME_REPORT = "report";

// ---------------------------------------------------------------------------
// Control actions (client -> server, di dalam frame "control")
// ---------------------------------------------------------------------------
export const ACTION_PLAY = "play";
export const ACTION_PAUSE = "pause";
export const ACTION_SEEK = "seek";
export const ACTION_SET_TRACK = "setTrack";
export const ACTION_SET_QUEUE = "setQueue";
export const ACTION_QUEUE_ADD = "queueAdd";
export const ACTION_QUEUE_REMOVE = "queueRemove";
export const ACTION_QUEUE_CLEAR = "queueClear";
export const ACTION_QUEUE_MOVE = "queueMove";
export const ACTION_NEXT = "next";
export const ACTION_PREVIOUS = "previous";
export const ACTION_KICK = "kick";
export const ACTION_SET_MAX_MEMBERS = "setMaxMembers";
export const ACTION_SET_AUTOPLAY = "setAutoplay";
export const ACTION_SET_HOST_ONLY_CONTROL = "setHostOnlyControl";

/**
 * Action yang dibatasi host saat hostOnlyControl menyala (protocol.go:
 * ControlActions). kick, setMaxMembers, dan setHostOnlyControl memang sudah
 * host-only tanpa syarat, jadi tidak ada di sini.
 */
export const CONTROL_ACTIONS: ReadonlySet<string> = new Set([
  ACTION_PLAY,
  ACTION_PAUSE,
  ACTION_SEEK,
  ACTION_SET_TRACK,
  ACTION_SET_QUEUE,
  ACTION_QUEUE_ADD,
  ACTION_QUEUE_REMOVE,
  ACTION_QUEUE_CLEAR,
  ACTION_QUEUE_MOVE,
  ACTION_NEXT,
  ACTION_PREVIOUS,
  ACTION_SET_AUTOPLAY,
]);

// ---------------------------------------------------------------------------
// Nilai default — sama persis dengan backend/config/config.go dan render.yaml
// ---------------------------------------------------------------------------
export const DEFAULT_MAX_MEMBERS = 5;
export const MIN_MAX_MEMBERS = 2;
export const MAX_MAX_MEMBERS = 10;
/** Lead (ms) yang dijadwalkan ke depan saat play/seek/setTrack (JAM_PLAY_LEAD_MS). */
export const PLAY_LEAD_MS = 350;
/** Anggota yang putus masih dipegang selama ini sebelum slotnya dibebaskan. */
export const DISCONNECT_GRACE_MS = 45_000;
/** Party tanpa satu pun anggota terhubung dihapus setelah ini. */
export const EMPTY_PARTY_TTL_MS = 120_000;
/** Umur maksimum party, apa pun yang terjadi. */
export const PARTY_MAX_AGE_MS = 12 * 60 * 60 * 1000;
/** Party tanpa aktivitas (kontrol/putar) selama ini ditutup untuk menghemat resource. */
export const PARTY_IDLE_TTL_MS = 5 * 60 * 60 * 1000;
/** Token bucket: control per anggota per detik. */
export const CONTROL_RATE_PER_SECOND = 25;
/** Token bucket: semua frame per anggota per detik. */
export const FRAME_RATE_PER_SECOND = 30;
/** Lagu mendatang maksimum (di luar lagu yang sedang diputar). */
export const MAX_UPCOMING_QUEUE = 25;
/** Panjang antrean total maksimum (1 lagu aktif + mendatang). */
export const MAX_QUEUE_LENGTH = 1 + MAX_UPCOMING_QUEUE;
/** Pembuatan party per IP per menit. */
export const CREATE_RATE_PER_MINUTE = 2;
/** Batas body request REST (byte). */
export const REQUEST_MAX_BYTES = 16 * 1024;
/** Batas satu frame WebSocket (byte). */
export const WEBSOCKET_MAX_BYTES = 16 * 1024;
/** Interval heartbeat state dari server (JAM_STATE_HEARTBEAT_MS). */
export const HEARTBEAT_MS_DEFAULT = 5000;
/** Percobaan alokasi kode sebelum menyerah (party.go: CreateWithLimits). */
export const CREATE_CODE_ATTEMPTS = 12;
/** Interval heartbeat presence "aplikasi terbuka" (detik). */
export const PRESENCE_INTERVAL_SEC = 300;
/** Grace presence setelah interval (detik). */
export const PRESENCE_GRACE_SEC = 90;
/** Entri presence maksimum (cap memori, presence.go). */
export const PRESENCE_MAX_ENTRIES = 200000;
/** Ping presence per IP per menit. */
export const PRESENCE_PINGS_PER_MINUTE = 20;

// ---------------------------------------------------------------------------
// Kode party — 6 karakter, alfabet tanpa I/L/O (backend/codes/codes.go)
// ---------------------------------------------------------------------------
export const CODE_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTUVWXYZ";
export const CODE_LENGTH = 6;

export function newCode(): string {
  const bytes = new Uint8Array(CODE_LENGTH);
  crypto.getRandomValues(bytes);
  let out = "";
  for (const b of bytes) out += CODE_ALPHABET[b % CODE_ALPHABET.length];
  return out;
}

/** Normalisasi input user: huruf besar, buang non-alphanumerik, I/L -> 1, O -> 0. */
export function normaliseCode(code: string): string {
  let out = "";
  for (const ch of code.trim().toUpperCase()) {
    if (ch >= "0" && ch <= "9") out += ch;
    else if (ch >= "A" && ch <= "Z") {
      if (ch === "I" || ch === "L") out += "1";
      else if (ch === "O") out += "0";
      else out += ch;
    }
  }
  return out;
}

export function isValidCode(code: string): boolean {
  if (code.length !== CODE_LENGTH) return false;
  for (const ch of code) if (!CODE_ALPHABET.includes(ch)) return false;
  return true;
}

/** Hex acak: memberId = 8 byte (16 hex), token = 24 byte (48 hex). */
export function randomHex(bytes: number): string {
  const buf = new Uint8Array(bytes);
  crypto.getRandomValues(buf);
  return [...buf].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/**
 * Perbandingan string waktu-konstan (pengganti subtle.ConstantTimeCompare di
 * Go). Panjang berbeda -> false, tanpa bocor lewat timing.
 */
export function timingSafeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

/**
 * Jam server dalam ms sejak epoch.
 *
 * PERBEDAAN dari Go: clock.NowMs di Go monotonik sejak start proses (kebal
 * langkah mundur NTP). Workers tidak menyediakan jam monotonik; Date.now()
 * adalah jam dinding. Untuk sinkronisasi playhead ini cukup — anchor dihitung
 * dari selisih serverMs antar frame, dan langkah jam kecil tidak merusak
 * posisi — tapi dicatat di sini supaya tidak dianggap setara.
 */
export function nowMs(): number {
  return Date.now();
}

// ---------------------------------------------------------------------------
// Track — port TrackFromWire (party.go): potong field yang kelewat panjang,
// buang track tanpa videoId.
// ---------------------------------------------------------------------------
export interface Track {
  videoId: string;
  title: string;
  artist: string;
  thumbnailUrl: string | null;
  durationMs: number | null;
  fromAutoplay: boolean;
}

export function trackFromWire(raw: unknown): Track | null {
  if (raw == null || typeof raw !== "object") return null;
  const m = raw as Record<string, unknown>;
  let videoId = typeof m.videoId === "string" ? m.videoId : "";
  if (!videoId) return null;
  if (videoId.length > 128) videoId = videoId.slice(0, 128);

  let title = typeof m.title === "string" ? m.title : "";
  if (title.length > 300) title = title.slice(0, 300);
  let artist = typeof m.artist === "string" ? m.artist : "";
  if (artist.length > 300) artist = artist.slice(0, 300);

  let thumbnailUrl: string | null = null;
  if (typeof m.thumbnailUrl === "string" && m.thumbnailUrl !== "") {
    thumbnailUrl =
      m.thumbnailUrl.length > 1000 ? m.thumbnailUrl.slice(0, 1000) : m.thumbnailUrl;
  }

  let durationMs: number | null = null;
  if (typeof m.durationMs === "number" && m.durationMs > 0) {
    durationMs = Math.trunc(m.durationMs);
  }

  return {
    videoId,
    title,
    artist,
    thumbnailUrl,
    durationMs,
    fromAutoplay: m.fromAutoplay === true,
  };
}

// ---------------------------------------------------------------------------
// JoinRequest — port JoinRequest.Validate (protocol.go)
// ---------------------------------------------------------------------------
export interface JoinRequest {
  userId: string;
  deviceId: string;
  displayName: string;
  avatarUrl: string | null;
  maxMembers: number | null;
  autoplayEnabled: boolean | null;
  /** Optional room name shown in the party header. */
  name: string | null;
}

export type ValidatedJoin =
  | { ok: true; value: JoinRequest }
  | { ok: false; message: string };

export function validateJoinRequest(body: unknown): ValidatedJoin {
  if (body == null || typeof body !== "object") {
    return { ok: false, message: "Request body must be a JSON object." };
  }
  const m = body as Record<string, unknown>;

  const userId = typeof m.userId === "string" ? m.userId.trim() : "";
  if (!userId || userId.length > 128) {
    return { ok: false, message: "userId must be between 1 and 128 characters" };
  }
  const deviceId = typeof m.deviceId === "string" ? m.deviceId.trim() : "";
  if (!deviceId || deviceId.length > 128) {
    return { ok: false, message: "deviceId must be between 1 and 128 characters" };
  }
  const displayName = typeof m.displayName === "string" ? m.displayName.trim() : "";
  if (!displayName || displayName.length > 80) {
    return { ok: false, message: "displayName must be between 1 and 80 characters" };
  }

  let avatarUrl: string | null = null;
  if (m.avatarUrl != null) {
    if (typeof m.avatarUrl !== "string") {
      return { ok: false, message: "avatarUrl must be an http(s) URL" };
    }
    const t = m.avatarUrl.trim();
    if (t !== "") {
      if (t.length > 1000) {
        return { ok: false, message: "avatarUrl must not exceed 1000 characters" };
      }
      if (!t.startsWith("http://") && !t.startsWith("https://")) {
        return { ok: false, message: "avatarUrl must be an http(s) URL" };
      }
      avatarUrl = t;
    }
  }

  let maxMembers: number | null = null;
  if (m.maxMembers != null) {
    if (
      typeof m.maxMembers !== "number" ||
      !Number.isInteger(m.maxMembers) ||
      m.maxMembers < MIN_MAX_MEMBERS ||
      m.maxMembers > MAX_MAX_MEMBERS
    ) {
      return { ok: false, message: "maxMembers must be between 2 and 10" };
    }
    maxMembers = m.maxMembers;
  }

  const autoplayEnabled =
    typeof m.autoplayEnabled === "boolean" ? m.autoplayEnabled : null;

  let name: string | null = null;
  if (m.name != null) {
    if (typeof m.name !== "string") {
      return { ok: false, message: "name must be a string" };
    }
    const t = m.name.trim();
    if (t.length > 40) {
      return { ok: false, message: "name must not exceed 40 characters" };
    }
    name = t === "" ? null : t;
  }

  return {
    ok: true,
    value: { userId, deviceId, displayName, avatarUrl, maxMembers, autoplayEnabled, name },
  };
}

// ---------------------------------------------------------------------------
// Error & HTTP helpers — bentuk {error, message} sama seperti jsonError di Go
// ---------------------------------------------------------------------------
export class PartyError extends Error {
  constructor(
    public status: number,
    public code: string,
    message: string,
  ) {
    super(message);
  }
}

export function jsonResponse(status: number, data: unknown): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

export function jsonError(status: number, code: string, message: string): Response {
  return jsonResponse(status, { error: code, message });
}

export type ReadJsonResult =
  | { ok: true; value: unknown }
  | { ok: false; response: Response };

/**
 * Baca satu objek JSON dari body, dengan batas 16 KB seperti Go
 * (decodeJSONBody: MaxBytesReader + tolak body dengan data tambahan).
 */
export async function readJsonBody(request: Request): Promise<ReadJsonResult> {
  let text: string;
  try {
    text = await request.text();
  } catch {
    return {
      ok: false,
      response: jsonError(422, "invalid_json", "Malformed JSON body."),
    };
  }
  if (text.length > REQUEST_MAX_BYTES) {
    return {
      ok: false,
      response: jsonError(413, "request_too_large", "Request body is too large."),
    };
  }
  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    return {
      ok: false,
      response: jsonError(422, "invalid_json", "Malformed JSON body."),
    };
  }
  return { ok: true, value };
}

// ---------------------------------------------------------------------------
// Token: header Authorization (aplikasi Android) atau subprotocol (browser)
// ---------------------------------------------------------------------------
export const SOCKET_PROTOCOL = "bitchord.v1";
export const SOCKET_TOKEN_PREFIX = "bitchord.token.";

export function parseBearerToken(request: Request): string {
  const auth = request.headers.get("Authorization") ?? "";
  const parts = auth.split(" ");
  if (parts.length === 2 && parts[0].toLowerCase() === "bearer") {
    return parts[1].trim();
  }
  return "";
}

/**
 * Token socket dari header Authorization, atau dari subprotocol yang
 * ditawarkan browser: "bitchord.v1, bitchord.token.<hex>".
 * Token sengaja TIDAK pernah diterima lewat URL (masuk access log).
 */
export function parseSocketToken(request: Request): string {
  const bearer = parseBearerToken(request);
  if (bearer) return bearer;
  const offered = request.headers.get("Sec-WebSocket-Protocol") ?? "";
  for (const proto of offered.split(",")) {
    const p = proto.trim();
    if (p.startsWith(SOCKET_TOKEN_PREFIX)) return p.slice(SOCKET_TOKEN_PREFIX.length);
  }
  return "";
}

/** Apakah client menawarkan subprotocol bitchord.v1 (untuk jawaban 101). */
export function offersSocketProtocol(request: Request): boolean {
  const offered = request.headers.get("Sec-WebSocket-Protocol") ?? "";
  return offered
    .split(",")
    .map((s) => s.trim())
    .includes(SOCKET_PROTOCOL);
}
