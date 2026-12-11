#include <jni.h>
#include <vector>
#include <cmath>
#include <algorithm>

static inline float luminanceFromArgb(jint argb) {
    float r = ((argb >> 16) & 0xFF) / 255.0f;
    float g = ((argb >> 8) & 0xFF) / 255.0f;
    float b = (argb & 0xFF) / 255.0f;
    return 0.2126f * r + 0.7152f * g + 0.0722f * b;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_sarotech_leaffocus_ai_NativeEdgeRefiner_fuseDepthWithHairMatte(
        JNIEnv* env,
        jobject /* this */,
        jfloatArray depthArray,
        jfloatArray hairAlphaArray,
        jintArray rgbPixels,
        jint width,
        jint height) {

    const int len = width * height;
    jfloat* depth = env->GetFloatArrayElements(depthArray, nullptr);
    jfloat* alpha = env->GetFloatArrayElements(hairAlphaArray, nullptr);
    jint* pixels = env->GetIntArrayElements(rgbPixels, nullptr);

    std::vector<float> fused(len, 0.0f);
    std::vector<float> refined(len, 0.0f);

    // Step 1: 4-Plane Optical Separation & Hair-Aware Fusion
    for (int i = 0; i < len; ++i) {
        float a = std::clamp(alpha[i], 0.0f, 1.0f);
        float d = std::clamp(depth[i], 0.0f, 1.0f);

        if (a > 0.92f) {
            fused[i] = std::max(d, 0.76f);
        } else if (a < 0.05f) {
            fused[i] = std::min(d, 0.64f);
        } else {
            float fgDepth = std::max(d, 0.76f);
            float bgDepth = std::min(d, 0.64f);
            fused[i] = a * fgDepth + (1.0f - a) * bgDepth;
        }
    }

    // Step 2: Fast Edge-Aware Joint Bilateral Pass (3x3) to lock depth to RGB hair edges
    const float sigmaColor = 0.08f;
    const float invTwoSigmaColorSq = 1.0f / (2.0f * sigmaColor * sigmaColor);

    for (int y = 0; y < height; ++y) {
        for (int x = 0; x < width; ++x) {
            int idx = y * width + x;
            float centerLum = luminanceFromArgb(pixels[idx]);
            float sumVal = 0.0f;
            float sumW = 0.0f;

            for (int dy = -1; dy <= 1; ++dy) {
                int ny = std::clamp(y + dy, 0, height - 1);
                for (int dx = -1; dx <= 1; ++dx) {
                    int nx = std::clamp(x + dx, 0, width - 1);
                    int nIdx = ny * width + nx;
                    float diffLum = luminanceFromArgb(pixels[nIdx]) - centerLum;
                    float w = std::exp(-(diffLum * diffLum) * invTwoSigmaColorSq);
                    sumVal += fused[nIdx] * w;
                    sumW += w;
                }
            }
            refined[idx] = (sumW > 1e-5f) ? (sumVal / sumW) : fused[idx];
        }
    }

    jfloatArray out = env->NewFloatArray(len);
    env->SetFloatArrayRegion(out, 0, len, refined.data());

    env->ReleaseFloatArrayElements(depthArray, depth, JNI_ABORT);
    env->ReleaseFloatArrayElements(hairAlphaArray, alpha, JNI_ABORT);
    env->ReleaseFloatArrayElements(rgbPixels, pixels, JNI_ABORT);
    return out;
}
