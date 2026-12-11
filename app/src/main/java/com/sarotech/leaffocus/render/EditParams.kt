package com.sarotech.leaffocus.render

enum class BokehStyle(val id: Int, val label: String) {
    PLANAR(0, "Planar"),
    SWIRLY_BIOTAR(1, "Biotar Swirl"),
    CREAMY_SONNAR(2, "Sonnar Creamy"),
    ANAMORPHIC(3, "Anamorphic"),
    BUBBLE(4, "Bubble Flare")
}

enum class VintageFilter(val id: Int, val label: String) {
    NATURAL(0, "Natural DSLR"),
    KODAK_CLASSIC(1, "Kodak Classic"),
    SEPIA_HERITAGE(2, "Sepia Heritage"),
    SILVER_BW(3, "Silver B&W"),
    FADED_ALBUM(4, "Faded Album"),
    RETRO_70S(5, "70s Warm"),
    CCD_DIGICAM(6, "CCD 2000s")
}

data class EditParams(
    val focusDepth: Float = 0.80f,
    val aperture: Float = 0.55f,
    val bokehStyle: BokehStyle = BokehStyle.CREAMY_SONNAR,
    val highlightBoost: Float = 0.65f,
    val foregroundBlur: Boolean = true,
    val edgeFeather: Float = 0.35f,
    val brightness: Float = 0f,
    val contrast: Float = 0.08f,
    val saturation: Float = 0.05f,
    val warmth: Float = 0f,
    val sharpness: Float = 0.25f,
    val grain: Float = 0f,
    val vignette: Float = 0.12f,
    val vintageFilter: VintageFilter = VintageFilter.NATURAL
)
