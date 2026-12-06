package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.example.util.LedgerViewPrefs

/**
 * A [MutableState] whose value is saved to [LedgerViewPrefs] on every change and read back the
 * next time the screen opens (even after the app restarts). Used for filters, sort orders, date
 * presets and other view choices so they stay as the user left them until they change them.
 */
private class PersistedMutableState<T>(
    private val key: String,
    private val inner: MutableState<T>,
    private val encode: (T) -> String
) : MutableState<T> {
    override var value: T
        get() = inner.value
        set(v) {
            if (inner.value == v) return
            inner.value = v
            LedgerViewPrefs.writeString(key, runCatching { encode(v) }.getOrNull())
        }

    override fun component1(): T = value
    override fun component2(): (T) -> Unit = { value = it }
}

@Composable
fun <T> rememberPersistedState(
    key: String,
    default: T,
    encode: (T) -> String,
    decode: (String) -> T?
): MutableState<T> = remember(key) {
    val stored = LedgerViewPrefs.readString(key)?.let { raw -> runCatching { decode(raw) }.getOrNull() }
    PersistedMutableState(key, mutableStateOf(stored ?: default), encode)
}

@Composable
inline fun <reified E : Enum<E>> rememberPersistedEnum(key: String, default: E): MutableState<E> =
    rememberPersistedState(
        key = key,
        default = default,
        encode = { it.name },
        decode = { raw -> enumValues<E>().firstOrNull { it.name == raw } }
    )

@Composable
fun rememberPersistedBoolean(key: String, default: Boolean): MutableState<Boolean> =
    rememberPersistedState(key, default, { it.toString() }, { it.toBooleanStrictOrNull() })

@Composable
fun rememberPersistedLong(key: String, default: Long): MutableState<Long> =
    rememberPersistedState(key, default, { it.toString() }, { it.toLongOrNull() })

private const val SET_SEPARATOR = "\u001F"

fun encodeStringSet(set: Set<String>): String = set.joinToString(SET_SEPARATOR)
fun decodeStringSet(raw: String): Set<String> =
    if (raw.isEmpty()) emptySet() else raw.split(SET_SEPARATOR).filter { it.isNotEmpty() }.toSet()

@Composable
fun rememberPersistedStringSet(key: String, default: Set<String> = emptySet()): MutableState<Set<String>> =
    rememberPersistedState(key, default, ::encodeStringSet, ::decodeStringSet)

@Composable
inline fun <reified E : Enum<E>> rememberPersistedEnumSet(key: String, default: Set<E>): MutableState<Set<E>> =
    rememberPersistedState(
        key = key,
        default = default,
        encode = { set -> encodeStringSet(set.map { it.name }.toSet()) },
        decode = { raw ->
            decodeStringSet(raw).mapNotNull { n -> enumValues<E>().firstOrNull { it.name == n } }.toSet()
                .takeIf { it.isNotEmpty() }
        }
    )
