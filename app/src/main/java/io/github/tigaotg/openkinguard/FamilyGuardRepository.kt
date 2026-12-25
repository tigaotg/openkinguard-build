package io.github.tigaotg.openkinguard

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import io.github.tigaotg.openkinguard.security.protocol.FamilyGuardWire as Wire
import io.github.tigaotg.openkinguard.security.protocol.SafetyZonePolicy
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray

/** Session settings and incoming data are process-local, with no automatic restart. */
internal class FamilyGuardRepository(context: Context) {
    data class Plan(val id: String, val until: Long, val elapsedUntil: Long, val recipients: Map<String, Int>,
                    val recordOwn: Boolean, val deadline: Long, val zoneLabel: String,
                    val zone: SafetyZonePolicy.Zone?) {
        val needsLocation: Boolean get() = recordOwn || zone != null ||
            recipients.values.any { it and Wire.LOCATION != 0 }
    }
    data class Remote(val sample: Wire.Sample, val sequence: Long, val receivedAt: Long)
    data class State(
        val plan: Plan?, val accepting: Set<String>, val remotes: Map<String, Remote>,
        val tracks: Map<String, List<Wire.Point>>, val ownPoint: Wire.Point?,
        val ownEvents: List<Pair<Long, String>>, val delivery: Map<String, String>,
        val journal: List<Wire.Point>, val error: String,
    )
    private val vault = FamilyTrackVault(context)
    private var plan: Plan? = null
    private val accepting = mutableSetOf<String>()
    private val remotes = mutableMapOf<String, Remote>()
    private val tracks = mutableMapOf<String, List<Wire.Point>>()
    private val highest = mutableMapOf<String, Long>()
    private val delivery = mutableMapOf<String, String>()
    private var localPoint: Wire.Point? = null
    private var zone: SafetyZonePolicy.Zone? = null
    private var deadlineNotified = false
    private var ownEvents = listOf<Pair<Long, String>>()
    private var localTrack: List<Wire.Point>? = null // disk read once, only on explicit page open/session
    private var error = ""

    @Synchronized fun state(now: Long = System.currentTimeMillis()): State {
        val history = if (localTrack == null) loadJournal(now) else requireNotNull(localTrack)
        val retained = history.filter { it.at in (now - Wire.RETENTION_MS)..now }
        if (localTrack != null && retained.size != history.size) {
            runCatching { vault.save(retained) }.onSuccess { localTrack = retained }
                .onFailure { error = "过期轨迹清理失败；未覆盖原文件" }
        }
        return State(plan, accepting.toSet(), remotes.toMap(), tracks.mapValues {
            it.value.filter { p -> p.at >= now - Wire.RETENTION_MS }
        }, localPoint, ownEvents.toList(), delivery.toMap(),
            retained, error)
    }

    private fun loadJournal(now: Long): List<Wire.Point> {
        val result = runCatching {
            val all = vault.load()
            val retained = all.filter { it.at in (now - Wire.RETENTION_MS)..now }
            if (retained.size != all.size) vault.save(retained)
            retained
        }
        if (result.isFailure) error = "本机加密轨迹读取失败；未覆盖原文件"
        return result.getOrDefault(emptyList()).also { if (result.isSuccess) localTrack = it }
    }

    @Synchronized fun configure(recipients: Map<String, Int>, recordOwn: Boolean,
                               deadlineMinutes: Int, zoneLabel: String,
                               zone: SafetyZonePolicy.Zone?, now: Long): Plan {
        require(plan == null) { "请先停止当前共享会话" }
        require(recipients.size <= 4 && recipients.values.all {
            it > 0 && it and Wire.ALL == it &&
                (it and Wire.HISTORY == 0 || it and Wire.LOCATION != 0)
        })
        require(recipients.isNotEmpty() || recordOwn || zone != null || deadlineMinutes > 0)
        require(deadlineMinutes in 0..45)
        require(zoneLabel.toByteArray(Charsets.UTF_8).size <= 72 &&
            zoneLabel.none { it.isISOControl() })
        val next = Plan(UUID.randomUUID().toString(), now + Wire.SESSION_MS,
            SystemClock.elapsedRealtime() + Wire.SESSION_MS, recipients.toMap(), recordOwn,
            if (deadlineMinutes == 0) 0 else now + deadlineMinutes * 60_000L,
            zoneLabel, zone)
        this.zone = zone
        deadlineNotified = false
        delivery.clear()
        ownEvents = emptyList()
        localPoint = null
        error = ""
        plan = next
        return next
    }
    @Synchronized fun active(): Plan? = plan
    @Synchronized fun canSend(id: String, relation: String, now: Long, mask: Int? = null): Boolean =
        plan?.let { it.id == id && now < it.until && SystemClock.elapsedRealtime() < it.elapsedUntil &&
            relation in it.recipients && (mask == null || it.recipients[relation] == mask) } == true
    @Synchronized fun markSafe(now: Long) {
        deadlineNotified = true
        ownEvents = (ownEvents + (now to "本人手动报平安，远端送达需检查签名回执")).takeLast(100)
    }
    @Synchronized fun end(): Plan? = plan.also { plan = null; localPoint = null; zone = null }
    @Synchronized fun accept(relation: String, enabled: Boolean) {
        if (enabled) accepting.add(relation) else {
            accepting.remove(relation); remotes.remove(relation); tracks.remove(relation)
        }
    }
    @Synchronized fun allowed(relation: String): Boolean = relation in accepting
    @Synchronized fun stopRecipient(relation: String): String? {
        val current = plan ?: return null
        if (relation !in current.recipients) return null
        plan = current.copy(recipients = current.recipients - relation)
        delivery.remove(relation)
        return current.id
    }
    @Synchronized fun revoke(relation: String) {
        accept(relation, false)
        stopRecipient(relation)
    }
    @Synchronized fun report(relation: String, result: String) { delivery[relation] = result }
    @Synchronized fun failure(message: String) { error = message }
    @Synchronized fun clearHistory() {
        localTrack = null
        vault.clear()
        localTrack = emptyList()
        tracks.clear()
    }

    /** Both stale/out-of-order signed samples and unauthorized receivers are refused. */
    @Synchronized fun receive(relation: String, seq: Long, s: Wire.Sample, now: Long): String? {
        require(Wire.canReceive(allowed(relation), seq, highest[relation] ?: -1L, s, now)) {
            "未开启接收、序号过时或状态已过期"
        }
        highest[relation] = seq
        val previous = remotes[relation]?.sample
        if (s.flags == 0) {
            remotes.remove(relation)
            return null
        }
        remotes[relation] = Remote(s, seq, now)
        if (s.flags and Wire.HISTORY == 0) tracks.remove(relation)
        else {
            val point = s.point
            if (point != null) tracks[relation] = Wire.appendTrack(tracks[relation].orEmpty(), point, now)
        }
        return when {
            s.event != Wire.Event.NONE &&
                (previous?.event != s.event || previous?.label != s.label ||
                    previous?.sessionId != s.sessionId) -> eventText(s.event, s.label)
            Wire.isLowBattery(s) && (previous == null || !Wire.isLowBattery(previous)) ->
                "设备电量低，请留意；不代表人身危险"
            else -> null
        }
    }

    /** Evaluate only the owner's chosen zone and deadline using distinct quality-checked fixes. */
    @Synchronized fun observe(id: String, point: Wire.Point?, battery: Int, charging: Boolean,
                              network: Wire.Network, now: Long): Wire.Sample? {
        val current = plan?.takeIf { it.id == id && now < it.until &&
            SystemClock.elapsedRealtime() < it.elapsedUntil } ?: return null
        localPoint = point
        if (current.recordOwn && point != null) {
            val history = localTrack ?: loadJournal(now)
            if (localTrack != null) {
                val next = Wire.appendTrack(history, point, now)
                runCatching { vault.save(next) }.onSuccess { localTrack = next }
                    .onFailure { error = "本机轨迹加密保存失败" }
            }
        }
        var event = Wire.Event.NONE
        var name = ""
        if (point != null && zone != null) {
            val result = SafetyZonePolicy.observe(requireNotNull(zone), point.latE7, point.lonE7,
                point.accuracyCm, point.at)
            zone = result.zone
            event = when (result.transition) {
                SafetyZonePolicy.Transition.LEFT -> Wire.Event.LEFT
                SafetyZonePolicy.Transition.RETURNED -> Wire.Event.ARRIVED
                null -> Wire.Event.NONE
            }
            if (event != Wire.Event.NONE) name = current.zoneLabel
        }
        if (event == Wire.Event.NONE && !deadlineNotified && current.deadline > 0 &&
            now >= current.deadline) {
            deadlineNotified = true
            event = Wire.Event.OVERDUE
        }
        if (event == Wire.Event.ARRIVED) deadlineNotified = true
        if (event != Wire.Event.NONE) {
            ownEvents = (ownEvents + (now to eventText(event, name))).takeLast(100)
        }
        return Wire.Sample(id, now, current.until, Wire.ALL, battery, charging, network,
            point?.takeIf { it.at <= now && now - it.at <= Wire.FRESH_MS }, event, name)
    }

    companion object {
        fun eventText(event: Wire.Event, label: String): String = when (event) {
            Wire.Event.ARRIVED -> "已到达 " + label
            Wire.Event.LEFT -> "已离开 " + label
            Wire.Event.OVERDUE -> "计划报平安时间已到，请手动确认"
            Wire.Event.NONE -> ""
        }
    }
}

/** Small bounded, device-key encrypted private journal; no coordinates in preferences/logs. */
private class FamilyTrackVault(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "family_track_v1.enc"))
    private val key: SecretKey by lazy {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("okg_family_track_v1", null) as? SecretKey) ?:
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder("okg_family_track_v1",
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true).build())
                generateKey()
            }
    }
    fun load(): List<Wire.Point> {
        if (!file.baseFile.exists()) return emptyList()
        require(file.baseFile.length() in 28..512_000)
        val bytes = file.readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        val array = JSONArray(cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8))
        require(array.length() <= Wire.MAX_TRACK_POINTS)
        return (0 until array.length()).map { i ->
            val p = array.getJSONArray(i)
            require(p.length() == 4)
            Wire.Point(p.getInt(0), p.getInt(1), p.getInt(2), p.getLong(3))
        }
    }
    fun save(points: List<Wire.Point>) {
        require(points.size <= Wire.MAX_TRACK_POINTS)
        val array = JSONArray()
        points.forEach { p -> array.put(JSONArray().put(p.latE7).put(p.lonE7)
            .put(p.accuracyCm).put(p.at)) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        val encrypted = cipher.iv + cipher.doFinal(array.toString().toByteArray(Charsets.UTF_8))
        val output = file.startWrite()
        try { output.write(encrypted); file.finishWrite(output) }
        catch (e: Exception) { file.failWrite(output); throw e }
    }
    fun clear() = file.delete()
}
