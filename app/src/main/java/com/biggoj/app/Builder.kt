package com.biggoj.app

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** बोलकर app बनाना: private GitHub repo, web files, GitHub Actions पर build। */
object Builder {
    @Volatile var approved = false
    @Volatile var builds = 0
    private const val ROOT = "app/src/main/assets/"

    private val template = listOf(
        "settings.gradle.kts" to "pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }\ndependencyResolutionManagement { repositories { google(); mavenCentral() } }\nrootProject.name = \"made\"\ninclude(\":app\")\n",
        "build.gradle.kts" to "plugins { id(\"com.android.application\") version \"8.7.3\" apply false }\n",
        "app/build.gradle.kts" to "plugins { id(\"com.android.application\") }\nandroid {\n  namespace = \"app.biggoj.made\"\n  compileSdk = 35\n  defaultConfig { applicationId = \"app.biggoj.made\"; minSdk = 24; targetSdk = 35\n    versionCode = System.getenv(\"GITHUB_RUN_NUMBER\")?.toInt() ?: 1; versionName = \"1\" }\n}\n",
        "app/src/main/AndroidManifest.xml" to "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\"><application android:label=\"My App\" android:theme=\"@android:style/Theme.Material.Light.NoActionBar\"><activity android:name=\".MainActivity\" android:exported=\"true\"><intent-filter><action android:name=\"android.intent.action.MAIN\"/><category android:name=\"android.intent.category.LAUNCHER\"/></intent-filter></activity></application></manifest>\n",
        "app/src/main/java/app/biggoj/made/MainActivity.java" to "package app.biggoj.made;\nimport android.app.Activity;\nimport android.os.Bundle;\nimport android.webkit.WebView;\npublic class MainActivity extends Activity {\n  @Override protected void onCreate(Bundle b) {\n    super.onCreate(b);\n    WebView w = new WebView(this);\n    w.getSettings().setJavaScriptEnabled(true);\n    w.getSettings().setDomStorageEnabled(true);\n    setContentView(w);\n    w.loadUrl(\"file:///android_asset/index.html\");\n  }\n}\n",
        ".github/workflows/build.yml" to "name: Build\non: workflow_dispatch\npermissions:\n  contents: write\njobs:\n  apk:\n    runs-on: ubuntu-latest\n    timeout-minutes: 15\n    steps:\n      - uses: actions/checkout@v4\n      - uses: actions/setup-java@v4\n        with: { distribution: temurin, java-version: 17 }\n      - uses: gradle/actions/setup-gradle@v4\n        with: { gradle-version: 8.10.2 }\n      - uses: actions/cache@v4\n        with: { path: ~/.android/debug.keystore, key: debug-keystore-v1 }\n      - name: Check web files\n        run: |\n          test -f app/src/main/assets/index.html\n          find app/src/main/assets -name '*.js' -exec node --check {} \\;\n          node -e 'const h=require(\"fs\").readFileSync(\"app/src/main/assets/index.html\",\"utf8\");for(const m of h.matchAll(/<script(?![^>]*src)[^>]*>([\\s\\S]*?)<\\/script>/g))new Function(m[1])'\n      - name: Build APK\n        run: gradle --no-daemon :app:assembleDebug\n      - name: Release\n        env: { GH_TOKEN: \"\${{ github.token }}\" }\n        run: |\n          cp app/build/outputs/apk/debug/app-debug.apk app.apk\n          gh release create \"v\${{ github.run_number }}\" app.apk --title \"Build \${{ github.run_number }}\" --notes \"Test build\"\n"
    )

    private fun prefs(c: Context) = c.getSharedPreferences("biggoj", 0)
    fun token(c: Context) = prefs(c).getString("ghToken", "").orEmpty()
    fun project(c: Context) = prefs(c).getString("project", "").orEmpty()
    fun handles(name: String) = name in listOf("create_app", "write_file", "read_file", "build_app")

    private fun tool(name: String, about: String, vararg fields: String): JSONObject {
        val props = JSONObject()
        fields.forEach { props.put(it, JSONObject().put("type", "string")) }
        return JSONObject().put("type", "function").put("function", JSONObject().put("name", name).put("description", about)
            .put("parameters", JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(fields.toList()))))
    }

    fun tools(): List<JSONObject> = listOf(
        tool("create_app", "Create a new Android app project (private GitHub repo). name: short english slug", "name"),
        tool("write_file", "Write one whole web file of the current app. The UI is index.html (plus optional css/js files). Use inline or local files only", "path", "content"),
        tool("read_file", "Read a web file of the current app", "path"),
        tool("build_app", "Build the APK on GitHub. Returns the download link, or the error log to fix")
    )

    fun instructions(c: Context): String =
        "You can build Android apps with the tools create_app, write_file, read_file, build_app. The app is a WebView showing index.html. " +
        "For a new app call create_app once, then write_file, then build_app. If the build fails, read the log, fix and build again until it passes. " +
        "For changes to the existing app, read_file then write_file then build_app; do not create a new one. Finally give the download link. " +
        "Never claim success unless build_app returned BUILD_PASSED." +
        (project(c).let { if (it.isEmpty()) "" else " Current app repo: $it" })

    private fun call(c: Context, method: String, path: String, body: JSONObject? = null): Pair<Int, String> {
        val conn = URL("https://api.github.com$path").openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        conn.setRequestProperty("Authorization", "Bearer " + token(c))
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "Biggoj")
        if (body != null) { conn.doOutput = true; conn.outputStream.use { it.write(body.toString().toByteArray()) } }
        val code = conn.responseCode
        if (code in 300..399) {
            // log का link दूसरे host पर है; token वहाँ नहीं भेजते
            val next = URL(conn.getHeaderField("Location")).openConnection() as HttpURLConnection
            return next.responseCode to next.inputStream.bufferedReader().readText()
        }
        val stream = if (code < 400) conn.inputStream else conn.errorStream
        return code to (stream?.bufferedReader()?.readText() ?: "")
    }

    private fun save(c: Context, repo: String, path: String, content: String): String {
        val url = "/repos/$repo/contents/$path"
        val old = call(c, "GET", url)
        val body = JSONObject().put("message", "Update $path")
            .put("content", Base64.encodeToString(content.toByteArray(), Base64.NO_WRAP))
        if (old.first == 200) body.put("sha", JSONObject(old.second).getString("sha"))
        val result = call(c, "PUT", url, body)
        return if (result.first in 200..201) "OK" else "GitHub error ${result.first}: ${result.second.take(300)}"
    }

    private fun safe(path: String) = path.matches(Regex("[A-Za-z0-9_\\-./]{1,80}")) && !path.contains("..") && !path.startsWith("/")

    suspend fun run(c: Context, name: String, args: JSONObject, approve: suspend (String, String) -> Boolean): String {
        if (token(c).isEmpty()) return "GitHub token missing. Tell the user to add it from the top menu: GitHub token."
        if (!approved) {
            if (!approve("App builder", "AI को private GitHub repo में files लिखने और build चलाने दें?\n" +
                    (if (name == "create_app") args.optString("name") else project(c)))) return "User denied this action"
            approved = true
        }
        if (name == "create_app") {
            val slug = "biggoj-" + args.optString("name").lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(30)
            val made = call(c, "POST", "/user/repos", JSONObject().put("name", slug).put("private", true).put("auto_init", true))
            if (made.first != 201) return "GitHub error ${made.first}: ${made.second.take(300)}"
            val repo = JSONObject(made.second).getString("full_name")
            delay(2000)
            for ((path, text) in template) { val r = save(c, repo, path, text); if (r != "OK") return r }
            prefs(c).edit().putString("project", repo).apply()
            BrowserSession.steps.add("📦 App project बना: $repo")
            return "Created $repo. Now write index.html with write_file, then call build_app."
        }
        val repo = project(c)
        if (repo.isEmpty()) return "No app yet. Call create_app first."
        if (name == "build_app") return build(c, repo)
        val path = args.optString("path")
        if (!safe(path)) return "Bad file path"
        if (name == "read_file") {
            val r = call(c, "GET", "/repos/$repo/contents/$ROOT$path")
            if (r.first != 200) return "File not found"
            return String(Base64.decode(JSONObject(r.second).getString("content"), Base64.DEFAULT)).take(7500)
        }
        BrowserSession.steps.add("✍️ File लिखी: $path")
        return save(c, repo, ROOT + path, args.optString("content"))
    }

    private fun latestRun(c: Context, repo: String): JSONObject? =
        JSONObject(call(c, "GET", "/repos/$repo/actions/runs?per_page=1").second).optJSONArray("workflow_runs")?.optJSONObject(0)

    private suspend fun build(c: Context, repo: String): String {
        if (++builds > 6) return "Stop: 6 builds used. Explain the remaining error to the user."
        val before = latestRun(c, repo)?.optLong("id") ?: 0L
        val start = call(c, "POST", "/repos/$repo/actions/workflows/build.yml/dispatches", JSONObject().put("ref", "main"))
        if (start.first != 204) return "GitHub error ${start.first}: ${start.second.take(300)}"
        BrowserSession.steps.add("⚙️ Build $builds चल रहा है")
        repeat(60) {
            delay(10000)
            val run = latestRun(c, repo)
            if (run != null && run.optLong("id") != before && run.optString("status") == "completed") {
                if (run.optString("conclusion") == "success") {
                    BrowserSession.steps.add("✅ Build पास")
                    return "BUILD_PASSED. Download (GitHub login needed): https://github.com/$repo/releases/download/v${run.optInt("run_number")}/app.apk"
                }
                BrowserSession.steps.add("❌ Build fail, सुधार रहा है")
                val jobs = JSONObject(call(c, "GET", "/repos/$repo/actions/runs/${run.optLong("id")}/jobs").second).getJSONArray("jobs")
                val log = call(c, "GET", "/repos/$repo/actions/jobs/${jobs.getJSONObject(0).getLong("id")}/logs").second
                return "BUILD_FAILED. Log end:\n" + log.takeLast(3000)
            }
        }
        return "Build is still running after 10 minutes"
    }
}
