# Bazaar Order Notifications (Fabric, MC 26.1.2)

A client-side Fabric mod for Hypixel Skyblock that fires **native Windows desktop
(toast) notifications** whenever a bazaar order you've *designated* has filled.

## How it works
- You add item IDs to a watchlist (`/bn add ENCHANTED_ROTTEN_FLESH`).
- While the Skyblock **Bazaar → "Your Orders"** screen is open, the mod reads the
  item stacks in the chest GUI every second and looks for rows whose text says
  `Filled` / `Complete` / `Sold`.
- When a watched item's order transitions to filled, a Windows toast pops up:
  **"Bazaar Order Filled! — <ITEM NAME>"**.
- The watchlist persists to `~/.bazaar-notifications.txt`.

## Commands
| Command | Effect |
|---|---|
| `/bn add <itemId>` or `/bazaarnotify add <itemId>` | Designate an item for notifications |
| `/bn remove <itemId>` | Stop notifying for that item |
| `/bn list` | Show your watchlist |
| `/bn clear` | Empty the watchlist |
| `/bn test` | Fire a test desktop notification |

Item IDs are the Skyblock/bazaar uppercase IDs (e.g. `ENCHANTED_ROTTEN_FLESH`,
`HYPERION`). They're case-insensitive and spaces become underscores.

## Requirements
- Minecraft **26.1.2**, Fabric Loader, Fabric API
- Java 25+ (bundled with modern MC)
- Windows 10/11 for native toasts (falls back to an mshta popup on older builds)

## Building
```bash
./gradlew build
```
The jar lands in `build/libs/bazaar-notifications-1.0.0.jar`. Drop it into
`.minecraft/mods` along with Fabric API.

> **Version pins:** `gradle.properties` contains placeholder Fabric loader/API
> versions. Before building, check https://fabricmc.net/develop/ and update
> `loader_version`, `fabric_api_version`, and the yarn mappings line in
> `build.gradle` to the latest published values for MC 26.1.2.

## Notes & limitations
- Detection is **screen-based**: keep the Orders page open (you can be AFK with
  the GUI up). It does not poll the Hypixel Bazaar REST API, so no API key and
  nothing leaves your PC except the local `powershell.exe` call used to show
  the toast.
- If Hypixel changes the exact wording of the orders GUI, tweak the keywords in
  `BazaarNotificationsMod.detectFilledOrders` / `isOrdersScreen`.
- Strictly client-side; safe re: Hypixel rules as it only reads your own GUI
  state and shows OS notifications (no automation, no packet injection).

## Files
- `src/main/java/dev/bazarnotif/BazaarNotificationsMod.java` — entrypoint, polling, detection, commands
- `src/main/java/dev/bazarnotif/WindowsNotifier.java` — PowerShell toast + fallbacks
- `src/main/java/dev/bazarnotif/ScreenTextCollector.java` — reads titles/lores from open screens
- `src/main/java/dev/bazarnotif/Watchlist.java` — designated-items store
