package com.sgh1101.watchinstall.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import com.google.android.gms.wearable.Wearable
import com.sgh1101.watchinstall.protocol.WatchStatus

/** PackageInstaller 가 설치 진행 상황을 알려 주는 곳 */
class InstallStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PackageInstallHelper.ACTION_STATUS) return
        val phoneNodeId = intent.getStringExtra(PackageInstallHelper.EXTRA_NODE_ID) ?: return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        Log.i(TAG, "install status=$status message=$message")

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // 시계 화면에 설치 확인 창을 띄운다.
                val confirm = intent.getParcelableExtraCompat()
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(confirm)
                    InstallStatus.set(InstallStatus.Phase.CONFIRM, "시계 화면에서 '설치'를 눌러 주세요.")
                    send(context, phoneNodeId, WatchStatus.Confirm)
                } else {
                    InstallStatus.set(InstallStatus.Phase.FAILED, "설치 확인 창을 열 수 없어요.")
                    send(context, phoneNodeId, WatchStatus.Failure("NO_CONFIRM_INTENT", "설치 확인 창을 열 수 없어요."))
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                InstallStatus.set(InstallStatus.Phase.SUCCESS, "설치가 끝났어요!")
                send(context, phoneNodeId, WatchStatus.Success)
            }

            else -> {
                // 메시지 앞부분의 INSTALL_FAILED_... 같은 코드를 꺼낸다. 없으면 상태 번호를 쓴다.
                val code = Regex("[A-Z][A-Z0-9_]{5,}").find(message)?.value ?: "STATUS_$status"
                InstallStatus.set(InstallStatus.Phase.FAILED, "설치에 실패했어요\n($code)")
                send(context, phoneNodeId, WatchStatus.Failure(code, message))
            }
        }
    }

    private fun send(context: Context, nodeId: String, status: WatchStatus) {
        val path = if (status is WatchStatus.Confirm) "/install/status" else "/install/result"
        Wearable.getMessageClient(context).sendMessage(nodeId, path, status.encode())
            .addOnFailureListener { Log.w(TAG, "failed to notify phone", it) }
    }

    private fun Intent.getParcelableExtraCompat(): Intent? =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(Intent.EXTRA_INTENT)
        }

    companion object {
        private const val TAG = "InstallStatusReceiver"
    }
}
