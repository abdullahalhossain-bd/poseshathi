package com.posesathi.pipeline

/** What could be measured in one taken photo. Null means it could not be measured. */
data class PhotoFacts(
    val sharpness: Double,
    val eyesClosed: Boolean?,
    val smile: Float?,
    val faceLuma: Float?,
    val backgroundLuma: Float?,
    val background: BackgroundReport?,
)

data class Verdict(val score: Int, val good: List<String>, val bad: List<String>)

/**
 * Compares photos for posting and says why. It adds up separate measurements with weights
 * chosen by hand; it is not a model of what people find beautiful.
 */
fun judgePhotos(photos: List<PhotoFacts>): List<Verdict> {
    val sharpest = photos.maxOfOrNull { it.sharpness } ?: return emptyList()
    return photos.map { photo ->
        val good = mutableListOf<String>()
        val bad = mutableListOf<String>()
        val relative = if (sharpest > 0) (photo.sharpness / sharpest).toFloat() else 0f
        var score = 40f + 20f * relative
        if (relative < 0.6f) bad += "অন্যগুলোর চেয়ে ঝাপসা"
        when (photo.eyesClosed) {
            true -> { score -= 30; bad += "চোখ বন্ধ" }
            false -> { score += 5; good += "চোখ খোলা" }
            null -> {}
        }
        photo.smile?.let {
            score += 15 * it
            if (it > 0.4f) good += "সুন্দর হাসি"
        }
        photo.faceLuma?.let { face ->
            val behind = photo.backgroundLuma
            when {
                face < 60f -> { score -= 15; bad += "মুখে আলো কম" }
                behind != null && behind - face > 60f -> { score -= 10; bad += "পেছনের আলো বেশি" }
                else -> { score += 10; good += "মুখে আলো ভালো" }
            }
        }
        photo.background?.let {
            val faults = mutableListOf<String>()
            if (it.headMerge) faults += "মাথার পেছনে খুঁটি বা দাগ আছে"
            if (it.blendsIn) faults += "পোশাকের রং পেছনের সাথে মিশে গেছে"
            if (it.clutter > 45f) faults += "পেছনটা অগোছালো"
            score -= 10 * faults.size
            if (faults.isEmpty()) { score += 10; good += "পেছনটা পরিষ্কার" }
            bad += faults
        }
        Verdict(score.toInt().coerceIn(0, 100), good, bad)
    }
}
