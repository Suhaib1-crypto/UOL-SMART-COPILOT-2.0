package pk.uolcopilot

import android.content.Context

class Th(val id: String, val name: String, val dark: Boolean, val bg: String, val card: String, val text: String,
         val muted: String, val line: String, val a1: String, val a2: String, val scene: String = "")

object Themes {
    val simple = listOf(
        Th("black", "Black", true, "#000000", "#121212", "#F2F2F2", "#9A9A9A", "#262626", "#FFFFFF", "#BDBDBD"),
        Th("white", "White", false, "#FFFFFF", "#F4F5F7", "#111111", "#6B6B6B", "#E3E5E8", "#111111", "#555555"),
        Th("blue", "Blue", false, "#EAF2FF", "#FFFFFF", "#0B2447", "#5B7AA3", "#CFE0FA", "#1D6FEB", "#5AA2FF"),
        Th("pink", "Pink", false, "#FFF0F6", "#FFFFFF", "#40142B", "#9B6A82", "#F7D2E3", "#E0457B", "#FF8FB8")
    )
    val animated = listOf(
        Th("dawn", "Mountain Dawn", true, "#0F1B2D", "#17283F", "#EAF1FF", "#8DA4C6", "#27405F", "#F5A35C", "#7FB2FF", "dawn"),
        Th("city", "Night City", true, "#0A0E1A", "#131A2E", "#E8EEFF", "#8794B8", "#222C4A", "#4DD2FF", "#8C7BFF", "city"),
        Th("deep", "Deep Ocean", true, "#06202E", "#0C3045", "#E3F6FF", "#7FB3CC", "#154B66", "#2EC4D6", "#6EE7B7", "ocean"),
        Th("space", "Space", true, "#05040F", "#100E24", "#EEE9FF", "#9B94C4", "#241F45", "#A78BFA", "#38BDF8", "space"),
        Th("sakura", "Cherry Blossom", false, "#FFF1F5", "#FFFFFF", "#3A1426", "#A06A80", "#F6D2DE", "#E0457B", "#F59DB8", "sakura"),
        Th("garden", "Pastel Garden", false, "#F6F1FF", "#FFFFFF", "#2B1B4D", "#8470B3", "#E2D7F7", "#9B6BFF", "#FF8FC7", "garden"),
        Th("sky", "Rose Sky", false, "#FFF4EC", "#FFFFFF", "#40201A", "#A97B6B", "#F7DBCB", "#F2784B", "#FF9EB5", "sky"),
        Th("forest", "Forest Morning", true, "#0E1A14", "#16271F", "#E6F2EA", "#92B09F", "#244034", "#5FBF8A", "#E2D36B", "forest")
    )
    val all = simple + animated
    fun current(c: Context): Th {
        val id = store(c).getString("theme", "blue")
        return all.firstOrNull { it.id == id } ?: all[2]
    }
}
