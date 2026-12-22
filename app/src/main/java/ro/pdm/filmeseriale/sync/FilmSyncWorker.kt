package ro.pdm.filmeseriale.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.IOException
import kotlinx.coroutines.flow.map
import retrofit2.HttpException
import ro.pdm.filmeseriale.AppContainer
import ro.pdm.filmeseriale.request
import ro.pdm.filmeseriale.requestMessage

class FilmSyncWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val session = AppContainer.authRepository.currentSession()
        if (!session.isAuthenticated || session.username != inputData.getString(USERNAME)) {
            return Result.failure(workDataOf(ERROR to "Conectează-te din nou pentru sincronizare."))
        }
        val result = request {
            setProgress(workDataOf(PHASE to "Se descarcă lista…"))
            AppContainer.filmRepository.refresh(session) {
                setProgress(workDataOf(PHASE to "Se salvează lista în Room…"))
            }
        }
        val error = result.exceptionOrNull()
        if (error != null) {
            val retryable = error is IOException || (error is HttpException && error.code() >= 500)
            return if (retryable && runAttemptCount < 3) Result.retry()
            else Result.failure(workDataOf(ERROR to error.requestMessage()))
        }

        val count = result.getOrThrow()
        if (AppContainer.authRepository.currentSession() == session) {
            SyncNotifications.showSuccess(applicationContext, count)
        }
        return Result.success(workDataOf(COUNT to count))
    }

    companion object {
        const val USERNAME = "username"
        const val ERROR = "error"
        const val PHASE = "phase"
        const val COUNT = "count"
    }
}

class FilmSyncScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context)

    fun observe(username: String) = workManager.getWorkInfosForUniqueWorkFlow(workName(username))
        .map { jobs ->
            jobs.firstOrNull { !it.state.isFinished } ?: jobs.maxByOrNull { work ->
                work.tags.firstOrNull { it.startsWith(QUEUED_AT) }
                    ?.removePrefix(QUEUED_AT)?.toLongOrNull() ?: 0L
            }
        }

    fun enqueue(username: String) {
        val request = OneTimeWorkRequestBuilder<FilmSyncWorker>()
            .addTag(QUEUED_AT + System.currentTimeMillis())
            .setInputData(workDataOf(FilmSyncWorker.USERNAME to username))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        workManager.enqueueUniqueWork(workName(username), ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(username: String) {
        workManager.cancelUniqueWork(workName(username))
    }

    private fun workName(username: String) = "film-sync:$username"

    private companion object {
        const val QUEUED_AT = "queued-at:"
    }
}
