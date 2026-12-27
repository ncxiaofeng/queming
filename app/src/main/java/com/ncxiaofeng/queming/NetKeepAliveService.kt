package com.ncxiaofeng.queming

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * 纯原生 Android Framework 前台保活服务（零 AndroidX 依赖）。
 * 用于在联机建房/直连期间降低系统杀进程概率，并向用户展示常驻通知。
 * Android 14+ 对前台服务类型与后台启动有严格限制，此处统一优雅降级，不崩溃。
 */
class NetKeepAliveService : Service() {
    companion object {
        private const val CHANNEL_ID = "queming_net_keepalive"
        private const val NOTIFICATION_ID = 2027
        private const val EXTRA_STATUS = "status_text"
        private const val DEFAULT_STATUS = "雀鸣联机保持中"

        /** 启动或更新前台保活通知；系统限制或权限未就绪时静默降级。 */
        fun start(context: Context, statusText: String = DEFAULT_STATUS) {
            try {
                val intent = Intent(context, NetKeepAliveService::class.java).putExtra(EXTRA_STATUS, statusText)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: SecurityException) {
                // 缺少 FOREGROUND_SERVICE / POST_NOTIFICATIONS 或后台启动受限
            } catch (_: IllegalStateException) {
                // 包含 Android 12+ ForegroundServiceStartNotAllowedException
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, NetKeepAliveService::class.java))
            } catch (_: SecurityException) {
            } catch (_: IllegalStateException) {
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val status = intent?.getStringExtra(EXTRA_STATUS)?.takeIf { it.isNotBlank() } ?: DEFAULT_STATUS
        try {
            val notification = buildNotification(status)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: SecurityException) {
            // Android 14+ 缺少前台服务类型权限时降级为普通后台服务后退出
            stopSelf()
            return START_NOT_STICKY
        } catch (_: IllegalStateException) {
            // startForeground 超时或系统不允许时优雅退出，避免崩溃
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = mgr.getNotificationChannel(CHANNEL_ID)
            if (existing != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "雀鸣联机保活",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "局域网 / 蓝牙联机期间保持连接"
                setShowBadge(false)
            }
            mgr.createNotificationChannel(channel)
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(status: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_menu_share)
            .setContentTitle("雀鸣 · 联机保持")
            .setContentText(status)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
    }
}
