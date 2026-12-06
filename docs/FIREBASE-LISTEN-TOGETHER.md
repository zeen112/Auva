# Listen Together di Firebase

Server party adalah WebSocket yang sudah ada di `backend/` (Go). Firebase
Hosting dan Cloud Functions tidak meneruskan koneksi WebSocket, jadi server
dijalankan di **Cloud Run dalam project Firebase yang sama**, lalu aplikasi
diarahkan ke URL Cloud Run tersebut.

## Prasyarat

- Project Firebase/GCP milikmu dan `gcloud` + `firebase-tools` sudah login.
- Billing aktif (Cloud Run punya kuota gratis, tetapi tetap perlu billing).

## Deploy server

```bash
# dari root repo
firebase login
firebase use --add            # pilih project, simpan sebagai default
cp .firebaserc.example .firebaserc   # sesuaikan project id

gcloud auth login
gcloud config set project NAMA_PROJECT

gcloud run deploy auva-listen-together \
  --source backend \
  --region asia-southeast2 \
  --allow-unauthenticated \
  --port 8000 \
  --memory 256Mi \
  --cpu 1 \
  --min-instances 0 \
  --max-instances 10
```

URL yang dicetak `gcloud` (contoh `https://auva-listen-together-xxxx.a.run.app`)
adalah alamat server party.

## Deploy halaman Firebase Hosting (opsional)

```bash
firebase deploy --only hosting
```

Halaman statis ada di `firebase-public/`, dan `/healthz` diteruskan ke
Cloud Run.

## Arahkan aplikasi

Di aplikasi: **Setelan → Dengar bersama → Server party** dan isi URL Cloud Run
di atas (boleh `https://...` atau `wss://...`). Jika kamu ingin URL itu menjadi
default build, isi `LISTEN_TOGETHER_SERVER` di `local.properties` sebelum build:

```properties
LISTEN_TOGETHER_SERVER=https://auva-listen-together-xxxx.a.run.app
```

## Catatan

- Cloud Run harus mengizinkan koneksi WebSocket (default ya) dan idle timeout
  cukup panjang. Naikkan `--timeout` bila party sering idle.
- Konfigurasi ini tidak bisa saya deploy tanpa kredensial Firebase/GCP kamu.
