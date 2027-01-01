package de.keksuccino.persephone.hud.trace;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Knows which code draws something into the HUD right now.
 *
 * <p>While classes get loaded, {@link de.keksuccino.persephone.hud.weave.HudWeaver} adds a start and an end marker to all methods that get the graphics object of Minecraft. The markers call this class,
 * which keeps the path of the marked methods that are running. So when something gets drawn, {@link #current()} tells for free what would otherwise need a walk through the whole stack.</p>
 *
 * <p><b>The methods with {@code enter} and {@code exit} in their name get called by changed classes of Minecraft and of other mods.</b> Their names and parameters are part of the bytecode that the weaver
 * writes, so always change both together. They must never throw anything, because that would break the HUD of other mods.</p>
 *
 * <p>This class belongs to the code that runs before Minecraft exists. On NeoForge, it's even in its own JAR on another class loader. So it can only use classes of Java, and from this package.</p>
 */
@ApiStatus.Internal
public final class HudTrace {

    /** Keys of nodes have the ID of the marker in the lower bits, and the call site in the method before it in the upper ones. */
    static final int SITE_SHIFT = 20;
    static final int MARKER_MASK = (1 << SITE_SHIFT) - 1;
    /** The highest call site that fits into a key. */
    public static final int MAX_SITE = (1 << (31 - SITE_SHIFT)) - 1;

    /** Calls that mixins added to a vanilla method have a higher call site than this. So everything up to here is a call of vanilla itself, see {@link TraceMarker#callSites()}. */
    public static final int FIRST_ADDED_SITE = 1024;

    private static final List<TraceMarker> MARKERS = new ArrayList<>(List.of(TraceMarker.ROOT));
    private static final List<TraceScope> SCOPES = new ArrayList<>();
    static final TraceNode ROOT = new TraceNode(TraceMarker.ROOT, 0, null, null);

    /** NULL while nothing should get traced, so markers in code that runs outside of the GUI cost nothing. */
    @Nullable
    private static Thread tracedThread;
    private static TraceNode current = ROOT;
    /** Counts the frames, so nodes can tell if they already ran in the current one. */
    static int frame;

    /**
     * Which call of the innermost marked method runs right now, starting at 1. It's 0 if nobody knows that, because the code that draws has no markers. Gets set directly by the changed classes.
     */
    public static int site;

    private HudTrace() {
    }

    // ---------------------------------------- Control ----------------------------------------

    /**
     * Starts to trace the current thread. Does not forget the nodes of earlier frames, because everything that got found out about a path is stored in them.
     */
    public static void start() {
        frame++;
        reset();
        tracedThread = Thread.currentThread();
    }

    public static void stop() {
        tracedThread = null;
        reset();
    }

    private static void reset() {
        current = ROOT;
        site = 0;
    }

    public static boolean isTracing() {
        return Thread.currentThread() == tracedThread;
    }

    /**
     * The code path that runs right now. Only makes sense while {@link #isTracing()} is true.
     */
    @NotNull
    public static TraceNode current() {
        return current;
    }

    // ---------------------------------------- Markers ----------------------------------------

    /**
     * @return The ID of the marker, which is the number that the changed method passes to {@link #enter(int)}.
     */
    public static synchronized int register(@NotNull TraceMarker marker) {
        int id = MARKERS.size();
        if (id > MARKER_MASK) throw new IllegalStateException("[PERSEPHONE] There are too many methods that draw something!");
        MARKERS.add(marker);
        return id;
    }

    static synchronized int register(@NotNull TraceMarker marker, @NotNull TraceScope scope) {
        int id = register(marker);
        while (SCOPES.size() <= id) SCOPES.add(null);
        SCOPES.set(id, scope);
        return id;
    }

    /**
     * Puts a marker and a call site into one number, like {@link #enterOriginal(int)} needs it.
     */
    public static int createKey(int marker, int site) {
        return marker | (site << SITE_SHIFT);
    }

    @NotNull
    public static synchronized List<TraceMarker> getMarkers() {
        return List.copyOf(MARKERS);
    }

    @NotNull
    static synchronized TraceMarker getMarker(int id) {
        return MARKERS.get(id);
    }

    @Nullable
    static synchronized TraceScope getScope(int id) {
        return (id < SCOPES.size()) ? SCOPES.get(id) : null;
    }

    /**
     * A marked method starts.
     *
     * @return The path before it, which the method has to pass to {@link #exit(TraceNode)} at its end. NULL if nothing gets traced.
     */
    @Nullable
    public static TraceNode enter(int marker) {
        if (Thread.currentThread() != tracedThread) return null;
        TraceNode previous = current;
        current = previous.child(createKey(marker, site));
        site = 0;
        return previous;
    }

    /**
     * Like {@link #enter(int)}, but for methods that can draw a different thing with every call.
     *
     * @param instance the object that tells these things apart, which is the one that has the method, or one of its parameters
     */
    @Nullable
    public static TraceNode enter(int marker, @Nullable Object instance) {
        if (Thread.currentThread() != tracedThread) return null;
        TraceNode previous = current;
        current = previous.child(createKey(marker, site)).forInstance(instance);
        site = 0;
        return previous;
    }

    /**
     * Starts something that is no method. Needs {@link #exit(TraceNode)} in a {@code finally} block, like all markers.
     */
    @Nullable
    public static TraceNode enterScope(@NotNull TraceScope scope) {
        return enter(scope.marker);
    }

    /**
     * A marked method ends, also if it throws an exception. Also brings back the call site, because the call that led to the method can draw more after it.
     *
     * @param previous what the start of the method returned
     */
    public static void exit(@Nullable TraceNode previous) {
        if (previous == null) return;
        // Something can stop the trace in the middle of a method, for example mods that render the GUI while it's still getting collected
        if (Thread.currentThread() != tracedThread) return;
        site = current.key >>> SITE_SHIFT;
        current = previous;
    }

    /**
     * A mod calls the vanilla code that it wrapped with MixinExtras. What gets drawn in there doesn't belong to the mod, so this goes back to the wrapped method. Only {@link TraceScope scopes} stay, because these
     * are about everything that runs inside of them.
     *
     * @param key the marker of the wrapped method, together with the call that the mod wrapped
     */
    @Nullable
    public static TraceNode enterOriginal(int key) {
        if (Thread.currentThread() != tracedThread) return null;
        TraceNode previous = current;
        int marker = key & MARKER_MASK;
        int originalSite = key >>> SITE_SHIFT;
        int callSite = 0;
        boolean scoped = false;
        for (TraceNode node = previous; node != null; node = node.parent) {
            if ((node.key & MARKER_MASK) == marker) {
                current = node;
                site = (originalSite != 0) ? originalSite : callSite;
                if (scoped) enterScopesBetween(node, previous);
                return previous;
            }
            callSite = node.key >>> SITE_SHIFT;
            scoped |= node.getMarker().kind() == TraceMarker.Kind.SCOPE;
        }
        // The mod calls it later, after the wrapped method is already done
        current = ROOT.child(marker);
        site = originalSite;
        return previous;
    }

    private static void enterScopesBetween(@NotNull TraceNode outer, @NotNull TraceNode inner) {
        if (inner == outer) return;
        enterScopesBetween(outer, inner.parent);
        if (inner.getMarker().kind() != TraceMarker.Kind.SCOPE) return;
        current = current.child(createKey(inner.key & MARKER_MASK, site));
        site = 0;
    }

    public static void exitOriginal(@Nullable TraceNode previous) {
        if ((previous == null) || (Thread.currentThread() != tracedThread)) return;
        site = 0;
        current = previous;
    }

}
