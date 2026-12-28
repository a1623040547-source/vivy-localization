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
    files[source]="""<!DOCTYPE a><resources/>""".toByteArray()
    check(runCatching {run()}.isFailure)
    for (f in root.walk().filter { it.isFile }) {
        check(listOf("Minha revisão","Título","Primeiro","sensitive-canary","never-index","Title").none {it in f.readText()})
    }
    println("PASS resource memory: cold 3, warm 0, restart 0, host update 0, source delta 1, edits protected")
}
