# Bazaar Order Notifications — Fabric mod + standalone API watcher

Get **native Windows desktop toast notifications** when your designated
Hypixel Skyblock **bazaar orders fill** — either while playing (the mod,
MC **26.1.2**, Fabric) or with **Minecraft completely closed** (the
standalone watcher running on the public Hypixel API).

```
┌───────────────────── %APPDATA%\BazaarNotify\config.properties ─────────────────┐
│  shared watchlist: item.<ID>=true  ·  username  ·  poll_seconds  ·  api_key     │
│  state.properties: armed order snapshots (volume/price baselines)               │
└─────────────────────────────────────────────────────────────────────────────────┘
   /bn add ITEM  ──►  config.properties  ◄──  watcher: add/watch <ITEM>
                                │
        ┌───────────────────────┴────────────────────────┐
        ▼                                                ▼
  Fabric mod (in-game)                 Standalone watcher (no Minecraft needed)
  reads Your Orders screen             polls api.hypixel.net/skyblock/bazaar
        └──────────► Windows toast via PowerShell WinRT ◄──────────┘
```

## Part 1 — The standalone watcher (runs without Minecraft)

A zero-dependency Java program that polls the **public Hypixel SkyBlock
Bazaar API** (`api.hypixel.net/skyblock/bazaar`, no key required) and fires a
Windows toast for every item you've designated when your order appears filled.

### Honest technical note
The public Hypixel API does **not** expose your personal bazaar order list
(that data only exists in the server-side GUI). So the watcher detects fills
from market signals you arm per item:

| Signal | Meaning |
|---|---|
| **Target price crossed** | You placed a buy order at 450 → toast when market sell price ≥ 450 (your order is at/above market ⇒ filled). |
| **Volume since arming** | You ordered 2.5M units → toast when ≥ 2.5M more units traded on that side than when you armed. |

For *exact* personal-order confirmation, keep the in-game mod too — it reads
the actual "Your Orders" screen. Both programs share one watchlist file.

### Build & run (Windows)
```bat
:: from the repo root, JDK 17+ installed
gradlew.bat :standalone:fatJar
java -jar standalone\build\libs\bazaar-watcher-2.0.0-all.jar help

:: typical setup
java -jar ...all.jar username YourName
java -jar ...all.jar add ENCHANTED_ROTTEN_FLESH
java -jar ...all.jar watch ENCHANTED_ROTTEN_FLESH sell 450 2500000
start "" javaw -jar ...all.jar          :: leave it running (or use run-watcher.bat)
```
Or just double-click **`run-watcher.bat`** (builds if needed, launches minimized).
To auto-start at boot, put a shortcut to it in `shell:startup`.

### Watcher commands
| Command | Effect |
|---|---|
| *(no args)* | Run the polling loop (default every 10 s) |
| `add <ITEM_ID>` / `remove <ITEM_ID>` | Designate / un-designate an item |
| `watch <ID> sell <price> [qty]` | Arm: toast when sell price ≥ target **or** qty units trade |
| `watch <ID> buy <price> [qty]` | Arm: toast when buy price ≤ target **or** qty units trade |
| `unwatch <ID>` | Clear an armed snapshot |
| `list` | Show config, watchlist, armed snapshots |
| `username <n>` / `apikey <k>` / `poll <sec>` | Config helpers |
| `test` | Fire a test desktop toast |

Verified end-to-end against the live API: arming `sell 100` on
`ENCHANTED_ROTTEN_FLESH` fired `FIRED: ... sell price hit 447.58 (target 100.00)`
within one poll cycle.

## Part 2 — The Fabric mod (in-game, MC 26.1.2)

While the Skyblock **Bazaar → Your Orders** screen is open, the mod reads the
chest-GUI text every second and toasts when a watched row shows
`Filled / Complete / Sold`. Strictly client-side; no packets, no automation.

Commands: `/bn add|remove|list|clear|test <itemId>` (alias `/bazaarnotify`).
As of v2.0 the mod's watchlist saves to the **shared**
`%APPDATA%\BazaarNotify\config.properties`, so anything you `/bn add` in game
is instantly picked up by the standalone watcher (it reloads the file each
poll cycle), and vice versa.

Build: `gradlew.bat build` → `build\libs\bazaar-notifications-1.0.0.jar`
(needs Fabric API; sync loader/API versions with https://fabricmc.net/develop/ ).

## Requirements
- Windows 10/11 (toasts via PowerShell WinRT; mshta popup fallback elsewhere)
- Java 17+ for the standalone watcher (any Java MC ships is fine)
- Internet access to `api.hypixel.net` (one request per poll interval;
  keep `poll_seconds` ≥ 5 out of courtesy to the rate limit)

## Files
- `standalone/src/main/java/dev/bazarnotif/standalone/BazaarWatcher.java` — CLI + polling loop + fill detection
- `standalone/src/main/java/dev/bazarnotif/standalone/ApiClient.java` — HTTP + dependency-free JSON scanner
- `standalone/src/main/java/dev/bazarnotif/standalone/Config.java` — shared `%APPDATA%\BazaarNotify` config
- `standalone/src/main/java/dev/bazarnotif/standalone/ToastNotifier.java` — Windows toasts
- `src/main/java/dev/bazarnotif/…` — the Fabric mod (screen detection + new shared persistence)
- `run-watcher.bat` — one-click start on Windows
