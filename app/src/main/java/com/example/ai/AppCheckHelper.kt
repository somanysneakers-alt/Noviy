package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

object AppCheckDiagnostics {
    @Volatile
    var status: String = "not_initialized"
        internal set

    @Volatile
    var firstProbe: String? = null
        internal set

    fun readLocalDebugSecret(): String? {
        if (!BuildConfig.DEBUG) return null
        return try {
            val app = FirebaseApp.getInstance()
            val prefs = app.applicationContext.getSharedPreferences(
                "$DEBUG_STORE_PREFIX${app.persistenceKey}",
                Context.MODE_PRIVATE
            )
            prefs.getString(DEBUG_SECRET_KEY, null)?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val appCheck = FirebaseAppCheck.getInstance()

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
                AppCheckDiagnostics.status = "debug_with_intent_token"
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
                AppCheckDiagnostics.status = "debug_no_intent_token"
            }

            appCheck.installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            probeInitialAppCheckToken(appCheck)
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    appCheck.installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                    AppCheckDiagnostics.status = "release_recaptcha_installed"
                    probeInitialAppCheckToken(appCheck)
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                    AppCheckDiagnostics.status = "release_recaptcha_key_blank"
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
                AppCheckDiagnostics.status = "release_recaptcha_key_missing"
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
        AppCheckDiagnostics.status = "init_error: ${e.message}"
    }
}

private fun probeInitialAppCheckToken(appCheck: FirebaseAppCheck) {
    appCheck.getAppCheckToken(false)
        .addOnSuccessListener { token ->
            AppCheckDiagnostics.firstProbe = "ok(len=${token.token.length})"
        }
        .addOnFailureListener { err ->
            val details = listOfNotNull(
                "${err.javaClass.simpleName}: ${err.message}",
                err.cause?.let { "${it.javaClass.simpleName}: ${it.message}" }
            ).joinToString(" -> ")
            Log.e(TAG, "Initial App Check token probe failed: $details", err)
            if (AppCheckDiagnostics.firstProbe == null) {
                AppCheckDiagnostics.firstProbe = details
            }
        }
}
