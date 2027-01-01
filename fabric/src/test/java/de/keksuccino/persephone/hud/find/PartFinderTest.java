package de.keksuccino.persephone.hud.find;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PartFinderTest {

    /** Fancy Toasts wraps the whole HUD, so it's in front of nearly everything if it's installed. */
    private static final String HUD = "minecraft:Gui#extractRenderState > fancytoasts:GuiMixin#beforeHudRender > minecraft:Hud#extractRenderState > ";
    private static final String STARHUD = HUD + "starhud:EventInit#onHUDRender > starhud:HUDComponent#renderAll[HUDComponent] > starhud:AbstractHUD#render";
    private static final String FPS = STARHUD + "[FPSHUD] > starhud:FPSHUD#renderHUD[FPSHUD] > starhud:RenderUtils#drawSmallHUD";
    private static final String DIRECTION = STARHUD + "[DirectionHUD] > starhud:DirectionHUD#renderHUD[DirectionHUD] > starhud:RenderUtils#drawSmallHUD";
    private static final String GROUPED = "[GroupedHUD] > starhud:GroupedHUD#renderHUD[GroupedHUD]";
    private static final String BOOTS = " > starhud:AbstractArmorHUD#renderHUD[BootsHUD] > starhud:AbstractDurabilityHUD#renderDurabilityHUD[BootsHUD]";
    private static final String HELMET = " > starhud:AbstractArmorHUD#renderHUD[HelmetHUD] > starhud:AbstractDurabilityHUD#renderDurabilityHUD[HelmetHUD]";
    private static final String SIMPLE_HUD = HUD + "<simplehudenhanced:hud> > simplehudenhanced:SimpleHudEnhancedClient#onInitializeClient#lambda1 > simplehudenhanced:HUD#drawHud[HUD]";
    private static final String STATUS = SIMPLE_HUD + " > simplehudenhanced:HUD#drawStatusElements[HUD]";
    private static final String TIME = SIMPLE_HUD + " > simplehudenhanced:HUD#drawTime[HUD]";

    private static final Map<String, Set<String>> DEPENDENCIES = Map.of("minihud", Set.of("malilib"), "guiclock", Set.of("collective"));

    @TempDir
    Path directory;
    private String modVersion = "1.0";
    private PartFinder finder;

    @BeforeEach
    void start() throws IOException {
        this.finder = new PartFinder(this.directory.resolve("config/parts.json"), TracePaths::getHostId, (modId, other) -> DEPENDENCIES.getOrDefault(modId, Set.of()).contains(other), modId -> this.modVersion);
        this.finder.load();
    }

    private void restart() throws IOException {
        this.finder.save();
        this.start();
    }

    private String find(String path) {
        return this.finder.find(TracePaths.parse(path)).getId();
    }

    /** Draws every path into the area with the same index, and returns what {@link PartFinder#endFrame()} returns. */
    private boolean drawFrame(List<String> paths, float[]... areas) {
        for (int i = 0; i < paths.size(); i++) this.finder.find(TracePaths.parse(paths.get(i))).onDraw(areas[i][0], areas[i][1], areas[i][2], areas[i][3]);
        return this.finder.endFrame();
    }

    /** The layers already separate the modules, so the modules would only be a second part for the same thing. */
    @Test
    void modulesWithTheirOwnLayerAreNoExtraParts() {
        String layers = "minecraft:Hud#extractRenderState > <thirst:%s> > thirst:Overlay#render[%s] > thirst:OverlayHandler#draw%s";
        List<String> paths = List.of(layers.formatted("saturation_overlay", "SaturationOverlay", "Saturation"), layers.formatted("exhaustion_overlay", "ExhaustionOverlay", "Exhaustion"));
        for (int frame = 0; frame < 3; frame++) assertFalse(this.drawFrame(paths, new float[]{0, 0, 10, 10}, new float[]{20, 0, 30, 10}));
        assertEquals(List.of("thirst:saturation_overlay", "thirst:exhaustion_overlay"), paths.stream().map(this::find).toList());
        // In one layer, they are
        paths = List.of(layers.formatted("hud", "SaturationOverlay", "Saturation"), layers.formatted("hud", "ExhaustionOverlay", "Exhaustion"));
        assertTrue(this.drawFrame(paths, new float[]{0, 0, 10, 10}, new float[]{20, 0, 30, 10}));
        assertEquals(List.of("thirst:saturation", "thirst:exhaustion"), paths.stream().map(this::find).toList());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            minihud:hud | - | minecraft:Gui#extractRenderState > malilib:MixinGui#malilib_onGameOverlayPost > malilib:RenderEventHandler#runExtractGuiOverlayPost[RenderEventHandler] > minihud:RenderHandler#onExtractGuiOverlayPost[RenderHandler] > malilib:RenderUtils#renderText
            guiclock:hud | - | minecraft:Hud#extractRenderState > collective:HudMixin#extractRenderState > collective:CollectiveGuiCallback#<clinit>#lambda1#lambda1 > guiclock:ModCommon#load#lambda1 > guiclock:GUIEvent#renderOverlay > guiclock:GUIEvent#drawText
            appleskin:food | minecraft:food | minecraft:Hud#extractPlayerHealth > minecraft:Hud#extractFood > appleskin:HudMixin#renderFoodPre > appleskin:HUDOverlayHandler#onPreRenderFood[HUDOverlayHandler] > appleskin:HUDOverlayHandler#drawExhaustionOverlay[HUDOverlayHandler]
            inventoryhud:inventory | inventoryhud:hud | minecraft:Hud#extractRenderState > inventoryhud:MixinOverlay#extractRenderState#lambda1 > inventoryhud:InventoryOverlay#render[InventoryOverlay=inventory] > inventoryhud:InventoryGui#renderInventory[InventoryGui]
            jade:main | - | minecraft:SubtitleOverlay#extractRenderState > fabric-rendering-v1:SubtitleOverlayMixin#wrapExtractRenderState > <jade:main> > gnetum:RootLayerMixin#gnetum$wrapRender > jade:ClientProxy#onInitializeClient#lambda9 > jade:OverlayRenderer#renderOverlay478757 > jade:BoxElementImpl#extractRenderState[BoxElementImpl] > jade:TextElementImpl#extractRenderState[TextElementImpl#1]
            journeymap:hud | - | minecraft:Hud#extractSubtitleOverlay > gnetum:RootLayerMixin#gnetum$wrapRender > journeymap:FabricEventHandlerManager#registerFabricEvents#lambda7 > journeymap:UIManager#drawMiniMap[UIManager=INSTANCE] > journeymap:MiniMap#drawMap[MiniMap] > journeymap:DrawUtil#drawOnMapImage
            flex_hud:armor_status | - | minecraft:Hud#extractRenderState > <flex_hud:armor_status> > flex_hud:FabricPlatformHelper#registerHudElement#lambda1 > flex_hud:ArmorStatus#render[ArmorStatus=armor_status]
            somemod:temperature | minecraft:food | minecraft:Hud#extractFood > othermod:HudMixin#wrapIcon > minecraft:Hud#extractIcon > somemod:TemperatureHooks#render
            somemod:hud | - | minecraft:GuiGraphicsExtractor#submit > somemod:GameRendererMixin#drawHud
            overflowingbars:toughness_level/right | - | minecraft:Hud#extractPlayerHealth > <overflowingbars:toughness_level/right> > puzzleslib:HudLayersContextFabricImpl#extractRenderState > overflowingbars:GuiLayerHandler#onRenderToughnessLevel
            """)
    void findsTheModAndThePlaceInTheCode(String id, String parentId, String path) {
        FoundPart part = this.finder.find(TracePaths.parse(path));
        assertEquals(id, part.getId());
        assertEquals(parentId, part.getParentId());
        assertEquals(id.substring(0, id.indexOf(':')), part.getModId());
    }

    @Test
    void knowsWhatIsAWholeLayer() {
        assertTrue(this.finder.find(TracePaths.parse(STATUS)).isHudLayer());
        assertFalse(this.finder.find(TracePaths.parse(FPS)).isHudLayer());
        assertFalse(this.finder.find(TracePaths.parse("minecraft:Hud#extractFood > appleskin:HudMixin#renderFoodPre")).isHudLayer());
        this.drawFrame(List.of(STATUS, TIME), new float[]{4, 4, 107, 49}, new float[]{602, 349, 641, 358});
        assertFalse(this.finder.find(TracePaths.parse(TIME)).isHudLayer());
    }

    @ParameterizedTest
    @ValueSource(strings = {"minecraft:Hud#extractRenderState > minecraft:Hud#extractFood", "minecraft:Hud#extractRenderState > fabric-rendering-v1:HudMixin#wrapHotbar > minecraft:Hud#extractItemHotbar", "minecraft:Hud#extractItemHotbar > minecraft:GuiGraphicsExtractor#itemDecorations > somemod:ItemMixin#drawDurability"})
    void ignoresWhatBelongsToMinecraft(String path) {
        assertNull(this.finder.find(TracePaths.parse(path)));
    }

    @Test
    void findsModulesByTheirClass() {
        // One class alone could be anything
        assertEquals("starhud:hud", this.find(FPS));
        assertEquals("starhud:direction", this.find(DIRECTION));
        assertTrue(this.finder.endFrame());
        assertEquals("starhud:fps", this.find(FPS));
        assertEquals("starhud:hud", this.finder.find(TracePaths.parse(FPS)).getParentId());
        assertFalse(this.finder.endFrame());
    }

    @Test
    void doesNotSplitMethodsThatBelongToModules() {
        String other = HUD + "starhud:EventInit#onHUDRender > starhud:EventInit#drawWarning";
        List<String> paths = List.of(FPS, other, DIRECTION);
        float[][] areas = {{12, 333, 69, 346}, {300, 10, 340, 20}, {12, 52, 49, 65}};
        assertTrue(this.drawFrame(paths, areas));
        assertFalse(this.drawFrame(paths, areas));
        assertEquals(List.of("starhud:fps", "starhud:hud", "starhud:direction"), paths.stream().map(this::find).toList());
    }

    @Test
    void neverUsesTheOrderOfObjects() {
        this.find(FPS);
        this.find(STARHUD + GROUPED + BOOTS);
        this.finder.endFrame();
        assertEquals("starhud:grouped", this.find(STARHUD + GROUPED));
        this.find(STARHUD + GROUPED + HELMET);
        assertEquals("starhud:grouped", this.finder.find(TracePaths.parse(STARHUD + GROUPED + BOOTS)).getParentId());
        // There is a second group, so nobody knows which one is which after the next start
        this.find(STARHUD + "[GroupedHUD#1]" + BOOTS);
        assertTrue(this.finder.endFrame());
        for (String group : List.of(GROUPED, "[GroupedHUD#1]")) {
            assertEquals("starhud:hud", this.find(STARHUD + group));
            assertEquals("starhud:boots", this.find(STARHUD + group + BOOTS));
            assertEquals("starhud:hud", this.finder.find(TracePaths.parse(STARHUD + group + BOOTS)).getParentId());
        }
    }

    @Test
    void splitsMethodsThatDrawAtDifferentPlaces() {
        assertTrue(this.drawFrame(List.of(STATUS, TIME), new float[]{4, 4, 107, 49}, new float[]{602, 349, 641, 358}));
        assertEquals("simplehudenhanced:status_elements", this.find(STATUS));
        assertEquals("simplehudenhanced:time", this.find(TIME));
        assertEquals("simplehudenhanced:hud", this.finder.find(TracePaths.parse(TIME)).getParentId());
        // Also if they are at the same place later
        assertFalse(this.drawFrame(List.of(STATUS, TIME), new float[]{4, 4, 107, 49}, new float[]{4, 50, 43, 59}));
        assertEquals("simplehudenhanced:time", this.find(TIME));
    }

    @Test
    void splitsPartsAgainIfTheyMoveApart() throws IOException {
        String bars = SIMPLE_HUD + " > simplehudenhanced:HUD#drawEffectBars[HUD]";
        List<String> paths = List.of(STATUS, TIME, bars);
        this.drawFrame(paths, new float[]{4, 4, 107, 49}, new float[]{4, 52, 43, 61}, new float[]{500, 300, 600, 340});
        assertEquals(this.find(STATUS), this.find(TIME));
        assertTrue(this.drawFrame(paths, new float[]{4, 4, 107, 49}, new float[]{4, 340, 43, 349}, new float[]{500, 300, 600, 340}));
        List<String> ids = paths.stream().map(this::find).toList();
        assertEquals(3, Set.copyOf(ids).size());
        this.restart();
        assertEquals(ids, paths.stream().map(this::find).toList());
    }

    @Test
    void keepsPlacesInTheCodeApart() throws IOException {
        List<String> paths = List.of(STATUS, TIME, STATUS.replace("<simplehudenhanced:hud>", "<simplehudenhanced:second>"), TIME.replace("<simplehudenhanced:hud>", "<simplehudenhanced:second>"));
        this.drawFrame(paths, new float[]{4, 4, 107, 49}, new float[]{602, 349, 641, 358}, new float[]{4, 4, 107, 49}, new float[]{602, 349, 641, 358});
        assertEquals(4, paths.stream().map(this::find).distinct().count());
        this.restart();
        assertEquals(List.of("simplehudenhanced:hud", "simplehudenhanced:hud", "simplehudenhanced:second", "simplehudenhanced:second"), paths.stream().map(path -> this.finder.find(TracePaths.parse(path)).getParentId()).toList());
    }

    @Test
    void keepsMethodsTogetherThatTouchEachOther() {
        String background = SIMPLE_HUD + " > simplehudenhanced:HUD#drawBackground[HUD]";
        assertFalse(this.drawFrame(List.of(STATUS, TIME), new float[]{4, 4, 107, 49}, new float[]{4, 52, 43, 61}));
        // They are far away from each other now, but there is something between them
        assertFalse(this.drawFrame(List.of(background, STATUS, TIME), new float[]{0, 0, 200, 200}, new float[]{4, 4, 107, 20}, new float[]{4, 180, 107, 196}));
        for (String path : List.of(background, STATUS, TIME)) assertEquals("simplehudenhanced:hud", this.find(path));
    }

    @Test
    void newBackgroundDoesNotMergeParts() {
        this.drawFrame(List.of(STATUS, TIME), new float[]{4, 4, 107, 49}, new float[]{602, 349, 641, 358});
        String background = SIMPLE_HUD + " > simplehudenhanced:HUD#drawBackground[HUD]";
        this.drawFrame(List.of(STATUS, TIME, background), new float[]{4, 4, 107, 49}, new float[]{602, 349, 641, 358}, new float[]{0, 0, 640, 360});
        assertEquals("simplehudenhanced:hud", this.find(background));
        assertEquals("simplehudenhanced:status_elements", this.find(STATUS));
        assertEquals("simplehudenhanced:time", this.find(TIME));
    }

    @Test
    void neverSplitsObfuscatedMods() {
        List<String> paths = List.of(HUD + "somemod:a#b", HUD + "somemod:a#c");
        assertFalse(this.drawFrame(paths, new float[]{0, 0, 10, 10}, new float[]{500, 300, 510, 310}));
        for (String path : paths) assertEquals("somemod:hud", this.find(path));
    }

    @Test
    void knowsEverythingAfterRestart() throws IOException {
        List<String> paths = List.of(FPS, DIRECTION, STATUS, TIME, STARHUD + "[GroupedHUD#1]" + BOOTS, STARHUD + GROUPED + HELMET);
        float[][] areas = {{12, 333, 69, 346}, {12, 52, 49, 65}, {4, 4, 107, 49}, {602, 349, 641, 358}, {12, 150, 75, 163}, {12, 171, 75, 184}};
        int frames = 0;
        while (this.drawFrame(paths, areas)) assertTrue(++frames < 10);
        List<String> ids = paths.stream().map(this::find).toList();
        assertEquals(ids.size(), Set.copyOf(ids).size());
        this.restart();
        // The order doesn't matter, and lambdas get another number if the mod has one more of them
        List<String> newPaths = paths.stream().map(path -> path.replace("#lambda1", "#lambda2")).toList();
        assertEquals(ids, newPaths.reversed().stream().map(this::find).toList().reversed());
        assertFalse(this.drawFrame(newPaths, areas));
    }

    @Test
    void returnsKnownPartsOfModsThatAreStillTheSame() throws IOException {
        this.find(FPS);
        this.find(DIRECTION);
        this.finder.endFrame();
        this.find(FPS);
        this.find(STATUS);
        this.restart();
        List<FoundPart> parts = this.finder.getKnownParts(modId -> modId.equals("starhud"));
        assertEquals(List.of("starhud:hud", "starhud:direction", "starhud:fps"), parts.stream().map(FoundPart::getId).toList());
        assertEquals(Arrays.asList(null, "starhud:hud", "starhud:hud"), parts.stream().map(FoundPart::getParentId).toList());
        this.modVersion = "1.1";
        this.restart();
        assertEquals(List.of(), this.finder.getKnownParts(modId -> true));
        // Only what still gets drawn exists, also in the sessions after the update
        this.find(FPS);
        this.restart();
        assertEquals(List.of("starhud:hud", "starhud:fps"), this.finder.getKnownParts(modId -> true).stream().map(FoundPart::getId).toList());
        this.find(FPS);
        assertEquals("starhud:direction", this.find(DIRECTION.replace("DirectionHUD", "DirectionOverlay")));
    }

    /** A HUD file gives the part another ID, and everything for the old one has to move there. */
    @Test
    void knowsTheIdFromEarlierSessions() throws IOException {
        assertNull(this.finder.findSavedId(TracePaths.parse(FPS)));
        this.find(FPS);
        this.find(DIRECTION);
        this.finder.endFrame();
        this.drawFrame(List.of(STATUS, TIME), new float[]{4, 4, 107, 49}, new float[]{602, 349, 641, 358});
        this.find(FPS);
        this.restart();
        assertEquals("starhud:fps", this.finder.findSavedId(TracePaths.parse(FPS)));
        assertEquals("simplehudenhanced:time", this.finder.findSavedId(TracePaths.parse(TIME)));
        // This one has all others, so it isn't just a part with another name now
        assertNull(this.finder.findSavedId(TracePaths.parse(SIMPLE_HUD)));
        assertNull(this.finder.findSavedId(TracePaths.parse(HUD + "othermod:Hud#draw")));
    }

    @Test
    void findsRenamedModulesOnlyAfterUpdate() throws IOException {
        String renamed = DIRECTION.replace("DirectionHUD", "DirectionOverlay");
        this.find(FPS);
        this.find(DIRECTION);
        this.restart();
        this.find(FPS);
        assertEquals("starhud:direction_overlay", this.find(renamed));
        // Back to what got saved before
        this.modVersion = "1.1";
        this.start();
        this.find(FPS);
        assertEquals("starhud:direction", this.find(renamed));
        this.restart();
        assertEquals("starhud:direction", this.find(renamed));
    }

    @Test
    void doesNotTakeTheIdOfSomethingThatIsStillThere() throws IOException {
        this.find(FPS);
        this.find(DIRECTION);
        this.modVersion = "1.1";
        this.restart();
        assertEquals("starhud:direction", this.find(DIRECTION));
        assertEquals("starhud:direction_overlay", this.find(DIRECTION.replace("DirectionHUD", "DirectionOverlay")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "[]", "{\"mods\": 5}"})
    void survivesBrokenFiles(String content) throws IOException {
        Path file = this.directory.resolve("config/parts.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        assertThrows(IOException.class, this::start);
        assertEquals("starhud:hud", this.find(FPS));
        this.restart();
        assertTrue(Files.readString(file).contains("starhud:hud"));
    }

    @Test
    void ignoresIncompletePartsInTheFile() throws IOException {
        Path file = this.directory.resolve("config/parts.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
                {"mods": {"first": null, "second": {}, "starhud": {"ambiguousClasses": [null], "parts": [null, {}, {"id": "starhud:a", "kind": "nothing", "keys": ["a"], "version": "1.0"}, {"id": "starhud:b", "kind": "class", "keys": [null], "version": "1.0"},
                {"id": "starhud:c", "kind": "class", "keys": ["FPSHUD"], "parent": "starhud:missing", "version": "1.0"}, {"id": "starhud:main", "kind": "host", "keys": [""], "version": "1.0"}, {"id": "starhud:fps_display", "kind": "class", "keys": ["FPSHUD"], "parent": "starhud:main", "version": "1.0"}]}}}
                """);
        this.start();
        assertEquals("starhud:fps_display", this.find(FPS));
        assertEquals("starhud:main", this.finder.find(TracePaths.parse(FPS)).getParentId());
    }

    @Test
    void onlyWritesTheFileIfSomethingChanged() throws IOException {
        Path file = this.directory.resolve("config/parts.json");
        this.find(FPS);
        this.finder.save();
        try (var files = Files.list(file.getParent())) {
            assertEquals(List.of(file), files.toList());
        }
        Files.delete(file);
        this.finder.save();
        assertFalse(Files.exists(file));
        this.find(DIRECTION);
        this.finder.save();
        assertTrue(Files.exists(file));
    }

}
