package com.expensetracker.ui.recurring

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.expensetracker.data.recurring.ReminderNotifier

/** Returns a setter for the reminders toggle that asks for notification permission first (Android 13+). */
@Composable
fun rememberReminderSetter(vm: RecurringViewModel): (Boolean) -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> vm.setReminders(granted) }
    return { on ->
        if (on && Build.VERSION.SDK_INT >= 33 && !ReminderNotifier.canNotify(context)) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else vm.setReminders(on)
    }
}
