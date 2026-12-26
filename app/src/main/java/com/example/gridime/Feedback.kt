package com.example.gridime

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.random.Random

/**
 * Sound and vibration for every keyboard action, in one place.
 *
 * Every sound pack shares the same eleven cues and the same meanings (see SoundPack):
 * physical ones (Soft, Thock, Tactile, Typewriter, Felt) and tonal ones (Chime, Glass,
 * Pop, Retro). Every pack has four letter sounds, rotated so the same one never plays
 * twice in a row. Tonal packs use C major pentatonic in pure ratios, so sounds never clash.
 * The files are made and checked by tools/sounds.py and tools/soundcheck.py, with the
 * rules in docs/brand/SOUND.md: one loudness order for all packs, held on any speaker.
 * The rule in every pack: ONE action = ONE hit, and one vibration pulse. [once] keeps it: whatever a press sets off,
 * the first sound is the only one, and nothing plays late. OneSoundTest presses everything and listens.
 *
 * Vibration and sound always fire together (the sound is started first: it takes longer to reach your ear), and every pulse starts with a short
 * full-power kick so small vibration motors spin up and the pulse is actually felt.
 */
class Feedback(context: Context) {

    private var settings = KeyboardSettings()

    // ---- Vibration -----------------------------------------------------------
    // Android 12+ has a VibratorManager; older versions hand out the Vibrator directly.
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)

    // ---- Sound ---------------------------------------------------------------
    private val audio: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)                 // follows media volume
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    /** One sound per event, loaded for the chosen pack. */
    private enum class Cue { MOVE, KEY, SPACE, DELETE, ON, OFF, LOCK, SELECT_ALL, CONFIRM, BACK, SEND }

    private val appContext = context.applicationContext

    /**
     * Sounds load in the background. A sound asked for just before it's ready waits here and
     * plays the moment it is, instead of being silently skipped (the first key press after
     * switching packs used to make no sound). Only the last one waits, and only for
     * [Design.SOUND_LATE_MS]: after that it would no longer belong to the press.
     */
    private class Waiting(val id: Int, val volume: Float, val since: Long)
    private val ready = HashSet<Int>()
    private var waiting: Waiting? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Speed: starting a sound or a vibration means a short call into Android's sound and
     * vibration services. On the keyboard's main thread every one of those calls made the
     * next button wait. They now run on their own little helper thread, so a press is
     * drawn straight away and the click and buzz follow in parallel.
     */
    private val worker = android.os.HandlerThread("inlay-feedback", android.os.Process.THREAD_PRIORITY_DISPLAY)
        .apply { start() }
    private val workerHandler = android.os.Handler(worker.looper)
    private var loadedPack: SoundPack? = null
    private val ids = IntArray(Cue.values().size)

    /** Extra "takes" for letters: real keys never sound identical twice. */
    private val keyTakes = mutableListOf<Int>()
    private var lastTake = -1

    /** Loads the pack's sounds, releasing the old ones. Only one pack is in memory at a time. */
    private fun loadPack(pack: SoundPack) {
        if (pack == loadedPack) return
        // On the helper thread, behind any sound of the old pack still on its way there: that one plays first
        val old = ids.filter { it != 0 } + keyTakes
        workerHandler.post { old.forEach { pool.unload(it) } }
        ready.clear()
        waiting = null
        keyTakes.clear()
        resourcesFor(pack).forEachIndexed { i, res -> ids[i] = pool.load(appContext, res, 1) }
        keyTakes += ids[Cue.KEY.ordinal]
        takesFor(pack).forEach { keyTakes += pool.load(appContext, it, 1) }
        lastTake = -1
        loadedPack = pack
    }

    /** A different take from last time, so fast typing never sounds machine-gunned. */
    private fun nextKeyTake(): Int {
        if (keyTakes.size <= 1) return ids[Cue.KEY.ordinal]
        var i = Random.nextInt(keyTakes.size - 1)
        if (i >= lastTake && lastTake >= 0) i++
        lastTake = i
        return keyTakes[i]
    }

    fun update(newSettings: KeyboardSettings) {
        settings = newSettings
        loadPack(newSettings.activeSoundPack)
    }

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            if (status != 0) return@setOnLoadCompleteListener
            ready += id
            waiting?.takeIf { it.id == id }?.let {
                waiting = null
                if (SystemClock.uptimeMillis() - it.since <= Design.SOUND_LATE_MS) playNow(id, it.volume)
            }
        }
        loadPack(settings.activeSoundPack)
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        workerHandler.removeCallbacksAndMessages(null)
        workerHandler.post {
            pool.release()
            worker.quitSafely()
        }
    }

    /**
     * A short phrase in the current pack, for trying packs in Settings:
     * two letters, a space, a letter, Enter. Sound only, no vibration.
     */
    fun sample() {
        val letter = { playId(nextKeyTake(), Design.SOUND_KEY) }
        phrase(listOf(0L to letter, 170L to letter, 340L to { play(Cue.SPACE, Design.SOUND_KEY) }, 520L to letter,
            760L to { play(Cue.CONFIRM, Design.SOUND_KEY) }))
    }

    /** Several sounds after each other, for listening to them in Settings ("Try every sound"). */
    fun tryOut(cues: List<() -> Unit>) = phrase(cues.mapIndexed { i, cue -> 350L + i * 450L to cue })

    /** One phrase at a time: a new one, or any press ([pressed]), ends the one playing, so two never run through each other. */
    private fun phrase(sounds: List<Pair<Long, () -> Unit>>) {
        handler.removeCallbacksAndMessages(PHRASE)
        val now = SystemClock.uptimeMillis()
        sounds.forEach { (at, sound) -> handler.postAtTime({ sound() }, PHRASE, now + at) }
    }

    // =====================================================================
    // ONE PRESS = ONE SOUND
    // =====================================================================
    /** Something has sounded since the last press. */
    private var sounded = false
    /** Something has sounded in this very moment (cleared as soon as the main thread has dealt with it). */
    private var busy = false
    private val free = Runnable { busy = false }

    /** A button or a finger went down: what follows belongs to it. Call it before anything else hears of the press. */
    fun pressed() {
        sounded = false
        busy = false
        handler.removeCallbacksAndMessages(PHRASE)
    }

    /**
     * Every sound and its vibration go through here. Two at the same moment are heard as one cheap double hit, so only
     * the first plays. That's a safety net: each action still asks for one sound only.
     */
    private inline fun once(sound: () -> Unit) {
        if (busy) return
        busy = true
        sounded = true
        handler.post(free)
        sound()
    }

    /** The highlight followed a press (a page opened, a setting moved the row): a tick, unless the press has been heard already. */
    fun followed() { if (!sounded) move() }

    /** The tour's "Done": the press that did it is its sound; only a silent one gets Enter's. */
    fun done() { if (!sounded) confirm() }

    // ---- The What's new sound showcase: any pack, sound only (no vibration), never saved ----
    /** Loads [pack] for the showcase. Call [update] with the real settings afterwards to go back to yours. */
    fun showcasePack(pack: SoundPack) = loadPack(pack)
    fun showcaseKey() = playId(nextKeyTake(), Design.SOUND_KEY)
    fun showcaseConfirm() = play(Cue.CONFIRM, Design.SOUND_KEY)

    // =====================================================================
    // EVENTS
    // =====================================================================

    /** The highlight moved to another key. */
    fun move() = once {
        if (settings.moveSounds) play(Cue.MOVE, Design.SOUND_MOVE)
        tick()
    }

    /** A letter, number or symbol was typed. */
    fun key() = once {
        playId(nextKeyTake(), Design.SOUND_KEY)
        click()
    }

    fun space() = once {
        play(Cue.SPACE, Design.SOUND_KEY)
        click()
    }

    fun delete() = once {
        play(Cue.DELETE, Design.SOUND_KEY)
        click()
    }

    /** Held delete: lighter, so a long run of deletes isn't tiring. */
    fun deleteRepeat() = once {
        play(Cue.DELETE, Design.SOUND_KEY * 0.6f)
        tick()
    }

    /** Something switched on: shift, symbols, select mode, clipboard. */
    fun on() = once {
        play(Cue.ON, Design.SOUND_MODIFIER)
        latch(heavy = false)
    }

    /** Something switched off. */
    fun off() = once {
        play(Cue.OFF, Design.SOUND_MODIFIER)
        click()
    }

    /** Caps lock. */
    fun lock() = once {
        play(Cue.LOCK, Design.SOUND_MODIFIER)
        latch(heavy = true)
    }

    fun selectAll() = once {
        play(Cue.SELECT_ALL, Design.SOUND_MODIFIER)
        latch(heavy = false)
    }

    /** Enter, paste, picking a clipboard item. */
    fun confirm() = once {
        play(Cue.CONFIRM, Design.SOUND_CONFIRM)
        click()
    }

    /** Enter held until it sends: the message leaves. The same firm press as Enter. */
    fun send() = once {
        play(Cue.SEND, Design.SOUND_CONFIRM)
        click()
    }

    /** Leaving a mode or a view with B, and undo. */
    fun back() = once {
        play(Cue.BACK, Design.SOUND_CONFIRM)
        tick()
    }

    // =====================================================================
    // VIBRATION PATTERNS
    // =====================================================================
    // Strength 0..10 sets both how long and how hard the motor runs.

    private fun tick() {
        val level = settings.moveStrength
        if (level <= 0) return
        pulse(bodyMs = 10L + level * 3L, amplitude = 120 + level * 13)
    }

    private fun click() {
        val level = settings.pressStrength
        if (level <= 0) return
        pulse(bodyMs = 18L + level * 4L, amplitude = 140 + level * 11)
    }

    /**
     * A single, weightier pulse for switches and triggers: longer and stronger than a
     * key press, with a gentle fade at the end instead of a second bump.
     * Rule: one action = one pulse. Actions differ by weight, never by counting pulses.
     */
    private fun latch(heavy: Boolean) {
        val level = settings.pressStrength
        if (level <= 0) return
        val body = 24L + level * 4L + if (heavy) 14L else 0L
        val amp = amplitude(165 + level * 8 + if (heavy) 15 else 0)
        waveform(
            longArrayOf(Design.HAPTIC_KICK_MS, body, 14L),
            intArrayOf(255, amp, amp / 3)                       // settle, don't stop dead
        )
    }

    /** One pulse: a full-power kick, then the body at the chosen strength. */
    private fun pulse(bodyMs: Long, amplitude: Int) {
        waveform(longArrayOf(Design.HAPTIC_KICK_MS, bodyMs), intArrayOf(255, amplitude(amplitude)))
    }

    private fun amplitude(value: Int) = value.coerceIn(1, 255)

    private fun waveform(timings: LongArray, amplitudes: IntArray) {
        if (!settings.vibration) return
        val v = vibrator?.takeIf { it.hasVibrator() } ?: return
        runCatching {
            val effect = if (v.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(timings, amplitudes, -1)
            } else {
                // Motor can only switch on and off: use the same timing, full power
                VibrationEffect.createWaveform(timings, IntArray(amplitudes.size) { if (amplitudes[it] > 0) 255 else 0 }, -1)
            }
            workerHandler.post { runCatching { vibrateAsTouch(v, effect) } }
        }
    }

    /**
     * Tag the pulse as touch feedback so it keeps working in silent mode.
     * Android 13+ has a dedicated "touch" tag; older versions use the closest audio tag.
     */
    private fun vibrateAsTouch(v: Vibrator, effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= 33) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
        }
    }

    // =====================================================================
    // SOUND
    // =====================================================================
    private fun play(cue: Cue, gain: Float) = playId(ids[cue.ordinal], gain)

    companion object {
        /** Marks a phrase's sounds, so ending it leaves everything else alone. */
        private val PHRASE = Any()

        /** The eleven cues of a pack, in [Cue] order. */
        internal fun resourcesFor(pack: SoundPack): IntArray = when (pack) {
            SoundPack.SOFT -> intArrayOf(
                R.raw.soft_move, R.raw.soft_type, R.raw.soft_space, R.raw.soft_delete, R.raw.soft_on,
                R.raw.soft_off, R.raw.soft_lock, R.raw.soft_select_all, R.raw.soft_confirm, R.raw.soft_back, R.raw.soft_send
            )
            SoundPack.THOCK -> intArrayOf(
                R.raw.thock_move, R.raw.thock_type, R.raw.thock_space, R.raw.thock_delete, R.raw.thock_on,
                R.raw.thock_off, R.raw.thock_lock, R.raw.thock_select_all, R.raw.thock_confirm, R.raw.thock_back, R.raw.thock_send
            )
            SoundPack.TACTILE -> intArrayOf(
                R.raw.tactile_move, R.raw.tactile_type, R.raw.tactile_space, R.raw.tactile_delete, R.raw.tactile_on,
                R.raw.tactile_off, R.raw.tactile_lock, R.raw.tactile_select_all, R.raw.tactile_confirm, R.raw.tactile_back, R.raw.tactile_send
            )
            SoundPack.TYPEWRITER -> intArrayOf(
                R.raw.typewriter_move, R.raw.typewriter_type, R.raw.typewriter_space, R.raw.typewriter_delete, R.raw.typewriter_on,
                R.raw.typewriter_off, R.raw.typewriter_lock, R.raw.typewriter_select_all, R.raw.typewriter_confirm, R.raw.typewriter_back, R.raw.typewriter_send
            )
            SoundPack.FELT -> intArrayOf(
                R.raw.felt_move, R.raw.felt_type, R.raw.felt_space, R.raw.felt_delete, R.raw.felt_on,
                R.raw.felt_off, R.raw.felt_lock, R.raw.felt_select_all, R.raw.felt_confirm, R.raw.felt_back, R.raw.felt_send
            )
            SoundPack.CHIME -> intArrayOf(
                R.raw.chime_move, R.raw.chime_type, R.raw.chime_space, R.raw.chime_delete, R.raw.chime_on,
                R.raw.chime_off, R.raw.chime_lock, R.raw.chime_select_all, R.raw.chime_confirm, R.raw.chime_back, R.raw.chime_send
            )
            SoundPack.GLASS -> intArrayOf(
                R.raw.glass_move, R.raw.glass_type, R.raw.glass_space, R.raw.glass_delete, R.raw.glass_on,
                R.raw.glass_off, R.raw.glass_lock, R.raw.glass_select_all, R.raw.glass_confirm, R.raw.glass_back, R.raw.glass_send
            )
            SoundPack.POP -> intArrayOf(
                R.raw.pop_move, R.raw.pop_type, R.raw.pop_space, R.raw.pop_delete, R.raw.pop_on,
                R.raw.pop_off, R.raw.pop_lock, R.raw.pop_select_all, R.raw.pop_confirm, R.raw.pop_back, R.raw.pop_send
            )
            SoundPack.RETRO -> intArrayOf(
                R.raw.retro_move, R.raw.retro_type, R.raw.retro_space, R.raw.retro_delete, R.raw.retro_on,
                R.raw.retro_off, R.raw.retro_lock, R.raw.retro_select_all, R.raw.retro_confirm, R.raw.retro_back, R.raw.retro_send
            )
            SoundPack.BRICK -> intArrayOf(
                R.raw.brick_move, R.raw.brick_type, R.raw.brick_space, R.raw.brick_delete, R.raw.brick_on,
                R.raw.brick_off, R.raw.brick_lock, R.raw.brick_select_all, R.raw.brick_confirm, R.raw.brick_back, R.raw.brick_send
            )
            SoundPack.INDIGO -> intArrayOf(
                R.raw.indigo_move, R.raw.indigo_type, R.raw.indigo_space, R.raw.indigo_delete, R.raw.indigo_on,
                R.raw.indigo_off, R.raw.indigo_lock, R.raw.indigo_select_all, R.raw.indigo_confirm, R.raw.indigo_back, R.raw.indigo_send
            )
            SoundPack.JEWEL -> intArrayOf(
                R.raw.jewel_move, R.raw.jewel_type, R.raw.jewel_space, R.raw.jewel_delete, R.raw.jewel_on,
                R.raw.jewel_off, R.raw.jewel_lock, R.raw.jewel_select_all, R.raw.jewel_confirm, R.raw.jewel_back, R.raw.jewel_send
            )
        }

        /** The three extra letter sounds of a pack (with the main one, four in all). */
        internal fun takesFor(pack: SoundPack): IntArray = when (pack) {
            SoundPack.SOFT -> intArrayOf(R.raw.soft_type1, R.raw.soft_type2, R.raw.soft_type3)
            SoundPack.THOCK -> intArrayOf(R.raw.thock_type1, R.raw.thock_type2, R.raw.thock_type3)
            SoundPack.TACTILE -> intArrayOf(R.raw.tactile_type1, R.raw.tactile_type2, R.raw.tactile_type3)
            SoundPack.TYPEWRITER -> intArrayOf(R.raw.typewriter_type1, R.raw.typewriter_type2, R.raw.typewriter_type3)
            SoundPack.FELT -> intArrayOf(R.raw.felt_type1, R.raw.felt_type2, R.raw.felt_type3)
            SoundPack.CHIME -> intArrayOf(R.raw.chime_type1, R.raw.chime_type2, R.raw.chime_type3)
            SoundPack.GLASS -> intArrayOf(R.raw.glass_type1, R.raw.glass_type2, R.raw.glass_type3)
            SoundPack.POP -> intArrayOf(R.raw.pop_type1, R.raw.pop_type2, R.raw.pop_type3)
            SoundPack.RETRO -> intArrayOf(R.raw.retro_type1, R.raw.retro_type2, R.raw.retro_type3)
            SoundPack.BRICK -> intArrayOf(R.raw.brick_type1, R.raw.brick_type2, R.raw.brick_type3)
            SoundPack.INDIGO -> intArrayOf(R.raw.indigo_type1, R.raw.indigo_type2, R.raw.indigo_type3)
            SoundPack.JEWEL -> intArrayOf(R.raw.jewel_type1, R.raw.jewel_type2, R.raw.jewel_type3)
        }

        /**
         * Volume slider 1..10 as a gain: every step is the same 2 dB, so each one sounds like
         * the same change. 10 = the files as mastered, the default 7 sits 6 dB below that
         * (room to go louder), and 1 is 18 dB below. 0 is off.
         */
        /** True when the device is on silent or vibrate (sounds then play only with "Play in silent mode" on). */
        fun silentNow(context: Context): Boolean =
            (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.ringerMode.let { it != null && it != AudioManager.RINGER_MODE_NORMAL }

        fun volumeGain(step: Int): Float =
            if (step <= 0) 0f else Math.pow(10.0, (Design.SOUND_STEP_DB * (step.coerceAtMost(10) - 10)) / 20.0).toFloat()
    }

    private fun playId(soundId: Int, gain: Float) {
        if (settings.soundVolume <= 0) return
        val level = volumeGain(settings.soundVolume)
        // A tiny loudness change keeps repeats from sounding robotic. Pitch never
        // changes: every sound is tuned to the same scale and must stay in tune.
        val jitter = 1f + (Random.nextFloat() * 2f - 1f) * Design.SOUND_GAIN_JITTER
        val volume = (level * gain * jitter).coerceIn(0f, 1f)
        if (soundId !in ready) {
            waiting = Waiting(soundId, volume, SystemClock.uptimeMillis())      // plays as soon as it has loaded
            return
        }
        playNow(soundId, volume)
    }

    /** Plays on the helper thread. Checking silent mode is itself a call into Android, so it happens there too. */
    private fun playNow(soundId: Int, volume: Float) {
        val playInSilent = settings.soundInSilent
        workerHandler.post {
            if (playInSilent || audio?.ringerMode == AudioManager.RINGER_MODE_NORMAL) pool.play(soundId, volume, volume, 1, 0, 1f)
        }
    }
}
