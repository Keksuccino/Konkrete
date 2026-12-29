package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Everything the code of a shader can use without declaring it. Shaders are allowed to declare these uniforms anyway, but only with the same type.
 *
 * <p><b>Like on Shadertoy:</b> {@code iResolution}, {@code iTime}, {@code iTimeDelta}, {@code iFrame}, {@code iFrameRate}, {@code iMouse}, {@code iDate}, {@code iSampleRate},
 * {@code iChannelTime}, {@code iChannelResolution} and the samplers {@code iChannel0} to {@code iChannel3}. {@code iResolution} is the size of the area the shader gets rendered into.
 * The month in {@code iDate} goes from 1 to 12, on Shadertoy it starts with 0.</p>
 *
 * <p><b>With a prefix</b>, which is {@code mc} in the {@link #DEFAULT} environment. All positions and sizes are pixels of the window and start at the bottom left, if nothing else is mentioned:</p>
 *
 * <ul>
 * <li>{@code vec2 mcAreaSize}, {@code vec2 mcAreaPosition} (also called {@code mcAreaOffset}), {@code vec2 mcAreaTopLeft} (from the top left), {@code vec2 mcScreenSize}, {@code float mcGuiScale}</li>
 * <li>{@code vec4 mcMouse}: the position in the area in xy, and from 0 to 1 in zw. Can be outside of the area.</li>
 * <li>{@code vec2 mcMouseDelta}, {@code vec2 mcMouseScroll}: how much it changed since the last frame. {@code vec2 mcMouseScrollTotal}: everything that got scrolled so far.</li>
 * <li>{@code ivec4 mcMouseButtons}, {@code ivec4 mcMouseClickCount}, {@code ivec4 mcMouseReleaseCount}: for the left, right, middle and 4th button, 1 if it's pressed right now</li>
 * <li>{@code ivec4 mcKeyEvent}: the last key, its keycode (see {@link de.keksuccino.persephone.input.KeyInput} for the difference), its modifiers and what happened (0 = released, 1 = pressed,
 * 2 = repeated). Key and keycode are -1 before the first event. {@code int mcKeyEventCount}</li>
 * <li>{@code ivec4 mcCharEvent}: the last typed character in x, -1 before the first one. The other numbers are always 0. {@code int mcCharEventCount}</li>
 * <li>{@code ivec4 mcDateParts} (year, month from 1 to 12, day, day of the week), {@code ivec4 mcTimeParts} (hour, minute, second, millisecond), {@code int mcDayOfYear}, {@code int mcWeekOfYear},
 * {@code int mcUnixTimeSeconds}, {@code int mcUnixTimeMilliseconds} (only the milliseconds of the current second, the same as in {@code mcTimeParts})</li>
 * <li>{@code float mcPartialTick}, {@code float mcGameDeltaTicks}, {@code float mcRealtimeDeltaTicks}, {@code int mcInWorld}, {@code int mcIsPaused}</li>
 * <li>{@code float mcOpacity}: Shaders with a {@code main} have to multiply their alpha with it, for shaders with a {@code mainImage} this happens on its own.</li>
 * </ul>
 *
 * <p>Shaders with a {@code main} also get {@code vec2 mcUv_Persephone}, which goes from 0 to 1 over the area. The second part of its name is the owner of the environment.</p>
 *
 * <p>A mod that lets its users write shaders should use its own prefix and never change it, because it's part of their shaders:</p>
 *
 * <pre>{@code
 * static final GlslEnvironment ENVIRONMENT = GlslEnvironment.builder("my", "MyMod").uniform("float", "myHealth").build();
 * }</pre>
 */
public final class GlslEnvironment {

    public static final GlslEnvironment DEFAULT = builder("mc", "Persephone").build();

    private final String prefix;
    private final String owner;
    private final Map<String, GlslUniform> uniforms;
    private final List<GlslUniform> ownUniforms;
    private final int uniformsEnd;
    private final String uniformsCode;

    private GlslEnvironment(@NotNull Builder builder) {
        this.prefix = builder.prefix;
        this.owner = builder.owner;
        this.uniforms = new LinkedHashMap<>(builder.uniforms);
        this.ownUniforms = List.copyOf(builder.ownUniforms);
        this.uniformsEnd = builder.uniformsEnd;
        StringBuilder code = new StringBuilder();
        for (GlslUniform uniform : this.uniforms.values()) {
            code.append("    ").append(uniform.toCode()).append('\n');
        }
        this.uniformsCode = code.toString();
    }

    /**
     * @param prefix The start of the names of all uniforms that Shadertoy doesn't have. Only letters and numbers.
     * @param owner The end of all names that could otherwise clash with names in shaders. Use the name of your mod. Only letters and numbers.
     */
    @NotNull
    public static Builder builder(@NotNull String prefix, @NotNull String owner) {
        return new Builder(prefix, owner);
    }

    @NotNull
    public String getPrefix() {
        return this.prefix;
    }

    @NotNull
    public String getOwner() {
        return this.owner;
    }

    /**
     * Returns the name of something the renderer adds to shaders that is no uniform.
     */
    @NotNull
    String getInternalName(@NotNull String name) {
        return this.prefix + name + "_" + this.owner;
    }

    @NotNull
    String getUniformBlockName() {
        return this.owner + "Uniforms";
    }

    @NotNull
    String getName(@NotNull GlslBuiltIn builtIn) {
        return builtIn.getName(this.prefix, this.owner);
    }

    @Nullable
    GlslUniform getUniform(@NotNull String name) {
        return this.uniforms.get(name);
    }

    /**
     * The uniforms that got added with {@link Builder#uniform(String, String)}.
     */
    @NotNull
    List<GlslUniform> getOwnUniforms() {
        return this.ownUniforms;
    }

    /**
     * The first byte behind all uniforms.
     */
    int getUniformsEnd() {
        return this.uniformsEnd;
    }

    /**
     * The declarations of all uniforms, one per line.
     */
    @NotNull
    String getUniformsCode() {
        return this.uniformsCode;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        return (other instanceof GlslEnvironment environment) && this.prefix.equals(environment.prefix) && this.owner.equals(environment.owner) && this.uniformsCode.equals(environment.uniformsCode);
    }

    @Override
    public int hashCode() {
        return this.uniformsCode.hashCode();
    }

    public static final class Builder {

        private static final Pattern NAME_PART_PATTERN = Pattern.compile("[A-Za-z][A-Za-z0-9]*");
        private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

        private final String prefix;
        private final String owner;
        private final Map<String, GlslUniform> uniforms = new LinkedHashMap<>();
        private final List<GlslUniform> ownUniforms = new ArrayList<>();
        private int uniformsEnd = GlslBuiltIn.getEnd();

        private Builder(@NotNull String prefix, @NotNull String owner) {
            if (!NAME_PART_PATTERN.matcher(prefix).matches() || !NAME_PART_PATTERN.matcher(owner).matches()) {
                throw new IllegalArgumentException("The prefix and the owner can only contain letters and numbers: " + prefix + ", " + owner);
            }
            this.prefix = prefix;
            this.owner = owner;
            for (GlslBuiltIn builtIn : GlslBuiltIn.values()) {
                GlslUniform uniform = builtIn.createUniform(prefix, owner);
                this.uniforms.put(uniform.getName(), uniform);
            }
        }

        /**
         * Adds a uniform that shaders can use without declaring it. It gets its value like all uniforms from the code of a shader, see {@link GlslShader#setUniform} and {@link GlslUniformSource}.
         *
         * @param type A GLSL type like {@code float}, {@code ivec2}, {@code bool} or {@code mat4}.
         * @throws IllegalArgumentException If the type is not supported or the name is invalid or already used.
         */
        @NotNull
        public Builder uniform(@NotNull String type, @NotNull String name) {
            if (!NAME_PATTERN.matcher(name).matches()) throw new IllegalArgumentException("Invalid name for a uniform: " + name);
            if (this.uniforms.containsKey(name)) throw new IllegalArgumentException("There is already a uniform with the name " + name);
            GlslUniform uniform = new GlslUniform(type, name, 0, this.uniformsEnd);
            this.uniforms.put(name, uniform);
            this.ownUniforms.add(uniform);
            this.uniformsEnd = (int)uniform.getEnd();
            return this;
        }

        @NotNull
        public GlslEnvironment build() {
            return new GlslEnvironment(this);
        }

    }

}
