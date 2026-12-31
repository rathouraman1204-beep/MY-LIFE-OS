package life.os.mobile.feature

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Work
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.launch
import life.os.mobile.core.designsystem.Banner
import life.os.mobile.core.designsystem.Body
import life.os.mobile.core.designsystem.Caption
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.Hairline
import life.os.mobile.core.designsystem.ListCard
import life.os.mobile.core.designsystem.ListRow
import life.os.mobile.core.designsystem.PrimaryButton
import life.os.mobile.core.designsystem.ScreenList
import life.os.mobile.core.designsystem.SwitchRow
import life.os.mobile.places.PlaceChecks
import life.os.mobile.places.PlaceId
import life.os.mobile.places.PlaceLocator
import life.os.mobile.places.PlaceNotices
import life.os.mobile.places.PlaceReading
import life.os.mobile.places.PlaceScheduler
import life.os.mobile.places.PlaceState
import life.os.mobile.places.PlaceStore
import life.os.mobile.places.SavedPlace
import android.text.format.DateFormat
import java.util.Date

@Composable
fun PlaceScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val state = remember(tick) { PlaceStore.load(context) }
    val fine = PlaceLocator.fineGranted(context)
    val background = PlaceLocator.backgroundGranted(context)
    val locationOn = PlaceLocator.locationOn(context)
    val notices = NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun refresh() { tick++ }

    val fineAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    val backgroundAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    val noticeAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    LaunchedEffect(Unit) { PlaceScheduler.sync(context) }

    fun saveHere(id: PlaceId) {
        if (!fine) {
            fineAsk.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            return
        }
        busy = true
        message = null
        scope.launch {
            val fix = PlaceLocator.current(context)
            busy = false
            if (!PlaceReading.usable(fix, System.currentTimeMillis()) || fix == null) {
                message = "Location unavailable. Turn on location and try again outdoors or near a window."
            } else {
                val current = PlaceStore.load(context)
                val radius = current.places[id]?.radiusM ?: PlaceReading.DEFAULT_RADIUS_M
                PlaceStore.save(context, current.copy(places = current.places + (id to SavedPlace(id, fix.latitude, fix.longitude, radius))))
                PlaceScheduler.sync(context)
                message = "${id.label} saved on this phone."
            }
            refresh()
        }
    }

    ScreenList(24.dp) {
        item {
            Banner(
                "Places stay on this phone. AMAX checks about every 10 minutes. Android may delay a check, and a check that cannot get a reliable reading is shown as location unavailable.",
                "info",
                Icons.Rounded.LocationOn,
            )
        }
        item {
            Section("Now") {
                ChromiumCard {
                    ListRow("Current place", state.lastResult.label, Icons.Rounded.LocationOn)
                    Hairline()
                    ListRow("Last successful check", timeLabel(context, state.lastSuccessAt))
                    Hairline()
                    ListRow("Next estimated check", if (state.checksOn) timeLabel(context, state.nextCheckAt) else "Checks are off")
                    Hairline()
                    ListRow(
                        "Office",
                        when {
                            state.office.checkoutPending -> "Left the office. Checkout is waiting."
                            state.office.checkedIn -> "Checked in${state.office.checkInTime?.let { " at $it" } ?: ""}"
                            else -> "Not checked in"
                        },
                        Icons.Rounded.Work,
                    )
                    if (state.office.checkoutPending) {
                        PrimaryButton("Mark checkout done") {
                            scope.launch {
                                PlaceChecks.markCheckout(context)
                                refresh()
                            }
                        }
                    }
                    ChromiumButton(if (busy) "Checking…" else "Check now", {
                        busy = true
                        scope.launch {
                            PlaceChecks.run(context)
                            busy = false
                            refresh()
                        }
                    }, Modifier.fillMaxWidth(), enabled = !busy && state.checksOn, filled = false)
                }
            }
        }
        item {
            Section("Permissions") {
                ListCard {
                    if (!fine) {
                        ListRow("Location", "Needed to save a place and detect where you are", onClick = {
                            fineAsk.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        }, chevron = true)
                    } else {
                        ListRow("Location", "Allowed")
                    }
                    Hairline()
                    if (fine && !background) {
                        ListRow("All the time", "Needed so office check-in still works when AMAX is closed", onClick = {
                            if (Build.VERSION.SDK_INT >= 29) backgroundAsk.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        }, chevron = true)
                    } else {
                        ListRow("All the time", if (background) "Allowed" else "Allow location first")
                    }
                    Hairline()
                    if (!notices) {
                        ListRow("Notifications", "Needed for office check-in and checkout", onClick = {
                            if (Build.VERSION.SDK_INT >= 33) noticeAsk.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                        }, chevron = true)
                    } else {
                        ListRow("Notifications", if (PlaceNotices.allowed(context)) "Allowed" else "Blocked for Places")
                    }
                    Hairline()
                    if (!locationOn) {
                        ListRow("Phone location", "Turned off", onClick = {
                            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        }, chevron = true)
                    } else {
                        ListRow("Phone location", "On")
                    }
                }
            }
        }
        item {
            Section("Checks") {
                ListCard {
                    SwitchRow(
                        "Place checks",
                        "Looks for Home, Office, and Gym about every 10 minutes",
                        state.checksOn,
                    ) { on ->
                        if (on && !fine) fineAsk.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        PlaceStore.save(context, PlaceStore.load(context).copy(checksOn = on))
                        PlaceScheduler.sync(context)
                        if (on) PlaceScheduler.checkSoon(context)
                        refresh()
                    }
                }
            }
        }
        item {
            Section("Saved places") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PlaceId.entries.forEach { id ->
                        PlaceCard(id, state, busy, onSave = { saveHere(id) }, onRemove = {
                            val current = PlaceStore.load(context)
                            PlaceStore.save(context, current.copy(places = current.places - id))
                            PlaceScheduler.sync(context)
                            refresh()
                        }, onRadius = { radius ->
                            val current = PlaceStore.load(context)
                            val place = current.places[id] ?: return@PlaceCard
                            PlaceStore.save(context, current.copy(places = current.places + (id to place.copy(radiusM = radius))))
                            refresh()
                        })
                    }
                }
            }
        }
        item {
            Section("Later") {
                ChromiumCard {
                    Body("Home can ask whether you want to finish work there after cloud AI is ready.")
                    Caption("Gym rules will be added after this place system is in use.")
                }
            }
        }
        message?.let { text ->
            item { Banner(text, if (text.contains("unavailable", ignoreCase = true)) "warn" else "ok") }
        }
        item {
            Caption("Saved coordinates are encrypted on this phone and are not included in the JSON backup.")
        }
    }
}

@Composable
private fun PlaceCard(
    id: PlaceId,
    state: PlaceState,
    busy: Boolean,
    onSave: () -> Unit,
    onRemove: () -> Unit,
    onRadius: (Int) -> Unit,
) {
    val place = state.places[id]
    val icon = when (id) {
        PlaceId.Home -> Icons.Rounded.Home
        PlaceId.Office -> Icons.Rounded.Work
        PlaceId.Gym -> Icons.Rounded.FitnessCenter
    }
    ChromiumCard {
        ListRow(id.label, if (place == null) "Not saved" else "Saved · ${place.radiusM} m", icon)
        if (id == PlaceId.Office) Caption("Office check-in and checkout use this place.", Modifier.padding(horizontal = 16.dp))
        if (id == PlaceId.Home) Caption("Home is saved now. The finish-work question comes later.", Modifier.padding(horizontal = 16.dp))
        if (id == PlaceId.Gym) Caption("Gym is saved now. Gym rules come later.", Modifier.padding(horizontal = 16.dp))
        PrimaryButton(if (place == null) "Save current location" else "Save current location again", enabled = !busy, onClick = onSave)
        if (place != null) {
            ChromiumButton("Smaller area", { onRadius((place.radiusM - 25).coerceAtLeast(PlaceReading.MIN_RADIUS_M)) }, Modifier.fillMaxWidth(), filled = false)
            ChromiumButton("Larger area", { onRadius((place.radiusM + 25).coerceAtMost(PlaceReading.MAX_RADIUS_M)) }, Modifier.fillMaxWidth(), filled = false)
            ChromiumButton("Remove ${id.label}", onRemove, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

private fun timeLabel(context: android.content.Context, at: Long): String {
    if (at <= 0L) return "None yet"
    return DateFormat.getTimeFormat(context).format(Date(at))
}
