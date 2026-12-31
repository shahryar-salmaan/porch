package com.porch.app.data

import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** A row of a mini app (database update 063): made on the phone, synced when there is internet. */
interface MiniRow {
    val id: String
    val profileId: String
    val deleted: Boolean
    val updatedAt: String?
}

/** What is kept on the phone for one mini-app table: every row, which ones still need sending, and the last sync time. */
@Serializable
data class MiniSnapshot<T>(val rows: List<T> = emptyList(), val dirty: Set<String> = emptySet(), val cursor: String? = null,
    /** When the last full sync ended (the phone's clock). */ val at: Long = 0)

/**
 * One mini-app table, kept on the phone so it opens instantly and works offline (like Google Keep).
 *  - A change is saved on the phone at once and marked to send.
 *  - Syncing sends the marked rows, then asks only for rows changed since the last sync.
 *  - A row changed on the phone and not sent yet is never overwritten by an older copy.
 * Nothing listens to the database live, so the mini apps add no load while you use them.
 */
class MiniTable<T : MiniRow>(
    val table: String,
    private val serializer: KSerializer<T>,
    /** Tables whose rows must reach the database first (wallet accounts before their entries). */
    private val after: List<MiniTable<*>> = emptyList(),
) {
    private val _rows = MutableStateFlow<List<T>>(emptyList())
    /** The live rows (deleted ones left out). */
    val rows: StateFlow<List<T>> = _rows.asStateFlow()
    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()
    /** Changes waiting for internet. */
    private val _waiting = MutableStateFlow(0)
    val waiting: StateFlow<Int> = _waiting.asStateFlow()

    private var owner: String? = null
    /** Whose rows are loaded (null before open and after sign-out). */
    val openFor: String? get() = owner
    // Changed by the screen and by syncing at the same time, so only touched inside synchronized(guard).
    private val guard = Any()
    private var all = LinkedHashMap<String, T>()
    private var dirty = mutableSetOf<String>()
    private var cursor: String? = null
    private var syncedAt = 0L
    private val lock = Mutex()
    private val snapSer = MiniSnapshot.serializer(serializer)
    private var pending: Job? = null

    private val _gone = MutableStateFlow<List<T>>(emptyList())
    /** Deleted rows still on this phone (the database keeps them for 60 days): the Trash of Notes. */
    val gone: StateFlow<List<T>> = _gone.asStateFlow()

    private fun publish() = synchronized(guard) {
        _rows.value = all.values.filter { !it.deleted }
        _gone.value = all.values.filter { it.deleted }
        _waiting.value = dirty.size
    }

    private val writing = Any()
    private val writeAsked = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Writes the phone's copy now. The newest rows are read inside the lock, so an older copy can't land last. */
    private fun persist() { synchronized(writing) {
        writeAsked.set(false)
        val context = OfflineStore.app ?: return
        val (who, snap) = synchronized(guard) { (owner ?: return) to MiniSnapshot(all.values.toList(), dirty.toSet(), cursor, syncedAt) }
        OfflineStore.save(context, who, "mini-$table", snapSer, snap)
    } }

    /** The same, at once but beside the screen: with many rows, writing them made every tap stutter. */
    private fun persistSoon() { if (writeAsked.compareAndSet(false, true)) scope.launch { persist() } }

    /** Nothing to send, and what's here was checked less than [maxAge] ago. */
    private fun fresh(maxAge: Long) = synchronized(guard) { dirty.isEmpty() && System.currentTimeMillis() - syncedAt in 0 until maxAge }

    /**
     * Opens the phone's copy for this profile (cheap if already open), then syncs in the background.
     * With [maxAge], a copy checked that recently is good enough (Porch opening, only for the reminders).
     */
    fun open(profileId: String, maxAge: Long = 5_000) {
        if (ViewAs.on) return   // in the owner's view rows come from look(), and only after opening the app is logged
        if (owner != profileId) {
            persist()   // what the profile before this one changed a moment ago
            val snap = OfflineStore.app?.let { OfflineStore.load(it, profileId, "mini-$table", snapSer) } ?: MiniSnapshot()
            synchronized(guard) {
                owner = profileId
                all = LinkedHashMap(snap.rows.associateBy { it.id })
                dirty = snap.dirty.toMutableSet()
                cursor = snap.cursor; syncedAt = snap.at
            }
            publish()
        }
        if (!fresh(maxAge)) syncSoon(0)
    }

    /** The internet is back: send what waits, and look for news unless that was done a moment ago. */
    internal fun syncIfDue() { if (!fresh(AWHILE)) syncSoon(500) }

    /** Saves a new or changed row on the phone and sends it soon. */
    fun put(row: T) {
        if (ViewAs.on) return AppState.toast("This is a read-only view. Nothing was changed.")
        putAll(listOf(row))
    }

    /** Several at once: one redraw and one write, however many. */
    fun putAll(changed: List<T>) {
        if (ViewAs.on) return AppState.toast("This is a read-only view. Nothing was changed.")
        if (changed.isEmpty()) return
        synchronized(guard) { changed.forEach { all[it.id] = it; dirty += it.id } }
        publish()
        persistSoon()
        syncSoon()
    }

    /** Rows for the picture tests, which have no server. */
    internal fun showForTests(profileId: String, list: List<T>) {
        synchronized(guard) { owner = profileId; all = LinkedHashMap(list.associateBy { it.id }); dirty = mutableSetOf() }
        publish()
    }

    fun get(id: String): T? = synchronized(guard) { all[id]?.takeIf { !it.deleted } }

    /**
     * The owner's read-only view: their rows, in memory only. With no [owner] set, nothing here is saved on this
     * phone, sent, or used for reminders. The database decides which rows a view may see.
     */
    suspend fun look(profileId: String, more: (List<T>) -> List<T> = { it }) = lock.withLock {
        val view = ViewAs.now.value ?: return@withLock
        close()
        val found = mutableListOf<T>()
        while (true) {
            val page = Backend.client.from(table).select {
                filter { eq("profile_id", profileId); eq("deleted", false) }
                order("updated_at", Order.ASCENDING); order("id", Order.ASCENDING)
                range(found.size.toLong(), found.size + 499L)
            }.decodeList<JsonObject>().map { Backend.json.decodeFromJsonElement(serializer, it) }
            found += page
            if (page.size < 500) break
        }
        if (ViewAs.now.value !== view) return@withLock   // left meanwhile
        synchronized(guard) { all = LinkedHashMap(more(found).associateBy { it.id }) }
        publish()
    }

    /** Several changes made together are sent together, a moment later. */
    fun syncSoon(delayMs: Long = 1200) {
        pending?.cancel()
        pending = scope.launch { delay(delayMs); sync() }
    }

    suspend fun sync() {
        val who = owner ?: return
        if (ViewAs.on) return
        if (!Connectivity.online.value) return
        lock.withLock {
            _syncing.value = true
            try {
                after.forEach { it.pushOnly() }
                push(who)
                pull(who)
                synchronized(guard) { if (owner == who) syncedAt = System.currentTimeMillis() }
            } catch (_: Exception) {
                // offline or the server is busy: the changes stay marked and go next time
            } finally {
                _syncing.value = false
                persist()
                publish()
            }
        }
    }

    private suspend fun pushOnly() {
        val who = owner ?: return
        lock.withLock { runCatching { push(who) }; persist(); publish() }
    }

    private suspend fun push(who: String) {
        val send = synchronized(guard) { dirty.mapNotNull { all[it] } }.filter { it.profileId == who }
        for (part in send.chunked(200)) {
            val body = JsonArray(part.map { toSend(serializer, it) })
            Backend.client.from(table).upsert(body) { onConflict = "id" }
            // only rows not changed again while sending stop being marked
            synchronized(guard) { part.forEach { sent -> if (all[sent.id] === sent) dirty -= sent.id } }
        }
    }

    private suspend fun pull(who: String) {
        // A little overlap, so a change saved at the same moment as the last sync is not missed.
        val since = cursor?.let { runCatching { java.time.OffsetDateTime.parse(it).minusMinutes(2).toString() }.getOrNull() }
        var from = 0L
        var newest = cursor
        while (true) {
            val page = Backend.client.from(table).select {
                filter {
                    eq("profile_id", who)
                    if (since != null) gt("updated_at", since)
                }
                order("updated_at", Order.ASCENDING)
                range(from, from + 499)
            }.decodeList<JsonObject>().map { Backend.json.decodeFromJsonElement(serializer, it) }
            for (row in page) {
                synchronized(guard) { if (owner == who && row.id !in dirty) all[row.id] = row }
                if (newest == null || (row.updatedAt ?: "") > newest!!) newest = row.updatedAt
            }
            if (page.size < 500) break
            from += 500
        }
        synchronized(guard) { if (owner == who) cursor = newest }
    }

    /** Signing out or switching profiles: forget what's in memory (the files stay with their profile). */
    fun close() {
        if (writeAsked.get()) persist()   // a change made a moment ago
        synchronized(guard) { owner = null; all = LinkedHashMap(); dirty = mutableSetOf(); cursor = null; syncedAt = 0 }
        publish()
    }

    companion object {
        /** How old a copy may be when nobody has the mini app open. */
        const val AWHILE = 15 * 60_000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

/**
 * A row as it is sent. Empty things are sent as empty (null): left out, the database would keep the old value,
 * so a date or reminder you removed came back with the next sync.
 */
internal fun <T> toSend(serializer: KSerializer<T>, row: T): JsonObject =
    JsonObject(sendJson.encodeToJsonElement(serializer, row).jsonObject - "updated_at" - "created_at")
private val sendJson = kotlinx.serialization.json.Json(Backend.json) { explicitNulls = true }

/** Every mini app's tables, so they can be synced together (when the internet comes back, for example). */
object MiniApps {
    val notes = MiniTable("mini_notes", MiniNote.serializer())
    val tasks = MiniTable("mini_tasks", MiniTask.serializer())
    val events = MiniTable("mini_events", MiniEvent.serializer())
    val accounts = MiniTable("wallet_accounts", WalletAccount.serializer())
    val entries = MiniTable("wallet_entries", WalletEntry.serializer(), after = listOf(accounts))
    val categories = MiniTable("wallet_categories", WalletCategory.serializer())
    val plans = MiniTable("wallet_plans", WalletPlan.serializer())
    val streaks = MiniTable("mini_streaks", MiniStreak.serializer())
    val streakLogs = MiniTable("mini_streak_logs", StreakLog.serializer(), after = listOf(streaks))
    private val tables = listOf(notes, tasks, events, accounts, entries, categories, plans, streaks, streakLogs)

    fun newId(): String = java.util.UUID.randomUUID().toString()

    /** Internet came back: send whatever was waiting. */
    fun syncAll() = tables.forEach { it.syncIfDue() }

    fun closeAll() = tables.forEach { it.close() }

    /** What a mini app needs in the owner's view, once opening it is logged. */
    suspend fun look(app: String, profileId: String) = when (app) {
        "notes" -> notes.look(profileId)
        "tasks" -> tasks.look(profileId)
        "calendar" -> { events.look(profileId); tasks.look(profileId) }
        "wallet" -> { entries.look(profileId); categories.look(profileId); plans.look(profileId); accounts.look(profileId) { withOlderAccounts(it, entries.rows.value, profileId) } }
        else -> Unit
    }

    /** Before signing out: a last try (5 s at most) to send changes still on the phone. */
    val unsent get() = tables.any { it.waiting.value > 0 }
    suspend fun flush() { kotlinx.coroutines.withTimeoutOrNull(5000) { tables.forEach { it.sync() } } }

    /** Removes deleted rows older than 60 days from the database (now and then). */
    fun cleanup() = MiniTable.scope.launch { runCatching { Backend.client.postgrest.rpc("mini_cleanup") } }
}

/** New wallet entries can belong to an account made before the view's start date, which stays private: a stand-in without its name. */
internal fun withOlderAccounts(accounts: List<WalletAccount>, entries: List<WalletEntry>, profileId: String): List<WalletAccount> {
    val known = accounts.map { it.id }.toSet()
    val older = entries.flatMap { listOfNotNull(it.accountId, it.toAccountId) }.distinct().filter { it !in known }
    return accounts + older.mapIndexed { i, id -> WalletAccount(id, profileId, if (older.size == 1) "Older account" else "Older account ${i + 1}", "other") }
}

// The rows ------------------------------------------------------------------------------------

@Serializable
data class CheckItem(val t: String = "", val d: Boolean = false)

@Serializable
data class MiniNote(
    override val id: String,
    @kotlinx.serialization.SerialName("profile_id") override val profileId: String,
    val title: String = "",
    val body: String = "",
    val checklist: List<CheckItem>? = null,
    val color: String = "",
    val labels: List<String> = emptyList(),
    val pinned: Boolean = false,
    val archived: Boolean = false,
    @kotlinx.serialization.SerialName("reminder_at") val reminderAt: String? = null,
    /** Its place when arranged by hand (update 117), bigger is higher; null: by when it was made. */
    val position: Double? = null,
    override val deleted: Boolean = false,
    @kotlinx.serialization.SerialName("created_at") val createdAt: String? = null,
    @kotlinx.serialization.SerialName("updated_at") override val updatedAt: String? = null,
) : MiniRow

@Serializable
data class MiniTask(
    override val id: String,
    @kotlinx.serialization.SerialName("profile_id") override val profileId: String,
    val title: String,
    val notes: String = "",
    val list: String = "",
    @kotlinx.serialization.SerialName("due_on") val dueOn: String? = null,
    @kotlinx.serialization.SerialName("due_time") val dueTime: String? = null,
    val priority: Int = 0,
    val done: Boolean = false,
    @kotlinx.serialization.SerialName("done_at") val doneAt: String? = null,
    /** "none", "daily", "weekdays" (Sunday to Thursday), "weekly", "monthly" or "yearly" (update 116). */
    val repeat: String = "none",
    /** Smaller steps inside the task (update 116). */
    val steps: List<CheckItem>? = null,
    override val deleted: Boolean = false,
    @kotlinx.serialization.SerialName("created_at") val createdAt: String? = null,
    @kotlinx.serialization.SerialName("updated_at") override val updatedAt: String? = null,
) : MiniRow

@Serializable
data class MiniEvent(
    override val id: String,
    @kotlinx.serialization.SerialName("profile_id") override val profileId: String,
    val title: String,
    val notes: String = "",
    @kotlinx.serialization.SerialName("starts_on") val startsOn: String,
    @kotlinx.serialization.SerialName("ends_on") val endsOn: String? = null,
    @kotlinx.serialization.SerialName("start_time") val startTime: String? = null,
    @kotlinx.serialization.SerialName("end_time") val endTime: String? = null,
    val color: String = "",
    val repeat: String = "none",
    /** Minutes before to remind; null: when it starts (8 in the morning for all-day ones); -1: never (update 116). */
    @kotlinx.serialization.SerialName("remind_min") val remindMin: Int? = null,
    override val deleted: Boolean = false,
    @kotlinx.serialization.SerialName("created_at") val createdAt: String? = null,
    @kotlinx.serialization.SerialName("updated_at") override val updatedAt: String? = null,
) : MiniRow

@Serializable
data class WalletAccount(
    override val id: String,
    @kotlinx.serialization.SerialName("profile_id") override val profileId: String,
    val name: String,
    val kind: String = "cash",
    val currency: String = "BDT",
    val opening: Double = 0.0,
    val color: String = "",
    /** null: not a credit card; 0: one whose limit wasn't told (update 182). */ @kotlinx.serialization.SerialName("credit_limit") val creditLimit: Double? = null,
    /** The day of the month a credit card must be paid. */ @kotlinx.serialization.SerialName("due_day") val dueDay: Int? = null,
    val archived: Boolean = false,
    override val deleted: Boolean = false,
    @kotlinx.serialization.SerialName("created_at") val createdAt: String? = null,
    @kotlinx.serialization.SerialName("updated_at") override val updatedAt: String? = null,
) : MiniRow

/** Your own Wallet category, or your change to a built-in one (same name): its emoji, hidden, a monthly budget (update 071). */
@Serializable
data class WalletCategory(
    override val id: String,
    @kotlinx.serialization.SerialName("profile_id") override val profileId: String,
    val kind: String = "expense",
    val name: String,
    val emoji: String = "",
    val hidden: Boolean = false,
    val budget: Double? = null,
    val position: Int = 0,
    override val deleted: Boolean = false,
    @kotlinx.serialization.SerialName("created_at") val createdAt: String? = null,
    @kotlinx.serialization.SerialName("updated_at") override val updatedAt: String? = null,
) : MiniRow

@Serializable
data class WalletEntry(
    override val id: String,
    @kotlinx.serialization.SerialName("profile_id") override val profileId: String,
    @kotlinx.serialization.SerialName("account_id") val accountId: String,
    val kind: String,
    val amount: Double,
    @kotlinx.serialization.SerialName("to_account_id") val toAccountId: String? = null,
    val category: String = "",
    val note: String = "",
    @kotlinx.serialization.SerialName("happened_on") val happenedOn: String,
    /** The bill or debt it belongs to (update 174). */ @kotlinx.serialization.SerialName("plan_id") val planId: String? = null,
    /** What arrives in an account of another currency; null: the same amount. */ @kotlinx.serialization.SerialName("to_amount") val toAmount: Double? = null,
    override val deleted: Boolean = false,
    @kotlinx.serialization.SerialName("created_at") val createdAt: String? = null,
    @kotlinx.serialization.SerialName("updated_at") override val updatedAt: String? = null,
) : MiniRow

/** A bill or regular income, money lent or borrowed, a saving goal, or the budget for a whole month (update 174). */
@Serializable
data class WalletPlan(
    override val id: String,
    @kotlinx.serialization.SerialName("profile_id") override val profileId: String,
    val kind: String,
    val name: String = "",
    val emoji: String = "",
    val amount: Double,
    val currency: String = "BDT",
    val flow: String = "expense",
    @kotlinx.serialization.SerialName("account_id") val accountId: String? = null,
    val category: String = "",
    val repeats: String = "none",
    val day: Int? = null,
    @kotlinx.serialization.SerialName("next_on") val nextOn: String? = null,
    val auto: Boolean = false,
    val remind: Boolean = true,
    val saved: Double = 0.0,
    val note: String = "",
    val done: Boolean = false,
    val position: Int = 0,
    override val deleted: Boolean = false,
    @kotlinx.serialization.SerialName("created_at") val createdAt: String? = null,
    @kotlinx.serialization.SerialName("updated_at") override val updatedAt: String? = null,
) : MiniRow

/** Something you're quitting (update 077). The clean time counts from started_at or the last relapse. */
@Serializable
data class MiniStreak(
    override val id: String,
    @kotlinx.serialization.SerialName("profile_id") override val profileId: String,
    val name: String,
    val emoji: String = "",
    @kotlinx.serialization.SerialName("started_at") val startedAt: String,
    val reason: String = "",
    @kotlinx.serialization.SerialName("goal_days") val goalDays: Int? = null,
    @kotlinx.serialization.SerialName("daily_cost") val dailyCost: Double? = null,
    @kotlinx.serialization.SerialName("reminder_time") val reminderTime: String? = null,
    val color: String = "",
    val archived: Boolean = false,
    val position: Int = 0,
    override val deleted: Boolean = false,
    @kotlinx.serialization.SerialName("created_at") val createdAt: String? = null,
    @kotlinx.serialization.SerialName("updated_at") override val updatedAt: String? = null,
) : MiniRow

/** A relapse or a daily check-in of a streak (update 077). */
@Serializable
data class StreakLog(
    override val id: String,
    @kotlinx.serialization.SerialName("profile_id") override val profileId: String,
    @kotlinx.serialization.SerialName("streak_id") val streakId: String,
    val kind: String,
    @kotlinx.serialization.SerialName("happened_at") val happenedAt: String,
    val mood: Int? = null,
    val urge: Int? = null,
    val note: String = "",
    override val deleted: Boolean = false,
    @kotlinx.serialization.SerialName("created_at") val createdAt: String? = null,
    @kotlinx.serialization.SerialName("updated_at") override val updatedAt: String? = null,
) : MiniRow
