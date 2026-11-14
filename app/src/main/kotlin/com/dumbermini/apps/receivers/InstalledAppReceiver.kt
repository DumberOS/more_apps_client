package com.dumbermini.apps.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.dumbermini.apps.database.Database
import com.dumbermini.apps.datastore.SettingsRepository
import com.dumbermini.apps.utility.common.Constants
import com.dumbermini.apps.utility.common.extension.getPackageInfoCompat
import com.dumbermini.apps.utility.common.extension.notificationManager
import com.dumbermini.apps.utility.extension.toInstalledItem
import com.dumbermini.apps.utility.notifications.updatesAvailableNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class InstalledAppReceiver(
    private val packageManager: PackageManager,
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope,
) : BroadcastReceiver() {

    private val notificationLock = Mutex()

    override fun onReceive(context: Context, intent: Intent) {
        val packageName =
            intent.data?.let { if (it.scheme == "package") it.schemeSpecificPart else null }
        if (packageName != null) {
            if (intent.action == Intent.ACTION_PACKAGE_ADDED) {
                // Sent after successful installs, including updates, for every installer.
                context.notificationManager?.cancel(
                    "download-$packageName",
                    Constants.NOTIFICATION_ID_DOWNLOADING,
                )
            }
            when (intent.action.orEmpty()) {
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REMOVED,
                    -> {
                    val installedItem = packageManager.getPackageInfoCompat(packageName)
                        ?.toInstalledItem()
                    if (installedItem != null) {
                        Database.InstalledAdapter.put(installedItem)
                        if (intent.action == Intent.ACTION_PACKAGE_ADDED) {
                            refreshUpdateNotification(context)
                        }
                    } else {
                        Database.InstalledAdapter.delete(packageName)
                    }
                }
            }
        }
    }

    private fun refreshUpdateNotification(context: Context) {
        val pendingResult = goAsync()
        scope.launch {
            try {
                notificationLock.withLock {
                    // Query only after the successful install has updated InstalledAdapter.
                    val settings = settingsRepository.getInitial()
                    val updates = Database.ProductAdapter.getUpdates(settings.ignoreSignature)
                    val manager = context.notificationManager ?: return@withLock
                    if (updates.isEmpty() || !settings.notifyUpdate) {
                        manager.cancel(Constants.NOTIFICATION_ID_UPDATES)
                    } else if (manager.activeNotifications.any {
                            it.id == Constants.NOTIFICATION_ID_UPDATES && it.tag == null
                        }) {
                        // Refresh an existing notification without reviving a dismissed one.
                        manager.notify(
                            Constants.NOTIFICATION_ID_UPDATES,
                            updatesAvailableNotification(context, updates),
                        )
                    }
                }
            } finally {
                pendingResult?.finish()
            }
        }
    }
}
