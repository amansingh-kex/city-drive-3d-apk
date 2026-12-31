# CityDrive 3D (Native Android APK)

A **100% native Android 3D open-world test game** built with **Kotlin + OpenGL ES 3.0** — **zero HTML / zero WebView / zero JS**.

## Features
- **Open World Valley & City (~480m × 480m terrain):**
  - Cross-grid asphalt roads with grain texture, lane lines, zebra crosswalks, curbs, and sidewalks
  - **Downtown District:** Reflective blue glass skyscrapers with setbacks & rooftop beacons
  - **Central Park:** Shimmering animated water lake/pond, wooden deck, benches, paths & lamps
  - **Apartments & Commercial:** Warm brick apartment blocks, corner café with awning, and a drive-through **Gas Station / Petrol Pump**
  - **Residential Area:** Cozy houses with pitched terracotta roofs & garden trees
  - **Trees & Rolling Hills:** Broadleaf oaks & layered evergreen pines with soft contact shadows
- **4 Driveable Vehicles:** Crimson GT Coupe, Azure Sedan, Pearl SUV, and Solar Coupe — realistic acceleration/braking, steering front wheels, spinning alloy rims, suspension pitch & roll, headlights, brake lights, handbrake drift, and procedural engine audio.
- **Articulated 3D Character:** Walk, sprint, jump, smooth camera-relative movement, and enter/exit any parked car.
- **Dynamic Atmosphere:** Toggle between **DAY**, **SUNSET**, and **NIGHT** (glowing windows, streetlamps, and dual headlight spotlight beams!).
- **GPS Mini-Map & Full Open-World Map:** Live radar showing roads, buildings, park, lake, trees, cars, and player direction — tap to expand full labeled map.
- **Pure Native Touch Controls:** Virtual left thumbstick, Jump/Run, Steering pads, Gas/Brake/Drift pedals, Horn, Headlights, Camera modes (`CHASE` / `FAR` / `HOOD`), and drag-to-orbit camera.

## Building
Requires JDK 17+ and Android SDK 35:
```bash
gradle assembleDebug --no-daemon
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

GitHub Actions (`.github/workflows/build-apk.yml`) automatically builds and publishes `CityDrive3D.apk` to Releases.
