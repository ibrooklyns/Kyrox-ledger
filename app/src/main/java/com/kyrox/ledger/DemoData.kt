package com.kyrox.ledger

import kotlin.random.Random

/** Creates a disposable, realistic-looking ledger. This file never uses the real repository. */
object DemoData {
    private val names = arrayOf(
        "Alex Morgan", "Jamie Chen", "Taylor Brooks", "Riley Patel", "Jordan Rivera",
        "Casey Nguyen", "Morgan Reed", "Avery Kim", "Sam Carter", "Drew Bennett",
        "Quinn Foster", "Robin Ellis", "Skyler James", "Cameron Wells", "Parker Lane",
        "Emerson Blake", "Rowan Hayes", "Finley Park", "Dakota Gray", "Reese Taylor"
    )
    private val ethiopianNames = arrayOf(
        "Abebe Kebede", "Tigist Alemu", "Dawit Bekele", "Selam Tesfaye", "Yonas Girma",
        "Hana Mekonnen", "Kidus Haile", "Meron Tadesse", "Biruk Assefa", "Liya Worku",
        "Samuel Getachew", "Betelhem Desta", "Nahom Fikadu", "Ruth Demissie", "Eyob Abera",
        "Helen Negash", "Henok Lemma", "Mekdes Teshome", "Natnael Wolde", "Saron Berhanu"
    )
    private const val ETHIOPIAN_PERCENT = 70
    private val taskTitles = arrayOf(
        "Research brief", "Draft proposal", "Code review", "Study notes", "Product plan",
        "Debug session", "Weekly summary", "Marketing copy", "Data analysis", "Brainstorming",
        "Presentation outline", "Writing polish", "API exploration", "Lesson plan", "Compare options"
    )
    private val taskDetails = arrayOf(
        "Collected sources and summarized the key findings.", "Reviewed alternatives and wrote down next steps.",
        "Worked through the edge cases and improved the final result.", "Turned rough notes into a clear, organized draft.",
        "Checked assumptions, refined the approach, and documented decisions.", "Prepared a reusable checklist for the next session.",
        "Explored examples and verified the answer against requirements.", "Made a first pass, then revised for clarity and accuracy."
    )
    private val groupNames = arrayOf("Work", "Learning", "Projects", "Personal", "Creative")
    private val groupDescriptions = arrayOf(
        "Workflows and professional tasks", "Learning, research and practice",
        "Side projects and experiments", "Everyday planning and personal notes",
        "Writing, design and creative ideas"
    )
    private val providers = arrayOf(Provider.CLAUDE, Provider.CHATGPT, Provider.DEEPSEEK)
    private val models = mapOf(
        Provider.CLAUDE to arrayOf("Claude Sonnet 4", "Claude Opus 4", "Claude Haiku 4.5"),
        Provider.CHATGPT to arrayOf("GPT-4o", "GPT-4.1", "o3"),
        Provider.DEEPSEEK to arrayOf("DeepSeek V3", "DeepSeek R1")
    )

    /** One demo prompt: title, body ({{name}} marks a fill-in), tags. */
    private class DemoPrompt(val title: String, val body: String, val tags: List<String>)

    private val promptPool = listOf(
        DemoPrompt("Meeting notes to action items", "Turn these meeting notes into a short summary and a list of action items with an owner and a due date for each:\n\n{{notes}}", listOf("work", "summary")),
        DemoPrompt("Explain like I'm new", "Explain {{topic}} to someone who has never heard of it. Use a simple example and keep it under 150 words.", listOf("learning")),
        DemoPrompt("Polish my writing", "Improve the clarity and flow of the text below. Keep my voice, fix grammar, and do not make it longer:\n\n{{text}}", listOf("writing")),
        DemoPrompt("Code review", "Review this code for bugs, edge cases and readability. List problems first, then suggest a cleaner version:\n\n{{code}}", listOf("code", "work")),
        DemoPrompt("Product description", "Write a friendly 80-word product description for {{product}}. Mention who it is for and one clear benefit.", listOf("marketing", "writing")),
        DemoPrompt("Weekly plan", "Help me plan my week. My goals are {{goals}}. Split them into daily tasks and leave one free evening.", listOf("planning")),
        DemoPrompt("Email reply", "Write a polite, short reply to this email. I want to {{intent}}:\n\n{{email}}", listOf("email", "work")),
        DemoPrompt("Compare options", "Compare {{option_a}} and {{option_b}} in a table: price, strengths, weaknesses and who each one suits best. End with a recommendation.", listOf("research")),
        DemoPrompt("Study quiz", "Create 8 quiz questions about {{subject}} with answers, from easy to hard.", listOf("learning")),
        DemoPrompt("Brainstorm names", "Give me 15 name ideas for {{project}}. Mix short, playful and professional ones, and say why each works.", listOf("creative")),
        DemoPrompt("Debug helper", "Here is an error and the code around it. Explain the cause in plain words, then show the fix:\n\n{{error}}", listOf("code")),
        DemoPrompt("Social post ideas", "Write 5 short social media posts announcing {{news}}. Different tone for each: friendly, bold, funny, calm, curious.", listOf("marketing", "creative")),
        DemoPrompt("Summarize an article", "Summarize the article below in 5 bullet points and one sentence on why it matters:\n\n{{article}}", listOf("summary", "research")),
        DemoPrompt("Interview practice", "Act as an interviewer for a {{role}} job. Ask me one question at a time and give feedback after each answer.", listOf("career")),
        DemoPrompt("Lesson outline", "Build a 45-minute lesson plan on {{topic}} with a hook, three activities and a quick check for understanding.", listOf("learning", "planning")),
        DemoPrompt("Story starter", "Write the opening paragraph of a short story set in {{setting}}. Make the first line impossible to ignore.", listOf("creative", "writing")),
        DemoPrompt("Data cleanup", "Here is a messy list. Remove duplicates, fix capitalization, and return it as a clean CSV:\n\n{{data}}", listOf("data", "work")),
        DemoPrompt("Decision helper", "I'm deciding whether to {{decision}}. Ask me 5 questions that would help me decide, then summarize the pros and cons.", listOf("planning")),
        DemoPrompt("Translate and keep tone", "Translate this into {{language}}. Keep the tone natural and note any phrase that does not translate well:\n\n{{text}}", listOf("writing")),
        DemoPrompt("Presentation outline", "Create a 10-slide outline for a talk about {{topic}}. For each slide give a title and two bullet points.", listOf("work", "planning")),
        DemoPrompt("Recipe from ingredients", "I have {{ingredients}}. Suggest 3 quick dinners and a shopping list for anything missing.", listOf("personal")),
        DemoPrompt("Workout plan", "Create a 4-week beginner workout plan, {{days}} days a week, no equipment, 30 minutes per session.", listOf("personal", "planning"))
    )

    /** A random handful of demo prompts for the Prompt Board; a few pinned, used, or archived so every view has content. */
    internal fun demoPrompts(random: Random, now: Long): List<PromptCard> {
        val count = random.nextInt(9, 14)
        val picked = promptPool.shuffled(random).take(count)
        return picked.mapIndexed { i, d ->
            val uses = if (random.nextInt(100) < 35) 0 else random.nextInt(1, 25)
            PromptCard(
                id = (i + 1).toLong(),
                title = d.title,
                body = d.body,
                pinned = i < 2,
                createdAt = now - (count - i) * random.nextInt(3, 20) * HOUR_MS,
                tags = d.tags,
                archived = i == count - 1,
                uses = uses,
                lastUsed = if (uses == 0) 0L else now - random.nextInt(1, 240) * HOUR_MS,
                name = promptNameFrom(d.body)
            )
        }
    }

    /**
     * Picks [count] unique account names: each one comes from the Ethiopian list with a
     * [ETHIOPIAN_PERCENT]% chance, otherwise from the English-style list. If the chosen list
     * is empty, the other list is used.
     */
    internal fun pickNames(random: Random, count: Int): List<String> {
        val ethiopian = ethiopianNames.toList().shuffled(random).toMutableList()
        val english = names.toList().shuffled(random).toMutableList()
        return List(count) {
            val preferEthiopian = random.nextInt(100) < ETHIOPIAN_PERCENT
            val source = when {
                ethiopian.isEmpty() -> english
                english.isEmpty() -> ethiopian
                preferEthiopian -> ethiopian
                else -> english
            }
            source.removeAt(0)
        }
    }

    /** How well a demo account's windows were rated: LOW accounts are the "already lower rated" ones. */
    internal enum class DemoTier { LOW, MID, HIGH }

    /** Card states the random draw alone rarely produces, so each is guaranteed once (twice for Cooling). */
    internal enum class DemoSpecial { NONE, NOT_IN_USE, COOLING, OPEN_RUN, IDLE }

    internal class DemoSlot(val tier: DemoTier, val special: DemoSpecial) {
        /** These need check-in history behind them (ratings, a recent run, an old last check-in). */
        val needsHistory: Boolean
            get() = tier == DemoTier.LOW || special == DemoSpecial.COOLING ||
                special == DemoSpecial.OPEN_RUN || special == DemoSpecial.IDLE
    }

    /**
     * One slot per demo account: a third of them LOW, a third MID, a third HIGH (shuffled, so no service is
     * always the low one), and each special state on its own account. Needs [count] >= 5 for every state.
     */
    internal fun demoSlots(random: Random, count: Int): List<DemoSlot> {
        val tiers = List(count) { i -> when (i % 3) { 0 -> DemoTier.LOW; 1 -> DemoTier.MID; else -> DemoTier.HIGH } }.shuffled(random)
        val specials = MutableList(count) { DemoSpecial.NONE }
        val wanted = listOf(DemoSpecial.NOT_IN_USE, DemoSpecial.COOLING, DemoSpecial.COOLING, DemoSpecial.OPEN_RUN, DemoSpecial.IDLE)
        (0 until count).shuffled(random).take(wanted.size).forEachIndexed { i, idx -> specials[idx] = wanted[i] }
        return List(count) { DemoSlot(tiers[it], specials[it]) }
    }

    /** A rating of one window. Option numbers follow [RatingQ]; LOW answers sit at the bottom of every scale. */
    internal fun demoRating(random: Random, tier: DemoTier, accountId: Long, histId: Long, ts: Long): WindowRating {
        fun pick(low: IntRange, mid: IntRange, high: IntRange): Int {
            val r = when (tier) { DemoTier.LOW -> low; DemoTier.MID -> mid; DemoTier.HIGH -> high }
            return random.nextInt(r.first, r.last + 1)
        }
        return WindowRating(
            accountId = accountId, histId = histId, ts = ts,
            lasted = pick(1..2, 3..4, 4..5),
            outcome = pick(1..2, 2..3, 3..4),
            understood = pick(1..2, 2..3, 3..4),
            context = pick(1..2, 2..3, 3..4),
            speed = pick(1..2, 2..3, 2..3)
        )
    }

    /** Populate only the supplied demo repository. All randomness is local and refreshed per call. */
    fun populate(repository: LedgerRepository, cycleMinutes: Int, now: Long = System.currentTimeMillis()): Int {
        val random = Random(System.nanoTime())
        groupNames.indices.forEach { i -> repository.addGroup(groupNames[i], groupDescriptions[i]) }
        models.values.flatMap { it.toList() }.distinct().forEach(repository::addModel)

        val count = random.nextInt(12, 16)
        val pickedNames = pickNames(random, count)
        val slots = demoSlots(random, count)
        repeat(count) { index ->
            val slot = slots[index]
            val provider = providers[index % providers.size]
            val plan = if (random.nextInt(100) < 42) Plan.PAID else Plan.FREE
            val group = if (random.nextInt(100) < 72) groupNames.random(random) else ""
            val name = pickedNames[index]
            val emailName = name.lowercase().replace(" ", ".") + random.nextInt(10, 99)
            val budget = if (plan == Plan.PAID) random.nextInt(10, 151).toDouble() else null
            val model = models.getValue(provider).random(random)
            val note = if (random.nextInt(100) < 38) arrayOf(
                "Trialing a few workflows this month.", "Keep prompts and useful outputs organized.",
                "Primary account for research and drafting.", "Comparing features across providers."
            ).random(random) else ""
            val accountId = repository.insert(
                Account(
                    id = 0L, name = name, email = "$emailName@example.com", group = group,
                    note = note, active = true, notifyOn = false, provider = provider,
                    model = model, plan = plan, budget = budget, photo = "",
                    billingDay = if (plan == Plan.PAID) random.nextInt(1, 29) else null,
                    bestFor = if (random.nextInt(100) < 55) Skill.entries.shuffled(random).take(random.nextInt(1, 4)).toSet() else emptySet()
                )
            )
            if (accountId <= 0L) return@repeat

            // 0, 1, 3, or 8 history records gives a mixture of unused and well-used accounts.
            // Low-rated, cooling, running-without-timer and idle accounts always have some history.
            val historyCount = when (random.nextInt(100)) {
                in 0..18 -> 0
                in 19..54 -> 1
                in 55..84 -> 3
                else -> 8
            }.let { if (slot.needsHistory) maxOf(it, 3) else it }
            val intervalDays = random.nextInt(2, 6)
            // Idle: the whole history is weeks old. Cooling / no-timer: the last check-in is minutes ago.
            val idleExtraDays = if (slot.special == DemoSpecial.IDLE) random.nextInt(21, 41) else 0
            val recentLast = slot.special == DemoSpecial.COOLING || slot.special == DemoSpecial.OPEN_RUN
            val checkIns = ArrayList<Pair<Long, Long>>() // history id to time
            repeat(historyCount) { h ->
                val daysAgo = (historyCount - h - 1) * intervalDays + idleExtraDays
                val ts = if (recentLast && h == historyCount - 1) now - random.nextInt(10, 90) * MINUTE_MS
                else now - daysAgo * DAY_MS - random.nextInt(0, 12) * HOUR_MS
                val title = taskTitles.random(random)
                val details = if (random.nextInt(100) < 65) taskDetails.random(random) else ""
                val task = composeTask(title, details)
                val done = repository.checkIn(accountId, task, ts, cycleMinutes, PickKind.LEGACY)
                if (done != null && done.currentCheckInId > 0L) checkIns += done.currentCheckInId to ts
            }
            // Rate the older windows (the newest stays open). Power is not shown to free users, same as in the real app.
            checkIns.dropLast(1).forEach { (histId, ts) ->
                runCatching { repository.saveRating(demoRating(random, slot.tier, accountId, histId, ts + 30 * MINUTE_MS)) }
            }

            // Set an explicit state using the app's real reset window math.
            val account = repository.getAccount(accountId) ?: return@repeat
            when {
                slot.special == DemoSpecial.NOT_IN_USE -> repository.update(account.copy(active = false, resetAt = 0L, limited = false))
                slot.special == DemoSpecial.COOLING ->
                    repository.update(account.copy(limited = true, resetAt = now + random.nextInt(30, 180) * MINUTE_MS))
                slot.special == DemoSpecial.OPEN_RUN -> repository.update(account.copy(openRun = true, resetAt = 0L, limited = false))
                slot.special == DemoSpecial.IDLE ->
                    repository.update(account.copy(resetAt = account.lastCheckIn + maxOf(cycleMinutes, 0) * MINUTE_MS, limited = false))
                historyCount == 0 -> repository.update(account.copy(resetAt = 0L, lastCheckIn = 0L, undoHistId = 0L))
                random.nextInt(3) == 0 -> {
                    val elapsed = random.nextInt(1, maxOf(cycleMinutes, 2))
                    repository.update(account.copy(resetAt = windowEnd(now - elapsed * MINUTE_MS, cycleMinutes)))
                }
                random.nextBoolean() -> repository.update(account.copy(resetAt = now - random.nextInt(1, 48) * HOUR_MS))
                else -> repository.update(account.copy(resetAt = now - random.nextInt(0, 90) * MINUTE_MS))
            }
        }
        // Random sample prompts so the Prompt Board is not empty in demo mode (demo database only).
        runCatching { repository.savePromptsJson(promptsToJson(demoPrompts(random, now))) }
        return count
    }
}
