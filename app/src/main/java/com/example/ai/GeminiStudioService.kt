package com.example.ai

import android.util.Log
import com.example.model.ChatTurn
import com.example.model.StudioApp
import com.example.model.TemplateArchetype
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiStudioService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class RefinedAppResult(
    val updatedApp: StudioApp,
    val revisionSummary: String
)

class GeminiStudioService {

    // Use fresh limited-use App Check tokens for Firebase AI Logic requests.
    // This supports Firebase AI Logic replay protection when it is enabled.
    private val ai by lazy {
        Firebase.ai(
            backend = GenerativeBackend.googleAI(),
            useLimitedUseAppCheckTokens = true
        )
    }

    private val appBlueprintSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short, memorable 2-4 word Android app name"),
            "tagline" to Schema.string(description = "Crisp 1-sentence app value proposition under 110 chars"),
            "category" to Schema.enumeration(
                values = listOf("Developer", "Productivity", "Travel", "Learning", "Creative"),
                description = "Best matching category"
            ),
            "accentColorHex" to Schema.string(description = "Vibrant Material hex color like #1A73E8 or #00897B"),
            "iconKey" to Schema.enumeration(
                values = listOf("spark", "explore", "code", "school", "restaurant", "campaign", "bolt", "palette", "analytics"),
                description = "Icon key for the app card"
            ),
            "templateType" to Schema.enumeration(
                values = listOf("assistant", "analyzer", "planner", "tracker", "quiz", "generator"),
                description = "Interactive native simulator archetype"
            ),
            "systemPrompt" to Schema.string(description = "Clear system prompt instructing Gemini how to behave inside this app's live simulator"),
            "sampleInputs" to Schema.array(
                items = Schema.string(),
                description = "3 short clickable starter inputs for the user to try in the live simulator"
            ),
            "features" to Schema.array(
                items = Schema.string(),
                description = "4 concise native app features"
            ),
            "architectureNotes" to Schema.string(description = "2-3 sentence native Jetpack Compose & MVVM architecture summary"),
            "sampleCodeSnippet" to Schema.string(description = "Clean, idiomatic Jetpack Compose @Composable snippet (10-18 lines) representing this app's core screen"),
            "revisionSummary" to Schema.string(description = "1-sentence summary of what was created or changed")
        ),
        optionalProperties = listOf("revisionSummary")
    )

    private fun blueprintConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = appBlueprintSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryBlueprintModel by lazy {
        ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = blueprintConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text(
                    "You are an elite Android Jetpack Compose product architect. " +
                        "Convert natural-language app ideas into native Material 3 Android app blueprints (never WebViews). " +
                        "Always output valid structured JSON matching the schema."
                )
            }
        )
    }

    private val fallbackBlueprintModel by lazy {
        ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = blueprintConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text(
                    "You are an elite Android Jetpack Compose product architect. " +
                        "Convert natural-language app ideas into native Material 3 Android app blueprints (never WebViews). " +
                        "Always output valid structured JSON matching the schema."
                )
            }
        )
    }

    private val fastHelperModel by lazy {
        ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = 512
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private fun createSimulatorModel(
        modelName: String,
        level: ThinkingLevel,
        appSystemPrompt: String
    ): GenerativeModel = ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            maxOutputTokens = 2048
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content {
            text(
                "$appSystemPrompt\n\n" +
                    "Formatting rule: Respond cleanly in concise, readable plain text with clear section headers or bullet points. " +
                    "Do not output raw HTML or markdown tables."
            )
        }
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun enhancePromptQuick(rawPrompt: String): String {
        val trimmed = rawPrompt.trim()
        require(trimmed.isNotEmpty()) { "Enter a short idea first to enhance." }
        val instruction = """
            Rewrite and enrich this Android app idea into a crisp, concrete 2-3 sentence prompt for building a native Material 3 mobile app with Gemini AI capabilities. Return ONLY the enhanced prompt text with no quotes or preamble.
            User idea: $trimmed
        """.trimIndent()
        return withTimeout(PRIMARY_TIMEOUT_MS) {
            val response = fastHelperModel.generateContent(instruction)
            response.text?.trim()?.takeIf { it.isNotEmpty() } ?: trimmed
        }
    }

    suspend fun generateAppBlueprint(
        userPrompt: String,
        onProgressNote: (String) -> Unit = {}
    ): StudioApp {
        val cleanPrompt = userPrompt.trim()
        require(cleanPrompt.isNotEmpty()) { "Describe your app idea first." }
        onProgressNote("Designing native architecture & screens...")

        val jsonString = runWithFallback(
            primary = primaryBlueprintModel,
            fallback = fallbackBlueprintModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(
                "Design a smooth native Android Jetpack Compose app for this idea:\n$cleanPrompt"
            ).collect { chunk ->
                val delta = chunk.text.orEmpty()
                if (delta.isNotEmpty()) {
                    buffer.append(delta)
                    if (buffer.length > 250) {
                        onProgressNote("Generating live simulator & Compose preview...")
                    }
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini returned an empty app blueprint.")
        }

        return parseBlueprintJson(jsonString, originalPrompt = cleanPrompt)
    }

    suspend fun refineAppWithInstruction(
        currentApp: StudioApp,
        instruction: String
    ): RefinedAppResult {
        val cleanInstruction = instruction.trim()
        require(cleanInstruction.isNotEmpty()) { "Enter an edit instruction first." }

        val refinementPrompt = """
            Update this existing native Android app blueprint based on the user's edit instruction.
            Preserve the app's strengths while applying every requested change to title/tagline/features/systemPrompt/sampleInputs/architectureNotes/sampleCodeSnippet/accentColorHex as appropriate.
            Set revisionSummary to a 1-sentence description of what changed.

            Current App:
            - Title: ${currentApp.title}
            - Tagline: ${currentApp.tagline}
            - Category: ${currentApp.category}
            - AccentColorHex: ${currentApp.accentColorHex}
            - IconKey: ${currentApp.iconKey}
            - TemplateType: ${currentApp.templateType}
            - Original Prompt: ${currentApp.prompt}
            - SystemPrompt: ${currentApp.systemPrompt}
            - Features: ${currentApp.features.joinToString("; ")}
            - SampleInputs: ${currentApp.sampleInputs.joinToString("; ")}
            - ArchitectureNotes: ${currentApp.architectureNotes}

            User Edit Instruction:
            $cleanInstruction
        """.trimIndent()

        val jsonString = runWithFallback(
            primary = primaryBlueprintModel,
            fallback = fallbackBlueprintModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(refinementPrompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini returned an empty update.")
        }

        val parsed = parseBlueprintJson(
            jsonString = jsonString,
            originalPrompt = "${currentApp.prompt}\nEdit: $cleanInstruction".take(2000)
        )
        val summary = JSONObject(jsonString)
            .optString("revisionSummary", "")
            .trim()
            .ifEmpty { "Applied edit: $cleanInstruction" }

        val merged = currentApp.copy(
            title = parsed.title,
            tagline = parsed.tagline,
            prompt = parsed.prompt,
            category = parsed.category,
            accentColorHex = parsed.accentColorHex,
            iconKey = parsed.iconKey,
            templateType = parsed.templateType,
            systemPrompt = parsed.systemPrompt,
            sampleInputs = parsed.sampleInputs,
            features = parsed.features,
            architectureNotes = parsed.architectureNotes,
            sampleCodeSnippet = parsed.sampleCodeSnippet
        )
        return RefinedAppResult(updatedApp = merged, revisionSummary = summary)
    }

    suspend fun runSimulatorTurnStream(
        app: StudioApp,
        priorTurns: List<ChatTurn>,
        userInput: String,
        onChunk: (String) -> Unit
    ): String {
        val cleanInput = userInput.trim()
        require(cleanInput.isNotEmpty()) { "Enter a message or tap a starter chip." }

        val history: List<Content> = priorTurns
            .filter { !it.isStreaming && it.text.isNotBlank() }
            .takeLast(12)
            .map { turn ->
                content(if (turn.isUser) "user" else "model") {
                    text(turn.text)
                }
            }

        val primarySim = createSimulatorModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            appSystemPrompt = app.systemPrompt
        )
        val fallbackSim = createSimulatorModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            appSystemPrompt = app.systemPrompt
        )

        return runWithFallback(primary = primarySim, fallback = fallbackSim) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(cleanInput).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString().ifBlank {
                throw IllegalStateException("Simulator received an empty response.")
            }
        }
    }

    private fun parseBlueprintJson(jsonString: String, originalPrompt: String): StudioApp {
        val json = JSONObject(jsonString)
        val sampleInputsJson = json.optJSONArray("sampleInputs")
        val sampleInputs = if (sampleInputsJson != null) {
            (0 until sampleInputsJson.length())
                .map { sampleInputsJson.optString(it).trim() }
                .filter { it.isNotEmpty() }
                .take(6)
        } else {
            emptyList()
        }

        val featuresJson = json.optJSONArray("features")
        val features = if (featuresJson != null) {
            (0 until featuresJson.length())
                .map { featuresJson.optString(it).trim() }
                .filter { it.isNotEmpty() }
                .take(10)
        } else {
            emptyList()
        }

        val rawHex = json.optString("accentColorHex", "#1A73E8").trim()
        val safeHex = if (rawHex.matches(Regex("^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$"))) rawHex else "#1A73E8"

        return StudioApp(
            title = json.optString("title", "Custom Studio App").trim().take(80).ifEmpty { "Custom Studio App" },
            tagline = json.optString("tagline", "Native Gemini-powered Android app").trim().take(160),
            prompt = originalPrompt.take(2000),
            category = json.optString("category", "Productivity").trim().take(40).ifEmpty { "Productivity" },
            accentColorHex = safeHex,
            iconKey = json.optString("iconKey", "spark").trim().take(40).ifEmpty { "spark" },
            templateType = TemplateArchetype.fromKey(json.optString("templateType", "assistant")).key,
            systemPrompt = json.optString("systemPrompt", "You are a helpful native app assistant.")
                .trim().take(3000).ifEmpty { "You are a helpful native app assistant." },
            sampleInputs = sampleInputs.ifEmpty {
                listOf("Show me what you can do", "Give me a quick example", "Help me get started")
            },
            features = features.ifEmpty {
                listOf("Native Material 3 UI", "Streaming Gemini AI", "Cloud Project Sync")
            },
            architectureNotes = json.optString("architectureNotes", "Jetpack Compose + MVVM + Firebase AI Logic")
                .trim().take(4000),
            sampleCodeSnippet = json.optString(
                "sampleCodeSnippet",
                "@Composable\nfun AppHomeScreen() {\n    Text(\"Hello App Studio\")\n}"
            ).trim().take(8000),
            pinned = false
        )
    }
}
