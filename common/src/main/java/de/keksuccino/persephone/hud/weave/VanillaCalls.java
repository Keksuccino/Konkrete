package de.keksuccino.persephone.hud.weave;

import de.keksuccino.persephone.hud.trace.HudTrace;
import de.keksuccino.persephone.hud.trace.TraceMarker;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Numbers all calls of a vanilla class that can draw something, <b>before</b> any mixin changes it. So the calls keep their numbers, no matter what other mods add to the class. Mixin keeps working with the
 * same instruction objects, which makes it possible to find them again later.
 */
final class VanillaCalls {

    private final Map<AbstractInsnNode, Integer> sites = new IdentityHashMap<>();
    /** The instructions of every method, by its name and descriptor. The first one has the site 1. */
    private final Map<String, List<MethodInsnNode>> calls = new HashMap<>();
    private final Map<String, List<TraceMarker.CallSite>> callSites = new HashMap<>();

    @NotNull
    static VanillaCalls of(@NotNull ClassNode type, @NotNull GraphicsTypes graphics) {
        VanillaCalls result = new VanillaCalls();
        for (MethodNode method : type.methods) {
            List<MethodInsnNode> calls = new ArrayList<>();
            for (AbstractInsnNode instruction : method.instructions) {
                if (!graphics.isDrawCall(instruction) || (calls.size() == HudTrace.MAX_SITE)) continue;
                calls.add((MethodInsnNode)instruction);
                result.sites.put(instruction, calls.size());
            }
            if (calls.isEmpty()) continue;
            result.calls.put(method.name + method.desc, calls);
            result.callSites.put(method.name + method.desc, describe(type, method, calls));
        }
        return result;
    }

    /**
     * Returns the number of the call, or 0 if it wasn't in the class before mixins changed it.
     */
    int getSite(@NotNull AbstractInsnNode instruction) {
        return this.sites.getOrDefault(instruction, 0);
    }

    @NotNull
    List<TraceMarker.CallSite> getCallSites(@NotNull MethodNode method) {
        return this.callSites.getOrDefault(method.name + method.desc, List.of());
    }

    /**
     * Finds the number of a call that MixinExtras moved out of a vanilla method, which creates a copy of the instruction. This looks for the same call that isn't in the method anymore.
     *
     * @param remaining all instructions that are still in the vanilla method, also if MixinExtras moved the whole method
     */
    int getSiteOfMovedCall(@NotNull MethodNode vanillaMethod, @NotNull MethodInsnNode copy, @NotNull Set<AbstractInsnNode> remaining) {
        List<MethodInsnNode> calls = this.calls.getOrDefault(vanillaMethod.name + vanillaMethod.desc, List.of());
        for (int i = 0; i < calls.size(); i++) {
            MethodInsnNode call = calls.get(i);
            if (!remaining.contains(call) && call.owner.equals(copy.owner) && call.name.equals(copy.name) && call.desc.equals(copy.desc)) return i + 1;
        }
        return 0;
    }

    // ---------------------------------------- Sources ----------------------------------------

    @NotNull
    private static List<TraceMarker.CallSite> describe(@NotNull ClassNode type, @NotNull MethodNode method, @NotNull List<MethodInsnNode> calls) {
        Frame<SourceValue>[] frames;
        try {
            frames = new Analyzer<>(new OriginInterpreter()).analyze(type.name, method);
        } catch (AnalyzerException ex) {
            HudWeaving.logFailure("analysis of " + type.name + "#" + method.name, ex);
            frames = null;
        }
        List<TraceMarker.CallSite> sites = new ArrayList<>(calls.size());
        for (MethodInsnNode call : calls) {
            // The analyzer has no frame for code that can never run
            Frame<SourceValue> frame = (frames != null) ? frames[method.instructions.indexOf(call)] : null;
            sites.add(new TraceMarker.CallSite(call.name, (frame != null) ? getSources(call, frame) : Set.of()));
        }
        return List.copyOf(sites);
    }

    @NotNull
    private static Set<String> getSources(@NotNull MethodInsnNode call, @NotNull Frame<SourceValue> frame) {
        Set<String> sources = new TreeSet<>();
        int arguments = Type.getArgumentCount(call.desc);
        for (int i = frame.getStackSize() - arguments; i < frame.getStackSize(); i++) {
            for (AbstractInsnNode origin : frame.getStack(i).insns) {
                if (origin instanceof FieldInsnNode field) sources.add(field.name);
                else if (origin instanceof MethodInsnNode source) sources.add(source.name);
            }
        }
        return Set.copyOf(sources);
    }

    /**
     * Knows where every value comes from. Going through a local variable or a cast doesn't change that.
     */
    private static final class OriginInterpreter extends SourceInterpreter {

        private OriginInterpreter() {
            super(Opcodes.ASM9);
        }

        @Override
        public SourceValue copyOperation(AbstractInsnNode instruction, SourceValue value) {
            return value.insns.isEmpty() ? super.copyOperation(instruction, value) : value;
        }

        @Override
        public SourceValue unaryOperation(AbstractInsnNode instruction, SourceValue value) {
            return (instruction.getOpcode() == Opcodes.CHECKCAST) ? value : super.unaryOperation(instruction, value);
        }

    }

}
