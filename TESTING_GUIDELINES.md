# Testing Guidelines

## Staying off the screen

Tests must never get in the way of the user. No test, unit test or in-game test, may open a window, put an icon in the Dock,
take the window focus, move or lock the mouse cursor, play audible sound or open anything in the browser.

- **Unit tests** run headless: the root `build.gradle` gives every `Test` task `java.awt.headless=true` and `apple.awt.UIElement=true`.
  Without headless mode, macOS puts the test JVM in the Dock as soon as a test loads AWT (fonts, images). Never remove these properties,
  and never start SDL, Swing or anything else that opens a window from a unit test. `testing/TestEnvironmentTest` checks both properties.
- **In-game tests** only run in off-screen test clients, see below. Never launch a normal client (`runClient`) for testing.
- To check a new kind of test, watch `lsappinfo list` while it runs. No process of the test may show up there with `type="Foreground"`,
  which is what gets a Dock icon, and `lsappinfo front` must never switch to it.

## Off-screen test clients

Test clients must never show their window on screen, take focus away from the user or touch the mouse cursor. Persephone has a dev-only
off-screen mode for that, so always launch test clients through `offscreen_client.sh`:

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh fabric
JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh neoforge
```

- The script runs the loader's client task (`runClient`, or `Client` for Forge) with the `PERSEPHONE_TEST_OFFSCREEN=true` environment variable.
  Extra arguments get passed on to Gradle.
- By default the client uses the `run_client` game directory. To test with a separate, clean game instance, set `PERSEPHONE_TEST_RUN_DIR`
  to a folder name in the project root, for example `PERSEPHONE_TEST_RUN_DIR=run_client_test`. The script passes it to the loader build
  scripts as the `persephone_client_run_dir` Gradle property. Git ignores `run_client_*` folders.
- Persephone is a library, so a dev client alone only shows that it loads and that its mixins apply. To test it together with a mod that
  uses it, put the release jar of that mod into the `mods` folder of a separate game directory (`PERSEPHONE_TEST_RUN_DIR`),
  so the build scripts stay untouched. Mods with their own off-screen mode only use it when their own environment variable is set too, so set that one as well.
- Off-screen clients of the same game directory run one at a time, guarded by a lock in the game directory, because they would
  overwrite each other's config backups and game files. The script compiles the loader before waiting for the lock.
- For (Neo)Forge, it sets `earlyWindowControl = false` in `<game directory>/config/fml.toml` for the run.
  The early loading window opens before any mod code runs, so the FML config is the only way to keep it closed.
- It sets `soundCategory_master:0.0` in `<game directory>/options.txt` for the run, so test clients stay silent.
- It also sets `onboardAccessibility:false` there, so a new game instance opens the title screen instead of the accessibility
  onboarding screen, which would wait for input.
- All of these files get restored when the script exits.
- The root `build.gradle` sets the environment variable `CI` for the game. With it, both loaders only print errors that happen while the game starts, instead of opening a window with them.
  Never set it for the whole Gradle build, because NeoGradle behaves differently then.
- The game log contains `[PERSEPHONE] Off-screen test client mode is active!` when the mode works.

### How it works

- `window/OffscreenTestClient` reads the environment variable. The mode only works in a development environment.
- `MixinRenderSystem` makes SDL run the game as macOS background app, so it gets no Dock icon and can't get activated.
- Minecraft creates its window hidden and shows it in `Window#show()` once the game is set up. `MixinWindow` skips the `SDL_ShowWindow`
  call there, and keeps the window windowed, because SDL shows fullscreen windows.
- On NeoForge, `MixinEarlyWindowHandoff` (neoforge module) keeps the game window hidden too. NeoForge shows it earlier, in
  `EarlyWindowHandoff#completeWindowHandoff`, after the early loading window handed over to Minecraft (also when there is no early loading window).
  `Window#show()` still runs on NeoForge afterwards, so both hooks are needed.
- `MixinInputConstants` skips the game's mouse grab and release. SDL would move the real cursor even for the hidden window,
  for example when a test enters or leaves a world.
- `file/FileOpener` and `web/LinkOpener` only log what they would open (`Off-screen test client mode: Skipped opening ...`).
- `file/NativeFileDialog` only logs that it skipped the dialog, and acts as if the user cancelled it.
- `MixinCursorType` and `MixinMouseHandler` keep the real mouse cursor as it is, so it never changes its look or gets hidden. The game still remembers which cursor it selected, so tests can check it
  with `window/cursor/MouseCursors#getActive`.

### Writing in-game tests

- The game still renders into its render targets, so screenshots (`Screenshot.grab()`, `Screenshot.takeScreenshot()`) work as usual.
- The hidden window gets no input from the OS. Simulate input through the game's real input handlers instead,
  for example `KeyboardHandler#keyPress` with the key of the `KeyMapping` you want to trigger, or
  `MouseHandler#onButton(handle, new MouseButtonInfo(button, 0), 1 or 0)` with SDL button numbers (1 is left, 3 is right).
  Mouse positions are window coordinates (GUI coordinates times `Window#getScreenWidth()` divided by `#getGuiScaledWidth()`).
- Mouse moves and drags only reach the screen while `Minecraft#isWindowActive()` is true (`MouseHandler#onMove` and
  `#handleAccumulatedMovement` check it). It reads `Window#isFocused()`, which starts as `true` and only changes through focus events
  of the window, so simulated moves and drags work as they are. If a test sees them ignored, check `isWindowActive()` first.
  Mouse buttons and scrolling don't depend on it.
- The game still keeps track of the mouse being grabbed or released, only the real cursor stays untouched.
  Never call window or cursor functions of SDL from test code (showing, raising or focusing the window, moving the cursor).
- There is no window to close, so test code has to call `Minecraft#stop()` when it's done. If a run hangs, stop its Gradle process.

## HUD tests

The HUD API (`de.keksuccino.persephone.hud`) has to know which code of Minecraft draws which part of the HUD. `hud/weave/VanillaHudMap` contains that, and the tests in `hud/check` compare it with the real game. They read the
class files of Minecraft, of NeoForge and of Fabric API, so they need no running game and only take about two seconds:

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 25) sh gradlew :fabric:test --tests 'de.keksuccino.persephone.hud.*'
```

They fail if Minecraft or a loader added, removed, renamed or changed something in the HUD. The message tells what it is and what to do. The state they compare with is in `fabric/src/test/resources/hud`.

**After an update of Minecraft, NeoForge or Fabric API:**

1. Change the versions in `gradle.properties`.
2. Run `sh gradlew :fabric:hudReport`. It shows everything that is different in the HUD, and already works while the mod doesn't compile.
3. Fix the mixins and `VanillaHudMap` until the mod compiles. New parts also need a constant in `VanillaHudParts`, a place in `UsualPlaces`, and a name in all language files.
4. Run the HUD tests. Everything except for the comparison with the old state has to pass now.
5. Run `sh gradlew :fabric:updateHudSnapshots`. Never do this earlier, because it accepts everything as it is.

**In the game:**

- The debug option `persephone:hud_parts` (F3 + F6) draws a frame around every part. If a part is missing there, or has the wrong size, its entry in the map is wrong.
- The log has a warning if Minecraft draws something in the HUD that isn't in the map.
- `-Dpersephone.hud.markers=false` turns off the changes that Persephone makes to the classes of mods. If a problem with another mod is still there, it has nothing to do with them.
- Test changes of the rendering with Sodium, Iris, ImmediatelyFast and Gnetum. All four replace parts of the GUI rendering, and Gnetum even draws the HUD at another time.
