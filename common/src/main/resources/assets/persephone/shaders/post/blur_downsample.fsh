#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D BackgroundSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// The output has half the size of the input, rounded up, like BlurPlan#levelSize. Every texel averages the 4x4 input texels around its center with four bilinear samples between them.
void main() {
    vec2 inputSize = vec2(textureSize(BackgroundSampler, 0));
    vec2 outputSize = ceil(inputSize * 0.5);
    vec2 center = texCoord * outputSize * 2.0;
    vec4 sum = textureLod(BackgroundSampler, (center + vec2(-1.0, -1.0)) / inputSize, 0.0);
    sum += textureLod(BackgroundSampler, (center + vec2(1.0, -1.0)) / inputSize, 0.0);
    sum += textureLod(BackgroundSampler, (center + vec2(-1.0, 1.0)) / inputSize, 0.0);
    sum += textureLod(BackgroundSampler, (center + vec2(1.0, 1.0)) / inputSize, 0.0);
    fragColor = sum * 0.25;
}
