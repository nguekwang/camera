package dev.nguekwang.camera

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.ParcelFileDescriptor

/** Records the microphone to an AAC file in an MP4 container (.m4a). */
class AudioRecording private constructor(
    private val recorder: MediaRecorder,
    private val fd: ParcelFileDescriptor,
) {
    /** The loudest sound since the last call, from 0 to 32767. */
    fun amplitude(): Int = runCatching { recorder.maxAmplitude }.getOrDefault(0)

    fun pause() = recorder.pause()

    fun resume() = recorder.resume()

    /** Stops and closes the file. Returns false if nothing usable was recorded. */
    fun stop(): Boolean {
        val ok = runCatching { recorder.stop() }.isSuccess
        recorder.release()
        fd.close()
        return ok
    }

    companion object {
        /** Starts recording into [fd]. Needs the RECORD_AUDIO permission. Throws if the mic is busy. */
        fun start(context: Context, fd: ParcelFileDescriptor): AudioRecording {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            try {
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioSamplingRate(44_100)
                recorder.setAudioEncodingBitRate(128_000)
                recorder.setOutputFile(fd.fileDescriptor)
                recorder.prepare()
                recorder.start()
            } catch (e: Exception) {
                recorder.release()
                throw e
            }
            return AudioRecording(recorder, fd)
        }
    }
}
