package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Frame;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Reads the code of the game and finds everything that it can draw into the HUD.<br>
 * It starts where the game creates the object that everything of a frame gets drawn with, and follows every call from there
 * that ends in a draw call. Screens and the loading overlay get drawn in the same place, but are not followed.
 */
final class HudAnalyzer {

    /** Draw calls with more textures than this get a name for all of them, and the textures get their own list in the snapshot. */
    private static final int MAX_INLINE_TEXTURES = 4;
    /** A call with more possible targets than this uses a type like {@code Renderable}, which is every widget of the game. */
    private static final int MAX_TARGETS = 30;
    private static final String SPRITE_FOLDER = "assets/minecraft/textures/gui/sprites/";

    private final GameClasses classes;
    private final GuiNames names;
    private final DrawingMethods drawing;
    private final Constants constants;
    private final SortedMap<String, HudMethod> methods = new TreeMap<>();
    private final SortedMap<String, SortedSet<String>> textureGroups = new TreeMap<>();
    private final Deque<MethodId> open = new ArrayDeque<>();
    private final Set<MethodId> seen = new HashSet<>();

    private HudAnalyzer(@NotNull GameClasses classes) {
        this.classes = classes;
        this.names = GuiNames.find(classes);
        this.drawing = new DrawingMethods(classes, this.names);
        this.constants = new Constants(classes);
    }

    /** Reads the HUD of a game. */
    @NotNull
    static HudSnapshot analyze(@NotNull GameClasses classes) {
        return new HudAnalyzer(classes).run();
    }

    private HudSnapshot run() {
        SortedSet<String> entries = new TreeSet<>();
        for (MethodId creator : this.drawing.graphicsCreators()) {
            MethodId entry = this.drawing.home(creator);
            entries.add(this.classes.displayName(entry));
            this.follow(entry);
        }
        while (!this.open.isEmpty()) {
            MethodId method = this.open.pop();
            String name = this.classes.displayName(method);
            List<HudStep> steps = new ArrayList<>();
            this.read(method, List.of(), 0, steps);
            // Two anonymous classes can end up with the same name. Their steps belong together then.
            this.methods.merge(name, new HudMethod(name, method.owner(), steps), (first, second) -> new HudMethod(name, first.owner(), concat(first.steps(), second.steps())));
        }
        HudSnapshot snapshot = new HudSnapshot(entries, this.methods, this.textureGroups, this.collectorMethods(), new TreeSet<>());
        snapshot.otherSprites().addAll(this.findOtherSprites(snapshot));
        return snapshot;
    }

    private SortedSet<String> collectorMethods() {
        SortedSet<String> methods = new TreeSet<>();
        for (MethodNode method : this.classes.get(this.names.renderState()).methods) {
            if ((method.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC)) == Opcodes.ACC_PUBLIC) methods.add(this.classes.displayName(new MethodId(this.names.renderState(), method.name, method.desc)));
        }
        return methods;
    }

    private static List<HudStep> concat(@NotNull List<HudStep> first, @NotNull List<HudStep> second) {
        List<HudStep> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    private void follow(@NotNull MethodId method) {
        if (this.seen.add(method)) this.open.push(method);
    }

    private void read(@NotNull MethodId id, @NotNull List<Expr> parameters, int depth, @NotNull List<HudStep> steps) {
        MethodNode method = this.classes.method(id);
        if (method == null) return;
        Frame<Expr>[] frames = this.constants.analyze(id.owner(), method, parameters);
        for (int i = 0; i < frames.length; i++) {
            Frame<Expr> frame = frames[i];
            AbstractInsnNode insn = method.instructions.get(i);
            if (frame == null) continue;
            if (insn instanceof MethodInsnNode call) {
                this.readCall(call, arguments(call, frame), id, depth, steps);
            } else if (insn instanceof FieldInsnNode field && insn.getOpcode() == Opcodes.GETFIELD) {
                this.readStoredLambda(field, insn, depth, steps);
            } else if (insn instanceof FieldInsnNode field && (insn.getOpcode() == Opcodes.PUTFIELD || insn.getOpcode() == Opcodes.PUTSTATIC)) {
                this.readLambda(frame.getStack(frame.getStackSize() - 1), this.classes.displayName(field.owner) + "." + field.name, id, depth, steps);
            }
        }
    }

    /** Finds code that runs a drawing lambda which another method put into a field. */
    private void readStoredLambda(@NotNull FieldInsnNode field, @NotNull AbstractInsnNode insn, int depth, @NotNull List<HudStep> steps) {
        List<MethodId> creators = this.drawing.drawingLambdaCreators(field);
        if (creators.isEmpty() || !(insn.getNext() instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKEINTERFACE) return;
        creators.forEach(this::follow);
        Set<String> targets = creators.stream().map(this.classes::displayName).collect(Collectors.toCollection(TreeSet::new));
        steps.add(new HudStep(depth, HudStep.Kind.CALL, this.classes.displayName(field.owner) + "." + field.name + targets.stream().map(HudMethod::shortName).collect(Collectors.joining(", ", HudStep.TARGETS, "")), ""));
    }

    private static List<Expr> arguments(@NotNull MethodInsnNode call, @NotNull Frame<Expr> frame) {
        int count = Type.getArgumentCount(call.desc) + (call.getOpcode() == Opcodes.INVOKESTATIC ? 0 : 1);
        List<Expr> arguments = new ArrayList<>(count);
        for (int i = frame.getStackSize() - count; i < frame.getStackSize(); i++) arguments.add(frame.getStack(i));
        return arguments;
    }

    private void readCall(@NotNull MethodInsnNode call, @NotNull List<Expr> arguments, @NotNull MethodId method, int depth, @NotNull List<HudStep> steps) {
        Arguments described = this.describe(call, arguments, method);
        HudStep.Kind kind = null;
        String text = this.classes.displayName(call.owner) + "." + call.name;
        if (this.names.isStratum(call.owner, call.name)) {
            steps.add(new HudStep(depth, HudStep.Kind.STRATUM, call.name, ""));
            return;
        } else if (isTransform(call, this.names)) {
            steps.add(new HudStep(depth, HudStep.Kind.TRANSFORM, call.name, described.details));
            return;
        } else if (this.names.isSink(call.owner, call.desc)) {
            kind = HudStep.Kind.DRAW;
        } else {
            List<MethodId> methods = this.drawing.drawingTargets(call);
            if (methods.stream().anyMatch(target -> this.names.isGraphics(target.owner()))) {
                kind = HudStep.Kind.DRAW;
                if (call.owner.equals(this.names.graphics())) text = call.name;
            } else if (!methods.isEmpty() || !this.drawing.drawingLambdaCreators(call).isEmpty()) {
                kind = HudStep.Kind.CALL;
                SortedSet<String> targets = methods.size() > MAX_TARGETS ? null : this.followCall(call, methods);
                if (targets == null) text += HudStep.UNCLEAR;
                else if (targets.isEmpty()) text += HudStep.NOT_HUD;
                else if (targets.size() > 1 || !targets.first().equals(text)) text += HudStep.TARGETS + String.join(", ", targets);
            } else if (this.isHandover(call)) {
                kind = HudStep.Kind.HANDOVER;
                if (call.name.equals("<init>")) text = this.classes.displayName(call.owner);
            }
        }
        if (kind != null) steps.add(new HudStep(depth, kind, text + described.structure, described.details));
        for (Expr argument : arguments) {
            if (kind == null) this.readLambda(argument, text + described.structure, method, depth, steps);
            else if (argument.lambda() != null && this.drawing.draws(argument.lambda())) this.readLambdaBody(argument.lambda(), method, depth + 1, steps);
        }
        if (call.name.equals("<init>") && GameClasses.isAnonymous(call.owner)) this.readAnonymousClass(call.owner, depth, steps);
    }

    /** Follows everything a call can run, and returns the names of it without parameters. */
    private SortedSet<String> followCall(@NotNull MethodInsnNode call, @NotNull List<MethodId> methods) {
        Set<MethodId> all = new LinkedHashSet<>(methods);
        all.addAll(this.drawing.drawingLambdaCreators(call));
        // A static helper that happens to be in a screen class still draws into the HUD.
        if (call.getOpcode() != Opcodes.INVOKESTATIC) all.removeIf(method -> this.names.isNotHud(this.classes, method.owner()));
        all.forEach(this::follow);
        return all.stream().map(method -> HudMethod.shortName(this.classes.displayName(method))).collect(Collectors.toCollection(TreeSet::new));
    }

    /** Creating an anonymous class counts as calling its methods, because nothing else tells who calls them. */
    private void readAnonymousClass(@NotNull String name, int depth, @NotNull List<HudStep> steps) {
        List<MethodId> methods = this.drawing.drawingMethodsOf(name);
        if (methods.isEmpty()) return;
        methods.forEach(this::follow);
        String targets = methods.stream().map(method -> HudMethod.shortName(this.classes.displayName(method))).distinct().sorted().collect(Collectors.joining(", "));
        steps.add(new HudStep(depth, HudStep.Kind.CALL, this.classes.displayName(name) + ".<init>" + HudStep.TARGETS + targets, ""));
    }

    /** Checks if a call gives the graphics object to code outside of the game's own draw methods, for example to an event for mods. */
    private boolean isHandover(@NotNull MethodInsnNode call) {
        if (!call.name.equals("<init>") && this.classes.get(call.owner) != null) return false;
        return Arrays.stream(Type.getArgumentTypes(call.desc)).anyMatch(type -> type.getSort() == Type.OBJECT && type.getInternalName().equals(this.names.graphics()));
    }

    private static boolean isTransform(@NotNull MethodInsnNode call, @NotNull GuiNames names) {
        if (call.owner.equals(names.graphics())) return call.name.equals("enableScissor");
        return call.owner.startsWith("org/joml/Matrix3x2") && Set.of("translate", "scale", "rotate", "mul", "rotateAbout", "scaleAround").contains(call.name);
    }

    private void readLambda(@NotNull Expr value, @NotNull String receiver, @NotNull MethodId method, int depth, @NotNull List<HudStep> steps) {
        Lambda lambda = value.lambda();
        if (lambda == null || !this.drawing.draws(lambda)) return;
        steps.add(new HudStep(depth, HudStep.Kind.LAMBDA, receiver, ""));
        this.readLambdaBody(lambda, method, depth + 1, steps);
    }

    private void readLambdaBody(@NotNull Lambda lambda, @NotNull MethodId method, int depth, @NotNull List<HudStep> steps) {
        MethodId body = lambda.body();
        if (this.classes.isLambdaBody(body)) {
            this.read(body, List.of(), depth, steps);
            return;
        }
        // A method reference is the same thing as a lambda with a single call in it.
        int opcode = lambda.virtual() ? Opcodes.INVOKEVIRTUAL : Opcodes.INVOKESTATIC;
        List<Expr> arguments = Arrays.stream(Type.getArgumentTypes(body.descriptor())).map(type -> Expr.text(type.getSize(), this.classes.displayName(type))).toList();
        this.readCall(new MethodInsnNode(opcode, body.owner(), body.name(), body.descriptor()), arguments, method, depth, steps);
    }

    private record Arguments(@NotNull String structure, @NotNull String details) {}

    /** Splits the arguments of a call into the ones that say what gets drawn, and the ones that say where and how. */
    private Arguments describe(@NotNull MethodInsnNode call, @NotNull List<Expr> arguments, @NotNull MethodId method) {
        StringBuilder structure = new StringBuilder();
        List<String> details = new ArrayList<>();
        Type[] types = Type.getArgumentTypes(call.desc);
        int offset = arguments.size() - types.length;
        // Objects that only get handed through to another method say nothing about the look. In a draw call, they are the text or item.
        boolean passesOn = !this.names.isGraphics(call.owner) && !this.names.isSink(call.owner, call.desc) && !call.owner.endsWith("/ActiveTextCollector");
        for (int i = 0; i < types.length; i++) {
            Expr argument = arguments.get(offset + i);
            String type = types[i].getSort() == Type.OBJECT ? types[i].getInternalName() : "";
            if (type.equals(this.names.graphics()) || type.endsWith("/Font") || argument.lambda() != null) continue;
            if (!argument.textures().isEmpty()) {
                structure.append(' ').append(this.textureText(argument, method));
            } else if (type.endsWith("Pipeline")) {
                structure.append(' ').append(argument);
            } else if (Constants.isImage(types[i])) {
                structure.append(" <").append(argument.toString().startsWith("$") ? "parameter" : argument.toString()).append('>');
            } else if (!passesOn || types[i].getSort() < Type.ARRAY) {
                details.add(argument.toString());
            }
        }
        return new Arguments(structure.toString(), String.join(", ", details));
    }

    private String textureText(@NotNull Expr value, @NotNull MethodId method) {
        Set<String> textures = value.textures();
        if (textures.size() == 1) return textures.iterator().next();
        if (textures.size() <= MAX_INLINE_TEXTURES) return textures.stream().collect(Collectors.joining("|", "{", "}"));
        String name = value.isAnything() ? HudMethod.shortName(this.classes.displayName(this.drawing.home(method))) : value.toString();
        this.textureGroups.computeIfAbsent(name, key -> new TreeSet<>()).addAll(textures);
        return "<" + name + ">";
    }

    /** Finds HUD sprites in the assets that no code mentions. A new one means that something new gets picked by a data file. */
    private SortedSet<String> findOtherSprites(@NotNull HudSnapshot snapshot) {
        Set<String> used = new HashSet<>();
        for (HudMethod method : this.methods.values()) method.steps().forEach(step -> used.addAll(snapshot.texturesOf(step)));
        SortedSet<String> others = new TreeSet<>();
        for (String file : this.classes.resources()) {
            if (!file.startsWith(SPRITE_FOLDER + "hud/") || !file.endsWith(".png")) continue;
            String sprite = file.substring(SPRITE_FOLDER.length(), file.length() - ".png".length());
            if (!used.contains(sprite)) others.add(sprite);
        }
        return others;
    }

}
