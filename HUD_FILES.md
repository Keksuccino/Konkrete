# HUD Files

For developers of mods that draw something into the HUD and **don't use Persephone**. With one small JSON file in your mod, players and other mods can move, scale, rotate, fade and hide everything that your mod draws,
if they have Persephone installed. You need no dependency, no code and no changes to your mod.

It also works without the file, because Persephone finds most things on its own. But then it has to guess what belongs together, and the IDs can change after an update of your mod. The file makes sure that everything stays
where players put it.

## Write one in five minutes

1. Put Persephone into the `mods` folder of your test game. In the debug options of Minecraft (F3 + F6), set `persephone:hud_parts` to "Always". Now there is a frame around everything in the HUD.
2. Play until everything that your mod can draw was visible once. Persephone writes a file for your mod while you do that: `persephone_data/hud_files/<mod ID>.json`. If there is none, it
   didn't notice that your mod draws something, so write the file yourself. It's only one line for every part.
3. Copy it to `src/main/resources/assets/<mod ID>/persephone/hud.json`, and give the parts good names. Never change these names again, because players save their changes for them.
4. Start the game again. If something is wrong with the file, the log tells you exactly what. Open the chat and point at a part to see everything that Persephone knows about it.

```json
{
  "parts": {
    "clock": "com.example.mymod.ClockHud#render",
    "coins": "mymod:coins_layer"
  }
}
```

This makes the parts `mymod:clock` and `mymod:coins`. On the right side is what draws the part, which is a method (in IntelliJ, right-click it and use *Copy Path/Reference > Copy Reference*) or the ID of a HUD layer that you
registered with Fabric API or NeoForge.

To test changes without building your mod again, put the file into `config/persephone/hud/<mod ID>.json`. That one wins over the file in your mod.

## Everything a part can have

| Key | What it's for | Example |
| --- | --- | --- |
| `drawn_by` | What draws the part: a method, the ID of a HUD layer, or a list of them | `"com.example.ClockHud#render"` |
| `name` | A translation key or a text | `"mymod.hud.clock"` |
| `parent` | For things that are drawn onto something else. Both get moved, scaled and hidden together | `"minecraft:hotbar"`, `"minimap"` |
| `replaces` | For your own version of something from Minecraft. Both count as the same part then | `"minecraft:effects"` |
| `one_per` | For one method that draws many parts, see below | `"this.getId()"` |
| `renamed_from` | Old names of the part, if you really have to rename it | `"old_clock"` |

If a part only needs `drawn_by`, the method is enough, like in the example above.

You can also translate the names without the file. The key is `hud_part.<mod ID>.<part>`, where slashes become dots, for example `"hud_part.mymod.clock": "Clock"`.

## Many parts from one method

Many mods have one class for every module, and one method that draws all of them. That's one entry with a `*`:

```json
{
  "parts": {
    "modules/*": { "drawn_by": "com.example.mymod.Module#render", "one_per": "this.getId()", "name": "this.getTitle()" }
  }
}
```

`one_per` has to return something different for every part, and the same after every start of the game. It starts with `this` or with a parameter (`arg1` is the first one), and can go on with fields and methods without
parameters.

## Which method is the right one

- **Everything that gets drawn while the method runs belongs to the part**, also if it happens in other methods or libraries.
- If the method of another part runs inside of it, the inner one wins. So a part can have smaller parts inside of it.
- Methods of interfaces and super classes count for all classes that have them.
- Without parameters, all methods with this name count. With parameters, like `ClockHud#render(GuiGraphicsExtractor)`, only this one does.
- Mixins work like all other classes. Use the name of the mixin class.
- In a list, only one of the methods has to exist, so one file can be for more than one mod loader.
- Lambdas don't work, because their names can change with every build. Neither do obfuscated classes, unless the file has the final names.

## Skip work while something is hidden

A hidden part just doesn't show up, so most mods don't have to know about it. If drawing it needs expensive work, or if your config should show that something is hidden, add a listener:

```json
{
  "listener": "com.example.mymod.HudSupport#onHudChange",
  "parts": {
    "radar": "com.example.mymod.Radar#render"
  }
}
```

```java
/** Gets called by Persephone if it's installed, see assets/mymod/persephone/hud.json. */
public static void onHudChange(String part, Map<String, Object> state) {
    if (part.equals("radar")) radarHidden = !(boolean)state.get("visible");
}
```

It has to be static and have exactly these parameters. It runs in the main thread when something changed, and never if nobody changes anything. `state` always has `visible` and `changed`. If the part was there once, it also has
`x`, `y`, `width`, `height`, `scale_x`, `scale_y` and `opacity`. All of them are `Float`, except for the first two, which are `Boolean`.

## Files for other mods

Mods that use Persephone can describe the HUD of mods that have no file, with `assets/<your mod ID>/persephone/hud/<other mod ID>.json`. A file in the other mod always wins over that. Persephone itself has files for a few
popular mods in the same way.

## Suggestions in your IDE

[`hud_file.schema.json`](hud_file.schema.json) is a JSON schema for these files. Add it to your IDE to get suggestions and warnings while you type. In IntelliJ, that's in *Settings > Languages & Frameworks > Schemas and DTDs >
JSON Schema Mappings*.
