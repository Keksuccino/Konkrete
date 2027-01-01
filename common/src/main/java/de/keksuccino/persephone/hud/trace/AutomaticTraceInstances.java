package de.keksuccino.persephone.hud.trace;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Looks for the ID of an object in its fields.
 *
 * <p>This only reads fields and never calls a method, because nobody knows what the methods of other mods do. It also only trusts fields that are named like an ID and contain something that looks like
 * one. Other names, like the one of a player in a list, would be private data, and change all the time.</p>
 */
final class AutomaticTraceInstances implements TraceInstances {

    private static final List<String> FIELD_NAMES = List.of("id", "identifier", "key", "hudId", "elementId", "widgetId", "moduleId");
    /** The early code can't use this class of Minecraft. */
    private static final String IDENTIFIER_CLASS = "net.minecraft.resources.Identifier";
    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z][A-Za-z0-9_.:/-]{0,63}");
    private static final Pattern UUID = Pattern.compile("[0-9a-fA-F]{8}-([0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}");

    /** An empty array if the class has no field like that. */
    private final ClassValue<Field[]> fields = new ClassValue<>() {
        @Override
        protected Field[] computeValue(Class<?> type) {
            Field field = findField(type);
            return (field != null) ? new Field[]{field} : new Field[0];
        }
    };

    @Override
    @NotNull
    public String getType(@NotNull Object object) {
        Class<?> type = object.getClass();
        // Enum constants with own code have an own class
        if (object instanceof Enum<?> constant) type = constant.getDeclaringClass();
        // Lambdas have random names. They only end up here if a mod draws with an own interface.
        return type.isHidden() ? type.getName().substring(0, type.getName().indexOf('/')).replaceAll("\\$\\$.*", "") : type.getName();
    }

    @Override
    @Nullable
    public String getName(@NotNull Object object) {
        if (object instanceof Enum<?> constant) return constant.name();
        try {
            Field[] field = this.fields.get(object.getClass());
            if (field.length == 0) return null;
            Object value = field[0].get(object);
            String id = (value instanceof Enum<?> constant) ? constant.name() : String.valueOf(value);
            return ((value != null) && VALID_ID.matcher(id).matches() && !UUID.matcher(id).matches()) ? id : null;
        } catch (Exception | LinkageError ex) {
            return null;
        }
    }

    @Nullable
    private static Field findField(@NotNull Class<?> type) {
        Field best = null;
        int bestRank = FIELD_NAMES.size();
        try {
            for (Class<?> c = type; (c != null) && !c.getName().startsWith("java."); c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    int rank = FIELD_NAMES.indexOf(field.getName());
                    if ((rank < 0) || (rank >= bestRank) || Modifier.isStatic(field.getModifiers()) || !isIdType(field.getType()) || !field.trySetAccessible()) continue;
                    best = field;
                    bestRank = rank;
                }
            }
        } catch (Exception | LinkageError ex) {
            // The class uses something of a mod that isn't installed
            return null;
        }
        return best;
    }

    private static boolean isIdType(@NotNull Class<?> type) {
        return (type == String.class) || type.isEnum() || type.getName().equals(IDENTIFIER_CLASS);
    }

}
