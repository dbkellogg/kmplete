package io.github.dbkellogg.kmplete.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.dbkellogg.kmplete.controls.KmpleteTextField
import io.github.dbkellogg.kmplete.controls.TextFieldStyle
import io.github.dbkellogg.kmplete.controls.TextKind

@Composable
internal fun TextFieldsSection() {
    var themed by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    val style = if (themed) TextFieldStyle.Themed else TextFieldStyle.Native

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Text fields", style = MaterialTheme.typography.headlineSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(themed, { themed = it })
            Text("  Themed style")
        }
        KmpleteTextField(name, { name = it }, kind = TextKind.Name, placeholder = "Name", imeAction = ImeAction.Next, style = style)
        KmpleteTextField(email, { email = it }, kind = TextKind.Email, placeholder = "Email", imeAction = ImeAction.Next, style = style)
        KmpleteTextField(password, { password = it }, kind = TextKind.NewPassword, placeholder = "New password", imeAction = ImeAction.Next, style = style)
        // Digits only: an edit with anything else is turned down.
        KmpleteTextField(
            code,
            { if (it.all(Char::isDigit) && it.length <= 6) code = it },
            kind = TextKind.OneTimeCode,
            placeholder = "Code from a text message",
            imeAction = ImeAction.Done,
            style = style,
        )
        // More than one line: grows from 3 to 6 lines, then scrolls. Return adds a line.
        KmpleteTextField(notes, { notes = it }, placeholder = "Notes", style = style, minLines = 3, maxLines = 6)
        // Focus moves between these fields and plain Compose ones, either way.
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("A plain Compose field") }, singleLine = true)
        Text("Name: \"$name\", email: \"$email\", password: ${password.length} characters, code: \"$code\"", style = MaterialTheme.typography.bodyMedium)
    }
}
