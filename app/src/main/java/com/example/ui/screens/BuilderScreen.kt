package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.StudioApp
import com.example.ui.viewmodel.BuilderUiState

private val inspirationPrompts = listOf(
    "A habit & mood tracker that spots weekly energy patterns",
    "A Japanese travel phrase tutor with interactive mini-quizzes",
    "A personal finance explainer that breaks down monthly budgets",
    "A workout split generator tailored to 30-minute home sessions",
    "An Android Compose code reviewer that finds state bugs"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuilderScreen(
    builderState: BuilderUiState,
    onEnhancePrompt: (String, (String) -> Unit) -> Unit,
    onBuildApp: (String, (StudioApp) -> Unit) -> Unit,
    onClearError: () -> Unit,
    onOpenGeneratedApp: (StudioApp) -> Unit,
    modifier: Modifier = Modifier
) {
    var promptText by rememberSaveable { mutableStateOf("") }
    val isBusy = builderState is BuilderUiState.Enhancing || builderState is BuilderUiState.Generating

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 18.dp)
    ) {
        Column(
            modifier = Modifier.widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Prompt to Native App",
                        style = MaterialTheme.typography.headlineLarge
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Describe what you want your app to do. Gemini will architect the native screens, interactive simulator, and Compose code.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            ElevatedCard(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = {
                            promptText = it
                            onClearError()
                        },
                        label = { Text("Describe your app idea") },
                        placeholder = {
                            Text("e.g. Build a daily reflection coach that turns my notes into 3 calm priorities...")
                        },
                        minLines = 5,
                        maxLines = 9,
                        enabled = !isBusy,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("builder_prompt_input")
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilledTonalButton(
                            onClick = {
                                onEnhancePrompt(promptText) { improved ->
                                    promptText = improved
                                }
                            },
                            enabled = !isBusy && promptText.isNotBlank(),
                            modifier = Modifier.testTag("enhance_prompt_button")
                        ) {
                            if (builderState is BuilderUiState.Enhancing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.enhance_prompt))
                        }

                        Button(
                            onClick = {
                                onBuildApp(promptText, onOpenGeneratedApp)
                            },
                            enabled = !isBusy && promptText.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("build_app_button")
                        ) {
                            if (builderState is BuilderUiState.Generating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.RocketLaunch,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (builderState is BuilderUiState.Generating) {
                                    "Building..."
                                } else {
                                    stringResource(R.string.generate_app)
                                }
                            )
                        }
                    }

                    AnimatedVisibility(visible = builderState is BuilderUiState.Generating) {
                        val note = (builderState as? BuilderUiState.Generating)?.statusNote.orEmpty()
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    AnimatedVisibility(visible = builderState is BuilderUiState.Error) {
                        val msg = (builderState as? BuilderUiState.Error)?.message.orEmpty()
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Need a spark? Try one:",
                    style = MaterialTheme.typography.titleMedium
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    inspirationPrompts.forEachIndexed { idx, idea ->
                        AssistChip(
                            onClick = {
                                if (!isBusy) {
                                    promptText = idea
                                    onClearError()
                                }
                            },
                            label = { Text(idea) },
                            modifier = Modifier.testTag("inspiration_chip_$idx")
                        )
                    }
                }
            }
        }
    }
}
