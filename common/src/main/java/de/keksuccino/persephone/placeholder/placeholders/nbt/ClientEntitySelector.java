package de.keksuccino.persephone.placeholder.placeholders.nbt;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.advancements.predicates.MinMaxBounds;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * An entity selector like in commands, but for the entities the client knows. Minecraft's own selectors only work on servers. Also accepts the name or the UUID of an entity.
 *
 * <p>Supports {@code @s}, {@code @p}, {@code @a}, {@code @r} and {@code @e} with the options type, name, tag, sort, distance, x, y, z, dx, dy and dz. Other options, invalid ones and {@code limit}
 * change nothing, because this always finds a single entity.</p>
 */
final class ClientEntitySelector {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The name or UUID, or NULL if this is a real selector. */
    @Nullable
    private final String reference;
    @NotNull
    private Target target = Target.SELF;
    @NotNull
    private Order order = Order.ARBITRARY;
    @Nullable
    private Filter<EntityType<?>> type;
    private final List<Filter<String>> names = new ArrayList<>(0);
    private final List<Filter<String>> tags = new ArrayList<>(0);
    @NotNull
    private MinMaxBounds.Doubles distance = MinMaxBounds.Doubles.ANY;
    @Nullable
    private Coordinate x;
    @Nullable
    private Coordinate y;
    @Nullable
    private Coordinate z;
    @Nullable
    private Double sizeX;
    @Nullable
    private Double sizeY;
    @Nullable
    private Double sizeZ;

    private ClientEntitySelector(@Nullable String reference) {
        this.reference = reference;
    }

    // ---------------------------------------- Parsing ----------------------------------------

    @NotNull
    static ClientEntitySelector parse(@NotNull String text) {
        String trimmed = text.trim();
        int optionsStart = trimmed.indexOf('[');
        Target target = Target.find(((optionsStart >= 0) ? trimmed.substring(0, optionsStart) : trimmed).trim());
        if (target == null) return new ClientEntitySelector(trimmed);
        ClientEntitySelector selector = new ClientEntitySelector(null);
        selector.target = target;
        selector.order = target.order;
        if (optionsStart >= 0) {
            int optionsEnd = trimmed.endsWith("]") ? (trimmed.length() - 1) : trimmed.length();
            for (String option : splitOptions(trimmed.substring(optionsStart + 1, optionsEnd))) selector.addOption(option);
        }
        return selector;
    }

    /**
     * Splits at commas outside of quotes and brackets, and removes the quotes and escape characters.
     */
    @NotNull
    static List<String> splitOptions(@NotNull String text) {
        List<String> options = new ArrayList<>();
        StringBuilder option = new StringBuilder();
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c == quote) && (quote != 0)) {
                quote = 0;
            } else if ((c == '\\') && ((i + 1) < text.length())) {
                option.append(text.charAt(++i));
            } else if (quote != 0) {
                option.append(c);
            } else if ((c == '"') || (c == '\'')) {
                quote = c;
            } else if ((c == ',') && (depth == 0)) {
                options.add(option.toString());
                option.setLength(0);
            } else {
                if ((c == '{') || (c == '[') || (c == '(')) depth++;
                if (((c == '}') || (c == ']') || (c == ')')) && (depth > 0)) depth--;
                option.append(c);
            }
        }
        options.add(option.toString());
        return options;
    }

    private void addOption(@NotNull String option) {
        int separator = option.indexOf('=');
        String key = ((separator >= 0) ? option.substring(0, separator) : option).trim().toLowerCase(Locale.ROOT);
        String value = (separator >= 0) ? option.substring(separator + 1).trim() : "";
        // If an option exists more than once, the last valid one counts, except for names and tags, which all have to match
        switch (key) {
            case "type" -> {
                Filter<String> filter = Filter.parse(value);
                Identifier id = filter.value().isEmpty() ? null : Identifier.tryParse(filter.value().toLowerCase(Locale.ROOT));
                if (id != null) this.type = new Filter<>(BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null), filter.inverted());
            }
            case "name" -> addFilter(this.names, value);
            case "tag" -> addFilter(this.tags, value);
            case "sort" -> {
                Order parsed = Order.find(value);
                if (parsed != null) this.order = parsed;
            }
            case "distance" -> this.distance = parseDistance(value, this.distance);
            case "x" -> this.x = Coordinate.parse(value);
            case "y" -> this.y = Coordinate.parse(value);
            case "z" -> this.z = Coordinate.parse(value);
            case "dx" -> this.sizeX = parseNumber(value);
            case "dy" -> this.sizeY = parseNumber(value);
            case "dz" -> this.sizeZ = parseNumber(value);
            default -> {
            }
        }
    }

    private static void addFilter(@NotNull List<Filter<String>> filters, @NotNull String value) {
        Filter<String> filter = Filter.parse(value);
        if (!filter.value().isEmpty()) filters.add(filter);
    }

    @NotNull
    private static MinMaxBounds.Doubles parseDistance(@NotNull String value, @NotNull MinMaxBounds.Doubles fallback) {
        if (value.isEmpty()) return fallback;
        try {
            return MinMaxBounds.Doubles.fromReader(new StringReader(value));
        } catch (CommandSyntaxException ex) {
            LOGGER.error("[PERSEPHONE] Invalid distance in an entity selector: {}", value);
            return fallback;
        }
    }

    @Nullable
    private static Double parseNumber(@NotNull String value) {
        if (value.isEmpty()) return null;
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException ex) {
            LOGGER.error("[PERSEPHONE] Invalid number in an entity selector: {}", value);
            return null;
        }
    }

    // ---------------------------------------- Searching ----------------------------------------

    /**
     * @return If this can find a different entity every time.
     */
    boolean isRandom() {
        return (this.reference == null) && (this.order == Order.RANDOM);
    }

    @Nullable
    Entity find(@NotNull LocalPlayer player, @NotNull ClientLevel level) {
        if (this.reference != null) return findByReference(this.reference, level);
        Vec3 origin = this.getOrigin(player.position());
        AABB box = this.getBox(origin);
        if (this.target == Target.SELF) return this.matches(player, origin, box) ? player : null;
        Picker picker = new Picker(this.order, origin);
        forEachEntity(level, entity -> {
            if (this.target.includes(entity) && this.matches(entity, origin, box)) picker.offer(entity);
        });
        return picker.picked;
    }

    @Nullable
    private static Entity findByReference(@NotNull String reference, @NotNull ClientLevel level) {
        if (reference.isEmpty()) return null;
        UUID uuid = parseUuid(reference);
        Entity[] found = new Entity[2];
        forEachEntity(level, entity -> {
            if ((uuid != null) && (found[0] == null) && uuid.equals(entity.getUUID())) found[0] = entity;
            if ((found[1] == null) && entity.getName().getString().equals(reference)) found[1] = entity;
        });
        return (found[0] != null) ? found[0] : found[1];
    }

    @Nullable
    private static UUID parseUuid(@NotNull String text) {
        // Every valid UUID has dashes, and names can't have any, so this avoids an exception for every name
        if (text.indexOf('-') < 0) return null;
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static void forEachEntity(@NotNull ClientLevel level, @NotNull Consumer<Entity> action) {
        level.entitiesForRendering().forEach(action);
        for (Player player : level.players()) {
            if (level.getEntity(player.getId()) == null) action.accept(player);
        }
    }

    @NotNull
    Vec3 getOrigin(@NotNull Vec3 position) {
        return new Vec3(Coordinate.resolve(this.x, position.x), Coordinate.resolve(this.y, position.y), Coordinate.resolve(this.z, position.z));
    }

    /**
     * @return NULL if the position of entities doesn't matter.
     */
    @Nullable
    AABB getBox(@NotNull Vec3 origin) {
        if ((this.sizeX == null) && (this.sizeY == null) && (this.sizeZ == null)) return null;
        AABB box = new AABB(origin, origin.add((this.sizeX != null) ? this.sizeX : 0.0D, (this.sizeY != null) ? this.sizeY : 0.0D, (this.sizeZ != null) ? this.sizeZ : 0.0D));
        // Commands also add one block to every side with a positive direction
        return new AABB(box.minX, box.minY, box.minZ, box.maxX + 1.0D, box.maxY + 1.0D, box.maxZ + 1.0D);
    }

    private boolean matches(@NotNull Entity entity, @NotNull Vec3 origin, @Nullable AABB box) {
        // Unknown types are NULL, so no entity has them
        if ((this.type != null) && !this.type.accepts(entity.getType() == this.type.value())) return false;
        if (!this.names.isEmpty()) {
            String name = entity.getName().getString();
            for (Filter<String> filter : this.names) {
                if (!filter.accepts(filter.value().equals(name))) return false;
            }
        }
        for (Filter<String> filter : this.tags) {
            if (!filter.accepts(entity.entityTags().contains(filter.value()))) return false;
        }
        if ((box != null) && !box.intersects(entity.getBoundingBox())) return false;
        return (this.distance == MinMaxBounds.Doubles.ANY) || this.distance.matchesSqr(entity.distanceToSqr(origin));
    }

    /**
     * Picks one entity without collecting all of them. If multiple ones are at the same distance, the first one wins.
     */
    private static final class Picker {

        private final Order order;
        private final Vec3 origin;
        @Nullable
        private Entity picked;
        private double pickedDistance;
        private int count;

        private Picker(@NotNull Order order, @NotNull Vec3 origin) {
            this.order = order;
            this.origin = origin;
        }

        private void offer(@NotNull Entity entity) {
            this.count++;
            double distance = entity.distanceToSqr(this.origin);
            boolean better = (this.picked == null) || switch (this.order) {
                case NEAREST -> distance < this.pickedDistance;
                case FURTHEST -> distance > this.pickedDistance;
                // The n-th entity replaces the picked one with a chance of 1/n, which gives all of them the same chance in the end
                case RANDOM -> ThreadLocalRandom.current().nextInt(this.count) == 0;
                case ARBITRARY -> false;
            };
            if (!better) return;
            this.picked = entity;
            this.pickedDistance = distance;
        }

    }

    private record Filter<T>(T value, boolean inverted) {

        @NotNull
        private static Filter<String> parse(@NotNull String text) {
            return text.startsWith("!") ? new Filter<>(text.substring(1), true) : new Filter<>(text, false);
        }

        private boolean accepts(boolean matches) {
            return matches != this.inverted;
        }

    }

    /**
     * @param relative If the value gets added to the position of the player.
     */
    private record Coordinate(double value, boolean relative) {

        /**
         * @return NULL if the coordinate is invalid, which counts as the position of the player.
         */
        @Nullable
        private static Coordinate parse(@NotNull String text) {
            boolean relative = text.startsWith("~");
            Double number = parseNumber(relative ? text.substring(1) : text);
            return (number != null) ? new Coordinate(number, relative) : null;
        }

        private static double resolve(@Nullable Coordinate coordinate, double position) {
            if (coordinate == null) return position;
            return coordinate.relative ? (position + coordinate.value) : coordinate.value;
        }

    }

    private enum Order {

        NEAREST,
        FURTHEST,
        RANDOM,
        ARBITRARY;

        @Nullable
        private static Order find(@NotNull String name) {
            for (Order order : values()) {
                if (order.name().equalsIgnoreCase(name)) return order;
            }
            return null;
        }

    }

    private enum Target {

        SELF("@s", Order.ARBITRARY),
        NEAREST_PLAYER("@p", Order.NEAREST),
        ALL_PLAYERS("@a", Order.ARBITRARY),
        RANDOM_PLAYER("@r", Order.RANDOM),
        ALL_ENTITIES("@e", Order.ARBITRARY);

        private final String token;
        private final Order order;

        Target(@NotNull String token, @NotNull Order order) {
            this.token = token;
            this.order = order;
        }

        @Nullable
        private static Target find(@NotNull String token) {
            for (Target target : values()) {
                if (target.token.equals(token)) return target;
            }
            return null;
        }

        private boolean includes(@NotNull Entity entity) {
            return (this == ALL_ENTITIES) || (entity instanceof Player);
        }

    }

}
