package com.sgh1101.watchinstall.wear

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import java.io.InputStream

/**
 * 폰에서 받은 APK 스트림을 PackageInstaller 세션으로 설치한다.
 * 최종 결과(성공/실패)는 [InstallStatusReceiver] 가 받아서 폰에 알려 준다.
 */
object PackageInstallHelper {

    const val ACTION_STATUS = "com.sgh1101.watchinstall.wear.INSTALL_STATUS"
    const val EXTRA_NODE_ID = "node_id"

    /** 설치를 커밋했으면 true. 예외가 나면 세션을 정리하고 던진다. */
    fun install(context: Context, input: InputStream, sizeBytes: Long, phoneNodeId: String) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(sizeBytes)
        }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            session.openWrite("base.apk", 0, sizeBytes).use { out ->
                input.copyTo(out, bufferSize = 64 * 1024)
                session.fsync(out)
            }
            val statusIntent = Intent(ACTION_STATUS)
                .setPackage(context.packageName)
                .putExtra(EXTRA_NODE_ID, phoneNodeId)
            // 세션마다 다른 PendingIntent 가 되도록 requestCode 에 세션 번호를 쓴다.
            // 시스템이 결과 extra 를 채워 넣어야 하므로 FLAG_MUTABLE 이 필요하다 (Android 12+).
            val pending = PendingIntent.getBroadcast(
                context,
                sessionId,
                statusIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        } catch (e: Exception) {
            runCatching { session.abandon() }
            throw e
        } finally {
            runCatching { session.close() }
        }
    }
}
