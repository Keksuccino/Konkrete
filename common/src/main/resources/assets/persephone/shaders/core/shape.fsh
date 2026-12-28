#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <persephone:shape_coverage.glsl>

#ifdef TEXTURED
uniform sampler2D Sampler0;
#endif

// Offset from the center of the shape before the pose moved, rotated and scaled it, in GUI units. Y points down.
layout(location = 0) in vec2 shapePosition;
// The same position, but from (0, 0) at the top left corner to (1, 1) at the bottom right corner
layout(location = 1) in vec2 relativePosition;
// The fill is fillColor + fillTwist * x * y, with the relative position. The twist is 0 if there is no gradient, or only one in a single direction. All colors are premultiplied.
layout(location = 2) in vec4 fillColor;
layout(location = 3) flat in vec4 fillTwist;
// xy = half of the size, z = outline thickness (negative if only the outline is visible), w = exponent of the superellipse, or 0 for a rectangle
layout(location = 4) flat in vec4 shapeInfo;
// Rectangle: radii of the corners (top left, top right, bottom right, bottom left). Superellipse: x = middle of the arc, y = half of its length (radians, clockwise from the right)
layout(location = 5) flat in vec4 shapeDetails;
layout(location = 6) flat in vec4 outlineColor;
// xy = offset, z = standard deviation of the blur, w = spread
layout(location = 7) flat in vec4 shadowInfo;
layout(location = 8) flat in vec4 shadowColor;
#ifdef TEXTURED
// xy = UV of the top left corner, zw = UV of the bottom right corner
layout(location = 9) flat in vec4 textureRegion;
#endif

layout(location = 0) out vec4 fragColor;

const float PI = 3.14159265;
const float HALF_SQRT_2 = 0.70710678;

#ifdef TEXTURED
vec2 textureCoordinates() {
    vec2 lowest = min(textureRegion.xy, textureRegion.zw);
    vec2 highest = max(textureRegion.xy, textureRegion.zw);
    // Pixels at the edges can be a bit outside of the region, and linear filtering also reads the texels around the coordinates. Staying half a texel away from the edges of the region keeps
    // whatever is next to it out of the shape, like the neighbors in an atlas.
    vec2 middle = 0.5 * (lowest + highest);
    vec2 halfTexel = 0.5 / vec2(textureSize(Sampler0, 0));
    return clamp(mix(textureRegion.xy, textureRegion.zw, relativePosition), min(lowest + halfTexel, middle), max(highest - halfTexel, middle));
}
#endif

// The position relative to an arc: x = along its middle, y = away from its middle
vec2 toArcSpace(vec2 position, float arcMiddle) {
    float c = cos(arcMiddle);
    float s = sin(arcMiddle);
    return vec2(position.x * c + position.y * s, position.y * c - position.x * s);
}

// Coverage of the endless pie slice between both ends of the arc
float arcCoverage(vec2 position, vec4 footprint) {
    if (shapeDetails.y >= PI) {
        return 1.0;
    }
    vec2 opening = vec2(cos(shapeDetails.y), sin(shapeDetails.y));
    vec2 local = toArcSpace(position, shapeDetails.x);
    // The footprint gets rotated like the position, so the gradients can stay in the space of the arc
    vec4 localFootprint = vec4(toArcSpace(footprint.xy, shapeDetails.x), toArcSpace(footprint.zw, shapeDetails.x));
    float side = (local.y < 0.0) ? -1.0 : 1.0;
    float away = abs(local.y);
    float closeEnd = persephoneEdgeCoverage(away * opening.x - local.x * opening.y, vec2(-opening.y, side * opening.x), localFootprint);
    float otherEnd = persephoneEdgeCoverage(-away * opening.x - local.x * opening.y, vec2(-opening.y, -side * opening.x), localFootprint);
    // Both ends can only be in the same pixel if the slice or the gap is narrow. In all other cases, the line of the other end crosses pixels it has nothing to do with.
    if (opening.x > HALF_SQRT_2) {
        return max(closeEnd + otherEnd - 1.0, 0.0);
    }
    if (opening.x < -HALF_SQRT_2) {
        return min(closeEnd + otherEnd, 1.0);
    }
    return closeEnd;
}

// Coverage of the shape with its edge moved inwards
float shapeCoverage(float inset, vec4 footprint) {
    vec2 halfSize = shapeInfo.xy - inset;
    if (min(halfSize.x, halfSize.y) <= 0.0) {
        return 0.0;
    }
    if (shapeInfo.w > 0.0) {
        return persephoneSuperellipseCoverage(shapePosition, halfSize, shapeInfo.w, footprint);
    }
    return persephoneRoundedBoxCoverage(shapePosition, halfSize, max(shapeDetails - inset, 0.0), footprint);
}

// An edge blurred with a Gaussian blur, which this curve is very close to. It reaches exactly 0 at 2.6458 standard deviations (SHADOW_REACH in ShapeRenderState), so the quad of the shape doesn't cut it off.
float blurredEdge(float edgeDistance, float deviation) {
    float t = clamp(0.5 - edgeDistance / (2.0 * 2.6458 * deviation), 0.0, 1.0);
    return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
}

// Distance to where two shapes with these distances overlap. The corners between both edges have the given radius.
float roundedOverlap(float firstDistance, float secondDistance, float radius) {
    vec2 corner = vec2(firstDistance, secondDistance) + radius;
    return min(max(corner.x, corner.y), 0.0) + length(max(corner, 0.0)) - radius;
}

float shadowCoverage() {
    vec2 position = shapePosition - shadowInfo.xy;
    vec2 halfSize = shapeInfo.xy + shadowInfo.w;
    float shortHalf = min(halfSize.x, halfSize.y);
    if (shortHalf <= 0.0) {
        return 0.0;
    }
    // A blur makes corners rounder. This radius gives nearly the same result as really blurring the shape.
    float blurRadius = 1.75 * shadowInfo.z;
    float edgeDistance;
    if (shapeInfo.w > 0.0) {
        vec3 superellipse = persephoneSuperellipse(position, halfSize, shapeInfo.w);
        edgeDistance = (superellipse.x - 1.0) / max(length(superellipse.yz), 1.0E-6);
    } else {
        float radius = persephoneCornerRadius(position, shapeDetails);
        radius = (radius > 0.0) ? max(radius + shadowInfo.w, 0.0) : 0.0;
        vec2 boxDistance = abs(position) - halfSize;
        edgeDistance = roundedOverlap(boxDistance.x, boxDistance.y, min(length(vec2(radius, blurRadius)), shortHalf));
    }
    float width = 2.0 * shortHalf;
    if (shapeInfo.z < 0.0) {
        float outlineWidth = 2.0 * shadowInfo.w - shapeInfo.z;
        if (outlineWidth < width) {
            width = max(outlineWidth, 0.0);
            edgeDistance = max(edgeDistance, -edgeDistance - width);
        }
    }
    if (shapeInfo.w > 0.0 && shapeDetails.y < PI) {
        vec2 opening = vec2(cos(shapeDetails.y), sin(shapeDetails.y));
        vec2 local = toArcSpace(position, shapeDetails.x);
        local.y = abs(local.y);
        float sliceDistance = local.y * opening.x - local.x * opening.y;
        // If the closest point of the edge would be behind the center, the center itself is the closest point
        if (dot(local, opening) < 0.0) {
            sliceDistance = (sliceDistance < 0.0) ? -length(local) : length(local);
        }
        edgeDistance = roundedOverlap(edgeDistance, sliceDistance - shadowInfo.w, min(blurRadius, 0.5 * width));
    }
    // The opposite edge makes the shadow of narrow shapes weaker
    return max(blurredEdge(edgeDistance, shadowInfo.z) - blurredEdge(edgeDistance + width, shadowInfo.z), 0.0);
}

// True if the pixel only shows the fill, which is the case for most pixels of big shapes, so they can skip everything that is only needed at the edges. False if it's not sure.
bool isFarInside(vec4 footprint) {
    vec2 halfSize = shapeInfo.xy - abs(shapeInfo.z);
    // At least as big as the part of the pixel on one side of its center
    float pixel = 0.5 * dot(abs(footprint), vec4(1.0));
    if (shapeInfo.w == 0.0) {
        float radius = max(persephoneCornerRadius(shapePosition, shapeDetails) - abs(shapeInfo.z), 0.0);
        vec2 boxDistance = abs(shapePosition) - halfSize;
        return roundedOverlap(boxDistance.x, boxDistance.y, radius) < -pixel;
    }
    // Everything inside of the ellipse is also inside of superellipses with a higher exponent
    vec2 relative = shapePosition / halfSize;
    float margin = 1.0 - pixel / min(halfSize.x, halfSize.y);
    return shapeInfo.w >= 2.0 && shapeDetails.y >= PI && min(halfSize.x, halfSize.y) > pixel && dot(relative, relative) < margin * margin;
}

void main() {
    vec4 footprint = persephonePixelFootprint(shapePosition);
    vec4 color = fillColor + fillTwist * (relativePosition.x * relativePosition.y);
#ifdef TEXTURED
    vec4 texel = texture(Sampler0, textureCoordinates());
    color *= vec4(texel.rgb * texel.a, texel.a);
#endif

    // An outline without a fill also has a shadow on its inner side
    bool hasInnerShadow = shapeInfo.z < 0.0 && shadowColor.a > 0.0;
    if (hasInnerShadow || !isFarInside(footprint)) {
        float whole = shapeCoverage(0.0, footprint);
        float inside = (shapeInfo.z != 0.0 && whole > 0.0) ? shapeCoverage(abs(shapeInfo.z), footprint) : whole;
        if (shapeInfo.w > 0.0) {
            float arc = arcCoverage(shapePosition, footprint);
            whole *= arc;
            inside *= arc;
        }
        float outline = max(whole - inside, 0.0);
        // The fill and the outline share the pixels between them, so nothing behind the shape shines through there
        color = color * inside + outlineColor * outline;
        if (shadowColor.a > 0.0) {
            // Only around the shape, so it doesn't make translucent shapes darker
            color += shadowColor * (shadowCoverage() * (1.0 - ((shapeInfo.z < 0.0) ? outline : whole)));
        }
    }
    fragColor = color * vec4(ColorModulator.rgb * ColorModulator.a, ColorModulator.a);
}
