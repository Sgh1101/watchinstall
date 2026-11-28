package com.sgh1101.watchinstall.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.wearable.Wearable

/** PackageInstaller 세션 결과를 받아 화면과 폰에 알린다. */
class InstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SessionInstaller.ACTION_RESULT) return
        val phone = intent.getStringExtra(SessionInstaller.EXTRA_PHONE_NODE) ?: return
        val id = intent.getStringExtra(SessionInstaller.EXTRA_TRANSFER_ID).orEmpty()
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = confirmIntent(intent) ?: return
                // 화면이 보이면 ReceiveActivity 가 확인 창을 띄운다. 안 보이면 알림으로 띄운다.
                InstallBus.set(Stage.NeedsConfirm(confirm))
                if (!InstallBus.screenVisible) notifyConfirm(context, confirm)
                send(context, phone, Protocol.STATUS, "$id\n${Protocol.STAGE_CONFIRM}")
            }

            PackageInstaller.STATUS_SUCCESS -> {
                val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
                InstallBus.set(Stage.Done(pkg))
                cancelNotification(context)
                send(context, phone, Protocol.RESULT, "$id\nOK\n${pkg.orEmpty()}")
            }

            else -> {
                val code = failureCode(status, message)
                InstallBus.set(Stage.Failed("설치 실패\n$code"))
                cancelNotification(context)
                send(context, phone, Protocol.RESULT, "$id\nFAIL\n$code\n${message.orEmpty()}")
            }
        }
    }

    private fun confirmIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }

    /** 메시지 안에 INSTALL_FAILED_… 코드가 있으면 그것을, 없으면 상태값으로 코드를 정한다. */
    private fun failureCode(status: Int, message: String?): String {
        CODE.find(message.orEmpty())?.let { return it.value }
        return when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> "INSTALL_FAILED_ABORTED"
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "INSTALL_FAILED_USER_RESTRICTED"
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "INSTALL_FAILED_UPDATE_INCOMPATIBLE"
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "INSTALL_FAILED_OLDER_SDK"
            PackageInstaller.STATUS_FAILURE_INVALID -> "INSTALL_FAILED_INVALID_APK"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "INSTALL_FAILED_INSUFFICIENT_STORAGE"
            else -> "UNKNOWN"
        }
    }

    private fun send(context: Context, node: String, path: String, text: String) {
        val pending = goAsync()
        Wearable.getMessageClient(context).sendMessage(node, path, text.toByteArray(Charsets.UTF_8))
            .addOnFailureListener { Log.w(TAG, "send $path failed", it) }
            .addOnCompleteListener { pending.finish() }
    }

    private fun notifyConfirm(context: Context, confirm: Intent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "설치 확인", NotificationManager.IMPORTANCE_HIGH),
        )
        val tap = PendingIntent.getActivity(
            context,
            0,
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("폰에서 앱이 도착했어요")
            .setContentText("눌러서 설치하기")
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        nm.notify(NOTIFICATION_ID, n)
    }

    private fun cancelNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    companion object {
        private const val TAG = "InstallResultReceiver"
        private const val CHANNEL = "install_confirm"
        private const val NOTIFICATION_ID = 1
        private val CODE = Regex("INSTALL_[A-Z_]+")
    }
}
