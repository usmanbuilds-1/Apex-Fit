package com.apexfit.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.work.Configuration
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import com.apexfit.app.data.AppDatabase
import com.apexfit.app.data.DataStoreManager
import com.apexfit.app.utils.CoachingScheduler
import com.apexfit.app.utils.CoachingWorkers
import com.apexfit.app.utils.RestTimerAlarmReceiver
import com.apexfit.app.utils.SeedService
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class ApexFitApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(Log.INFO)
            .build()

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @javax.inject.Inject lateinit var resetManager: dagger.Lazy<WorkoutSessionManager>

    enum class StartupState { LOADING, READY, FAILED }
    private val _startupState = kotlinx.coroutines.flow.MutableStateFlow(StartupState.LOADING)
    val startupState: kotlinx.coroutines.flow.StateFlow<StartupState> = _startupState

    fun retryPendingReset() = initializeLocalData()

    private val initializing = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun initializeLocalData() {
        if (!initializing.compareAndSet(false, true)) return
        _startupState.value = StartupState.LOADING
        appScope.launch {
            try {
                com.apexfit.app.utils.LocalDataGate.exclusive {
                    if (!com.apexfit.app.utils.LocalResetCoordinator.recoverLocked(this@ApexFitApplication) { resetManager.get() }) {
                        _startupState.value = StartupState.FAILED
                        return@exclusive
                    }
                    val app = this@ApexFitApplication
                    val store = DataStoreManager.getInstance(app)
                    // One preference snapshot for the common already-initialized path.
                    val flags = store.startupFlags()
                    if (flags.seedVersion < SeedService.CURRENT_SEED_VERSION) SeedService.seed(app)
                    if (!flags.weightsNormalized) store.normalizeDataStoreWeights()
                    val db = AppDatabase.getDatabase(app)
                    if (!flags.setsCanonicalized) store.canonicalizeExerciseSetWeightsIfNeeded(db.fitnessDao(), false, db)
                    if (!flags.plansCanonicalized) store.canonicalizePlanExerciseWeightsIfNeeded(db.fitnessDao(), false, db)
                    com.apexfit.app.utils.ScheduleLedger.ensureBaseline(db)
                    _startupState.value = StartupState.READY
                    // Nonessential maintenance follows the data-readiness boundary.
                    try { com.apexfit.app.utils.SecureUserExport.cleanupStale(app) }
                    catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (_: Exception) { Log.w("ApexFitApplication", "Export cleanup incomplete") }
                    try { CoachingScheduler.schedule6AmDailyCoachingTask(app) }
                    catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (_: Exception) { Log.w("ApexFitApplication", "Data ready; coaching scheduling unavailable") }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Log.e("ApexFitApplication", "Local initialization failed")
                _startupState.value = StartupState.FAILED
            } finally {
                initializing.set(false)
            }
        }
    }

    override fun onCreate() {
        if (BuildConfig.DEBUG) {
            android.os.StrictMode.setThreadPolicy(
                android.os.StrictMode.ThreadPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build()
            )
            android.os.StrictMode.setVmPolicy(
                android.os.StrictMode.VmPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build()
            )
        }
        super.onCreate()
        val app = this

        createNotificationChannels()

        com.apexfit.app.utils.WorkoutActiveNotification.createChannel(this)

        if (Build.FINGERPRINT == "robolectric") {
            com.apexfit.app.utils.LocalResetCoordinator.readyForTests()
            _startupState.value = StartupState.READY
            return
        }
        initializeLocalData()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val coachingChannel = NotificationChannel(
                CoachingWorkers.CHANNEL_ID,
                "Coaching Notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val restTimerChannel = NotificationChannel(
                RestTimerAlarmReceiver.CHANNEL_ID,
                "Rest Timer",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications when rest timer completes"
                enableVibration(true)
                setSound(soundUri, audioAttributes)
            }

            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannels(listOf(coachingChannel, restTimerChannel))
        }
    }
}
