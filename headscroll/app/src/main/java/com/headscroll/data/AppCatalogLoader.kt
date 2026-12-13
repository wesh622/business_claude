package com.headscroll.data

import android.content.Context
import com.headscroll.core.AppCatalog
import com.headscroll.core.CompatibleApp
import org.json.JSONObject

/** Charge la liste des applications compatibles depuis assets/compatible_apps.json (§2). */
object AppCatalogLoader {
    private const val FILE = "compatible_apps.json"

    fun load(context: Context): AppCatalog {
        val json = JSONObject(context.assets.open(FILE).bufferedReader().use { it.readText() })
        val appsJson = json.getJSONArray("apps")
        val apps = (0 until appsJson.length()).map { i ->
            val o = appsJson.getJSONObject(i)
            CompatibleApp(packageName = o.getString("package"), label = o.getString("label"))
        }
        val transientJson = json.optJSONArray("transientPackages")
        val transient = buildSet {
            if (transientJson != null) for (i in 0 until transientJson.length()) add(transientJson.getString(i))
        }
        return AppCatalog(apps, transient)
    }
}
