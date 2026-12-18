package org.dzaycrazy.zfamily.next.data

import kotlinx.coroutines.test.runTest
import org.dzaycrazy.zfamily.next.data.media.FinishResult
import org.dzaycrazy.zfamily.next.data.media.MediaUploader
import org.dzaycrazy.zfamily.next.data.media.UploadStatus
import org.dzaycrazy.zfamily.next.data.media.UploadTransport
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

private class FakeServer : UploadTransport {
    val parts = HashMap<Int, ByteArray>()
    val sentIndexes = ArrayList<Int>()
    var job: String? = null
    var polls = 0
    var failAtPart = -1
    var finishScript = ArrayDeque<FinishResult>()
    var jobAfterPolls = 2

    override suspend fun uploadStatus(key: String): UploadStatus {
        if (job == "run" && ++polls >= jobAfterPolls) job = "done"
        return UploadStatus(parts.mapValues { it.value.size.toLong() }, job, if (job == "done") "ID1" else null, if (job == "err") "hỏng" else null)
    }
    override suspend fun uploadPart(kind: AttKind, key: String, index: Int, count: Int, bytes: ByteArray) {
        if (index == failAtPart) { failAtPart = -1; throw NetworkError(IOException("rớt")) }
        parts[index] = bytes; sentIndexes.add(index)
    }
    var voiceSent: Triple<Int, String, Int>? = null
    override suspend fun uploadVoice(bytes: ByteArray, mime: String, durationSec: Int): String { voiceSent = Triple(bytes.size, mime, durationSec); return "VOICE1" }
    override suspend fun uploadFinish(key: String, count: Int, kind: AttKind, name: String, mime: String, durationSec: Int): FinishResult {
        finishScript.removeFirstOrNull()?.let { return it }
        job = "run"; polls = 0
        return FinishResult("run", null, null)
    }
}

class MediaUploaderTest {
    private val server = FakeServer()
    private fun file(size: Int): File = File.createTempFile("upl", ".bin").also { f -> f.deleteOnExit(); f.writeBytes(ByteArray(size) { (it % 251).toByte() }) }
    private fun media(f: File) = LocalMedia(AttKind.File, f.absolutePath, "a.bin", "application/octet-stream", f.length(), 0, "k".repeat(32))
    private val up = MediaUploader(server, partSize = 100, pollMs = 1)

    @Test
    fun splitsIntoPartsAndReassemblesIdentically() = runTest {
        val f = file(250)
        val progress = ArrayList<Long>()
        assertEquals("ID1", up.upload(media(f)) { s, _ -> progress.add(s) })
        assertEquals(listOf(0, 1, 2), server.sentIndexes)
        val joined = (0..2).flatMap { server.parts[it]!!.toList() }
        assertEquals(f.readBytes().toList(), joined)
        assertEquals(250L, progress.last())
        assertEquals(listOf(0L, 100L, 200L, 250L), progress)
    }

    @Test
    fun resumesFromMissingPartsAfterNetworkDrop() = runTest {
        val f = file(350)
        server.failAtPart = 2
        try { up.upload(media(f)); throw AssertionError("phải ném") } catch (e: NetworkError) { }
        assertEquals(listOf(0, 1), server.sentIndexes)
        server.sentIndexes.clear()
        assertEquals("ID1", up.upload(media(f)))
        assertEquals(listOf(2, 3), server.sentIndexes) // không gửi lại khối 0,1
    }

    @Test
    fun partWithWrongSizeOnServerIsResent() = runTest {
        val f = file(200)
        server.parts[0] = ByteArray(40) // khối dở dang
        up.upload(media(f))
        assertEquals(listOf(0, 1), server.sentIndexes)
    }

    @Test
    fun alreadyDoneJobReturnsIdWithoutSending() = runTest {
        val f = file(150)
        server.job = "done"
        assertEquals("ID1", up.upload(media(f)))
        assertTrue(server.sentIndexes.isEmpty())
    }

    @Test
    fun serverSaysMissingThenResendsThoseParts() = runTest {
        val f = file(200)
        server.finishScript.add(FinishResult("missing", null, "thiếu", listOf(1)))
        up.upload(media(f))
        assertEquals(listOf(0, 1, 1), server.sentIndexes)
    }

    @Test
    fun errJobIsPermanent() = runTest {
        val f = file(100)
        server.finishScript.add(FinishResult("err", null, "Không phải ảnh"))
        try { up.upload(media(f)); throw AssertionError("phải ném") } catch (e: HttpError) { assertEquals(422, e.code); assertTrue(e.permanent) }
    }

    @Test
    fun missingOrEmptyFileIsPermanent() = runTest {
        try { up.upload(media(file(10)).copy(path = "/không/có")); throw AssertionError() } catch (e: HttpError) { assertEquals(422, e.code) }
        try { up.upload(media(file(0))); throw AssertionError() } catch (e: HttpError) { assertEquals(422, e.code) }
    }

    @Test
    fun voiceGoesInOneRequestWithoutParts() = runTest {
        val f = file(500)
        val m = media(f).copy(kind = AttKind.Voice, mime = "audio/mp4", durationSec = 7)
        assertEquals("VOICE1", up.upload(m))
        assertEquals(Triple(500, "audio/mp4", 7), server.voiceSent)
        assertTrue(server.sentIndexes.isEmpty())
    }

    @Test
    fun pollTimeoutIsTransient() = runTest {
        val f = file(100)
        server.jobAfterPolls = 1_000_000
        val slow = MediaUploader(server, partSize = 100, pollMs = 1, pollMaxMs = 5)
        try { slow.upload(media(f)); throw AssertionError() } catch (e: HttpError) { assertEquals(504, e.code); assertTrue(!e.permanent) }
    }
}
