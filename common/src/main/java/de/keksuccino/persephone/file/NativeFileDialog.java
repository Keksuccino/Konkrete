package de.keksuccino.persephone.file;

import de.keksuccino.persephone.file.type.FileTypeGroup;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.threading.ClientExecutor;
import de.keksuccino.persephone.window.OffscreenTestClient;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Pointer;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * The normal file dialogs of the system, for choosing files and directories anywhere on the computer. Only works on the client.
 *
 * <pre>{@code
 * NativeFileDialog.openFile().title(Component.translatable("mymod.choose_image")).filter(Component.translatable("mymod.images"), "png", "jpg").show(result -> {
 *     if (result.file() != null) this.setImage(result.file());
 *     if (result.error() != null) this.showError();
 * });
 * }</pre>
 *
 * <ul>
 *     <li><b>The game keeps running while a dialog is open.</b> So the result can arrive after minutes, and the screen that opened the dialog can be closed then.</li>
 *     <li>Users can open more dialogs in the meantime, so turn off the button until the result is there.</li>
 *     <li>On Linux, it needs a desktop with file dialogs or the program Zenity. So always handle {@link Result#error()} and tell the user that it didn't work.</li>
 *     <li>Test clients never open anything on the screen of the user, so every dialog acts like the user cancelled it there.</li>
 * </ul>
 */
public final class NativeFileDialog {

    private static final Logger LOGGER = LogManager.getLogger();
    /** SDL refuses the whole dialog if an extension has something else in it. */
    private static final Pattern SUPPORTED_EXTENSION = Pattern.compile("[A-Za-z0-9._-]+");
    private static final String ALL_FILES_PATTERN = "*";

    private static final AtomicLong NEXT_ID = new AtomicLong();
    /** Everything SDL still needs, by the number that it gives back to the callback. */
    private static final Map<Long, OpenDialog> OPEN_DIALOGS = new ConcurrentHashMap<>();

    private final int type;
    private final boolean multipleFiles;
    private final List<Filter> filters = new ArrayList<>();
    @Nullable
    private Component title;
    @Nullable
    private Path startPath;

    private NativeFileDialog(int type, boolean multipleFiles) {
        this.type = type;
        this.multipleFiles = multipleFiles;
    }

    /**
     * Lets the user choose one existing file.
     */
    @NotNull
    public static NativeFileDialog openFile() {
        return new NativeFileDialog(SDLDialog.SDL_FILEDIALOG_OPENFILE, false);
    }

    /**
     * Lets the user choose one or more existing files.
     */
    @NotNull
    public static NativeFileDialog openFiles() {
        return new NativeFileDialog(SDLDialog.SDL_FILEDIALOG_OPENFILE, true);
    }

    /**
     * Lets the user choose where to save a file. The dialog asks before the user chooses a file that exists already, so it can get replaced.
     *
     * <p>The chosen file only has an extension if the user typed one or if {@link #startAt(Path)} has one, no matter what the filters are. If you add it with
     * {@link PathUtils#ensureExtension(Path, String)}, check if that file exists, because the user never got asked about replacing that one.</p>
     */
    @NotNull
    public static NativeFileDialog saveFile() {
        return new NativeFileDialog(SDLDialog.SDL_FILEDIALOG_SAVEFILE, false);
    }

    /**
     * Lets the user choose one directory.
     */
    @NotNull
    public static NativeFileDialog openDirectory() {
        return new NativeFileDialog(SDLDialog.SDL_FILEDIALOG_OPENFOLDER, false);
    }

    /**
     * Some systems don't show the title.
     */
    @NotNull
    public NativeFileDialog title(@Nullable Component title) {
        this.title = title;
        return this;
    }

    /**
     * Adds a filter that only shows files with one of these extensions. If there are multiple filters, the user can switch between them, and the first one is active at the start.
     * Users can still find ways to choose other files, so check the result. Doesn't do anything for directories.
     *
     * @param extensions With or without the dot, like {@code png}. The filter shows all files if there are none.
     */
    @NotNull
    public NativeFileDialog filter(@NotNull Component name, @NotNull String... extensions) {
        this.filters.add(new Filter(name, toPattern(List.of(extensions))));
        return this;
    }

    /**
     * Adds a filter that only shows files of these types, with the name of the group. Works like {@link #filter(Component, String...)}.
     *
     * @param types Should only have types that the mod can really load, like {@link de.keksuccino.persephone.file.type.FileCodecs#getGroup()}. Groups like {@link FileTypeGroup#IMAGES} have all known
     *              types, so users could choose files that don't work.
     */
    @NotNull
    public NativeFileDialog filter(@NotNull FileTypeGroup types) {
        this.filters.add(new Filter(types.getDisplayName(), toPattern(types.getExtensions())));
        return this;
    }

    /**
     * Adds a filter that shows all files, so users can also choose files that don't fit to the other filters.
     */
    @NotNull
    public NativeFileDialog allFilesFilter() {
        return this.filter(Component.translatable("persephone.file_dialog.all_files"));
    }

    /**
     * Sets what the dialog shows first. By default, the system decides that.
     *
     * @param path A directory, or a file. When saving, the name of the file is the suggested name, and it doesn't have to exist.
     */
    @NotNull
    public NativeFileDialog startAt(@Nullable Path path) {
        this.startPath = path;
        return this;
    }

    /**
     * Opens the dialog soon after this. Can get called from every thread, and doesn't wait for the user.
     *
     * <p>The game keeps running in the meantime, so the screen can be closed already when the listener gets called. Every call opens a dialog of its own, so turn off the button until then.</p>
     *
     * @param listener Gets called once in the main thread when the dialog is closed, also if the user cancelled it or if it couldn't open. Never gets called if the game exits before that.
     * @throws IllegalStateException If this is a dedicated server.
     */
    public void show(@NotNull Consumer<Result> listener) {
        Objects.requireNonNull(listener);
        if (!Services.PLATFORM.isOnClient()) throw new IllegalStateException("File dialogs only work on the client");
        // Test clients must never open anything on the screen of the user, see TESTING_GUIDELINES.md
        if (OffscreenTestClient.isEnabled()) {
            LOGGER.info("[PERSEPHONE] Off-screen test client mode: Skipped opening a file dialog");
            ClientExecutor.INSTANCE.execute(() -> listener.accept(Result.CANCELLED));
            return;
        }
        // Changing this object after showing the dialog must not have an effect on it
        String titleText = (this.title != null) ? this.title.getString() : null;
        List<Filter> shownFilters = (this.type == SDLDialog.SDL_FILEDIALOG_OPENFOLDER) ? List.of() : List.copyOf(this.filters);
        Path path = this.startPath;
        // SDL can only open dialogs from the main thread
        ClientExecutor.INSTANCE.execute(() -> this.open(titleText, shownFilters, path, listener));
    }

    private void open(@Nullable String titleText, @NotNull List<Filter> shownFilters, @Nullable Path path, @NotNull Consumer<Result> listener) {
        long id = NEXT_ID.incrementAndGet();
        OpenDialog dialog = null;
        try {
            dialog = OpenDialog.create(shownFilters, listener);
            int properties = dialog.properties;
            if (titleText != null) SDLProperties.SDL_SetStringProperty(properties, SDLDialog.SDL_PROP_FILE_DIALOG_TITLE_STRING, titleText);
            if (path != null) SDLProperties.SDL_SetStringProperty(properties, SDLDialog.SDL_PROP_FILE_DIALOG_LOCATION_STRING, toLocation(path, this.type));
            SDLProperties.SDL_SetBooleanProperty(properties, SDLDialog.SDL_PROP_FILE_DIALOG_MANY_BOOLEAN, this.multipleFiles);
            // Without a window, macOS would freeze the game until the dialog is closed
            SDLProperties.SDL_SetPointerProperty(properties, SDLDialog.SDL_PROP_FILE_DIALOG_WINDOW_POINTER, Minecraft.getInstance().getWindow().handle());
            if (dialog.filters != null) {
                SDLProperties.SDL_SetPointerProperty(properties, SDLDialog.SDL_PROP_FILE_DIALOG_FILTERS_POINTER, dialog.filters.address());
                SDLProperties.SDL_SetNumberProperty(properties, SDLDialog.SDL_PROP_FILE_DIALOG_NFILTERS_NUMBER, dialog.filters.remaining());
            }
            OPEN_DIALOGS.put(id, dialog);
            // If something is wrong, SDL calls the callback with an error, maybe even before this returns
            SDLDialog.SDL_ShowFileDialogWithProperties(this.type, CallbackHolder.CALLBACK, id, properties);
        } catch (RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to open a file dialog", ex);
            OPEN_DIALOGS.remove(id);
            if (dialog != null) dialog.free();
            listener.accept(Result.failed(ex.toString()));
        }
    }

    /**
     * SDL can call this from any thread. Exceptions must not get out of here, because they would crash the game.
     */
    private static void onClosed(long id, long fileList, int filter) {
        OpenDialog dialog = OPEN_DIALOGS.remove(id);
        if (dialog == null) return;
        Result result;
        try {
            // The list belongs to SDL and only exists until this returns
            result = (fileList == MemoryUtil.NULL) ? Result.failed(Objects.requireNonNullElse(SDLError.SDL_GetError(), "Unknown error")) : new Result(readFiles(fileList), null);
        } catch (Throwable ex) {
            result = Result.failed(ex.toString());
        }
        Result finalResult = result;
        ClientExecutor.INSTANCE.execute(() -> {
            // SDL still uses the native data until this callback returned, so only the main thread can free it
            dialog.free();
            if (finalResult.error() != null) LOGGER.error("[PERSEPHONE] A file dialog failed: {}", finalResult.error());
            dialog.listener.accept(finalResult);
        });
    }

    /**
     * @param fileList A list of pointers to UTF-8 strings that ends with a NULL pointer.
     * @throws InvalidPathException On Linux, if the system has an old encoding that Java can't use for the characters in the path.
     */
    @NotNull
    private static List<Path> readFiles(long fileList) {
        List<Path> files = new ArrayList<>();
        for (long pointer = fileList; ; pointer += Pointer.POINTER_SIZE) {
            long file = MemoryUtil.memGetAddress(pointer);
            if (file == MemoryUtil.NULL) return files;
            files.add(Path.of(MemoryUtil.memUTF8(file)));
        }
    }

    /**
     * @return The path the way SDL needs it. It only sees a path as directory on every system if there is a separator at the end, and it only supports files when saving.
     */
    @NotNull
    static String toLocation(@NotNull Path path, int dialogType) {
        Path absolutePath = path.toAbsolutePath().normalize();
        boolean saving = dialogType == SDLDialog.SDL_FILEDIALOG_SAVEFILE;
        boolean directory = Files.isDirectory(absolutePath);
        if (saving && !directory) return absolutePath.toString();
        Path parent = absolutePath.getParent();
        String location = ((directory || (parent == null)) ? absolutePath : parent).toString();
        return ((dialogType == SDLDialog.SDL_FILEDIALOG_OPENFOLDER) || location.endsWith(File.separator)) ? location : (location + File.separator);
    }

    /**
     * @return The extensions the way SDL needs them. Shows all files if one of the extensions isn't supported, because a filter must never hide files that should be visible.
     */
    @NotNull
    static String toPattern(@NotNull List<String> extensions) {
        List<String> supportedExtensions = new ArrayList<>();
        for (String extension : extensions) {
            String name = extension.startsWith("*") ? extension.substring(1) : extension;
            if (name.startsWith(".")) name = name.substring(1);
            if (!SUPPORTED_EXTENSION.matcher(name).matches()) return ALL_FILES_PATTERN;
            supportedExtensions.add(name);
        }
        return supportedExtensions.isEmpty() ? ALL_FILES_PATTERN : String.join(";", supportedExtensions);
    }

    /**
     * What the user did in the dialog.
     *
     * @param files Everything the user chose. Empty if the user cancelled the dialog or if it failed.
     * @param error Why the dialog failed, only for logs and in the language of the system, or NULL if it didn't.
     */
    public record Result(@NotNull List<Path> files, @Nullable String error) {

        private static final Result CANCELLED = new Result(List.of(), null);

        public Result {
            files = List.copyOf(files);
        }

        @NotNull
        private static Result failed(@NotNull String error) {
            return new Result(List.of(), error);
        }

        /**
         * @return The chosen file or directory, or the first one if there are multiple. NULL if the user cancelled the dialog or if it failed.
         */
        @Nullable
        public Path file() {
            return this.files.isEmpty() ? null : this.files.getFirst();
        }

        public boolean isCancelled() {
            return this.files.isEmpty() && (this.error == null);
        }

    }

    private record Filter(@NotNull Component name, @NotNull String pattern) {
    }

    /**
     * Only gets loaded when the first dialog opens. The callback stays in memory until the game exits, because freeing it while SDL returns through it would crash the game.
     */
    private static final class CallbackHolder {

        private static final SDL_DialogFileCallback CALLBACK = SDL_DialogFileCallback.create(NativeFileDialog::onClosed);

    }

    /**
     * The native data of a dialog. SDL doesn't copy the filters, so they have to stay in memory until the dialog is closed.
     */
    private static final class OpenDialog {

        private final Consumer<Result> listener;
        private final int properties;
        @Nullable
        private final SDL_DialogFileFilter.Buffer filters;
        private final List<ByteBuffer> strings = new ArrayList<>();

        private OpenDialog(@NotNull Consumer<Result> listener, int properties, @NotNull List<Filter> filters) {
            this.listener = listener;
            this.properties = properties;
            this.filters = filters.isEmpty() ? null : SDL_DialogFileFilter.calloc(filters.size());
            for (int i = 0; i < filters.size(); i++) {
                this.filters.get(i).name(this.allocate(filters.get(i).name().getString())).pattern(this.allocate(filters.get(i).pattern()));
            }
        }

        @NotNull
        private static OpenDialog create(@NotNull List<Filter> filters, @NotNull Consumer<Result> listener) {
            int properties = SDLProperties.SDL_CreateProperties();
            if (properties == 0) throw new IllegalStateException(SDLError.SDL_GetError());
            return new OpenDialog(listener, properties, filters);
        }

        @NotNull
        private ByteBuffer allocate(@NotNull String text) {
            ByteBuffer string = MemoryUtil.memUTF8(text);
            this.strings.add(string);
            return string;
        }

        private void free() {
            SDLProperties.SDL_DestroyProperties(this.properties);
            if (this.filters != null) this.filters.free();
            this.strings.forEach(MemoryUtil::memFree);
        }

    }

}
