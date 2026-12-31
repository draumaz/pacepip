package xyz.draumaz.workout

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.CheckedOutputStream

const val RESULTS = "/workout/v1/results/"
const val PHONE_CAPABILITY = "pacepip_phone"
const val WATCH_CAPABILITY = "pacepip_watch"

/** A completed packet is immutable and identified by the originating watch's UUID. */
fun resultPacket(path: String?, bytes: ByteArray?): Workout? {
    if (bytes == null || bytes.size !in 1..MAX_PACKET) return null
    val workout = Workout.decode(bytes) ?: return null
    return workout.takeIf { path == RESULTS + it.id && it.ended && !it.demo && it.id.validId() }
}

private fun String.validId() = runCatching { UUID.fromString(this).toString() == this }.getOrDefault(false)
private const val MAX_PACKET = 8192

/** Portable, explicitly user-initiated export. The checksum detects damage, not tampering.
 * Read into a transaction so even a failure at the very last byte rolls back the merge.
 * The caller owns and closes both streams. */
object HistoryArchive {
    private const val MAGIC = "Pacepip history"
    private const val VERSION = 1
    private const val MAX_RESULTS = 25_000

    fun write(destination: OutputStream, count: Int, workouts: Sequence<Workout>) {
        require(count in 0..MAX_RESULTS)
        val checksum = CRC32()
        val out = DataOutputStream(CheckedOutputStream(destination, checksum))
        out.writeUTF(MAGIC)
        out.writeInt(VERSION)
        out.writeInt(count)
        var written = 0
        workouts.forEach { workout ->
            require(++written <= count)
            validate(workout)
            val packet = workout.encode()
            require(packet.size <= MAX_PACKET)
            out.writeInt(packet.size)
            out.write(packet)
        }
        require(written == count)
        out.writeLong(checksum.value)
        out.flush()
    }

    fun read(source: InputStream, accept: (Workout) -> Unit): Int {
        val checksum = CRC32()
        val input = DataInputStream(CheckedInputStream(source, checksum))
        require(input.readUTF() == MAGIC && input.readInt() == VERSION)
        val count = input.readInt()
        require(count in 0..MAX_RESULTS)
        val ids = mutableSetOf<String>()
        repeat(count) {
            val size = input.readInt()
            require(size in 1..MAX_PACKET)
            val packet = ByteArray(size).also { input.readFully(it) }
            val workout = requireNotNull(Workout.decode(packet))
            validate(workout)
            require(ids.add(workout.id))
            // Only accept fields encoded by this archive version, including its exact suffix.
            require(workout.encode().contentEquals(packet))
            accept(workout)
        }
        val expected = checksum.value
        require(input.readLong() == expected && input.read() == -1)
        return count
    }

    private fun validate(w: Workout) {
        require(w.id.validId() && w.ended && !w.paused && !w.demo && w.actions.isEmpty() && w.expected.isEmpty())
        require(w.type.isNotBlank() && w.type.length <= 64 && w.type.none { it.isISOControl() })
        require(w.at in 1L..253402300799999L && w.sampled in 0L..253402300799999L)
        require((w.elapsed ?: 0) in 0L..31L * 86_400_000 && (w.distanceElapsed ?: 0) in 0L..31L * 86_400_000)
        require(w.bpm == null || w.bpm in 20..250)
        require(w.speedKph == null || w.speedKph.isFinite())
        require((w.passive.values + w.fitbit.values).all { it.value >= 0 && it.at in 0L..253402300799999L })
        require(w.trace.size <= PulseTrace.LIMIT && w.trace.all { it.second * 1000L <= (w.elapsed ?: 0L) })
        require(w.trace.zipWithNext().all { (a, b) -> a.second < b.second })
    }
}

/** History accepts late results independently of which dashboard is visible. */
fun shouldPresentResult(
    result: Workout, now: Long, latest: Long, activeId: String?, postedId: String?
): Boolean {
    if (!result.ended || (activeId != null && activeId != result.id)) return false
    if (activeId == null && postedId != null && postedId != result.id) return false
    return activeId == result.id || postedId == result.id ||
        (result.at >= latest && now - result.at in -5000L until STALE)
}
