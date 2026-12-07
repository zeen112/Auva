/**
 * Halaman landing invite web — GET /invite/{code}.
 *
 * Port template Go di backend/main.go (inviteTemplate), dengan penyesuaian
 * Auva: judul/copy "Auva", tautan unduh ke rilis Auva, dan aksen #FA2D48
 * (aksen UI Auva dari Fase 4). Struktur, deep link, dan intent URI SAMA —
 * client Android mengenali skema `bitchord://party/<KODE>?server=<SERVER>`
 * (JamInviteLink.kt) dan intent `intent://party/...#Intent;scheme=bitchord;end`.
 * Skema TIDAK diubah di sini: menggantinya butuh perubahan intent-filter di
 * AndroidManifest, di luar cakupan backend ini.
 *
 * Server origin yang dipakai di deep link adalah origin Worker ini
 * (https://<worker>.<subdomain>.workers.dev), supaya aplikasi yang dibuka
 * dari invite langsung bergabung lewat server yang sama.
 */

export interface InvitePageData {
  code: string;
  isActive: boolean;
  memberCount: number;
  currentSongTitle: string;
  currentSongArtist: string;
  /** Origin publik Worker, mis. https://auva-listen-together.xxx.workers.dev */
  origin: string;
}

function esc(s: string): string {
  return s
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function renderInvitePage(d: InvitePageData): string {
  const deepLink = `bitchord://party/${encodeURIComponent(d.code)}?server=${encodeURIComponent(d.origin)}`;
  const intentURI = `intent://party/${encodeURIComponent(d.code)}?server=${encodeURIComponent(d.origin)}#Intent;scheme=bitchord;end`;
  const nowPlaying =
    d.currentSongTitle !== ""
      ? `<div class="now-playing">\uD83C\uDFB5 ${esc(d.currentSongTitle)} - ${esc(d.currentSongArtist)}</div>`
      : "";

  if (!d.isActive) {
    return `<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Auva Listen Together - Party ${esc(d.code)}</title>
    <style>
        * { box-sizing: border-box; margin: 0; padding: 0; }
        body { background-color: #121212; color: #F5F4F0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif; min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 24px; }
        .container { background: rgba(22, 22, 30, 0.85); backdrop-filter: blur(24px); -webkit-backdrop-filter: blur(24px); border: 1px solid rgba(255, 255, 255, 0.08); border-radius: 28px; max-width: 440px; width: 100%; padding: 36px 28px; text-align: center; box-shadow: 0 20px 50px rgba(0, 0, 0, 0.5); }
        .badge { display: inline-flex; align-items: center; gap: 6px; background: rgba(250, 45, 72, 0.15); color: #FA2D48; font-size: 13px; font-weight: 600; padding: 6px 14px; border-radius: 9999px; margin-bottom: 20px; letter-spacing: 0.5px; }
        .badge-dot { width: 8px; height: 8px; background: #ff5252; border-radius: 50%; box-shadow: 0 0 8px #ff5252; }
        h1 { font-size: 24px; font-weight: 700; margin-bottom: 8px; letter-spacing: -0.5px; }
        .subtitle { color: #9e9ea7; font-size: 15px; line-height: 1.5; margin-bottom: 28px; }
        .code-box { background: rgba(255, 255, 255, 0.04); border: 1px solid rgba(255, 255, 255, 0.1); border-radius: 18px; padding: 16px 20px; margin-bottom: 28px; }
        .code-label { font-size: 12px; color: #71717a; text-transform: uppercase; letter-spacing: 1.5px; margin-bottom: 6px; }
        .code-val { font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace; font-size: 32px; font-weight: 800; letter-spacing: 6px; color: #a1a1aa; }
        .footer-note { margin-top: 24px; font-size: 13px; color: #71717a; line-height: 1.5; }
    </style>
</head>
<body>
    <div class="container">
        <div class="badge"><span class="badge-dot"></span><span>Party Inactive</span></div>
        <h1>Party Not Found</h1>
        <p class="subtitle">This party code has expired or does not exist on this server.</p>
        <div class="code-box">
            <div class="code-label">Party Code</div>
            <div class="code-val">${esc(d.code)}</div>
        </div>
        <p class="footer-note">Please ask the host for a new invite link or check your server configuration.</p>
    </div>
</body>
</html>`;
  }

  return `<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Auva Listen Together - Party ${esc(d.code)}</title>
    <style>
        * { box-sizing: border-box; margin: 0; padding: 0; }
        body { background-color: #121212; color: #F5F4F0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif; min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 24px; }
        .container { background: rgba(22, 22, 30, 0.85); backdrop-filter: blur(24px); -webkit-backdrop-filter: blur(24px); border: 1px solid rgba(255, 255, 255, 0.08); border-radius: 28px; max-width: 440px; width: 100%; padding: 36px 28px; text-align: center; box-shadow: 0 20px 50px rgba(0, 0, 0, 0.5), 0 0 40px rgba(250, 45, 72, 0.1); }
        .badge { display: inline-flex; align-items: center; gap: 6px; background: rgba(250, 45, 72, 0.15); color: #FA2D48; font-size: 13px; font-weight: 600; padding: 6px 14px; border-radius: 9999px; margin-bottom: 20px; letter-spacing: 0.5px; }
        .badge-dot { width: 8px; height: 8px; background: #00e676; border-radius: 50%; box-shadow: 0 0 8px #00e676; }
        h1 { font-size: 24px; font-weight: 700; margin-bottom: 8px; letter-spacing: -0.5px; }
        .subtitle { color: #9e9ea7; font-size: 15px; line-height: 1.5; margin-bottom: 28px; }
        .code-box { background: rgba(255, 255, 255, 0.04); border: 1px solid rgba(255, 255, 255, 0.1); border-radius: 18px; padding: 16px 20px; margin-bottom: 28px; }
        .code-label { font-size: 12px; color: #71717a; text-transform: uppercase; letter-spacing: 1.5px; margin-bottom: 6px; }
        .code-val { font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace; font-size: 32px; font-weight: 800; letter-spacing: 6px; color: #ffffff; }
        .now-playing { font-size: 14px; color: #d1d1d6; margin-top: 10px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
        .btn { display: block; width: 100%; padding: 16px 24px; background: #FA2D48; color: #ffffff; font-size: 16px; font-weight: 600; text-decoration: none; border-radius: 16px; border: none; cursor: pointer; transition: transform 0.15s ease, opacity 0.15s ease; box-shadow: 0 8px 24px rgba(250, 45, 72, 0.35); }
        .btn:hover { transform: translateY(-1px); opacity: 0.95; }
        .btn:active { transform: scale(0.98); }
        .footer-note { margin-top: 24px; font-size: 13px; color: #71717a; line-height: 1.5; }
        .footer-note a { color: #FA2D48; text-decoration: none; }
        .footer-note a:hover { text-decoration: underline; }
    </style>
</head>
<body>
    <div class="container">
        <div class="badge"><span class="badge-dot"></span><span>Listen Together &bull; ${d.memberCount} in party</span></div>
        <h1>Join the Music Party</h1>
        <p class="subtitle">Opening Auva to sync playback in real time.</p>
        <div class="code-box">
            <div class="code-label">Party Code</div>
            <div class="code-val">${esc(d.code)}</div>
            ${nowPlaying}
        </div>
        <a id="joinBtn" href="${esc(intentURI)}" class="btn">Join Party in Auva</a>
        <p class="footer-note">
            Didn&rsquo;t open automatically? Tap the button above.<br>
            Don&rsquo;t have Auva yet? <a href="https://github.com/zeen112/Auva/releases" target="_blank" rel="noopener">Download it here</a>.
        </p>
        <script>
            var intentUri = ${JSON.stringify(intentURI)};
            var deepLink = ${JSON.stringify(deepLink)};
            function launch() {
                if (/Android/i.test(navigator.userAgent)) {
                    window.location.href = intentUri;
                } else {
                    window.location.href = deepLink;
                }
            }
            setTimeout(launch, 100);
        </script>
    </div>
</body>
</html>`;
}
