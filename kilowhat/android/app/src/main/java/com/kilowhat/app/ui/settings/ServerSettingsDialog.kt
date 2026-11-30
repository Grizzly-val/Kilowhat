package com.kilowhat.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kilowhat.app.data.network.ServerConfig

@Composable
fun ServerSettingsDialog(
    currentConfig: ServerConfig,
    onDismiss: () -> Unit,
    onSave: (ServerConfig) -> Unit
) {
    var backendInput by rememberSaveable { mutableStateOf(currentConfig.backendUrl) }
    var simulatorInput by rememberSaveable { mutableStateOf(currentConfig.simulatorUrl) }

    val backendUrl = ServerConfig.normalizeUrl(backendInput, ServerConfig.BACKEND_PORT)
    val simulatorUrl = ServerConfig.normalizeUrl(simulatorInput, ServerConfig.SIMULATOR_PORT)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Server Settings",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Enter the IP address of the laptop running the servers. " +
                        "The phone and laptop must be on the same network.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                ServerUrlField(
                    label = "Backend URL",
                    value = backendInput,
                    onValueChange = { backendInput = it },
                    resolvedUrl = backendUrl
                )

                ServerUrlField(
                    label = "Simulator URL",
                    value = simulatorInput,
                    onValueChange = { simulatorInput = it },
                    resolvedUrl = simulatorUrl
                )

                TextButton(
                    onClick = {
                        backendInput = ServerConfig.DEFAULT.backendUrl
                        simulatorInput = ServerConfig.DEFAULT.simulatorUrl
                    }
                ) {
                    Text("Reset to default")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (backendUrl != null && simulatorUrl != null) {
                        onSave(ServerConfig(backendUrl = backendUrl, simulatorUrl = simulatorUrl))
                    }
                },
                enabled = backendUrl != null && simulatorUrl != null
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/** URL input that previews the address that will actually be used. */
@Composable
private fun ServerUrlField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    resolvedUrl: String?
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text("e.g. 192.168.1.5") },
        supportingText = {
            Text(if (resolvedUrl != null) "Will use $resolvedUrl" else "Enter a valid IP address or URL")
        },
        isError = resolvedUrl == null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri
        ),
        modifier = Modifier.fillMaxWidth()
    )
}
