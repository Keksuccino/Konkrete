# Migrating Just Zoom to Persephone

For the agent that later replaces Konkrete and Just Zoom's own copies of the config system with Persephone. Persephone's config system started as a copy of the one in Just Zoom, so most of it still has
the same names. This document only covers what code and Javadoc don't show.

- Just Zoom paths are relative to `common/src/main/java/de/keksuccino/justzoom/` and match commit `a74f0df` of `justzoom-26.4.0`.
- Persephone classes are relative to `de.keksuccino.persephone`.
- **Everything that Just Zoom can do today has to keep working**, including all existing config files.

## Dependency

- Replace Konkrete with Persephone in `gradle.properties` (`konkrete_version`), `build.gradle` (root, `common`, `fabric`, `neoforge`), `fabric.mod.json`, `neoforge.mods.toml` and `mod_upload_config.json`.
  The mod ID is `persephone`. No Java class of Just Zoom uses Konkrete, so nothing else depends on it.
- Servers with Just Zoom need Persephone too, because `ServerOptions` uses the config system there.

## Replacements

| Just Zoom | Persephone |
| --- | --- |
| `util/config/JsonConfig`, `ConfigSection`, `ConfigValue`, `LegacyConfigReader` | Same names in `config` |
| `util/config/gui/ConfigScreen`, `ConfigSlider` | Same names in `config.gui` |
| `ConfigScreen#addButtonOption` (not used by `OptionsScreen`) | `addWidgetOption`, which works with every widget |
| `KeybindSetting` with a mouse wheel function as last parameter | `KeybindSetting` without it, see "Mouse wheel keybinds" |
| `util/GameDirectoryUtils#getGameDirectory` | `Services.PLATFORM.getGameDirectory().toFile()` of Persephone. Nothing uses the other methods of the class. |

Then delete the whole package `util/config`, `GameDirectoryUtils` and their tests `JsonConfigTest`, `ConfigScreenTest` and `ConfigSliderTest`. Persephone has the same tests.

`Options`, `ServerOptions`, `PersistenceData` and `OptionsScreen` only need other imports, apart from the mouse wheel. Never change the names of sections and options or the paths of the files.

## Mouse wheel keybinds

Persephone's `ConfigScreen` only knows real keys and mouse buttons. The fake keys for the mouse wheel belong to Just Zoom (`KeyMappings#getMouseWheelKey`), so `OptionsScreen` has to accept them itself,
in the same way as `MixinMouseHandler#wrap_mouseScrolled_in_onScroll_JustZoom` already does it for Minecraft's own keybind screen:

```java
/** Persephone's config screen only knows real keys and mouse buttons, so the fake keys for the mouse wheel have to get set here. */
@Override
public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
    if (this.waitingForKeybind != null && KeyMappings.isZoomAdjustment(this.waitingForKeybind.keyMapping()) && KeyMappings.hasMouseWheelDirection(deltaY)) {
        Services.PLATFORM.setKeyMappingKey(this.waitingForKeybind.keyMapping(), KeyMappings.getMouseWheelKey(deltaY));
        this.afterKeybindChanged();
        return true;
    }
    return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
}
```

- `ZOOM_IN_KEYBIND` and `ZOOM_OUT_KEYBIND` lose their last parameter `KeyMappings::getMouseWheelKey`.
- Scrolling still does nothing special while one of the other two keybinds waits for a key.
- Both screens have to be checked: set the zoom keybinds to the wheel, to a normal key and back, and scroll through the options while no keybind is waiting.

## Different behavior

- **Texts:** The buttons and tooltips use Persephone's own texts, so `justzoom.options.toggle.enabled`, `justzoom.options.toggle.disabled` and `justzoom.options.keybind.duplicate_desc` can go in all
  languages. Some of them look a bit different: "Enabled" and "Disabled" in Japanese and Chinese, the hint about keys that are used twice in Japanese, Korean and Turkish, and percentages have a space
  in German and French and the sign in front in Turkish.
- **Reset buttons** also call the callbacks of sliders and input fields, so resetting one of the zoom factors shows the zoom preview for a moment, like moving the slider does.
- **Damaged config files** get a backup next to them before Persephone replaces them.
- **Options file:** `Options` and `ServerOptions` still share `config.json`. That works, because every `JsonConfig` only writes its own changes and keeps everything else in the file.
- Keep `JsonConfig` as base class. `ModOptions` would write limited values back into the file, while Just Zoom only limits them when it uses them (`Options#normalizeZoomFactorPercentage` and the methods
  next to it).

## Stays in Just Zoom

- The preview that fades the options screen while a zoom slider moves, with `MixinMenuTabBar`, `MixinMenuTabButton` and `MixinEditBox`. Persephone's screen uses the same widgets of Minecraft, and
  `beforeBuildTabs`, `shouldRenderFooterSeparator`, `isTabSelected` and the callbacks of the sliders are still there.
- `KeyMappings`, `MixinMouseHandler` and `AccessorMixinKeyBindsScreen`.
- The networking for `ZoomRulesPayload`. Players and servers with other versions of Just Zoom must still understand each other, and Persephone's channels have another format.
- Its own `Services`, because Persephone has no counterpart for `hasBuiltInModList`.
- Its own `OffscreenTestClient`, because it can stop the game at the title screen. `offscreen_client.sh` also has to set `PERSEPHONE_TEST_OFFSCREEN=true`. Both mods then change the game window with their
  own mixins, which wasn't tested together yet.
