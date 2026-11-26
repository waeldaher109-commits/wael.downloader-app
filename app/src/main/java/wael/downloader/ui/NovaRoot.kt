package wael.downloader.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import wael.downloader.R
import wael.downloader.data.EngineState
import wael.downloader.ui.components.GlassIconButton
import wael.downloader.ui.components.GlowBackground
import wael.downloader.ui.theme.Cyan
import wael.downloader.ui.theme.Danger
import wael.downloader.ui.theme.NovaGradient
import wael.downloader.ui.theme.Success
import wael.downloader.ui.theme.TextPrimary
import wael.downloader.ui.theme.TextSecondary

enum class NovaTab(@StringRes val labelRes: Int, val icon: ImageVector) {
    Home(R.string.tab_home, Icons.Rounded.Home),
    Downloads(R.string.tab_downloads, Icons.Rounded.Download),
    Library(R.string.tab_library, Icons.Rounded.LibraryMusic)
}

@Composable
fun NovaRoot(vm: NovaViewModel) {
    var tab by remember { mutableStateOf(NovaTab.Home) }
    var showSettings by remember { mutableStateOf(false) }

    val snackbar = remember { SnackbarHostState() }
    val engine by vm.engine.collectAsStateWithLifecycle()
    val jobs by vm.jobs.collectAsStateWithLifecycle()
    val activeCount = jobs.count { it.isActive }

    LaunchedEffect(Unit) {
        vm.messages.collect { message -> snackbar.showSnackbar(message) }
    }

    BackHandler(enabled = showSettings) { showSettings = false }

    Box(Modifier.fillMaxSize()) {
        GlowBackground()

        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            AppHeader(
                engine = engine,
                activeCount = activeCount,
                onSettings = { showSettings = true }
            )

            Box(Modifier.weight(1f)) {
                if (showSettings) {
                    SettingsScreen(vm) { showSettings = false }
                } else {
                    Crossfade(targetState = tab, animationSpec = tween(220), label = "tab") { current ->
                        when (current) {
                            NovaTab.Home -> HomeScreen(vm) { tab = NovaTab.Downloads }
                            NovaTab.Downloads -> DownloadsScreen(vm)
                            NovaTab.Library -> LibraryScreen(vm)
                        }
                    }
                }
            }

            if (!showSettings) {
                BottomBar(tab) { tab = it }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 92.dp)
        )
    }
}

@Composable
private fun AppHeader(engine: EngineState, activeCount: Int, onSettings: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(NovaGradient),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Bolt, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.app_name),
                color = TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            when (engine) {
                                is EngineState.Ready -> Success
                                is EngineState.Failed -> Danger
                                EngineState.Initializing -> Cyan
                            }
                        )
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    when (engine) {
                        is EngineState.Ready -> stringResource(R.string.engine_ready)
                        is EngineState.Failed -> stringResource(R.string.engine_not_ready)
                        EngineState.Initializing -> stringResource(R.string.engine_preparing)
                    },
                    color = TextSecondary,
                    fontSize = 10.sp
                )
            }
        }

        if (activeCount > 0) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Cyan.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Download,
                    null,
                    tint = Cyan,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    "$activeCount",
                    color = Cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(8.dp))
        }

        GlassIconButton(
            Icons.Rounded.Settings,
            stringResource(R.string.settings),
            onClick = onSettings
        )
    }
}

@Composable
private fun BottomBar(selected: NovaTab, onSelect: (NovaTab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.verticalGradient(listOf(Color(0x1AFFFFFF), Color(0x0AFFFFFF)))
            )
            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(26.dp))
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        NovaTab.entries.forEach { item ->
            val isSelected = item == selected
            Row(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .then(if (isSelected) Modifier.background(NovaGradient) else Modifier)
                    .clickable { onSelect(item) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    item.icon,
                    contentDescription = stringResource(item.labelRes),
                    tint = if (isSelected) Color.White else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                if (isSelected) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(item.labelRes),
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
