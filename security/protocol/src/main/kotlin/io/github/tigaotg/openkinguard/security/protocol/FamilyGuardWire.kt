package io.github.tigaotg.openkinguard.security.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

/** Optional, separately versioned, bounded telemetry. Only its S4 ciphertext crosses a transport. */
object FamilyGuardWire {
    const val PUSH = "OKG_FAMILY_GUARD_V1"
    const val DEVICE = 1
    const val LOCATION = 2
    const val HISTORY = 4
    const val EVENTS = 8
    const val ALL = DEVICE or LOCATION or HISTORY or EVENTS
    const val SESSION_MS = 60 * 60 * 1000L
    const val FRESH_MS = 120_000L
    const val RETENTION_MS = 7 * 24 * 60 * 60 * 1000L
    const val MAX_TRACK_POINTS = 2_000
    enum class Network { UNKNOWN, WIFI, MOBILE, OTHER, OFFLINE }
    enum class Event { NONE, ARRIVED, LEFT, OVERDUE }
    data class Point(val latE7: Int, val lonE7: Int, val accuracyCm: Int, val at: Long) {
        init {
            LocationMapPolicy.coordinates(latE7, lonE7)
            require(accuracyCm in 1..500_000 && at > 0)
        }
    }
    data class Sample(
        val sessionId: String, val at: Long, val until: Long, val flags: Int,
        val battery: Int = -1, val charging: Boolean = false,
        val network: Network = Network.UNKNOWN, val point: Point? = null,
        val event: Event = Event.NONE, val label: String = "",
    ) {
        init {
            require(UUID.fromString(sessionId).toString() == sessionId)
            require(at > 0 && until >= at && until - at <= SESSION_MS)
            require(flags and ALL == flags)
            require(flags and HISTORY == 0 || flags and LOCATION != 0)
            require(battery in -1..100)
            require(flags and DEVICE != 0 || (battery == -1 && !charging && network == Network.UNKNOWN))
            require(point == null || (flags and LOCATION != 0 && point.at <= at &&
                at - point.at <= FRESH_MS))
            require(event == Event.NONE || flags and EVENTS != 0)
            require(label.toByteArray(Charsets.UTF_8).size <= 72 &&
                label.none { it.isISOControl() })
            require(event != Event.NONE || label.isEmpty())
            require(flags != 0 || until == at)
        }
    }
    fun encode(s: Sample): ByteArray = ByteArrayOutputStream().also { buffer ->
        DataOutputStream(buffer).use { out ->
            out.writeByte(1)
            val uuid = UUID.fromString(s.sessionId)
            out.writeLong(uuid.mostSignificantBits); out.writeLong(uuid.leastSignificantBits)
            out.writeLong(s.at); out.writeLong(s.until); out.writeByte(s.flags)
            out.writeByte(s.battery); out.writeBoolean(s.charging); out.writeByte(s.network.ordinal)
            out.writeBoolean(s.point != null)
            s.point?.let { out.writeInt(it.latE7); out.writeInt(it.lonE7)
                out.writeInt(it.accuracyCm); out.writeLong(it.at) }
            out.writeByte(s.event.ordinal)
            val label = s.label.toByteArray(Charsets.UTF_8)
            out.writeByte(label.size); out.write(label)
            out.writeInt(0) // reserved, canonical and minimum AEAD plaintext length
        }
    }.toByteArray().also { require(it.size in 40..160) }

    fun decode(bytes: ByteArray): Sample {
        require(bytes.size in 40..160)
        val result = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readUnsignedByte() == 1)
            val id = UUID(input.readLong(), input.readLong()).toString()
            val at = input.readLong(); val until = input.readLong(); val flags = input.readUnsignedByte()
            val battery = input.readByte().toInt(); val charging = input.readBoolean()
            val network = Network.entries[input.readUnsignedByte()]
            val point = if (input.readBoolean()) Point(input.readInt(), input.readInt(),
                input.readInt(), input.readLong()) else null
            val event = Event.entries[input.readUnsignedByte()]
            val n = input.readUnsignedByte()
            require(n <= 72 && input.available() == n + 4)
            val label = ByteArray(n).also(input::readFully).toString(Charsets.UTF_8)
            require(input.readInt() == 0 && input.available() == 0)
            Sample(id, at, until, flags, battery, charging, network, point, event, label)
        }
        require(encode(result).contentEquals(bytes)) { "Noncanonical family telemetry" }
        return result
    }
    fun fresh(sample: Sample, now: Long): Boolean =
        sample.flags != 0 && now < sample.until && sample.at <= now + 30_000 &&
            now - sample.at <= FRESH_MS

    fun acceptable(sample: Sample, now: Long): Boolean =
        sample.at <= now + 30_000 && now - sample.at <= FRESH_MS &&
            (sample.flags == 0 || now < sample.until)

    fun canReceive(allowed: Boolean, sequence: Long, previousSequence: Long,
                   sample: Sample, now: Long): Boolean =
        allowed && sequence >= 0 && sequence > previousSequence && acceptable(sample, now)

    /** Only acknowledged user-selected fields cross a relation; never send old local tracks. */
    fun select(sample: Sample, flags: Int): Sample {
        require(flags != 0 && flags and ALL == flags)
        return sample.copy(flags = flags,
            battery = if (flags and DEVICE != 0) sample.battery else -1,
            charging = flags and DEVICE != 0 && sample.charging,
            network = if (flags and DEVICE != 0) sample.network else Network.UNKNOWN,
            point = sample.point.takeIf { flags and LOCATION != 0 },
            event = if (flags and EVENTS != 0) sample.event else Event.NONE,
            label = if (flags and EVENTS != 0) sample.label else "")
    }
    fun appendTrack(points: List<Point>, point: Point, now: Long): List<Point> =
        (points.filter { it.at in (now - RETENTION_MS)..now } +
            listOfNotNull(point.takeIf { it.at in (now - RETENTION_MS)..now &&
                (points.lastOrNull()?.at ?: 0) < it.at }))
            .takeLast(MAX_TRACK_POINTS)
    fun isLowBattery(s: Sample): Boolean =
        s.flags and DEVICE != 0 && s.battery in 0..20 && !s.charging
}
