package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ParkWatchDao {
    // Cameras
    @Query("SELECT * FROM cameras WHERE isLocal = 1 ORDER BY id DESC")
    fun observeLocalCameras(): Flow<List<CameraEntity>>

    @Query("SELECT * FROM cameras WHERE isLocal = 0 ORDER BY id DESC")
    fun observeRemoteCameras(): Flow<List<CameraEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCamera(camera: CameraEntity): Long

    @Update
    suspend fun updateCamera(camera: CameraEntity)

    @Query("DELETE FROM cameras WHERE id = :id")
    suspend fun deleteCameraById(id: Long)

    // Detections
    @Query("SELECT * FROM detection_events ORDER BY timestampMs DESC LIMIT 120")
    fun observeRecentDetections(): Flow<List<DetectionEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDetection(event: DetectionEventEntity): Long

    @Query("DELETE FROM detection_events")
    suspend fun clearAllDetections()

    // Recordings
    @Query("SELECT * FROM recordings ORDER BY timestampMs DESC")
    fun observeRecordings(): Flow<List<RecordingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecording(recording: RecordingEntity): Long

    @Delete
    suspend fun deleteRecording(recording: RecordingEntity)

    // Licenses
    @Query("SELECT * FROM licenses ORDER BY issuedAtMs DESC")
    fun observeLicenses(): Flow<List<LicenseRecordEntity>>

    @Query("SELECT * FROM licenses WHERE licenseKey = :key LIMIT 1")
    suspend fun getLicenseByKey(key: String): LicenseRecordEntity?

    @Query("SELECT * FROM licenses WHERE purchaseToken = :token LIMIT 1")
    suspend fun getLicenseByToken(token: String): LicenseRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLicense(license: LicenseRecordEntity): Long

    @Query("UPDATE licenses SET status = :status, verifiedBy = :verifiedBy WHERE id = :id")
    suspend fun updateLicenseStatus(id: Long, status: String, verifiedBy: String)

    // Owner Settings (singleton id=1)
    @Query("SELECT * FROM owner_settings WHERE id = 1")
    fun observeOwnerSettings(): Flow<OwnerSettingsEntity?>

    @Query("SELECT * FROM owner_settings WHERE id = 1")
    suspend fun getOwnerSettings(): OwnerSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOwnerSettings(settings: OwnerSettingsEntity)
}
