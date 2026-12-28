package de.keksuccino.persephone.rendering;

import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Makes render pipelines of mods work before Minecraft loaded its resources for the first time, for example in the loading screen. Gets set up by a mixin, so nothing has to call this.
 *
 * <p>Until the {@link ShaderManager} is done with its first reload, {@link RenderSystem#getCompiledPipeline} uses a fallback, which only finds the shaders of vanilla.
 * With this source, it also finds the shaders and includes of every mod, as long as they are in the namespace of the mod and not in the one of Minecraft, like {@code assets/mymod/shaders/core/my_shader.fsh}.</p>
 */
@ApiStatus.Internal
public final class FallbackShaderSource implements ShaderSource {

    private static final Logger LOGGER = LogManager.getLogger();

    private final ShaderSource vanillaSource;
    private final Supplier<? extends ResourceProvider> resources;
    // The compiler doesn't copy includes, so they have to exist until this source gets closed
    private final Map<Identifier, CachedIncludeSource> includes = new ConcurrentHashMap<>();

    /**
     * @param resources gets asked every time, because the resources of the client don't exist yet when the source gets created
     */
    public FallbackShaderSource(@NotNull ShaderSource vanillaSource, @NotNull Supplier<? extends ResourceProvider> resources) {
        this.vanillaSource = Objects.requireNonNull(vanillaSource);
        this.resources = Objects.requireNonNull(resources);
    }

    @NotNull
    public static FallbackShaderSource forClient(@NotNull ShaderSource vanillaSource) {
        return new FallbackShaderSource(vanillaSource, () -> Minecraft.getInstance().getResourceManager());
    }

    @Override
    @Nullable
    public String getShader(@NotNull Identifier id, @NotNull ShaderType type) {
        if (isVanilla(id)) return this.vanillaSource.getShader(id, type);
        return this.read(new FileToIdConverter(ShaderManager.SHADER_PATH, type.getExtension()).idToFile(id));
    }

    @Override
    @Nullable
    public CachedIncludeSource getInclude(@NotNull Identifier id) {
        if (isVanilla(id)) return this.vanillaSource.getInclude(id);
        return this.includes.computeIfAbsent(id, include -> {
            String content = this.read(include.withPrefix(ShaderManager.SHADER_INCLUDE_PATH));
            return (content != null) ? CachedIncludeSource.create(include, content) : null;
        });
    }

    @Override
    public void close() {
        this.includes.values().forEach(CachedIncludeSource::close);
        this.includes.clear();
        this.vanillaSource.close();
    }

    private static boolean isVanilla(@NotNull Identifier id) {
        return Identifier.DEFAULT_NAMESPACE.equals(id.getNamespace());
    }

    @Nullable
    private String read(@NotNull Identifier file) {
        Optional<Resource> resource = this.resources.get().getResource(file);
        if (resource.isEmpty()) {
            LOGGER.error("[PERSEPHONE] Couldn't find a shader: {}", file);
            return null;
        }
        try {
            return resource.get().readAllAsString();
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Couldn't read a shader: {}", file, ex);
            return null;
        }
    }

}
