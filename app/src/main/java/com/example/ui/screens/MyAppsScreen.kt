package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.StudioApp
import com.example.ui.components.StudioAppCard
import com.example.ui.viewmodel.SavedAppsUiState

@Composable
fun MyAppsScreen(
    appsState: SavedAppsUiState,
    onOpenApp: (StudioApp) -> Unit,
    onTogglePin: (StudioApp) -> Unit,
    onDeleteApp: (String) -> Unit,
    onGoToBuilder: () -> Unit,
    onGoToExplore: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var appPendingDelete by remember { mutableStateOf<StudioApp?>(null) }

    if (appPendingDelete != null) {
        val target = appPendingDelete!!
        AlertDialog(
            onDismissRequest = { appPendingDelete = null },
            title = { Text("Delete \"${target.title}\"?") },
            text = { Text("This removes the app and its revision history from your cloud workspace.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteApp(target.id)
                        appPendingDelete = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { appPendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    when (appsState) {
        is SavedAppsUiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Syncing your apps...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is SavedAppsUiState.Error -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.large
                ) {
                    Text(
                        text = appsState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        }

        is SavedAppsUiState.Success -> {
            val filtered = remember(appsState.apps, searchQuery) {
                appsState.apps.filter { app ->
                    searchQuery.isBlank() ||
                        app.title.contains(searchQuery, ignoreCase = true) ||
                        app.tagline.contains(searchQuery, ignoreCase = true) ||
                        app.category.contains(searchQuery, ignoreCase = true)
                }
            }

            if (appsState.apps.isEmpty()) {
                MyAppsEmptyState(
                    onGoToBuilder = onGoToBuilder,
                    onGoToExplore = onGoToExplore,
                    modifier = modifier
                )
            } else {
                BoxWithConstraints(modifier = modifier.fillMaxSize()) {
                    val columns = if (maxWidth >= 680.dp) 2 else 1

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(span = { GridItemSpan(columns) }) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Your Workspace",
                                        style = MaterialTheme.typography.headlineLarge
                                    )
                                    Text(
                                        text = "${appsState.apps.size} saved",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("Filter your saved apps...") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Search, contentDescription = "Filter")
                                    },
                                    trailingIcon = {
                                        if (searchQuery.isNotEmpty()) {
                                            IconButton(onClick = { searchQuery = "" }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.large,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("my_apps_search_input")
                                )
                            }
                        }

                        items(filtered, key = { it.id }) { app ->
                            StudioAppCard(
                                app = app,
                                isUserOwned = true,
                                onOpen = { onOpenApp(app) },
                                onSecondaryAction = { onTogglePin(app) },
                                onDelete = { appPendingDelete = app }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MyAppsEmptyState(
    onGoToBuilder: () -> Unit,
    onGoToExplore: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_apps),
                contentDescription = "Empty workspace illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(200.dp)
                    .clip(MaterialTheme.shapes.extraLarge)
            )
            Text(
                text = "Your studio is ready",
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = "Build an app from a prompt or remix a template from Explore. Everything syncs automatically to your account.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onGoToBuilder,
                    modifier = Modifier.testTag("empty_build_button")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Build App")
                }
                FilledTonalButton(
                    onClick = onGoToExplore,
                    modifier = Modifier.testTag("empty_explore_button")
                ) {
                    Text("Browse Explore")
                }
            }
        }
    }
}
