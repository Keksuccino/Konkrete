package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Knows what the static fields of the game contain, mainly which sprite or texture a constant stands for. */
final class Constants {

    /** Objects that stand for an image. A field or method with one of these types is the source of a picture. */
    private static final Set<String> IMAGE_TYPES = Set.of("net/minecraft/resources/Identifier", "net/minecraft/client/gui/components/WidgetSprites", "net/minecraft/client/gui/components/PlayerFaceExtractor");

    private final GameClasses classes;
    private final Map<String, Map<String, Expr>> fields = new HashMap<>();
    private final Map<MethodId, Set<String>> returnedTextures = new HashMap<>();

    Constants(@NotNull GameClasses classes) {
        this.classes = classes;
    }

    /** Gets what a static field contains, or just its name if that isn't known. */
    @NotNull
    Expr staticField(@NotNull FieldInsnNode insn) {
        int size = Type.getType(insn.desc).getSize();
        Expr value = this.fieldsOf(insn.owner).get(insn.name);
        if (value != null && value.isConstant()) return value.withSize(size);
        if (value != null && value.string() != null) return value;
        String name = this.classes.displayName(insn.owner) + "." + insn.name;
        if (value == null || value.textures().isEmpty()) return insn.desc.startsWith("L") ? Expr.named(name) : Expr.text(size, name);
        // A field with a single texture is nothing but a name for it, and the name can change without changing anything else.
        if (value.textures().size() == 1 && isImage(Type.getType(insn.desc))) return Expr.texture(value.textures().iterator().next());
        return Expr.text(size, name, value.textures());
    }

    /** Gets the textures that an object of a class can have in its fields, for example the sprites of all constants of an enum. */
    @NotNull
    Set<String> texturesOf(@NotNull String owner, @NotNull String fieldDescriptor) {
        if (!isImage(Type.getType(fieldDescriptor))) return Set.of();
        Set<String> textures = new TreeSet<>();
        this.fieldsOf(owner).values().forEach(value -> textures.addAll(value.textures()));
        return textures;
    }

    /** Gets the textures that a method of the game can return, for example the sprite of a heart type. */
    @NotNull
    Set<String> texturesReturnedBy(@NotNull MethodInsnNode call) {
        if (!this.hasImages(Type.getReturnType(call.desc))) return Set.of();
        MethodId method = this.classes.resolve(call.owner, call.name, call.desc);
        if (method == null || !this.classes.hasCode(method)) return Set.of();
        Set<String> known = this.returnedTextures.get(method);
        if (known != null) return known;
        this.returnedTextures.put(method, Set.of());
        Set<String> textures = new TreeSet<>();
        MethodNode code = this.classes.method(method);
        Frame<Expr>[] frames = this.analyze(method.owner(), code, List.of());
        for (int i = 0; i < frames.length; i++) {
            if (frames[i] != null && code.instructions.get(i).getOpcode() == Opcodes.ARETURN) textures.addAll(frames[i].getStack(frames[i].getStackSize() - 1).textures());
        }
        this.returnedTextures.put(method, textures);
        return textures;
    }

    /** Checks if objects of a type stand for images, which is also true for enums with a sprite in every constant. */
    private boolean hasImages(@NotNull Type type) {
        if (isImage(type)) return true;
        ClassNode node = type.getSort() == Type.OBJECT ? this.classes.get(type.getInternalName()) : null;
        return node != null && (node.access & Opcodes.ACC_ENUM) != 0 && this.fieldsOf(node.name).values().stream().anyMatch(value -> !value.textures().isEmpty());
    }

    static boolean isImage(@NotNull Type type) {
        Type element = type.getSort() == Type.ARRAY ? type.getElementType() : type;
        return element.getSort() == Type.OBJECT && IMAGE_TYPES.contains(element.getInternalName());
    }

    @NotNull
    Map<String, Expr> fieldsOf(@NotNull String owner) {
        Map<String, Expr> known = this.fields.get(owner);
        if (known != null) return known;
        Map<String, Expr> values = new TreeMap<>();
        // Has to be in the map before its code gets read, because static blocks use the fields of their own class.
        this.fields.put(owner, values);
        ClassNode node = this.classes.get(owner);
        if (node == null) return values;
        for (FieldNode field : node.fields) {
            if (field.value instanceof Number number) values.put(field.name, Expr.constant(Type.getType(field.desc).getSize(), number.doubleValue()));
            if (field.value instanceof String string) values.put(field.name, Expr.string(string));
        }
        MethodNode initializer = GameClasses.findMethod(node, "<clinit>", "()V");
        if (initializer == null) return values;
        Frame<Expr>[] frames = this.analyze(owner, initializer, List.of());
        for (int i = 0; i < frames.length; i++) {
            AbstractInsnNode insn = initializer.instructions.get(i);
            if (frames[i] == null || insn.getOpcode() != Opcodes.PUTSTATIC || !((FieldInsnNode) insn).owner.equals(owner)) continue;
            Expr value = frames[i].getStack(frames[i].getStackSize() - 1);
            values.merge(((FieldInsnNode) insn).name, value, Expr::merge);
        }
        return values;
    }

    /** Follows all values through a method. The result has one frame per instruction, {@code null} for code that never runs. */
    @NotNull
    Frame<Expr>[] analyze(@NotNull String owner, @NotNull MethodNode method, @Nullable List<Expr> parameters) {
        try {
            return new Analyzer<>(new ExprInterpreter(this.classes, this, parameters == null ? List.of() : parameters)).analyze(owner, method);
        } catch (AnalyzerException ex) {
            throw new IllegalStateException("Failed to read the code of " + owner + "." + method.name + method.desc, ex);
        }
    }

}
