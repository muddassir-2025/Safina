package com.muddassir.safina

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.muddassir.safina.hadith.HadithStore
import com.muddassir.safina.hadith.HadithWorkScheduler
import com.muddassir.safina.quran.ui.QuranHubState

@Composable
fun SettingsScreen(
    quranState: QuranHubState,
    store: ZikrStore,
    soundEnabled: Boolean,
    onToggleSound: () -> Unit,
    vibrationEnabled: Boolean,
    onToggleVibration: () -> Unit,
    darkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    developerMode: Boolean,
    onToggleDeveloperMode: () -> Unit,
    onSignIn: () -> Unit,
    onProfile: () -> Unit,
    onAdminSignIn: () -> Unit,
    onOpenAdminDashboard: () -> Unit,
    onOpenQuranSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hadithStore = remember { HadithStore(context) }
    val contentRepo = remember { ContentRepository(context) }
    var hadithEnabled by remember { mutableStateOf(hadithStore.enabled) }
    var hadithInterval by remember { mutableStateOf(hadithStore.intervalHours) }
    var quranEnabled by remember { mutableStateOf(quranState.quranNotificationsEnabled) }
    var warmth by remember { mutableStateOf(quranState.themeWarmth) }
    val authorizedAdmin = CloudSession.isAdmin || AdminSession.active
    val adminSessionActive = AdminSession.token != null && System.currentTimeMillis() < AdminSession.expiresAt

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) toast(context, "Notifications are blocked. Allow them in system Settings to receive reminders.")
    }
    fun requestNotificationPermissionIfNeeded() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    BackHandler { onDismiss() }

    AppBackdrop(0f) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = SafinaInk,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    "Settings",
                    fontSize = 32.sp,
                    color = SafinaInk,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.32).sp
                )
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                SettingsSection("Preferences") {
                    SettingsToggleRow(
                        "Sound",
                        "Play a soft tone with each count",
                        soundEnabled,
                        onToggleSound
                    )
                    Divider()
                    SettingsToggleRow(
                        "Vibration",
                        "Vibrate when counting",
                        vibrationEnabled,
                        onToggleVibration
                    )
                    Divider()
                    SettingsToggleRow(
                        "Dark mode",
                        "Neutral deep black and grey; warmth tints light mode only",
                        darkMode,
                        onToggleDarkMode
                    )
                    Divider()
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Warmth",
                                    fontSize = 17.sp,
                                    color = SafinaInk,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    if (darkMode) "Affects light mode only — dark mode stays neutral"
                                    else "Soft sand tint for light surfaces and backdrop",
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = SafinaMuted
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "${(warmth * 100).toInt()}%",
                                fontSize = 13.sp,
                                color = SafinaAccent,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Slider(
                            value = warmth,
                            onValueChange = { warmth = it; quranState.changeThemeWarmth(it) },
                            valueRange = 0f..1f
                        )
                    }
                }

                SettingsSection("Quran and Hadith reminders") {
                    SettingsToggleRow(
                        "Quran reminders",
                        "Notify when a new verse is chosen",
                        quranEnabled
                    ) {
                        val next = !quranEnabled
                        quranEnabled = next
                        quranState.setQuranNotifications(next)
                        if (next) requestNotificationPermissionIfNeeded()
                    }
                    Divider()
                    SettingsIntervalRow(
                        title = "Quran refresh interval",
                        subtitle = "How often a fresh verse is chosen",
                        selected = quranState.refreshIntervalHours,
                        options = listOf(1, 3, 6, 12, 24)
                    ) { hours -> quranState.changeInterval(context, hours) }
                    Divider()
                    SettingsToggleRow(
                        "Hadith reminders",
                        "Show a random published hadith on your schedule",
                        hadithEnabled
                    ) {
                        val next = !hadithEnabled
                        hadithEnabled = next
                        hadithStore.enabled = next
                        if (next) {
                            requestNotificationPermissionIfNeeded()
                            HadithWorkScheduler.reschedule(context)
                        } else {
                            HadithWorkScheduler.ensureScheduled(context)
                        }
                    }
                    if (hadithEnabled) {
                        Divider()
                        SettingsIntervalRow(
                            title = "Hadith refresh interval",
                            subtitle = "How often a new hadith is selected",
                            selected = hadithInterval,
                            options = HadithStore.INTERVALS
                        ) { hours ->
                            hadithInterval = hours
                            hadithStore.intervalHours = hours
                            HadithWorkScheduler.reschedule(context)
                        }
                    }
                    Divider()
                    SettingsActionRow(
                        title = "More Quran settings",
                        subtitle = "Arabic text size, Islamic date adjustment and more",
                        action = "Open",
                        onClick = onOpenQuranSettings
                    )
                }

                SettingsSection("Account") {
                    val identity = (CloudSession.profile?.channelName
                        ?: CloudSession.profile?.email
                        ?: CloudSession.emailUser)
                    if (CloudSession.signedIn) {
                        SettingsActionRow(
                            title = identity ?: "Signed in",
                            subtitle = if (CloudSession.isAdmin) "Administrator · tap to view profile" else "Profile · tap to view",
                            action = "Profile",
                            onClick = onProfile
                        )
                    } else {
                        SettingsActionRow(
                            title = "Profile",
                            subtitle = "Sign in to sync bookmarks and your profile",
                            action = "Sign in",
                            onClick = onSignIn
                        )
                    }
                    Divider()
                    if (authorizedAdmin) {
                        SettingsActionRow(
                            title = "Administrator access",
                            subtitle = when {
                                CloudSession.isAdmin -> "Administrator account recognized by the server"
                                adminSessionActive -> "Administrator session active${AdminSession.email?.let { " · $it" } ?: ""}"
                                else -> "Administrator access active"
                            },
                            action = if (CloudSession.isAdmin) "Dashboard" else "Active",
                            onClick = if (CloudSession.isAdmin) onOpenAdminDashboard else ({}),
                            actionMuted = !CloudSession.isAdmin
                        )
                    } else {
                        SettingsActionRow(
                            title = "Administrator access",
                            subtitle = "Separate administrator credentials unlock Developer Mode",
                            action = "Sign in",
                            onClick = onAdminSignIn
                        )
                    }
                }

                // Developer Mode is visible only for an account the server treats as admin.
                // The server independently enforces authorization on every admin request.
                if (authorizedAdmin) {
                    SettingsSection("Developer") {
                        SettingsToggleRow(
                            "Developer Mode",
                            "Show collection, category, editor and upload controls throughout Read",
                            developerMode,
                            onToggleDeveloperMode
                        )
                        if (CloudSession.isAdmin) {
                            Divider()
                            SettingsActionRow(
                                title = "Admin dashboard",
                                subtitle = "Manage scenes and accounts",
                                action = "Open",
                                onClick = onOpenAdminDashboard
                            )
                        }
                        if (adminSessionActive) {
                            Divider()
                            SettingsActionRow(
                                title = "Administrator session",
                                subtitle = AdminSession.email ?: "Password administrator sign-in",
                                action = "Sign out",
                                onClick = {
                                    AdminSession.signOut()
                                    toast(context, "Administrator signed out")
                                }
                            )
                        }
                    }
                }

                SettingsSection("Diagnostics") {
                    SettingsActionRow(
                        title = "Signed-in email",
                        subtitle = CloudSession.profile?.email ?: CloudSession.emailUser ?: "Not signed in",
                        action = "",
                        onClick = {}
                    )
                    Divider()
                    SettingsActionRow(
                        title = "Admin",
                        subtitle = if (CloudSession.isAdmin || AdminSession.active) "yes" else "no",
                        action = "",
                        onClick = {}
                    )
                    Divider()
                    SettingsActionRow(
                        title = "API base URL",
                        subtitle = Api.baseUrl,
                        action = "",
                        onClick = {}
                    )
                    Divider()
                    SettingsActionRow(
                        title = "Content version",
                        subtitle = contentRepo.cachedContentVersion().toString(),
                        action = "",
                        onClick = {}
                    )
                    Divider()
                    SettingsActionRow(
                        title = "Last sync",
                        subtitle = if (contentRepo.lastSyncAt == 0L) "Never" else java.text.DateFormat.getDateTimeInstance().format(java.util.Date(contentRepo.lastSyncAt)),
                        action = "",
                        onClick = {}
                    )
                }

                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            title.uppercase(),
            fontSize = 12.sp,
            color = SafinaMuted.copy(alpha = 0.9f),
            letterSpacing = 1.6.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(SafinaSurface)
                .border(1.dp, SafinaBorder, RoundedCornerShape(28.dp))
        ) { content() }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clickable(onClick = onToggle)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, color = SafinaInk, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = SafinaMuted)
        }
        Spacer(Modifier.width(16.dp))
        MinimalSwitch(checked)
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    action: String,
    onClick: () -> Unit,
    actionMuted: Boolean = false
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, color = SafinaInk, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = SafinaMuted)
        }
        Spacer(Modifier.width(16.dp))
        Text(
            action,
            fontSize = 14.sp,
            color = if (actionMuted) SafinaMuted else SafinaAccent,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun SettingsIntervalRow(
    title: String,
    subtitle: String,
    selected: Int,
    options: List<Int>,
    onSelect: (Int) -> Unit
) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(title, fontSize = 17.sp, color = SafinaInk, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(3.dp))
        Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = SafinaMuted)
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { hours ->
                val active = hours == selected
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) SafinaInk else SafinaField)
                        .border(1.dp, if (active) SafinaInk else SafinaBorder, RoundedCornerShape(14.dp))
                        .clickable { onSelect(hours) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${hours}h",
                        fontSize = 13.sp,
                        color = if (active) SafinaOnInk else SafinaMuted,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .height(1.dp)
            .background(SafinaBorder.copy(alpha = 0.7f))
    )
}
