package com.wdjiangdev.delernen.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdjiangdev.delernen.data.srs.MemorizeViewModel
import com.wdjiangdev.delernen.data.sync.SyncEngine
import com.wdjiangdev.delernen.ui.components.CardSurface
import com.wdjiangdev.delernen.ui.theme.DelernenColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 背单词设置页底部的「账号同步」卡片：登录/注册/立即同步/退出。同步完成后刷新背单词页的设置与统计。 */
@Composable
fun AccountSection(vm: MemorizeViewModel) {
    val state by SyncEngine.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.lastSync) {
        if (state.lastSync > 0) vm.refreshFromStore()
    }

    CardSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "☁️ 账号同步",
                style = MaterialTheme.typography.titleMedium,
                color = DelernenColors.Text
            )
            Spacer(Modifier.height(6.dp))
            if (!state.loggedIn) {
                Text(
                    "登录后，背单词进度和加速课「学完」标记会跟账号同步（与网页端同一账号）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = DelernenColors.Text3
                )
                Spacer(Modifier.height(10.dp))
                var registerMode by remember { mutableStateOf(false) }
                var invite by remember { mutableStateOf("") }
                var username by remember { mutableStateOf("") }
                var password by remember { mutableStateOf("") }
                Row {
                    FilterChip(
                        selected = !registerMode,
                        onClick = { registerMode = false },
                        label = { Text("登录") }
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = registerMode,
                        onClick = { registerMode = true },
                        label = { Text("注册") }
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (registerMode) {
                    SyncField("邀请码", invite) { invite = it }
                    Spacer(Modifier.height(8.dp))
                }
                SyncField("用户名", username) { username = it }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码", color = DelernenColors.Text3) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DelernenColors.Accent,
                        unfocusedBorderColor = DelernenColors.Border,
                        focusedTextColor = DelernenColors.Text,
                        unfocusedTextColor = DelernenColors.Text
                    )
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (registerMode) SyncEngine.register(invite.trim(), username.trim(), password)
                        else SyncEngine.login(username.trim(), password)
                    },
                    enabled = !state.busy && username.isNotBlank() && password.isNotBlank() &&
                            (!registerMode || invite.isNotBlank()),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = DelernenColors.Accent)
                ) {
                    Text(if (state.busy) "请稍候…" else if (registerMode) "注册并登录" else "登录")
                }
            } else {
                Text(
                    "已登录：${state.username}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DelernenColors.Text
                )
                if (state.lastSync > 0) {
                    Text(
                        "上次同步：" + SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
                            .format(Date(state.lastSync)),
                        style = MaterialTheme.typography.bodySmall,
                        color = DelernenColors.Text3
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row {
                    Button(
                        onClick = { SyncEngine.syncNow() },
                        enabled = !state.busy,
                        colors = ButtonDefaults.buttonColors(containerColor = DelernenColors.Accent)
                    ) { Text(if (state.busy) "同步中…" else "立即同步") }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton(onClick = { SyncEngine.logout() }, enabled = !state.busy) {
                        Text("退出登录")
                    }
                }
            }
            if (!state.error.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(state.error!!, style = MaterialTheme.typography.bodySmall, color = DelernenColors.Orange)
            } else if (!state.info.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(state.info!!, style = MaterialTheme.typography.bodySmall, color = DelernenColors.Text3)
            }
        }
    }
}

@Composable
private fun SyncField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, color = DelernenColors.Text3) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = DelernenColors.Accent,
            unfocusedBorderColor = DelernenColors.Border,
            focusedTextColor = DelernenColors.Text,
            unfocusedTextColor = DelernenColors.Text
        )
    )
}
