package dev.martin.friction.data

import android.content.Context
import dev.martin.friction.FLog
import dev.martin.friction.engine.Config
import dev.martin.friction.engine.Defaults
import dev.martin.friction.engine.GroupState
import dev.martin.friction.engine.Rewards
import dev.martin.friction.engine.Wallet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File

private fun writeAtomically(file: File, text: String) {
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(file)) {
        file.writeText(text)
        tmp.delete()
    }
}

/** The user's configuration, kept in memory and saved to config.json on every change. */
object ConfigStore {
    private lateinit var file: File
    private val _config = MutableStateFlow(Config())
    val config: StateFlow<Config> = _config
    val current: Config get() = _config.value

    fun init(context: Context) {
        file = File(context.filesDir, "config.json")
        _config.value = if (file.exists()) {
            try {
                Json.configFromJson(file.readText())
            } catch (e: Exception) {
                FLog.e("Config", "config.json unreadable, backing it up and using defaults", e)
                file.copyTo(File(context.filesDir, "config.broken.${System.currentTimeMillis()}.json"), overwrite = true)
                Defaults.config()
            }
        } else {
            FLog.i("Config", "first launch: creating example configuration")
            Defaults.config().also { save(it) }
        }
    }

    fun update(reason: String, transform: (Config) -> Config) {
        val next = transform(_config.value)
        _config.value = next
        save(next)
        FLog.i("Config", "changed: $reason")
    }

    /** Replace everything (import). Throws if the JSON is invalid. */
    fun import(text: String) {
        val parsed = Json.configFromJson(text)
        update("imported configuration") { parsed }
    }

    fun export(): String = Json.configToJson(_config.value)

    private fun save(c: Config) {
        try {
            writeAtomically(file, Json.configToJson(c))
        } catch (e: Exception) {
            FLog.e("Config", "saving config failed", e)
        }
    }
}

/** Runtime state of all groups (sessions, blocks, interruptions), saved to state.json. */
object StateStore {
    private lateinit var file: File
    private val states = mutableMapOf<String, GroupState>()

    fun init(context: Context) {
        file = File(context.filesDir, "state.json")
        if (file.exists()) {
            try {
                states.putAll(Json.statesFromJson(file.readText()))
            } catch (e: Exception) {
                FLog.e("State", "state.json unreadable, starting fresh", e)
            }
        }
        FLog.i("State", "loaded state for ${states.size} group(s)")
    }

    @Synchronized
    fun get(groupId: String): GroupState = states[groupId] ?: GroupState()

    @Synchronized
    fun put(groupId: String, state: GroupState, persist: Boolean) {
        states[groupId] = state
        if (persist) save()
    }

    @Synchronized
    fun save() {
        try {
            writeAtomically(file, Json.statesToJson(states))
        } catch (e: Exception) {
            FLog.e("State", "saving state failed", e)
        }
    }
}

/**
 * Structured events (one JSON object per line) for later analysis:
 * attempts, results, walk-aways, blocks, kicks, service on/off, debug actions.
 */
object StatsLog {
    private lateinit var file: File

    fun init(context: Context) {
        file = File(context.filesDir, "stats.jsonl")
    }

    @Synchronized
    fun event(type: String, vararg fields: Pair<String, Any?>) {
        val o = JSONObject().put("t", System.currentTimeMillis()).put("type", type)
        fields.forEach { (k, v) -> o.put(k, v ?: JSONObject.NULL) }
        FLog.i("Stats", o.toString())
        try {
            file.appendText(o.toString() + "\n")
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun readAll(): String = try {
        if (file.exists()) file.readText() else ""
    } catch (e: Exception) {
        ""
    }
}

/** Token balance and reward progress, saved to wallet.json. All changes are logged to the stats. */
object WalletStore {
    private lateinit var file: File
    private val _wallet = MutableStateFlow(Wallet())
    val wallet: StateFlow<Wallet> = _wallet
    val balance: Int get() = _wallet.value.balance

    fun init(context: Context) {
        file = File(context.filesDir, "wallet.json")
        if (file.exists()) {
            try {
                _wallet.value = Json.walletFromJson(file.readText())
            } catch (e: Exception) {
                FLog.e("Wallet", "wallet.json unreadable, starting at 0 tokens", e)
            }
        }
        FLog.i("Wallet", "loaded: ${_wallet.value.balance} token(s)")
    }

    /** Replaces the wallet; [persist] = write to disk now (reward progress is saved every few seconds). */
    @Synchronized
    fun set(w: Wallet, persist: Boolean) {
        _wallet.value = w
        if (persist) save()
    }

    @Synchronized
    fun add(amount: Int, reason: String) {
        if (amount == 0) return
        set(_wallet.value.copy(balance = _wallet.value.balance + amount), persist = true)
        FLog.i("Wallet", "+$amount ($reason) -> ${_wallet.value.balance}")
        StatsLog.event("tokens_gained", "amount" to amount, "reason" to reason, "balance" to _wallet.value.balance)
    }

    /** False (and nothing changes) if the balance is too low. */
    @Synchronized
    fun spend(amount: Int, reason: String): Boolean {
        val next = Rewards.spend(_wallet.value, amount) ?: return false
        set(next, persist = true)
        FLog.i("Wallet", "-$amount ($reason) -> ${next.balance}")
        StatsLog.event("tokens_spent", "amount" to amount, "reason" to reason, "balance" to next.balance)
        return true
    }

    @Synchronized
    fun save() {
        try {
            writeAtomically(file, Json.walletToJson(_wallet.value))
        } catch (e: Exception) {
            FLog.e("Wallet", "saving wallet failed", e)
        }
    }
}

/** The English dictionary for the Words task (SCOWL via Debian's wamerican + wbritish, see assets/words-LICENSE.txt). */
object Dictionary {
    @Volatile private var words: Set<String>? = null

    /** Loads on first use (~65k words, a few hundred ms); call off the main thread if possible. */
    fun get(context: Context): Set<String> = words ?: synchronized(this) {
        words ?: context.assets.open("words.txt").bufferedReader().useLines { lines ->
            lines.map { it.trim() }.filter { it.isNotEmpty() }.toHashSet()
        }.also {
            words = it
            FLog.d("Words", "dictionary loaded: ${it.size} words")
        }
    }
}

/** Every word ever accepted as valid in a Words task (all variants share it), one per line in words_used.txt. */
object UsedWords {
    private lateinit var file: File
    private val used = linkedSetOf<String>()

    fun init(context: Context) {
        file = File(context.filesDir, "words_used.txt")
        if (file.exists()) {
            try {
                file.readLines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { used += it }
            } catch (e: Exception) {
                FLog.e("Words", "words_used.txt unreadable", e)
            }
        }
    }

    @Synchronized
    fun snapshot(): Set<String> = used.toSet()

    @Synchronized
    fun count(): Int = used.size

    @Synchronized
    fun addAll(words: Collection<String>) {
        val fresh = words.filter { used.add(it) }
        if (fresh.isEmpty()) return
        try {
            file.appendText(fresh.joinToString("\n", postfix = "\n"))
        } catch (e: Exception) {
            FLog.e("Words", "saving used words failed", e)
        }
    }
}
