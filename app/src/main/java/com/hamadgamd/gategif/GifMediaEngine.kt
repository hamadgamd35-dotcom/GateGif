package com.hamadgamd.gategif

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * محرك وسائط GitGif المجاني والمحلي بالكامل:
 * 1. تحويل صورة واحدة إلى فيديو MP4 متحرك/ثابت بمدة قابلة للتخصيص.
 * 2. تحويل مجموعة صور إلى ملف GIF متحرك حقيقي.
 * 3. تحويل الصور المتعددة مع مقطع صوتي إلى فيديو متحرك MP4 جاهز للمشاركة.
 */
class GifMediaEngine(private val context: Context) {

    data class MediaCreationResult(
        val outputFile: File,
        val framesCount: Int,
        val hasAudio: Boolean,
        val durationSeconds: Double
    )

    private fun getOutputDirectory(): File {
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
            "GitGif_Exports"
        )
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun loadScaledBitmap(uri: Uri, targetWidth: Int = 480, targetHeight: Int = 480): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > targetWidth * 2 ||
                boundsOpts.outHeight / sampleSize > targetHeight * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val canvasBitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(canvasBitmap)
            canvas.drawColor(Color.BLACK)

            val scale = minOf(
                targetWidth.toFloat() / raw.width.toFloat(),
                targetHeight.toFloat() / raw.height.toFloat()
            )
            val scaledW = (raw.width * scale).toInt().coerceAtLeast(1)
            val scaledH = (raw.height * scale).toInt().coerceAtLeast(1)
            val left = (targetWidth - scaledW) / 2f
            val top = (targetHeight - scaledH) / 2f

            val scaledBitmap = Bitmap.createScaledBitmap(raw, scaledW, scaledH, true)
            canvas.drawBitmap(scaledBitmap, left, top, null)
            if (scaledBitmap != raw) scaledBitmap.recycle()
            raw.recycle()
            canvasBitmap
        } catch (_: Exception) {
            null
        }
    }

    /**
     * تحويل صورة واحدة إلى ملف فيديو MP4 (المدة الافتراضية 4 ثوانٍ)
     */
    fun createVideoFromSingleImage(
        imageUri: Uri,
        durationSeconds: Int = 4,
        width: Int = 480,
        height: Int = 480
    ): MediaCreationResult {
        val safeSeconds = durationSeconds.coerceIn(1, 60)
        val bitmap = loadScaledBitmap(imageUri, width, height)
            ?: throw IllegalArgumentException("تعذر قراءة الصورة المختارة لتحويلها إلى فيديو.")

        val outFile = File(getOutputDirectory(), "GitGif_Video_${System.currentTimeMillis()}.mp4")
        try {
            val totalMs = safeSeconds * 1000L
            encodeBitmapsToMp4(
                bitmaps = listOf(bitmap),
                outputFile = outFile,
                width = width,
                height = height,
                frameDurationMs = totalMs
            )
            return MediaCreationResult(
                outputFile = outFile,
                framesCount = 1,
                hasAudio = false,
                durationSeconds = safeSeconds.toDouble()
            )
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /**
     * تحويل مجموعة صور إلى ملف GIF متحرك حقيقي بدون مكتبات خارجية مدفوعة
     */
    fun createAnimatedGif(
        imageUris: List<Uri>,
        frameDelayMs: Int = 600,
        width: Int = 360,
        height: Int = 360
    ): MediaCreationResult {
        require(imageUris.isNotEmpty()) { "يرجى اختيار صورة واحدة على الأقل." }

        val frames = imageUris.mapNotNull { loadScaledBitmap(it, width, height) }
        require(frames.isNotEmpty()) { "تعذر قراءة الصور المختارة." }

        val outFile = File(getOutputDirectory(), "GitGif_${System.currentTimeMillis()}.gif")
        FileOutputStream(outFile).use { fos ->
            val encoder = SimpleGifEncoder(fos)
            encoder.setDelay(frameDelayMs.coerceIn(100, 5000))
            encoder.setRepeat(0)
            encoder.start(width, height)
            for (frame in frames) {
                encoder.addFrame(frame)
                frame.recycle()
            }
            encoder.finish()
        }

        val totalSec = (frames.size * frameDelayMs) / 1000.0
        return MediaCreationResult(
            outputFile = outFile,
            framesCount = frames.size,
            hasAudio = false,
            durationSeconds = totalSec
        )
    }

    /**
     * دمج الصور المتعددة مع ملف صوتي لإنتاج فيديو متحرك بصيغة MP4
     */
    fun createAnimatedMediaWithAudio(
        imageUris: List<Uri>,
        audioUri: Uri,
        frameDurationMs: Long = 1000L,
        width: Int = 480,
        height: Int = 480
    ): MediaCreationResult {
        require(imageUris.isNotEmpty()) { "يرجى اختيار الصور أولاً." }
        val bitmaps = imageUris.mapNotNull { loadScaledBitmap(it, width, height) }
        require(bitmaps.isNotEmpty()) { "تعذر تحميل الصور المختارة." }

        val videoOnlyFile = File(context.cacheDir, "temp_frames_${System.currentTimeMillis()}.mp4")
        val finalOutFile = File(getOutputDirectory(), "GitGif_Audio_${System.currentTimeMillis()}.mp4")

        try {
            val totalDurationUs = bitmaps.size * frameDurationMs * 1000L
            encodeBitmapsToMp4(bitmaps, videoOnlyFile, width, height, frameDurationMs)
            muxVideoAndAudio(videoOnlyFile, audioUri, finalOutFile, totalDurationUs)

            return MediaCreationResult(
                outputFile = finalOutFile,
                framesCount = bitmaps.size,
                hasAudio = true,
                durationSeconds = totalDurationUs / 1_000_000.0
            )
        } finally {
            bitmaps.forEach { if (!it.isRecycled) it.recycle() }
            if (videoOnlyFile.exists()) videoOnlyFile.delete()
        }
    }

    private fun encodeBitmapsToMp4(
        bitmaps: List<Bitmap>,
        outputFile: File,
        width: Int,
        height: Int,
        frameDurationMs: Long
    ) {
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        val format = MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            setInteger(MediaFormat.KEY_BIT_RATE, 1_200_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 10)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val codec = MediaCodec.createEncoderByType(mime)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var videoTrackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()

        val fps = 10
        val repeatsPerImage = ((frameDurationMs / 1000.0) * fps).toInt().coerceAtLeast(1)
        val frameStepUs = 1_000_000L / fps
        var ptsUs = 0L

        try {
            for (bmp in bitmaps) {
                val yuvData = bitmapToYuv420(bmp, width, height)
                repeat(repeatsPerImage) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuf = codec.getInputBuffer(inIndex)
                        inBuf?.clear()
                        inBuf?.put(yuvData)
                        codec.queueInputBuffer(inIndex, 0, yuvData.size, ptsUs, 0)
                        ptsUs += frameStepUs
                    }
                    drainEncoder(codec, muxer, bufferInfo, false) { track ->
                        videoTrackIndex = track
                        muxerStarted = true
                    }
                }
            }

            val endInIndex = codec.dequeueInputBuffer(10_000)
            if (endInIndex >= 0) {
                codec.queueInputBuffer(
                    endInIndex,
                    0,
                    0,
                    ptsUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                )
            }
            drainEncoder(codec, muxer, bufferInfo, true) { track ->
                videoTrackIndex = track
                muxerStarted = true
            }
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            try { codec.release() } catch (_: Exception) {}
            try {
                if (muxerStarted && videoTrackIndex >= 0) {
                    muxer.stop()
                }
            } catch (_: Exception) {}
            try { muxer.release() } catch (_: Exception) {}
        }
    }

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        onTrackAdded: (Int) -> Unit
    ) {
        while (true) {
            val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
            if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) break
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val track = muxer.addTrack(codec.outputFormat)
                muxer.start()
                onTrackAdded(track)
            } else if (outIndex >= 0) {
                val encodedData = codec.getOutputBuffer(outIndex)
                if (encodedData != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0) {
                    encodedData.position(bufferInfo.offset)
                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                    muxer.writeSampleData(0, encodedData, bufferInfo)
                }
                codec.releaseOutputBuffer(outIndex, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
        }
    }

    private fun muxVideoAndAudio(
        videoFile: File,
        audioUri: Uri,
        finalFile: File,
        maxDurationUs: Long
    ) {
        val videoExtractor = MediaExtractor().apply { setDataSource(videoFile.absolutePath) }
        val audioExtractor = MediaExtractor()
        context.contentResolver.openAssetFileDescriptor(audioUri, "r")?.use { afd ->
            audioExtractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        }

        val muxer = MediaMuxer(finalFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var vSrcTrack = -1
        var aSrcTrack = -1

        for (i in 0 until videoExtractor.trackCount) {
            val fmt = videoExtractor.getTrackFormat(i)
            if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                vSrcTrack = i
                break
            }
        }
        for (i in 0 until audioExtractor.trackCount) {
            val fmt = audioExtractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/mp4a") || mime.startsWith("audio/aac")) {
                aSrcTrack = i
                break
            }
        }

        try {
            val vDstTrack = if (vSrcTrack >= 0) {
                videoExtractor.selectTrack(vSrcTrack)
                muxer.addTrack(videoExtractor.getTrackFormat(vSrcTrack))
            } else -1

            val aDstTrack = if (aSrcTrack >= 0) {
                audioExtractor.selectTrack(aSrcTrack)
                muxer.addTrack(audioExtractor.getTrackFormat(aSrcTrack))
            } else -1

            muxer.start()
            val buf = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()

            if (vDstTrack >= 0) {
                while (true) {
                    val sampleSize = videoExtractor.readSampleData(buf, 0)
                    if (sampleSize < 0) break
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = videoExtractor.sampleTime
                    info.flags = videoExtractor.sampleFlags
                    muxer.writeSampleData(vDstTrack, buf, info)
                    videoExtractor.advance()
                }
            }

            if (aDstTrack >= 0) {
                while (true) {
                    val sampleSize = audioExtractor.readSampleData(buf, 0)
                    if (sampleSize < 0) break
                    val sampleTime = audioExtractor.sampleTime
                    if (sampleTime > maxDurationUs) break
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = sampleTime
                    info.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(aDstTrack, buf, info)
                    audioExtractor.advance()
                }
            }

            muxer.stop()
        } finally {
            try { videoExtractor.release() } catch (_: Exception) {}
            try { audioExtractor.release() } catch (_: Exception) {}
            try { muxer.release() } catch (_: Exception) {}
        }
    }

    private fun bitmapToYuv420(bitmap: Bitmap, width: Int, height: Int): ByteArray {
        val argb = IntArray(width * height)
        bitmap.getPixels(argb, 0, width, 0, 0, width, height)
        val yuv = ByteArray(width * height * 3 / 2)
        var yIndex = 0
        var uvIndex = width * height

        for (j in 0 until height) {
            for (i in 0 until width) {
                val c = argb[j * width + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yuv[yIndex++] = y.coerceIn(0, 255).toByte()

                if (j % 2 == 0 && i % 2 == 0 && uvIndex + 1 < yuv.size) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    yuv[uvIndex++] = u.coerceIn(0, 255).toByte()
                    yuv[uvIndex++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return yuv
    }

    private class SimpleGifEncoder(private val out: FileOutputStream) {
        private var width = 0
        private var height = 0
        private var delayCentiseconds = 50
        private var repeat = 0
        private val palette = IntArray(256)

        init {
            var idx = 0
            for (r in 0..5) {
                for (g in 0..5) {
                    for (b in 0..5) {
                        palette[idx++] = Color.rgb(r * 51, g * 51, b * 51)
                    }
                }
            }
            while (idx < 256) {
                val gray = ((idx - 216) * 255) / 40
                palette[idx++] = Color.rgb(gray, gray, gray)
            }
        }

        fun setDelay(ms: Int) {
            delayCentiseconds = (ms / 10).coerceAtLeast(1)
        }

        fun setRepeat(iter: Int) {
            repeat = iter
        }

        fun start(w: Int, h: Int) {
            width = w
            height = h
            out.write("GIF89a".toByteArray(Charsets.US_ASCII))
            writeShort(width)
            writeShort(height)
            out.write(0xF7)
            out.write(0)
            out.write(0)
            for (color in palette) {
                out.write((color shr 16) and 0xFF)
                out.write((color shr 8) and 0xFF)
                out.write(color and 0xFF)
            }
            if (repeat >= 0) {
                out.write(0x21)
                out.write(0xFF)
                out.write(11)
                out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
                out.write(3)
                out.write(1)
                writeShort(repeat)
                out.write(0)
            }
        }

        fun addFrame(bitmap: Bitmap) {
            out.write(0x21)
            out.write(0xF9)
            out.write(4)
            out.write(0)
            writeShort(delayCentiseconds)
            out.write(0)
            out.write(0)

            out.write(0x2C)
            writeShort(0)
            writeShort(0)
            writeShort(width)
            writeShort(height)
            out.write(0)

            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val indexed = ByteArray(pixels.size)
            for (i in pixels.indices) {
                indexed[i] = findClosestColorIndex(pixels[i]).toByte()
            }

            writeLzwData(indexed)
        }

        fun finish() {
            out.write(0x3B)
            out.flush()
        }

        private fun findClosestColorIndex(color: Int): Int {
            val r = (color shr 16) and 0xFF
            val g = (color shr 8) and 0xFF
            val b = color and 0xFF
            val qr = (r + 25) / 51
            val qg = (g + 25) / 51
            val qb = (b + 25) / 51
            val idx = qr * 36 + qg * 6 + qb
            return idx.coerceIn(0, 215)
        }

        private fun writeLzwData(indices: ByteArray) {
            val minCodeSize = 8
            out.write(minCodeSize)
            val clearCode = 1 shl minCodeSize
            val endCode = clearCode + 1

            val bitStream = ByteArrayOutputStream()
            var currentByte = 0
            var bitCount = 0

            fun writeBits(code: Int, size: Int) {
                var c = code
                var s = size
                while (s > 0) {
                    currentByte = currentByte or ((c and 1) shl bitCount)
                    bitCount++
                    c = c shr 1
                    s--
                    if (bitCount == 8) {
                        bitStream.write(currentByte)
                        currentByte = 0
                        bitCount = 0
                    }
                }
            }

            var codeSize = minCodeSize + 1
            var nextCode = endCode + 1
            writeBits(clearCode, codeSize)

            for (b in indices) {
                writeBits(b.toInt() and 0xFF, codeSize)
                nextCode++
                if (nextCode >= (1 shl codeSize) - 1) {
                    writeBits(clearCode, codeSize)
                    codeSize = minCodeSize + 1
                    nextCode = endCode + 1
                }
            }

            writeBits(endCode, codeSize)
            if (bitCount > 0) {
                bitStream.write(currentByte)
            }

            val compressed = bitStream.toByteArray()
            var offset = 0
            while (offset < compressed.size) {
                val chunk = minOf(255, compressed.size - offset)
                out.write(chunk)
                out.write(compressed, offset, chunk)
                offset += chunk
            }
            out.write(0)
        }

        private fun writeShort(value: Int) {
            out.write(value and 0xFF)
            out.write((value shr 8) and 0xFF)
        }
    }
}
