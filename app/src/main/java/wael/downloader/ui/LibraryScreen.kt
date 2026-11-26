package wael.downloader.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.res.stringResource
import wael.downloader.R
import wael.downloader.data.LibraryItem
import wael.downloader.data.MediaKind
import wael.downloader.ui.components.EmptyState
import wael.downloader.ui.components.GlassSurface
import wael.downloader.ui.theme.Cyan
import wael.downloader.ui.theme.Danger
import wael.downloader.ui.theme.TextPrimary
import wael.downloader.ui.theme.TextSecondary
import wael.downloader.util.Formatters

@Composable
fun LibraryScreen(vm: NovaViewModel) {
    val items by vm.library.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.library_title),
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    if (items.isEmpty()) {
                        stringResource(R.string.library_sub_empty)
                    } else {
                        stringResource(R.string.library_sub_count, items.size)
                    },
                    color = TextSecondary,
                    fontSize = 11.5.sp
                )
            }
            if (items.isNotEmpty()) {
                Text(
                    stringResource(R.string.action_clear_history),
                    color = Cyan,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { vm.clearLibrary() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }

        if (items.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.LibraryMusic,
                title = stringResource(R.string.empty_library_title),
                subtitle = stringResource(R.string.empty_library_sub)
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 110.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    LibraryCard(
                        item = item,
                        onOpen = { openFile(context, item) },
                        onShare = { shareFile(context, item) },
                        onExtractMp3 = { vm.convertLibraryItemToMp3(item) },
                        onDelete = { vm.removeLibraryItem(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryCard(
    item: LibraryItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onExtractMp3: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    GlassSurface(contentPadding = PaddingValues(10.dp), corner = 22.dp) {
        Row(
            Modifier.clickable(onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x10FFFFFF)),
                contentAlignment = Alignment.Center
            ) {
                if (!item.thumbnail.isNullOrBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(item.thumbnail)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        if (item.kind == MediaKind.VIDEO) Icons.Rounded.Movie else Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        tint = Cyan,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append(qualityText(item.qualityLabel))
                        if (item.sizeBytes > 0) {
                            append(" · ").append(Formatters.formatBytes(context, item.sizeBytes))
                        }
                        val duration = Formatters.formatDuration(item.durationSeconds)
                        if (duration.isNotBlank()) append(" · ").append(duration)
                        append(" · ").append(Formatters.timeAgo(context, item.addedAt))
                    },
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction(
                Icons.Rounded.PlayArrow,
                stringResource(R.string.action_open),
                Cyan,
                Modifier.weight(1f),
                onOpen
            )
            if (item.kind == MediaKind.VIDEO) {
                SmallAction(
                    Icons.Rounded.GraphicEq,
                    stringResource(R.string.action_extract_mp3),
                    Cyan,
                    Modifier.weight(1f),
                    onExtractMp3
                )
            }
            SmallAction(
                Icons.Rounded.Share,
                stringResource(R.string.action_share),
                TextSecondary,
                Modifier.weight(1f),
                onShare
            )
            SmallAction(
                Icons.Rounded.DeleteOutline,
                stringResource(R.string.action_delete),
                Danger,
                Modifier.weight(1f),
                onDelete
            )
        }
    }
}

@Composable
private fun SmallAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x0DFFFFFF))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

private fun openFile(context: Context, item: LibraryItem) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(Uri.parse(item.uri), item.kind.mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, R.string.open_failed, Toast.LENGTH_SHORT).show()
    }
}

/** يعرض "الأفضل" بلغة التطبيق بدل النص المخزَّن. */
@Composable
private fun qualityText(label: String): String =
    if (label == "الأفضل") stringResource(R.string.quality_best) else label

private fun shareFile(context: Context, item: LibraryItem) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = item.kind.mime
        putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_file_title))) }
        .onFailure {
            Toast.makeText(context, R.string.share_failed, Toast.LENGTH_SHORT).show()
        }
}
