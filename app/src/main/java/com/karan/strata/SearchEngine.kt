package com.karan.strata

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import kotlin.math.floor
import kotlin.math.pow

class ContactHit(val id: Long, val lookupKey: String, val name: String, val photo: String?, val number: String?)

object SearchEngine {

    /** 0 = no match. Higher is better. Handles prefixes, word starts, initials ("gm" → Google Maps) and fuzzy typing. */
    fun score(label: String, query: String): Int {
        val l = label.lowercase()
        val q = query.lowercase()
        if (q.isEmpty()) return 0
        if (l == q) return 100
        if (l.startsWith(q)) return 80
        val words = l.split(' ', '-', '_', '.', ':').filter { it.isNotEmpty() }
        if (words.any { it.startsWith(q) }) return 60
        val initials = words.map { it[0] }.joinToString("")
        if (q.length >= 2 && initials.startsWith(q)) return 55
        if (l.contains(q)) return 40
        if (q.length >= 3 && isSubsequence(q, l)) return 20
        return 0
    }

    private fun isSubsequence(q: String, s: String): Boolean {
        var i = 0
        for (c in s) {
            if (i < q.length && c == q[i]) i++
        }
        return i == q.length
    }

    fun queryContacts(context: Context, query: String, limit: Int = 5): List<ContactHit> {
        val result = mutableListOf<ContactHit>()
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(query))
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
            ContactsContract.Contacts.HAS_PHONE_NUMBER,
        )
        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                while (c.moveToNext() && result.size < limit) {
                    val id = c.getLong(0)
                    val hasPhone = c.getInt(4) > 0
                    result += ContactHit(
                        id = id,
                        lookupKey = c.getString(1) ?: "",
                        name = c.getString(2) ?: continue,
                        photo = c.getString(3),
                        number = if (hasPhone) firstNumber(context, id) else null,
                    )
                }
            }
        } catch (e: Exception) {
            // permission revoked or provider missing
        }
        return result
    }

    private fun firstNumber(context: Context, contactId: Long): String? = try {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            "${ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY} DESC",
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) {
        null
    }

    // ---------------------------------------------------------------- quick math

    /** Evaluates things like "12*4+3", "(5+5)/3", "2^10", "15%". Returns null if it isn't math. */
    fun evaluate(input: String): Double? {
        val s = input.replace(" ", "").replace('×', '*').replace('÷', '/').replace(',', '.')
        if (s.length < 2 || s.none { it.isDigit() }) return null
        if (s.none { it in "+-*/^%()" }) return null
        if (s.any { !(it.isDigit() || it in "+-*/^%().") }) return null
        return try {
            val p = Parser(s)
            val v = p.expr()
            if (p.pos != s.length || v.isNaN() || v.isInfinite()) null else v
        } catch (e: Exception) {
            null
        }
    }

    fun format(v: Double): String =
        if (v == floor(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString()
        else "%.6f".format(v).trimEnd('0').trimEnd('.')

    private class Parser(val s: String) {
        var pos = 0
        fun peek(): Char? = s.getOrNull(pos)

        fun expr(): Double {
            var v = term()
            while (true) {
                when (peek()) {
                    '+' -> { pos++; v += term() }
                    '-' -> { pos++; v -= term() }
                    else -> return v
                }
            }
        }

        fun term(): Double {
            var v = power()
            while (true) {
                when (peek()) {
                    '*' -> { pos++; v *= power() }
                    '/' -> { pos++; v /= power() }
                    else -> return v
                }
            }
        }

        fun power(): Double {
            val base = unary()
            if (peek() == '^') {
                pos++
                return base.pow(power())
            }
            return base
        }

        fun unary(): Double {
            if (peek() == '-') { pos++; return -unary() }
            if (peek() == '+') { pos++; return unary() }
            var v = atom()
            while (peek() == '%') { pos++; v /= 100.0 }
            return v
        }

        fun atom(): Double {
            if (peek() == '(') {
                pos++
                val v = expr()
                if (peek() != ')') throw IllegalStateException()
                pos++
                return v
            }
            val start = pos
            while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
            if (start == pos) throw IllegalStateException()
            return s.substring(start, pos).toDouble()
        }
    }
}
