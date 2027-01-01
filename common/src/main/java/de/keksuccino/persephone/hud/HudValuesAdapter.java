package de.keksuccino.persephone.hud;

import com.google.gson.JsonSyntaxException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import de.keksuccino.persephone.rendering.transform.GuiAnchor;
import net.minecraft.resources.Identifier;
import java.io.IOException;
import java.util.Locale;

/** Only writes what is different from {@link HudChange.Values#NONE}. Skips names it doesn't know, so files of newer versions still load. */
final class HudValuesAdapter extends TypeAdapter<HudChange.Values> {

    /** Instead of the ID of a part. */
    private static final String EVERYTHING = "everything";

    @Override
    public void write(JsonWriter out, HudChange.Values v) throws IOException {
        HudChange.Values none = HudChange.Values.NONE;
        out.beginObject();
        if (v.place() != null) {
            out.name("place").beginObject();
            if (v.place().other() != null) out.name("next_to").value(v.place().other().getId().toString());
            if (v.place().otherPoint() != v.place().ownPoint()) out.name("point").value(getName(v.place().ownPoint()));
            out.name("anchor").value(getName(v.place().otherPoint())).name("x").value(v.place().x()).name("y").value(v.place().y()).endObject();
        }
        writeNumber(out, "offset_x", v.offsetX(), none.offsetX());
        writeNumber(out, "offset_y", v.offsetY(), none.offsetY());
        writeNumber(out, "scale_x", v.scaleX(), none.scaleX());
        writeNumber(out, "scale_y", v.scaleY(), none.scaleY());
        writeNumber(out, "rotation", v.rotation(), none.rotation());
        writeNumber(out, "vertical_tilt", v.verticalTilt(), none.verticalTilt());
        writeNumber(out, "horizontal_tilt", v.horizontalTilt(), none.horizontalTilt());
        writeNumber(out, "opacity", v.opacity(), none.opacity());
        if (v.tint() != none.tint()) out.name("tint").value(String.format("#%06X", v.tint() & 0xFFFFFF));
        if (v.visible() != null) out.name("visible").value(v.visible());
        if (v.pivot() != null) out.name("pivot").value(getName(v.pivot()));
        if (v.keepOnScreen()) out.name("keep_on_screen").value(true);
        if (v.order() != null) out.name(v.order().above() ? "above" : "below").value((v.order().other() != null) ? v.order().other().getId().toString() : EVERYTHING);
        out.endObject();
    }

    @Override
    public HudChange.Values read(JsonReader in) throws IOException {
        HudValuesBuilder values = new HudValuesBuilder(HudChange.Values.NONE);
        try {
            in.beginObject();
            while (in.hasNext()) readValue(in, values);
            in.endObject();
        } catch (RuntimeException ex) {
            throw new JsonSyntaxException("There is something wrong at " + in.getPath(), ex);
        }
        return values.build();
    }

    private static void readValue(JsonReader in, HudValuesBuilder values) throws IOException {
        String name = in.nextName();
        switch (name) {
            case "place" -> values.place = readPlace(in);
            case "offset_x" -> values.offsetX = (float)in.nextDouble();
            case "offset_y" -> values.offsetY = (float)in.nextDouble();
            case "scale_x" -> values.scaleX = (float)in.nextDouble();
            case "scale_y" -> values.scaleY = (float)in.nextDouble();
            case "rotation" -> values.rotation = (float)in.nextDouble();
            case "vertical_tilt" -> values.verticalTilt = (float)in.nextDouble();
            case "horizontal_tilt" -> values.horizontalTilt = (float)in.nextDouble();
            case "opacity" -> values.opacity = (float)in.nextDouble();
            case "tint" -> values.tint = readColor(in);
            case "visible" -> values.visible = in.nextBoolean();
            case "pivot" -> values.pivot = readAnchor(in);
            case "keep_on_screen" -> values.keepOnScreen = in.nextBoolean();
            case "above", "below" -> {
                String id = in.nextString();
                values.order = new HudChange.Order(id.equals(EVERYTHING) ? null : PartRegistry.get(Identifier.parse(id)), name.equals("above"));
            }
            default -> in.skipValue();
        }
    }

    private static HudChange.Place readPlace(JsonReader in) throws IOException {
        HudPart other = null;
        GuiAnchor otherPoint = GuiAnchor.TOP_LEFT, ownPoint = null;
        float x = 0.0F, y = 0.0F;
        in.beginObject();
        while (in.hasNext()) {
            switch (in.nextName()) {
                case "next_to" -> other = PartRegistry.get(Identifier.parse(in.nextString()));
                case "anchor" -> otherPoint = readAnchor(in);
                case "point" -> ownPoint = readAnchor(in);
                case "x" -> x = (float)in.nextDouble();
                case "y" -> y = (float)in.nextDouble();
                default -> in.skipValue();
            }
        }
        in.endObject();
        return new HudChange.Place(other, otherPoint, (ownPoint != null) ? ownPoint : otherPoint, x, y);
    }

    private static void writeNumber(JsonWriter out, String name, float value, float none) throws IOException {
        if (value != none) out.name(name).value(value);
    }

    private static String getName(GuiAnchor anchor) {
        return anchor.name().toLowerCase(Locale.ROOT);
    }

    private static int readColor(JsonReader in) throws IOException {
        String color = in.nextString();
        if (!color.startsWith("#")) throw new NumberFormatException("Not a color: " + color);
        return Integer.parseInt(color, 1, color.length(), 16) & 0xFFFFFF;
    }

    private static GuiAnchor readAnchor(JsonReader in) throws IOException {
        return GuiAnchor.valueOf(in.nextString().toUpperCase(Locale.ROOT));
    }

}
