/**
 * PartyDO — 1 Durable Object = 1 party.
 *
 * Inilah yang menyelesaikan masalah server upstream (Render Free): state
 * party hidup di Durable Object storage (SQLite, persisten), BUKAN di memori
 * proses. Server tidak "tidur" setelah 15 menit idle — DO bangun kembali
 * (hibernasi) saat ada request/frame/alarm, dengan state utuh. Party yang
 * ditinggal semua anggotanya tetap dihapus setelah 120 detik kosong, dan
 * maksimal 12 jam — sama seperti Go.
 *
 * Routing: Worker (index.ts) meneruskan request REST/WebSocket ke DO ini
 * berdasarkan kode party (idFromName(kode)). DO ini TIDAK bisa diakses
 * langsung dari internet — hanya lewat Worker.
 *
 * WebSocket hibernation: socket diterima dengan state.acceptWebSocket() dan
 * memberId disimpan sebagai attachment (serializeAttachment), supaya setelah
 * DO bangun dari hibernasi pun socket masih bisa dipetakan ke anggotanya.
 * Pesan masuk membangunkan DO lewat webSocketMessage(); penutupan lewat
 * webSocketClose().
 *
 * Alarm: setiap HEARTBEAT_MS (default 5 dtk, sama seperti Go) DO mengirim
 * frame "state" ke semua socket yang terhubung, menyapu anggota yang putus
 * melewati grace 45 dtk, dan menghapus party yang kedaluwarsa. Alarm
 * dijadwalkan ulang selama party masih ada.
 */
import * as P from "./protocol";
import { Party } from "./party";
import type { Member } from "./party";
import { renderInvitePage } from "./invite";
import type { Env } from "./env";

const STORAGE_KEY = "party";

interface SocketAttachment {
  memberId: string;
}

export class PartyDO {
  private state: DurableObjectState;
  private env: Env;

  /** Cache di memori; null = belum dimuat dari storage (mis. setelah hibernasi). */
  private party: Party | null = null;
  private partyLoaded = false;
  private alarmScheduled = false;

  constructor(state: DurableObjectState, env: Env) {
    this.state = state;
    this.env = env;
  }

  // ------------------------------------------------------------ konfigurasi --

  private heartbeatMs(): number {
    const v = Number(this.env.HEARTBEAT_MS ?? "");
    return Number.isFinite(v) && v >= 1000 ? v : P.HEARTBEAT_MS_DEFAULT;
  }

  private allowedOrigins(): string[] {
    return (this.env.ALLOWED_ORIGINS ?? "")
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean);
  }

  /** Origin publik Worker — dipakai untuk deep link di halaman invite. */
  private publicOrigin(request: Request): string {
    const url = new URL(request.url);
    return `${url.protocol}//${url.host}`;
  }

  // ------------------------------------------------------------------ state --

  private async load(): Promise<Party | null> {
    if (this.partyLoaded) return this.party;
    const raw = await this.state.storage.get<unknown>(STORAGE_KEY);
    try {
      this.party = raw != null ? Party.fromJSON(raw) : null;
    } catch {
      // Data storage rusak: jangan biarkan satu party merusak DO selamanya.
      this.party = null;
      await this.state.storage.delete(STORAGE_KEY);
    }
    this.partyLoaded = true;
    return this.party;
  }

  private async save(): Promise<void> {
    if (this.party) await this.state.storage.put(STORAGE_KEY, this.party.toJSON());
  }

  private async ensureAlarm(): Promise<void> {
    if (this.alarmScheduled) return;
    const existing = await this.state.storage.getAlarm();
    if (existing == null) {
      await this.state.storage.setAlarm(Date.now() + this.heartbeatMs());
    }
    this.alarmScheduled = true;
  }

  // ------------------------------------------------------------------ fetch --

  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    const path = url.pathname;

    // Internal — hanya dipanggil Worker saat POST /api/parties (buat party
    // baru dengan kode yang sudah dialokasi Worker). Tidak terekspos ke publik.
    if (path === "/__internal__/create" && request.method === "POST") {
      return this.handleInternalCreate(request);
    }

    const partyRoute = path.match(
      /^\/api\/parties\/([A-Za-z0-9-]+)(\/(join|leave|preview))?$/,
    );
    if (partyRoute) {
      const code = P.normaliseCode(partyRoute[1]);
      const sub = partyRoute[3] ?? "";
      if (sub === "join" && request.method === "POST") {
        return this.handleJoin(request, code);
      }
      if (sub === "leave" && request.method === "POST") {
        return this.handleLeave(request, code);
      }
      if (sub === "preview" && request.method === "GET") {
        return this.handlePreview(request, code);
      }
      if (sub === "" && request.method === "GET") {
        return this.handleGet(request, code);
      }
      return P.jsonError(404, "not_found", "Not found.");
    }

    const wsRoute = path.match(/^\/ws\/parties\/([A-Za-z0-9-]+)$/);
    if (wsRoute && request.method === "GET") {
      return this.handleWebSocket(request, P.normaliseCode(wsRoute[1]));
    }

    const inviteRoute = path.match(/^\/invite\/([A-Za-z0-9-]+)$/);
    if (inviteRoute && request.method === "GET") {
      return this.handleInvite(request, P.normaliseCode(inviteRoute[1]));
    }

    return P.jsonError(404, "not_found", "Not found.");
  }

  /** Ambil party milik DO ini; 404 kalau kode di path bukan party di sini. */
  private async loadOwned(code: string): Promise<Party | null> {
    const party = await this.load();
    if (!party || party.data.code !== code) return null;
    return party;
  }

  private partyErrorResponse(e: unknown): Response {
    if (e instanceof P.PartyError) {
      return P.jsonError(e.status, e.code, e.message);
    }
    return P.jsonError(500, "server_error", "Failed to process request.");
  }

  // ------------------------------------------------------- internal: create --

  private async handleInternalCreate(request: Request): Promise<Response> {
    const read = await P.readJsonBody(request);
    if (!read.ok) return read.response;
    const body =
      read.value != null && typeof read.value === "object"
        ? (read.value as Record<string, unknown>)
        : {};

    const code = P.normaliseCode(
      typeof body.code === "string" ? body.code : "",
    );
    if (!P.isValidCode(code)) {
      return P.jsonError(422, "invalid_code", "Party code must be 6 characters.");
    }

    // Kode bentrok: DO ini sudah memegang party lain dengan kode yang sama
    // (hampir mustahil; Worker mencoba kode baru).
    const existing = await this.load();
    if (existing) {
      return P.jsonError(409, "code_taken", "Party code already in use.");
    }

    const v = P.validateJoinRequest(body.join);
    if (!v.ok) return P.jsonError(422, "validation_error", v.message);
    const join = v.value;

    const party = Party.create(code, join.maxMembers ?? P.DEFAULT_MAX_MEMBERS, join.name ?? "");
    // Harus ada di respons pembuatan — menunggu socket pertama bisa
    // menghilangkan setting ini sebelum socket itu terbentuk (komentar Go).
    if (join.autoplayEnabled != null) {
      party.data.playback.autoplayEnabled = join.autoplayEnabled;
    }

    let member: Member;
    try {
      member = party.join(
        join.userId,
        join.deviceId,
        join.displayName,
        join.avatarUrl,
        "",
      );
    } catch (e) {
      return this.partyErrorResponse(e);
    }

    this.party = party;
    this.partyLoaded = true;
    await this.save();
    await this.ensureAlarm();

    const now = P.nowMs();
    return P.jsonResponse(201, {
      code: party.data.code,
      token: member.token,
      you: party.memberToWire(member),
      party: party.toWire(now),
    });
  }

  // ------------------------------------------------------------ REST: party --

  private async handleJoin(request: Request, code: string): Promise<Response> {
    const party = await this.loadOwned(code);
    if (!party) {
      return P.jsonError(404, "no_such_party", "No party with that code.");
    }
    const read = await P.readJsonBody(request);
    if (!read.ok) return read.response;
    const v = P.validateJoinRequest(read.value);
    if (!v.ok) return P.jsonError(422, "validation_error", v.message);
    const join = v.value;

    // Kredensial rejoin lewat header Authorization, bukan body: token ini
    // adalah milik membership tersebut, dan device id saja tidak lagi cukup
    // untuk merebutnya (komentar Go).
    const rejoinToken = P.parseBearerToken(request);
    let member: Member;
    try {
      member = party.join(
        join.userId,
        join.deviceId,
        join.displayName,
        join.avatarUrl,
        rejoinToken,
      );
    } catch (e) {
      return this.partyErrorResponse(e);
    }
    await this.save();
    await this.ensureAlarm();

    const now = P.nowMs();
    return P.jsonResponse(200, {
      code: party.data.code,
      token: member.token,
      you: party.memberToWire(member),
      party: party.toWire(now),
    });
  }

  private async handleGet(request: Request, code: string): Promise<Response> {
    const token = P.parseBearerToken(request);
    if (token === "") {
      return P.jsonError(401, "unauthorized", "Missing bearer token.");
    }
    const party = await this.loadOwned(code);
    if (!party) {
      return P.jsonError(404, "no_such_party", "No party with that code.");
    }
    try {
      party.authenticate(token);
    } catch (e) {
      return this.partyErrorResponse(e);
    }
    return P.jsonResponse(200, party.toWire(P.nowMs()));
  }

  private async handlePreview(request: Request, code: string): Promise<Response> {
    const party = await this.loadOwned(code);
    if (!party) {
      return P.jsonError(404, "no_such_party", "No party with that code.");
    }
    // Sengaja tanpa autentikasi: intinya membiarkan pemegang kode melihat
    // siapa yang akan diikutinya sebelum menghabiskan slot. Yang dibuka —
    // nama, avatar, seberapa penuh — persis yang akan dibuka oleh join sedetik
    // kemudian. Yang TIDAK dibuka: lagu, antrean, member/user id.
    return P.jsonResponse(200, party.previewToWire());
  }

  private async handleLeave(request: Request, code: string): Promise<Response> {
    const token = P.parseBearerToken(request);
    if (token === "") {
      return P.jsonError(401, "unauthorized", "Missing bearer token.");
    }
    const party = await this.loadOwned(code);
    if (!party) {
      return P.jsonError(404, "no_such_party", "No party with that code.");
    }
    let member: Member;
    try {
      member = party.authenticate(token);
    } catch (e) {
      return this.partyErrorResponse(e);
    }
    const memberId = member.memberId;
    party.remove(memberId);
    await this.save();

    // Beri tahu socket anggota yang pergi, lalu siarkan daftar anggota baru.
    this.sendToMember(memberId, { type: P.FRAME_BYE, reason: "left" });
    this.closeMemberSocket(memberId);
    this.broadcast(party.membersFrame(), memberId);
    await this.ensureAlarm();

    return P.jsonResponse(200, { ok: true });
  }

  // ----------------------------------------------------------------- invite --

  private async handleInvite(request: Request, code: string): Promise<Response> {
    const origin = this.publicOrigin(request);
    const headers = { "Content-Type": "text/html; charset=utf-8" };

    if (!P.isValidCode(code)) {
      return new Response(
        renderInvitePage({
          code,
          isActive: false,
          memberCount: 0,
          currentSongTitle: "",
          currentSongArtist: "",
          origin,
        }),
        { status: 400, headers },
      );
    }

    const party = await this.loadOwned(code);
    if (!party) {
      return new Response(
        renderInvitePage({
          code,
          isActive: false,
          memberCount: 0,
          currentSongTitle: "",
          currentSongArtist: "",
          origin,
        }),
        { status: 404, headers },
      );
    }

    const track = party.data.playback.track;
    return new Response(
      renderInvitePage({
        code,
        isActive: true,
        memberCount: party.data.members.length,
        currentSongTitle: track?.title ?? "",
        currentSongArtist: track?.artist ?? "",
        origin,
      }),
      { status: 200, headers },
    );
  }

  // -------------------------------------------------------------- WebSocket --

  private async handleWebSocket(request: Request, code: string): Promise<Response> {
    if ((request.headers.get("Upgrade") ?? "").toLowerCase() !== "websocket") {
      return P.jsonError(
        400,
        "websocket_required",
        "This endpoint requires a WebSocket upgrade.",
      );
    }

    // Browser wajib dari origin yang diizinkan; aplikasi native tidak
    // mengirim Origin (sama seperti CheckOrigin di Go).
    const origin = request.headers.get("Origin") ?? "";
    if (origin !== "" && !this.allowedOrigins().includes(origin)) {
      return P.jsonError(403, "origin_not_allowed", "Origin not allowed.");
    }

    const token = P.parseSocketToken(request);
    if (token === "") {
      return P.jsonError(401, "unauthorized", "missing token");
    }

    const party = await this.loadOwned(code);
    if (!party) {
      return P.jsonError(404, "no_such_party", "no such party");
    }

    let member: Member;
    try {
      member = party.authenticate(token);
    } catch {
      return P.jsonError(401, "unauthorized", "bad token");
    }

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.state.acceptWebSocket(server, [member.memberId]);
    // Attachment bertahan melewati hibernasi — inilah yang memetakan socket
    // ke anggota saat webSocketMessage/Close dipanggil setelah DO bangun.
    server.serializeAttachment({ memberId: member.memberId } satisfies SocketAttachment);

    // Satu anggota, satu socket: socket lama (mis. reconnect sebelum socket
    // lama sempat mati) ditutup — sama seperti hub.Attach di Go.
    this.closeMemberSocketExcept(member.memberId, server);

    party.markConnected(member, true);
    await this.save();

    const now = P.nowMs();
    const welcome = {
      type: P.FRAME_WELCOME,
      you: party.memberToWire(member),
      party: party.toWire(now),
      serverMs: now,
    };
    server.send(JSON.stringify(welcome));
    this.broadcast(party.membersFrame(), "");
    await this.ensureAlarm();

    const headers = new Headers();
    if (P.offersSocketProtocol(request)) {
      // Jawab "bitchord.v1" saja; token TIDAK PERNAH digemakan balik.
      headers.set("Sec-WebSocket-Protocol", P.SOCKET_PROTOCOL);
    }
    return new Response(null, { status: 101, webSocket: client, headers });
  }

  /**
   * Satu frame masuk. Port handleSocketFrame (main.go):
   * ping -> pong, sync -> state, syncQueue -> queue, report -> cek drift,
   * control -> terapkan & siarkan. Frame yang tidak dikenal diabaikan diam-diam.
   *
   * PERBEDAAN dari Go: Go memutuskan socket saat satu frame gagal di-parse
   * (ReadJSON error -> keluar loop). Di sini perilaku itu dipertahankan —
   * frame bukan JSON menutup socket — karena client memang punya reconnect
   * loop dan akan kembali dengan socket baru.
   */
  async webSocketMessage(
    ws: WebSocket,
    message: string | ArrayBuffer,
  ): Promise<void> {
    const text =
      typeof message === "string" ? message : new TextDecoder().decode(message);

    if (text.length > P.WEBSOCKET_MAX_BYTES) {
      this.sendTo(ws, {
        type: P.FRAME_ERROR,
        error: "frame_too_large",
        message: "Frame is too large.",
      });
      ws.close(1009, "frame too large");
      return;
    }

    let frame: Record<string, unknown>;
    try {
      const parsed: unknown = JSON.parse(text);
      if (parsed == null || typeof parsed !== "object" || Array.isArray(parsed)) {
        throw new Error("frame must be an object");
      }
      frame = parsed as Record<string, unknown>;
    } catch {
      ws.close(1008, "invalid frame");
      return;
    }

    const party = await this.load();
    if (!party) {
      ws.close(1008, "no such party");
      return;
    }
    const member = this.memberOfSocket(party, ws);
    if (!member) {
      ws.close(1008, "unknown member");
      return;
    }

    const kind = typeof frame.type === "string" ? frame.type : "";
    if (kind === "") return;

    if (!party.spendFrameBudget(member)) {
      this.sendTo(ws, {
        type: P.FRAME_ERROR,
        error: "rate_limited",
        message: "Too many messages at once.",
      });
      await this.save();
      return;
    }
    member.lastSeenMs = P.nowMs();

    switch (kind) {
      case P.FRAME_PING:
        // clientMs digemakan apa adanya; client mengukur offset jam dari sini.
        this.sendTo(ws, {
          type: P.FRAME_PONG,
          clientMs: frame.clientMs ?? null,
          serverMs: P.nowMs(),
        });
        break;

      case P.FRAME_SYNC:
        this.sendTo(ws, party.stateFrame());
        break;

      case P.FRAME_SYNC_QUEUE:
        this.sendTo(ws, party.queueFrame());
        break;

      case P.FRAME_REPORT: {
        // Laporan posisi playhead client — hanya untuk memantau drift.
        // Tidak ada yang diputuskan dari sini: state server adalah kebenaran.
        if (
          typeof frame.positionMs === "number" &&
          party.data.playback.isPlaying
        ) {
          const drift =
            Math.trunc(frame.positionMs) - party.positionAt(P.nowMs());
          if (drift > 1500 || drift < -1500) {
            console.log(
              `party ${party.data.code}: ${member.displayName} drifted ${drift}ms`,
            );
          }
        }
        break;
      }

      case P.FRAME_CONTROL:
        await this.handleControl(party, member, ws, frame);
        break;

      default:
        // Frame tidak dikenal: abaikan diam-diam (sama seperti Go).
        break;
    }

    await this.save();
  }

  private async handleControl(
    party: Party,
    member: Member,
    ws: WebSocket,
    frame: Record<string, unknown>,
  ): Promise<void> {
    if (!party.spendControlBudget(member)) {
      this.sendTo(ws, {
        type: P.FRAME_ERROR,
        error: "rate_limited",
        message: "Too many controls at once.",
      });
      return;
    }

    const queueBefore = party.data.playback.queueSeq;
    const action = typeof frame.action === "string" ? frame.action : "";
    const result = party.applyControl(member, action, frame);

    if (result.ok) {
      // Kick: beri tahu target DULU (bye + tutup socket), baru siarkan ke
      // yang lain — urutan yang sama seperti Go (bye dikirim di applyControl).
      if (result.kickedMemberId) {
        this.sendToMember(result.kickedMemberId, {
          type: P.FRAME_BYE,
          reason: "kicked",
          message: "The host removed you from this party.",
        });
        this.closeMemberSocket(result.kickedMemberId);
      }
      // Antrean berubah -> siarkan queue DULU, baru state (client tidak
      // boleh memegang state yang menunjuk indeks antrean yang belum ia terima).
      if (party.data.playback.queueSeq !== queueBefore) {
        this.broadcast(party.queueFrame(), "");
      }
      // Control disiarkan JUGA ke pengirim: perangkat pengontrol me-re-anchor
      // dari frame yang sama seperti yang lain, bukan dari prediksi lokal.
      this.broadcast(party.stateFrame(), "");
      if (
        action === P.ACTION_KICK ||
        action === P.ACTION_SET_MAX_MEMBERS ||
        action === P.ACTION_SET_HOST_ONLY_CONTROL
      ) {
        this.broadcast(party.membersFrame(), "");
      }
      this.broadcast(party.activityFrame(member, action, frame), "");
      await this.ensureAlarm();
    } else {
      this.sendTo(ws, {
        type: P.FRAME_ERROR,
        error: result.code,
        message: result.message,
      });
    }
  }

  async webSocketClose(
    ws: WebSocket,
    _code: number,
    _reason: string,
    _wasClean: boolean,
  ): Promise<void> {
    await this.handleSocketGone(ws);
  }

  async webSocketError(ws: WebSocket, _error: unknown): Promise<void> {
    await this.handleSocketGone(ws);
  }

  /**
   * Socket pergi — anggota ditandai putus, tapi membershipnya bertahan
   * selama grace 45 dtk (reconnect tidak terlihat anggota lain).
   *
   * PERBAIKAN dari Go: kalau anggota ini masih punya socket lain yang
   * terhubung (reconnect yang mendahului penutupan socket lama), ia TIDAK
   * ditandai putus. Di Go, defer penutupan socket lama sempat menandai
   * anggota sebagai putus meski socket barunya sudah hidup.
   */
  private async handleSocketGone(ws: WebSocket): Promise<void> {
    const party = await this.load();
    if (!party) return;
    const member = this.memberOfSocket(party, ws);
    if (!member) return;
    if (this.hasOtherSocket(member.memberId, ws)) return;

    party.markConnected(member, false);
    await this.save();
    this.broadcast(party.membersFrame(), "");
    await this.ensureAlarm();
  }

  /**
   * Heartbeat + sapu — port heartbeatPass + store.Sweep (main.go).
   * Dijalankan tiap HEARTBEAT_MS selama party masih ada; berhenti sendiri
   * saat party dihapus (tidak dijadwalkan ulang).
   */
  async alarm(): Promise<void> {
    this.alarmScheduled = false;
    const party = await this.load();
    if (!party) return;
    const now = P.nowMs();

    // 1. Buang anggota yang putus melewati grace.
    const gone = party.expiredMembers(now);
    let membersChanged = false;
    for (const m of gone) {
      party.remove(m.memberId);
      membersChanged = true;
    }

    // A playing party is active even when nobody touches a control.
    if (party.data.playback.isPlaying) party.markActive();

    // 2. Party kedaluwarsa (kosong > 120 dtk, umur > 12 jam, atau idle 5 jam).
    if (party.isExpired(now)) {
      // PERBEDAAN dari Go: Go menutup socket tanpa kabar (client lalu
      // retry WS ke party yang sudah tidak ada). Di sini dikirim bye dulu
      // supaya client keluar bersih lewat jalur "bye" yang memang sudah
      // ditanganinya, bukan retry selamanya.
      this.broadcast(
        {
          type: P.FRAME_BYE,
          reason: "party_ended",
          message: "This party has ended.",
        },
        "",
      );
      for (const s of this.state.getWebSockets()) {
        try {
          s.close(1000, "party ended");
        } catch {
          // Socket sudah menutup; abaikan.
        }
      }
      await this.state.storage.delete(STORAGE_KEY);
      this.party = null;
      this.partyLoaded = true;
      return;
    }

    if (membersChanged) {
      this.broadcast(party.membersFrame(), "");
    }

    // 3. Heartbeat state ke semua socket yang masih terhubung.
    if (this.state.getWebSockets().length > 0) {
      this.broadcast(party.stateFrame(), "");
    }
    await this.save();

    // 4. Jadwalkan pass berikutnya selama party masih ada.
    await this.state.storage.setAlarm(Date.now() + this.heartbeatMs());
    this.alarmScheduled = true;
  }

  // ------------------------------------------------------------- pengiriman --

  private memberOfSocket(party: Party, ws: WebSocket): Member | undefined {
    let att: SocketAttachment | null = null;
    try {
      att = ws.deserializeAttachment() as SocketAttachment | null;
    } catch {
      att = null;
    }
    if (!att || typeof att.memberId !== "string") return undefined;
    return party.data.members.find((m) => m.memberId === att.memberId);
  }

  private hasOtherSocket(memberId: string, except: WebSocket): boolean {
    for (const s of this.state.getWebSockets()) {
      if (s === except) continue;
      try {
        const att = s.deserializeAttachment() as SocketAttachment | null;
        if (att?.memberId === memberId) return true;
      } catch {
        // Abaikan socket yang tidak bisa dibaca.
      }
    }
    return false;
  }

  private sendTo(ws: WebSocket, payload: unknown): void {
    try {
      ws.send(JSON.stringify(payload));
    } catch {
      // Socket sedang menutup; abaikan.
    }
  }

  private sendToMember(memberId: string, payload: unknown): void {
    const text = JSON.stringify(payload);
    for (const s of this.state.getWebSockets()) {
      try {
        const att = s.deserializeAttachment() as SocketAttachment | null;
        if (att?.memberId === memberId) s.send(text);
      } catch {
        // Abaikan socket yang tidak bisa dibaca/ditulis.
      }
    }
  }

  private closeMemberSocket(memberId: string): void {
    for (const s of this.state.getWebSockets()) {
      try {
        const att = s.deserializeAttachment() as SocketAttachment | null;
        if (att?.memberId === memberId) s.close(1000, "removed from party");
      } catch {
        // Abaikan.
      }
    }
  }

  private closeMemberSocketExcept(memberId: string, except: WebSocket): void {
    for (const s of this.state.getWebSockets()) {
      if (s === except) continue;
      try {
        const att = s.deserializeAttachment() as SocketAttachment | null;
        if (att?.memberId === memberId) s.close(1000, "replaced by a new connection");
      } catch {
        // Abaikan.
      }
    }
  }

  /**
   * Siarkan ke semua socket party. Sengaja SEKUENSIAL, bukan paralel:
   * satu client lambat tidak boleh menahan yang lain lewat antrean tulis —
   * di Workers tiap ws.send() itu non-blocking dan murah, jadi tidak perlu
   * fan-out goroutine seperti di Go.
   */
  private broadcast(payload: unknown, skipMemberId: string): void {
    const text = JSON.stringify(payload);
    for (const s of this.state.getWebSockets()) {
      try {
        if (skipMemberId !== "") {
          const att = s.deserializeAttachment() as SocketAttachment | null;
          if (att?.memberId === skipMemberId) continue;
        }
        s.send(text);
      } catch {
        // Socket sedang menutup; abaikan.
      }
    }
  }
}
