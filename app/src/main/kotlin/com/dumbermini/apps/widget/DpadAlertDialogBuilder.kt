package com.dumbermini.apps.widget

import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Also covers dialogs opened outside the activity's view hierarchy. */
class DpadAlertDialogBuilder(context: Context) : MaterialAlertDialogBuilder(context) {
    override fun create(): AlertDialog = super.create().apply {
        setOnShowListener { window?.decorView?.let(DpadNavigation::install) }
    }
}
