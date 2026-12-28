package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Rules for what users, scripts and modpacks can't touch in the directories of a {@link UserPathResolver}, even though the paths are inside of them.
 *
 * <pre>{@code
 * PathProtection protection = PathProtection.MINECRAFT.toBuilder().protect(PathProtection.Access.READ_ONLY, "config/mymod", "options.txt").build();
 * }</pre>
 *
 * <ul>
 *     <li>The rules also cover everything inside of a protected directory. If multiple rules fit, the strictest one counts.</li>
 *     <li>Directories that have something protected in them can't get changed, moved or deleted as a whole. That always includes the directories of the resolver themselves.</li>
 *     <li>Nothing can get the name of a program or script (see {@link FileTypeRules#isProgramName(String)}), and executable files can't get overwritten.</li>
 *     <li>What {@link FileOpener} just opened can't change for a few seconds, because the system could still be busy with opening it.</li>
 *     <li>Neither links nor other spellings of a name (upper and lower case, or dots and spaces at the end on Windows) get around the rules.</li>
 * </ul>
 */
public final class PathProtection {

    /**
     * Protects everything that Minecraft, the mod loaders and the launchers run code from, or keep their settings in. Without that, a modpack could use a file feature of a mod to get any
     * program started with the next launch of the game, and the malware scans of the mod platforms would never see it.
     *
     * <p>Knows the vanilla launcher, CurseForge, ATLauncher, FTB App, GDLauncher, Prism Launcher, MultiMC, Technic, HMCL and PCL2. Files in the {@code mods} directory can still get renamed,
     * which is the usual way to turn off mods.</p>
     */
    public static final PathProtection MINECRAFT = builder()
            // Native libraries of the launchers, the modpack files of Technic (bin), and the caches of the mod loaders, which have copies of the mods they load
            .protect(Access.NONE, "bin", "natives", "natives-*", "*-natives", ".fabric", ".quilt", ".cache")
            // The accounts of the vanilla launcher, with everything someone needs to log in as the user
            .protect(Access.NONE, "launcher_accounts*", "launcher_msa_credentials*")
            // The game itself, its libraries, its logging config (assets) and its Java
            .protect(Access.READ_ONLY, "versions", "libraries", "assets", "runtime", "launcher")
            // Settings of launchers and their instances, which include the Java program and its arguments
            .protect(Access.READ_ONLY, "launcher_*", "minecraftinstance.json", "instance.json", "config.json", "instance.cfg", "mmc-pack.json", "hmclversion.cfg", "pcl")
            // Which server Fabric starts, and the Java arguments of NeoForge servers
            .protect(Access.READ_ONLY, "fabric-server-launcher.properties", "user_jvm_args.txt")
            // HMCL and PCL2 can use the directory of a version as game directory, and the files of the version have the same name as that directory
            .protect(Access.READ_ONLY, "{directory}.json", "{directory}.jar")
            .protect(Access.RENAME_ONLY, "mods")
            .build();

    /** Stands for the name of the directory the rule gets used in. */
    static final String DIRECTORY_NAME = "{directory}";

    final List<Rule> rules;
    final boolean programsAllowed;

    private PathProtection(@NotNull Builder builder) {
        this.rules = List.copyOf(builder.rules);
        this.programsAllowed = builder.programsAllowed;
    }

    /**
     * @return A builder without any rules. Use {@code PathProtection.MINECRAFT.toBuilder()} to start with the ones that nearly every mod needs.
     */
    @NotNull
    public static Builder builder() {
        return new Builder();
    }

    @NotNull
    public Builder toBuilder() {
        Builder builder = new Builder();
        builder.rules.addAll(this.rules);
        builder.programsAllowed = this.programsAllowed;
        return builder;
    }

    /**
     * What is still possible with something protected.
     */
    public enum Access {

        /** Can get read, and everything in the directory can get renamed. Nothing else, so nothing can get added or removed, and the directory itself can't change. */
        RENAME_ONLY,
        /** Can get read, but never changed. */
        READ_ONLY,
        /** Nothing at all, not even reading. */
        NONE

    }

    /**
     * @param names The normalized names of all parts of the path. See {@link Builder#protect(Access, String...)} for what can be in them.
     */
    record Rule(@NotNull List<String> names, @NotNull Access access) {
    }

    public static final class Builder {

        private final List<Rule> rules = new ArrayList<>();
        private boolean programsAllowed = false;

        private Builder() {
        }

        /**
         * @param paths Files and directories, relative to every directory of the resolver, like {@code config/mymod}. They don't have to exist. Every part of the path can have one {@code *} in it,
         *              which stands for any text. <code>{directory}</code> stands for the name of the resolver's directory.
         */
        @NotNull
        public Builder protect(@NotNull Access access, @NotNull String... paths) {
            for (String path : paths) {
                List<String> names = new ArrayList<>();
                for (String name : PathUtils.normalizeSeparators(path).split("/")) {
                    String normalizedName = FileTypeRules.normalizeName(name);
                    if (normalizedName.isEmpty() || (normalizedName.indexOf('*') != normalizedName.lastIndexOf('*'))) throw new IllegalArgumentException("Not a path that can get protected: " + path);
                    names.add(normalizedName);
                }
                this.rules.add(new Rule(List.copyOf(names), access));
            }
            return this;
        }

        /**
         * Allows creating programs and scripts and overwriting executable files. Only do that for features that really need it.
         */
        @NotNull
        public Builder allowPrograms() {
            this.programsAllowed = true;
            return this;
        }

        @NotNull
        public PathProtection build() {
            return new PathProtection(this);
        }

    }

}
