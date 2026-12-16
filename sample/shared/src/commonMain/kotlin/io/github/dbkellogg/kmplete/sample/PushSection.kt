package io.github.dbkellogg.kmplete.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.dbkellogg.kmplete.push.Push
import io.github.dbkellogg.kmplete.push.PushMessage
import io.github.dbkellogg.kmplete.push.TokenResult
import kotlinx.coroutines.launch

/** The token, and every push that arrives or is tapped. Notifications also need the permission above. */
@Composable
fun PushSection(push: Push) {
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var showInForeground by remember { mutableStateOf(push.showInForeground) }
    val received = remember { mutableStateListOf<String>() }
    val opened = remember { mutableStateListOf<String>() }

    LaunchedEffect(push) { push.messages.collect { received.add(0, describe(it, "A push with no title, body or data")) } }
    LaunchedEffect(push) { push.opened.collect { opened.add(0, describe(it, OPENED_WITHOUT_CONTENT)) } }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Push", style = MaterialTheme.typography.headlineSmall)
        Button(onClick = {
            scope.launch {
                val result = push.token()
                token =
                    when (result) {
                        is TokenResult.Token -> "${result.token.service}: ${result.token.value}"
                        is TokenResult.NotConfigured -> "Not set up: ${result.message}"
                        is TokenResult.Failed -> "Failed: ${result.message}"
                    }
                // For sending test pushes: the token is in the log too.
                println("Kmplete sample push token: $token")
            }
        }) { Text("Get token") }
        if (token.isNotEmpty()) SelectionContainer { Text(token, style = MaterialTheme.typography.bodySmall) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(showInForeground, {
                showInForeground = it
                push.showInForeground = it
            })
            Text("  Show notifications while the app is open")
        }
        Text("Received", style = MaterialTheme.typography.titleMedium)
        if (received.isEmpty()) Text("Nothing yet", style = MaterialTheme.typography.bodyMedium)
        received.take(5).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text("Opened from a notification", style = MaterialTheme.typography.titleMedium)
        if (opened.isEmpty()) Text("Nothing yet", style = MaterialTheme.typography.bodyMedium)
        opened.take(5).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

/**
 * On Android, tapping a notification the system showed while the app was in the background or not running
 * hands over only the push's custom data, never its title or body.
 */
private const val OPENED_WITHOUT_CONTENT = "Opened. The push carried no custom data, and the title and body don't come with the tap"

private fun describe(message: PushMessage, whenEmpty: String): String =
    listOfNotNull(message.title, message.body, message.data.takeIf { it.isNotEmpty() }?.toString())
        .joinToString(" · ")
        .ifEmpty { whenEmpty }
