package com.mistake.analyzer.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mistake.analyzer.R
import com.mistake.analyzer.data.AiSettings
import com.mistake.analyzer.data.Provider
import com.mistake.analyzer.ui.MistakeViewModel
import com.mistake.analyzer.ui.components.IosFilterChip
import com.mistake.analyzer.ui.components.SectionCard
import com.mistake.analyzer.ui.components.iosFieldColors
import com.mistake.analyzer.util.BackupService

/** AI 服务配置页。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: MistakeViewModel,
    onBack: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenAbout: () -> Unit = {}
) {
    val settings = remember { viewModel.aiSettings }
    val aiRunning by viewModel.aiRunning.collectAsStateWithLifecycle()
    val aiStatus by viewModel.aiStatus.collectAsStateWithLifecycle()
    val aiError by viewModel.aiError.collectAsStateWithLifecycle()

    var providerId by remember { mutableStateOf(settings.providerId) }
    var baseUrl by remember { mutableStateOf(settings.baseUrl) }
    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var model by remember { mutableStateOf(settings.model) }
    var vision by remember { mutableStateOf(settings.visionEnabled) }
    var questionCount by remember { mutableStateOf(settings.questionCount) }
    var keyVisible by remember { mutableStateOf(false) }
    var testMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val backupRunning by viewModel.backupRunning.collectAsStateWithLifecycle()
    var backupMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportBackup(uri) { ok, message -> backupMessage = ok to message }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importBackup(uri) { ok, message -> backupMessage = ok to message }
        }
    }

    val provider = Provider.fromId(providerId)

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = { Text("AI 设置", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "返回"
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionCard(title = "服务商", iconRes = R.drawable.ic_ai) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Provider.entries.forEach { item ->
                        IosFilterChip(
                            label = item.label,
                            selected = providerId == item.id,
                            onClick = {
                                providerId = item.id
                                settings.applyProvider(item)
                                baseUrl = settings.baseUrl
                                model = settings.model
                                vision = settings.visionEnabled
                                testMessage = null
                            }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = provider.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionCard(title = "接口配置", iconRes = R.drawable.ic_settings) {
                TextField(
                    shape = MaterialTheme.shapes.small,
                    colors = iosFieldColors(),
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        settings.baseUrl = it
                        testMessage = null
                    },
                    label = { Text("Base URL") },
                    placeholder = { Text("https://api.deepseek.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(12.dp))
                TextField(
                    shape = MaterialTheme.shapes.small,
                    colors = iosFieldColors(),
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        settings.apiKey = it
                        testMessage = null
                    },
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = if (keyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        TextButton(onClick = { keyVisible = !keyVisible }) {
                            Text(if (keyVisible) "隐藏" else "显示")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(12.dp))
                TextField(
                    shape = MaterialTheme.shapes.small,
                    colors = iosFieldColors(),
                    value = model,
                    onValueChange = {
                        model = it
                        settings.model = it
                        testMessage = null
                    },
                    label = { Text("模型名") },
                    placeholder = { Text("deepseek-flash") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "API Key 只保存在本机应用私有目录，除发送给你自己配置的服务商外不会外传。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionCard(title = "功能开关", iconRes = R.drawable.ic_lightbulb) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("识别图片中的题目", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = "关闭后只发送文字，适用于不支持图片输入的模型",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = vision,
                        onCheckedChange = {
                            vision = it
                            settings.visionEnabled = it
                        }
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text("每次生成的相似题数量", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (AiSettings.MIN_QUESTION_COUNT..AiSettings.MAX_QUESTION_COUNT).forEach { count ->
                        IosFilterChip(
                            label = "$count 道",
                            selected = questionCount == count,
                            onClick = {
                                questionCount = count
                                settings.questionCount = count
                            }
                        )
                    }
                }
            }

            SectionCard(title = "连接测试", iconRes = R.drawable.ic_refresh) {
                Button(
                    onClick = {
                        testMessage = null
                        viewModel.testAiConnection { ok, message -> testMessage = ok to message }
                    },
                    enabled = !aiRunning && apiKey.isNotBlank() && baseUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (aiRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(aiStatus.ifBlank { "测试中…" })
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("测试连接")
                    }
                }

                testMessage?.let { (ok, message) ->
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = if (ok) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (ok) "连接成功：$message" else message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (ok) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            SectionCard(title = "数据管理", iconRes = R.drawable.ic_book) {
                SettingsRow(
                    title = "回收站",
                    subtitle = "删除的错题会先放在这里，可以恢复或彻底删除",
                    onClick = onOpenTrash
                )

                Spacer(Modifier.height(14.dp))
                SettingsRow(
                    title = "导出备份",
                    subtitle = "把错题与图片打包成一个 zip，保存到你自己选的位置",
                    enabled = !backupRunning,
                    onClick = { exportLauncher.launch(BackupService.suggestedFileName()) }
                )

                Spacer(Modifier.height(14.dp))
                SettingsRow(
                    title = "从备份导入",
                    subtitle = "从之前导出的 zip 恢复；导入的记录会追加，不覆盖现有错题",
                    enabled = !backupRunning,
                    onClick = {
                        importLauncher.launch(
                            arrayOf("application/zip", "application/octet-stream", "*/*")
                        )
                    }
                )

                if (backupRunning) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "正在处理备份…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                backupMessage?.let { (ok, message) ->
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        color = if (ok) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (ok) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            SectionCard(title = "关于隐私", iconRes = R.drawable.ic_book) {
                Text(
                    text = "· API Key 只保存在本机，不会上传到除你配置的服务商之外的任何地方。\n" +
                        "· 使用 AI 功能时，题目文字与图片会发送到该服务商，请确认其隐私政策。\n" +
                        "· 错题数据本身始终保存在本机数据库，应用除网络访问外不申请任何权限。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionCard(title = "关于本应用", iconRes = R.drawable.ic_lightbulb) {
                SettingsRow(
                    title = "关于错题分析",
                    subtitle = "版本信息、功能简介、开发者与开源组件",
                    onClick = onOpenAbout
                )
            }
        }
    }

    val error = aiError
    if (error != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissAiError() },
            title = { Text("AI 调用失败") },
            text = { Text(error) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissAiError() }) { Text("知道了") }
            }
        )
    }
}

/** 设置页里的一行可点条目。 */
@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = "›",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
