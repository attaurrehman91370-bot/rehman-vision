package com.personal.aivideostudio

/** Keeps imported Music and Voiceover gain independent from embedded source-video mute. */
internal object IndependentAudioTrackPolicy {
    fun gain(isVoiceover: Boolean, voiceVolume: Float, musicVolume: Float, normalizationGain: Float, duckMusic: Boolean): Float {
        val requested = if (isVoiceover) voiceVolume * normalizationGain
        else musicVolume * normalizationGain * if (duckMusic) 0.28f else 1f
        return requested.coerceIn(0f, 2f)
    }
}
