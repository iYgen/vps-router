package app.vpsrouter.client.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.security.MessageDigest

/** Resolves Russian UI source text to its localized Android string resource. */
fun localizedUiText(context: Context, source: String): String {
    val sha256 = MessageDigest.getInstance("SHA-256")
        .digest(source.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    val sha1 = MessageDigest.getInstance("SHA-1")
        .digest(source.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    val prefixes = listOf(
        "cat_settings_", "cat_routes_", "cat_server_detail_", "cat_panel_", "cat_add_server_",
        "cat_servers_", "cat_links_", "cat_onboarding_", "cat_common_", "cat_connections_",
        "cat_permissions_", "cat_rf_only_", "cat_root_", "cat_tunnel_detail_", "cat_boost_",
        "cat_panel_relay_", "cat_update_", "cat_creds_capture_", "cat_diagnostics_",
    )
    val candidates = buildList {
        add("cat_${sha1.take(12)}") // Home/import catalog predates the SHA-256 catalogs.
        prefixes.forEach {
            add(it + sha256.take(10))
            // Some early catalogs were generated with SHA-1; accept both stable forms.
            add(it + sha1.take(10))
        }
    }
    val id = candidates.firstNotNullOfOrNull { name ->
        context.resources.getIdentifier(name, "string", context.packageName).takeIf { it != 0 }
    } ?: return source
    return context.getString(id)
}

fun localizedUiTextFormat(context: Context, sourceTemplate: String, vararg args: Any): String {
    val sha256 = MessageDigest.getInstance("SHA-256")
        .digest(sourceTemplate.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    val sha1 = MessageDigest.getInstance("SHA-1")
        .digest(sourceTemplate.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    val prefixes = listOf("settings", "routes", "server_detail", "panel", "add_server", "servers", "links", "onboarding", "common", "connections", "permissions", "rf_only", "root", "tunnel_detail", "boost", "panel_relay", "update", "creds_capture", "diagnostics")
    val candidates = buildList {
        add("cat_${sha1.take(12)}")
        prefixes.forEach { add("cat_${it}_${sha256.take(10)}"); add("cat_${it}_${sha1.take(10)}") }
    }
    val id = candidates.firstNotNullOfOrNull { name -> context.resources.getIdentifier(name, "string", context.packageName).takeIf { it != 0 } }
        ?: return sourceTemplate.format(*args)
    return context.getString(id, *args)
}

@Composable
fun localizedUiTextFormat(sourceTemplate: String, vararg args: Any): String =
    localizedUiTextFormat(LocalContext.current, sourceTemplate, *args)

@Composable
fun localizedUiText(source: String): String = localizedUiText(LocalContext.current, source)
