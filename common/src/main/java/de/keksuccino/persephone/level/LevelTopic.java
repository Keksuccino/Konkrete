package de.keksuccino.persephone.level;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The things in a level that only the server knows. It only tells a client about the ones the client asked for, see {@link LevelTopicClient}.
 */
@ApiStatus.Internal
public enum LevelTopic {

    RAIDS,
    STRUCTURES_IN_CHUNK,
    STRUCTURE_BOUNDING_BOXES,
    STRUCTURE_PIECES,
    ENTITY_SPAWNS,
    ENTITY_DEATHS;

    @NotNull
    static LevelTopic of(@NotNull StructurePrecision precision) {
        return switch (precision) {
            case CHUNK -> STRUCTURES_IN_CHUNK;
            case BOUNDING_BOX -> STRUCTURE_BOUNDING_BOXES;
            case PIECE -> STRUCTURE_PIECES;
        };
    }

}
