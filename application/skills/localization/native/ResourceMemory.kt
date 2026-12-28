package app.vivy.android

import java.io.File
import java.io.StringReader
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/** The Android overlay owns translations. This private index stores fingerprints only. */
internal class ResourceMemory(private val root: File, private val project: String,
    private val files: Map<String,ByteArray>) {
    companion object { private val lock = Any() }

    private fun digest(text:String):String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

    private fun children(node:Node) = (0 until node.childNodes.length).map { node.childNodes.item(it) }

    private fun signature(node:Node):String = when(node.nodeType) {
        Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> digest(node.nodeValue)
        Node.ELEMENT_NODE -> {
            val attrs=(0 until node.attributes.length).map { node.attributes.item(it) }
                .map { it.nodeName + "=" + digest(it.nodeValue) }.sorted()
            digest(node.nodeName + attrs + children(node).joinToString("") { signature(it) })
        }
        else -> ""
    }

    private fun inventory(folder:String):Map<String,String> {
        val entries=sortedMapOf<String,String>()
        val parser=DocumentBuilderFactory.newInstance().newDocumentBuilder()
        parser.setEntityResolver { _,_ -> error("External entity") }
        for((path,raw) in files) {
            if(path.substringBeforeLast('/')!=folder || !path.endsWith(".xml"))continue
            require(raw.size<=2*1024*1024)
            val text=raw.toString(Charsets.UTF_8).removePrefix("\uFEFF")
            require("<!DOCTYPE" !in text && "<!ENTITY" !in text)
            val resources=parser.parse(InputSource(StringReader(text))).documentElement
            require(resources.tagName=="resources")
            for(node in children(resources).filterIsInstance<Element>()) {
                if(node.tagName !in setOf("string","plurals","string-array") ||
                    node.getAttribute("translatable")=="false")continue
                val name=node.getAttribute("name")
                require(name.matches(Regex("[a-zA-Z_][a-zA-Z0-9_.]*")))
                val prefix=node.tagName+"/"+name
                fun add(key:String,item:Element) {
                    val value=digest(node.getAttribute("formatted")+"|"+signature(item))
                    require(entries.put(key,value)==null)
                }
                if(node.tagName=="string")add(prefix,node)
                else children(node).filterIsInstance<Element>().forEachIndexed { index,item ->
                    require(item.tagName=="item")
                    val part=if(node.tagName=="plurals")item.getAttribute("quantity") else index.toString()
                    require(part.isNotEmpty())
                    add("$prefix/$part",item)
                }
            }
        }
        return entries
    }

    fun applyRequest(q:JSONObject,save:Boolean,current:()->Boolean):JSONObject {
        val module=q.getString("module")
        require(project.isNotBlank() && module.length in 1..256 &&
            (module=="." || module.split('/').all { it.matches(Regex("[A-Za-z0-9_.-]+")) && it!="." && it!=".." }))
        val locale=Locale.Builder().setLanguageTag(q.getString("locale")).build()
        require(locale.language.isNotEmpty() && !locale.hasExtensions() && locale.variant.isEmpty())
        val tag=locale.toLanguageTag()
        val standard=if(locale.script.isNotEmpty() || locale.language.length!=2 || locale.country.length==3)
            "b+"+tag.replace('-','+') else locale.language+if(locale.country.isEmpty())"" else "-r"+locale.country
        val prefix=if(module==".")"res/" else "$module/res/"
        val source=inventory(prefix+"values")
        require(source.isNotEmpty())
        val bcp="b+"+tag.replace('-','+')
        val folders=files.keys.map { it.substringBeforeLast('/') }.toSet()
        val matches=listOf(standard,bcp).distinct().filter { prefix+"values-$it" in folders }
        require(matches.size<=1) // Never silently merge competing locale directories.
        val suffix=matches.firstOrNull() ?: standard
        val target=inventory(prefix+"values-$suffix")
        val revision=digest(listOf(project,module,tag,source,target).joinToString("\u0000"))
        val store=File(root,digest(project + "/" + (if(module==".")"" else "$module/") + tag)+".json")
        return synchronized(lock) {
            val index=if(store.exists())JSONObject(store.readText()) else JSONObject()
            val result=JSONObject().put("revision",revision).put("locale",tag).put("qualifier","values-$suffix")
            if(save) {
                if(q.getString("revision")!=revision)return@synchronized result.put("stale",true)
                val keys=q.getString("keys").split(',').map { it.trim() }.distinct()
                require(keys.size in 1..128)
                val edited=q.optBoolean("edited")
                for(key in keys) {
                    val src=source.getValue(key)
                    val dst=target.getValue(key)
                    val id=digest(key)
                    val old=index.optJSONObject(id)
                    require(edited || old?.optBoolean("edited")!=true)
                    index.put(id,JSONObject().put("source",src).put("target",dst).put("edited",edited))
                }
                check(root.mkdirs() || root.isDirectory)
                val tmp=File.createTempFile("localization-", ".tmp",root)
                try {
                    tmp.outputStream().use { it.write(index.toString().toByteArray()); it.fd.sync() }
                    check(current() && tmp.renameTo(store))
                } finally { tmp.delete() }
                result.put("saved",keys.size)
            } else {
                val rows=JSONArray()
                val offset=q.optInt("offset",0)
                val counts=mutableMapOf("missing" to 0,"changed" to 0,"review" to 0)
                var total=0
                for((key,src) in source) {
                    val prior=index.optJSONObject(digest(key))
                    val dst=target[key]
                    val state=when {
                        dst==null && prior?.optBoolean("edited")==true -> "review"
                        dst==null -> "missing"
                        prior==null || prior.getString("target")!=dst -> "review"
                        prior.getString("source")==src -> continue
                        prior.optBoolean("edited") -> "review"
                        else -> "changed"
                    }
                    counts[state]=counts.getValue(state)+1
                    if(total++>=offset && rows.length()<32)rows.put(JSONObject().put("key",key).put("state",state))
                }
                require(offset in 0..total)
                counts.forEach { (state,n) -> result.put(state,n) }
                if(offset+rows.length()<total)result.put("next",offset+rows.length())
                result.put("rows",rows).put("total",total).put("reused",source.size-total)
            }
        }
    }
}
