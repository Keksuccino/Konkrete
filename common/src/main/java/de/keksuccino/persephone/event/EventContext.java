package de.keksuccino.persephone.event;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.placeholder.LocalVariables;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A single time that an event happened, for code that doesn't know which event it is, because a user picked it. See {@link EventTrigger#listen}.
 *
 * <p>It never changes and works in every thread, so things that run later still get the values from the moment when the event happened. Don't keep it forever, because the data can have entities and levels in it, which would stay in
 * memory.</p>
 *
 * @param <T> The data of the event.
 */
public final class EventContext<T> {

    /** Lets the conditions of your mod find out what happened, with {@link ConditionContext#get(ContextKey)}. Only exists in {@link #getConditionContext()}, which also is the context for the conditions of triggers. */
    public static final ContextKey<EventContext<?>> KEY = new ContextKey<>(Identifier.fromNamespaceAndPath("persephone", "event"));

    private final EventType<T> event;
    private final T data;
    // Most events happen without anyone asking for these. Two threads can create them at the same time, which is no problem, because both are the same.
    @Nullable
    private volatile LocalVariables variables;
    @Nullable
    private volatile ConditionContext conditionContext;

    EventContext(@NotNull EventType<T> event, @NotNull T data) {
        this.event = event;
        this.data = data;
    }

    @NotNull
    public EventType<T> getEvent() {
        return this.event;
    }

    @NotNull
    public T getData() {
        return this.data;
    }

    /**
     * The data if it was a certain event, for example to do something special for it:
     *
     * <pre>{@code
     * BlockEvents.BlockBreak broken = context.getData(BlockEvents.BROKEN);
     * if (broken != null) showParticles(broken.pos());
     * }</pre>
     *
     * @return NULL if it was another event.
     */
    @Nullable
    @SuppressWarnings("unchecked")
    public <D> D getData(@NotNull EventType<D> event) {
        return (this.event == event) ? (D) this.data : null;
    }

    /**
     * The variables of the event with their values, for everything that runs because of it. Texts can use them as {@code $$name}, see {@link LocalVariables}. {@link EventType#getVariables()} only describes them.
     *
     * <p>The values can come from other people, like a chat message, and stay exactly as they are. {@link LocalVariables} tells where that matters.</p>
     */
    @NotNull
    public LocalVariables getVariables() {
        LocalVariables current = this.variables;
        if (current == null) {
            current = this.event.createVariables(this.data);
            this.variables = current;
        }
        return current;
    }

    /**
     * For checking conditions about this event. They know its variables, and are about the player that the event is about.
     */
    @NotNull
    public ConditionContext getConditionContext() {
        ConditionContext current = this.conditionContext;
        if (current == null) {
            ConditionContext base = this.event.createConditionContext(this.data);
            current = base.toBuilder().variables(base.getVariables().with(this.getVariables())).with(KEY, this).build();
            this.conditionContext = current;
        }
        return current;
    }

    @Override
    @NotNull
    public String toString() {
        return this.event.getIdentifier() + "[" + this.data + "]";
    }

}
