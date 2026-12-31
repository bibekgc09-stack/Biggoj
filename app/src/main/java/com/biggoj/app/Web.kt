package com.biggoj.app

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/** बिना login वाली web search और page पढ़ना। cookies नहीं भेजी जातीं। */
object WebTools {
    private fun tool(name: String, about: String, field: String) = JSONObject().put("type", "function").put("function",
        JSONObject().put("name", name).put("description", about).put("parameters", JSONObject().put("type", "object")
            .put("properties", JSONObject().put(field, JSONObject().put("type", "string")))
            .put("required", JSONArray().put(field))))

    fun tools(): List<JSONObject> = listOf(
        tool("web_search", "Search the web for current information", "query"),
        tool("read_page", "Read the text of a public https web page", "url")
    )

    private fun isPublic(url: URL): Boolean = url.protocol == "https" && InetAddress.getAllByName(url.host).none {
        it.isLoopbackAddress || it.isSiteLocalAddress || it.isLinkLocalAddress || it.isAnyLocalAddress
    }

    private fun fetch(address: String): String {
        var url = URL(address)
        repeat(5) {
            if (!isPublic(url)) return "Only public https pages are allowed"
            val c = url.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) Mobile")
            if (c.responseCode in 300..399) {
                url = URL(url, c.getHeaderField("Location") ?: return "Bad redirect")
            } else {
                if (c.responseCode !in 200..299) return "HTTP ${c.responseCode}"
                return c.inputStream.bufferedReader().use { r ->
                    val buffer = CharArray(400000)
                    var size = 0
                    while (size < buffer.size) { val n = r.read(buffer, size, buffer.size - size); if (n < 0) break; size += n }
                    String(buffer, 0, size)
                }
            }
        }
        return "Too many redirects"
    }

    private fun plain(html: String): String = html
        .replace(Regex("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>"), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        .replace(Regex("\\s+"), " ").trim()

    fun search(query: String): String {
        val html = fetch("https://html.duckduckgo.com/html/?q=" + Uri.encode(query))
        val links = Regex("(?is)<a[^>]*class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>").findAll(html).take(6).map {
            val href = it.groupValues[1].replace("&amp;", "&")
            val target = Uri.parse(if (href.startsWith("//")) "https:$href" else href).getQueryParameter("uddg") ?: href
            plain(it.groupValues[2]) + "\n" + target
        }.toList()
        return if (links.isEmpty()) "No results (search may be blocked)" else links.joinToString("\n\n")
    }

    fun read(address: String): String = plain(fetch(address)).take(5000)
}
