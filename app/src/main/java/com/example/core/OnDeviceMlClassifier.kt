package com.example.core

import android.content.Context
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.util.concurrent.atomic.AtomicBoolean

data class MlClassification(
    val category: String, // VEHICLE, PERSON, ANIMAL
    val rawLabel: String,
    val confidence: Float
)

/**
 * Real trained on-device neural classifier powered by Google ML Kit Image Labeling (bundled APK model).
 * Runs 100% offline with zero internet, zero API keys, and zero cloud video upload.
 * Throttled via AtomicBoolean so it never blocks CameraX or MJPEG streaming throughput.
 */
class OnDeviceMlClassifier(context: Context) {

    @Suppress("UNUSED_PARAMETER")
    private val appContext = context.applicationContext
    private val labeler = ImageLabeling.getClient(
        ImageLabelerOptions.Builder()
            .setConfidenceThreshold(0.55f)
            .build()
    )
    private val busy = AtomicBoolean(false)
    @Volatile
    private var lastRunMs: Long = 0L

    @Volatile
    var latestResult: MlClassification? = null
        private set

    fun classifyJpegAsync(
        jpegBytes: ByteArray,
        onResult: (MlClassification?) -> Unit
    ) {
        val now = System.currentTimeMillis()
        if (now - lastRunMs < MIN_INTERVAL_MS) return
        if (!busy.compareAndSet(false, true)) return
        lastRunMs = now

        val bitmap = runCatching {
            BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
        }.getOrNull()

        if (bitmap == null) {
            busy.set(false)
            return
        }

        val inputImage = InputImage.fromBitmap(bitmap, 0)
        labeler.process(inputImage)
            .addOnSuccessListener { labels ->
                val matched = labels.firstNotNullOfOrNull { label ->
                    val category = mapToParkWatchCategory(label.text)
                    if (category != null) {
                        MlClassification(
                            category = category,
                            rawLabel = label.text,
                            confidence = label.confidence
                        )
                    } else null
                }
                latestResult = matched
                onResult(matched)
            }
            .addOnFailureListener {
                // Keep pipeline resilient on unsupported devices
            }
            .addOnCompleteListener {
                bitmap.recycle()
                busy.set(false)
            }
    }

    private fun mapToParkWatchCategory(rawLabel: String): String? {
        val l = rawLabel.lowercase()
        return when {
            l in VEHICLE_LABELS -> "VEHICLE"
            l in PERSON_LABELS -> "PERSON"
            l in ANIMAL_LABELS -> "ANIMAL"
            else -> null
        }
    }

    fun close() {
        runCatching { labeler.close() }
    }

    companion object {
        private const val MIN_INTERVAL_MS = 650L

        private val VEHICLE_LABELS = setOf(
            "car", "vehicle", "truck", "van", "bus", "motorcycle", "motorbike",
            "scooter", "bicycle", "bike", "auto", "rickshaw", "suv", "taxi",
            "ambulance", "tractor", "trailer", "wheel", "tire", "transportation",
            "motor vehicle", "land vehicle", "mode of transport"
        )
        private val PERSON_LABELS = setOf(
            "person", "human", "man", "woman", "boy", "girl", "pedestrian",
            "crowd", "people", "portrait", "face", "selfie", "child"
        )
        private val ANIMAL_LABELS = setOf(
            "dog", "cat", "animal", "pet", "cow", "cattle", "horse", "goat",
            "sheep", "bird", "monkey", "puppy", "kitten", "mammal", "wildlife",
            "vertebrate", "carnivore", "livestock"
        )
    }
}
