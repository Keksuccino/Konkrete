package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * The uniforms that every shader has without declaring them. Their Javadoc for authors of shaders is in {@link GlslEnvironment}.
 *
 * <p>They are always at the start of the uniform buffer and in this order, so every one of them has the same position in all shaders. The positions get calculated once from the types.
 * Changing the order changes nothing for shaders. The write methods have to match the types, because nothing checks that.</p>
 *
 * <p><b>Never change or remove a name, a type or the format of a value.</b> They are part of every shader that people write, so that would break their shaders. This also goes for everything that looks
 * strange or useless: {@link #AREA_OFFSET} and {@link #AREA_POSITION} are the same, {@link #UNIX_TIME_MILLISECONDS} is also the last number of {@link #TIME_PARTS}, {@link #CHAR_EVENT} only uses the first
 * of its four numbers, and the month in {@link #DATE} goes from 1 to 12, although it starts with 0 on Shadertoy. It's the same for {@code mcUv_Persephone}, which comes from {@link GlslTranslator}.</p>
 */
enum GlslBuiltIn {

    /** The part of the render target that gets drawn, in pixels from the bottom left. Smaller than the area if something cuts it. */
    RENDER_AREA(Scope.INTERNAL, "vec4", "RenderArea"),
    RENDER_TARGET_SIZE(Scope.INTERNAL, "vec2", "RenderTargetSize"),
    RESOLUTION(Scope.SHADERTOY, "vec3", "iResolution"),
    TIME(Scope.SHADERTOY, "float", "iTime"),
    TIME_DELTA(Scope.SHADERTOY, "float", "iTimeDelta"),
    FRAME_RATE(Scope.SHADERTOY, "float", "iFrameRate"),
    FRAME(Scope.SHADERTOY, "int", "iFrame"),
    SHADERTOY_MOUSE(Scope.SHADERTOY, "vec4", "iMouse"),
    DATE(Scope.SHADERTOY, "vec4", "iDate"),
    SAMPLE_RATE(Scope.SHADERTOY, "float", "iSampleRate"),
    CHANNEL_TIME(Scope.SHADERTOY, "float", "iChannelTime", 4),
    CHANNEL_RESOLUTION(Scope.SHADERTOY, "vec3", "iChannelResolution", 4),
    AREA_OFFSET(Scope.PREFIXED, "vec2", "AreaOffset"),
    AREA_SIZE(Scope.PREFIXED, "vec2", "AreaSize"),
    AREA_POSITION(Scope.PREFIXED, "vec2", "AreaPosition"),
    AREA_TOP_LEFT(Scope.PREFIXED, "vec2", "AreaTopLeft"),
    SCREEN_SIZE(Scope.PREFIXED, "vec2", "ScreenSize"),
    GUI_SCALE(Scope.PREFIXED, "float", "GuiScale"),
    MOUSE(Scope.PREFIXED, "vec4", "Mouse"),
    MOUSE_DELTA(Scope.PREFIXED, "vec2", "MouseDelta"),
    MOUSE_BUTTONS(Scope.PREFIXED, "ivec4", "MouseButtons"),
    MOUSE_CLICK_COUNT(Scope.PREFIXED, "ivec4", "MouseClickCount"),
    MOUSE_RELEASE_COUNT(Scope.PREFIXED, "ivec4", "MouseReleaseCount"),
    MOUSE_SCROLL(Scope.PREFIXED, "vec2", "MouseScroll"),
    MOUSE_SCROLL_TOTAL(Scope.PREFIXED, "vec2", "MouseScrollTotal"),
    KEY_EVENT(Scope.PREFIXED, "ivec4", "KeyEvent"),
    KEY_EVENT_COUNT(Scope.PREFIXED, "int", "KeyEventCount"),
    CHAR_EVENT(Scope.PREFIXED, "ivec4", "CharEvent"),
    CHAR_EVENT_COUNT(Scope.PREFIXED, "int", "CharEventCount"),
    DATE_PARTS(Scope.PREFIXED, "ivec4", "DateParts"),
    TIME_PARTS(Scope.PREFIXED, "ivec4", "TimeParts"),
    DAY_OF_YEAR(Scope.PREFIXED, "int", "DayOfYear"),
    WEEK_OF_YEAR(Scope.PREFIXED, "int", "WeekOfYear"),
    UNIX_TIME_SECONDS(Scope.PREFIXED, "int", "UnixTimeSeconds"),
    UNIX_TIME_MILLISECONDS(Scope.PREFIXED, "int", "UnixTimeMilliseconds"),
    PARTIAL_TICK(Scope.PREFIXED, "float", "PartialTick"),
    GAME_DELTA_TICKS(Scope.PREFIXED, "float", "GameDeltaTicks"),
    REALTIME_DELTA_TICKS(Scope.PREFIXED, "float", "RealtimeDeltaTicks"),
    IN_WORLD(Scope.PREFIXED, "int", "InWorld"),
    IS_PAUSED(Scope.PREFIXED, "int", "IsPaused"),
    OPACITY(Scope.PREFIXED, "float", "Opacity");

    private static final int END;

    static {
        int end = 0;
        for (GlslBuiltIn builtIn : values()) {
            GlslUniform uniform = new GlslUniform(builtIn.type, builtIn.name, builtIn.arrayLength, end);
            builtIn.offset = uniform.getOffset();
            end = (int)uniform.getEnd();
        }
        END = end;
    }

    private final Scope scope;
    private final String type;
    private final String name;
    private final int arrayLength;
    private int offset;

    GlslBuiltIn(@NotNull Scope scope, @NotNull String type, @NotNull String name) {
        this(scope, type, name, 0);
    }

    GlslBuiltIn(@NotNull Scope scope, @NotNull String type, @NotNull String name, int arrayLength) {
        this.scope = scope;
        this.type = type;
        this.name = name;
        this.arrayLength = arrayLength;
    }

    /**
     * The first byte behind all built-in uniforms.
     */
    static int getEnd() {
        return END;
    }

    /**
     * True if only the renderer uses it. Shaders are not allowed to declare it themselves then.
     */
    boolean isInternal() {
        return this.scope == Scope.INTERNAL;
    }

    @NotNull
    String getName(@NotNull String prefix, @NotNull String owner) {
        return switch (this.scope) {
            case INTERNAL -> prefix + this.name + "_" + owner;
            case SHADERTOY -> this.name;
            case PREFIXED -> prefix + this.name;
        };
    }

    @NotNull
    GlslUniform createUniform(@NotNull String prefix, @NotNull String owner) {
        return new GlslUniform(this.type, this.getName(prefix, owner), this.arrayLength, this.offset);
    }

    void put(@NotNull ByteBuffer target, float value) {
        target.putFloat(this.offset, value);
    }

    void put(@NotNull ByteBuffer target, float x, float y) {
        target.putFloat(this.offset, x);
        target.putFloat(this.offset + 4, y);
    }

    void put(@NotNull ByteBuffer target, float x, float y, float z) {
        this.put(target, x, y);
        target.putFloat(this.offset + 8, z);
    }

    void put(@NotNull ByteBuffer target, float x, float y, float z, float w) {
        this.put(target, x, y, z);
        target.putFloat(this.offset + 12, w);
    }

    // These have an own name, because Java would pick them for whole numbers that belong into a float

    void putInt(@NotNull ByteBuffer target, int value) {
        target.putInt(this.offset, value);
    }

    void putInt(@NotNull ByteBuffer target, int x, int y, int z, int w) {
        target.putInt(this.offset, x);
        target.putInt(this.offset + 4, y);
        target.putInt(this.offset + 8, z);
        target.putInt(this.offset + 12, w);
    }

    // The elements of arrays always have 16 bytes

    void putElement(@NotNull ByteBuffer target, int index, float value) {
        target.putFloat(this.offset + (index * 16), value);
    }

    void putElement(@NotNull ByteBuffer target, int index, float x, float y, float z) {
        int position = this.offset + (index * 16);
        target.putFloat(position, x);
        target.putFloat(position + 4, y);
        target.putFloat(position + 8, z);
    }

    private enum Scope {
        /** The name gets the prefix and the owner of the environment. */
        INTERNAL,
        /** The name is the same in every environment. */
        SHADERTOY,
        /** The name gets the prefix of the environment. */
        PREFIXED
    }

}
