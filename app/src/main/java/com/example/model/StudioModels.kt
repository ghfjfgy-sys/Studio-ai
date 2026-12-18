package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties

enum class TemplateArchetype(val key: String, val displayLabel: String) {
    ASSISTANT("assistant", "AI Assistant"),
    ANALYZER("analyzer", "Smart Analyzer"),
    PLANNER("planner", "Interactive Planner"),
    TRACKER("tracker", "Habit & Metric Tracker"),
    QUIZ("quiz", "Adaptive Quiz"),
    GENERATOR("generator", "Content Studio");

    companion object {
        fun fromKey(raw: String): TemplateArchetype =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: ASSISTANT
    }
}

@Keep
@IgnoreExtraProperties
data class StudioApp(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val tagline: String = "",
    val prompt: String = "",
    val category: String = "Productivity",
    val accentColorHex: String = "#1A73E8",
    val iconKey: String = "spark",
    val templateType: String = TemplateArchetype.ASSISTANT.key,
    val systemPrompt: String = "",
    val sampleInputs: List<String> = emptyList(),
    val features: List<String> = emptyList(),
    val architectureNotes: String = "",
    val sampleCodeSnippet: String = "",
    val pinned: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun archetype(): TemplateArchetype = TemplateArchetype.fromKey(templateType)

    fun toCreateMap(ownerUid: String): Map<String, Any> = mapOf(
        "userId" to ownerUid,
        "title" to title.trim().take(80).ifEmpty { "Untitled App" },
        "tagline" to tagline.trim().take(160),
        "prompt" to prompt.trim().take(2000).ifEmpty { title.trim().ifEmpty { "AI Studio App" } },
        "category" to category.trim().take(40).ifEmpty { "Productivity" },
        "accentColorHex" to accentColorHex.trim().take(9).ifEmpty { "#1A73E8" },
        "iconKey" to iconKey.trim().take(40).ifEmpty { "spark" },
        "templateType" to TemplateArchetype.fromKey(templateType).key,
        "systemPrompt" to systemPrompt.trim().take(3000).ifEmpty { "You are a helpful native app assistant." },
        "sampleInputs" to sampleInputs.map { it.trim() }.filter { it.isNotEmpty() }.take(6),
        "features" to features.map { it.trim() }.filter { it.isNotEmpty() }.take(10),
        "architectureNotes" to architectureNotes.trim().take(4000),
        "sampleCodeSnippet" to sampleCodeSnippet.trim().take(8000),
        "pinned" to pinned,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toEditUpdateMap(): Map<String, Any> = mapOf(
        "title" to title.trim().take(80).ifEmpty { "Untitled App" },
        "tagline" to tagline.trim().take(160),
        "prompt" to prompt.trim().take(2000).ifEmpty { title.trim().ifEmpty { "AI Studio App" } },
        "category" to category.trim().take(40).ifEmpty { "Productivity" },
        "accentColorHex" to accentColorHex.trim().take(9).ifEmpty { "#1A73E8" },
        "iconKey" to iconKey.trim().take(40).ifEmpty { "spark" },
        "templateType" to TemplateArchetype.fromKey(templateType).key,
        "systemPrompt" to systemPrompt.trim().take(3000).ifEmpty { "You are a helpful native app assistant." },
        "sampleInputs" to sampleInputs.map { it.trim() }.filter { it.isNotEmpty() }.take(6),
        "features" to features.map { it.trim() }.filter { it.isNotEmpty() }.take(10),
        "architectureNotes" to architectureNotes.trim().take(4000),
        "sampleCodeSnippet" to sampleCodeSnippet.trim().take(8000),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class AppRevision(
    @DocumentId val id: String = "",
    val userId: String = "",
    val instruction: String = "",
    val summary: String = "",
    val createdAt: Timestamp? = null
)

data class ChatTurn(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false
)

object ShowcaseCatalog {
    val categories = listOf("All", "Developer", "Productivity", "Travel", "Learning", "Creative")

    val featuredApps: List<StudioApp> = listOf(
        StudioApp(
            id = "showcase_trip_weaver",
            title = "Trip Weaver",
            tagline = "Day-by-day city itineraries & local food routes in seconds",
            prompt = "Build a native travel planner that generates structured daily itineraries, transit tips, and packing checklists.",
            category = "Travel",
            accentColorHex = "#1A73E8",
            iconKey = "explore",
            templateType = TemplateArchetype.PLANNER.key,
            systemPrompt = "You are Trip Weaver, an expert travel architect. Give crisp, time-blocked daily itineraries, neighborhood dining picks, and practical transit tips formatted cleanly in plain text sections.",
            sampleInputs = listOf(
                "3 days in Kyoto with coffee & temples",
                "48 hours in Lisbon on foot",
                "Rainy weekend itinerary for Seoul"
            ),
            features = listOf("Time-blocked daily plans", "Neighborhood food spots", "Smart packing checklist", "Transit & budget tips"),
            architectureNotes = "Jetpack Compose LazyColumn schedule cards + Gemini 4 Hydrogen structured itinerary stream + Firestore cloud sync.",
            sampleCodeSnippet = """
@Composable
fun ItineraryDayCard(dayTitle: String, stops: List<String>) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(dayTitle, style = MaterialTheme.typography.titleMedium)
            stops.forEach { Text("• ${'$'}it", Modifier.padding(top = 6.dp)) }
        }
    }
}
            """.trimIndent()
        ),
        StudioApp(
            id = "showcase_code_lens",
            title = "Code Lens",
            tagline = "Explain Kotlin snippets, spot bugs & refactor to modern Compose",
            prompt = "Create a developer companion that reviews Kotlin or SQL snippets, flags edge cases, and suggests cleaner refactoring.",
            category = "Developer",
            accentColorHex = "#00897B",
            iconKey = "code",
            templateType = TemplateArchetype.ANALYZER.key,
            systemPrompt = "You are Code Lens, a senior Android & Kotlin reviewer. Analyze pasted code or architecture questions concisely: list bugs/risks first, then give a clean idiomatic fix.",
            sampleInputs = listOf(
                "Review a Compose LazyColumn with unstable keys",
                "Spot coroutine cancellation leaks in ViewModel",
                "Convert callback listener to callbackFlow"
            ),
            features = listOf("Bug & race-condition audit", "Idiomatic Kotlin refactor", "Complexity breakdown", "Architecture Q&A"),
            architectureNotes = "Single-activity Compose workspace with JetBrains Mono code block viewer and Gemini 4 Hydrogen reasoning.",
            sampleCodeSnippet = """
@Composable
fun ReviewResultPanel(findings: List<String>) {
    Surface(tonalElevation = 2.dp, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            findings.forEach { Text(it, fontFamily = JetBrainsMono) }
        }
    }
}
            """.trimIndent()
        ),
        StudioApp(
            id = "showcase_flash_forge",
            title = "Flash Forge",
            tagline = "Interactive study quizzes & active recall cards on any topic",
            prompt = "Build an adaptive quiz and study coach that creates concise multiple-choice questions and explains answers.",
            category = "Learning",
            accentColorHex = "#7C4DFF",
            iconKey = "school",
            templateType = TemplateArchetype.QUIZ.key,
            systemPrompt = "You are Flash Forge, an adaptive tutor. When given a topic, pose 1 crisp multiple-choice or active-recall question at a time, wait for the user's answer, then explain clearly and ask the next.",
            sampleInputs = listOf(
                "Quiz me on Kotlin Coroutines & Flow",
                "Spanish travel phrases rapid drill",
                "System design caching fundamentals"
            ),
            features = listOf("Adaptive difficulty", "Instant answer explanations", "Active recall prompts", "Topic switching"),
            architectureNotes = "Stateful Compose quiz cards driven by multi-turn Gemini chat history and Spring animations.",
            sampleCodeSnippet = """
@Composable
fun QuizPromptCard(question: String, onHint: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(question, style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onHint) { Text("Show Hint") }
        }
    }
}
            """.trimIndent()
        ),
        StudioApp(
            id = "showcase_pantry_chef",
            title = "Pantry Chef",
            tagline = "Turn leftover fridge ingredients into 20-minute meals",
            prompt = "Design a kitchen assistant that turns available ingredients into fast recipes with step-by-step timings.",
            category = "Productivity",
            accentColorHex = "#E65100",
            iconKey = "restaurant",
            templateType = TemplateArchetype.GENERATOR.key,
            systemPrompt = "You are Pantry Chef. Turn the user's listed ingredients into 2 creative, realistic recipes with prep time, missing optional swaps, and concise numbered cooking steps.",
            sampleInputs = listOf(
                "Eggs, spinach, feta, sourdough",
                "Chickpeas, coconut milk, curry paste, rice",
                "15-minute high-protein breakfast ideas"
            ),
            features = listOf("Zero-waste ingredient matching", "15–25 min quick recipes", "Dietary swaps", "Step timers"),
            architectureNotes = "Material 3 chip-based ingredient picker paired with streaming Gemini recipe generation.",
            sampleCodeSnippet = """
@Composable
fun RecipeStepRow(stepNumber: Int, instruction: String) {
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Badge { Text("${'$'}stepNumber") }
        Text(instruction, style = MaterialTheme.typography.bodyMedium)
    }
}
            """.trimIndent()
        ),
        StudioApp(
            id = "showcase_pitch_studio",
            title = "Pitch Studio",
            tagline = "Sharpen product pitches, release notes & launch copy",
            prompt = "Build a creative product copywriter that turns rough notes into crisp app store descriptions and launch pitches.",
            category = "Creative",
            accentColorHex = "#0097A7",
            iconKey = "campaign",
            templateType = TemplateArchetype.GENERATOR.key,
            systemPrompt = "You are Pitch Studio, a crisp product messaging strategist. Transform rough user ideas into a sharp 1-sentence hook, 3 value pillars, and a 30-second elevator pitch.",
            sampleInputs = listOf(
                "Pitch an offline-first habit tracker for students",
                "Write release notes for dark mode & widgets",
                "Name ideas for a minimalist focus timer"
            ),
            features = listOf("1-line hook generator", "Value pillar framing", "Release note polish", "Tone adjustments"),
            architectureNotes = "Multi-variant output cards with copy-to-clipboard and live Gemini tone remixing.",
            sampleCodeSnippet = """
@Composable
fun PitchVariantCard(label: String, copy: String) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Text(copy, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
            """.trimIndent()
        ),
        StudioApp(
            id = "showcase_focus_pulse",
            title = "Focus Pulse",
            tagline = "Daily habit reflection & blocker-busting sprint planner",
            prompt = "Build a calm productivity coach that breaks big goals into 25-minute focus blocks and tracks daily momentum.",
            category = "Productivity",
            accentColorHex = "#3949AB",
            iconKey = "bolt",
            templateType = TemplateArchetype.TRACKER.key,
            systemPrompt = "You are Focus Pulse, a calm execution coach. Help the user break overwhelming tasks into 3 concrete 25-minute focus sprints with a clear first 2-minute action.",
            sampleInputs = listOf(
                "Break down studying 4 chapters tonight",
                "Plan my morning deep-work block",
                "Unblock procrastination on portfolio site"
            ),
            features = listOf("25-min sprint breakdown", "2-minute starter action", "Energy-aware pacing", "End-of-day recap"),
            architectureNotes = "Clean M3 progress dashboard with Gemini sprint coaching and saved user workflows.",
            sampleCodeSnippet = """
@Composable
fun SprintBlockTile(index: Int, task: String) {
    ListItem(
        headlineContent = { Text(task) },
        leadingContent = { Text("0${'$'}index", style = MaterialTheme.typography.titleMedium) }
    )
}
            """.trimIndent()
        )
    )
}
