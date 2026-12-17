package com.example.womensafetyapp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class EmergencyContact(
    val name: String,
    val phone: String
)

/**
 * Persists emergency contacts in SharedPreferences as a JSON array.
 */
object EmergencyContactsStore {
    private const val PREFS_NAME = "women_safety_prefs"
    private const val KEY_CONTACTS = "emergency_contacts"

    fun getContacts(context: Context): List<EmergencyContact> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CONTACTS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val phone = obj.optString("phone").trim()
                    if (phone.isNotEmpty()) {
                        val name = obj.optString("name").trim().ifEmpty { phone }
                        add(EmergencyContact(name = name, phone = phone))
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Adds a contact if [phone] is non-blank and not already saved.
     * Returns true if added, false if invalid or duplicate.
     */
    fun addContact(context: Context, name: String, phone: String): Boolean {
        val cleanPhone = phone.trim()
        if (cleanPhone.isEmpty()) return false

        val cleanName = name.trim().ifEmpty { cleanPhone }
        val existing = getContacts(context)
        if (existing.any { normalizePhone(it.phone) == normalizePhone(cleanPhone) }) {
            return false
        }

        val updated = existing + EmergencyContact(name = cleanName, phone = cleanPhone)
        saveContacts(context, updated)
        return true
    }

    fun removeContact(context: Context, phone: String) {
        val target = normalizePhone(phone)
        val updated = getContacts(context).filterNot { normalizePhone(it.phone) == target }
        saveContacts(context, updated)
    }

    private fun saveContacts(context: Context, contacts: List<EmergencyContact>) {
        val array = JSONArray()
        for (contact in contacts) {
            val obj = JSONObject().apply {
                put("name", contact.name)
                put("phone", contact.phone)
            }
            array.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONTACTS, array.toString())
            .apply()
    }

    private fun normalizePhone(phone: String): String {
        return phone.filter { it.isDigit() || it == '+' }
    }
}
