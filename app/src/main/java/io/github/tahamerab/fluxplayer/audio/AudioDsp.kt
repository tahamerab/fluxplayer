package io.github.tahamerab.fluxplayer.audio

/**
 * Audio DSP built on mpv's libavfilter bridge.
 * Night Mode = dynamic range compression (loud explosions tamed, dialogue lifted).
 * Equalizer = 5-band biquad chain with named presets. Both can be combined.
 */
object AudioDsp {
    val EQ_BANDS = listOf(60, 250, 1000, 4000, 12000)

    val EQ_PRESETS: Map<String, List<Int>> = mapOf(
        "Flat" to listOf(0, 0, 0, 0, 0),
        "Clear Voice" to listOf(-2, 1, 4, 5, 3),
        "Bass Boost" to listOf(7, 5, 1, 0, 0),
        "Headphones" to listOf(2, 0, 2, 3, 4),
        "Treble Boost" to listOf(0, 0, 1, 5, 7),
        "Late Night" to listOf(3, 2, 3, 2, 0)
    )

    private const val NIGHT_FILTER =
        "acompressor=threshold=0.089:ratio=9:attack=200:release=1000:makeup=8"

    /**
     * Bass Boost & Virtualizer as lavfi filters (bass / extrastereo).
     * mpv-filter based on purpose: it works identically on SW/HW/HW+ decoding
     * and on every Android version, with no AudioEffect session lifecycle risks.
     */
    fun extraFilters(bassBoost: Int, virtualizer: Int): List<String> {
        val out = mutableListOf<String>()
        if (bassBoost > 0) out += "bass=g=" + "%.1f".format(java.util.Locale.US, bassBoost / 100.0 * 12.0)
        if (virtualizer > 0) out += "extrastereo=m=" + "%.2f".format(java.util.Locale.US, 1.0 + virtualizer / 100.0 * 1.5)
        return out
    }

    fun buildChain(nightMode: Boolean, presetName: String, bassBoost: Int = 0, virtualizer: Int = 0): String {
        val parts = mutableListOf<String>()
        if (nightMode) parts += NIGHT_FILTER
        val gains = EQ_PRESETS[presetName] ?: EQ_PRESETS.getValue("Flat")
        if (gains.any { it != 0 }) {
            val eq = gains.mapIndexed { i, g ->
                "equalizer=f=${EQ_BANDS[i]}:width_type=o:width=1.2:g=$g"
            }.joinToString(":")
            parts += eq
        }
        parts += extraFilters(bassBoost, virtualizer)
        if (parts.isEmpty()) return ""
        return "lavfi=[" + parts.joinToString(",") + "]"
    }
}
