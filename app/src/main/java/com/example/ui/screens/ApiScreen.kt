package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.api.API_CONVERTER_PAGE_URL
import com.example.api.SnippetFormat
import com.example.api.TamimApiEngine
import com.example.data.FileCategory
import com.example.data.SharedLinkEntity
import com.example.ui.components.CategoryBadgeBox
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.MiniKpiTile
import com.example.ui.components.ObsidianCard
import com.example.ui.components.PulsingLiveDot
import com.example.ui.components.SectionHeaderRow
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IndigoPulse
import com.example.ui.theme.IndigoSoft
import com.example.ui.theme.InkOnCyan
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.RoseContainer
import com.example.ui.theme.SurfaceLayer1
import com.example.ui.theme.SurfaceLayer2
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ApiScreen(
    allLinks: List<SharedLinkEntity>,
    globalCounts: Map<Long, Int>,
    counterWorkspace: String,
    isConverting: Boolean,
    convertError: String?,
    onClearError: () -> Unit,
    onConvertLink: (rawUrl: String, title: String, fileName: String, category: FileCategory?) -> Unit,
    onPickFileForPermanentApi: () -> Unit,
    onCopyRawText: (label: String, text: String, successMsg: String) -> Unit,
    onCopySnippet: (SharedLinkEntity, SnippetFormat) -> Unit,
    onOpenDetail: (SharedLinkEntity) -> Unit,
    onOpenInBrowser: (SharedLinkEntity) -> Unit,
    onRefreshGlobalCount: (SharedLinkEntity) -> Unit,
    directUrlProvider: (SharedLinkEntity) -> String,
    autoDownloadUrlProvider: (SharedLinkEntity) -> String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val apiLinks = remember(allLinks) {
        allLinks.filter { it.isApiLink || (it.isCloudLink && it.expiresAt == null) }
    }
    val permanentCount = remember(apiLinks) { apiLinks.count { it.expiresAt == null } }
    val totalLocalHits = remember(apiLinks) { apiLinks.sumOf { it.downloadCount } }

    var urlInput by remember { mutableStateOf("") }
    var titleInput by remember { mutableStateOf("") }
    var fileNameInput by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<FileCategory?>(null) }

    val quickCategories = remember {
        listOf(
            null to "অটো",
            FileCategory.APK to "APK",
            FileCategory.PHOTO to "ছবি",
            FileCategory.VIDEO to "ভিডিও",
            FileCategory.DOCUMENT to "PDF/ফাইল",
            FileCategory.ARCHIVE to "ZIP"
        )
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
            // হেডার
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "পার্মানেন্ট API হাব",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "যেকোনো অ্যাপ বা ওয়েবসাইটের কোডে বসানোর জন্য স্থায়ী ডাউনলোড API লিংক তৈরি করুন।",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // হিরো স্ট্যাটাস কার্ড
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = SurfaceLayer1,
                    border = BorderStroke(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                ElectricCyan.copy(alpha = 0.6f),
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
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                Icon(
                                    imageVector = Icons.Rounded.Api,
                                    contentDescription = null,
                                    tint = CyanBright,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "Tamim Open API v2",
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
                                Text(
                                    text = "ওপেন",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldSoft
                                )
                            }
                        }

                        Text(
                            text = "কোনো API key বা কার্ড লাগবে না। প্রতিটি লিংকে সরাসরি ফাইল URL ও অটো-ডাউনলোড (?dl=1) URL দুটোই পাবেন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onCopyRawText(
                                        "Tamim API Page",
                                        API_CONVERTER_PAGE_URL,
                                        "পাবলিক API কনভার্টার লিংক কপি হয়েছে!"
                                    )
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("api_copy_web_docs_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, tint = CyanBright, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("ওয়েব API কপি", color = CyanBright, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(API_CONVERTER_PAGE_URL)).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("api_open_web_docs_button")
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("ব্রাউজারে খুলুন", color = TextPrimary, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // KPI টাইলস
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MiniKpiTile(
                        label = "মোট API লিংক",
                        value = apiLinks.size.toString(),
                        accent = ElectricCyan,
                        modifier = Modifier.weight(1f)
                    )
                    MiniKpiTile(
                        label = "স্থায়ী লিংক",
                        value = permanentCount.toString(),
                        accent = EmeraldLive,
                        modifier = Modifier.weight(1f)
                    )
                    MiniKpiTile(
                        label = if (counterWorkspace.isNotBlank()) "লোকাল ওপেন" else "ওপেন কাউন্টার",
                        value = totalLocalHits.toString(),
                        accent = IndigoSoft,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ডাইরেক্ট লিংক কনভার্টার ফর্ম
            item {
                ObsidianCard(
                    borderColor = ElectricCyan.copy(alpha = 0.28f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Link, null, tint = CyanBright, modifier = Modifier.size(20.dp))
                            Text(
                                text = "ডাইরেক্ট লিংক কনভার্টার",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = "যেকোনো পাবলিক https:// সরাসরি ডাউনলোড লিংককে স্থায়ী Tamim API লিংকে রূপান্তর করুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = {
                                urlInput = it
                                if (convertError != null) onClearError()
                            },
                            label = { Text("HTTPS ডাইরেক্ট ফাইল লিংক") },
                            placeholder = { Text("https://example.com/app.apk", color = TextMuted) },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val pasted = cb?.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                                        if (pasted.isNotEmpty()) {
                                            urlInput = pasted
                                            onClearError()
                                        }
                                    }
                                ) {
                                    Icon(Icons.Rounded.ContentPaste, contentDescription = "পেস্ট করুন", tint = CyanBright)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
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
                                .testTag("api_converter_url_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = titleInput,
                                onValueChange = { titleInput = it },
                                label = { Text("শিরোনাম (ঐচ্ছিক)") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ElectricCyan,
                                    unfocusedBorderColor = HairlineBorder,
                                    focusedContainerColor = SurfaceLayer2,
                                    unfocusedContainerColor = SurfaceLayer2,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("api_converter_title_input")
                            )
                            OutlinedTextField(
                                value = fileNameInput,
                                onValueChange = { fileNameInput = it },
                                label = { Text("ফাইলের নাম") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ElectricCyan,
                                    unfocusedBorderColor = HairlineBorder,
                                    focusedContainerColor = SurfaceLayer2,
                                    unfocusedContainerColor = SurfaceLayer2,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("api_converter_filename_input")
                            )
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(quickCategories) { (cat, label) ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CyanContainer,
                                        selectedLabelColor = CyanBright
                                    )
                                )
                            }
                        }

                        AnimatedVisibility(visible = convertError != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = RoseContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = convertError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = RoseAlert,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val isValid = TamimApiEngine.validateDirectHttpsUrl(urlInput).isSuccess
                                onConvertLink(urlInput, titleInput, fileNameInput, selectedCategory)
                                if (isValid) {
                                    urlInput = ""
                                    titleInput = ""
                                    fileNameInput = ""
                                    selectedCategory = null
                                }
                            },
                            enabled = !isConverting,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = InkOnCyan
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("api_convert_submit_button")
                        ) {
                            if (isConverting) {
                                CircularProgressIndicator(
                                    color = InkOnCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("তৈরি হচ্ছে...")
                            } else {
                                Icon(Icons.Rounded.Verified, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "স্থায়ী API লিংক তৈরি করুন",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onPickFileForPermanentApi,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("api_upload_file_button")
                        ) {
                            Icon(Icons.Rounded.CloudUpload, null, tint = CyanBright, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("অথবা ফাইল আপলোড করে স্থায়ী API লিংক নিন", color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        Text(
                            text = "নোট: কনভার্ট করা Tamim API লিংকটি নিজে কখনো মেয়াদোত্তীর্ণ হবে না। তবে উৎস সার্ভার অনলাইন থাকা পর্যন্ত আসল ফাইলটি ডাউনলোড হবে।",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }

            // API লিংক তালিকা
            item {
                SectionHeaderRow(
                    title = "সংরক্ষিত API লিংকসমূহ (${apiLinks.size})",
                    trailing = {
                        if (counterWorkspace.isNotBlank()) {
                            Text(
                                text = "গ্লোবাল সিঙ্ক চালু",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSoft
                            )
                        }
                    }
                )
            }

            if (apiLinks.isEmpty()) {
                item {
                    EmptyStatePanel(
                        icon = Icons.Rounded.Code,
                        title = "এখনো কোনো API লিংক নেই",
                        subtitle = "উপরে একটি https:// ডাইরেক্ট লিংক বসিয়ে কনভার্ট করুন অথবা ফোন থেকে স্থায়ী ফাইল আপলোড করুন।"
                    )
                }
            } else {
                items(apiLinks, key = { it.id }) { link ->
                    val directUrl = directUrlProvider(link)
                    val autoDlUrl = autoDownloadUrlProvider(link)
                    val host = remember(directUrl) { TamimApiEngine.extractHost(directUrl) ?: "unknown" }
                    val globalCount = globalCounts[link.id]

                    ObsidianCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDetail(link) }
                            .testTag("api_link_card_${link.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CategoryBadgeBox(link.fileCategory(), size = 44.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = link.displayTitle,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$host · স্থায়ী",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = EmeraldSoft,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                // বাস্তব কাউন্টার ব্যাজ
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = if (globalCount != null) "$globalCount" else "${link.downloadCount}",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = CyanBright
                                        )
                                        Text(
                                            text = if (globalCount != null) "গ্লোবাল" else "ওপেন",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted
                                        )
                                    }
                                    if (counterWorkspace.isNotBlank() && !link.apiSlug.isNullOrBlank()) {
                                        IconButton(onClick = { onRefreshGlobalCount(link) }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = "গ্লোবাল কাউন্টার রিফ্রেশ",
                                                tint = CyanBright,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SurfaceLayer2)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Public, null, tint = CyanBright, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = directUrl,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = CyanBright,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onCopySnippet(link, SnippetFormat.DIRECT_URL) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, tint = CyanBright, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Direct URL", color = CyanBright, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        onCopyRawText(
                                            "Tamim Auto-Download URL",
                                            autoDlUrl,
                                            "অটো-ডাউনলোড (?dl=1) URL কপি হয়েছে!"
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Code, null, tint = TextPrimary, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Auto DL", color = TextPrimary, maxLines = 1)
                                }
                                IconButton(
                                    onClick = { onOpenInBrowser(link) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OpenInBrowser,
                                        contentDescription = "টেস্ট করুন",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(92.dp)) }
        }
    }
}
