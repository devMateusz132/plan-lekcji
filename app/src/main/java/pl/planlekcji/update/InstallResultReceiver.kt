package pl.planlekcji.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import pl.planlekcji.PlanLekcjiApp

/** Odpowiedź systemowego instalatora: prośba o potwierdzenie, sukces albo błąd. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PlanLekcjiApp
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // System pokazuje okno „Zaktualizować aplikację?” — użytkownik musi je zatwierdzić.
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirm?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> app.updater.onInstallFinished(success = true)
            else -> app.updater.onInstallFinished(success = false)
        }
    }

    companion object {
        const val ACTION = "pl.planlekcji.action.INSTALL_RESULT"
    }
}
