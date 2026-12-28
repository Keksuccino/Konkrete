#version 330
#extension GL_ARB_separate_shader_objects : require

#include <persephone:shape_coverage.glsl>

uniform sampler2D BlurSampler;

// See BlurUniforms.Composite. All positions and sizes are in pixels of the framebuffer, with the origin at the bottom left.
layout(std140) uniform CompositeInfo {
    // xy = center, zw = half size without the rotation
    vec4 Area;
    // Bottom left, bottom right, top right, top left
    vec4 CornerRadii;
    // Row-major 2x2 matrix that turns the offset of a pixel to the center back into the unrotated area
    vec4 Rotation;
    vec4 Tint;
    vec4 HeaderTint;
    // x = exponent of the ellipse or 0 for a rectangle, y = height of the header, z = opacity, w = strength of the blur or 0 if BlurSampler is empty
    vec4 Style;
    // xy = size of the framebuffer, z = framebuffer pixels per texel of BlurSampler, w = number of clip edges
    vec4 Target;
    // The edges of a rotated scissor: dot(xy, pixel) + z is the distance to the edge, negative on the inner side
    vec4 ClipEdges[MAX_CLIP_EDGES];
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

float clipCoverage(vec2 pixel) {
    int edges = int(Target.w + 0.5);
    float coverage = 1.0;
    for (int i = 0; i < MAX_CLIP_EDGES; i++) {
        if (i >= edges) {
            break;
        }
        // The edges are in framebuffer pixels already, so the footprint is exactly one pixel
        coverage *= persephoneEdgeCoverage(dot(ClipEdges[i].xy, pixel) + ClipEdges[i].z, ClipEdges[i].xy, vec4(1.0, 0.0, 0.0, 1.0));
    }
    return coverage;
}

// Cubic B-spline with four bilinear samples. It's smooth everywhere, while plain bilinear sampling would show the texels of the small level as diamonds.
vec3 sampleBlur(vec2 texel) {
    vec2 position = texel - 0.5;
    vec2 base = floor(position);
    vec2 f = position - base;
    vec2 f2 = f * f;
    vec2 f3 = f2 * f;
    vec2 w0 = (1.0 - 3.0 * f + 3.0 * f2 - f3) / 6.0;
    vec2 w1 = (4.0 - 6.0 * f2 + 3.0 * f3) / 6.0;
    vec2 w3 = f3 / 6.0;
    vec2 lowWeight = w0 + w1;
    vec2 highWeight = 1.0 - lowWeight;
    vec2 size = vec2(textureSize(BlurSampler, 0));
    vec2 low = (base - 0.5 + w1 / lowWeight) / size;
    vec2 high = (base + 1.5 + w3 / highWeight) / size;
    vec3 bottom = lowWeight.x * textureLod(BlurSampler, low, 0.0).rgb + highWeight.x * textureLod(BlurSampler, vec2(high.x, low.y), 0.0).rgb;
    vec3 top = lowWeight.x * textureLod(BlurSampler, vec2(low.x, high.y), 0.0).rgb + highWeight.x * textureLod(BlurSampler, high, 0.0).rgb;
    return lowWeight.y * bottom + highWeight.y * top;
}

float interleavedGradientNoise(vec2 pixel) {
    return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715))));
}

// Returns a premultiplied color: the blurred background with the tint on top, which covers the sharp background as much as the shape and the opacity say.
void main() {
    vec2 pixel = texCoord * Target.xy;
    vec2 offset = pixel - Area.xy;
    vec2 position = vec2(dot(Rotation.xy, offset), dot(Rotation.zw, offset));
    vec4 footprint = persephonePixelFootprint(position);

    float coverage = (Style.x > 0.0) ? persephoneSuperellipseCoverage(position, Area.zw, Style.x, footprint) : persephoneRoundedBoxCoverage(position, Area.zw, CornerRadii, footprint);
    float alpha = coverage * clipCoverage(pixel) * Style.z;
    if (alpha <= 0.0) {
        discard;
    }

    float headerCoverage = (Style.y > 0.0) ? persephoneEdgeCoverage(Area.w - Style.y - position.y, vec2(0.0, -1.0), footprint) : 0.0;
    vec4 tint = mix(Tint, HeaderTint, headerCoverage);
    float blurWeight = (1.0 - tint.a) * Style.w;
    vec3 color = tint.rgb * tint.a;
    if (blurWeight > 0.0) {
        color += sampleBlur(pixel / Target.z) * blurWeight;
        // The framebuffer only has 8 bits per channel, so smooth gradients would show steps without a bit of noise
        color += (interleavedGradientNoise(pixel) - 0.5) / 255.0;
    }
    fragColor = vec4(color, tint.a + blurWeight) * alpha;
}
