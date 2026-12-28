package de.keksuccino.persephone.options;

import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import org.jetbrains.annotations.NotNull;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.function.Function;

/**
 * Goes through all options in the same way as Minecraft does it for loading and saving {@code options.txt}, which is the only place that knows the names of the options. This also includes options that
 * mods add there.
 *
 * <p>Minecraft's method for this is private and wants an implementation of a private interface. Normal code and mixins can't implement it, so this uses a {@link Proxy}. The names of the interface and the
 * method have to be the ones in {@link Options}, which has a test.</p>
 */
final class OptionTraversal {

    private static final Class<?> FIELD_ACCESS_CLASS;
    private static final Method PROCESS_OPTIONS_METHOD;

    static {
        try {
            FIELD_ACCESS_CLASS = Class.forName(Options.class.getName() + "$FieldAccess", false, Options.class.getClassLoader());
            PROCESS_OPTIONS_METHOD = Options.class.getDeclaredMethod("processOptions", FIELD_ACCESS_CLASS);
            PROCESS_OPTIONS_METHOD.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Failed to find the method that processes Minecraft's options", ex);
        }
    }

    private OptionTraversal() {
    }

    static void visitAll(@NotNull Options options, @NotNull Visitor visitor) {
        Object fieldAccess = Proxy.newProxyInstance(FIELD_ACCESS_CLASS.getClassLoader(), new Class<?>[]{FIELD_ACCESS_CLASS}, (proxy, method, arguments) -> handleCall(visitor, proxy, method, arguments));
        try {
            PROCESS_OPTIONS_METHOD.invoke(options, fieldAccess);
        } catch (IllegalAccessException | InvocationTargetException ex) {
            throw new IllegalStateException("Failed to process Minecraft's options", ex);
        }
    }

    /**
     * Every method of the interface is called {@code process} and gets the name and the current value of the option. The ones for fields return the value that the field should have from now on.
     */
    @SuppressWarnings("unchecked")
    private static Object handleCall(@NotNull Visitor visitor, @NotNull Object proxy, @NotNull Method method, @NotNull Object[] arguments) {
        if (method.getDeclaringClass() == Object.class) return handleObjectCall(proxy, method, arguments);
        String name = (String) arguments[0];
        Object value = arguments[1];
        if (value instanceof OptionInstance<?> instance) {
            visitor.visitInstance(name, instance);
            return null;
        }
        if (arguments.length == 4) return visitor.visitField(name, value, (Function<String, Object>) arguments[2], (Function<Object, String>) arguments[3]);
        Class<?> type = method.getReturnType();
        if (type == boolean.class) return visitor.visitField(name, (Boolean) value, OptionTraversal::parseBoolean, String::valueOf);
        if (type == int.class) return visitor.visitField(name, (Integer) value, Integer::valueOf, String::valueOf);
        if (type == float.class) return visitor.visitField(name, (Float) value, Float::valueOf, String::valueOf);
        if (type == String.class) return visitor.visitField(name, (String) value, text -> text, text -> text);
        return value;
    }

    private static Object handleObjectCall(@NotNull Object proxy, @NotNull Method method, @NotNull Object[] arguments) {
        return switch (method.getName()) {
            case "equals" -> proxy == arguments[0];
            case "hashCode" -> System.identityHashCode(proxy);
            default -> OptionTraversal.class.getName();
        };
    }

    /**
     * In contrast to {@link Boolean#valueOf(String)}, this doesn't turn every invalid value into FALSE.
     */
    @NotNull
    private static Boolean parseBoolean(@NotNull String text) {
        if (text.equalsIgnoreCase("true")) return true;
        if (text.equalsIgnoreCase("false")) return false;
        throw new IllegalArgumentException("Not a boolean: " + text);
    }

    interface Visitor {

        void visitInstance(@NotNull String name, @NotNull OptionInstance<?> instance);

        /**
         * @param reader turns the text in {@code options.txt} into the value, and fails or returns NULL for invalid ones
         * @param writer turns the value into the text in {@code options.txt}
         * @return The value that the field should have from now on. The old one, if it shouldn't change.
         */
        <T> T visitField(@NotNull String name, T value, @NotNull Function<String, T> reader, @NotNull Function<T, String> writer);

    }

}
