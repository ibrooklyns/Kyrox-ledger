package com.kyrox.ledger

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

const val BACKUP_FORMAT = "ai-account-ledger-backup"
const val BACKUP_VERSION = 2

private const val MAX_BACKUP_BYTES = 48L * 1024 * 1024
private const val MAX_PHOTO_BYTES = 2L * 1024 * 1024
private const val MAX_PLAIN_BYTES = 96L * 1024 * 1024

/** Shown to the user as-is, so keep these short and plain. */
class BackupException(message: String) : Exception(message)

private const val NOT_A_BACKUP = "That isn't a valid backup file"

class BackupAccount(val account: Account, val photoBytes: ByteArray?)

/**
 * Which parts a backup holds. Accounts = profiles, groups, models, power ratings and cooling (reset)
 * times. History = every check-in/task, the activity log and work threads. Projects = projects and tasks.
 */
data class BackupParts(val accounts: Boolean = true, val history: Boolean = true, val projects: Boolean = true) {
    val any: Boolean get() = accounts || history || projects
    val all: Boolean get() = accounts && history && projects
    fun names(): List<String> = listOfNotNull(
        "Accounts".takeIf { accounts }, "History".takeIf { history }, "Projects".takeIf { projects }
    )
}

/** The "last task with title" of one account, stored with History so a History-only restore keeps it. */
data class AccountLastTask(
    val accountId: Long, val lastTask: String, val taskTitle: String,
    val lastCheckIn: Long, val currentCheckInId: Long
)

/** A backup file that has been read and fully checked, ready to be restored. */
class BackupData(
    val createdAt: Long,
    val accounts: List<BackupAccount>,
    val history: List<HistoryEntry>,
    val groups: List<GroupInfo>,
    val models: List<String>,
    val lastExpanded: Long?,
    val threads: List<WorkThread> = emptyList(),
    val checkpoints: List<Checkpoint> = emptyList(),
    val bookings: List<SlotBooking> = emptyList(),
    val projectsJson: String? = null,
    val ratings: List<WindowRating> = emptyList(),
    val lastTasks: List<AccountLastTask> = emptyList(),
    val parts: BackupParts = BackupParts()
)

/** What the restore confirmation shows before anything is replaced. */
data class RestorePreview(val accounts: Int, val history: Int, val createdAt: Long, val parts: BackupParts = BackupParts())

/**
 * Backup = one JSON file with accounts (profile pictures included), history, groups, model list,
 * and the optional Projects JSON payload. It is written and read through the system file picker (Storage Access Framework),
 * so it works with whatever storage or cloud app the phone offers.
 */
object LedgerBackup {

    // ---- file access (SAF) -------------------------------------------------------------------

    /** Writes the whole file; on failure the half-written file is removed again if possible. */
    fun writeFile(ctx: Context, uri: Uri, bytes: ByteArray) {
        try {
            val out = ctx.contentResolver.openOutputStream(uri, "wt")
                ?: throw IOException("No output stream")
            out.use {
                it.write(bytes)
                it.flush()
            }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, uri) }
            throw e
        }
    }

    /** Reads the picked file and checks it is an encrypted ledger backup (not yet decrypted). */
    fun readFile(ctx: Context, uri: Uri): ByteArray {
        val opened = try {
            ctx.contentResolver.openInputStream(uri)
        } catch (e: Exception) {
            null
        }
        val stream = opened ?: throw BackupException("Couldn't open that file")
        val bytes = try {
            stream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BACKUP_BYTES) throw BackupException(NOT_A_BACKUP)
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("Couldn't read that file")
        }
        if (!BackupCrypto.looksEncrypted(bytes)) throw BackupException(NOT_A_BACKUP)
        return bytes
    }

    /** JSON -> gzip -> AES-256-GCM with a key derived from [password]. */
    fun build(s: LedgerSnapshot, now: Long, password: CharArray): ByteArray {
        val json = toJson(s, now).toByteArray(Charsets.UTF_8)
        val packed = ByteArrayOutputStream().also { bos ->
            GZIPOutputStream(bos).use { it.write(json) }
        }.toByteArray()
        return BackupCrypto.encrypt(packed, password)
    }

    /** Decrypts and fully validates a file from [readFile]. A wrong password is reported as such. */
    fun open(file: ByteArray, password: CharArray): BackupData {
        val packed = BackupCrypto.decrypt(file, password)
        val json = try {
            GZIPInputStream(ByteArrayInputStream(packed)).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_PLAIN_BYTES) throw BackupException(NOT_A_BACKUP)
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(NOT_A_BACKUP)
        }
        return parse(String(json, Charsets.UTF_8))
    }

    // ---- export ------------------------------------------------------------------------------

    fun toJson(s: LedgerSnapshot, now: Long): String {
        val root = JSONObject()
        root.put("format", BACKUP_FORMAT)
        root.put("version", BACKUP_VERSION)
        root.put("createdAt", now)
        val parts = s.parts
        root.put("parts", JSONArray().apply {
            if (parts.accounts) put("accounts")
            if (parts.history) put("history")
            if (parts.projects) put("projects")
        })

        val accounts = JSONArray()
        for (a in if (parts.accounts) s.accounts else emptyList()) {
            val o = JSONObject()
            o.put("id", a.id)
            o.put("name", a.name)
            o.put("email", a.email)
            o.put("group", a.group)
            o.put("note", a.note)
            o.put("active", a.active)
            o.put("notifyOn", a.notifyOn)
            o.put("quietAlerts", a.quietAlerts)
            o.put("resetAt", a.resetAt)
            o.put("limited", a.limited)
            o.put("openRun", a.openRun)
            o.put("prevOpenRun", a.prevOpenRun)
            o.put("currentCheckInId", a.currentCheckInId)
            o.put("prevCurrentCheckInId", a.prevCurrentCheckInId)
            o.put("lastTask", a.lastTask)
            o.put("taskTitle", a.taskTitle)
            o.put("lastCheckIn", a.lastCheckIn)
            o.put("position", a.position)
            o.put("provider", a.provider.name)
            o.put("undoHistId", a.undoHistId)
            o.put("prevResetAt", a.prevResetAt)
            o.put("prevActive", a.prevActive)
            o.put("prevTask", a.prevTask)
            o.put("prevTaskTitle", a.prevTaskTitle)
            o.put("prevCheckIn", a.prevCheckIn)
            o.put("model", a.model)
            o.put("plan", a.plan.name)
            o.put("bestFor", skillsToCsv(a.bestFor))
            a.budget?.let { if (it.isFinite()) o.put("budget", it) }
            a.billingDay?.takeIf { it in 1..31 }?.let { o.put("billingDay", it) }
            animalIdOf(a.photo)?.let { o.put("animal", it) }
            orbSeedOf(a.photo)?.let { o.put("orb", it) }
            readPhoto(a.photo)?.let { o.put("photo", Base64.encodeToString(it, Base64.NO_WRAP)) }
            accounts.put(o)
        }
        root.put("accounts", accounts)

        // Power ratings belong to the Accounts part.
        val ratings = JSONArray()
        if (parts.accounts) for (r in s.ratings) ratings.put(
            JSONObject().put("accountId", r.accountId).put("histId", r.histId).put("ts", r.ts)
                .put("lasted", r.lasted ?: JSONObject.NULL).put("outcome", r.outcome ?: JSONObject.NULL)
                .put("understood", r.understood ?: JSONObject.NULL).put("context", r.context ?: JSONObject.NULL)
                .put("speed", r.speed ?: JSONObject.NULL)
        )
        root.put("ratings", ratings)

        // The last task (and its title) of each account is kept with History as well.
        val lastTasks = JSONArray()
        if (parts.history) for (a in s.accounts) lastTasks.put(
            JSONObject().put("id", a.id).put("lastTask", a.lastTask).put("taskTitle", a.taskTitle)
                .put("lastCheckIn", a.lastCheckIn).put("currentCheckInId", a.currentCheckInId)
        )
        root.put("lastTasks", lastTasks)

        val history = JSONArray()
        for (h in if (parts.history) s.history else emptyList()) {
            history.put(
                JSONObject().put("id", h.id).put("accountId", h.accountId)
                    .put("ts", h.ts).put("task", h.task)
                    .put("threadId", h.threadId ?: JSONObject.NULL).put("kind", h.kind ?: JSONObject.NULL)
                    .put("pinned", h.pinned).put("via", h.via ?: JSONObject.NULL)
                    .put("fromAccountId", h.fromAccountId ?: JSONObject.NULL)
            )
        }
        root.put("history", history)
        val threads = JSONArray()
        for (t in if (parts.history) s.threads else emptyList()) threads.put(JSONObject().put("id", t.id).put("title", t.title)
            .put("status", t.status.name).put("priority", t.priority)
            .put("due", t.due ?: JSONObject.NULL).put("preferredProvider", t.preferredProvider?.name ?: JSONObject.NULL)
            .put("nextStep", t.nextStep).put("createdAt", t.createdAt).put("updatedAt", t.updatedAt)
            .put("source", t.source).put("briefGoal", t.briefGoal)
            .put("briefDecisions", t.briefDecisions).put("briefState", t.briefState)
            .put("briefAt", t.briefAt).put("needs", t.needs?.name ?: JSONObject.NULL))
        root.put("threads", threads)

        val checkpoints = JSONArray()
        for (c in if (parts.history) s.checkpoints else emptyList()) checkpoints.put(JSONObject().put("id", c.id).put("threadId", c.threadId)
            .put("accountId", c.accountId ?: JSONObject.NULL).put("provider", c.provider.name)
            .put("ts", c.ts).put("text", c.text).put("source", c.source))
        root.put("checkpoints", checkpoints)

        val bookings = JSONArray()
        for (b in if (parts.history) s.bookings else emptyList()) bookings.put(JSONObject().put("id", b.id).put("threadId", b.threadId)
            .put("accountId", b.accountId).put("slotAt", b.slotAt).put("createdAt", b.createdAt).put("done", b.done))
        root.put("bookings", bookings)

        val groups = JSONArray()
        for (g in if (parts.accounts) s.groups else emptyList()) groups.put(JSONObject().put("name", g.name).put("description", g.description))
        root.put("groups", groups)

        val models = JSONArray()
        if (parts.accounts) for (m in s.models) models.put(m)
        root.put("models", models)

        if (parts.accounts) s.lastExpanded?.let { root.put("lastExpanded", it) }
        // Optional for backwards compatibility: older backups omit Projects entirely.
        if (parts.projects) s.projectsJson?.let { root.put("projects_json", it.ifBlank { "[]" }) }
        return root.toString()
    }

    private fun readPhoto(path: String): ByteArray? {
        if (path.isEmpty()) return null
        return runCatching {
            val f = File(path)
            if (f.isFile && f.length() in 1..MAX_PHOTO_BYTES) f.readBytes() else null
        }.getOrNull()
    }

    // ---- import ------------------------------------------------------------------------------

    /** Checks the whole file before anything is touched; a half-valid backup is rejected, not partly applied. */
    fun parse(text: String): BackupData {
        val root = try {
            JSONObject(text.removePrefix("\uFEFF"))
        } catch (e: Exception) {
            throw BackupException(NOT_A_BACKUP)
        }
        if (root.optString("format") != BACKUP_FORMAT) throw BackupException(NOT_A_BACKUP)
        val version = root.optInt("version", 0)
        if (version < 1) throw BackupException(NOT_A_BACKUP)
        if (version > BACKUP_VERSION) throw BackupException("This backup was made by a newer version of the app")

        try {
            // Version 1 files have no "parts": they hold accounts and history, and projects only if present.
            val hasProjects = root.has("projects_json") && !root.isNull("projects_json")
            val partsArr = root.optJSONArray("parts")
            val declared = if (partsArr != null) {
                val names = (0 until partsArr.length()).map { partsArr.optString(it) }.toSet()
                BackupParts("accounts" in names, "history" in names, "projects" in names)
            } else BackupParts(true, true, hasProjects)
            val accounts = ArrayList<BackupAccount>()
            val accountIds = HashSet<Long>()
            val accArr = if (declared.accounts) root.getJSONArray("accounts") else JSONArray()
            for (i in 0 until accArr.length()) {
                val o = accArr.getJSONObject(i)
                val id = o.getLong("id")
                if (id <= 0L || !accountIds.add(id)) throw BackupException(NOT_A_BACKUP)
                val account = Account(
                    id = id,
                    name = o.getString("name"),
                    email = o.getString("email"),
                    group = o.optString("group", ""),
                    note = o.optString("note", ""),
                    active = o.optBoolean("active", true),
                    notifyOn = o.optBoolean("notifyOn", true),
                    quietAlerts = o.optBoolean("quietAlerts", false),
                    resetAt = o.optLong("resetAt", 0L),
                    limited = o.optBoolean("limited", false),
                    openRun = o.optBoolean("openRun", false),
                    prevOpenRun = o.optBoolean("prevOpenRun", false),
                    lastTask = o.optString("lastTask", ""),
                    taskTitle = o.optString("taskTitle", ""),
                    lastCheckIn = o.optLong("lastCheckIn", 0L),
                    position = o.optInt("position", i),
                    provider = Provider.fromDb(o.optString("provider", "CLAUDE")),
                    photo = o.optString("animal", "").let { an ->
                        if (an.isNotEmpty()) ANIMAL_PREFIX + an
                        else o.optString("orb", "").let { ob -> if (ob.isNotEmpty()) ORB_PREFIX + ob else "" }
                    },
                    undoHistId = o.optLong("undoHistId", 0L),
                    prevResetAt = o.optLong("prevResetAt", 0L),
                    prevActive = o.optBoolean("prevActive", true),
                    prevTask = o.optString("prevTask", ""),
                    prevTaskTitle = o.optString("prevTaskTitle", ""),
                    prevCheckIn = o.optLong("prevCheckIn", 0L),
                    model = o.optString("model", ""),
                    plan = Plan.fromDb(o.optString("plan", "FREE")),
                    budget = if (o.has("budget") && !o.isNull("budget")) o.getDouble("budget") else null,
                    billingDay = o.optInt("billingDay", 0).takeIf { it in 1..31 },
                    bestFor = skillsFromCsv(o.optString("bestFor", "")),
                    currentCheckInId = o.optLong("currentCheckInId", 0L),
                    prevCurrentCheckInId = o.optLong("prevCurrentCheckInId", 0L)
                )
                // A damaged picture only loses the picture, never the account.
                val photo = if (o.has("photo") && !o.isNull("photo")) {
                    runCatching { Base64.decode(o.getString("photo"), Base64.DEFAULT) }
                        .getOrNull()?.takeIf { it.isNotEmpty() && it.size <= MAX_PHOTO_BYTES }
                } else null
                accounts.add(BackupAccount(account.withTaskTitles(), photo))
            }

            val history = ArrayList<HistoryEntry>()
            val historyIds = HashSet<Long>()
            val hisArr = if (declared.history) root.getJSONArray("history") else JSONArray()
            for (i in 0 until hisArr.length()) {
                val o = hisArr.getJSONObject(i)
                val id = o.getLong("id")
                if (id <= 0L || !historyIds.add(id)) throw BackupException(NOT_A_BACKUP)
                history.add(HistoryEntry(id, o.getLong("accountId"), o.getLong("ts"), o.optString("task", ""),
                    o.opt("threadId").takeUnless { it == JSONObject.NULL }?.let { o.optLong("threadId") },
                    o.opt("kind").takeUnless { it == JSONObject.NULL }?.let { o.optString("kind") },
                    o.optBoolean("pinned", false),
                    o.opt("via").takeUnless { it == JSONObject.NULL }?.let { o.optString("via") },
                    o.opt("fromAccountId").takeUnless { it == null || it == JSONObject.NULL }?.let { o.optLong("fromAccountId") }))
            }

            // A backup from before check-ins had a pointer (or with a stale one): the account's newest check-in.
            for (i in accounts.indices) {
                if (!declared.history) break
                val acc = accounts[i].account
                if (acc.currentCheckInId in historyIds) continue
                val newest = history
                    .filter { it.accountId == acc.id && (it.kind == null || it.kind == "CHECK_IN") }
                    .maxWithOrNull(compareBy<HistoryEntry> { it.ts }.thenBy { it.id })
                accounts[i] = BackupAccount(acc.copy(currentCheckInId = newest?.id ?: 0L), accounts[i].photoBytes)
            }

            val groups = ArrayList<GroupInfo>()
            root.optJSONArray("groups")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val name = o.getString("name").trim()
                    if (name.isNotEmpty()) groups.add(GroupInfo(name, o.optString("description", "")))
                }
            }

            val models = ArrayList<String>()
            root.optJSONArray("models")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val m = arr.getString(i).trim()
                    if (m.isNotEmpty()) models.add(m)
                }
            }

            val lastExpanded = if (root.has("lastExpanded") && !root.isNull("lastExpanded"))
                root.getLong("lastExpanded").takeIf { it in accountIds } else null

            val threads = ArrayList<WorkThread>()
            root.optJSONArray("threads")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    threads += WorkThread(o.optLong("id"), o.optString("title"),
                        runCatching { ThreadStatus.valueOf(o.optString("status", "ACTIVE")) }.getOrDefault(ThreadStatus.ACTIVE),
                        o.optInt("priority", 2).coerceIn(1,3),
                        o.opt("due").takeUnless { it == JSONObject.NULL }?.let { o.optLong("due") },
                        o.opt("preferredProvider").takeUnless { it == JSONObject.NULL }?.let { Provider.fromDb(o.optString("preferredProvider")) },
                        o.optString("nextStep"), o.optLong("createdAt"), o.optLong("updatedAt"), o.optString("source", ""),
                        o.optString("briefGoal", ""), o.optString("briefDecisions", ""), o.optString("briefState", ""),
                        o.optLong("briefAt", 0L), Skill.fromDb(o.optString("needs", "")))
                }
            }
            val threadIds = threads.map { it.id }.filter { it > 0L }.toSet()
            val checkpoints = ArrayList<Checkpoint>()
            val checkpointIds = HashSet<Long>()
            root.optJSONArray("checkpoints")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optLong("id")
                    val threadId = o.optLong("threadId")
                    val accountId = o.opt("accountId").takeUnless { it == JSONObject.NULL }?.let { o.optLong("accountId") }
                    if (id <= 0L || !checkpointIds.add(id) || threadId !in threadIds ||
                        (declared.accounts && accountId != null && accountId !in accountIds)) throw BackupException(NOT_A_BACKUP)
                    checkpoints += Checkpoint(id, threadId, accountId,
                        Provider.fromDb(o.optString("provider", "")), o.optLong("ts"),
                        o.optString("text").takeLast(CHECKPOINT_MAX), o.optString("source", CheckpointSource.MANUAL))
                }
            }
            val bookings = ArrayList<SlotBooking>()
            val bookingIds = HashSet<Long>()
            root.optJSONArray("bookings")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optLong("id")
                    val threadId = o.optLong("threadId")
                    val accountId = o.optLong("accountId")
                    if (id <= 0L || !bookingIds.add(id) || threadId !in threadIds || (declared.accounts && accountId !in accountIds)) {
                        throw BackupException(NOT_A_BACKUP)
                    }
                    bookings += SlotBooking(id, threadId, accountId, o.optLong("slotAt"), o.optLong("createdAt"), o.optBoolean("done", false))
                }
            }
            val ratings = ArrayList<WindowRating>()
            root.optJSONArray("ratings")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val accountId = o.optLong("accountId")
                    if (accountId !in accountIds) continue
                    fun n(k: String): Int? = if (o.has(k) && !o.isNull(k)) o.optInt(k) else null
                    ratings += WindowRating(accountId, o.optLong("histId"), o.optLong("ts"),
                        n("lasted"), n("outcome"), n("understood"), n("context"), n("speed"))
                }
            }
            val lastTasks = ArrayList<AccountLastTask>()
            if (declared.history) root.optJSONArray("lastTasks")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optLong("id")
                    if (id <= 0L) continue
                    lastTasks += AccountLastTask(id, o.optString("lastTask", ""), o.optString("taskTitle", ""),
                        o.optLong("lastCheckIn", 0L), o.optLong("currentCheckInId", 0L))
                }
            }
            val projectsJson = if (root.has("projects_json") && !root.isNull("projects_json")) {
                val rawProjects = root.get("projects_json")
                if (rawProjects !is String) throw BackupException(NOT_A_BACKUP)
                // Validate JSON structure now; detailed account reference cleanup occurs at restore.
                JSONArray(rawProjects)
                rawProjects
            } else null
            return BackupData(root.optLong("createdAt", 0L), accounts, history, groups, models, lastExpanded, threads, checkpoints, bookings, projectsJson,
                ratings, lastTasks, declared.copy(projects = declared.projects && projectsJson != null))
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(NOT_A_BACKUP)
        }
    }
}

/**
 * File layout: "LDGRBK" + version(1) + PBKDF2 iterations(4) + salt(16) + iv(12) + AES-256-GCM
 * ciphertext. The header is authenticated too, so any change to the file makes it fail to open.
 * Nothing here is stored: the password is only used to derive the key and is never written anywhere.
 */
object BackupCrypto {
    private val MAGIC = "LDGRBK".toByteArray(Charsets.US_ASCII)
    private const val FORMAT = 1
    private const val ITERATIONS = 200_000
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private val HEADER_LEN = MAGIC.size + 1 + 4 + SALT_LEN + IV_LEN

    const val MIN_PASSWORD = 8

    fun looksEncrypted(file: ByteArray): Boolean =
        file.size > HEADER_LEN + 16 && MAGIC.indices.all { file[it] == MAGIC[it] }

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(raw, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun encrypt(plain: ByteArray, password: CharArray): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rnd.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { rnd.nextBytes(it) }
        val header = ByteArrayOutputStream().apply {
            write(MAGIC)
            write(FORMAT)
            write(byteArrayOf(
                (ITERATIONS ushr 24).toByte(), (ITERATIONS ushr 16).toByte(),
                (ITERATIONS ushr 8).toByte(), ITERATIONS.toByte()
            ))
            write(salt)
            write(iv)
        }.toByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, ITERATIONS), GCMParameterSpec(128, iv))
        cipher.updateAAD(header)
        return header + cipher.doFinal(plain)
    }

    fun decrypt(file: ByteArray, password: CharArray): ByteArray {
        if (!looksEncrypted(file)) throw BackupException("That isn't a valid backup file")
        var o = MAGIC.size
        if (file[o++].toInt() != FORMAT) throw BackupException("This backup was made by a newer version of the app")
        var iterations = 0
        repeat(4) { iterations = (iterations shl 8) or (file[o++].toInt() and 0xFF) }
        if (iterations !in 10_000..2_000_000) throw BackupException("That isn't a valid backup file")
        val salt = file.copyOfRange(o, o + SALT_LEN); o += SALT_LEN
        val iv = file.copyOfRange(o, o + IV_LEN); o += IV_LEN
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
            cipher.updateAAD(file, 0, HEADER_LEN)
            cipher.doFinal(file, HEADER_LEN, file.size - HEADER_LEN)
        } catch (e: javax.crypto.AEADBadTagException) {
            throw BackupException("Wrong password, or the file is damaged")
        } catch (e: Exception) {
            throw BackupException("Couldn't decrypt that file")
        }
    }
}
