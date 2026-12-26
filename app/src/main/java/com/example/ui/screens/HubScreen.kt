package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DEFAULT_BRANDED_PAGE_URL
import com.example.data.HistoryStats
import com.example.data.ServerState
import com.example.data.SharedLinkEntity
import com.example.data.computeStatus
import com.example.data.formatBytes
import com.example.data.formatCountdown
import com.example.data.isServeable
import com.example.ui.components.CategoryBadgeBox
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.LinkOriginBadge
import com.example.ui.components.MiniKpiTile
import com.example.ui.components.MonospaceUrlStrip
import com.example.ui.components.ObsidianCard
import com.example.ui.components.PulsingLiveDot
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.StatusPill
import com.example.ui.components.TamimBrandAvatar
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IndigoContainer
import com.example.ui.theme.IndigoPulse
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.SkyFile
import com.example.ui.theme.SurfaceLayer1
import com.example.ui.theme.SurfaceLayer2
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletContainer
import com.example.ui.theme.VioletMedia

@Composable
fun HubScreen(
    serverState: ServerState,
    stats: HistoryStats,
    links: List<SharedLinkEntity>,
    nowTick: Long,
    onPickPhotos: () -> Unit,
    onPickVideos: () -> Unit,
    onPickAnyFile: () -> Unit,
    onOpenInstalledApps: () -> Unit,
    onOpenHistory: () -> Unit,
    onCopyLink: (SharedLinkEntity) -> Unit,
    onShareLink: (SharedLinkEntity) -> Unit,
    onShowQr: (SharedLinkEntity) -> Unit,
    onOpenInBrowser: (SharedLinkEntity) -> Unit,
    onOpenDetail: (SharedLinkEntity) -> Unit,
    urlProvider: (SharedLinkEntity) -> String,
    modifier: Modifier = Modifier
) {
    val activeLinks = links.filter { it.isServeable(nowTick) }.take(6)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBase),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // শীর্ষ ব্র্যান্ড হেডার
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TamimBrandAvatar(size = 48.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Tamim Downloader",
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = null,
                                tint = CyanBright,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = "নিজস্ব ডাউনলোড লিংক • যেকোনো নেটওয়ার্কে চলে",
                            style = MaterialTheme.typography.bodySmall,
                            color = CyanBright
                        )
                    }
                }
            }

            // গভীর প্রিমিয়াম হিরো কার্ড
            item {
                LuxuryShareHeroCard(
                    onSelectAnyFile = onPickAnyFile
                )
            }

            // পরিসংখ্যান সারি
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MiniKpiTile(
                        label = "মোট লিংক",
                        value = stats.cloudLinks.toString(),
                        accent = ElectricCyan,
                        modifier = Modifier.weight(1f)
                    )
                    MiniKpiTile(
                        label = "সক্রিয়",
                        value = stats.activeLinks.toString(),
                        accent = EmeraldSoft,
                        modifier = Modifier.weight(1f)
                    )
                    MiniKpiTile(
                        label = "ডাউনলোড",
                        value = stats.totalDownloads.toString(),
                        accent = IndigoPulse,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // দ্রুত শেয়ার গ্রিড
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeaderRow(title = "দ্রুত সিলেক্ট করুন")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickShareTile(
                            title = "ছবি",
                            subtitle = "অরিজিনাল কোয়ালিটি",
                            icon = Icons.Rounded.Image,
                            accent = CyanBright,
                            container = CyanContainer,
                            onClick = onPickPhotos,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_share_photos")
                        )
                        QuickShareTile(
                            title = "ভিডিও",
                            subtitle = "ফুল HD ভিডিও",
                            icon = Icons.Rounded.VideoLibrary,
                            accent = VioletMedia,
                            container = VioletContainer,
                            onClick = onPickVideos,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_share_videos")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickShareTile(
                            title = "ফাইল ও APK",
                            subtitle = "যেকোনো ফাইল/জিপ",
                            icon = Icons.Rounded.FolderOpen,
                            accent = IndigoPulse,
                            container = IndigoContainer,
                            onClick = onPickAnyFile,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_share_files")
                        )
                        QuickShareTile(
                            title = "ইনস্টল অ্যাপ",
                            subtitle = "অ্যাপের APK লিংক",
                            icon = Icons.Rounded.Android,
                            accent = EmeraldSoft,
                            container = EmeraldContainer,
                            onClick = onOpenInstalledApps,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_share_apps")
                        )
                    }
                }
            }

            // সাম্প্রতিক সক্রিয় লিংকসমূহ
            item {
                SectionHeaderRow(
                    title = "সক্রিয় ডাউনলোড লিংক",
                    trailing = {
                        if (links.isNotEmpty()) {
                            TextButton(
                                onClick = onOpenHistory,
                                modifier = Modifier.testTag("hub_view_all_history_button")
                            ) {
                                Text("সব হিস্ট্রি (${links.size})", color = CyanBright)
                            }
                        }
                    }
                )
            }

            if (activeLinks.isEmpty()) {
                item {
                    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyStatePanel(
                            icon = Icons.Rounded.Link,
                            title = "এখনো কোনো লিংক তৈরি হয়নি",
                            subtitle = "যেকোনো ছবি, ভিডিও, APK বা ফাইল সিলেক্ট করলেই সরাসরি আপনার নিজস্ব পেজে ডাউনলোড লিংক তৈরি হয়ে যাবে।",
                            action = {
                                FilledTonalButton(
                                    onClick = onPickAnyFile,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = CyanContainer,
                                        contentColor = CyanBright
                                    ),
                                    modifier = Modifier.testTag("hub_empty_pick_button")
                                ) {
                                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("ফাইল আপলোড করুন")
                                }
                            }
                        )
                    }
                }
            } else {
                items(activeLinks, key = { it.id }) { link ->
                    ActiveLinkPreviewCard(
                        link = link,
                        url = urlProvider(link),
                        nowTick = nowTick,
                        onCopy = { onCopyLink(link) },
                        onShare = { onShareLink(link) },
                        onQr = { onShowQr(link) },
                        onOpenBrowser = { onOpenInBrowser(link) },
                        onOpenDetail = { onOpenDetail(link) }
                    )
                }
            }

            item { Spacer(Modifier.height(84.dp)) }
        }
    }
}

@Composable
private fun LuxuryShareHeroCard(
    onSelectAnyFile: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = SurfaceLayer1,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    ElectricCyan.copy(alpha = 0.65f),
                    IndigoPulse.copy(alpha = 0.55f),
                    HairlineBorder
                )
            )
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(ElectricCyan.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.08f),
                        radius = size.width * 0.68f
                    ),
                    center = Offset(size.width * 0.92f, size.height * 0.08f),
                    radius = size.width * 0.68f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(IndigoPulse.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.06f, size.height * 0.96f),
                        radius = size.width * 0.6f
                    ),
                    center = Offset(size.width * 0.06f, size.height * 0.96f),
                    radius = size.width * 0.6f
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PulsingLiveDot(isLive = true, size = 8.dp)
                        Text(
                            text = "সরাসরি চালু",
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldSoft,
                            maxLines = 1
                        )
                    }

                    Row(
                        modifier = Modifier
                            .widthIn(max = 200.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(CyanContainer.copy(alpha = 0.9f))
                            .border(1.dp, ElectricCyan.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = CyanBright,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = DEFAULT_BRANDED_PAGE_URL.removePrefix("https://"),
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanBright,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "লিংক পাঠান, যে কেউ ডাউনলোড করুক",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Text(
                        text = "ফাইল সিলেক্ট করলেই আপনার নিজের নাম, ছবি ও ডার্ক ডিজাইনের ডাউনলোড লিংক তৈরি হবে — কোনো সেটিংস লাগবে না।",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(ElectricCyan, SkyFile, IndigoPulse)
                            )
                        )
                        .clickable(onClick = onSelectAnyFile)
                        .testTag("hub_primary_upload_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudUpload,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "ফাইল সিলেক্ট করে লিংক তৈরি করুন",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickShareTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    container: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = SurfaceLayer1,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(container.copy(alpha = 0.35f), Color.Transparent)
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(container)
                    .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(23.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ActiveLinkPreviewCard(
    link: SharedLinkEntity,
    url: String,
    nowTick: Long,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onQr: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenDetail: () -> Unit
) {
    ObsidianCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenDetail)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CategoryBadgeBox(category = link.fileCategory(), size = 44.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (link.isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "পিন করা",
                                tint = CyanBright,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = link.displayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${formatBytes(link.sizeBytes)} · ${formatCountdown(link.expiresAt, nowTick)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusPill(status = link.computeStatus(nowTick))
            }

            LinkOriginBadge(isCloudLink = link.isCloudLink, providerLabel = link.hostProvider)

            MonospaceUrlStrip(url = url)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = EmeraldSoft,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${link.downloadCount} বার ওপেন/ডাউনলোড",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCopy) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_link),
                            tint = CyanBright,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onQr) {
                        Icon(
                            imageVector = Icons.Rounded.QrCode2,
                            contentDescription = stringResource(R.string.cd_qr_code),
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onOpenBrowser) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInBrowser,
                            contentDescription = stringResource(R.string.cd_open_browser),
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onShare) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.cd_share_link),
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
