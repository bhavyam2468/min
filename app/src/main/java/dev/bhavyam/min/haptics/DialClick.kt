package dev.bhavyam.min.haptics

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/** The click of a dial going round: a few recordings of one, in turn, as loud as the phone's own touch sounds (so silent when it is). */
class DialClick(context: Context) {

    private val pool = SoundPool.Builder().setMaxStreams(STREAMS).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val clicks = IntArray(KINDS) { i -> context.assets.openFd("sounds/click_${i + 1}.wav").use { pool.load(it, 1) } }
    private var next = 0

    /** [fast] (0 … 1) is how fast it goes round: faster clicks are a little higher. */
    fun click(fast: Float) {
        pool.play(clicks[next], VOLUME, VOLUME, 1, 0, 1f + fast * HIGHER)
        next = (next + 1) % KINDS
    }

    fun release() = pool.release()

    private companion object {
        const val KINDS = 3
        const val STREAMS = 4
        const val VOLUME = 0.8f
        const val HIGHER = 0.15f
    }
}
