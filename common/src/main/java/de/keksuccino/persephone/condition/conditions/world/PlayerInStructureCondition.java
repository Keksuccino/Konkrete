package de.keksuccino.persephone.condition.conditions.world;

import de.keksuccino.persephone.level.PlayerStructures;
import de.keksuccino.persephone.level.StructurePrecision;
import de.keksuccino.persephone.level.StructureUtils;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * If the player is in a certain structure. On the client, it still counts for one or two seconds after leaving, see {@link PlayerStructures}. Servers always know the exact state.
 */
@ApiStatus.Internal
public final class PlayerInStructureCondition extends ServerDataCondition {

    /** By the option that stands for them. Keeps the order of the enum. */
    private static final Map<String, StructurePrecision> PRECISIONS = new LinkedHashMap<>();

    static {
        for (StructurePrecision precision : StructurePrecision.values()) PRECISIONS.put(ParameterSyntax.write(precision), precision);
    }

    private static final Parameter STRUCTURE = Parameter.builder("structure", ParameterType.LOOKUP).lookup(ParameterLookups.STRUCTURES).defaultValue("minecraft:village_plains").build();
    private static final Parameter PRECISION = Parameter.builder("precision", ParameterType.CHOICE).options(PRECISIONS.keySet().toArray(String[]::new)).defaultValue("chunk").build();

    public PlayerInStructureCondition() {
        super("is_player_in_structure", STRUCTURE, PRECISION);
    }

    @Override
    protected boolean isMetOnServer(@NotNull ParameterValues values, @NotNull ServerLevel level, @NotNull Player player) {
        Identifier structure = getStructure(values);
        StructurePrecision precision = getPrecision(values);
        return (structure != null) && (precision != null) && StructureUtils.isInStructure(level, player.blockPosition(), ResourceKey.create(Registries.STRUCTURE, structure), precision);
    }

    @Override
    protected boolean isMetOnClient(@NotNull ParameterValues values) {
        Identifier structure = getStructure(values);
        StructurePrecision precision = getPrecision(values);
        return (structure != null) && (precision != null) && ClientState.isInStructure(structure, precision);
    }

    @Override
    protected boolean isKnownOnClient(@NotNull ParameterValues values) {
        StructurePrecision precision = getPrecision(values);
        // No answer would help a value that makes no sense
        return (precision == null) || ClientState.areStructuresKnown(precision);
    }

    @Nullable
    private static Identifier getStructure(@NotNull ParameterValues values) {
        return Identifier.tryParse(values.getString(STRUCTURE).strip());
    }

    /**
     * @return NULL if there is no such precision. Only a missing value gets replaced with the default one.
     */
    @Nullable
    private static StructurePrecision getPrecision(@NotNull ParameterValues values) {
        return PRECISIONS.get(values.getValidChoice(PRECISION));
    }

    /**
     * Its own class, so dedicated servers never load classes of the client.
     */
    private static final class ClientState {

        private static boolean isInStructure(@NotNull Identifier structure, @NotNull StructurePrecision precision) {
            return PlayerStructures.of(precision).contains(structure);
        }

        private static boolean areStructuresKnown(@NotNull StructurePrecision precision) {
            return PlayerStructures.of(precision).isKnown();
        }

    }

}
