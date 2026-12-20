package com.wocami.wocanav.data

import android.content.Context
import android.util.Log
import androidx.work.*
import com.wocami.wocanav.DisplaySettings
import com.wocami.wocanav.DisplayStore
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.util.concurrent.TimeUnit

internal data class CameraStatus(
    val counts: Map<String, Int> = emptyMap(),
    val navSources: Map<String, Int> = emptyMap(),
    val updated: Long = 0,
    val failed: Set<String> = emptySet()
)

internal suspend fun refreshCameras(
    db: NavDatabase,
    settings: DisplaySettings,
    fetch: suspend (String, Validators) -> Download? = { origin, cached ->
        when (origin) {
            "navbridge" -> NavBridge.cameras(cached)
            "overpass" -> Overpass.cameras(cached)
            else -> error("Unknown camera origin")
        }
    }
): Boolean {
    var success = true
    for (origin in listOf("navbridge", "overpass")) {
        if (origin !in settings.origins) continue
        // A new selection needs a full file even when the server's ETag is unchanged.
        val excluded = if (origin == "navbridge") settings.excludedNavSources else emptySet()
        val selection = JSONArray(excluded.sorted()).toString()
        try {
            val cached = db.validators(origin, selection)
            val response = fetch(origin, cached)
            currentCoroutineContext().ensureActive()
            if (response == null) {
                check(cached != Validators())
                db.cameraUnchanged(origin)
            } else {
                val rows = parseCameraDownload(origin, response.bytes, excluded)
                currentCoroutineContext().ensureActive()
                db.replaceCameras(origin, rows, selection, response.validators)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Log.w("CameraUpdates", "Failed to update $origin", e)
            db.cameraFailed(origin)
            success = false
        }
    }
    return success
}

class CameraWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        lock.withLock {
            val db = NavDatabase.get(applicationContext)
            if (inputData.getBoolean(INITIAL, false) && db.count() > 0) return@withLock Result.success()
            val settings = DisplayStore(applicationContext).read()
            if (refreshCameras(db, settings)) Result.success() else Result.failure()
        }
    }

    companion object {
        private val lock = Mutex()
        private const val INITIAL = "camera-initial"
        internal const val TAG = "camera-refresh"

        internal fun schedule(context: Context, db: NavDatabase) {
            val manager = WorkManager.getInstance(context)
            val wifi = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
            val weekly = PeriodicWorkRequestBuilder<CameraWorker>(7, TimeUnit.DAYS)
                .setInitialDelay(7, TimeUnit.DAYS)
                .setConstraints(wifi.setRequiresBatteryNotLow(true).build())
                .addTag(TAG).build()
            manager.enqueueUniquePeriodicWork("camera-weekly", ExistingPeriodicWorkPolicy.KEEP, weekly)

            val prefs = context.getSharedPreferences("camera-work", Context.MODE_PRIVATE)
            if (prefs.getBoolean(INITIAL, false)) return
            if (db.count() == 0) {
                val first = OneTimeWorkRequestBuilder<CameraWorker>()
                    .setConstraints(wifi.setRequiresBatteryNotLow(false).build())
                    .setInputData(workDataOf(INITIAL to true)).addTag(TAG).build()
                manager.enqueueUniqueWork(INITIAL, ExistingWorkPolicy.KEEP, first).result.get()
            }
            prefs.edit().putBoolean(INITIAL, true).apply()
        }

        internal fun updateNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<CameraWorker>().addTag(TAG).build()
            WorkManager.getInstance(context).enqueueUniqueWork("camera-now", ExistingWorkPolicy.KEEP, request)
        }
    }
}
