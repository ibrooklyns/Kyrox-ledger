package com.kyrox.ledger

import java.security.MessageDigest

fun tokenMatches(expected: String, given: String?): Boolean {
    if (expected.isBlank() || given.isNullOrBlank()) return false
    return MessageDigest.isEqual(expected.toByteArray(Charsets.UTF_8), given.toByteArray(Charsets.UTF_8))
}

/** Exact provider match by enum name or label ("CHATGPT", "chatgpt", "Microsoft Copilot"); null when unrecognised. */
fun providerFromExtra(raw: String?): Provider? {
    val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return Provider.entries.firstOrNull { it.name.equals(s, true) || it.label.equals(s, true) }
}

/**
 * Account id wins. Otherwise the email is matched, narrowed by [provider] when given. One email can belong to
 * several providers, so it only resolves when exactly one account matches; it never guesses.
 * A provider that was given but is not recognised ([providerGiven] true, [provider] null) resolves to nothing.
 */
fun resolveTarget(
    accounts: List<Account>, id: Long?, email: String?,
    provider: Provider? = null, providerGiven: Boolean = false
): Account? {
    if (id != null) return accounts.firstOrNull { it.id == id }
    val normalized = email?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (providerGiven && provider == null) return null
    return accounts
        .filter { it.email.trim().equals(normalized, ignoreCase = true) && (provider == null || it.provider == provider) }
        .singleOrNull()
}
