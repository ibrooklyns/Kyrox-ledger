package com.kyrox.ledger

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.knuddels.jtokkit.Encodings
import com.knuddels.jtokkit.api.Encoding
import com.knuddels.jtokkit.api.EncodingType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------
// Token counts for the Prompt Board. Counted on the phone (no internet, no API key) with OpenAI's
// open-source o200k tokenizer through the jtokkit library. That is exact for ChatGPT and a close
// guide for other AI apps, which split text a little differently. If the tokenizer cannot load,
// the caller keeps the old "characters / 4" estimate, so a count is always shown.
// ---------------------------------------------------------------------------------------------

object PromptTokens {
    private val encoding: Encoding? by lazy {
        try {
            Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.O200K_BASE)
        } catch (_: Throwable) {
            null
        }
    }

    private val cache = object : LinkedHashMap<String, Int>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?) = size > 300
    }

    /** A count already worked out for this exact text, or null. */
    fun cached(body: String): Int? = synchronized(cache) { cache[body] }

    /** Real token count, or null if the tokenizer is unavailable. Slow the first time: call off the main thread. */
    fun count(body: String): Int? {
        cached(body)?.let { return it }
        val enc = encoding ?: return null
        return try {
            enc.countTokens(body).also { n -> synchronized(cache) { cache[body] = n } }
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * The token count for [body]: the quick estimate straight away, replaced by the tokenizer's count a
 * moment later. [settleMs] waits for typing to pause before counting.
 */
@Composable
fun rememberPromptTokens(body: String, settleMs: Long = 0L): Int {
    var n by remember(body) { mutableStateOf(PromptTokens.cached(body) ?: estimatePromptTokens(body)) }
    LaunchedEffect(body) {
        if (PromptTokens.cached(body) == null) {
            if (settleMs > 0) delay(settleMs)
            val c = withContext(Dispatchers.Default) { PromptTokens.count(body) }
            if (c != null) n = c
        }
    }
    return n
}

/** Small "i" link that opens [TokenInfoDialog]. */
@Composable
fun TokenInfoLink(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Outlined.Info, null, tint = p.faint, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text("How token counts work", color = p.faint, fontSize = 12.sp)
    }
}

@Composable
fun TokenInfoDialog(onDismiss: () -> Unit) {
    val p = LocalPalette.current
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("About token counts", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "A token is a small piece of text, about 4 characters or three quarters of a word. AI apps measure " +
                        "your prompt and their replies in tokens.",
                    color = p.sub, fontSize = 14.sp, lineHeight = 19.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "The \u2248 count is worked out on your phone with OpenAI's GPT tokenizer. It needs no internet and " +
                        "nothing is sent anywhere.",
                    color = p.sub, fontSize = 14.sp, lineHeight = 19.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "It matches ChatGPT. Claude, Gemini, Grok and others split text a little differently, so their " +
                        "own count can be a bit higher or lower. Use it as a size guide.",
                    color = p.faint, fontSize = 13.sp, lineHeight = 18.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Got it", color = p.text, fontWeight = FontWeight.SemiBold) }
        }
    )
}
