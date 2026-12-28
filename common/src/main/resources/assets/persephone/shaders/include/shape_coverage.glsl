#ifndef PERSEPHONE_SHAPE_COVERAGE_GLSL
#define PERSEPHONE_SHAPE_COVERAGE_GLSL

// How much of a pixel a shape covers, from 0 to 1, for smooth edges at every size, rotation and tilt.
//
// Positions are relative to the center of the shape. They can have any unit, as long as the sizes have the same one.
//
// The footprint of the pixel is always the result of persephonePixelFootprint(position), called outside of branches, because derivatives are undefined in there. Never use the derivative of
// a distance instead: a distance has a crease at every corner, and GPUs calculate derivatives for blocks of 2x2 pixels, so depending on where the blocks start, some pixels at the corners
// would get too dark.

// How much the position changes to the next pixel, horizontally (xy) and vertically (zw).
vec4 persephonePixelFootprint(vec2 position) {
    return vec4(dFdx(position), dFdy(position));
}

// The part of the pixel that is on the inner side of a straight edge, which is exact, and very close for curves.
// The distance to the edge is negative on the inner side. The change is how much the distance grows or shrinks to the next pixel, horizontally and vertically.
float persephoneEdgeCoverage(float edgeDistance, vec2 change) {
    change = abs(change);
    // Moving an edge over a square pixel covers a triangle first, then a part that grows evenly, then a triangle again
    float wide = max(max(change.x, change.y), 1.0E-6);
    float narrow = max(min(change.x, change.y), 1.0E-6);
    float reach = 0.5 * (wide + narrow) - abs(edgeDistance);
    float triangle = clamp(reach, 0.0, narrow);
    float smallerPart = (triangle * triangle / (2.0 * narrow) + max(reach - narrow, 0.0)) / wide;
    return (edgeDistance > 0.0) ? smallerPart : 1.0 - smallerPart;
}

// Same as above, but with the gradient of the distance, which is the direction in which it grows, multiplied by how much it grows per unit.
float persephoneEdgeCoverage(float edgeDistance, vec2 gradient, vec4 footprint) {
    return persephoneEdgeCoverage(edgeDistance, vec2(dot(footprint.xy, gradient), dot(footprint.zw, gradient)));
}

float persephoneBoxCoverage(vec2 position, vec2 halfSize, vec4 footprint) {
    vec2 mirrored = abs(position);
    // Checks the opposite edges too, otherwise boxes that are thinner than a pixel would be too strong
    float x = persephoneEdgeCoverage(mirrored.x - halfSize.x, footprint.xz) + persephoneEdgeCoverage(-mirrored.x - halfSize.x, footprint.xz) - 1.0;
    float y = persephoneEdgeCoverage(mirrored.y - halfSize.y, footprint.yw) + persephoneEdgeCoverage(-mirrored.y - halfSize.y, footprint.yw) - 1.0;
    return max(x, 0.0) * max(y, 0.0);
}

// The radii are in the order (-x, -y), (+x, -y), (+x, +y), (-x, +y). If Y points down, this is top left, top right, bottom right, bottom left. If Y points up, the bottom comes first.
float persephoneCornerRadius(vec2 position, vec4 radii) {
    vec2 side = (position.x < 0.0) ? radii.xw : radii.yz;
    return (position.y < 0.0) ? side.x : side.y;
}

// No radius can be bigger than half of the shorter side. See persephoneCornerRadius for the order of the radii.
float persephoneRoundedBoxCoverage(vec2 position, vec2 halfSize, vec4 radii, vec4 footprint) {
    float coverage = persephoneBoxCoverage(position, halfSize, footprint);
    float radius = persephoneCornerRadius(position, radii);
    vec2 corner = abs(position) - halfSize + radius;
    if (radius > 0.0 && min(corner.x, corner.y) > 0.0) {
        float cornerDistance = max(length(corner), 1.0E-6);
        coverage = min(coverage, persephoneEdgeCoverage(cornerDistance - radius, corner / cornerDistance * sign(position), footprint));
    }
    return coverage;
}

// A superellipse is every point with |x / halfWidth|^exponent + |y / halfHeight|^exponent <= 1. 1 is a diamond, 2 an ellipse, 4 a squircle, and higher exponents get closer to a rectangle.
// Returns how far away the position is from the center (x), where 1 is the edge, and the gradient of that (yz).
vec3 persephoneSuperellipse(vec2 position, vec2 halfSize, float exponent) {
    vec2 relative = abs(position) / halfSize;
    // Only the ratio of both axes gets a power, because the power of the values themselves can be too big for a float
    float major = max(max(relative.x, relative.y), 1.0E-6);
    float ratio = max(min(relative.x, relative.y) / major, 1.0E-6);
    float ratioPower = pow(ratio, exponent - 1.0);
    float sum = 1.0 + ratioPower * ratio;
    float root = pow(sum, 1.0 / exponent);
    float slope = root / sum;
    vec2 gradient = (relative.x >= relative.y) ? vec2(slope, slope * ratioPower) : vec2(slope * ratioPower, slope);
    return vec3(major * root, gradient / halfSize * sign(position));
}

float persephoneSuperellipseCoverage(vec2 position, vec2 halfSize, float exponent, vec4 footprint) {
    vec3 superellipse = persephoneSuperellipse(position, halfSize, exponent);
    // The box only makes a difference for shapes that are thinner than a pixel
    return min(persephoneBoxCoverage(position, halfSize, footprint), persephoneEdgeCoverage(superellipse.x - 1.0, superellipse.yz, footprint));
}

#endif
