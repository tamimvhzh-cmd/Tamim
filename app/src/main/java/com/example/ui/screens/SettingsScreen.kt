package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DEFAULT_BRANDED_PAGE_URL
import com.example.data.ExpiryPreset
import com.example.data.LinkMode
import com.example.data.ServerSettings
import com.example.data.ServerState
import com.example.data.formatBytes
import com.example.ui.components.ObsidianCard
import com.example.ui.components.PulsingLiveDot
import com.example.ui.components.TamimBrandAvatar
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IndigoPulse
import com.example.ui.theme.InkOnCyan
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceLayer1
import com.example.ui.theme.SurfaceLayer2
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    serverState: ServerState,
    settings: ServerSettings,
    cacheSizeBytes: Long,
    onRefreshCache: () -> Unit,
    onClearCache: () -> Unit,
    onToggleServer: () -> Unit,
    onUpdateDefaultLinkMode: (LinkMode) -> Unit,
    onUpdateDefaultExpiry: (ExpiryPreset) -> Unit,
    onUpdateCompactHistory: (Boolean) -> Unit,
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onSaveCounterApiConfig: (workspace: String, token: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var workspaceInput by remember(settings.counterApiWorkspace) { mutableStateOf(settings.counterApiWorkspace) }
    var tokenInput by remember(settings.counterApiToken) { mutableStateOf(settings.counterApiToken) }

    LaunchedEffect(Unit) {
        onRefreshCache()
    }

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
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "সেটিংস",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "লিংকের ধরন, মেয়াদ, ক্যাশ ও হিস্ট্রি এক্সপোর্ট নিয়ন্ত্রণ করুন।",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // অফিসিয়াল ব্র্যান্ড লিংক কার্ড (সরাসরি কোডে যুক্ত — কোনো সেটআপ লাগে না)
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = SurfaceLayer1,
                    border = BorderStroke(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                ElectricCyan.copy(alpha = 0.55f),
                                IndigoPulse.copy(alpha = 0.4f),
                                HairlineBorder
                            )
                        )
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TamimBrandAvatar(size = 50.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Tamim Downloader",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Verified,
                                        contentDescription = "অফিসিয়াল",
                                        tint = CyanBright,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Text(
                                    text = "অফিসিয়াল ডাউনলোড পেজ সরাসরি যুক্ত",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(EmeraldContainer)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                PulsingLiveDot(isLive = true, size = 6.dp)
                                Text(
                                    text = "চালু",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldSoft
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceLayer2)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = null,
                                tint = CyanBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = DEFAULT_BRANDED_PAGE_URL.removePrefix("https://"),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = CyanBright,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // ডিফল্ট লিংক মোড ও মেয়াদ
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = null, tint = ElectricCyan)
                            Text("ডিফল্ট লিংক মোড", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LinkMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.defaultLinkMode == mode,
                                    onClick = { onUpdateDefaultLinkMode(mode) },
                                    label = { Text(mode.label) },
                                    leadingIcon = {
                                        Icon(
                                            if (mode == LinkMode.PUBLIC_CLOUD) Icons.Rounded.Public else Icons.Rounded.Wifi,
                                            null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CyanContainer,
                                        selectedLabelColor = CyanBright
                                    )
                                )
                            }
                        }

                        HorizontalDivider(color = HairlineBorder)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = EmeraldSoft)
                            Text("ডিফল্ট লিংকের মেয়াদ", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ExpiryPreset.entries) { preset ->
                                FilterChip(
                                    selected = settings.defaultExpiry == preset,
                                    onClick = { onUpdateDefaultExpiry(preset) },
                                    label = { Text(preset.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CyanContainer,
                                        selectedLabelColor = CyanBright
                                    )
                                )
                            }
                        }

                        HorizontalDivider(color = HairlineBorder)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("হিস্ট্রিতে কমপ্যাক্ট ভিউ", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text("এক সাথে বেশি লিংক দেখার জন্য ছোট কার্ড দেখাবে", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            Switch(
                                checked = settings.compactHistory,
                                onCheckedChange = onUpdateCompactHistory,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = InkOnCyan,
                                    checkedTrackColor = ElectricCyan,
                                    uncheckedThumbColor = TextSecondary,
                                    uncheckedTrackColor = SurfaceLayer2
                                ),
                                modifier = Modifier.testTag("settings_compact_switch")
                            )
                        }
                    }
                }
            }

            // ক্যাশ ও এক্সপোর্ট
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column {
                            Text("অ্যাপ ক্যাশ", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(
                                text = "বর্তমানে ব্যবহৃত: ${formatBytes(cacheSizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        OutlinedButton(
                            onClick = onClearCache,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_clear_cache_button")
                        ) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = CyanBright, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("অব্যবহৃত ক্যাশ পরিষ্কার করুন", color = TextPrimary)
                        }

                        HorizontalDivider(color = HairlineBorder)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, tint = CyanBright)
                            Text("হিস্ট্রি এক্সপোর্ট", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onExportJson,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_export_json_button")
                            ) {
                                Icon(Icons.Rounded.Code, contentDescription = null, tint = CyanBright, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("JSON", color = TextPrimary)
                            }
                            OutlinedButton(
                                onClick = onExportCsv,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_export_csv_button")
                            ) {
                                Icon(Icons.Rounded.TableChart, contentDescription = null, tint = EmeraldSoft, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("CSV", color = TextPrimary)
                            }
                        }
                    }
                }
            }

            // ঐচ্ছিক গ্লোবাল কাউন্টার (CounterAPI v2)
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Code, contentDescription = null, tint = CyanBright)
                            Text(
                                text = "গ্লোবাল ডাউনলোড কাউন্টার (ঐচ্ছিক)",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = "ডিফল্টভাবে অ্যাপের লোকাল কাউন্টার চালু আছে। সব ডিভাইসের মোট ডাউনলোড গুনতে চাইলে আপনার ফ্রি CounterAPI v2 ওয়ার্কস্পেস নাম দিন (কোনো কার্ড লাগে না)।",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        OutlinedTextField(
                            value = workspaceInput,
                            onValueChange = { workspaceInput = it },
                            label = { Text("CounterAPI v2 ওয়ার্কস্পেস") },
                            placeholder = { Text("যেমন: tamim-downloads", color = TextMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = HairlineBorder,
                                focusedContainerColor = SurfaceLayer2,
                                unfocusedContainerColor = SurfaceLayer2,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_counter_workspace_input")
                        )
                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = { tokenInput = it },
                            label = { Text("API টোকেন (প্রাইভেট হলে ঐচ্ছিক)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = HairlineBorder,
                                focusedContainerColor = SurfaceLayer2,
                                unfocusedContainerColor = SurfaceLayer2,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_counter_token_input")
                        )
                        Button(
                            onClick = { onSaveCounterApiConfig(workspaceInput, tokenInput) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanContainer,
                                contentColor = CyanBright
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_counter_save_button")
                        ) {
                            Text("কাউন্টার সেটিংস সেভ করুন")
                        }
                    }
                }
            }

            // ঐচ্ছিক অফলাইন Wi-Fi মোড (সহজ ১ বাটনে)
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PulsingLiveDot(isLive = serverState.isRunning, size = 7.dp)
                            Text(
                                text = "অফলাইন Wi-Fi শেয়ার (ঐচ্ছিক)",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = "ইন্টারনেট ছাড়া একই Wi-Fi তে বড় ফাইল পাঠানোর প্রয়োজন হলে চালু করুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        if (serverState.isRunning) {
                            Text(
                                text = serverState.baseUrl(),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = CyanBright
                            )
                        }
                        Button(
                            onClick = onToggleServer,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (serverState.isRunning) SurfaceLayer2 else CyanContainer,
                                contentColor = if (serverState.isRunning) RoseAlert else CyanBright
                            ),
                            border = if (serverState.isRunning) BorderStroke(1.dp, RoseAlert.copy(alpha = 0.4f)) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_server_toggle_button")
                        ) {
                            Icon(
                                if (serverState.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (serverState.isRunning) "Wi-Fi সার্ভার বন্ধ করুন" else "Wi-Fi সার্ভার চালু করুন")
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Tamim Downloader · ভার্সন 2.0",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }

            item { Spacer(Modifier.height(92.dp)) }
        }
    }
}
