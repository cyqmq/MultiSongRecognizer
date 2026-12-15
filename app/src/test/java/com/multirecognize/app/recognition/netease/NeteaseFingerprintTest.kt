package com.multirecognize.app.recognition.netease

import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.math.sin

/**
 * 验证 NeteaseFingerprint 与参考实现（afp.wasm / Node）逐位一致。
 *
 * 复现 Go 仓库 NeteaseCloudMusic-Audio-Recognize-Reverse 的 golden 用例：
 * 生成 sin(i*0.01)*0.5、48kHz、6 秒的 PCM，计算指纹后解密（AES-ECB 逆向 +
 * zlib 解压），与 testdata/sine.b64（Node/wasm 参考，经同样解密）的明文逐字节比对。
 */
class NeteaseFingerprintTest {

    @Test
    fun fingerprintMatchesNodeGolden() {
        // 与 Go 测试 TestFingerprintMatchesNode 完全相同的输入
        val pcm = FloatArray(48000 * 6) { (sin(it * 0.01) * 0.5).toFloat() }
        val fp = NeteaseFingerprint.fingerprintAdaptive(pcm, 48000, 0.0, 0.0)
        assertEquals("duration 应为 6", 6, fp.duration)

        val gotPlain = decryptFingerprint(Base64.getDecoder().decode(fp.rawdata))

        // Node/wasm 参考指纹（testdata/sine.b64）
        val goldenB64 =
            "uLsYcabnjbmgFsxqyv/mkSfnvs84rKhuzILZ1sIWCKHKUBINuqGfMpBzluCcEaP+IfFLrF3CrcTr63VuTDJszpBWBgk" +
                "/cw9OaraFMaWs9/8Q95ITS5FZ0TiE1mnW37LQlhF2I/xdvfVYHutPXWBEFPR9CXUyAixr3ormVQJLc/ZH8/e4CJnDO" +
                "Qh3pvDg73XDiViMxPCxxzsZJf81pM8rkQ=="
        val wantPlain = decryptFingerprint(Base64.getDecoder().decode(goldenB64))

        assertArrayEquals("指纹明文应与参考实现逐字节一致", wantPlain, gotPlain)
    }

    /** AES-128-ECB 解密 + zlib 解压，得到指纹明文。 */
    private fun decryptFingerprint(ct: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec("4B97221F27F02907".toByteArray(Charsets.US_ASCII), "AES"))
        val padded = cipher.doFinal(ct)
        val pad = padded[padded.size - 1].toInt()
        val data = padded.copyOf(padded.size - pad)
        val inflater = Inflater()
        inflater.setInput(data)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (!inflater.finished()) {
            val c = inflater.inflate(buf)
            if (c == 0) break
            out.write(buf, 0, c)
        }
        inflater.end()
        return out.toByteArray()
    }
}
