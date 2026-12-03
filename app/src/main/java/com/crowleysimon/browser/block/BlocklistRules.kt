package com.crowleysimon.browser.block

/**
 * Pure blocklist policy: parsing the domains-only list format and matching a
 * request host against it (exact match or any parent domain).
 */
object BlocklistRules {
    /** Parses the domains list; tolerates hosts-file lines ("127.0.0.1 host"). */
    fun parse(text: String): Set<String> {
        return text.lineSequence()
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.split(Regex("""\s+""")).last() }
            .filter { it.contains('.') }
            .toSet()
    }

    /** True when [host] or any of its parent domains is in [hosts]. */
    fun isBlocked(host: String, hosts: Set<String>): Boolean {
        var candidate = host.lowercase()
        while (candidate.isNotEmpty()) {
            if (candidate in hosts) return true
            val dot = candidate.indexOf('.')
            if (dot == -1) return false
            candidate = candidate.substring(dot + 1)
        }
        return false
    }
}
