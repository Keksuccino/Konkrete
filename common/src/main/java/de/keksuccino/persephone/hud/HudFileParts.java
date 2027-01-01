package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.file.HudFile;
import de.keksuccino.persephone.hud.file.HudFilePart;
import de.keksuccino.persephone.hud.trace.TraceInstance;
import de.keksuccino.persephone.hud.trace.TraceMarker;
import de.keksuccino.persephone.hud.trace.TraceNode;
import de.keksuccino.persephone.hud.weave.HudWeaving;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns the entries of HUD files into parts.
 */
final class HudFileParts {

    private HudFileParts() {
    }

    /**
     * Creates everything that is already known before the first thing gets drawn.
     */
    static void createAll() {
        for (HudFile file : HudWeaving.getHudFiles().getAll()) {
            for (HudFilePart entry : file.parts()) {
                for (String oldId : entry.oldIds()) rename(oldId, entry);
                // Nobody knows yet what the other ones will draw
                if (entry.onePer() == null) create(entry, null, null);
            }
            if (file.listener() != null) HudFileListener.register(file);
        }
    }

    private static void rename(@NotNull String oldId, @NotNull HudFilePart entry) {
        Identifier oldIdentifier = Identifier.tryParse(oldId);
        Identifier newIdentifier = (entry.onePer() == null) ? Identifier.tryParse(entry.createId(null)) : null;
        if ((oldIdentifier != null) && (newIdentifier != null)) PartRegistry.rename(oldIdentifier, newIdentifier);
    }

    /**
     * Creates one of many parts that was there in an earlier session.
     *
     * @return False if the files don't have a part with this ID anymore.
     */
    static boolean createKnown(@NotNull Identifier id) {
        for (HudFile file : HudWeaving.getHudFiles().getAll()) {
            if (!file.modId().equals(id.getNamespace())) continue;
            for (HudFilePart entry : file.parts()) {
                if (!entry.canCreate(id.toString())) continue;
                PartRegistry.create(id, HudPart.Origin.HUD_FILE, getParent(entry));
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static HudPart getParent(@NotNull HudFilePart entry) {
        Identifier parent = (entry.parent() != null) ? Identifier.tryParse(entry.parent()) : null;
        return (parent != null) ? PartRegistry.get(parent) : null;
    }

    /**
     * @return NULL if the files don't say anything about this path.
     */
    @Nullable
    static HudPart find(@NotNull TraceNode node) {
        HudFilePart entry = null;
        TraceNode drawer = null;
        // The innermost entry wins. But if its method calls itself, for example through its super class, the outermost call is the one that draws the whole thing.
        for (TraceNode n = node; n != null; n = n.getParent()) {
            HudFilePart other = getEntry(n);
            if (other == null) continue;
            if ((entry != null) && (entry != other)) break;
            entry = other;
            drawer = n;
        }
        if (entry == null) return null;
        if (entry.onePer() == null) return create(entry, null, null);
        TraceInstance instance = drawer.getInstance();
        return ((instance != null) && (instance.name() != null)) ? create(entry, instance.name(), drawer.getObject()) : null;
    }

    @Nullable
    private static HudFilePart getEntry(@NotNull TraceNode node) {
        TraceMarker marker = node.getMarker();
        return switch (marker.kind()) {
            case MOD, MIXIN -> HudWeaving.getHudFiles().getPartOfMethod(marker.className(), marker.method(), marker.descriptor());
            case SCOPE -> (node.getScope().getContent() instanceof HudHooks.LoaderLayer(Identifier layerId)) ? HudWeaving.getHudFiles().getPartOfLayer(layerId.toString()) : null;
            default -> null;
        };
    }

    /**
     * @param value tells which of the many things of the entry this is, or NULL if there is only one
     * @param object what gets drawn, to find out its name
     * @return NULL if the value can't be in an ID.
     */
    @Nullable
    private static HudPart create(@NotNull HudFilePart entry, @Nullable String value, @Nullable Object object) {
        Identifier replaced = (entry.replaces() != null) ? Identifier.tryParse(entry.replaces()) : null;
        if (replaced != null) {
            HudPart part = PartRegistry.get(replaced);
            return part.exists() ? part : PartRegistry.create(replaced, HudPart.Origin.HUD_FILE, null);
        }
        Identifier id = Identifier.tryParse(entry.createId(value));
        if (id == null) return null;
        HudPart part = PartRegistry.create(id, HudPart.Origin.HUD_FILE, getParent(entry));
        if (entry.name() != null) part.state.givenName = entry.name();
        else if ((entry.nameSource() != null) && (object != null)) part.state.givenName = entry.nameSource().evaluate(object);
        return part;
    }

}
