package com.example.util

import com.example.BuildConfig

/**
 * Safely reads optional BuildConfig string fields injected by the Secrets Gradle Plugin
 * (.env / .env.example) at runtime so partial .env configurations in CI or preview
 * environments never cause compile-time Unresolved reference failures.
 */
object BuildConfigAccess {
    fun readString(fieldName: String): String {
        return runCatching {
            BuildConfig::class.java.getField(fieldName).get(null) as? String
        }.getOrNull().orEmpty()
    }
}
