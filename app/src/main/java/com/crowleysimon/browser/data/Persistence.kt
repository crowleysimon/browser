package com.crowleysimon.browser.data

import kotlinx.coroutines.CancellationException

enum class PersistenceOutcome { SAVED, FAILED }

suspend fun persistenceWrite(block: suspend () -> Unit): PersistenceOutcome = try {
    block()
    PersistenceOutcome.SAVED
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    PersistenceOutcome.FAILED
}
