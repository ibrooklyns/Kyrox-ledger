package com.kyrox.ledger

// ---------------------------------------------------------------------------------------------
// Prompt packs: ready-made prompts with {{variables}}, bundled inside the app (nothing is downloaded).
// "Installing" a pack copies its prompts onto the board, each tagged with the pack id in PromptCard.pack.
// Removing a pack deletes only the cards that still carry that id: a prompt the person edited or
// duplicated becomes their own (pack = "") and is kept.
// ---------------------------------------------------------------------------------------------

class PromptPackDef(
    val id: String,
    val name: String,
    /** One line shown under the pack name in the Prompt packs sheet. */
    val blurb: String,
    /** Title to body, in the order they are added to the board. */
    val prompts: List<Pair<String, String>>
)

val PROMPT_PACKS: List<PromptPackDef> = listOf(
    PromptPackDef(
        "everyday", "Everyday", "Explain, summarise, translate, plan",
        listOf(
            "Explain simply" to "Explain {{topic}} like I'm {{age}}. Use one everyday example.",
            "Summarise" to "Summarise the text below in {{count}} bullet points. Keep only what matters.\n\n{{text}}",
            "Translate" to "Translate the text below into {{language}}. Keep the tone {{tone}}.\n\n{{text}}",
            "Rewrite in my tone" to "Rewrite the text below in a {{tone}} tone. Keep the meaning and keep it short.\n\n{{text}}",
            "Fix and polish" to "Fix the grammar and clarity of the text below. Change as little as possible, then list what you changed.\n\n{{text}}",
            "Continue on a new account" to "I'm continuing a task from another chat. Task: {{task}}. Done so far: {{progress}}. Next step: {{next}}. Ask me anything that's missing before you start.",
            "Write an email" to "Write an email to {{recipient}} about {{subject}}. Tone: {{tone}}. Keep it under {{words}} words.",
            "Plan my time" to "Plan my {{timeframe}}. I have {{hours}} hours. Goals: {{goals}}. Give me a simple schedule.",
            "Compare options" to "Compare {{first}} and {{second}} for {{purpose}}. Use a short table, then give a clear recommendation.",
            "Find the bug" to "Find the bug in the {{language}} code below. Explain the cause in plain words, then show the fix.\n\n{{code}}"
        )
    ),
    PromptPackDef(
        "image", "Image editing", "Backgrounds, retouch, restore, product shots",
        listOf(
            "Swap the background" to "Replace the background with {{scene}}. Keep the subject, pose and outfit exactly as they are. Match the new lighting to the subject so it looks natural.",
            "Natural retouch" to "Retouch this portrait with a light touch: remove blemishes and soften under-eye shadows, but keep real skin texture and the person's exact face. No plastic look.",
            "Remove an object" to "Remove the {{object}} from the {{location}} of the photo. Rebuild what's behind it so it looks untouched. Leave everything else exactly the same.",
            "Professional headshot" to "Turn this photo into a professional {{style}} headshot. Preserve the exact face, hairstyle and identity. Use soft neutral studio lighting and a {{background}} background.",
            "Restore an old photo" to "Restore this old photo: repair scratches and tears, reduce noise and fading, and sharpen details gently. Keep the original faces and keep it {{look}}. Don't add anything that wasn't there.",
            "Product photo clean-up" to "Place this product on a {{background}} background for {{platform}}. Keep the product's shape, colour and label identical. Add a soft, natural shadow underneath.",
            "Colour grade" to "Colour grade this photo in the style of {{reference}}. Adjust tones and contrast only. Keep the composition and the subject unchanged.",
            "Change the lighting" to "Relight this photo with {{lighting}}. Keep the subject, pose and background unchanged. Make shadows and highlights look natural."
        )
    ),
    PromptPackDef(
        "video", "Video", "Shot lists, hooks, clips, captions",
        listOf(
            "Idea to shot list" to "Turn this video idea into a shot list: {{idea}}. Make it {{seconds}} seconds long. For each shot give the timing, what's on screen and the camera angle.",
            "One AI video shot" to "Cinematic shot of {{subject}} {{action}}, in {{setting}}. Camera: {{camera}}. Style: {{style}}. One clear action, 5 seconds.",
            "Cut a long video into clips" to "Here is the transcript of my {{length}} video. Find the {{count}} best moments for short clips. For each give a start and end time, a hook line and why it works.\n\n{{transcript}}",
            "Scroll-stopping hooks" to "Write {{count}} opening hooks for a short video about {{topic}}. Each under 10 words. Mix questions, bold claims and surprising facts.",
            "Script to captions" to "Turn this script into short on-screen captions, {{words}} words at most each, split where a speaker would naturally pause.\n\n{{script}}",
            "Edit plan for raw footage" to "I have raw footage of {{subject}}. Suggest a simple edit plan: what to cut, the pacing, where to add b-roll, and which music mood fits a {{platform}} video.",
            "B-roll ideas" to "Read this script and suggest b-roll for each line. Keep every idea easy to film with a phone.\n\n{{script}}",
            "Title and description" to "Write 5 titles and one description for a {{platform}} video about {{topic}}. Add 5 relevant hashtags. Keep the tone {{tone}}."
        )
    ),
    PromptPackDef(
        "coding", "Coding", "Debug, review, tests, docs, convert",
        listOf(
            "Find the bug" to "Find the bug in this {{language}} code. Explain the cause in plain words, then show the smallest fix. Don't rewrite everything.\n\n{{code}}",
            "Explain an error" to "I'm getting this error: {{error}}\n\nHere's the code around it:\n{{code}}\n\nExplain what's breaking, the most likely cause, and how to fix it.",
            "Code review" to "Review this {{language}} code as a senior engineer. List problems by severity: critical, suggestion, nice-to-have. Cover bugs, security, readability and performance.\n\n{{code}}",
            "Explain this code" to "Explain this {{language}} code line by line as if I'm a beginner. Then summarise what it does in two sentences.\n\n{{code}}",
            "Write tests" to "Write unit tests for this {{language}} function using {{framework}}. Cover normal cases, edge cases and failures. Use clear test names.\n\n{{code}}",
            "Refactor" to "Refactor this {{language}} code to be cleaner and easier to read without changing what it does. Explain each change briefly.\n\n{{code}}",
            "Write documentation" to "Write documentation for this {{language}} code: a short description, the parameters, the return value and one usage example.\n\n{{code}}",
            "Convert to another language" to "Convert this code from {{from}} to {{to}}. Keep the same behaviour and use the common style of {{to}}. Note anything that doesn't translate directly.\n\n{{code}}",
            "Regex or SQL helper" to "Write a {{tool}} for this: {{goal}}. Explain how it works piece by piece and give two test examples.",
            "Commit message" to "Write a clear commit message for these changes: one short summary line, then a few bullet points on what changed and why.\n\n{{changes}}"
        )
    ),
    PromptPackDef(
        "writing", "Writing and social", "Replies, posts, captions, bios",
        listOf(
            "Polite reply" to "Write a polite reply to the message below. My answer is: {{answer}}. Keep it {{tone}} and short.\n\n{{message}}",
            "Calm rewrite" to "Rewrite this message so it sounds calm and constructive, without changing what I'm asking for.\n\n{{message}}",
            "Social post" to "Write a {{platform}} post about {{topic}} for {{audience}}. Start with a strong first line, keep it under {{words}} words and end with a question.",
            "Caption ideas" to "Give me {{count}} caption ideas for a photo of {{subject}}. Mix short, funny and thoughtful ones.",
            "Short bio" to "Write a short bio for me. I'm a {{job}} who {{about}}. Write it in the {{person}} person, under {{words}} words.",
            "Blog outline" to "Create an outline for a blog post about {{topic}} for {{audience}}. Give a title, a hook, 5 sections with key points and a closing.",
            "Make it shorter" to "Cut this text to {{words}} words. Keep the key points and the tone.\n\n{{text}}",
            "Headline ideas" to "Give me 10 headline options for {{topic}}. Mix curiosity, numbers and a direct benefit."
        )
    ),
    PromptPackDef(
        "study", "Study and learning", "Flashcards, plans, quizzes, feedback",
        listOf(
            "Beginner explanation" to "Explain {{topic}} to a complete beginner. Use one everyday example, then ask me 3 short questions to check I understood.",
            "Flashcards" to "Turn these notes into {{count}} flashcards in a two-column table: question and answer.\n\n{{notes}}",
            "Study plan" to "Make a study plan for {{subject}}. My exam is in {{days}} days and I can study {{hours}} hours a day. Show a day-by-day plan with short reviews.",
            "Quiz me" to "Quiz me on {{topic}} with {{count}} questions, one at a time. Wait for my answer, then tell me if I'm right and explain.",
            "Learn a skill in 30 days" to "Create a 30-day plan to learn {{skill}} from zero, with {{minutes}} minutes a day. Give a weekly goal and one small task per day.",
            "Simplify a text" to "Rewrite this text in simple words a {{level}} student would understand. Keep all the important points.\n\n{{text}}",
            "Essay feedback" to "Give me feedback on this essay. Check the argument, structure and clarity. List the 3 biggest improvements first.\n\n{{essay}}",
            "What's the difference" to "Explain the difference between {{first}} and {{second}} in simple words. Use a short table and one example for each."
        )
    ),
    PromptPackDef(
        "work", "Work and career", "Plans, meetings, resume, interviews",
        listOf(
            "To-do list into a plan" to "Turn this messy to-do list into a clear plan for {{timeframe}}. Group by priority and give each item an estimate.\n\n{{list}}",
            "Meeting notes to actions" to "Turn these meeting notes into a short summary, the decisions made, and action items with owners and deadlines.\n\n{{notes}}",
            "Resume bullets" to "Rewrite these resume bullets for a {{role}} role. Start each with a strong verb and show results where possible.\n\n{{bullets}}",
            "Cover letter" to "Write a short cover letter for the {{role}} role at {{company}}. Use my background: {{background}}. Keep it under {{words}} words and make it sound human.",
            "Interview practice" to "Act as an interviewer for a {{role}} position. Ask me one question at a time, wait for my answer, then give short feedback.",
            "Hard conversation" to "Help me prepare a calm conversation with {{person}} about {{issue}}. Give me an opening line, three key points and how to respond if they get defensive.",
            "Summarise and reply" to "Summarise this email in 3 bullets and write a polite reply. My answer is: {{answer}}.\n\n{{email}}",
            "Decision helper" to "Help me decide: {{decision}}. List the pros and cons of each option, what I may be missing, and your recommendation based on {{priority}}."
        )
    )
)

fun promptPackById(id: String): PromptPackDef? = PROMPT_PACKS.firstOrNull { it.id == id }

/** Ids of the packs that still have at least one card on the board (or in the archive). */
fun installedPackIds(list: List<PromptCard>): Set<String> =
    list.mapNotNull { it.pack.ifEmpty { null } }.toSet()

/** Adds the pack's prompts at the end of [list]. Does nothing when the pack is already installed. */
fun installPack(list: List<PromptCard>, pack: PromptPackDef, now: Long): List<PromptCard> {
    if (list.any { it.pack == pack.id }) return list
    val first = nextPromptId(list)
    val added = pack.prompts.mapIndexed { i, (title, body) ->
        PromptCard(
            id = first + i, title = title, body = body, createdAt = now + i,
            pack = pack.id, name = promptNameFrom(body)
        )
    }
    return list + added
}

/** Removes the cards that still belong to the pack. Prompts the person edited or duplicated stay. */
fun removePack(list: List<PromptCard>, packId: String): List<PromptCard> =
    list.filter { it.pack != packId }
