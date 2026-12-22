@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player.audiosync

import android.content.Context
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.player.audiosync.asr.AsrModel
import com.nuvio.tv.ui.screens.player.audiosync.asr.SharedRecognizer
import com.nuvio.tv.ui.screens.player.audiosync.asr.SpeechSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Receives read-ahead samples when available and fills uncovered regions from the player's PCM. */
internal class LiveCaptions(
    val source: String,
    private val player: ExoPlayer,
    private val context: Context,
    private val target: String,
) : Player.Listener, PlaybackPcmListener {
    private data class Segment(val start: Long, val audio: FloatArray, val generation: Int)

    private val timeline = SpeechTimeline()
    private val pending = Channel<Segment>(capacity = 36)
    private val cues = CaptionTimeline()
    private var generation = 0
    @Volatile private var format: Format? = null
    @Volatile private var decoder: AudioSyncDecoder? = null
    @Volatile var receivedAudio = false
        private set
    private lateinit var weights: SileroVadWeights

    fun textAt(position: Long) = cues.at(position)

    private fun startDecoder() {
        val epoch = ++generation
        decoder?.release()
        while (pending.tryReceive().isSuccess) { /* discard the old decoder queue */ }
        timeline.clear()
        receivedAudio = false
        fun analyzer() = SpeechAnalyzer(SileroVad(weights), timeline).apply {
            chunkListener = SpeechSegmenter(maxSegmentFrames = 76) { frame, audio ->
                pending.trySend(Segment(frame * 32L, audio, epoch))
            }
        }
        decoder = AudioSyncDecoder(analyzer(), analyzer(), allowVendorDecoders = false)
    }

    override fun onTracksChanged(tracks: Tracks) {
        format = tracks.selectedAudioFormat()
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int,
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK ||
            reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT ||
            reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
            startDecoder()
        }
    }

    fun wants(format: Format): Boolean {
        val selected = this.format ?: return false
        return AudioSubtitleSyncController.matches(format, selected) && decoder?.accepts(format) == true
    }

    fun sample(format: Format, timeUs: Long, data: ByteArray, offset: Int, size: Int) {
        if (timeUs >= 0 && wants(format)) decoder?.offer(format, timeUs, data, offset, size)
    }

    override fun wantsPlaybackPcm(mediaTimeUs: Long, durationUs: Long): Boolean =
        mediaTimeUs >= 0 && timeline.needsAnalysis(mediaTimeUs, durationUs)

    override fun onPlaybackPcm(mono: FloatArray, frames: Int, sampleRate: Int, mediaTimeUs: Long) {
        receivedAudio = true
        decoder?.offerPlaybackPcm(mono, frames, sampleRate, mediaTimeUs)
    }

    fun hasAudio() = receivedAudio || timeline.knownFrameCount() > 0

    /** Main-thread owner. Keep both recognition and model loading off playback threads. */
    suspend fun run() {
        weights = withContext(Dispatchers.IO) {
            context.resources.openRawResource(R.raw.silero_vad_v5_16k).use { SileroVadWeights.read(it) }
        }
        var acquired = false
        var translator: CaptionTranslator? = null
        try {
            format = player.currentTracks.selectedAudioFormat()
            startDecoder()
            player.addListener(this)
            AudioSyncTaps.captions = this
            if (target != "en") translator = CaptionTranslator(context, target)
            val recognizer = withContext(Dispatchers.IO) {
                SharedRecognizer.acquire(AsrModel.directory(context), threads = 2, lowMemory = true)
                    .also { acquired = true }
            }
            for (segment in pending) {
                currentCoroutineContext().ensureActive()
                val end = segment.start + segment.audio.size / 16L
                if (segment.generation != generation || player.currentPosition - end > 4_000) continue
                val sentence = withContext(Dispatchers.Default) {
                    captionSentence(recognizer.transcribe(segment.audio))
                }
                if (sentence.isBlank() || segment.generation != generation) continue
                val text = translator?.translate(sentence) ?: sentence
                if (segment.generation == generation) {
                    cues.add(segment.start, end, text, player.currentPosition)
                }
            }
        } finally {
            if (AudioSyncTaps.captions === this) AudioSyncTaps.captions = null
            player.removeListener(this)
            decoder?.release()
            pending.close()
            if (acquired) SharedRecognizer.release()
            translator?.close()
        }
    }
}
