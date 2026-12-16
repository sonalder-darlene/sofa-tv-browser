package app.sofabrowser

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsTest {

    @Test fun globalPrivacyControlIsOffByDefault() {
        val stored = MapPrefs()
        assertFalse(Prefs(stored).sendGpc)
        // Reading the default stores nothing.
        assertFalse(stored.contains("send_gpc"))
    }

    @Test fun globalPrivacyControlTurnedOnStaysOn() {
        assertTrue(Prefs(MapPrefs(mutableMapOf("send_gpc" to true))).sendGpc)

        val fresh = MapPrefs()
        Prefs(fresh).sendGpc = true
        assertEquals(true, fresh.all["send_gpc"])
        assertTrue(Prefs(fresh).sendGpc)
        Prefs(fresh).sendGpc = false
        assertFalse(Prefs(fresh).sendGpc)
    }

    @Test fun refusingCookieBannersIsOffByDefault() {
        val stored = MapPrefs()
        assertFalse(Prefs(stored).refuseCookieBanners)
        assertFalse(stored.contains("refuse_cookie_banners"))

        Prefs(stored).refuseCookieBanners = true
        assertEquals(true, stored.all["refuse_cookie_banners"])
        assertTrue(Prefs(stored).refuseCookieBanners)
    }

    /** SharedPreferences over a map, written at once. */
    private class MapPrefs(private val values: MutableMap<String, Any?> = mutableMapOf()) : SharedPreferences {
        override fun getAll(): Map<String, *> = HashMap(values)
        override fun getString(key: String, defValue: String?) = values[key] as String? ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: Set<String>?) = values[key] as Set<String>? ?: defValues
        override fun getInt(key: String, defValue: Int) = values[key] as Int? ?: defValue
        override fun getLong(key: String, defValue: Long) = values[key] as Long? ?: defValue
        override fun getFloat(key: String, defValue: Float) = values[key] as Float? ?: defValue
        override fun getBoolean(key: String, defValue: Boolean) = values[key] as Boolean? ?: defValue
        override fun contains(key: String) = key in values
        override fun edit(): SharedPreferences.Editor = Editor()
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

        private inner class Editor : SharedPreferences.Editor {
            private fun put(key: String, value: Any?): SharedPreferences.Editor {
                if (value == null) values.remove(key) else values[key] = value
                return this
            }
            override fun putString(key: String, value: String?) = put(key, value)
            override fun putStringSet(key: String, values: Set<String>?) = put(key, values?.toSet())
            override fun putInt(key: String, value: Int) = put(key, value)
            override fun putLong(key: String, value: Long) = put(key, value)
            override fun putFloat(key: String, value: Float) = put(key, value)
            override fun putBoolean(key: String, value: Boolean) = put(key, value)
            override fun remove(key: String) = put(key, null)
            override fun clear(): SharedPreferences.Editor { values.clear(); return this }
            override fun commit() = true
            override fun apply() = Unit
        }
    }
}
