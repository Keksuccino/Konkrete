#version 330
#extension GL_ARB_separate_shader_objects : require

// Converts the YUV planes of a video picture to RGB. The output has the size of the Y plane, and row 0 is the top of the picture in all textures.
// Videos with 8 bits and the colors of normal screens only need a matrix. The other ones define more:
//   DITHERED   for more than 8 bits per color channel
//   LIGHT_GAMMA, LIGHT_PQ or LIGHT_HLG   for colors that a normal screen can't show. The Java class LightMapping explains all steps
//   CONSTANT_LUMINANCE   together with LIGHT_GAMMA, see the Java class ConstantLuminance
// Videos also get converted without a shader, for example for thumbnails. The package media.video.decoder.color does that, so every change in here has to happen there too.

uniform sampler2D YSampler;
uniform sampler2D USampler;
uniform sampler2D VSampler;

layout(std140) uniform VideoInfo {
    // Every row turns (Y, U, V, 1) into one color channel
    vec4 RedRow;
    vec4 GreenRow;
    vec4 BlueRow;
    // xy = scale, zw = offset, from pixels of the picture to texture coordinates of the chroma planes
    vec4 ChromaTransform;
    // xyz = how much red, green and blue light of the video adds to the one of the screen
    vec4 RedLight;
    vec4 GreenLight;
    vec4 BlueLight;
    // x = gamma, y = gamut edge, z = highlight scale
    vec4 LightInfo;
    // x = for negative red, y = for positive red, zw = the same for blue
    vec4 ConstantLuminanceScales;
};

layout(location = 0) out vec4 fragColor;

#if defined(LIGHT_GAMMA) || defined(LIGHT_PQ) || defined(LIGHT_HLG)
#define LIGHT
#endif

#ifdef CONSTANT_LUMINANCE
const vec3 WEIGHTS = vec3(0.2627, 0.6780, 0.0593);
const float ALPHA = 1.09929683;
const float BETA = 0.01805397;

vec3 toSceneLight(vec3 color) {
    return mix(pow((color + ALPHA - 1.0) / ALPHA, vec3(1.0 / 0.45)), color / 4.5, lessThan(color, vec3(4.5 * BETA)));
}

float fromSceneLight(float light) {
    return light < BETA ? light * 4.5 : ALPHA * pow(light, 0.45) - (ALPHA - 1.0);
}

// Takes (V, Y, U), because that's the order in which red, green and blue need them
vec3 toRgb(vec3 vyu) {
    float red = vyu.y + vyu.x * (vyu.x < 0.0 ? ConstantLuminanceScales.x : ConstantLuminanceScales.y);
    float blue = vyu.y + vyu.z * (vyu.z < 0.0 ? ConstantLuminanceScales.z : ConstantLuminanceScales.w);
    vec3 color = clamp(vec3(red, vyu.y, blue), 0.0, 1.0);
    vec3 light = toSceneLight(color);
    color.g = fromSceneLight(max(light.g - WEIGHTS.r * light.r - WEIGHTS.b * light.b, 0.0) / WEIGHTS.g);
    return color;
}
#endif

#ifdef LIGHT
// Smaller numbers could be too small for some GPUs
const float MIN_LIGHT = 3.7252903E-9;
const float KNEE = 0.6;

vec3 toLight(vec3 color) {
#if defined(LIGHT_PQ)
    vec3 power = pow(color, vec3(32.0 / 2523.0));
    return pow(max(power - 0.8359375, 0.0) / (18.8515625 - 18.6875 * power), vec3(8192.0 / 1305.0));
#elif defined(LIGHT_HLG)
    return mix((exp((color - 0.55991073) / 0.17883277) + 0.28466892) / 12.0, color * color / 3.0, lessThanEqual(color, vec3(0.5)));
#else
    return pow(color, vec3(LightInfo.x));
#endif
}

vec3 toScreen(vec3 light) {
#ifdef LIGHT_HLG
    light *= 1000.0 / 203.0 * pow(max(dot(light, vec3(0.2126, 0.7152, 0.0722)), MIN_LIGHT), 0.2);
#endif
    float edge = LightInfo.y * max(max(light.r, light.g), max(light.b, MIN_LIGHT));
    light = mix(light, edge * edge / (2.0 * edge - min(light, edge)), lessThan(light, vec3(edge)));
    vec3 color = pow(light, vec3(1.0 / LightInfo.x));
#ifndef LIGHT_GAMMA
    float value = max(color.r, max(color.g, color.b));
    if (value > KNEE) {
        float x = (value - KNEE) / (1.0 - KNEE);
        x *= x;
        float mapped = min(KNEE + (1.0 - KNEE) * sqrt(x * (1.0 + x * LightInfo.z) / (1.0 + x)), 1.0);
        float factor = mapped / value;
        color = mix(color * factor, vec3(mapped), (1.0 - factor) * (1.0 - factor));
    }
#endif
    return color;
}
#endif

void main() {
    vec2 chromaCoord = gl_FragCoord.xy * ChromaTransform.xy + ChromaTransform.zw;
    vec4 yuv = vec4(texelFetch(YSampler, ivec2(gl_FragCoord.xy), 0).r, textureLod(USampler, chromaCoord, 0.0).r, textureLod(VSampler, chromaCoord, 0.0).r, 1.0);
    vec3 color = vec3(dot(RedRow, yuv), dot(GreenRow, yuv), dot(BlueRow, yuv));
#ifdef CONSTANT_LUMINANCE
    color = toRgb(color);
#endif
#ifdef LIGHT
    vec3 light = toLight(clamp(color, 0.0, 1.0));
    color = toScreen(vec3(dot(RedLight.rgb, light), dot(GreenLight.rgb, light), dot(BlueLight.rgb, light)));
#endif
#ifdef DITHERED
    // The GPU rounds to the nearest of 256 values. This moves the color by up to half a step, with a very even pattern (R2 sequence), so gradients have no visible steps
    color += (fract(dot(gl_FragCoord.xy, vec2(0.75487767, 0.56984029))) - 0.5) / 255.0;
#endif
    fragColor = vec4(color, 1.0);
}
