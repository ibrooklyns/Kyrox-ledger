package com.kyrox.ledger

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class RelayLength(val budget: Int) {
    SHORT(2500), FULL(6000)
}

/** Provider-specific overrides are intentionally empty until measured limits are supplied. */
val RELAY_PROVIDER_BUDGET_OVERRIDES: Map<Provider, Int> = emptyMap()

data class RelayPromptResult(val text: String, val trimmed: Boolean)

fun buildRelayPrompt(
    thread: WorkThread,
    checkpoints: List<Checkpoint>,
    target: Provider,
    fromProvider: Provider?,
    length: RelayLength
): String = buildRelayPromptResult(thread, checkpoints, target, fromProvider, length).text

fun buildRelayPromptResult(
    thread: WorkThread,
    checkpoints: List<Checkpoint>,
    target: Provider,
    fromProvider: Provider?,
    length: RelayLength
): RelayPromptResult {
    val budget = RELAY_PROVIDER_BUDGET_OVERRIDES[target] ?: length.budget
    val header = buildString {
        append("You are continuing work started in another AI assistant. Read this brief; do not restart. Continue from NEXT STEP. Ask one question first only if something is unclear.")
        if (fromProvider != null) append("\nPrevious assistant: ${fromProvider.label}.")
        append("\nTarget assistant: ${target.label}.")
    }
    val sections = mutableListOf<Pair<String, String>>()
    thread.title.trim().takeIf { it.isNotEmpty() }?.let { sections += "PROJECT" to it }
    thread.briefGoal.trim().takeIf { it.isNotEmpty() }?.let { sections += "GOAL" to it }
    thread.briefDecisions.trim().takeIf { it.isNotEmpty() }?.let { sections += "DECISIONS MADE" to it }
    thread.briefState.trim().takeIf { it.isNotEmpty() }?.let { sections += "CURRENT STATE" to it }

    val ordered = checkpoints.sortedByDescending { it.ts }
    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    fun checkpointSection(list: List<Checkpoint>, newestOverride: String? = null): Pair<String, String>? {
        if (list.isEmpty()) return null
        val body = list.mapIndexed { index, checkpoint ->
            val text = if (index == 0 && newestOverride != null) newestOverride else checkpoint.text
            "${checkpoint.provider.label} · ${dateFormat.format(Date(checkpoint.ts))}\n$text"
        }.joinToString("\n\n")
        return "LAST CHECKPOINT" to body
    }
    thread.nextStep.trim().takeIf { it.isNotEmpty() }?.let { sections += "NEXT STEP" to it }

    fun render(items: List<Pair<String, String>>, cp: Pair<String, String>?): String = buildString {
        append(header)
        (items.takeWhile { it.first != "NEXT STEP" } + listOfNotNull(cp) + items.filter { it.first == "NEXT STEP" })
            .forEach { (title, body) -> append("\n\n$title\n$body") }
    }

    var retained = ordered
    var cp = checkpointSection(retained)
    var result = render(sections, cp)
    var trimmed = false
    while (result.length > budget && retained.size > 1) {
        retained = retained.dropLast(1)
        cp = checkpointSection(retained)
        result = render(sections, cp)
        trimmed = true
    }
    if (result.length > budget && retained.isNotEmpty()) {
        val newest = retained.first()
        val fixed = "[earlier part trimmed]\n"
        val baseCp = checkpointSection(retained, fixed)!!
        val fixedResult = render(sections, baseCp)
        val available = (budget - fixedResult.length).coerceAtLeast(0)
        val body = newest.text.takeLast(available)
        cp = checkpointSection(retained, fixed + body)
        result = render(sections, cp)
        trimmed = true
    }
    // If the non-checkpoint brief itself exceeds budget, preserve header, brief fields and NEXT STEP
    // as required; do not silently cut any of those fields.
    return RelayPromptResult(result, trimmed)
}
