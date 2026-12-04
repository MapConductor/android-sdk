package com.mapconductor.example.pages.cloud

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Plain names and pictures for scientific names, so a bubble says
 * "ハシブトガラス" with a crow beside it instead of "Corvus macrorhynchos".
 *
 * Names come from GBIF's public species API (the same backbone the occurrence
 * records use). Pictures are the 128 px PNGs in assets/gbif-icons, shared
 * with react and iOS: one per family or order that is common in Japan in
 * the GBIF data, falling back to one per class. The same as iOS's GbifTaxa.swift.
 */
object GbifTaxa {
    class Taxon(
        val scientificName: String,
        /** In the device's language when GBIF has one, else English, else null. */
        val commonName: String?,
        val icon: Bitmap?,
    )

    /** Families with their own picture, checked before the order. */
    private val familyIcons =
        mapOf(
            "Corvidae" to "crow", "Passeridae" to "sparrow", "Pycnonotidae" to "bulbul", "Zosteropidae" to "white-eye",
            "Hirundinidae" to "swallow", "Paridae" to "tit", "Motacillidae" to "wagtail", "Sturnidae" to "starling",
            "Fringillidae" to "finch", "Emberizidae" to "bunting", "Turdidae" to "thrush",
            "Muscicapidae" to "flycatcher",
            "Laridae" to "gull", "Scolopacidae" to "sandpiper", "Ardeidae" to "heron", "Falconidae" to "falcon",
            "Coccinellidae" to "ladybird", "Lucanidae" to "stag-beetle", "Formicidae" to "ant", "Cicadidae" to "cicada",
            "Cervidae" to "deer", "Suidae" to "boar", "Canidae" to "fox",
        )

    private val orderIcons =
        mapOf(
            "Passeriformes" to "songbird", "Anseriformes" to "duck", "Charadriiformes" to "plover",
            "Pelecaniformes" to "heron", "Columbiformes" to "pigeon", "Accipitriformes" to "hawk",
            "Falconiformes" to "falcon", "Suliformes" to "cormorant", "Piciformes" to "woodpecker",
            "Gruiformes" to "coot", "Podicipediformes" to "grebe", "Coraciiformes" to "kingfisher",
            "Galliformes" to "pheasant", "Cuculiformes" to "cuckoo", "Procellariiformes" to "shearwater",
            "Strigiformes" to "owl", "Apodiformes" to "swift", "Psittaciformes" to "parakeet", "Gaviiformes" to "loon",
            "Coleoptera" to "beetle", "Hymenoptera" to "bee", "Hemiptera" to "bug", "Diptera" to "fly",
            "Odonata" to "dragonfly", "Orthoptera" to "grasshopper", "Mantodea" to "mantis", "Neuroptera" to "lacewing",
            "Ephemeroptera" to "mayfly", "Trichoptera" to "caddisfly", "Blattodea" to "cockroach",
            "Carnivora" to "carnivore", "Artiodactyla" to "deer", "Rodentia" to "squirrel", "Lagomorpha" to "hare",
            "Cetacea" to "dolphin", "Primates" to "monkey", "Chiroptera" to "bat", "Eulipotyphla" to "shrew",
        )

    private val classIcons = mapOf("Aves" to "bird", "Insecta" to "insect", "Mammalia" to "mammal")

    /** Butterflies and moths look nothing alike; GBIF has no rank between them, so go by family. */
    private val butterflyFamilies =
        setOf("Papilionidae", "Pieridae", "Lycaenidae", "Nymphalidae", "Hesperiidae", "Riodinidae")

    /** GBIF stores vernacular names under ISO 639-2 codes. */
    private val gbifLanguages =
        mapOf(
            "en" to "eng", "ja" to "jpn", "es" to "spa", "de" to "deu", "th" to "tha",
            "hi" to "hin",
        )

    private fun iconKey(
        cls: String?,
        order: String?,
        family: String?,
    ): String {
        if (order == "Lepidoptera") return if (family in butterflyFamilies) "butterfly" else "moth"
        return family?.let { familyIcons[it] }
            ?: order?.let { orderIcons[it] }
            ?: cls?.let { classIcons[it] }
            ?: "bird"
    }

    private val icons = ConcurrentHashMap<String, Bitmap>()

    private fun icon(
        context: Context,
        key: String,
    ): Bitmap? =
        icons[key] ?: runCatching {
            context.assets.open("gbif-icons/$key.png").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()?.also { icons[key] = it }

    /**
     * GBIF merges names from many checklists: "スズメ", "スズメ（雀）", "雀".
     * Drop the bracketed glosses, then take the name most checklists agree on,
     * the shorter one on a tie.
     */
    private fun pickName(names: List<String>): String? =
        names
            .map { it.replace(Regex("[（(].*?[)）]"), "").trim() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.length })
            .firstOrNull()
            ?.key

    private class Backbone(
        val cls: String? = null,
        val order: String? = null,
        val family: String? = null,
        val names: List<Pair<String, String>> = emptyList(),
    )

    private val cache = ConcurrentHashMap<String, CompletableDeferred<Backbone>>()

    private fun get(url: String): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            if (connection.responseCode != 200) throw IllegalStateException("HTTP ${connection.responseCode}")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun lookup(scientificName: String): Backbone {
        val name = URLEncoder.encode(scientificName, "UTF-8")
        val match = get("https://api.gbif.org/v1/species/match?name=$name")
        val usageKey = match.optLong("usageKey", -1).takeIf { it >= 0 } ?: return Backbone()
        val results =
            runCatching { get("https://api.gbif.org/v1/species/$usageKey/vernacularNames?limit=300") }
                .getOrNull()
                ?.optJSONArray("results")
        return Backbone(
            cls = match.optString("class").ifEmpty { null },
            order = match.optString("order").ifEmpty { null },
            family = match.optString("family").ifEmpty { null },
            names =
                (0 until (results?.length() ?: 0)).mapNotNull { i ->
                    val row = results!!.getJSONObject(i)
                    row.optString("vernacularName").ifEmpty { null }?.let { row.optString("language") to it }
                },
        )
    }

    /** Name and picture for a species; never fails, falling back to the class's picture. */
    suspend fun describe(
        context: Context,
        scientificName: String,
        cls: String,
    ): Taxon =
        withContext(Dispatchers.IO) {
            val fresh = CompletableDeferred<Backbone>()
            val entry = cache.putIfAbsent(scientificName, fresh) ?: fresh
            if (entry === fresh) fresh.complete(runCatching { lookup(scientificName) }.getOrDefault(Backbone()))
            val info = entry.await()
            val language = Locale.getDefault().language

            fun named(code: String) = pickName(info.names.filter { it.first == code }.map { it.second })
            Taxon(
                scientificName = scientificName,
                commonName = named(gbifLanguages[language] ?: "eng") ?: named("eng"),
                icon = icon(context, iconKey(info.cls ?: cls, info.order, info.family)),
            )
        }
}
