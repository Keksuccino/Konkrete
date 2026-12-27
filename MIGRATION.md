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
