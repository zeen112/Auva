/**
 * PresenceDO — penghitung "berapa aplikasi sedang terbuka", port dari
 * backend/presence/presence.go.
 *
 * Satu instance global (idFromName("presence")) karena hitungannya mencakup
 * SEMUA install, bukan satu party. Setiap aplikasi mengirim heartbeat tiap
 * 5 menit; install dihitung terbuka selama satu interval + grace setelah
 * ping terakhirnya.
 *
 * Satu-satunya endpoint publik yang sengaja terbuka: GET /api/stats/live dan
 * badge SVG-nya (dipakai README/badge). POST /api/presence menolak browser
 * dari origin yang tidak dikenal, sama seperti Go.
 */
import * as P from "./protocol";
import type { Env } from "./env";

type Platform = "android" | "pc" | "browser";

interface PresenceEntry {
  lastMs: number;
  platform: Platform;
}

interface PresenceData {
  entries: Record<string, PresenceEntry>;
}

const STORAGE_KEY = "presence";
const PRESENCE_DO_NAME = "presence";
const UUID_RE =
  /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;

export function presenceStub(env: Env): DurableObjectStub {
  return env.PRESENCE_DO.get(env.PRESENCE_DO.idFromName(PRESENCE_DO_NAME));
}

export class PresenceDO {
  private state: DurableObjectState;
  private env: Env;

  constructor(state: DurableObjectState, env: Env) {
    this.state = state;
    this.env = env;
  }

  private windowMs(): number {
    return (P.PRESENCE_INTERVAL_SEC + P.PRESENCE_GRACE_SEC) * 1000;
  }

  private allowedOrigins(): string[] {
    return (this.env.ALLOWED_ORIGINS ?? "")
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean);
  }

  private async load(): Promise<PresenceData> {
    const raw = await this.state.storage.get<PresenceData>(STORAGE_KEY);
    return raw ?? { entries: {} };
  }

  private async save(data: PresenceData): Promise<void> {
    await this.state.storage.put(STORAGE_KEY, data);
  }

  private sweep(data: PresenceData, now: number): void {
    const cutoff = now - this.windowMs();
    for (const [id, e] of Object.entries(data.entries)) {
      if (e.lastMs < cutoff) delete data.entries[id];
    }
  }

  private counts(data: PresenceData, now: number): Record<string, unknown> {
    let android = 0;
    let pc = 0;
    let browser = 0;
    for (const e of Object.values(data.entries)) {
      if (e.platform === "android") android += 1;
      else if (e.platform === "pc") pc += 1;
      else if (e.platform === "browser") browser += 1;
    }
    return {
      online: android + pc + browser,
      android,
      pc,
      browser,
      updatedAt: now,
    };
  }

  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === "/api/presence" && request.method === "POST") {
      return this.handlePresence(request);
    }
    if (url.pathname === "/api/stats/live" && request.method === "GET") {
      const data = await this.load();
      const now = P.nowMs();
      this.sweep(data, now);
      await this.save(data);
      return P.jsonResponse(200, this.counts(data, now));
    }
    if (url.pathname === "/api/stats/live/badge.svg" && request.method === "GET") {
      const data = await this.load();
      const now = P.nowMs();
      this.sweep(data, now);
      await this.save(data);
      const c = this.counts(data, now);
      return new Response(renderBadge(String(c.online)), {
        status: 200,
        headers: {
          "Content-Type": "image/svg+xml;charset=utf-8",
          "Cache-Control": "no-cache, no-store, must-revalidate, max-age=0",
        },
      });
    }
    return P.jsonError(404, "not_found", "Not found.");
  }

  private async handlePresence(request: Request): Promise<Response> {
    const read = await P.readJsonBody(request);
    if (!read.ok) return read.response;
    const body =
      read.value != null && typeof read.value === "object"
        ? (read.value as Record<string, unknown>)
        : {};

    const id = body.id;
    if (typeof id !== "string" || !UUID_RE.test(id)) {
      return P.jsonError(422, "invalid_id", "id must be a UUID.");
    }
    const platform = body.platform;
    if (platform !== "android" && platform !== "pc" && platform !== "browser") {
      return P.jsonError(
        422,
        "invalid_platform",
        "platform must be android, pc or browser.",
      );
    }
    if (typeof body.open !== "boolean") {
      return P.jsonError(422, "invalid_open", "open must be true or false.");
    }

    // Aturan Go: browser WAJIB membawa Origin (dan harus diizinkan); aplikasi
    // native TIDAK membawa Origin. Ini mencegah halaman web acak mengirim
    // install palsu dari alamat pengunjungnya.
    const origin = request.headers.get("Origin") ?? "";
    const allowed = this.allowedOrigins();
    if (
      (platform === "browser") !== (origin !== "") ||
      (origin !== "" && !allowed.includes(origin))
    ) {
      return P.jsonError(
        403,
        "origin_not_allowed",
        "Presence is only accepted from the apps and the web player.",
      );
    }

    const data = await this.load();
    const now = P.nowMs();
    if (body.open === true) {
      const known = data.entries[id] != null;
      if (!known && Object.keys(data.entries).length >= P.PRESENCE_MAX_ENTRIES) {
        // Cap memori tercapai: ID baru diabaikan sampai yang lama kedaluwarsa.
      } else {
        data.entries[id] = { lastMs: now, platform: platform as Platform };
      }
    } else {
      delete data.entries[id];
    }
    this.sweep(data, now);
    await this.save(data);
    // Jadwalkan sapu berkala (15 dtk) selama masih ada entri, supaya storage
    // tidak menumpuk entri kedaluwarsa di antara pembacaan.
    if (Object.keys(data.entries).length > 0) {
      const existing = await this.state.storage.getAlarm();
      if (existing == null) {
        await this.state.storage.setAlarm(Date.now() + 15_000);
      }
    }
    return P.jsonResponse(200, { intervalSec: P.PRESENCE_INTERVAL_SEC });
  }

  /**
   * Sapu berkala. Dijadwalkan ulang selama masih ada entri; berhenti sendiri
   * saat tidak ada install yang tercatat.
   */
  async alarm(): Promise<void> {
    const data = await this.load();
    this.sweep(data, P.nowMs());
    await this.save(data);
    if (Object.keys(data.entries).length > 0) {
      await this.state.storage.setAlarm(Date.now() + 15_000);
    }
  }
}

/**
 * Badge "LISTENING NOW" — geometri disalin dari handleLiveBadge di Go
 * (label tetap 124.25px, digit Verdana bold 8.25px, padding 12px tiap sisi),
 * supaya badge README yang sudah ada tidak berubah tampilannya.
 */
export function renderBadge(value: string): string {
  const valueWidth = 8.25 * value.length + 24;
  const width = 124.25 + valueWidth;
  const num = (n: number): string => {
    const s = String(Math.round(n * 100) / 100);
    return s;
  };
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${num(width)}" height="28" role="img" aria-label="LISTENING NOW: ${value}"><title>LISTENING NOW: ${value}</title><g shape-rendering="crispEdges"><rect width="124.25" height="28" fill="#0d1117"/><rect x="124.25" width="${num(valueWidth)}" height="28" fill="#fb4f67"/></g><g fill="#fff" text-anchor="middle" font-family="Verdana,Geneva,DejaVu Sans,sans-serif" text-rendering="geometricPrecision" font-size="100"><text transform="scale(.1)" x="621.25" y="175" textLength="1002.5">LISTENING NOW</text><text transform="scale(.1)" x="${num((124.25 + valueWidth / 2) * 10)}" y="175" textLength="${num(82.5 * value.length)}" font-weight="bold">${value}</text></g></svg>`;
}
