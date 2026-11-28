package ai.paai.link.ui

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.core.app.NotificationManagerCompat

/**
 * What a phone needs so SRCS keeps running with the screen off: calls ring on the lock screen and
 * walkie-talkie messages arrive. Android settings are checked; Xiaomi's own settings (Autostart,
 * battery saver, lock-screen pop-ups) cannot be read by apps, so the user confirms those.
 */
object BackgroundSetup {
    private const val PREFS = "bg_setup"

    val isXiaomi: Boolean
        get() = Build.MANUFACTURER.equals("Xiaomi", true) || Build.BRAND.lowercase() in setOf("xiaomi", "redmi", "poco")

    fun notificationsOk(c: Context) = NotificationManagerCompat.from(c).areNotificationsEnabled()

    fun fullScreenOk(c: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun batteryOk(c: Context): Boolean = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    fun confirmed(c: Context, key: String) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key, false)
    fun confirm(c: Context, key: String, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, on).apply()

    /** Steps that still need doing (Xiaomi steps count until the user ticks them). */
    fun remaining(c: Context): Int {
        var n = 0
        if (!notificationsOk(c)) n++
        if (!fullScreenOk(c)) n++
        if (!batteryOk(c)) n++
        if (isXiaomi) for (k in XIAOMI_KEYS) if (!confirmed(c, k)) n++
        return n
    }

    fun bannerDismissed(c: Context) = confirmed(c, "banner_dismissed")

    val XIAOMI_KEYS = listOf("autostart", "battery_saver", "lock_screen")

    private fun appDetails(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))

    /** Opens the first intent that exists; the app's own settings page as the last resort. */
    private fun open(c: Context, vararg intents: Intent) {
        for (i in intents.toList() + appDetails(c)) {
            val ok = runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return
        }
    }

    fun openNotifications(c: Context) = open(c, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))

    fun openFullScreen(c: Context) {
        if (Build.VERSION.SDK_INT >= 34) open(c, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${c.packageName}")))
    }

    @SuppressLint("BatteryLife") // A walkie-talkie / calling app must stay reachable with the screen off.
    fun openBattery(c: Context) = open(
        c,
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}")),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
    )

    fun openXiaomiAutostart(c: Context) = open(
        c,
        Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
    )

    fun openXiaomiBatterySaver(c: Context) = open(
        c,
        Intent().setComponent(ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"))
            .putExtra("package_name", c.packageName).putExtra("package_label", "SRCS"),
    )

    fun openXiaomiOtherPermissions(c: Context) = open(
        c,
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity"))
            .putExtra("extra_pkgname", c.packageName),
        Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", c.packageName),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundSetupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    // Re-check every time the user comes back from a settings page.
    var tick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    Column(Modifier.fillMaxSize().background(LinkColors.Background)) {
        TopAppBar(
            title = { Text("Keep SRCS running", fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = LinkColors.Background),
        )
        // key(tick): rebuild the list (and re-read every setting) after returning from a settings page.
        androidx.compose.runtime.key(tick) { LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(
                    "So calls ring and walkie-talkie messages arrive while the screen is off. Do each step once; " +
                        "a green tick means it is done. Come back here with the Back button after each step.",
                    color = Ui.Sub, fontSize = 14.sp,
                )
            }
            item {
                Step(1, "Allow notifications", "Incoming calls, messages and SOS alerts.", BackgroundSetup.notificationsOk(context), null) {
                    BackgroundSetup.openNotifications(context)
                }
            }
            if (Build.VERSION.SDK_INT >= 34) item {
                Step(2, "Ring on the lock screen", "Turn on “Allow full screen notifications” for SRCS.", BackgroundSetup.fullScreenOk(context), null) {
                    BackgroundSetup.openFullScreen(context)
                }
            }
            item {
                Step(3, "Don't optimise battery", "Tap Allow when Android asks to let SRCS run in the background.", BackgroundSetup.batteryOk(context), null) {
                    BackgroundSetup.openBattery(context)
                }
            }
            if (BackgroundSetup.isXiaomi) {
                item {
                    Text("XIAOMI / REDMI / POCO", color = Ui.Sub, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                        modifier = Modifier.padding(top = 8.dp))
                }
                item {
                    Step(4, "Autostart", "Switch SRCS on in the list.", BackgroundSetup.confirmed(context, "autostart"), "autostart") {
                        BackgroundSetup.openXiaomiAutostart(context)
                    }
                }
                item {
                    Step(5, "Battery saver: No restrictions", "Choose “No restrictions” for SRCS.", BackgroundSetup.confirmed(context, "battery_saver"), "battery_saver") {
                        BackgroundSetup.openXiaomiBatterySaver(context)
                    }
                }
                item {
                    Step(
                        6, "Show on lock screen", "In “Other permissions” allow “Show on Lock screen” and “Display pop-up windows while running in the background”.",
                        BackgroundSetup.confirmed(context, "lock_screen"), "lock_screen",
                    ) { BackgroundSetup.openXiaomiOtherPermissions(context) }
                }
                item {
                    Text(
                        "Tip: open Recent apps, long-press SRCS and tap the lock icon, so “Clear all” does not close it.",
                        color = Ui.Sub, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        } }
    }
}

/**
 * One setup step. [confirmKey] is set for settings apps cannot read: the user ticks the circle
 * after doing the step.
 */
@Composable
private fun Step(n: Int, title: String, sub: String, done: Boolean, confirmKey: String?, onOpen: () -> Unit) {
    val context = LocalContext.current
    var checked by remember(done) { mutableIntStateOf(if (done) 1 else 0) }
    val isDone = checked == 1
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), if (isDone) LinkColors.Good.copy(alpha = 0.08f) else Color(0x12FFFFFF), Color(0x1AFFFFFF))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(30.dp).background(if (isDone) LinkColors.Good else Color(0x22FFFFFF), CircleShape)
                .then(
                    if (confirmKey != null) Modifier.clickable {
                        checked = 1 - checked
                        BackgroundSetup.confirm(context, confirmKey, checked == 1)
                    } else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isDone) Icon(Icons.Default.Check, "Done", tint = Color(0xFF04220F), modifier = Modifier.size(18.dp))
            else Text("$n", color = Ui.Text, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ui.Text, fontWeight = FontWeight.SemiBold)
            Text(sub + if (confirmKey != null && !isDone) " Then tap the circle." else "", color = Ui.Sub, fontSize = 12.sp)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (isDone) "Open" else "Set up", color = if (isDone) Ui.Sub else Color(0xFF04222B), fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.background(if (isDone) Color(0x14FFFFFF) else LinkColors.Accent, RoundedCornerShape(16.dp))
                .clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
