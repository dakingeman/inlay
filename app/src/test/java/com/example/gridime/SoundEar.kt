package com.example.gridime

import android.media.AudioManager
import android.media.SoundPool
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.SparseIntArray
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.View
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSoundPool
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * Hears what a [Feedback] really plays: every sound that reaches Android, by name ("type", "on", "send"), and when, in
 * milliseconds since [start]. For the checks that one press makes one sound ([OneSoundTest]).
 */
class SoundEar(private val feedback: Feedback) {
    private fun <T> part(name: String): T {
        @Suppress("UNCHECKED_CAST") return Feedback::class.java.getDeclaredField(name).apply { isAccessible = true }.get(feedback) as T
    }
    private fun <T> part(pool: ShadowSoundPool, name: String): T {
        @Suppress("UNCHECKED_CAST") return ShadowSoundPool::class.java.getDeclaredField(name).apply { isAccessible = true }.get(pool) as T
    }
    private val pool = shadowOf(part<SoundPool>("pool"))
    private val worker = shadowOf(part<HandlerThread>("worker").looper)
    private val names = R.raw::class.java.fields.associate { it.getInt(null) to it.name }
    private val played = part<MutableList<ShadowSoundPool.Playback>>(pool, "playedSounds")
    private val files = part<SparseIntArray>(pool, "idToRes")
    private var since = 0L

    val heard = mutableListOf<Pair<Long, String>>()
    val sounds get() = heard.map { it.second.substringAfter('_') }
    override fun toString() = heard.joinToString(" ") { "${it.second} at ${it.first} ms" }.ifEmpty { "nothing" }

    /** The pretend sound service loads nothing by itself: now every file asked for so far is ready. */
    fun load() { for (i in 0 until files.size()) pool.notifyResourceLoaded(files.valueAt(i), true) }

    /** Takes down what has played up to now. */
    fun listen() {
        worker.idle()
        val now = SystemClock.uptimeMillis() - since
        // The four letter sounds are one to the ear
        played.toList().forEach { heard += now to names.getValue(files.get(it.soundId)).replace(Regex("_type\\d$"), "_type") }
        played.clear()
    }

    fun start() { listen(); heard.clear(); since = SystemClock.uptimeMillis() }

    /** Time goes by, one task of the app at a time, listening after each. */
    fun idle(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper()); val end = SystemClock.uptimeMillis() + ms
        while (true) {
            val next = looper.nextScheduledTaskTime.toMillis()
            if (next == 0L || next > end) break
            looper.runOneTask(); listen()
        }
        (end - SystemClock.uptimeMillis()).let { if (it > 0) ShadowSystemClock.advanceBy(Duration.ofMillis(it)) }
        listen()
    }

    /** Two sounds this close together are one cheap double hit to the ear. */
    fun doubled(within: Long = DOUBLE_MS) = heard.zipWithNext().any { (a, b) -> b.first - a.first < within }

    companion object {
        const val DOUBLE_MS = 30L          // (a held button repeats every 40 at its fastest)

        /** A button as Android delivers it: through the window, so the highlight also moves where the app leaves that to Android. */
        fun press(view: View, action: Int, code: Int, repeat: Int = 0) {
            val root = View::class.java.getMethod("getViewRootImpl").invoke(view) ?: return
            val t = SystemClock.uptimeMillis()
            root.javaClass.getMethod("dispatchInputEvent", InputEvent::class.java)
                .invoke(root, KeyEvent(t, t, action, code, repeat, 0, 11, 0, 0, InputDevice.SOURCE_GAMEPAD))
        }
    }
}
