package de.keksuccino.persephone.hud;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import de.keksuccino.persephone.math.Easing;
import de.keksuccino.persephone.rendering.transform.GuiAnchor;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HudChangeTest {

    private static final Gson GSON = new Gson();

    private final HudPart part = new HudPart(Identifier.fromNamespaceAndPath("test", "part"));
    private final HudChange change = new HudChange(Identifier.fromNamespaceAndPath("test", "change"), this.part, null);
    private boolean rule = true;

    @Test
    void newChangeDoesNothing() {
        this.change.update(0.05F);
        assertNull(this.change.getActive());
    }

    @Test
    void appliesAtOnceWithoutAnimation() {
        this.change.moveBy(10.0F, 0.0F).activeWhen(() -> this.rule);
        this.change.update(0.05F);
        assertEquals(1.0F, this.change.getActive().weight());
        this.rule = false;
        this.change.update(0.05F);
        assertNull(this.change.getActive());
    }

    @Test
    void animatesInBothDirections() {
        this.change.moveBy(10.0F, 0.0F).activeWhen(() -> this.rule).animate(Easing.LINEAR, 1.0F);
        this.change.update(0.25F);
        assertEquals(0.25F, this.change.getActive().weight(), 0.001F);
        for (int i = 0; i < 4; i++) this.change.update(0.25F);
        assertEquals(1.0F, this.change.getActive().weight());
        // Can turn around at any time
        this.rule = false;
        this.change.update(0.25F);
        assertEquals(0.75F, this.change.getActive().weight(), 0.001F);
        for (int i = 0; i < 3; i++) this.change.update(0.25F);
        assertNull(this.change.getActive());
    }

    @Test
    void animatesToNewValuesFromWhereItIs() {
        this.change.moveBy(10.0F, 0.0F).animate(Easing.LINEAR, 1.0F);
        for (int i = 0; i < 4; i++) this.change.update(0.25F);
        this.change.moveBy(20.0F, 0.0F);
        this.change.update(0.5F);
        ActiveChange active = this.change.getActive();
        assertEquals(15.0F, active.mix(active.from().offsetX(), active.to().offsetX(), 0.0F), 0.001F);
    }

    /** Going back to nothing needs the animation too, and the change is only over after it. */
    @Test
    void resetFadesOut() {
        this.change.opacity(0.0F).animate(Easing.LINEAR, 1.0F);
        for (int i = 0; i < 4; i++) this.change.update(0.25F);
        this.change.reset();
        this.change.update(0.5F);
        assertNotNull(this.change.getActive());
        for (int i = 0; i < 2; i++) this.change.update(0.5F);
        assertNull(this.change.getActive());
    }

    /** Mods save the values in their config, so older files have to work forever. */
    @Test
    void valuesSurviveSaving() {
        HudPart other = PartRegistry.get(Identifier.fromNamespaceAndPath("test", "other"));
        this.change.moveTo(other, GuiAnchor.BOTTOM, GuiAnchor.TOP, 1.0F, 4.0F).moveBy(2.0F, -3.0F).scale(1.5F, 0.5F).rotate(45.0F).tilt(10.0F, 20.0F).opacity(0.25F).tint(0x12ABEF).hide().pivot(GuiAnchor.CENTER).keepOnScreen().below(other);
        assertEquals(this.change.getValues(), GSON.fromJson(GSON.toJson(this.change.getValues()), HudChange.Values.class));
        this.change.reset().moveTo(GuiAnchor.BOTTOM_RIGHT, -5.0F, -6.0F).show().onTop();
        assertEquals(this.change.getValues(), GSON.fromJson(GSON.toJson(this.change.getValues()), HudChange.Values.class));
        assertEquals("{}", GSON.toJson(HudChange.Values.NONE));
        assertEquals(this.change.reset().moveBy(12.0F, 0.0F).getValues(), GSON.fromJson("{\"offset_x\": 12, \"from_a_newer_version\": [1]}", HudChange.Values.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"pivot\": \"nowhere\"}", "{\"tint\": \"red\"}", "{\"above\": \"Not An ID\"}", "{\"scale_x\": {}}", "[]"})
    void brokenValuesAreAJsonError(String json) {
        assertThrows(JsonParseException.class, () -> GSON.fromJson(json, HudChange.Values.class));
    }

    @Test
    void failingRuleCountsAsFalse() {
        this.change.hide().activeWhen(() -> {
            throw new IllegalStateException("Test");
        });
        this.change.update(0.05F);
        assertNull(this.change.getActive());
        assertFalse(this.change.isActive());
        this.change.activeWhen(null);
        this.change.update(0.05F);
        assertTrue(this.change.isActive());
    }

}
