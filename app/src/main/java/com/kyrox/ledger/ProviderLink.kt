package com.kyrox.ledger

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Where the provider link on an expanded account card goes: the provider's app when it is installed
 * ([packages]), otherwise the default browser at the provider's site with the account's email as a sign-in hint.
 */
internal object ProviderLink {
    /** Android package of each provider's app. Providers not listed here simply open in the browser. */
    private val packages = mapOf(
        Provider.CLAUDE to "com.anthropic.claude",
        Provider.CHATGPT to "com.openai.chatgpt",
        Provider.GEMINI to "com.google.android.apps.bard",
        Provider.PERPLEXITY to "ai.perplexity.app.android",
        Provider.DEEPSEEK to "com.deepseek.chat",
        Provider.GROK to "ai.x.grok",
        Provider.COPILOT to "com.microsoft.copilot",
        Provider.MISTRAL to "ai.mistral.chat"
    )

    /** Web address per provider (its sign-in / home page); every other one uses its built-in domain. */
    private val sites = mapOf(
        Provider.CLAUDE to "https://claude.ai/login",
        Provider.CHATGPT to "https://chatgpt.com/auth/login",
        Provider.GEMINI to "https://gemini.google.com/app",
        Provider.PERPLEXITY to "https://www.perplexity.ai",
        Provider.DEEPSEEK to "https://chat.deepseek.com",
        Provider.GROK to "https://grok.com",
        Provider.COPILOT to "https://copilot.microsoft.com",
        Provider.MISTRAL to "https://chat.mistral.ai"
    )

    /** False for "Other" (no known site): the card then shows no provider link. */
    fun available(p: Provider): Boolean = p != Provider.OTHER && (sites.containsKey(p) || p.domain.isNotEmpty())

    /** The web address, with this account's email embedded as a login hint. */
    fun url(p: Provider, email: String): String {
        val base = sites[p] ?: "https://${p.domain}"
        if (email.isBlank()) return base
        return Uri.parse(base).buildUpon().appendQueryParameter("login_hint", email).build().toString()
    }

    /** App first, browser second. Never throws: a phone with no browser simply does nothing. */
    fun open(context: Context, p: Provider, email: String) {
        val uri = Uri.parse(url(p, email))
        val pkg = packages[p]
        if (pkg != null) {
            // The app handles the address itself when it is installed and claims the link ...
            val viaApp = Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { context.startActivity(viaApp); return } catch (_: ActivityNotFoundException) { }
            // ... otherwise open the app's start screen when it is installed.
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                try { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: ActivityNotFoundException) { }
            }
        }
        try { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) { }
    }
}
