package de.keksuccino.persephone.level;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.storage.LevelSummary;
import net.minecraft.world.level.storage.LevelVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Everything the world list of Minecraft knows about a local world, see {@link LocalLevels}.
 *
 * <p>A world is broken if Minecraft can't read its level data, or if it contains symbolic links that aren't allowed. It then has no settings and no version, and the folder name is also its display
 * name.</p>
 *
 * <p>The names of the values in the JSON are part of the API, because the {@code level_save_data} placeholder returns it, and people read values out of it. Values that are NULL are not in the JSON.</p>
 */
public final class LevelInfo {

    private static final Gson GSON = new Gson();

    /** The name of the world folder, which Minecraft calls level ID. */
    @SerializedName("file_name") @NotNull public final String folderName;
    @SerializedName("display_name") @NotNull public final String displayName;
    @SerializedName("requires_manual_conversion") public final boolean requiresManualConversion;
    /** If a game or a server has the world open right now. */
    @SerializedName("locked") public final boolean locked;
    @SerializedName("experimental") public final boolean experimental;
    /** The absolute path of the icon, which doesn't have to exist. */
    @SerializedName("icon_path") @NotNull public final String iconPath;
    /** The ID of the game mode, which is {@code survival}, {@code creative}, {@code adventure} or {@code spectator}. NULL if the world is broken. */
    @SerializedName("game_type") @Nullable public final String gameType;
    /** The ID of the difficulty, which is {@code peaceful}, {@code easy}, {@code normal} or {@code hard}. NULL if the world is broken. */
    @SerializedName("difficulty") @Nullable public final String difficulty;
    /** If cheats are allowed. FALSE if the world is broken. */
    @SerializedName("allow_commands") public final boolean allowCommands;
    /** The same as the {@link #displayName}. Only the JSON needs it, so people can use both names. */
    @SerializedName("settings_level_name") @NotNull private final String levelName;
    /** In milliseconds since 1970, or -1 if unknown. */
    @SerializedName("last_played") public final long lastPlayed;
    /**
     * The number of the format that the world is saved in, which is {@link net.minecraft.world.level.storage.WorldData#ANVIL_VERSION_ID} for all worlds that aren't very old. This is not the data
     * version that changes with every Minecraft version. 0 if the world is broken.
     */
    @SerializedName("level_data_version") public final int levelDataVersion;
    /** The Minecraft version that saved the world the last time. NULL if the world is broken. */
    @SerializedName("minecraft_version_name") @Nullable public final String minecraftVersion;
    /** If the Minecraft version that saved the world the last time was a snapshot. FALSE if the world is broken. */
    @SerializedName("snapshot") public final boolean snapshot;
    @SerializedName("can_edit") public final boolean canEdit;
    @SerializedName("can_recreate") public final boolean canRecreate;
    @SerializedName("can_delete") public final boolean canDelete;

    public LevelInfo(@NotNull LevelSummary summary) {
        this.folderName = summary.getLevelId();
        this.displayName = summary.getLevelName();
        this.requiresManualConversion = summary.requiresManualConversion();
        this.locked = summary.isLocked();
        this.experimental = summary.isExperimental();
        this.iconPath = summary.getIcon().toAbsolutePath().toString();
        // Broken worlds, like the ones with corrupted level data or forbidden symlinks, have neither settings nor a version
        LevelSettings settings = summary.getSettings();
        this.gameType = (settings != null) ? settings.gameType().getSerializedName() : null;
        this.difficulty = (settings != null) ? settings.difficultySettings().difficulty().getSerializedName() : null;
        this.allowCommands = (settings != null) && settings.allowCommands();
        this.levelName = this.displayName;
        this.lastPlayed = summary.getLastPlayed();
        LevelVersion version = summary.levelVersion();
        this.levelDataVersion = (version != null) ? version.levelDataVersion() : 0;
        this.minecraftVersion = (version != null) ? version.minecraftVersionName() : null;
        this.snapshot = (version != null) && version.snapshot();
        this.canEdit = summary.canEdit();
        this.canRecreate = summary.canRecreate();
        this.canDelete = summary.canDelete();
    }

    @NotNull
    public String toJson() {
        return GSON.toJson(this);
    }

}
