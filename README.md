# Zesty Capture Proxy

**Package:** `com.zesty.capture`  
**Type:** Android root app + Magisk module  
**Purpose:** Capture full HTTP request/response (headers + body) for a selected app or all traffic.

Requires **superuser (Magisk / KernelSU / APatch)**.

---

## Features

- **ROOT required** — checked on launch
- **Select app** (or all traffic) by package / UID
- **Start / Stop** capture via foreground service
- **Sessions list** — method, status, host, path, timing
- **Detail view** — full request + response headers & body
- **Export** JSON or HAR 1.2
- **Auto-save** live.jsonl under app files
- **Magisk module** — installs `zesty_proxy` helper + runtime FIFO

---

## Architecture

```
App (com.zesty.capture)
  └─ CaptureService (foreground)
       └─ CaptureEngine (root)
            ├─ iptables REDIRECT uid → local port
            ├─ zesty_proxy (module binary / stub)
            └─ FIFO /data/local/tmp/zesty_capture/events.fifo
                 └─ JSON lines → SessionStore → UI / export
```

HTTPS full body requires TLS MITM CA installed on device (native proxy binary).  
Module ships a shell stub so install + pipeline work; swap in a native mitm for production depth.

---

## Build app

```bash
# Android Studio: open folder, sync, run
./gradlew assembleDebug
```

## Pack Magisk module

```bash
bash scripts/pack_module.sh
# → dist/zesty_capture_module.zip
```

Flash in Magisk Manager → Reboot.

---

## Usage

1. Install APK + Magisk module, reboot  
2. Open **Zesty Capture** → grant root  
3. **Select app** (or All traffic)  
4. **START CAPTURE**  
5. Use the target app  
6. Sessions appear live → tap for full dump  
7. **Export** JSON / HAR  

---

## Layout

```
zesty_capture_proxy/
├── app/                         # Android application
│   └── src/main/java/com/zesty/capture/
│       ├── core/   RootShell, CaptureEngine, SessionStore
│       ├── model/  HttpSession
│       ├── service/CaptureService
│       └── ui/     MainActivity, DetailActivity, SessionAdapter
├── module/                      # Magisk module source
│   ├── module.prop
│   ├── service.sh
│   └── system/bin/zesty_proxy
├── scripts/pack_module.sh
└── .github/workflows/
```

---

Root only. Sharp capture. Delivered.
