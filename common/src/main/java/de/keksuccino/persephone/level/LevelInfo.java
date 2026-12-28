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
 * <p>The names and the order of the values in the JSON are part of the API, because texts of users can read values out of it. Values that are NULL are not in the JSON.</p>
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
    /** NULL if the world is broken. */
    @SerializedName("game_type") @Nullable public final String gameType;
    /** NULL if the world is broken. */
    @SerializedName("difficulty") @Nullable public final String difficulty;
    @SerializedName("allow_commands") public final boolean allowCommands;
    /** The name in the settings of the world, or the display name if there is none. */
    @SerializedName("settings_level_name") @NotNull public final String levelName;
    /** In milliseconds since 1970, or -1 if unknown. */
    @SerializedName("last_played") public final long lastPlayed;
    @SerializedName("level_data_version") public final int levelDataVersion;
    /** The Minecraft version that saved the world the last time. NULL if the world is broken. */
    @SerializedName("minecraft_version_name") @Nullable public final String minecraftVersion;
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
        this.levelName = ((settings == null) || settings.levelName().isEmpty()) ? this.displayName : settings.levelName();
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
