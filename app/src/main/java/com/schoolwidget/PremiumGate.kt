package com.schoolwidget

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object PremiumGate {
    fun requirePremium(
        activity: Activity,
        feature: PremiumFeature,
        onUnlocked: () -> Unit
    ) {
        if (activity.isFinishing) return
        if (PremiumManager.isActive(activity)) {
            onUnlocked()
            return
        }

        PremiumManager.refresh(activity) { status ->
            if (activity.isFinishing) return@refresh
            if (status.active) {
                onUnlocked()
            } else {
                val builder = AlertDialog.Builder(activity)
                    .setTitle("✦ " + feature.title)
                    .setMessage(
                        feature.description + "\n\n" +
                            "Эта возможность входит в School Premium. " +
                            (status.error?.takeIf { it.isNotBlank() }?.let { "\n\n$it" } ?: "")
                    )
                    .setNegativeButton("Позже", null)

                if (!status.authorized) {
                    builder.setPositiveButton("Войти через Telegram") { _, _ ->
                        SubscriptionGate.openLogin(activity) {
                            requirePremium(activity, feature, onUnlocked)
                        }
                    }
                } else {
                    builder.setPositiveButton("Открыть Premium") { _, _ ->
                        try {
                            activity.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/SchoolWidgetPremiumBot"))
                            )
                        } catch (_: Exception) {
                            Toast.makeText(activity, "Не удалось открыть Telegram", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                builder.show()
            }
        }
    }

    fun showPremiumHome(activity: Activity) {
        activity.startActivity(Intent(activity, PremiumActivity::class.java))
    }
}
