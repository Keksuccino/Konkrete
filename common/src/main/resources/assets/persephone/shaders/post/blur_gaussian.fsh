#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D BlurSampler;

// See BlurUniforms.Gaussian
layout(std140) uniform GaussianInfo {
    // xy = direction, z = sigma in texels, w = taps per side
    vec4 Kernel;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// One axis of a separable Gaussian. The input has the same size as the output. Two neighboring taps share one bilinear sample at their weighted center.
void main() {
    vec2 texelStep = Kernel.xy / vec2(textureSize(BlurSampler, 0));
    float falloff = -0.5 / (Kernel.z * Kernel.z);
    int taps = int(Kernel.w + 0.5);
    vec4 sum = textureLod(BlurSampler, texCoord, 0.0);
    float weightSum = 1.0;
    // MAX_TAPS comes from BlurKernel
    for (int tap = 1; tap <= MAX_TAPS; tap += 2) {
        if (tap > taps) {
            break;
        }
        float firstOffset = float(tap);
        float secondOffset = firstOffset + 1.0;
        float firstWeight = exp(firstOffset * firstOffset * falloff);
        float secondWeight = (tap < taps) ? exp(secondOffset * secondOffset * falloff) : 0.0;
        float weight = firstWeight + secondWeight;
        // Too small to be visible, and would divide by 0
        if (weight < 1.0e-8) {
            break;
        }
        vec2 offset = texelStep * ((firstOffset * firstWeight + secondOffset * secondWeight) / weight);
        sum += (textureLod(BlurSampler, texCoord + offset, 0.0) + textureLod(BlurSampler, texCoord - offset, 0.0)) * weight;
        weightSum += 2.0 * weight;
    }
    fragColor = sum / weightSum;
}
