# Migrating FancyMenu to Persephone

For the agent that later replaces Konkrete and FancyMenu's own utility classes with Persephone. This document only covers what code and Javadoc
don't show: what replaces what, where the results differ, what has to stay in FancyMenu, and known FancyMenu bugs in the affected code.

- FancyMenu paths are relative to `common/src/main/java/de/keksuccino/fancymenu/` and match commit `b4dcdb748` of `fancymenu-26.4.0`.
- Persephone classes are relative to `de.keksuccino.persephone`.

**Adding a part:** Add one `##` section per Persephone package, with the same subsections as below. Leave out subsections without content.
Name classes and methods instead of line numbers, and only add points that were checked in the code. Everything that affects all parts goes to "General".

## General

- Konkrete is declared in `gradle.properties`, `build.gradle` (root, `common`, `fabric`, `neoforge`), `fabric.mod.json`, `neoforge.mods.toml` and
  `mod_upload_config.json`. The new mod ID is `persephone`.
- Changing the import from `de.keksuccino.konkrete` to `de.keksuccino.persephone` is not enough. Most classes were reworked, renamed or moved.
- `file.FileOpener` and `web.LinkOpener` only stay silent in test clients if `PERSEPHONE_TEST_OFFSCREEN` is set. FancyMenu's `offscreen_client.sh` has to set it together with
  `FANCYMENU_TEST_OFFSCREEN`, otherwise tests open files and links on the real screen. Both mods then change the game window with their own mixins, which wasn't tested together yet.

## `file`

All methods take a `Path` instead of a `File` or `String`, and most of them throw an `IOException` instead of only logging it.

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| Konkrete `FileUtils#writeTextToFile(file, false, text)`, `util/file/FileUtils#writeTextToFileAtomically` | `FileUtils.writeText` |
| `FileUtils#readTextLinesFrom` | `FileUtils.readLines`, or `readText` where the lines only get joined again (all JSON files) |
| `FileUtils#createDirectory` | `FileUtils.createDirectoryQuietly` |
| Konkrete `FileUtils#generateAvailableFilename(dir, name, "txt")` | `FileUtils.findAvailableFile(dir.resolve(name + ".txt"))`, which returns the whole path |
| Konkrete `FileUtils#getFiles` | `FileFinder.listEntries` |
| `FileUtils#openFile`, `#openSafely`, `#requireOpenable` | `FileOpener.open`, but see "Opening files" below |
| `util/file/FileTypeRules`, `util/file/ConfinedPathResolver` | Same names and same results |
| `GameDirectoryUtils#getGameDirectory` | `MinecraftDirectories.getGameDirectory` |
| `DotMinecraftUtils#getMinecraftDirectory` | `MinecraftDirectories.getDefaultMinecraftDirectory` |
| `CustomGuiHandler#deserializeLegacyGuis` (renaming the old directory), `LegacyHandler#renameToBackup` | `FileBackups.moveToBackup` |
| `LayoutHandler#convertLegacyDisabledLayouts` (`copyFile`, then `delete`) | `FileUtils.move` |
| `AbstractFileBrowserWindowBody#copyDroppedFilesIntoDirectory` | `FileUtils.copy(file, target, FileConflictStrategy.RENAME, null, null)`, which returns the path of the copy |
| The directory watcher of `AbstractFileBrowserWindowBody` | `DirectoryWatcher` |
| Extension checks like `getFileExtension(path).toLowerCase()` in `FileType` or `endsWith(".json")` in `UIThemes` | `PathUtils.hasExtension` |
| `AtomicVariableDatabase` | `FileUtils.readText`, `FileUtils.writeText` |
| `ProfileFiles#measureSize`, `#copyDirectoryContent` | `FileUtils.getSize`, `FileUtils.copy` |
| `ProfileTaskProgress` | `FileTaskProgress` |
| `ProfileArchive#write`, `#extract`, `#readMetadata` | `ZipUtils.zipContent`, `unzip`, `readEntryAsText` |
| `ExtractZipFileAction#extractZip` | `ZipUtils.unzip`, but see below |
| `ProfileStorage#writeMetadata`, `ProfileIconProcessor#writeIcon` | `FileUtils.writeText`, `FileUtils.write` |
| `FFMPEGDownloader#extractZip`, `#computeZipUncompressedSize`, `#activateInstall` | `ZipUtils.unzip`, `ZipUtils.getUnpackedSize`, `FileUtils.replaceDirectory` |
| `FFMPEGDownloader#findBinary`, `#ensureExecutable`, `#formatBytes` | `FileFinder.findFile`, `FileUtils.setExecutable`, `FileUtils.formatSize` |
| `FileMd5Placeholder` (hashing) | `HashAlgorithm.MD5.hash(file)`, gives the same hashes |
| `LocalLevelCache.FileState` | `FileSnapshot`. It is never NULL, missing files have their own state. |
| `Mp4Video#writeInputStreamToTempFile` | `TempPath.copyOf` |
| `StreamSource#createFile`, `AnimatedImageFileSource#copyToTempFile` | `TempPath.openChannel` |
| `VideoPreviewWorld#create` (shutdown hook) | `TempPath.deleteOnExit` |
| `RinkuVideoManager#extractResourceInternal` | `FileUtils.extractResource(FancyMenu.class, path, target, false)` |

Delete `ConfinedPathResolverTest`, `FileTypeRulesTest`, `FileUtilsTest` and `AtomicVariableDatabaseTest` together with their classes. `SafeFileAccessTest`
stays, because it also tests the safety rules of FancyMenu.
The methods of `DotMinecraftUtils` that aren't mentioned in this section have no callers outside of it.

### Different behavior

**Can break things:**

- **Opening files:** Keep `openSafely` as a small wrapper around `FileOpener.open`. It has to add the real path to `RecentlyOpenedPaths` first, otherwise
  `ProtectedGameFiles` doesn't protect it from getting replaced while the system opens it. It also has to turn the `UnsafeFileException` into a
  `SafetyBlockedException`, which the callers and the message for the user need.
- **Variables:** Never use `readTextOrDefault` for `user_variables.db`. `VariableStore` has to know if the file is missing (`NoSuchFileException`) or can't get
  read.
- **`projectRealPath`:** `ProtectedGameFiles.Root#capture` uses this method of `ConfinedPathResolver`, which isn't public in Persephone. The entries exist
  there, so `entry.toRealPath()` gives the same.
- **Links in profiles:** `FileUtils.copy` copies links, `copyDirectoryContent` leaves them out. On Windows, most users can't create links, so copying would
  fail. Reject links in the filter.
- **Profile archives:** `ZipUtils.unzip` throws a `ZipException` for everything, but `ProfileActions#showError` needs `InvalidProfileArchiveException` and
  `NotEnoughSpaceException`. Compare `ZipUtils.getUnpackedSize` with `FileUtils.getUsableSpace` first and convert the rest. Also check for the metadata file
  first, `unzip` doesn't need one.
- **Profiles in profiles:** Use `ProfileArchive#isSkippedEntry` as filter for `unzip`. The names it gets always have `/` as separator, but can still start with
  `./`.
- **`ExtractZipFileAction`:** Check all names of `ZipUtils.listEntries` with `resolveRelativeChild(name).requireCreateAccess()` before calling `unzip`, not in
  its filter. `unzip` would turn the `SafetyBlockedException` into a `ZipException`, so the user would get no message. Leave out names with a `:`, like the
  action does now.
- **Progress:** `copy`, `move`, `delete`, `zip` and `unzip` add the total size on their own. Remove `setTotalBytes` from `ProfileTasks#copyProfile`, otherwise
  it counts twice.
- **FFmpeg progress:** `FileTaskProgress` has no listener, but `FFMPEGDownloader#extractZip` creates a snapshot for every buffer. Something has to read the
  progress regularly instead, and cancelling the download has to call `requestCancel`.
- **Linked directories:** `FileFinder.findFiles` never goes into linked subdirectories. `LayoutHandler#collectLayoutsInDirectory` does, so keep it, otherwise
  layouts in linked directories disappear.
- **Order:** `FileFinder` sorts `2.png` before `10.png` and ignores case. Keep the old order where it has a meaning: the primary font in
  `SmoothFontManager#listFontFiles`, and which file wins in `CustomLocalizationLoader`. In `ExternalTextureSlideshowRenderer`, it changes the order of existing
  slideshows from `1, 10, 2` to `1, 2, 10`.
- **Temp directory:** `FileUtils.clearDirectory` can replace the deleting in `FancyMenu.TEMP_DATA_DIR`, but it stops with an exception at the first file it
  can't delete. Only log it, a locked file must not prevent FancyMenu from loading.

**Smaller differences:**

- Every write waits for the drive, which takes a few milliseconds. `BrowserAudioSettings#setVolume` and `BrowserVideoSettings#setVolume` save on every move of
  the slider, and `AudioElement#setControllerVolume` on every call. Save there with a delay, or only when the slider gets released.
- Writing keeps links and changes the file they lead to. `writeTextToFileAtomically`, `AtomicVariableDatabase` and `ProfileStorage#moveReplacing` replace the
  link itself.
- Read-only files don't get replaced, writing them throws an `AccessDeniedException`.
- `FileBackups.moveToBackup` always uses a higher number than all existing backups, the old code uses the first free one.
- `DirectoryWatcher` also reports changed files, not only new and deleted ones. The file browser should only reload if the names changed.
- `PathUtils.getExtension(".png")` is empty, with Guava it is `png`.
- `ZipUtils.zipContent` sets no ZIP comment (only `ProfileArchiveTest` checks it) and compresses `fma`, `afma`, `fmp`, `ttf` and `otf` files, which takes a bit
  longer.
- `FmaDecoder#spoolToTempArchive` and `AfmaDecoder#spoolToTempArchive` stop copying when the file gets released. With `TempPath.createFile` and
  `FileUtils.transfer`, that works through `FileTaskProgress#requestCancel`, which throws a `CancellationException` instead of an `IOException`.

### Stays in FancyMenu

- `ProtectedGameFiles`, `RecentlyOpenedPaths`, `LocalSourcePathResolver` and `GameDirectoryActionPathResolver`, on top of Persephone's `ConfinedPathResolver`
  and `FileTypeRules`.
- The planning in `CopyFileAction`, `MoveFileAction` and `DeleteFileAction`. They check every single file with these rules before they change the first one,
  which `FileUtils` can't do.
- All other methods of `GameDirectoryUtils`. They see `/config/x` as path inside the game directory, `PathUtils.getRelativePath` as path on the drive.
- `DotMinecraftUtils#resolveMinecraftPath` for the `.minecraft/` short form.
- All moving and deleting in `ProfileFiles`, with `ProfileStorage#moveReplacing` for `ProfileSwitchJournal`. `FileUtils.move` has no rollback, doesn't replace
  directories with files and copies between drives, and the tests make single steps fail through `ProfileFiles#operationHook`.
- `ProfileUiRendering#formatBytes`, because its units are localized.
- `GlslShaderSourceTransformer#contentIdentity`, which hashes the length of every part as well.
- The hashes of `AfmaPayloadMetricsHelper` and `AfmaStoredPayload`. `AfmaEncodeStandaloneTool` uses them too, so they have to work without Persephone.
- `ReleasableFileInputStream`, `ReleasableZipFile`, `NativeFileDialog` and `HeldDirectoryLocks`.

### FancyMenu bugs

**Fixed by switching to the new classes.** The different results are intended:

- `generateUniqueFileName` puts the number after the extension, so dropping a second `image.png` into the file browser creates `image.png_1`, which is no image
  anymore.
- **Data loss:** `convertLegacyDisabledLayouts` deletes the old layout even if copying it failed.
- `ExtractZipFileAction` doesn't notice damaged files and starts unpacking even if the content doesn't fit on the drive.
- **Data loss:** A single broken character in `user_variables.db` keeps all variables from loading, and the next change overwrites the file. `readText` only
  replaces that character.
- Files for `PropertiesParser` don't load if they start with a byte order mark, which some Windows editors add. Affects layouts and the `properties.txt` of
  slideshows and panoramas.
- `FileTextPlaceholder` and `RandomTextPlaceholder` show nothing if a file isn't valid UTF-8. With `readLines`, only the broken characters are wrong.
- `writeTextToFile` empties the file before writing, so a crash in that moment loses its content. The same goes for the classes that save with `FileWriter` or
  `Files.writeString`: `CheckboxStatesHandler`, `ScrollScreenNormalizerHandler`, `DraggerElementHandler`, `BuddySerializer`, `LevelingManager`,
  `FmDataServerListenerHandler` and `FmDataWelcomeDataHandler`. Use `FileUtils.writeText` there too.

**Need their own fix:**

- **Data loss:** `LayoutHandler#saveLayoutToFile` deletes the old layout before saving. `PropertiesParser#serializeSetToFile` only logs errors, so if saving
  fails, the layout is gone and the editor still reports success. Remove the `delete` and let `serializeSetToFile` throw.
- **Data loss:** `SelectFileAction` and `WriteFileAction` empty an existing file before they write it. `FileUtils.writeStream` and `writeText` keep the old
  content if something fails.
- `GameDirectoryUtils#getPathWithoutGameDirectory` and `AbstractFileBrowserWindowBody#isInRootOrSubOfRoot` only compare the start of the text. With the game
  directory `/games/mc`, `/games/mc-old/config` counts as inside of it and becomes `-old/config`. `PathUtils.getRelativePath` returns NULL for such paths.
- The directory watcher of the file browser ignores `OVERFLOW` events, so it misses changes if many files change at once. `DirectoryWatcher` reports the
  directory itself then.

## `json`

FancyMenu only uses Konkrete's `JsonUtils` in `JsonPlaceholder`. The user decided that the text of this placeholder must not change, because layouts depend on
it. So don't use `JsonUtils.getJsonValueByPath` of Persephone there, see "Stays in FancyMenu".

### Different behavior

**Can break things:**

- **Multiple matches:** For paths that can match multiple things (`[*]`, `..` and filters), Konkrete returns one value with a JSON list. Persephone returns
  every match as its own value, and `JsonPlaceholder#formatJsonToString` joins them with `%n%`. So `$.mods[*].id` would become `a%n%b` instead of
  `["a","b"]`, and the error text instead of `[]` if nothing matches.
- **Objects:** Konkrete returns `{id=a}`, Persephone returns `{"id":"a"}`.
- **`null`:** Konkrete returns nothing, so the placeholder shows its error text. Persephone returns the text `null`.
- **Numbers and quotes:** Konkrete returns `1.23456785E7` for `12345678.5` and removes quotes at the start and end of a text, Persephone doesn't.

### Stays in FancyMenu

- Konkrete's `JaywayJsonPathUtils#getJsonValueByPath(String, String)`. Copy it into FancyMenu, and only replace `printStackTrace` with the logger. The import of
  `JsonPath` is `de.keksuccino.com.jayway.jsonpath.JsonPath`, because Persephone's jar contains the library in the same place as the one of Konkrete. The old
  text can't get rebuilt from the values of Persephone, because they don't show the difference between `1` and `"1"`. Add a test for the old results above.

### FancyMenu bugs

**Need their own fix:**

- `JsonPlaceholder#readLocalJson` reads and parses the file again every time the placeholder gets replaced. Use a `RefreshingCache`, like for
  `FileTextPlaceholder`.

## `math`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| Konkrete `MathUtils` and `util/MathUtils`, which extends it | `MathUtils`. It is final, but has all methods of both. `ProgressBarElement` and `ExternalTextureSlideshowRenderer` also use the class without an import. |
| `MathUtils#getRandomNumberInRange` | `RandomUtils.randomInt` |
| `list.get(getRandomNumberInRange(0, size - 1))` (`SplashTextElement`, `RandomTextPlaceholder`, `ScreenCustomizationLayer`) | `RandomUtils.pick`. Keep the checks for empty lists before it. |
| `isInteger(text)`, `isFloat(text)` and so on, followed by parsing the same text (about 130x) | `MathUtils.parseInt(text, fallback)`, `tryParseInt(text)` and the same for the other types |
| `ShowToastAction#parseInteger`, `#parseLong` | `MathUtils.parseInt`, `parseLong` with fallback, min and max. Trim the text first. |
| `ManageSchedulerSettingsScreen#parseLongInput` | `MathUtils.tryParseLong`. Trim the text first. |
| `LegacyOverlayOptions#parseFloat`, `ScrollScrollAreaAction#parsePosition`, `NbtNumericValueFormatter#parseOptionalScale` | `MathUtils.tryParseFloat`, `tryParseDouble` |
| `GlobalCustomizationHandler#parseLabelScale`, `NbtNumericValueFormatter#parseScale`, `VariableLists#parseNumber` | `MathUtils.parseFloat`, `parseDouble` with fallback (`Double.NaN` for `VariableLists`) |
| `finiteOr` in `FireflyDecorationOverlay`, `LeavesDecorationOverlay` and `StringLightsDecorationOverlay`, `GuiPoseTransformUtil#finiteOrDefault_FancyMenu` | `MathUtils.finiteOr` |
| `Math.max(0, Math.min(1, x))` (about 70x) | `MathUtils.clamp01` |
| `PixelMath#floor`, `#lerp`, `#smoothstep`, `#TAU` | `MathUtils.floorToInt`, `lerp`, `smoothstep`, `TAU` |
| `PixelMath#latticeHash`, `#valueNoise`, `#tri(u)` | `NoiseUtils.hash`, `valueNoise`, `(float) triangleWave(u, MathUtils.TAU)` |
| `IconAnimations#easeInQuad`, `#easeOutCubic`, `#easeInOutSine`, `#smoothStep`, `#lerp` | `Easing.IN_QUAD`, `OUT_CUBIC`, `IN_OUT_SINE`, `MathUtils.smoothstep`, `lerp`. `#easeInOutCubic` is unused. |
| `ProgressBarElement#smoothProgress`, the smooth scrolling of `ContentScroller` | `MathUtils.damp`, then `approxEquals` to jump to the target at the end |
| `AnimationKeyframeInterpolator#interpolate` | `(int) MathUtils.lerp((double) start, end, progress)`. Without the cast to double, Java picks the version for floats. |
| The `while` loops for 0 to 360 degrees in `AbstractEditorElement#mouseDragged`, the end of `OnWorldSoundTriggeredListener#calculateDirectionDegrees` | `MathUtils.normalizeDegrees` |
| `AuroraPalette#hueDifference(from, to)` | `-MathUtils.angleDifference(to, from)`. Without swapping them, opposite colors blend in the other direction. |
| `RenderingUtils#isXYInArea` (about 50x), `BuddyStatusScreen#isMouseOver` | `GeometryUtils.isInRect` |
| `GlslStd140Layout#roundUp`, the shelf height in `SmoothAtlasPacker` | `MathUtils.ceilToStep` |
| `GuiBlurPlan#ceilDiv` | `Math.ceilDiv` of Java |

Delete `MathUtilsWholeNumberFormattingTest` together with its class. `PixelMathTest` also tests what stays, so only remove the parts for replaced methods.

### Different behavior

**Can break things:**

- **Hashes:** Never replace `PixelMath#hash` with `NoiseUtils.hash`. Calls with whole numbers compile with both, but the results are completely different, so string lights, frost,
  petals, embers and plants would look different. Only `latticeHash` is the same function.
- **Decimals as whole numbers:** `parseInt("5.0", fallback)` returns the fallback. `IntegerProperty#parseInput`, `VariableLists#parseIndex`, `SliderElement` and `LegacyMarkdownSettings`
  also accept decimals, and the calculator placeholder returns them by default. Keep the second try with `tryParseDouble` there.
- **Empty ranges:** `PixelMath#clamp`, `BirdFlock#clampTo` and `CreeperGrower#clamp` return `min` for values below an empty range, `MathUtils.clamp` always returns `max`.
  On elements that are narrower than the sprite, landing leaves (`LeavesDecorationOverlay#land`) and hopping birds (`BirdFlock`) would move past the left edge. The existing calls of
  `MathUtils#clamp` are not affected.
- **Sliders:** If min and max are the same, `RangeSlider#setRangeValue` puts the handle at the end, but `inverseLerp` returns 0. Keep the checks before the calculation.

**Smaller differences:**

- `NoiseUtils.valueNoise` differs from `PixelMath#valueNoise` by up to 0.0000003, which can change single pixels by one color step.
- `parseFloat`, `parseDouble` and their `tryParse` versions reject `NaN` and infinite numbers, `isFloat` and `isDouble` still accept them.

### Stays in FancyMenu

- `PixelRandom`: overlays are built from its exact number sequence, and the overlay preview sets its seed. `RandomUtils` would change how they look.
- The color methods, `hash` and `bayer4` of `PixelMath`.
- `AspectRatio`, because textures and videos return it. It cuts off decimals, so `GeometryUtils.getFitScale` and `getCoverScale` give slightly different sizes: mostly by 1 pixel,
  in small areas also more.
- `RotatedRectangleHitbox`: `GeometryUtils.isInRotatedRect` doesn't support tilted elements.
- `CreeperGrower#angleDifference`, because it uses radians.
- `MathRoundPlaceholder` and `NumberBaseConvertPlaceholder`: they calculate with the text itself, which is exact for more digits than a double has.
- `ColorPickerState#parseChannelValue`: it turns numbers that are too big for an integer into 255, `MathUtils.parseInt` returns the fallback.
- The parse methods of the AFMA standalone tools (`Afma*StandaloneTool`), see `text`.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- The calculator placeholder returns `NaN` for things like `sqrt(-1)`, and `isFloat` accepts that. Use `parseFloat` or `tryParseFloat` in these places:
  - `ProgressBarElement#getCurrentProgress`: a bar with smooth filling stays empty, even after the value is valid again, because it blends with its last progress.
  - `SetAudioElementVolumeAction`, `SetVideoElementVolumeAction` and `SetVideoMenuBackgroundVolumeAction`: Gson can't write `NaN`, so no volume of any element gets saved anymore.
- `getRandomNumberInRange` throws an exception for very big ranges like 0 to 2147483647. Affects `RandomNumberPlaceholder` and the random start delay of `AnimationControllerRuntime`.

**Need their own fix:**

- `AudioElement#buildShuffleIndexesList` ignores the weights of the tracks: it adds tracks multiple times, but then removes all duplicates. `RandomUtils.pickWeighted` with the remaining
  tracks fixes that.
- `AbsoluteNumberPlaceholder` and `NegateNumberPlaceholder` never reach their code for whole numbers, because `isDouble` accepts them first. So `-5` becomes `5.0`, and very long numbers
  lose digits. Check `isLong` first.
- `IsWindowWidthRequirement` and `IsWindowHeightRequirement` accept decimals like `800.0` only in lists, a single one is never met.
- `CalculatorPlaceholder` returns `1.0E7` for `5000000*2`. `MathUtils.formatDecimal` fixes that, but also turns `5.0` into `5`, which existing layouts could compare with. Ask the user first.

## `text`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| Konkrete `StringUtils#convertFormatCodes(text, "§", "&")` | `FormattingCodes.toAmpersands` |
| Konkrete `StringUtils#splitLines(text, separator)` | `TextSplitter.split` |
| `util/TextCaseUtils` | `TextCase.<CASE>.convert(text, true)` |
| `util/input/CharacterFilter` and Konkrete `CharacterFilter` | `CharacterFilter` with constants: `LOWERCASE_NAME` (resource names, lowercase file names), `NAME`, `DIGITS`, `INTEGER`, `DECIMAL`, `URL` |
| `util/rendering/text/TextFormattingUtils#replaceFormattingCodes(text, "&", "§")` | `FormattingCodes.fromAmpersands` |
| `TextFormattingUtils#isFormattingCodeAt` | `FormattingCodes.isCodeAt(text, i)` or `isCodeAt(text, i, '&')`, because the old method checks both |
| `TextFormattingUtils#convertComponentToString` | `ComponentConverter.toLegacyText` |
| `TextFormattingUtils#convertFormattedTextToComponent` | `ComponentConverter.toComponent` |
| `TextFormattingUtils#lineWrapComponents` | `LineWrapper.wrap` |
| `util/rendering/text/ComponentParser` | `ComponentConverter.fromJsonOrText`, `toJson` |
| `util/file/FilenameComparator` | `NaturalOrder.CASE_SENSITIVE` |
| `plainSubstrByWidth` between two `reverse()` calls (12x in `CustomizationOverlayUI`, `Property`, `ContextMenuUtils`, `ContextMenuBuilder`) | `TextShortener.shortenToWidth(text, 150, font::width, Position.START)` |
| `ProfileUiRendering#trimToWidth`, `VariableRowEntry#cutToWidth` | `TextShortener.shortenToWidth` with `UIBase#getUITextWidth` as measurer. Returns empty text instead of NULL if nothing fits. |
| `ActionScriptDescriptions#shorten`, `AbstractListAction#quoteForSummary`, `ProfileMetadata#sanitizeSingleLine`, the previews of `SetListAction` and `ConvertToTextWindowBody` | `TextLines` or `TextCleaner`, then `TextShortener.shorten` or `truncate` |
| All `*FitsSearchValue`, `*MatchesSearch` and `ContextMenu#matchesSearchFilter` | `SearchQuery`, created once per search instead of once per entry |
| `ProfileStorage#toSlug` | `TextCleaner.toSlug` |
| `ProfileActions#compareVersions(a, b) > 0` | `VersionUtils.isNewer(a, b)` |
| Private "trim, then null if empty" methods (8x, for example `OnWorldLeftListener#sanitize`, `GameLauncherDetector#trimToNull`) | `StringUtils.stripToNull` |
| `split("\\[name:", 2)[1].split("]", 2)[0]` (`ActionInstance`, `ExecutableBlockDeserializer`, `RequirementGroup`, `RequirementInstance`) | `StringUtils.between`, which returns NULL if a marker is missing |
| Splits with a limit (`AbstractListAction#splitValue`, `IsInTagRequirement.TagCheck#parse`, `RinkuVideoManager`) | `TextSplitter.split(text, separator, maxParts)` |
| `TextEditorWindowBody#splitIntoLines`, `AiExportWriter#normalizeLineBreaks`, `CustomWindowTitleController#sanitizeTitle` | `TextLines`, plus `FormattingCodes.removeCodes` for the title |
| `LocalizationUtils#formatWholeNumber` | `TextFormatter.groupDigits`. Reading the separator from the language stays in FancyMenu. |
| `SeamlessWorldLoadingHandler#hashIdentifier` | `file.HashAlgorithm.SHA_1.hashText`, gives the same hashes |

Delete `TextCaseUtilsTest`, `CharacterFilterTest` and `TextFormattingUtilsFormattingCodesTest` together with their classes. Tests of the callers stay.

### Different behavior

**Can break things:**

- **Placeholders:** `ComponentParser#fromJsonOrPlainText` also replaces placeholders, `ComponentConverter.fromJsonOrText` doesn't. Call
  `PlaceholderParser.replacePlaceholders` first in `AbstractElement#buildComponent`, `ShowToastAction` and `DisplayInChatClientSideAction`.
- **Save formats:** Never use `TextLines` in `PropertiesParser` or `VariableStore`. It also splits at special line breaks like `U+2028`, which can be part of
  saved values. Use `TextSplitter.split(text, "\n")`.
- **Trailing separators:** `String#split` and Konkrete's `splitLines` drop empty parts at the end, `TextSplitter.split` and `TextLines.splitLines` keep them.
  `StringUtils.removeRepeatedSuffix(text, separator)` before splitting gives the old result. Affected:
  - `TextElement`, `TooltipElement`, `CheckboxElement` (tooltip), `ItemElement` (lore): a `%n%` at the end would add blank lines.
  - `SliderEditorElement` (list values): use `split(text, "\n", false, true)`.
  - `IsModLoadedRequirement#parseStrings`: use `splitTrimmed`, otherwise `fancymenu,` is never met.
  - `StringLightsDecorationOverlay#parseLightSizes` and `#parseLightColors`: empty entries in the middle have a meaning and must stay.
  - `LocalizationUtils#splitLocalizedStringLines`: only `fancymenu.game_intro.desc` in `zh_cn.json` ends with a line break. Remove it there.
- **Empty input:** `VariableLists#split` returns no entries for empty text and splits at line breaks if the separator is empty. `TextSplitter.split` returns one
  empty part and doesn't split. Affects `SetListAction`, `ListEntriesDraft#fromText` and `VariableTextUtils#splitToEntries`.
- **`&` codes:** `TextCase#convert(text)` only protects `§` codes. The case placeholders need `convert(text, true)`.
- **Profile IDs:** `TextCleaner.toSlug` has no length limit and doesn't accept NULL. Cut the slug to `MAX_ID_LENGTH - 8` with `TextShortener.truncate` and remove
  a `_` at the end, otherwise `ProfileStorage#getStoredProfileDirectory` throws for long titles.
- **Typed `\n`:** Keep `replace("\\n", "\n")` for text that users type (`WriteFileAction`, `SetListAction`, `ShowToastAction`, `CellScreen`, `FileTextPlaceholder`,
  `EditProfileWindowBody`). `TextEscaper.unescape` also converts `\t`, so it would break paths like `C:\temp`.
- **No limit:** `ActionScriptDescriptions.NO_TEXT_LIMIT` is `-1`, but `TextShortener.shorten(text, -1)` returns empty text.
- **Command quotes:** `FmDataCommand#normalizeGreedyString` accepts unescaped quotes inside of quotes, like `"{"hp":20}"`. `TextEscaper.unquote` leaves such text unchanged.
- **Empty filters:** Konkrete's and FancyMenu's `new CharacterFilter()` allows everything. The replacement is `CharacterFilter.forbidding("")`, `allowing("")` allows nothing.
- **Checking text:** Konkrete's `CharacterFilter#isAllowed(String)` and FancyMenu's `isAllowedChar(String)` only check the first character, `CharacterFilter.isAllowed(String)` checks
  all of them. So `Requirement` will also reject identifiers of add-ons that have other characters after the first one.

**Smaller differences:**

- `TextEditorWindowBody` and `TextEditorLine` expect Konkrete's filter class. Change them to the new one, then all calls of `convertToLegacyFilter` can go.
- `CharacterFilter.URL` follows the URL standard: it allows `!$'()[]`, but no `\` anymore.
- `LineWrapper.wrap` returns `Component`s instead of `MutableComponent`s, and blank lines are empty instead of one space. `UIBase#lineWrapUIComponents*` passes them on.
- `fromJsonOrText` still accepts loosely written objects like `{text:"Hi"}`, but lists have to be strict JSON. Loosely written lists become normal text.
- `TextFormatter.formatClock` returns `5:09` and `1:05:09`. The six audio and video time placeholders return `05:09` and `65:09`, so they should keep their format.
- `TextCase` ignores the system language, so the upper case placeholder also returns `ISTANBUL` for `istanbul` on Turkish systems.
- `TextLines.toSingleLine` removes blank lines and outer whitespace. `VariableTextUtils#toSingleLine` marks every line break, so it is no replacement for it.
- 11 classes use `StringUtils` of Commons Lang, which has the same name, but other methods.
- `TextCase.SNAKE` and `KEBAB` turn `Tim's World` into `tims_world` instead of `tim_s_world`. The user decided to use the new result, so don't keep the old one for existing layouts.

### Stays in FancyMenu

- The private copies in the AFMA standalone tools (`Afma*StandaloneTool`). They run from the command line, without Persephone.
- `TextFormattingUtils#lineWrapComponentsSmooth` (needs `SmoothFont`), `IndentedLineWrapper` and the cell splitting of `MarkdownTableParser`.
- `VariableLists` (JSON form) and the previews of `VariableTextUtils`.
- `FmDataCommand#splitCommands`, `ReplaceTextPlaceholder#unescapeLiteralValue` and `StringifyPlaceholder`, which have their own escape rules.
- `String#split` in `SplitTextPlaceholder`, because users enter regular expressions there.
- `TextValidators`.

### FancyMenu bugs

**Fixed by switching to the new classes.** The different results are intended:

- `convertComponentToString` returns text like `§lgoldliteral{Boss}§r`. Visible in the boss name and title placeholders without `as_json`.
- `ComponentParser` turns the text `[Server]` into `Server` and `[A, B]` into `AB`.
- `TextCaseUtils`: `2nd` becomes `2Nd`, `don’t` becomes `Don’T`, `version 1.5 is` becomes `Version 1.5 Is`.
- `FilenameComparator` sorts `frame.png` after `frame1.png`.
- `AbstractListAction#quoteForSummary`, `SetListAction` (preview) and `ConvertToTextWindowBody` can cut emojis in half.
- Searches convert text with the system language, so on Turkish systems they miss entries with an `I`.

**Need their own fix:**

- **Data loss:** `PropertyContainer` doesn't escape braces. If a value ends with `{`, `VariableStore#isStructurallyComplete` rejects the whole file, so no variable loads,
  and the next change overwrites the file. In layouts, `PropertiesParser` tears the element apart.
- **Data loss:** `WriteFileAction.WriteFileConfig#parse` splits at every `|||`. If the content contains it, the rest is lost and append turns off, so the file gets overwritten.
- `SliderEditorElement`: list values like `Low` with two line breaks after it pass the check, but leave one value in a fixed-size list. `SliderElement#fillUpListValues`
  then throws. The mutable list of `TextSplitter` avoids the exception.
- `FmDataCommand#normalizeGreedyString` removes outer quotes that don't belong together: `"hp":"20"` becomes `hp":"20`.
- `Variable#encodeValue` and `MarkdownRenderer#buildRenderText` turn `\r\n` into two line breaks. Use `TextLines.normalizeLineBreaks` first.
- `TextElement` and `TooltipElement` lose blank lines at the start of the text, because they only add a line break if there already is text.
- `ServerMotdPlaceholder` returns nothing for `Welcome\n`, not even for line 1.
- `SwitchCasePlaceholder` ignores results with a colon, like `web:https://example.com`, and empty ones. `TextSplitter.splitKeyValue` fixes both.
- `CropTextPlaceholder` fails if one of its two numbers is missing, because the default is `-1`.
- `TextEditorLine#getFormattedText` splits emojis into broken halves.
- The upper case placeholder turns `%n%` into `%N%`, which is no line break anymore. `TextCase` does the same.
- `lineWrapComponentsSmooth` reorders Hebrew and Arabic text, and drawing it does that again, so it appears backwards (not checked in the game).
- Methods without `Locale.ROOT` depend on the system language. On Turkish systems, `FileType` doesn't recognize `ICON.GIF` and `LayoutEditorScreen#saveLayoutAs` creates
  names like `ttle_screen`. On Arabic systems, the time placeholders show other digits.

## `threading`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/threading/FancyMenuThreads#startDaemonThread` for loading and waiting | `BackgroundTask.start` |
| `CompletableFuture#runAsync` in `DownloadFileAction`, `SendHttpRequestAction` and `ExtractZipFileAction` | `BackgroundTask.start` |
| `util/threading/AsyncRefreshingValueCache`, `AsyncLoadCoordinator` | `RefreshingCache` |
| `util/threading/MainThreadTaskExecutor` for continuing after background work | `ClientExecutor.INSTANCE`, but only where the exact tick doesn't matter |

Delete `AsyncLoadCoordinatorTest`. `FileTextPlaceholderTest` and `RandomTextPlaceholderTest` use the old cache directly and need changes.

### Different behavior

**Can break things:**

- **Waiting for ticks:** `ClientExecutor` runs once per frame instead of once per tick, and tasks that queue themselves again run again in the same frame.
  `Mp4Video` counts ticks that way (`runDeferredHardStop`, `runDeferredPlayerRelease` and similar), so it wouldn't wait at all. The nested calls in
  `ManageListenersWindowBody`, `ManageSchedulersWindowBody`, `ManageRequirementsWindowBody`, `BuildRequirementWindowBody` and
  `ActionScriptEditorWindowBody` have the same problem.
- **Hidden failures:** `startDaemonThread` logs every exception that nobody catches. `BackgroundTask` only keeps it in the future, so add `whenComplete` or
  catch it in the task.
- **Heavy work:** `BackgroundTask` uses virtual threads, which share a few real ones between all mods. Work that calculates for a long time or waits in
  native code blocks them, so `VideoPlayer`, `AudioThread`, `WatermediaReflectionBridge` and everything that decodes images, audio or video should keep
  using `FancyMenuThreads`.
- **Refresh interval:** `AsyncRefreshingValueCache#getOrLoad` gets it with every call, `RefreshingCache` has one for all values. `FileTextPlaceholder` (1
  second for files, 10 seconds for URLs) and `RandomTextPlaceholder` (never for plain text, 30 seconds for everything else) need two caches each. Also set
  `retryAfter`, which is 30 seconds by default.
- **Failed loads:** `RefreshingCache` only keeps the old value if the loader throws an exception. `FileTextPlaceholder#loadFromUrl`, `#loadFromFile` and
  the same methods of `RandomTextPlaceholder` return an empty list for most failures, which would replace the old value.

**Smaller differences:**

- `RefreshingCache` keeps 256 values by default, the old cache has no limit.

### Stays in FancyMenu

- `MainThreadTaskExecutor` for everything that has to run in a certain tick.
- `TaskExecutor` and `FancyMenuExecutors`. Persephone has nothing for delayed or repeated tasks.

## `web`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/WebUtils#isValidUrl` and Konkrete `WebUtils#isValidUrl` | `WebUtils.isReachable`. Not needed right before loading something, because that already fails by itself. |
| Konkrete `WebUtils#getPlainTextContentOfPage` | `WebUtils.readLinesOrDefault(url, List.of())` |
| `util/WebUtils#openResourceStreamOrThrow` | `WebUtils.openStream(url, limits)`. `WebLimits` has the same sizes and overall times: `BUFFERED_ANIMATED_TEXTURE` is `GENERAL`, `STREAMED_ANIMATED_ARCHIVE` is `VIDEO`, all others have the same name. |
| `util/WebUtils#openResourceStream` (`FileCodec`) | The same, but it throws exceptions instead of logging them and returning NULL |
| `util/WebUtils#getMimeType` | `RemoteFileInfo.fetch(url).contentType().is(mimeType)`. Also throws, for example if the file doesn't exist. |
| `util/WebUtils#isInternetAvailable` | `InternetStatus.isAvailable` |
| `util/WebUtils#openWebLink`, `parseOpenableLink` | `LinkOpener.open`, `parse` |
| `util/WebUtils#shutdown` | `WebUtils.stopAllRequests` in `ClientShutdownHandler`, nothing on dedicated servers |
| `util/BoundedWebResourceClient`, `InternetAvailabilityMonitor`, `InternetAvailabilityProbe`, `HttpInternetAvailabilityProbe`, `DeadlineScheduler`, `FixedDelayScheduler` | Not needed anymore |
| `JsonPlaceholderWebCache`, `JsonPlaceholder#getJsonStringFromURL`, `WebTextPlaceholderCache` | `WebCache` |
| `DownloadFileAction#downloadFile` | `WebDownload.of(url).intoDirectory(directory)` |
| `FFMPEGDownloader#resolveRemote`, `downloadText`, `parseSha256`, `downloadFile` | `RemoteFileInfo.fetch` for the final URL and the size, then `WebDownload.of(finalUrl).to(file).checksumFrom(finalUrl + ".sha256")` |
| `SendHttpRequestAction#sendHttpRequest` | `WebRequest.of(WebMethod.valueOf(method), url)` |
| `util/minecraftuser/v2/MinecraftUsers`, `UserProfile` | `mojang.MojangProfiles`, `PlayerProfile`, `PlayerTextures` |
| `customization/remote/NettyRemoteWebSocketTransport`, `RemoteWebSocketTransport`, `RemoteShutdownSupport`, `InboundMessageBuffer`, `PendingPayloadBuffer`, and the heartbeat and reconnects of `RemoteServerConnectionManager` | `WebSocketConnection` |
| `RemoteServerConnectionManager#normalizeRemoteServerUrl` | `WebUrls.parseWebSocketUrl` |
| `ProfileMetadata#parseWebUri` | `WebUrls.parseUserInput`. Keep the checks for `MAX_URL_LENGTH` and for a dot in the domain. |
| `ProfileLinkType#detectFromUrl`, `FileTypes#isYouTubeVideoUrl` | `WebUrls.isHost`, `getQueryParameter` |

Delete the tests of the deleted classes and `WebUtilsTest`. `SendHttpRequestActionTest` changes a private field of `util/WebUtils`, so it needs changes.

### Different behavior

**Can break things:**

- **Domains with an underscore**, like `my_server.example.com`, can't get loaded anymore, because Java's HTTP client doesn't support them. Opening them as
  link still works.
- **Internet status:** FancyMenu starts checking at launch. `InternetStatus` only starts when someone asks, returns FALSE until the first check is done,
  and stops after two minutes without questions. `IsInternetConnectionAvailableRequirement` would be wrong at first, so call
  `InternetStatus.addListener(Runnable::run, status -> {})` once on the client, which keeps it running. `FileTextPlaceholder` and `RandomTextPlaceholder`
  don't need the check, because loading fails by itself.
- **Names of downloads:** If the server tells no name, `WebDownload.intoDirectory` uses the final URL after redirects instead of the original one, decodes
  it (`my file.zip` instead of `my%20file.zip`), and adds a missing extension. Layouts that expect the old name don't find the
  file anymore. The user decided to use the new names, so don't keep the old ones for existing layouts.
- **Forbidden downloads:** `WebDownload` allows every file name. Call `resolveSingleComponentChild(name).requireCreateAccess()` in `onStart`, otherwise the
  action can create programs. A `SafetyBlockedException` stops the download there and comes out of `run()` unchanged. This also is the place for the
  "download started" event.
- **Headers of `SendHttpRequestAction`:** `WebRequest.header` throws an exception for headers like `Host` and `Connection`, which `HttpURLConnection`
  ignores, and for values that are no ASCII. Skip them with `WebRequest.isHeaderAllowed`. Set `Content-Type` last, because the setting of the action wins
  over the header list.
- **Other settings of `SendHttpRequestAction`:** A timeout of 0 means no limit, but `WebLimits` doesn't allow 0. Use `retry(WebRetry.NONE)`, otherwise the
  action can send `GET`, `PUT` and `DELETE` requests multiple times. Use `send()` instead of `fetch`, because the action also stores error pages in its
  variable.
- **Blocked links:** `openWebLink` tells the user with a dialog. `LinkOpener.open` throws an `UnsafeUrlException`, so call `SafetyBlockNotifier` for it.
- **Remote server settings:** `WebSocketConnection` needs `alwaysReconnect()`, a fixed `reconnect` delay of 10 seconds, `heartbeat(20 seconds, 50 seconds)`
  and `queueLimits(128, 6 MB, 30 seconds)` to act like now. It counts 3 bytes for every character of waiting text, so the current 2 MB would be full too
  early.
- **Closing remote connections:** FancyMenu drops waiting messages, but still tells the server. `close()` sends the messages first, and `closeNow()`
  doesn't tell the server. Use `close(1000, "fancymenu_close_action")` if the state is `OPEN`, and `closeNow()` otherwise and in
  `RemoteServerConnectionManager#shutdown`.
- **Remote server events:** `onFailure` also gets called for every failed try to connect. FancyMenu only fires `ON_REMOTE_SERVER_CONNECTION_CLOSED` if the
  connection was open or if the user closed it, so remember if there was an `onOpen` before.

**Smaller differences:**

- `MojangProfiles.getTextures(name)` never blocks, so the four skin and cape suppliers can call it in every `get()` instead of once in a thread. NULL means
  that there is no answer yet, only an empty `Optional` means that there is no such player. The texture URLs use `https` now.
- `WebUtils.stopAllRequests` stops the requests of all mods, and new ones still work after it. Keep the checks with `ClientShutdownHandler#isShuttingDown`,
  because `WebUtils.isShutDown` only is TRUE later, when Java itself exits.
- `FileTaskProgress` only knows the size of the archives that already started, so the bar of `FFMPEGDownloader` would jump back at the second one. Keep
  adding up the sizes first.
- `WebUrls.parseWebSocketUrl` needs a scheme if the domain has no dot, except for `localhost`: it accepts `ws://myserver:8080`, but not `myserver:8080`.
- If a remote server sends more than 1 MB at once, it gets the close code 1008 instead of 1009, because Java doesn't let clients send 1009. That was the
  reason for using Netty.
- Requests have the name of Persephone as user agent instead of `Mozilla/4.0`, or the one of Chrome in `JsonPlaceholder`. `WebRequest.userAgent` changes it
  if a website needs that.

### Stays in FancyMenu

- `RemoteServerConnectionManager` with its request IDs, the `request_id=` line, `BoundedConnectionRegistry`, the limit of 1 MB for sent messages and the
  events.
- `InboundDeliveryBuffer`, if the newest messages should still get dropped when the game is too slow. `WebSocketConnection` lets the server wait instead.
- `GameDirectoryActionPathResolver`, `SafetyBlockNotifier` and the revision checks before firing events.
- The download sources, `FFMPEGDownloadSnapshot` and `validateBinary` of `FFMPEGDownloader`.

### FancyMenu bugs

**Fixed by switching to the new classes.** The different results are intended:

- `http://` links that redirect to `https://` don't load, because `HttpURLConnection` doesn't follow them. `DownloadFileAction` even saves the redirect
  page as the file.
- `JsonPlaceholder` doesn't follow any redirects.
- `DownloadFileAction` and `WebTextPlaceholder` have no timeout, so they wait forever if a server stops answering.
- `SendHttpRequestAction` can't send `PATCH` requests. If an error has no content, it fails with a `NullPointerException` and never sets the variable.
- One failed request turns off a link in `JsonPlaceholder` and `WebTextPlaceholder` until the next reload. `MinecraftUsers` even keeps failures until the
  game restarts.
- `FileType#isFileTypeWebAdvanced` doesn't recognize files if the server adds something to the type, like `image/png; charset=utf-8`.
- `FileTextPlaceholder` and `RandomTextPlaceholder` lose their text while the server or the internet connection is gone.
- `isInternetAvailable` only asks `google.com`, so it is FALSE everywhere where Google is blocked. Dedicated servers also check it every 20 seconds, but
  never use it.

**Need their own fix:**

- `SendHttpRequestAction.HttpRequestConfig#parse` splits at every `|||`. If the body contains it, all settings after it are wrong, and most of the time
  nothing gets sent.
- `DownloadFileAction`, `RemoteServerConnectionManager` and the texture classes write complete URLs into the log, also with passwords and tokens in them.
  Use `WebUrls.hideSecrets`.
