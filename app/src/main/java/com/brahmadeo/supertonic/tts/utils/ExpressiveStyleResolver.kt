package com.brahmadeo.supertonic.tts.utils

import java.io.File
import java.util.Locale

/**
 * Resolves inline Expressive Lite control tags (`[sad:0.7]`, `[happy]`, `[angry]`,
 * `[fearful]`, `[emphasis]`, `[narration]`, `[neutral]`) and exclamation cues (`!`)
 * into Supertonic's native style-mixing path (`basePath;targetPath;alpha`).
 *
 * Unknown `[...]` tags are stripped so they are never spoken aloud.
 */
object ExpressiveStyleResolver {
    private val TAG_PATTERN = Regex("\\[([^\\]]*)\\]")
    private val UNCLOSED_BRACKET = Regex("\\[[^\\]]*$")
    private val EXCLAMATION_END = Regex("![?!]*[”\"’')\\s]*$")

    private const val DEFAULT_ALPHA = 0.75f
    private const val EXCLAMATION_ALPHA = 0.60f

    val BUNDLED_STYLES: Map<String, String> = linkedMapOf(
        "F1_Expressive_PTBR.json" to "Expressive Lite · PT-BR",
        "F1_Expressive_Sad.json" to "Expressive Lite · Sad",
        "F1_Expressive_Happy.json" to "Expressive Lite · Happy",
        "F1_Expressive_Angry.json" to "Expressive Lite · Angry",
        "F1_Expressive_Fearful.json" to "Expressive Lite · Fearful",
        "F1_Expressive_Emphasis.json" to "Expressive Lite · Emphasis",
    )

    private val TAG_TO_FILE: Map<String, String> = mapOf(
        "narration" to "F1_Expressive_PTBR.json",
        "ptbr" to "F1_Expressive_PTBR.json",
        "sad" to "F1_Expressive_Sad.json",
        "happy" to "F1_Expressive_Happy.json",
        "angry" to "F1_Expressive_Angry.json",
        "fearful" to "F1_Expressive_Fearful.json",
        "emphasis" to "F1_Expressive_Emphasis.json",
        "exclamation" to "F1_Expressive_Emphasis.json",
    )

    private val AUTO_EMPHASIS_BASES = setOf("F1.json", "F1_Expressive_PTBR.json")

    data class Resolved(val text: String, val stylePath: String)

    fun resolve(rawText: String, baseStylePath: String): Resolved {
        var chosenTag: String? = null
        var chosenAlpha = DEFAULT_ALPHA

        for (match in TAG_PATTERN.findAll(rawText)) {
            val content = match.groupValues[1].trim()
            val sepIdx = content.indexOf(':')
            val name = (if (sepIdx >= 0) content.substring(0, sepIdx) else content)
                .trim()
                .lowercase(Locale.ROOT)
            val rawStrength = if (sepIdx >= 0) content.substring(sepIdx + 1).trim() else null

            if (name == "neutral") {
                chosenTag = "neutral"
                chosenAlpha = 0f
                continue
            }
            if (name in TAG_TO_FILE) {
                val strength = if (rawStrength != null) {
                    rawStrength.toFloatOrNull()?.takeIf { it.isFinite() && it in 0f..1f } ?: continue
                } else {
                    DEFAULT_ALPHA
                }
                chosenTag = name
                chosenAlpha = strength
            }
        }

        val cleanText = rawText
            .replace(TAG_PATTERN, "")
            .replace(UNCLOSED_BRACKET, "")
            .replace("]", "")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Preserve user manual mix paths untouched
        if (baseStylePath.contains(';') || baseStylePath.isBlank()) {
            return Resolved(cleanText, baseStylePath)
        }

        val baseFile = File(baseStylePath)
        val styleDir = baseFile.parentFile ?: return Resolved(cleanText, baseStylePath)

        if (chosenTag == "neutral") {
            val f1 = File(styleDir, "F1.json")
            return Resolved(cleanText, if (f1.exists()) f1.absolutePath else baseStylePath)
        }

        if (chosenTag == null &&
            baseFile.name in AUTO_EMPHASIS_BASES &&
            EXCLAMATION_END.containsMatchIn(cleanText)
        ) {
            chosenTag = "emphasis"
            chosenAlpha = EXCLAMATION_ALPHA
        }

        val targetFileName = chosenTag?.let { TAG_TO_FILE[it] }
            ?: return Resolved(cleanText, baseStylePath)
        val targetFile = File(styleDir, targetFileName)
        if (!targetFile.exists() || targetFile.absolutePath == baseFile.absolutePath) {
            return Resolved(cleanText, baseStylePath)
        }

        val effectiveStyle = when {
            chosenAlpha <= 0f -> baseStylePath
            chosenAlpha >= 0.999f -> targetFile.absolutePath
            else -> String.format(
                Locale.US,
                "%s;%s;%.2f",
                baseStylePath,
                targetFile.absolutePath,
                chosenAlpha
            )
        }
        return Resolved(cleanText, effectiveStyle)
    }
}
