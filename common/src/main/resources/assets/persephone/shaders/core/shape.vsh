#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 ShapePosition;
layout(location = 2) in vec4 ShapeInfo;
layout(location = 3) in vec4 ShapeDetails;
layout(location = 4) in vec4 ShadowInfo;
layout(location = 5) in vec4 FillTopLeft;
layout(location = 6) in vec4 FillTopRight;
layout(location = 7) in vec4 FillBottomRight;
layout(location = 8) in vec4 FillBottomLeft;
layout(location = 9) in vec4 OutlineColor;
layout(location = 10) in vec4 ShadowColor;
#ifdef TEXTURED
layout(location = 11) in vec4 TextureRegion;
#endif

// See shape.fsh
layout(location = 0) out vec2 shapePosition;
layout(location = 1) out vec2 relativePosition;
layout(location = 2) out vec4 fillColor;
layout(location = 3) flat out vec4 fillTwist;
layout(location = 4) flat out vec4 shapeInfo;
layout(location = 5) flat out vec4 shapeDetails;
layout(location = 6) flat out vec4 outlineColor;
layout(location = 7) flat out vec4 shadowInfo;
layout(location = 8) flat out vec4 shadowColor;
#ifdef TEXTURED
layout(location = 9) flat out vec4 textureRegion;
#endif

vec4 premultiply(vec4 color) {
    return vec4(color.rgb * color.a, color.a);
}

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    shapePosition = ShapePosition;
    relativePosition = ShapePosition / (2.0 * ShapeInfo.xy) + 0.5;
    // A gradient between four corners is topLeft + right * x + down * y + twist * x * y. Everything except the last part changes evenly, so the GPU can interpolate it between the vertices.
    vec4 topLeft = premultiply(FillTopLeft);
    vec4 topRight = premultiply(FillTopRight);
    vec4 bottomRight = premultiply(FillBottomRight);
    vec4 bottomLeft = premultiply(FillBottomLeft);
    fillColor = topLeft + (topRight - topLeft) * relativePosition.x + (bottomLeft - topLeft) * relativePosition.y;
    fillTwist = topLeft - topRight + bottomRight - bottomLeft;
    shapeInfo = ShapeInfo;
    shapeDetails = ShapeDetails;
    outlineColor = premultiply(OutlineColor);
    shadowInfo = ShadowInfo;
    shadowColor = premultiply(ShadowColor);
#ifdef TEXTURED
    textureRegion = TextureRegion;
#endif
}
