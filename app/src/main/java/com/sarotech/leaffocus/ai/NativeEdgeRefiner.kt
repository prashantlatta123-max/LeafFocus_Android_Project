package com.sarotech.leaffocus.ai

object NativeEdgeRefiner {
    init {
        System.loadLibrary("leaffocus_native")
    }

    external fun fuseDepthWithHairMatte(
        depthArray: FloatArray,
        hairAlphaArray: FloatArray,
        rgbPixels: IntArray,
        width: Int,
        height: Int
    ): FloatArray
}
