package de.keksuccino.persephone.hud.find;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The part that a code path of a mod draws, see {@link PartFinder#find}.
 */
@ApiStatus.Internal
public final class FoundPart {

    private final String modId;
    private final PartRecord record;
    /** NULL if it's already sure what the code path draws, no matter where. */
    @Nullable
    private final Area area;

    FoundPart(@NotNull String modId, @NotNull PartRecord record, @Nullable Area area) {
        this.modId = modId;
        this.record = record;
        this.area = area;
    }

    /**
     * Returns something like {@code mymod:armor}.
     */
    @NotNull
    public String getId() {
        return this.record.id;
    }

    /**
     * Returns the part that this one belongs to, or NULL if it's everything that the mod draws at this place in the code.
     *
     * <p>If the mod draws it while Minecraft draws one of its own parts, this is that part, like {@code minecraft:food}. Most mods decorate it, but some only use the moment to draw something at a completely
     * different place. So better check where both are before they move together.</p>
     */
    @Nullable
    public String getParentId() {
        if (this.record.parent != null) return this.record.parent.id;
        String host = this.record.keys.iterator().next();
        return CodePath.isVanillaPart(host) ? host : null;
    }

    /**
     * Same as {@link #getParentId()}, but NULL if it's a part of Minecraft.
     */
    @Nullable
    public FoundPart getParent() {
        return (this.record.parent != null) ? new FoundPart(this.modId, this.record.parent, null) : null;
    }

    /**
     * True if this is everything that a mod draws in one of its own HUD layers. The ID of the part is the one of the layer then, so the developer of the mod knows it.
     */
    public boolean isHudLayer() {
        return (this.record.kind == PartRecord.Kind.HOST) && CodePath.isLayer(this.record.keys.iterator().next());
    }

    /**
     * The mod that draws it.
     */
    @NotNull
    public String getModId() {
        return this.modId;
    }

    /**
     * Has to get called for everything that the code path draws, because {@link PartFinder} also looks at where things are. But leave out everything that is completely outside of the
     * screen. Otherwise, things that wait there until they slide in would look like they have nothing to do with the rest.
     */
    public void onDraw(float left, float top, float right, float bottom) {
        if (this.area != null) this.area.add(left, top, right, bottom);
    }

    @Override
    @NotNull
    public String toString() {
        return this.record.id;
    }

}
