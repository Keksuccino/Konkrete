#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D SubtitleSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// Draws the subtitles above a video picture. Row 0 is the top in both textures, and the colors of the subtitles are multiplied with their alpha already.
void main() {
    fragColor = textureLod(SubtitleSampler, texCoord, 0.0);
}
