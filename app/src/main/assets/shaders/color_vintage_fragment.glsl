#version 300 es
precision highp float;

in vec2 vTexCoord;
out vec4 fragColor;

uniform sampler2D uInputTex;
uniform vec2 uTexelSize;

// Tune Image Controls (-1.0 to 1.0)
uniform float uBrightness;
uniform float uContrast;
uniform float uSaturation;
uniform float uWarmth;
uniform float uSharpness;
uniform float uGrain;
uniform float uVignette;

// 0: None (Natural DSLR)
// 1: Kodak Classic
// 2: Sepia Heritage
// 3: Silver Gelatin B&W
// 4: Faded Old Album
// 5: 70s Retro Warm
// 6: 2000s CCD DigiCam
uniform int uVintageFilter;

float rand(vec2 co) {
    return fract(sin(dot(co.xy, vec2(12.9898, 78.233))) * 43758.5453);
}

vec3 applyVintage(vec3 col, int mode) {
    float lum = dot(col, vec3(0.299, 0.587, 0.114));
    if (mode == 1) {
        // Kodak Point-and-Shoot Classic
        col.r = pow(col.r, 0.95) * 1.05;
        col.g = pow(col.g, 0.98) * 1.01;
        col.b = pow(col.b, 1.06) * 0.94;
        return mix(vec3(lum), col, 1.12);
    } else if (mode == 2) {
        // Sepia Heritage
        vec3 sepia = vec3(
            dot(col, vec3(0.393, 0.769, 0.189)),
            dot(col, vec3(0.349, 0.686, 0.168)),
            dot(col, vec3(0.272, 0.534, 0.131))
        );
        return mix(col, sepia, 0.88);
    } else if (mode == 3) {
        // Silver Gelatin B&W
        float bw = smoothstep(0.04, 0.96, lum);
        return vec3(bw);
    } else if (mode == 4) {
        // Faded Old Album (lifted blacks, soft contrast)
        vec3 faded = col * 0.82 + vec3(0.09, 0.08, 0.07);
        return mix(vec3(lum), faded, 0.78);
    } else if (mode == 5) {
        // 70s Retro Warm
        col = col * vec3(1.08, 1.01, 0.86) + vec3(0.03, 0.015, 0.0);
        return mix(vec3(lum), col, 0.92);
    } else if (mode == 6) {
        // 2000s CCD DigiCam (cool cyan-magenta cast + crisp contrast)
        col = (col - 0.5) * 1.12 + 0.5;
        col *= vec3(0.97, 1.01, 1.06);
        return col;
    }
    return col;
}

void main() {
    vec3 col = texture(uInputTex, vTexCoord).rgb;

    // Optical Micro-Sharpening
    if (uSharpness > 0.01) {
        vec3 blur = (
            texture(uInputTex, vTexCoord + vec2(uTexelSize.x, 0.0)).rgb +
            texture(uInputTex, vTexCoord - vec2(uTexelSize.x, 0.0)).rgb +
            texture(uInputTex, vTexCoord + vec2(0.0, uTexelSize.y)).rgb +
            texture(uInputTex, vTexCoord - vec2(0.0, uTexelSize.y)).rgb
        ) * 0.25;
        col = col + (col - blur) * (uSharpness * 1.6);
    }

    // Brightness & Contrast
    col += uBrightness * 0.25;
    col = (col - 0.5) * (1.0 + uContrast * 0.6) + 0.5;

    // Warmth
    col.r += uWarmth * 0.08;
    col.b -= uWarmth * 0.08;

    // Saturation
    float lum = dot(col, vec3(0.2126, 0.7152, 0.0722));
    col = mix(vec3(lum), col, 1.0 + uSaturation * 0.8);

    // Classic Vintage Filters
    col = applyVintage(clamp(col, 0.0, 1.0), uVintageFilter);

    // Film Grain
    if (uGrain > 0.01) {
        float n = (rand(vTexCoord * 800.0) - 0.5) * uGrain * 0.14;
        col += vec3(n);
    }

    // Soft Optical Vignette
    if (uVignette > 0.01) {
        float dist = distance(vTexCoord, vec2(0.5));
        float vig = smoothstep(0.85, 0.25, dist * (1.0 + uVignette * 0.65));
        col *= mix(1.0, vig, uVignette * 0.8);
    }

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
