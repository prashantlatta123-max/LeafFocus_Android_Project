# Leaf Focus — Offline DSLR Portrait & Optical Bokeh Editor

- **App Name:** Leaf Focus
- **Developer:** Prashant Latta
- **Studio:** Saro Tech
- **Target Platform:** Android 11+ (API 30 to API 35+)
- **Mode:** 100% Offline (On-device GPU/NPU/CPU + Native C++ + OpenGL ES 3.0+)

## Key Features Included
1. **Zero-Halo Optical Bokeh Engine (`bokeh_fragment.glsl` + `EdgeGuidedFilter.cpp`):**
   - 4-Plane Depth Separation & Native C++ Edge-Guided Filter for crisp hair strands.
   - Foreground Bleed Guard prevents bright halos around subject edges.
   - 5 Optical Lens Bokeh Styles: **Planar**, **Biotar Swirl**, **Sonnar Creamy**, **Anamorphic Cinema**, and **Bubble Flare**.
2. **6 Classic Vintage Filters (`color_vintage_fragment.glsl`):**
   - Kodak Classic, Sepia Heritage, Silver Gelatin B&W, Faded Old Album, 70s Retro Warm, and 2000s CCD DigiCam.
3. **Snapseed-Style Dark UI (`EditorScreen.kt`):**
   - Minimal full-bleed canvas, Open, Undo/Redo, Compare (Before/After), Export, LOOKS, and EDIT tools.
4. **GitHub Actions CI Ready (`.github/workflows/android-build.yml`):**
   - Push this project to a GitHub repository and GitHub Actions will automatically compile `app-debug.apk`.

## Adding Heavy Offline AI Weights (Optional Upgrade)
Place `depth_anything_v2_base_fp16.tflite` and `modnet_photographic_portrait.tflite` inside `app/src/main/assets/models/`.
(The app already includes a built-in fallback depth engine so it builds and runs immediately.)
