package pl.planlekcji.sync

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.OutOfQuotaPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.librus.LibrusErrorKind
import java.util.concurrent.TimeUnit

/**
 * Synchronizacja w tle. Okresowa sprawdza tylko, czy już pora ([pl.planlekcji.domain.SyncPolicy]) —
 * zwykle kończy się bez łączenia z siecią. Brak sieci lub przerwa techniczna → spróbuje później.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as PlanLekcjiApp
        // Szybkie sprawdzenie nie ponawia się po błędzie: za kilka minut przyjdzie kolejne.
        if (inputData.getBoolean(KEY_QUICK, false)) {
            app.librusSync.quickSync()
            return Result.success()
        }
        val result = if (inputData.getBoolean(KEY_NOW, false)) app.librusSync.sync() else app.librusSync.syncIfDue()
        return when (result) {
            LibrusErrorKind.NETWORK, LibrusErrorKind.MAINTENANCE -> Result.retry()
            else -> Result.success()
        }
    }

    companion object {
        const val KEY_NOW = "now"
        const val KEY_QUICK = "quick"
    }
}

object SyncScheduler {
    private const val PERIODIC = "librus-sync-periodic"
    private const val NOW = "librus-sync-now"
    private const val QUICK = "librus-sync-quick"

    /**
     * Szybkie sprawdzenie zmian po alarmie, gdy tylko jest sieć. Na Androidzie 12+ jako zadanie
     * przyspieszone (rusza od razu także przy oszczędzaniu baterii, w ramach limitu systemu).
     */
    fun quickSoon(context: Context) {
        val builder = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(network)
            .setInputData(workDataOf(SyncWorker.KEY_QUICK to true))
        // Na starszych Androidach zadanie przyspieszone wymaga usługi pierwszoplanowej, więc tam zwykłe.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        WorkManager.getInstance(context).enqueueUniqueWork(QUICK, ExistingWorkPolicy.KEEP, builder.build())
    }

    /** Zmiana w harmonogramie zadania okresowego → podbić, żeby zaktualizować je u obecnych użytkowników. */
    private const val PERIODIC_VERSION = 2

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** W tle: z siecią i nie przy słabej baterii (wtedy poczeka — po wejściu do aplikacji i tak się odświeży). */
    private val background = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    fun schedulePeriodic(context: Context) = enqueuePeriodic(context, ExistingPeriodicWorkPolicy.KEEP)

    /**
     * Przy starcie aplikacji: zadanie ze starszej wersji (co 6 h) zamieniamy na nowe (budzenie co godzinę)
     * — tylko raz, żeby kolejne uruchomienia nie przesuwały terminu.
     */
    fun migratePeriodic(context: Context) {
        val prefs = context.getSharedPreferences("librus_sync_schedule", Context.MODE_PRIVATE)
        if (prefs.getInt("version", 1) >= PERIODIC_VERSION) return
        enqueuePeriodic(context, ExistingPeriodicWorkPolicy.UPDATE)
        prefs.edit().putInt("version", PERIODIC_VERSION).apply()
    }

    private fun enqueuePeriodic(context: Context, policy: ExistingPeriodicWorkPolicy) {
        // Budzi się co godzinę, ale z Librusem łączy się tylko, gdy plan lub frekwencja są nieświeże.
        val request = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS)
            .setConstraints(background)
            .setInitialDelay(1, TimeUnit.HOURS) // zaraz po zalogowaniu wszystko jest świeże
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, policy, request)
    }

    /** Jednorazowa synchronizacja, gdy tylko będzie internet (np. po wejściu do aplikacji). */
    fun syncSoon(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(network)
            .setInputData(workDataOf(SyncWorker.KEY_NOW to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).run {
            cancelUniqueWork(PERIODIC)
            cancelUniqueWork(NOW)
            cancelUniqueWork(QUICK)
        }
    }
}
