# Lock Arcade

When the phone wakes, shows a PLAY screen in front of the Android lock screen: your wallpaper, the clock and a big PLAY button. Tap PLAY for a random retro mini-game, or swipe up to unlock as usual. A PLAY card in the notifications is the fallback on phones that block the PLAY screen.

## Layout

| Module | Type | Purpose |
|---|---|---|
| `core:engine` | pure Kotlin/JVM | `Game` interface, fixed-timestep `GameRunner`, gestures, `GameCatalog`, `Juice` particles, adaptive `Screen` |
| `games:*` | pure Kotlin/JVM | One module per game; no Android dependencies, unit-tested on the JVM |
| `feature:lockscreen` | Android library | `GameView` renderer, `LockFaceActivity` (PLAY screen), `LockGameActivity`, `ScreenWatchService` |
| `app` | Android app | Setup screen and the catalog wiring (`ArcadeApp`) |
| `prototype/` | plain HTML/JS | Browser copy of the engine and every game, for playing and tuning while building |

## Games

In the random rotation: **Stack** (tap to drop), **Hop** (tap to leap between orbits), **Dash** (tap to strike),
**Starfighter** (drag-to-fly shooter), **Circuit** (rotate tiles to power every lamp), **Tally** (chain digits to
hit a target), **Putt** (slingshot mini-golf). Classic, playable but not in the rotation: Snake, Bricks, Dodge.

Every game starts frozen behind a "tap to start" screen, shows its score, and ends on a result screen with the
best score (stored per game on the phone). The game area is at least 180 x 320 units and stretches to fill
any screen shape, so games read `Screen.W` / `Screen.H` every frame.

## Add a game (about 5 minutes)

1. Copy `games/dash` to `games/<name>`, rename the package and class.
2. Implement `Game`: draw with `Canvas2D` (rect, circle, ring, line, poly, text, push/pop), read `InputState`,
   call `fx.shake` / `fx.vibrate` for game feel, and use `Juice` for particles. Read `Screen.W` / `Screen.H`
   every frame (at least 180 x 320, larger on most devices).
3. Add the module to `settings.gradle.kts`, `app/build.gradle.kts` and the test step in `.github/workflows/build.yml`.
4. Add `<Name>Game.info` (id, title, one-line hint) to the list in `ArcadeApp.kt`.
5. Optionally add a browser copy to `prototype/` to tune it quickly.

## Try the games in a browser

```
python -m http.server 5173 --directory prototype
```

Open http://127.0.0.1:5173. "Screen on" wakes the fake phone with a random game; the panel picks a game or a
device shape (or drag the phone's corner). The prototype mirrors the Kotlin code by hand, so keep the two in sync.

## Build without installing anything (GitHub Actions)

Push the repo to GitHub. The workflow in `.github/workflows/build.yml` runs the tests and builds
`app-debug.apk`; download it from the run's "Artifacts" section, copy it to your phone and install it
(allow "install unknown apps" for your browser/file manager).

## Signing (so new APKs update the installed app)

Android only updates an installed app when the new APK is signed with the same key. Debug builds are signed
with one shared key so every APK, from GitHub or a local build, installs as an update:

- On GitHub, the workflow reads two repository secrets (Settings > Secrets and variables > Actions):
  `LOCK_ARCADE_KEYSTORE_BASE64` (the keystore, base64-encoded) and `LOCK_ARCADE_KEYSTORE_PASSWORD`.
  Without them the build still works, but uses a throwaway key and warns about it.
- Locally, put `lock-arcade.jks` and `password.txt` in `signing/` (gitignored). Keep a backup of that folder:
  if the key is lost, the next APK can only be installed after uninstalling the app.

## Build locally

Needs the Android SDK (Android Studio installs it) and JDK 17+.

```
gradle wrapper          # once, to generate ./gradlew
./gradlew :core:engine:test :games:stack:test :games:hop:test :games:dash:test :games:starfighter:test \n  :games:circuit:test :games:tally:test :games:putt:test :games:snake:test :games:bricks:test :games:dodge:test   # JVM-only, fast
./gradlew :app:installDebug
```

Then open the app, grant "draw over other apps", and turn it on.

## Notes

- The service holds a low-priority foreground notification; Android requires it to listen for screen-on.
- Games only launch while the keyguard is locked, and "Unlock" dismisses the game and asks for your PIN/fingerprint as normal. It does not bypass your secure lock.
- Some manufacturers (Xiaomi, Oppo, Samsung battery settings) kill background services; exempt the app from battery optimisation.
