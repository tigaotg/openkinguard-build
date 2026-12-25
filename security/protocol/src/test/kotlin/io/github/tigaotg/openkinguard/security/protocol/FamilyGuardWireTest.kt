package io.github.tigaotg.openkinguard.security.protocol

import org.junit.Test
import org.junit.Assert.*
import java.util.UUID
import io.github.tigaotg.openkinguard.core.model.*
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class FamilyGuardWireTest {
    private val now = 1_800_000_000_000L
    private val id = UUID.randomUUID().toString()
    private fun sample() = FamilyGuardWire.Sample(id, now, now + 300_000,
        FamilyGuardWire.ALL, 17, false, FamilyGuardWire.Network.WIFI,
        FamilyGuardWire.Point(340000000, 1090000000, 300, now - 2000),
        FamilyGuardWire.Event.ARRIVED, "家")
    @Test fun roundtripCanonicalAndBounded() {
        val value = sample()
        assertEquals(value, FamilyGuardWire.decode(FamilyGuardWire.encode(value)))
        assertTrue(FamilyGuardWire.encode(value).size in 40..160)
    }
    @Test fun onlyOptedInDeviceFieldsAreIncluded() {
        val masked = FamilyGuardWire.select(sample(), FamilyGuardWire.DEVICE)
        assertEquals(17, masked.battery)
        assertNull(masked.point)
        assertEquals(FamilyGuardWire.Event.NONE, masked.event)
        assertEquals("", masked.label)
        val location = FamilyGuardWire.select(sample(), FamilyGuardWire.LOCATION)
        assertEquals(-1, location.battery)
        assertEquals(FamilyGuardWire.Network.UNKNOWN, location.network)
        assertNotNull(location.point)
        assertFalse(FamilyGuardWire.isLowBattery(location))
    }
    @Test fun bothConsentAndFreshSequenceRequired() {
        val value = sample()
        assertFalse(FamilyGuardWire.canReceive(false, 2, 1, value, now))
        assertFalse(FamilyGuardWire.canReceive(true, 1, 1, value, now))
        assertFalse(FamilyGuardWire.canReceive(true, 0, 1, value, now))
        assertTrue(FamilyGuardWire.canReceive(true, 2, 1, value, now))
        assertFalse(FamilyGuardWire.canReceive(true, 3, 2, value, now + 121_000))
    }
    @Test fun stoppedAndOutdatedAreNotLive() {
        val stop = FamilyGuardWire.Sample(id, now, now, 0)
        assertTrue(FamilyGuardWire.acceptable(stop, now))
        assertFalse(FamilyGuardWire.fresh(stop, now))
        assertEquals(stop, FamilyGuardWire.decode(FamilyGuardWire.encode(stop)))
        assertFalse(FamilyGuardWire.fresh(sample(), now + 121_000))
        assertFalse(FamilyGuardWire.acceptable(sample(), now - 31_000))
    }
    @Test fun invalidFlagsAndMalformedPacketsRejected() {
        assertTrue(runCatching { FamilyGuardWire.select(sample(), FamilyGuardWire.HISTORY) }.isFailure)
        val encoded = FamilyGuardWire.encode(sample())
        assertTrue(runCatching { FamilyGuardWire.decode(encoded + byteArrayOf(1)) }.isFailure)
        assertTrue(runCatching { FamilyGuardWire.decode(encoded.copyOf(20)) }.isFailure)
        assertTrue(runCatching { sample().copy(flags = 16) }.isFailure)
        assertTrue(runCatching { sample().copy(until = now + FamilyGuardWire.SESSION_MS + 1) }.isFailure)
    }
    @Test fun trackRetentionAndDuplicatePoints() {
        val p = requireNotNull(sample().point)
        val old = p.copy(at = now - FamilyGuardWire.RETENTION_MS - 1)
        val track = FamilyGuardWire.appendTrack(listOf(old), p, now)
        assertEquals(listOf(p), track)
        assertEquals(track, FamilyGuardWire.appendTrack(track, p, now))
    }
    @Test fun batteryAlertDoesNotTreatUnknownAsEmpty() {
        assertTrue(FamilyGuardWire.isLowBattery(sample()))
        assertFalse(FamilyGuardWire.isLowBattery(sample().copy(battery = -1)))
        assertFalse(FamilyGuardWire.isLowBattery(sample().copy(charging = true)))
    }
    @Test fun encryptedCarrierRoutesAndAuthenticatesNewKind() {
        val pair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val b64 = Base64.getUrlEncoder().withoutPadding()
        val relation = UUID.randomUUID().toString()
        val wire = S4MessageWire.encode(relation, S4MessageWire.SealedPayload(
            b64.encodeToString(pair.public.encoded), b64.encodeToString(ByteArray(12)),
            b64.encodeToString(ByteArray(80))))
        val msg = MessageEnvelope(1, MessageId(UUID.randomUUID().toString()), EventId(id),
            DeviceId("sender"), UserId("subject"), DeviceId("recipient"), now, now + 120000,
            1, FamilyGuardWire.PUSH, wire)
        val packet = LanTestWire.encode(SignedEnvelope(msg, SignedProtocol.sign(msg, pair.private)))
        val decoded = LanTestWire.decode(packet)
        assertEquals(relation, LanTestWire.body(decoded.message).relationId)
        assertTrue(SignedProtocol.verify(decoded.message, decoded.signature, pair.public))
        assertTrue(runCatching { LanTestWire.body(msg.copy(payload = FamilyGuardWire.encode(sample()))) }.isFailure)
    }
}
