package io.github.dbkellogg.kmplete.sample

import io.github.dbkellogg.kmplete.permissions.Permissions
import io.github.dbkellogg.kmplete.permissions.Permission
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Button
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.dbkellogg.kmplete.biometrics.BiometricSecrets
import io.github.dbkellogg.kmplete.biometrics.Biometrics
import io.github.dbkellogg.kmplete.biometrics.SecretResult
import io.github.dbkellogg.kmplete.biometrics.Prompt
import io.github.dbkellogg.kmplete.push.Push
import io.github.dbkellogg.kmplete.storage.SecureStorage
import io.github.dbkellogg.kmplete.storage.SecureStorageException
import kotlinx.coroutines.launch

@Composable
fun App(
    storage: SecureStorage = remember { SecureStorage("sample") },
    biometrics: Biometrics = remember { Biometrics() },
    secrets: BiometricSecrets = remember { BiometricSecrets("sample") },
    push: Push = remember { Push() },
) {
    // Follows the system, as the native text fields do.
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
                TextFieldsSection()
                HorizontalDivider()
                PermissionsSection()
                HorizontalDivider()
                PushSection(push)
                HorizontalDivider()
                BiometricsSection(biometrics)
                HorizontalDivider()
                ProtectedSecretSection(secrets)
                HorizontalDivider()
                SecureStorageScreen(storage)
            }
        }
    }
}

@Composable
private fun SecureStorageScreen(storage: SecureStorage) {
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var keys by remember { mutableStateOf(emptyList<String>()) }
    var status by remember { mutableStateOf("") }

    suspend fun refresh() {
        keys =
            try {
                storage.keys().sorted()
            } catch (e: SecureStorageException) {
                status = "Failed: ${e.message}"
                emptyList()
            }
    }

    fun run(action: suspend () -> String) {
        scope.launch {
            status =
                try {
                    action()
                } catch (e: Exception) {
                    "Failed: ${e.message}"
                }
            refresh()
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(
        Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Secure storage", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("Key") }, singleLine = true)
        OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), label = { Text("Value") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { run { storage.putString(key, value); "Saved \"$key\"" } }, enabled = key.isNotEmpty()) {
                Text("Save")
            }
            OutlinedButton(onClick = {
                run {
                    val stored = storage.getString(key)
                    if (stored == null) "Nothing stored under \"$key\"" else stored.also { value = it }.let { "Read \"$key\"" }
                }
            }, enabled = key.isNotEmpty()) { Text("Read") }
            OutlinedButton(onClick = { run { storage.remove(key); "Removed \"$key\"" } }, enabled = key.isNotEmpty()) {
                Text("Remove")
            }
        }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider()
        Text("Stored keys", style = MaterialTheme.typography.titleMedium)
        if (keys.isEmpty()) Text("None yet", style = MaterialTheme.typography.bodyMedium)
        keys.forEach { Text(it) }
        OutlinedButton(onClick = { run { storage.clear(); "Cleared" } }, enabled = keys.isNotEmpty()) {
            Text("Clear all")
        }
    }
}

@Composable
private fun BiometricsSection(biometrics: Biometrics) {
    val scope = rememberCoroutineScope()
    var passcode by remember { mutableStateOf(false) }
    var availability by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }

    LaunchedEffect(passcode) { availability = biometrics.availability(passcode).toString() }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Biometrics", style = MaterialTheme.typography.headlineSmall)
        Text("Availability: $availability", style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(passcode, { passcode = it })
            Text("  Allow the device passcode")
        }
        Button(onClick = {
            scope.launch {
                result = "Waiting…"
                result =
                    biometrics
                        .authenticate(Prompt(title = "Kmplete sample", reason = "Confirm it's you"), passcode)
                        .toString()
                availability = biometrics.availability(passcode).toString()
            }
        }) { Text("Authenticate") }
        if (result.isNotEmpty()) Text("Result: $result", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ProtectedSecretSection(secrets: BiometricSecrets) {
    val scope = rememberCoroutineScope()
    var value by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { saved = secrets.contains("secret") }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Protected secret", style = MaterialTheme.typography.headlineSmall)
        Text(if (saved) "A secret is saved" else "Nothing saved", style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), label = { Text("Secret") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                scope.launch {
                    result =
                        try {
                            secrets.putString("secret", value)
                            "Saved (no prompt)"
                        } catch (e: Exception) {
                            "Failed: ${e.message}"
                        }
                    saved = secrets.contains("secret")
                }
            }, enabled = value.isNotEmpty()) { Text("Save") }
            OutlinedButton(onClick = {
                scope.launch {
                    result = "Waiting…"
                    result =
                        when (val read = secrets.get("secret", Prompt("Read secret", "Confirm it's you to read the secret"))) {
                            is SecretResult.Found -> "Found: ${read.string}"
                            else -> read.toString()
                        }
                    saved = secrets.contains("secret")
                }
            }) { Text("Read") }
        }
        if (result.isNotEmpty()) Text("Secret result: $result", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun PermissionsSection() {
    val permissions = remember { Permissions() }
    val scope = rememberCoroutineScope()
    val statuses = remember { mutableStateMapOf<Permission, String>() }
    suspend fun refresh() = Permission.entries.forEach { statuses[it] = permissions.status(it).toString() }
    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Permissions", style = MaterialTheme.typography.headlineSmall)
        Permission.entries.forEach { permission ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        val result = permissions.request(permission)
                        refresh() // asking for one can change another (LocationAlways asks for Location first)
                        statuses[permission] = result.toString()
                    }
                }) { Text(permission.name) }
                Text(statuses[permission].orEmpty().substringBefore(", message="), style = MaterialTheme.typography.bodySmall)
            }
        }
        TextButton(onClick = { permissions.openSettings() }) { Text("Open Settings") }
    }
}
