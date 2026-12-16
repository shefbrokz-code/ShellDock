@file:OptIn(ExperimentalMaterial3Api::class)

package com.shelldock.app.ui.edit

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelldock.app.data.AuthType
import com.shelldock.app.data.Graph
import com.shelldock.app.data.Host
import com.shelldock.app.data.Protocol
import com.shelldock.app.ssh.SshConnector
import com.shelldock.app.ui.theme.Palette
import java.util.UUID
import kotlin.concurrent.thread

@Composable
fun EditHostScreen(id: String, onDone: () -> Unit) {
    val existing = remember(id) { if (id == "new") null else Graph.repo.get(id) }
    val context = LocalContext.current

    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var address by rememberSaveable { mutableStateOf(existing?.address ?: "") }
    var port by rememberSaveable { mutableStateOf((existing?.port ?: 22).toString()) }
    var username by rememberSaveable { mutableStateOf(existing?.username ?: "root") }
    var password by rememberSaveable { mutableStateOf(existing?.password ?: "") }
    var protocol by rememberSaveable { mutableStateOf(existing?.protocol ?: Protocol.SSH) }
    var authType by rememberSaveable { mutableStateOf(existing?.authType ?: AuthType.PASSWORD) }
    var privateKey by rememberSaveable { mutableStateOf(existing?.privateKey ?: "") }
    var passphrase by rememberSaveable { mutableStateOf(existing?.passphrase ?: "") }
    var startDir by rememberSaveable { mutableStateOf(existing?.startDir ?: "") }
    var color by rememberSaveable { mutableIntStateOf(existing?.color ?: (0..5).random()) }
    var showPassword by remember { mutableStateOf(false) }

    val keyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            }.getOrNull()
            if (text != null && text.contains("PRIVATE KEY")) {
                privateKey = text.trim()
            } else {
                Toast.makeText(context, "Файл не похож на приватный ключ", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val portNum = port.toIntOrNull()
    val valid = address.isNotBlank() && portNum != null && portNum in 1..65535 &&
        (username.isNotBlank() || protocol != Protocol.SSH)

    fun save() {
        Graph.repo.save(
            Host(
                id = existing?.id ?: UUID.randomUUID().toString(),
                name = name.trim(),
                address = address.trim(),
                port = portNum ?: protocol.defaultPort,
                username = username.trim(),
                password = password,
                protocol = protocol,
                authType = if (protocol == Protocol.SSH) authType else AuthType.PASSWORD,
                privateKey = if (protocol == Protocol.SSH && authType == AuthType.KEY) privateKey.trim() else "",
                passphrase = if (protocol == Protocol.SSH && authType == AuthType.KEY) passphrase else "",
                startDir = startDir.trim(),
                color = color,
                lastUsed = existing?.lastUsed ?: 0L,
            )
        )
        onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existing == null) "Новый хост" else "Редактирование") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                },
                actions = {
                    TextButton(onClick = { save() }, enabled = valid) {
                        Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Сохранить")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Label("Протокол")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Protocol.entries.forEachIndexed { i, p ->
                    SegmentedButton(
                        selected = protocol == p,
                        onClick = {
                            if (port == protocol.defaultPort.toString()) port = p.defaultPort.toString()
                            protocol = p
                        },
                        shape = SegmentedButtonDefaults.itemShape(i, Protocol.entries.size),
                    ) { Text(p.label, maxLines = 1) }
                }
            }

            Label("Сервер")
            Field(name, { name = it }, "Название", placeholder = "Мой сервер")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(
                    address, { address = it }, "Адрес или IP",
                    placeholder = "example.com",
                    keyboardType = KeyboardType.Uri,
                    modifier = Modifier.weight(1f),
                )
                Field(
                    port, { v -> port = v.filter { it.isDigit() }.take(5) }, "Порт",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.width(96.dp),
                )
            }
            Field(username, { username = it }, "Пользователь", keyboardType = KeyboardType.Ascii)

            Label("Аутентификация")
            if (protocol == Protocol.SSH) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = authType == AuthType.PASSWORD,
                        onClick = { authType = AuthType.PASSWORD },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("Пароль") }
                    SegmentedButton(
                        selected = authType == AuthType.KEY,
                        onClick = { authType = AuthType.KEY },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("Ключ") }
                }
            }

            if (protocol != Protocol.SSH || authType == AuthType.PASSWORD) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Пароль") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, null)
                        }
                    },
                )
            } else {
                OutlinedTextField(
                    value = privateKey,
                    onValueChange = { privateKey = it },
                    label = { Text("Приватный ключ (OpenSSH / PEM)") },
                    placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(14.dp),
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                )
                OutlinedButton(onClick = { keyPicker.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Импорт ключа из файла")
                }
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Фраза-пароль ключа (если есть)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Пароль (запасной, необязательно)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }

            Label("Дополнительно")
            Field(
                startDir, { startDir = it }, "Начальная папка для файлов",
                placeholder = "по умолчанию — домашняя",
                keyboardType = KeyboardType.Uri,
            )

            Label("Цвет")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Palette.hostColors.forEachIndexed { i, c ->
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(3.dp, if (color == i) Color.White else Color.Transparent, CircleShape)
                            .clickable { color = i },
                    )
                }
            }

            if (existing != null && protocol == Protocol.SSH) {
                TextButton(onClick = {
                    thread { SshConnector.forgetHostKey(existing) }
                    Toast.makeText(context, "Сохранённый ключ хоста сброшен", Toast.LENGTH_SHORT).show()
                }) { Text("Сбросить сохранённый ключ хоста") }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Lock, null, tint = Palette.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Пароли и ключи хранятся только на устройстве и шифруются Android Keystore (AES-256-GCM).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, autoCorrectEnabled = false),
    )
}
