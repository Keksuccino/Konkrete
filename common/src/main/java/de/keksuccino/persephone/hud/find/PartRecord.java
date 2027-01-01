package de.keksuccino.persephone.hud.find;

import com.google.gson.annotations.SerializedName;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Set;
import java.util.TreeSet;

/**
 * A part, and what it is in the code of its mod. This is everything that is needed to find it again after a restart.
 */
final class PartRecord {

    final Kind kind;
    /** See {@link Kind}. Only {@link Kind#METHODS} can have more than one. */
    final Set<String> keys;
    final String id;
    /** What this belongs to. Only NULL for {@link Kind#HOST}. */
    @Nullable
    PartRecord parent;

    /** The version of the mod that had this part for the last time. If it's another one than the current version, nobody knows if the part still exists. */
    String version;

    PartRecord(@NotNull Kind kind, @NotNull Set<String> keys, @NotNull String id, @Nullable PartRecord parent, @NotNull String version) {
        this.kind = kind;
        this.keys = new TreeSet<>(keys);
        this.id = id;
        this.parent = parent;
        this.version = version;
    }

    /**
     * What a part is in the code, which also tells what its keys are.
     */
    enum Kind {

        /** Everything that the mod draws at one place. The key is {@link CodePath#host()}, or nothing if there is none. */
        @SerializedName("host")
        HOST,
        /** An object that the mod gave an ID, which is the key. */
        @SerializedName("object")
        OBJECT,
        /** An object without an ID. The key is its class, so there is only one of them. */
        @SerializedName("class")
        CLASS,
        /** Methods that draw something on their own, see {@link AreaSplitter}. The keys are the paths to these methods. */
        @SerializedName("methods")
        METHODS

    }

}
