package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OGG 兼容工具的单元测试：
 * 文件选择器 MIME 覆盖、MIME/扩展名识别、文件名兜底标题。
 */
class AudioFormatsTest {

    @Test
    fun `picker accepts audio wildcard and ogg aliases`() {
        val mimeTypes = AudioFormats.PICKER_MIME_TYPES.toList()
        assertTrue(mimeTypes.contains("audio/*"))
        assertTrue(mimeTypes.contains("audio/ogg"))
        assertTrue(mimeTypes.contains("application/ogg"))
    }

    @Test
    fun `isOgg recognizes mime aliases`() {
        assertTrue(AudioFormats.isOgg("song.bin", "audio/ogg"))
        assertTrue(AudioFormats.isOgg(null, "application/ogg"))
        assertTrue(AudioFormats.isOgg("song.dat", "AUDIO/X-OGG"))
        assertTrue(AudioFormats.isOgg("song", "audio/opus"))
    }

    @Test
    fun `isOgg recognizes extensions when mime is missing`() {
        assertTrue(AudioFormats.isOgg("夜航.ogg", null))
        assertTrue(AudioFormats.isOgg("voice.OPUS", null))
        assertTrue(AudioFormats.isOgg("ambient.oga", ""))
        assertTrue(AudioFormats.isOgg("effect.spx", null))
    }

    @Test
    fun `isOgg rejects other audio formats`() {
        assertFalse(AudioFormats.isOgg("song.mp3", "audio/mpeg"))
        assertFalse(AudioFormats.isOgg("song.m4a", "audio/mp4"))
        assertFalse(AudioFormats.isOgg("song.wav", "audio/x-wav"))
        assertFalse(AudioFormats.isOgg(null, null))
    }

    @Test
    fun `titleFromName strips only the last extension`() {
        assertEquals("夜航", AudioFormats.titleFromName("夜航.ogg"))
        assertEquals("my.song", AudioFormats.titleFromName("my.song.opus"))
        assertEquals("song", AudioFormats.titleFromName("song"))
        assertEquals("song", AudioFormats.titleFromName("  song.ogg  "))
        assertNull(AudioFormats.titleFromName("   "))
        assertNull(AudioFormats.titleFromName(null))
    }
}
