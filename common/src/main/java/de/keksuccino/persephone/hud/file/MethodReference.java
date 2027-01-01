package de.keksuccino.persephone.hud.file;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Type;
import java.util.StringJoiner;

/**
 * A method in a HUD file, like {@code com.example.ClockHud#render}. That's how IntelliJ copies the reference of a method.
 *
 * @param className with dots, and with a dollar sign before nested classes
 * @param parameters the classes of the parameters with or without their packages, separated by commas. NULL if all methods with this name count.
 */
@ApiStatus.Internal
public record MethodReference(@NotNull String className, @NotNull String method, @Nullable String parameters) {

    private static final String LAMBDA_PREFIX = "lambda$";

    /**
     * @return NULL if the text isn't a method.
     */
    @Nullable
    static MethodReference parse(@NotNull String text) {
        int separator = text.indexOf('#');
        if ((separator <= 0) || (separator == (text.length() - 1))) return null;
        String method = text.substring(separator + 1).replace(" ", "");
        String parameters = null;
        int open = method.indexOf('(');
        if (open >= 0) {
            if (!method.endsWith(")")) return null;
            parameters = method.substring(open + 1, method.length() - 1);
            method = method.substring(0, open);
        }
        return method.isEmpty() ? null : new MethodReference(text.substring(0, separator).trim(), method, parameters);
    }

    boolean isLambda() {
        return this.method.startsWith(LAMBDA_PREFIX);
    }

    /**
     * Returns the same method in a class with another name. IntelliJ writes a dot before the name of a nested class, but Java uses a dollar sign in the real name.
     */
    @NotNull
    MethodReference withClassName(@NotNull String className) {
        return new MethodReference(className, this.method, this.parameters);
    }

    /**
     * Checks the name and the parameters, but not the class.
     */
    public boolean matches(@NotNull String method, @NotNull String descriptor) {
        if (!this.method.equals(method)) return false;
        return (this.parameters == null) || this.parameters.equals(describeParameters(descriptor, true)) || this.parameters.equals(describeParameters(descriptor, false));
    }

    /**
     * Turns the parameters of a descriptor into text, like {@code GuiGraphicsExtractor,int}.
     */
    @NotNull
    static String describeParameters(@NotNull String descriptor, boolean packages) {
        StringJoiner result = new StringJoiner(",");
        for (Type type : Type.getArgumentTypes(descriptor)) {
            String name = type.getClassName().replace('$', '.');
            result.add(packages ? name : name.substring(name.lastIndexOf('.') + 1));
        }
        return result.toString();
    }

    @Override
    @NotNull
    public String toString() {
        return this.className + "#" + this.method + ((this.parameters != null) ? "(" + this.parameters + ")" : "");
    }

}
