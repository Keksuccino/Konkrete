package de.keksuccino.persephone.hud.trace;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.ref.WeakReference;
import java.util.Arrays;

/**
 * One code path that leads to something in the HUD, see {@link HudTrace}. There is one node for every path that ever ran, and it's always the same object for the same path. So everything that gets found
 * out about a path can stay in {@link #attachment}, and never has to get looked up again.
 */
@ApiStatus.Internal
public final class TraceNode {

    private static final int INITIAL_TABLE_SIZE = 4;
    /** No HUD has more things of the same kind. Without a limit, a mod that changes its IDs all the time would fill up the memory. */
    private static final int MAX_INSTANCES = 256;

    private final TraceMarker marker;
    /** The ID of the marker in the lower bits, and the call site in the method before it in the upper ones. */
    final int key;
    @Nullable
    final TraceNode parent;
    /** What tells this node apart from others with the same method, or NULL if the method only draws one thing. */
    @Nullable
    private final TraceInstance instance;
    /** A hash table with open addressing. Its size is always a power of two, and at most half of it is in use. */
    private TraceNode[] children = new TraceNode[INITIAL_TABLE_SIZE];
    private int childCount;
    /** Only for methods that draw many things: one node for each of them, in the order they showed up. NULL for all others. */
    @Nullable
    private TraceNode[] instances;
    private int instanceCount;
    /** Where the next call probably finds its node, because most mods draw their things in the same order in every frame. */
    private int nextInstance;
    @Nullable
    private WeakReference<Object> boundObject;
    private int lastFrame;

    /** Free for the code that works with the path. */
    @Nullable
    public Object attachment;

    TraceNode(@NotNull TraceMarker marker, int key, @Nullable TraceNode parent, @Nullable TraceInstance instance) {
        this.marker = marker;
        this.key = key;
        this.parent = parent;
        this.instance = instance;
    }

    @NotNull
    public TraceMarker getMarker() {
        return this.marker;
    }

    /**
     * The marked method that runs around this one, or NULL if this is the start of the path.
     */
    @Nullable
    public TraceNode getParent() {
        return this.parent;
    }

    /**
     * Which call of the {@link #getParent() parent} led to this method, or 0 if nobody knows that.
     */
    public int getCallSite() {
        return this.key >>> HudTrace.SITE_SHIFT;
    }

    /**
     * What tells this node apart from others with the same method. NULL if the method only draws one thing.
     */
    @Nullable
    public TraceInstance getInstance() {
        return this.instance;
    }

    /**
     * Returns the object that the {@link #getInstance() instance} stands for. NULL if there is none, or if the mod doesn't use it anymore.
     */
    @Nullable
    public Object getObject() {
        WeakReference<Object> object = this.boundObject;
        return (object != null) ? object.get() : null;
    }

    /**
     * True if this is a vanilla method that something else uses to draw. What happens inside of it always belongs to whoever called it, also if a mod changed the method.
     */
    public boolean isHelper() {
        // If nothing called it, it's just the place where the mod starts to draw
        return (this.marker.kind() == TraceMarker.Kind.HELPER) && (this.parent != null) && (this.parent.parent != null);
    }

    /**
     * What the scope stands for, or NULL if this is a method.
     */
    @Nullable
    public TraceScope getScope() {
        return (this.marker.kind() == TraceMarker.Kind.SCOPE) ? HudTrace.getScope(this.key & HudTrace.MARKER_MASK) : null;
    }

    // ---------------------------------------- Children ----------------------------------------

    @NotNull
    TraceNode child(int key) {
        TraceNode[] table = this.children;
        int mask = table.length - 1;
        for (int i = hash(key) & mask; ; i = (i + 1) & mask) {
            TraceNode node = table[i];
            if (node == null) return this.addChild(key);
            if (node.key == key) return node;
        }
    }

    @NotNull
    private TraceNode addChild(int key) {
        if ((this.childCount * 2) >= this.children.length) {
            TraceNode[] old = this.children;
            this.children = new TraceNode[old.length * 2];
            for (TraceNode node : old) if (node != null) insert(this.children, node);
        }
        TraceNode node = new TraceNode(HudTrace.getMarker(key & HudTrace.MARKER_MASK), key, this, null);
        insert(this.children, node);
        this.childCount++;
        return node;
    }

    private static void insert(@NotNull TraceNode[] table, @NotNull TraceNode node) {
        int mask = table.length - 1;
        int i = hash(node.key) & mask;
        while (table[i] != null) i = (i + 1) & mask;
        table[i] = node;
    }

    private static int hash(int key) {
        return key ^ (key >>> HudTrace.SITE_SHIFT);
    }

    // ---------------------------------------- Instances ----------------------------------------

    /**
     * Returns the node for one of the things that the method draws. Only call this on nodes without an {@link #getInstance() instance}.
     */
    @NotNull
    TraceNode forInstance(@Nullable Object object) {
        TraceInstances rules = this.marker.instance();
        if ((rules == null) || (object == null)) return this;
        int count = this.instanceCount;
        for (int i = 0, index = this.nextInstance; i < count; i++, index++) {
            if (index >= count) index = 0;
            TraceNode node = this.instances[index];
            if (node.boundObject.refersTo(object)) return this.useInstance(node, index);
        }
        return this.bindInstance(rules, object);
    }

    @NotNull
    private TraceNode useInstance(@NotNull TraceNode node, int index) {
        node.lastFrame = HudTrace.frame;
        this.nextInstance = index + 1;
        return node;
    }

    /**
     * Gets called for objects that weren't seen before. That's not only the case for new things: some mods create new objects for the same things in every frame, so this has to find the old nodes again.
     */
    @NotNull
    private TraceNode bindInstance(@NotNull TraceInstances rules, @NotNull Object object) {
        String type = rules.getType(object);
        String name = rules.getName(object);
        int number = 0;
        for (int i = 0; i < this.instanceCount; i++) {
            TraceNode node = this.instances[i];
            if (!node.instance.matches(type, name)) continue;
            // Two different objects in the same frame are two different things, also if they look the same
            if (node.lastFrame != HudTrace.frame) {
                node.boundObject = new WeakReference<>(object);
                return this.useInstance(node, i);
            }
            number++;
        }
        if (this.instanceCount == MAX_INSTANCES) return this;
        TraceNode node = new TraceNode(this.marker, this.key, this.parent, new TraceInstance(type, name, number));
        node.boundObject = new WeakReference<>(object);
        if (this.instances == null) this.instances = new TraceNode[INITIAL_TABLE_SIZE];
        if (this.instanceCount == this.instances.length) this.instances = Arrays.copyOf(this.instances, this.instances.length * 2);
        this.instances[this.instanceCount] = node;
        return this.useInstance(node, this.instanceCount++);
    }

    /**
     * The path as text, for debug views and logs. It contains no content of the HUD, only names of classes and methods, and IDs that mods gave their things.
     */
    @Override
    @NotNull
    public String toString() {
        if (this.parent == null) return this.marker.toString();
        StringBuilder path = new StringBuilder();
        if (this.parent.parent != null) {
            path.append(this.parent);
            if (this.getCallSite() != 0) path.append('@').append(this.getCallSite());
            path.append(" > ");
        }
        path.append(this.marker);
        if (this.instance != null) path.append('[').append(this.instance).append(']');
        return path.toString();
    }

}
