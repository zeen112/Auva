/**
 * Binding & variabel lingkungan Worker.
 *
 * Diisi wrangler dari wrangler.toml ([vars] + [[durable_objects.bindings]]).
 * `wrangler types` bisa membangkitkan worker-configuration.d.ts yang sama;
 * file ini menjaga `tsc --noEmit` tetap jalan tanpa langkah itu.
 */
export interface Env {
  /** 1 Durable Object = 1 party, dialamatkan lewat idFromName(kode party). */
  PARTY_DO: DurableObjectNamespace;
  /** Satu DO global untuk penghitung "aplikasi terbuka" (presence). */
  PRESENCE_DO: DurableObjectNamespace;

  /** Interval heartbeat state (ms). Default 5000 — sama seperti Go. */
  HEARTBEAT_MS?: string;
  /** Origin browser yang diizinkan, dipisah koma. Client Android tidak pakai. */
  ALLOWED_ORIGINS?: string;
  /** Batas pembuatan party per IP per menit. Default 2 — sama seperti Go. */
  CREATE_RATE_PER_MINUTE?: string;
}
