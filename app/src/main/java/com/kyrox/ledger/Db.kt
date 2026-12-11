package com.kyrox.ledger

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

private class LedgerDb(context: Context, databaseName: String = "ledger.db") :
    SQLiteOpenHelper(context, databaseName, null, 27) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE accounts (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, " +
                "email TEXT NOT NULL, " +
                "grp TEXT NOT NULL DEFAULT '', " +
                "note TEXT NOT NULL DEFAULT '', " +
                "active INTEGER NOT NULL DEFAULT 1, " +
                "notify_on INTEGER NOT NULL DEFAULT 1, " +
                "quiet_alerts INTEGER NOT NULL DEFAULT 0, " +
                "reset_at INTEGER NOT NULL DEFAULT 0, " +
                "last_task TEXT NOT NULL DEFAULT '', " +
                "last_checkin INTEGER NOT NULL DEFAULT 0, " +
                "pos INTEGER NOT NULL DEFAULT 0, " +
                "provider TEXT NOT NULL DEFAULT 'CLAUDE', " +
                "photo TEXT NOT NULL DEFAULT '', " +
                "banner INTEGER NOT NULL DEFAULT 0, " +
                "undo_hist_id INTEGER NOT NULL DEFAULT 0, " +
                "prev_reset_at INTEGER NOT NULL DEFAULT 0, " +
                "prev_active INTEGER NOT NULL DEFAULT 1, " +
                "prev_task TEXT NOT NULL DEFAULT '', " +
                "prev_checkin INTEGER NOT NULL DEFAULT 0, " +
                "task_title TEXT NOT NULL DEFAULT '', " +
                "prev_task_title TEXT NOT NULL DEFAULT '', " +
                "model TEXT NOT NULL DEFAULT '', " +
                "plan TEXT NOT NULL DEFAULT 'FREE', " +
                "budget REAL, " +
                "billing_day INTEGER, " +
                "best_for TEXT NOT NULL DEFAULT '', " +
                "limited INTEGER NOT NULL DEFAULT 0, " +
                "prev_limited INTEGER NOT NULL DEFAULT 0, " +
                "open_run INTEGER NOT NULL DEFAULT 0, " +
                "prev_open_run INTEGER NOT NULL DEFAULT 0, " +
                "current_checkin_id INTEGER NOT NULL DEFAULT 0, " +
                "prev_current_checkin_id INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL(
            "CREATE TABLE history (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "account_id INTEGER NOT NULL, " +
                "ts INTEGER NOT NULL, " +
                "task TEXT NOT NULL DEFAULT '', " +
                "thread_id INTEGER, " +
                "kind TEXT, " +
                "pinned INTEGER NOT NULL DEFAULT 0, " +
                "via TEXT, " +
                "from_account_id INTEGER)"
        )
        db.execSQL("CREATE INDEX idx_history_account ON history(account_id, ts)")
        createModelCatalog(db)
        createGroupTable(db)
        createStateTable(db)
        createThreadsTable(db)
        createPickTable(db)
        createRelayTables(db)
        createRunwayTables(db)
        createRatingsTable(db)
    }

    private fun createStateTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS app_state (" +
                "key TEXT PRIMARY KEY NOT NULL, " +
                "value TEXT NOT NULL DEFAULT '')"
        )
    }

    private fun createGroupTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE acct_groups (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL COLLATE NOCASE UNIQUE, " +
                "description TEXT NOT NULL DEFAULT '', " +
                "pos INTEGER NOT NULL DEFAULT 0)"
        )
    }

    private fun createModelCatalog(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE models (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL COLLATE NOCASE UNIQUE)"
        )
    }

    private fun createThreadsTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS threads (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'ACTIVE', priority INTEGER NOT NULL DEFAULT 2, due INTEGER, preferred_provider TEXT, next_step TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, source TEXT NOT NULL DEFAULT '', brief_goal TEXT NOT NULL DEFAULT '', brief_decisions TEXT NOT NULL DEFAULT '', brief_state TEXT NOT NULL DEFAULT '', brief_at INTEGER NOT NULL DEFAULT 0, needs TEXT NOT NULL DEFAULT '')")
    }

    private fun createRelayTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS checkpoints (id INTEGER PRIMARY KEY AUTOINCREMENT, thread_id INTEGER NOT NULL, account_id INTEGER, provider TEXT NOT NULL DEFAULT '', ts INTEGER NOT NULL, text TEXT NOT NULL, source TEXT NOT NULL DEFAULT 'MANUAL')")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_checkpoints_thread_ts ON checkpoints(thread_id, ts)")
    }

    private fun createRunwayTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS slot_bookings (id INTEGER PRIMARY KEY AUTOINCREMENT, thread_id INTEGER NOT NULL, account_id INTEGER NOT NULL, slot_at INTEGER NOT NULL, created_at INTEGER NOT NULL, done INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_slot_bookings_time ON slot_bookings(slot_at, done)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN provider TEXT NOT NULL DEFAULT 'CLAUDE'")
            db.execSQL("ALTER TABLE accounts ADD COLUMN photo TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN banner INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN undo_hist_id INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE accounts ADD COLUMN prev_reset_at INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE accounts ADD COLUMN prev_active INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE accounts ADD COLUMN prev_task TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE accounts ADD COLUMN prev_checkin INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN model TEXT NOT NULL DEFAULT ''")
            createModelCatalog(db)
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN plan TEXT NOT NULL DEFAULT 'FREE'")
            db.execSQL("ALTER TABLE accounts ADD COLUMN budget REAL")
        }
        if (oldVersion < 7) {
            createGroupTable(db)
            // Groups already typed on accounts become real groups, in order of first appearance.
            db.execSQL(
                "INSERT OR IGNORE INTO acct_groups(name, description) " +
                    "SELECT grp, '' FROM accounts WHERE grp <> '' GROUP BY grp ORDER BY MIN(pos)"
            )
            db.execSQL("UPDATE acct_groups SET pos = id")
        } else if (oldVersion < 8) {
            db.execSQL("ALTER TABLE acct_groups ADD COLUMN pos INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE acct_groups SET pos = id")
        }
        if (oldVersion < 9) {
            createStateTable(db)
        }
        if (oldVersion < 10) {
            migrateTaskTitles(db)
        }
        if (oldVersion < 11) {
            removeLegacySeededModels(db)
        }
        if (oldVersion < 12 && !hasAccountColumn(db, "quiet_alerts")) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN quiet_alerts INTEGER NOT NULL DEFAULT 0")
        }
        // Version 13 repairs installs where the database version had already advanced to 12
        // but the quiet_alerts column was absent (e.g. an earlier 12 build).
        if (oldVersion < 13 && !hasAccountColumn(db, "quiet_alerts")) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN quiet_alerts INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 14 && !hasAccountColumn(db, "billing_day")) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN billing_day INTEGER")
        }
        if (oldVersion < 15) {
            if (!hasHistoryColumn(db, "thread_id")) db.execSQL("ALTER TABLE history ADD COLUMN thread_id INTEGER")
            if (!hasHistoryColumn(db, "kind")) db.execSQL("ALTER TABLE history ADD COLUMN kind TEXT")
            if (!hasHistoryColumn(db, "pinned")) db.execSQL("ALTER TABLE history ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
            createThreadsTable(db)
        }
        if (oldVersion < 16) createPickTable(db)
        if (oldVersion < 17 && !hasHistoryColumn(db, "via")) db.execSQL("ALTER TABLE history ADD COLUMN via TEXT")
        // Version 18: remember whether a plan was made by hand or by a check-in (blank = older plan, kept as is).
        if (oldVersion < 18 && !hasThreadColumn(db, "source")) db.execSQL("ALTER TABLE threads ADD COLUMN source TEXT NOT NULL DEFAULT ''")
        // Version 19: Relay briefs, skill matching, checkpoints and Runway bookings.
        if (oldVersion < 19) {
            if (!hasAccountColumn(db, "best_for")) db.execSQL("ALTER TABLE accounts ADD COLUMN best_for TEXT NOT NULL DEFAULT ''")
            listOf(
                "brief_goal" to "TEXT NOT NULL DEFAULT ''",
                "brief_decisions" to "TEXT NOT NULL DEFAULT ''",
                "brief_state" to "TEXT NOT NULL DEFAULT ''",
                "brief_at" to "INTEGER NOT NULL DEFAULT 0",
                "needs" to "TEXT NOT NULL DEFAULT ''"
            ).forEach { (column, definition) ->
                if (!hasThreadColumn(db, column)) db.execSQL("ALTER TABLE threads ADD COLUMN $column $definition")
            }
            createRelayTables(db)
            createRunwayTables(db)
        }
        // Version 20: the Running state. A timer that was set by hand (no check-in behind it) was a limit,
        // so it stays COOLING; timers from a check-in become RUNNING until the limit is marked.
        if (oldVersion < 20) {
            if (!hasAccountColumn(db, "limited")) db.execSQL("ALTER TABLE accounts ADD COLUMN limited INTEGER NOT NULL DEFAULT 0")
            if (!hasAccountColumn(db, "prev_limited")) db.execSQL("ALTER TABLE accounts ADD COLUMN prev_limited INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE accounts SET limited = 1 WHERE active = 1 AND reset_at > ? AND undo_hist_id = 0",
                arrayOf<Any>(System.currentTimeMillis()))
        }
        // Version 21: a check-in on a service with no timed window keeps running (counting up) until finished.
        if (oldVersion < 21) {
            if (!hasAccountColumn(db, "open_run")) db.execSQL("ALTER TABLE accounts ADD COLUMN open_run INTEGER NOT NULL DEFAULT 0")
            if (!hasAccountColumn(db, "prev_open_run")) db.execSQL("ALTER TABLE accounts ADD COLUMN prev_open_run INTEGER NOT NULL DEFAULT 0")
        }
        // Version 22: a handoff check-in remembers which account passed the task.
        if (oldVersion < 22 && !hasHistoryColumn(db, "from_account_id")) db.execSQL("ALTER TABLE history ADD COLUMN from_account_id INTEGER")
        // Version 23: every account points at the check-in (history row id) its current task belongs to.
        if (oldVersion < 23) {
            if (!hasAccountColumn(db, "current_checkin_id")) db.execSQL("ALTER TABLE accounts ADD COLUMN current_checkin_id INTEGER NOT NULL DEFAULT 0")
            if (!hasAccountColumn(db, "prev_current_checkin_id")) db.execSQL("ALTER TABLE accounts ADD COLUMN prev_current_checkin_id INTEGER NOT NULL DEFAULT 0")
            // Existing accounts: their newest check-in is the one their current task describes.
            db.execSQL(
                "UPDATE accounts SET current_checkin_id = COALESCE((SELECT h.id FROM history h " +
                    "WHERE h.account_id = accounts.id AND (h.kind IS NULL OR h.kind = 'CHECK_IN') " +
                    "ORDER BY h.ts DESC, h.id DESC LIMIT 1), 0)"
            )
        }
        // Version 25: window ratings (the account power score).
        if (oldVersion < 25) createRatingsTable(db)
        // Version 26: a window_ratings table from an earlier build may lack hist_id; rebuild it (it only holds ratings).
        if (oldVersion < 26) createRatingsTable(db)
        // Version 27: activity-log kinds are stored in the existing nullable kind/task fields; no schema change.
    }

    /** One row per rated check-in window (see Rating.kt). hist_id is unique: a window is rated once, re-rating replaces it. */
    private fun createRatingsTable(db: SQLiteDatabase) {
        // An older build left a table with a different shape: CREATE IF NOT EXISTS would keep it, so drop it first.
        val hasTable = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='window_ratings'", null).use { it.moveToFirst() }
        if (hasTable) {
            val cols = HashSet<String>()
            db.rawQuery("PRAGMA table_info(window_ratings)", null).use { c ->
                val i = c.getColumnIndexOrThrow("name")
                while (c.moveToNext()) cols.add(c.getString(i))
            }
            val need = setOf("account_id", "hist_id", "ts", "lasted", "outcome", "understood", "context", "speed")
            if (!cols.containsAll(need)) db.execSQL("DROP TABLE window_ratings")
        }
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS window_ratings (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "account_id INTEGER NOT NULL, " +
                "hist_id INTEGER NOT NULL UNIQUE, " +
                "ts INTEGER NOT NULL, " +
                "lasted INTEGER, outcome INTEGER, understood INTEGER, context INTEGER, speed INTEGER)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ratings_account ON window_ratings(account_id, ts)")
    }

    private fun hasThreadColumn(db: SQLiteDatabase, columnName: String): Boolean {
        db.rawQuery("PRAGMA table_info(threads)", null).use { c ->
            val i = c.getColumnIndexOrThrow("name")
            while (c.moveToNext()) if (c.getString(i) == columnName) return true
        }
        return false
    }

    /** One row per Up next swipe or check-in choice; the Up next picker learns from it. */
    private fun createPickTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS pick_events (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "account_id INTEGER NOT NULL, " +
                "ts INTEGER NOT NULL, " +
                "kind TEXT NOT NULL, " +
                "swipes INTEGER NOT NULL DEFAULT 0, " +
                "hist_id INTEGER)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_pick_ts ON pick_events(ts)")
    }

    private fun hasHistoryColumn(db: SQLiteDatabase, columnName: String): Boolean {
        db.rawQuery("PRAGMA table_info(history)", null).use { c ->
            val i = c.getColumnIndexOrThrow("name")
            while (c.moveToNext()) if (c.getString(i) == columnName) return true
        }
        return false
    }

    private fun hasAccountColumn(db: SQLiteDatabase, columnName: String): Boolean {
        db.rawQuery("PRAGMA table_info(accounts)", null).use { c ->
            val nameIndex = c.getColumnIndexOrThrow("name")
            while (c.moveToNext()) if (c.getString(nameIndex) == columnName) return true
        }
        return false
    }

    /**
     * Older versions pre-filled the model catalog with a built-in list. The catalog now starts
     * empty, so this one-time step drops those built-in names. A name that an account still
     * uses is kept, so nothing disappears from an existing account.
     */
    private fun removeLegacySeededModels(db: SQLiteDatabase) {
        val legacy = listOf(
            "GPT-4o", "GPT-4o mini", "GPT-4.1", "o3", "o4-mini", "GPT-5",
            "Claude Opus 4", "Claude Sonnet 4", "Claude Opus 4.1", "Claude Sonnet 4.5",
            "Claude Haiku 4.5", "Gemini 2.0 Flash", "Gemini 2.5 Pro", "Gemini 2.5 Flash",
            "Llama 3.1 405B", "Llama 3.3 70B", "Llama 4 Scout", "Llama 4 Maverick",
            "Mistral Large", "Mistral Small", "Codestral"
        )
        legacy.forEach { n ->
            db.execSQL(
                "DELETE FROM models WHERE name = ? COLLATE NOCASE " +
                    "AND name NOT IN (SELECT model FROM accounts WHERE model <> '' )",
                arrayOf(n)
            )
        }
    }

    /**
     * Gives every existing task a title: the first line of the old note, trimmed. The full note
     * stays as the details. Safe to run again: columns are only added if missing, and a task
     * that already has a title is never touched.
     */
    private fun migrateTaskTitles(db: SQLiteDatabase) {
        fun hasColumn(name: String): Boolean {
            db.rawQuery("PRAGMA table_info(accounts)", null).use { c ->
                val i = c.getColumnIndexOrThrow("name")
                while (c.moveToNext()) if (c.getString(i) == name) return true
            }
            return false
        }
        if (!hasColumn("task_title")) db.execSQL("ALTER TABLE accounts ADD COLUMN task_title TEXT NOT NULL DEFAULT ''")
        if (!hasColumn("prev_task_title")) db.execSQL("ALTER TABLE accounts ADD COLUMN prev_task_title TEXT NOT NULL DEFAULT ''")
        class Row(val id: Long, val last: String, val lastTitle: String, val prev: String, val prevTitle: String)
        val rows = ArrayList<Row>()
        db.rawQuery("SELECT id, last_task, task_title, prev_task, prev_task_title FROM accounts", null).use { c ->
            while (c.moveToNext()) rows.add(
                Row(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getString(3) ?: "", c.getString(4) ?: "")
            )
        }
        for (r in rows) {
            val v = ContentValues()
            if (r.lastTitle.isEmpty() && r.last.isNotBlank()) {
                val (t, d) = legacyTaskSplit(r.last)
                v.put("task_title", t); v.put("last_task", d)
            }
            if (r.prevTitle.isEmpty() && r.prev.isNotBlank()) {
                val (t, d) = legacyTaskSplit(r.prev)
                v.put("prev_task_title", t); v.put("prev_task", d)
            }
            if (v.size() > 0) db.update("accounts", v, "id = ?", arrayOf(r.id.toString()))
        }
    }
}

private fun Cursor.str(col: String): String = getString(getColumnIndexOrThrow(col)) ?: ""
private fun Cursor.lng(col: String): Long = getLong(getColumnIndexOrThrow(col))
private fun Cursor.int(col: String): Int = getInt(getColumnIndexOrThrow(col))

private fun Cursor.toAccount() = Account(
    id = lng("id"),
    name = str("name"),
    email = str("email"),
    group = str("grp"),
    note = str("note"),
    active = int("active") == 1,
    notifyOn = int("notify_on") == 1,
    quietAlerts = int("quiet_alerts") == 1,
    resetAt = lng("reset_at"),
    lastTask = str("last_task"),
    taskTitle = str("task_title"),
    lastCheckIn = lng("last_checkin"),
    position = int("pos"),
    provider = Provider.fromDb(str("provider")),
    photo = str("photo"),
    undoHistId = lng("undo_hist_id"),
    prevResetAt = lng("prev_reset_at"),
    prevActive = int("prev_active") == 1,
    prevTask = str("prev_task"),
    prevTaskTitle = str("prev_task_title"),
    prevCheckIn = lng("prev_checkin"),
    model = str("model"),
    plan = Plan.fromDb(str("plan")),
    budget = getColumnIndexOrThrow("budget").let { if (isNull(it)) null else getDouble(it) },
    billingDay = getColumnIndexOrThrow("billing_day").let { if (isNull(it)) null else getInt(it).takeIf { day -> day in 1..31 } },
    bestFor = skillsFromCsv(getColumnIndex("best_for").let { if (it < 0) "" else getString(it) }),
    limited = getColumnIndex("limited").let { it >= 0 && getInt(it) == 1 },
    prevLimited = getColumnIndex("prev_limited").let { it >= 0 && getInt(it) == 1 },
    openRun = getColumnIndex("open_run").let { it >= 0 && getInt(it) == 1 },
    prevOpenRun = getColumnIndex("prev_open_run").let { it >= 0 && getInt(it) == 1 },
    currentCheckInId = getColumnIndex("current_checkin_id").let { if (it < 0) 0L else getLong(it) },
    prevCurrentCheckInId = getColumnIndex("prev_current_checkin_id").let { if (it < 0) 0L else getLong(it) }
)

private fun Account.toValues(): ContentValues = ContentValues().apply {
    put("name", name)
    put("email", email)
    put("grp", group)
    put("note", note)
    put("active", if (active) 1 else 0)
    put("notify_on", if (notifyOn) 1 else 0)
    put("quiet_alerts", if (quietAlerts) 1 else 0)
    put("reset_at", resetAt)
    put("last_task", lastTask)
    put("task_title", taskTitle)
    put("last_checkin", lastCheckIn)
    put("pos", position)
    put("provider", provider.name)
    put("photo", photo)
    put("undo_hist_id", undoHistId)
    put("prev_reset_at", prevResetAt)
    put("prev_active", if (prevActive) 1 else 0)
    put("prev_task", prevTask)
    put("prev_task_title", prevTaskTitle)
    put("prev_checkin", prevCheckIn)
    put("model", model)
    put("plan", plan.name)
    if (budget == null) putNull("budget") else put("budget", budget)
    if (billingDay == null) putNull("billing_day") else put("billing_day", billingDay)
    put("best_for", skillsToCsv(bestFor))
    put("current_checkin_id", currentCheckInId)
    put("prev_current_checkin_id", prevCurrentCheckInId)
    put("limited", if (limited) 1 else 0)
    put("prev_limited", if (prevLimited) 1 else 0)
    put("open_run", if (openRun) 1 else 0)
    put("prev_open_run", if (prevOpenRun) 1 else 0)
}

/** Everything the backup needs, read in one go so it is consistent. */
class LedgerSnapshot(
    val accounts: List<Account>,
    val history: List<HistoryEntry>,
    val groups: List<GroupInfo>,
    val models: List<String>,
    val lastExpanded: Long?,
    val threads: List<WorkThread> = emptyList(),
    val checkpoints: List<Checkpoint> = emptyList(),
    val bookings: List<SlotBooking> = emptyList(),
    val projectsJson: String? = null,
    val ratings: List<WindowRating> = emptyList(),
    val parts: BackupParts = BackupParts()
)

/** All account data lives in this private on-device database; nothing is stored in the APK. */
class LedgerRepository private constructor(context: Context, databaseName: String = "ledger.db") {

    private val helper = LedgerDb(context.applicationContext, databaseName)

    companion object {
        @Volatile
        private var instance: LedgerRepository? = null
        @Volatile
        private var demoInstance: LedgerRepository? = null
        @Volatile
        private var demoActive: Boolean = false

        fun get(context: Context): LedgerRepository =
            instance ?: synchronized(this) {
                instance ?: LedgerRepository(context.applicationContext).also { instance = it }
            }

        /** Isolated throwaway database with the same schema as the real ledger. */
        fun demo(context: Context): LedgerRepository =
            demoInstance ?: synchronized(this) {
                demoInstance ?: LedgerRepository(context.applicationContext, "ledger_demo.db").also { demoInstance = it }
            }

        fun active(context: Context): LedgerRepository = if (demoActive) demo(context) else get(context)

        fun setDemoActive(active: Boolean) {
            demoActive = active
        }

        fun isDemoActive(): Boolean = demoActive

        /** Close and delete the demo DB. It is recreated empty on the next access. */
        fun wipeDemo(context: Context) {
            synchronized(this) {
                demoInstance?.helper?.close()
                demoInstance = null
                context.applicationContext.deleteDatabase("ledger_demo.db")
            }
        }
    }

    fun inTransaction(block: () -> Unit) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try { block(); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }

    fun accounts(): List<Account> {
        val out = ArrayList<Account>()
        helper.readableDatabase
            .rawQuery("SELECT * FROM accounts ORDER BY pos ASC, id ASC", null)
            .use { c -> while (c.moveToNext()) out.add(c.toAccount()) }
        return out
    }

    fun getAccount(id: Long): Account? {
        return helper.readableDatabase
            .rawQuery("SELECT * FROM accounts WHERE id = ?", arrayOf(id.toString()))
            .use { c -> if (c.moveToFirst()) c.toAccount() else null }
    }

    fun insert(a: Account): Long {
        val db = helper.writableDatabase
        var pos = 0
        db.rawQuery("SELECT COALESCE(MAX(pos), -1) + 1 FROM accounts", null).use { c ->
            if (c.moveToFirst()) pos = c.getInt(0)
        }
        return db.insert("accounts", null, a.copy(position = pos).toValues())
    }

    fun update(a: Account) {
        helper.writableDatabase.update("accounts", a.toValues(), "id = ?", arrayOf(a.id.toString()))
    }

    fun delete(id: Long) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            // Keep activity-log audit rows (including ACCOUNT_DELETED) after the account is removed;
            // legacy check-ins and thread links remain account-owned and are still cleaned up.
            db.delete("history", "account_id = ? AND (kind IS NULL OR kind = 'CHECK_IN' OR kind LIKE 'THREAD_%')", arrayOf(id.toString()))
            db.delete("pick_events", "account_id = ?", arrayOf(id.toString()))
            db.delete("window_ratings", "account_id = ?", arrayOf(id.toString()))
            db.delete("checkpoints", "account_id = ?", arrayOf(id.toString()))
            db.delete("slot_bookings", "account_id = ?", arrayOf(id.toString()))
            db.delete("accounts", "id = ?", arrayOf(id.toString()))
            if (lastExpandedId() == id) setLastExpanded(null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---- backup & restore ---------------------------------------------------------------------

    /** Reads every table inside one transaction so a backup never mixes two states. */
    fun snapshot(includeProjects: Boolean = true, parts: BackupParts = BackupParts(projects = includeProjects)): LedgerSnapshot {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            // Accounts are always read: the History part stores each account's last task and title from them.
            val s = LedgerSnapshot(
                accounts(),
                if (parts.history) historyAll() else emptyList(),
                if (parts.accounts) groups() else emptyList(),
                if (parts.accounts) models() else emptyList(),
                if (parts.accounts) lastExpandedId() else null,
                if (parts.history) threadsAll() else emptyList(),
                if (parts.history) checkpointsAll() else emptyList(),
                if (parts.history) bookingsAll() else emptyList(),
                projectsPayloadForBackup(projectsJson(), parts.projects, isDemoActive()),
                if (parts.accounts) ratingsAll() else emptyList(),
                parts
            )
            db.setTransactionSuccessful()
            return s
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Replaces all data with the given rows (ids kept, so history still points at its accounts).
     * All or nothing: if anything fails the transaction rolls back and the current data stays.
     */
    fun replaceAll(
        accounts: List<Account>,
        history: List<HistoryEntry>,
        groups: List<GroupInfo>,
        models: List<String>,
        lastExpanded: Long?,
        threads: List<WorkThread> = emptyList(),
        checkpoints: List<Checkpoint> = emptyList(),
        bookings: List<SlotBooking> = emptyList(),
        projectsJson: String? = null
    ) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            // A null projectsJson means an older backup: leave local projects untouched.
            // A present value (including an empty string) replaces the local project set.
            val currentProjects = db.rawQuery(
                "SELECT value FROM app_state WHERE key = ?", arrayOf("projects_json")
            ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
            // Prompt Board cards are not part of a backup: keep the local ones through a restore.
            val currentPrompts = db.rawQuery(
                "SELECT value FROM app_state WHERE key = ?", arrayOf("prompts_json")
            ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
            val incomingProjects = projectsAfterRestore(currentProjects, projectsJson)
            val savedProjects = if (projectsJson == null) incomingProjects else sanitizeProjectsJson(projectsJson, accounts.map { it.id }.toSet())
            db.delete("history", null, null)
            db.delete("pick_events", null, null)
            db.delete("window_ratings", null, null)
            db.delete("accounts", null, null)
            db.delete("acct_groups", null, null)
            db.delete("models", null, null)
            db.delete("app_state", null, null)
            db.delete("threads", null, null)
            db.delete("checkpoints", null, null)
            db.delete("slot_bookings", null, null)
            accounts.forEach { a ->
                val v = a.toValues()
                v.put("id", a.id)
                db.insertOrThrow("accounts", null, v)
            }
            history.forEach { h ->
                val v = ContentValues()
                v.put("id", h.id)
                v.put("account_id", h.accountId)
                v.put("ts", h.ts)
                v.put("task", h.task)
                if (h.threadId == null) v.putNull("thread_id") else v.put("thread_id", h.threadId)
                if (h.kind == null) v.putNull("kind") else v.put("kind", h.kind)
                v.put("pinned", if (h.pinned) 1 else 0)
                if (h.via == null) v.putNull("via") else v.put("via", h.via)
                if (h.fromAccountId == null) v.putNull("from_account_id") else v.put("from_account_id", h.fromAccountId)
                db.insertOrThrow("history", null, v)
            }
            threads.forEach { t ->
                val v = ContentValues().apply {
                    put("id", t.id); put("title", t.title); put("status", t.status.name)
                    put("priority", t.priority.coerceIn(1,3)); if (t.due == null) putNull("due") else put("due", t.due)
                    if (t.preferredProvider == null) putNull("preferred_provider") else put("preferred_provider", t.preferredProvider.name)
                    put("next_step", t.nextStep); put("created_at", t.createdAt); put("updated_at", t.updatedAt)
                    put("source", t.source); put("brief_goal", t.briefGoal); put("brief_decisions", t.briefDecisions)
            put("brief_state", t.briefState); put("brief_at", t.briefAt); put("needs", t.needs?.name ?: "")
                }
                db.insertOrThrow("threads", null, v)
            }
            newestCheckpointsPerThread(checkpoints).forEach { checkpoint ->
                val v = ContentValues().apply {
                    put("id", checkpoint.id); put("thread_id", checkpoint.threadId)
                    if (checkpoint.accountId == null) putNull("account_id") else put("account_id", checkpoint.accountId)
                    put("provider", checkpoint.provider.name); put("ts", checkpoint.ts)
                    put("text", checkpoint.text.takeLast(CHECKPOINT_MAX)); put("source", checkpoint.source)
                }
                db.insertOrThrow("checkpoints", null, v)
            }
            bookings.forEach { booking ->
                val v = ContentValues().apply {
                    put("id", booking.id); put("thread_id", booking.threadId); put("account_id", booking.accountId)
                    put("slot_at", booking.slotAt); put("created_at", booking.createdAt); put("done", if (booking.done) 1 else 0)
                }
                db.insertOrThrow("slot_bookings", null, v)
            }
            groups.forEachIndexed { i, g ->
                val v = ContentValues()
                v.put("name", g.name)
                v.put("description", g.description)
                v.put("pos", i + 1)
                db.insertWithOnConflict("acct_groups", null, v, SQLiteDatabase.CONFLICT_IGNORE)
            }
            models.forEach { m ->
                val v = ContentValues()
                v.put("name", m)
                db.insertWithOnConflict("models", null, v, SQLiteDatabase.CONFLICT_IGNORE)
            }
            if (savedProjects != null) {
                val v = ContentValues().apply { put("key", "projects_json"); put("value", savedProjects) }
                db.insertWithOnConflict("app_state", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            }
            if (currentPrompts != null) {
                val v = ContentValues().apply { put("key", "prompts_json"); put("value", currentPrompts) }
                db.insertWithOnConflict("app_state", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            }
            if (lastExpanded != null) {
                val v = ContentValues()
                v.put("key", STATE_LAST_EXPANDED)
                v.put("value", lastExpanded.toString())
                db.insertWithOnConflict("app_state", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Restores only the parts a backup holds; everything else in the app stays as it is. All or nothing.
     * Accounts: accounts, groups, models, power ratings. History: check-ins, log, threads, bookings (and each
     * account's last task when accounts themselves are not restored). Projects: the projects payload.
     * Rows left pointing at something that no longer exists are tidied up inside the same transaction.
     */
    fun restoreParts(
        parts: BackupParts,
        accounts: List<Account>,
        history: List<HistoryEntry>,
        groups: List<GroupInfo>,
        models: List<String>,
        lastExpanded: Long?,
        threads: List<WorkThread>,
        checkpoints: List<Checkpoint>,
        bookings: List<SlotBooking>,
        projectsJson: String?,
        ratings: List<WindowRating>,
        lastTasks: List<AccountLastTask>
    ) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            if (parts.accounts || parts.history) db.delete("pick_events", null, null)
            if (parts.accounts) {
                db.delete("window_ratings", null, null)
                db.delete("accounts", null, null)
                db.delete("acct_groups", null, null)
                db.delete("models", null, null)
                db.delete("app_state", "key = ?", arrayOf(STATE_LAST_EXPANDED))
                accounts.forEach { a ->
                    val v = a.toValues()
                    v.put("id", a.id)
                    db.insertOrThrow("accounts", null, v)
                }
                groups.forEachIndexed { i, g ->
                    val v = ContentValues()
                    v.put("name", g.name); v.put("description", g.description); v.put("pos", i + 1)
                    db.insertWithOnConflict("acct_groups", null, v, SQLiteDatabase.CONFLICT_IGNORE)
                }
                models.forEach { m ->
                    val v = ContentValues()
                    v.put("name", m)
                    db.insertWithOnConflict("models", null, v, SQLiteDatabase.CONFLICT_IGNORE)
                }
                ratings.forEach { r ->
                    val v = ContentValues()
                    v.put("account_id", r.accountId); v.put("hist_id", r.histId); v.put("ts", r.ts)
                    fun put(key: String, x: Int?) { if (x == null) v.putNull(key) else v.put(key, x) }
                    put("lasted", r.lasted); put("outcome", r.outcome); put("understood", r.understood)
                    put("context", r.context); put("speed", r.speed)
                    db.insertWithOnConflict("window_ratings", null, v, SQLiteDatabase.CONFLICT_REPLACE)
                }
                if (lastExpanded != null) {
                    val v = ContentValues()
                    v.put("key", STATE_LAST_EXPANDED); v.put("value", lastExpanded.toString())
                    db.insertWithOnConflict("app_state", null, v, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            val accountIds = HashSet<Long>()
            db.rawQuery("SELECT id FROM accounts", null).use { c -> while (c.moveToNext()) accountIds.add(c.getLong(0)) }

            if (parts.history) {
                db.delete("history", null, null)
                db.delete("threads", null, null)
                db.delete("checkpoints", null, null)
                db.delete("slot_bookings", null, null)
                history.filter { it.accountId in accountIds }.forEach { h ->
                    val v = ContentValues()
                    v.put("id", h.id); v.put("account_id", h.accountId); v.put("ts", h.ts); v.put("task", h.task)
                    if (h.threadId == null) v.putNull("thread_id") else v.put("thread_id", h.threadId)
                    if (h.kind == null) v.putNull("kind") else v.put("kind", h.kind)
                    v.put("pinned", if (h.pinned) 1 else 0)
                    if (h.via == null) v.putNull("via") else v.put("via", h.via)
                    if (h.fromAccountId == null) v.putNull("from_account_id") else v.put("from_account_id", h.fromAccountId)
                    db.insertOrThrow("history", null, v)
                }
                threads.forEach { t ->
                    val v = ContentValues().apply {
                        put("id", t.id); put("title", t.title); put("status", t.status.name)
                        put("priority", t.priority.coerceIn(1, 3)); if (t.due == null) putNull("due") else put("due", t.due)
                        if (t.preferredProvider == null) putNull("preferred_provider") else put("preferred_provider", t.preferredProvider.name)
                        put("next_step", t.nextStep); put("created_at", t.createdAt); put("updated_at", t.updatedAt)
                        put("source", t.source); put("brief_goal", t.briefGoal); put("brief_decisions", t.briefDecisions)
                        put("brief_state", t.briefState); put("brief_at", t.briefAt); put("needs", t.needs?.name ?: "")
                    }
                    db.insertOrThrow("threads", null, v)
                }
                val threadIds = threads.map { it.id }.toSet()
                newestCheckpointsPerThread(checkpoints)
                    .filter { it.threadId in threadIds && (it.accountId == null || it.accountId in accountIds) }
                    .forEach { checkpoint ->
                        val v = ContentValues().apply {
                            put("id", checkpoint.id); put("thread_id", checkpoint.threadId)
                            if (checkpoint.accountId == null) putNull("account_id") else put("account_id", checkpoint.accountId)
                            put("provider", checkpoint.provider.name); put("ts", checkpoint.ts)
                            put("text", checkpoint.text.takeLast(CHECKPOINT_MAX)); put("source", checkpoint.source)
                        }
                        db.insertOrThrow("checkpoints", null, v)
                    }
                bookings.filter { it.threadId in threadIds && it.accountId in accountIds }.forEach { booking ->
                    val v = ContentValues().apply {
                        put("id", booking.id); put("thread_id", booking.threadId); put("account_id", booking.accountId)
                        put("slot_at", booking.slotAt); put("created_at", booking.createdAt); put("done", if (booking.done) 1 else 0)
                    }
                    db.insertOrThrow("slot_bookings", null, v)
                }
                if (!parts.accounts) {
                    // Keep each existing account's last task and title in step with the restored history.
                    lastTasks.filter { it.accountId in accountIds }.forEach { t ->
                        val v = ContentValues()
                        v.put("last_task", t.lastTask); v.put("task_title", t.taskTitle)
                        v.put("last_checkin", t.lastCheckIn); v.put("current_checkin_id", t.currentCheckInId)
                        db.update("accounts", v, "id = ?", arrayOf(t.accountId.toString()))
                    }
                }
            } else if (parts.accounts) {
                // Accounts replaced, history kept: drop rows of accounts that are gone.
                db.execSQL("DELETE FROM history WHERE account_id NOT IN (SELECT id FROM accounts)")
                db.execSQL("DELETE FROM slot_bookings WHERE account_id NOT IN (SELECT id FROM accounts)")
                db.execSQL("DELETE FROM checkpoints WHERE account_id IS NOT NULL AND account_id NOT IN (SELECT id FROM accounts)")
            }
            if (parts.accounts != parts.history) {
                // Pointers into the history that no longer match it: newest check-in, or none.
                db.execSQL(
                    "UPDATE accounts SET current_checkin_id = COALESCE((SELECT h.id FROM history h " +
                        "WHERE h.account_id = accounts.id AND (h.kind IS NULL OR h.kind = 'CHECK_IN') " +
                        "ORDER BY h.ts DESC, h.id DESC LIMIT 1), 0) " +
                        "WHERE current_checkin_id NOT IN (SELECT id FROM history)"
                )
                db.execSQL("UPDATE accounts SET undo_hist_id = 0 WHERE undo_hist_id <> 0 AND undo_hist_id NOT IN (SELECT id FROM history)")
            }
            if (parts.projects && projectsJson != null) {
                val v = ContentValues().apply { put("key", "projects_json"); put("value", sanitizeProjectsJson(projectsJson, accountIds)) }
                db.insertWithOnConflict("app_state", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            } else if (parts.accounts) {
                // Projects not restored but accounts were: forget assignments to accounts that are gone.
                val current = db.rawQuery("SELECT value FROM app_state WHERE key = ?", arrayOf("projects_json"))
                    .use { c -> if (c.moveToFirst()) c.getString(0) else null }
                if (current != null) {
                    val v = ContentValues().apply { put("key", "projects_json"); put("value", sanitizeProjectsJson(current, accountIds)) }
                    db.insertWithOnConflict("app_state", null, v, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun savePositions(ids: List<Long>) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            ids.forEachIndexed { index, id ->
                val v = ContentValues()
                v.put("pos", index)
                db.update("accounts", v, "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Saves order and group of every account in one go (used after drag and drop). */
    fun saveLayout(list: List<Account>) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            list.forEachIndexed { index, a ->
                val v = ContentValues()
                v.put("pos", index)
                v.put("grp", a.group)
                db.update("accounts", v, "id = ?", arrayOf(a.id.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---- groups -----------------------------------------------------------------------------

    /** Also adds a stored group for any group name typed on an account, so every group can be edited. */
    fun groups(): List<GroupInfo> {
        val db = helper.writableDatabase
        val missing = ArrayList<String>()
        db.rawQuery(
            "SELECT grp FROM accounts WHERE grp <> '' GROUP BY grp ORDER BY MIN(pos)", null
        ).use { c -> while (c.moveToNext()) missing.add(c.getString(0) ?: "") }
        missing.forEach { addGroup(it, "") }
        val out = ArrayList<GroupInfo>()
        db.rawQuery("SELECT name, description FROM acct_groups ORDER BY pos ASC, id ASC", null)
            .use { c -> while (c.moveToNext()) out.add(GroupInfo(c.getString(0) ?: "", c.getString(1) ?: "")) }
        return out
    }

    /** Returns false if the name is blank or already exists (case-insensitive). */
    fun addGroup(name: String, description: String): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        val db = helper.writableDatabase
        var pos = 0
        db.rawQuery("SELECT COALESCE(MAX(pos), 0) + 1 FROM acct_groups", null).use { c ->
            if (c.moveToFirst()) pos = c.getInt(0)
        }
        val v = ContentValues()
        v.put("name", n)
        v.put("description", description.trim())
        v.put("pos", pos)
        return db.insertWithOnConflict("acct_groups", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    /** Puts the given accounts into [group] (an account has one group, so this moves them). */
    fun setGroup(ids: Collection<Long>, group: String) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            ids.forEach { id ->
                val v = ContentValues()
                v.put("grp", group)
                db.update("accounts", v, "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Renames/edits a group and sets its members exactly to [memberIds]; former members that are
     * not listed become ungrouped. Returns false if the new name is blank or belongs to another group.
     */
    fun updateGroup(old: String, name: String, description: String, memberIds: Collection<Long>): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        val db = helper.writableDatabase
        var clash = false
        db.rawQuery(
            "SELECT 1 FROM acct_groups WHERE name = ? COLLATE NOCASE AND name <> ? COLLATE NOCASE",
            arrayOf(n, old)
        ).use { clash = it.moveToFirst() }
        if (clash) return false
        db.beginTransaction()
        try {
            val clear = ContentValues()
            clear.put("grp", "")
            db.update("accounts", clear, "grp = ? COLLATE NOCASE", arrayOf(old))
            memberIds.forEach { id ->
                val v = ContentValues()
                v.put("grp", n)
                db.update("accounts", v, "id = ?", arrayOf(id.toString()))
            }
            val g = ContentValues()
            g.put("name", n)
            g.put("description", description.trim())
            db.update("acct_groups", g, "name = ? COLLATE NOCASE", arrayOf(old))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return true
    }

    /** Removes the group; its accounts are kept and become ungrouped. */
    fun deleteGroup(name: String) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val v = ContentValues()
            v.put("grp", "")
            db.update("accounts", v, "grp = ? COLLATE NOCASE", arrayOf(name))
            db.delete("acct_groups", "name = ? COLLATE NOCASE", arrayOf(name))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Saves the manual order of the groups. */
    fun saveGroupOrder(names: List<String>) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            names.forEachIndexed { index, n ->
                val v = ContentValues()
                v.put("pos", index + 1)
                db.update("acct_groups", v, "name = ? COLLATE NOCASE", arrayOf(n))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---- persisted UI state -------------------------------------------------------------------

    /** Remembers which account card was expanded last; null clears it (all cards collapsed). */
    fun setLastExpanded(id: Long?) {
        val db = helper.writableDatabase
        if (id == null) {
            db.delete("app_state", "key = ?", arrayOf(STATE_LAST_EXPANDED))
        } else {
            val v = ContentValues()
            v.put("key", STATE_LAST_EXPANDED)
            v.put("value", id.toString())
            db.insertWithOnConflict("app_state", null, v, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    /** The account id stored by [setLastExpanded], or null if none or the account no longer exists. */
    fun lastExpandedId(): Long? {
        val raw = helper.readableDatabase
            .rawQuery("SELECT value FROM app_state WHERE key = ?", arrayOf(STATE_LAST_EXPANDED))
            .use { c -> if (c.moveToFirst()) c.getString(0) else null }
        return raw?.toLongOrNull()
    }

    fun expandedState(): ExpandedState {
        val id = lastExpandedId() ?: return ExpandedState()
        return if (getAccount(id) != null) ExpandedState(id) else ExpandedState()
    }

    /** Projects are stored in the same isolated real/demo database as the active account set. */
    fun projectsJson(): String = helper.readableDatabase.rawQuery(
        "SELECT value FROM app_state WHERE key = ?", arrayOf("projects_json")
    ).use { c -> if (c.moveToFirst()) c.getString(0) ?: "" else "" }

    private fun sanitizeProjectsJson(raw: String, validAccountIds: Set<Long>): String {
        return runCatching {
            val projects = org.json.JSONArray(raw)
            fun cleanTask(task: org.json.JSONObject) {
                if (!task.isNull("account")) {
                    val accountId = task.optLong("account", Long.MIN_VALUE).takeUnless { task.isNull("account") }
                    val sanitized = sanitizeTaskAssignment(ProjectTaskAssignment(task, accountId), validAccountIds)
                    task.put("account", sanitized.accountId ?: org.json.JSONObject.NULL)
                }
                val children = task.optJSONArray("children") ?: org.json.JSONArray()
                for (i in 0 until children.length()) cleanTask(children.getJSONObject(i))
            }
            for (i in 0 until projects.length()) {
                val project = projects.getJSONObject(i)
                val ids = project.optJSONArray("accounts") ?: org.json.JSONArray()
                val retained = org.json.JSONArray()
                for (j in 0 until ids.length()) {
                    val id = ids.optLong(j, Long.MIN_VALUE)
                    retainedProjectAccountIds(listOf(id), validAccountIds).firstOrNull()?.let { retained.put(it) }
                }
                project.put("accounts", retained)
                val tasks = project.optJSONArray("tasks") ?: org.json.JSONArray()
                for (j in 0 until tasks.length()) cleanTask(tasks.getJSONObject(j))
            }
            projects.toString()
        }.getOrDefault("[]")
    }

    /** Prompt Board cards (JSON), stored in the same real/demo database as the active account set. */
    fun promptsJson(): String = helper.readableDatabase.rawQuery(
        "SELECT value FROM app_state WHERE key = ?", arrayOf("prompts_json")
    ).use { c -> if (c.moveToFirst()) c.getString(0) ?: "" else "" }

    fun savePromptsJson(value: String) {
        val row = ContentValues().apply { put("key", "prompts_json"); put("value", value) }
        helper.writableDatabase.insertWithOnConflict("app_state", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** The Prompt writer draft (JSON), in the same real/demo database as the prompts. Not part of backups. */
    fun promptDraftJson(): String = helper.readableDatabase.rawQuery(
        "SELECT value FROM app_state WHERE key = ?", arrayOf("prompt_draft_json")
    ).use { c -> if (c.moveToFirst()) c.getString(0) ?: "" else "" }

    fun savePromptDraftJson(value: String) {
        val row = ContentValues().apply { put("key", "prompt_draft_json"); put("value", value) }
        helper.writableDatabase.insertWithOnConflict("app_state", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun saveProjectsJson(value: String) {
        val row = ContentValues().apply { put("key", "projects_json"); put("value", value) }
        helper.writableDatabase.insertWithOnConflict("app_state", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---- LLM model catalog ------------------------------------------------------------------

    fun models(): List<String> {
        val out = ArrayList<String>()
        helper.readableDatabase
            .rawQuery("SELECT name FROM models ORDER BY name COLLATE NOCASE ASC", null)
            .use { c -> while (c.moveToNext()) out.add(c.getString(0)) }
        return out
    }

    /** Adds a model to the catalog, ignoring case-insensitive duplicates. */
    fun addModel(name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        val values = ContentValues().apply { put("name", n) }
        return helper.writableDatabase.insertWithOnConflict(
            "models", null, values, SQLiteDatabase.CONFLICT_IGNORE
        ) != -1L
    }

    fun historyAll(): List<HistoryEntry> {
        val out = ArrayList<HistoryEntry>()
        helper.readableDatabase
            .rawQuery("SELECT * FROM history ORDER BY ts DESC", null)
            .use { c ->
                while (c.moveToNext()) {
                    out.add(HistoryEntry(c.lng("id"), c.lng("account_id"), c.lng("ts"), c.str("task"),
                        c.getColumnIndex("thread_id").let { if (it < 0 || c.isNull(it)) null else c.getLong(it) },
                        c.getColumnIndex("kind").let { if (it < 0 || c.isNull(it)) null else c.getString(it) },
                        c.getColumnIndex("pinned").let { it >= 0 && c.getInt(it) == 1 },
                        c.getColumnIndex("via").let { if (it < 0 || c.isNull(it)) null else c.getString(it) },
                        c.getColumnIndex("from_account_id").let { if (it < 0 || c.isNull(it)) null else c.getLong(it) }))
                }
            }
        return out
    }

    /** Clears the handoff tag of these history rows (disconnecting their accounts from a shared task); returns the old tags. */
    fun unlinkHandoff(rowIds: List<Long>): List<HandoffLink> {
        val db = helper.writableDatabase
        val saved = ArrayList<HandoffLink>()
        db.beginTransaction()
        try {
            for (id in rowIds) {
                db.rawQuery("SELECT via, from_account_id FROM history WHERE id = ?", arrayOf(id.toString())).use { c ->
                    if (c.moveToFirst()) {
                        saved += HandoffLink(id, if (c.isNull(0)) null else c.getString(0), if (c.isNull(1)) null else c.getLong(1))
                    }
                }
                db.execSQL("UPDATE history SET via = NULL, from_account_id = NULL WHERE id = ?", arrayOf<Any>(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return saved
    }

    /** Puts back what [unlinkHandoff] cleared. */
    fun relinkHandoff(links: List<HandoffLink>) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            for (l in links) {
                val v = ContentValues()
                if (l.via == null) v.putNull("via") else v.put("via", l.via)
                if (l.fromAccountId == null) v.putNull("from_account_id") else v.put("from_account_id", l.fromAccountId)
                db.update("history", v, "id = ?", arrayOf(l.rowId.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun addHistory(accountId: Long, ts: Long, task: String, threadId: Long? = null, kind: String? = null): Long {
        val v = ContentValues()
        v.put("account_id", accountId); v.put("ts", ts); v.put("task", task)
        if (threadId == null) v.putNull("thread_id") else v.put("thread_id", threadId)
        if (kind == null) v.putNull("kind") else v.put("kind", kind)
        return helper.writableDatabase.insert("history", null, v)
    }

    fun pinHistory(id: Long, pinned: Boolean) {
        helper.writableDatabase.update("history", ContentValues().apply { put("pinned", if (pinned) 1 else 0) }, "id=?", arrayOf(id.toString()))
    }

    /** Rewrites one check-in's task text and thread link (a title edited after the check-in). */
    fun retitleHistory(id: Long, task: String, threadId: Long?) {
        helper.writableDatabase.update("history", ContentValues().apply {
            put("task", task)
            if (threadId == null) putNull("thread_id") else put("thread_id", threadId)
        }, "id=?", arrayOf(id.toString()))
    }

    fun historyCountForThread(threadId: Long): Int =
        helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM history WHERE thread_id = ?", arrayOf(threadId.toString())).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    fun linkHistory(id: Long, threadId: Long?) {
        helper.writableDatabase.update("history", ContentValues().apply { if (threadId == null) putNull("thread_id") else put("thread_id", threadId) }, "id=?", arrayOf(id.toString()))
    }

    fun threadsAll(): List<WorkThread> {
        val out = mutableListOf<WorkThread>()
        helper.readableDatabase.rawQuery("SELECT * FROM threads ORDER BY updated_at DESC", null).use { c ->
            while (c.moveToNext()) out += WorkThread(c.lng("id"), c.str("title"),
                runCatching { ThreadStatus.valueOf(c.str("status")) }.getOrDefault(ThreadStatus.ACTIVE),
                c.int("priority").coerceIn(1,3), c.getColumnIndex("due").let { if (it < 0 || c.isNull(it)) null else c.getLong(it) },
                c.getColumnIndex("preferred_provider").let { if (it < 0 || c.isNull(it) || c.getString(it).isBlank() ) null else Provider.fromDb(c.getString(it)) },
                c.str("next_step"), c.lng("created_at"), c.lng("updated_at"),
                c.getColumnIndex("source").let { if (it < 0 || c.isNull(it)) "" else c.getString(it) },
                c.getColumnIndex("brief_goal").let { if (it < 0) "" else c.getString(it) ?: "" },
                c.getColumnIndex("brief_decisions").let { if (it < 0) "" else c.getString(it) ?: "" },
                c.getColumnIndex("brief_state").let { if (it < 0) "" else c.getString(it) ?: "" },
                c.getColumnIndex("brief_at").let { if (it < 0) 0L else c.getLong(it) },
                c.getColumnIndex("needs").let { if (it < 0) null else Skill.fromDb(c.getString(it)) })
        }
        return out
    }

    fun saveThread(thread: WorkThread): Long {
        val values = ContentValues().apply {
            put("title", thread.title.trim()); put("status", thread.status.name); put("priority", thread.priority.coerceIn(1,3))
            if (thread.due == null) putNull("due") else put("due", thread.due)
            if (thread.preferredProvider == null) putNull("preferred_provider") else put("preferred_provider", thread.preferredProvider.name)
            put("next_step", thread.nextStep); put("created_at", thread.createdAt); put("updated_at", thread.updatedAt)
            put("source", thread.source); put("brief_goal", thread.briefGoal); put("brief_decisions", thread.briefDecisions)
            put("brief_state", thread.briefState); put("brief_at", thread.briefAt); put("needs", thread.needs?.name ?: "")
        }
        if (thread.id > 0) {
            helper.writableDatabase.update("threads", values, "id=?", arrayOf(thread.id.toString()))
            if (thread.status == ThreadStatus.DONE) helper.writableDatabase.delete("slot_bookings", "thread_id=?", arrayOf(thread.id.toString()))
            return thread.id
        }
        return helper.writableDatabase.insert("threads", null, values)
    }

    fun deleteThread(id: Long) {
        val db = helper.writableDatabase
        db.update("history", ContentValues().apply { putNull("thread_id") }, "thread_id=?", arrayOf(id.toString()))
        db.delete("checkpoints", "thread_id=?", arrayOf(id.toString()))
        db.delete("slot_bookings", "thread_id=?", arrayOf(id.toString()))
        db.delete("threads", "id=?", arrayOf(id.toString()))
        helper.writableDatabase.update("history", ContentValues().apply { putNull("thread_id") }, "thread_id=?", arrayOf(id.toString()))
    }

    fun checkpointsAll(): List<Checkpoint> {
        val out = mutableListOf<Checkpoint>()
        helper.readableDatabase.rawQuery("SELECT * FROM checkpoints ORDER BY ts DESC, id DESC", null).use { c ->
            while (c.moveToNext()) out += Checkpoint(
                c.lng("id"), c.lng("thread_id"),
                c.getColumnIndex("account_id").let { if (it < 0 || c.isNull(it)) null else c.getLong(it) },
                Provider.fromDb(c.str("provider")), c.lng("ts"), c.str("text"), c.str("source")
            )
        }
        return out
    }

    fun checkpointsForThread(threadId: Long): List<Checkpoint> =
        checkpointsAll().filter { it.threadId == threadId }

    fun addCheckpoint(threadId: Long, accountId: Long?, provider: Provider, ts: Long, text: String, source: String = CheckpointSource.MANUAL): Long {
        val body = text.takeLast(CHECKPOINT_MAX)
        val db = helper.writableDatabase
        val values = ContentValues().apply {
            put("thread_id", threadId); if (accountId == null) putNull("account_id") else put("account_id", accountId)
            put("provider", provider.name); put("ts", ts); put("text", body); put("source", source)
        }
        db.beginTransaction()
        try {
            val id = db.insertOrThrow("checkpoints", null, values)
            db.execSQL("DELETE FROM checkpoints WHERE thread_id = ? AND id NOT IN (SELECT id FROM checkpoints WHERE thread_id = ? ORDER BY ts DESC, id DESC LIMIT ?)",
                arrayOf(threadId, threadId, CHECKPOINT_LIMIT))
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun deleteCheckpoint(id: Long) {
        helper.writableDatabase.delete("checkpoints", "id = ?", arrayOf(id.toString()))
    }

    fun bookingsAll(): List<SlotBooking> {
        val out = mutableListOf<SlotBooking>()
        helper.readableDatabase.rawQuery("SELECT * FROM slot_bookings ORDER BY slot_at ASC, id ASC", null).use { c ->
            while (c.moveToNext()) out += SlotBooking(c.lng("id"), c.lng("thread_id"), c.lng("account_id"), c.lng("slot_at"), c.lng("created_at"), c.int("done") == 1)
        }
        return out
    }

    fun createBooking(threadId: Long, accountId: Long, slotAt: Long, createdAt: Long): Long {
        val values = ContentValues().apply {
            put("thread_id", threadId); put("account_id", accountId); put("slot_at", slotAt); put("created_at", createdAt); put("done", 0)
        }
        return helper.writableDatabase.insertOrThrow("slot_bookings", null, values)
    }

    fun completeBooking(id: Long) {
        helper.writableDatabase.update("slot_bookings", ContentValues().apply { put("done", 1) }, "id = ?", arrayOf(id.toString()))
    }

    fun deleteBooking(id: Long) {
        helper.writableDatabase.delete("slot_bookings", "id = ?", arrayOf(id.toString()))
    }

    fun setAccountBestFor(accountId: Long, skills: Set<Skill>) {
        helper.writableDatabase.update("accounts", ContentValues().apply { put("best_for", skillsToCsv(skills)) }, "id = ?", arrayOf(accountId.toString()))
    }

    fun setThreadNeeds(threadId: Long, skill: Skill?) {
        helper.writableDatabase.update("threads", ContentValues().apply { put("needs", skill?.name ?: "") }, "id = ?", arrayOf(threadId.toString()))
    }

    /**
     * Pass null to wipe the history of every account.
     * Besides the check-in log this also empties what the log left behind: the account's current task
     * (title and details), the "Cancel check-in" snapshot and the Up next memory of picks.
     * Clearing everything also removes plans made from check-ins. Accounts, hand-made plans, timers and the last check-in time are left alone.
     */
    fun clearHistory(accountId: Long?) {
        val db = helper.writableDatabase
        val reset = ContentValues().apply {
            put("last_task", ""); put("task_title", "")
            put("undo_hist_id", 0); put("prev_task", ""); put("prev_task_title", "")
            put("prev_checkin", 0); put("prev_reset_at", 0); put("prev_active", 1)
            put("prev_open_run", 0)
            put("current_checkin_id", 0); put("prev_current_checkin_id", 0)
        }
        db.beginTransaction()
        try {
            if (accountId == null) {
                db.delete("history", null, null)
                db.delete("pick_events", null, null)
                db.delete("window_ratings", null, null)
                db.update("accounts", reset, null, null)
                // Plans that a check-in created go with the history; plans made by hand (or older ones) stay.
                val checkInThreadIds = mutableListOf<String>()
                db.rawQuery("SELECT id FROM threads WHERE source = ?", arrayOf(ThreadSource.CHECK_IN)).use { c ->
                    while (c.moveToNext()) checkInThreadIds += c.getLong(0).toString()
                }
                checkInThreadIds.forEach { threadId ->
                    db.delete("checkpoints", "thread_id = ?", arrayOf(threadId))
                    db.delete("slot_bookings", "thread_id = ?", arrayOf(threadId))
                }
                db.delete("threads", "source = ?", arrayOf(ThreadSource.CHECK_IN))
                db.delete("checkpoints", null, null) // checkpoints are history-derived; manual plans remain intact
                db.delete("slot_bookings", "done = 1", null)
            } else {
                val arg = arrayOf(accountId.toString())
                db.delete("history", "account_id = ?", arg)
                db.delete("pick_events", "account_id = ?", arg)
                db.delete("window_ratings", "account_id = ?", arg)
                db.update("accounts", reset, "id = ?", arg)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Records that the account is being used now: logs it in the history and
     * schedules the next reset exactly [cycleMinutes] ahead (see [windowEnd]; no extra rounding).
     */
    /**
     * [source] says how the account was chosen: [PickKind.UP_NEXT] (the Up next card; becomes
     * [PickKind.SWIPED] if suggestions were swiped away first), [PickKind.LEGACY] (seeded or
     * imported, no favour signal) or [PickKind.MANUAL] (anything else).
     * [via] is the display tag for a MANUAL check-in (see [HistoryVia]); Up next picks tag themselves.
     */
    fun checkIn(id: Long, task: String?, now: Long, cycleMinutes: Int, source: String = PickKind.MANUAL, via: String? = null, fromAccountId: Long? = null): Account? {
        val a = getAccount(id) ?: return null
        // A Not in use account is never checked in: a check-in would silently switch it back on.
        if (!a.active) return null
        // [task] is title + details as one text (see composeTask); null or blank keeps the current task.
        val t = task?.trim().orEmpty()
        val (newTitle, newDetails) = splitTask(t)
        // cycleMinutes <= 0 (NO_WINDOW): the service has no timed window, so no reset time is set.
        val next = if (cycleMinutes <= 0) 0L else windowEnd(now, cycleMinutes)
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            // A blank task keeps the account's current one, so the entry still belongs to that thread.
            val linkTitle = newTitle.ifBlank { a.displayTitle }
            val threadId = if (linkTitle.isNotBlank()) {
                val matched = matchThreadTitle(linkTitle, threadsAll())
                if (matched != null) {
                    // First check-in of a plan, or work picked up again after "Done": the thread is active again.
                    if (matched.status != ThreadStatus.ACTIVE && matched.status != ThreadStatus.WAITING) {
                        saveThread(matched.copy(status = ThreadStatus.ACTIVE, updatedAt = now))
                    }
                    matched.id
                } else saveThread(WorkThread(0, linkTitle.trim(), ThreadStatus.ACTIVE, 2, createdAt = now, updatedAt = now, source = ThreadSource.CHECK_IN))
            } else null
            val histId = addHistory(id, now, t, threadId, if (t.isNotBlank()) "CHECK_IN" else "CHECK_IN")
            db.update("slot_bookings", ContentValues().apply { put("done", 1) },
                "account_id = ? AND slot_at <= ? AND done = 0", arrayOf(id.toString(), now.toString()))
            val updated = a.copy(
                lastTask = if (t.isNotEmpty()) newDetails else a.lastTask,
                taskTitle = if (t.isNotEmpty()) newTitle else a.taskTitle,
                lastCheckIn = now,
                resetAt = next,
                active = true,
                // Snapshot of what this check-in overwrites, so it can be cancelled exactly.
                undoHistId = histId,
                currentCheckInId = histId,
                prevCurrentCheckInId = a.currentCheckInId,
                prevResetAt = a.resetAt,
                prevActive = a.active,
                prevTask = a.lastTask,
                prevTaskTitle = a.taskTitle,
                prevCheckIn = a.lastCheckIn,
                // A check-in opens a fresh window: running, not limited.
                limited = false,
                prevLimited = a.limited,
                // No timed window: nothing ends the run by itself, so it counts up until it is finished.
                openRun = cycleMinutes <= 0,
                prevOpenRun = a.openRun
            )
            update(updated)
            val tag = logPick(id, histId, source, via)
            if (tag != null) db.execSQL("UPDATE history SET via = ? WHERE id = ?", arrayOf<Any>(tag, histId))
            if (fromAccountId != null) db.execSQL("UPDATE history SET from_account_id = ? WHERE id = ?", arrayOf<Any>(fromAccountId, histId))
            db.setTransactionSuccessful()
            return updated
        } finally {
            db.endTransaction()
        }
    }

    /** Records how this check-in was chosen. Time is real time, not a back-dated start. */
    private fun logPick(accountId: Long, histId: Long, source: String, via: String?): String? {
        val db = helper.writableDatabase
        val at = System.currentTimeMillis()
        var kind = when (source) {
            PickKind.UP_NEXT -> PickKind.UP_NEXT
            PickKind.LEGACY -> PickKind.LEGACY
            else -> PickKind.MANUAL
        }
        var swipes = 0
        if (kind == PickKind.UP_NEXT) {
            var lastPick = 0L
            db.rawQuery("SELECT COALESCE(MAX(ts), 0) FROM pick_events WHERE kind <> ?", arrayOf(PickKind.SWIPE)).use { c ->
                if (c.moveToFirst()) lastPick = c.getLong(0)
            }
            val since = maxOf(lastPick, at - PickTuning.SESSION_MS)
            db.rawQuery("SELECT COUNT(*) FROM pick_events WHERE kind = ? AND ts > ?", arrayOf(PickKind.SWIPE, since.toString())).use { c ->
                if (c.moveToFirst()) swipes = c.getInt(0)
            }
            if (swipes > 0) kind = PickKind.SWIPED
        }
        val v = ContentValues()
        v.put("account_id", accountId); v.put("ts", at); v.put("kind", kind)
        v.put("swipes", swipes); v.put("hist_id", histId)
        db.insert("pick_events", null, v)
        return when (kind) {
            PickKind.UP_NEXT -> HistoryVia.UP_NEXT
            PickKind.SWIPED -> HistoryVia.swiped(swipes)
            PickKind.LEGACY -> null
            else -> via
        }
    }

    /** An Up next swipe: a mild, fading "not now" for that account. */
    fun addSwipe(accountId: Long, ts: Long) {
        val v = ContentValues()
        v.put("account_id", accountId); v.put("ts", ts); v.put("kind", PickKind.SWIPE)
        v.put("swipes", 0); v.putNull("hist_id")
        helper.writableDatabase.insert("pick_events", null, v)
    }

    /** Every rated window, oldest first. */
    fun ratingsAll(): List<WindowRating> {
        val out = ArrayList<WindowRating>()
        helper.readableDatabase.rawQuery(
            "SELECT account_id, hist_id, ts, lasted, outcome, understood, context, speed FROM window_ratings ORDER BY ts", null
        ).use { c ->
            fun n(i: Int): Int? = if (c.isNull(i)) null else c.getInt(i)
            while (c.moveToNext()) out.add(WindowRating(c.getLong(0), c.getLong(1), c.getLong(2), n(3), n(4), n(5), n(6), n(7)))
        }
        return out
    }

    /** Saves a window's rating; a window that already has one is replaced. */
    fun saveRating(r: WindowRating) {
        val v = ContentValues()
        v.put("account_id", r.accountId); v.put("hist_id", r.histId); v.put("ts", r.ts)
        fun put(key: String, x: Int?) { if (x == null) v.putNull(key) else v.put(key, x) }
        put("lasted", r.lasted); put("outcome", r.outcome); put("understood", r.understood)
        put("context", r.context); put("speed", r.speed)
        helper.writableDatabase.insertWithOnConflict("window_ratings", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /**
     * The most recent choices, oldest first: logged picks and swipes, plus check-ins from before
     * picks were tracked (read from the history, counted as [PickKind.LEGACY]).
     */
    fun pickEvents(limit: Int = PickTuning.EVENT_LIMIT): List<PickEvent> {
        val db = helper.readableDatabase
        val out = ArrayList<PickEvent>()
        db.rawQuery("SELECT account_id, ts, kind, swipes FROM pick_events ORDER BY ts DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) out.add(PickEvent(c.getLong(0), c.getLong(1), c.getString(2), c.getInt(3)))
        }
        db.rawQuery(
            "SELECT account_id, ts FROM history WHERE (kind IS NULL OR kind = 'CHECK_IN') " +
                "AND id NOT IN (SELECT hist_id FROM pick_events WHERE hist_id IS NOT NULL) " +
                "ORDER BY ts DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(PickEvent(c.getLong(0), c.getLong(1), PickKind.LEGACY))
        }
        return out.sortedBy { it.ts }.takeLast(limit)
    }

    /**
     * Undoes the latest check-in: removes its history entry and restores the timer, status,
     * last task and last check-in time from before it. Returns null if there is nothing to cancel.
     */
    fun cancelCheckIn(id: Long): Account? {
        val a = getAccount(id) ?: return null
        if (a.undoHistId <= 0L) return null
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            // A thread that this very check-in created, and nothing else uses, goes away with it.
            var undoThread: Long? = null
            var undoTs = 0L
            db.rawQuery("SELECT thread_id, ts FROM history WHERE id = ?", arrayOf(a.undoHistId.toString())).use { c ->
                if (c.moveToFirst()) { if (!c.isNull(0)) undoThread = c.getLong(0); undoTs = c.getLong(1) }
            }
            db.delete("history", "id = ?", arrayOf(a.undoHistId.toString()))
            db.delete("pick_events", "hist_id = ?", arrayOf(a.undoHistId.toString()))
            db.delete("window_ratings", "hist_id = ?", arrayOf(a.undoHistId.toString()))
            undoThread?.let { tid ->
                val left = db.rawQuery("SELECT COUNT(*) FROM history WHERE thread_id = ?", arrayOf(tid.toString())).use { c ->
                    if (c.moveToFirst()) c.getInt(0) else 0
                }
                val t = threadsAll().firstOrNull { it.id == tid }
                if (left == 0 && t != null && t.status == ThreadStatus.ACTIVE && t.createdAt == undoTs) deleteThread(tid)
            }
            val reverted = a.copy(
                lastTask = a.prevTask,
                taskTitle = a.prevTaskTitle,
                lastCheckIn = a.prevCheckIn,
                resetAt = a.prevResetAt,
                active = a.prevActive,
                undoHistId = 0L,
                currentCheckInId = a.prevCurrentCheckInId,
                prevCurrentCheckInId = 0L,
                prevResetAt = 0L,
                prevActive = true,
                prevTask = "",
                prevTaskTitle = "",
                prevCheckIn = 0L,
                limited = a.prevLimited,
                prevLimited = false,
                openRun = a.prevOpenRun,
                prevOpenRun = false
            )
            update(reverted)
            db.setTransactionSuccessful()
            return reverted
        } finally {
            db.endTransaction()
        }
    }
}
