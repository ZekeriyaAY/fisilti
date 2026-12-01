package dev.fisilti.keyboard

import android.content.Context
import android.media.MediaRecorder
import android.os.SystemClock
import java.io.File

class Recording(val file: File, val durationMs: Long, val loudMs: Long)

class Recorder {
    private var recorder: MediaRecorder? = null
    private lateinit var file: File
    private var startedAt = 0L
    private var threshold = 0
    private var loudMs = 0L
    private var lastSampleAt = 0L
    private var maxReached = false

    fun start(context: Context, file: File, threshold: Int, onMaxDuration: () -> Unit) {
        this.file = file
        this.threshold = threshold
        loudMs = 0
        maxReached = false
        val r = MediaRecorder(context)
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(16_000)
            r.setAudioChannels(1)
            r.setAudioEncodingBitRate(32_000)
            r.setMaxDuration(5 * 60 * 1000)
            r.setOutputFile(file)
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    maxReached = true
                    onMaxDuration()
                }
            }
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            file.delete()
            throw e
        }
        recorder = r
        startedAt = SystemClock.elapsedRealtime()
        lastSampleAt = startedAt
    }

    fun sampleLevel(): Int {
        val level = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        val now = SystemClock.elapsedRealtime()
        if (level >= threshold) loudMs += now - lastSampleAt
        lastSampleAt = now
        return level
    }

    fun stop(): Recording? {
        sampleLevel()
        val r = recorder ?: return null
        recorder = null
        val duration = SystemClock.elapsedRealtime() - startedAt
        val ok = try {
            r.stop()
            true
        } catch (e: RuntimeException) {
            maxReached
        } finally {
            r.release()
        }
        if (!ok) {
            file.delete()
            return null
        }
        return Recording(file, duration, loudMs)
    }

    fun cancel() {
        stop()?.file?.delete()
    }
}
