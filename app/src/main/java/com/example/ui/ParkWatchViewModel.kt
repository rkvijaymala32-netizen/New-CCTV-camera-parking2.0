package com.example.ui

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.CameraRuntimeBus
import com.example.core.DetectedBox
import com.example.core.LanCameraProbe
import com.example.core.MediaUtils
import com.example.core.NetworkHelper
import com.example.core.NetworkStatus
import com.example.core.OperatingModePolicy
import com.example.core.OperatingPolicySnapshot
import android.app.Activity
import com.example.core.OwnerAuthManager
import com.example.core.PlayBillingManager
import com.example.core.PlayBillingStatus
import com.example.core.RemoteServerProbe
import com.example.core.RemoteSignalingClient
import com.example.core.SignalingConnectionState
import com.example.core.VoiceAlertManager
import com.example.data.CameraEntity
import com.example.data.DetectionEventEntity
import com.example.data.LicenseRecordEntity
import com.example.data.OwnerSettingsEntity
import com.example.data.ParkWatchDatabase
import com.example.data.ParkWatchRepository
import com.example.data.RecordingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class LiveTelemetryState(
    val cameraNodeActive: Boolean = false,
    val localServerRunning: Boolean = false,
    val connectedViewers: Int = 0,
    val serverError: String? = null,
    val cameraError: String? = null,
    val currentFps: Float = 0f,
    val detectedBoxes: List<DetectedBox> = emptyList(),
    val lastDetectionSummary: String = "Clear",
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val lensFacingBack: Boolean = true,
    val localNodeName: String = "Main Gate Camera",
    val networkStatus: NetworkStatus = NetworkStatus("127.0.0.1", "OFFLINE READY", false, false),
    val ttsReady: Boolean = false,
    val hindiTtsAvailable: Boolean = false
)

class ParkWatchViewModel(application: Application) : AndroidViewModel(application) {

    private val database = ParkWatchDatabase.getInstance(application)
    private val repository = ParkWatchRepository(database.dao())
    val voiceAlertManager = VoiceAlertManager(application)

    val localCameras: StateFlow<List<CameraEntity>> = repository.localCameras
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val remoteCameras: StateFlow<List<CameraEntity>> = repository.remoteCameras
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentDetections: StateFlow<List<DetectionEventEntity>> = repository.recentDetections
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recordings: StateFlow<List<RecordingEntity>> = repository.recordings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val licenses: StateFlow<List<LicenseRecordEntity>> = repository.licenses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ownerSettings: StateFlow<OwnerSettingsEntity> = repository.ownerSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), OwnerSettingsEntity())

    val activeUserLicense: StateFlow<LicenseRecordEntity?> = combine(licenses, ownerSettings) { list, settings ->
        val key = settings.activeUserLicenseKey ?: return@combine null
        list.firstOrNull { it.licenseKey == key && it.status == "ACTIVE" }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _live = MutableStateFlow(LiveTelemetryState())
    val live: StateFlow<LiveTelemetryState> = _live.asStateFlow()

    private val _remoteServerReachable = MutableStateFlow<Boolean?>(null)
    private val _remoteCheckMessage = MutableStateFlow("")
    val remoteCheckMessage: StateFlow<String> = _remoteCheckMessage.asStateFlow()

    private val playBillingManager = PlayBillingManager(
        context = application,
        onVerifiedPurchase = { orderId, purchaseToken, _ ->
            viewModelScope.launch {
                val rec = repository.issueLicense(
                    licenseeName = "Google Play Buyer",
                    purchaseToken = if (orderId.isNotBlank()) orderId else purchaseToken.take(20),
                    verifiedBy = "PLAY_BILLING",
                    status = "ACTIVE"
                )
                repository.updateSettings { it.copy(activeUserLicenseKey = rec.licenseKey) }
                notify("Verified Google Play purchase — Remote Access active (${rec.licenseKey}).")
            }
        },
        onMessage = { msg -> notify(msg) }
    )
    val billingStatus: StateFlow<PlayBillingStatus> = playBillingManager.status

    private val remoteSignalingClient = RemoteSignalingClient(
        onSignalMessage = { json ->
            val type = json.optString("type")
            if (type == "ai_alert") {
                val cam = json.optString("camera", "Remote Camera")
                val label = json.optString("label", "MOTION")
                val conf = json.optDouble("confidence", 0.8).toFloat()
                viewModelScope.launch {
                    repository.logDetection(
                        cameraName = cam,
                        label = label,
                        confidence = conf,
                        spokenLanguage = "REMOTE",
                        summaryText = "Remote alert: $label at $cam",
                        isRemoteAlert = true
                    )
                }
            }
        },
        onBytesTransferred = { mb ->
            viewModelScope.launch {
                repository.recordBandwidthUsage(
                    isTurnRelay = ownerSettings.value.turnRelayEnabled,
                    megabytes = mb
                )
            }
        },
        onStateChanged = { state, msg ->
            when (state) {
                SignalingConnectionState.CONNECTED -> {
                    _remoteServerReachable.value = true
                    _remoteCheckMessage.value = msg
                }
                SignalingConnectionState.FAILED -> {
                    _remoteServerReachable.value = false
                    _remoteCheckMessage.value = msg
                }
                else -> _remoteCheckMessage.value = msg
            }
        }
    )
    val signalingState: StateFlow<SignalingConnectionState> = remoteSignalingClient.state

    val operatingPolicy: StateFlow<OperatingPolicySnapshot> = combine(
        _live,
        ownerSettings,
        activeUserLicense,
        _remoteServerReachable
    ) { liveState, settings, license, serverReachable ->
        OperatingModePolicy.evaluate(
            hasInternet = liveState.networkStatus.hasInternet,
            remoteServerUrl = settings.remoteSignalingUrl,
            hasActiveLicense = license != null,
            remoteServerReachable = serverReachable
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        OperatingModePolicy.evaluate(false, "", false, null)
    )

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    // Secure default: Admin console starts locked on every launch until authenticated
    private val _adminUnlocked = MutableStateFlow(false)
    val adminUnlocked: StateFlow<Boolean> = _adminUnlocked.asStateFlow()

    private var lastDbLogMs: Long = 0L
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        viewModelScope.launch {
            repository.ensureDefaults()
            refreshNetworkStatus()
        }

        // Sync Room detection preferences into the running Camera Foreground Service
        var lastSignalingUrl = ""
        viewModelScope.launch {
            ownerSettings.collect { s ->
                CameraRuntimeBus.sensitivity = s.motionSensitivity
                CameraRuntimeBus.detectVehicles = s.detectVehicles
                CameraRuntimeBus.detectPersons = s.detectPersons
                CameraRuntimeBus.detectAnimals = s.detectAnimals
                if (s.remoteSignalingUrl != lastSignalingUrl) {
                    lastSignalingUrl = s.remoteSignalingUrl
                    _remoteServerReachable.value = null
                    _remoteCheckMessage.value = ""
                }
            }
        }

        // Bridge real-time telemetry from ParkWatchCameraService into UI state
        viewModelScope.launch {
            CameraRuntimeBus.state.collect { snap ->
                _live.value = _live.value.copy(
                    cameraNodeActive = snap.running,
                    localServerRunning = snap.serverRunning,
                    connectedViewers = snap.connectedViewers,
                    serverError = snap.serverError,
                    cameraError = snap.cameraError,
                    currentFps = snap.currentFps,
                    detectedBoxes = snap.detectedBoxes,
                    lastDetectionSummary = snap.lastDetectionSummary,
                    isRecording = snap.isRecording,
                    recordingSeconds = snap.recordingSeconds,
                    lensFacingBack = snap.lensFacingBack,
                    localNodeName = snap.nodeName
                )
            }
        }

        // Handle detection events emitted by the Foreground Service analyzer
        CameraRuntimeBus.onDetectionCallback = { box, nodeName ->
            val now = System.currentTimeMillis()
            if (now - lastDbLogMs >= 7000L) {
                lastDbLogMs = now
                val settings = ownerSettings.value
                val spokenLang = if (settings.voiceAlertsEnabled) settings.voiceLanguage else "MUTED"
                if (settings.voiceAlertsEnabled) {
                    voiceAlertManager.speakDetection(
                        label = box.label,
                        location = nodeName,
                        languageMode = settings.voiceLanguage
                    )
                }
                viewModelScope.launch {
                    repository.logDetection(
                        cameraName = nodeName,
                        label = box.label,
                        confidence = box.confidence,
                        spokenLanguage = spokenLang,
                        summaryText = "${box.label} detected at $nodeName",
                        isRemoteAlert = false
                    )
                }
                if (activeUserLicense.value != null &&
                    remoteSignalingClient.state.value == SignalingConnectionState.CONNECTED
                ) {
                    remoteSignalingClient.sendRemoteAlert(nodeName, box.label, box.confidence)
                }
            }
        }

        // Persist finalized MP4 recordings emitted by the Foreground Service
        CameraRuntimeBus.onRecordingSavedCallback = { filePath, durationSec, tag, error ->
            if (error != null) {
                notify("Recording error: $error")
            } else {
                val file = File(filePath)
                val size = if (file.exists()) file.length() else 0L
                val nodeName = _live.value.localNodeName
                viewModelScope.launch {
                    repository.saveRecording(
                        cameraName = nodeName,
                        filePath = filePath,
                        fileSizeBytes = size,
                        durationSeconds = durationSec,
                        detectionTag = tag
                    )
                    notify("Saved local clip (${MediaUtils.formatFileSize(size)}) — zero cloud upload.")
                }
            }
        }

        viewModelScope.launch {
            voiceAlertManager.isReady.collect { ready ->
                _live.value = _live.value.copy(ttsReady = ready)
            }
        }
        viewModelScope.launch {
            voiceAlertManager.hindiAvailable.collect { avail ->
                _live.value = _live.value.copy(hindiTtsAvailable = avail)
            }
        }

        registerNetworkWatcher()
    }

    private fun registerNetworkWatcher() {
        runCatching {
            val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java) ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = refreshNetworkStatus()
                override fun onLost(network: Network) = refreshNetworkStatus()
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refreshNetworkStatus()
            }
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        }
    }

    fun refreshNetworkStatus() {
        val status = NetworkHelper.inspect(getApplication())
        _live.value = _live.value.copy(networkStatus = status)
    }

    fun startCameraNode() {
        refreshNetworkStatus()
        CameraRuntimeBus.startCameraService(
            context = getApplication(),
            nodeName = _live.value.localNodeName,
            lensFacingBack = _live.value.lensFacingBack
        )
        notify("Foreground CCTV node started — streaming & recording survive screen lock.")
    }

    fun stopCameraNode() {
        CameraRuntimeBus.stopCameraService(getApplication())
        notify("Local CCTV node stopped.")
    }

    fun toggleLocalServer() {
        refreshNetworkStatus()
        if (!_live.value.cameraNodeActive) {
            startCameraNode()
            return
        }
        CameraRuntimeBus.toggleServerOnly()
    }

    fun toggleLensFacing() {
        CameraRuntimeBus.flipLens()
    }

    fun updateLocalNodeName(name: String) {
        val clean = name.trim().ifBlank { "Main Gate Camera" }
        CameraRuntimeBus.updateNodeName(clean)
    }

    fun toggleRecording(withAudio: Boolean) {
        if (_live.value.isRecording) {
            CameraRuntimeBus.stopRecording()
        } else {
            if (!_live.value.cameraNodeActive) {
                notify("Start the live Camera Node first to record.")
                return
            }
            val file = MediaUtils.createRecordingFile(getApplication(), "CCTV")
            val started = CameraRuntimeBus.startRecording(file, withAudio)
            if (!started) {
                notify("Camera is still initializing — please tap Record again in a moment.")
            }
        }
    }

    fun testVoiceAlert(label: String = "VEHICLE") {
        val settings = ownerSettings.value
        if (!voiceAlertManager.isReady.value) {
            notify("Text-to-Speech engine is initializing. Please try again.")
            return
        }
        voiceAlertManager.speakDetection(
            label = label,
            location = _live.value.localNodeName,
            languageMode = settings.voiceLanguage,
            force = true
        )
        viewModelScope.launch {
            repository.logDetection(
                cameraName = _live.value.localNodeName,
                label = label,
                confidence = 1.0f,
                spokenLanguage = settings.voiceLanguage,
                summaryText = "Voice alert test (${settings.voiceLanguage}): $label",
                isRemoteAlert = false
            )
        }
        notify("Playing ${settings.voiceLanguage} alert for $label.")
    }

    fun updateDetectionSettings(transform: (OwnerSettingsEntity) -> OwnerSettingsEntity) {
        viewModelScope.launch {
            repository.updateSettings(transform)
        }
    }

    fun addLocalCamera(name: String, location: String, ipOrUrl: String) {
        if (name.isBlank() || ipOrUrl.isBlank()) {
            notify("Enter both camera name and local IP/URL.")
            return
        }
        val clean = ipOrUrl.trim().trimEnd('/')
        val formattedUrl = when {
            clean.startsWith("http://") || clean.startsWith("https://") -> clean
            clean.contains(":") -> "http://$clean"
            else -> "http://$clean:8080"
        }
        viewModelScope.launch {
            repository.addLocalCamera(name, location, formattedUrl, clean)
            notify("Added local camera '$name'. Tap Watch Live to stream.")
        }
    }

    fun probeLocalCamera(camera: CameraEntity) {
        viewModelScope.launch {
            val result = LanCameraProbe.probe(camera.streamUrl)
            repository.updateCamera(
                camera.copy(
                    status = result.statusText,
                    lastSeenMs = if (result.reachable) System.currentTimeMillis() else camera.lastSeenMs
                )
            )
            val msg = if (result.reachable) {
                "${camera.name} is ONLINE (${result.fps ?: "—"} FPS)"
            } else {
                "${camera.name}: ${result.statusText} on local hotspot"
            }
            notify(msg)
        }
    }

    fun deleteCamera(id: Long) {
        viewModelScope.launch {
            repository.deleteCamera(id)
            notify("Camera removed.")
        }
    }

    fun toggleRemoteCameraAlerts(camera: CameraEntity) {
        viewModelScope.launch {
            repository.updateCamera(camera.copy(remoteAlertsEnabled = !camera.remoteAlertsEnabled))
        }
    }

    fun addRemoteCamera(name: String, location: String, peerId: String) {
        val active = activeUserLicense.value
        if (active == null) {
            notify("Activate a verified Remote Access License before adding remote cameras.")
            return
        }
        if (remoteCameras.value.size >= active.maxCameras) {
            notify("License limit reached (${active.maxCameras} remote cameras max).")
            return
        }
        if (name.isBlank() || peerId.isBlank()) {
            notify("Enter camera name and peer device ID.")
            return
        }
        viewModelScope.launch {
            repository.addRemoteCamera(name, location, peerId)
            notify("Remote camera '$name' queued for P2P WebRTC pairing.")
        }
    }

    fun deleteRecording(recording: RecordingEntity) {
        viewModelScope.launch {
            repository.deleteRecording(recording)
            notify("Local clip deleted.")
        }
    }

    fun clearDetections() {
        viewModelScope.launch {
            repository.clearDetections()
            notify("Detection history cleared.")
        }
    }

    // License & Billing Verification Actions
    fun submitPurchaseVerification(buyerName: String, paymentReference: String) {
        if (buyerName.isBlank() || paymentReference.isBlank()) {
            notify("Enter buyer name and payment/Play order reference.")
            return
        }
        viewModelScope.launch {
            val rec = repository.submitPendingPurchaseVerification(buyerName, paymentReference)
            notify("Submitted ${rec.purchaseToken} for owner verification.")
        }
    }

    fun redeemLicense(keyOrToken: String) {
        viewModelScope.launch {
            val result = repository.redeemLicenseKey(keyOrToken)
            result.onSuccess {
                notify("Remote Access License ${it.licenseKey} activated.")
            }.onFailure {
                notify(it.message ?: "Could not verify license.")
            }
        }
    }

    fun issueVerifiedLicenseByOwner(buyerName: String, paymentReference: String, autoActivateHere: Boolean) {
        viewModelScope.launch {
            val rec = repository.issueLicense(
                licenseeName = buyerName.ifBlank { "Verified Owner" },
                purchaseToken = paymentReference.ifBlank { "PLAY-VERIFIED-${System.currentTimeMillis() % 100000}" },
                verifiedBy = "OWNER_ADMIN",
                status = "ACTIVE"
            )
            if (autoActivateHere) {
                repository.updateSettings { it.copy(activeUserLicenseKey = rec.licenseKey) }
            }
            notify("Issued verified license ${rec.licenseKey}.")
        }
    }

    fun approvePendingLicense(record: LicenseRecordEntity) {
        viewModelScope.launch {
            repository.verifyAndActivateLicenseById(record.id, "OWNER_VERIFIED")
            notify("Verified ${record.licenseKey}. Remote access can now be activated.")
        }
    }

    fun revokeLicense(record: LicenseRecordEntity) {
        viewModelScope.launch {
            repository.revokeLicenseById(record.id, record.licenseKey)
            notify("Revoked ${record.licenseKey}. Remote access deactivated.")
        }
    }

    fun deactivateCurrentRemoteLicense() {
        viewModelScope.launch {
            repository.updateSettings { it.copy(activeUserLicenseKey = null) }
            notify("Remote license detached from this device. Free Hotspot Mode remains active.")
        }
    }

    fun resetInfraCounters() {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(turnDataUsedMb = 0.0, p2pDataUsedMb = 0.0, estimatedCurrentSpendInr = 0.0)
            }
            notify("Monthly infrastructure usage counters reset.")
        }
    }

    /**
     * Checks remote signaling endpoint health in complete isolation from LocalCctvServer.
     * Even if the remote server is down/unreachable, ParkWatchCameraService keeps running.
     */
    fun checkRemoteServerHealth() {
        val url = ownerSettings.value.remoteSignalingUrl
        viewModelScope.launch {
            _remoteCheckMessage.value = "Checking remote endpoint…"
            val result = RemoteServerProbe.checkHealth(url)
            _remoteServerReachable.value = result.reachable
            _remoteCheckMessage.value = result.statusMessage
            notify(result.statusMessage)
        }
    }

    fun launchPlayBilling(activity: Activity) {
        playBillingManager.launchOneTimePurchase(activity, ownerSettings.value.playProductId)
    }

    fun restorePlayPurchases() {
        playBillingManager.restorePurchases()
    }

    fun connectRemoteSignaling() {
        val url = ownerSettings.value.remoteSignalingUrl
        if (activeUserLicense.value == null) {
            notify("Activate a verified Remote Access License first.")
            return
        }
        remoteSignalingClient.connect(url, _live.value.localNodeName)
    }

    fun disconnectRemoteSignaling() {
        remoteSignalingClient.disconnect()
    }

    // Secure Salted PBKDF2 Owner Authentication (No default PIN)
    fun setupOwnerPasscode(passcode: String, confirmation: String) {
        val error = OwnerAuthManager.validateNewPasscode(passcode, confirmation)
        if (error != null) {
            notify(error)
            return
        }
        viewModelScope.launch {
            val hashed = withContext(Dispatchers.Default) {
                OwnerAuthManager.hashPasscode(passcode)
            }
            repository.updateSettings {
                it.copy(
                    adminHashBase64 = hashed.hashBase64,
                    adminSaltBase64 = hashed.saltBase64,
                    adminFailedAttempts = 0,
                    adminLockoutUntilMs = 0L
                )
            }
            _adminUnlocked.value = true
            notify("Owner passphrase configured securely (salted PBKDF2-HMAC-SHA256).")
        }
    }

    fun unlockAdmin(attempt: String) {
        val settings = ownerSettings.value
        val now = System.currentTimeMillis()
        if (now < settings.adminLockoutUntilMs) {
            val secs = ((settings.adminLockoutUntilMs - now) / 1000L).coerceAtLeast(1L)
            notify("Too many failed attempts. Wait ${secs}s before retrying.")
            return
        }
        if (settings.adminHashBase64.isBlank() || settings.adminSaltBase64.isBlank()) {
            notify("Set up an Owner passphrase first.")
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                OwnerAuthManager.verifyPasscode(attempt, settings.adminHashBase64, settings.adminSaltBase64)
            }
            if (ok) {
                repository.updateSettings {
                    it.copy(adminFailedAttempts = 0, adminLockoutUntilMs = 0L)
                }
                _adminUnlocked.value = true
                notify("Owner Admin Console unlocked.")
            } else {
                val fails = settings.adminFailedAttempts + 1
                val lockoutDuration = OwnerAuthManager.computeLockoutMs(fails)
                val lockoutUntil = if (lockoutDuration > 0L) now + lockoutDuration else 0L
                repository.updateSettings {
                    it.copy(adminFailedAttempts = fails, adminLockoutUntilMs = lockoutUntil)
                }
                if (lockoutDuration > 0L) {
                    notify("Incorrect passphrase. Console locked for ${lockoutDuration / 1000L}s.")
                } else {
                    val left = (OwnerAuthManager.MAX_FAILED_ATTEMPTS - fails).coerceAtLeast(0)
                    notify("Incorrect passphrase ($left attempt(s) left before cooldown).")
                }
            }
        }
    }

    fun changeOwnerPasscode(currentAttempt: String, newPasscode: String, confirmation: String) {
        val settings = ownerSettings.value
        val validationError = OwnerAuthManager.validateNewPasscode(newPasscode, confirmation)
        if (validationError != null) {
            notify(validationError)
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                OwnerAuthManager.verifyPasscode(currentAttempt, settings.adminHashBase64, settings.adminSaltBase64)
            }
            if (!ok) {
                notify("Current passphrase is incorrect.")
                return@launch
            }
            val hashed = withContext(Dispatchers.Default) {
                OwnerAuthManager.hashPasscode(newPasscode)
            }
            repository.updateSettings {
                it.copy(
                    adminHashBase64 = hashed.hashBase64,
                    adminSaltBase64 = hashed.saltBase64,
                    adminFailedAttempts = 0,
                    adminLockoutUntilMs = 0L
                )
            }
            notify("Owner passphrase updated.")
        }
    }

    fun lockAdmin() {
        _adminUnlocked.value = false
        notify("Owner Admin Console locked.")
    }

    fun notify(message: String) {
        _messages.tryEmit(message)
    }

    override fun onCleared() {
        super.onCleared()
        CameraRuntimeBus.onDetectionCallback = null
        CameraRuntimeBus.onRecordingSavedCallback = null
        networkCallback?.let { cb ->
            runCatching {
                getApplication<Application>().getSystemService(ConnectivityManager::class.java)
                    ?.unregisterNetworkCallback(cb)
            }
        }
        remoteSignalingClient.disconnect()
        playBillingManager.release()
        voiceAlertManager.release()
        // Note: ParkWatchCameraService intentionally keeps running in foreground if user started it!
    }
}
