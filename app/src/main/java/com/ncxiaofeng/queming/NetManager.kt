package com.ncxiaofeng.queming

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import org.json.JSONObject
import java.io.BufferedReader
import java.io.Closeable
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class NetManager(private val activity: Activity) {
    companion object {
        private val APP_UUID: UUID = UUID.fromString("8ce255c0-200a-11e0-ac64-0800200c9a66")
        const val REQ_BT_PERMS = 2001
        private const val LAN_TCP_PORT = 18842
        private const val LAN_UDP_PORT = 18843
        private const val DISCOVERY_DURATION_MS = 7000L
    }

    private class LanConnection(val connId: String, val sock: Socket, val out: OutputStream)

    var mode: String = "offline" // offline | lan | bt
    private val peerRegistry = PeerRegistry()
    val peers: CopyOnWriteArrayList<String> = peerRegistry.peers
    val chatLogs = CopyOnWriteArrayList<String>()
    val discoveredLanRooms = CopyOnWriteArrayList<LanRoomInfo>()
    val discoveredBtDevices = CopyOnWriteArrayList<BtDeviceInfo>()
    var hostShortCode: String = ""
    var hostIp: String = ""

    var onStateChanged: (() -> Unit)? = null
    var onToast: ((String) -> Unit)? = null
    var onRemoteStartGame: ((String) -> Unit)? = null
    var onChatMessage: ((String, String) -> Unit)? = null
    var onGameAction: ((JSONObject) -> Unit)? = null
    var onPeerJoined: ((String) -> Unit)? = null
    /** 3 次退避重连均失败后的兜底提示（可继续单机或开启 AI 托管）。 */
    var onDisconnectedFallback: ((String) -> Unit)? = null
    private val clientId: String = UUID.randomUUID().toString()
    val isHost: Boolean get() = lanHosting || btHosting
    val isOnline: Boolean get() = peerRegistry.isOnline

    private var btAdapter: BluetoothAdapter? = null
    private var btServer: BluetoothServerSocket? = null
    private var btSocket: BluetoothSocket? = null
    private var btOut: OutputStream? = null
    private var btReceiverRegistered = false
    private var pendingBtAction: (() -> Unit)? = null
    @Volatile private var btHosting = false

    private var lanServer: ServerSocket? = null
    private val lanConnections = CopyOnWriteArrayList<LanConnection>()
    private val lanOuts = CopyOnWriteArrayList<OutputStream>()
    @Volatile private var lanHosting = false
    @Volatile private var lanScanning = false
    @Volatile private var keepAliveRunning = false

    // 客户端断线自动退避重连状态
    private class ConnectTarget(
        val kind: String, // lan | bt
        val myName: String,
        val ip: String = "",
        val address: String = "",
        val devName: String = ""
    )
    @Volatile private var lastTarget: ConnectTarget? = null
    @Volatile private var manualDisconnect = false
    @Volatile private var reconnectRunning = false
    @Volatile private var activeClientLanSock: Socket? = null
    @Volatile private var activeClientBtSock: BluetoothSocket? = null
    private var reconnectPolicy: ReconnectPolicy? = null
    private var reconnectThread: Thread? = null

    // Wi-Fi MulticastLock（建房与搜房各自独立持有，避免提前互相释放）
    private var hostMulticastLock: WifiManager.MulticastLock? = null
    private var discoveryMulticastLock: WifiManager.MulticastLock? = null

    // mDNS (NsdManager) 搜房/建房兜底
    private var nsdManager: NsdManager? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    @Volatile private var nsdDiscovering = false
    private val nsdResolveExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "queming-nsd-resolve").apply { isDaemon = true }
    }
    // 单线程 FIFO 发送，保证房主权威状态快照的 seq 顺序到达客户端
    private val sendExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "queming-send").apply { isDaemon = true }
    }

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (BluetoothDevice.ACTION_FOUND == intent?.action) {
                @Suppress("DEPRECATION")
                val dev = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                try {
                    val n = dev.name
                    val a = dev.address
                    if (!n.isNullOrBlank() && !a.isNullOrBlank() && discoveredBtDevices.none { it.address == a }) {
                        discoveredBtDevices.add(BtDeviceInfo(n, a, false))
                        notifyUi()
                    }
                } catch (_: SecurityException) {}
            }
        }
    }

    init {
        val mgr = activity.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        btAdapter = mgr?.adapter
        nsdManager = activity.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
        chatLogs.add("[系统] 支持局域网自动搜房 / 6位短房号 / 原生蓝牙直连。")
    }

    private fun notifyUi() = activity.runOnUiThread { onStateChanged?.invoke() }
    private fun toast(msg: String) = activity.runOnUiThread { onToast?.invoke(msg) }

    private fun closeQuietly(c: Closeable?) {
        try { c?.close() } catch (_: Exception) {}
    }

    /** 主动断开/发起新连接时取消旧重连，避免幽灵重连。 */
    @Synchronized
    private fun cancelReconnect() {
        manualDisconnect = true
        reconnectPolicy?.cancel()
        reconnectPolicy = null
        reconnectRunning = false
        activeClientLanSock = null
        activeClientBtSock = null
        reconnectThread?.let { try { it.interrupt() } catch (_: Exception) {} }
        reconnectThread = null
    }

    /** 记录客户端最近一次主动连接目标，并允许该连接后续异常断开时自动重连。 */
    @Synchronized
    private fun markClientTarget(target: ConnectTarget) {
        cancelReconnect()
        lastTarget = target
        manualDisconnect = false
    }

    private fun tryConnectTarget(target: ConnectTarget): Boolean {
        return try {
            when (target.kind) {
                "lan" -> {
                    val sock = Socket()
                    sock.connect(InetSocketAddress(target.ip, LAN_TCP_PORT), 4000)
                    attachLanSocket(sock, relay = false, myName = target.myName)
                    activeClientLanSock === sock
                }
                "bt" -> {
                    val adapter = btAdapter ?: return false
                    if (adapter.isDiscovering) adapter.cancelDiscovery()
                    btHosting = false
                    closeQuietly(btServer)
                    btServer = null
                    val dev = adapter.getRemoteDevice(target.address)
                    val sock = dev.createRfcommSocketToServiceRecord(APP_UUID)
                    sock.connect()
                    attachBtSocket(sock, target.devName, target.myName, asHost = false)
                    activeClientBtSock === sock
                }
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    /** 客户端侧非主动断开后启动最多 3 次指数退避重连；成功恢复连接，失败回调兜底提示。 */
    private fun scheduleReconnect(reason: String) {
        val target = lastTarget ?: return
        if (reconnectRunning || manualDisconnect || isHost) return
        val policy = ReconnectPolicy()
        synchronized(this) {
            if (reconnectRunning || manualDisconnect || isHost) return
            reconnectPolicy = policy
            reconnectRunning = true
            manualDisconnect = false
        }
        val worker = thread(isDaemon = true, name = "queming-reconnect") {
            try {
                addLog("系统", reason)
                toast(reason)
                var succeeded = false
                while (!manualDisconnect && !isHost && !policy.isCancelled) {
                    val delay = policy.nextDelayMs() ?: break
                    val attempt = policy.attemptCount
                    val waitMsg = "第 $attempt/3 次重连将在 ${delay / 1000} 秒后开始..."
                    addLog("系统", waitMsg)
                    toast(waitMsg)
                    try {
                        Thread.sleep(delay)
                    } catch (_: InterruptedException) {
                        break
                    }
                    if (manualDisconnect || isHost || policy.isCancelled) break
                    val tryingMsg = "正在第 $attempt/3 次重连..."
                    addLog("系统", tryingMsg)
                    toast(tryingMsg)
                    if (tryConnectTarget(target)) {
                        succeeded = true
                        addLog("系统", "重连成功，已恢复联机")
                        toast("重连成功，已恢复联机")
                        break
                    }
                }
                if (!succeeded && !manualDisconnect && !policy.isCancelled) {
                    addLog("系统", ReconnectPolicy.FALLBACK_MESSAGE)
                    toast(ReconnectPolicy.FALLBACK_MESSAGE)
                    activity.runOnUiThread { onDisconnectedFallback?.invoke(ReconnectPolicy.FALLBACK_MESSAGE) }
                }
            } finally {
                synchronized(this@NetManager) {
                    if (reconnectPolicy === policy) {
                        reconnectPolicy = null
                        reconnectRunning = false
                        reconnectThread = null
                    }
                }
            }
        }
        synchronized(this) {
            if (reconnectPolicy === policy) reconnectThread = worker
        }
    }

    private fun refreshMode() {
        mode = when {
            lanHosting || lanConnections.isNotEmpty() -> "lan"
            btHosting || btSocket != null -> "bt"
            else -> "offline"
        }
    }

    /** 进入建房/直连活跃状态时启动或更新前台保活；全部断开时停止。 */
    private fun syncKeepAlive() {
        val active = lanHosting || btHosting || isOnline
        if (!active && !keepAliveRunning) return
        keepAliveRunning = active
        if (active) {
            NetKeepAliveService.start(activity, "雀鸣联机保持中 · $mode")
        } else {
            NetKeepAliveService.stop(activity)
        }
    }

    private fun acquireMulticastLock(tag: String): WifiManager.MulticastLock? {
        return try {
            val wifi = activity.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
            val lock = wifi.createMulticastLock(tag)
            lock.setReferenceCounted(false)
            lock.acquire()
            lock
        } catch (_: Exception) {
            null
        }
    }

    private fun releaseMulticastLock(lock: WifiManager.MulticastLock?) {
        try {
            if (lock?.isHeld == true) lock.release()
        } catch (_: Exception) {}
    }

    private fun releaseHostMulticastLock() {
        releaseMulticastLock(hostMulticastLock)
        hostMulticastLock = null
    }

    private fun releaseDiscoveryMulticastLock() {
        releaseMulticastLock(discoveryMulticastLock)
        discoveryMulticastLock = null
    }

    private fun registerNsdService(nickname: String, code: String, ip: String, modeTitle: String = "") {
        val mgr = nsdManager ?: return
        unregisterNsdService()
        val info = NsdServiceInfo().apply {
            serviceName = "queming-$code"
            serviceType = NetProtocol.NSD_SERVICE_TYPE
            port = LAN_TCP_PORT
            setAttribute("nickname", nickname)
            setAttribute("code", code)
            setAttribute("ip", ip)
            setAttribute("modeTitle", modeTitle)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
        }
        nsdRegistrationListener = listener
        try {
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: IllegalArgumentException) {
            nsdRegistrationListener = null
        } catch (_: Exception) {
            nsdRegistrationListener = null
        }
    }

    private fun unregisterNsdService() {
        val listener = nsdRegistrationListener ?: return
        nsdRegistrationListener = null
        try {
            nsdManager?.unregisterService(listener)
        } catch (_: IllegalArgumentException) {
            // 重复反注册或注册未完成，安全吞掉
        } catch (_: Exception) {
        }
    }

    private fun addDiscoveredRoom(name: String, code: String, ip: String, modeTitle: String = "") {
        if (ip.isBlank() || !NetProtocol.isValidIpv4(ip)) return
        if (discoveredLanRooms.none { it.ip == ip }) {
            discoveredLanRooms.add(LanRoomInfo(name, code, ip, modeTitle))
            notifyUi()
        }
    }

    private fun resolveNsdService(service: NsdServiceInfo) {
        val mgr = nsdManager ?: return
        try {
            // NsdManager 同一时刻仅支持一个 resolve，串行执行避免 Android 抛 IllegalArgumentException
            nsdResolveExecutor.execute {
                try {
                    mgr.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(service: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            val host = resolved.host ?: return
                            val ip = host.hostAddress ?: return
                            val attrs = resolved.attributes
                            val code = attrs["code"]?.toString() ?: ""
                            val nickname = attrs["nickname"]?.toString()?.trim()
                            val serviceName = resolved.serviceName?.trim()
                            val modeTitle = attrs["modeTitle"]?.toString()?.trim() ?: ""
                            val name = when {
                                !nickname.isNullOrBlank() -> nickname
                                !serviceName.isNullOrBlank() -> serviceName
                                else -> ip
                            }
                            addDiscoveredRoom(name, code, ip, modeTitle)
                        }
                    })
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun startNsdDiscovery() {
        val mgr = nsdManager ?: return
        stopNsdDiscovery()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                nsdDiscovering = false
                stopNsdDiscovery()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                nsdDiscovering = false
            }

            override fun onDiscoveryStarted(serviceType: String) {
                nsdDiscovering = true
            }

            override fun onDiscoveryStopped(serviceType: String) {
                nsdDiscovering = false
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                val type = service.serviceType ?: return
                if (!type.startsWith(NetProtocol.NSD_SERVICE_TYPE.substring(0, NetProtocol.NSD_SERVICE_TYPE.length - 1))) return
                resolveNsdService(service)
            }

            override fun onServiceLost(service: NsdServiceInfo) {}
        }
        nsdDiscoveryListener = listener
        try {
            mgr.discoverServices(NetProtocol.NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
            nsdDiscoveryListener = null
            nsdDiscovering = false
        }
    }

    private fun stopNsdDiscovery() {
        val listener = nsdDiscoveryListener ?: return
        nsdDiscoveryListener = null
        try {
            nsdManager?.stopServiceDiscovery(listener)
        } catch (_: IllegalArgumentException) {
            // 尚未开始或已停止，安全吞掉
        } catch (_: Exception) {
        }
        nsdDiscovering = false
    }

    private fun stopLanHosting() {
        if (!lanHosting) return
        lanHosting = false
        closeQuietly(lanServer)
        lanServer = null
        releaseHostMulticastLock()
        unregisterNsdService()
        hostShortCode = ""
        hostIp = ""
        refreshMode()
        syncKeepAlive()
        notifyUi()
    }

    fun addLog(sender: String, msg: String) {
        chatLogs.add("[$sender] $msg")
        if (chatLogs.size > 60) chatLogs.removeAt(0)
        notifyUi()
    }

    fun getLocalIpv4(): String? {
        return try {
            var fallback: String? = null
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces != null && ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.lowercase()
                for (addr in Collections.list(nif.inetAddresses)) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (name.contains("wlan") || name.contains("ap") || name.contains("wifi")) return ip
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback
        } catch (_: Exception) { null }
    }

    // ==================== NATIVE LAN ====================
    fun startLanHost(nickname: String, modeTitle: String = "") {
        cancelReconnect()
        lastTarget = null
        thread(isDaemon = true) {
            try {
                val ip = getLocalIpv4()
                if (ip == null) {
                    toast("未检测到 Wi-Fi 或热点局域网，请先连入同一网络")
                    return@thread
                }
                val code = NetProtocol.ipToShortCode(ip)
                closeQuietly(lanServer)
                lanServer = ServerSocket(LAN_TCP_PORT)
                lanHosting = true
                hostShortCode = code
                hostIp = ip
                hostMulticastLock = acquireMulticastLock("queming_lan_host")
                registerNsdService(nickname, code, ip, modeTitle)
                mode = "lan"
                val modeSuffix = if (modeTitle.isNotBlank()) " · $modeTitle" else ""
                addLog("局域网", "房间已创建！6位短房号 $code ($ip)$modeSuffix，正在广播...")
                toast("建房成功！短房号：$code$modeSuffix")
                syncKeepAlive()
                notifyUi()

                thread(isDaemon = true) {
                    while (lanHosting && lanServer?.isClosed == false) {
                        try {
                            val client = lanServer!!.accept()
                            attachLanSocket(client, true, nickname)
                        } catch (_: Exception) {}
                    }
                }

                thread(isDaemon = true) {
                    try {
                        DatagramSocket().use { udp ->
                            udp.broadcast = true
                            val payload = NetProtocol.formatUdpBeacon(nickname, code, ip, modeTitle).toByteArray(StandardCharsets.UTF_8)
                            val subnet = ip.substring(0, ip.lastIndexOf('.') + 1) + "255"
                            val b1 = InetAddress.getByName("255.255.255.255")
                            val b2 = InetAddress.getByName(subnet)
                            while (lanHosting) {
                                try {
                                    udp.send(DatagramPacket(payload, payload.size, b1, LAN_UDP_PORT))
                                    udp.send(DatagramPacket(payload, payload.size, b2, LAN_UDP_PORT))
                                } catch (_: Exception) {}
                                Thread.sleep(1500)
                            }
                        }
                    } catch (_: Exception) {
                    } finally {
                        if (!lanHosting) stopLanHosting()
                    }
                }
            } catch (e: Exception) {
                stopLanHosting()
                toast("建房失败: ${e.message}")
            }
        }
    }

    fun startLanDiscovery() {
        if (lanScanning) return
        lanScanning = true
        discoveredLanRooms.clear()
        discoveryMulticastLock = acquireMulticastLock("queming_lan_discovery")
        startNsdDiscovery()
        notifyUi()
        toast("正在搜索同一 Wi-Fi / 热点下的房间...")
        thread(isDaemon = true) {
            try {
                DatagramSocket(LAN_UDP_PORT).use { udp ->
                    udp.soTimeout = DISCOVERY_DURATION_MS.toInt()
                    val buf = ByteArray(512)
                    val end = System.currentTimeMillis() + DISCOVERY_DURATION_MS
                    while (System.currentTimeMillis() < end && lanScanning) {
                        try {
                            val pkt = DatagramPacket(buf, buf.size)
                            udp.receive(pkt)
                            val msg = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8)
                            NetProtocol.parseUdpBeacon(msg)?.let { room ->
                                addDiscoveredRoom(room.hostName, room.code, room.ip, room.modeTitle)
                            }
                        } catch (_: Exception) {}
                    }
                }
            } catch (_: Exception) {
            } finally {
                lanScanning = false
                stopNsdDiscovery()
                releaseDiscoveryMulticastLock()
                if (discoveredLanRooms.isEmpty()) toast("暂未搜到广播房间，可直接输入 6 位短码加入")
            }
        }
    }

    fun connectLan(codeOrIp: String, myName: String) {
        val ip = NetProtocol.decodeCodeOrIp(codeOrIp)
        if (ip == null) {
            toast("短房号或 IP 格式无效")
            return
        }
        markClientTarget(ConnectTarget("lan", myName = myName, ip = ip))
        toast("正在直连 $ip...")
        thread(isDaemon = true) {
            try {
                // 作为客户端连入他人房间时，退出本地建房状态避免双房主冲突
                stopLanHosting()
                val sock = Socket()
                sock.connect(InetSocketAddress(ip, LAN_TCP_PORT), 4000)
                attachLanSocket(sock, false, myName)
            } catch (_: Exception) {
                toast("连接失败：请确认在同一 Wi-Fi/热点且房主已建房")
            }
        }
    }

    private fun attachLanSocket(sock: Socket, relay: Boolean, myName: String) {
        val connId = UUID.randomUUID().toString()
        val isClient = !relay
        if (isClient) activeClientLanSock = sock
        val out = try {
            sock.getOutputStream()
        } catch (e: Exception) {
            if (isClient && activeClientLanSock === sock) activeClientLanSock = null
            closeQuietly(sock)
            toast("通道建立失败: ${e.message}")
            return
        }
        val remote = try { sock.inetAddress?.hostAddress ?: "局域网牌友" } catch (_: Exception) { "局域网牌友" }
        val connection = LanConnection(connId, sock, out)
        lanConnections.add(connection)
        lanOuts.add(out)
        peerRegistry.register(connId, "📡 $remote")
        mode = "lan"
        addLog("局域网", "已直连 $remote！")
        toast("局域网已连接：$remote")
        syncKeepAlive()
        notifyUi()
        sendJson(JSONObject().put("type", "hello").put("from", myName))

        thread(isDaemon = true) {
            try {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                while (true) {
                    val line = reader.readLine() ?: break
                    // 房主侧消费直连客户端的 hello；客户端侧忽略中继过来的他人 hello
                    handleIncoming(line, myName, connId, acceptHello = relay)
                    if (relay) {
                        val bytes = (line + "\n").toByteArray(StandardCharsets.UTF_8)
                        for (o in lanOuts) {
                            if (o !== out) {
                                try { o.write(bytes); o.flush() } catch (_: Exception) {}
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                lanConnections.remove(connection)
                lanOuts.remove(out)
                closeQuietly(sock)
                peerRegistry.unregister(connId)
                val isCurrentClient = isClient && activeClientLanSock === sock
                if (isCurrentClient) activeClientLanSock = null
                refreshMode()
                syncKeepAlive()
                notifyUi()
                if (isCurrentClient && !manualDisconnect && !isHost) {
                    scheduleReconnect("局域网连接已断开，准备自动重连...")
                }
            }
        }
    }

    // ==================== NATIVE BLUETOOTH ====================
    private fun hasBtPerms(): Boolean {
        return if (Build.VERSION.SDK_INT >= 31) {
            activity.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                activity.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun ensureBtPerms(action: () -> Unit) {
        if (btAdapter == null) {
            toast("当前设备不支持蓝牙")
            return
        }
        if (hasBtPerms()) {
            action()
        } else {
            pendingBtAction = action
            val perms = if (Build.VERSION.SDK_INT >= 31) {
                arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            activity.requestPermissions(perms, REQ_BT_PERMS)
        }
    }

    fun onPermissionResult(requestCode: Int) {
        if (requestCode == REQ_BT_PERMS) {
            if (hasBtPerms()) {
                val act = pendingBtAction
                pendingBtAction = null
                act?.invoke()
            } else {
                toast("需要授予附近设备/蓝牙权限才能使用蓝牙直连")
            }
        }
    }

    fun startBtScan() {
        ensureBtPerms {
            try {
                val adapter = btAdapter ?: return@ensureBtPerms
                if (!adapter.isEnabled) {
                    toast("请先打开手机蓝牙开关")
                    activity.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    return@ensureBtPerms
                }
                if (!btReceiverRegistered) {
                    val filter = IntentFilter(BluetoothDevice.ACTION_FOUND)
                    if (Build.VERSION.SDK_INT >= 33) {
                        activity.registerReceiver(btReceiver, filter, Context.RECEIVER_EXPORTED)
                    } else {
                        activity.registerReceiver(btReceiver, filter)
                    }
                    btReceiverRegistered = true
                }
                discoveredBtDevices.clear()
                adapter.bondedDevices?.forEach { d ->
                    val n = d.name
                    val a = d.address
                    if (!n.isNullOrBlank() && !a.isNullOrBlank()) {
                        discoveredBtDevices.add(BtDeviceInfo(n, a, true))
                    }
                }
                if (adapter.isDiscovering) adapter.cancelDiscovery()
                adapter.startDiscovery()
                toast("正在扫描系统已配对及附近蓝牙设备...")
                notifyUi()
            } catch (_: SecurityException) {
                toast("缺少蓝牙权限，请在系统设置中允许")
            } catch (e: Exception) {
                toast("蓝牙扫描失败: ${e.message}")
            }
        }
    }

    fun startBtHost(myName: String) {
        cancelReconnect()
        lastTarget = null
        ensureBtPerms {
            try {
                val adapter = btAdapter ?: return@ensureBtPerms
                if (!adapter.isEnabled) {
                    toast("请先打开手机蓝牙开关")
                    activity.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    return@ensureBtPerms
                }
                addLog("蓝牙", "蓝牙房主已开启，等待附近牌友连入...")
                toast("蓝牙候客已开启，请让好友扫描并点击你的手机")
                btHosting = true
                syncKeepAlive()
                thread(isDaemon = true) {
                    try {
                        closeQuietly(btServer)
                        btServer = adapter.listenUsingRfcommWithServiceRecord("QueMing", APP_UUID)
                        val client = btServer!!.accept()
                        val peerName = try { client.remoteDevice?.name ?: "蓝牙牌友" } catch (_: SecurityException) { "蓝牙牌友" }
                        attachBtSocket(client, peerName, myName, asHost = true)
                    } catch (_: Exception) {
                        btHosting = false
                        refreshMode()
                        syncKeepAlive()
                        notifyUi()
                    }
                }
            } catch (e: Exception) {
                btHosting = false
                syncKeepAlive()
                toast("蓝牙候客失败: ${e.message}")
            }
        }
    }

    fun connectBt(address: String, devName: String, myName: String) {
        markClientTarget(ConnectTarget("bt", myName = myName, address = address, devName = devName))
        ensureBtPerms {
            toast("正在连接蓝牙设备 $devName...")
            thread(isDaemon = true) {
                try {
                    val adapter = btAdapter ?: return@thread
                    if (adapter.isDiscovering) adapter.cancelDiscovery()
                    // 作为客户端主动连入时，关闭本机蓝牙候客监听，避免双方同时判定为房主导致同步死循环
                    btHosting = false
                    closeQuietly(btServer)
                    btServer = null
                    val dev = adapter.getRemoteDevice(address)
                    val sock = dev.createRfcommSocketToServiceRecord(APP_UUID)
                    sock.connect()
                    attachBtSocket(sock, devName, myName, asHost = false)
                } catch (_: Exception) {
                    toast("连接失败：请确认对方已点击「开启蓝牙候客」")
                }
            }
        }
    }

    private fun attachBtSocket(sock: BluetoothSocket, peerName: String, myName: String, asHost: Boolean) {
        val connId = UUID.randomUUID().toString()
        val isClient = !asHost
        if (isClient) activeClientBtSock = sock
        try {
            closeQuietly(btSocket)
            btSocket = sock
            btOut = sock.outputStream
        } catch (e: Exception) {
            if (btSocket === sock) {
                btSocket = null
                btOut = null
            }
            if (isClient && activeClientBtSock === sock) activeClientBtSock = null
            closeQuietly(sock)
            toast("蓝牙通道失败: ${e.message}")
            return
        }
        btHosting = asHost
        mode = "bt"
        peerRegistry.register(connId, "🔵 $peerName")
        addLog("蓝牙", "已与 $peerName 建立原生蓝牙直连！")
        toast("蓝牙直连成功：$peerName")
        syncKeepAlive()
        notifyUi()
        sendJson(JSONObject().put("type", "hello").put("from", myName))

        thread(isDaemon = true) {
            try {
                val reader = BufferedReader(InputStreamReader(sock.inputStream, StandardCharsets.UTF_8))
                while (true) {
                    val line = reader.readLine() ?: break
                    handleIncoming(line, myName, connId, acceptHello = true)
                }
            } catch (_: Exception) {
                addLog("蓝牙", "蓝牙连接已断开")
            } finally {
                if (btSocket === sock) {
                    btSocket = null
                    btOut = null
                    btHosting = false
                    closeQuietly(btServer)
                    btServer = null
                }
                closeQuietly(sock)
                peerRegistry.unregister(connId)
                val isCurrentClient = isClient && activeClientBtSock === sock
                if (isCurrentClient) activeClientBtSock = null
                refreshMode()
                syncKeepAlive()
                notifyUi()
                if (isCurrentClient && !manualDisconnect && !isHost) {
                    scheduleReconnect("蓝牙连接已断开，准备自动重连...")
                }
            }
        }
    }

    fun sendChat(from: String, text: String) {
        addLog(from, text)
        sendJson(JSONObject().put("type", "chat").put("from", from).put("text", text))
    }

    fun broadcastStartGame(from: String, modeId: String) {
        sendJson(JSONObject().put("type", "start").put("from", from).put("mode", modeId))
    }

    fun sendGameAction(action: JSONObject) {
        if (!isOnline) return
        sendJson(JSONObject().put("type", "game_action").put("payload", action))
    }

    private fun sendJson(obj: JSONObject) {
        if (!obj.has("senderId")) obj.put("senderId", clientId)
        val bytes = (obj.toString() + "\n").toByteArray(StandardCharsets.UTF_8)
        sendExecutor.execute {
            for (o in lanOuts) {
                try { o.write(bytes); o.flush() } catch (_: Exception) {}
            }
            btOut?.let { out ->
                try { out.write(bytes); out.flush() } catch (_: Exception) {}
            }
        }
    }

    private fun handleIncoming(raw: String, myName: String, connId: String, acceptHello: Boolean) {
        try {
            val j = JSONObject(raw)
            // 过滤本机发出后被中继回来的回声包，防止任何协议死循环
            if (j.optString("senderId") == clientId) return
            val from = j.optString("from", "牌友")
            when (j.optString("type")) {
                "hello" -> {
                    if (acceptHello) peerRegistry.bindNickname(connId, from)
                    addLog("系统", "$from 加入了牌桌！")
                    sendJson(JSONObject().put("type", "welcome").put("from", myName))
                    notifyUi()
                    activity.runOnUiThread { onPeerJoined?.invoke(from) }
                }
                "welcome" -> {
                    peerRegistry.bindNickname(connId, from)
                    notifyUi()
                }
                "chat" -> {
                    val txt = j.optString("text")
                    addLog(from, txt)
                    activity.runOnUiThread { onChatMessage?.invoke(from, txt) }
                }
                "start" -> {
                    val m = j.optString("mode")
                    addLog("系统", "$from 发起了牌局")
                    activity.runOnUiThread { onRemoteStartGame?.invoke(m) }
                }
                "game_action" -> {
                    val payload = j.optJSONObject("payload") ?: return
                    // 注：局域网多客户端中继已在 attachLanSocket 中排除来源 socket 后完成；
                    // 蓝牙为点对点直连，严禁把收到的消息再 sendJson 回发给对方，否则会引发无限乒乓同步风暴。
                    activity.runOnUiThread { onGameAction?.invoke(payload) }
                }
            }
        } catch (_: Exception) {}
    }

    fun destroy() {
        cancelReconnect()
        lastTarget = null
        lanHosting = false
        lanScanning = false
        btHosting = false
        for (c in lanConnections) {
            closeQuietly(c.sock)
        }
        lanConnections.clear()
        lanOuts.clear()
        peerRegistry.clear()
        discoveredLanRooms.clear()
        discoveredBtDevices.clear()
        closeQuietly(lanServer)
        lanServer = null
        if (btReceiverRegistered) {
            try { activity.unregisterReceiver(btReceiver) } catch (_: Exception) {}
            btReceiverRegistered = false
        }
        closeQuietly(btServer)
        btServer = null
        closeQuietly(btSocket)
        btSocket = null
        btOut = null
        releaseHostMulticastLock()
        releaseDiscoveryMulticastLock()
        unregisterNsdService()
        stopNsdDiscovery()
        try { nsdResolveExecutor.shutdownNow() } catch (_: Exception) {}
        try { sendExecutor.shutdownNow() } catch (_: Exception) {}
        keepAliveRunning = false
        NetKeepAliveService.stop(activity)
        mode = "offline"
    }
}
