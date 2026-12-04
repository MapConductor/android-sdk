package com.mapconductor.example.pages.cloud

import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.mapconductor.example.BuildConfig
import com.mapconductor.geojson.GeoJSONFeature
import com.mapconductor.geojson.GeoJSONParser
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * The little of the MapConductor cloud query protocol the GBIF page needs.
 *
 * The proxy (MapConductor/cloud-sdk, examples/cloudrun-for-bigquery) holds the
 * BigQuery credentials and the policy; the page only says which cells, which
 * taxon and which period. Requests are filters in MapLibre's expression form,
 * so nothing here is BigQuery-specific. The same as iOS's CloudQuery.swift.
 */
object CloudQuery {
    /** [west, south, east, north] */
    typealias BBox = List<Double>

    class Result(
        /** The cells as the proxy sent them, parsed for a GeoJSON layer. */
        val features: List<GeoJSONFeature>,
        /**
         * Every feature's properties, geometry or not. Rows grouped by an
         * attribute rather than a cell have no geometry, which a GeoJSON
         * parser drops.
         */
        val rows: List<Map<String, Any?>>,
        val bytesBilled: Double,
        /** Metrics the proxy could only estimate (distinct counts from sketches). */
        val approximate: List<String>,
    )

    class Failure(
        val code: String,
        override val message: String,
    ) : Exception("$code: $message")

    val endpoint: String? get() = BuildConfig.MC_CLOUD_ENDPOINT.takeIf { it.isNotBlank() }

    suspend fun query(
        context: Context,
        body: JSONObject,
    ): Result {
        val endpoint = endpoint ?: throw Failure("no_endpoint", "MC_CLOUD_ENDPOINT is not set")
        val token = appCheckToken(context.applicationContext)
        return withContext(Dispatchers.IO) {
            val connection = URL("$endpoint/v1/query").openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = 15_000
                connection.readTimeout = 60_000
                connection.setRequestProperty("content-type", "application/json")
                token?.let { connection.setRequestProperty("x-firebase-appcheck", it) }
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
                val status = connection.responseCode
                val text =
                    (if (status in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        .orEmpty()
                val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                if (status !in 200..299) {
                    val error = json.optJSONObject("error")
                    throw Failure(
                        error?.optString("code")?.ifEmpty { null } ?: "error",
                        error?.optString("message")?.ifEmpty { null } ?: "HTTP $status",
                    )
                }
                val raw = json.optJSONArray("features") ?: JSONArray()
                val collection = JSONObject().put("type", "FeatureCollection").put("features", raw)
                val features = GeoJSONParser.parseStream(collection.toString().byteInputStream())
                Result(
                    features = features,
                    rows = (0 until raw.length()).map { i -> raw.getJSONObject(i).optJSONObject("properties").toMap() },
                    bytesBilled = json.optJSONObject("stats")?.optDouble("bytesBilled", 0.0) ?: 0.0,
                    approximate =
                        json.optJSONObject("aggregate")?.optJSONArray("approximate")?.let { list ->
                            (0 until list.length()).map { list.getString(it) }
                        } ?: emptyList(),
                )
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun JSONObject?.toMap(): Map<String, Any?> {
        if (this == null) return emptyMap()
        return keys().asSequence().associateWith { key -> opt(key).takeUnless { it == JSONObject.NULL } }
    }

    // App Check

    private var app: FirebaseApp? = null
    private var configured: Boolean? = null

    /**
     * A Firebase App Check token, or null when Firebase is not configured (only
     * a proxy run with `allowUnattested`, the local policy, accepts that).
     * Firebase caches and refreshes the token.
     *
     * Play Integrity vouches for the app; it needs the app's signing certificate
     * registered with the Firebase app. Debuggable builds use the debug provider
     * instead, with the debug token registered for the app in the Firebase console
     * (MC_APPCHECK_DEBUG_TOKEN in secrets.properties).
     */
    private suspend fun appCheckToken(context: Context): String? {
        val app = withContext(Dispatchers.Main) { configureFirebase(context) } ?: return null
        return suspendCancellableCoroutine { continuation ->
            FirebaseAppCheck
                .getInstance(app)
                .getAppCheckToken(false)
                .addOnSuccessListener { continuation.resume(it.token) }
                .addOnFailureListener { continuation.resumeWithException(it) }
        }
    }

    private fun configureFirebase(context: Context): FirebaseApp? {
        if (configured != null) return app
        val apiKey = BuildConfig.MC_FIREBASE_API_KEY
        val appId = BuildConfig.MC_FIREBASE_APP_ID
        val projectId = BuildConfig.MC_FIREBASE_PROJECT_ID
        val senderId = BuildConfig.MC_FIREBASE_SENDER_ID
        if (listOf(apiKey, appId, projectId, senderId).any { it.isBlank() }) {
            configured = false
            return null
        }
        val options =
            FirebaseOptions
                .Builder()
                .setApiKey(apiKey)
                .setApplicationId(appId)
                .setProjectId(projectId)
                .setGcmSenderId(senderId)
                .build()
        // A named app: the sample has no google-services.json, so there is no default one.
        val firebase = FirebaseApp.initializeApp(context, options, "mapconductor-cloud")
        FirebaseAppCheck.getInstance(firebase).installAppCheckProviderFactory(
            if (BuildConfig.DEBUG) {
                DebugAppCheckProviderFactory.getInstance()
            } else {
                PlayIntegrityAppCheckProviderFactory.getInstance()
            },
        )
        app = firebase
        configured = true
        return firebase
    }

    // Geohash

    private const val BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz"

    /** The rectangle a geohash names, as [west, south, east, north]. */
    fun geohashBounds(hash: String): BBox {
        var west = -180.0
        var east = 180.0
        var south = -90.0
        var north = 90.0
        var lon = true
        for (ch in hash) {
            val value = BASE32.indexOf(ch).takeIf { it >= 0 } ?: break
            for (bit in 4 downTo 0) {
                val on = (value shr bit) and 1 == 1
                if (lon) {
                    val mid = (west + east) / 2
                    if (on) west = mid else east = mid
                } else {
                    val mid = (south + north) / 2
                    if (on) south = mid else north = mid
                }
                lon = !lon
            }
        }
        return listOf(west, south, east, north)
    }

    /** Width of a geohash cell in degrees: each character adds five bits, longitude first. */
    private fun cellWidth(precision: Int): Double = 360 / 2.0.pow(ceil(precision * 5 / 2.0))

    /**
     * The geohash precision whose cells come closest to [targetPoints] wide at
     * this zoom (256 dp tiles). Widths step by 4× or 8×, so cells land within
     * about a factor of three of the target.
     */
    fun geohashPrecision(
        zoom: Double,
        min: Int,
        max: Int,
        targetPoints: Double = 40.0,
    ): Int {
        val degreesPerPoint = 360.0 / 256.0 / 2.0.pow(zoom)
        return (min..max).minBy { p -> abs(ln(cellWidth(p) / degreesPerPoint / targetPoints)) }
    }
}
