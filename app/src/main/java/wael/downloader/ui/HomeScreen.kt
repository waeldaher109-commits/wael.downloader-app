package wael.downloader.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.res.stringResource
import wael.downloader.R
import wael.downloader.data.AnalyzedMedia
import wael.downloader.data.AudioQualities
import wael.downloader.data.EngineState
import wael.downloader.data.MediaKind
import wael.downloader.data.SubtitleLanguages
import wael.downloader.data.VideoQualities
import wael.downloader.util.LanguageManager
import wael.downloader.ui.components.GlassSurface
import wael.downloader.ui.components.GradientButton
import wael.downloader.ui.components.QualityChip
import wael.downloader.ui.components.SectionLabel
import wael.downloader.ui.components.SegmentedRow
import wael.downloader.ui.theme.Cyan
import wael.downloader.ui.theme.Danger
import wael.downloader.ui.theme.NovaGradient
import wael.downloader.ui.theme.NovaGradientWarm
import wael.downloader.ui.theme.SurfaceTwo
import wael.downloader.ui.theme.Tajawal
import wael.downloader.ui.theme.TextPrimary
import wael.downloader.ui.theme.TextSecondary
import wael.downloader.ui.theme.Violet
import wael.downloader.util.Formatters

@Composable
fun HomeScreen(
    vm: NovaViewModel,
    onGoDownloads: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val engine by vm.engine.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        if (vm.updateInfo != null) {
            UpdateBanner(vm)
            Spacer(Modifier.height(12.dp))
        }
        HeroHeadline()
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.home_tagline),
            color = TextSecondary,
            fontSize = 12.5.sp,
            lineHeight = 20.sp
        )

        if (engine is EngineState.Initializing) {
            Spacer(Modifier.height(12.dp))
            EngineNotice(
                text = stringResource(R.string.home_engine_preparing),
                color = Cyan,
                actionLabel = null,
                onAction = {}
            )
        }
        if (engine is EngineState.Failed) {
            Spacer(Modifier.height(12.dp))
            EngineNotice(
                text = (engine as EngineState.Failed).message,
                color = Danger,
                actionLabel = stringResource(R.string.action_retry),
                onAction = { vm.retryEngine() }
            )
        }

        Spacer(Modifier.height(18.dp))
        LinkCard(vm, clipboard, engine is EngineState.Ready)
        Spacer(Modifier.height(14.dp))
        TypeCard(vm)
        Spacer(Modifier.height(16.dp))
        QualityBlock(vm)
        if (vm.kind == MediaKind.VIDEO) {
            Spacer(Modifier.height(16.dp))
            SubtitleBlock(vm)
        }
        Spacer(Modifier.height(16.dp))

        AnimatedContent(
            targetState = vm.metaState,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
            label = "meta"
        ) { state ->
            when (state) {
                is MetaState.Loading -> SkeletonCard(vm) { onGoDownloads() }
                is MetaState.Ready -> MetaCard(state.media, vm) { onGoDownloads() }
                is MetaState.Error -> ErrorCard(state.message) { vm.analyze() }
                MetaState.Idle -> Spacer(Modifier.height(2.dp))
            }
        }

        Spacer(Modifier.height(22.dp))
        ConvertToolCard(vm)
        Spacer(Modifier.height(16.dp))
        FeatureRow()
        Spacer(Modifier.height(16.dp))
        ShareHint()
        Spacer(Modifier.height(110.dp))
    }
}

@Composable
private fun UpdateBanner(vm: NovaViewModel) {
    val info = vm.updateInfo ?: return
    GlassSurface(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Download, null, tint = Cyan, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.update_title, info.versionName),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.update_sub),
                    color = TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GradientButton(
                text = if (vm.installingUpdate) stringResource(R.string.update_installing)
                       else stringResource(R.string.update_now),
                icon = Icons.Rounded.Download,
                modifier = Modifier.weight(1f),
                enabled = !vm.installingUpdate,
                onClick = { vm.openUpdate() }
            )
            Box(
                Modifier
                    .height(54.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0x14FFFFFF))
                    .clickable { vm.dismissUpdate() }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.update_later),
                    color = TextSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun HeroHeadline() {
    val boldOne = stringResource(R.string.hero_bold_1)
    val restOne = stringResource(R.string.hero_rest_1)
    val boldTwo = stringResource(R.string.hero_bold_2)
    val restTwo = stringResource(R.string.hero_rest_2)
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(brush = NovaGradient, fontWeight = FontWeight.ExtraBold)) {
                append(boldOne)
            }
            append(restOne)
            withStyle(SpanStyle(brush = NovaGradientWarm, fontWeight = FontWeight.ExtraBold)) {
                append(boldTwo)
            }
            append(restTwo)
        },
        fontSize = 29.sp,
        lineHeight = 41.sp,
        fontWeight = FontWeight.ExtraBold,
        color = TextPrimary,
        fontFamily = Tajawal
    )
}

@Composable
private fun LinkCard(vm: NovaViewModel, clipboard: ClipboardManager, engineReady: Boolean) {
    val loading = vm.metaState is MetaState.Loading

    GlassSurface(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x14FFFFFF)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Link, null, tint = Violet, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = vm.link,
                onValueChange = vm::updateLink,
                singleLine = true,
                textStyle = TextStyle(color = TextPrimary, fontSize = 13.5.sp, fontFamily = Tajawal),
                cursorBrush = SolidColor(Violet),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go
                ),
                keyboardActions = KeyboardActions(onGo = { vm.analyze() }),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (vm.link.isEmpty()) {
                            Text(
                                stringResource(R.string.home_link_hint),
                                color = TextSecondary.copy(alpha = 0.75f),
                                fontSize = 13.sp
                            )
                        }
                        inner()
                    }
                }
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0x1AFFFFFF))
                    .clickable {
                        val raw = clipboard.getText()?.text
                        val url = Formatters.extractUrl(raw) ?: raw
                        if (!url.isNullOrBlank()) vm.updateLink(url.trim())
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.ContentPaste,
                    contentDescription = stringResource(R.string.action_paste),
                    tint = TextPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        GradientButton(
            text = if (loading) {
                stringResource(R.string.home_analyzing)
            } else {
                stringResource(R.string.home_analyze)
            },
            icon = Icons.Rounded.Search,
            loading = loading,
            enabled = vm.link.isNotBlank() && engineReady,
            modifier = Modifier.fillMaxWidth(),
            onClick = { vm.analyze() }
        )
    }
}

@Composable
private fun TypeCard(vm: NovaViewModel) {
    GlassSurface(contentPadding = PaddingValues(12.dp)) {
        SegmentedRow(
            options = listOf(
                MediaKind.VIDEO to stringResource(R.string.kind_video),
                MediaKind.AUDIO to stringResource(R.string.kind_audio)
            ),
            selected = vm.kind,
            onSelect = vm::selectKind
        )
    }
}

@Composable
private fun QualityBlock(vm: NovaViewModel) {
    val isVideo = vm.kind == MediaKind.VIDEO
    Column {
        SectionLabel(
            text = if (isVideo) {
                stringResource(R.string.quality_video_title)
            } else {
                stringResource(R.string.quality_audio_title)
            },
            icon = if (isVideo) Icons.Rounded.Movie else Icons.Rounded.GraphicEq,
            trailing = if (isVideo) "MP4 · H.264" else "MP3"
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 1.dp)
        ) {
            val options = if (isVideo) VideoQualities else AudioQualities
            val selected = if (isVideo) vm.videoHeight else vm.audioKbps
            items(options) { option ->
                QualityChip(
                    label = if (option.first == 0) {
                        stringResource(R.string.quality_best)
                    } else {
                        option.second
                    },
                    selected = option.first == selected,
                    onClick = {
                        if (isVideo) vm.setVideoQuality(option.first) else vm.setAudioQuality(option.first)
                    }
                )
            }
        }
    }
}

@Composable
private fun MetaCard(media: AnalyzedMedia, vm: NovaViewModel, onStarted: () -> Unit) {
    GlassSurface(contentPadding = PaddingValues(12.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceTwo)
        ) {
            if (!media.thumbnail.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(media.thumbnail)
                        .crossfade(true)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(34.dp)
                )
            }

            val duration = Formatters.formatDuration(media.durationSeconds)
            if (duration.isNotBlank()) {
                Text(
                    duration,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            media.title,
            color = TextPrimary,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 21.sp
        )
        val subtitle = listOfNotNull(media.site, media.uploader).joinToString(" · ")
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                color = TextSecondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // المدة + الحجم المتوقع حسب الجودة المختارة
        val context = LocalContext.current
        val duration = Formatters.formatDuration(media.durationSeconds)
        val size = if (media.sizeBytes > 0) {
            Formatters.formatBytes(context, media.sizeBytes)
        } else {
            ""
        }
        val facts = listOfNotNull(
            size.takeIf { it.isNotBlank() }?.let { stringResource(R.string.size_approx, it) },
            duration.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
        if (facts.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                facts,
                color = Cyan,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(12.dp))
        GradientButton(
            text = if (vm.kind == MediaKind.VIDEO) {
                stringResource(R.string.download_video)
            } else {
                stringResource(R.string.download_audio)
            },
            icon = Icons.Rounded.Download,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (vm.startDownload()) onStarted()
        }
    }
}

@Composable
private fun SkeletonCard(vm: NovaViewModel, onStarted: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.06f,
        targetValue = 0.17f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
        label = "alpha"
    )
    val block = Color.White.copy(alpha = alpha)

    GlassSurface(contentPadding = PaddingValues(12.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(18.dp))
                .background(block)
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth(0.8f)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(block)
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth(0.45f)
                .height(11.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(block)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.analyzing_hint),
            color = TextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
        Spacer(Modifier.height(12.dp))
        GradientButton(
            text = stringResource(R.string.download_direct),
            icon = Icons.Rounded.Download,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (vm.startDownload()) onStarted()
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    GlassSurface(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = Danger, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.home_analyze_failed),
                color = TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(message, color = TextSecondary, fontSize = 12.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(12.dp))
        GradientButton(
            text = stringResource(R.string.action_retry),
            icon = Icons.Rounded.Refresh,
            modifier = Modifier.fillMaxWidth(),
            onClick = onRetry
        )
    }
}

@Composable
private fun EngineNotice(
    text: String,
    color: Color,
    actionLabel: String?,
    onAction: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.1f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Bolt, null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            color = TextPrimary.copy(alpha = 0.9f),
            fontSize = 11.5.sp,
            modifier = Modifier.weight(1f),
            lineHeight = 17.sp
        )
        if (actionLabel != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                actionLabel,
                color = color,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onAction)
            )
        }
    }
}

@Composable
private fun SubtitleBlock(vm: NovaViewModel) {
    val context = LocalContext.current
    val arabicUi = LanguageManager.current(context) == LanguageManager.ARABIC
    Column {
        SectionLabel(
            text = stringResource(R.string.subtitle_title),
            icon = Icons.Rounded.Public
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.subtitle_hint),
            color = TextSecondary,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 1.dp)
        ) {
            item {
                QualityChip(
                    label = stringResource(R.string.subtitle_off),
                    selected = vm.subtitleLang == null,
                    onClick = { vm.chooseSubtitleLang(null) }
                )
            }
            items(SubtitleLanguages) { lang ->
                QualityChip(
                    label = if (arabicUi) lang.ar else lang.en,
                    selected = vm.subtitleLang == lang.code,
                    onClick = { vm.chooseSubtitleLang(lang.code) }
                )
            }
        }
    }
}

@Composable
private fun ConvertToolCard(vm: NovaViewModel) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.convertVideoUriToMp3(uri, null)
        }
    }
    GlassSurface(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.GraphicEq, null, tint = Violet, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.convert_pick_title),
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.convert_pick_sub),
                    color = TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        GradientButton(
            text = stringResource(R.string.convert_pick_action),
            icon = Icons.Rounded.GraphicEq,
            modifier = Modifier.fillMaxWidth(),
            onClick = { launcher.launch(arrayOf("video/*")) }
        )
    }
}

@Composable
private fun FeatureRow() {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Feature(Icons.Rounded.HighQuality, stringResource(R.string.feature_quality), Modifier.weight(1f))
        Feature(Icons.Rounded.CheckCircle, stringResource(R.string.feature_watermark), Modifier.weight(1f))
        Feature(Icons.Rounded.Public, stringResource(R.string.feature_sites), Modifier.weight(1f))
    }
}

@Composable
private fun Feature(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x0DFFFFFF))
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = Cyan, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            text,
            color = TextSecondary,
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun ShareHint() {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x0DFFFFFF))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Bolt, null, tint = Violet, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.share_hint),
            color = TextSecondary,
            fontSize = 11.5.sp,
            lineHeight = 17.sp
        )
    }
}
