/**
 * State satu party — logika murni tanpa API Cloudflare, port dari
 * backend/party/party.go.
 *
 * Kelas ini TIDAK tahu soal Durable Object, storage, atau WebSocket: ia hanya
 * memegang data (yang bisa di-JSON-kan apa adanya ke DO storage) dan aturan
 * mainnya. PartyDO di party-do.ts yang memanggilnya.
 *
 * Semua nama field wire dipertahankan sama seperti Go supaya snapshot JSON
 * yang dikirim ke client Android identik.
 */
import * as P from "./protocol";

export interface Member {
  memberId: string;
  userId: string;
  /** TIDAK pernah dikirim ke client (json:"-" di Go). */
  deviceId: string;
  displayName: string;
  avatarUrl: string | null;
  /** TIDAK pernah dikirim ke client (json:"-" di Go). */
  token: string;
  isHost: boolean;
  connected: boolean;
  joinedAtMs: number;
  lastSeenMs: number;
  /** Token bucket control (tidak dikirim ke client). */
  controlBudget: number;
  controlBudgetAtMs: number;
  /** Token bucket semua frame (tidak dikirim ke client). */
  frameBudget: number;
  frameBudgetAtMs: number;
}

export interface Playback {
  track: P.Track | null;
  /** TIDAK dikirim di dalam playback wire (json:"-"); jalurnya frame "queue". */
  queue: P.Track[];
  queueIndex: number;
  isPlaying: boolean;
  /** Posisi pada anchorMs — BUKAN posisi saat ini (lihat positionAt). */
  positionMs: number;
  anchorMs: number;
  seq: number;
  queueSeq: number;
  updatedBy: string | null;
  updatedAtMs: number;
  startedBy: string | null;
  startedByName: string | null;
  autoplayEnabled: boolean;
}

export interface PartyData {
  code: string;
  /** Optional custom room name; the code stays the identity. */
  name: string;
  members: Member[];
  playback: Playback;
  maxMembers: number;
  hostOnlyControl: boolean;
  createdAtMs: number;
  touchedAtMs: number;
  /** null = ada anggota terhubung; angka = sejak kapan kosong. */
  emptySinceMs: number | null;
}

export function newPlayback(now: number): Playback {
  return {
    track: null,
    queue: [],
    queueIndex: -1,
    isPlaying: false,
    positionMs: 0,
    anchorMs: now,
    seq: 0,
    queueSeq: 0,
    updatedBy: null,
    updatedAtMs: now,
    startedBy: null,
    startedByName: null,
    autoplayEnabled: false,
  };
}

export function newPartyData(code: string, maxMembers: number, name = ""): PartyData {
  if (maxMembers < P.MIN_MAX_MEMBERS || maxMembers > P.MAX_MAX_MEMBERS) {
    maxMembers = P.DEFAULT_MAX_MEMBERS;
  }
  const now = P.nowMs();
  return {
    code,
    name: name.trim().slice(0, 40),
    members: [],
    playback: newPlayback(now),
    maxMembers,
    hostOnlyControl: false,
    createdAtMs: now,
    touchedAtMs: now,
    emptySinceMs: now,
  };
}

/** Hasil applyControl: ok, atau kode error yang dikirim balik sebagai frame "error". */
export type ControlResult =
  | { ok: true; kickedMemberId?: string }
  | { ok: false; code: string; message: string };

function fail(code: string, message: string): ControlResult {
  return { ok: false, code, message };
}

export class Party {
  constructor(public data: PartyData) {}

  static create(code: string, maxMembers: number, name = ""): Party {
    return new Party(newPartyData(code, maxMembers, name));
  }

  static fromJSON(raw: unknown): Party {
    const d = raw as PartyData;
    // Pertahanan minimal kalau storage berisi data lama/rusak: field yang
    // hilang diisi default supaya party tidak meledak di tengah jalan.
    if (!d || typeof d.code !== "string" || !Array.isArray(d.members)) {
      throw new Error("stored party data is corrupt");
    }
    if (!d.playback || !Array.isArray(d.playback.queue)) {
      d.playback = newPlayback(P.nowMs());
    }
    if (typeof d.name !== "string") d.name = "";
    if (typeof d.touchedAtMs !== "number") d.touchedAtMs = P.nowMs();
    return new Party(d);
  }

  toJSON(): PartyData {
    return this.data;
  }

  // ------------------------------------------------------------ util dasar --

  private touch(): void {
    this.data.touchedAtMs = P.nowMs();
  }

  host(): Member | undefined {
    return this.data.members.find((m) => m.isHost);
  }

  /** Anggota terurut waktu join — dipakai untuk wire & pengalihan host. */
  private orderedMembers(): Member[] {
    return [...this.data.members].sort((a, b) => a.joinedAtMs - b.joinedAtMs);
  }

  private refreshEmptiness(): void {
    const anyConn = this.data.members.some((m) => m.connected);
    if (anyConn) {
      this.data.emptySinceMs = null;
    } else if (this.data.emptySinceMs == null) {
      this.data.emptySinceMs = P.nowMs();
    }
  }

  markConnected(member: Member, connected: boolean): void {
    member.connected = connected;
    member.lastSeenMs = P.nowMs();
    this.touch();
    this.refreshEmptiness();
  }

  // ------------------------------------------------------------------ join --

  /**
   * Port Party.Join. Rejoin perangkat yang sama WAJIB membawa token yang
   * diterbitkan saat membership dibuat; token TIDAK dirotasi saat rejoin
   * berhasil (supaya retry setelah respons hilang tidak mengunci perangkat).
   */
  join(
    userId: string,
    deviceId: string,
    displayName: string,
    avatarUrl: string | null,
    rejoinToken: string,
  ): Member {
    const now = P.nowMs();

    for (const m of this.data.members) {
      if (m.deviceId === deviceId) {
        if (!P.timingSafeEqual(m.token, rejoinToken)) {
          // Tidak ada yang dimutasi di jalur ini.
          throw new P.PartyError(
            401,
            "rejoin_denied",
            "This device is already in that party. Rejoin from the app it was joined from.",
          );
        }
        m.displayName = displayName;
        m.avatarUrl = avatarUrl;
        m.userId = userId;
        m.lastSeenMs = now;
        this.touch();
        return m;
      }
    }

    if (this.data.members.length >= this.data.maxMembers) {
      throw new P.PartyError(
        409,
        "party_full",
        `This party is full (${this.data.maxMembers} devices).`,
      );
    }

    const m: Member = {
      memberId: P.randomHex(8),
      userId,
      deviceId,
      displayName,
      avatarUrl,
      token: P.randomHex(24),
      isHost: this.data.members.length === 0,
      connected: false,
      joinedAtMs: now,
      lastSeenMs: now,
      controlBudget: P.CONTROL_RATE_PER_SECOND,
      controlBudgetAtMs: now,
      frameBudget: P.FRAME_RATE_PER_SECOND,
      frameBudgetAtMs: now,
    };
    this.data.members.push(m);
    this.touch();
    return m;
  }

  authenticate(token: string): Member {
    for (const m of this.data.members) {
      if (P.timingSafeEqual(m.token, token)) return m;
    }
    throw new P.PartyError(
      401,
      "bad_token",
      "This device is not a member of that party.",
    );
  }

  /**
   * Hapus anggota. Host yang pergi mengalihkan peran ke anggota yang paling
   * dulu join.
   *
   * PERBEDAAN dari Go: Go memilih "survivor" lewat iterasi map (acak). Di
   * sini yang paling dulu join yang jadi host — deterministik, dan client
   * hanya membaca flag isHost dari frame "members", jadi tidak ada dampak
   * protokol.
   */
  remove(memberId: string): Member | undefined {
    const idx = this.data.members.findIndex((m) => m.memberId === memberId);
    if (idx === -1) return undefined;
    const [m] = this.data.members.splice(idx, 1);
    if (m.isHost && this.data.members.length > 0) {
      this.orderedMembers()[0].isHost = true;
    }
    this.touch();
    this.refreshEmptiness();
    return m;
  }

  setMaxMembers(member: Member, maxMembers: number): void {
    if (!member.isHost) {
      throw new P.PartyError(
        403,
        "host_only",
        "Only the host can change the party size.",
      );
    }
    if (maxMembers < P.MIN_MAX_MEMBERS || maxMembers > P.MAX_MAX_MEMBERS) {
      throw new P.PartyError(
        422,
        "invalid_capacity",
        "Party size must be between 2 and 10.",
      );
    }
    if (maxMembers < this.data.members.length) {
      throw new P.PartyError(
        409,
        "party_too_small",
        "Party size cannot be smaller than the current member count.",
      );
    }
    this.data.maxMembers = maxMembers;
    this.touch();
  }

  setHostOnlyControl(member: Member, enabled: boolean): void {
    if (!member.isHost) {
      throw new P.PartyError(
        403,
        "host_only",
        "Only the host can change who controls the music.",
      );
    }
    if (this.data.hostOnlyControl === enabled) return;
    this.data.hostOnlyControl = enabled;
    this.touch();
  }

  /** Host selalu boleh; yang lain boleh sampai host membatasi. */
  mayControl(member: Member): boolean {
    return !this.data.hostOnlyControl || member.isHost;
  }

  // ---------------------------------------------------------- rate limiting --

  private spendBudget(
    member: Member,
    budgetKey: "controlBudget" | "frameBudget",
    atKey: "controlBudgetAtMs" | "frameBudgetAtMs",
    rate: number,
  ): boolean {
    const now = P.nowMs();
    let elapsedS = (now - member[atKey]) / 1000;
    if (elapsedS < 0) elapsedS = 0;
    member[budgetKey] = Math.min(rate, member[budgetKey] + elapsedS * rate);
    member[atKey] = now;
    if (member[budgetKey] < 1.0) return false;
    member[budgetKey] -= 1.0;
    return true;
  }

  spendControlBudget(member: Member): boolean {
    return this.spendBudget(
      member,
      "controlBudget",
      "controlBudgetAtMs",
      P.CONTROL_RATE_PER_SECOND,
    );
  }

  spendFrameBudget(member: Member): boolean {
    return this.spendBudget(
      member,
      "frameBudget",
      "frameBudgetAtMs",
      P.FRAME_RATE_PER_SECOND,
    );
  }

  // -------------------------------------------------------------- lifecycle --

  expiredMembers(now: number): Member[] {
    return this.data.members.filter(
      (m) => !m.connected && now - m.lastSeenMs > P.DISCONNECT_GRACE_MS,
    );
  }

  isExpired(now: number): boolean {
    if (now - this.data.createdAtMs > P.PARTY_MAX_AGE_MS) return true;
    // A paused, untouched room is what burns Durable Object hours for
    // nothing. Playing rooms refresh touchedAtMs from the heartbeat.
    if (!this.data.playback.isPlaying && now - this.data.touchedAtMs > P.PARTY_IDLE_TTL_MS) {
      return true;
    }
    if (this.data.emptySinceMs != null) {
      return now - this.data.emptySinceMs > P.EMPTY_PARTY_TTL_MS;
    }
    return false;
  }

  /** Keeps a playing party alive without counting as user activity. */
  markActive(): void {
    this.touch();
  }

  // --------------------------------------------------------------- playback --

  /** Posisi server saat ini: positionMs + waktu sejak anchorMs (dibatasi durasi). */
  positionAt(serverMs: number): number {
    const pb = this.data.playback;
    if (!pb.isPlaying) return pb.positionMs;
    let elapsed = serverMs - pb.anchorMs;
    if (elapsed < 0) elapsed = 0;
    let pos = pb.positionMs + elapsed;
    if (pb.track?.durationMs != null && pb.track.durationMs > 0) {
      if (pos > pb.track.durationMs) pos = pb.track.durationMs;
    }
    return pos;
  }

  private touchPlayback(memberId: string): void {
    const pb = this.data.playback;
    pb.seq += 1;
    pb.updatedBy = memberId;
    pb.updatedAtMs = P.nowMs();
  }

  private touchQueue(memberId: string): void {
    const pb = this.data.playback;
    pb.queueSeq += 1;
    pb.updatedBy = memberId;
    pb.updatedAtMs = P.nowMs();
  }

  private play(memberId: string, positionMs?: number): void {
    const pb = this.data.playback;
    const now = P.nowMs();
    let startAt = this.positionAt(now);
    if (positionMs != null) startAt = positionMs;
    if (startAt < 0) startAt = 0;
    pb.positionMs = startAt;
    pb.isPlaying = true;
    // Dijadwalkan PLAY_LEAD_MS ke depan supaya semua device mulai bersamaan.
    pb.anchorMs = now + P.PLAY_LEAD_MS;
    this.touchPlayback(memberId);
  }

  private pause(memberId: string, positionMs?: number): void {
    const pb = this.data.playback;
    const now = P.nowMs();
    let pauseAt = this.positionAt(now);
    if (positionMs != null) pauseAt = positionMs;
    if (pauseAt < 0) pauseAt = 0;
    pb.positionMs = pauseAt;
    pb.isPlaying = false;
    pb.anchorMs = now;
    this.touchPlayback(memberId);
  }

  private seek(memberId: string, positionMs: number): void {
    const pb = this.data.playback;
    if (positionMs < 0) positionMs = 0;
    pb.positionMs = positionMs;
    pb.anchorMs = P.nowMs() + (pb.isPlaying ? P.PLAY_LEAD_MS : 0);
    this.touchPlayback(memberId);
  }

  private setTrack(
    memberId: string,
    track: P.Track,
    positionMs: number,
    isPlaying: boolean,
    queueIndex: number | undefined,
    memberName: string,
  ): void {
    const pb = this.data.playback;
    pb.track = track;
    if (positionMs < 0) positionMs = 0;
    pb.positionMs = positionMs;
    pb.isPlaying = isPlaying && track != null;
    pb.anchorMs = P.nowMs() + (pb.isPlaying ? P.PLAY_LEAD_MS : 0);

    if (
      queueIndex != null &&
      queueIndex >= 0 &&
      queueIndex < pb.queue.length &&
      track != null &&
      pb.queue[queueIndex].videoId === track.videoId
    ) {
      pb.queueIndex = queueIndex;
    } else if (track != null) {
      pb.queueIndex = nearestIndexOf(pb.queue, track.videoId, pb.queueIndex);
    } else if (queueIndex != null) {
      pb.queueIndex = queueIndex;
    }

    pb.startedBy = memberId;
    pb.startedByName = memberName;
    this.touchPlayback(memberId);
  }

  private setQueue(memberId: string, queue: P.Track[], queueIndex: number): void {
    const pb = this.data.playback;
    // Pengirim menang saat indeksnya menunjuk lagu yang sedang diputar —
    // kalau tidak, cari salinan terdekat (antrean menyimpan histori, jadi satu
    // lagu bisa muncul dua kali).
    if (pb.track != null) {
      if (
        queueIndex < 0 ||
        queueIndex >= queue.length ||
        queue[queueIndex].videoId !== pb.track.videoId
      ) {
        queueIndex = nearestIndexOf(queue, pb.track.videoId, queueIndex);
      }
    }

    if (queueIndex >= 0 && queueIndex < queue.length) {
      const pastAndCurrent = queue.slice(0, queueIndex + 1);
      const endUpcoming = Math.min(queueIndex + 1 + P.MAX_UPCOMING_QUEUE, queue.length);
      const upcoming = queue.slice(queueIndex + 1, endUpcoming);
      pb.queue = [...pastAndCurrent, ...upcoming];
      pb.queueIndex = queueIndex;
    } else {
      const maxLen = Math.min(P.MAX_QUEUE_LENGTH, queue.length);
      pb.queue = queue.slice(0, maxLen);
      pb.queueIndex =
        queueIndex >= 0 && queueIndex < pb.queue.length ? queueIndex : -1;
    }
    this.touchQueue(memberId);
  }

  private addUpcoming(
    memberId: string,
    tracks: P.Track[],
    playNext: boolean,
  ): { ok: boolean; reason: string } {
    const pb = this.data.playback;
    let currentUpcoming = 0;
    if (pb.queueIndex >= 0) {
      currentUpcoming = Math.max(0, pb.queue.length - 1 - pb.queueIndex);
    } else {
      currentUpcoming = pb.queue.length;
    }

    const slotsLeft = P.MAX_UPCOMING_QUEUE - currentUpcoming;
    if (slotsLeft <= 0) return { ok: false, reason: "queue_full" };

    const toAdd = withoutQueuedAutoplay(pb.queue, pb.queueIndex, tracks);
    if (toAdd.length === 0 && tracks.length > 0) {
      // Semua saran AutoPlay sudah menunggu — bukan penolakan, supaya echo
      // pengirim tetap selesai.
      return { ok: true, reason: "" };
    }
    const limited = toAdd.slice(0, slotsLeft);
    if (limited.length === 0) return { ok: false, reason: "no_tracks" };

    if (playNext && pb.queueIndex >= 0 && pb.queueIndex < pb.queue.length) {
      const insertAt = pb.queueIndex + 1;
      pb.queue = [
        ...pb.queue.slice(0, insertAt),
        ...limited,
        ...pb.queue.slice(insertAt),
      ];
    } else {
      pb.queue = [...pb.queue, ...limited];
    }

    this.touchQueue(memberId);
    return { ok: true, reason: "" };
  }

  private removeUpcoming(memberId: string, videoId: string): boolean {
    const pb = this.data.playback;
    const match = pb.queue.findIndex((t) => t.videoId === videoId);
    if (match === -1 || match === pb.queueIndex) return false;
    pb.queue.splice(match, 1);
    if (pb.queueIndex > match) pb.queueIndex -= 1;
    this.touchQueue(memberId);
    return true;
  }

  private clearUpcoming(memberId: string): boolean {
    const pb = this.data.playback;
    if (pb.queueIndex >= 0) {
      if (pb.queue.length <= pb.queueIndex + 1) return false;
      pb.queue = pb.queue.slice(0, pb.queueIndex + 1);
    } else {
      if (pb.queue.length === 0) return false;
      pb.queue = [];
    }
    this.touchQueue(memberId);
    return true;
  }

  private moveUpcoming(
    memberId: string,
    fromIdx: number,
    toIdx: number,
    videoId: string,
  ): boolean {
    const pb = this.data.playback;
    if (videoId !== "") {
      const match = pb.queue.findIndex((t) => t.videoId === videoId);
      if (match === -1) return false;
      fromIdx = match;
    }
    if (
      fromIdx < 0 ||
      fromIdx >= pb.queue.length ||
      toIdx < 0 ||
      toIdx >= pb.queue.length
    ) {
      return false;
    }
    if (fromIdx <= pb.queueIndex || toIdx <= pb.queueIndex) return false;
    if (fromIdx === toIdx) return true;

    const [item] = pb.queue.splice(fromIdx, 1);
    pb.queue.splice(toIdx, 0, item);
    this.touchQueue(memberId);
    return true;
  }

  private step(memberId: string, delta: number, memberName: string): boolean {
    const pb = this.data.playback;
    const target = pb.queueIndex + delta;
    if (target < 0 || target >= pb.queue.length) return false;
    this.setTrack(memberId, pb.queue[target], 0, true, target, memberName);
    return true;
  }

  private setAutoplay(memberId: string, enabled: boolean): void {
    const pb = this.data.playback;
    if (pb.autoplayEnabled === enabled) return;
    pb.autoplayEnabled = enabled;
    pb.updatedBy = memberId;
    pb.updatedAtMs = P.nowMs();
  }

  // ------------------------------------------------------------- applyControl --

  /**
   * Port applyControl (main.go). Mengembalikan ok, atau kode error yang
   * dikirim balik sebagai frame "error" ke pengirim saja.
   */
  applyControl(
    member: Member,
    action: string,
    frame: Record<string, unknown>,
  ): ControlResult {
    // Dijaga di server, bukan di client: aplikasi yang menyembunyikan tombol
    // hanyalah sopan santun; inilah yang benar-benar menolak.
    if (P.CONTROL_ACTIONS.has(action) && !this.mayControl(member)) {
      return fail(
        "host_only",
        "Only the host can control the music in this party.",
      );
    }

    // Any accepted control is activity; the 5-hour idle sweep must not
    // close a room somebody is still driving.
    this.touch();
    const memberId = member.memberId;
    const posNum =
      typeof frame.positionMs === "number" ? Math.trunc(frame.positionMs) : undefined;

    switch (action) {
      case P.ACTION_PLAY:
        this.play(memberId, posNum);
        return { ok: true };

      case P.ACTION_PAUSE:
        this.pause(memberId, posNum);
        return { ok: true };

      case P.ACTION_SEEK:
        if (posNum == null) {
          return fail("missing_position", "seek requires positionMs");
        }
        this.seek(memberId, posNum);
        return { ok: true };

      case P.ACTION_SET_TRACK: {
        const t = P.trackFromWire(frame.track);
        if (t == null) {
          return fail("invalid_track", "Track must include videoId");
        }
        const pos = posNum ?? 0;
        const isPlaying =
          typeof frame.isPlaying === "boolean" ? frame.isPlaying : true;
        const qIndex =
          typeof frame.queueIndex === "number"
            ? Math.trunc(frame.queueIndex)
            : undefined;
        this.setTrack(memberId, t, pos, isPlaying, qIndex, member.displayName);
        return { ok: true };
      }

      case P.ACTION_SET_QUEUE: {
        const itemsRaw = Array.isArray(frame.queue) ? frame.queue : [];
        const tracks: P.Track[] = [];
        for (const item of itemsRaw) {
          const tr = P.trackFromWire(item);
          if (tr) tracks.push(tr);
        }
        const qIdx =
          typeof frame.queueIndex === "number" ? Math.trunc(frame.queueIndex) : -1;
        this.setQueue(memberId, tracks, qIdx);
        return { ok: true };
      }

      case P.ACTION_QUEUE_ADD: {
        const tracksToAdd: P.Track[] = [];
        if (frame.track != null && typeof frame.track === "object") {
          const tr = P.trackFromWire(frame.track);
          if (tr) tracksToAdd.push(tr);
        } else if (Array.isArray(frame.tracks)) {
          for (const item of frame.tracks) {
            const tr = P.trackFromWire(item);
            if (tr) tracksToAdd.push(tr);
          }
        }
        const playNext = frame.playNext === true;
        const res = this.addUpcoming(memberId, tracksToAdd, playNext);
        if (!res.ok) {
          if (res.reason === "queue_full") {
            return fail(
              "queue_full",
              `Queue is full (maximum ${P.MAX_UPCOMING_QUEUE} upcoming songs).`,
            );
          }
          return fail(res.reason, "Could not add track to queue.");
        }
        return { ok: true };
      }

      case P.ACTION_QUEUE_REMOVE: {
        let vid = typeof frame.videoId === "string" ? frame.videoId : "";
        if (vid === "" && typeof frame.index === "number") {
          const idx = Math.trunc(frame.index);
          if (idx >= 0 && idx < this.data.playback.queue.length) {
            vid = this.data.playback.queue[idx].videoId;
          }
        }
        if (vid === "") {
          return fail("missing_track", "queueRemove requires videoId or index");
        }
        if (!this.removeUpcoming(memberId, vid)) {
          return fail("not_found", "Track is not in the upcoming queue");
        }
        return { ok: true };
      }

      case P.ACTION_QUEUE_CLEAR:
        if (!this.clearUpcoming(memberId)) {
          return fail("no_upcoming", "No upcoming tracks to clear");
        }
        return { ok: true };

      case P.ACTION_QUEUE_MOVE: {
        if (
          typeof frame.fromIndex !== "number" ||
          typeof frame.toIndex !== "number"
        ) {
          return fail("missing_indices", "queueMove requires fromIndex and toIndex");
        }
        const videoId =
          typeof frame.videoId === "string" ? frame.videoId : "";
        if (
          !this.moveUpcoming(
            memberId,
            Math.trunc(frame.fromIndex),
            Math.trunc(frame.toIndex),
            videoId,
          )
        ) {
          return fail("invalid_move", "Invalid queue move indices");
        }
        return { ok: true };
      }

      case P.ACTION_NEXT:
        if (!this.step(memberId, 1, member.displayName)) {
          return fail("end_of_queue", "Already at the end of the queue.");
        }
        return { ok: true };

      case P.ACTION_PREVIOUS:
        if (!this.step(memberId, -1, member.displayName)) {
          return fail("start_of_queue", "Already at the beginning of the queue.");
        }
        return { ok: true };

      case P.ACTION_SET_MAX_MEMBERS: {
        if (typeof frame.maxMembers !== "number") {
          return fail("invalid_capacity", "Choose a party size between 2 and 10.");
        }
        try {
          this.setMaxMembers(member, Math.trunc(frame.maxMembers));
        } catch (e) {
          if (e instanceof P.PartyError) return fail(e.code, e.message);
          throw e;
        }
        return { ok: true };
      }

      case P.ACTION_SET_AUTOPLAY: {
        if (typeof frame.enabled !== "boolean") {
          return fail("invalid_autoplay", "AutoPlay must be enabled or disabled.");
        }
        this.setAutoplay(memberId, frame.enabled);
        return { ok: true };
      }

      case P.ACTION_SET_HOST_ONLY_CONTROL: {
        if (typeof frame.enabled !== "boolean") {
          return fail(
            "invalid_control_policy",
            "Host-only control must be enabled or disabled.",
          );
        }
        try {
          this.setHostOnlyControl(member, frame.enabled);
        } catch (e) {
          if (e instanceof P.PartyError) return fail(e.code, e.message);
          throw e;
        }
        return { ok: true };
      }

      case P.ACTION_KICK: {
        const targetId =
          typeof frame.memberId === "string" ? frame.memberId : "";
        if (!member.isHost) {
          return fail("host_only", "Only the host can remove listeners.");
        }
        if (targetId === "" || targetId === member.memberId) {
          return fail("invalid_member", "Choose another listener to remove.");
        }
        if (this.remove(targetId) == null) {
          return fail("not_found", "That listener is no longer in this party.");
        }
        return { ok: true, kickedMemberId: targetId };
      }

      default:
        return fail("unknown_action", `Unknown control action '${action}'`);
    }
  }

  // ------------------------------------------------------------------- wire --

  memberToWire(m: Member): Record<string, unknown> {
    return {
      memberId: m.memberId,
      userId: m.userId,
      displayName: m.displayName,
      avatarUrl: m.avatarUrl,
      isHost: m.isHost,
      connected: m.connected,
      joinedAtMs: m.joinedAtMs,
      lastSeenMs: m.lastSeenMs,
    };
  }

  membersToWire(): Record<string, unknown>[] {
    return this.orderedMembers().map((m) => this.memberToWire(m));
  }

  playbackToWire(serverMs: number): Record<string, unknown> {
    const pb = this.data.playback;
    return {
      seq: pb.seq,
      track: pb.track,
      queueSeq: pb.queueSeq,
      queueIndex: pb.queueIndex,
      queueLength: pb.queue.length,
      isPlaying: pb.isPlaying,
      positionMs: pb.positionMs,
      anchorMs: pb.anchorMs,
      effectivePositionMs: this.positionAt(serverMs),
      updatedBy: pb.updatedBy,
      startedBy: pb.startedBy,
      startedByName: pb.startedByName,
      autoplayEnabled: pb.autoplayEnabled,
      updatedAtMs: pb.updatedAtMs,
    };
  }

  queueToWire(): Record<string, unknown> {
    const pb = this.data.playback;
    return { seq: pb.queueSeq, index: pb.queueIndex, items: pb.queue };
  }

  /** Snapshot lengkap — sama seperti Party.ToWire di Go. */
  toWire(now: number): Record<string, unknown> {
    return {
      code: this.data.code,
      name: this.data.name,
      createdAtMs: this.data.createdAtMs,
      maxMembers: this.data.maxMembers,
      hostOnlyControl: this.data.hostOnlyControl,
      members: this.membersToWire(),
      playback: this.playbackToWire(now),
      queue: this.queueToWire(),
      serverMs: now,
    };
  }

  /** Preview publik — tanpa token, tanpa userId/memberId, tanpa lagu/antrean. */
  previewToWire(): Record<string, unknown> {
    const ordered = this.orderedMembers();
    let hostName = "";
    const members = ordered.map((m) => {
      if (m.isHost) hostName = m.displayName;
      return {
        displayName: m.displayName,
        avatarUrl: m.avatarUrl,
        isHost: m.isHost,
      };
    });
    return {
      code: this.data.code,
      name: this.data.name,
      hostName,
      memberCount: this.data.members.length,
      maxMembers: this.data.maxMembers,
      isFull: this.data.members.length >= this.data.maxMembers,
      members,
    };
  }

  // -------------------------------------------------------------- frame wire --

  stateFrame(): Record<string, unknown> {
    const now = P.nowMs();
    return { type: P.FRAME_STATE, playback: this.playbackToWire(now), serverMs: now };
  }

  queueFrame(): Record<string, unknown> {
    return { type: P.FRAME_QUEUE, queue: this.queueToWire(), serverMs: P.nowMs() };
  }

  membersFrame(): Record<string, unknown> {
    return {
      type: P.FRAME_MEMBERS,
      members: this.membersToWire(),
      maxMembers: this.data.maxMembers,
      hostOnlyControl: this.data.hostOnlyControl,
      serverMs: P.nowMs(),
    };
  }

  /**
   * Frame "activity" — port activityFrame (main.go). Teks detail sama persis
   * supaya log aktivitas di aplikasi berbunyi sama di kedua backend.
   */
  activityFrame(
    member: Member,
    action: string,
    frame: Record<string, unknown>,
  ): Record<string, unknown> {
    let detail = action;
    const trackTitle = (raw: unknown): string => {
      if (raw != null && typeof raw === "object") {
        const t = (raw as Record<string, unknown>).title;
        return typeof t === "string" ? t : "";
      }
      return "";
    };
    switch (action) {
      case P.ACTION_SET_TRACK: {
        const title = trackTitle(frame.track);
        if (title !== "") detail = `Changed the song to "${title}"`;
        break;
      }
      case P.ACTION_QUEUE_ADD: {
        if (Array.isArray(frame.tracks) && frame.tracks.length > 0) {
          const title = trackTitle(frame.tracks[0]);
          if (title !== "") {
            detail =
              frame.tracks.length === 1
                ? `Added "${title}" to the queue`
                : `Added "${title}" and ${frame.tracks.length - 1} more to the queue`;
          }
        }
        break;
      }
      case P.ACTION_SET_QUEUE:
        if (Array.isArray(frame.queue)) {
          detail = `Replaced the queue with ${frame.queue.length} tracks`;
        }
        break;
      case P.ACTION_QUEUE_REMOVE:
        detail = "Removed a track from the queue";
        break;
      case P.ACTION_QUEUE_CLEAR:
        detail = "Cleared upcoming tracks";
        break;
      case P.ACTION_QUEUE_MOVE:
        detail = "Reordered the upcoming queue";
        break;
      case P.ACTION_NEXT:
        detail = "Skipped to the next song";
        break;
      case P.ACTION_PREVIOUS:
        detail = "Went back to the previous song";
        break;
      case P.ACTION_PLAY:
        detail = "Started playback";
        break;
      case P.ACTION_PAUSE:
        detail = "Paused playback";
        break;
      case P.ACTION_SEEK:
        detail = "Changed the playback position";
        break;
      case P.ACTION_KICK:
        detail = "Removed a listener from the party";
        break;
      case P.ACTION_SET_MAX_MEMBERS:
        detail = "Changed the party size";
        break;
      case P.ACTION_SET_AUTOPLAY:
        detail = "Changed AutoPlay";
        break;
    }
    return {
      type: P.FRAME_ACTIVITY,
      action,
      by: member.displayName,
      detail,
      atMs: P.nowMs(),
    };
  }
}

// ---------------------------------------------------------------------------
// Helper antrean — port nearestIndexOf & withoutQueuedAutoplay (party.go)
// ---------------------------------------------------------------------------

/**
 * Cari videoId di antrean yang paling dekat dengan `around`: slot sesudahnya
 * dulu, lalu sebelumnya, lalu yang terdekat ke arah mana pun (salinan di
 * belakang "lebih mahal" daripada di depan).
 */
export function nearestIndexOf(
  queue: P.Track[],
  videoId: string,
  around: number,
): number {
  if (around + 1 >= 0 && around + 1 < queue.length && queue[around + 1].videoId === videoId) {
    return around + 1;
  }
  if (around - 1 >= 0 && around - 1 < queue.length && queue[around - 1].videoId === videoId) {
    return around - 1;
  }
  let best = -1;
  let bestDistance = 0;
  for (let i = 0; i < queue.length; i++) {
    if (queue[i].videoId !== videoId) continue;
    let distance = i - around;
    if (distance < 0) distance = -distance * 2 + 1;
    if (best === -1 || distance < bestDistance) {
      best = i;
      bestDistance = distance;
    }
  }
  return best;
}

/**
 * Buang saran AutoPlay yang sudah menunggu setelah lagu aktif, atau berulang
 * di batch yang sama. Lagu yang diantre manual TIDAK PERNAH difilter — antre
 * lagu yang sama dua kali tetap boleh.
 */
export function withoutQueuedAutoplay(
  queue: P.Track[],
  queueIndex: number,
  tracks: P.Track[],
): P.Track[] {
  const waiting = new Set<string>();
  for (let i = queueIndex + 1; i < queue.length; i++) {
    if (i >= 0) waiting.add(queue[i].videoId);
  }
  const out: P.Track[] = [];
  for (const t of tracks) {
    if (t == null) continue;
    if (t.fromAutoplay) {
      if (waiting.has(t.videoId)) continue;
      waiting.add(t.videoId);
    }
    out.push(t);
  }
  return out;
}
