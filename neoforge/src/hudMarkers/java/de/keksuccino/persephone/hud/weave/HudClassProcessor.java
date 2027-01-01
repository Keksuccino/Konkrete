package de.keksuccino.persephone.hud.weave;

import net.neoforged.neoforgespi.transformation.ClassProcessor;
import net.neoforged.neoforgespi.transformation.ClassProcessorIds;
import net.neoforged.neoforgespi.transformation.ProcessorName;
import java.util.Set;

/**
 * Passes all classes of mods to {@link HudWeaving#transform(org.objectweb.asm.tree.ClassNode)} while they get loaded.
 *
 * <p>NeoForge collects these before it loads any mod, so this has to be in a library JAR inside of Persephone. Everything that it uses has to be in there too. The Gradle task {@code hudMarkersJar} creates that
 * JAR.</p>
 */
public final class HudClassProcessor implements ClassProcessor {

    private static final ProcessorName NAME = new ProcessorName("persephone", "hud_markers");

    @Override
    public ProcessorName name() {
        return NAME;
    }

    @Override
    public Set<ProcessorName> runsAfter() {
        return Set.of(ClassProcessorIds.MIXIN);
    }

    @Override
    public OrderingHint orderingHint() {
        return OrderingHint.LATE;
    }

    @Override
    public boolean handlesClass(SelectionContext context) {
        return !context.empty() && HudWeaving.canTransform(context.type().getInternalName());
    }

    /**
     * The weaver takes care of the frames itself. If it calculated them again, NeoForge would have to load other classes for that.
     */
    @Override
    public ComputeFlags processClass(TransformationContext context) {
        return HudWeaving.transform(context.node()) ? ComputeFlags.COMPUTE_MAXS : ComputeFlags.NO_REWRITE;
    }

}
