# Minecraft 26.4 Overview

What changed from Minecraft 26.3 to 26.4 for mod code, and what to use now instead of the 26.3 way.
It focuses on the areas Keksuccino's mods use most (rendering, textures, GUI, input, window, build setup).
It is no complete changelog: about 2200 of 7500 Minecraft source files changed.

The full sources are in `.MINECRAFT_SOURCES/26.4/` (`minecraft/fabric`, `minecraft/neoforge`, and Sodium 0.9.4 and Iris 1.12.4 in `libraries`).
Diff them against `.MINECRAFT_SOURCES/26.3/` to check anything that isn't covered here.

## Build setup

| | 26.3 | 26.4 |
| --- | --- | --- |
| Minecraft | `26.3` | `26.4` (Java 25, like 26.3) |
| Gradle | 9.7.1 | 9.9.4 (Loom 1.20 needs at least 9.9) |
| Fabric Loom | 1.18.2 | 1.20.1 |
| Fabric Loader | 0.19.5 | 0.20.1 (Fabric API needs at least 0.20.0) |
| Fabric API | 0.160.7+26.3 | 0.169.3+26.4 |
| Mod Menu | 21.0.0-beta.1 | 22.0.0-rc.1 |
| NeoForge | 26.3.0.4-beta | 26.4.0.19-beta |
| FML (`loaderVersion` in `neoforge.mods.toml`) | 12 | 13 |
| NeoGradle | 7.1.39 | 7.1.39 |
| Mixin (`net.fabricmc:sponge-mixin`) | 0.17.3+mixin.0.8.7 | 0.17.5+mixin.0.8.7 (both loaders ship it) |
| MixinExtras | 0.5.4 | 0.5.5 (both loaders ship it) |
| ASM | 9.10.1 on both loaders | 9.10.1 on Fabric, 9.11 on NeoForge |
| Resource pack format (`pack.mcmeta`) | 97.1 | 104.0 |
| Data pack format | 121.0 | 129.0 |

- Fabric API removed no modules. It added `fabric-advancement-api-v1` and `fabric-mod-protocol-api-v1`.
- LWJGL and JNA now come as Mojang builds (`3.4.3-mojang`, `5.19.1-mojang`). Nothing changes for mod code.

## Textures

The texture classes are gone: `AbstractTexture`, `SimpleTexture`, `DynamicTexture`, `ReloadableTexture`, `MipmappedTexture`,
`CubeMapTexture`, `TickableTexture` and `Dumpable`. The `TextureManager` now keeps a `TextureProvider` for every location:

- `TextureProvider<Resources, Handle>` loads a texture (`prepareState`, `createTexture`) and frees it again (`releaseTexture`).
- `TextureHandle` is what you draw with: `textureView()` and `sampler()`.
- `TextureResources` is the usual handle: a record of `GpuTexture`, `GpuTextureView` and `GpuSampler`, which you `close()` yourself.

| 26.3 | 26.4 |
| --- | --- |
| `textureManager.register(id, texture)` | `textureManager.registerProvider(id, provider)`. It releases the old provider of the location. |
| `new DynamicTexture(label, image)` + `register` | `TextureResources res = TextureResources.from2dImage(label, image)` and `registerProvider(id, new ExternalTextureProvider(res))` |
| `dynamicTexture.setPixels(image)` + `upload()` | `image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), res.texture())` (same size only), or a new `TextureResources` |
| `SimpleTexture` (texture from a resource pack) | Nothing to do: `getTexture(id)` registers `TextureProvider2d.INSTANCE` for unknown locations. Register it yourself to load it early (see `TitleScreen`). |
| `MipmappedTexture` / `CubeMapTexture` | `TextureProviderMipped2d(mipLevels)` / `CubemapTextureProvider` |
| `getTexture(id).getTextureView()` / `.getSampler()` | `getTexture(id).textureView()` / `.sampler()` |
| `textureManager.release(id)` | Unchanged |

- **Ownership changed.** A texture given to `register` belonged to the `TextureManager`, which closed it.
  `ExternalTextureProvider.releaseTexture` does nothing, so whoever created the `TextureResources` closes them:
  `textureManager.release(id)` and then `res.close()` (see `MapTextureManager.MapInstance#close` and `SkinTextureDownloader`).
- `TextureResources.from2dImage` copies the image to the GPU and doesn't keep it, so close the `NativeImage` afterwards
  (vanilla does `try (image) { ... }`). A `DynamicTexture` kept its image.
- `from2dImage(label, image)` uses a repeating, nearest-filtered sampler. Pass a sampler from `RenderSystem.getSamplerCache()` for others.
- Persephone: `RenderUtils.register(String, AbstractTexture)` is now `RenderUtils.register(String, TextureProvider<?, ?>)`.

## Render pipelines

- `com.mojang.renderpearl.api.pipeline.RenderPipeline` moved to `com.mojang.blaze3d.pipeline.RenderPipeline`, together with a new `PipelineBuilder`,
  `GlslCompiler` and `ShaderSource`. `RenderPipeline.builder(snippets...)` and `RenderPipeline.Snippet` work like before.
- `VertexFormat` and `VertexFormatElement` moved from `com.mojang.renderpearl.api.vertex` to `com.mojang.blaze3d.vertex`.
- `net.minecraft.client.renderer.RenderPipelines` moved to `net.minecraft.client.renderer.pipeline.RenderPipelines`. Only 17 of its
  102 `RenderPipeline` constants are left. The others get built from a variant through factory methods like `RenderPipelines.gui(new GuiParameters(variant))`
  and `RenderPipelines.text(...)`, with the variants in `net.minecraft.client.renderer.pipeline.variant`.
- `RenderSystem.getCompiledPipelineNullable(pipeline)` also takes a `RenderPassLayout.Subpass` now. `ScissorState` is gone.

### GUI drawing

`GuiGraphicsExtractor` methods (`blit`, `blitSprite`, `fill`, ...) take a `net.minecraft.client.gui.GuiPipeline` instead of a `RenderPipeline`:

| 26.3 (`RenderPipelines.`) | 26.4 (`GuiPipeline.`) |
| --- | --- |
| `GUI` | `DEFAULT` |
| `GUI_TEXTURED` | `TEXTURED` |
| `GUI_TEXTURED_PREMULTIPLIED_ALPHA` | `TEXTURED_PREMULTIPLIED_ALPHA` |
| `GUI_OPAQUE_TEXTURED_BACKGROUND` | `OPAQUE_TEXTURED_BACKGROUND` |
| `GUI_INVERT` | `INVERT` |
| `GUI_TEXT_HIGHLIGHT` | `TEXT_HIGHLIGHT` |
| `GUI_NAUSEA_OVERLAY` | `NAUSEA_OVERLAY` |
| `GUI_TEXT` / `GUI_TEXT_GRAYSCALE` | `TEXT` / `TEXT_GRAYSCALE` |

- New: `VIGNETTE`, `CROSSHAIR`, `MOJANG_LOGO` and `END_PORTAL`.
- Custom pipelines: `GuiPipeline.of(() -> myRenderPipeline)` or `GuiPipeline.of(guiRenderPipelineVariant)`. Create each `GuiPipeline` once
  and keep it in a constant: it builds its pipeline lazily and caches it, and its creation order is its sort key.

## GUI

### Render methods lost their mouse and partial tick parameters

| 26.3 | 26.4 |
| --- | --- |
| `Renderable#extractRenderState(graphics, mouseX, mouseY, a)` | `extractRenderState(graphics)` |
| `AbstractWidget#extractWidgetRenderState(graphics, mouseX, mouseY, a)` | `extractWidgetRenderState(graphics)` |
| `Screen#extractBackground(graphics, mouseX, mouseY, a)` / `extractPanorama(graphics, a)` | `extractBackground(graphics)` / `extractPanorama(graphics)` |
| `Overlay#extractRenderState(graphics, mouseX, mouseY, a)` | `extractRenderState(graphics)` |
| `AbstractSelectionList#extractListItems` / `extractItem(graphics, mouseX, mouseY, a, entry)` | `extractListItems(graphics)` / `extractItem(graphics, entry)` |
| `Entry#extractContent(graphics, mouseX, mouseY, hovered, a)` | `extractContent(graphics, hovered)` |
| `AbstractWidget#extractTooltipForNextRenderPass(graphics, mouseX, mouseY)` | `extractTooltipForNextRenderPass(graphics)` |
| `GuiGraphicsExtractor#extractDeferredElements(mouseX, mouseY, a)` | `extractDeferredElements()` |

- Read them from the graphics instead: `graphics.mouseX()`, `graphics.mouseY()`, `graphics.partialTicks()` and `graphics.deltaTracker()`.
- `mouseX()` and `mouseY()` return `-1` inside `graphics.extractWithoutMouse(runnable)`, so nothing in there shows a hover state.
  Code that checks the mouse itself (instead of `isHovered()`) must handle `-1`.

### New update step

- New interface `net.minecraft.client.gui.components.Updatable` with `update(DeltaTracker)`. `Screen`, `Overlay`, `AbstractSelectionList`
  and the HUD implement it.
- `Gui#update()` is now `Gui#update(DeltaTracker)`. It updates the HUD, the overlay and the screen once per frame, before they get extracted.
  Put per-frame state changes (animations, scrolling) into `update`, and keep `extractRenderState` for drawing.

### Widgets and screens

- `AbstractWidget.visible` is `protected` now: use `isVisible()` and `setVisible(...)`. `EditBox` lost its own versions of both.
- `AbstractWidget#isHoveredOrFocused()` is now `isHighlighted()`. New: `onStopHovering()`.
- `narrationPriority()` is now `narrationPriority(NarrationTrigger)`.
- `Button.builder(...)` returns a self-typed `Button.Builder<?>`, so subclasses can extend the builder.
- `EditBox`: new `setMaxWidth(int)` and `setCanChangeValue(boolean)`.
- `Screen#addRenderableOnly` is gone. Draw such elements in `extractRenderState`, or add them with `addRenderableWidget`.
- `Screen.INWORLD_HEADER_SEPARATOR` and `INWORLD_FOOTER_SEPARATOR` are gone. `MENU_LIST_BACKGROUND` and `INWORLD_MENU_LIST_BACKGROUND`
  are in `Screen` now (`INWORLD_MENU_LIST_BACKGROUND` was in `AbstractSelectionList`).
- `TextFieldHelper` is gone. The sign editor uses `EditBox`es now.
- `Gui#setScreen` sets the last input type to `MOUSE` (was `NONE`) when no screen was open, and only clears the old screen's focus when its
  input was captured.

## Input

- `MouseHandler#xpos()` and `#ypos()` are gone. Use `mouseHandler.getScaledXPos(window)` / `getScaledYPos(window)` for GUI coordinates
  (the same math as `xpos * guiScaledWidth / screenWidth`), or the static `MouseHandler.getScaledXPos(window, x)` for your own window coordinates.
- `MouseHandler#isLeftPressed()`, `isMiddlePressed()` and `isRightPressed()` are gone. Track the buttons yourself through `MouseHandler#onButton`
  (like Persephone's `MouseInput`), or read the key mappings (`options.keyAttack.isDown()`).
- `MouseButtonInfo` got `isLeftMouse()`, `isMiddleMouse()`, `isRightMouse()`, `isMouse4()` and `isMouse5()` (SDL button numbers 1 to 5).
- `MouseHandler#onDrop(handle, paths)` is now `onDrop(paths)`.
- New `InputType.KEYBOARD_SELECTION`. While the last input type is a keyboard one, `MouseHandler#onInputTypeChanged` hides the cursor
  through SDL. Moving the mouse more than 7 GUI pixels in a screen, clicking or scrolling switches back to `MOUSE`.
- `Options.keySocialInteractions` is now `keyOtherPlayers`. New: `keyRepeatRecipeOrTrade`.

## Window

- Minecraft creates the game window **hidden** now (`SDL_WINDOW_HIDDEN` is in the creation flags, 8232 instead of 8224) and shows it
  in the new `Window#show()`, which `Minecraft#showWindow()` calls in the `Minecraft` constructor.
- NeoForge also shows the window earlier, in `EarlyWindowHandoff#completeWindowHandoff`, and `Window#show()` still runs afterwards.
- Off-screen test clients: adding `SDL_WINDOW_HIDDEN` in `Window#createWindow` does nothing anymore. Skip `SDL_ShowWindow` in `Window#show()`
  instead (and in `completeWindowHandoff` on NeoForge). See `MixinWindow` and `MixinEarlyWindowHandoff` in Persephone.
- `Window` has only one constructor left (the one with `maximumSize`). New: `isWayland()`, `show()`.

## Other moves and removals

- `Mth.clamp(...)` is gone. Use Java's `Math.clamp(...)`. **Careful:** `Math.clamp` throws an `IllegalArgumentException` when `min > max`,
  `Mth.clamp` didn't, and `Math.clamp(long, int, int)` returns an `int`.
- `SharedConstants.IS_RUNNING_IN_IDE` is now `net.minecraft.util.DevUtil.IS_RUNNING_IN_IDE`.
- `SoundType` is gone. Blocks use `BlockSoundSet` and the constants in `BlockSoundSets` (`net.minecraft.world.level.block.sounds`),
  for example `.sound(BlockSoundSets.STONE)`.
- `Crypt` and `CryptException` are gone. The crypto code is in `net.minecraft.util.crypto` now.
- `SharedSuggestionProvider` and the `net.minecraft.commands.synchronization` package are gone. Command suggestions are in
  `net.minecraft.commands.suggestions` now (`SuggestionProviders`, `CustomSuggestion`, ...).
- `net.minecraft.core.dispenser` got reorganized (12 classes removed, 27 added).
- `NativeImage#writeToGpuTexture(CommandEncoder, GpuTexture)` uploads an image into an existing texture.

## NeoForge

- The GUI layer API got renamed after the HUD:
  `RenderGuiEvent` → `RenderHudEvent`, `RenderGuiLayerEvent` → `RenderHudLayerEvent`, `RegisterGuiLayersEvent` → `RegisterHudLayersEvent`,
  `CustomizeGuiOverlayEvent` → `CustomizeHudOverlayEvent`, `GuiLayer` / `GuiLayerManager` / `VanillaGuiLayers` → `HudLayer` / `HudLayerManager` / `VanillaHudLayers`.
  Apart from the names, they have the same members, and `VanillaHudLayers` has the same layer IDs as `VanillaGuiLayers`.
- The HUD events have no `getPartialTick()` anymore (it returned the `DeltaTracker`). Use `event.getGuiGraphics().deltaTracker()`.
- Gone: `RegisterMenuScreensEvent`, `RegisterParticleProvidersEvent`, `RegisterSpriteSourcesEvent`, `RegisterItemModelsEvent` and other
  client registration events, `PipelineModifiers`/`RegisterPipelineModifiersEvent`, the `client.stencil` package, `FluidType`,
  `DeferredSoundType` and `DataPackRegistryEvent`. New: client registries (`net.neoforged.neoforge.client.registries`),
  `RenderPipelineManager`, `NewDatapackRegistryEvent`, `ExtendedFluidProperties`, `ButtonBuilderExtension` and many other `...Extension` interfaces.
  Check the 26.4 NeoForge jar for the replacement of anything you used.
- `NeoForgeCommonConfig` and `NeoForgeServerConfig` are gone. There are `NeoForgeLocalConfig` and `NeoForgeSyncedConfig` now.

## Sodium and Iris

- Sodium `mc26.4-0.9.4` and Iris `1.12.4+26.4` are out. Their sources are in `.MINECRAFT_SOURCES/26.4/libraries`.
- Neither mixes into `Gui`, `MouseHandler`, `KeyMapping`, `Window`, `InputConstants` or NeoForge's `EarlyWindowHandoff`.
  Both inject into `Minecraft#<init>` and `RenderSystem`, at other points than Persephone.
