package de.keksuccino.persephone.options;

import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Function;

/**
 * An option that only is a normal field in Minecraft's {@link Options}. There is no way to get a single one of them by its name, so this always goes through all options.
 */
final class FieldOption extends MinecraftOption {

    private final Options options;

    FieldOption(@NotNull String name, @NotNull Options options) {
        super(name);
        this.options = options;
    }

    @Override
    public @NotNull String get() {
        SingleOptionVisitor visitor = new SingleOptionVisitor(this.getName(), null);
        OptionTraversal.visitAll(this.options, visitor);
        return (visitor.savedValue != null) ? visitor.savedValue : "";
    }

    @Override
    public boolean set(@NotNull String value) {
        SingleOptionVisitor visitor = new SingleOptionVisitor(this.getName(), value);
        OptionTraversal.visitAll(this.options, visitor);
        return visitor.changed;
    }

    private static final class SingleOptionVisitor implements OptionTraversal.Visitor {

        private final String name;
        @Nullable
        private final String newValue;
        @Nullable
        private String savedValue;
        private boolean changed = false;

        /**
         * @param newValue NULL to only read the value
         */
        private SingleOptionVisitor(@NotNull String name, @Nullable String newValue) {
            this.name = name;
            this.newValue = newValue;
        }

        @Override
        public void visitInstance(@NotNull String name, @NotNull OptionInstance<?> instance) {
        }

        @Override
        public <T> T visitField(@NotNull String name, T value, @NotNull Function<String, T> reader, @NotNull Function<T, String> writer) {
            if (!name.equals(this.name)) return value;
            if (this.newValue == null) {
                this.savedValue = writer.apply(value);
                return value;
            }
            try {
                T parsedValue = reader.apply(this.newValue);
                if (parsedValue == null) return value;
                this.changed = true;
                return parsedValue;
            } catch (RuntimeException ex) {
                // Every type fails with a different exception
                return value;
            }
        }

    }

}
