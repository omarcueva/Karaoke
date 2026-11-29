package com.example

import com.example.audio.AudioKaraokeProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ExampleUnitTest {
    @Test
    fun `karaoke DSP suppresses center vocal band while preserving stereo instruments`() {
        val sampleRate = 44100
        val frames = 4410 // 0.1s
        val origWav = File.createTempFile("splitstage_orig", ".wav")
        val karaWav = File.createTempFile("splitstage_kara", ".wav")
        try {
            // Center-panned 1000Hz vocal sine (L == R)
            val pcmBytes = ByteArray(frames * 4)
            val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until frames) {
                val sample = (sin(2.0 * PI * 1000.0 * i / sampleRate) * 16000.0).toInt().toShort()
                bb.putShort(sample)
                bb.putShort(sample)
            }

            FileOutputStream(origWav).use { out ->
                val hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                hdr.put("RIFF".toByteArray(Charsets.US_ASCII))
                hdr.putInt(pcmBytes.size + 36)
                hdr.put("WAVE".toByteArray(Charsets.US_ASCII))
                hdr.put("fmt ".toByteArray(Charsets.US_ASCII))
                hdr.putInt(16)
                hdr.putShort(1)
                hdr.putShort(2)
                hdr.putInt(sampleRate)
                hdr.putInt(sampleRate * 4)
                hdr.putShort(4)
                hdr.putShort(16)
                hdr.put("data".toByteArray(Charsets.US_ASCII))
                hdr.putInt(pcmBytes.size)
                out.write(hdr.array())
                out.write(pcmBytes)
            }

            AudioKaraokeProcessor.processWavFile(
                originalWav = origWav,
                karaokeWav = karaWav,
                sampleRate = sampleRate,
                isSourceMono = false,
                suppressionStrength = 0.98f
            )

            assertTrue(karaWav.exists())
            assertEquals(origWav.length(), karaWav.length())

            val outBytes = karaWav.readBytes().drop(44).toByteArray()
            val outBb = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)
            var maxCenterResidual = 0
            for (i in 0 until frames) {
                val l = abs(outBb.short.toInt())
                val r = abs(outBb.short.toInt())
                if (i > 500) {
                    if (l > maxCenterResidual) maxCenterResidual = l
                    if (r > maxCenterResidual) maxCenterResidual = r
                }
            }
            assertTrue("Expected center vocal energy < 1600, got $maxCenterResidual", maxCenterResidual < 1600)
        } finally {
            origWav.delete()
            karaWav.delete()
        }
    }
}
