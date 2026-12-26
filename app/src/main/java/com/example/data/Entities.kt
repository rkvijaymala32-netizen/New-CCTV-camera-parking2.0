package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cameras")
data class CameraEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val locationTag: String,
    val isLocal: Boolean, // true = Mode A Free Hotspot, false = Mode B Remote Access
    val streamUrl: String, // LAN HTTP/MJPEG URL or remote peer ID
    val ipAddress: String = "",
    val isActive: Boolean = true,
    val remoteAlertsEnabled: Boolean = true,
    val status: String = "STANDBY",
    val lastSeenMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "detection_events")
data class DetectionEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cameraName: String,
    val label: String, // VEHICLE, PERSON, ANIMAL
    val confidence: Float,
    val spokenLanguage: String, // EN, HI, BOTH, MUTED
    val summaryText: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val isRemoteAlert: Boolean = false
)

@Entity(tableName = "recordings")
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cameraName: String,
    val filePath: String,
    val fileSizeBytes: Long,
    val durationSeconds: Int,
    val detectionTag: String = "MANUAL", // VEHICLE, PERSON, ANIMAL, MANUAL
    val timestampMs: Long = System.currentTimeMillis(),
    val isLocalOnly: Boolean = true
)

@Entity(tableName = "licenses")
data class LicenseRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val licenseeName: String,
    val licenseKey: String,
    val purchaseToken: String,
    val amountInr: Int,
    val status: String, // ACTIVE, REVOKED, PENDING
    val maxDevices: Int,
    val maxCameras: Int,
    val verifiedBy: String, // PLAY_BILLING, OWNER_ADMIN, HMAC_TOKEN
    val issuedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "owner_settings")
data class OwnerSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val licensePriceInr: Int = 499,
    val currencySymbol: String = "₹",
    val defaultMaxDevices: Int = 3,
    val defaultMaxCameras: Int = 4,
    val monthlySpendLimitInr: Int = 500,
    val estimatedCurrentSpendInr: Double = 0.0,
    val turnRelayEnabled: Boolean = false,
    val turnCostPerGbInr: Double = 12.0,
    val turnDataUsedMb: Double = 0.0,
    val p2pDataUsedMb: Double = 0.0,
    val stunServerUrl: String = "stun:stun.l.google.com:19302",
    val remoteSignalingUrl: String = "",
    val activeUserLicenseKey: String? = null,
    val voiceLanguage: String = "BOTH", // EN, HI, BOTH
    val voiceAlertsEnabled: Boolean = true,
    val detectVehicles: Boolean = true,
    val detectPersons: Boolean = true,
    val detectAnimals: Boolean = true,
    val motionSensitivity: Float = 0.55f,
    // Secure Owner auth (NO default plaintext PIN)
    val adminHashBase64: String = "",
    val adminSaltBase64: String = "",
    val adminFailedAttempts: Int = 0,
    val adminLockoutUntilMs: Long = 0L,
    val playProductId: String = "parkwatch_remote_lifetime"
)
