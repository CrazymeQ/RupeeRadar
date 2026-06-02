package com.expensetracker.sms

import android.content.Context
import org.json.JSONObject
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Stage 3: Offline TF-IDF + Logistic Regression classifier.
 *
 * Implements — in pure Kotlin — the exact pipeline trained by
 * files/train_classifier.py and exported by files/export_model.py.
 *
 * Model is loaded once from assets/model.json (≈ 350–500 KB).
 * After loading, each prediction takes < 5 ms.
 *
 * No internet. No external library. No sklearn at runtime.
 *
 * Pipeline:
 *  1. preprocess()  — lowercase + replace noise tokens (account numbers,
 *                     ref numbers, amounts, dates, phone numbers)
 *  2. tokenize()    — unigrams + bigrams, vocabulary lookup
 *  3. tfidf()       — sublinear TF × IDF, then L2 normalise
 *  4. score()       — dot(coef[class], tfidf_vec) + intercept[class]
 *  5. argmax        — highest-scoring class label
 */
class MlClassifier private constructor(
    private val vocabulary: Map<String, Int>,   // ngram → feature index
    private val idf:        DoubleArray,         // idf_[feature_index]
    private val coef:       Array<DoubleArray>,  // coef_[class_idx][feature_idx]
    private val intercept:  DoubleArray,         // intercept_[class_idx]
    private val classes:    List<String>,        // class labels
    private val sublinearTf: Boolean
) {

    // ── Public API ─────────────────────────────────────────────────────────

    data class Prediction(val category: String, val confidence: Float)

    /**
     * Classify [body] and return the best ML category + a confidence in [0,1].
     * [body] should be the raw SMS text (preprocessing is done here).
     */
    fun predict(body: String): Prediction {
        val vec   = tfidf(body)
        val scores = DoubleArray(classes.size) { cls ->
            dotProduct(coef[cls], vec) + intercept[cls]
        }
        val best = scores.indices.maxByOrNull { scores[it] } ?: 0
        val conf = softmax(scores)[best]
        return Prediction(classes[best], conf.toFloat())
    }

    // ── Steps ──────────────────────────────────────────────────────────────

    /** Port of train_classifier.py::preprocess() — must stay in sync. */
    private fun preprocess(text: String): String {
        var s = text.lowercase()
        s = ACCNUM_X.replace(s, " accnum ")
        s = ACCNUM_STAR.replace(s, " accnum ")
        s = ACCNUM_X2.replace(s, " accnum ")
        s = REFNUM.replace(s, " refnum ")
        s = AMOUNT_RS.replace(s, " amount ")
        s = AMOUNT_INR.replace(s, " amount ")
        s = DATE_ALPHA.replace(s, " date ")
        s = DATE_NUM.replace(s, " date ")
        s = PHONE.replace(s, " phone ")
        return SPACES.replace(s, " ").trim()
    }

    /** Extract unigrams and bigrams, look up indices in vocabulary. */
    private fun ngrams(text: String): List<Int> {
        val tokens = text.split(' ').filter { it.isNotEmpty() }
        val indices = mutableListOf<Int>()
        for (i in tokens.indices) {
            vocabulary[tokens[i]]?.let { indices += it }
            if (i + 1 < tokens.size) {
                vocabulary["${tokens[i]} ${tokens[i + 1]}"]?.let { indices += it }
            }
        }
        return indices
    }

    /** Compute sublinear-TF × IDF vector, then L2-normalise. */
    private fun tfidf(body: String): DoubleArray {
        val processed = preprocess(body)
        val featureIndices = ngrams(processed)
        if (featureIndices.isEmpty()) return DoubleArray(idf.size)

        // Raw term counts
        val counts = HashMap<Int, Int>(featureIndices.size * 2)
        for (idx in featureIndices) counts[idx] = (counts[idx] ?: 0) + 1

        // TF → sublinear TF → × IDF
        val vec = DoubleArray(idf.size)
        for ((idx, cnt) in counts) {
            val tf = if (sublinearTf) 1.0 + ln(cnt.toDouble()) else cnt.toDouble()
            vec[idx] = tf * idf[idx]
        }

        // L2 normalise
        val norm = sqrt(vec.sumOf { it * it })
        if (norm > 0.0) for (i in vec.indices) vec[i] /= norm

        return vec
    }

    private fun dotProduct(a: DoubleArray, b: DoubleArray): Double {
        var sum = 0.0
        for (i in a.indices) sum += a[i] * b[i]
        return sum
    }

    private fun softmax(scores: DoubleArray): DoubleArray {
        val max = scores.max()
        val exp = DoubleArray(scores.size) { Math.exp(scores[it] - max) }
        val sum = exp.sum()
        return DoubleArray(scores.size) { exp[it] / sum }
    }

    // ── Companion / factory ─────────────────────────────────────────────────

    companion object {

        @Volatile private var INSTANCE: MlClassifier? = null

        fun get(context: Context): MlClassifier =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: load(context.applicationContext).also { INSTANCE = it }
            }

        private fun load(context: Context): MlClassifier {
            val json = context.assets.open("model.json").bufferedReader().use { it.readText() }
            val root = JSONObject(json)

            // Vocabulary
            val vocabObj = root.getJSONObject("vocabulary")
            val vocab = HashMap<String, Int>(vocabObj.length() * 2)
            vocabObj.keys().forEach { k -> vocab[k] = vocabObj.getInt(k) }

            val nFeatures = vocab.size

            // IDF array
            val idfArr  = root.getJSONArray("idf_")
            val idf     = DoubleArray(nFeatures) { idfArr.getDouble(it) }

            // Classes
            val classArr = root.getJSONArray("classes_")
            val classes  = List(classArr.length()) { classArr.getString(it) }

            // Coefficients — (n_classes × n_features)
            val coefArr = root.getJSONArray("coef_")
            val coef    = Array(classes.size) { cls ->
                val row = coefArr.getJSONArray(cls)
                DoubleArray(nFeatures) { row.getDouble(it) }
            }

            // Intercepts
            val intArr    = root.getJSONArray("intercept_")
            val intercept = DoubleArray(classes.size) { intArr.getDouble(it) }

            val sublinear = root.optBoolean("sublinear_tf", true)

            return MlClassifier(vocab, idf, coef, intercept, classes, sublinear)
        }

        // ── Preprocessing regexes (compiled once) ──────────────────────────

        private val ACCNUM_X    = Regex("""x{1,}\d+""", RegexOption.IGNORE_CASE)
        private val ACCNUM_STAR = Regex("""a/c\s*\*+\d+""", RegexOption.IGNORE_CASE)
        private val ACCNUM_X2   = Regex("""a/c\s*x+\d+""", RegexOption.IGNORE_CASE)
        private val REFNUM      = Regex("""\b\d{10,}\b""")
        private val AMOUNT_RS   = Regex("""rs\.?\s*\d+(\.\d+)?""", RegexOption.IGNORE_CASE)
        private val AMOUNT_INR  = Regex("""inr\s*\d+(\.\d+)?""", RegexOption.IGNORE_CASE)
        private val DATE_ALPHA  = Regex("""\d{1,2}[-/][a-z]{3}[-/]\d{2,4}""", RegexOption.IGNORE_CASE)
        private val DATE_NUM    = Regex("""\d{1,2}[-/]\d{1,2}[-/]\d{2,4}""")
        private val PHONE       = Regex("""\b[6-9]\d{9}\b""")
        private val SPACES      = Regex("""\s+""")
    }
}
