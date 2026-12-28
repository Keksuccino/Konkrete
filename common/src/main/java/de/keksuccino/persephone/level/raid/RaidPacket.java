package de.keksuccino.persephone.level.raid;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Tells a client about a {@link RaidEvent}.
 */
@ApiStatus.Internal
public record RaidPacket(@Nullable RaidEvent.Type type, int raidId, int totalWaves, int currentWave, @Nullable List<RaiderEntry> raiders, boolean victory) {

    @NotNull
    static RaidPacket of(@NotNull RaidEvent event) {
        RaidSnapshot raid = event.raid();
        if (raid == null) return new RaidPacket(event.type(), event.raidId(), 0, 0, null, event.victory());
        List<RaiderEntry> raiders = raid.raiders().stream().map(raider -> new RaiderEntry(raider.type().toString(), raider.uuid())).toList();
        return new RaidPacket(event.type(), event.raidId(), raid.totalWaves(), raid.currentWave(), raiders, event.victory());
    }

    /**
     * @return NULL if this version doesn't know the type of the event.
     */
    @Nullable
    RaidEvent toEvent() {
        if (this.type == null) return null;
        return new RaidEvent(this.type, this.raidId, this.type.hasSnapshot() ? new RaidSnapshot(this.totalWaves, this.currentWave, this.readRaiders()) : null, this.victory);
    }

    @NotNull
    private List<RaidSnapshot.Raider> readRaiders() {
        if (this.raiders == null) return List.of();
        List<RaidSnapshot.Raider> result = new ArrayList<>(this.raiders.size());
        for (RaiderEntry entry : this.raiders) {
            if ((entry == null) || (entry.type == null) || (entry.uuid == null)) continue;
            Identifier type = Identifier.tryParse(entry.type);
            if (type != null) result.add(new RaidSnapshot.Raider(type, entry.uuid));
        }
        return result;
    }

    record RaiderEntry(@Nullable String type, @Nullable UUID uuid) {
    }

}
