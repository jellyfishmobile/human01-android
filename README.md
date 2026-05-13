# human01 router (Android)

An Android operator app for the human01 residential-proxy network. The phone
opens a persistent outbound SSH connection to `proxy.human01.xyz` and serves
its mobile/Wi-Fi connection back through the tunnel as a SOCKS5 exit, so other
users of the network can reach the internet via the phone's IP. Operators are
rewarded by bandwidth served.

It is the Android counterpart to the existing Termux installer (`curl -fsSL
https://admin.human01.xyz/enroll/<token>/termux | bash`) — same wire format,
same admin server, no Termux required.

## What it does

```
[other users] ──► proxy.human01.xyz:<socks_port> ──ssh tunnel──► phone:1080 ──► internet
                                                                  (your cellular/Wi-Fi IP)
```

- **SOCKS5 server** on `127.0.0.1:1080` — username/password auth (RFC 1928 +
  1929), credentials assigned per device at enrollment.
- **Dash SSE** on `127.0.0.1:9000` — `/api/live` access feed consumed by the
  admin dashboard, plus `/api/status` and `/api/test`.
- **SSH reverse tunnel** — `proxy.human01.xyz:7001`, user `proxy`, ed25519
  key generated on first run, reverse-forwards both ports to the gateway.
- **Foreground service + wake lock** — the tunnel persists with the screen
  off. A permanent notification with a Stop action makes the state visible.
- **No VpnService** — the phone's own traffic is not routed through anything.

## What it does NOT do

- It does not proxy your phone's own traffic.
- It does not run hidden — the foreground service notification is always shown.
- It does not require root, accessibility, or VPN permissions.
- It does not collect or upload anything beyond the events the admin server
  already consumes via the SSH tunnel.

## Install

Grab the latest debug APK from CI:

1. Open the latest **Build APK** run in
   <https://github.com/jellyfishmobile/human01-android/actions>.
2. Download the `human01-router-debug-apk` artifact.
3. Allow "Install unknown apps" for your file manager and tap the APK.

Or build it yourself — see below.

## Enroll a device

1. Get an enrollment URL from the operator dashboard
   (`human01://enroll?token=<TOKEN>` or
   `https://admin.human01.xyz/enroll/<TOKEN>/...`).
2. Tap the link on the device. The app opens with the token prefilled — tap
   **Enroll**. The app generates an ed25519 keypair, POSTs the public key to
   `/enroll/<token>/register`, stores the server-assigned ports and SOCKS5
   user list (encrypted), and launches the foreground service.
3. The status screen shows session bytes and an estimated token tally
   (1 MB up/down = 1 token; the admin server holds the authoritative count).
4. Toggle off any time from the app or the notification's **Stop** action.

If you don't have a link, paste the token into the enrollment screen
manually. (A QR scanner is planned — the icon is in the UI as a stub.)

### Power settings

For the tunnel to stay up while the screen is off:

- **Battery** — Settings → Apps → human01 router → Battery → **Unrestricted**
  (or "Don't optimize").
- **Background data** — make sure background data is enabled for the app.

The app holds a partial wake lock while the service is running, but Android's
battery optimizer can still kill it on aggressive OEM ROMs.

## Build locally

Requirements: JDK 17, Android SDK with Platform 34 and Build-Tools 34.

```sh
./gradlew :app:assembleDebug
# APK at app/build/outputs/apk/debug/app-debug.apk
```

## Project layout

```
app/src/main/kotlin/xyz/human01/router/
├── App.kt                       Notification channel setup
├── MainActivity.kt              Compose host, screen routing, deep-link parser
├── data/
│   ├── Models.kt                Enrollment data class
│   ├── EnrollmentStore.kt       EncryptedSharedPreferences-backed state
│   └── KeyManager.kt            ed25519 keygen + OpenSSH pubkey export
├── enrollment/
│   └── EnrollmentClient.kt      OkHttp call to admin.human01.xyz/enroll/<t>/register
├── proxy/
│   ├── Socks5Server.kt          RFC 1928 + 1929 SOCKS5 (Kotlin port of bundle's socks5.py)
│   ├── DashHttpServer.kt        /api/live SSE + /api/status + /api/test
│   ├── EventBus.kt              Access events, tunnel state, byte counters
│   └── SshTunnelManager.kt      sshj reverse port forwarder with reconnect backoff
└── service/
    ├── ProxyForegroundService.kt  Wires socks + dash + tunnel, holds wake lock
    └── BootReceiver.kt            Auto-resume after device reboot
```

## Protocol compatibility

This app implements the same admin-server protocol as the existing Termux
installer:

| Step | Wire shape |
|------|------------|
| `POST /enroll/<token>/register` | Body: `{"pubkey":"ssh-ed25519 ...","hostname":"android-...","os":"android"}` → Response: `{"name","socks_port","dash_port","users","bundle_url"}` |
| SSH connect | `proxy.human01.xyz:7001` user `proxy` with ed25519 pubkey auth |
| Reverse forwards | `127.0.0.1:<socks_port>` → local `127.0.0.1:1080`, `127.0.0.1:<dash_port>` → local `127.0.0.1:9000` |
| `GET /api/live` | `text/event-stream`, frames `event: access\ndata: <json>\n\n` |

If the admin server changes the registration or event shape, the
[`EnrollmentClient`](app/src/main/kotlin/xyz/human01/router/enrollment/EnrollmentClient.kt),
[`Socks5Server`](app/src/main/kotlin/xyz/human01/router/proxy/Socks5Server.kt),
and [`DashHttpServer`](app/src/main/kotlin/xyz/human01/router/proxy/DashHttpServer.kt)
are where to update.

## Roadmap

- [ ] QR scanner (zxing-android-embedded) — icon present, action stubbed
- [ ] Host-key TOFU instead of `PromiscuousVerifier` in `SshTunnelManager`
- [ ] Admin-side `/devices/<token>/stats` integration for authoritative token balance
- [ ] Release signing config + Play Store / direct distribution
- [ ] Localization (zh-CN first, given target operators)

## License

To be decided. Code is © the project owner; do not redistribute without
permission.
