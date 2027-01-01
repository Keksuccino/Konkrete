# Migrating FancyMenu to Persephone

For the agent that later replaces Konkrete and FancyMenu's own utility classes with Persephone. This document only covers what code and Javadoc
don't show: what replaces what, where the results differ, what has to stay in FancyMenu, and which FancyMenu bugs the switch fixes. Bugs that need a fix of
their own don't belong in here.

- FancyMenu paths are relative to `common/src/main/java/de/keksuccino/fancymenu/` and match commit `b4dcdb748` of `fancymenu-26.4.0`.
- Persephone classes are relative to `de.keksuccino.persephone`.

**Adding a part:** Add one `##` section per Persephone package, with the same subsections as below. Leave out subsections without content.
Name classes and methods instead of line numbers, and only add points that were checked in the code. Everything that affects all parts goes to "General".

## General

- Konkrete is declared in `gradle.properties`, `build.gradle` (root, `common`, `fabric`, `neoforge`), `fabric.mod.json`, `neoforge.mods.toml` and
  `mod_upload_config.json`. The new mod ID is `persephone`.
- Changing the import from `de.keksuccino.konkrete` to `de.keksuccino.persephone` is not enough. Most classes were reworked, renamed or moved.
- **Old setups have to keep working:** Layouts, variables, options and everything else that users made with older versions of FancyMenu must keep working correctly in some way. Most of it does on its own.
  Where Persephone works differently on purpose, FancyMenu needs its own support for old setups, and the parts below say where. Prefer correcting old files once when they get loaded, so everything new uses
  Persephone the normal way without converting anything all the time.
- **Recognizing old layouts:** Layouts don't store which version saved them. Their `layout-meta` section only has `last_edited_time` and `widget_identifier_revision`, which is just for widgets. So `Layout#serialize` has
  to write a new value next to them, for example `persephone_revision` = 1, and `Layout#deserialize` corrects every layout without it once. `Layout#copy` also saves and loads the layout, so without this value, every
  copy would get corrected again. `condition`, `math` (`calc`) and `rendering.blur` (radius) need this.
- Persephone has no code that only FancyMenu needs, and knows nothing about layouts, elements or editors. Add such things on FancyMenu's side, never in Persephone. The only exception are the reserved slots
  in `rendering.overlay`, which the user wanted there.
- `file.FileOpener`, `file.NativeFileDialog` and `web.LinkOpener` only stay silent in test clients if `PERSEPHONE_TEST_OFFSCREEN` is set. FancyMenu's `offscreen_client.sh` has to set it together with
  `FANCYMENU_TEST_OFFSCREEN`, otherwise tests open files and links on the real screen. Both mods then change the game window with their own mixins, which wasn't tested together yet.

## `condition`

The core of the requirements system, which is called conditions now (issue 1886). It only has the logic, every mod makes its own user interface. Everything works on servers too, for every player.
This implements the parts of the FancyMenu issues 1857 and 1884 that are about requirements, and `event` the ones about listeners. What they plan for actions and the user interface is still open.

**Old layouts have to get converted**, because conditions have real parameters instead of one text, and because they get saved as JSON. See "Converting old layouts" below. The old identifiers still work.

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `customization/requirement/Requirement` | `Condition`. `LocalizedCondition` is the best base for own ones, and `SimpleCondition` for the ones that don't need an own class. |
| `Requirement#isRequirementMet(value)` | `Condition#isMet(values, context)` |
| `hasValue`, `getValueDisplayName`, `getValuePreset`, `getValueFormattingRules`, `editValue`, `RequirementValueEditScreen` | `getParameters()`, see `parameter`. One editor can show fitting controls for all conditions. |
| `hasCheckSideEffects` | `hasSideEffects()` |
| `shouldShowUpInEditorRequirementMenu(editor)` | `isShownInLists()`, see "Current editor" in `placeholder` |
| `setCurrentInstance`, `getCurrentInstance` | `ConditionContext#getInstance()` |
| `canRunAsync`, `checkAsync` | `canRunAsync`, and `ConditionRegistry.addSkipListener` for the dialog |
| `RequirementRegistry` | `ConditionRegistry`. Registering an identifier twice throws an exception now, so add-ons can't replace conditions of others anymore. |
| `getRequirementsOrderedByCategories`, `getRequirementsWithoutCategory` | `getConditionsByCategory()`. Every condition has a category, `Category.OTHER` is the last one. |
| `RequirementContainer` | `ConditionGroup` with the mode `ALL`. There is no extra class for the outermost group. |
| `RequirementGroup` with `AND`, `OR` | `ConditionGroup` with `ALL`, `ANY`. `NONE` is new. |
| `RequirementInstance` with `IF`, `IF_NOT` | `ConditionInstance`, `isNegated()` |
| `new RequirementInstance(requirement, value, mode, parent)` | The methods of `Conditions` and `ClientConditions` for Persephone's own conditions, `ConditionInstance.builder(condition)` for the ones of FancyMenu, and `ConditionInstance.of(identifier, ...)` for values that are texts already, like in the converter |
| `getInstances` and `getGroups` | `getNodes()` has both in one list, in the order they get checked in. `getAllInstances()` also has the ones in nested groups. |
| `RequirementInstance#parent`, `group`, `RequirementGroup#parentGroup` | `findParent(node)` of the outermost group |
| `requirementsMet()`, `requirementMet()` | `isMet()` |
| `addValuePlaceholder`, `addValuePlaceholderToContainer` | `isMet(ConditionContext.of(variables))`, see "Variables" below |
| `testWithThisRequirementAssumedMet` | `ConditionInstance#testAssumingMet` |
| `addInstance`, `removeInstance`, `createAndAddGroup`, setters | `with(node)`, `without(node)`, `replace(old, new)`, `withMode`, `withValue`, `negate()`... They all return a new object, see "Groups never change" below. |
| `copy(false)`, `copy(true)` | `copy(false)` isn't needed anymore, `copy(true)` is `duplicate()` |
| `equals` of containers and instances | `equals` also compares names, identifiers and the order, so use it to find out if the user changed something. `hasSameContent(other)` ignores names and identifiers, which is what the `ListUtils#allInListEqual` calls for selected elements need (`AbstractEditorElement`, `Property`). |
| `stackContainers(a, b)` | `ConditionGroup.allOf(a, b)`. Without `duplicate()`, because new identifiers would make `once_per_session` met again every time a screen opens. |
| `forceRequirementsMet` | Not needed, empty groups always count as met |
| `serializeToExistingPropertyContainer`, `deserializeWithIdentifier`, `deserializeToSingleContainer` | `toJson()`, `ConditionGroup.fromJson(json)`, `ConditionGroup.CODEC` |
| `Property#requirementContainerProperty` | `new Property<>(key, ConditionGroup.EMPTY, ConditionGroup.PROPERTY_CODEC)`, see `properties` |
| `requirementCachingDurationMs`, `isCachingRequirements` | `new CachedConditions(() -> this.conditions, () -> FancyMenu.getOptions().requirementCachingDurationMs.getValue())` |
| `clearCooldownCache` | `CachedConditions.clearAll()` |
| `RequirementAiExporter#check` | `check(context)` for single instances, which returns `MET`, `NOT_MET` or `SKIPPED`. `combine` stays in FancyMenu, because groups can have conditions with side effects, which the exporter must not check. |
| Warnings for users | `findProblems()` finds missing mods, wrong values and broken placeholders |

**Names and descriptions in lists:** `ConditionInstance#getDisplayText()` returns one line with all values, like "The player is not in the biome minecraft:plains". `getSentence()` has the same as single parts, for rows that show values as
controls or in another color. `ActionScriptDescriptions#buildConditionLabel` can use it too, but needs a text for groups without a name.

**Groups never change:** `ConditionGroup` and `ConditionInstance` are immutable, so all methods that change something return a new object. Elements, layouts and blocks need a normal field or `Property` for their group, and editors replace the
outermost group after every change with `this.conditions = this.conditions.replace(old, new)`.
- Undo points can just keep the old group, nothing has to get copied.
- Groups have no identifier, only a name that doesn't have to exist. `ManageRequirementsWindowBody` finds them by their identifier for its selection, undo and nested windows, so it has to use the object or its position instead.
- An instance always belongs to the same condition. If the user picks another one, create a new instance and put it at the old place with `replace`.
- **Never give the same group to more than one element** (`AbstractEditorElement` and `Property` can set a value for all selected ones). Every element needs its own `duplicate()`, or hover conditions think they belong to all of them, and
  `once_per_session` counts only once for all of them together.

**Variables:** FancyMenu puts its `$$value`, `$$list_entry`, `$$list_index` and the variables of listeners into every container, group and instance. Conditions get them with every check instead:
- `SliderElement` (display conditions) and `CheckboxElement` (conditions for the active state) keep one `ConditionContext` in a final field and use it for every check.
- `IfExecutableBlock`, `ElseIfExecutableBlock` and `WhileExecutableBlock` create the context from the variables of their script. `ForEachExecutableBlock` adds its two variables with `LocalVariables#with`, but only while the loop runs. Outside of
  loops, `$$list_entry` is a normal variable of the user if there is one with that name.
- `LocalVariables#getDefinitions()` tells user interfaces which variables there are (issue 1300).
- Always use the same context object for the same thing, because `CachedConditions` only remembers the result for the last one.

**Hover conditions:** `HoverRequirementUtils` needs the instance and its container. The instance is `context.getInstance()`, and `element.conditions.contains(instance)` tells if it belongs to the element.

**Add-ons:** `drippy_is_game_startup_loading` of Drippy becomes a normal condition of Drippy. `spiffy_is_player_using_item` and `spiffy_is_player_in_structure` of Spiffy are the same as `is_player_using_item` and
`is_player_in_structure`. Both are legacy identifiers of these, so Spiffy can delete both requirements, `PlayerPosStructuresPacket` and the test `structureEditorForwardsTheCurrentKeyEventFields`. **`StructuresPacket` has to stay**, because it also
tells clients that the server has Spiffy (`SpiffyServerAnnouncer`). Both add-ons use `fancymenu.requirements.categories.*`, Drippy also for a placeholder, so keep these texts until they use `Category`.

**Tests:** Delete the tests in `customization/requirement` together with their classes. The ones for requirements that stay in FancyMenu need to be adapted instead.

### Converting old layouts

Do this once while loading the file. Afterwards, only the JSON of `ConditionGroup#toJson` is in there. It replaces the identifier in the same property, for example in `element_loading_requirement_container_identifier`, and all
properties that start with `[loading_requirement` get removed.

**Requirements aren't only in elements.** Convert every `PropertyContainer` of these files:

- **Layouts:** elements, vanilla buttons, the meta section (`layout-meta` or the old `customization-meta`), `layout_action_executable_blocks`, and old `customization` sections with the action `vanilla_button_visibility_requirements`. In
  `Layout#deserialize`, this has to run before everything else, because `convertLegacyElements` already loads and saves elements. "Recognizing old layouts" in "General" tells which ones need it.
- **`listener_instances.txt` and `scheduler_instances.txt`** have If blocks too. They have no revision for that (`variables_revision` in `event` is only about variables), but old values never start with `{`, and the JSON always does.

An old container consists of these properties, which are next to all other properties of the element, block or layout:

| Property | Value |
| --- | --- |
| `[loading_requirement_container_meta:<container>]` | `[groups:<group>;<group>;][instances:<instance>;<instance>;]`, only has what is directly in the container |
| `[loading_requirement_group:<group>][container:<container>]` | `[group_mode:and]` or `[group_mode:or]`, and `[parent_group:<group>]` if it is in another group |
| `[loading_requirement:<requirement>][requirement_mode:if][group:<group>][container:<container>][req_id:<instance>]` | The value. The mode is `if` or `if_not`. Group and container are only there if the instance is in a group. |

The easiest and safest way is to keep the reading part of `RequirementContainer` for this, in a class that creates a `ConditionGroup`. Important for that:

- **Everything has its own property with the identifier of its container:** `element_loading_requirement_container_identifier`, `widget_active_state_requirement_container_identifier`,
  `[if_executable_block_body:<block>]`, `[else_if_executable_block_body:<block>]`, `[while_executable_block_body:<block>]`, and the key of every `requirementContainerProperty`. Layouts themselves have no such property, so they need a new one.
- **Blocks are in the same `PropertyContainer` as their element.** For old elements without `element_loading_requirement_container_identifier`, `deserializeToSingleContainer` also collects the conditions of all If blocks, which hides
  elements that should be visible (issue 1948). Leave out everything that belongs to another container: the instances and groups in the meta property of another container, everything in these groups, and everything with the tag of another
  container.
- Old files don't have the `[container:...]` tag. Even older ones have no meta property at all, and everything belongs to one container then.
- **Order:** FancyMenu checks the groups of a container before its instances, but the instances of a group before its nested groups. Put them into the list in exactly this order. It matters for conditions with side effects, and for speed.
- **Instance identifiers** have to stay the same (`id` in the JSON), because `once_per_session` uses them.
  `ConditionInstance#withIdentifier` is made for that.
- **Group identifiers** become the name of the group, except for the automatic ones: `group_` and a number, or a UUID followed by `-` and a number.
- Instances in a group that isn't there are in a new group with the mode AND, and groups whose parent is missing are directly in the container. That's only for layouts themselves and for files without meta properties. In all other containers,
  only the groups and instances in the meta property count.
- **Unknown requirements** got lost in FancyMenu when saving the layout. Create a `ConditionInstance` with their identifier for them. Their old value has no parameter, so put it into one with the name `value`.
- **The value becomes parameters.** The next section has the details for every condition. Some old values become more than one instance. Put these into a group at the place of the old instance, for example `allOf(...)` if all parts had to
  be met. If the old instance was negated, put this group into a `noneOf(...)`, and never negate the single parts of an `allOf`, because that's something else.
- **Codes of the text editor:** Call `TextEditorWindowBody.compileSingleLineString(value)` for every old value first. It removes `%!n!%` and `%!s!%`, which `findPlaceholders` doesn't know, so it wouldn't find some placeholders.
- **Separators inside of placeholders don't count.** Values like `minecraft:{"placeholder":"x","values":{"a":"b"}}` have `:` and `,` in their placeholders. Use `PlaceholderParser.findPlaceholders(value)` to skip them. FancyMenu splits
  the value after replacing the placeholders, so if there are no separators outside of placeholders, a placeholder could return more than one part. That can't get converted for sure, so show a warning in the log.

### Different behavior

**Can break things:**

- **Empty OR groups** are never met in FancyMenu. In Persephone, empty groups get ignored, no matter which mode they have. Same for groups where all conditions belong to missing mods.
- **Unknown conditions** stay in the file and get ignored, so a layout keeps its conditions if the user removes a mod for a while. FancyMenu deletes them. The result is the same, except for OR groups with nothing else in them, see above.
- **Vanilla buttons:** `VanillaWidgetElement#updateWidgetActiveState` does nothing if there are no requirements. Ask for `check(context) == SKIPPED` there instead of `isEmpty()`. Otherwise, buttons that Minecraft disabled become active if all of their
  conditions belong to missing mods.
- **Threads:** Conditions outside of their thread are not met, also if they are negated. That's the same as in FancyMenu. But the thread for players of a server is the one of the server, see `ConditionContext#isOnOwnThread`.
- **No `§` codes in values:** FancyMenu turns `&a` into `§a` in values with placeholders or `$$` variables before checking them, also in file paths and addresses. Values stay exactly like they are now, and `is_text` and `is_screen_title` don't care which of both it is.
  Own conditions that compare formatted texts can use `FormattingCodes.toAmpersands`.
- **Identifiers** can only have `a-z`, `0-9`, `_` and `-`, see `placeholder`.

**Smaller differences:**

- Conditions that fail with an exception are not met, and only they. In FancyMenu, the exception stops the whole container, so an OR group with another condition that is met doesn't help.
- Errors get logged at most every 10 seconds per condition.
- `$$` variables work in all values, and also in the results of placeholders. The longest name wins over all variables, see `placeholder`.
- Groups and instances work in every thread.

### Stays in FancyMenu

- The option for the caching duration, all windows (`ManageRequirementsWindowBody`, `BuildRequirementWindowBody`...) and the AI exporter. `SerializedObjectAiExporter#analyze` finds containers by comparing all values with their identifiers. It has to
  read them with `ConditionGroup.fromJson` from the properties in `KNOWN_REQUIREMENT_LABELS` and from the blocks, or the JSON shows up as a changed property.
- 13 requirements, see the next section.
- The word "requirement" in the user interface should become "condition" everywhere, also in `fancymenu.requirements.*` and the documentation (issue 1886).

## `condition.conditions`

79 conditions, which replace 83 of FancyMenu's 96 requirements. Persephone registers them on its own. `Conditions.registerAll()` has all of them, sorted by topic.

All old identifiers stay as legacy identifiers, except for the four single game modes. Old values don't work anymore, so the converter from `condition` needs the tables below. It works on the raw value, before placeholders get replaced.

**Rules for all values:**

- **Always write the parameter, also if the old value is missing or empty.** Use an empty text then, which is never met, like before. A missing parameter has its default value instead, which could be met.
- "Copy" means that the whole value becomes the parameter, with all placeholders in it.
- **Never change anything inside of placeholders and `$$` variables**, for example when removing spaces or changing upper and lower case. Otherwise, a variable with the name `my mods` isn't found anymore.
- Values that become more than one instance, and negated ones of these, see "Converting old layouts" in `condition`.

### Converting values: general

| Old identifier | New identifier | Parameters |
| --- | --- | --- |
| `fancymenu_visibility_requirement_is_text` | `is_text` | `mode`, `text`, `compare_with`, see below |
| `fancymenu_visibility_requirement_is_number` | `is_number` | `mode`, `number`, `compare_with`, see below |
| `once_per_session` | Same | None |
| `fancymenu_loading_requirement_is_mod_loaded` | `is_mod_loaded` | `mods`: copy. If an entry between two `,` or in front of the first one is empty, it was never met, so write an empty text. |
| `fancymenu_loading_requirement_file_exists` | `file_exists` | `path`: copy |
| `is_internet_connection_available` | Same | None |
| `fancymenu_loading_requirement_is_os_windows`, `_macos`, `_linux` | `is_os_windows`, `is_os_macos`, `is_os_linux` | None |
| `fancymenu_loading_requirement_is_language` | `is_language` | `language`: copy |

**`is_text` and `is_number`** have one or more sections like `["mode":"equals","text":"...","compare_with":"..."]$`. For numbers, the middle key is `number` instead of `text`.

- A section starts with `["mode":"` and ends at the next `"]$`. Everything between sections gets ignored. Nothing is escaped, so values can have quotes, commas and brackets in them.
- `mode` ends at the first `","text":"` (or `","number":"`), the middle value at the first `","compare_with":"` after it, and `compare_with` at the `"]$`. Search from left to right like this.
- **Don't use FancyMenu's `parseSection` for it.** It starts the text again at every `"text":"`, and many placeholders have a parameter with that name. FancyMenu only runs it after replacing the placeholders.
- The names of the modes can stay, `bigger-than` and the others are aliases. Modes that don't exist are still never met.
- Every section becomes its own instance, and all of them have to be met.
- No valid section, or one that misses a part: the whole requirement was never met, so write one instance with an empty `mode`.

### Converting values: date, time and window

| Old identifier | New identifier | Parameters |
| --- | --- | --- |
| `fancymenu_visibility_requirement_is_realtime_year`, `_day`, `_hour`, `_minute`, `_second` | `is_realtime_year`, `_day`, `_hour`, `_minute`, `_second` | `year`, `day`, `hour`, `minute`, `second`: copy |
| `fancymenu_visibility_requirement_is_realtime_month` | `is_realtime_month` | `month`: list of names instead of numbers, 1 is `january` |
| `fancymenu_visibility_requirement_is_realtime_week_day` | `is_realtime_week_day` | `week_day`: list of names instead of numbers, **1 is `sunday`** and 2 is `monday` |
| `fancymenu_loading_requirement_is_fullscreen` | `is_fullscreen` | None |
| `fancymenu_loading_requirement_is_window_width`, `_height` | `is_window_width`, `is_window_height` | `width`, `height`: copy. In lists, cut off the decimals of every number, like FancyMenu does it. |
| `fancymenu_loading_requirement_is_window_width_bigger_than`, `_height_bigger_than` | `is_window_width_bigger_than`, `is_window_height_bigger_than` | `width`, `height`: copy |
| `fancymenu_loading_requirement_is_gui_scale` | `is_gui_scale` | `mode`, `scale`, see below |

- **Months and weekdays** still know their numbers as `5`, `05` and `5.0`, so entries with placeholders can stay. Read everything else with `Integer.parseInt` and write the name, which is better for user interfaces. Leave out numbers that
  don't exist, they were never met.
- **`timezone`** is new and doesn't have to be written.
- **`is_gui_scale`** has entries with `,` between them, like `>1.2,<3`. Spaces don't count. `2` is `equals`, `>2` is `bigger_than` and `<2` is `smaller_than`. FancyMenu ignores everything else, also `>=2` and `<=2`, so leave it out.
  Entries with a placeholder or `$$` variable have to stay: with a sign in front, the rest becomes `scale`, and without one, it's `equals`. Show a warning for the second ones, because the placeholder could return the sign.
  All entries with a sign have to be met, and one of the entries without a sign. So `2,3,>1` becomes `allOf(bigger_than 1, anyOf(equals 2, equals 3))`. If no entry is valid, write `equals` with an empty `scale`.

### Converting values: player

| Old identifier | New identifier | Parameters |
| --- | --- | --- |
| `is_effect_active` | Same | `effect`: copy |
| `is_inventory_slot_filled` | Same | `slot`: copy, but see below |
| `is_hotbar_slot_active` | `is_hotbar_slot_selected` | `slot`: copy, but see below |
| `is_gamemode` | `is_game_mode` | `game_mode`: copy |
| `fancymenu_visibility_requirement_is_survival`, `_creative`, `_adventure`, `_spectator` | `is_game_mode` | `game_mode`: `survival`, `creative`, `adventure`, `spectator`. These need a value now, so Persephone doesn't know the old identifiers. |
| `fancymenu_loading_requirement_has_player_permission_level` | `has_player_permission_level` | `level`: copy, but write `0` for lower numbers and `4` for higher ones |
| `is_left_handed` | `is_player_left_handed` | None |
| `spiffy_is_player_using_item` | `is_player_using_item` | None |
| All other ones that start with `is_player_` and have no value, `was_player_in_powder_snow`, `has_player_absorption_hearts`, `is_any_effect_active`, `is_attack_strength_weakened` | Same | None |

- **Slots:** FancyMenu reads everything that isn't a whole number as slot 0, also `5.0`, missing and empty values. Write `0` for them, except if there is a placeholder or `$$` variable in the value.

### Converting values: world and servers

| Old identifier | New identifier | Parameters |
| --- | --- | --- |
| `is_difficulty` | Same | `difficulty`: copy |
| `is_player_in_biome` | Same | `biome`: copy |
| `is_player_in_dimension` | Same | `dimension`: copy |
| `is_player_in_structure`, `spiffy_is_player_in_structure` | `is_player_in_structure` | `structure`: copy, `precision`: `chunk` |
| `is_entity_nearby` | Same | `radius`, `entity`, see below |
| `is_in_tag` | Same | `type`, `tag`, `key`, see below |
| `fancymenu_visibility_requirement_is_server_ip` | `is_server_ip` | `address`: copy |
| `fancymenu_loading_requirement_is_server_online` | `is_server_online` | `address`: copy |
| `fancymenu_loading_requirement_is_singpleplayer` (with the typo), `_is_multiplayer`, `_is_world_loaded` | `is_singleplayer`, `is_multiplayer`, `is_world_loaded` | None |
| `is_hardcore`, `is_raining`, `is_snowing`, `is_thundering`, `is_clear_weather`, `is_in_active_raid_area` | Same | None |

- **`is_entity_nearby`** has the format `<radius>:<entity>`, like `10:minecraft:pig`. Split it at the first `:` outside of placeholders.
  - FancyMenu removes spaces from the radius and uses `Integer.valueOf`. Write whole numbers without their minus. Everything else without placeholders was `1`, also `5.5`, so write `1`.
  - Without a `:`, write an empty `entity`. If one placeholder or `$$` variable returns the whole value, use `DeserializedPlaceholderString.of("split_text", "input", value, "regex", ":", "max_parts", "2", "split_index", "0").toString()`
    for the radius, and the same with `split_index` = `1` for the entity. It also escapes the quotes.
- **`is_in_tag`** has the format `<type>|<tag>|<key>`, like `block|minecraft:logs|minecraft:oak_log`. **The tag comes before the key.** Split it at the first two `|` outside of placeholders. Make tag and key lowercase, except for
  placeholders and `$$` variables. Types other than `block` and `item`, and values with less than two `|`, were never met, so write empty texts.

### Converting values: screens and input

| Old identifier | New identifier | Parameters |
| --- | --- | --- |
| `is_menu_title` | `is_screen_title` | `title`: copy |
| `is_resource_pack_enabled` | Same | `pack`: copy, but `programmer_art` for `Programmer Art` and `programer_art`, and `high_contrast` for `High Contrast`, because these titles change with the language |
| `is_camera_perspective` | Same | `perspective`: copy |
| `is_active_cursor_type` | Same | `type`: copy. `normal`, `writing` and `resize_all` are aliases of `arrow`, `text` and `move`. |
| `mouse_click` | `is_mouse_button_pressed` | `button`: `right` if the value is that, and `left` for everything else, also for missing and wrong values |
| `is_key_pressed` | Same | `key`, see the next part |
| `is_any_screen_open`, `is_debug_overlay_enabled`, `is_cursor_holding_inventory_item`, `is_item_hovered_in_inventory` | Same | None |

### Converting key numbers (`is_key_pressed`)

The old value is a number without anything else, and always a key of the keyboard. FancyMenu saved GLFW numbers on Minecraft 26.2 and older, and SDL scancodes on 26.3 and newer (issue 1967). Persephone saves the name, like
`key.keyboard.g`. `-1`, `0` and everything that isn't a number were never met, so write an empty `key`. Values with placeholders can't get converted, so keep them and show a warning in the log.

FancyMenu has to keep both tables in its own code. Put `key.keyboard.` in front of every name. They come from `InputConstants` of 1.19.2 to 26.4.

GLFW:

```
32=space 39=apostrophe 44=comma 45=minus 46=period 47=slash 48=0 49=1 50=2 51=3 52=4 53=5 54=6 55=7 56=8 57=9 59=semicolon 61=equal 65=a 66=b 67=c
68=d 69=e 70=f 71=g 72=h 73=i 74=j 75=k 76=l 77=m 78=n 79=o 80=p 81=q 82=r 83=s 84=t 85=u 86=v 87=w 88=x 89=y 90=z 91=left.bracket 92=backslash
93=right.bracket 96=grave.accent 161=world.1 162=world.1 256=escape 257=enter 258=tab 259=backspace 260=insert 261=delete 262=right 263=left 264=down
265=up 266=page.up 267=page.down 268=home 269=end 280=caps.lock 281=scroll.lock 282=num.lock 283=print.screen 284=pause 290=f1 291=f2 292=f3 293=f4
294=f5 295=f6 296=f7 297=f8 298=f9 299=f10 300=f11 301=f12 302=f13 303=f14 304=f15 305=f16 306=f17 307=f18 308=f19 309=f20 310=f21 311=f22 312=f23
313=f24 320=keypad.0 321=keypad.1 322=keypad.2 323=keypad.3 324=keypad.4 325=keypad.5 326=keypad.6 327=keypad.7 328=keypad.8 329=keypad.9
330=keypad.period 331=keypad.divide 332=keypad.multiply 333=keypad.subtract 334=keypad.add 335=keypad.enter 336=keypad.equal 340=left.shift
341=left.control 342=left.alt 343=left.win 344=right.shift 345=right.control 346=right.alt 347=right.win 348=application
```

SDL, only the ones of normal keyboards. All other numbers are in `InputConstants` of 26.4:

```
4=a 5=b 6=c 7=d 8=e 9=f 10=g 11=h 12=i 13=j 14=k 15=l 16=m 17=n 18=o 19=p 20=q 21=r 22=s 23=t 24=u 25=v 26=w 27=x 28=y 29=z 30=1 31=2 32=3 33=4 34=5
35=6 36=7 37=8 38=9 39=0 40=enter 41=escape 42=backspace 43=tab 44=space 45=minus 46=equal 47=left.bracket 48=right.bracket 49=backslash 50=world.2
51=semicolon 52=apostrophe 53=grave.accent 54=comma 55=period 56=slash 57=caps.lock 58=f1 59=f2 60=f3 61=f4 62=f5 63=f6 64=f7 65=f8 66=f9 67=f10
68=f11 69=f12 70=print.screen 71=scroll.lock 72=pause 73=insert 74=home 75=page.up 76=delete 77=end 78=page.down 79=right 80=left 81=down 82=up
83=num.lock 84=keypad.divide 85=keypad.multiply 86=keypad.subtract 87=keypad.add 88=keypad.enter 89=keypad.1 90=keypad.2 91=keypad.3 92=keypad.4
93=keypad.5 94=keypad.6 95=keypad.7 96=keypad.8 97=keypad.9 98=keypad.0 99=keypad.period 100=world.1 101=application 103=keypad.equal 104=f13 105=f14
106=f15 107=f16 108=f17 109=f18 110=f19 111=f20 112=f21 113=f22 114=f23 115=f24 224=left.control 225=left.shift 226=left.alt 227=left.win
228=right.control 229=right.shift 230=right.alt 231=right.win
```

- **Three names aren't the same in old versions.** In 26.2, GLFW 330 is `keypad.decimal`, 348 is `menu` and 162 is `world.2`. These names still exist in 26.4, but belong to keys that normal keyboards don't have. The table has the right ones.
- **Never use `InputConstants.Type.KEYBOARD.getOrCreate(number)` or `InputConstants.getKey(name)`** for this. The numbers 1 to 3 replace the real keys `1`, `2` and `3` in Minecraft's list, and their keybinds stop working.
  `IsKeyPressedRequirement#getKey` does exactly that.

**Which table is the right one:**

1. Numbers that only one of both has: use that one. For example, 4 to 31 are only SDL, and 291 to 313 and 340 to 348 only GLFW. 314 doesn't exist anymore.
2. `161`, `162`, `257` to `269`, `280` to `284` and `290`: GLFW. The SDL keys with these numbers are media keys.
3. `45` is the same key in both.
4. `32`, `39`, `44`, `46` to `57`, `59`, `61`, `65` to `93` and `96`: **nobody can know it**, and all letters and digits of GLFW are in here. 71 is G or Scroll Lock.
   - The only evidence is `last_edited_time` of the layout. Before FancyMenu's first version for 26.3, it can only be GLFW. The first commit for 26.3 is from 2026-09-19 (`b99ef5566`). A later time proves nothing, and listeners and schedulers don't save one.
   - Files with `type = menu` are from FancyMenu 2, so they always have GLFW numbers. Check that first, because `Layout` uses the current time for them if they have none.
   - Without evidence, convert it to both keys, and show a warning in the log with the file and both names: `anyOf(...)` with both, or `noneOf(...)` with both if it was negated. So the key of the user always works, and the other one counts too.

The key picker should save `InputConstants.getKey(keyEvent).getName()`, and not accept keys with the name `key.keyboard.unknown` or `key.keyboard.` and their own number. `ParameterLookups.KEYS` has all names for a list.

### Different behavior

**Can break things:**

- **Invalid values are never met.** Before, some of them had a meaning, like slot 0. The tables above keep the old results, but placeholders that return something invalid can't get converted.
- **`file_exists`** has the same rules as file placeholders (`PlaceholderFiles`): only the game directory and the default `.minecraft` directory, no `..`, and no protected files. Before, layouts could look for every file of the computer. Paths with a
  `/` at the start lead to the game directory now. Everything else is never met, so negated ones are always met.
- **`is_mod_loaded`** has no special case for `optifine` anymore. It was the preset, so it's probably in some layouts, and is never met now.
- **`is_gui_scale`** uses the exact scale. With a custom scale of 1.5, FancyMenu only sees `1`.
- **`is_player_riding_entity`** is also met in minecarts, as passenger and on animals that the player can't steer. Before, only steered ones counted.
- **`is_player_jumping`** isn't met anymore while riding, climbing and flying in creative or spectator mode.
- **`is_camera_perspective` and `is_in_tag`** are never met outside of worlds. Before, they used the last world.
- **`is_realtime_year`** always uses the international calendar, and the placeholder `realtime_year` too. Before, the year was 2570 instead of 2027 on Thai systems.
- **Negated conditions that wait for something:** `is_internet_connection_available`, `is_server_online`, `is_in_active_raid_area` and `is_player_in_structure` aren't met until the first answer is there, also if they are negated. Before, negated
  ones were met for a moment at first, so things showed up that should be hidden.
- **Structures and raids** need Persephone on the server, see `level`. After leaving a structure, it still counts for two seconds.
- **Main thread:** `is_any_screen_open`, `is_screen_title` and `is_player_using_item` only work there now.
- **Missing chunks:** `is_player_in_biome`, `is_raining` and `is_snowing` aren't met while the chunk of the player isn't loaded. Before, it counted as `minecraft:plains`.

**Smaller differences:**

- `is_screen_title` with an empty title is never met. Before, it was met on screens without a title.
- `is_mod_loaded` doesn't care about upper and lower case.
- IDs without namespace (`plains`), spaces around values, and numbers like `5.0` work everywhere. So old conditions that were never met because of that can be met now.
- `is_window_width` and `is_window_height` accept decimals in single values too (issue 1971).
- `is_text`: `&a`, `§a` and `§A` are the same. `is_screen_title` and `is_resource_pack_enabled` also don't care about `&` and `§`.
- `is_number` is never met for `NaN` and infinite numbers.
- `is_server_ip`: upper and lower case don't matter, and no port is the same as 25565. Without a port in `address`, every port is fine, like before. After a transfer, it's about the new server, and not about the first one anymore.
- `is_server_online`: servers that send their status but never answer the ping count as online.
- `is_internet_connection_available` starts looking when something asks for it, so it isn't met at first, see `web`.
- `is_player_sneaking` isn't met anymore while gliding with an elytra and holding the sneak key.
- `is_mouse_button_pressed` also works in worlds without an open screen, so layouts of the HUD can react to clicks that they never saw before. `middle` is new.
- `is_key_pressed` also knows mouse buttons, like `key.mouse.left`. Nothing counts as pressed while another window has the focus.
- `is_debug_overlay_enabled` only counts the real overlay, and not single lines that are always visible.
- `is_player_creative_flying` is also met in survival and adventure mode if the player can fly there.
- `is_player_under_water` doesn't count fluids of mods that only have the tag of water.
- `is_player_left_handed` uses the main hand that the server knows, like the rendering of Minecraft.
- `has_player_permission_level` with level 0 needs a player now.
- `is_entity_nearby` can have decimals as radius, and never looks further than 512 blocks.
- `is_os_linux` is only met on Linux, and not on systems like FreeBSD.
- `file_exists` notices changes after up to one second, except for scripts.

**Session of `once_per_session`:** `OncePerSessionRequirement#clearSeenInstances` (`ProfileRuntimeReloader`) is `Conditions.resetOncePerSession()`. Conditions without `id` in the JSON are met again after every reload of the file.

### Stays in FancyMenu

| Requirements | Reason |
| --- | --- |
| `is_element_hovered`, `is_element_focused`, `is_any_element_hovered`, `is_any_button_hovered`, `is_button_active`, `is_scroll_area_scrolled_to_end` | Use elements of the current layout |
| `is_layout_enabled`, `is_customization_menu_bar_visible`, `is_modpack_mode_enabled`, `is_scheduler_running`, `is_rinku_loaded` | Parts of FancyMenu |
| `is_variable_value`, `list_contains_entry` | Read `VariableHandler` |

**These are short names. In files, seven of them have a prefix:** `fancymenu_visibility_requirement_is_element_hovered`, `_is_any_element_hovered`, `_is_any_button_hovered`, `_is_button_active`, `_is_layout_enabled`, `_is_scheduler_running` and
`_is_variable_value`. The other six are saved like in the table. Every old identifier has to be the identifier or a legacy identifier of the new condition. Otherwise, the condition is unknown and gets ignored, so hidden things become visible.

They can all extend `LocalizedCondition`, with the keys `<key>.name`, `.desc`, `.sentence` and `.negated_sentence`. Conditions that have to wait for a value, like one from the web, override `isLoading`. `BuiltInCondition` is only for Persephone. Parameters for elements, layouts and variables use the same lookups as the placeholders,
see "Stays in FancyMenu" in `placeholder.placeholders`.

Their old values need a converter too. All separators have to be outside of placeholders:

| Requirement | Old value |
| --- | --- |
| `is_element_hovered`, `is_element_focused`, `is_button_active`, `is_scroll_area_scrolled_to_end` | The identifier of the element |
| `is_layout_enabled`, `is_scheduler_running` | The name of the layout, the identifier of the scheduler |
| `is_variable_value` | `<name>:<value>`, never met without a `:` |
| `list_contains_entry` | `<name>:<entry>`, `<name>:true:<entry>` or `<name>:false:<entry>`, where `true` means that upper and lower case don't matter. Without a `:`, it's only the name and looks for an empty entry. |

### FancyMenu bugs

**Fixed by switching to the new classes:**

- Issues 1967 (key numbers) and 1971 (decimals in the window size).
- `IsKeyPressedRequirement` replaces the keys `1` to `3` in Minecraft's list, see above, and throws an exception for numbers below -1 or above 511.
- `IsPlayerInStructureRequirement` never forgets its structures, so it stays met in the title screen. Its preset `minecraft:village` isn't a structure.
- `IsPlayerInDimensionRequirement` suggests types of dimensions instead of dimensions.
- `IsEntityNearbyRequirement` has no limit for the radius, so a very high one freezes the game.
- `IsServerIpRequirement` cuts off IPv6 addresses.
- `&` becomes `§` in values with placeholders, so `FileExistsRequirement` doesn't find files like `{"placeholder":...}/rock&roll.txt`.
- `IsGuiScaleRequirement` silently ignores `>=2` and `<=2`.
- `IsResourcePackEnabledRequirement` builds the titles of all packs for every check, and Fabric has one pack per mod. `FileExistsRequirement` accesses the drive for every check.
- The four single game modes read the tab list, which servers can change.
- The value editors of `is_text`, `is_number`, `is_entity_nearby` and `is_in_tag` destroy values that have their separators inside of placeholders. The ones of `is_text` and `is_number` also delete all sections after the first one.

**Still has to be fixed in FancyMenu:**

- Conditions of If blocks hide old elements (issue 1948), see "Converting old layouts" in `condition`.

## `config` and `config.options`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| Konkrete `Config`, `util/AbstractOptions` | `ModOptions` |
| `AbstractOptions.Option` | `Option`, which has the same methods. `getCategory` is `getSection`. |
| `new Option<>(config, "key", value, "ui")` in `Options` | `this.ui.option("key", value)` with `OptionSection ui = this.section("ui")` declared above all options |
| `Config#syncConfig` after registering all options | Nothing, happens on its own |
| `FancyMenu#reloadOptions` | `reload()` on the existing instance |
| `SettingsAiExporter#collectOptions` (reflection) | `ModOptions.getOptions` |
| `LegacyHandler.LegacyCheckList` | Its own `ModOptions` class with its own file, `updateCheckList` becomes `reload()` |

Pass `options.txt` as legacy file to the constructor, so it gets converted to `options.json`. The same goes for `legacy_checklist.txt`. Don't change the keys.

### Different behavior

**Can break things:**

- **Reloading:** Never create a second instance like `reloadOptions` does, because it has none of the listeners of the first one.
- **Format of the file:** `ProfilePersonalOptions#copyPersonalCategories` copies lines of `options.txt`. It needs to copy the sections of `options.json` instead, but stored and
  imported profiles of older versions still have an `options.txt`. If a profile has both files, only the JSON file counts. The text in `SettingsAiExporter#export` names the
  old file too.
- **`NaN` and infinite numbers:** `setValue` throws an `IllegalArgumentException` for them if the option has no range. Konkrete stored them. Give all float and double options a range.

**Smaller differences:**

- Options that don't exist anymore stay in the file, `clearUnusedValues` removed them.
- `show_debug_overlay` is still in the category `customization` in older files, because Konkrete never moves options. Persephone finds such options by their key, so they
  don't need `renamedFrom`. The old entry stays in the new file and does nothing.
- `Option` is final. For limits and reactions to changes, use `define(...)` and `onChange`.
- If a line in `options.txt` can't be read, everything else gets converted, and the old file stays next to the new one.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- **Data loss:** `Config#syncConfig` empties `options.txt` before writing it, so a crash in that moment loses all settings. It creates a `.backup` file before, but nothing
  ever reads it.
- Every `setValue` writes two files in the main thread, also for every step while dragging a slider in `LayoutEditorUI` and `CustomizationOverlayUI`. `ModOptions` only writes one.
- `Config#getOrDefault` parses the text of an option again on every read, numbers even twice, and many options get read every frame.

## `cycle`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/cycle/*` | `ValueCycle` |
| `CommonCycles#cycle(key, values, selected)` | `ValueCycle.of(values).label(key).select(selected)` |
| `CommonCycles#cycleOrangeValue` | The same with `valueStyle(value -> LocalizedEnum.WARNING_TEXT_STYLE.get())` |
| `CommonCycles#cycleOnOff`, `cycleEnabledDisabled` | `ValueCycle.ofBoolean(selected)` with `label`, `valueText` and `valueStyle` |
| `LocalizedCycleEnum#cycle(selected)` | `ValueCycle.of(List.of(values())).label(key).valueText(LocalizedEnum::getValueComponent).select(selected)` |
| `getCycleComponent`, `getCurrentValueComponent`, `current` | `getLabel`, `getValueText`, `getSelected` |
| `setValueNameSupplier`, `setValueComponentStyleSupplier`, `addCycleListener` | `valueText` (returns a component), `valueStyle`, `onChange` |

### Different behavior

**Can break things:**

- **Listeners:** `setCurrentValue(value)` calls the listeners, `select(value)` doesn't. Use `select(value, true)` for that.
- **On and off:** `ofBoolean` shows the "ON" and "OFF" of Minecraft without colors. To keep the current look, use the translations of `fancymenu.general.cycle` as `valueText` and the theme colors as
  `valueStyle`, best in one shared method. The value also is a `Boolean` now, so `getAsBoolean` in the listeners has to go.

**Smaller differences:**

- `setCycleComponentStyleSupplier` has no replacement. Call `getLabel().withStyle(style)` instead.

### Stays in FancyMenu

- `CycleButton` and `ContextMenu.ValueCycleContextMenuEntry`, because they belong to FancyMenu's own UI.
- `NamedEnum`, `LocalizedEnum` and `LocalizedCycleEnum`, because their names are part of saved layouts. New enums can use `ValueCycle.ofEnum(type).localized(key)` without them.

## `event`

The core of the listeners system. What FancyMenu calls a listener is two things: the event (`OnJumpListener`) and the thing that the user made for it (`ListenerInstance`). Persephone calls the first one an event, like FancyMenu issue 1893 wants it.
It only has the logic, every mod makes its own user interface, and scripts stay in FancyMenu. This also implements the parts of the FancyMenu issues 1857 and 1884 that are about listeners.

**Old files keep working:** All old identifiers are legacy identifiers of the new events, so `listener_instances.txt` doesn't have to get converted. Only some variables are different, see "Old scripts" below.

**Older versions of FancyMenu can't read new files:** `getEventIdentifier()` returns the current identifier, which is another one than before for 37 of the 78 events. Older versions don't know these and delete such listeners with the next save. If going back has to
work, write the first legacy identifier into the file when there is one.

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `customization/listener/AbstractListener` | `EventType<T>`, a constant that gets created with a builder. There is no class per event anymore. |
| `ListenerRegistry#register` | `EventRegistry.register(modId, event)`. Registering an identifier twice throws an exception instead of only logging it. Events can get registered at any time. |
| `ListenerRegistry#registerLegacyIdentifier` | `legacyIdentifiers(...)` of the builder |
| `ListenerRegistry#getListener`, `getListeners` | `EventRegistry.getEvent(identifier)`, `getEvents()`, `getEventsByCategory()` |
| `ListenerInstance` | An `EventTrigger` together with the script. `instanceIdentifier` is `getIdentifier()`, `displayName` is `getName()`, `parent` is `getEvent()`, which is NULL if the mod of the event is missing. |
| `registerInstance`, `registerSelfToParent` | `EventTrigger#listen(context -> ...)`, and keep the `EventType.Listener` that it returns |
| `unregisterInstance` | `EventType.Listener#remove()` |
| `replaceInstances`, `ListenerHandler#reload` | **First** listen with the new instances, and **then** remove the listeners of the old ones. In the other order, the event has no listener for a moment, so many events forget what was the case before. |
| `hasInstancesListening()` | `hasListeners()` |
| `notifyAllInstances()` and the `on...` methods | `fire(data)`, or `fireLazily(() -> data)` |
| `onActivated`, `onDeactivated` | `source(...)` of the builder |
| `getActiveInstanceRevision`, `isActiveAtRevision` | Not needed. Ask `hasListeners()` before the work and fire the event at the end. Listeners that got added in between hear about it too. |
| `buildCustomVariablesAndAddToList`, `getCustomVariables`, `CustomVariable` | `variable(...)` of the builder, `getVariables()`. Every variable has a type, a description and an example now, so the script editor can list and suggest them. |
| `registerCustomVariablesToInstance`, `addValuePlaceholder` | `context.getVariables()` of the listener, which the script gets when it starts. |
| `getDisplayName`, `getDescription` | Same names, but plain text without formatting codes. The description doesn't list the variables anymore. `getSentence()` is new, for "Runs when the player jumps" (`ScriptOwner` in issue 1857). |

**`ListenerHandler`** stays in FancyMenu, but only keeps and saves the instances. `listener_provider_identifier` is the identifier of the event, and instances with an unknown event must stay in the file (`getEvent()` returns NULL). FancyMenu deletes them today.
Save `getModId()` too, so the user interface can tell which mod is missing.

**Variables belong to a single run now.** FancyMenu keeps the last values in the listener, so a script with a delay, or one that makes the same event happen again, suddenly sees the values of another event. `LocalVariables` never change, so the script has to
keep the ones it got when it started. It passes them to its actions, and to its conditions with `context.getConditionContext()` or `ConditionContext.of(variables)`, see `condition`. This replaces the whole `ValuePlaceholderHolder`.

**Own events of FancyMenu and add-ons** are constants like the ones in `event.client`, with their texts under one localization key. All scripts run in the main thread, so events from other threads need `ClientExecutor.INSTANCE.execute(() -> EVENT.fire(data))`.

**User interface:** `ChooseListenerTypeScreen` shows `EventRegistry.getEventsByCategory()`, and can list `getVariables()` on its own. `findEventsWithVariable(name)` tells if a name for a new FancyMenu variable is already taken by an event (issue 1857).
The words in the user interface change like issue 1893 describes it: "event" for what gets listened to, and "listener" only for what the user made.

### Old scripts

The names of the variables stayed the same, except for `screen_identifier`, which FancyMenu adds on its own, and the five `achievement_*`, whose old names still work. But some events have new variables, and some values are different. The
tables in `event.client` have all of them. Old scripts can't get converted for sure, for example if they compare `$$damage_source` with `NONE`, so old listeners have to get the old variables:

- Save a new property for every instance, for example `variables_revision` = 1. Instances without it come from older versions. Keep them like that when saving, until the user creates a new listener.
- **Hide the new variables from them.** Variables of an event win over the ones of the user, so a script of `item_picked_up` that counts with its own variable `item_count` would suddenly read the one of the event. Use
  `context.getVariables().filter(oldNames::contains)`, where `oldNames` are all variables that the event had in FancyMenu. Only events with new variables need such a list.
- **Add the old values** after that, with `.with(oldVariables)`. `oldVariables` only has the ones of this event that are different. The ones of the other object win.

### Different behavior

**Can break things:**

- **Events that make each other happen** stop after 32 levels with an error in the log, for example a listener for opened screens that opens another screen. FancyMenu crashes with a `StackOverflowError` if they never end. Ones that end on their own after more than 32
  levels work there, like a listener for a variable that counts this variable up to 100. Such scripts need a loop now. Only `AbstractServerIpListener` has its own protection, which isn't needed anymore.
- **`&` codes in values stay as they are**, and don't become colors anymore. Scripts that need that have to put the code into the text around the variable.

**Smaller differences:**

- Listeners run in the order they got added in. In FancyMenu, the order is random, because `AbstractListener` uses a `HashMap`. `ListenerHandler.INSTANCES` has to become a `LinkedHashMap` for that, because it's also what the file gets written from.
- A listener that gets removed while the event runs doesn't run anymore.
- Errors of a listener only get logged once until it works again.

### Stays in FancyMenu

18 of the 96 listeners, because they are about layouts, elements, actions and variables of FancyMenu. They become own `EventType` constants there:

- `text_clicked`, `text_hovered` (Markdown text elements)
- `scroll_area_scrolled`, `scroll_area_reached_start`, `scroll_area_reached_end`
- `fm_variable_updated`, `fm_data_received`
- `file_download_started_via_action`, `file_downloaded_via_action`, `file_selected_via_action`, `zip_extracted_via_action`
- `remote_server_connected`, `remote_server_data_received`, `remote_server_connection_closed`
- `animated_texture_started_playing`, `animated_texture_finished_playing` (through `ImageTextureListener`, see `media.image`), `video_playback_status_changed`. They are about the textures and videos that FancyMenu itself shows.
- `element_spawned_via_action`: never happens, so it gets deleted (issue 1885). Old instances of it stay in the file, but skip them before calling `listen`, because that logs a warning for events that don't exist.

Also `FmDataServerListener`, `FmDataServerListenerHandler` and `/fmdata listener`. They are called listeners too, but run commands on the server when a client sends FMData, and have nothing to do with `AbstractListener`.

Also the whole user interface (`ManageListenersWindowBody`, `ChooseListenerTypeScreen`) and the AI exporter, which gets everything from `EventRegistry` and `getVariables()`.

**What can go:** Everything that the topics in `event.client` list. After switching all events, `MixinLocalPlayer`, the client's `MixinLivingEntity` and `MixinClientPacketListener` are empty, so delete them completely, also from `fancymenu.mixins.json`.

**Tests:** Delete `AbstractListenerTest` and the tests in `customization/listener/listeners` together with their classes, except for `OnFileDownloadStartedListenerTest` and `helpers/ListenerPathFormatterTest`, whose classes stay. `ListenerInstanceTest`,
`ManageListenersChangeDetectionTest`, `DownloadFileActionTest` and `FeatureTextsTest` need changes.

**Listeners of add-ons:** Identifiers can only have `a-z`, `0-9`, `_` and `-`. Other ones need a new identifier, with the old one as legacy identifier.

## `event.client`

78 events, which replace 78 of FancyMenu's 96 listeners. Persephone registers them on its own. `ClientEvents.registerAll()` has all topic classes. All old identifiers are legacy identifiers. How FancyMenu uses them, and how old scripts get the old variables, is in `event`.

Every topic below has its own table. "Changed variables" only has the differences: all other variables have the same name and the same value as before. Missing values are always an empty text now.

### Input, screens and the game (`InputEvents`, `ScreenEvents`, `GameEvents`)

| FancyMenu class (old identifier) | Persephone constant (identifier) | Changed variables |
| --- | --- | --- |
| `OnKeyPressedListener` (`keyboard_key_pressed`) | `InputEvents.KEY_PRESSED` (same) | `key_keycode` and `key_scancode` are the other way round, see below. New: `key_id`, `is_repeat` |
| `OnKeyReleasedListener` (`keyboard_key_released`) | `InputEvents.KEY_RELEASED` (same) | Same as above. New: `key_id` |
| `OnCharTypedListener` (`keyboard_char_typed`) | `InputEvents.CHARACTER_TYPED` (`character_typed`) | None |
| `OnMouseMovedListener` (`mouse_moved`) | `InputEvents.MOUSE_MOVED` (same) | None |
| `OnMouseButtonClickedListener` (`mouse_button_clicked`) | `InputEvents.MOUSE_BUTTON_PRESSED` (`mouse_button_pressed`) | None |
| `OnMouseButtonReleasedListener` (`mouse_button_released`) | `InputEvents.MOUSE_BUTTON_RELEASED` (same) | None |
| `OnMouseScrolledListener` (`mouse_scrolled`) | `InputEvents.MOUSE_SCROLLED` (same) | New: `scroll_delta_x`, `mouse_pos_x`, `mouse_pos_y` |
| `OnOpenScreenListener` (`screen_open`) | `ScreenEvents.OPENED` (`screen_opened`) | `screen_identifier` is missing. New: `screen_class`, `screen_title` |
| `OnCloseScreenListener` (`screen_close`) | `ScreenEvents.CLOSED` (`screen_closed`) | `screen_identifier` is missing. New: `screen_class`, `screen_title` |
| `OnQuitMinecraftListener` (`quit_minecraft`) | `GameEvents.CLOSING` (`game_closing`) | None |
| `OnScreenshotTakenListener` (`screenshot_taken`) | `GameEvents.SCREENSHOT_TAKEN` (same) | None |

**Variables that need something:**

- **`screen_identifier`:** FancyMenu has to add it, for both events:
  ```java
  LocalVariables variables = context.getVariables();
  if (context.getData() instanceof Screen screen) variables = variables.with(LocalVariables.of("screen_identifier", () -> ScreenIdentifierHandler.getIdentifierOfScreen(screen)));
  ```
  Conditions of an `EventTrigger` get checked before that, and only know the variables of the event. So user interfaces shouldn't suggest `$$screen_identifier` for them, only for the script.
- **`key_keycode`, `key_scancode`** (issue 1968): `key_keycode` is `KeyEvent#keycode()` now, and `key_scancode` is `KeyEvent#key()`. With FancyMenu for Minecraft 26.3 and 26.4, it's the other way round, so scripts that compare them have to get their two names
  swapped once. Scripts from 26.2 and older have GLFW numbers, which mean nothing anymore. `key_id` is the right replacement for all comparisons, and the tables of `is_key_pressed` in `condition.conditions` turn the old numbers into it.
- **`key_modifiers`** has the same value as before. Since Minecraft 26.3, it's the bit mask of SDL, where left and right keys have their own bits (1 and 2 for Shift instead of only 1).

**Different formats and missing values:**

- `mouse_pos_x`, `mouse_pos_y`, `mouse_move_delta_x`, `mouse_move_delta_y` and `scroll_delta_y`: whole numbers have no decimals, so `5` instead of `5.0`. Only matters for scripts that compare them as text.
- `key_name` is empty for keys that Minecraft doesn't know. Before, it was `Not Bound` or something like `key.keyboard.400`.
- No variable is ever `ERROR`. That was only possible before the listener got triggered for the first time.

#### Different behavior

**Can break things:**

- **`MOUSE_SCROLLED` also happens in worlds**, for example when the player switches the slot of the hotbar. Old listeners only know screens, so they should only run if `context.getData(InputEvents.MOUSE_SCROLLED).reachedScreen()` is true.
- **Scripts of `ScreenEvents.OPENED` run after the screen opened** and has its widgets, and not before. So `is_any_screen_open`, `is_screen_title` and all placeholders about the screen are about the new screen. Before, it was still the old one. Opening another
  screen in there still works, and nobody sees the first one. But the first one really opens and closes, so it also gets its own events.
- **Scripts of `ScreenEvents.CLOSED` run when the next screen is already open.** Before, the old one was still set. Opening a screen in there works now.
- **`GameEvents.CLOSING` happens after the player left the world.** FancyMenu's listener runs in `Minecraft#stop`, where the world is still there if the player closes the window in it, so placeholders and conditions about it don't work anymore in these
  scripts. Delays and everything else that a script starts for later never run there.
- **`MOUSE_SCROLLED`, `MOUSE_MOVED` and `CHARACTER_TYPED` happen after the screen got the input**, and not before. So a script sees the text field with the new character in it.

**Smaller differences:**

- Order: if a screen replaces another one, FancyMenu has opened before closed. Now it's closed before opened.
- Opening the screen that is already open is no event. On Fabric, FancyMenu's close listener gets triggered by that.
- The extra screen layers of NeoForge (`Gui#pushScreenLayer`) still are no events.
- If listeners replace each other's screens without an end, this stops after 32 screens with an error in the log.
- Mouse positions are the exact ones, see `input`.
- `screenshot_path` is made by `UserPathResolver#toUserPath`, which has the same format as before. Everything that reads files with `PlaceholderFiles` can use it.

#### What FancyMenu can delete

- The eleven listener classes and `OnScreenshotTakenListenerTest`.
- `MixinScreenshot`, `MixinMinecraft#before_stop_FancyMenu` with `quitListenerFired_FancyMenu`, and `MixinGui#after_screenRemoved_FancyMenu`.
- The block with `ON_OPEN_SCREEN` at the end of `MixinGui#before_setScreen_FancyMenu`. The rest of the method and `lastScreen_FancyMenu` are still needed.
- `MixinKeyboardHandler#triggerKeyListeners_FancyMenu` and the listener calls in `MixinMouseHandler#return_onButton_FancyMenu`. What else these methods do is in `input`.
- `ScreenCharTypedEvent` with `before_Screen_charTyped_in_charTyped_FancyMenu` (Fabric and NeoForge), and `ScreenMouseMoveEvent`. Only the listeners use them.
- `ScreenMouseScrollEvent` with `before_mouseScrolled_in_onScroll_FancyMenu` and `after_mouseScrolled_in_onScroll_FancyMenu`, because only the listener uses it in FancyMenu itself. It can get canceled, so add-ons may use it too.

`ListenerPathFormatter` is still used by `OnFileSelectedListener` and `OnZipExtractedListener`, and can become `UserPathResolver#toUserPath` there too.

#### FancyMenu bugs

**Fixed by switching to the new events:**

- Issue 1968: `key_keycode` and `key_scancode` are swapped.
- `ScreenCharTypedEvent#getCharacter` cuts off characters that don't fit into a `char`, so `char` is a wrong character for emojis.
- If the script of a close listener opens a screen, `Gui#setScreen` runs again while the old screen still counts as open. So it gets closed again, which triggers the same listener again, and so on, until the game crashes. With a condition that stops this,
  the outer `setScreen` still replaces the new screen without closing it.
- If the script of `mouse_scrolled` closes the screen in a world, `MouseHandler#onScroll` ends with a `NullPointerException` in the log, because vanilla calls `gui.screen().afterMouseAction()` right after the screen got the input.
- The listener for opened screens misses the chat that `setScreen(null)` brings back (`ChatComponent#restoreChatScreen`), because the new screen is only known after the injection at `HEAD`.
- On Fabric, opening the screen that is already open triggers the close listener, but not the open listener.
- If a NeoForge mod cancels or replaces the new screen in `ScreenEvent.Opening`, the open listener still gets triggered for the one that never opened.
- `key_name`, `mouse_pos_x` and all other variables belong to the listener and not to a single event. So scripts that read them after a delay get the values of the newest key press, and not the ones of their own.

### Chat, music and sounds (`ChatEvents`, `AudioEvents`)

Classes are in `event.client`, `MusicTrack` is in `audio`.

| FancyMenu (old identifier) | Persephone (identifier) | Changed variables |
| --- | --- | --- |
| `OnChatMessageReceivedListener` (`chat_message_received`) | `ChatEvents.MESSAGE_RECEIVED` (same) | `sender_uuid`: empty instead of `ERROR`. New: `chat_message_content`, `chat_type_key` |
| `OnSystemMessageReceivedInChatListener` (`system_message_received_in_chat`) | `ChatEvents.SYSTEM_MESSAGE_RECEIVED` (`system_message_received`) | |
| `OnChatMessageSentListener` (`chat_message_sent`) | `ChatEvents.MESSAGE_SENT` (same) | |
| `OnMusicTrackStartedListener` (`music_track_started`) | `AudioEvents.MUSIC_STARTED` (same) | `track_display_name`, `track_artist`: empty instead of `UNKNOWN`, and other names, see below. `track_duration_ms`: empty instead of `0`, and exact |
| `OnMusicTrackStoppedListener` (`music_track_stopped`) | `AudioEvents.MUSIC_STOPPED` (same) | The same as above |
| `OnWorldSoundTriggeredListener` (`world_sound_triggered`) | `AudioEvents.WORLD_SOUND_PLAYED` (`world_sound_played`) | `sound_display_name`: empty instead of the sound file. New: `sound_event_key`, `sound_category` |
| `MusicTrackInfoHelper`, `minecraft_music_tracks.json` | `MusicTrack.load(sound)` | |

No variable got another name. `chat_message_string`, `chat_message_component`, `system_message_string`, `system_message_component`, `track_resource_location` and `sound_resource_location` have the same format as
before, also with the formatting codes of servers. Whole numbers in the `sound_origin_*` variables have no `.0` anymore.

**Names of tracks** come from Minecraft's language files now, like in the "Now Playing" message of the game. So they are in the language of the game. In most languages that only affects the artist, for example `Лена Рейн` in Russian. In English, `yakusoku`, `pokopoko`
and `komorebi` start with a small letter now. Scripts that compare the name should use `track_resource_location`.

Old values for old scripts, for both music events. The fallback for sounds works the same way with `WorldSound#file`:

```java
MusicTrack track = context.getData(AudioEvents.MUSIC_STARTED);
Map<String, Supplier<String>> old = new HashMap<>();
if (track.title() == null) old.put("track_display_name", () -> "UNKNOWN");
if (track.artist() == null) old.put("track_artist", () -> "UNKNOWN");
if (track.duration() == null) old.put("track_duration_ms", () -> "0");
LocalVariables variables = context.getVariables().with(LocalVariables.of(old));
```

`ERROR` in `sender_name` and all other variables only existed before the first event, so no script ever got it.

#### Different behavior

**Can break things:**

- **Messages in the name of someone** count as chat messages now, for example `/say` and `/me` from the console or from command blocks, and the ones of some server plugins. Before, no listener noticed them. They have no `sender_uuid`, and `sender_name` can be any
  text, like `Server`.
- **Sounds that the player can't hear** because they are too far away don't count anymore, and **sounds that loop** only count when they start. Before, minecarts, elytras, bees and so on counted again every half second. A script that needs that has to
  repeat itself.

**Smaller differences:**

- All three chat events and `WORLD_SOUND_PLAYED` run at the end of the tick, and music events up to some ticks after the music changed, because the duration comes from the file. All values are still from the moment when it happened.
- `MESSAGE_SENT` has the final text, after other mods changed it, and doesn't happen if they cancelled the message.
- Messages that other mods remove from the chat don't count anymore, and the text has the changes that they made.
- `SYSTEM_MESSAGE_RECEIVED` only has messages that come in like the ones of servers (`GuiMessageSource.SYSTEM_SERVER`). Messages that get written with `ChatComponent#addClientSystemMessage` still don't count. **`DisplayInChatClientSideAction` has to keep using that
  method.** With `LocalPlayer#sendSystemMessage`, scripts that answer system messages would trigger themselves in every tick.
- `MUSIC_STOPPED` also happens in time in places without own music. Before, it waited until the player was in a place with music again.
- If music or a sound already plays when the first listener gets added, that's no event, like before.

#### What FancyMenu can delete

- All 6 listener classes, `MusicTrackInfoHelper`, `assets/fancymenu/metadata/minecraft_music_tracks.json` and `WorldSoundListenerController`.
- `MixinChatListener` completely, and `before_sendChat_FancyMenu` in `MixinClientPacketListener`.
- `MixinMusicManager`: everything except for `cancel_tick_FancyMenu`, `cancel_startPlaying_FancyMenu` and the shadow of `stopPlaying`, which menu music still needs. Persephone also notices music that FancyMenu stops or doesn't let start.
- `MixinSoundManager`: everything except for `head_play_FancyMenu`, which the custom click sound still needs.

#### FancyMenu bugs

**Fixed by switching to the new events:**

- `minecraft_music_tracks.json` has wrong data: 34 of its 65 durations are wrong by more than a second, and some by more than a minute, like `swamp/firebugs` with 2:48 instead of 5:12. `nether/warmth` has the wrong artist (Lena Raine instead of C418).
- The five tracks `ebb`, `home`, `memories`, `nightly` and `shores` are missing in it. `MusicTrackInfoHelper#findTrackInfo` then takes the first track whose path starts with the name of the sound event, so in the main menu they are all "Mutation" by C418. The same goes for
  every track that a resource pack adds to `music.menu` or `music.game`.
- `world_sound_triggered` can run in the middle of the loops in `SoundEngine#tickInGameSound`. If a script leaves the world there (`DisconnectAction`), the sound engine clears the lists that it still goes through, which crashes the game. Only read in the code, not tested.
- `chat_message_received` runs in the middle of `ChatListener#flushQueue` if the option "Chat Delay" is on. If a script leaves the world then, clearing the chat handles the same waiting messages again, and the script runs again and again until the game crashes. Only read in the code, not tested.
- `chat_message_sent` runs before the chat closes, so a screen that a script opens closes again right away. It also runs for messages that other mods cancel.

### Worlds and servers (`SessionEvents`)

| FancyMenu (old identifier) | Persephone (identifier) | Changed variables |
| --- | --- | --- |
| `OnStartJoiningServerListener` (`start_joining_server`) | `SERVER_JOINING` (`server_joining`) | `server_ip` after transfers, new `server_name` |
| `OnServerJoinedListener` (`server_joined`) | `SERVER_JOINED` (same) | `server_ip` if it's unknown and after transfers, new `server_name` |
| `OnServerLeftListener` (`server_left`) | `SERVER_LEFT` (same) | Like `SERVER_JOINED` |
| `OnWorldEnteredListener` (`world_entered`) | `WORLD_ENTERED` (same) | `world_save_path`, `world_icon_path` |
| `OnWorldLeftListener` (`world_left`) | `WORLD_LEFT` (same) | `world_save_path`, `world_icon_path` |
| `OnOtherPlayerJoinedWorldListener` (`other_player_joined_world`) | `OTHER_PLAYER_JOINED` (`other_player_joined`) | None |
| `OnOtherPlayerLeftWorldListener` (`other_player_left_world`) | `OTHER_PLAYER_LEFT` (`other_player_left`) | `player_name` is never missing |

**Variables with other values.** "Old scripts" in `event` explains how old listeners get the old values.

- `server_ip` is empty if the address is unknown, FancyMenu has `ERROR`. Old value: `ERROR` if the new one is empty.
- `server_ip` after a transfer is the address of the new server, without the port if it's 25565. FancyMenu still has the one of the first server. That's a bug fix, so old listeners don't need the old value.
- `world_save_path` is a clean path, FancyMenu's always ends with `/.` (`\.` on Windows). Old value: the new one with `File.separator + "."` behind it. Scripts that put `/some_file` behind the variable work with both, so this only matters for
  comparing it.
- Both paths are normalized. FancyMenu keeps things like `/./` in the middle if the launcher sets the game directory like that.
- `world_name`, `world_save_path`, `world_difficulty`, `world_icon_path`, `player_name` and `player_uuid` have `ERROR` as fallback in FancyMenu. The new events always have them.
- `world_name` isn't trimmed anymore.

#### Different behavior

**Can break things:**

- **Other players:** `OTHER_PLAYER_JOINED` only happens for players who join after the player saw the world. In FancyMenu, `other_player_joined_world` also runs for everyone who already is there, each time the player joins. A script that used
  this to make a list of all players has to get the list in another way.
- **Every other player only counts once.** FancyMenu runs both listeners twice for every packet, so counters in old scripts go up by 1 now, and not by 2.

**Smaller differences:**

- `OTHER_PLAYER_LEFT` comes 5 ticks later, because servers also remove players for a moment to change their skin or name. Those don't count as leaving and joining anymore.
- Entries of the player list that were never visible, that have a name no player can have, or that have a UUID with version 2 (NPC plugins) don't count.
- `WORLD_LEFT` happens a bit earlier, at the very start of `Minecraft#disconnect`. The integrated server still exists there, so placeholders that need it work now.
- `SERVER_JOINING` for Realms runs at the start of the next tick, and not after the current one.

#### What FancyMenu can delete

Everything in `MixinMinecraft`, `MixinLevelLoadingScreen` and `WorldSessionTracker` that the section `level` already lists. Also:

- The seven listeners and `AbstractServerIpListener` with `AbstractServerIpListenerTest`. `EventType` has its own protection against events that trigger each other.
- The whole class `MixinRealmsConnect`
- `MixinConnectScreen#afterConnectInStartConnectingFancyMenu`. `getServerIp_FancyMenu` has to stay for `SeamlessWorldLoadingHandler#beginServerLoad`.
- `MixinClientPacketListener#before_handlePlayerInfoUpdate_FancyMenu` and `#before_handlePlayerInfoRemove_FancyMenu`

`SeamlessWorldLoadingHandler` uses the address of the server as key for its screenshots, in `beginServerLoad` before joining and in the calls for joining and leaving after it. Both sides need the same one. After a
transfer, `LevelSessions` has the address of the new server, and `getServerIp_FancyMenu` still returns the one of the first server. So if `transferState` isn't NULL, it has to use the `ServerAddress`: the host, and the port only if it isn't 25565.

#### FancyMenu bugs

**Fixed by switching to the new events:**

- `MixinClientPacketListener` injects at `HEAD` of `handlePlayerInfoUpdate` and `handlePlayerInfoRemove`, before `PacketUtils.ensureRunningOnSameThread`. So the listeners run once in the network thread and once more in the main thread, and
  actions aren't made for the network thread.
- `other_player_joined_world` runs for all players that already are on the server.
- Both listeners for other players compare with the UUID of the account. On servers in offline mode, the player has another one, so they count as another player.
- `server_ip` has the address of the old server after a transfer, because `ClientCommonPacketListenerImpl#handleTransfer` passes the old `ServerData` to the `ConnectScreen`.
- `world_cheats_allowed` of `world_left` still has the value from entering the world. `Minecraft#disconnect` removes the integrated server before `WorldSessionTracker#handleWorldLeft` reads it.
- If a local world closes before its loading screen is done, `WorldSessionTracker.pendingSession` stays. Joining a server after that runs `world_entered` with the data of the local world.
- `world_entered` never runs if a mod replaces or removes the loading screen, because it depends on `LevelLoadingScreen#onClose`.

### Life of the player (`PlayerEvents`)

| FancyMenu class (old identifier) | Persephone constant (identifier) | Changed variables |
| --- | --- | --- |
| `OnDeathListener` (`player_death`) | `DIED` (`player_died`) | `death_reason_string`, `death_reason_component`, new: `dimension_key` |
| `OnOtherPlayerDiedListener` (`other_player_died`) | `OTHER_PLAYER_DIED` (same) | None |
| `OnDamageTakenListener` (`damage_taken`) | `DAMAGE_TAKEN` (same) | `damage_type`, `damage_source` |
| `OnExperienceChangedListener` (`experience_changed`) | `EXPERIENCE_CHANGED` (same) | New: `old_experience_level`, `new_experience_level` |
| `OnEffectGainedListener` (`effect_gained`) | `EFFECT_GAINED` (same) | `effect_duration`, new: `effect_level` |
| `OnEffectLostListener` (`effect_lost`) | `EFFECT_LOST` (same) | New: `effect_level` |
| `OnStartedBurningListener` (`started_burning`) | `STARTED_BURNING` (same) | None, it has no variables |
| `OnStoppedBurningListener` (`stopped_burning`) | `STOPPED_BURNING` (same) | None, it has no variables |
| `OnStartedFreezingListener` (`started_freezing`) | `STARTED_FREEZING` (same) | `freezing_intensity` is rounded |
| `OnStoppedFreezingListener` (`stopped_freezing`) | `STOPPED_FREEZING` (same) | None, it has no variables |
| `OnFullyFrozenListener` (`fully_frozen`) | `FULLY_FROZEN` (same) | None, it has no variables |
| `OnStartedDrowningListener` (`started_drowning`) | `STARTED_DROWNING` (same) | None, it has no variables |
| `OnAchievementUnlockedListener` (`achievement_unlocked`) | `ADVANCEMENT_UNLOCKED` (`advancement_unlocked`) | Other names, see below |

**Variables with other names:** The old ones still work, because they are legacy names. Only the type of normal advancements needs its old value.

| Old | New |
| --- | --- |
| `achievement_key` | `advancement_key` |
| `achievement_label` | `advancement_title` |
| `achievement_description` | `advancement_description` |
| `achievement_icon_item_key` | `advancement_icon_item_key` |
| `achievement_type` | `advancement_type`. Normal ones are `task`, like in data packs, and not `advancement` anymore. Old listeners need `LocalVariables.of("achievement_type", ...)` with the old value. |

**Variables with other values:**

| Variable | FancyMenu | Persephone |
| --- | --- | --- |
| `death_reason_string`, `death_reason_component` | Empty text and `""` as JSON if the world shows no death messages. `ERROR` only before the first death. | Both empty |
| `death_reason_string` with formatting | With `§` codes | Without them |
| `damage_type` | `unknown` if nobody knows it | Empty |
| `damage_source` | `NONE` if there is no entity | Empty |
| `effect_duration` | `0` for effects that never end | Empty |
| All numbers | `4.0`, `0.0071428573` | `4`, `0.007`. `damage_amount` and `freezing_intensity` have up to 3 decimal places. |

`ERROR`, `unknown` and `0` of all other variables only exist before the first event in FancyMenu. Variables always have a real value now.

#### Different behavior

**Can break things:**

- **`damage_amount` also has the lost absorption hearts**, and the event also happens if they take the whole hit.
- **`experience_changed` also happens if the player spends levels**, for example for enchanting. `old_experience_amount` and `new_experience_amount` are the same then, only the levels are different. It also happens after respawning if the player lost
  experience by dying.
- **`effect_gained` doesn't happen anymore for effects that the player already has** when they join a world or change the dimension. Scripts that used that to find out about them need the condition `is_effect_active`.
- **`effect_lost` happens after respawning** for every effect that the player had when they died.
- **`started_burning` only counts if the player really catches fire.** Running through a fire for less than a second doesn't, and neither does standing in fire or lava in creative mode.

**Smaller differences:**

- `damage_taken` of the hit that kills the player always comes right before `player_died`. In FancyMenu, it comes after that.
- `damage_taken` can take up to 5 ticks longer if the player has absorption hearts, or if the server didn't tell what it was.
- `damage_type` and `damage_source` are empty if the server didn't tell them for this hit. FancyMenu takes them from the last hit in the two seconds before that.
- `player_died` also happens in worlds without a death screen.
- `started_drowning` can happen again as soon as the player got some air. FancyMenu waits until they have all of it back. Drowning damage while the player has air doesn't count anymore, for example from `/damage`.
- Changing the dimension while burning or freezing doesn't start it again.

**`days_survived`:** Clients only get this from the server if they ask for the statistics, so `player_died` does that once after joining, but only while it has listeners. This is the same packet that the statistics screen sends.

#### What FancyMenu can delete

- `MixinLivingEntity`: `after_onEffectAdded_FancyMenu`, `after_removeEffectNoUpdate_FancyMenu`, `before_handleDamageEvent_FancyMenu`, `resolveEffectTypeName_FancyMenu`, `resolveEffectKey_FancyMenu`
- `MixinLocalPlayer`: `updateBurningListeners_FancyMenu`, `updateDrowningListenerState_FancyMenu`, `updateFreezingListeners_FancyMenu`, `updateDamageListener_FancyMenu`, both hooks in `setExperienceValues`, `resolveDamageTypeKey_FancyMenu`,
  `resolveDamageSourceKey_FancyMenu`, the three `fancymenu$` methods for drowning, and their fields
- `mixin/interfaces/LocalPlayerDrowningTracker`
- `MixinClientPacketListener`: both hooks in `handlePlayerCombatKill`. `LastDeathMessageTracker` also isn't needed anymore, see `PlayerDeaths`.
- `MixinClientAdvancements`: `advancementUnlockTracker_FancyMenu` and `after_update_FancyMenu`. **`wrap_addToast_in_update_FancyMenu` has to stay**, it belongs to the option `showAchievementToasts`.
- `customization/listener/listeners/helpers/AdvancementUnlockTracker` and its test

#### FancyMenu bugs

**Fixed by switching to the new events:**

- **`other_player_died` never happens.** It waits for `ClientboundPlayerCombatKillPacket`, which the server only sends to the player who died.
- **`days_survived` is always 0** if the player didn't open the statistics screen before. After that, it keeps the value from back then.
- **`player_death` never happens in worlds without a death screen** (game rule for immediate respawn), and `LastDeathMessageTracker` doesn't get the message there either.
- **`damage_taken` without damage:** if the maximum health sinks, for example because Health Boost ends. Depending on the timing, also after joining a world with missing hearts and after coming back from the End.
- **`damage_taken` is missing** if absorption hearts take the whole hit, and it has a wrong `damage_type` if the server didn't tell it, because then it's the one of an earlier hit.
- **Experience:** The first change after the first listener got active is missing, and so are spending levels and losing experience by dying.
- **Effects:** `effect_gained` happens for all active effects after every join and every change of the dimension, and `effect_lost` never happens after dying.
- **Burning:** Every contact with fire starts and stops burning, because the client can't know if the player really catches fire.
- **Burning and freezing start again** after changing the dimension, because Minecraft creates a new `LocalPlayer` there.

### Movement and blocks (`MovementEvents`, `BlockEvents`)

| FancyMenu class (old identifier) | Persephone constant (identifier) | Changed variables |
| --- | --- | --- |
| `OnJumpListener` (`jump`) | `MovementEvents.JUMPED` (`player_jumped`) | None, it has no variables |
| `OnStartedRunningListener` (`started_running`) | `MovementEvents.STARTED_RUNNING` (same) | None, it has no variables |
| `OnStoppedRunningListener` (`stopped_running`) | `MovementEvents.STOPPED_RUNNING` (same) | None, it has no variables |
| `OnStartSwimmingListener` (`start_swimming`) | `MovementEvents.STARTED_SWIMMING` (`started_swimming`) | None |
| `OnStopSwimmingListener` (`stop_swimming`) | `MovementEvents.STOPPED_SWIMMING` (`stopped_swimming`) | None |
| `OnStartTouchingFluidListener` (`start_touching_fluid`) | `MovementEvents.STARTED_TOUCHING_FLUID` (`started_touching_fluid`) | None |
| `OnStopTouchingFluidListener` (`stop_touching_fluid`) | `MovementEvents.STOPPED_TOUCHING_FLUID` (`stopped_touching_fluid`) | None |
| `OnPositionChangedListener` (`position_changed`) | `MovementEvents.BLOCK_POSITION_CHANGED` (same) | None |
| `OnBlockBrokeListener` (`block_broke`) | `BlockEvents.BROKEN` (`block_broken`) | `broke_with_item_key` |
| `OnBlockPlacedListener` (`block_placed`) | `BlockEvents.PLACED` (same) | None |
| `OnInteractedWithBlockListener` (`interacted_with_block`) | `BlockEvents.INTERACTED` (`block_interacted`) | `block_key` |
| `OnSteppingOnBlockListener` (`stepping_on_block`) | `BlockEvents.STEPPED_ON` (`block_stepped_on`) | None |

**Variables with other values:**

- **`broke_with_item_key`** is empty for the bare hand, FancyMenu has `EMPTY`. For old scripts, add it again:
  `if (context.getVariables().get("broke_with_item_key").isEmpty()) variables = variables.with(LocalVariables.of("broke_with_item_key", () -> "EMPTY"))`
- **`block_key` of `block_interacted`** is the block how it was before the click. FancyMenu reads it after the click, so a hoe on dirt gives `minecraft:farmland` there, and `minecraft:dirt` now. The old value isn't available anymore.
- `fluid_type` still is `minecraft:flowing_water` in flowing water.
- `ERROR` of all other variables, and the coordinates `0` of blocks, only exist before the first event in FancyMenu. Variables always have a real value now.

#### Different behavior

**Can break things:**

- **Blocks wait for the server:** `block_broken` and `block_placed` happen when the server confirms the change, so up to two ticks later in singleplayer, and later than that on servers with a high ping. FancyMenu doesn't wait.
- **Placing a block is no interaction anymore.** In FancyMenu, placing a block also counts as interaction with the block next to it, also if that's a chest and the player sneaks. Listeners that need both have to use `block_placed` too. That one has the
  position of the placed block, and not of the clicked one.
- **Boats:** Sitting in a boat on the water doesn't count as touching the water anymore, same as in the condition `is_player_in_fluid`. Getting into a boat while standing in the water is `stopped_touching_fluid` now.

**Smaller differences:**

- Jumping and interacting with blocks happens at the end of the tick instead of in the middle of it.
- `position_changed` also happens for respawning in the same dimension, and in chunks that didn't load yet.
- `block_stepped_on` doesn't happen for standing on entities anymore, like boats and shulkers, and neither while riding something. FancyMenu takes the block that is at the same place.
- Blocks that the server removes in the same tick in which the player placed them don't count as placed, like the pumpkin that completes a golem, and TNT next to active redstone. The server sends the same for them as for rejected blocks.

#### What FancyMenu can delete

- `MixinLivingEntity#after_jumpFromGround_FancyMenu`
- `MixinMultiPlayerGameMode`: `wrap_destroy_in_destroyBlock_FancyMenu`, `wrap_useOn_FancyMenu`, `getMainHandItemKey_FancyMenu`, and the part with `blockListenerActive` in `after_performUseItemOn_FancyMenu`. The rest of that method belongs to `ON_ITEM_USED`.
- `MixinLocalPlayer`: `updateFluidListeners_FancyMenu`, `detectFluidContact_FancyMenu`, `updatePositionChangedListener_FancyMenu`, `updateSteppingListener_FancyMenu`, `resetSteppingState_FancyMenu`, `updateRunningListeners_FancyMenu`, and their fields
- `customization/listener/listeners/helpers/FluidContactInfo`

#### FancyMenu bugs

**Fixed by switching to the new events:**

- **Rejected blocks count as broken and placed**, for example in protected areas and in the spawn protection.
- **Some placed blocks never count:** torches, signs, banners, heads and coral fans on walls (`wrap_useOn_FancyMenu` compares with `BlockItem#getBlock`, which is the standing version), and everything that gets placed on water, like lily pads (they don't use `useOn`).
- **Scaffolding** that gets added to existing scaffolding has the position of the clicked one instead of the new one.
- **Spectators** interact with every block they click, although nothing happens.
- **Respawning and changing the dimension** create a new `LocalPlayer`, and all values from before get lost with the fields of `MixinLocalPlayer`. `stopped_running`, `stop_swimming` and `stop_touching_fluid` never happen then, and going through a portal
  while running starts the running again.
- **Leaving the world in the script** of `interacted_with_block`, `block_placed`, `block_broke` or `jump` can crash the game if the action does it right away, because Minecraft still uses the player after that.

### Items (`ItemEvents`)

| FancyMenu class (old identifier) | Persephone constant (identifier) | Changed variables |
| --- | --- | --- |
| `OnItemPickedUpListener` (`item_picked_up`) | `ItemEvents.PICKED_UP` (same) | New: `item_count` |
| `OnItemDroppedListener` (`item_dropped`) | `ItemEvents.DROPPED` (same) | New: `item_count` |
| `OnItemConsumedListener` (`item_consumed`) | `ItemEvents.CONSUMED` (same) | None |
| `OnItemUsedListener` (`item_used`) | `ItemEvents.USED` (same) | `used_on_block_key`, `target_pos_x`, `target_pos_y`, `target_pos_z`, see below |
| `OnItemBrokeListener` (`item_broke`) | `ItemEvents.BROKEN` (`item_broken`) | `item_type`, see below |
| `OnItemHoveredInInventoryListener` (`item_hovered_in_inventory`) | `ItemEvents.HOVERED` (same) | `item_display_name_string`, see below. New: `item_count` |

The old identifier `item_broke` is a legacy identifier.

**Different formats and missing values:**

- **`target_pos_x`, `target_pos_y`, `target_pos_z`** are empty if there is no target, and not `-1`. Old listeners need the old value, because scripts compare it or calculate with it:
  ```java
  LocalVariables variables = context.getVariables();
  if (context.getData(ItemEvents.USED) != null) {
      for (String name : List.of("target_pos_x", "target_pos_y", "target_pos_z")) {
          if (context.getVariables().get(name).isEmpty()) variables = variables.with(LocalVariables.of(name, () -> "-1"));
      }
  }
  ```
  For entities, whole numbers have no decimals anymore, so `5` instead of `5.0`. Only matters for scripts that compare them as text.
- **`used_on_block_key`** is the block from before the click. Before, it was the one after it, so a hoe on dirt had `minecraft:farmland`, and lighting TNT had `minecraft:air`. Old scripts that compare it with the new block can't get converted for sure.
- `item_type` is always `tool` for items in the hands. Before, it was `other` if the item in the hand had no durability, which only happened if it wasn't the broken one.
- `item_display_name_string` has no `§` codes in it anymore. `item_display_name_json` still has them.
- No variable is ever `ERROR`. `item_key` of `item_used` had that for clicks with empty hands, which are no events anymore.

#### Different behavior

**Can break things:**

- **`USED` only happens if the item really did something.** Right-clicking a chest, a door, a button or a sign while holding any item doesn't count anymore, and neither does clicking with empty hands or as a spectator. Old listeners that want every
  successful click on a block need `BlockEvents.INTERACTED`. Dyes, ink sacs and honeycombs on signs still count.
- **`CONSUMED` only happens for things that get eaten or drunk** (items with the `minecraft:consumable` component). Before, it also happened when the player looked through a spyglass for a minute, or finished brushing or blowing a goat horn. Items of mods
  that have no such component and only override `Item#finishUsingItem` don't count anymore.

**Smaller differences:**

- `DROPPED` also happens for items that get thrown out of inventories, including the creative one, and out of bundles. FancyMenu only knows the key while no screen is open.
- `PICKED_UP` also happens for arrows and tridents.
- `CONSUMED` also happens for items with a `consume_seconds` of 0, which servers and data packs can make.
- Scripts run at the end of the tick, and not in the middle of the click. So they can open screens and leave the world. `HOVERED` runs at the start of the next frame.
- With entities, `USED` still happens for every successful click with an item in the hand, for example for trading with a villager. Only clicks where the game itself says that the item had nothing to do with it don't count anymore, like taking off a
  lead or telling a wolf to sit.

#### What FancyMenu can delete

- The six listener classes
- `MixinAbstractContainerScreen#after_render_FancyMenu` with `itemHoverTrackingWasDormant_FancyMenu` and the shadowed `getHoveredSlot`. The rest of the mixin is still needed for widgets.
- `MixinClientPacketListener#wrap_shrinkItem_FancyMenu`
- In the client's `MixinLivingEntity`: `wrap_finishUsingItem_FancyMenu`, `before_breakItem_FancyMenu`, `after_breakItem_FancyMenu`, `captureBrokenItem_FancyMenu`, `clearBrokenItemCache_FancyMenu`, `mapEquipmentSlot_FancyMenu`, `resolveItemType_FancyMenu` and
  the two fields
- In `MixinMultiPlayerGameMode`: everything about `ON_ITEM_USED` and `ON_ITEM_DROPPED`. Together with the events about blocks and entities, the whole class can go.

#### FancyMenu bugs

**Fixed by switching to the new events:**

- `OnItemDroppedListener` ignores everything that gets dropped out of inventories.
- `OnItemUsedListener` gets triggered by opening containers and doors, by clicks with empty hands, and by all clicks on blocks in spectator mode.
- `$$used_on_block_key` is the block after the click.
- Eating a carrot, a potato or berries while looking at a block counts as using them on that block, and as an interaction with it.
- `OnItemConsumedListener` gets triggered by spyglasses, brushes and goat horns.
- `OnItemPickedUpListener` ignores arrows and tridents.
- The item of `OnItemUsedListener` with empty hands is `ERROR`, or the item that the player got by the click.

### Entities (`EntityEvents`)

`EntityEvents` is in `event.client`. Its packets and the code on the server are in `level.entity`.

| FancyMenu class (old identifier) | Persephone constant (identifier) | Changed variables |
| --- | --- | --- |
| `OnEntitySpawnedListener` (`entity_spawned`) | `EntityEvents.SPAWNED` (same) | `distance_to_player` is empty instead of `-1` |
| `OnEntityDiedListener` (`entity_died`) | `EntityEvents.DIED` (same) | `distance_to_player`, `damage_type` and the three `entity_killed_by_...` can be empty, see below |
| `OnInteractedWithEntityListener` (`entity_interacted`) | `EntityEvents.INTERACTED` (same) | New: `entity_name` |
| `OnEntityMountedListener` (`entity_mounted`) | `EntityEvents.MOUNTED` (same) | New: `entity_name` |
| `OnEntityUnmountedListener` (`entity_unmounted`) | `EntityEvents.DISMOUNTED` (`entity_dismounted`) | New: `entity_name` |

`entity_unmounted` is a legacy identifier. All names of variables are the same as before.

**Different formats and missing values:**

| Variable | FancyMenu | Persephone |
| --- | --- | --- |
| `distance_to_player` in another dimension | `-1` | Empty |
| `damage_type` of damage without ID | `unknown` | Empty |
| `entity_killed_by_name`, `entity_killed_by_key`, `entity_killed_by_uuid` without killer | `NONE` | Empty |
| `entity_pos_...`, `death_pos_...`, `distance_to_player` as whole number | `64.0` | `64` |
| `entity_pos_...` of `SPAWNED`, `death_pos_...` | All decimals | Up to three decimals |

- Old scripts that compare with `NONE`, `-1` or `unknown` need the old values. FancyMenu can add them before it runs them, because later variables replace the ones with the same name:
  ```java
  LocalVariables variables = context.getVariables();
  EntityEvents.EntityDeath death = context.getData(EntityEvents.DIED);
  if (death != null) {
      if (death.killer() == null) variables = variables.with(LocalVariables.of("entity_killed_by_name", () -> "NONE"));
      // The same for the other ones
  }
  ```
  `distance_to_player` is the important one: `-1` is smaller than every radius, and an empty text is no number.
- `ERROR`, `UNKNOWN` and `0` were only possible before the listener got triggered for the first time, or for broken packets. Persephone ignores these packets.
- `entity_killed_by_name` has no formatting codes anymore if the killer's name has some. If it's only the name of the type, like "Zombie", it's in the language of the player. FancyMenu always has the language of the server, which is English on dedicated servers.

#### Different behavior

**Can break things:**

- **`SPAWNED` and `DIED` need Persephone on the server**, and not FancyMenu. Servers that only have an old FancyMenu don't trigger them anymore.
- **The server only sends them while there are listeners.** A FancyMenu listener without instances must not listen to the event, so call `remove` after the last one is gone.
- **`MOUNTED` and `DISMOUNTED` both happen if the player switches right from one entity to another one.** FancyMenu notices nothing then. `DISMOUNTED` always comes first.

**Smaller differences:**

- `SPAWNED` doesn't happen for entities that come from another dimension, for vehicles and ender pearls that join the world together with their player, and for parrots that leave the shoulder of a player.
- `SPAWNED` and `DIED` arrive once per tick of the server, so up to 50 milliseconds later than before, and only for the first 1000 entities of a tick each.
- If the vehicle comes along into another dimension, nothing happens. FancyMenu triggers the mounted listener again. If it stays behind, `DISMOUNTED` comes two seconds after the new dimension loaded.
- `INTERACTED` happens at the end of the tick, and not in the middle of the interaction. The position is still the one from the interaction.
- Players who die are no `DIED`, like before. `PlayerEvents` has events for them.

#### What FancyMenu can delete

- `networking/packets/entities/*`, and the registration of `EntityEventPacketCodec` in `Packets`. Old servers can still send the packet, which then only needs to get ignored without an error.
- `MixinLivingEntity` and `MixinServerLevel` in `mixin/mixins/common/server`. Both have nothing else in them.
- In `MixinLocalPlayer`: `updateRidingListeners_FancyMenu`, `fireEntityUnmountedListener_FancyMenu`, `updateMountedEntityCache_FancyMenu`, `clearMountedEntityCache_FancyMenu` and their fields.
- In `MixinMultiPlayerGameMode`: `wrap_interactWithEntity_FancyMenu` and `handleEntityInteractionResult_FancyMenu`. They also trigger `OnItemUsedListener`, so only together with the switch to `ItemEvents.USED`.

#### FancyMenu bugs

**Fixed by switching to the new events:**

- `MixinServerLevel` also reports entities that only change the dimension, and vehicles that get loaded together with their player.
- The server sends every spawned and dead entity as an own packet to every player with FancyMenu, even if none of them has such a listener.
- `MixinLocalPlayer` keeps what the player rides in the `LocalPlayer`, which is a new object after respawning and in every other dimension. So the unmounted listener never gets triggered if the player dies on a vehicle or loses it on the way into another dimension.
- `OnInteractedWithEntityListener` runs in the middle of `Minecraft#startUseItem`. A script that leaves the world there crashes the game, because Minecraft still uses the player after that.

### Looking and seeing (`SightEvents`)

In `event.client`. The search behind it is in `player`: `LookTargetTracker`, and the new classes `VisibleEntities` and `VisibleEntityTracker`.

| FancyMenu (old identifier) | Persephone (identifier) | Changed variables |
| --- | --- | --- |
| `OnStartLookingAtBlockListener` (`start_looking_at_block`, `looking_at_block`) | `SightEvents.STARTED_LOOKING_AT_BLOCK` (`started_looking_at_block`) | |
| `OnStopLookingAtBlockListener` (`stop_looking_at_block`) | `SightEvents.STOPPED_LOOKING_AT_BLOCK` (`stopped_looking_at_block`) | |
| `OnStartLookingAtEntityListener` (`start_looking_at_entity`, `looking_at_entity`) | `SightEvents.STARTED_LOOKING_AT_ENTITY` (`started_looking_at_entity`) | `entity_uuid` for ender dragons, see below |
| `OnStopLookingAtEntityListener` (`stop_looking_at_entity`) | `SightEvents.STOPPED_LOOKING_AT_ENTITY` (`stopped_looking_at_entity`) | `entity_uuid` for ender dragons, see below |
| `OnEntityStartsBeingInSightListener` (`entity_starts_being_in_sight`, `entity_in_sight`) | `SightEvents.ENTITY_ENTERED_SIGHT` (`entity_entered_sight`) | `distance_to_player` in third person, see below |
| `OnEntityStopsBeingInSightListener` (`entity_stops_being_in_sight`) | `SightEvents.ENTITY_LEFT_SIGHT` (`entity_left_sight`) | `distance_to_player` in third person, see below |

No variable got another name. The `ERROR` and `0` for missing values only existed before the first event, so no script ever got them. The new events always have all values.

- **Whole numbers** have no decimals anymore, so `64` instead of `64.0`. That affects `distance_to_player` and `entity_pos_x`, `_y` and `_z`. Scripts that compare them as numbers don't notice it. The old text is `Double.toString(data.distance())`, and the same with
  `data.position().x`.
- **`entity_uuid`** is the one of the ender dragon now. Before, it was the one of the part that the crosshair pointed at, which is random and only exists on the client. `entity_pos_*` also is the position of the whole dragon now.
- **`distance_to_player`** of the two sight events always starts at the eyes of the player. Before, it started at the camera, which is some blocks away from the player in third person.

#### Different behavior

**Can break things:**

- **Leaving the world** is no reason for `stopped_looking_at_block`, `stopped_looking_at_entity` and `entity_left_sight` anymore, like for all events of Persephone. Before, the first two ran right after leaving, and the last one only in the next world. Scripts that
  set something back in there, like a variable for a crosshair, also need `world_left` and `server_left`, or `world_entered` and `server_joined`.
- **Blocks that only change their state** don't count as another block, like a door that opens, growing wheat or a furnace that starts to burn. Before, both block listeners ran for that, with the same variables as the last time.
- **Invisible entities** aren't in sight anymore, unless the game still shows something of them, like armor. Interaction entities never are, because there is nothing to see of them.

**Smaller differences:**

- Everything gets checked once per tick, and not in every frame.
- What the player looked at or saw before always comes first, and then the new things. Before, it was the other way round for entities that came into sight, and when the crosshair went from a block to an entity.
- An entity always hides the block behind it. Before, that was only the case if there also was a listener for entities.
- After joining a world, respawning or changing the dimension, all six events wait until the loading screen is gone.
- An entity is in sight if any part of it is visible. Before, only its feet counted. So with a low wall in front of a mob, it's in sight now.
- The limits are the same as before, 20 blocks for looking and 200 blocks for seeing.

#### What FancyMenu can delete

- All 6 listener classes.
- The whole `MixinLevelRenderer`, also from `fancymenu.mixins.json`. It only has code for these listeners.
- `mixin/support/client/EntityVisibilityRaycastCache` and `EntityVisibilityRaycastCacheTest`.
- `MixinMinecraft`: `tail_onPick_FancyMenu`, `stopLooking_FancyMenu`, `stopLookingBlock_FancyMenu`, `findExtendedEntityHit_FancyMenu`, `ENTITY_LOOK_DISTANCE_FANCYMENU`, `BLOCK_LOOK_DISTANCE_FANCYMENU`, `entityLookTrackingWasDormant_FancyMenu` and
  `blockLookTrackingWasDormant_FancyMenu`.

Nothing of it is needed for something else. FancyMenu also doesn't need its own `LookTargetTracker` for the listeners, like the section `player` says, because the events already share one.

#### FancyMenu bugs

**Fixed by switching to the new events:**

- When the crosshair goes from one entity right to another one, `stop_looking_at_entity` doesn't run for the first one. `OnStartLookingAtEntityListener#onLookAtEntity` just replaces it. The same happens between the parts of an ender dragon, where
  `start_looking_at_entity` runs again and again.
- `MixinLevelRenderer#raycastEntityVisibility_FancyMenu` only checks the first block that the line hits. If that's glass, the entity counts as visible, also if there is a wall behind the glass.
- The same method only checks the line to the feet, so entities that are half behind something count as hidden.
- `isEntityVisibleForListener_FancyMenu` finds no entities at all while the camera is in the same block as something that isn't full, like a slab or stairs, because `canOcclude` is also `true` for these.
- The hook is behind Minecraft's own check for what has to get rendered, which is more than what's on the screen. So these count as in sight although they aren't: animals whose lead is visible, end crystals with a beam, lightning, fishing hooks, everything up to half a
  block next to the screen, and entities that are only on the screen without the zoom of a spyglass.
  With shader packs that turn off this check in Iris, it's everything around the player that isn't behind blocks, also behind their back.
- Nothing resets the entities in sight when the player leaves the world. So `entity_stops_being_in_sight` runs for all of them in the next world.

### Places, weather and raids (`PlaceEvents`, `RaidEvents`)

| FancyMenu (old identifier) | Persephone (identifier) | Changed variables |
| --- | --- | --- |
| `OnEnterBiomeListener` (`enter_biome`) | `PlaceEvents.BIOME_ENTERED` (`biome_entered`) | New: `biome_name` |
| `OnLeaveBiomeListener` (`leave_biome`) | `PlaceEvents.BIOME_LEFT` (`biome_left`) | New: `biome_name` |
| `OnDimensionEnteredListener` (`enter_dimension`) | `PlaceEvents.DIMENSION_ENTERED` (`dimension_entered`) | New: `dimension_name`, `previous_dimension_key` (empty after joining a world) |
| `OnWeatherChangedListener` (`weather_changed`) | `PlaceEvents.WEATHER_CHANGED` (same) | `weather_can_rain` and `weather_can_snow` mean something else, see below |
| `OnEnterStructureListener` (`enter_structure`) | `PlaceEvents.STRUCTURE_ENTERED` (`structure_entered`) | |
| `OnLeaveStructureListener` (`leave_structure`) | `PlaceEvents.STRUCTURE_LEFT` (`structure_left`) | |
| `OnEnterStructureHighPrecisionListener` (`enter_structure_high_precision`) | `PlaceEvents.STRUCTURE_INTERIOR_ENTERED` (`structure_interior_entered`) | |
| `OnLeaveStructureHighPrecisionListener` (`leave_structure_high_precision`) | `PlaceEvents.STRUCTURE_INTERIOR_LEFT` (`structure_interior_left`) | |
| `OnRaidStartedListener` (`raid_started`) | `RaidEvents.STARTED` (same) | New: `raid_total_waves` |
| `OnRaidFinishedListener` (`raid_finished`) | `RaidEvents.FINISHED` (same) | New: `raid_current_wave`, `raid_total_waves`, `raid_alive_raiders_count` |
| `OnEnterActiveRaidAreaListener` (`enter_active_raid_area`) | `RaidEvents.AREA_ENTERED` (`raid_area_entered`) | New: the same three as above |
| `OnLeaveActiveRaidAreaListener` (`leave_active_raid_area`) | `RaidEvents.AREA_LEFT` (`raid_area_left`) | New: the same three as above, with the last state before leaving |

No variable got another name. `biome_key`, `dimension_key`, `structure_key`, `weather_type` and `raid_result` have the same values as before. Their `ERROR` only existed before the first event, so no script ever got it.

**`weather_can_rain` and `weather_can_snow`** are the only ones that old scripts need the old values for. Before, they were only `true` if the rain or snow really reached the player. Now they are the same as the conditions `is_raining` and `is_snowing`, where roofs don't
matter. The old values from the moment of the event, in the main thread:

```java
PlaceEvents.Weather weather = context.getData(PlaceEvents.WEATHER_CHANGED);
BlockPos pos = player.blockPosition();
boolean canRain = (weather.precipitation() == Biome.Precipitation.RAIN) && player.level().isRainingAt(pos);
boolean canSnow = (weather.precipitation() == Biome.Precipitation.SNOW) && player.level().canSeeSky(pos);
```

#### Different behavior

**Can break things:**

- **Going into a house or a cave** is no change of the weather anymore, and coming out neither. Before, the listener ran for both while it rained. There is no event for that now.
- **Respawning** doesn't count as entering the same dimension and the same structures again, and isn't a change of the weather. Only what is different after the respawn counts.
- **Waiting for the world:** biomes, dimensions and the weather wait until the loading screen is gone. Before, they ran in the first tick of the new world, behind the loading screen.
- **Structures and raids** need Persephone on the server instead of FancyMenu.

**Smaller differences:**

- Changing the dimension and dying far away from the respawn point count as leaving the old biome.
- In the same tick, `biome_left` always comes before `biome_entered`.
- Inside of structures, every structure at the same place counts. When walking from one structure right into another one, the new one gets entered first, and the old one is left a second later. See `level`.
- If a listener gets added while the player already is in a structure or a raid, that's no event. The server tells `PlayerStructures` and `ActiveRaid` about it, but these events leave it out.

#### What FancyMenu can delete

- All 12 listener classes, and `OnRaidFinishedListenerTest`.
- `MixinLocalPlayer`: `updateDimensionListener_FancyMenu`, `updateBiomeListeners_FancyMenu`, `updateWeatherListener_FancyMenu` and their fields.
- `networking/packets/raid`, `networking/packets/structure/clientstructures`, and their codecs in `Packets`. `level` has the classes and mixins on the server that belong to them.

Nothing of it is needed for something else.

#### FancyMenu bugs

**Fixed by switching to the new events:**

- After entering a world or a dimension, `enter_biome` mostly runs for `minecraft:plains` first, and then for the real biome. `updateBiomeListeners_FancyMenu` and `updateWeatherListener_FancyMenu` check `hasChunkAt`, which is always `true` on the client, and
  Minecraft uses plains for chunks that aren't there yet. The weather uses the wrong biome in the same way, also when the player moves faster than the chunks load.
- The last dimension, biome and weather are fields of `LocalPlayer`, and every respawn and every change of the dimension creates a new one. So `enter_dimension` and `weather_changed` run again after every respawn, and `leave_biome` never runs when the player
  leaves a biome through a portal or by respawning somewhere else.
- `OnEnterBiomeListener` and `OnLeaveBiomeListener` also remember the last biome on their own, and don't forget it when the player leaves the world. So after joining another world, `enter_biome` doesn't run if it's the same biome as the last one,
  and `leave_biome` doesn't run for the biome that the player left last in the old world.
- `MixinServerPlayer` keeps the structures in `ServerPlayer`, and every respawn creates a new one. So `enter_structure` runs again without `leave_structure`.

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
| `Mp4Video#writeInputStreamToTempFile` | `TempPath.copyOf` |
| `RinkuVideoManager#extractResourceInternal` | `FileUtils.extractResource(FancyMenu.class, path, target, false)` |
| `util/file/LocalSourcePathResolver`, `GameDirectoryActionPathResolver` | One `UserPathResolver` for both: `UserPathResolver.forGameDirectory().addMinecraftDirectory().relocatable(FancyMenu.MOD_DIR_PATH, FancyMenu.INSTANCE_DATA_DIR_PATH).protection(PathProtection.MINECRAFT).build()`. Leave out `addMinecraftDirectory()` for `createForGameDirectory` (`JsonPlaceholder`, `WindowHandler`). |
| `ResolvedPath#allowedRoot` | `ResolvedPath.prefix()`, which is `.minecraft` or NULL for the game directory |
| `ResolvedPath#displayPath`, `ListenerPathFormatter#toFriendlyPath` | `ResolvedPath.toUserPath()`, `UserPathResolver.toUserPath(path)`. Keep the checks for NULL, blank and already shortened paths of `ListenerPathFormatter`. |
| `util/file/ProtectedGameFiles` | `PathProtection.MINECRAFT`, has the same rules. The accounts of the vanilla launcher also can't get read anymore, and `fabric-server-launcher.properties` and `user_jvm_args.txt` can't change. |
| `util/file/RecentlyOpenedPaths` | Built into `FileOpener` and `PathProtection` |
| `SafetyBlockedException` of file features | `ProtectedPathException`. The reasons `RESTRICTED_FOLDER`, `MODS_FOLDER`, `PROTECTED_PARENT` and `PROGRAM_FILE` are `NO_ACCESS`, `RENAME_ONLY`, `CONTAINS_PROTECTED` and `PROGRAM`. |
| `GameDirectoryUtils#getAbsoluteGameDirectoryPath`, `#getPathWithoutGameDirectory`, `#isExistingGameDirectoryPath` | `UserPathResolver.resolve(path).path()`, `toUserPath(path)`, `Files.exists` with the resolved path |
| `util/file/ReleasableFileInputStream`, `ReleasableZipFile` | Same names. `ReleasableZipFile.open(file)` opens the file itself. |
| `util/file/NativeFileDialog` | `NativeFileDialog.openFile().title(title).filter(name, extensions).show(listener)`. Also has dialogs for multiple files, saving and directories. The extensions can stay like `*.png`. |
| `FileFilter` for images, audio, video and text | `file -> FileTypeGroup.IMAGES.findByName(file) != null` and so on. `RESOURCE_NAME_FILTER` needs `CharacterFilter.LOWERCASE_NAME`. |

Delete `ConfinedPathResolverTest`, `FileTypeRulesTest`, `FileUtilsTest` and `AtomicVariableDatabaseTest` together with their classes.
The methods of `DotMinecraftUtils` that aren't mentioned in this section have no callers outside of it, except for `resolveMinecraftPath` in `FileExistsRequirement`, which goes away.

Delete `LocalSourcePathResolverTest`, `GameDirectoryActionPathResolverTest`, `GameDirectoryActionPathResolverFixture`, `SafeFileAccessTest`, `ReleasableFileInputStreamTest`, `ReleasableZipFileTest` and
`NativeFileDialogTest`. `FileActionSafetyTest` stays, because it tests the actions.

### Different behavior

**Can break things:**

- **Opening files:** Keep `openSafely` as a small wrapper around `FileOpener.open`. It has to turn the `UnsafeFileException` into a
  `SafetyBlockedException`, which the callers and the message for the user need.
- **Variables:** Never use `readTextOrDefault` for `user_variables.db`. `VariableStore` has to know if the file is missing (`NoSuchFileException`) or can't get
  read.
- **Links in profiles:** `FileUtils.copy` copies links, `copyDirectoryContent` leaves them out. On Windows, most users can't create links, so copying would
  fail. Reject links in the filter.
- **Profile archives:** `ZipUtils.unzip` throws a `ZipException` for everything, but `ProfileActions#showError` needs `InvalidProfileArchiveException` and
  `NotEnoughSpaceException`. Compare `ZipUtils.getUnpackedSize` with `FileUtils.getUsableSpace` first and convert the rest. Also check for the metadata file
  first, `unzip` doesn't need one.
- **Profiles in profiles:** Use `ProfileArchive#isSkippedEntry` as filter for `unzip`. The names it gets always have `/` as separator, but can still start with
  `./`.
- **`ExtractZipFileAction`:** Check all names of `ZipUtils.listEntries` with `resolveRelativeChild(name).requireCreateAccess()` before calling `unzip`, not in
  its filter. `unzip` would turn the `ProtectedPathException` into a `ZipException`, so the user would get no message. Leave out names with a `:`, like the
  action does now.
- **Progress:** `copy`, `move`, `delete`, `zip` and `unzip` add the total size on their own. Remove `setTotalBytes` from `ProfileTasks#copyProfile`, otherwise
  it counts twice.
- **FFmpeg progress:** `FileTaskProgress` has no listener, but `FFMPEGDownloader#extractZip` creates a snapshot for every buffer. Something has to read the
  progress regularly instead, and cancelling the download has to call `requestCancel`.
- **Linked directories:** `FileFinder.findFiles` never goes into linked subdirectories. `LayoutHandler#collectLayoutsInDirectory` does, so keep it, otherwise
  layouts in linked directories disappear.
- **Order:** `FileFinder` sorts `2.png` before `10.png` and ignores case. Keep the old order in
  `CustomLocalizationLoader`, because it decides which file wins. In `ExternalTextureSlideshowRenderer`, it changes the order of existing
  slideshows from `1, 10, 2` to `1, 2, 10`.
- **Temp directory:** `FileUtils.clearDirectory` can replace the deleting in `FancyMenu.TEMP_DATA_DIR`, but it stops with an exception at the first file it
  can't delete. Only log it, a locked file must not prevent FancyMenu from loading.
- **Blocked actions:** All file actions, `OpenFileFolderAction` and `SelectFileAction` only tell the user about a `SafetyBlockedException`. A `ProtectedPathException` is no subclass of it, so they have to
  handle both, or convert it, otherwise the user gets no dialog. `Reason.getDescription()` has a localized text without the name of FancyMenu.
- **Saved sources:** `ResourceSource#resolveLocalPath` saves paths in the game directory without a `/` at the start, `toUserPath()` always adds one. Remove it there, because the text is also the key
  of the resource in `ResourceHandler`.
- **Creating resolvers:** `LocalSourcePathResolver` has its own cache, `UserPathResolver` doesn't, and creating one lists the game directory. `ResourceSource#of` runs very often, so keep one resolver
  for all sources. The actions should still create a new one every time, so the rules know the current links.
- **Opening files:** `FileOpener` and `PathProtection` only know what Persephone opened. Replace `FileUtils#openSafely` and `ProtectedGameFiles` together.
- **Limits for ZIP files:** `ReleasableZipFile.readEntry` needs a maximum size. It throws an exception if the checksum of a file is wrong, so damaged frames of FMA and old AFMA files don't load anymore.
- **Tests of the decoders:** `ReleasableZipFile` uses the ZIP support of Java instead of Commons Compress, so `FmaDecoder#openZipFile`, `AfmaDecoder#openZipFile`, `GatedZipChannel`, `GatedFmaDecoder` and
  `GatedAfmaDecoder` don't work anymore. `ReleasableZipFileTest` in Persephone tests closing while another thread reads.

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
- `LocalSourcePathResolver` rejects every path with `..` in it. `UserPathResolver` only rejects the ones that lead out of the directory.
- On macOS and Linux, complete paths that start with the parent directory of the game directory or the default Minecraft directory get rejected. The old classes only do that if the name of the directory starts
  the same way, and treat all others as paths in the game directory.
- Complete paths with all links resolved also work if the game directory is in a linked directory.
- Interrupting a thread that reads from a `ReleasableZipFile` is harmless.
- File dialogs open at the start of the next frame, can get opened from every thread, and return `Path`s.

### Stays in FancyMenu

- The planning in `CopyFileAction`, `MoveFileAction` and `DeleteFileAction`. They check every single file with these rules before they change the first one,
  which `FileUtils` can't do.
- All moving and deleting in `ProfileFiles`, with `ProfileStorage#moveReplacing` for `ProfileSwitchJournal`. `FileUtils.move` has no rollback, doesn't replace
  directories with files and copies between drives, and the tests make single steps fail through `ProfileFiles#operationHook`.
- `ProfileUiRendering#formatBytes`, because its units are localized.
- The hashes of `AfmaPayloadMetricsHelper` and `AfmaStoredPayload`. `AfmaEncodeStandaloneTool` uses them too, so they have to work without Persephone.
- `ResourceFile`. It is a mix of a path, a file type and the source prefixes of FancyMenu, and all of its general parts are in `UserPathResolver` and `FileTypeGroup`.
- `SafetyBlockNotifier`, and `SafetyBlockedException` for `UNSAFE_LINK` and `UNSAFE_FILE_TYPE`.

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
- `writeTextToFile` empties the file before writing, so a crash in that moment loses its content.
- **Safety:** `GameDirectoryActionPathResolver.ResolvedPath#requireRenameAccess` doesn't check `RecentlyOpenedPaths` for files in the mods folder. A modpack can open a folder in there and replace it with a
  file of the same name before the system opens it.
- **Safety:** `ProtectedGameFiles#checkCreate` only looks at the last name of the real path, so files can still get into an existing app bundle through a link with a harmless name.
- `NativeFileDialog` opens a real dialog on the screen of the user in off-screen test clients.
- `NativeFileDialog` can't open if an extension has a character that SDL doesn't support, like in `c++`.

## `file.type`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/file/type/FileType` | `FileType`. It only describes the format, codecs are separate now. |
| `ImageFileType`, `AudioFileType`, `VideoFileType`, `TextFileType`, `FileMediaType` | `FileType.getKind()` and `MediaKind` |
| `FileTypes` constants | `FileTypes`. Some have other names: `PNG_IMAGE` is `PNG`, `TXT_TEXT` is `PLAIN_TEXT`, and so on. |
| `FileTypes#UNKNOWN` | NULL |
| `FileTypeRegistry` | `FileTypeRegistry`, with an `Identifier` instead of a text as ID |
| `FileTypes#getAllImageFileTypes` and similar | `FileTypeRegistry.getAll(MediaKind.IMAGE)`, or the group of the codecs, see below |
| `FileTypes#getLocalType`, `#getLocationType`, `FileType#isFileTypeLocal`, `#isFileTypeLocation` | `FileTypeGroup.ALL.findByName`, `FileType.matchesName` |
| `FileTypes#getWebType`, `FileType#isFileTypeWeb`, `#isFileTypeWebAdvanced` | `FileTypeGroup.findByUrl`, or `detectWeb` with asking the server |
| `FileTypeGroup`, `FileTypeGroups` | `FileTypeGroup` with `IMAGES`, `AUDIO`, `VIDEOS`, `TEXT` and `ALL` |
| The label with all extensions in `AbstractFileBrowserWindowBody#updateFileTypeScrollArea` and `ResourceChooserWindowBody` | `FileTypeGroup.getDisplayNameWithExtensions` |
| `FileCodec`, and the codecs in the constants of `FileTypes` | `FileCodec`, and one `FileCodecs` per resource class |

How to connect FancyMenu's resources:

- Create one `FileCodecs<ITexture>`, `FileCodecs<IAudio>`, `FileCodecs<IVideo>` and `FileCodecs<IText>`, and register the current codecs in them. `getGroup()` then replaces `ResourceHandler#getAllowedFileTypes`,
  and `fallback` replaces `#getFallbackFileType`.
- The codecs have to override all four methods of `FileCodec`, because the resource classes load in the background and close their streams on their own.
- Register own types for FMA, AFMA, `local` files and profile archives. Videos of YouTube need their own type as well, with `FileTypes#isYouTubeVideoUrl` in `FileType.Builder.urls` and the codec of `Mp4Video`. Add it to
  the group for game intros.

### Different behavior

**Can break things:**

- **Unsupported types in choosers:** Persephone knows more types than FancyMenu can load, like WebP and MP3. Use the groups of the `FileCodecs` for all choosers and previews, not `FileTypeGroup.IMAGES` and similar.
- **Loading by content:** `FileCodecs.read` reads the start of the file first to find its type. That blocks, and also finds other types than now: an animated PNG with the extension `png` counts as APNG. In
  `ResourceHandler#readResource`, use `getGroup().findByName` and `findByUrl` with `FileCodecs.get(type)` instead, to keep the look of existing layouts.
- **Failures:** Codecs throw an `IOException` and never return NULL.
- **Allowed sources:** Types have no `isWebAllowed`, `isLocalAllowed` and `isLocationAllowed` anymore. FancyMenu never changes them, but addons could.

**Smaller differences:**

- Files that only consist of an extension, like `.png`, have no type.
- URLs with a query, like `image.png?size=2`, get recognized without asking the server.

### FancyMenu bugs

**Fixed by switching to the new classes.** The different results are intended:

- `FileType#isFileTypeWebAdvanced` returns TRUE for all types without MIME type, so `FileTypes#getType` thinks that every unknown web source is a log file.
- `FileTypes#getType`, `FileTypes#getWebType` and `ResourceHandler#readResource` send a new request for every single type, until one fits.
- `FileType#isFileTypeWeb` also looks at the domain, so `https://example.md/` counts as Markdown file.

## `input`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| Konkrete `MouseInput#getMouseX`, `#getMouseY` | `(int) MouseInput.getX()`, `getY()` |
| Konkrete `MouseInput#isLeftMouseDown`, `#isRightMouseDown`, `util/MouseUtil#isLeftMouseDown`, `#isRightMouseDown` | `MouseInput.isLeftDown`, `isRightDown` |
| `util/input/InputUtils#isMouseButtonDown` | `MouseInput.isDown` |
| `MouseUtil#getGuiScaledMouseX`, `util/input/MouseUtils#getScaledMouseX` and the same for Y | `MouseInput.getX`, `getY` |
| `MouseUtil#getMouseX`, `#getMouseY` (window coordinates, used by `UIComponent`) | `MouseInput.getWindowX`, `getWindowY` |
| `MouseUtil#addClickListener` (`ElementScrolling`) | `InputHooks.MOUSE_PRESS.after` |
| `util/input/ClicksPerSecondTracker` | `MouseInput.getClicksPerSecond(button)` |
| `util/input/FileDragTracker` | `FileDrag`. `getLastGuiPosition() != null` becomes `isPositionKnown()`. |
| `InputUtils#getActiveModifiers`, `#isGuiShortcutModifierDown()` | `KeyInput.getModifiers`, `isShortcutDown` |
| `InputUtils#isOnlyGuiShortcutModifierDown(modifiers) && (getShortcutKey(...) == SDLK_Z)` | A `KeyShortcut` constant |
| `InputUtils#isCopy`, `#isPaste`, `#isCut`, `#isSelectAll` | The methods of vanilla's `KeyEvent` with the same names |
| `InputConstants#isKeyDown` | `KeyInput.isDown` |
| `util/VanillaEvents#mouseButtonEvent(x, y, button)`, `#mouseButtonEvent(button)` | `MouseInput.createEvent` |
| `VanillaEvents#keyEvent(key, 0, 0)` (`AbstractBrowserWindowBody`) | `KeyInput.createEvent` |
| `util/input/KeyMappingUtils#getKeyMappings`, `#findKeyMapping` | `KeyMappings.getAll`, `find` |
| `MimicKeybindAction#triggerKeybind` and everything it calls | `KeyMappings.press(keyMapping)` or `press(keyMapping, duration)` |
| `util/input/TextValidators` | `TextValidators` with constants: `NOT_BLANK`, `NOT_EMPTY`, `WEB_URL`, `COLOR`, `INTEGER`, `DECIMAL` |
| `util/input/InputConstants#KEY_ENTER` | Vanilla's `InputConstants.KEY_RETURN` |

The mixin hooks move to `InputHooks`:

| Hook in FancyMenu | Persephone |
| --- | --- |
| `MixinKeyboardHandler#head_keyPress_FancyMenu`, `#head_charTyped_FancyMenu` | Nothing, screen overlays get their input on their own, see `rendering.overlay` |
| `MixinKeyboardHandler#wrap_keyPressed_in_keyPress_FancyMenu`, `#wrap_keyReleased_in_keyPress_FancyMenu`, `util/input/ScreenKeyEventDispatcher` | `KEY_PRESS` and `KEY_RELEASE` with `after`. Only post `ScreenKeyPressedEvent` and `ScreenKeyReleasedEvent` if `reachedScreen()` is true. `ScreenKeyEventDispatcher` also is the only one that calls `GameIntroOverlay#keyPressed`, so do that there too if the overlay is a `GameIntroOverlay`, or nobody can skip the intro with a key anymore. |
| `MixinKeyboardHandler#triggerKeyListeners_FancyMenu` | `InputEvents.KEY_PRESSED` and `KEY_RELEASED` for the listeners, see `event.client`. Everything else in it uses `KEY_PRESS` and `KEY_RELEASE` with `after`. |
| `MixinFabricKeyboardHandler`, `MixinNeoForgeKeyboardHandler` | `before` with the default priority, which comes after the screen overlays (`ScreenOverlays.INPUT_PRIORITY`). Skip key presses that match `keyFullscreen`, `keyScreenshot` or `keyFriends`, because `before` runs in front of these shortcuts and the browser takes every key. `ScreenCharTypedEvent` can go, because only a listener uses it, which is `InputEvents.CHARACTER_TYPED` now. |
| `MixinMouseHandler#before_getOverlay_in_onButton_FancyMenu` | `MOUSE_PRESS` and `MOUSE_RELEASE` with `before`, only for the `GameIntroOverlay` |
| `MixinMouseHandler#return_onButton_FancyMenu` | `InputEvents.MOUSE_BUTTON_PRESSED` and `MOUSE_BUTTON_RELEASED` for the listeners. Everything else in it uses `MOUSE_PRESS` and `MOUSE_RELEASE` with `after`. |
| `MixinMouseHandler#head_onScroll_FancyMenu`, `#wrap_mouseDragged_in_handleAccumulatedMovement_FancyMenu`, `MixinWindow#before_onFocus_FancyMenu` | Nothing, see `rendering.overlay` |
| `MixinMouseHandler#before_mouseScrolled_in_onScroll_FancyMenu`, `#wrap_mouseScrolled_in_onScroll_FancyMenu` | `MOUSE_SCROLL.before` with a priority below `ScreenOverlays.INPUT_PRIORITY`, only for `FancyMenuInputRouter#routeMouseScrolled`. In FancyMenu itself, only a listener uses `ScreenMouseScrollEvent`, which is `InputEvents.MOUSE_SCROLLED` now. If add-ons should still get it, it needs its own listener with a higher priority. |
| `MixinMouseHandler#after_mouseScrolled_in_onScroll_FancyMenu` | Nothing, or `MOUSE_SCROLL.after` with `reachedScreen()` if add-ons should still get `ScreenMouseScrollEvent` |
| `MixinMouseHandler#before_mouseMoved_in_handleAccumulatedMovement_FancyMenu` | `MOUSE_MOVE.after` with `reachedScreen()`, only for `BrowserHandler#mouseMoved`. `ScreenMouseMoveEvent` can go, because the listener is `InputEvents.MOUSE_MOVED` now. |
| `MixinMouseHandler#wrap_onDrop_FancyMenu` | `FILE_DROP.before` |

`MixinSDLEventHandler`, `MixinMouseHandler#head_onButton_FancyMenu`, `MouseUtil#tick` in `MixinMinecraft`, `IMixinMouseHandler` and `IMixinKeyboardHandler` have no other job and can go.
Delete `InputUtilsTest`, `KeyMappingUtilsTest` and `ScreenKeyEventDispatcherTest` together with their classes.

### Different behavior

**Can break things:**

- **Movement in worlds:** `MOUSE_MOVE` also runs in worlds and below loading overlays. Without a check for `reachedScreen()`, `BrowserHandler#mouseMoved` would also get camera movement. `InputEvents.MOUSE_MOVED` checks that on its own.
- **Loading overlays:** `before` listeners also run while an overlay like the loading screen covers the screen. `ScreenMouseScrollEvent.Pre` and `FancyMenuInputRouter#routeMouseScrolled` don't get called then
  today, so they need a check for `Gui#overlay()`. They also need one for an open screen, because `MOUSE_SCROLL` also runs in worlds.
- **Order of scrolling:** `ScreenMouseScrollEvent.Pre` and `routeMouseScrolled` now come before the scroll events of NeoForge and Fabric API.
- **Web links:** `BASIC_URL_TEXT_VALIDATOR` accepts everything that starts with `http://` or `https://` and has a dot somewhere. `WEB_URL` checks if the link is valid, see `WebUrls.parse`. It also accepts
  links without a dot, like `http://localhost`. This affects all resource classes, `FileType`, `FileTypes` and `ResourceSourceType`.
- **Shortcuts with Alt:** `CustomizationOverlay` ignores Shift, `KeyShortcut` doesn't. `Ctrl + Alt + Shift + C` stops working.

**Smaller differences:**

- Positions are exact now. The ones that vanilla gives to screens are up to 1 unit higher near the right and bottom edges, so they can differ from the ones of the hooks.
- Konkrete's `MouseInput` only knows the button of the last click on a screen, and forgets it when a screen opens or resizes. `MouseInput.isDown` returns true until the button gets released, also in worlds. The condition `is_mouse_button_pressed` uses it.
- `ClicksPerSecondTracker` doesn't count clicks that an overlay used, `MouseInput.getClicksPerSecond` counts all of them.
- `COLOR` also accepts color names like `red`. `AnchorPointOverlay` and `LayoutEditorUI` pass the text to `DrawableColor#of`, which doesn't know them.
- `NOT_BLANK` also rejects text that only has tabs or line breaks.
- If another NeoForge mod cancels a click, `before` listeners don't run.

### Stays in FancyMenu

- `FancyMenuInputRouter` and `GameIntroOverlay`, connected to the hooks as above.
- `Utf16CodeUnitDispatcher`, because only FancyMenu's own `charTyped(char, int)` methods and Rinku need single `char`s.
- `InputUtils#getKeyName` for `ScreenKeyPressedEvent` and `ScreenKeyReleasedEvent`. `KeyInput.getName` returns localized names.
- The clipboard calls. They already use vanilla directly.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- `MouseUtil#isLeftMouseDown` stays true if the window loses its focus while the button is held, and after clicking a button that loads a world, because vanilla throws away the release. Affects
  `ScrollableElement`, `NativeVideoElement`, `NativeVideoMenuBackground` and `GameIntroOverlay`.
- `MouseUtil#getGuiScaledMouseX` and `#getGuiScaledMouseY` are up to one tick old.
- `VanillaEvents#getLatestVanillaMouseButtonInfoOrDummy` returns modifiers of `-1` before the first click, which means that all modifiers are held.
- `MimicKeybindAction` sends its key without modifiers, which also resets `InputUtils#getActiveModifiers` while the user still holds one.
- Keys typed in FancyMenu windows don't count as input for vanilla, so after one minute of typing without moving the mouse, the game limits itself to 30 FPS. Scrolling in them doesn't bring back a hidden cursor.
- `MimicKeybindAction` does nothing for keybinds without a key. On NeoForge, it triggers the wrong keybind if the right one has a key modifier. With toggled sneaking or sprinting and "keep pressed", it turns
  them on again right after it turned them off. It also starts a thread that checks the keybind every 10 milliseconds.
- `INTEGER_TEXT_VALIDATOR` only checks single characters, so the dialog for the layout index in `LayoutEditorUI` accepts empty text and things like `5-5`, but then doesn't save them.

## `item`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/ItemStackUtils#createDisplayStack` | `ItemStackUtils.createDisplayStack` |
| `customization/element/elements/item/NBTBuilder#buildNbtFromString` | `ItemStackUtils.applyComponents(stack, text, registries)` |
| `inventory.getItem(slot)` in the slot placeholders | `InventoryUtils.getItem`, which never fails |

### Different behavior

**Smaller differences:**

- The first item without a world makes the game stutter for about a quarter of a second, like before. `ItemStackUtils.prepare` at the start of the game avoids that.
- `applyComponents` throws an exception instead of returning NULL, and doesn't accept additional text after the components.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- Item elements can't use anything that worlds can change in their NBT data, like `[enchantments={sharpness:5}]`, because `NBTBuilder` only knows the static registries. Give `applyComponents` the registries of the current
  world, or NULL if there is none.
- `SlotItemPlaceholder` logs an error for negative slots every time it gets replaced.

## `json`

FancyMenu only uses Konkrete's `JsonUtils` in `JsonPlaceholder`. The user decided that the text of this placeholder must not change, because layouts depend on
it. Persephone's `JsonPlaceholder` already returns the old text, so FancyMenu needs neither Konkrete's `JsonUtils` nor the one of Persephone. If something else ever uses the one of Persephone, the results are different:

### Different behavior

**Can break things:**

- **Multiple matches:** For paths that can match multiple things (`[*]`, `..` and filters), Konkrete returns one value with a JSON list. Persephone returns
  every match as its own value, and `JsonPlaceholder#formatJsonToString` joins them with `%n%`. So `$.mods[*].id` would become `a%n%b` instead of
  `["a","b"]`, and the error text instead of `[]` if nothing matches.
- **Objects:** Konkrete returns `{id=a}`, Persephone returns `{"id":"a"}`.
- **`null`:** Konkrete returns nothing, so the placeholder shows its error text. Persephone returns the text `null`.
- **Numbers and quotes:** Konkrete returns `1.23456785E7` for `12345678.5` and removes quotes at the start and end of a text, Persephone doesn't.

## `level` and `level.raid`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/level/BlockCoordinates`, `HeldDirectoryLocks` | Same names and same results |
| `util/WorldUtils#getLevelsAsData`, `#getLevelCount` and `util/level/LocalLevelCache` | `LocalLevels.getAll`, `count`, `find` |
| `util/LevelData` | `LevelInfo`, with the same JSON from `toJson` |
| `WorldUtils#isSingleplayer`, `#isMultiplayer` | `LevelSessions.isSingleplayer`, `isMultiplayer` |
| `util/level/StructureUtils#getAllStructuresAt`, `#isInStructure` | `StructureUtils.getStructuresAt`, `isInStructure` with `StructurePrecision.CHUNK` |
| `StructureUtils#getAllStructureKeys`, `#findStructureKey`, `#getStructureKey` | `StructureUtils.getAllStructures`, `findStructure`, `getKey`. The last two return NULL instead of an empty `Optional` or an exception. |
| The structure tracking in `MixinServerPlayer`, `StructureEventPacket`, `PlayerPosStructuresPacket` | `PlaceEvents.STRUCTURE_ENTERED`, `STRUCTURE_LEFT`, `STRUCTURE_INTERIOR_ENTERED` and `STRUCTURE_INTERIOR_LEFT` for the listeners, see `event.client`. `PlayerStructures.of(...)` for everything else. |
| `StructuresPacket` | `PlayerStructures.fetchAll` |
| `util/level/raid/*`, `ActiveRaidPacket`, `ClientSideActiveRaidPacketLogic` | `RaidEvents` for the listeners, see `event.client`. `ActiveRaid.get` for everything else. |
| `customization/listener/listeners/helpers/WorldSessionTracker` and the tracking of the server IP in `MixinMinecraft` | `SessionEvents` for the listeners, see `event.client`. `LevelSessions` for `SeamlessWorldLoadingHandler`. |
| `customization/world/LastWorldHandler` | `LastLevelTracker` |
| `customization/server/ServerCache` | `ServerStatusCache` |
| `WorldDayTimeHourPlaceholder#getDayTimeHours`, `WorldDayTimeMinutePlaceholder#getDayTimeMinutes` | `DayTime.of(level)` |
| The names in `CurrentDimensionPlaceholder` and `CurrentBiomePlaceholder` | `LevelNames` |

Delete `BlockCoordinatesTest`, `HeldDirectoryLocksTest`, `LocalLevelCacheTest`, `LevelDataBrokenWorldTest`, `ActiveRaidClientStateTest`, `RaidAudienceTrackerTest`, `RaidSnapshotTest`, `ActiveRaidPacketTest` and
`ClientSideActiveRaidPacketLogicTest` together with their classes. `ClientShutdownOrderTest` checks `ServerCache#shutdown`, so it needs changes.

Remove these mixin hooks, Persephone has them now:

- The whole classes `MixinDirectoryLock`, `MixinRaid`, `MixinServerPlayer` and `MixinLevelStorageAccess`
- `MixinConnectScreen#onStartConnectingFancyMenu`, only the part with `LastWorldHandler`
- `MixinLevelLoadingScreen#after_onClose_in_tick_FancyMenu`
- In `MixinMinecraft`: `before_doWorldLoad_FancyMenu`, `afterSetLevelFancyMenu`, `beforeDisconnectFancyMenu`, `beforeLevelClearedWorldLeftFancyMenu`, `beforeClearClientLevelFancyMenu` and everything they call. They
  also control `SeamlessWorldLoadingHandler`, see below.

### Different behavior

**Can break things:**

- **Who sends what:** Raids and structures now come through the packets of Persephone.
- **Only while needed:** The server only does the work for clients that ask for it, which every registered listener of `ActiveRaid.EVENTS` and `PlayerStructures` does. `RaidEvents` and
  `PlaceEvents` only do that while they have listeners, and leave out what the player is already in. Code that uses the other two directly has to call `remove` on its own, and first gets told about the raid and the structures the player already is in, as `ENTERED`.
- **Last world after updating:** `LastLevelTracker` doesn't know `last_world.fmdata`. Read the old file one last time, call `LastLevelTracker.set` and delete it. Also call `LastLevelTracker.get` once at every start,
  because the game only saves the last level after something asked for it.
- **Text of `last_world_server`:** `LastLevel.location` is the address like the player entered it (`mc.example.com`), `LastWorldHandler` always added the port (`mc.example.com:25565`). Layouts can compare with that, so
  use `ServerAddress.parseString(location)` and put host and port together to keep the text.
- **`SeamlessWorldLoadingHandler`:** It gets the world for the "Reading world data" screen from `LastWorldHandler`, which already knows it when `LevelStorageAccess` gets created. `LastLevelTracker` only knows it when the
  world really loads, which is after this screen. `MixinWorldOpenFlows` already has the right path, so use the one from there. `beginWorldLoad` and `beginServerLoad` still need their own hooks, everything
  else can use `LevelSessions.ENTERED`, `JOINED` and `LEAVING`.
- **Online or not:** Use `ServerInfo.isOnline`. `pingMillis` is also -1 for servers that are online, but never answer the ping.
- **Raiders:** `RaidSnapshot.raiders` has IDs and UUIDs instead of text. The placeholder has to build `type#uuid`, separated by `,`, on its own. `RaidSnapshot` never changes, so the text can get cached for each one.

**Smaller differences:**

- `ServerStatusCache` only pings servers while something asks for them, and forgets their info after two minutes without questions. `ServerCache` pings all servers that ever got asked for every 30 seconds, until the game closes.
- `LocalLevels` checks the saves folder in the background, so changes can show up a bit later than one second.
- With `StructurePrecision.PIECE`, multiple structures at the same position all count, the old one only knows a single one. When walking from one structure right into another one, the player first enters the new one and
  leaves the old one a second later.
- `PlayerStructures` has `Identifier`s. `village_plains` now is the same as `minecraft:village_plains`.
- `LevelSession.directory` is a clean path.

### Stays in FancyMenu

- `SeamlessWorldLoadingHandler`.
- `util/rendering/entity`, because it needs the library Fancy Entity Renderer.

### FancyMenu bugs

**Fixed by switching to the new classes.** The different results are intended:

- Editing, deleting or recreating a world counts as playing it, because `LastWorldHandler` gets called for every `LevelStorageAccess`.
- `ServerCache` never ticks its `ServerStatusPinger`, which is what notices closed connections. So a server that was online once and now closes every connection still counts as online, very old servers don't
  work, and the list of connections in the pinger grows with every ping.
- `ServerCache#pingServer` checks for the status right after starting the ping, so a server first counts as unreachable until it answered.
- Raids and structures of the old server stay active when a proxy sends the player to another server, because the connection stays the same.
- `MixinServerPlayer` looks for the structures of every player with FancyMenu in every tick, even if nothing uses them.
- No client ever sends the `StructuresPacket` that asks for all structures, so the editor of `IsPlayerInStructureRequirement` never suggests any. `ParameterLookups.STRUCTURES` has them.

## `lifecycle`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/MinecraftResourceReloadObserver#addReloadListener` with `STARTING`, `FINISHED` | `ClientHooks.RELOAD_START.register`, `RELOAD_FINISH.register` |
| `MinecraftResourceReloadObserver#removeReloadListener(id)` | `remove()` of the `ClientHook.Listener` that `register` returns |
| `ClientTickEvent.Pre`, `.Post` | `ClientHooks.TICK_START`, `TICK_END` |
| `util/lifecycle/ClientShutdownHandler` | `ClientHooks.onShutdown` for every single thing that has to get freed, best where it gets created |
| `ClientShutdownHandler#isShuttingDown` | `ClientHooks.isShuttingDown` |

Remove `MixinResourceLoadStateTracker` together with `MinecraftResourceReloadObserver`.

### Different behavior

**Can break things:**

- **Order at shutdown:** `ClientShutdownHandler` has a fixed order, `ClientHooks.onShutdown` runs the newest action first. If something needs another thing while it gets freed, it has to be registered after it. As long as
  `ClientShutdownHandler` still exists, see "Order at shutdown" in `threading`.

**Smaller differences:**

- A listener that throws an exception doesn't stop the other ones, and only its first failure in a row gets logged.
- Listeners run in the order they got registered in, `MinecraftResourceReloadObserver` has no fixed order. It also isn't safe to register listeners there from other threads.

## `markdown`

`MarkdownRenderer` shows the texts, `ScrollableMarkdownRenderer` does the same with scroll bars, and `MarkdownParser` reads a text without rendering it. The syntax, the layout and all
default values are the same as in FancyMenu. 600,000 random texts with random looks, options, widths and scales had exactly the same lines, positions, sizes and styles in both. Images,
smooth fonts, hovering and the drawing itself were not part of that. Only two default values are different: inline code in the neutral look has a padding of 2 above and 0 below instead of 1 and 1, and the list markers of
the classic look use `X_HEIGHT`, which is the same position with Minecraft's font.

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/rendering/text/markdown/*` with `style/*` | `markdown.*` and `markdown.style.*`. The option classes and enums of the style have the same names, the same keys and the same values, except for `fullLineHeight`, which doesn't exist. All smooth fonts have full lines now. |
| `MarkdownRenderer#setText` | `setTextWithPlaceholders` in `TextElement` and `TooltipElement`, `setText` everywhere else |
| `setX`, `setY`, `setOptimalWidth`, `getRealWidth`, `getRealHeight` | `setPosition`, `setWidth`, `getWidth`, `getHeight` |
| `setTextBaseScale`, `setTextOpacity`, `setAutoLineBreakingEnabled`, `setParseMarkdown` | `setTextScale`, `setOpacity`, `setLineWrapping`, `setMarkdownEnabled` |
| `setExtendedBulletListMarkersEnabled`, `setNumberedListsEnabled`, `setCalloutsEnabled` | `setExtensions(new MarkdownExtensions(lists, numbers, callouts))` |
| `MarkdownRenderer.TextCase` | `TextCase.UPPER`, `TextCase.LOWER` or NULL. The elements need their own enum for `cycle` and for saving. |
| `setUIFontRenderingEnabled(true)` | `setFont(() -> MarkdownFont.smooth(font, size))` with the current UI font and size. It gets asked in every frame, so changes of the options and the UI scale just work. |
| `setTextEventHandler`, `setHyperlinkFilter` | `setEventHandler(MarkdownEventHandler)` |
| `getChildAt(x, y)` with `MarkdownTextFragment#takesClickAt` (`TextElement`) | `isClickableAt` |
| `MarkdownRenderer.MarkdownLineAlignment` | `MarkdownAlignment` |
| `MarkdownParser#getLineAlignments` (`TextEditorMarkdownFormatting`) | `MarkdownParser.getLineAlignments` |
| `ScrollableMarkdownRenderer(x, y, width, height)`, `rebuild` | `new ScrollableMarkdownRenderer(renderer)`, `setBounds`. Nothing gets rebuilt, so the style stays and only has to be set once. |
| `ScrollableMarkdownRenderer#setScrollingAllowed` | `getScrollArea().setScrollingEnabled` |
| `MarkdownRendererEntry` | `MarkdownScrollAreaEntry` |

These setters are gone, use the options of `getStyle()`:

| Setter | Options |
| --- | --- |
| `setTextBaseColor`, `setTextShadow`, `setLineSpacing`, `setBorder` | `textColor`, `textShadow`, `lineSpacing`, `padding` |
| `setSeparationLineColor`, `setCodeBlockSingleLineColor`, `setCodeBlockMultiLineColor` | `separatorColor`, `inlineCodeBackgroundColor`, `codeBlockBackgroundColor` |
| `setHyperlinkColor`, `setTextClickEventColor`, `setTextHoverEventColor` | `hyperlinkColor`, `clickEventColor`, `hoverEventColor` |
| `setQuoteColor` | `quoteTextColor` and `quoteBarColor` |
| `setQuoteIndent`, `setQuoteItalic`, `setBulletListIndent` | `quoteIndent`, `quoteItalic`, `listIndent` |
| `setHeadlineLineColor` | `headline(1 to 3).decorationColor` |
| `setBulletListDotColor` | `listLevel(1 to 3).markerColor` |
| `setBulletListSpacing` | `listItemSpacing` and `listSpaceAbove` |
| `setTableLineColor` | `tableLineColor` and `tableHeaderSeparatorColor` |
| `setTableLineThickness` | `tableLineThickness`, and `tableHeaderSeparatorThickness` with twice the value |
| `setTableCellPadding`, `setTableMargin` | `tableCellPaddingLeft`, `Right`, `Top` and `Bottom`, `tableSpaceAbove` and `tableSpaceBelow` |
| `setTableHeaderBackgroundColor`, `setTableRowBackgroundColor`, `setTableAlternateRowColor` | `tableHeaderBackgroundColor`, `tableRowBackgroundColor`, `tableAlternateRowBackgroundColor` |
| `setTableAlternateRowColors`, `setTableShowHeader` | `tableAlternateRows`, `tableShowHeader` |

Also delete `textures/markdown/code_font.png` and `pixel_art.png`, the translations of `fancymenu.markdown.callout` and `fancymenu.markdown.error`, and the tests in
`util/rendering/text/markdown`. The other textures belong to the elements. `font/markdown_code.json` has to stay, see below.

### Different behavior

**Can break things:**

- **Height of smooth text:** Lines of `SmoothFonts.NOTO_SANS` are higher now, see `rendering.font`. The Markdown elements always use Minecraft's font, so nothing changes in layouts. `CreditsScreen`, `WelcomeWindowBody` and
  `ManageProfilesWindowBody` get higher texts, with 16.6 instead of 13.5 per line at size 10. If that's too much there, `getStyle().lineSpacing.set(0.0F)` brings back nearly the old height.
- **Classic look:** It stays a normal look with its name and all of its options, also for new layouts. Never hide it and don't treat it as something old.
- **Placeholders:** `setText` doesn't replace them. Only use `setTextWithPlaceholders` for texts of the user.
- **Saved fonts:** `code_font` of the pixel look is `persephone:markdown_code` now, but existing layouts contain `fancymenu:markdown_code`. Keep FancyMenu's `font/markdown_code.json`, and let
  it use `persephone:markdown/code_font.png`. Otherwise, code in these layouts consists of boxes.
- **UI theme:** The neutral look follows a `MarkdownTheme` instead of `UITheme`. Implement it once with the colors of the theme, `getWidgetCornerRoundingRadius` as `maxCornerRadius`, and
  set it with `getStyle().setTheme(theme)` before `applyLook`. Without that, the look has the colors of FancyMenu's dark theme.
- **Images:** The default loader knows the same sources as FancyMenu: local files, web links and resource packs. It only can't load FMA and AFMA images, so these need an own
  `MarkdownImageLoader` that returns the textures of `ResourceSupplier.image(source)`. It gets asked in every frame for every image, so it has to keep the suppliers. Local files follow the rules of
  `PlaceholderFiles`, so call `allowRelocated` like described in `placeholder.placeholders`, or images in directories that the user replaced with links don't load.
- **Final class:** `MarkdownRenderer` can't be extended, and `skipRefresh`, `refreshRenderer`, `updateSize`, `tick` and `setParentRenderScale` are gone. Setters are always cheap and sizes are always
  current, so the calls of `refreshRenderer` in both element builders can just go.
- **Links:** The default handler opens web links with `LinkOpener`. In `ManageProfilesWindowBody`, the filter becomes a handler that checks the link before it opens it.
- **Clicks:** Only the left mouse button uses links and click events. `isMouseOver` is only true over something clickable, not over all text.

**Smaller differences:**

- Texts can have 500,000 characters instead of 45,000. That limit is for the text after replacing its placeholders.
- `%!!namespace:font%` works. FancyMenu's parser ignored fonts with a namespace.
- Colors in texts follow `DrawableColor.parse`, which is a bit less strict.
- All parts of a link change their color in the same frame, and links outside of the visible part of a scroll area don't react to the mouse.
- The hand cursor comes from `requestCursor` of Minecraft, so it follows the option of the game for that.
- Style options ignore values that aren't finite. The key `full_line_height` in old layouts gets ignored. It never had an effect in elements.
- Code blocks only put their letters into cells of the same width if the font is made for that, or if `codeBlockCellWidth` has a value. Elements always use Minecraft's font, so nothing changes for them.
- Rows of long tables that aren't visible don't get drawn.
- Texts get measured again after resource reloads and when a smooth font finished loading.
- Cells behind the last column of a table don't exist anymore, see the bugs below.

### Stays in FancyMenu

- `MarkdownSettings` and `MarkdownSettingsMenu`. `getOptions`, `getKey` and `getLookValue` still work the same way. Remove `WITHOUT_EFFECT_IN_ELEMENTS` and its use in `MarkdownSettingsMenuTest`, because it's only for
  `fullLineHeight`.
- `TextEditorMarkdownFormatting`, except for the alignment.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- **Privacy:** Descriptions of profiles come from other users, but `ManageProfilesWindowBody` shows them with a renderer that replaces placeholders. So opening the profile list can run
  placeholders that someone else wrote.
- Table rows with more cells than the header draw the additional ones in the top left corner of the screen.
- Images in table cells cover the rows below them, and the table doesn't grow when they finish loading.
- Smooth frames around code blocks and tables have a smaller radius on the outside than the background behind them.
- `\r\n` counts as two line breaks.

## `math`

`MathExpression` replaces exp4j, which only `CalculatorPlaceholder` uses. It follows the rules of common calculators, so some expressions of `calc` have other results or are errors now, see below. If nothing needs exp4j
for old layouts anymore, remove `net.objecthunter:exp4j` from `common/build.gradle`, `fabric/build.gradle` (`include`) and `neoforge/build.gradle` (`jarJar`).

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
| `finiteOr` in `FireflyDecorationOverlay`, `LeavesDecorationOverlay` and `StringLightsDecorationOverlay` | `MathUtils.finiteOr` |
| `Math.max(0, Math.min(1, x))` (about 70x) | `MathUtils.clamp01` |
| `PixelMath#floor`, `#lerp`, `#smoothstep`, `#TAU` | `MathUtils.floorToInt`, `lerp`, `smoothstep`, `TAU` |
| `PixelMath#latticeHash`, `#valueNoise`, `#tri(u)` | `NoiseUtils.hash`, `valueNoise`, `(float) triangleWave(u, MathUtils.TAU)` |
| `ProgressBarElement#smoothProgress`, the smooth scrolling of `ContentScroller` | `MathUtils.damp`, then `approxEquals` to jump to the target at the end |
| `AnimationKeyframeInterpolator#interpolate` | `(int) MathUtils.lerp((double) start, end, progress)`. Without the cast to double, Java picks the version for floats. |
| The `while` loops for 0 to 360 degrees in `AbstractEditorElement#mouseDragged` | `MathUtils.normalizeDegrees` |
| `AuroraPalette#hueDifference(from, to)` | `-MathUtils.angleDifference(to, from)`. Without swapping them, opposite colors blend in the other direction. |
| `RenderingUtils#isXYInArea` (about 50x), `BuddyStatusScreen#isMouseOver` | `GeometryUtils.isInRect` |
| `GuiBlurPlan#ceilDiv` | `Math.ceilDiv` of Java |

Delete `MathUtilsWholeNumberFormattingTest` together with its class. `PixelMathTest` also tests what stays, so only remove the parts for replaced methods.

### Different behavior

**Can break things:**

- **Other results in `calc`:** Functions without brackets only take the next value. `sin 1 + 2` was `sin(1 + 2)` and is `sin(1) + 2` now, `sqrt 8 * 2` was 4 and is 5.66, and `sin 2 cos 1` was `sin(2 * cos(1))` and is
  `sin(2) * cos(1)`. With brackets, nothing changes.
- **Errors in `calc`:** These worked before, and keep the placeholder in the text now:
  - Names directly in front of digits or other names: `log28`, `pi2`, `e2`, `pie`, `2eπ`, `sin1`. This also affects `sin{"placeholder":...}`, because it turns into something like `sin5`. With brackets or a space, it works.
  - Brackets of different kinds: `(2]`.
  - Commas and values in the wrong place: `(1,)`, `(2, 3) +`, `pow((2, 10))`.
- **Old layouts with such expressions:** Expressions often contain other placeholders, so nobody can convert them while loading. To keep them working, FancyMenu can keep exp4j and its old `CalculatorPlaceholder` with an own
  identifier like `legacy_calc`, because Persephone already uses `calc`, and hide it from lists with `isShownInLists()`. `Layout#deserialize` then renames `calc` to `legacy_calc` in all placeholders of old layouts, see
  "Recognizing old layouts" at the top. Texts outside of layouts, like variables and text files, need the same or use the new rules.
- **Hashes:** Never replace `PixelMath#hash` with `NoiseUtils.hash`. Calls with whole numbers compile with both, but the results are completely different, so string lights, frost,
  petals, embers and plants would look different. Only `latticeHash` is the same function.
- **Decimals as whole numbers:** `parseInt("5.0", fallback)` returns the fallback. `VariableLists#parseIndex`, `SliderElement` and `LegacyMarkdownSettings`
  also accept decimals, and the calculator placeholder returns them by default. Keep the second try with `tryParseDouble` there.
- **Empty ranges:** `PixelMath#clamp`, `BirdFlock#clampTo` and `CreeperGrower#clamp` return `min` for values below an empty range, `MathUtils.clamp` always returns `max`.
  On elements that are narrower than the sprite, landing leaves (`LeavesDecorationOverlay#land`) and hopping birds (`BirdFlock`) would move past the left edge. The existing calls of
  `MathUtils#clamp` are not affected.
- **Sliders:** If min and max are the same, `RangeSlider#setRangeValue` puts the handle at the end, but `inverseLerp` returns 0. Keep the checks before the calculation.

**Smaller differences:**

- `calc`: `φ` has all digits (before: 1.61803398874), `log2` is exact for powers of two (`log2(536870912)` was 29.000000000000004), `signum(NaN)` is `NaN` instead of 0, and there is no `-0.0` anymore.
- `calc`: `sin -1`, `2e+pi` and unusual whitespace at the end work now. Before, they kept the placeholder in the text.
- `NoiseUtils.valueNoise` differs from `PixelMath#valueNoise` by up to 0.0000003, which can change single pixels by one color step.
- `parseFloat`, `parseDouble` and their `tryParse` versions reject `NaN` and infinite numbers, `isFloat` and `isDouble` still accept them.

### Stays in FancyMenu

- `PixelRandom`, see `rendering.pixel`.
- `PixelMath#hash`. The color methods are in `rendering.pixel` now.
- `CreeperGrower#angleDifference`, because it uses radians.
- `ColorPickerState#parseChannelValue`: it turns numbers that are too big for an integer into 255, `MathUtils.parseInt` returns the fallback.
- The parse methods of the AFMA standalone tools (`Afma*StandaloneTool`), see `text`.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- The calculator placeholder returns `NaN` for things like `sqrt(-1)`, and `isFloat` accepts that. Use `parseFloat` or `tryParseFloat` in these places:
  - `ProgressBarElement#getCurrentProgress`: a bar with smooth filling stays empty, even after the value is valid again, because it blends with its last progress.
  - `SetAudioElementVolumeAction`, `SetVideoElementVolumeAction` and `SetVideoMenuBackgroundVolumeAction`: Gson can't write `NaN`, so no volume of any element gets saved anymore.
- `getRandomNumberInRange` throws an exception for very big ranges like 0 to 2147483647. Affects `RandomNumberPlaceholder` and the random start delay of `AnimationControllerRuntime`.

## `media.image` and `rendering.texture`

FancyMenu's resource system stays. `GifTexture` and `ApngTexture` keep their factory methods for `FileTypes`, but only wrap an `ImageTexture`, which loads, decodes, plays and uploads the image.
Then `AnimatedImageTexture` only needs what `ITexture` and `PlayableResource` want on top: `open`, `isReady`, `waitForReady`, the source for the listeners and the transparent texture.

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `AnimatedImageTexture#loadFromLocation`, `#loadFromFile`, `#loadFromWeb`, `#loadFromStream` | `ImageTexture.ofResource`, `ofFile`, `ofUrl` or `ofRequest`, `ofStream`, always with `load()` at the end |
| `AnimatedImageTexture#isReady`, `#isLoadingCompleted`, `#isLoadingFailed` | `ImageTexture#getState`: not `LOADING`, `READY`, `FAILED` |
| `AnimatedImageTexture#getResourceLocation`, `#reset` | `ImageTexture#getTextureLocation`, `#restart` |
| `AnimatedImageTexture#notifyAnimatedTextureStarted`, `#notifyAnimatedTextureFinished` | `ImageTextureListener#onPlayStarted`, `#onPlayFinished` |
| `GifReader`, `GifImage`, `ApngReader`, `ApngImage`, `AnimatedImage`, `AnimatedFrameStream` and everything around them | The same names in `media.image.gif`, `media.image.apng` and `media.image.animated`. The results are bit-identical. |
| `AnimatedImageSource`, `AnimatedImageFileSource#open`, `#copyToTempFile` | `ImageSource`, `ImageSource.open`, `ImageSource.copyOf` |
| `DynamicGpuTexture` | `DynamicGpuTexture`, but see below |
| `AnimatedGpuTexture` | `WritableGpuTexture` |
| `TextureManagerReleaseDispatcher#dispatch` | `TextureReleaser.run`, or `release` and `close` |
| `AfmaTexture#uploadDirtyRect`, the upload of rows in `PixelTextures.GameTexture#upload` | `DynamicGpuTexture#upload(x, y, width, height)` |

Remove `TextureManagerReleaseDispatcher::flushPendingReleases` from `ClientShutdownHandler#shutdown`, Persephone does that itself. Delete all tests in `resources/texture/gif`, `apng` and `animated`.
`TextureManagerEntryTest` also tests the dispatcher.

### Different behavior

**Can break things:**

- **`stop`:** `AnimatedImageTexture#stop` starts the animation again from the beginning, `ImageTexture#stop` shows the first frame and waits for `play`. Textures are shared, and `MixinAbstractWidget` and
  `MixinAbstractSliderButton` stop them when their widget changes, so they would stand still everywhere else. That's why `stop` and `reset` of the wrapper both have to call `ImageTexture#restart`.
- **`play`:** Starts a finished animation again, which did nothing before. `CustomizableWidget` and `CustomizableSlider` call it in every frame, so GIFs that should only play once would never end. The
  wrapper should only call it if `ImageTexture#isFinished` is false.
- **No placeholders:** `getTextureLocation` returns NULL after closing the texture instead of a transparent texture, and the size is 0x0 instead of 10x10 until the image is loaded.
- **`DynamicGpuTexture` registers itself:** The constructor takes the location, `createProvider` is gone and nobody has to call `registerProvider` or `release` anymore. That affects `PixelTextures`,
  `FmaTexture`, `AfmaTexture` and `TextureManagerEntry`, which can get a lot simpler. A new texture can use the same location as the old one, even if the old one gets closed after that.
- **Closing waits:** `WritableGpuTexture`, `DynamicGpuTexture` and `TextureReleaser` never free anything right away, not even in the main thread, but at the start of the next frame. The `NativeImage` of
  a `DynamicGpuTexture` also stays open until then.
- **`numPlays`:** Can't change anymore after loading. Use `plays(...)` before `load()`.

**Smaller differences:**

- `writeTo` can't replace the image of a texture that has one already. The wrapper has to close its `ImageTexture` and load a new one.
- `ofUrl` allows 256 MB and 5 minutes, like `BUFFERED_ANIMATED_TEXTURE`.
- Images that don't come from a file stay in the memory up to 1 MB. Bigger ones go to `.persephone_temp` in the game directory, or to the one of `tempDirectory(...)`.
- The dispose and blend operations are the enums `AnimatedImageFrame.Disposal` and `Blending` instead of numbers.
- Animations end after 262144 frames.
- If a texture gets paused before its first frame is visible, the started event comes when it really starts to play.
- The threads are called `Persephone-ImageLoader` and `Persephone-ImageDecoder`.

### Stays in FancyMenu

- `ITexture`, `ImageResourceHandler`, `PlayableResource` and the wrappers for them.
- `FmaTexture`, `AfmaTexture` and `AnimatedTextureResetFrame`, which only they use.
- `PngTexture`, because `PanoramaCubeMapTexture` and `CursorHandler` need its pixels (`getNativeImage`, `open`), `SkinResourceSupplier` creates it from a `NativeImage`, and `location` uses the texture of
  the resource pack without copying it.
- `JpegTexture` can stay too, but could also wrap an `ImageTexture`, which decodes JPEG images without converting them to PNG first. The colors can be slightly different then.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- `TextureManagerReleaseDispatcher` closes textures right away in the main thread. If the texture was already part of the current frame, the game renders a closed texture.
- Closing a texture doesn't stop its download. The whole image still gets downloaded and written to a temporary file.
- `AnimatedImageTexture#populate` only catches exceptions. After an `OutOfMemoryError`, the texture loads forever.
- If the last play ends in the main thread at the same moment as another thread calls `reset`, the texture shows its first frame and never plays again.
- A GIF with millions of tiny frames fills the memory.
- Images that are loaded but never rendered keep all of their pixels in the memory until they get closed.
- Images that are bigger than the GPU allows don't get checked before creating the texture.

## `media.video`

FancyMenu's system for AV1 videos in WebM files (`util/video`) got ported to Persephone, which serves it now. FancyMenu doesn't use it anywhere yet, so there is nothing to switch. It only has to get
removed:

- Delete `util/video` with its tests, `MixinLevelRenderer_VideoPreview` (also from `fancymenu.mixins.json`), the shader `assets/minecraft/shaders/post/fancymenu_video.fsh`, all
  `fancymenu.video_player.error.*` translations, and the part about the video preview (`FANCYMENU_VIDEO_PREVIEW`) in `TESTING_GUIDELINES.md`.
- Remove the calls of `VideoPreview` in `FancyMenu`, of `VideoPlayerUpdater` in `MixinGameRenderer` and `ClientShutdownHandler`, and of `VideoSoundEngineReloadHandler` in `AudioEngineReloadHandler`.
- `Mp4Video`, `Mp4VideoSoundEngineReloadHandler` and everything else that depends on WaterMedia or Rinku doesn't belong to it and stays.

## `nbt`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/nbt/NbtNumericValueFormatter#format` | `NbtNumbers.format` |
| `NbtNumericValueFormatter#parseScale`, `#parseOptionalScale` | `MathUtils.parseDouble`, `tryParseDouble`, see `math` |

Delete `NbtNumericValueFormatterTest` together with its class.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- Scaled numbers that don't fit into their type anymore are wrong: `100b` with a scale of 10 becomes `-24b`. Now, it becomes `1000s`.

## `networking`

FancyMenu gets its own `PacketChannel`:

```java
PacketChannel.builder("fancymenu")
        .onPlayerReady((player, info) -> FmDataWelcomeDataHandler.onFancyMenuClientJoined(player))
        .build();
```

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `networking/PacketHandler`, `PacketRegistry`, `packets/Packets` | `PacketChannel` |
| `PacketCodec` and all `*PacketCodec` classes | `clientbound(name, class)` and `serverbound(name, class)`. The name is the packet identifier of the old codec. |
| `Packet#processPacket`, `#processClientPacket` | The handler of `register`. The packet classes don't need a common super class anymore. |
| `PacketHandler#sendToServer`, `#sendToClient`, `#sendToAllFancyMenuClients` | `sendToServer`, `sendToPlayer`, `sendToAll` |
| `PacketHandler#isFancyMenuClient` | `isPlayerReady` |
| `networking/bridge/*`, `NetworkCapabilityLifecycle`, `ServerHandshakeNegotiationTracker`, `OptionalPayloadSender`, `BridgeSendLogic`, `PacketData`, `packets/handshake/*` | Part of `PacketChannel` |
| `PacketsFabric`, `PacketsNeoForge`, `PacketHandlerNeoForge` | Part of Persephone's loader modules |

Remove all calls of `PacketHandler` in `FancyMenuFabricClientEvents`, `FancyMenuFabricServerEvents`, `FancyMenuNeoForgeClientEvents` and `FancyMenuNeoForgeServerEvents` (join, leave, server start and stop).
`WebUtils.shutdown` in the stop events of the server stays. Delete `OptionalPayloadSenderTest`, `ServerHandshakeNegotiationTrackerTest`, `NetworkCapabilityLifecycleTest`, `HandshakePacketTest` and the
tests of `networking/bridge`.

### Different behavior

**Can break things:**

- **Own format:** `PacketChannel` has its own format and payload IDs. A side with FancyMenu's old networking code counts as a side without FancyMenu.
- **Packets that Persephone has:** The packets for structures, raids, spawned and dead entities, NBT and gamerules are part of Persephone now, see `level`, `event.client` and `placeholder.placeholders`. Don't move them to the new channel.
- **When to register:** The channel and all packets have to exist when the game finished loading. Do it where `PacketsFabric.init` and `PacketsNeoForge.init` get called now, not in `FancyMenu.init`,
  which runs from `MixinMinecraft` on NeoForge.
- **Dedicated servers:** Handlers of clientbound packets have to be lambdas and not method references if they use client classes.
- **Timing:** Handlers of clientbound packets run while the client handles its packets, in the same order as the packets of Minecraft. Before, they ran after the tick.
- **Not registered packets:** Sending one throws an `IllegalArgumentException` instead of only logging it.

**Smaller differences:**

- Clients can send 128 MiB at once, which refill with 16 MiB per second. The server ignores packets that are too much.
- The messages about joined clients and servers with FancyMenu are only logged as debug, and without the name of FancyMenu. Log them in `onPlayerReady` and `onServerReady` if they are still wanted.

### Stays in FancyMenu

- The packet classes and everything their handlers do, except where the sections of `level` and `placeholder` say otherwise.
- `Packet#sendChatFeedback` and `ClientPacketUtils#getConnectedConnection`. `ClientPacketUtils#getConnectedServerIp` has no callers.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- **Server crash:** Every client can crash dedicated Fabric servers by sending a packet that is only meant for clients, for example `close_gui_command`, `open_gui_command`, `layout_command`,
  `variable_command` or `nbt_placeholder_response`. `processPacket` doesn't check the direction and loads client classes, and nothing catches the `NoClassDefFoundError`. (Read in the code, not tried out.)
- **Guests control the host:** In LAN worlds, the same packets run on the client of the host, so guests can change its variables and layouts and open or close its screens.
- **Log spam:** `onPacketReceived` logs every unknown packet with its complete name and a stack trace, so clients can fill the disk of the server. Now there are only a few short messages per connection.
- **Memory leak:** On Fabric, `ServerPlayConnectionEvents.DISCONNECT` doesn't run if the server sends a player back to the configuration phase. `NetworkCapabilityLifecycle` and `BridgeChunkReassembler`
  keep the old connection of the player until the server stops.
- **Wrong server:** `NetworkCapabilityLifecycle` knows the client's session by its `Connection`, which stays the same if a proxy sends the player to another server. `isFancyMenuServer` then stays true, even
  if the new server doesn't have FancyMenu.

## `options`

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `util/minecraftoptions/MinecraftOptions#getOption`, `#getOptions` | `options.MinecraftOptions.get`, `getAll` |
| `util/minecraftoptions/MinecraftOption` | `options.MinecraftOption` |

Delete `IMixinOptions`, and the entries for `Options$FieldAccess` in `fancymenu.accesswidener` and `accesstransformer.cfg`.

### Different behavior

**Smaller differences:**

- `MinecraftOptions` also knows the options that only are fields, like `lang`, `pauseOnLostFocus` and `resourcePacks`, so `EditMinecraftOptionAction` suggests more names.
- `set` returns FALSE if the option doesn't support the value, so `EditMinecraftOptionAction` can log that instead of doing nothing.
- `get` returns the same texts, but an empty one instead of NULL if there is no value. `getText` leaves out the quotes that some options have, like `"left"` for `mainHand`. `MinecraftOptionValuePlaceholder` has
  to stay with `get`, otherwise existing layouts that compare the value break.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- After `EditMinecraftOptionAction` changed a key, the old key still works and the new one doesn't, until the game restarts or something else calls `KeyMapping#resetMapping`.
- On NeoForge, `EditMinecraftOptionAction` can't set keys with a modifier, like `key.keyboard.g:CONTROL`, and keeps the old modifier if it sets a key without one.
- Values that an option doesn't allow reset it to its default value, like an unknown device for `soundDevice`.
- `MinecraftOptions` keeps the first list of keys forever, so keys that mods add after the first use are missing.

## `parameter`

New, FancyMenu has nothing like it. Describes one value that users can set, with its type, default value, texts and rules. Placeholders, conditions and the variables of events use it already. It is made so that actions can use the same classes later (issue 1849),
which is also why nothing in it knows placeholders.

- **Invalid values:** `getInt` and similar methods return the default value for them, `getValidInt` and the others with `getValid` return NULL. Conditions and actions should use the second ones, so they do nothing instead of something wrong.
- **`ParameterValues`** is the base class of `DeserializedPlaceholderString`, what conditions get, and can also be the one for the values of actions. Its getters are the only place that reads numbers, booleans and choices.
  Renamed values of actions need `ParameterList#toRealNames` before that, placeholders and conditions do it on their own.
- **`ParameterType`** says what a user interface should show for a value, for example a switch, a list or a file chooser. `ParameterList#isUsed` and `#getType` also need the other values, because some parameters
  only matter, or have another type, depending on them.
- **`isValid` is only for warnings.** Values that aren't valid still get to the placeholder or condition, and numbers outside of the range don't get changed. `ParameterList#findProblems` checks all values at once.
- **Lists** (`Parameter.Builder#list`, `isList()`) have more than one entry in one value, separated by commas, like `1, 15`. User interfaces need a control for each entry then, or a text field. Entries can't contain commas.
- **Lookups** (`ParameterLookups`) are suggestions, users can always enter something else. They can be slow, for example for all items, so only get them when a list opens. They have to get called in the main thread.
  Ask `ParameterList#getLookupEntries(parameter, values)` for them, because some parameters have another lookup depending on the other values. `STRUCTURES` can be empty the first time on servers, until the server answered.
- **`ParameterSentence`** shows in one line what something does with its parameters. Lists of conditions use it, and actions could do that too.
- **`TextKind`, `ParameterType.MATH_EXPRESSION`, `REGEX` and so on** can choose the highlighting of text editors.

## `placeholder`

The core of the placeholder system. Scanning, nesting, escaping, memo, caches, limits and error texts are the same: a random comparison of 300,000 texts between both
parsers had identical results. Only the parameters of a placeholder get replaced in another order, see below. All mods share one parser and one registry.

Old layouts keep working without changing them: `"values"` still gets read, only new placeholders get written with `"params"`, and every renamed placeholder still knows its old identifier.
The only exception are some expressions of `calc`, see `math`.
This implements the placeholder parts of the FancyMenu issues 1849, 1850, 1851, 1857 and 1883. What they plan for actions and the user interface is still open. `condition` has the part for requirements, and `event` the one for listeners.

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `customization/placeholder/PlaceholderParser`, `PlaceholderRegistry`, `Placeholder`, `DeserializedPlaceholderString`, `RawValuePlaceholderResolver`, `BoundedConcurrentCache`, `LogCooldownTracker` | Same names. The last two are in `util`. |
| `customization/FreshValuesScope` | `placeholder.FreshValuesScope`. All action blocks have to use this one, otherwise the parser, `CachedConditions` and `file_exists` don't see their scope. |
| `PlaceholderParser.ParsedPlaceholder` | `ParsedPlaceholder` |
| `PlaceholderParser#findPlaceholders(text, new HashMap<>())` | `PlaceholderParser.findPlaceholders(text)` |
| `ShortReferenceResolver` | `VariableReferences` |
| `ShortReferenceResolver.NameLookup` (`ValuePlaceholderHolder`) | `VariableReferences.find(text, nameStart)`, whose `nameLength()` also respects the variables of other mods |
| `ValuePlaceholderHolder#applyValuePlaceholders(text, placeholders)` followed by `PlaceholderParser#replacePlaceholders` | `PlaceholderParser.replacePlaceholders(text, localVariables, false)` with `LocalVariables`, see "Different behavior" |
| `PlaceholderParser#resolveVariableReferences` | `VariableReferences.resolve(text)` |
| `PlaceholderCachingController`, `setPlaceholderCachingController` | `PlaceholderParser.setCachingDuration("fancymenu", () -> FancyMenu.getOptions().placeholderCachingDurationMs.getValue())` |
| `isCachingPlaceholders`, `getPlaceholderCachingDurationMs` | `PlaceholderParser.getCachingDuration() > 0`, `getCachingDuration()` |
| `ConsumingSupplier<String, String>` of the parsing processors | `UnaryOperator<String>` |
| `TextEditorWindowBody#getPlaceholdersOrderedByCategories` | `PlaceholderRegistry.getPlaceholdersByCategory()` |
| `Placeholder#getValueNames` | `getParameters()` with a `parameter.Parameter` for every value |
| `dps.values`, `ParsedPlaceholder#getValues` | `dps.params`, `ParsedPlaceholder#getParameters` |
| `SerializationHelper#deserializeNumber` and `#deserializeBoolean` with `dps.values.get(name)` | `dps.getInt(PARAMETER)`, `getLong`, `getFloat`, `getDouble`, `getBoolean`, `getChoice`, which use the default value of the parameter. `tryGet...` returns NULL for invalid values, and there also are versions with a name and a fallback. |
| Hints like `some.element.id` in `Placeholder#getDefaultPlaceholderString` | Real default values, see `Parameter.Builder#defaultValue`. Without one, `getInitialPlaceholderString()` takes the first entry of the parameter's lookup. |
| `Placeholder#getAlternativeIdentifiers` | `getLegacyIdentifiers`. Renamed values have the same with `Parameter.Builder#legacyNames`. |
| `Placeholder#shouldShowUpInPlaceholderMenu(editor)` | `isShownInLists()`, see "Current editor" below |
| `Placeholder#getCategory` (text) | `registry.Category`, for example `Category.GUI`, or an own one from `Category.register`. The texts `fancymenu.placeholders.categories` can go. |
| `PlaceholderRegistry#register(placeholder)` | `PlaceholderRegistry.register("fancymenu", placeholder)` |
| Name, description and category methods of most placeholders | `LocalizedPlaceholder`, or `SimplePlaceholder` for placeholders without an own class |

FancyMenu has to register these things once, before the first text gets parsed:

- `PlaceholderParser.addParsingProcessor(BEFORE_REPLACING_PLACEHOLDERS, TextEditorWindowBody::compileSingleLineString)`.
- The caching duration from the table above.
- A `VariableSource` for the variables with `VariableReferences.addSource`. `find` looks up one variable in `VariableStore`, `resolve` has to call `VariableStore#resolveReferences`, so all variables of
  a text still get their values from the same moment under one lock, and `getRevision` returns the revision of the variables. Without `getRevision`, `MarkdownRenderer` parses its texts every frame.
- `PlaceholderParser.addSkipListener` with the dialog from `Placeholder#checkAsync`. The listener runs in the thread that parsed the text, so the dialog has to be opened in the main thread.
- The lookups for the parameters of its own placeholders with `ParameterLookups.register`, see "Stays in FancyMenu" in the next section.

Other places that have to change:

- `LegacyMarkdownSettings#placeholder` builds its text itself and writes `"values"`. Use `DeserializedPlaceholderString.of(identifier, namesAndValues).toString()`.
- `TextEditorWindowBody#updatePlaceholderEntries` has to paste `getInitialPlaceholderString()` (2 places), otherwise the values don't fit to the layout. For showing what a placeholder returns in an editor, use
  `PlaceholderParser.preview`, which never replaces placeholders that don't work in the current place.
- `ActionBridge` (`fancymenu.placeholders` in the browser) has some traps, because websites that already exist have to keep working:
  - It needs `getWithParams()`, with `getWithVars()` as second name for the same function.
  - It fills the values into `DeserializedPlaceholderString` itself, but only the parser knows legacy names. So it has to call `PlaceholderRegistry.getParameters(placeholder).toRealNames(values)` first, or old names
    like `path` of `randomtext` stop working.
  - It demands all value names. Only demand the parameters that aren't `isOptional()`.
  - It answers with `placeholder.getIdentifier()`, which is the new identifier now. Return the one from the request instead, because websites can compare it.
- `AiExportTypeWriter#writePlaceholder` can write the type, the options and the description of every parameter now. Its example should stay `getDefaultPlaceholderString()`,
  because `getInitialPlaceholderString()` depends on what exists right now.

Delete all tests that are directly in `customization/placeholder`, plus `FreshValuesScopeTest`. `ValuePlaceholderHolderTest`, `ScriptValueFreshValuesScopeTest` and the tests of the variables stay.

### Different behavior

**Can break things:**

- **Shared settings:** If another mod also sets a caching duration, the shortest one counts. Processors and variables of FancyMenu also affect the texts of other mods, and the other way around.
  At every `$$`, the longest name of all mods wins.
- **Current editor:** Persephone never gets the layout editor. Lookups, `isShownInLists()` and everything else that depends on the opened layout have to ask `LayoutEditorScreen.getCurrentInstance()` themselves.
  That is the same object that `getPlaceholdersOrderedByCategories` passes to `shouldShowUpInPlaceholderMenu` today. No placeholder of FancyMenu overrides that method, but addons could.
- **Signatures:** `DeserializedPlaceholderString` has no empty constructor anymore (32 calls), use
  `DeserializedPlaceholderString.of(id, "name", "value")` or `build(id, map)`. Constructor and `build` copy the map.
- **Identifiers** can only have `a-z`, `0-9`, `_` and `-`, everything else fails while registering. All placeholders of FancyMenu fit, but addons could have others. These need a new identifier, and the old one as legacy
  identifier, which can have all characters except for quotes.
- **Parameters:** Two of them with the same name, invalid default values and conditions that can never be true fail right when the game starts, so typos don't stay unnoticed.
- **`getAvailability` is abstract**, so every placeholder has to say where it works. It doesn't change how texts get replaced, only previews care about it.
- **Categories** come from one list for all kinds of things, with an icon for each. The placeholders of Persephone moved from Client, GUI, World and Other to better fitting ones like Player, Input, Files and Game & System.
  `getPlaceholdersByCategory` returns `Category` objects as keys, already sorted by name. There is none for layouts and variables. FancyMenu's placeholders for elements are in "GUI" and the ones for variables in
  "Advanced" today, so `Category.GUI` and `Category.ADVANCED` keep that. For own ones, use for example `Category.register("fancymenu_layouts", "fancymenu.categories.layouts", "dashboard")`.
- **Descriptions** are one text with line breaks instead of a list of lines, and have no formatting codes. Every parameter has its own name and description, so the description of the placeholder doesn't explain them anymore.
  A tooltip that only shows `getDescription()` tells the user nothing about the parameters.

**Smaller differences:**

- The parameters of a placeholder get replaced in the order they have in the text. FancyMenu had the random-like order of a `HashMap`. Existing layouts look the same, because no placeholder of FancyMenu changes
  something that another one reads. Only placeholders of addons with side effects can notice it.
- `ParsedPlaceholder` can't be extended anymore. Every `getReplacement()` is its own parse with the current processors and has its own memo.
- Placeholders that return each other in a cycle (`a` returns `b`, `b` returns `a`) freeze the game in FancyMenu. The parser now stops there and logs it, also if the text gets longer in every round.
- The first skip of a main-thread-only placeholder also gets logged.
- `getDefaultPlaceholderString` isn't abstract anymore, it takes the default values of the parameters.
- Numbers, booleans and choices ignore all whitespace and not only spaces, and choices also ignore upper and lower case, for example `Last` for the `mode` of `file_text`. FancyMenu used the default value for
  these. `5.0` still is no whole number, because `calc` returns such numbers by default and existing layouts could change.
- `PlaceholderParser.findProblems` also reports values that don't fit to their parameter. Optional parameters never count as missing.
- `LocalVariables` are for values that only exist in one script or text, like `$$value` of a slider. Directly in a text, nothing in a value runs as placeholder, and `$$` and `&` in it stay as they are,
  while FancyMenu replaces both. Quotes in a value can't break the placeholder around it. If a variable stands in the parameter of a placeholder, the result of that placeholder gets parsed again, and the value with it, like in FancyMenu. Names can have letters, digits, `_`, `-` and `.`.
- Placeholders in the results of placeholders get replaced like in FancyMenu, for all placeholders and no matter who wrote the text. More than a million random nested and chained texts had the same results in
  both parsers.
- Texts are still limited to 100,000 characters with the same error text, but it now comes from `persephone.placeholders.error.text_too_long`.

### Stays in FancyMenu

- `VariableStore`, `VariableNameIndex` and the option for the caching duration. `ValuePlaceholderHolder` only stays as long as actions still use it, `LocalVariables` can replace it everywhere (issue 1884).
- `TextEditorWindowBody#compileSingleLineString` with its cache. If a text has none of its codes, it has to return the exact instance `s` it got. Today, it returns the equal text of an earlier call, and Persephone
  would then keep both copies of such a value, so compiled texts need up to twice the memory and fill their cache earlier. Codes always make the text shorter, so comparing the length is enough:
  - Cache hit: `return (compiled.length() == s.length()) ? s : compiled;`
  - After `putIfAbsent`: `return ((cached == null) || (cached.length() == s.length())) ? compiled : cached;`

### FancyMenu bugs

**Fixed by switching to the new classes:**

- A placeholder whose result contains itself fills the memory until the game crashes, for example a sword with the name `{"placeholder":"lastdeathmessage"}` that kills someone whose layout shows the last
  death message. (Confirmed with the same loop in Persephone and by reading FancyMenu's code.) The parser now stops there.

## `placeholder.placeholders`: all other placeholders

80 placeholders with the same value names as in FancyMenu. Persephone registers them on its own. A comparison with random values had the same results for all text, number and time
placeholders, except for the differences below. `json` still returns exactly what Konkrete's `JsonUtils` returned, `JsonPlaceholderTest` checks that.

Many identifiers got modernized, for example `mcversion` to `mc_version`, `playername` to `player_name`, and everything with `_fm` at the end lost it. The old ones stay as legacy identifiers, so texts of users don't have to
change. Code, documentation and default layouts should use the new ones. The old names of all placeholders are where they get created, see the calls of `legacyIdentifiers` and `withLegacyIdentifiers`.

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| The placeholders in `customization/placeholder/placeholders/advanced`, `client`, `gui`, `other` and `realtime`, except for the ones in "Stays in FancyMenu" | `Placeholders`, and `ClientPlaceholders` for the ones that only work on the client |
| `FileTextPlaceholder#clearCache`, `RandomTextPlaceholder#clearCache` (`ProfileRuntimeReloader#resume`) | `Placeholders.clearLoadedContent()` |
| `JsonPlaceholder#onReload`, `WebTextPlaceholder#onReload` | A listener for `ModReloadEvent` that calls `Placeholders.clearLoadedContent()` |
| `CalculatorPlaceholder` with exp4j | `math.MathExpression`, see `math` |

FancyMenu has to register these things once, before the first text gets parsed. All of them affect the placeholders of all mods:

- `PlaceholderFiles.allowRelocated(FancyMenu.MOD_DIR_PATH, FancyMenu.INSTANCE_DATA_DIR_PATH)`. Without it, placeholders can't read files in these directories if the user replaced them with links.
- `PlaceholderFiles.addPathConverter(ResourceSourceType::getWithoutSourcePrefix)`. Without it, paths like `[source:local]/config/file.txt` stop working.
- `LocalizationPlaceholder.addFallback(CustomLocalsHandler::localize)` for the custom localizations. Has to return NULL or the key itself for unknown keys.

In `Placeholders`, only the 31 placeholders in "Stays in FancyMenu" are left. The texts `fancymenu.placeholders.<name>` of all others can go. Texts about layouts, custom localizations and the security of FancyMenu are not in the
new descriptions.

Delete `MathCeilAndFloorPlaceholderTest`, `FileTextPlaceholderTest`, `JsonPlaceholderTest`, `JsonPlaceholderWebCacheTest`, `TextCasePlaceholdersFormattingCodesTest`, `SplitTextPlaceholderTest`, `TextWidthPlaceholderTest`,
`WebTextPlaceholderCacheTest`, `RandomTextPlaceholderTest`, `TextHeightPlaceholderTest` and `KeybindKeyPlaceholderTest`. The other tests in this package belong to the world placeholders or to classes that stay.

### Different behavior

**Can break things:**

- **Local files load in the background** in `json`, `file_size` and `file_md5`. They return an empty text (`file_size`: `0`) until then, which mostly takes one frame. Before, they blocked the game while reading. Scripts still get the
  value right away, but only inside of the `FreshValuesScope` of Persephone, see `placeholder`.
- **Whole numbers in `abs_num` and `neg_num`** stay whole numbers, so `-5` becomes `5` instead of `5.0`. Layouts that compare the result with `5.0` as text don't match anymore.
- **`snake_case_text`, `kebab_case_text`** and the other cases have the results of `TextCase`, see `text`.
- **`cpu_info`** is empty until the details are loaded. Scripts wait for them.
- **`.minecraft/...` in `json`** leads to the default Minecraft directory, like in `file_text`. Before, that was a folder with the name `.minecraft` in the game directory, so only layouts with such a folder have to change
  their path.

**Smaller differences:**

- `json` and `web_text` try failed links again on their own. Before, one failure turned them off until the next reload. The text still keeps the placeholder until loading works.
- `json` also accepts the source prefixes of FancyMenu, because all file placeholders use the same path converters.
- `random_text` shows normal text right away instead of being empty at first, and notices changed local files after 1 second instead of 30.
- `file_text` and `random_text` also show files that aren't valid UTF-8, and keep their text while the file or website can't get read.
- `crop_text` counts missing, invalid and negative numbers as 0 instead of keeping the placeholder.
- `number_base_convert` still uses base 10 without `to_base`, but `PlaceholderParser.findProblems` reports the missing value.
- `switch_case` supports results with a colon and empty ones, like `1:https://example.com,2:`.
- The case placeholders keep `%n%`.
- `calc` never uses the scientific notation, so `5000000*2` is `10000000` instead of `1.0E7`. Some expressions have other results or are errors, see `math`.
- `math_round` accepts very high numbers for `decimals`, and keeps the placeholder if the result has more than 100,000 digits.
- `random_number` works for all ranges.
- `minecraft_option_value` also finds options without an `OptionInstance`, like `lang`. `keybind_key` also finds keybinds that aren't in the controls menu.
- `loaded_mods` and `total_mods` work in every thread. `total_mods` doesn't add OptiFine anymore.
- `clipboard_content` outside of the main thread returns the last known content, because SDL doesn't allow reading it there.
- `jvm_cpu` and `os_cpu` get measured at most every 0.5 seconds.
- Errors get logged at most every 10 seconds per placeholder instead of every time it gets replaced.
- The default values are real ones that work right away, for example a small JSON text for `json`. Only new placeholders from the list are affected.

### Stays in FancyMenu

| Placeholders | Reason |
| --- | --- |
| `screenid` | Uses the universal screen identifiers and custom GUIs |
| `mouseposx`, `mouseposy` | Return `10` in the layout editor, see below |
| `elementwidth`, `elementheight`, `elementposx`, `elementposy`, `text_input_field_value`, `text_element_content_height`, the 3 for scroll areas | Read elements of the current layout |
| `vanillabuttonlabel` | Reads widgets through the layout system |
| `getvariable`, `list_get`, `list_size`, `list_index_of`, `list_join` | Read `VariableHandler` |
| The 5 in `placeholders/audio` | Read audio elements |
| The 8 in `placeholders/video` | Read video elements and video menu backgrounds |

**Mouse position:** Persephone's placeholders always return the real position, so elements would follow the mouse in the layout editor. That's why FancyMenu keeps `MousePosXPlaceholder` and `MousePosYPlaceholder` with their
identifiers `mouseposx` and `mouseposy`. They return `10` while `ScreenUtils.getScreen()` is a `LayoutEditorScreen`, and otherwise `ClientPlaceholders.MOUSE_POS_X.getReplacementFor(dps)` or the one for `MOUSE_POS_Y`.

- In Persephone, both are only legacy identifiers of `mouse_pos_x` and `mouse_pos_y`. Real identifiers always win over them, no matter which mod registers first, so all old layouts use the ones of FancyMenu.
- Registering `mouse_pos_x` and `mouse_pos_y` again fails with an exception. Leave these two out of the list and the search of `TextEditorWindowBody`, otherwise users see everything twice.

They can all extend `LocalizedPlaceholder`. `BuiltInPlaceholder` is only for Persephone, because it uses the localization keys of Persephone. `LocalizedPlaceholder` needs the keys `<key>.name`, `<key>.desc` and
`<key>.params.<name>.name` and `.desc`, so the texts have to move from `fancymenu.placeholders.<name>`.

Their parameters:

- **Elements** (`id`, `element_identifier`, `background_identifier`): `ParameterType.LOOKUP` with own lookups. Persephone knows nothing about elements and layouts, so FancyMenu has to register these lookups on its side,
  see below.
- **`getvariable`, `list_get` and the other list placeholders, `vanillabuttonlabel`:** `ParameterType.LOOKUP` with own lookups for variables, list variables and the widgets of the screen.
- **`audio_element_current_track`:** `display_name_mappings` is a `KEY_VALUE_LIST` with `new KeyValueListFormat("%:%", "=>")`, optional and empty by default. Its `find` replaces `AudioTrackPlaceholder#getDisplayNameForTrack`.
- **`output_as_timestamp`** of the playtime placeholders only matters while `show_percentage` is off, so it needs `onlyWhen("show_percentage", "false")`.
- Only the ones that read variables work everywhere (`registry.Availability.EVERYWHERE`). Decide for the others while looking at where their layouts can be shown, for example also while the game loads with Drippy.

The lookups for elements let users pick an element instead of typing its identifier. Every kind of element that a placeholder can need gets its own one: all elements, `InputFieldElement`, `TextElement`,
`ScrollableElement`, `AudioElement`, `IVideoElement` and `IVideoMenuBackground`. For example:

```java
public static final Identifier AUDIO_ELEMENTS = Identifier.fromNamespaceAndPath("fancymenu", "audio_elements");

// Once, while the game starts
ParameterLookups.register(AUDIO_ELEMENTS, () -> {
    LayoutEditorScreen editor = LayoutEditorScreen.getCurrentInstance();
    if (editor == null) return List.of();
    // A ParameterLookup.Entry for every audio element of the layout, with its identifier as value and its name as display name
});

Parameter.builder("element_identifier", ParameterType.LOOKUP).lookup(AUDIO_ELEMENTS).build();
```

- `LayoutEditorScreen.getCurrentInstance()` is NULL outside of the layout editor, for example if a text editor gets opened from `CustomizationOverlayUI`. The list is empty then, and users type the identifier.
- The first entry should be the best one, because it becomes the value of new placeholders. That only happens if the parameter has no default value.
- The lookups run in the main thread, every time a list opens.

If one of them gets a new identifier too, for example `elementwidth`, the old one has to go into `getLegacyIdentifiers`.

### FancyMenu bugs

**Fixed by switching to the new classes.** The different results are intended:

- `ClipboardContentPlaceholder` reads the clipboard in every thread, but SDL only supports the main thread.
- `Base64EncodePlaceholder` and `Base64DecodePlaceholder` remember every text forever, so texts that change all the time slowly fill the memory.
- `MathRoundPlaceholder` calculates and writes all digits of numbers like `1e10000000`, which froze it for 15 seconds in a test.
- `UnixTimestampPlaceholder` shows the wrong description.
- `CalculatorPlaceholder` returns very big and very small results in the scientific notation, like `1.0E7` for `5000000*2`.

## `placeholder.placeholders`: world, player, server and NBT

All 87 placeholders have the same value names and results as in FancyMenu, except for the differences below. Some have new identifiers, see the section before this one. Persephone registers them on its own.

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| Everything in `customization/placeholder/placeholders/world`, `player` and `server` | `WorldPlaceholders`, `PlayerPlaceholders`, `ServerPlaceholders` |
| `client/WorldLoadProgressPlaceholder`, `client/LastWorldOrServerPlaceholder` | Same names in `placeholders.client` |
| `advanced/ClientSideNbtDataGetPlaceholder`, `advanced/ServerSideNbtDataGetPlaceholder` | `ClientNbtPlaceholder`, `ServerNbtPlaceholder` |
| `GameruleValueResolver` | `GameruleValues` |
| `networking/packets/placeholders/nbt` and `gamerule` | `ServerValueRequests` (client) with `ServerNbtReader` and `ServerGameruleReader` (server) |

Delete all of these classes with their fields and `register` calls in `Placeholders`, and `ActiveEffectPlaceholderTest`, `ActiveRaidPlaceholdersTest`, `GameruleValueResolverTest`,
`SlotItemDisplayNameFmPlaceholderTest`, `ClientSideNbtDataGetPlaceholderTest` and `LastWorldOrServerPlaceholderTest`. `IMixinLevelLoadingScreen` and `IMixinProgressScreen` can go if nothing else uses them.
The names in lists don't have the "(FM)" at the end anymore, and the identifiers don't have their `_fm`.

### Different behavior

**Can break things:**

- **`nbt_data_get_server` returns the same as `nbt_data_get`:** Lists and compounds as `value` return their SNBT, like `[1,2]`. Before, they were empty, so layouts that check for an empty text have to change. Numbers as
  `json` get multiplied with `scale`. Before, the scale did nothing there, so removing it from the text brings back the old result.
- **NBT data needs a permission (`nbt_data_get_server`), the user has to know this:** Players without the permission for `/data get` (`Permissions.COMMANDS_GAMEMASTER`, level 2) got values before and don't get them
  anymore for:
  - other players and entities by name or UUID
  - all blocks (`block`) and command storages (`storage`)
  - secret parts of their own data, like `XpSeed`, `Tags`, `data`, `Brain`, `RootVehicle` and everything from mods, see `OwnPlayerData`

  For example, a HUD can't show the command storage of a data pack to normal players anymore. The rest of the own data works for everyone, also with `@s`, which only worked for operators before.
- **Singleplayer without cheats** is the same case, because the player has no permission there either. If the user wants to keep it working in own worlds, register this on both sides:
  `ServerNbtReader.addAccessRule((player, target) -> player.level().getServer().isSingleplayerOwner(player.nameAndId()))`.
- **Gamerules need a permission on servers (`gamerule_value`), the user has to know this:** Players without permission only get `immediate_respawn`, `limited_crafting` and `reduced_debug_info`, which are the only ones
  Minecraft sends to every client. All others are empty for them now, also the example `advance_time`. Local worlds are not affected.
  `ServerGameruleReader.addAccessRule((player, rule) -> true)` brings back the old behavior, but the server has to run a mod that does this.

**Smaller differences:**

- Values from the server get forgotten when the player leaves. Before, they stayed forever, so other servers without FancyMenu showed the ones of the last server.
- `boss_name` and `current_title` without `as_json` use `ComponentConverter.toLegacyText`, see `text`. With `as_json`, click events that could open files are missing.
- `server_motd` returns the first line of a description that ends with a line break.
- `server_player_count` always is `0/0` for servers that are offline. Before, it was empty or the last known number, depending on why the server is offline.
- `server_version` is empty for servers that are offline or didn't answer yet. Before, it was the version of the client or the last known one of the server.
- `server_status` is online for all servers that send their infos, also if they never answer the ping, like very old ones.
- `world_daytime_minute` has the exact minutes of `DayTime`. Most minutes start 1 to 4 ticks later than before, and the last 4 ticks of every hour are `59` instead of `00`.
- `player_item_use_progress` is the power of the shot for bows, so it reaches `1.0` after one second. Before, it stayed almost 0. All other items have the same value as before.
- `last_world_server` returns an absolute path, also if the launcher uses a relative game folder.
- `level_save_names` and `level_save_data` work in every thread.
- `current_server_ip` has the address of the new server after a transfer, and the one of the connection if nobody knows the address. Before, it was the first server, or empty.
- `current_biome` is empty while the chunk of the player isn't loaded. Before, it was `minecraft:plains`.
- NBT placeholders with a scale return a bigger number type if the result doesn't fit, see `nbt`. `nbt_data_get` logs invalid selectors, positions and paths only once.
- Dimensions with a `/` in their ID find their name with dots in the translation key, like biomes do.

### FancyMenu bugs

**Fixed by switching to the new classes.** The different results are intended:

- `ItemCategoryPlaceholder` fills the tabs of the creative inventory. If it does that before the player opens the inventory, `CreativeModeInventoryScreen` thinks that everything is up to date and never fills its search, so searching finds
  nothing. The placeholder also keeps the names of the old language after changing it.
- `ServerSideNbtDataGetPlaceholder` with the default selector `@s` doesn't work for normal players, because Minecraft needs a permission for all selectors.
- `ClientSideNbtDataGetPlaceholder` and `ServerSideServerNbtDataRequestPacketLogic#handle` log an error with stack trace every time nothing exists at the path, so up to 30 times per second.
- `ClientSideNbtDataGetPlaceholder` converts the whole entity for every single placeholder, which takes long for players with many items.
- `ServerVersionPlaceholder` returns the version of the client for servers that are offline, because every new `ServerData` starts with it.
- `ServerStatusPlaceholder` returns offline for servers that send their infos, but never answer the ping.
- `WorldDayTimeMinutePlaceholder` returns `00` in the last 4 ticks of every hour. Its minutes also only have 16.6 ticks, so they start too early.
- `PlayerItemUseProgressFmPlaceholder` divides the time a bow is drawn by the hour that players can hold it, so the value stays almost 0.

## `platform`, `platform.mod`

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `platform/Services`, `IPlatformHelper`, `IPlatformCompatibilityLayer` and their implementations | Same names. All methods that aren't listed here have the same name and result. |
| `UniversalModContainer` | `platform.mod.ModInfo` |
| `IPlatformHelper#getItemKey`, `#getEffectKey`, `#getEntityKey` | `BuiltInRegistries.ITEM`, `MOB_EFFECT` and `ENTITY_TYPE` with `getKey`, which is all these methods did |
| `IPlatformHelper#getLoadedClientResourceLocations`, `util/resource/ClientResourceIndex`, `ClientResourceIndexBuilder` | `platform.LoadedResources.getLocations`, or `loadLocations` to not block the main thread |

Delete `MixinFilePackResources`, `MixinPathPackResources`, `MixinFixedPathPackResources` and `PackResourcesRootEnumeration`, Persephone has the same hooks. `FancyMenuResourceReload` still has to run its
own listeners, but doesn't need the `PreparedIndex` anymore, so its listener only has to do something in `apply`. Delete `FabricPlatformHelperTest`, `ClientResourceIndexTest` and
`PackResourcesRootEnumerationTest` together with their classes.

### Different behavior

**Smaller differences:**

- `LoadedResources` only collects the locations when someone asks for them, and again after a reload, instead of with every reload. `ResourcePickerWindowBody` waits for that in its first
  `getAllResourceLocations()`, so call `loadLocations()` earlier or show the list as soon as it is there.
- `getLoadedMods` creates its list only once, so `getLoadedMod` is fast enough for every frame. On Fabric, `getLoadedMod` also finds mods by their aliases (`provides`).
- `ModInfo.license` separates multiple licenses with commas instead of line breaks. The checks of `ModValidator` give the same results.
- `ModInfo.description` is empty on NeoForge if a mod has none, instead of `MISSING DESCRIPTION`, and has no empty lines at the end.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- `NeoForgePlatformHelper#getLoadedMods` returns NULL as authors.
- `MixinFilePackResources` wraps a call that runs for every single file of a ZIP pack each time Minecraft lists a directory. Persephone's hook only runs once per listed directory.

## `player`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/player/CameraRotationObserver`, `PlayerPositionObserver` | `CameraMovement`. Rotation X is `getDeltaPitch`, Y is `getDeltaYaw`. |
| `MixinMinecraft#tail_onPick_FancyMenu`, `#findExtendedEntityHit_FancyMenu` | `SightEvents` for the listeners, see `event.client`. `LookTargets.find` for single checks. |
| `customization/placeholder/placeholders/player/LastDeathMessageTracker` | `PlayerDeaths.getLast` |
| The hook for `ON_DEATH` in `MixinClientPacketListener` | `PlayerEvents.DIED`, see `event.client` |
| `util/LocalPlayerUtils#sendPlayerCommand`, `#sendPlayerChatMessage` | `ChatSender.send` |
| `LocalPlayerUtils#getMaxAbsorption` | `player.getMaxAbsorption()` |
| `IMixinHud`, `IMixinBossHealthOverlay`, `IMixinSpectatorGui` | `HudInfo` |
| `IMixinAbstractContainerScreen` | `AccessorMixinAbstractContainerScreen` |
| `ActiveEffectPlaceholder#getEffectAt`, the calculation in `PlayerItemUseProgressFmPlaceholder` | `PlayerUtils.getEffects`, `getItemUseProgress` |

Remove `CameraRotationObserver.tick`, `PlayerPositionObserver.tick`, `tail_onPick_FancyMenu` and both `stopLooking` methods from `MixinMinecraft`, and `after_handlePlayerCombatKillSetScreen_FancyMenu` from
`MixinClientPacketListener`.

### Different behavior

**Can break things:**

- **`&` codes:** `ChatSender` removes characters that the chat doesn't allow, also `§`. `SendMessageAction` still has to convert `§` to `&` first.

**Smaller differences:**

- `CameraMovement` returns 0 for the first tick after nothing used it for 5 seconds.
- `PlayerDeath.plainText` has no formatting codes.

### FancyMenu bugs

**Fixed by switching to the new classes.** The different results are intended:

- The position and rotation placeholders return a huge jump in the first tick after joining a world, because the observers start at 0, and also if the camera switches to another entity.
- The last death message is missing in worlds with immediate respawn, because the hook only runs if the death screen opens.
- `SendMessageAction` disconnects the player if the message is longer than 256 characters or contains line breaks.

## `properties` and `properties.types`

The file format is the same: 3 million random texts gave exactly the same results as FancyMenu's parser, and 1 million random files got written the same way, except for values that end with `{`, see below.
Persephone's `Property` has no user interface. How to build it on top is described under "Stays in FancyMenu".

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `PropertiesParser#deserializeSetFromFile`, `#deserializeSetFromStream` | `PropertiesParser.read(path)`, `read(stream)` |
| `PropertiesParser#deserializeSetFromFancyString` | `PropertiesParser.parse` |
| `VariableStore#isStructurallyComplete`, then `#deserializeSetFromFancyString` | `PropertiesParser.parseStrict` |
| `PropertiesParser#serializeSetToFancyString`, `#serializeSetToFile` | `serialize(set)`, `write(path, set)` |
| `PropertyContainer#setInvulnerableProperties` | `setOverwriteProtected` |
| Loops that copy all entries of `getProperties()` (`LayoutBase#convertContainerToSerializedElement`, `WidgetSettings`, `WidgetIdentifierMigration`, `Executable`) | `putAll(container)` |
| `Objects.requireNonNullElse(container.getValue(name), fallback)` | `container.getValue(name, fallback)` |
| `Property.integerProperty(key, value, label, behavior)` and the other factories for normal types | `new IntegerProperty(key, value, behavior)`, `LongProperty`, `FloatProperty`, `DoubleProperty`, `BooleanProperty`, `StringProperty`, `ColorProperty`. The label moves to `setLabelKey`, the current value to `set`. |
| `Property#optionalHexColorProperty` | `new ColorProperty(key, hex).setOptional(true)`. `hasColor()` replaces the own checks for empty text. |
| `Property#enumProperty` | `CycleProperty.ofEnum(key, value)` |
| `Property#soundSourceProperty` | `CycleProperty.ofNames(key, value, List.of(SoundSource.values()), SoundSource::getName)` |
| `NumericInputBehavior.<Float>builder().rangeInput(a, b).step(c).build()` | `NumericInputBehavior.range(a, b).withStep(c)`, also `free()` and `cycle(values)` |
| `#tryGetNonNull`, `#tryGetNonNullElse` | `getOrDefault`, `getOrElse` |
| `#forceSet` | `setUnchecked`, but see below |
| `#addValueSetListener`, `Property.ValueSetListener` | `addListener`, `PropertyListener`. A listener for `Object` fits every property without a cast. |
| `#setValueSetProcessor`, `#setValueGetProcessor` | `setSetProcessor`, `setGetProcessor`. For fixed ranges: `setSetProcessor(behavior::clamp)`. |
| `#setUserInputTextValidator`, `#getContextMenuEntryLocalizationKeyBase` | `setInputValidator`, `getLabelKey` |
| `#setDeserializationCodec`, `#setSerializationCodec` | A `PropertyCodec` in the constructor |
| `#getRawInputOrFormattedValue` | `getInputText` |
| `ManualInputSnapshot`, `#createValueSnapshot`, `#applyValueSnapshot` | `PropertySnapshot`, `createSnapshot`, `applySnapshot`, for all properties |
| `Property#toString` (returns the saved text) | `getSerializedValue` |
| Loops over `getPropertyMap()` that call `serialize` or `deserialize` | `serializeProperties(container)`, `deserializeProperties(container)` |
| `(IntegerProperty) holder.getProperty(key)` with NULL checks | `holder.getProperty(key, IntegerProperty.class)` |
| The anonymous `PropertyHolder` in `CustomizationOverlayUI` | `PropertyHolder.create()` |
| `RuntimePropertyContainer` | Same name and same methods |

`PropertiesParser#stringifyFancyString`, `#unstringify` and `Property#clone` have no callers.
Delete `PropertiesParserTest`, `EnumPropertyTest`, `SoundSourcePropertyTest`, `OptionalColorPropertyTest` and `NumericInputBehaviorTest` together with their classes. `BooleanPropertyToggleModeTest` stays.

### Different behavior

**Can break things:**

- **`setUnchecked` removes the manual input, `forceSet` kept it.** `VanillaWidgetElementBuilder#stackElements` first copies some values with `copyValueFrom`, and then calls `forceSet(property.get())` for all
  changed properties. With `setUnchecked`, all placeholders of these values would be gone. Replace the whole loop with `stack.copyPropertyValuesFrom(e, property -> !property.isDefault())`.
- **Order in `PropertySnapshot`:** The value comes first, then the manual input. `ManualInputSnapshot` has them the other way round (`ShapeBlurRadiusTest`).
- **`getProperties()` of `PropertyContainer`:** It is unmodifiable, and its values have real line breaks instead of `%%!serialized_property_newline!%%`. Copying entries with `putProperty` still works.
- **`PropertiesParser.write` throws** an `IOException`, `serializeSetToFile` only printed it. `ScreenCustomization` (saving `customizable_menus`) and `LayoutHandler#saveLayoutToFile` have no `catch`.
- **`PropertyHolder#getProperties`** returns the live values of the map instead of a copy.
- **`setTextResolver(null)`:** `getString()` replaces placeholders for all properties by default, like today. Don't turn it off for properties that only have `placeholders` set to false, because for sound
  channels, panoramas and slideshows (`soundSource`, `panoramaName`, `slideshowName`) `getString()` replaces them today as well. Keep the flag in the user interface instead.

**Smaller differences:**

- Values that end with `{` get an invisible character (`U+200C`) at the end in files. Persephone removes it when it reads them. Only matters if something
  else reads the files without `PropertiesParser`. Files that older versions already tore apart load the same way as before.
- Listeners run after the value got stored. All existing listeners were checked, none of them needs the old value in the property. They also get the values of manual inputs as `oldValue` now.
- `getInteger`, `getFloat` and so on ignore placeholders that return `NaN` or infinite numbers, and use the normal value instead. Saved values can still be `NaN`.
- Unknown names of enums and sound channels become the current default value, not the one the property got created with. Only matters after `setDefault` (`MarkdownSettings`).
- `ColorProperty` also understands color names and short hex colors, which were white before.
- `copy()` leaves out listeners.
- Damaged files log a warning. Unlike before, the log never contains the content of the file.

### Stays in FancyMenu

- The whole user interface of `Property`. Move it to one class next to `ContextMenuBuilder`, for example `PropertyMenus`, with a method `addEntry(menu, builder, property)` that replaces the
  363 calls of `buildContextMenuEntryAndAddTo`:
  - It picks the entry by the class of the property: `BooleanProperty`, `NumberProperty`, `ColorProperty`, `StringProperty`, `CycleProperty`. Everything it needs is in the property: `getLabelKey`, `getInputBehavior`,
    `isOptional`, `isMultiLine`, `getInputSuggestions`, `isValidInput`. It also hides the entry if `isDisabled` is true.
  - The four copies of the number entry and their `ValueAdapter`s become one for `NumberProperty`, with `getCodec().decode`, `fromDouble` and `isWholeNumber`.
  - `setContextMenuEntrySupplier` (`DecorationOverlayOptions.Size`) becomes a `PropertyAttachment<ContextMenuEntrySupplier<?, ?>>`, which this method checks first. The value names of `enumProperty` and the
    `placeholders` flag also fit in attachments.
  - `ToggleMode`, `resolveNumberPropertyPreviewValue` and `isEmptyNumberValue` only belong to these entries. `Integer.MIN_VALUE` still means "not set" in `advancedX` and similar properties.
- `resourceSourceProperty` and `resourceSupplierProperty`: normal `Property` objects with a codec, like `PropertyCodec.of(ResourceSource::of, ResourceSource::getSerializationSource)`, and an attachment for the entry.
- `requirementContainerProperty`: a normal `Property` with `ConditionGroup.PROPERTY_CODEC` and an attachment for the entry, see `condition`.
- `executableBlockProperty`: saves more than one line, so it still has to extend `Property` and override `serialize` and `deserialize`. `getStoredValue()` replaces `currentValue`.

### FancyMenu bugs

**Fixed by switching to the new classes.** The different results are intended:

- **Data loss:** `PropertyContainer` doesn't protect values that end with `{`. `VariableStore#isStructurallyComplete` then rejects the whole file, so no variable loads, and the next change overwrites
  the file. In layouts, `PropertiesParser` tears the element apart.
- `Property#set` calls the listeners before it stores the value, so listeners that read the property still get the old one: `SliderElement#buildSlider`, `InputFieldElement#updateWidgetMaxLength`,
  `BuddyDecorationOverlay#applyStatConfig` and `AudioElement#updateVolume`. So changing the range of a slider builds it with the old range.
- `ActionInstance`, `RequirementContainer` and `AudioInstance` read their values from `getProperties()`, which still have `%%!serialized_property_newline!%%` in them. So a line break in such a value is broken after loading.
- `LongProperty` doesn't accept decimals from placeholders, unlike `IntegerProperty`. If the delay of a ticker comes from the calculator placeholder, `500.0` counts as invalid, so it runs without a delay.

## `registry`

New. The shared part of everything that users pick from a list (issue 1857). `Placeholder` and `Condition` extend `Configurable`, which is a `Describable` that code can run, and their registries use a `DescribableRegistry`.
`EventType` is a `Describable` too. `Action` can switch to them later. `Configurable` and `ConfigurableBuilder` can also be the base of `Action`, so it gets availability, thread checks, parameters and the builder from there.

- **Legacy identifiers** work for everything that is `Describable`. Placeholders in texts always keep the identifier they have. Conditions get saved with the current identifier and parameter names.
- **`Category`** knows the name of its icon, get it with `MaterialIcons.FONT.get(category.getIconName())`. Mods can add own categories with `Category.register`.
- **`getSuccessor`** marks something as deprecated. Lists should not offer it then, or show a warning.
- **Identifiers** can only have `a-z`, `0-9`, `_` and `-`. All actions, requirements and listeners of FancyMenu fit, but the ones of add-ons may not.

## `rendering`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `DrawableColor.of(text)`, `DrawableColor.ofHtml(text)`, then comparing with `DrawableColor.EMPTY` | `DrawableColor.parse(text)`, which returns NULL if the text is no color, or `parse(text, DrawableColor.WHITE)` |
| `DrawableColor#getColorInt`, `#getHex`, `#getColor`, `#getAsFloats`, `FULLY_TRANSPARENT` | `argb`, `toHex`, `toAwtColor`, `redFloat` and so on, `TRANSPARENT` |
| `Color.HSBtoRGB` and `Color.RGBtoHSB` in `ColorPickerState` and `ColorPickerWindowBody` | `DrawableColor.ofHsb`, `hue`, `saturation`, `brightness`. Splitting a color and putting it together again still gives exactly the same color. |
| The `lerpColor` methods in `DebugOverlay` and `AbstractBrowserWindowBody` | `DrawableColor.blend(fromArgb, toArgb, progress)` |
| `DrawableColor#getColorIntWithAlpha`, `RenderingUtils#replaceAlphaInColor(color, float)` | `color.withOpacity(opacity).argb()`, `DrawableColor.withOpacity(argb, opacity)` |
| `RenderingUtils#replaceAlphaInColor(color, int)`, `#multiplyAlphaInColor` | `DrawableColor.withAlpha(argb, alpha)`, `DrawableColor.multiplyOpacity(argb, opacity)` |
| `RenderingUtils#setShaderColor`, `#resetShaderColor`, `#getShaderColor`, `#applyShaderColor`, `DrawableColor#setAsShaderColor` | `GuiShaderColor.set`, `reset`, `get`, `apply`, best `runWith(argb, action)` |
| `RenderingUtils#blitF` | `GuiTextures.blit`, with the same order of parameters. If the whole texture gets drawn (`u` and `v` are 0 and the texture has the size of the area), use the short version without `u` and `v`. |
| `RenderingUtils#blitMirrored`, `#blitMirroredScaled` | `GuiTextures.blitMirrored`. The size on the screen comes before the size in the texture. |
| `RenderingUtils#blitRepeat` | `GuiTextures.blitTiled` |
| `RenderingUtils#blitNineSlicedTexture` | `GuiTextures.blitNineSliced` with `NineSlice.tiled(...)` or `NineSlice.stretched(...)` |
| `GuiTextureCoverRenderer#render` | `GuiTextures.blitCover`, or `GuiTextures.blit` if the aspect ratio doesn't get preserved |
| `RenderingUtils#renderMissing` | `GuiTextures.blit(graphics, RenderableTexture.MISSING_TEXTURE, x, y, width, height, -1)` |
| `RenderingUtils#fillF`, `#fillGradientHorizontal` | `GuiFills.fill`, `GuiFills.fillGradientHorizontal` |
| `FloatBlitRenderState`, `FloatColoredRectangleRenderState` | `FloatBlitRenderState`, `FloatRectangleRenderState` |
| `IMixinGuiGraphicsExtractor#get_guiRenderState_FancyMenu().addGuiElement`, `GuiScissorUtil#getActiveScissor` | `GuiElements.add`, `GuiElements.getScissor`, and `GuiElements.getBounds` for the bounds of own render states |
| `GuiRenderPhaseAction#executeRender_FancyMenu` | `GuiRenderAction.execute` |
| `GuiMouse#extractWithMouse`, `#extractRenderState` | `GuiMouse.extractWithMouse`, see "Windows" below |
| `RenderingUtils#setTooltipRenderingBlocked(true)` and `(false)` around code, `#isTooltipRenderingBlocked` | `TooltipBlocker.runWithoutTooltips(action)`, `TooltipBlocker.isBlocked` |
| `GuiTextureSamplerUtil#clampToEdge`, `NativeImageUtil#asByteArray` | `TextureSamplers.clampToEdge`, `NativeImageUtils.toPng` |
| `RenderFrameCounter` | `FrameCounter.get`. Tests count a frame with `ClientHooks.FRAME_START.run()`. |
| `EarlyShaderSource` | Nothing to do, but see "Shaders" below |
| `RenderingUtils#resetGuiScale` | `GuiScale.reset` |
| `AspectRatio#getAspectRatioWidth`, `#getAspectRatioHeight`, `#getAspectRatioSizeByMinimumSize`, `#getAspectRatioSizeByMaximumSize` | `AspectRatio.getWidthFor`, `getHeightFor`, `cover`, `fit`. The results are the same except for the bug below, but `cover` and `fit` return a `Size` instead of an array. If the original width or height is 0, `getWidthFor` and `getHeightFor` return 0, and at least one side of the `Size` is 0. |
| `RenderableResource#getResourceLocation`, `PlayableResource` | `RenderableTexture.getTextureLocation`, `media.Playable`. The interfaces of the resource system can extend them, so everything in Persephone also accepts the resources of FancyMenu. |
| `RenderableResource#MISSING_TEXTURE_LOCATION` | `RenderableTexture.MISSING_TEXTURE` |

Delete `EarlyShaderSourceTest`, `GuiTextureCoverRendererTest` and `RenderingUtilsColorTest` together with their classes.

Remove these mixins and hooks, Persephone has them now:

- `MixinGuiGraphicsExtractor`, `MixinGuiGraphicsExtractor_ScissorStack`, `MixinScreenRectangle` and `MixinPoseStack` completely
- Everything in `MixinGuiRenderer` except for the panorama renderer and the call of `JsonModelGuiDraw#close`
- `MixinGameRenderer#after_init_FancyMenu`, `MixinGameRenderer#wrap_newFallbackPipelineCache_FancyMenu`
- `AccessorMixinGameRenderer`, `IMixinGuiGraphicsExtractor`, `IMixinGuiRendererDraw`, `IMixinBufferBuilder`, `IMixinByteBufferBuilder` and `IMixinNativeImage`, as soon as nothing uses them anymore

### Different behavior

**Can break things:**

- **Shaders:** Pipelines only work before the first resource reload if their shaders are in the namespace of the mod. FancyMenu's shaders are in the one of Minecraft (`core/fancymenu_gui_panorama`). Move
  the ones that stay to `assets/fancymenu/shaders/` and use `Identifier.fromNamespaceAndPath("fancymenu", ...)` in their pipelines, or the panorama fails in customized loading screens.
- **Windows:** `PiPWindow` and `AbstractLayoutEditorWidget` give their content a mouse position relative to their body, and the hook for `containsPointInScissor` maps it back. Persephone does that with the
  pose: `GuiMouse.extractInPose(graphics, () -> GuiMouse.extractWithMouse(graphics, localMouseX, localMouseY, screen))`, called after the pose got moved and scaled. Without the outer call, nothing in a
  window reacts to the mouse if it isn't in the scissor by chance.
- **Tinted twice:** Textures always get tinted with the shader color, also if they have a color of their own. `blitF` with a color ignored the shader color before. The versions without a color are gone, use
  `-1` and not `GuiShaderColor.get()`, or the color gets applied twice.
- **Images with transparency:** `ImageElement` and `ProgressBarElement` show repeated and nine-sliced textures with their real opacity now, see the bugs below. In existing layouts, they get more visible.
- **Integers without alpha:** `DrawableColor.of(int)` uses the alpha channel for everything, also for the text. Use `ofRgb` for integers like `0xFFFFFF`.

**Smaller differences:**

- `toHex` always returns `#RRGGBBAA` in upper case. `getHex` returned what the user typed, so saved colors can look different, but they are the same color.
- `parse` also accepts `#RGB`, `#RGBA` and all color names of CSS everywhere, not only in Markdown. Digits with a sign in front, like `+f`, and a `#` that isn't at the start are no color anymore.
- `withOpacity` and `multiplyOpacity` round to the nearest value instead of down, so the alpha can be 1 higher. An opacity of 50% is 128 and not 127.
- The shader color goes back to white at the start of every frame.
- Repeated textures also repeat if their sampler doesn't do that on its own.
- `blitCover` cuts the texture instead of drawing over the edges with a scissor. The size isn't rounded to whole units anymore, so the texture can be moved by less than one unit.
- Nine-sliced textures that are smaller than their borders cut the borders instead of drawing them over each other.
- `FrameCounter` goes up before screens collect what they render. Something from the last frame is always exactly one count behind, and not sometimes zero.
- `renderMissing` had pink in the top left corner, the texture of Minecraft has black there.

### Stays in FancyMenu

- The panorama renderer, `JsonModelGuiDraw`, and the deferred tasks of `RenderingUtils` (`#addDeferredScreenRenderingTask`), which `MixinScreen` runs.
- `RenderingUtils#restoreRawRenderStateDefaults`, because it repairs the state of OpenGL behind Minecraft's back.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- `blitRepeat` and `blitNineSlicedTexture` without a color apply the shader color twice. An `ImageElement` with an opacity of 50% only has 25% if it's repeated or nine-sliced.
- `GuiRenderPhaseAction`s next to the blur of menus get lost. If only actions come before the blur, they never run. If only actions come after it, they don't run and the blur is missing. If there is nothing
  but actions, all of them run without the blur in between.
- The bounds of elements with decimals can be one unit too small, because they get rounded before the pose moves them. Things that overlap there can get drawn in the wrong order.
- `DrawableColor.of(int)` loses the transparency in `getHex` and `getColor`.
- `replaceAlphaInColor` turns negative values into a visible color.
- `AspectRatio` has rounding errors, so images can be 1 pixel too small. In rare cases, they get the size of the whole area instead and are slightly stretched.
- `fillGradientHorizontal` creates one element per column. The color picker creates hundreds of them every frame, and Minecraft compares each new element with the other ones.

## `rendering.blur`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| All `renderBlurArea...` methods of `GuiBlurRenderer` | `GuiBlur.render(graphics, x, y, width, height, style)`, see "Pose" below |
| The parameters for radius, corners, tint and opacity | `BlurStyle.of(radius).withCorners(corners).withTint(argb).withOpacity(opacity)`. The radius has another unit, see "Radius" below. The partial tick is gone, it was never used. |
| `renderBlurAreaCircle`, `renderBlurAreaCircleScaled` with roundness | `BlurStyle.withEllipse(exponent)`, with the same numbers |
| `renderBlurAreaWithIntensityAndHeader`, `renderBlurAreaWithIntensityAndHeaderScaled` | `BlurStyle.withHeader(height, argb)` |
| All `renderBlurAreaWithIntensity...` methods | Multiply the radius with `uiBlurIntensity` before it goes into the style, best in one method of `UIBase` |
| `RenderingUtils#extractVanillaLikeFullscreenBlur` | `VanillaMenuBlur.render(graphics, 0, 0, screen.width, screen.height)` |
| `RenderingUtils#convertVanillaBackgroundBlurrinessToGuiBlurRadius` | `VanillaMenuBlur.getRadius`, already in the new unit. `VANILLA_BACKGROUND_BLUR_TO_GUI_BLUR_MULTIPLIER` can go too. |
| `RenderingUtils#setVanillaMenuBlurringBlocked(true)` and `(false)` around code (`PiPWindow`, `CustomGuiBaseScreen`), `#setMenuBlurringBlocked` | `VanillaMenuBlur.runWithout(action)` |
| `GuiBlurRenderer#convertFramebufferBlurRadiusToGui` | Divide by `GuiScale.get()` |

Delete `GuiBlurKernel`, `GuiBlurPasses`, `GuiBlurPlan`, `GuiBlurRadius` and `GuiBlurRenderer`, `GuiBlurKernelTest`, `GuiBlurPlanTest` and `GuiBlurRadiusTest`, and the three `fancymenu_blur_*.fsh` shaders. Also remove the
blur from `GlslShaderSourceCompilationTest`, `SmoothRoundedBoxShaderTest` and `EarlyShaderSourceTest`.

Remove these mixin hooks, Persephone has them now:

- `MixinGameRenderer#after_close_FancyMenu`, `MixinGameRenderer#head_processBlurEffect_FancyMenu` and the call of `GuiBlurRenderer#onFrameStart_FancyMenu` in `MixinGameRenderer#before_render_FancyMenu`
- In `MixinScreen#head_extractBlurredBackground_FancyMenu`, only the part with `isVanillaMenuBlurringBlocked`. The part for layouts with their own menu background has to stay.

### Different behavior

**Can break things:**

- **Radius:** The same number blurs about 1.5 times stronger, because it means the same as in Minecraft's menu blur now. Multiplying an old radius with 0.66 gives the same picture (at most 3 of 255 difference per color
  for old radii from 3 on). FancyMenu uses the new numbers everywhere and never converts anything while rendering:
  - **Fixed radii** get changed once in the code: `UIBase.UI_BLUR_RADIUS` from 2.0 to 1.32, which all parts of the user interface use, `ShapeBlurRadius.DEFAULT_RADIUS` from 3.0 to 2.0, its limit from 16 to 11, and the
    recommendation "3-6" in `fancymenu.elements.shape.blur.radius.desc` to "2-4" in all languages. The option `uiBlurIntensity` stays as it is, also in saved configs, because it's only a factor.
  - **Old layouts** get corrected once in `Layout#deserialize`, see "Recognizing old layouts" at the top. Only `blur_radius` of `RectangleShapeElement` and `CircleShapeElement` gets saved. Correct the raw value where
    `convertContainerToSerializedElement(sec)` gets called for normal elements. `convertLegacyElements` creates its elements later, which already have the new default. The editor then shows the new number.
  - **Numbers:** Limit them to 0 to 16 first, multiply them with 0.66 and round them to two decimals. Layouts without a `blur_radius` get the new default on their own.
  - **Placeholders** as radius go into the calculator: `{"placeholder":"calc","params":{"decimal":"true","expression":"(OLD TEXT) * 0.66"}}`. If the old text gives no number, the default still gets used, but the
    calculator logs an error. Leave all other texts as they are, they already fall back to the default.
- **Pose:** `GuiBlur.render` always applies the pose, like the old methods with `Scaled` in their name. All other old methods ignore its position and scale, so their callers calculate coordinates of the
  screen themselves. `UITooltip#extractBackground`, `MenuBar#extractBackground` and `ContextMenu` call them inside of a scaled pose. Leave out the multiplication with the scale there, for the position, the
  size, the corners and the radius (`UIBase#getUIScaleBlurRadius` instead of `#getBlurRadius`), otherwise everything gets scaled twice. `PiPWindow#renderWindowBackground` has no scaled pose, so its values
  stay the same.
- **Limit for users:** There is no `MAX_RADIUS` and no `sanitize` anymore, because such a limit only makes sense for FancyMenu's elements. Move both into `ShapeBlurRadius`, with 11 instead of 16. `ShapeBlurRadiusTest` needs it too. `BlurStyle` itself only
  turns invalid radii into 0.
- **Transparent tints:** Tints are ARGB integers, so use `getColorInt()` or `DrawableColor.argb()`. An integer without alpha channel is an invisible tint.

**Smaller differences:**

- With the new radius, the blur itself looks the same, but the edges use the same antialiasing as `rendering.shape`, so single pixels at round corners differ.
- An infinite radius counts as the biggest possible one instead of 0.
- Exponents of ellipses can't be bigger than 100. There is no visible difference to a rectangle at that point.
- Context menus with their own scale, or while their opening animation runs, now also scale the radius of the blur.
- Blurred areas don't reset the shader color anymore.

### Stays in FancyMenu

- `ShapeBlurRadius`, `UIBase#shouldBlur`, `#getBlurRadius` and `#getUIScaleBlurRadius`, and the options `enableUiBlur` and `uiBlurIntensity`.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- Blurred areas in a rotated scissor only get cut to the rectangle around the scissor, so they show up outside of it.
- Elements that are tilted by exactly 90 degrees are only seen from the side and should be invisible, but their blur shows up in its full size, without any rotation.

## `rendering.font`

A `SmoothFont` is a constant that loads on its own when something uses it, so nothing has to check if it is there, register reload listeners or close it. `SmoothTextRenderer` draws and measures simple
text, `SmoothText` is for wrapped, clickable and editable text.

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `SmoothFonts.NOTO_SANS.get()` | `SmoothFonts.NOTO_SANS` |
| `UIBase#getUIFont` | Return `useMinecraftFont ? SmoothFonts.MINECRAFT : SmoothFonts.NOTO_SANS`. Drawing, measuring and wrapping work with both, so the `if (shouldUseMinecraftFontForUIRendering())` in all text methods of `UIBase` and in `ComponentWidget` can go. |
| `SmoothFonts#shouldUseMinecraftFont` | `getUIFont().isMinecraftFont()`, which also is true if the font failed to load |
| `SmoothFonts#peekShouldUseMinecraftFont` | The option, or `SmoothFonts.NOTO_SANS.hasFailed()` |
| `SmoothFonts#DEFAULT_TEXT_SIZE` | `TextSettings.DEFAULT_SIZE` |
| `SmoothTextRenderer#renderText`, `#getTextWidth` | `SmoothTextRenderer.render`, `getWidth` |
| `SmoothTextRenderer#getCaretPositions` | `SmoothText.getCaretX`, `getCaretAt` |
| `TextFormattingUtils#lineWrapComponentsSmooth` | `SmoothTextRenderer.wrap`, or `TextSettings` with `maxWidth` if the lines only get drawn |
| `SmoothFontManager#fontBuilder`, `#fontBuilderFromResources`, `#fontBuilderFromPaths` | `SmoothFont.builder(FontFile.of(...), fallbacks...)`. The base size is `Builder.baseSize`. |
| `SmoothFontManager#fontBuilderFromFolder` | `SmoothFont.builder(() -> FontFile.findAll(folder))` |
| `emojiFonts`, `colorGlyphScale`, `languageOverrides` of the builder | `emojis`, `emojiScale`, and one `language` call per language |
| `SmoothFont#getAscent` plus `#getYOffset` | `SmoothFont.getBaseline` |
| `SmoothFontManager#clear`, `SmoothFonts#clearCache`, `SmoothTextRenderer#clearCaches` | `SmoothFont.unload`, but nothing has to call it |

Remove the call of `SmoothFontManager#registerReloadListener` in `FancyMenu`, the package `util/rendering/text/smooth` with all of its tests, `StyledCodepoint` and the other private wrap methods in
`TextFormattingUtils`, and the folder `assets/fancymenu/fonts`. The fonts are in `assets/persephone/font/noto_sans` now, with their licenses in `assets/persephone/credits_and_copyright.md`.

### Different behavior

**Can break things:**

- **Line height:** Lines of `NOTO_SANS` have space for all letters now, from the top of "Å" to the bottom of "g". FancyMenu made them only as high as the upper case letters. That centers the labels of its UI, but it also draws
  lines of text, underlines and backgrounds into each other everywhere else. At size 10, lines are 13.6 instead of 7.4 high, and text at the same Y position is 3.1 lower. This affects `UIBase#getUITextHeight`, `Normal`,
  `Large` and `Small`, which 54 files use, so go through all of them:
  - **Single labels** never get centered with the line height. Add one method to `UIBase` that returns `getUIFont().getCenteredLineY(centerY, size)`, which centers the letters, and use it everywhere instead of
    `centerY - getUITextHeight...() / 2`. For example in `IExtendedWidget#renderScrollingLabelInternalUiBase` and `...UiBaseScaled`, `ContextMenu.ClickableContextMenuEntry` (label and shortcut), `MenuBar`, `ExtendedEditBox`
    (text and both hints), `TextScrollAreaEntry`, `TextListScrollAreaEntry`, `PiPWindow` (title), `ProfileUiRendering`, `AbstractBrowserWindowBody` and `TargetElementManagerScreen`.
  - **Look of labels:** All of them are exactly centered then, 0.3 higher than before at size 10. With Minecraft's font, labels that used `getUITextHeight` are 1 pixel lower than before.
  - **Multiple lines** use the line height without additional space. `UITooltip` (`renderTextLines`, `updateSize`), `EditorElementBorderDisplay` and `VariableRowEntry` add 2 per line, which only made up for the low lines.
  - **`ComponentWidget#getHeight`** returns the whole line, so rows with these widgets get higher or need the new method.
  - **Keeping the old lines somewhere:** Use an own font. It shares the big files of Noto Sans with Persephone, so it doesn't need much memory:
    `SmoothFont.builder(FontFile.of(Identifier.fromNamespaceAndPath("persephone", "font/noto_sans/noto_sans.woff2"))).yOffset(-10.0F).lineHeightOffset(-20.0F).emojiScale(0.86F).fallbackToNotoSans().build()`
- **Line breaks:** They start new lines by default. FancyMenu only does that with the option `smoothFontMultilineRendering`, which is off by default. To keep the option, use `TextSettings` with
  `multiline(...)` in `UIBase#renderText` and `getUITextWidth`.
- **Text size with Minecraft's font:** FancyMenu ignores the text size there. `SmoothFonts.MINECRAFT` scales the font by the size divided by 10, so sizes like 8, 11 and 15 from `getUITextSizeNormal`, `Large`
  and `Small` make it look uneven. Let these three methods return `TextSettings.DEFAULT_SIZE` if the font of the UI is Minecraft's font.
- **Return value:** `render` returns nothing instead of `TextDimensions`. Only `ComponentWidget` uses it, and can call `getWidth` instead.
- **Cached sizes:** Files for other scripts and for emojis load in the background, so the first text with them has empty spaces with a width of one letter for a moment. Everything that keeps widths or
  wrapped lines for longer has to calculate them again when `SmoothFont.getRevision()` changes. `SmoothText` does that itself.

**Smaller differences:**

- `§x§R§R§G§G§B§B` colors in strings don't work anymore. `UIBase` already turns strings into components, where they never worked.
- Blank lines are empty components instead of `" "`, so `SmoothTextRenderer.getHeight` returns 0 for them. The line height of the font is always right.
- `wrap` also breaks between Chinese and Japanese characters, but never in front of punctuation like `。`. Thai, Lao, Khmer and Burmese have no spaces between their words, so it finds the words with the dictionaries of the game.
- Shadow colors in the style of a component are visible, also if the text itself has no shadow.
- Tabs are as wide as a space.
- Chinese, Japanese and Korean text has the same weight as Latin text. Before, it always looked bolder, because these files of Noto Sans were SemiBold. Its size and position are the same.
- Unknown characters, like Khmer or Telugu ones, get drawn with Minecraft's font instead of `?`.
- Fonts that have Arabic and Hebrew letters connect them correctly and put vowel points where they belong. `SmoothText.getText()` returns the real letters, in the order they are visible in.

### Stays in FancyMenu

- The options `useMinecraftFont` and `smoothFontMultilineRendering`, and the text sizes and colors of `UIBase`. Its text heights mean something else now, see "Line height" above.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- `SmoothGlyphAtlas#key` only has 5 bits for the font file, but a font can have 255 of them. From the 33rd file on, wrong characters show up.
- The atlas textures only get freed when resources reload. Zooming or changing the GUI scale often adds more and more of them, because every text size needs its own characters.
- A single unknown character loads all fallback fonts, which are about 40 MB, and all of them load in the render thread.
- Strings with the codes `§x`, `§y` and `§z` keep their old colors after the UI theme changed, because their layouts are cached by the text.
- Obfuscated text has other characters than its shadow.
- Obfuscated text only swaps characters that have exactly the same width. Many letters never change because of that, and Chinese, Japanese and Korean text stays completely readable.
- `lineWrapComponentsSmooth` can return lines that are wider than allowed, because the rest of a word doesn't get checked again after a line break. If an indented line starts with a long word, it adds a
  blank line.
- `lineWrapComponentsSmooth` changes the order of Hebrew and Arabic text, and drawing it does that again.

## `rendering.glsl`

FancyMenu keeps the settings of the element, the background and the overlay, and turns them into a `GlslCode` when they change. `GlslShader` replaces `GlslShaderRuntime`.

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `GlslShaderRuntime` | `GlslShader` |
| `GlslShaderRuntime.RenderSettings`: sources, compile mode, blending, `ChannelRouting` | `GlslCode.builder()`. `GlslShader#setCode` does nothing if the code is equal, so it can get called in every frame. |
| `RenderSettings`: `timeScale`, `freezeTime`, `useInput`, `mousePositionRequiresHold` | `GlslShader#setSpeed`, `setPaused`, `setInputEnabled`, `setMouseOnlyWhileHeld` |
| `RenderSettings#opacity`, the area | Parameters of `GlslShader#render` |
| `CompileMode.AUTO` with `forceShadertoyCompatibility` | `GlslMode.AUTO` |
| `CompileMode.AUTO` without `forceShadertoyCompatibility` | `GlslMode.AUTO_PREFER_MAIN` |
| `CompileMode.DIRECT`, `CompileMode.SHADERTOY` | `GlslMode.MAIN`, `GlslMode.SHADERTOY` |
| `ChannelInput.RESOURCE0` to `RESOURCE3` | `GlslInput.TEXTURE_0` to `TEXTURE_3` |
| `iChannel0Source` to `iChannel3Source` in `RenderSettings` | `GlslShader#setTexture(slot, texture)` |
| `GlslShaderRuntime#isSourceMissing`, `#getLastCompileError`, `#getFrameCounter` | `GlslCode#isEmpty`, `GlslShader#getErrors`, `GlslShader#getFrameCount` |
| `VariableHandler` and `UserVariableSnapshot` in `GlslFrameUniformState` | `GlslShader#setUniformSource`, see below |
| `GlslShaderValidator` | `GlslCode#check`, which works without rendering the shader |

Delete everything in `util/rendering/glsl` except `GlslOwnedResourceLifecycle`, and all tests there except `GlslOwnedResourceLifecycleTest`. Remove `GlslShaderRuntime::shutdownPipelines` from `ClientShutdownHandler`.

Remove all calls of `GlslRuntimeEventTracker`, Persephone listens on its own: in `MixinMouseHandler` (scrolling, pressed and released buttons, movement) and in `MixinKeyboardHandler` (pressed and
released keys, `head_charTyped_FancyMenu`). The rest of these hooks does other things and has nothing to do with shaders.

### Different behavior

**Can break things:**

- **Names in shaders:** The default environment uses the prefix `mc`, but the shaders of users contain `fmAreaSize`, `fmOpacity`, `fmUv_FancyMenu` and so on. FancyMenu always has to use
  `GlslEnvironment.builder("fm", "FancyMenu").uniform("int", "fmVariableCount").build()`, best as a single constant. With it, the translated code of a shader is exactly the same as before.
- **Default inputs:** A pass without inputs gets the textures 0 to 3, but FancyMenu's default for all inputs is `NONE`. Always pass all four of them.
- **Variables:** Persephone knows nothing about them. The source gets every uniform that the shader declares and also `fmVariableCount`. It has to give `fmVarFloat_`, `fmVarInt_`, `fmVarBool_`,
  `fmVarVec2_`, `fmVarVec3_`, `fmVarVec4_` and `fmVarExists_` plus the name of the variable their values. Keep `toVariableUniformSuffix`, `toVariableValue` and `parseVariableValue` of `GlslFrameUniformState`
  for that, and the order: variables are sorted by name, and if two of them end up with the same uniform, the last one wins. The source gets called in every frame, so only parse variables again if they changed.
- **Textures that are still loading:** `ITexture#isReady` doesn't get checked anymore. `RenderableTexture#getTextureLocation` has to return NULL until the texture is ready, otherwise the shader sees
  the placeholder and its size.

**Smaller differences:**

- Shaders blend with Minecraft's normal `BlendFunction.TRANSLUCENT`. Only the invisible alpha of the window is different. All colors are exactly the same, also in screenshots, so **don't bring back the old blending**.
  `GlslGpuPipelineCache.LEGACY_IMAGE_BLEND` and the test `preservesLegacySeparateColorAndAlphaBlendFactors` go together with their classes.
- The area follows the pose of the GUI, which got ignored before. The element, the background and the overlay all use normal positions of the screen, so nothing changes for them without a pose.
- `fmMouseDelta` contains all movement since the last frame, not only the last event.
- `fmPartialTick` is the progress between two ticks, from 0 to 1. FancyMenu gives it the ticks since the last frame, so the same value as `fmGameDeltaTicks`, because that's what
  `GuiGraphicsExtractor#partialTicks` returns, despite its name.
- Uniforms like `fmVarFloat_` can have any type now, the value gets converted. Before, a wrong type was an error.
- Only the errors of the best way to compile a shader show up, one `GlslError` per problem and with the line in the code of the user. `GlslError#toString` contains the pass and the line.
- An empty shader is no error, and `getErrors` stays empty.
- Areas without a size don't free the shader anymore. Shaders that don't get rendered free themselves after about 10 seconds, so nothing leaks if a `close` is missing.
- `close` works in every thread and waits until the start of the next frame.

### Stays in FancyMenu

- The names that get saved in layouts, like `resource0` and `buffer_a` (`ChannelInput#serializedName`, `#fromSerialized`), and the settings `compile_mode` and `force_shadertoy_compatibility`.
- `writeAiExportRuntimeInfo`, the error overlay and its text for a missing source.
- `GlslOwnedResourceLifecycle`, as long as `GlslElement` wants to free hidden shaders right away.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- **Vulkan:** All shaders are upside down and at the mirrored height of the screen, so an element at the top shows up at the bottom. `GlslShaderSourceTransformer` flips the picture for Vulkan, but
  Minecraft 26.4 renders into its render targets the same way on both backends. Until the switch, `BackendCoordinates.OPENGL` for both backends fixes it.
- Shaders with more than 64 KB crash if they need the preprocessor, for example because of a macro in the length of a uniform array. LWJGL throws an `OutOfMemoryError` there, and
  `GlslShaderRuntime` only catches exceptions.
- `out highp vec4 color;` never compiles, because only outputs without a precision get a location.
- A `main` or `mainImage` that doesn't start its line, like in `float f() { return 1.0; } void main() { ... }`, doesn't get found.
- An apostrophe in `#error can't ...` hides everything up to the next one, also uniforms and functions in the lines after it.
- If rendering fails, the log gets the whole exception in every frame. Shaders with errors get logged again after every resize and every change of the screen.
- `ensureProgramForPass` hashes the source of every pass in every frame, and all variables get sorted and parsed in every frame, also for shaders that use none.

## `rendering.icon`

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `util/rendering/ui/icon/MaterialIcons` | `MaterialIcons`, with the same constants. `values()` returns a `Collection` instead of a `List`. |
| `MaterialIcon` | `Icon`, with the same `render` methods |
| `MaterialIcons#FONT_LOCATION` and the font handling below it | `MaterialIcons.FONT`, an `IconFont` |
| `IconAnimation`, `IconAnimation.Instance` | `IconAnimation`, `IconAnimation.Player` |
| `createInstance`, `reset` | `createPlayer`, `stop` |
| `setLooping`, `setLoopCount`, `setLoopDelayMs` | `repeat(repeats, delayMillis)`, with 0 repeats for an endless animation |
| `IconAnimation.Offset`, `getOffsetX`, `getOffsetY`, `getRotationDegrees` | `IconTransform` from `Player.getTransform()`, which `Icon.render` takes directly |
| `SHORT_WIGGLE_LEFT_RIGHT`, `SHORT_SPIN_UP`, `SHORT_SPIN_UP_SUBTLE`, `SHORT_PENDULUM_SWAY`, `SHORT_DIAGONAL_BOUNCE` | `IconAnimations.WIGGLE`, `SPIN`, `SPIN_ONCE`, `SWAY`, `HOP`, with the same values |

Delete `assets/fancymenu/textures/icons/material_icons.ttf`. The font is `assets/persephone/font/material_icons.woff2` now.

### Different behavior

**Smaller differences:**

- `getWidthOffset` and `getHeightOffset` have no replacement, because nothing uses them. `IconTransform` has scale factors instead.
- `Player.stop()` keeps the settings of `repeat`.

## `rendering.overlay`

The menu bar, the windows, the context menus and everything else that FancyMenu shows above all screens. A slot is an `OverlaySlot` object now, not a number.

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `util/rendering/ui/screen/ScreenOverlayHandler` | `ScreenOverlays` for adding slots, `OverlaySlot` for everything else |
| `addOverlay(overlay)`, `addOverlayFirst(overlay)` | `ScreenOverlays.addOnTop(id).setOverlay(overlay)`, `addAtBottom(id).setOverlay(overlay)` |
| `addPlaceholder`, `addPlaceholderFirst` | The same without `setOverlay` |
| `addOverlayWithId(id, overlay)`, `getOverlay(id)` | `slot.setOverlay(overlay)`, `slot.getOverlay()` |
| `removeOverlay(id, true, false)`, `removeOverlay(id, false, true)` | `slot.setOverlay(null)`, `slot.remove()`, which doesn't work for the reserved slots |
| `setVisibilityControllerFor`, `setInputConsumptionControllerFor` | `slot.visibleWhen(rule)`, `slot.inputWhen(rule)` |
| `Tickable`, only for overlays (`PiPWindowHandler`) | `TickableOverlay`. `ContextMenuHandler#tick` is empty and can go. |
| `renderAll`, `tick`, all input methods, `prepareMousePress`, `detachMouseCaptures`, `cancelMouseCaptures` | Nothing, happens on its own |

The slots in `customization/overlay/ScreenOverlays` are in `ReservedOverlaySlots`, in the same order. FancyMenu's class only keeps `registerDefaults`, so give it another name, because the one of Persephone has the
same. All names of the slots start with `RESERVED_FOR_FANCYMENU_`, except for the one of Drippy:

| FancyMenu | `RESERVED_FOR_FANCYMENU_` |
| --- | --- |
| `BROWSER_DECORATION_OVERLAY_INPUT_CONSUMERS` | `BROWSER_INPUT` |
| `PLACEHOLDER_1` to `_9` | `1` to `9` |
| `PLACEHOLDER_10` | `RESERVED_FOR_DRIPPY_EDIT_TAB`, see "Drippy" below |
| `PIP_WINDOW_HANDLER` | `PIP_WINDOWS` |
| `CUSTOMIZATION_DEBUG_OVERLAY`, `CUSTOMIZATION_MENU_BAR`, `LAYOUT_EDITOR_MENU_BAR` | `DEBUG_OVERLAY`, `MENU_BAR`, `EDITOR_MENU_BAR` |
| `PLACEHOLDER_11` to `_20` | `10` to `19` |
| `CONTEXT_MENU_HANDLER` | `CONTEXT_MENUS` |
| `PLACEHOLDER_21` to `_30` | `20` to `29` |
| `TOOLTIPS` | `TOOLTIPS` |

If FancyMenu needs a new slot, use one of the numbered ones and give it a real name in Persephone. The numbers don't matter, nothing uses these slots yet.

Remove these mixin hooks, Persephone has them now:

- `MixinGui#after_screenAssignment_in_setScreen_FancyMenu` completely
- Every call of `ScreenOverlayHandler` in `MixinMouseHandler`, `MixinKeyboardHandler`, `MixinWindow`, `MixinMinecraft`, `MixinFabricGameRenderer` and `MixinNeoForgeGameRenderer`. See `input` for the rest of these hooks.

Delete `ScreenOverlayHandlerTest` together with its class. `LayoutEditorScreenMenuBarTest` needs the new slot in `resetMenus` and `showMenuBar`.

### Different behavior

**Can break things:**

- **Filling the slots:** The reserved slots are empty and have no rules. `ScreenOverlays#registerDefaults` has to put `PiPWindowHandler`, `ContextMenuHandler` and `TooltipHandler` into theirs, and call
  `inputWhen(screen -> !PiPWindowHandler.INSTANCE.isForceFocusWindowOpen())` for `BROWSER_INPUT`, `DEBUG_OVERLAY`, `MENU_BAR` and `EDITOR_MENU_BAR`. It runs early enough. The visibility rules can move there too,
  because they stay when `refreshMenuBar` or `refreshDebugOverlay` replaces the overlay.
- **Hovering:** If `isMouseOver` of an overlay is TRUE, everything below it gets drawn without the mouse, at the position -1, except for things that the user drags right now.
  `BrowserOverlayInputConsumers.Dispatcher#isMouseOver` always returns TRUE, so after the first browser overlay, no button of any screen would light up anymore until the game restarts. It has to return FALSE.
- **Things that follow the mouse:** They would jump to the corner while the mouse is over the menu bar or the tab of Drippy, where `isMouseOver` is TRUE. That's the parallax of elements and a `TooltipElement` that
  follows the mouse (both use `cachedMouseX` and `cachedMouseY` of `AbstractElement`), and `calculateParallaxOffset` in the image and video backgrounds. They have to use `MouseInput.getX` and `getY`.
- **Mouse position of events:** `AfterScreenRenderingEvent`, `RenderScreenEvent` and the render tasks of `RenderingUtils` also get -1 then. Listeners that need the real position have to ask `MouseInput`.
- **Emojis:** `charTyped` gets called once per character, and not once per `char`. Otherwise, emojis turn into a wrong character. `PiPWindowHandler`, `ContextMenuHandler` and `BrowserOverlayInputConsumers.Dispatcher`
  have to split them with `Utf16CodeUnitDispatcher.dispatch` in their `charTyped(CharacterEvent)`. Everything they call can stay.
- **Browser that lets clicks through:** With "consume mouse clicks" off, `BrowserDecorationOverlay` uses the press for the page, but still returns FALSE. Overlays only get the release of presses they used, so the page
  only gets it through the screen. On Fabric, `AbstractContainerScreen` skips that after picking up an item (`skipNextRelease`). Pass all releases on with `InputHooks.MOUSE_RELEASE.after`, `BrowserInputState` ignores
  releases it already got.
- **Tooltips in windows:** Tooltips of vanilla work in overlays now. The ones in `SelectFileAction`, `WriteFileAction`, `MimicKeybindAction`, `SendHttpRequestAction`, `ManageResourcePackAction` and `EditBoxSuggestions` never showed up
  before. They are only in the right place if `PiPWindow` uses `GuiMouse.extractInPose`, see "Windows" in `rendering`.
- **Keys for fullscreen and screenshots:** Overlays never get them. The key picker for the condition `is_key_pressed` is in a window, so it can't pick them anymore (F2 and F11 by default). Conditions that already use them still work.

**Smaller differences:**

- Overlays get no input while a loading overlay covers them.
- An overlay that stays in its slot also gets the rest of a press if another screen opens. If it got replaced since the press, nobody gets the rest, also not the overlay that removed itself while it handled the press.
- Overlays always tick, also while their rule hides them. Of the current ones, only `PiPWindowHandler` ticks, and it has no rule.
- Click events tell about double clicks, and key events about repeats. `PiPWindowHandler` and `PiPWindow` drop both on the way, and also the modifiers of clicks, so text fields in windows only profit from it if they
  pass the whole event on.
- The release of a key goes where its press went. If a press closes a window, `ScreenKeyReleasedEvent` and `ON_KEY_RELEASED` don't run for its release anymore. If a press on the screen opens a window, they run now.
- `RenderingUtils#executeAllPostRenderTasks` runs before the overlays, not after them. FancyMenu, Drippy and Spiffy have no such tasks, only other addons could.
- `isFocused` has to stay FALSE for `PiPWindowHandler`. Overlays with the focus lose it when another screen opens, but windows stay open and should keep it.
- `IsCustomizationMenuBarVisibleRequirement` should keep using `CustomizationOverlay#isOverlayVisible`. `OverlaySlot.isVisible` is FALSE while a loading overlay is active.
- Slots can only get removed one by one, there is no `clearOverlays`.

### Stays in FancyMenu

- All overlays themselves, `BrowserOverlayInputConsumers`, `CustomizationOverlay` and its methods for visibility controllers. Drippy and Spiffy have mixins for `CustomizationOverlay` and `CustomizationOverlayUI`, so keep the
  names of their methods.

### Drippy

- Drippy puts `DrippyEditTab` into `PLACEHOLDER_10`, for all Minecraft versions. Without the old `ScreenOverlays` and `ScreenOverlayHandler` in FancyMenu, that fails, so update both mods together, and let the new Drippy
  need the new FancyMenu.
- `DrippyEditTab#registerOverlay` only needs `RESERVED_FOR_DRIPPY_EDIT_TAB.setOverlay(new DrippyEditTab())` with the same two rules. The checks for the visibility in `mouseClicked` and `keyPressed`, and `mouseDragged` returning
  FALSE, aren't needed anymore. The check for the focus in `keyPressed` still is.
- Spiffy uses no slot, but Spiffy and Drippy both use FancyMenu's `GuiMouse`, which moves too, see `rendering`.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- Releases get lost if a press on the screen opens something above it. After a right-click in `LayoutEditorScreen`, `ContextMenu#mouseReleased` takes the release away from the editor if the mouse is over the menu. If it moved far
  enough before that, the editor thinks that the user still drags the element.
- Moving or resizing a window while another screen opens leaves the window in that state (`PiPWindow.draggingTitleBar`, `activeResizeHandle`), so the next drag in it moves or resizes it again. The same still happens if the
  game loses the focus, because there is no release then. Reset both at the start of every click.
- A focused window and a browser overlay block the keys for fullscreen and screenshots.
- Overlays take clicks and keys while a loading overlay covers them, for example the button in the menu bar that leaves the screen.
- Buttons light up below the menu bar. They still do below windows, context menus and the lines of `DebugOverlay`, until `PiPWindowHandler`, `ContextMenuHandler` and `DebugOverlay` have an `isMouseOver` that
  tells if the mouse is over something of theirs.
- `renderAll` crashes with a `ConcurrentModificationException` if an overlay adds or removes one while it gets drawn.
- An overlay that throws an exception on a click or a tick crashes the game. Now it gets logged once, and the other ones go on.

## `rendering.pixel`

The toolkit below the decoration overlays, without everything that only makes sense for overlays.

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `PixelSprite`, `PixelPalette`, `PixelCanvas` | The same names |
| `PixelAtlas`, `PixelAtlasPacker`, `PixelTexture`, `PixelTextures` | Nothing, sprites and canvases use them internally |
| `PixelGraphics#sprite`, `#canvas`, `#line` | `PixelSprite#draw`, `PixelCanvas#draw`, `PixelLine.draw` |
| `PixelGraphics#pixel`, `#rect` | `GuiGraphicsExtractor#fill` |
| `PixelSprite.fromCodes`, `#rotatedClockwise`, `#codeAt`, `#bake(palette)` | `PixelSprite.of(width, height, codes)`, `#rotateClockwise`, `#getCode`, `#toPixels` |
| `PixelCanvas#get`, `#set`, `#blend`, `#stamp`, `#fill`, `#pixels` | `#getPixel`, `#setPixel`, `#blendPixel`, `#blendSprite`, `#fillRect` with the whole size, `#getPixels` |
| `PixelCanvas#markAllDirty` | `PixelCanvas#markDirty()` |
| `PixelMath#mix`, `#blendOver`, `#scaleRgb` | `PixelColors.mix`, `blendOver`, `darken` |
| `PixelMath#withAlpha`, `#scaleAlpha` | `DrawableColor.withAlpha`, `multiplyOpacity` |
| `PixelMath#opaque`, `#argb`, `#alpha`, `#red`, `#green`, `#blue` | `ARGB.opaque`, `color`, `alpha`, `red`, `green`, `blue` of Minecraft. See below for `argb`. |
| `width()` and `height()` everywhere | `getWidth()` and `getHeight()` |

`PixelColors` gives exactly the same results as before, so all overlays look the same. Never replace `PixelColors` with the similar methods of `ARGB`, they round differently.
The same goes for `PixelColors.mix` and `DrawableColor.blend`, which gives other results if the colors have a different alpha.

Delete `PixelAtlasTest`, `PixelCanvasTest`, `PixelSpriteTest` and `RecordingPixelTexture`. `PixelMathTest` only keeps the parts about `hash` and `PixelRandom`.

### Different behavior

**Can break things:**

- **Limits of channels:** `PixelMath#argb` moves channels into the range from 0 to 255, `ARGB.color` cuts off their upper bits instead. `SunbeamsPalette#tint` needs the limit, so use
  `DrawableColor.of(r, g, b, 0).argb()` there.

**Smaller differences:**

- A canvas without any visible content doesn't get drawn, and it only creates its texture when it has content for the first time.
- Changes of a canvas only upload the rectangle that changed, not the complete rows.

### Stays in FancyMenu

- `PixelDecorationOverlay`, `PixelGraphics`, `PixelPointer`, `PixelSurfaces` and `CollisionAreaBounds`. `PixelGraphics` is only a small wrapper then, which overlays need for the size of the screen and
  the number of their quads. `PixelLine.split` gives the parts of a line, so it can count them.
- `PixelRandom`, completely. Never replace it with `RandomUtils`, because overlays are built from its exact numbers, most methods of `RandomUtils` give other ones, and the overlay preview sets its seed.
- `PixelMath#hash`. `PixelMath#bayer4` is unused.

## `rendering.scissor`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `ScissorShape`, `ScissorShapes`, `ScissorShapeClipper` | Same names. The hooks work on their own. |

Delete `ScissorShapeTest` and `ScissorShapeClipperTest`.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- Labels that are too long for their button scroll in a scissor of their own, which is wrong in rotated elements.
- Scissors in rotated elements can cut off up to one unit at the right and bottom edge.

## `rendering.scroll`

### Replacements

`ScrollArea`, `ScrollBar` and `ScrollAreaEntry` are small versions of FancyMenu's classes for texts and simple lists. They are no replacement for the ones of the UI windows, only
`ScrollableMarkdownRenderer` uses them.

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `ScrollArea` of a `ScrollableMarkdownRenderer`, `verticalScrollBar`, `horizontalScrollBar` | `ScrollArea`, `getVerticalBar`, `getHorizontalBar` |
| `setRenderOnlyEntriesInArea(false)` (`CreditsScreen`) | Not needed |
| `ScrollArea#getBorderThickness` (`WelcomeWindowBody`) | `getHeight() - getInnerHeight()` is the border on both sides |

### Different behavior

**Can break things:**

- **Scroll position:** `ScrollBar#setOffset` and `getOffset` use pixels, not a value from 0 to 1. `setScroll(0.0F)` becomes `setOffset(0.0F)`.

**Smaller differences:**

- One notch of the mouse wheel scrolls 50 pixels instead of a tenth of the whole distance, and slower movements of trackpads scroll less than that. Wheels can also scroll sideways.
- The grabbers have a fixed gray. `ScrollBar#setGrabberRenderer` can draw them in the colors of the UI theme.

### Stays in FancyMenu

- `util/rendering/ui/scroll/v2/*` with all of its entries, `ElementScrollBars`, `ContentScroller` and the grabber textures.

## `rendering.shape`

`GuiShapes` has static methods for the common cases and `render(graphics, x, y, width, height, style)` for everything else. A `ShapeStyle` contains the fill, the outline, the shadow, the
texture and the form.

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `SmoothRectangleRenderer#renderSmoothRect...` (with and without `Scaled`) | `GuiShapes.rect`, with a radius or `CornerRadii` |
| `SmoothRectangleRenderer#renderSmoothBorder...` (with and without `Scaled`) | `GuiShapes.rectOutline` |
| `SmoothRectangleRenderer#renderSmoothRectRoundAllCornersClippedScaled` | `GuiShapes.renderClipped` with `ShapeStyle.filled(color).withCorners(...)` |
| `RoundTopCorners`, `RoundBottomCorners`, `RoundAllCorners` in the method names | `CornerRadii.top`, `CornerRadii.bottom`, `new CornerRadii(topLeft, topRight, bottomRight, bottomLeft)` |
| `SmoothCircleRenderer#renderSmoothCircle(Scaled)` with roundness 2 | `GuiShapes.ellipse` |
| `SmoothCircleRenderer#renderSmoothCircleBorder(Scaled)` with roundness 2 | `GuiShapes.ellipseOutline` |
| Both with another roundness (`CircleShapeElement`) | `GuiShapes.render` with `ShapeStyle.filled(color).withEllipse(roundness)` or `outlined(thickness, color).withEllipse(roundness)`. The numbers mean the same. |
| `SmoothCircleRenderer#renderSmoothCircleBorderArc(Scaled)` | `GuiShapes.render` with `ShapeStyle.outlined(thickness, color).withArc(start, length)`, but see below |
| `SmoothImageRectangleRenderer#renderSmoothImageRect...` | `GuiShapes.texture` |
| `SmoothImageCircleRenderer#renderSmoothImageCircle...` | `GuiShapes.render` with `ShapeStyle.textured(texture).withEllipse(roundness)` |
| The overloads with `uOffset`, `vOffset`, `uWidth`, `vHeight` | `ShapeStyle#withTexture(texture, minU, minV, maxU, maxV)`, from 0 to 1 instead of pixels |
| `SmoothLineRenderer#renderSmoothHorizontalLine(Scaled)`, `#renderSmoothVerticalLine(Scaled)` | `GuiShapes.rect` with radius 0. `GuiShapes.line` puts half of the thickness on each side of its points, so it would move the line. |

Delete the shaders `fancymenu_gui_smooth_*`, and together with FancyMenu's blur also `fancymenu_rounded_box.glsl`. `SmoothRoundedBoxShaderTest` only tests a Java copy of the old
shader math, so delete it too. `EarlyShaderSourceTest` and `GlslShaderSourceCompilationTest` use the deleted shaders by name.

### Different behavior

**Can break things:**

- **Methods without `Scaled`:** They ignore the translation and the scale of the pose (but not its rotation). `GuiShapes` always uses the whole pose. `ContextMenu` and `UITooltip` multiply
  all coordinates, sizes and radii with their render scale while the pose is scaled as well, so remove these multiplications there. Otherwise, everything gets scaled twice.
- **Arcs:** `withArc` takes the start and the length in degrees, clockwise. FancyMenu's angles are radians and go counterclockwise, even though its Javadoc says something else, and the second
  one is the end. For the rotation controls in `AbstractEditorElement#renderRotationControls`, the replacement is `withArc(this.element.getRotationDegrees() - 90.0F - 15.0F, 30.0F)`.
- **Arcs with `roundInside = false`:** Make the area bigger by the thickness on every side. `outlined` is always inside of the area.
- **Shader color:** Shapes get tinted by `GuiShaderColor` now. FancyMenu's renderers ignore the shader color and reset it to white after every shape, so code that relies on that has to
  reset it itself.

**Smaller differences:**

- An outline with a thickness of 0 is invisible. In FancyMenu, it fills the whole shape.
- The clip area of `renderClipped` follows the rotation of the pose.
- The `partial` parameter is gone.
- `UIBase#renderRoundedBorder` calls its radii "inner", but they are the outer ones, like in `GuiShapes.rectOutline`.
- Edges look slightly different, because the coverage of the pixels gets calculated exactly. Very thin lines and outlines on fractions of pixels get lighter, and they have the same
  strength everywhere now.
- `ExtendedButton`, `AbstractExtendedSlider`, `ExtendedEditBox`, `ContextMenu` and `UITooltip` draw a fill and a border around it. With `ShapeStyle#withOutline`, this is one shape, and
  the background can't shine through between both at round corners. The style takes the outer size and the outer radius (inner radius + thickness).

### FancyMenu bugs

**Fixed by switching to the new classes:**

- Depending on the position on the screen, arcs have a grey line on their right side (at 0 degrees), because the shader uses the derivative of the angle, which jumps there. Affects the
  rotation controls in the layout editor if they point to the right.
- Arcs that go all the way around are invisible, because their start and end become the same angle.
- Rectangles, borders and circles that are thinner than a pixel are much stronger than they should be. A line with a tenth of a pixel can have more than half of its color.
- The bounds of every shape are two pixels bigger than the shape on each side, so shapes right next to each other never get drawn in one draw call.

## `rendering.transform`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `GuiPoseTransformUtil#resolve`, `PoseTransform`, `TransformedArea` | `GuiTransform.of`, `GuiTransform`, `GuiArea` |
| `PoseTransform#rotation`, `RenderRotationUtil.Rotation2D` | `GuiTransform.shapeRotation`, `Rotation2D` |
| `RenderScaleUtil#getCurrentRenderScale`, `RenderTranslationUtil#getCurrentRenderTranslationX` and `Y` | Only `MarkdownScaling` uses them, which goes away with the new `MarkdownRenderer` |
| `RenderScaleUtil#snapGuiCoordinateToPixel` | `GuiTransform.floorToPixel` |
| `RenderRotationUtil#rotateAndTilt` | `PoseUtils.rotateAndTilt` |
| `RotatedRectangleHitbox`, `#untransformX`, `#untransformY` | `RotatedHitbox`, `toLocalX`, `toLocalY` |

Delete `TrackingGuiPoseStack` without a replacement, and `GuiPoseTransformUtilTest`, `RenderRotationUtilTest`, `RenderScaleUtilTest`, `RotatedRectangleHitboxTest` and `TrackingGuiPoseStackTest`.

### Different behavior

**Can break things:**

- **No global state:** The current scale, rotation and translation come from the pose of the graphics and not from static fields. So code needs the `GuiGraphicsExtractor`, and changes of a 3D `PoseStack`
  don't count anymore.

**Smaller differences:**

- If the axes have different scales, the scale is the bigger one. `RenderScaleUtil` used the average.
- The translation also contains the movement that comes from rotating around a center.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- `MixinPoseStack` creates several objects for every push of every `PoseStack`, also for all entities and blocks in the world, although only the Markdown renderer reads the result.

## `rendering.widget`

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `util/rendering/ui/widget/UniqueWidget#setWidgetIdentifierFancyMenu`, `#getWidgetIdentifierFancyMenu` | `UniqueWidget.setWidgetIdentifier_Persephone`, `getWidgetIdentifier_Persephone` |
| `util/rendering/ui/widget/NavigatableWidget`, `#isNavigatable`, `#setNavigatable` | `NavigableWidget`, `isNavigable`, `setNavigable` |
| `util/rendering/ui/widget/RendererWidget` | Same name and methods |

Remove these mixin hooks, Persephone has them now:

- `MixinAbstractContainerEventHandler`
- In `MixinAbstractWidget`: `UniqueWidget` with its field and both methods
- In `MixinScreen`: `atReturnChildrenFancyMenu`, `nextFocusPath_called_FancyMenu` and the six injections that set it

### Different behavior

**Can break things:**

- **Layout files:** Only the class and its methods have a new name. The key `navigatable` in layouts has to stay.
- **`FancyMenuWidget`:** Persephone's `RendererWidget` doesn't implement this marker. `FancyMenuInputRouter#routeContainerMouseClicked` skips widgets without it, so it has to accept `RendererWidget` too.

### Stays in FancyMenu

- The identifiers of the widgets in vanilla screens, for example in `MixinPauseScreen` and `MixinCreateWorldScreen`. Layouts depend on them.

## `system`

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `util/OSUtils` | `system.OperatingSystem` |
| `util/PerformanceUtils#getJvmCpuUsage`, `#getOsCpuUsage` | `Cpu.getJvmUsage`, `Cpu.getSystemUsage` |
| `util/SystemSpecsUtils#getCpuInfo`, `DebugEntrySystemSpecs#getCpuInfo` in `CpuInfoPlaceholder` | `Cpu.getDetails` or `Cpu.loadDetails`, then `description()`, which gives the same text |
| `SystemSpecsUtils#getGpuRenderer`, `#getGpuDriverInfo`, `GpuInfoPlaceholder`, `OpenGLVersionPlaceholder` | `Gpu.getName`, `Gpu.getDriver` |
| Checks of `DeviceInfo#backendName` | `GraphicsBackend.current` |
| `UsedRamPlaceholder`, `MaxRamPlaceholder`, `PercentRamPlaceholder`, the memory lines of `DebugOverlayBuilder`, `SystemAiExporter` | `Memory.getJvmUsed`, `getJvmMax`, `getJvmUsage` |
| `JavaVersionPlaceholder`, `JvmNamePlaceholder`, `OSNamePlaceholder` | `JavaRuntime.getVersion`, `JavaRuntime.getVirtualMachineName`, `OperatingSystem.getSystemName` |

### Different behavior

**Can break things:**

- **Values that load in the background:** `Cpu.getDetails` returns NULL for up to a few seconds after the first call, and the CPU usages are 0 until the first measurement is done. That's fine for
  placeholders and the debug overlay. `SystemAiExporter` only asks once, so it needs `Cpu.loadDetails().join()`.
- **Linux:** `OperatingSystem.isLinux` is FALSE for systems like FreeBSD. FancyMenu counts everything except for Windows and macOS as Linux.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- The CPU usages jump between 0% and 100%, because the placeholders and the debug overlay ask Java for them in every frame, and Java measures since the last question. `Cpu` leaves half a second in between.
  As long as anything in FancyMenu still uses `PerformanceUtils`, it also disturbs the values of `Cpu`.
- `CpuInfoPlaceholder` and the debug overlay block the main thread when they ask for the name of the CPU for the first time.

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
| `UIBase#getWidestUITextWidthNormal` | `LineWrapper.getMaxWidth(lines, UIBase.getUIFont(), UIBase.getUITextSizeNormal())`, rounded up |
| `util/rendering/text/ComponentParser` | `ComponentConverter.fromJsonOrText`, `toJson` |
| `util/file/FilenameComparator` | `NaturalOrder.CASE_SENSITIVE` |
| `plainSubstrByWidth` between two `reverse()` calls (12x in `CustomizationOverlayUI`, `Property`, `ContextMenuUtils`, `ContextMenuBuilder`) | `TextShortener.shortenToWidth(text, 150, font, Position.START)` |
| `ProfileUiRendering#trimToWidth`, `VariableRowEntry#cutToWidth` | `TextShortener.shortenToWidth(text, maxWidth, UIBase.getUIFont(), textSize)`. Returns empty text instead of NULL if nothing fits. |
| `ActionScriptDescriptions#shorten`, `AbstractListAction#quoteForSummary`, `ProfileMetadata#sanitizeSingleLine`, the previews of `SetListAction` and `ConvertToTextWindowBody` | `TextLines` or `TextCleaner`, then `TextShortener.shorten` or `truncate` |
| All `*FitsSearchValue`, `*MatchesSearch` and `ContextMenu#matchesSearchFilter` | `SearchQuery`, created once per search instead of once per entry |
| `ProfileStorage#toSlug` | `TextCleaner.toSlug` |
| `ProfileActions#compareVersions(a, b) > 0` | `VersionUtils.isNewer(a, b)` |
| Private "trim, then null if empty" methods (for example `GameLauncherDetector#trimToNull`) | `StringUtils.stripToNull` |
| `split("\\[name:", 2)[1].split("]", 2)[0]` (`ActionInstance`, `ExecutableBlockDeserializer`, and the converter for old requirements) | `StringUtils.between`, which returns NULL if a marker is missing |
| Splits with a limit (`AbstractListAction#splitValue`, `RinkuVideoManager`) | `TextSplitter.split(text, separator, maxParts)` |
| `TextEditorWindowBody#splitIntoLines`, `AiExportWriter#normalizeLineBreaks` | `TextLines` |
| `SeamlessWorldLoadingHandler#hashIdentifier` | `file.HashAlgorithm.SHA_1.hashText`, gives the same hashes |
| `util/rendering/text/color/TextColorFormatterRegistry#register`, `TextColorFormatter`, `DynamicTextColorFormatter`, `TextColorFormatters` | `CustomFormattingCodes.registerColor(id, 'z', () -> color)` |
| `TextColorFormatterRegistry#getByCode` (`MinecraftFormattingState`, `SmoothStyledText`) | `CustomFormattingCodes.get` or `apply` |
| `util/rendering/text/IndentedLineWrapper` | `IndentedLineWrapper.wrap(line, maxWidth, UIBase.getUIFont(), UIBase.getUITextSizeNormal())` |
| `LocalizationUtils#splitLocalizedLines` | `Translations.getLines` |
| `LocalizationUtils#splitLocalizedStringLines` | `TextLines.splitLines(I18n.get(key, arguments))` |
| `LocalizationUtils#formatWholeNumber` | `Translations.formatNumber` |
| `LocalizationUtils#isLocalizationKey`, `getLocalizationKeys` | `Translations.exists`, `getKeys` |
| `LocalizationUtils#getComponentLocalizationKey` (`WidgetMeta`) | `component.getContents() instanceof TranslatableContents contents ? contents.getKey() : null` |
| `SerializationHelper#deserializeBoolean` | `StringUtils.parseBoolean(text, fallback)` |
| `SerializationHelper#deserializeNumber` | `math.MathUtils.parseInt`, `parseLong`, `parseFloat`, `parseDouble` |

Delete `TextCaseUtilsTest`, `CharacterFilterTest` and `TextFormattingUtilsFormattingCodesTest` together with their classes. Tests of the callers stay.

Remove the mixin `MixinStringDecomposer` together with `TextColorFormatterRegistry`, and the accessor `IMixinClientLanguage`. Persephone has its own ones. Delete `TextColorFormatterRegistryTest`,
`IndentedLineWrapperTest`, `SmoothLineWrapTest` and `LocalizationUtilsWholeNumberFormattingTest` together with their classes.

### Different behavior

**Can break things:**

- **Placeholders:** `ComponentParser#fromJsonOrPlainText` also replaces placeholders, `ComponentConverter.fromJsonOrText` doesn't. Call
  `PlaceholderParser.replacePlaceholders` first in `AbstractElement#buildComponent`, `ShowToastAction` and `DisplayInChatClientSideAction`.
- **Trailing separators:** `String#split` and Konkrete's `splitLines` drop empty parts at the end, `TextSplitter.split` and `TextLines.splitLines` keep them.
  `StringUtils.removeRepeatedSuffix(text, separator)` before splitting gives the old result. Affected:
  - `TextElement`, `TooltipElement`, `CheckboxElement` (tooltip), `ItemElement` (lore): a `%n%` at the end would add blank lines.
  - `SliderEditorElement` (list values): use `split(text, "\n", false, true)`.
  - `StringLightsDecorationOverlay#parseLightSizes` and `#parseLightColors`: empty entries in the middle have a meaning and must stay.
  - `LocalizationUtils#splitLocalizedStringLines`, also with `Translations.getLines`: only `fancymenu.game_intro.desc` in `zh_cn.json` ends with a line break. Remove it there.
- **Empty input:** `VariableLists#split` returns no entries for empty text and splits at line breaks if the separator is empty. `TextSplitter.split` returns one
  empty part and doesn't split. Affects `SetListAction`, `ListEntriesDraft#fromText` and `VariableTextUtils#splitToEntries`.
- **Profile IDs:** `TextCleaner.toSlug` has no length limit and doesn't accept NULL. Cut the slug to `MAX_ID_LENGTH - 8` with `TextShortener.truncate` and remove
  a `_` at the end, otherwise `ProfileStorage#getStoredProfileDirectory` throws for long titles.
- **Typed `\n`:** Keep `replace("\\n", "\n")` for text that users type (`WriteFileAction`, `SetListAction`, `ShowToastAction`, `CellScreen`,
  `EditProfileWindowBody`). `TextEscaper.unescape` also converts `\t`, so it would break paths like `C:\temp`.
- **No limit:** `ActionScriptDescriptions.NO_TEXT_LIMIT` is `-1`, but `TextShortener.shorten(text, -1)` returns empty text.
- **Command quotes:** `FmDataCommand#normalizeGreedyString` accepts unescaped quotes inside of quotes, like `"{"hp":20}"`. `TextEscaper.unquote` leaves such text unchanged.
- **Empty filters:** Konkrete's and FancyMenu's `new CharacterFilter()` allows everything. The replacement is `CharacterFilter.forbidding("")`, `allowing("")` allows nothing.
- **Checking text:** Konkrete's `CharacterFilter#isAllowed(String)` and FancyMenu's `isAllowedChar(String)` only check the first character, `CharacterFilter.isAllowed(String)` checks
  all of them. So actions of add-ons also get rejected if their identifiers have other characters after the first one.
- **Formatting codes in translations:** `splitLocalizedLines` ends all formatting at the end of a line. With `Translations.getLines`, it continues until the next code, like in the rest of Minecraft.
  23 translations rely on the old way, like `§x§lIMPORTANT:\nSelected elements are ...` in `fancymenu.editor.object.moveup.desc`, and their following lines would be red and bold. Add a `§r` before the
  line break in all languages. To find them, search for line breaks with an active code in front of them and no code right after them.
- **Codes of other mods:** The first mod that registers a character keeps it, `registerColor` returns FALSE for all others. `TextColorFormatterRegistry` accepts the same character multiple times.
- **Checking codes:** `FormattingCodes.isCodeAt`, `containsCodes` and `removeCodes` also know registered codes like `§z`. The `&` methods and `toAmpersands` don't.
- **Numbers with spaces:** `deserializeNumber` removes all spaces first, so it also accepts ` 5` and `1 000`. `MathUtils.parseInt` and `parseLong` return the fallback.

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
- `Translations.getLines` returns a `List` instead of an array, keeps blank lines at the end, and shows broken translations the way they are instead of with `Format error: ` in front of them.
- The new line wrapper breaks a word that is too long directly after the spaces at the start of a line. The old one adds a blank line first.
- `IndentedLineWrapper` supports text with multiple lines. Every line has its own indentation there, in FancyMenu all of them get the one of the first line.
- Custom codes ignore case, so `§Z` is the same as `§z`.
- `LocalizationUtils#getLocalizationKeys` returns a new list that can be changed, `Translations.getKeys` a read-only set.

### Stays in FancyMenu

- The private copies in the AFMA standalone tools (`Afma*StandaloneTool`). They run from the command line, without Persephone.
- `VariableLists` (JSON form) and the previews of `VariableTextUtils`.
- `FmDataCommand#splitCommands`, which has its own escape rules.
- `ClassExtender`, and the methods for resources and sound channels in `SerializationHelper`. Properties can use `properties.types.CycleProperty.ofNames` for sound channels.

### FancyMenu bugs

**Fixed by switching to the new classes.** The different results are intended:

- `convertComponentToString` returns text like `§lgoldliteral{Boss}§r`. Visible in the boss name and title placeholders without `as_json`.
- `ComponentParser` turns the text `[Server]` into `Server` and `[A, B]` into `AB`.
- `TextCaseUtils`: `2nd` becomes `2Nd`, `don’t` becomes `Don’T`, `version 1.5 is` becomes `Version 1.5 Is`.
- `FilenameComparator` sorts `frame.png` after `frame1.png`.
- `AbstractListAction#quoteForSummary`, `SetListAction` (preview) and `ConvertToTextWindowBody` can cut emojis in half.
- Searches convert text with the system language, so on Turkish systems they miss entries with an `I`.
- `MixinStringDecomposer` keeps the current code in static fields. If multiple threads work with text at the same time, it gets wrong colors and formatting, also from the normal codes of Minecraft.
- The codes `§x`, `§y` and `§z` also remove fonts, click events and tooltips from the text after them.
- Minecraft remembers the colors of visible text, so after changing the UI theme, `§x`, `§y` and `§z` keep the old colors in text that already exists. Colors from `registerColor` with a supplier change
  right away.
- `IndentedLineWrapper` ignores the indentation and bullets of lines that start with a formatting code.

## `threading`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/threading/FancyMenuThreads#startDaemonThread` for loading and waiting | `BackgroundTask.start` |
| `CompletableFuture#runAsync` in `DownloadFileAction`, `SendHttpRequestAction` and `ExtractZipFileAction` | `BackgroundTask.start` |
| `util/threading/AsyncRefreshingValueCache`, `AsyncLoadCoordinator` | `RefreshingCache` |
| `util/threading/MainThreadTaskExecutor` for continuing after background work | `ClientExecutor.INSTANCE`, but only where the exact tick doesn't matter. Everything else uses `ClientExecutor.TICK_START` or `TICK_END`. |
| `util/threading/FancyMenuThreads#startDaemonThread(task, "Role")` for heavy or endless work | `DaemonThreads.start("FancyMenu-Role", task)`. The name comes first, and nothing gets added in front of it anymore. |
| `util/threading/MainThreadTaskExecutor` with `PRE_CLIENT_TICK`, `POST_CLIENT_TICK` | `ClientExecutor.TICK_START`, `ClientExecutor.TICK_END` |
| `util/TaskExecutor#schedule`, `#scheduleCancellable` in the main thread (`ScreenAudioPlaybackController`), `ExecuteLaterExecutableBlock` | `new TaskTimer(ClientExecutor.TICK_END).runLater`, which returns a `ScheduledTask` for cancelling |
| `util/TaskExecutor#schedule`, `#scheduleAtFixedRate` in the background | `TaskTimer.BACKGROUND.runLater`, `runRepeatedly` |
| `util/TaskExecutor#execute` in `AbstractFileBrowserWindowBody` | `BackgroundTask.start` |
| `util/threading/FancyMenuExecutors#newSingleThreadScheduledExecutor`, `#newScheduledThreadPool` | `DaemonThreads.newPool(name, threads)`, best together with `new TaskTimer(pool)` |
| `util/threading/FancyMenuExecutors#shutdownAll`, `MainThreadTaskExecutor#shutdown` | Not needed, both happen by themselves |
| `ScheduledFuture` fields of `NativeVideoElement`, `RinkuVideoElement` and `RinkuVideoPlayer`, the schedulers inside of `VideoBackgroundTaskController` and `PanoramaRotationTicker` | `ScheduledTask` of a `TaskTimer` with a pool of one thread |
| `RinkuVideoPlayer#executeWithCondition` | `runRepeatedly` with a task that takes the `ScheduledTask` and cancels itself |
| The executor of `SchedulerHandler` | `new TaskTimer(ClientExecutor.TICK_START).runWithPauses` |
| The waiting thread of `ToastHandler#showToast` | `TaskTimer.CLIENT.runLater` |
| `util/ThreadUtils` | Has no callers |

Delete `AsyncLoadCoordinatorTest`.

Remove the two loops over `MainThreadTaskExecutor#getAndClearQueue` from `head_tick_FancyMenu` and `afterGameTickFancyMenu` in `MixinMinecraft`, and the cleanups of `FancyMenuExecutors` and `MainThreadTaskExecutor` from `ClientShutdownHandler`.

Delete `FancyMenuExecutorsTest`, `FancyMenuThreadsTest`, `MainThreadTaskExecutorTest`, `TaskExecutorScheduleTest` and `TaskExecutorCancellableTaskTest`. Tests that take tasks out of
the queue with `getAndClearQueue` (like `ActionBridgeTest`, `DownloadFileActionTest`, `ForEachExecutableBlockTest` and `ProfileStatsWalksTest`) have to call `ClientExecutor.TICK_START.runTasks()` or
`TICK_END.runTasks()` instead, which runs the tasks right away. `ClientShutdownOrderTest` checks for the old shutdown calls. `BackgroundThreadDaemonTest` is still useful, but uses `FancyMenuThreads`
to find the classes of the mod.

### Different behavior

**Can break things:**

- **Waiting for ticks:** `ClientExecutor.INSTANCE` runs once per frame instead of once per tick, and tasks that queue themselves again run again in the same frame. Code that counts ticks that way needs
  `ClientExecutor.TICK_START` or `TICK_END`, which work like the old queues: `Mp4Video` (`runDeferredHardStop`, `runDeferredPlayerRelease` and similar), and the nested calls in
  `ManageListenersWindowBody`, `ManageSchedulersWindowBody`, `ManageRequirementsWindowBody`, `BuildRequirementWindowBody` and `ActionScriptEditorWindowBody`.
- **Hidden failures:** `startDaemonThread` logs every exception that nobody catches. `BackgroundTask` only keeps it in the future, so add `whenComplete` or
  catch it in the task.
- **Heavy work:** `BackgroundTask` uses virtual threads, which share a few real ones between all mods. Work that calculates for a long time or waits in
  native code blocks them, so `WatermediaReflectionBridge` and everything that still decodes something in FancyMenu, like FMA and AFMA textures,
  should use `DaemonThreads`.
- **Order at shutdown:** `ClientHooks.onShutdown` runs the newest action first, and every pool registers itself there when it gets created. `ClientShutdownHandler` stops all pools in the middle of its
  own steps instead. If it stays in its own hook of `Minecraft#close`, nothing defines which of the two runs first. Call `ClientHooks.onShutdown(ClientShutdownHandler::shutdown)` early at launch
  instead, so all pools that get created later are already stopped when it frees the resources they use.
- **Tasks that depend on one thread:** `TaskTimer.BACKGROUND` runs every task in its own virtual thread, so different tasks run at the same time. The tasks of the video elements and the Rinku
  classes share one thread today and call native code, so they need a `TaskTimer` with a pool.

**Smaller differences:**

- `RefreshingCache` keeps 256 values by default, the old cache has no limit.
- `TaskTimer.CLIENT` uses `ClientExecutor.INSTANCE`, so it runs at the start of a frame instead of after a tick.
- Repeated tasks skip the turns they missed. `SchedulerHandler` queues one run for every turn today, so all of them run at once after the game was frozen, for example while loading a world.
- After the client started to close, `TaskTimer` returns tasks that are already cancelled, while `TaskExecutor` throws a `RejectedExecutionException`. `PanoramaRotationTicker#scheduleLocked` doesn't
  have to catch it anymore.
- `ClientExecutor.TICK_START` and `TICK_END` don't run in a fixed order with the other tick code of FancyMenu, as long as that has its own hook in `Minecraft#tick`. With `ClientHooks`, the order is
  `ClientExecutor.TICK_START`, `ClientHooks.TICK_START`, the tick, `ClientHooks.TICK_END`, `ClientExecutor.TICK_END`, which is the same as with `ClientTickEvent`.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- Repeated tasks stop forever after their first exception, and nothing gets logged. This affects `garbageChecker` and `asyncTicker` of `NativeVideoElement` and `RinkuVideoElement`, and the playback
  listener of `RinkuVideoPlayer`. Only `TaskTimer` runs them again, the scheduling methods of a pool from `DaemonThreads.newPool` just log the exception.

## `util`

### Replacements

| FancyMenu | Persephone |
| --- | --- |
| `util/CloseableUtils`, `CommandUtils`, `ConsumingSupplier`, `ListUtils`, `ObjectHolder`, `ObjectUtils`, `Pair`, `Trio`, `TripleConsumer` | Same names, methods and results. Only the import changes. |

Delete `ListUtilsTest` together with its class.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- `ListUtils#changeIndexOf` and `#offsetIndexOf` throw an `IndexOutOfBoundsException` if the new index is behind the end of the list, and the object is already removed from the list then.

## `web`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/WebUtils#isValidUrl` and Konkrete `WebUtils#isValidUrl` | `WebUtils.isReachable`. Not needed right before loading something, because that already fails by itself. |
| Konkrete `WebUtils#getPlainTextContentOfPage` | `WebUtils.readLinesOrDefault(url, List.of())` |
| `util/WebUtils#openResourceStreamOrThrow` | `WebUtils.openStream(url, limits)`. `BUFFERED_ANIMATED_TEXTURE` is `WebLimits.GENERAL`, `STREAMED_ANIMATED_ARCHIVE` is `VIDEO`, all others have the same name. The sizes and overall times are the same, but `VIDEO` has no limits for them. So code that saves such a stream, like the FMA and AFMA decoders, has to check `FileUtils.getUsableSpace` while it writes, and stop when less than 2 GB are free. |
| `util/WebUtils#openResourceStream` (`FileCodec`) | The same, but it throws exceptions instead of logging them and returning NULL |
| `util/WebUtils#getMimeType` | `RemoteFileInfo.fetch(url).contentType().is(mimeType)`. Also throws, for example if the file doesn't exist. |
| `util/WebUtils#isInternetAvailable` | `InternetStatus.isAvailable` |
| `util/WebUtils#openWebLink`, `parseOpenableLink` | `LinkOpener.open`, `parse` |
| `util/WebUtils#shutdown` | Nothing. Persephone stops all requests on its own when the game exits, and waiting requests never keep the game open. |
| `util/BoundedWebResourceClient`, `InternetAvailabilityMonitor`, `InternetAvailabilityProbe`, `HttpInternetAvailabilityProbe`, `DeadlineScheduler`, `FixedDelayScheduler` | Not needed anymore |
| `DownloadFileAction#downloadFile` | `WebDownload.of(url).intoDirectory(directory)` |
| `FFMPEGDownloader#resolveRemote`, `downloadText`, `parseSha256`, `downloadFile` | `RemoteFileInfo.fetch` for the final URL and the size, then `WebDownload.of(finalUrl).to(file).checksumFrom(finalUrl + ".sha256")` |
| `SendHttpRequestAction#sendHttpRequest` | `WebRequest.of(WebMethod.valueOf(method), url)` |
| `util/minecraftuser/v2/MinecraftUsers`, `UserProfile` | `mojang.MojangProfiles`, `PlayerProfile`, `PlayerTextures` |
| `customization/remote/NettyRemoteWebSocketTransport`, `RemoteWebSocketTransport`, `RemoteShutdownSupport`, `InboundMessageBuffer`, `PendingPayloadBuffer`, and the heartbeat and reconnects of `RemoteServerConnectionManager` | `WebSocketConnection` |
| `RemoteServerConnectionManager#normalizeRemoteServerUrl` | `WebUrls.parseWebSocketUrl` |
| `ProfileMetadata#parseWebUri` | `WebUrls.parseUserInput`. Keep the checks for `MAX_URL_LENGTH` and for a dot in the domain. |
| `ProfileLinkType#detectFromUrl`, `FileTypes#isYouTubeVideoUrl` | `WebUrls.isHost`, `getQueryParameter`. The check for YouTube videos goes into `FileType.Builder.urls`, see `file.type`. |

Delete the tests of the deleted classes and `WebUtilsTest`. `SendHttpRequestActionTest` changes a private field of `util/WebUtils`, so it needs changes.

### Different behavior

**Can break things:**

- **Domains with an underscore**, like `my_server.example.com`, can't get loaded anymore, because Java's HTTP client doesn't support them. Opening them as
  link still works.
- **Internet status:** FancyMenu starts checking at launch. `InternetStatus` only starts when someone asks, returns FALSE until the first check is done,
  and stops after two minutes without questions. Then it starts from the beginning. The condition `is_internet_connection_available` wouldn't be met at first, so call
  `InternetStatus.addListener(Runnable::run, status -> {})` once on the client, which keeps it running.
- **Names of downloads:** If the server tells no name, `WebDownload.intoDirectory` uses the final URL after redirects instead of the original one, decodes
  it (`my file.zip` instead of `my%20file.zip`), and adds a missing extension. Layouts that expect the old name don't find the
  file anymore. The user decided to use the new names, so don't keep the old ones for existing layouts.
- **Forbidden downloads:** `WebDownload` allows every file name. Call `resolveSingleComponentChild(name).requireCreateAccess()` in `onStart`, otherwise the
  action can create programs. A `ProtectedPathException` stops the download there and comes out of `run()` unchanged. This also is the place for the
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
- Requests only stop when Java itself exits, which is after `ClientShutdownHandler#shutdown`. Until then, `WebUtils.isShutDown` is FALSE, so keep the checks with `ClientShutdownHandler#isShuttingDown`.
  If a cleanup step ever has to wait for a thread that loads something from the web, interrupt that thread first, or cancel the `FileTaskProgress` of its request.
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
- `SafetyBlockNotifier` and the revision checks before firing events.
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

## `window`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/window/WindowHandler#getGuiScale`, `#setGuiScale`, `RenderingUtils#resetGuiScale` | `GuiScale.get`, `set`, `reset` |
| `FancyWindow` | `GuiScale`. It is a custom scale while `GuiScale.isCustom()` is TRUE. |
| `WindowHandler#isFullscreen`, `#handleForceFullscreen` | `GameWindow.isFullscreen`, `setFullscreen` |
| `WindowHandler#getWindowHandle` | `Window#handle` of vanilla, which is public now |
| `CustomWindowTitleController`, `WindowHandler#getCustomWindowTitle`, `#updateWindowTitle`, `#onClientTickPost` | One call of `WindowTitle.set(supplier)` at startup, see below |
| `WindowHandler#updateCustomWindowIcon`, `#updateCustomWindowIconMacOS`, `#updateCustomWindowIconWindowsLinux`, `#setIcon`, `#loadMacIcon` | `WindowIcon.setFromFiles` with all configured files at once, also the `.icns` one |
| `WindowHandler#resetWindowIcon` | `WindowIcon.reset` |
| `ScreenUtils#getScreen`, `#getOverlay`, `#setScreenWithRollback` | `rendering.GuiUtils.getScreen`, `getOverlay`, `setScreenOrRestore` |
| `ScreenUtils#setScreen` | `Minecraft.getInstance().gui.setScreen(screen)` |
| `ScreenTitleUtils#getTitleOfScreen`, `#getTitleLocalizationKeyOfScreen`, `#setScreenTitle` | `rendering.GuiUtils.getScreenTitle`, `getScreenTitleKey`, `setScreenTitle` |

Delete `IMixinWindow`, `CustomWindowTitleControllerTest` and `ScreenUtilsTest` together with their classes.

Remove these mixin hooks, Persephone has them now:

- `MixinMinecraft#changeWindowTitleFancyMenu`
- `MixinWindow#void_before_setGuiScale_FancyMenu` and the `FancyWindow` part of that class

### Different behavior

**Can break things:**

- **GUI scale:** Replace all uses of the old scale in one go, also the ones in `MixinGuiRenderer`. Both mods store the precise scale on their own, and everything that renders through Persephone only
  knows the one of `GuiScale`. With a mix of both, fractional scales would be wrong in some places.
- **Title supplier:** It has to return NULL if the option is empty, or if the title contains placeholders and `ScreenCustomization#isInitialized` is still FALSE. Otherwise, the window shows raw
  placeholders while the game starts. It gets asked in every tick, so only replace placeholders if there are some.
- **Missing icon files:** `WindowIcon.setFromFiles` throws an exception if one of the files doesn't exist, and changes nothing then. Only give it the files that exist. On Windows and Linux, at least
  one of them has to be a PNG image.

**Smaller differences:**

- Icons can have any size, so the checks for exactly 16x16 and 32x32 pixels in `CustomizationOverlayUI#buildWindowIconMenu` aren't needed anymore. One big PNG image is enough for all systems.
- `WindowIcon` never sets the icon again on its own. FancyMenu does that in `ScreenCustomizationEvents#onTick` after the window left fullscreen, and in `MixinGui#after_setOverlay_FancyMenu` after the first
  loading screen. Keep both, because it wasn't checked in the game if they are still needed.
- `GameWindow.setFullscreen` also saves the option as soon as the window switched, `handleForceFullscreen` only changes it.

### Stays in FancyMenu

- `LoadingOverlayResizeTaskGate` with its four hooks in `MixinWindow` and `MixinMinecraft`. It holds back the tasks of the game and all mods while the game loads, which a library shouldn't do without
  being asked. It works together with `GameWindow.setFullscreen`, because that also ends in `Window#updateFullscreenIfChanged`.
- `ScreenUtils#blockSetScreenCalls` and `#areSetScreenCallsBlocked`, which only `Action` and `MixinGui` use.
- `ScreenUtils#getScreenWidth`, `#getScreenHeight`, `#getScreenCenterX` and `#getScreenCenterY`.
- Finding the icon files (`WindowHandler#resolveCustomWindowIcon`), because of `LocalSourcePathResolver`.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- Resetting the icon doesn't bring back the one from before. Vanilla uses five PNG images on all systems and other ones for snapshots, but `resetWindowIcon` only sets two of them, or the old
  `minecraft.icns` on macOS.
- A broken `.icns` file causes a `NullPointerException` in `loadMacIcon`.

## `window.cursor`

### Replacements

| FancyMenu / Konkrete | Persephone |
| --- | --- |
| `util/rendering/ui/cursor/CursorHandler#setClientTickCursor` | `MouseCursors.selectForFrame`. All callers run in every frame or only once, so none of them needs `selectForTick`. |
| `CursorHandler.CURSOR_NORMAL`, `CURSOR_WRITING`, `CURSOR_POINTING_HAND`, `CURSOR_RESIZE_ALL` | `StandardCursor.ARROW`, `TEXT`, `POINTING_HAND`, `MOVE` |
| `CursorHandler.CURSOR_RESIZE_HORIZONTAL`, `_VERTICAL`, `_NWSE`, `_NESW` | `StandardCursor.RESIZE_HORIZONTAL`, `RESIZE_VERTICAL`, `RESIZE_NWSE`, `RESIZE_NESW` |
| `CursorHandler.CustomCursor#create` | `ImageCursor.load(texture.open(), hotspotX, hotspotY)`. Still wait for the texture first. |
| `CursorHandler#registerCustomCursor`, `#unregisterCustomCursor`, `#getCustomCursor`, `CursorRegistry` | Not needed anymore, `CursorElement` can keep its `ImageCursor` in a field and close it |
| `CursorHandler#getActiveStandardCursorShape`, `SdlCursorTracker` | `MouseCursors.getActive`, then `StandardCursor.of` |
| `CursorHandler#init`, `#shutdown`, `CursorHandleLifecycle`, `CursorTickSelection` | Not needed anymore |

Delete the tests of the deleted classes, and the call of `CursorHandler#shutdown` in `ClientShutdownHandler`. Remove `MixinCursorType` completely.

### Different behavior

**Can break things:**

- **Same texture:** `ImageCursor` doesn't remember its texture and hotspot. `CursorElement#isSameConfiguration` needs both to notice reloaded textures, so keep them in fields of the element.
- **Failed cursors:** `ImageCursor.load` throws an `IOException` instead of returning NULL. Keep `CursorRebuildTracker`, otherwise the element tries it again in every frame.
- **Unknown cursors:** `MouseCursors.getActive` and `StandardCursor.of` can both return NULL. The condition `is_active_cursor_type` isn't met then, like now.

**Smaller differences:**

- Cursors change in the same frame instead of the next tick.
- Hotspots outside of the image get moved to its edge.

### FancyMenu bugs

**Fixed by switching to the new classes:**

- Vanilla doesn't know about the cursors of FancyMenu. When the last one goes away while the mouse is over a button, the arrow stays there instead of the hand, until the mouse leaves the button.
  The other way around, moving onto a button hides a custom cursor until the next tick.
- `CursorElement` shows no cursor at all if the hotspot is outside of the image.
