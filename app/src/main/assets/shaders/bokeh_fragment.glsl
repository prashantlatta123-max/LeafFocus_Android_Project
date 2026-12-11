#version 300 es
precision highp float;

in vec2 vTexCoord;
out vec4 fragColor;

uniform sampler2D uColorTex;
uniform sampler2D uDepthTex;
uniform sampler2D uHairAlphaTex;

uniform vec2 uTexelSize;
uniform float uFocusDepth;      // 0.0 (far) .. 1.0 (near)
uniform float uAperture;        // 0.0 (f/16) .. 1.0 (f/0.95)
uniform int uBokehStyle;        // 0: Planar, 1: Swirly Biotar, 2: Creamy Sonnar, 3: Anamorphic, 4: Bubble
uniform float uHighlightBoost;  // 0.0 .. 2.0
uniform float uForegroundBlur;  // 0.0 (off) .. 1.0 (on)
uniform float uEdgeFeather;     // 0.0 .. 1.0

const float GOLDEN_ANGLE = 2.39996323;
const int SAMPLES = 64;

float getCircleOfConfusion(float pixelDepth) {
    float signedDist = pixelDepth - uFocusDepth;
    if (signedDist > 0.0 && uForegroundBlur < 0.5) {
        return 0.0;
    }
    float deadZone = mix(0.035, 0.075, uEdgeFeather);
    float dist = max(0.0, abs(signedDist) - deadZone);
    return clamp(dist * uAperture * 44.0, 0.0, 40.0);
}

void main() {
    vec4 centerColor = texture(uColorTex, vTexCoord);
    float centerDepth = texture(uDepthTex, vTexCoord).r;
    float centerAlpha = texture(uHairAlphaTex, vTexCoord).r;
    float centerCoC = getCircleOfConfusion(centerDepth);

    if (centerCoC < 0.35 || uAperture < 0.01) {
        fragColor = centerColor;
        return;
    }

    vec3 accColor = vec3(0.0);
    float accWeight = 0.0;

    vec2 centeredUV = vTexCoord - vec2(0.5);
    float radialDist = length(centeredUV);

    for (int i = 0; i < SAMPLES; ++i) {
        float r = sqrt((float(i) + 0.5) / float(SAMPLES));
        float theta = float(i) * GOLDEN_ANGLE;
        vec2 offset = vec2(cos(theta), sin(theta)) * r;

        if (uBokehStyle == 1) {
            // Swirly Biotar lens distortion
            float swirl = radialDist * 0.50;
            offset = mat2(cos(swirl), -sin(swirl), sin(swirl), cos(swirl)) * offset;
            offset.x *= (1.0 - radialDist * 0.35);
        } else if (uBokehStyle == 3) {
            // Anamorphic Cinema vertical oval bokeh
            offset.x *= 0.52;
        }

        vec2 sampleUV = clamp(vTexCoord + offset * centerCoC * uTexelSize, vec2(0.001), vec2(0.999));
        vec3 sampleRGB = texture(uColorTex, sampleUV).rgb;
        float sampleDepth = texture(uDepthTex, sampleUV).r;
        float sampleAlpha = texture(uHairAlphaTex, sampleUV).r;
        float sampleCoC = getCircleOfConfusion(sampleDepth);

        // Zero-Halo Foreground Bleed Guard
        float bleedGuard = 1.0;
        if (centerDepth < uFocusDepth && sampleAlpha > 0.55) {
            bleedGuard = 0.0;
        }
        float cocWeight = smoothstep(0.0, centerCoC, sampleCoC + 0.5);

        float kernelShape = 1.0;
        if (uBokehStyle == 2) {
            kernelShape = exp(-r * r * 2.1); // Creamy Sonnar
        } else if (uBokehStyle == 4) {
            kernelShape = mix(0.65, 1.48, smoothstep(0.72, 0.96, r)); // Bubble Trioplan
        }

        float lum = dot(sampleRGB, vec3(0.2126, 0.7152, 0.0722));
        float specularWeight = 1.0 + pow(max(0.0, lum - 0.65), 2.0) * (uHighlightBoost * 6.0);

        float weight = bleedGuard * cocWeight * kernelShape * specularWeight;
        accColor += sampleRGB * weight;
        accWeight += weight;
    }

    vec3 blurredRGB = (accWeight > 0.0001) ? (accColor / accWeight) : centerColor.rgb;
    float fgBlend = smoothstep(0.35, 0.95, centerAlpha) * step(uFocusDepth - 0.05, centerDepth);
    vec3 finalRGB = mix(blurredRGB, centerColor.rgb, fgBlend);

    fragColor = vec4(finalRGB, 1.0);
}
