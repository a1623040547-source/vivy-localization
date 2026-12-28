package app.vivy.android

import android.icu.text.PluralRules
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.runtime.Composable
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal class LocalizationModule : SkillModule, SkillPages {
    override val id = "localization"
    override val routes = setOf("start")
    override val actions = setOf("discover", "review", "profile", "measure", "lookup", "remember")
    @Composable override fun Page(host: Main, route: String, zh: Boolean, open: (String)->Unit) {
        LocalizationPage(host)
    }

    override fun execute(guide: SkillGuide, request: JSONObject) {
        if (!guide.current()) return
        val density = guide.host.resources.displayMetrics.density
        val op = request.optString("action")
        val snapshot = if (op == "discover") runCatching { guide.host.skills.workspace.pin() }
            .getOrNull() ?: return guide.fail("unavailable") else null
        val project = if(op=="lookup" || op=="remember")guide.workspacePath else null
        val xml = if (project!=null) runCatching {
            val source = guide.host.skills.workspace.workingSource()
            source.keys().asSequence().filter { it.endsWith(".xml") && "res/values" in it }
                .associateWith { source.getString(it).toByteArray() }
        }.getOrNull() ?: return guide.fail("unavailable") else null
        kotlin.concurrent.thread(name = "Localization") {
            val data = runCatching {
                when (op) {
                    "lookup", "remember" -> ResourceMemory(
                        java.io.File(guide.host.noBackupFilesDir, "localization"), requireNotNull(project), requireNotNull(xml)
                    ).applyRequest(request, op == "remember") { guide.current() && guide.workspacePath == project }
                    "discover" -> discover(requireNotNull(snapshot), request)
                    "review" -> review(request)
                    "profile" -> profile(locale(request))
                    "measure" -> measure(request, density)
                    else -> error("operation")
                }
            }.getOrNull()
            guide.host.runOnUiThread {
                if (guide.current()) {
                    if (snapshot?.current() == false || (xml != null && guide.workspacePath != project)) guide.fail("stale")
                    else if (data == null) guide.fail("invalid")
                    else if (data.optBoolean("stale")) guide.fail("stale")
                    else guide.finish(JSONObject().put("ok", true).put("data", data))
                }
            }
        }
    }

    private fun discover(snapshot: SkillSnapshot, q: JSONObject): JSONObject {
        val prefix = q.optString("prefix").trimEnd('/')
        require(prefix.length <= 250 && !prefix.startsWith("/") && ".." !in prefix)
        val offset = if (q.has("offset")) q.getInt("offset") else 0
        val rows = JSONArray()
        val ui = Regex("""(?:\b(?:Text|Button|SkillTitle|SkillNote|setText|t|tr|label)\s*\(\s*|(?:contentDescription|android:text)\s*=\s*)["']""")
        var count = 0
        for ((path, bytes) in snapshot.files().toSortedMap()) {
            if (prefix.isNotEmpty() && !path.startsWith(prefix + "/")) continue
            val name = path.substringAfterLast('/')
            val kind = when {
                name == "skill.json" -> "skill"
                path.matches(Regex("""(.*/)?res/values[^/]*/[^/]+\.xml""")) -> "android-values"
                path.endsWith(".json") && (name.contains("strings", true) ||
                    Regex("""(^|/)(i18n|locales?|l10n|translations?)/""").containsMatchIn(path)) -> "json"
                name.endsWith(".arb") || name.endsWith(".po") || name.endsWith(".strings") -> "catalog"
                name.substringAfterLast('.') in setOf("kt","java","tsx","jsx","xml","dart","swift") -> "inline"
                else -> continue
            }
            val hits = if (kind == "inline") ui.findAll(bytes.toString(Charsets.UTF_8)).count() else 0
            if (kind == "inline" && hits == 0) continue
            if (count++ < offset || rows.length() >= 24) continue
            rows.put(JSONObject().put("path", path.take(400)).put("kind", kind).put("inline", hits))
        }
        require(offset in 0..count)
        return JSONObject().put("revision",snapshot.revision).put("total",count).put("rows",rows)
            .apply { if (offset + rows.length() < count) put("next",offset + rows.length()) }
    }

    private fun locale(q: JSONObject): Locale {
        val tag = q.getString("locale")
        require(tag.length in 1..80)
        return Locale.Builder().setLanguageTag(tag).build().also { require(it.language.isNotEmpty()) }
    }

    private fun profile(locale: Locale): JSONObject {
        val date = DateFormat.getDateInstance(DateFormat.LONG, locale)
        date.timeZone = TimeZone.getTimeZone("UTC")
        return JSONObject().put("locale",locale.toLanguageTag())
            .put("rtl",TextUtils.getLayoutDirectionFromLocale(locale) == 1)
            .put("quantities",JSONArray(PluralRules.forLocale(locale).keywords.sorted()))
            .put("number",NumberFormat.getInstance(locale).format(12345.67))
            .put("dateUTC",date.format(Date(0L)))
    }

    private fun review(q: JSONObject): JSONObject {
        val source = q.getString("source")
        val candidate = q.getString("candidate")
        val term = q.optString("term")
        require(source.length in 1..4096 && candidate.length <= 4096 && term.length <= 256)
        val token = Regex("""%%|%n|%(?:([1-9][0-9]*)[$])?[-#+ 0,(<]*[0-9]*(?:\.[0-9]+)?([tT]?[a-zA-Z])|\{[a-zA-Z0-9_.-]+\}""")
        fun signature(value: String): List<String> {
            var index = 0
            return token.findAll(value).map {
                if (it.groupValues[2].isEmpty()) it.value
                else it.groupValues[1].ifEmpty { (++index).toString() } + ":" + it.groupValues[2]
            }.sorted().toList()
        }
        val issues = JSONArray()
        if (candidate.isBlank()) issues.put("empty")
        if (signature(source) != signature(candidate)) issues.put("placeholders")
        if (term.isNotEmpty() && term !in candidate) issues.put("term")
        if (Regex("""[\u202A-\u202E\u2066-\u2069]""").containsMatchIn(candidate)) issues.put("check_bidi")
        if (listOf(source,candidate).any { '{' in token.replace(it,"") || '}' in token.replace(it,"") ||
            '<' in it || "%<" in it }) issues.put("manual_format_review")
        return JSONObject().put("issues",issues)
    }

    private fun measure(q: JSONObject, density: Float): JSONObject {
        val loc = locale(q)
        val text = q.getString("text")
        val width = q.getDouble("width")
        val size = q.getDouble("size")
        val scale = q.getDouble("scale")
        val max = q.getInt("lines")
        require(text.length in 1..4096 && width in 16.0..2048.0 && size in 6.0..128.0 &&
            scale in 0.5..4.0 && max in 1..100)
        val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textLocale = loc
            textSize = (size * scale * density).toFloat()
        }
        val px = (width * density).toInt()
        val layout = StaticLayout.Builder.obtain(text,0,text.length,paint,px)
            .setTextDirection(if (TextUtils.getLayoutDirectionFromLocale(loc)==1)
                TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR).build()
        return JSONObject().put("lines",layout.lineCount).put("heightDp",layout.height / density)
            .put("overflow",layout.lineCount > max || (0 until layout.lineCount).any { layout.getLineWidth(it)>px })
    }
}
