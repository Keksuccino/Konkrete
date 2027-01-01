package de.keksuccino.persephone.hud.file;

import de.keksuccino.persephone.hud.trace.TraceInstances;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Something like {@code this.getId()} or {@code arg2.name} in a HUD file. It tells apart the things that one method draws.
 *
 * @param argument 0 for {@code this}, 1 for the first parameter
 * @param steps the fields and methods that come after it. Methods end with {@code ()}.
 */
@ApiStatus.Internal
public record ObjectExpression(@NotNull String text, int argument, @NotNull List<String> steps) implements TraceInstances {

    private static final Pattern SYNTAX = Pattern.compile("(?:this(?=\\.)|arg([1-9][0-9]?))((?:\\.[^.()\\s]+(?:\\(\\))?)*)");
    private static final Pattern FORBIDDEN_IN_ID = Pattern.compile("[^a-z0-9_.:/-]+");
    private static final String METHOD_SUFFIX = "()";

    /**
     * @return NULL if the text isn't an expression.
     */
    @Nullable
    public static ObjectExpression parse(@NotNull String text) {
        Matcher matcher = SYNTAX.matcher(text);
        if (!matcher.matches()) return null;
        String steps = matcher.group(2);
        return new ObjectExpression(text, (matcher.group(1) != null) ? Integer.parseInt(matcher.group(1)) : 0, steps.isEmpty() ? List.of() : List.of(steps.substring(1).split("\\.")));
    }

    static boolean isMethod(@NotNull String step) {
        return step.endsWith(METHOD_SUFFIX);
    }

    @NotNull
    static String toMethod(@NotNull String name) {
        return name + METHOD_SUFFIX;
    }

    @NotNull
    static String getMethodName(@NotNull String step) {
        return step.substring(0, step.length() - METHOD_SUFFIX.length());
    }

    /**
     * Goes through all fields and methods.
     *
     * @param object what {@link #argument()} stands for
     * @return NULL if one of them is NULL, or if something doesn't exist.
     */
    @Nullable
    public Object evaluate(@Nullable Object object) {
        Object value = object;
        try {
            for (String step : this.steps) {
                if (value == null) return null;
                value = isMethod(step) ? call(value, getMethodName(step)) : read(value, step);
            }
            return value;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            // The check of the file already told the developer about everything that can't work
            return null;
        }
    }

    @Override
    @NotNull
    public String getType(@NotNull Object object) {
        return AUTOMATIC.getType(object);
    }

    @Override
    @Nullable
    public String getName(@NotNull Object object) {
        Object value = this.evaluate(object);
        return (value != null) ? makeValidForId(value) : null;
    }

    /**
     * Turns {@code My Clock!} into {@code my_clock_}. Keeps the colon of IDs, see {@link HudFilePart#createId}.
     */
    @Nullable
    private static String makeValidForId(@NotNull Object value) {
        String text = (value instanceof Enum<?> constant) ? constant.name() : String.valueOf(value);
        String id = FORBIDDEN_IN_ID.matcher(text.toLowerCase(Locale.ROOT)).replaceAll("_");
        return id.isEmpty() ? null : id;
    }

    @Nullable
    private static Object call(@NotNull Object object, @NotNull String name) throws ReflectiveOperationException {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.getName().equals(name) && (method.getParameterCount() == 0) && makeAccessible(method)) return method.invoke(object);
            }
        }
        // Only interfaces with default methods are left, and these are public
        return object.getClass().getMethod(name).invoke(object);
    }

    @Nullable
    private static Object read(@NotNull Object object, @NotNull String name) throws ReflectiveOperationException {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) if (field.getName().equals(name) && makeAccessible(field)) return field.get(object);
        }
        throw new NoSuchFieldException(name);
    }

    private static boolean makeAccessible(@NotNull AccessibleObject member) {
        return member.trySetAccessible();
    }

}
