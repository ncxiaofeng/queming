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
import android.os.Build
import org.json.JSONObject
import java.io.BufferedReader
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
import kotlin.concurrent.thread

data class LanRoomInfo(val hostName: String, val code: String, val ip: String)
data class BtDeviceInfo(val name: String, val address: String, val bonded: Boolean)

class NetManager(private val activity: Activity) {
    companion object {
        private val APP_UUID: UUID = UUID.fromString("8ce255c0-200a-11e0-ac64-0800200c9a66")
        const val REQ_BT_PERMS = 2001
        private const val LAN_TCP_PORT = 18842
        private const val LAN_UDP_PORT = 18843
    }

    var mode: String = "offline" // offline | lan | bt
    val peers = CopyOnWriteArrayList<String>()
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
    private val clientId: String = UUID.randomUUID().toString()
    val isHost: Boolean get() = lanHosting || btHosting
    val isOnline: Boolean get() = peers.isNotEmpty()

    private var btAdapter: BluetoothAdapter? = null
    private var btServer: BluetoothServerSocket? = null
    private var btSocket: BluetoothSocket? = null
    private var btOut: OutputStream? = null
    private var btReceiverRegistered = false
    private var pendingBtAction: (() -> Unit)? = null
    @Volatile private var btHosting = false

    private var lanServer: ServerSocket? = null
    private val lanOuts = CopyOnWriteArrayList<OutputStream>()
    @Volatile private var lanHosting = false
    @Volatile private var lanScanning = false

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
        chatLogs.add("[系统] 支持局域网自动搜房 / 6位短房号 / 原生蓝牙直连。")
    }

    private fun notifyUi() = activity.runOnUiThread { onStateChanged?.invoke() }
    private fun toast(msg: String) = activity.runOnUiThread { onToast?.invoke(msg) }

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

    private fun ipToShortCode(ip: String): String {
        val p = ip.split(".")
        if (p.size != 4) return ip
        val v = ((p[0].toLong() and 0xFFL) shl 24) or
            ((p[1].toLong() and 0xFFL) shl 16) or
            ((p[2].toLong() and 0xFFL) shl 8) or
            (p[3].toLong() and 0xFFL)
        return v.toString(36).uppercase().padStart(6, '0')
    }

    private fun decodeCodeOrIp(input: String): String? {
        val s = input.trim().uppercase()
        if (s.contains(".")) return s
        return try {
            val v = s.toLong(36)
            "${(v shr 24) and 0xFF}.${(v shr 16) and 0xFF}.${(v shr 8) and 0xFF}.${v and 0xFF}"
        } catch (_: Exception) { null }
    }

    // ==================== NATIVE LAN ====================
    fun startLanHost(nickname: String) {
        thread(isDaemon = true) {
            try {
                val ip = getLocalIpv4()
                if (ip == null) {
                    toast("未检测到 Wi-Fi 或热点局域网，请先连入同一网络")
                    return@thread
                }
                val code = ipToShortCode(ip)
                lanServer?.close()
                lanServer = ServerSocket(LAN_TCP_PORT)
                lanHosting = true
                hostShortCode = code
                hostIp = ip
                mode = "lan"
                addLog("局域网", "房间已创建！6位短房号 $code ($ip)，正在广播...")
                toast("建房成功！短房号：$code")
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
                            val safe = nickname.replace("|", "")
                            val payload = "QUEMING|$safe|$code|$ip".toByteArray(StandardCharsets.UTF_8)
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
                    } catch (_: Exception) {}
                }
            } catch (e: Exception) {
                toast("建房失败: ${e.message}")
            }
        }
    }

    fun startLanDiscovery() {
        if (lanScanning) return
        lanScanning = true
        discoveredLanRooms.clear()
        notifyUi()
        toast("正在搜索同一 Wi-Fi / 热点下的房间...")
        thread(isDaemon = true) {
            try {
                DatagramSocket(LAN_UDP_PORT).use { udp ->
                    udp.soTimeout = 7000
                    val buf = ByteArray(512)
                    val end = System.currentTimeMillis() + 7000
                    while (System.currentTimeMillis() < end && lanScanning) {
                        try {
                            val pkt = DatagramPacket(buf, buf.size)
                            udp.receive(pkt)
                            val msg = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8)
                            if (msg.startsWith("QUEMING|")) {
                                val parts = msg.split("|")
                                if (parts.size >= 4 && discoveredLanRooms.none { it.ip == parts[3] }) {
                                    discoveredLanRooms.add(LanRoomInfo(parts[1], parts[2], parts[3]))
                                    notifyUi()
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }
            } catch (_: Exception) {
            } finally {
                lanScanning = false
                if (discoveredLanRooms.isEmpty()) toast("暂未搜到广播房间，可直接输入 6 位短码加入")
            }
        }
    }

    fun connectLan(codeOrIp: String, myName: String) {
        val ip = decodeCodeOrIp(codeOrIp)
        if (ip == null) {
            toast("短房号或 IP 格式无效")
            return
        }
        toast("正在直连 $ip...")
        thread(isDaemon = true) {
            try {
                // 作为客户端连入他人房间时，退出本地建房状态避免双房主冲突
                lanHosting = false
                try { lanServer?.close() } catch (_: Exception) {}
                lanServer = null
                val sock = Socket()
                sock.connect(InetSocketAddress(ip, LAN_TCP_PORT), 4000)
                attachLanSocket(sock, false, myName)
            } catch (_: Exception) {
                toast("连接失败：请确认在同一 Wi-Fi/热点且房主已建房")
            }
        }
    }

    private fun attachLanSocket(sock: Socket, relay: Boolean, myName: String) {
        try {
            val out = sock.getOutputStream()
            lanOuts.add(out)
            mode = "lan"
            val remote = sock.inetAddress?.hostAddress ?: "局域网牌友"
            if (!peers.contains("📡 $remote")) peers.add("📡 $remote")
            addLog("局域网", "已直连 $remote！")
            toast("局域网已连接：$remote")
            notifyUi()
            sendJson(JSONObject().put("type", "hello").put("from", myName))

            thread(isDaemon = true) {
                try {
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                    while (true) {
                        val line = reader.readLine() ?: break
                        handleIncoming(line, myName)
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
                    lanOuts.remove(out)
                }
            }
        } catch (e: Exception) {
            toast("通道建立失败: ${e.message}")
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
                thread(isDaemon = true) {
                    try {
                        btServer?.close()
                        btHosting = true
                        btServer = adapter.listenUsingRfcommWithServiceRecord("QueMing", APP_UUID)
                        val client = btServer!!.accept()
                        val peerName = try { client.remoteDevice?.name ?: "蓝牙牌友" } catch (_: SecurityException) { "蓝牙牌友" }
                        attachBtSocket(client, peerName, myName, asHost = true)
                    } catch (_: Exception) {}
                }
            } catch (e: Exception) {
                toast("蓝牙候客失败: ${e.message}")
            }
        }
    }

    fun connectBt(address: String, devName: String, myName: String) {
        ensureBtPerms {
            toast("正在连接蓝牙设备 $devName...")
            thread(isDaemon = true) {
                try {
                    val adapter = btAdapter ?: return@thread
                    if (adapter.isDiscovering) adapter.cancelDiscovery()
                    // 作为客户端主动连入时，关闭本机蓝牙候客监听，避免双方同时判定为房主导致同步死循环
                    btHosting = false
                    try { btServer?.close() } catch (_: Exception) {}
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
        try {
            btSocket?.close()
            btSocket = sock
            btOut = sock.outputStream
            btHosting = asHost
            mode = "bt"
            if (!peers.contains("🔵 $peerName")) peers.add("🔵 $peerName")
            addLog("蓝牙", "已与 $peerName 建立原生蓝牙直连！")
            toast("蓝牙直连成功：$peerName")
            notifyUi()
            sendJson(JSONObject().put("type", "hello").put("from", myName))

            thread(isDaemon = true) {
                try {
                    val reader = BufferedReader(InputStreamReader(sock.inputStream, StandardCharsets.UTF_8))
                    while (true) {
                        val line = reader.readLine() ?: break
                        handleIncoming(line, myName)
                    }
                } catch (_: Exception) {
                    addLog("蓝牙", "蓝牙连接已断开")
                }
            }
        } catch (e: Exception) {
            toast("蓝牙通道失败: ${e.message}")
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
        thread(isDaemon = true) {
            for (o in lanOuts) {
                try { o.write(bytes); o.flush() } catch (_: Exception) {}
            }
            btOut?.let { out ->
                try { out.write(bytes); out.flush() } catch (_: Exception) {}
            }
        }
    }

    private fun handleIncoming(raw: String, myName: String) {
        try {
            val j = JSONObject(raw)
            // 过滤本机发出后被中继回来的回声包，防止任何协议死循环
            if (j.optString("senderId") == clientId) return
            val from = j.optString("from", "牌友")
            when (j.optString("type")) {
                "hello" -> {
                    if (!peers.contains(from)) peers.add(from)
                    addLog("系统", "$from 加入了牌桌！")
                    sendJson(JSONObject().put("type", "welcome").put("from", myName))
                    notifyUi()
                    activity.runOnUiThread { onPeerJoined?.invoke(from) }
                }
                "welcome" -> {
                    if (!peers.contains(from)) peers.add(from)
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
        lanHosting = false
        lanScanning = false
        btHosting = false
        try { lanServer?.close() } catch (_: Exception) {}
        if (btReceiverRegistered) {
            try { activity.unregisterReceiver(btReceiver) } catch (_: Exception) {}
            btReceiverRegistered = false
        }
        try { btServer?.close() } catch (_: Exception) {}
        try { btSocket?.close() } catch (_: Exception) {}
    }
}
