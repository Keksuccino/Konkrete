package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.find.FoundPart;
import de.keksuccino.persephone.hud.trace.HudTrace;
import de.keksuccino.persephone.hud.trace.TraceInstance;
import de.keksuccino.persephone.hud.trace.TraceMarker;
import de.keksuccino.persephone.hud.trace.TraceNode;
import de.keksuccino.persephone.hud.weave.VanillaHudMap;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.Set;

/**
 * Finds the part that the code draws which runs right now. Every code path only gets looked at once. After that, the part is stored in the {@link TraceNode}, so this is just a field and an array.
 */
final class PartResolver {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Everything that was found out before the last time this went up is out of date. */
    private static int version;

    private PartResolver() {
    }

    /**
     * @return NULL if it isn't a part of the HUD.
     */
    @Nullable
    static PartState getCurrentPart() {
        PartState state = getKnownParts().get(HudTrace.site);
        return (state != null) ? VanillaLists.getEntry(state) : null;
    }

    /**
     * Same as {@link #getCurrentPart()}, for the moment when something really gets drawn.
     */
    @Nullable
    static PartState getDrawnPart(@NotNull ScreenRectangle area) {
        KnownParts parts = getKnownParts();
        PartState state = parts.get(HudTrace.site);
        if (parts.guess != null) GuessedParts.onDraw(parts.guess, area);
        return (state != null) ? VanillaLists.getEntry(state) : null;
    }

    @NotNull
    private static KnownParts getKnownParts() {
        TraceNode node = HudTrace.current();
        KnownParts parts = (KnownParts)node.attachment;
        if ((parts == null) || (parts.version != version)) node.attachment = parts = new KnownParts(node);
        return parts;
    }

    /**
     * Has to get called after everything got drawn.
     */
    static void endFrame(int frame) {
        if (GuessedParts.endFrame(frame)) version++;
    }

    /**
     * Some mods change how everything gets drawn, for example the durability of all items. That always belongs to whoever draws the item, so this returns the method that Minecraft uses for it.
     *
     * @return NULL if the code path has nothing like that.
     */
    @Nullable
    private static TraceNode findHelper(@NotNull TraceNode node) {
        TraceNode helper = null;
        for (TraceNode n = node; n.getParent() != null; n = n.getParent()) {
            TraceMarker.Kind kind = n.getMarker().kind();
            if ((kind == TraceMarker.Kind.VANILLA) || (kind == TraceMarker.Kind.SCOPE)) break;
            if (n.isHelper()) helper = n;
        }
        return helper;
    }

    /**
     * Only looks at code of Minecraft, from the innermost method to the outermost one, and stops at the first method of a mod.
     */
    @Nullable
    static HudPart findVanillaPart(@NotNull TraceNode node, int site) {
        HudPart wholeMethod = null;
        TraceNode helper = findHelper(node);
        int callSite = (helper != null) ? helper.getCallSite() : site;
        for (TraceNode n = (helper != null) ? helper.getParent() : node; n.getParent() != null; n = n.getParent()) {
            TraceMarker marker = n.getMarker();
            if ((marker.kind() == TraceMarker.Kind.MOD) || (marker.kind() == TraceMarker.Kind.MIXIN)) break;
            if ((marker.kind() == TraceMarker.Kind.VANILLA) && !isCopy(n.getInstance())) {
                Set<String> sources = ((callSite > 0) && (callSite <= marker.callSites().size())) ? marker.callSites().get(callSite - 1).sources() : Set.of();
                // A rule for some calls of a method says more than one for a whole method, no matter which one is further inside
                String byCall = VanillaHudMap.findPartOfCall(marker.className(), marker.method(), sources);
                if (byCall != null) return VanillaHudParts.byPath(byCall);
                String byMethod = (wholeMethod == null) ? VanillaHudMap.findPartOfMethod(marker.className(), marker.method()) : null;
                if (byMethod != null) wholeMethod = VanillaHudParts.byPath(byMethod);
            }
            callSite = n.getCallSite();
        }
        return wholeMethod;
    }

    /**
     * Finds the part of a mod that uses {@link HudParts#add}.
     */
    @Nullable
    private static HudPart findAddedPart(@NotNull TraceNode node) {
        for (TraceNode n = node; n != null; n = n.getParent()) if ((n.getScope() != null) && (n.getScope().getContent() instanceof CustomHudPart custom)) return custom.getPart();
        return null;
    }

    /**
     * The tests find new things in the HUD of Minecraft too, but players can use Persephone with a version of the game that came out later.
     */
    private static void warnAboutNewVanillaPart(@NotNull TraceNode node, int site) {
        boolean inHud = false;
        for (TraceNode n = node; n.getParent() != null; n = n.getParent()) {
            TraceMarker marker = n.getMarker();
            if ((marker.kind() != TraceMarker.Kind.VANILLA) && (marker.kind() != TraceMarker.Kind.SCOPE)) return;
            // Screens and a few debug texts only go through this class
            inHud |= (marker.kind() == TraceMarker.Kind.VANILLA) && !marker.className().equals(VanillaHudMap.GUI_CLASS);
        }
        if (inHud) LOGGER.warn("[PERSEPHONE] Minecraft draws something in the HUD that Persephone doesn't know, so nobody can change it: {}@{}", node, site);
    }

    /**
     * Some mods show a second chat with other messages, which uses the class of the normal one. That one belongs to the mod.
     */
    private static boolean isCopy(@Nullable TraceInstance instance) {
        return (instance != null) && (instance.number() > 0);
    }

    /**
     * The parts of a code path. Methods of Minecraft can draw more than one part, so there is one for every call.
     */
    private static final class KnownParts {

        /** Stands for "nobody looked this up yet", because NULL already means "no part". */
        private static final PartState UNKNOWN = new PartState(new HudPart(Identifier.withDefaultNamespace("unknown")));

        private final TraceNode node;
        private final int version = PartResolver.version;
        /** NULL if it isn't necessary to guess what this is. */
        @Nullable
        private FoundPart guess;
        private PartState[] partsBySite = {UNKNOWN};

        private KnownParts(@NotNull TraceNode node) {
            this.node = node;
        }

        @Nullable
        private PartState get(int site) {
            // The number of a call in a mod says nothing, and the same goes for calls that a mixin added to a method of Minecraft
            int index = ((this.node.getMarker().kind() == TraceMarker.Kind.VANILLA) && (site < HudTrace.FIRST_ADDED_SITE)) ? site : 0;
            if (index >= this.partsBySite.length) {
                int oldLength = this.partsBySite.length;
                this.partsBySite = Arrays.copyOf(this.partsBySite, index + 1);
                Arrays.fill(this.partsBySite, oldLength, this.partsBySite.length, UNKNOWN);
            }
            PartState state = this.partsBySite[index];
            if (state == UNKNOWN) {
                HudPart part = this.resolve(index);
                if (part == null) warnAboutNewVanillaPart(this.node, index);
                this.partsBySite[index] = state = (part != null) ? part.state : null;
                if ((state != null) && !state.codePaths.contains(this.node)) state.codePaths.add(this.node);
            }
            return state;
        }

        @Nullable
        private HudPart resolve(int site) {
            // Also if a mod is further outside. It only calls the code of Minecraft then, for example to draw the hotbar at another place, and that's still the hotbar.
            HudPart part = findVanillaPart(this.node, site);
            if (part == null) part = findAddedPart(this.node);
            if (part != null) return part;
            part = HudFileParts.find(this.node);
            if (part != null) {
                GuessedParts.onOfficialPart(this.node, part);
                return part;
            }
            this.guess = GuessedParts.find(this.node);
            return (this.guess != null) ? GuessedParts.toPart(this.guess) : null;
        }

    }

}
