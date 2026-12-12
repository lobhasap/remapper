package dev.lobha.remapper

/**
 * The one in-memory [KeyValueStore] fake shared by the Config, guardian and
 * UI-state suites (each previously carried its own copy). Counts batch
 * writes so atomic-save behaviour stays assertable.
 */
internal class FakeKeyValueStore : KeyValueStore {

    val values = mutableMapOf<String, Any>()

    override fun getBoolean(key: String, def: Boolean) = values[key] as? Boolean ?: def
    override fun getInt(key: String, def: Int) = values[key] as? Int ?: def
    override fun getLong(key: String, def: Long) = values[key] as? Long ?: def
    override fun getFloat(key: String, def: Float) = values[key] as? Float ?: def
    override fun getString(key: String, def: String?) = values[key] as? String ?: def

    override fun put(key: String, value: Boolean) {
        values[key] = value
    }

    override fun put(key: String, value: Int) {
        values[key] = value
    }

    override fun put(key: String, value: Long) {
        values[key] = value
    }

    override fun put(key: String, value: Float) {
        values[key] = value
    }

    override fun put(key: String, value: String) {
        values[key] = value
    }

    var putAllCalls = 0

    override fun putAll(entries: Map<String, Any>) {
        putAllCalls++
        values.putAll(entries)
    }

    override fun remove(key: String) {
        values.remove(key)
    }
}
