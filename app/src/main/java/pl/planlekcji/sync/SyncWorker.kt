package pl.planlekcji.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.librus.LibrusErrorKind
import java.util.concurrent.TimeUnit

/** Synchronizacja w tle. Brak sieci lub przerwa techniczna → spróbuje później. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as PlanLekcjiApp
        return when (app.librusSync.sync()) {
            LibrusErrorKind.NETWORK, LibrusErrorKind.MAINTENANCE -> Result.retry()
            else -> Result.success()
        }
    }
}

object SyncScheduler {
    private const val PERIODIC = "librus-sync-periodic"
    private const val NOW = "librus-sync-now"

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedulePeriodic(context: Context) {
        // Opóźnienie startu: zaraz po zalogowaniu plan jest już świeży, nie pobieramy go drugi raz.
        val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(network)
            .setInitialDelay(6, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Jednorazowa synchronizacja, gdy tylko będzie internet. */
    fun syncSoon(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(network).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).run {
            cancelUniqueWork(PERIODIC)
            cancelUniqueWork(NOW)
        }
    }
}
