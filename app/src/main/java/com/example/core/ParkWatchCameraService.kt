package com.example.core

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

data class CameraServiceSnapshot(
    val running: Boolean = false,
    val serverRunning: Boolean = false,
    val serverError: String? = null,
    val cameraError: String? = null,
    val connectedViewers: Int = 0,
    val currentFps: Float = 0f,
    val detectedBoxes: List<DetectedBox> = emptyList(),
    val lastDetectionSummary: String = "Clear",
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val lensFacingBack: Boolean = true,
    val nodeName: String = "Main Gate Camera",
    val localIp: String = "127.0.0.1"
)

/**
 * Shared runtime bridge between ParkWatchCameraService (Foreground Service) and the Compose UI.
 * Allows CameraX streaming, on-device analysis, MJPEG hosting, and MP4 recording to keep running
 * even when the user switches tabs, backgrounds the app, or turns off the screen.
 */
object CameraRuntimeBus {
    private val _state = MutableStateFlow(CameraServiceSnapshot())
    val state: StateFlow<CameraServiceSnapshot> = _state.asStateFlow()

    @Volatile
    var sensitivity: Float = 0.55f

    @Volatile
    var detectVehicles: Boolean = true

    @Volatile
    var detectPersons: Boolean = true

    @Volatile
    var detectAnimals: Boolean = true

    @Volatile
    var onDetectionCallback: ((DetectedBox, String) -> Unit)? = null

    @Volatile
    var onRecordingSavedCallback: ((filePath: String, durationSeconds: Int, tag: String, error: String?) -> Unit)? = null

    @Volatile
    private var attachedPreviewProvider: Preview.SurfaceProvider? = null

    @Volatile
    private var activeService: ParkWatchCameraService? = null

    internal fun update(transform: (CameraServiceSnapshot) -> CameraServiceSnapshot) {
        _state.value = transform(_state.value)
    }

    internal fun registerService(service: ParkWatchCameraService?) {
        activeService = service
        if (service != null) {
            attachedPreviewProvider?.let { service.attachPreviewSurface(it) }
        }
    }

    fun attachPreview(provider: Preview.SurfaceProvider?) {
        attachedPreviewProvider = provider
        activeService?.attachPreviewSurface(provider)
    }

    fun startRecording(file: File, withAudio: Boolean): Boolean {
        return activeService?.startRecordingInternal(file, withAudio) ?: false
    }

    fun stopRecording() {
        activeService?.stopRecordingInternal()
    }

    fun flipLens() {
        activeService?.flipLensInternal()
    }

    fun updateNodeName(name: String) {
        update { it.copy(nodeName = name) }
        activeService?.pushServerStatus()
    }

    fun toggleServerOnly() {
        activeService?.toggleServerInternal()
    }

    fun startCameraService(context: Context, nodeName: String, lensFacingBack: Boolean) {
        val intent = Intent(context, ParkWatchCameraService::class.java).apply {
            action = ParkWatchCameraService.ACTION_START
            putExtra(ParkWatchCameraService.EXTRA_NODE_NAME, nodeName)
            putExtra(ParkWatchCameraService.EXTRA_LENS_BACK, lensFacingBack)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopCameraService(context: Context) {
        val intent = Intent(context, ParkWatchCameraService::class.java).apply {
            action = ParkWatchCameraService.ACTION_STOP
        }
        context.startService(intent)
    }
}

class ParkWatchCameraService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var analysisExecutor: ExecutorService
    private lateinit var localServer: LocalCctvServer
    private lateinit var mlClassifier: OnDeviceMlClassifier

    private var cameraProvider: ProcessCameraProvider? = null
    private var previewUseCase: Preview? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var recordingTimerJob: Job? = null
    private var reconnectJob: Job? = null
    private var activeRecordingFile: File? = null
    private var activeRecordingTag: String = "MANUAL"

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private var lensFacingBack: Boolean = true

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        analysisExecutor = Executors.newSingleThreadExecutor()
        localServer = LocalCctvServer(port = 8080, scope = serviceScope)
        mlClassifier = OnDeviceMlClassifier(applicationContext)
        ensureNotificationChannel()
        CameraRuntimeBus.registerService(this)

        serviceScope.launch {
            localServer.isRunning.collect { running ->
                CameraRuntimeBus.update { it.copy(serverRunning = running) }
                updateNotification()
            }
        }
        serviceScope.launch {
            localServer.connectedClients.collect { count ->
                CameraRuntimeBus.update { it.copy(connectedViewers = count) }
                updateNotification()
            }
        }
        serviceScope.launch {
            localServer.serverError.collect { err ->
                CameraRuntimeBus.update { it.copy(serverError = err) }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEverythingAndExit()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val nodeName = intent?.getStringExtra(EXTRA_NODE_NAME)
                    ?: CameraRuntimeBus.state.value.nodeName
                lensFacingBack = intent?.getBooleanExtra(EXTRA_LENS_BACK, lensFacingBack) ?: lensFacingBack
                val ip = NetworkHelper.findLocalIpv4()
                CameraRuntimeBus.update {
                    it.copy(running = true, nodeName = nodeName, lensFacingBack = lensFacingBack, localIp = ip, cameraError = null)
                }
                startForegroundWithType()
                acquireLocks()
                lifecycleRegistry.currentState = Lifecycle.State.STARTED
                lifecycleRegistry.currentState = Lifecycle.State.RESUMED
                localServer.start()
                pushServerStatus()
                bindCameraWithRetry()
            }
        }
        return START_STICKY
    }

    private fun startForegroundWithType() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                } else {
                    0
                }
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(PowerManager::class.java)
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ParkWatch::CameraWakeLock")?.apply {
                    setReferenceCounted(false)
                    acquire(6 * 60 * 60 * 1000L) // safety cap 6h
                }
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(WifiManager::class.java)
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "ParkWatch::HotspotWifiLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
    }

    private fun releaseLocks() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
        runCatching { wifiLock?.let { if (it.isHeld) it.release() } }
        wifiLock = null
    }

    private fun bindCameraWithRetry(attempt: Int = 0) {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider

                val preview = Preview.Builder().build()
                previewUseCase = preview

                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.SD))
                    .build()
                val video = VideoCapture.withOutput(recorder)
                videoCapture = video

                val analyzer = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                    .also { useCase ->
                        useCase.setAnalyzer(
                            analysisExecutor,
                            OnDeviceDetector(
                                sensitivityProvider = { CameraRuntimeBus.sensitivity },
                                enabledLabelsProvider = {
                                    Triple(
                                        CameraRuntimeBus.detectVehicles,
                                        CameraRuntimeBus.detectPersons,
                                        CameraRuntimeBus.detectAnimals
                                    )
                                },
                                mlClassifier = mlClassifier,
                                onFrameJpeg = { jpeg ->
                                    localServer.updateFrame(jpeg)
                                },
                                onDetection = { boxes, fps ->
                                    val primary = boxes.maxByOrNull { it.confidence }
                                    val summary = primary?.let { "${it.label} (${(it.confidence * 100).toInt()}%)" } ?: "Clear"
                                    CameraRuntimeBus.update {
                                        it.copy(
                                            detectedBoxes = boxes,
                                            currentFps = fps,
                                            lastDetectionSummary = summary
                                        )
                                    }
                                    pushServerStatus()
                                    if (primary != null) {
                                        CameraRuntimeBus.onDetectionCallback?.invoke(primary, CameraRuntimeBus.state.value.nodeName)
                                    }
                                }
                            )
                        )
                    }

                val selector = if (lensFacingBack) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }

                provider.unbindAll()
                val camera = provider.bindToLifecycle(this, selector, preview, video, analyzer)
                camera.cameraInfo.cameraState.observe(this) { camState ->
                    if (camState.type == CameraState.Type.CLOSED && camState.error != null) {
                        val errMsg = "Camera error ${camState.error?.code}: retrying…"
                        CameraRuntimeBus.update { it.copy(cameraError = errMsg) }
                        scheduleCameraReconnect(attempt + 1)
                    } else if (camState.type == CameraState.Type.OPEN) {
                        CameraRuntimeBus.update { it.copy(cameraError = null) }
                    }
                }
                // Re-attach UI PreviewView surface if visible
                CameraRuntimeBus.registerService(this)
            } catch (e: Exception) {
                val msg = e.message ?: "Unable to start CameraX"
                CameraRuntimeBus.update { it.copy(cameraError = msg) }
                if (attempt < 3) {
                    scheduleCameraReconnect(attempt + 1)
                }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun scheduleCameraReconnect(nextAttempt: Int) {
        if (nextAttempt > 4) return
        reconnectJob?.cancel()
        reconnectJob = serviceScope.launch {
            delay(1500L * nextAttempt)
            if (CameraRuntimeBus.state.value.running) {
                bindCameraWithRetry(nextAttempt)
            }
        }
    }

    internal fun attachPreviewSurface(provider: Preview.SurfaceProvider?) {
        ContextCompat.getMainExecutor(this).execute {
            runCatching { previewUseCase?.surfaceProvider = provider }
        }
    }

    internal fun flipLensInternal() {
        lensFacingBack = !lensFacingBack
        CameraRuntimeBus.update { it.copy(lensFacingBack = lensFacingBack) }
        bindCameraWithRetry()
    }

    internal fun toggleServerInternal() {
        if (localServer.isRunning.value) {
            localServer.stop()
        } else {
            localServer.start()
            pushServerStatus()
        }
    }

    internal fun startRecordingInternal(file: File, withAudio: Boolean): Boolean {
        val capture = videoCapture ?: return false
        if (activeRecording != null) return true

        activeRecordingFile = file
        activeRecordingTag = CameraRuntimeBus.state.value.detectedBoxes
            .maxByOrNull { it.confidence }?.label ?: "MANUAL"

        val outputOpts = FileOutputOptions.Builder(file).build()
        val pending = capture.output.prepareRecording(this, outputOpts).apply {
            val micGranted = ContextCompat.checkSelfPermission(
                this@ParkWatchCameraService,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (withAudio && micGranted) {
                withAudioEnabled()
            }
        }
        activeRecording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    CameraRuntimeBus.update { it.copy(isRecording = true, recordingSeconds = 0) }
                    recordingTimerJob?.cancel()
                    recordingTimerJob = serviceScope.launch {
                        while (true) {
                            delay(1000L)
                            CameraRuntimeBus.update { it.copy(recordingSeconds = it.recordingSeconds + 1) }
                            updateNotification()
                        }
                    }
                    pushServerStatus()
                    updateNotification()
                }
                is VideoRecordEvent.Finalize -> {
                    val savedDuration = CameraRuntimeBus.state.value.recordingSeconds.coerceAtLeast(1)
                    val savedPath = activeRecordingFile?.absolutePath ?: file.absolutePath
                    val savedTag = activeRecordingTag
                    recordingTimerJob?.cancel()
                    recordingTimerJob = null
                    activeRecording = null
                    CameraRuntimeBus.update { it.copy(isRecording = false, recordingSeconds = 0) }
                    pushServerStatus()
                    updateNotification()
                    val err = if (event.hasError()) event.cause?.message ?: "Error ${event.error}" else null
                    CameraRuntimeBus.onRecordingSavedCallback?.invoke(savedPath, savedDuration, savedTag, err)
                }
            }
        }
        return true
    }

    internal fun stopRecordingInternal() {
        activeRecording?.stop()
        activeRecording = null
    }

    internal fun pushServerStatus() {
        val ip = NetworkHelper.findLocalIpv4()
        val snap = CameraRuntimeBus.state.value
        CameraRuntimeBus.update { it.copy(localIp = ip) }
        localServer.updateStatus(
            cameraName = snap.nodeName,
            fps = snap.currentFps,
            isRecording = snap.isRecording,
            lastDetection = snap.lastDetectionSummary,
            localIp = ip
        )
    }

    private fun stopEverythingAndExit() {
        reconnectJob?.cancel()
        recordingTimerJob?.cancel()
        activeRecording?.stop()
        activeRecording = null
        localServer.stop()
        runCatching { cameraProvider?.unbindAll() }
        cameraProvider = null
        previewUseCase = null
        videoCapture = null
        releaseLocks()
        CameraRuntimeBus.update {
            it.copy(
                running = false,
                serverRunning = false,
                connectedViewers = 0,
                currentFps = 0f,
                detectedBoxes = emptyList(),
                isRecording = false,
                recordingSeconds = 0
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ParkWatch Local CCTV Camera",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps local Wi-Fi Hotspot CCTV streaming and recording active."
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val snap = CameraRuntimeBus.state.value
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ParkWatchCameraService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val statusText = buildString {
            append("http://${snap.localIp}:8080")
            append(" • ${snap.connectedViewers} viewer(s)")
            if (snap.isRecording) {
                append(" • REC ${MediaUtils.formatDuration(snap.recordingSeconds)}")
            }
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("ParkWatch CCTV Node Active")
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop Node", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotification() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (CameraRuntimeBus.state.value.running) {
            nm.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        CameraRuntimeBus.registerService(null)
        stopEverythingAndExit()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        mlClassifier.close()
        analysisExecutor.shutdown()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.parkwatch.ACTION_START_CAMERA"
        const val ACTION_STOP = "com.example.parkwatch.ACTION_STOP_CAMERA"
        const val EXTRA_NODE_NAME = "extra_node_name"
        const val EXTRA_LENS_BACK = "extra_lens_back"
        private const val CHANNEL_ID = "parkwatch_camera_service"
        private const val NOTIFICATION_ID = 4401
    }
}
