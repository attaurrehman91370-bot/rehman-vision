package com.personal.aivideostudio

import android.content.Context
import android.content.DialogInterface
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Lightweight in-app progress dialog. Keeps progress and cancellation behavior
 * while avoiding the deprecated platform ProgressDialog implementation.
 */
class ProgressDialog(context: Context) {
    private val messageView = TextView(context).apply {
        setPadding(24, 12, 24, 8)
    }
    private val progressView = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        setPadding(24, 8, 24, 20)
    }
    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(messageView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        addView(progressView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    private val dialog = android.app.AlertDialog.Builder(context)
        .setView(content)
        .create()
    private var cancelAction: (() -> Unit)? = null

    var max: Int
        get() = progressView.max
        set(value) { progressView.max = value.coerceAtLeast(1) }

    var progress: Int
        get() = progressView.progress
        set(value) { progressView.progress = value.coerceIn(0, max) }

    val isShowing: Boolean
        get() = dialog.isShowing

    init {
        dialog.setOnCancelListener { cancelAction?.invoke() }
    }

    fun setTitle(title: CharSequence) {
        dialog.setTitle(title)
    }

    fun setMessage(message: CharSequence) {
        messageView.text = message
    }

    fun setCancelable(cancelable: Boolean) {
        dialog.setCancelable(cancelable)
    }

    fun setCanceledOnTouchOutside(cancelable: Boolean) {
        dialog.setCanceledOnTouchOutside(cancelable)
    }

    fun setOnCancelListener(listener: (() -> Unit)?) {
        cancelAction = listener
    }

    fun show() {
        if (!dialog.isShowing) dialog.show()
    }

    fun dismiss() {
        if (dialog.isShowing) dialog.dismiss()
    }
}
