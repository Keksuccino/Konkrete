package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.audio.MusicTrack;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Events about music and sounds.
 */
public final class AudioEvents {

    private static final Parameter TRACK_FILE = SharedVariables.builder("track_resource_location", ParameterType.TEXT).example("minecraft:sounds/music/game/sweden.ogg").build();
    private static final Parameter TRACK_TITLE = SharedVariables.builder("track_display_name", ParameterType.TEXT).example("Sweden").optional().build();
    private static final Parameter TRACK_ARTIST = SharedVariables.builder("track_artist", ParameterType.TEXT).example("C418").optional().build();
    private static final Parameter TRACK_DURATION = SharedVariables.builder("track_duration_ms", ParameterType.INTEGER).example("229770").optional().build();
    private static final Parameter SOUND_CATEGORY = Parameter.builder("sound_category", ParameterType.CHOICE).options(Arrays.stream(SoundSource.values()).map(SoundSource::getName).toArray(String[]::new)).build();

    // Has to be above the events that use it
    private static final SharedSource MUSIC = new SharedSource(MusicWatcher::start);

    /**
     * Minecraft started to play a track of its background music, in a menu or in a world. Music discs are no background music, they are {@linkplain #WORLD_SOUND_PLAYED sounds of the world}.
     *
     * <p>Also happens if the music volume is turned down completely, because the game still plays the track then, and players can turn it up again at any time.</p>
     */
    public static final EventType<MusicTrack> MUSIC_STARTED = musicBuilder("music_track_started").build();

    /**
     * A track of the background music ended, or something stopped it, for example because the player left the world. If another track replaces it, this happens before {@link #MUSIC_STARTED}.
     */
    public static final EventType<MusicTrack> MUSIC_STOPPED = musicBuilder("music_track_stopped").build();

    /**
     * A sound with a position in the world started, and the player is close enough to hear it. Like for the subtitles of the game, it doesn't matter how loud the player has set the category of the sound.
     *
     * <p>This happens a lot, often multiple times per tick, so listeners have to be fast. Sounds that loop only count when they start. Music, sounds of menus and the ambience of biomes have no position, so they never count.</p>
     */
    public static final EventType<WorldSound> WORLD_SOUND_PLAYED = ClientEvents.<WorldSound>builder("world_sound_played", Category.AUDIO, Availability.WORLD)
            .variable(Parameter.builder("sound_event_key", ParameterType.TEXT).example("minecraft:entity.creeper.primed").build(), sound -> sound.event().toString())
            .variable(Parameter.builder("sound_resource_location", ParameterType.TEXT).example("minecraft:sounds/random/fuse.ogg").build(), sound -> sound.file().toString())
            .variable(Parameter.builder("sound_display_name", ParameterType.TEXT).example("Creeper hisses").optional().build(), WorldSound::subtitle)
            .variable(SOUND_CATEGORY, sound -> sound.category().getName())
            .variable(Parameter.builder("sound_origin_pos_x", ParameterType.DECIMAL).example("120.5").build(), sound -> ParameterSyntax.write(sound.position().x()))
            .variable(Parameter.builder("sound_origin_pos_y", ParameterType.DECIMAL).example("64").build(), sound -> ParameterSyntax.write(sound.position().y()))
            .variable(Parameter.builder("sound_origin_pos_z", ParameterType.DECIMAL).example("-34.5").build(), sound -> ParameterSyntax.write(sound.position().z()))
            .variable(Parameter.builder("sound_origin_distance_to_player", ParameterType.DECIMAL).example("4.5").build(), sound -> ParameterSyntax.write(sound.distance()))
            .variable(Parameter.builder("sound_origin_direction_from_player", ParameterType.DECIMAL).example("90").build(), sound -> ParameterSyntax.write(sound.direction()))
            .legacyIdentifiers("world_sound_triggered")
            .build();

    private AudioEvents() {
    }

    static void registerAll() {
        ClientEvents.register(MUSIC_STARTED, MUSIC_STOPPED, WORLD_SOUND_PLAYED);
    }

    @NotNull
    private static EventType.Builder<MusicTrack> musicBuilder(@NotNull String id) {
        return ClientEvents.<MusicTrack>builder(id, Category.AUDIO, Availability.EVERYWHERE)
                .variable(TRACK_FILE, track -> track.file().toString())
                .variable(TRACK_TITLE, MusicTrack::title)
                .variable(TRACK_ARTIST, MusicTrack::artist)
                .variable(TRACK_DURATION, track -> (track.duration() != null) ? ParameterSyntax.write(track.duration().toMillis()) : "")
                .source(MUSIC.forEvent());
    }

    /**
     * Gets called by the game for every single sound, never call this yourself.
     *
     * @param sound Already knows its file.
     * @param range How many blocks away people can hear it.
     */
    @ApiStatus.Internal
    public static void onSoundStarted(@NotNull SoundInstance sound, float range) {
        if (!WORLD_SOUND_PLAYED.hasListeners()) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        Entity camera = minecraft.getCameraEntity();
        if ((player == null) || (camera == null)) return;
        WorldSound worldSound = createWorldSound(sound, range, camera.getEyePosition(), player.position(), player.getYRot());
        // Listeners can start other sounds or leave the world, so they have to wait until the sound engine is done with all of its sounds
        if (worldSound != null) EndOfTick.fire(WORLD_SOUND_PLAYED, worldSound);
    }

    /**
     * @param ears Where the player hears from, which is somewhere else while they spectate an entity.
     * @return NULL if the sound has no position in the world, or if it's too far away.
     */
    @Nullable
    static WorldSound createWorldSound(@NotNull SoundInstance sound, float range, @NotNull Vec3 ears, @NotNull Vec3 playerPos, float playerYaw) {
        if (sound.isRelative() || (sound.getAttenuation() == SoundInstance.Attenuation.NONE)) return null;
        Vec3 position = new Vec3(sound.getX(), sound.getY(), sound.getZ());
        if (!ears.closerThan(position, range)) return null;
        Component subtitle = sound.getSoundEvent().getSubtitle();
        return new WorldSound(sound.getIdentifier(), sound.getSound().getPath(), sound.getSource(), (subtitle != null) ? subtitle.getString() : null, position, playerPos.distanceTo(position), getDirection(position, playerPos, playerYaw));
    }

    private static double getDirection(@NotNull Vec3 position, @NotNull Vec3 playerPos, float playerYaw) {
        double x = position.x() - playerPos.x();
        double z = position.z() - playerPos.z();
        // Own sounds, like steps, are exactly where the player is
        if (((x * x) + (z * z)) < 1.0E-12D) return 0.0D;
        return MathUtils.normalizeDegrees(Math.toDegrees(Math.atan2(z, x)) - 90.0D - playerYaw);
    }

    /**
     * @param event The ID of the sound event, like {@code minecraft:entity.creeper.primed}. The best way to find out which sound it is.
     * @param file The sound file, like {@code minecraft:sounds/random/fuse.ogg}. Most sound events have multiple files, and the game picks a random one every time.
     * @param subtitle What the subtitles of the game show for the sound, in the language that the game had at that moment. NULL if it has none.
     * @param position Where the sound started. It can move after that, like the one of a minecart.
     * @param distance How many blocks the sound was away from the player.
     * @param direction Where the sound came from, seen from where the player looked. 0 is the front, 90 the right side, 180 behind the player and 270 the left side. Sounds right at the player have 0.
     */
    public record WorldSound(@NotNull Identifier event, @NotNull Identifier file, @NotNull SoundSource category, @Nullable String subtitle, @NotNull Vec3 position, double distance, double direction) {
    }

}
