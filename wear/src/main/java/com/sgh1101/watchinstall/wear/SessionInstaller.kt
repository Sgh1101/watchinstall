package com.sgh1101.watchinstall.wear

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File

/**
 * 받은 APK 를 시계의 PackageInstaller 로 설치한다.
 * 시스템이 설치 확인 창을 띄우고(사용자가 "설치" 를 눌러야 함), 결과는 [InstallResultReceiver] 로 온다.
 */
object SessionInstaller {
    const val ACTION_RESULT = "com.sgh1101.watchinstall.wear.INSTALL_RESULT"
    const val EXTRA_PHONE_NODE = "phone_node"
    const val EXTRA_TRANSFER_ID = "transfer_id"

    fun install(context: Context, apk: File, packageName: String?, phoneNode: String, transferId: String) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(apk.length())
            packageName?.let(::setAppPackageName)
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apk.length()).use { out ->
                        input.copyTo(out, 64 * 1024)
                        session.fsync(out)
                    }
                }
                val intent = Intent(context, InstallResultReceiver::class.java)
                    .setAction(ACTION_RESULT)
                    .putExtra(EXTRA_PHONE_NODE, phoneNode)
                    .putExtra(EXTRA_TRANSFER_ID, transferId)
                // 시스템이 결과 extra 를 채워 넣어야 하므로 MUTABLE 이어야 한다.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        }
    }
}
