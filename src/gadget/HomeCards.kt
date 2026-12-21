package ai.portal.heymuse

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.util.Base64
import com.portalmuse.core.CommandSet
import com.portalmuse.core.WebImages
import com.portalmuse.gadget.MuseHttp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import java.util.Locale
import java.time.ZonedDateTime

/** One persistent card per topic. Only the small description goes in preferences. */
class HomeCards(context: Context) : CommandSet {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("muse_display", Context.MODE_PRIVATE)
    private val directory = File(app.filesDir, "dashboard")

    fun current(): String = prefs.getString("cards", null)
        ?: prefs.getString("card", null)?.let { "[$it]" } ?: "[]"

    // Anchor old relative labels once, so "Sunday" cannot roll forward each time Home opens.
    init {
        synchronized(lock) {
            if (!prefs.getBoolean("relative_reminders", false)) {
                val now = ZonedDateTime.now()
                val all = try { JSONArray(current()) } catch (_: org.json.JSONException) { null }
                var changed = false
                if (all != null) for (i in 0 until all.length()) {
                    val card = all.optJSONObject(i) ?: continue
                    if (card.optString("type") != "reminders") continue
                    val items = card.optJSONArray("items") ?: continue
                    for (j in 0 until items.length()) {
                        val item = items.optJSONObject(j) ?: continue
                        val due = ReminderTime.resolve(item.optString("due"), now) ?: continue
                        item.put("due", due)
                        changed = true
                    }
                }
                val edit = prefs.edit().putBoolean("relative_reminders", true)
                if (changed) edit.putString("cards", all.toString()).remove("card")
                edit.apply()
            }
        }
    }

    // Keep the original preference keys for the first slot on upgrade.
    private fun key(slot: Int, name: String) = if (slot == 1) name else "${name}_$slot"
    private fun updated(slot: Int) = prefs.getLong(key(slot, "bubble_at"), 0)
    private fun live(slot: Int, now: Long): String? {
        if (now >= prefs.getLong(key(slot, "bubble_until"), 0)) return null
        return prefs.getString(key(slot, "bubble"), null)?.takeIf { it.isNotBlank() }
    }

    class Bubble(val text: String, val dismissible: Boolean)

    fun greetingAt(now: Long): String {
        val local = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
        return when (local.hour) {
            in 5..11 -> "Good Morning"
            in 12..17 -> "Good Afternoon"
            else -> "Good Evening"
        }
    }

    // New messages go first. Both built-ins always get a turn, even with all four slots full.
    fun bubbleAt(now: Long): Bubble = synchronized(lock) {
        val filled = slots.filter { live(it, now) != null }.sortedByDescending(::updated)
        val messages = filled.mapNotNull { live(it, now) }.distinct()
        val anchor = filled.firstOrNull()?.let(::updated) ?: 0L
        val age = (now - anchor).coerceAtLeast(0)
        val index = ((age / 8000) % (messages.size + 2)).toInt()
        when (index) {
            messages.size -> Bubble("Say 'Hey Muse' to get started", false)
            messages.size + 1 -> Bubble(greetingAt(now), false)
            else -> Bubble(messages[index], true)
        }
    }

    private fun slot(params: JSONObject): Int? {
        val n = (params.opt("slot") as? Number)?.toDouble() ?: return null
        return n.toInt().takeIf { it in slots && it.toDouble() == n }
    }

    /** A new message may have replaced the one under the user's finger. */
    fun dismissBubble(expected: String): Boolean = synchronized(lock) {
        val now = System.currentTimeMillis()
        val match = slots.filter { live(it, now) == expected }.maxByOrNull(::updated) ?: return false
        clearBubble(match)
    }

    fun clearBubble(slot: Int? = null): Boolean = synchronized(lock) {
        val edit = prefs.edit()
        for (i in slots) if (slot == null || slot == i) {
            edit.remove(key(i, "bubble")).remove(key(i, "bubble_until")).remove(key(i, "bubble_at"))
        }
        edit.commit()
    }

    private fun speak(params: JSONObject): JSONObject {
        val text = (params.opt("text") as? String)?.trim()?.replace(Regex("\\s+"), " ")
        if (text.isNullOrBlank() || text.length > 80) return error("Use a short message of 1–80 characters.")
        val duration = if (!params.has("seconds")) 60.0 else (params.opt("seconds") as? Number)?.toDouble()
        if (duration == null || duration !in 5.0..3600.0 || duration != duration.toInt().toDouble())
            return error("Choose a whole number of seconds from 5 to 3600.")
        return synchronized(lock) {
            val now = System.currentTimeMillis()
            val target = if (params.has("slot")) slot(params) ?: return error("Choose slot 1 to 4.")
                else slots.firstOrNull { live(it, now) == text }
                    ?: slots.firstOrNull { live(it, now) == null } ?: slots.minBy(::updated)
            val stamp = maxOf(now, (slots.maxOf(::updated) + 1).coerceAtMost(now + 1000))
            val saved = prefs.edit().putString(key(target, "bubble"), text)
                .putLong(key(target, "bubble_at"), stamp)
                .putLong(key(target, "bubble_until"), now + duration.toLong() * 1000).commit()
            result(saved).also { it.optJSONObject("payload")?.put("slot", target) }
        }
    }

    private fun topic(card: JSONObject): String =
        card.optString("topic").ifBlank { card.optString("title").ifBlank { "Muse" } }

    private fun key(card: JSONObject) = topic(card).trim().lowercase(Locale.ROOT)

    private fun rank(card: JSONObject, now: Long): Int {
        val field = if (card.optLong("priority_until") > now) "temporary_priority" else "priority"
        return priorities.indexOf(card.optString(field, "normal"))
    }

    // Keep the saved array in update order. Home polls frequently, so only sort on a
    // change, an expiry or a backwards adjustment to the device clock.
    private var source: String? = null
    private var ordered = "[]"
    private var sortedAt = 0L
    private var expiresAt = Long.MAX_VALUE

    @Synchronized fun orderedAt(now: Long): String {
        val raw = current()
        if (raw == source && now >= sortedAt && now < expiresAt) return ordered
        val items = try {
            val cards = JSONArray(raw)
            (0 until cards.length()).map { cards.getJSONObject(it) }
        } catch (_: org.json.JSONException) { return raw }
        // The sort is stable, so cards with the same priority stay newest first.
        ordered = JSONArray(items.sortedByDescending { rank(it, now) }).toString()
        expiresAt = items.map { it.optLong("priority_until") }.filter { it > now }.minOrNull() ?: Long.MAX_VALUE
        sortedAt = now
        source = raw
        return ordered
    }

    private fun applyPriority(card: JSONObject, params: JSONObject): JSONObject? {
        val level = (params.opt("priority") as? String)?.trim()?.lowercase(Locale.ROOT)
        if (level !in priorities) return error("Choose urgent, high, normal or low priority.")
        if (params.has("priority_seconds")) {
            val seconds = (params.opt("priority_seconds") as? Number)?.toDouble()
            if (seconds == null || seconds !in 1.0..604800.0 || seconds != seconds.toInt().toDouble())
                return error("Use a whole number from 1 to 604800 for priority_seconds.")
            card.put("temporary_priority", level)
                .put("priority_until", System.currentTimeMillis() + seconds.toLong() * 1000)
        } else {
            card.put("priority", level)
            card.remove("temporary_priority")
            card.remove("priority_until")
        }
        return null
    }

    private fun setPriority(params: JSONObject): JSONObject = synchronized(lock) {
        val name = (params.opt("topic") as? String)?.trim()?.lowercase(Locale.ROOT)
        if (name.isNullOrEmpty()) return error("Give the existing topic to reorder.")
        val cards = JSONArray(current())
        for (i in 0 until cards.length()) {
            val card = cards.getJSONObject(i)
            if (key(card) != name) continue
            applyPriority(card, params)?.let { return it }
            return result(save(cards))
        }
        error("That topic is no longer on Home.")
    }

    fun clear(): Boolean = synchronized(lock) {
        pending.clear()
        save(JSONArray())
    }

    fun dismiss(name: String): Boolean = synchronized(lock) {
        val target = name.trim().lowercase(Locale.ROOT)
        pending.remove(target)
        val cards = JSONArray(current())
        for (i in cards.length() - 1 downTo 0) if (key(cards.getJSONObject(i)) == target) cards.remove(i)
        save(cards)
    }

    private fun upsert(card: JSONObject): JSONObject {
        pending.remove(key(card))
        val cards = JSONArray(current())
        val next = JSONArray().put(card)
        for (i in 0 until cards.length()) {
            val old = cards.getJSONObject(i)
            if (key(old) == key(card)) {
                if (old.optString("type") == card.optString("type")) preserveChecks(old, card)
                // An ordinary refresh preserves the level and the original expiry.
                if (!card.has("priority")) {
                    card.putOpt("priority", old.opt("priority"))
                    if (!card.has("temporary_priority")) {
                        card.putOpt("temporary_priority", old.opt("temporary_priority"))
                        card.putOpt("priority_until", old.opt("priority_until"))
                    }
                }
            } else next.put(old)
        }
        if (next.length() > 12) {
            val now = System.currentTimeMillis()
            // Start at the oldest, so it loses a tie at the lowest level.
            val victim = (next.length() - 1 downTo 0).minBy { rank(next.getJSONObject(it), now) }
            if (victim == 0) return error("Home is full of higher-priority cards. Clear a topic first.")
            next.remove(victim)
        }
        return result(save(next))
    }

    private fun itemKey(item: JSONObject) = listOf(item.optString("text"), item.optString("due"))

    private fun preserveChecks(old: JSONObject, card: JSONObject) {
        val items = card.optJSONArray("items") ?: return
        val before = old.optJSONArray("items") ?: return
        val done = (0 until before.length()).map { before.getJSONObject(it) }
            .filter { it.optBoolean("done") }.map(::itemKey).toSet()
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            if (!item.has("done") && itemKey(item) in done) item.put("done", true)
        }
    }

    /** Check the displayed row still exists before accepting a tap during a remote refresh. */
    fun toggle(name: String, index: Int, expected: JSONObject): Boolean = synchronized(lock) {
        val cards = JSONArray(current())
        for (i in 0 until cards.length()) {
            val card = cards.getJSONObject(i)
            if (topic(card) != name) continue
            val item = card.optJSONArray("items")?.optJSONObject(index) ?: return false
            if (itemKey(item) != itemKey(expected)) return false
            item.put("done", !item.optBoolean("done"))
            return save(cards)
        }
        false
    }

    private fun structured(command: String, params: JSONObject, card: JSONObject): JSONObject {
        val type = command.removePrefix("display.show_")
        val fallback = when (type) {
            "calendar" -> "Calendar"
            "emails" -> "New emails"
            "weather" -> "Weather"
            "reminders" -> "Reminders"
            else -> "To-do"
        }
        if (!card.has("topic")) card.put("topic", fallback)
        card.put("type", type)
        fun copyText(source: JSONObject, target: JSONObject, key: String, limit: Int, required: Boolean = false) {
            if (!required && !source.has(key)) return
            val value = (source.opt(key) as? String)?.trim()
            require(!value.isNullOrEmpty() && value.length <= limit) { "Use 1–$limit characters for $key." }
            target.put(key, value)
        }
        try {
            if (type == "weather") {
                copyText(params, card, "temperature", 12, true)
                copyText(params, card, "condition", 60, true)
                val icon = params.optString("icon", "cloud")
                require(icon in listOf("sun","rain","cloud","moon","snow")) { "Use sun, cloud, rain, snow or moon." }
                card.put("graphic", icon)
            }
            val field = when (type) {
                "calendar" -> "events"
                "emails" -> "emails"
                "weather" -> "forecast"
                else -> "items"
            }
            val max = if (field == "forecast") 5 else 12
            if (field != "forecast" || params.has(field)) {
                val rows = params.optJSONArray(field)
                require(rows != null && rows.length() in 1..max) { "Give 1–$max entries in $field." }
                val clean = JSONArray()
                for (i in 0 until rows.length()) {
                    val row = rows.optJSONObject(i) ?: if (field == "items" && rows.opt(i) is String)
                        JSONObject().put("text", rows.getString(i)) else throw IllegalArgumentException("Each entry must be an object.")
                    val target = JSONObject()
                    when (field) {
                        "emails" -> {
                            copyText(row, target, "sender", 100, true)
                            copyText(row, target, "summary", 300, true)
                            copyText(row, target, "time", 28)
                        }
                        "events" -> {
                            copyText(row, target, "day", 40, true)
                            copyText(row, target, "time", 28, true)
                            copyText(row, target, "text", 150, true)
                            copyText(row, target, "location", 100)
                        }
                        "forecast" -> {
                            copyText(row, target, "day", 12, true)
                            copyText(row, target, "temperature", 12, true)
                        }
                        else -> {
                            copyText(row, target, "text", 160, true)
                            copyText(row, target, "due", 48)
                            if (type == "reminders" && target.has("due")) {
                                val due = ReminderTime.resolve(target.getString("due"), ZonedDateTime.now())
                                require(due != null) { "Use a date (YYYY-MM-DD) or an ISO timestamp for reminder due." }
                                target.put("due", due)
                            }
                            if (row.has("done")) {
                                require(row.opt("done") is Boolean) { "done must be boolean." }
                                target.put("done", row.getBoolean("done"))
                            }
                        }
                    }
                    clean.put(target)
                }
                card.put(field, clean)
            }
        } catch (invalid: IllegalArgumentException) {
            return error(invalid.message ?: "Invalid card.")
        }
        return synchronized(lock) { upsert(card) }
    }

    override fun specs(): Map<String, JSONObject> {
        fun signature(description: String, required: JSONObject = JSONObject(),
                      optional: JSONObject = JSONObject()) = JSONObject().put("description", description)
            .put("required", required).put("optional", optional)
        fun field(description: String, type: String = "string") =
            JSONObject().put("type", type).put("description", description)
        val priority = field("Choose urgent, high, normal or low. New cards default to normal. Omit on updates to keep the current priority.")
        val duration = field("With priority only. Override for 1–604800 seconds, then restore the previous level.", "integer")
        fun title() = JSONObject().put("topic", field("Stable topic, e.g. Weather, Calendar or Travel. Reuse it to update just that card. Defaults to title."))
            .put("title", field("Single visible heading, up to 80 characters. Give a specific name, such as the list or place. Defaults to the topic."))
            .put("priority", priority).put("priority_seconds", duration)
        fun caption() = title().put("body", field("Optional caption, up to 600 characters."))
        val graphic = field("sun, cloud, rain, progress, bars or line. Weather loops, charts animate in.")
        val values = field("For bars or line give 2–12 nonnegative numbers in order. For progress give one percentage, e.g. [68].", "array")
        val items = JSONObject().put("items", field("1–12 strings or objects {text, due?, done?}. Due is a short label. Omit done to preserve local checks.", "array"))
        return linkedMapOf(
            "display.show_bubble" to signature(
                "Speak visually above the Home avatar. This temporary message is separate from cards and makes no sound.",
                JSONObject().put("text",field("Plain text, 1–80 characters.")),
                JSONObject().put("seconds",field("5–3600 seconds, default 60.", "integer"))
                    .put("slot",field("1–4 to replace one message. Omit for a free slot or the oldest message.", "integer"))),
            "display.clear_bubble" to signature("Remove one message, or all if omitted. The greeting stays.",
                optional = JSONObject().put("slot",field("Message slot 1–4.", "integer"))),
            "display.show_emails" to signature(
                "Write an original, concise summary of each new email you can access. Include required actions or deadlines when present. Never copy previews. Send newest first. Replace this topic or use display.clear_card when empty.",
                JSONObject().put("emails",field("1–12 objects {sender,summary,time?}. Each summary is 1–2 sentences in your own words, up to 300 characters. Omit raw email text, quoted threads and tracking links.", "array")), caption()),
            "display.show_calendar" to signature(
                "Use the calendar name as the title when known. Send the whole agenda in date order, grouped by day.",
                JSONObject().put("events",field("1–12 objects {day,time,text,location?}, all strings. Use local day and time labels.", "array")), caption()),
            "display.show_reminders" to signature(
                "Short, verb-led reminders. Keep timing out of the text. The Portal shows relative time and does not set alarms.",
                JSONObject().put("items", field("1–12 strings or objects {text,due?,done?}. Use YYYY-MM-DD for a day or an ISO timestamp with UTC offset for a time. Omit due when unknown.", "array")), caption()),
            "display.show_todos" to signature(
                "Display a task or shopping checklist with progress. Checks are local to the Portal.", items, caption()),
            "display.show_weather" to signature(
                "Current conditions and optional forecast. Supply actual weather and units.",
                JSONObject().put("temperature",field("Temperature with units, e.g. 14°C")).put("condition",field("Short description")),
                caption().put("icon",field("sun, cloud, rain, snow or moon")).put("forecast",field("1–5 objects {day,temperature} with short string labels.", "array"))),

            "display.show_card" to signature(
                "Show a message with an optional graphic on Portal Home. Keeps other topics.",
                JSONObject().put("body", field("Message text, 1 to 600 characters.")),
                title().put("graphic", graphic).put("values", values)),
            "display.show_graphic" to signature(
                "Draw animated weather, a progress ring or a chart on Portal Home. Keeps other topics.",
                JSONObject().put("graphic", graphic), caption().put("values", values)),
            "display.show_image" to signature(
                "Display an image or looping animation on Portal Home. Give either url or data. PNG, JPEG, WebP and GIF. Keeps other topics.",
                optional = caption().put("url", field("Direct public HTTPS image URL, up to 4 MiB."))
                    .put("data", field("Raw base64 image, up to 1 MiB decoded. Use instead of url.")))
                .put("timeout_ms", 45000),
            "display.set_priority" to signature("Promote or demote an existing topic without changing its contents or update time.",
                JSONObject().put("topic", field("Existing card topic.")).put("priority", priority),
                JSONObject().put("priority_seconds", duration)),
            "display.clear_card" to signature("Remove one topic, or the newest card if omitted.",
                optional = JSONObject().put("topic", field("Topic to remove."))),
        )
    }

    override fun run(command: String, params: JSONObject): JSONObject? {
        if (command == "display.set_priority") return setPriority(params)
        if (command == "display.show_bubble") return speak(params)
        if (command == "display.clear_bubble") {
            if (!params.has("slot")) return result(clearBubble())
            return result(clearBubble(slot(params) ?: return error("Choose slot 1 to 4.")))
        }
        if (command == "display.clear_card") return synchronized(lock) {
            val name = if (params.has("topic")) params.opt("topic") as? String
                else JSONArray(current()).optJSONObject(0)?.let(::topic) ?: return result(true)
            if (name.isNullOrBlank()) return error("Give a topic to remove.")
            result(dismiss(name))
        }
        val structured = command in setOf("display.show_emails","display.show_weather","display.show_calendar","display.show_reminders","display.show_todos")
        if (!structured && command !in setOf("display.show_card", "display.show_graphic", "display.show_image")) return null
        val title = (params.opt("title") as? String)?.trim()
        val body = (params.opt("body") as? String)?.trim()
        if ((params.has("title") && (title == null || title.length > 80)) ||
            (params.has("body") && (body == null || body.length > 600)) ||
            (command == "display.show_card" && body.isNullOrEmpty())) {
            return error("Use a heading of up to 80 characters and message of up to 600. A text card needs a message.")
        }
        val card = JSONObject().put("title", title.orEmpty()).put("body", body.orEmpty())
        if (params.has("priority") || params.has("priority_seconds")) {
            applyPriority(card, params)?.let { return it }
        }
        if (params.has("topic")) {
            val name = (params.opt("topic") as? String)?.trim()
            if (name.isNullOrBlank() || name.length > 80) return error("Give a topic of 1–80 characters.")
            card.put("topic", name)
        }
        if (structured) return structured(command, params, card)
        if (command == "display.show_image") return image(params, card)
        if (command == "display.show_graphic" || params.has("graphic") || params.has("values")) {
            val kind = params.opt("graphic") as? String
            val count = when (kind) {
                "sun", "cloud", "rain" -> 0..0
                "progress" -> 1..1
                "bars", "line" -> 2..12
                else -> return error("Use sun, cloud, rain, progress, bars or line.")
            }
            val values = if (params.has("values")) params.optJSONArray("values") else JSONArray()
            if (values == null || values.length() !in count) return error("Check the number of values for this graphic.")
            val clean = JSONArray()
            for (i in 0 until values.length()) {
                val n = (values.opt(i) as? Number)?.toDouble() ?: return error("Values must be numbers.")
                if (!n.isFinite() || n < 0 || n > 1e9 || (kind == "progress" && n > 100))
                    return error("Use nonnegative values up to one billion, or 0–100 for progress.")
                clean.put(n)
            }
            card.put("graphic", kind).put("values", clean)
        }
        return synchronized(lock) { upsert(card) }
    }

    private fun image(params: JSONObject, card: JSONObject): JSONObject {
        if (params.has("url") == params.has("data")) return error("Provide exactly one image url or data.")
        val ticket = Any()
        synchronized(lock) { pending[key(card)] = ticket }
        try {
            val bytes = if (params.has("url")) {
                val url = params.opt("url") as? String ?: return error("Expected an HTTPS image URL.")
                if (url.length > 4096) return error("Image URL is too long.")
                WebImages(MuseHttp.client, MuseHttp.userAgent(app), MAX_FILE.toLong()).fetch(url)
                    ?: return error("Could not fetch a public HTTPS image up to 4 MiB.")
            } else {
                val data = params.opt("data") as? String ?: return error("Expected base64 image data.")
                if (data.length > 1_398_104) return error("Inline image exceeds 1 MiB.")
                Base64.decode(data, Base64.DEFAULT).also { require(it.size <= 1024 * 1024) }
            }
            decode(bytes) // Reject invalid images before replacing the user's current card.
            val id = UUID.randomUUID().toString()
            val file = File(directory, id)
            return synchronized(lock) {
                if (ticket !== pending[key(card)]) return error("A newer update replaced this request.")
                directory.mkdirs()
                file.writeBytes(bytes)
                upsert(card.put("image", id)).also { if (!it.optBoolean("ok")) file.delete() }
            }
        } catch (_: IOException) {
            return error("Could not read or save this image.")
        } catch (_: IllegalArgumentException) {
            return error("Use a valid PNG, JPEG, GIF or WebP within the size limits.")
        } finally {
            synchronized(lock) { pending.remove(key(card), ticket) }
        }
    }

    /** Called on a worker. The ID is generated locally, never supplied by the sender. */
    fun loadImage(id: String): Drawable? {
        if (!Regex("[a-f0-9-]{36}").matches(id)) return null
        return try {
            val file = File(directory, id)
            if (file.length() in 1..MAX_FILE.toLong()) decode(file.readBytes()) else null
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    }

    private fun decode(bytes: ByteArray): Drawable =
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            require(info.mimeType in setOf("image/png", "image/jpeg", "image/webp", "image/gif"))
            require(w in 1..8192 && h in 1..8192 && w.toLong() * h <= if (info.isAnimated) 2_000_000L else 16_000_000L)
            val ratio = maxOf(w, h) / 1024.0
            if (ratio > 1) decoder.setTargetSize(maxOf(1, (w / ratio).toInt()), maxOf(1, (h / ratio).toInt()))
        }.also { if (it is AnimatedImageDrawable) it.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE }

    private fun save(cards: JSONArray): Boolean {
        if (!prefs.edit().remove("card").putString("cards", cards.toString()).commit()) return false
        val keep = (0 until cards.length()).map { cards.getJSONObject(it).optString("image") }.toSet()
        directory.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
        return true
    }

    private fun error(message: String) = JSONObject().put("ok", false).put("error", message)
    private fun result(saved: Boolean) = if (saved) JSONObject().put("ok", true)
        .put("payload", JSONObject().put("surface", "Home tab")) else error("Could not save the display state.")

    private companion object {
        val priorities = listOf("low", "normal", "high", "urgent")
        val slots = 1..4
        const val MAX_FILE = 4 * 1024 * 1024
        val lock = Any()
        val pending = mutableMapOf<String, Any>()
    }
}
