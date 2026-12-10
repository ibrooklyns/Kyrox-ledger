package com.kyrox.ledger

fun normalizeEmail(s: String): String = s.trim().lowercase()

fun isEmailShape(s: String): Boolean {
    if (s.isBlank() || s.any(Char::isWhitespace)) return false
    if (s.count { it == '@' } != 1) return false
    val (local, domain) = s.split('@', limit = 2)
    if (local.isEmpty() || domain.isEmpty()) return false
    val dot = domain.indexOf('.')
    return dot > 0 && dot < domain.lastIndex
}

/** An account is a duplicate only when both the email AND the provider match: one email may hold accounts on several providers. */
fun duplicateEmailAccount(accounts: List<Account>, email: String, provider: Provider, exceptId: Long? = null): Account? {
    val key = normalizeEmail(email)
    if (key.isEmpty()) return null
    return accounts.firstOrNull { it.id != exceptId && it.provider == provider && normalizeEmail(it.email) == key }
}
