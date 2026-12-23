package com.personal.aivideostudio

/** Chooses a power-of-two sample size that bounds both decoded bitmap dimensions. */
internal object BitmapDecodeSizing {
    fun inSampleSize(width: Int, height: Int, maxEdge: Int): Int {
        require(width > 0) { "Bitmap width must be positive." }
        require(height > 0) { "Bitmap height must be positive." }
        require(maxEdge > 0) { "Maximum bitmap edge must be positive." }

        val largestEdge = maxOf(width, height)
        var sample = 1
        while (largestEdge / sample > maxEdge && sample <= Int.MAX_VALUE / 2) {
            sample *= 2
        }
        return sample
    }
}
