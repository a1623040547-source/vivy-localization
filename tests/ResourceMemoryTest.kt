package app.vivy.android

import java.io.File
import org.json.JSONObject

fun main(args: Array<String>) {
    val root = File(args[0])
    val source = "android/app/res/values/core.xml"
    val overlay = "android/app/res/values-pt-rBR/local.xml"
    val files = mutableMapOf<String,ByteArray>()
    fun xml(title:String, item:String) = """<resources>
        <string name="title">$title</string>
        <string name="ignore" translatable="false">never-index</string>
        <string-array name="modes"><item>$item</item></string-array>
        <plurals name="days"><item quantity="other">%d days</item></plurals>
        </resources>""".toByteArray()
    files[source] = xml("Title","First")
    files["private/chat.json"] = "sensitive-canary".toByteArray()
    val keys = "string/title,string-array/modes/0,plurals/days/other"
    fun run(save:String="", id:String="project", tag:String="pt-BR", pinned:String?=null,
            edited:Boolean=false) = ResourceMemory(root,id,files).let { memory ->
        val query=JSONObject().put("module","android/app").put("locale",tag)
        val report=memory.applyRequest(query,false) { true }
        if(save.isEmpty()) report else memory.applyRequest(query.put("revision",pinned ?: report.getString("revision"))
            .put("keys",save).put("edited",edited),true) { true }
    }
    fun checkRows(expected:Int) = check(run().getInt("total")==expected)
    // UI templates never include runtime values. Recreate the owner on every call.
    fun template(source:String="Saved {count}", candidate:String?=null, edited:Boolean=false,
            locale:String="fr", project:String="project", key:String="header",
            pinned:String?=null, live:Boolean=true):JSONObject {
        val memory=ResourceMemory(root,project,emptyMap())
        val q=JSONObject().put("key",key).put("locale",locale).put("source",source)
        val previous=memory.template(q,false){true}
        if(candidate==null) return previous
        return memory.template(q.put("candidate",candidate).put("edited",edited)
            .put("revision",pinned?:previous.getString("revision")),true){live}
    }
    if(args[1]=="first") {
        check(template().getString("state")=="missing")
        check(template(candidate="Enregistrés {count}").getBoolean("saved"))
        check(template(key="second",candidate="Conservés {count}").getBoolean("saved"))
        checkRows(3)
        files[overlay]=xml("Título","Primeiro")
        check(run(keys).getInt("saved")==3)
        checkRows(0)
        return
    }
    files[overlay]=xml("Título","Primeiro")
    checkRows(0)
    files["src/Build.kt"]="new-build".toByteArray()
    val previous=template()
    check(previous.getString("state")=="reused" && previous.getString("candidate")=="Enregistrés {count}")
    check(template(locale="fr-CA").getString("state")=="missing")
    check(template(project="other").getString("state")=="missing")
    check(template(source="Kept {count}").getString("state")=="changed")
    check(!template(source="Kept {count}").has("candidate"))
    check(template(key="second").getString("state")=="reused")
    check(runCatching {template(candidate="Échec")}.isFailure)
    check(runCatching {template(candidate="Échec {count}",live=false)}.isFailure)
    check(template().getString("revision")==previous.getString("revision"))
    template(candidate="Sauvegardés {count}",edited=true)
    check(template(candidate="Ancien {count}",pinned=previous.getString("revision")).getBoolean("stale"))
    check(runCatching {template(candidate="Ancien {count}")}.isFailure)
    check(template(source="Kept {count}").getString("state")=="review")
    check(template().getString("candidate")=="Sauvegardés {count}")
    println("PASS templates: cold, second process hit, locale/project isolation, one delta, stale writer, edit protection")
    check(run().getInt("reused")==3)
    check(run(id="other").getInt("review")==3)
    check(run(tag="pt-PT").getInt("total")==3)
    files["android/app/res/values-b+pt+BR/messages.xml"]=files.remove(overlay)!!
    checkRows(0)
    files[overlay]=files.remove("android/app/res/values-b+pt+BR/messages.xml")!!
    check(run(keys,pinned="old").getBoolean("stale"))
    files[source]=xml("Heading","First")
    checkRows(1)
    check(run().getJSONArray("rows").getJSONObject(0).getString("key")=="string/title")
    check(run().getInt("changed")==1)
    files[overlay]=xml("Cabeçalho","Primeiro")
    run("string/title")
    checkRows(0)
    files[overlay]=xml("Minha revisão","Primeiro")
    check(run().getInt("review")==1)
    run("string/title",edited=true)
    checkRows(0)
    files[source]=xml("Title again","First")
    check(run().getInt("review")==1 && run().getInt("changed")==0)
    check(runCatching {run("string/title")}.isFailure)
    check(runCatching {run("string/title,unknown")}.isFailure)
    check(run().getInt("review")==1)
    // A mixed batch with one format error must not approve any key, even on manual review.
    val numbered = "%1\$d"
    files[source]=xml("<b>$numbered</b>", "Mode {name}")
    files[overlay]=xml("%1\$s", "Modo {name}")
    val batch="string-array/modes/0,string/title"
    check(runCatching {run(batch,edited=true)}.isFailure)
    check(run().getInt("review")==2)
    files[overlay]=xml(numbered,"Modo")
    check(runCatching {run(batch,edited=true)}.isFailure)
    files[overlay]=xml(numbered,"Modo {name}")
    check(run(batch,edited=true).getInt("saved")==2)
    checkRows(0)
    files[overlay]=files.getValue(overlay).decodeToString().replace("%d days","days").toByteArray()
    check(runCatching {run("plurals/days/other")}.isFailure)
    check(run().getInt("review")==1)
    // Reconstruct an old approval with matching XML hashes but incompatible arguments.
    val legacy=File(root,"legacy")
    fun legacyTitle(format:String,save:Boolean,original:String=numbered):JSONObject {
        val memory=ResourceMemory(legacy,"legacy",mapOf(
            source to xml(original,"Mode"),overlay to xml(format,"Modo")))
        val q=JSONObject().put("module","android/app").put("locale","pt-BR")
        val report=memory.applyRequest(q,false){true}
        if(!save)return report
        return memory.applyRequest(q.put("revision",report.getString("revision"))
            .put("keys","string/title"),true){true}
    }
    legacyTitle(numbered,true)
    val cache=legacy.listFiles()!!.single()
    val old=JSONObject(cache.readText())
    val entry=old.getJSONObject(old.keys().next())
    // Get the incompatible target hash from a separately valid string.
    val wrong="%1\$s"
    legacyTitle(wrong,true,wrong)
    entry.put("target",JSONObject(cache.readText()).getJSONObject(old.keys().next()).getString("target"))
    cache.writeText(old.toString())
    val report=legacyTitle(wrong,false)
    check(report.getInt("review")==3 && report.getInt("reused")==0)
    check(runCatching {legacyTitle(wrong,true)}.isFailure)
    files[source]="""<!DOCTYPE a><resources/>""".toByteArray()
    check(runCatching {run()}.isFailure)
    for (f in root.walk().filter { it.isFile }) {
        check(listOf("Minha revisão","Título","Primeiro","sensitive-canary","never-index","Title").none {it in f.readText()})
    }
    println("PASS resource memory: cold 3, warm 0, restart 0, host update 0, source delta 1, edits protected")
}
