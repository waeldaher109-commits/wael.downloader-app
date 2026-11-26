package wael.downloader.ui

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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import wael.downloader.R
import wael.downloader.data.DownloadJob
import wael.downloader.data.JobStatus
import wael.downloader.data.MediaKind
import wael.downloader.ui.components.EmptyState
import wael.downloader.ui.components.GlassSurface
import wael.downloader.ui.components.NovaProgress
import wael.downloader.ui.theme.Cyan
import wael.downloader.ui.theme.Danger
import wael.downloader.ui.theme.Success
import wael.downloader.ui.theme.TextPrimary
import wael.downloader.ui.theme.TextSecondary
import wael.downloader.util.Formatters

@Composable
fun DownloadsScreen(vm: NovaViewModel) {
    val jobs by vm.jobs.collectAsStateWithLifecycle()
    val active = jobs.count { it.isActive }
    val completed = jobs.count { it.status == JobStatus.COMPLETED }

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
                    stringResource(R.string.downloads_title),
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    when {
                        active > 0 -> stringResource(R.string.downloads_active, active)
                        completed > 0 -> stringResource(R.string.downloads_completed_count, completed)
                        else -> stringResource(R.string.downloads_idle)
                    },
                    color = TextSecondary,
                    fontSize = 11.5.sp
                )
            }
            if (jobs.any { it.isFinished }) {
                Text(
                    stringResource(R.string.action_clear_finished),
                    color = Cyan,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { vm.clearFinished() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }

        if (jobs.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Download,
                title = stringResource(R.string.empty_downloads_title),
                subtitle = stringResource(R.string.empty_downloads_sub)
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 110.dp)
            ) {
                items(jobs, key = { it.id }) { job ->
                    JobCard(
                        job = job,
                        onCancel = { vm.cancelDownload(job.id) },
                        onPause = { vm.pauseDownload(job.id) },
                        onResume = { vm.resumeDownload(job.id) },
                        onRetry = { vm.retryDownload(job) },
                        onOpen = { vm.openDownloaded(job) }
                    )
                }
            }
        }
    }
}

@Composable
private fun JobCard(
    job: DownloadJob,
    onCancel: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onOpen: () -> Unit
) {
    GlassSurface(
        modifier = Modifier.clickable(enabled = job.status == JobStatus.COMPLETED) { onOpen() },
        contentPadding = PaddingValues(14.dp),
        corner = 22.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x10FFFFFF)),
                contentAlignment = Alignment.Center
            ) {
                if (!job.thumbnail.isNullOrBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(job.thumbnail)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        if (job.kind == MediaKind.VIDEO) Icons.Rounded.Movie else Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = Cyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    job.title,
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    statusText(job),
                    color = statusColor(job),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(8.dp))

            when {
                job.isActive -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CircleAction(Icons.Rounded.Pause, stringResource(R.string.action_pause), Cyan, onPause)
                    CircleAction(Icons.Rounded.Close, stringResource(R.string.action_cancel), TextSecondary, onCancel)
                }

                job.isPaused -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CircleAction(Icons.Rounded.PlayArrow, stringResource(R.string.action_resume), Cyan, onResume)
                    CircleAction(Icons.Rounded.Close, stringResource(R.string.action_cancel), TextSecondary, onCancel)
                }

                job.status == JobStatus.COMPLETED -> Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = Success,
                    modifier = Modifier.size(22.dp)
                )

                job.status == JobStatus.FAILED -> Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = Danger,
                    modifier = Modifier.size(22.dp)
                )

                else -> Icon(
                    Icons.Rounded.Close,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (job.isActive || job.isPaused) {
            Spacer(Modifier.height(12.dp))
            NovaProgress(job.progress / 100f)
            Spacer(Modifier.height(7.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${job.progress.toInt()}%",
                    color = TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                if (job.expectedSize > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        sizeText(job),
                        color = TextSecondary,
                        fontSize = 10.5.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    buildString {
                        job.speed?.let { append(it) }
                        val eta = Formatters.formatEta(LocalContext.current, job.etaSeconds)
                        if (eta.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(eta)
                        }
                        if (isEmpty()) append(qualityText(job.qualityLabel))
                    },
                    color = TextSecondary,
                    fontSize = 10.5.sp
                )
            }
        }

        if (job.status == JobStatus.COMPLETED && job.expectedSize > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                sizeText(job),
                color = TextSecondary,
                fontSize = 10.5.sp
            )
        }

        if (job.status == JobStatus.FAILED && !job.error.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(job.error!!, color = Danger, fontSize = 10.5.sp, lineHeight = 16.sp)
            Spacer(Modifier.height(8.dp))
            val context = LocalContext.current
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillAction(stringResource(R.string.action_retry), Cyan, onRetry)
                job.errorRaw?.let { raw ->
                    PillAction(stringResource(R.string.action_copy_error), TextSecondary) {
                        val clipboard = context.getSystemService(
                            android.content.Context.CLIPBOARD_SERVICE
                        ) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(
                            android.content.ClipData.newPlainText("wael-error", raw)
                        )
                        Toast.makeText(
                            context,
                            context.getString(R.string.copy_error_done),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }
}

@Composable
private fun sizeText(job: DownloadJob): String {
    val context = LocalContext.current
    val total = Formatters.formatBytes(context, job.expectedSize)
    return if (job.status == JobStatus.COMPLETED) {
        stringResource(R.string.size_approx, Formatters.formatBytes(context, job.downloadedBytes))
    } else {
        stringResource(
            R.string.size_progress,
            Formatters.formatBytes(context, job.downloadedBytes),
            total
        )
    }
}

@Composable
private fun CircleAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x14FFFFFF))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun PillAction(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x14FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

@Composable
private fun statusText(job: DownloadJob): String = when (job.status) {
    JobStatus.QUEUED -> stringResource(R.string.status_queued)
    JobStatus.PREPARING -> stringResource(R.string.status_preparing)
    JobStatus.DOWNLOADING -> stringResource(R.string.status_downloading, qualityText(job.qualityLabel))
    JobStatus.PROCESSING -> stringResource(R.string.status_processing)
    JobStatus.PAUSED -> stringResource(R.string.status_paused)
    JobStatus.COMPLETED -> stringResource(
        R.string.status_completed,
        job.fileName ?: qualityText(job.qualityLabel)
    )

    JobStatus.FAILED -> stringResource(R.string.status_failed)
    JobStatus.CANCELED -> stringResource(R.string.status_canceled)
}

/** يعرض "الأفضل" بلغة التطبيق بدل النص المخزَّن. */
@Composable
private fun qualityText(label: String): String =
    if (label == "الأفضل") stringResource(R.string.quality_best) else label

private fun statusColor(job: DownloadJob): Color = when (job.status) {
    JobStatus.COMPLETED -> Success
    JobStatus.FAILED -> Danger
    JobStatus.CANCELED -> TextSecondary
    JobStatus.PAUSED -> TextSecondary
    else -> Cyan
}
