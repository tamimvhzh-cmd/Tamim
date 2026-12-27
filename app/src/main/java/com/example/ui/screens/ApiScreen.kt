package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.api.TamimApiEngine
import com.example.data.ApiKeyEntity
import com.example.data.formatTimestamp
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ObsidianCard
import com.example.ui.components.PulsingLiveDot
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IndigoPulse
import com.example.ui.theme.InkOnCyan
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.RoseContainer
import com.example.ui.theme.RoseSoft
import com.example.ui.theme.SurfaceLayer1
import com.example.ui.theme.SurfaceLayer2
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ApiScreen(
    apiKeys: List<ApiKeyEntity>,
    onGenerateApiKey: () -> Unit,
    onToggleApiKey: (ApiKeyEntity) -> Unit,
    onDeleteApiKey: (ApiKeyEntity) -> Unit,
    onCopyRawText: (label: String, text: String, successMsg: String) -> Unit,
    onLogoutAdmin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pendingDeleteKey by remember { mutableStateOf<ApiKeyEntity?>(null) }
    var buildLinkForKey by remember { mutableStateOf<ApiKeyEntity?>(null) }
    var integrationHelpKey by remember { mutableStateOf<ApiKeyEntity?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBase),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // হেডার
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "এডমিন API প্যানেল",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "এক ক্লিকে ডাউনলোড API তৈরি, চালু/বন্ধ বা ডিলিট করুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = onLogoutAdmin,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("api_admin_logout_button")
                    ) {
                        Icon(Icons.Rounded.Logout, contentDescription = "লগআউট", tint = RoseAlert, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("লগআউট", color = RoseAlert, maxLines = 1)
                    }
                }
            }

            // Generate API হিরো কার্ড
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = SurfaceLayer1,
                    border = BorderStroke(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                ElectricCyan.copy(alpha = 0.65f),
                                IndigoPulse.copy(alpha = 0.45f),
                                HairlineBorder
                            )
                        )
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        ElectricCyan.copy(alpha = 0.14f),
                                        IndigoPulse.copy(alpha = 0.12f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.AdminPanelSettings, null, tint = CyanBright, modifier = Modifier.size(22.dp))
                                Text(
                                    text = "Tamim Downloader API",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = TextPrimary
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(EmeraldContainer)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                PulsingLiveDot(isLive = true, size = 6.dp)
                                Text("এডমিন", style = MaterialTheme.typography.labelSmall, color = EmeraldSoft)
                            }
                        }

                        Text(
                            text = "যেকোনো অ্যাপ বা ওয়েবসাইটে API লিংক বসালে Chrome-এ সরাসরি আপনার Tamim Downloader ডাউনলোড স্ক্রিন ও ডাউনলোড বাটন খুলবে।",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        Button(
                            onClick = onGenerateApiKey,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = InkOnCyan
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("generate_api_button")
                        ) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Generate API",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }

            // তৈরি করা API লিংকসমূহ
            if (apiKeys.isEmpty()) {
                item {
                    EmptyStatePanel(
                        icon = Icons.Rounded.Api,
                        title = "এখনো কোনো API তৈরি হয়নি",
                        subtitle = "উপরের Generate API বাটনে ক্লিক করলেই আপনার প্রথম স্থায়ী API লিংক তৈরি ও কপি হয়ে যাবে।"
                    )
                }
            } else {
                items(apiKeys, key = { it.id }) { key ->
                    val apiUrl = remember(key.apiKey) { TamimApiEngine.buildApiEndpointUrl(key.apiKey) }
                    ObsidianCard(
                        borderColor = if (key.isEnabled) ElectricCyan.copy(alpha = 0.35f) else HairlineBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("api_key_card_${key.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = key.label,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = TextPrimary
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(if (key.isEnabled) EmeraldContainer else RoseContainer)
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = if (key.isEnabled) "চালু" else "বন্ধ",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (key.isEnabled) EmeraldSoft else RoseSoft
                                            )
                                        }
                                    }
                                    Text(
                                        text = formatTimestamp(key.createdAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )
                                }

                                Switch(
                                    checked = key.isEnabled,
                                    onCheckedChange = { onToggleApiKey(key) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = InkOnCyan,
                                        checkedTrackColor = ElectricCyan,
                                        uncheckedThumbColor = TextSecondary,
                                        uncheckedTrackColor = SurfaceLayer2
                                    ),
                                    modifier = Modifier.testTag("api_key_switch_${key.id}")
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceLayer2)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = apiUrl,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = if (key.isEnabled) CyanBright else TextMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        onCopyRawText("Tamim API", apiUrl, "API লিংক কপি হয়েছে!")
                                    },
                                    enabled = key.isEnabled,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CyanContainer,
                                        contentColor = CyanBright
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("api_key_copy_${key.id}")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("কপি", maxLines = 1)
                                }

                                OutlinedButton(
                                    onClick = { integrationHelpKey = key },
                                    enabled = key.isEnabled,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("api_key_guide_${key.id}")
                                ) {
                                    Icon(Icons.Rounded.Link, null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("অ্যাপে বসান", color = TextPrimary, maxLines = 1)
                                }

                                IconButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(apiUrl)).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                        }
                                    },
                                    enabled = key.isEnabled
                                ) {
                                    Icon(
                                        Icons.Rounded.OpenInBrowser,
                                        contentDescription = "টেস্ট করুন",
                                        tint = if (key.isEnabled) CyanBright else TextMuted
                                    )
                                }

                                IconButton(
                                    onClick = { pendingDeleteKey = key },
                                    modifier = Modifier.testTag("api_key_delete_${key.id}")
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "ডিলিট করুন",
                                        tint = RoseAlert
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "নোট: যেকোনো ছবি/APK/ফাইল লিংকের জন্য URL-এর শেষে &url=ফাইলের_লিংক যোগ করুন—ক্রোমে সরাসরি আপনার Tamim ডাউনলোড স্ক্রিন খুলবে। বন্ধ/ডিলিট করলে অ্যাপের ভেতরে সাথে সাথে নিষ্ক্রিয় হবে।",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            item { Spacer(Modifier.height(92.dp)) }
        }
    }

    // ডিলিট কনফার্মেশন
    pendingDeleteKey?.let { key ->
        AlertDialog(
            onDismissRequest = { pendingDeleteKey = null },
            containerColor = SurfaceLayer2,
            title = { Text("${key.label} ডিলিট করবেন?", color = TextPrimary) },
            text = {
                Text(
                    text = "ডিলিট করলে এই API লিংকটি তালিকা থেকে স্থায়ীভাবে মুছে যাবে।",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteApiKey(key)
                        pendingDeleteKey = null
                    }
                ) {
                    Text("ডিলিট", color = RoseAlert)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteKey = null }) {
                    Text("বাতিল", color = TextSecondary)
                }
            }
        )
    }

    // যেকোনো ফাইল URL দিয়ে সরাসরি Tamim ডাউনলোড লিংক তৈরি ডায়ালগ
    buildLinkForKey?.let { key ->
        var fileUrl by remember { mutableStateOf("") }
        var fileName by remember { mutableStateOf("") }
        var errMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { buildLinkForKey = null },
            containerColor = SurfaceLayer2,
            title = { Text("ডাউনলোড লিংক তৈরি করুন", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "ছবি, ভিডিও, APK বা যেকোনো ফাইলের https:// লিংক দিন—ক্রোমে শুধু ডাউনলোড বাটনসহ আপনার পেজ খুলবে।",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = fileUrl,
                        onValueChange = { fileUrl = it; errMsg = null },
                        label = { Text("ফাইলের https:// লিংক") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = HairlineBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("নাম (ঐচ্ছিক)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = HairlineBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                    errMsg?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = RoseAlert)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val valid = TamimApiEngine.validateDirectHttpsUrl(fileUrl)
                        if (valid.isFailure) {
                            errMsg = valid.exceptionOrNull()?.localizedMessage ?: "সঠিক https:// লিংক দিন।"
                            return@TextButton
                        }
                        val ready = TamimApiEngine.buildApiDownloadUrl(
                            apiKey = key.apiKey,
                            directFileUrl = valid.getOrThrow().url,
                            title = fileName
                        )
                        onCopyRawText("Tamim Download API", ready, "ডাউনলোড API লিংক কপি হয়েছে!")
                        buildLinkForKey = null
                    }
                ) {
                    Text("কপি করুন", color = ElectricCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { buildLinkForKey = null }) {
                    Text("বন্ধ", color = TextSecondary)
                }
            }
        )
    }

    // অন্য অ্যাপে (WebView / Chrome) ফাইল পাস করার রেডিমেড কোড কপি ডায়ালগ
    integrationHelpKey?.let { key ->
        val apiUrl = TamimApiEngine.buildApiEndpointUrl(key.apiKey)
        val guidePrompt = """
Tamim Downloader API লিংক: $apiUrl

১) অনলাইন ফাইল (HTTPS) হলে এইভাবে ওপেন করুন:
$apiUrl&url=DIRECT_HTTPS_FILE_URL&name=FILE_NAME

২) ফোনের লোকাল/এডিট করা ছবি বা ফাইল (WebView) হলে api.html লোড হওয়ার পর এই JS রান করুন:
window.TamimDownloader.setFile({
  dataUrl: "data:image/jpeg;base64,BASE64_DATA",
  name: "TAMIM_AI.jpg",
  mime: "image/jpeg",
  size: FILE_SIZE_BYTES
});
        """.trimIndent()

        AlertDialog(
            onDismissRequest = { integrationHelpKey = null },
            containerColor = SurfaceLayer2,
            title = { Text("অন্য অ্যাপে বসানোর নিয়ম", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "শুধু API লিংক দিলে পেজ জানে না কোন ফাইল ডাউনলোড করবে। নিচের নিয়ম/কোডটি আপনার অন্য অ্যাপে বসান—ডাউনলোড বাটন সাথে সাথে কাজ করবে।",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianBase,
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = guidePrompt,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = CyanBright,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    TextButton(
                        onClick = {
                            integrationHelpKey = null
                            buildLinkForKey = key
                        }
                    ) {
                        Text("সরাসরি ফাইল লিংক র‍্যাপ করুন", color = EmeraldSoft)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCopyRawText("Tamim API Guide", guidePrompt, "অ্যাপে বসানোর কোড কপি হয়েছে!")
                        integrationHelpKey = null
                    }
                ) {
                    Text("কোড কপি", color = ElectricCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { integrationHelpKey = null }) {
                    Text("বন্ধ", color = TextSecondary)
                }
            }
        )
    }
}
