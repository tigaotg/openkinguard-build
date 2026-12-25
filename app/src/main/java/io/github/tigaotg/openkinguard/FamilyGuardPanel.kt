package io.github.tigaotg.openkinguard

import android.Manifest
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.tigaotg.openkinguard.security.protocol.FamilyGuardWire as Wire
import io.github.tigaotg.openkinguard.security.protocol.SafetyZonePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import kotlin.math.cos

/** New page is independent of the legacy SOS screen and its directional permissions. */
@Composable
internal fun FamilyGuardPanel(manager: S1GuardManager, openHelp: () -> Unit) {
    val context = LocalContext.current
    val repository = manager.familyGuard
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(repository.state()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val masks = remember { mutableStateMapOf<String, Int>() }
    var journal by remember { mutableStateOf(false) }
    var zone by remember { mutableStateOf<SafetyZonePolicy.Zone?>(null) }
    var zoneLabel by remember { mutableStateOf("家") }
    var radius by remember { mutableIntStateOf(300) }
    var deadline by remember { mutableIntStateOf(0) }
    var feedback by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var selectedDay by remember { mutableStateOf<String?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    var startConfirm by remember { mutableStateOf(false) }
    var checkinConfirm by remember { mutableStateOf(false) }
    val peers = manager.relations()
    val granted = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        feedback = "已返回系统授权结果，请检查权限后再次点击所需操作"
    }
    fun askPermissions(location: Boolean) {
        val permissions = mutableListOf<String>()
        if (location) permissions += listOf(Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.POST_NOTIFICATIONS
        if (permissions.isNotEmpty()) granted.launch(permissions.toTypedArray())
    }
    fun refresh() { now = System.currentTimeMillis(); state = repository.state(now) }
    LaunchedEffect(repository) {
        while (true) {
            now = System.currentTimeMillis()
            state = withContext(Dispatchers.IO) { repository.state(now) }
            delay(1500)
        }
    }
    val plan = state.plan
    val alive = plan != null && now < plan.until && SystemClock.elapsedRealtime() < plan.elapsedUntil
    val local = state.ownPoint?.takeIf { now - it.at <= Wire.FRESH_MS }
    val activePoints = peers.mapNotNull { peer ->
        state.remotes[peer.relationId]?.sample?.takeIf { Wire.fresh(it, now) }
            ?.point?.takeIf { now - it.at <= Wire.FRESH_MS }
    }
    Text("家庭守护", style = MaterialTheme.typography.headlineMedium)
    Text("双方分别同意 • 仅主动开启的会话 • 不会自动重启",
        style = MaterialTheme.typography.bodySmall)
    if (alive) {
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("限时守护进行中", style = MaterialTheme.typography.titleLarge)
                Text("剩余约 ${((minOf(requireNotNull(plan).until - now, plan.elapsedUntil - SystemClock.elapsedRealtime())).coerceAtLeast(0) + 59_999) / 60_000} 分钟")
                Text("采样间隔约 30 秒；网络或系统限制可能延迟。通知栏可随时停止。")
                requireNotNull(plan).recipients.keys.forEach { relation ->
                    Text("${manager.peerNickname(relation)}：${state.delivery[relation] ?: "等待首次回执"}",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        val id = repository.stopRecipient(relation)
                        refresh()
                        if (id != null) scope.launch(Dispatchers.IO) {
                            val at = System.currentTimeMillis()
                            runCatching { manager.sendFamilyGuardSample(relation,
                                Wire.Sample(id, at, at, 0), stopped = true) }
                        }
                    }) { Text("停止向此家人共享") }
                }
                Button(onClick = {
                    feedback = runCatching { FamilyGuardService.stop(context); "停止请求已发出" }
                        .getOrElse { repository.end(); "本机共享已关闭" }
                    refresh()
                }, modifier = Modifier.fillMaxWidth()) { Text("停止全部采集与共享") }
            }
        }
    } else {
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("开启 1 小时守护会话", style = MaterialTheme.typography.titleLarge)
                Text("每位家人的授权独立。历史选项只共享本次会话中新生成的位置点。")
                if (peers.isEmpty()) Text("尚未建立帮助关系；可先使用本机轨迹记录。")
                peers.forEach { peer ->
                    val id = peer.relationId
                    val mask = masks[id] ?: 0
                    Text(manager.displayPeerNickname(id, peer.peerFingerprint),
                        style = MaterialTheme.typography.titleMedium)
                    fun toggle(bit: Int, enabled: Boolean) {
                        var next = if (enabled) mask or bit else mask and bit.inv()
                        if (next and Wire.LOCATION == 0) next = next and Wire.HISTORY.inv()
                        masks[id] = next
                    }
                    FamilyFlag("电量、充电和网络类型", mask and Wire.DEVICE != 0) { toggle(Wire.DEVICE, it) }
                    FamilyFlag("本次会话的位置", mask and Wire.LOCATION != 0) { toggle(Wire.LOCATION, it) }
                    FamilyFlag("允许对方保留本次位置轨迹", mask and Wire.HISTORY != 0,
                        mask and Wire.LOCATION != 0) { toggle(Wire.HISTORY, it) }
                    FamilyFlag("到达、离开和计划提醒", mask and Wire.EVENTS != 0) { toggle(Wire.EVENTS, it) }
                    HorizontalDivider()
                }
                FamilyFlag("记录自己的行程（本机加密，近七天）", journal) { journal = it }
                Text("计划地点与自动报备", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = zoneLabel, onValueChange = { zoneLabel = it.take(18) },
                    label = { Text("地点名称（自行命名）") }, modifier = Modifier.fillMaxWidth(),
                    singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(100, 300, 500, 1000).forEach { r ->
                        FilterChip(selected = radius == r, onClick = {
                            radius = r
                            zone = zone?.let { SafetyZonePolicy.withRadius(it, r) }
                        }, label = { Text("${r}m") })
                    }
                }
                OutlinedButton(enabled = !busy, onClick = {
                    if (!manager.locationPermissionGranted()) { askPermissions(true); return@OutlinedButton }
                    busy = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { runCatching { manager.captureOwnLocation() } }
                        result.getOrNull()?.let { fix ->
                            zone = SafetyZonePolicy.create(fix.latitudeE7, fix.longitudeE7, radius,
                                fix.capturedAtMillis)
                            feedback = "已将本机当前位置设为地点中心（未共享）"
                        } ?: run { feedback = "未取得有效定位，请到室外后重试" }
                        busy = false
                    }
                }) { Text(if (zone == null) "将我当前位置设为地点" else "重新设置地点中心") }
                if (zone != null) TextButton(onClick = { zone = null }) { Text("清除地点") }
                Text("预定报平安时间（到点提醒，不代表失踪）")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(0, 15, 30, 45).forEach { minutes ->
                        FilterChip(selected = deadline == minutes, onClick = { deadline = minutes },
                            label = { Text(if (minutes == 0) "关闭" else "${minutes}分") })
                    }
                }
                Button(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = {
                    if (FamilyGuardService.running) { feedback = "旧会话正在结束，请稍后重试"; return@Button }
                    val selected = masks.filter { (id, mask) -> mask != 0 && peers.any { it.relationId == id } }
                    if (selected.isEmpty() && !journal && zone == null && deadline == 0) {
                        feedback = "请选择至少一个共享或本机守护项目"; return@Button
                    }
                    if (selected.size > 4) { feedback = "测试版最多选四条关系"; return@Button }
                    val location = journal || zone != null || selected.values.any { it and Wire.LOCATION != 0 }
                    if ((location && !manager.locationPermissionGranted()) || !FamilyGuardNotifications.enabled(context)) {
                        askPermissions(location); feedback = "请允许可见通知及所需定位权限，再开始会话"; return@Button
                    }
                    startConfirm = true
                }) { Text("确认并开始守护") }
            }
        }
    }
    if (startConfirm) AlertDialog(onDismissRequest = { startConfirm = false },
        title = { Text("开始限时共享？") },
        text = { Text("仅发送您勾选的数据给指定关系，接收方也必须主动开启接收。位置在后台使用时会保持通知；不自动重启、到期停止。") },
        confirmButton = { TextButton(onClick = {
            startConfirm = false
            feedback = runCatching {
                repository.configure(masks.filter { (id, mask) -> mask != 0 && peers.any { it.relationId == id } },
                    journal, deadline, zoneLabel.trim(), zone, System.currentTimeMillis())
                try { FamilyGuardService.start(context) } catch (error: Exception) {
                    repository.end(); throw error
                }
                "正在启动限时守护"
            }.getOrElse { "启动失败：${it.message?.take(80) ?: "请检查权限"}" }
            refresh()
        }) { Text("我同意并开始") } }, dismissButton = {
            TextButton(onClick = { startConfirm = false }) { Text("取消") }
        })
    if (feedback.isNotBlank()) Text(feedback, color = MaterialTheme.colorScheme.primary)
    if (state.error.isNotBlank()) Text(state.error, color = MaterialTheme.colorScheme.error)

    Text("家人位置总览", style = MaterialTheme.typography.titleLarge)
    Text("离线相对位置图（无道路底图）；只绘制最新有效坐标，不会向外部地图自动上传。")
    FamilyPositionPlot(listOfNotNull(local) + activePoints, false)
    peers.forEach { peer ->
        val id = peer.relationId
        val sample = state.remotes[id]?.sample
        val fresh = sample != null && Wire.fresh(sample, now)
        val signedOnline = manager.snapshot().history.lastVerifiedAt[id]?.let { now - it <= Wire.FRESH_MS } == true
        val point = sample?.point?.takeIf { fresh && now - it.at <= Wire.FRESH_MS }
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(manager.displayPeerNickname(id, peer.peerFingerprint),
                    style = MaterialTheme.typography.titleMedium)
                FamilyFlag("允许本机接收此家人的会话状态", id in state.accepting) {
                    repository.accept(id, it); refresh()
                }
                Text(when {
                    fresh -> "已收到有效签名状态 · " + familyTime(requireNotNull(sample).at)
                    sample != null -> "状态已过期，当前位置未知"
                    signedOnline -> "近期已验签在线 · 未共享状态"
                    else -> "尚未收到近期有效状态"
                })
                if (fresh && sample != null && sample.flags and Wire.DEVICE != 0) {
                    Text("电量：${if (sample.battery >= 0) "${sample.battery}%" else "未知"} · " +
                        (if (sample.charging) "充电中" else "未报告充电") + " · " +
                        when (sample.network) {
                            Wire.Network.WIFI -> "Wi-Fi"
                            Wire.Network.MOBILE -> "移动数据"
                            Wire.Network.OFFLINE -> "离线采样"
                            else -> "其他/未知网络"
                        })
                    if (Wire.isLowBattery(sample)) Text("低电量提醒，请留意",
                        color = MaterialTheme.colorScheme.error)
                }
                if (point != null) {
                    Text("定位精度约 ${point.accuracyCm / 100} 米 · ${familyTime(point.at)}")
                    local?.let { own -> Text("直线距离约 " + "%.2f".format(
                        SafetyZonePolicy.distanceMeters(own.latE7, own.lonE7,
                            point.latE7, point.lonE7) / 1000.0) + " km") }
                    val fix = ReceivedLocationFix(id, peer.peerFingerprint, point.latE7, point.lonE7,
                        point.accuracyCm, point.at, now, "N")
                    Text("打开外部地图可能将该坐标交给地图服务。", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { feedback = runCatching {
                            ThirdPartyMapLauncher.openDomestic(context, fix, ThirdPartyMapLauncher.DOMESTIC_AUTO)
                        }.getOrElse { "地图打不开" } }) { Text("国内地图") }
                        OutlinedButton(onClick = { feedback = runCatching {
                            ThirdPartyMapLauncher.openGoogle(context, fix)
                        }.getOrElse { "地图打不开" } }) { Text("Google 地图") }
                    }
                }
                if (fresh && sample != null && sample.event != Wire.Event.NONE)
                    Text(FamilyGuardRepository.eventText(sample.event, sample.label))
                val trace = state.tracks[id].orEmpty()
                if (trace.isNotEmpty()) {
                    Text("获授权的会话轨迹 · ${trace.size} 点")
                    FamilyPositionPlot(trace, true)
                }
            }
        }
    }
    Text("本机历史与报备", style = MaterialTheme.typography.titleLarge)
    Text("本机加密记录：${state.journal.size} 个位置点（上限 ${Wire.MAX_TRACK_POINTS}）")
    if (state.journal.isNotEmpty()) {
        val days = state.journal.groupBy { java.text.SimpleDateFormat("yyyy-MM-dd",
            java.util.Locale.getDefault()).format(Date(it.at)) }
        val day = selectedDay?.takeIf { it in days } ?: days.keys.last()
        days.keys.toList().asReversed().forEach { date ->
            TextButton(onClick = { selectedDay = date }) {
                Text((if (date == day) "• " else "") + date + " · " + days.getValue(date).size + " 点")
            }
        }
        val dayTrack = days.getValue(day)
        FamilyPositionPlot(dayTrack, true)
        Text("首条 ${familyTime(dayTrack.first().at)} · 最近 ${familyTime(dayTrack.last().at)}")
        dayTrack.takeLast(6).asReversed().forEach { point ->
            Text("${familyTime(point.at)} · 精度约 ${point.accuracyCm / 100} 米",
                style = MaterialTheme.typography.bodySmall)
        }
    }
    state.ownEvents.asReversed().take(12).forEach { (at, event) -> Text("${familyTime(at)} · $event") }
    OutlinedButton(onClick = { clearConfirm = true }) { Text("清除本机及接收轨迹") }
    if (clearConfirm) AlertDialog(onDismissRequest = { clearConfirm = false },
        title = { Text("删除轨迹？") }, text = { Text("删除本机历史和本机暂存的家人轨迹。不会远程擦除已经接收的数据。") },
        confirmButton = { TextButton(onClick = {
            clearConfirm = false
            feedback = runCatching { repository.clearHistory(); "已删除" }.getOrElse { "删除失败" }
            refresh()
        }) { Text("删除") } }, dismissButton = {
            TextButton(onClick = { clearConfirm = false }) { Text("取消") }
        })
    if (peers.any { it.role == PairingRole.SUBJECT }) {
        Button(onClick = { checkinConfirm = true }) { Text("主动报平安") }
    }
    if (checkinConfirm) AlertDialog(onDismissRequest = { checkinConfirm = false },
        title = { Text("向已绑定救助者报平安？") },
        confirmButton = { TextButton(onClick = {
            checkinConfirm = false
            scope.launch {
                feedback = withContext(Dispatchers.IO) { runCatching {
                    manager.createOwnCheckin(); repository.markSafe(System.currentTimeMillis()); manager.deliverPending()
                    "已生成报平安；请在求助页核对实际签名回执"
                }.getOrElse { "报平安未完成" } }
            }
        }) { Text("确认") } }, dismissButton = {
            TextButton(onClick = { checkinConfirm = false }) { Text("取消") }
        })
    OutlinedButton(onClick = openHelp) { Text("返回原有 SOS / 失联提醒 / 家人求助") }
}

@Composable private fun FamilyFlag(label: String, checked: Boolean, enabled: Boolean = true,
                                   change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = change)
        Text(label, modifier = Modifier.padding(top = 12.dp))
    }
}
private fun familyTime(at: Long) = DateFormat.getDateTimeInstance().format(Date(at))

/** Local, no tiles/network. Break traces across unsampled intervals, never invent a route. */
@Composable private fun FamilyPositionPlot(points: List<Wire.Point>, trace: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    if (points.isEmpty()) {
        Text("暂无有效位置", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val selected = points.takeLast(Wire.MAX_TRACK_POINTS)
    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        val origin = selected.first()
        fun relative(p: Wire.Point): Pair<Double, Double> {
            val delta = (p.lonE7.toDouble() - origin.lonE7) / 1e7
            val wrapped = ((delta + 540.0) % 360.0) - 180.0
            return wrapped * cos(Math.toRadians(origin.latE7 / 1e7)) to
                (p.latE7.toDouble() - origin.latE7) / 1e7
        }
        val coords = selected.map(::relative)
        val minX = coords.minOf { it.first }; val maxX = coords.maxOf { it.first }
        val minY = coords.minOf { it.second }; val maxY = coords.maxOf { it.second }
        val scale = minOf(size.width * 0.8 / (maxX - minX).coerceAtLeast(0.00001),
            size.height * 0.8 / (maxY - minY).coerceAtLeast(0.00001))
        val offsets = coords.map { (x, y) -> Offset(
            (size.width / 2 + (x - (maxX + minX) / 2) * scale).toFloat(),
            (size.height / 2 - (y - (maxY + minY) / 2) * scale).toFloat()) }
        for (i in 1..4) {
            drawLine(grid, Offset(size.width * i / 5, 0f), Offset(size.width * i / 5, size.height))
            drawLine(grid, Offset(0f, size.height * i / 5), Offset(size.width, size.height * i / 5))
        }
        if (trace) for (i in 1 until offsets.size) {
            if (selected[i].at - selected[i - 1].at in 1..Wire.FRESH_MS)
                drawLine(color, offsets[i - 1], offsets[i], strokeWidth = 3.dp.toPx())
        }
        offsets.forEachIndexed { i, off ->
            drawCircle(color, radius = (if (i == offsets.lastIndex) 5.dp else 3.dp).toPx(), center = off)
        }
    }
}
