package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.model.AppKey

private val COMMON_SEGMENTS = setOf("com", "org", "net", "android", "app", "apps", "io")

/** Package-name segments as extra names ("com.google.android.GoogleCamera" -> google, googlecamera). */
internal fun aliasesFor(key: AppKey): List<String> =
    key.packageName.split('.').map { it.lowercase() }.filter { it.length >= 3 && it !in COMMON_SEGMENTS }.distinct()
