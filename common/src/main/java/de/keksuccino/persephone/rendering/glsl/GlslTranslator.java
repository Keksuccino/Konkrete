package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.rendering.glsl.GlslLexer.Range;
import de.keksuccino.persephone.rendering.glsl.GlslLexer.Token;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the code of a pass, which is made for Shadertoy or an old version of OpenGL, into code that Minecraft can compile for OpenGL and Vulkan.
 *
 * <p>The code of the pass itself keeps all of its lines, which the line numbers of errors depend on.</p>
 */
final class GlslTranslator {

    private static final Pattern VERSION_PATTERN = Pattern.compile("(?m)^\\s*#version\\s+.+$");
    private static final Pattern PRECISION_PATTERN = Pattern.compile("(?m)^\\s*precision\\s+\\w+\\s+\\w+\\s*;\\s*$");
    private static final Set<String> PRECISIONS = Set.of("highp", "mediump", "lowp");

    private final GlslEnvironment environment;
    private final GlslTarget target;
    private final GlslInterface shaderInterface;
    private final String code;
    private final int lineOffset;
    private final String renderArea;
    private final String renderTargetSize;
    private final String areaOffset;
    private final String areaSize;
    private final String uv;
    private final String output;
    private final String cornerAlpha;

    private GlslTranslator(@NotNull GlslEnvironment environment, @NotNull GlslTarget target, @NotNull GlslInterface shaderInterface, int lineOffset) {
        this.environment = environment;
        this.target = target;
        this.shaderInterface = shaderInterface;
        this.code = shaderInterface.code();
        this.lineOffset = lineOffset;
        this.renderArea = environment.getName(GlslBuiltIn.RENDER_AREA);
        this.renderTargetSize = environment.getName(GlslBuiltIn.RENDER_TARGET_SIZE);
        this.areaOffset = environment.getName(GlslBuiltIn.AREA_OFFSET);
        this.areaSize = environment.getName(GlslBuiltIn.AREA_SIZE);
        this.uv = environment.getInternalName("Uv");
        this.output = environment.getInternalName("OutputColor");
        this.cornerAlpha = environment.getInternalName("CornerAlpha");
    }

    /**
     * @return All ways to translate the code, the best one first. Empty if the code doesn't have the function that the mode needs.
     * @throws GlslSyntaxException With the lines of the given code.
     */
    @NotNull
    static List<GlslVariant> translate(@NotNull String code, @NotNull GlslMode mode, @NotNull GlslEnvironment environment, @NotNull GlslTarget target) throws GlslSyntaxException {
        String unified = blankHeader(code);
        String normalized = unified.strip();
        int lineOffset = GlslLexer.countLineBreaks(unified, unified.length() - unified.stripLeading().length());
        try {
            if (!GlslDirectives.needPreprocessing(normalized, mode)) {
                try {
                    return createTranslator(normalized, environment, target, lineOffset).createVariants(mode);
                } catch (GlslSyntaxException ex) {
                    // Some macros are too strange to get noticed before. If the preprocessor doesn't work either, the first error is the better one.
                    String preprocessed;
                    try {
                        preprocessed = GlslCompiler.preprocess(normalized, target.vulkan());
                    } catch (GlslSyntaxException ignored) {
                        throw ex;
                    }
                    return translatePreprocessed(preprocessed, mode, environment, target, lineOffset);
                }
            }
            return translatePreprocessed(GlslCompiler.preprocess(normalized, target.vulkan()), mode, environment, target, lineOffset);
        } catch (GlslSyntaxException ex) {
            throw new GlslSyntaxException(ex.getProblems().stream().map(problem -> (problem.line() > 0) ? new GlslProblem(problem.line() + lineOffset, problem.message()) : problem).toList());
        }
    }

    @NotNull
    private static List<GlslVariant> translatePreprocessed(@NotNull String preprocessed, @NotNull GlslMode mode, @NotNull GlslEnvironment environment, @NotNull GlslTarget target, int lineOffset) throws GlslSyntaxException {
        String blanked = blankHeader(preprocessed);
        // The preprocessor keeps the header that it got, and the header has no version anymore now
        int removedLines = GlslLexer.countLineBreaks(blanked, blanked.length() - blanked.stripLeading().length());
        int headerOffset = removedLines - GlslCompiler.HEADER_LINES;
        try {
            return createTranslator(blanked.strip(), environment, target, lineOffset + headerOffset).createVariants(mode);
        } catch (GlslSyntaxException ex) {
            throw new GlslSyntaxException(ex.getProblems().stream().map(problem -> (problem.line() > 0) ? new GlslProblem(Math.max(1, problem.line() + headerOffset), problem.message()) : problem).toList());
        }
    }

    @NotNull
    private static GlslTranslator createTranslator(@NotNull String code, @NotNull GlslEnvironment environment, @NotNull GlslTarget target, int lineOffset) throws GlslSyntaxException {
        return new GlslTranslator(environment, target, GlslInterface.extract(code, environment, target.cornerRadii()), lineOffset);
    }

    /**
     * Unifies the line breaks and removes the version and the precisions, because the translated code has its own version and OpenGL has no precisions. No line gets removed.
     */
    @NotNull
    private static String blankHeader(@NotNull String code) {
        String unified = code.replace('\uFEFF', ' ').replace("\r\n", "\n").replace('\r', '\n');
        String masked = GlslLexer.maskComments(unified);
        List<Range> ranges = new ArrayList<>();
        for (Pattern pattern : List.of(VERSION_PATTERN, PRECISION_PATTERN)) {
            Matcher matcher = pattern.matcher(masked);
            while (matcher.find()) ranges.add(new Range(matcher.start(), matcher.end()));
        }
        return GlslLexer.blank(unified, ranges);
    }

    @NotNull
    private List<GlslVariant> createVariants(@NotNull GlslMode mode) {
        List<Token> tokens = GlslLexer.tokenize(this.code);
        boolean hasMain = this.hasFunction(tokens, "main");
        boolean hasMainImage = this.hasFunction(tokens, "mainImage");
        String vertexCode = this.createVertexCode();
        List<GlslVariant> variants = new ArrayList<>(3);
        if (mode.allowsMain() && hasMain) {
            boolean ownOutputFirst = (this.findOwnOutput(tokens) != null) && !GlslLexer.containsWord(GlslLexer.maskComments(this.code), "gl_FragColor");
            variants.add(this.createMainVariant(ownOutputFirst ? GlslVariant.Kind.OWN_OUTPUT : GlslVariant.Kind.FRAG_COLOR, vertexCode, tokens));
            variants.add(this.createMainVariant(ownOutputFirst ? GlslVariant.Kind.FRAG_COLOR : GlslVariant.Kind.OWN_OUTPUT, vertexCode, tokens));
        }
        if (mode.allowsShadertoy() && hasMainImage) {
            variants.add((mode == GlslMode.AUTO_PREFER_MAIN) ? variants.size() : 0, this.createShadertoyVariant(vertexCode, tokens));
        }
        return variants;
    }

    @NotNull
    private GlslVariant createShadertoyVariant(@NotNull String vertexCode, @NotNull List<Token> tokens) {
        String color = this.environment.getInternalName("Color");
        // An unused main can't just get renamed, because it could use gl_FragColor, which doesn't compile in this variant
        String code = GlslLexer.blank(this.code, this.findFunctionDefinitions(tokens, "main"));
        StringBuilder end = new StringBuilder("\nvoid main() {\n");
        end.append("    vec4 ").append(color).append(" = vec4(0.0);\n");
        end.append("    mainImage(").append(color).append(", gl_FragCoord.xy - ").append(this.areaOffset).append(");\n");
        if (this.target.image()) {
            end.append("    ").append(this.output).append(" = vec4(").append(color).append(".rgb, ").append(color).append(".a * ").append(this.environment.getName(GlslBuiltIn.OPACITY)).append(");\n");
            if (this.target.cornerRadii()) this.appendCornerCut(end, this.output);
        } else {
            // Buffers often use alpha to remember something, so the opacity must not change it
            end.append("    ").append(this.output).append(" = ").append(color).append(";\n");
        }
        end.append("}\n");
        return this.createVariant(GlslVariant.Kind.SHADERTOY, vertexCode, this.createFragmentStart(true), this.addOutputLocation(code), end);
    }

    @NotNull
    private GlslVariant createMainVariant(@NotNull GlslVariant.Kind kind, @NotNull String vertexCode, @NotNull List<Token> tokens) {
        boolean ownOutput = kind == GlslVariant.Kind.OWN_OUTPUT;
        StringBuilder start = this.createFragmentStart(!ownOutput);
        if (!ownOutput) start.append("#define gl_FragColor ").append(this.output).append('\n');
        StringBuilder end = new StringBuilder();
        String output = ownOutput ? this.findOwnOutput(tokens) : this.output;
        if (this.target.cornerRadii() && (output != null)) {
            // The main of the shader becomes a normal function, so the corners get cut whatever it does and wherever it returns
            String main = this.environment.getInternalName("Main");
            start.append("#define main ").append(main).append('\n');
            end.append("\n#undef main\nvoid main() {\n    ").append(main).append("();\n");
            this.appendCornerCut(end, output);
            end.append("}\n");
        }
        return this.createVariant(kind, vertexCode, start, this.addOutputLocation(this.code), end);
    }

    @NotNull
    private GlslVariant createVariant(@NotNull GlslVariant.Kind kind, @NotNull String vertexCode, @NotNull StringBuilder start, @NotNull String code, @NotNull StringBuilder end) {
        int firstLine = GlslLexer.countLineBreaks(start, start.length()) + 1;
        int lineCount = GlslLexer.countLineBreaks(code, code.length()) + 1;
        String fragmentCode = start.append(code).append('\n').append(end).toString();
        return new GlslVariant(kind, vertexCode, fragmentCode, this.shaderInterface, firstLine, lineCount, this.lineOffset);
    }

    @NotNull
    private StringBuilder createFragmentStart(boolean declareOutput) {
        StringBuilder start = new StringBuilder(GlslCompiler.HEADER);
        start.append("layout(location = 0) in vec2 ").append(this.uv).append(";\n");
        if (declareOutput) start.append("layout(location = 0) out vec4 ").append(this.output).append(";\n");
        start.append("#define iGlobalTime iTime\n");
        // The compiler knows both words only as types of Vulkan, so code that uses them as functions wouldn't compile. Shaders can't get cube textures, but copied code can still contain unused functions for
        // them, or its own textureCube that reads a normal texture.
        start.append("#define texture2D texture\n");
        start.append("#define textureCube texture\n");
        start.append(this.shaderInterface.samplerDeclarations());
        start.append(this.shaderInterface.blockDeclaration());
        if (this.target.cornerRadii()) this.appendCornerAlphaFunction(start);
        return start;
    }

    /**
     * Adds a function that returns 0 outside of the round corners, 1 inside of them, and something in between for the pixels on their edges.
     */
    private void appendCornerAlphaFunction(@NotNull StringBuilder code) {
        String radii = GlslInterface.getCornerRadiiName(this.environment);
        code.append("float ").append(this.cornerAlpha).append("() {\n");
        code.append("    vec2 halfSize = ").append(this.areaSize).append(" * 0.5;\n");
        code.append("    vec2 position = gl_FragCoord.xy - ").append(this.areaOffset).append(" - halfSize;\n");
        code.append("    vec2 sideRadii = (position.x < 0.0) ? ").append(radii).append(".xw : ").append(radii).append(".yz;\n");
        code.append("    float radius = (position.y > 0.0) ? sideRadii.x : sideRadii.y;\n");
        code.append("    vec2 corner = abs(position) - halfSize + radius;\n");
        code.append("    float edge = min(max(corner.x, corner.y), 0.0) + length(max(corner, 0.0)) - radius;\n");
        code.append("    return clamp(0.5 - edge, 0.0, 1.0);\n");
        code.append("}\n");
    }

    private void appendCornerCut(@NotNull StringBuilder code, @NotNull String output) {
        if (!this.target.blend()) code.append("    ").append(output).append(".a = 1.0;\n");
        code.append("    ").append(output).append(".a *= ").append(this.cornerAlpha).append("();\n");
    }

    @NotNull
    private String createVertexCode() {
        // Local variables that start with the prefix can't clash with an own uniform, because uniforms that start with it are always known
        String prefix = this.environment.getPrefix();
        StringBuilder code = new StringBuilder(GlslCompiler.HEADER);
        code.append(this.shaderInterface.blockDeclaration());
        code.append("layout(location = 0) out vec2 ").append(this.uv).append(";\n");
        code.append("void main() {\n");
        code.append("    const vec2 ").append(prefix).append("Vertices[6] = vec2[6](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 1.0));\n");
        code.append("    vec2 ").append(prefix).append("Uv = ").append(prefix).append("Vertices[gl_VertexIndex];\n");
        code.append("    vec2 ").append(prefix).append("Pixel = ").append(this.renderArea).append(".xy + ").append(prefix).append("Uv * ").append(this.renderArea).append(".zw;\n");
        code.append("    gl_Position = vec4(").append(prefix).append("Pixel / ").append(this.renderTargetSize).append(" * 2.0 - 1.0, 0.0, 1.0);\n");
        // Only the visible part of the area gets drawn, but 0 to 1 always goes over the whole area
        code.append("    ").append(this.uv).append(" = (").append(prefix).append("Pixel - ").append(this.areaOffset).append(") / ").append(this.areaSize).append(";\n");
        code.append("}\n");
        return code.toString();
    }

    private boolean hasFunction(@NotNull List<Token> tokens, @NotNull String name) {
        for (int i = 0; (i + 2) < tokens.size(); i++) {
            if (tokens.get(i).is("void") && tokens.get(i + 1).is(name) && tokens.get(i + 2).is("(") && !GlslLexer.isInDirective(this.code, tokens.get(i).start())) return true;
        }
        return false;
    }

    /**
     * Only finds functions with a body, no declarations in advance.
     */
    @NotNull
    private List<Range> findFunctionDefinitions(@NotNull List<Token> tokens, @NotNull String name) {
        List<Range> ranges = new ArrayList<>();
        int depth = 0;
        for (int i = 0; (i + 3) < tokens.size(); i++) {
            Token token = tokens.get(i);
            if (token.is("{")) {
                depth++;
            } else if (token.is("}")) {
                depth = Math.max(0, depth - 1);
            } else if ((depth == 0) && token.is("void") && tokens.get(i + 1).is(name) && tokens.get(i + 2).is("(") && !GlslLexer.isInDirective(this.code, token.start())) {
                int parametersEnd = GlslLexer.findClosing(tokens, i + 2, "(", ")");
                if ((parametersEnd < 0) || ((parametersEnd + 1) >= tokens.size()) || !tokens.get(parametersEnd + 1).is("{")) continue;
                int end = GlslLexer.findClosing(tokens, parametersEnd + 1, "{", "}");
                if (end < 0) continue;
                ranges.add(new Range(token.start(), tokens.get(end).end()));
                i = end;
            }
        }
        return ranges;
    }

    /**
     * Minecraft needs a location for every output, but most shaders don't have one.
     */
    @NotNull
    private String addOutputLocation(@NotNull String code) {
        List<Token> tokens = GlslLexer.tokenize(code);
        for (int index = this.findOutput(tokens, 0); index >= 0; index = this.findOutput(tokens, index + 1)) {
            int start = tokens.get(index).start();
            if (GlslUniformParser.findLayoutStart(tokens, index) == start) return code.substring(0, start) + "layout(location = 0) " + code.substring(start);
        }
        return code;
    }

    /**
     * Returns the name of the first {@code out vec4} of the shader, or NULL if it has none.
     */
    @Nullable
    private String findOwnOutput(@NotNull List<Token> tokens) {
        int index = this.findOutput(tokens, 0);
        if (index < 0) return null;
        return PRECISIONS.contains(tokens.get(index + 1).text()) ? tokens.get(index + 3).text() : tokens.get(index + 2).text();
    }

    /**
     * Finds the next {@code out vec4} that is no parameter of a function.
     */
    private int findOutput(@NotNull List<Token> tokens, int startIndex) {
        int braces = 0;
        int brackets = 0;
        for (int i = 0; (i + 3) < tokens.size(); i++) {
            Token token = tokens.get(i);
            if (token.is("{")) {
                braces++;
            } else if (token.is("}")) {
                braces--;
            } else if (token.is("(")) {
                brackets++;
            } else if (token.is(")")) {
                brackets--;
            } else if ((i >= startIndex) && (braces == 0) && (brackets == 0) && token.is("out")) {
                int type = PRECISIONS.contains(tokens.get(i + 1).text()) ? (i + 2) : (i + 1);
                if (tokens.get(type).is("vec4") && !GlslLexer.isInDirective(this.code, token.start())) return i;
            }
        }
        return -1;
    }

}
