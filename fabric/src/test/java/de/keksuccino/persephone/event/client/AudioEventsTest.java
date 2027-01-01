package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.audio.MusicTrack;
import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.placeholder.LocalVariables;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class AudioEventsTest {

    private final List<EventType.Listener> listeners = new ArrayList<>();
    private final List<String> happened = new ArrayList<>();
    private final Map<SoundInstance, CompletableFuture<MusicTrack>> tracks = new HashMap<>();
    private final MusicWatcher watcher = new MusicWatcher(this.tracks::get);

    @AfterEach
    void removeListeners() {
        this.listeners.forEach(EventType.Listener::remove);
    }

    // ---------------------------------------- Music ----------------------------------------

    private void listenToMusic() {
        // The other way around, because the order of the listeners must not matter
        this.listeners.add(AudioEvents.MUSIC_STARTED.listen(track -> this.happened.add("+" + track.title())));
        this.listeners.add(AudioEvents.MUSIC_STOPPED.listen(track -> this.happened.add("-" + track.title())));
    }

    private SoundInstance createMusic(CompletableFuture<MusicTrack> track) {
        SoundInstance music = new TestSound(null, Vec3.ZERO);
        this.tracks.put(music, track);
        return music;
    }

    private static MusicTrack createTrack(String title) {
        return new MusicTrack(Identifier.withDefaultNamespace("sounds/music/test.ogg"), title, null, null);
    }

    @Test
    void comparesMusicAfterEveryTick() {
        this.listenToMusic();
        SoundInstance a = this.createMusic(CompletableFuture.completedFuture(createTrack("a")));
        SoundInstance b = this.createMusic(CompletableFuture.completedFuture(createTrack("b")));
        SoundInstance sameAgain = this.createMusic(CompletableFuture.completedFuture(createTrack("b")));
        this.watcher.update(a);
        assertTrue(this.happened.isEmpty(), "Music that already plays is no event");
        this.watcher.update(a);
        this.watcher.update(b);
        this.watcher.update(sameAgain);
        this.watcher.update(null);
        this.watcher.update(null);
        this.watcher.update(a);
        assertEquals(List.of("-a", "+b", "-b", "+b", "-b", "+a"), this.happened);
    }

    @Test
    void slowFilesKeepTheOrder() {
        this.listenToMusic();
        CompletableFuture<MusicTrack> slow = new CompletableFuture<>();
        this.watcher.update(null);
        this.watcher.update(this.createMusic(slow));
        this.watcher.update(this.createMusic(CompletableFuture.completedFuture(createTrack("fast"))));
        this.watcher.update(null);
        assertTrue(this.happened.isEmpty());
        slow.complete(createTrack("slow"));
        this.watcher.update(null);
        assertEquals(List.of("+slow", "-slow", "+fast", "-fast"), this.happened);
    }

    @Test
    void writesMusicVariables() {
        List<LocalVariables> variables = new ArrayList<>();
        this.listeners.add(EventTrigger.of(AudioEvents.MUSIC_STARTED).listen(context -> variables.add(context.getVariables())));
        AudioEvents.MUSIC_STARTED.fire(new MusicTrack(Identifier.parse("minecraft:sounds/music/game/sweden.ogg"), "Sweden", "C418", Duration.ofMillis(229_770L)));
        AudioEvents.MUSIC_STARTED.fire(new MusicTrack(Identifier.parse("mymod:sounds/music/boss.ogg"), null, null, null));
        List<String> names = List.of("track_resource_location", "track_display_name", "track_artist", "track_duration_ms");
        assertEquals(List.of("minecraft:sounds/music/game/sweden.ogg", "Sweden", "C418", "229770"), names.stream().map(variables.getFirst()::get).toList());
        assertEquals(List.of("mymod:sounds/music/boss.ogg", "", "", ""), names.stream().map(variables.getLast()::get).toList());
    }

    // ---------------------------------------- Sounds ----------------------------------------

    @ParameterizedTest
    @CsvSource({ "0, 5, 0, 0", "-5, 0, 0, 90", "0, -5, 0, 180", "5, 0, 0, 270", "5, 0, -90, 0", "5, 0, 630, 0", "0, 0, 45, 0" })
    void directionStartsWhereThePlayerLooks(double x, double z, float yaw, double expected) {
        AudioEvents.WorldSound sound = AudioEvents.createWorldSound(new TestSound(null, new Vec3(x, 80.0D, z)), 100.0F, Vec3.ZERO, Vec3.ZERO, yaw);
        assertNotNull(sound);
        assertEquals(expected, sound.direction(), 1.0E-6D);
    }

    @Test
    void onlyAudibleSoundsWithPositionCount() {
        TestSound sound = new TestSound(null, new Vec3(0.0D, 0.0D, 16.5D));
        assertNull(AudioEvents.createWorldSound(sound, 16.0F, Vec3.ZERO, Vec3.ZERO, 0.0F));
        assertNotNull(AudioEvents.createWorldSound(sound, 16.0F, new Vec3(0.0D, 0.0D, 1.0D), Vec3.ZERO, 0.0F));
        sound.setRelative();
        assertNull(AudioEvents.createWorldSound(sound, 100.0F, Vec3.ZERO, Vec3.ZERO, 0.0F));
        TestSound everywhere = new TestSound(null, Vec3.ZERO);
        everywhere.setAttenuation(SoundInstance.Attenuation.NONE);
        assertNull(AudioEvents.createWorldSound(everywhere, 100.0F, Vec3.ZERO, Vec3.ZERO, 0.0F));
    }

    @Test
    void writesSoundVariables() {
        List<LocalVariables> variables = new ArrayList<>();
        this.listeners.add(EventTrigger.of(AudioEvents.WORLD_SOUND_PLAYED).listen(context -> variables.add(context.getVariables())));
        for (Component subtitle : new Component[] { Component.literal("Creeper hisses"), null }) {
            AudioEvents.WORLD_SOUND_PLAYED.fire(AudioEvents.createWorldSound(new TestSound(subtitle, new Vec3(3.0D, 64.5D, 4.0D)), 16.0F, new Vec3(0.0D, 64.5D, 0.0D), new Vec3(0.0D, 64.5D, 0.0D), 0.0F));
        }
        List<String> names = List.of("sound_event_key", "sound_resource_location", "sound_display_name", "sound_category", "sound_origin_pos_x", "sound_origin_pos_y", "sound_origin_pos_z", "sound_origin_distance_to_player");
        assertEquals(List.of("minecraft:entity.creeper.primed", "minecraft:sounds/random/fuse.ogg", "Creeper hisses", "hostile", "3", "64.5", "4", "5"), names.stream().map(variables.getFirst()::get).toList());
        assertEquals("", variables.getLast().get("sound_display_name"));
    }

    /**
     * Already knows its file, like the sounds that the game starts.
     */
    private static final class TestSound extends AbstractSoundInstance {

        private TestSound(Component subtitle, Vec3 position) {
            super(Identifier.withDefaultNamespace("entity.creeper.primed"), SoundSource.HOSTILE, null);
            this.sound = new Sound(Identifier.withDefaultNamespace("random/fuse"), null, null, 1, Sound.Type.FILE, false, false, 16);
            this.soundEvent = new WeighedSoundEvents(subtitle);
            this.x = position.x();
            this.y = position.y();
            this.z = position.z();
        }

        private void setRelative() {
            this.relative = true;
        }

        private void setAttenuation(SoundInstance.Attenuation attenuation) {
            this.attenuation = attenuation;
        }

    }

}
