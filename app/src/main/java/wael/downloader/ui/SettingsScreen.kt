package wael.downloader.ui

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import wael.downloader.BuildConfig
import wael.downloader.R
import wael.downloader.data.AudioQualities
import wael.downloader.data.EngineState
import wael.downloader.data.VideoQualities
import wael.downloader.ui.components.GlassIconButton
import wael.downloader.ui.components.GlassSurface
import wael.downloader.ui.components.QualityChip
import wael.downloader.ui.components.SegmentedRow
import wael.downloader.ui.components.SectionLabel
import wael.downloader.ui.theme.Cyan
import wael.downloader.ui.theme.NovaGradient
import wael.downloader.ui.theme.Success
import wael.downloader.ui.theme.TextPrimary
import wael.downloader.ui.theme.TextSecondary
import wael.downloader.ui.theme.Violet
import wael.downloader.util.LanguageManager

@Composable
fun SettingsScreen(vm: NovaViewModel, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()
    val context = LocalContext.current
    val language = LanguageManager.current(context)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(
                Icons.Rounded.ArrowBack,
                stringResource(R.string.action_back),
                onClick = onBack
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    stringResource(R.string.settings),
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    stringResource(R.string.settings_sub),
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
        }

        // ---- engine
        GlassSurface {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NovaGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Bolt, null, tint = Color.White, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.engine_title),
                        color = TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        engineText(engine),
                        color = if (engine is EngineState.Failed) {
                            wael.downloader.ui.theme.Danger
                        } else {
                            TextSecondary
                        },
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactAction(
                    icon = Icons.Rounded.Refresh,
                    label = if (vm.updatingEngine) {
                        stringResource(R.string.engine_updating)
                    } else {
                        stringResource(R.string.engine_update)
                    },
                    busy = vm.updatingEngine,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.updateEngine() }
                )
                if (engine is EngineState.Failed) {
                    CompactAction(
                        icon = Icons.Rounded.Bolt,
                        label = stringResource(R.string.engine_reinit),
                        busy = false,
                        modifier = Modifier.weight(1f),
                        onClick = { vm.retryEngine() }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // ---- ffmpeg (تشخيص: تشغيل فعلي لـ ffmpeg -version)
        GlassSurface {
            SettingRowStatic(
                icon = Icons.Rounded.GraphicEq,
                title = stringResource(R.string.ffmpeg_title),
                subtitle = vm.ffmpegStatus ?: stringResource(R.string.ffmpeg_checking)
            )
            Spacer(Modifier.height(10.dp))
            CompactAction(
                icon = Icons.Rounded.Refresh,
                label = stringResource(R.string.ffmpeg_check),
                busy = false,
                modifier = Modifier.fillMaxWidth(),
                onClick = { vm.refreshFfmpeg() }
            )
        }

        Spacer(Modifier.height(12.dp))

        // ---- language
        GlassSurface {
            SettingRowStatic(
                icon = Icons.Rounded.Translate,
                title = stringResource(R.string.language_title),
                subtitle = stringResource(R.string.language_sub)
            )
            Spacer(Modifier.height(10.dp))
            SegmentedRow(
                options = listOf(
                    LanguageManager.ARABIC to stringResource(R.string.language_arabic),
                    LanguageManager.ENGLISH to stringResource(R.string.language_english)
                ),
                selected = language,
                onSelect = { LanguageManager.apply(context, it) }
            )
        }

        Spacer(Modifier.height(12.dp))

        // ---- default qualities
        GlassSurface {
            SectionLabel(
                text = stringResource(R.string.default_video_quality),
                icon = Icons.Rounded.Movie,
                trailing = "MP4"
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(VideoQualities) { option ->
                    QualityChip(
                        label = if (option.first == 0) {
                            stringResource(R.string.quality_best)
                        } else {
                            option.second
                        },
                        selected = option.first == settings.defaultVideoHeight,
                        onClick = { vm.setDefaultVideoQuality(option.first) }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel(
                text = stringResource(R.string.default_audio_quality),
                icon = Icons.Rounded.GraphicEq,
                trailing = "MP3"
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AudioQualities) { option ->
                    QualityChip(
                        label = if (option.first == 0) {
                            stringResource(R.string.quality_best)
                        } else {
                            option.second
                        },
                        selected = option.first == settings.defaultAudioKbps,
                        onClick = { vm.setDefaultAudioQuality(option.first) }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // ---- notifications
        GlassSurface(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            SettingRow(
                icon = Icons.Rounded.Notifications,
                title = stringResource(R.string.notifications_title),
                subtitle = stringResource(R.string.notifications_sub)
            ) {
                Switch(
                    checked = settings.notifications,
                    onCheckedChange = { vm.setNotifications(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Violet,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = Color(0x1FFFFFFF),
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // ---- storage info
        GlassSurface {
            SettingRowStatic(
                icon = Icons.Rounded.Folder,
                title = stringResource(R.string.storage_title),
                subtitle = stringResource(R.string.storage_sub)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.storage_note),
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 17.sp
            )
        }

        Spacer(Modifier.height(12.dp))

        // ---- app update
        GlassSurface {
            SettingRowStatic(
                icon = Icons.Rounded.SystemUpdate,
                title = stringResource(R.string.update_settings_title),
                subtitle = if (vm.updateInfo != null) {
                    stringResource(R.string.update_title, vm.updateInfo!!.versionName)
                } else {
                    stringResource(R.string.update_settings_sub, BuildConfig.VERSION_NAME)
                }
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactAction(
                    icon = Icons.Rounded.Refresh,
                    label = if (vm.checkingUpdate) {
                        stringResource(R.string.update_checking)
                    } else {
                        stringResource(R.string.update_check)
                    },
                    busy = vm.checkingUpdate,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.checkForUpdates() }
                )
                if (vm.updateInfo != null) {
                    CompactAction(
                        icon = Icons.Rounded.SystemUpdate,
                        label = if (vm.installingUpdate) stringResource(R.string.update_installing)
                                else stringResource(R.string.update_now),
                        busy = vm.installingUpdate,
                        modifier = Modifier.weight(1f),
                        onClick = { vm.openUpdate() }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // ---- about
        GlassSurface {
            SettingRowStatic(
                icon = Icons.Rounded.Info,
                title = stringResource(R.string.about_title),
                subtitle = stringResource(R.string.about_sub, BuildConfig.VERSION_NAME)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.about_legal),
                color = TextSecondary.copy(alpha = 0.8f),
                fontSize = 10.5.sp,
                lineHeight = 16.sp
            )
        }

        Spacer(Modifier.height(110.dp))
    }
}

@Composable
private fun engineText(state: EngineState): String = when (state) {
    is EngineState.Ready -> stringResource(R.string.engine_status_ready, state.version)
    is EngineState.Failed -> stringResource(R.string.engine_status_failed, state.message)
    EngineState.Initializing -> stringResource(R.string.engine_preparing)
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Cyan, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = TextSecondary, fontSize = 10.5.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}

@Composable
private fun SettingRowStatic(icon: ImageVector, title: String, subtitle: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = Cyan, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = TextSecondary, fontSize = 10.5.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun CompactAction(
    icon: ImageVector,
    label: String,
    busy: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .clip(RoundedCornerShape(13.dp))
            .background(Color(0x12FFFFFF))
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                color = Success,
                strokeWidth = 1.6.dp
            )
        } else {
            Icon(icon, null, tint = Success, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(label, color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
    }
}
