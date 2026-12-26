package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class ParkWatchRepository(private val dao: ParkWatchDao) {

    val localCameras: Flow<List<CameraEntity>> = dao.observeLocalCameras()
    val remoteCameras: Flow<List<CameraEntity>> = dao.observeRemoteCameras()
    val recentDetections: Flow<List<DetectionEventEntity>> = dao.observeRecentDetections()
    val recordings: Flow<List<RecordingEntity>> = dao.observeRecordings()
    val licenses: Flow<List<LicenseRecordEntity>> = dao.observeLicenses()
    val ownerSettings: Flow<OwnerSettingsEntity> = dao.observeOwnerSettings()
        .map { it ?: OwnerSettingsEntity() }

    suspend fun ensureDefaults() {
        if (dao.getOwnerSettings() == null) {
            dao.upsertOwnerSettings(OwnerSettingsEntity())
        }
    }

    suspend fun updateSettings(transform: (OwnerSettingsEntity) -> OwnerSettingsEntity) {
        val current = dao.getOwnerSettings() ?: OwnerSettingsEntity()
        dao.upsertOwnerSettings(transform(current))
    }

    suspend fun addLocalCamera(name: String, locationTag: String, streamUrl: String, ipAddress: String) {
        dao.insertCamera(
            CameraEntity(
                name = name.trim(),
                locationTag = locationTag.trim().ifBlank { "Parking Zone" },
                isLocal = true,
                streamUrl = streamUrl.trim(),
                ipAddress = ipAddress.trim(),
                isActive = true,
                status = "LAN READY"
            )
        )
    }

    suspend fun addRemoteCamera(name: String, locationTag: String, peerId: String) {
        dao.insertCamera(
            CameraEntity(
                name = name.trim(),
                locationTag = locationTag.trim().ifBlank { "Remote Site" },
                isLocal = false,
                streamUrl = peerId.trim(),
                ipAddress = peerId.trim(),
                isActive = true,
                remoteAlertsEnabled = true,
                status = "AWAITING P2P"
            )
        )
    }

    suspend fun updateCamera(camera: CameraEntity) {
        dao.updateCamera(camera)
    }

    suspend fun deleteCamera(id: Long) {
        dao.deleteCameraById(id)
    }

    suspend fun logDetection(
        cameraName: String,
        label: String,
        confidence: Float,
        spokenLanguage: String,
        summaryText: String,
        isRemoteAlert: Boolean = false
    ) {
        dao.insertDetection(
            DetectionEventEntity(
                cameraName = cameraName,
                label = label,
                confidence = confidence,
                spokenLanguage = spokenLanguage,
                summaryText = summaryText,
                isRemoteAlert = isRemoteAlert
            )
        )
    }

    suspend fun clearDetections() {
        dao.clearAllDetections()
    }

    suspend fun saveRecording(
        cameraName: String,
        filePath: String,
        fileSizeBytes: Long,
        durationSeconds: Int,
        detectionTag: String
    ) {
        dao.insertRecording(
            RecordingEntity(
                cameraName = cameraName,
                filePath = filePath,
                fileSizeBytes = fileSizeBytes,
                durationSeconds = durationSeconds,
                detectionTag = detectionTag,
                isLocalOnly = true
            )
        )
    }

    suspend fun deleteRecording(recording: RecordingEntity) {
        runCatching {
            val file = File(recording.filePath)
            if (file.exists()) file.delete()
        }
        dao.deleteRecording(recording)
    }

    /**
     * Generates a cryptographically distinct license key for verified one-time purchase records.
     * Never activates remote access without an explicit verified license record.
     */
    suspend fun issueLicense(
        licenseeName: String,
        purchaseToken: String,
        verifiedBy: String,
        status: String = "ACTIVE"
    ): LicenseRecordEntity {
        val settings = dao.getOwnerSettings() ?: OwnerSettingsEntity()
        val keySeed = "${licenseeName}|${purchaseToken}|${UUID.randomUUID()}"
        val keyHash = sha256Short(keySeed)
        val formattedKey = "PW-${keyHash.substring(0, 4)}-${keyHash.substring(4, 8)}-${keyHash.substring(8, 12)}"
        val record = LicenseRecordEntity(
            licenseeName = licenseeName.trim().ifBlank { "Site Owner" },
            licenseKey = formattedKey,
            purchaseToken = purchaseToken.trim().ifBlank { "TOK-${UUID.randomUUID().toString().take(12).uppercase()}" },
            amountInr = settings.licensePriceInr,
            status = status,
            maxDevices = settings.defaultMaxDevices,
            maxCameras = settings.defaultMaxCameras,
            verifiedBy = verifiedBy
        )
        val insertedId = dao.insertLicense(record)
        return record.copy(id = insertedId)
    }

    suspend fun submitPendingPurchaseVerification(licenseeName: String, referenceCode: String): LicenseRecordEntity {
        return issueLicense(
            licenseeName = licenseeName,
            purchaseToken = referenceCode,
            verifiedBy = "PENDING_REVIEW",
            status = "PENDING"
        )
    }

    suspend fun verifyAndActivateLicenseById(id: Long, verifiedBy: String) {
        dao.updateLicenseStatus(id, "ACTIVE", verifiedBy)
    }

    suspend fun revokeLicenseById(id: Long, licenseKey: String) {
        dao.updateLicenseStatus(id, "REVOKED", "OWNER_REVOKED")
        val settings = dao.getOwnerSettings() ?: OwnerSettingsEntity()
        if (settings.activeUserLicenseKey == licenseKey) {
            dao.upsertOwnerSettings(settings.copy(activeUserLicenseKey = null))
        }
    }

    suspend fun redeemLicenseKey(inputKeyOrToken: String): Result<LicenseRecordEntity> {
        val cleaned = inputKeyOrToken.trim().uppercase()
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter a valid license key or purchase token."))
        }
        val match = dao.getLicenseByKey(cleaned) ?: dao.getLicenseByToken(inputKeyOrToken.trim())
            ?: return Result.failure(IllegalStateException("License not found or not yet verified by the owner."))

        return when (match.status) {
            "ACTIVE" -> {
                updateSettings { it.copy(activeUserLicenseKey = match.licenseKey) }
                Result.success(match)
            }
            "PENDING" -> Result.failure(IllegalStateException("Payment verification is still pending in the Owner Admin panel."))
            "REVOKED" -> Result.failure(IllegalStateException("This license has been revoked by the owner."))
            else -> Result.failure(IllegalStateException("License status '${match.status}' cannot activate remote access."))
        }
    }

    suspend fun recordBandwidthUsage(isTurnRelay: Boolean, megabytes: Double) {
        updateSettings { current ->
            val newTurnMb = if (isTurnRelay) current.turnDataUsedMb + megabytes else current.turnDataUsedMb
            val newP2pMb = if (!isTurnRelay) current.p2pDataUsedMb + megabytes else current.p2pDataUsedMb
            val turnSpend = (newTurnMb / 1024.0) * current.turnCostPerGbInr
            current.copy(
                turnDataUsedMb = newTurnMb,
                p2pDataUsedMb = newP2pMb,
                estimatedCurrentSpendInr = turnSpend
            )
        }
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.joinToString("") { "%02X".format(it) }.take(12)
    }
}
