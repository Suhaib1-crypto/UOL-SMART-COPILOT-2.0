package pk.uolcopilot

import android.content.Context

class Th(val id: String, val name: String, val dark: Boolean, val bg: String, val card: String,
         val text: String, val muted: String, val line: String, val a1: String, val a2: String)

object Themes {
    val all = listOf(
        Th("midnight", "Midnight", true, "#0E1424", "#161E33", "#EAF0FF", "#8EA0C4", "#243050", "#7C9CFF", "#B08CFF"),
        Th("aurora", "Aurora", true, "#070B16", "#0E1630", "#E8F3FF", "#7F95B8", "#1C2B4D", "#4FD1C5", "#8B7CFF"),
        Th("forest", "Forest", true, "#0F1A14", "#17271E", "#E6F2EA", "#93B09F", "#243A2E", "#5FBF8A", "#C6D86B"),
        Th("berry", "Berry", true, "#1C0F1A", "#2A1727", "#FBE9F3", "#C79BB5", "#43243D", "#F472B6", "#C084FC"),
        Th("sunset", "Sunset", true, "#1A1210", "#2A1C17", "#FFEFE6", "#C9A08C", "#433028", "#FB923C", "#F472B6"),
        Th("rose", "Rose", false, "#FFF1F5", "#FFFFFF", "#3A1426", "#9A6B7E", "#F5D3DE", "#E0457B", "#F59DB8"),
        Th("ocean", "Ocean", false, "#EEF6FB", "#FFFFFF", "#0B2239", "#5B7891", "#D3E4F0", "#0284C7", "#38BDF8"),
        Th("mint", "Mint", false, "#EFF9F4", "#FFFFFF", "#0F2A1E", "#5C8A73", "#D2EBDD", "#059669", "#84CC16")
    )
    val marks = mapOf("forest" to "🌳", "aurora" to "🛰️", "midnight" to "🌙", "berry" to "🦋", "sunset" to "🌅", "rose" to "🌸", "ocean" to "🐬", "mint" to "🍃")
    fun current(c: Context): Th = store(c).getString("theme", "aurora").let { id -> all.firstOrNull { it.id == id } ?: all[1] }
}
