package com.crowleysimon.browser.data

import java.util.UUID

/** Deterministic ids derived from a url so upserts replace instead of duplicating. */
fun stableIdFor(url: String): String = UUID.nameUUIDFromBytes(url.toByteArray()).toString()
