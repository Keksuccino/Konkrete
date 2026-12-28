package de.keksuccino.persephone.text;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.StrictJsonParser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Converts text components of Minecraft to other formats and back. Works on the client and the server.<br>
 * "Legacy text" is normal text with formatting codes, like {@code §aHello}. All methods read codes exactly like Minecraft does when it shows the text, also in literal components.
 * That includes the codes of {@link CustomFormattingCodes}, and hiding every {@code §} with the character after it, even if that is no code. See {@link FormattingCodes} for working
 * with the codes themselves.
 */
public final class ComponentConverter {

    private static final Logger LOGGER = LogManager.getLogger();
    /** Minecraft uses this character as text of sprites and player heads, together with a special font. */
    private static final String SPRITE_PLACEHOLDER = "\uFFFC";

    private ComponentConverter() {
    }

    // ---------------------------------------- Text ----------------------------------------

    /**
     * @return The text the way Minecraft shows it, without any formatting. Sprites become their alternative text.
     */
    @NotNull
    public static String toPlainText(@NotNull Component component) {
        StringBuilder result = new StringBuilder();
        component.visitUnbounded(text -> {
            splitAtCodes(text, Style.EMPTY, (style, part) -> result.append(part));
            return Optional.empty();
        });
        return result.toString();
    }

    /**
     * Converts a component to text with formatting codes. Codes only exist for 16 colors, so all other colors become the most similar one of them.
     * Everything that codes don't support gets lost, like fonts, sprites, click events and tooltips. Use {@link #toJson(Component)} to keep all of it.
     */
    @NotNull
    public static String toLegacyText(@NotNull Component component) {
        StringBuilder result = new StringBuilder();
        StringBuilder activeCodes = new StringBuilder();
        visitParts(component, (style, text) -> {
            if (text.equals(SPRITE_PLACEHOLDER)) return;
            String codes = toCodes(style);
            if (!codes.contentEquals(activeCodes)) {
                // Colors also reset the formatting, so they don't need a reset in front of them
                if (!activeCodes.isEmpty() && (style.getColor() == null)) result.append(ChatFormatting.RESET);
                result.append(codes);
                activeCodes.setLength(0);
                activeCodes.append(codes);
            }
            result.append(text);
        });
        return result.toString();
    }

    @NotNull
    private static String toCodes(@NotNull Style style) {
        StringBuilder codes = new StringBuilder();
        // The color has to be the first one, because it resets all codes before it
        if (style.getColor() != null) codes.append(findClosestColor(style.getColor()));
        if (style.isObfuscated()) codes.append(ChatFormatting.OBFUSCATED);
        if (style.isBold()) codes.append(ChatFormatting.BOLD);
        if (style.isStrikethrough()) codes.append(ChatFormatting.STRIKETHROUGH);
        if (style.isUnderlined()) codes.append(ChatFormatting.UNDERLINE);
        if (style.isItalic()) codes.append(ChatFormatting.ITALIC);
        return codes.toString();
    }

    @NotNull
    private static ChatFormatting findClosestColor(@NotNull TextColor color) {
        ChatFormatting closest = ChatFormatting.WHITE;
        int closestDistance = Integer.MAX_VALUE;
        for (ChatFormatting formatting : ChatFormatting.values()) {
            TextColor candidate = TextColor.fromLegacyFormat(formatting);
            if (candidate == null) continue;
            int red = ((color.getValue() >> 16) & 0xFF) - ((candidate.getValue() >> 16) & 0xFF);
            int green = ((color.getValue() >> 8) & 0xFF) - ((candidate.getValue() >> 8) & 0xFF);
            int blue = (color.getValue() & 0xFF) - (candidate.getValue() & 0xFF);
            int distance = (red * red) + (green * green) + (blue * blue);
            if (distance >= closestDistance) continue;
            closest = formatting;
            closestDistance = distance;
        }
        return closest;
    }

    /**
     * Converts text with formatting codes to a component with real styles. Minecraft also shows codes in literal components, but there they are still part of the text,
     * so they get in the way when something works with the text or the styles of the component.
     */
    @NotNull
    public static MutableComponent fromLegacyText(@NotNull String text) {
        MutableComponent component = Component.empty();
        splitAtCodes(text, Style.EMPTY, (style, part) -> component.append(Component.literal(part).setStyle(style)));
        return unwrapSinglePart(component);
    }

    /**
     * Converts everything that Minecraft can show as formatted text to a component, for example the results of {@link net.minecraft.client.StringSplitter}.
     * The new component only consists of literal text with real styles, so formatting codes in the text get converted, and translations keep the current language.
     */
    @NotNull
    public static MutableComponent toComponent(@NotNull FormattedText text) {
        MutableComponent component = Component.empty();
        visitParts(text, (style, part) -> component.append(Component.literal(part).setStyle(style)));
        return unwrapSinglePart(component);
    }

    @NotNull
    private static MutableComponent unwrapSinglePart(@NotNull MutableComponent component) {
        return (component.getSiblings().size() == 1) ? component.getSiblings().getFirst().copy() : component;
    }

    static void visitParts(@NotNull FormattedText text, @NotNull BiConsumer<Style, String> visitor) {
        text.visitUnbounded((style, content) -> {
            splitAtCodes(content, style, visitor);
            return Optional.empty();
        }, Style.EMPTY);
    }

    /**
     * Has to follow the rules of {@link net.minecraft.util.StringDecomposer#iterateFormatted(String, int, Style, Style, net.minecraft.util.FormattedCharSink)}, because
     * that is how Minecraft reads codes when it draws text: colors turn off all other formatting, a reset goes back to the style of the component, and unknown codes are invisible.
     * Persephone's hook in there adds the custom codes.
     */
    private static void splitAtCodes(@NotNull String text, @NotNull Style baseStyle, @NotNull BiConsumer<Style, String> visitor) {
        Style style = baseStyle;
        int partStart = 0;
        for (int prefix = text.indexOf(FormattingCodes.PREFIX); prefix >= 0; prefix = text.indexOf(FormattingCodes.PREFIX, prefix + 2)) {
            if (prefix > partStart) visitor.accept(style, text.substring(partStart, prefix));
            partStart = Math.min(text.length(), prefix + 2);
            if ((prefix + 1) == text.length()) break;
            char code = text.charAt(prefix + 1);
            ChatFormatting formatting = ChatFormatting.getByCode(code);
            if (formatting == null) {
                style = CustomFormattingCodes.apply(code, style);
            } else {
                style = (formatting == ChatFormatting.RESET) ? baseStyle : style.applyLegacyFormat(formatting);
            }
        }
        if (partStart < text.length()) visitor.accept(style, text.substring(partStart));
    }

    // ---------------------------------------- JSON ----------------------------------------

    /**
     * Works like {@link #toJson(Component, HolderLookup.Provider)}, for components without things that only exist in a world, like tooltips of enchanted items.
     */
    @NotNull
    public static String toJson(@NotNull Component component) {
        return toJson(component, null);
    }

    /**
     * Converts a component to JSON. Leaves out click events that Minecraft doesn't accept in JSON, because they could be dangerous. That affects events that open files,
     * and links that are no web links. Everything else stays.
     *
     * @param registries The registries of the world, or NULL if there is none.
     * @return The JSON, which only contains the plain text if Minecraft can't convert the component.
     */
    @NotNull
    public static String toJson(@NotNull Component component, @Nullable HolderLookup.Provider registries) {
        DynamicOps<JsonElement> ops = createJsonOps(registries);
        try {
            return ComponentSerialization.CODEC.encodeStart(ops, removeUnsafeClickEvents(component, ops)).getOrThrow(JsonParseException::new).toString();
        } catch (Exception ex) {
            LOGGER.warn("[PERSEPHONE] Failed to convert a text component to JSON, so only its plain text is left: {}", component, ex);
            return new JsonPrimitive(component.getString()).toString();
        }
    }

    /**
     * Works like {@link #fromJson(String, HolderLookup.Provider)}, for components without things that only exist in a world, like tooltips of enchanted items.
     */
    @Nullable
    public static Component fromJson(@NotNull String json) {
        return fromJson(json, null);
    }

    /**
     * Only accepts strict JSON, like Minecraft itself. JSON from the internet should get limited in size first, because Minecraft needs very long for extremely nested components.
     *
     * @param registries The registries of the world, or NULL if there is none.
     * @return The component, or NULL if the text is no valid JSON or no valid component.
     */
    @Nullable
    public static Component fromJson(@NotNull String json, @Nullable HolderLookup.Provider registries) {
        return parseJson(() -> StrictJsonParser.parse(json), registries);
    }

    @Nullable
    private static Component parseJson(@NotNull Supplier<JsonElement> parser, @Nullable HolderLookup.Provider registries) {
        DynamicOps<JsonElement> ops = createJsonOps(registries);
        JsonElement element;
        try {
            element = parser.get();
        } catch (JsonParseException ignored) {
            return null;
        }
        // NeoForge allows events that open files while a singleplayer world is open, so they have to get removed here too
        return ComponentSerialization.CODEC.parse(ops, element).result().map(component -> removeUnsafeClickEvents(component, ops)).orElse(null);
    }

    /**
     * For text that can be both, like texts in configs. Everything that is no JSON object or list of a component counts as normal text.
     * Objects can have small mistakes that people often make, like missing quotes in <code>{text: "Hello"}</code>.
     */
    @NotNull
    public static Component fromJsonOrText(@NotNull String jsonOrText) {
        String trimmed = jsonOrText.strip();
        Component component = null;
        if (trimmed.startsWith("{")) {
            component = parseJson(() -> JsonParser.parseString(trimmed), null);
        } else if (trimmed.startsWith("[")) {
            // Lists have to be strict JSON. Otherwise, the normal text "[Server]" would be a list too, so its brackets would be gone.
            component = fromJson(trimmed);
        }
        return (component != null) ? component : Component.literal(jsonOrText);
    }

    @NotNull
    private static DynamicOps<JsonElement> createJsonOps(@Nullable HolderLookup.Provider registries) {
        return (registries != null) ? registries.createSerializationContext(JsonOps.INSTANCE) : JsonOps.INSTANCE;
    }

    // ---------------------------------------- Unsafe Click Events ----------------------------------------

    /**
     * Rebuilds the component with the same structure, because parts without visible text can have events too, and flattening it would lose things like translations.
     */
    @NotNull
    private static Component removeUnsafeClickEvents(@NotNull Component component, @NotNull DynamicOps<JsonElement> ops) {
        ComponentContents contents = component.getContents();
        if (contents instanceof TranslatableContents translation) {
            Object[] arguments = Arrays.stream(translation.getArgs()).map(argument -> (argument instanceof Component nested) ? removeUnsafeClickEvents(nested, ops) : argument).toArray();
            contents = new TranslatableContents(translation.getKey(), translation.getFallback(), arguments);
        }
        MutableComponent safeComponent = MutableComponent.create(contents).setStyle(removeUnsafeClickEvents(component.getStyle(), ops));
        for (Component sibling : component.getSiblings()) safeComponent.append(removeUnsafeClickEvents(sibling, ops));
        return safeComponent;
    }

    @NotNull
    private static Style removeUnsafeClickEvents(@NotNull Style style, @NotNull DynamicOps<JsonElement> ops) {
        Style safeStyle = ((style.getClickEvent() == null) || isSafe(style.getClickEvent(), ops)) ? style : style.withClickEvent(null);
        return switch (style.getHoverEvent()) {
            case HoverEvent.ShowText(Component text) -> safeStyle.withHoverEvent(new HoverEvent.ShowText(removeUnsafeClickEvents(text, ops)));
            case HoverEvent.ShowEntity(HoverEvent.EntityTooltipInfo entity) -> safeStyle.withHoverEvent(new HoverEvent.ShowEntity(new HoverEvent.EntityTooltipInfo(entity.type, entity.uuid, entity.name.map(name -> removeUnsafeClickEvents(name, ops)))));
            case null, default -> safeStyle;
        };
    }

    /**
     * Minecraft checks some events only when it reads them, for example the protocol of links. One bad event would make the whole JSON unreadable.
     */
    private static boolean isSafe(@NotNull ClickEvent event, @NotNull DynamicOps<JsonElement> ops) {
        return event.action().isAllowedFromServer() && ClickEvent.CODEC.encodeStart(ops, event).flatMap(json -> ClickEvent.CODEC.parse(ops, json)).isSuccess();
    }

}
