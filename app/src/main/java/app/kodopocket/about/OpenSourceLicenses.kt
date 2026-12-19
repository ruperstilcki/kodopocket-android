package app.kodopocket.about

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The app's libraries and their licenses (SPEC §16), from `assets/licenses.json`, which the
 * `generate<Variant>Licenses` task writes from the libraries actually in the build.
 */
class OpenSourceLicenses(val texts: List<String>, val groups: List<Group>, val notices: List<Notice>) {

    /** Libraries of one group under one license: its full text ([text], in [texts]) or Google's terms at [url]. */
    class Group(val group: String, val modules: List<String>, val license: String, val text: Int?, val url: String?)

    /** A library inside Google's ML Kit and Play services, with the text of its license. */
    class Notice(val name: String, val text: Int)

    /** Open source licenses first (with their text), then Google's terms; each with its groups. */
    val byLicense: List<Pair<String, List<Group>>>
        get() = groups.groupBy { it.license }.toList().sortedWith(compareBy({ it.second.first().text == null }, { it.first }))

    companion object {
        /**
         * [text] with the lines of each paragraph joined: license files break lines at 80 columns,
         * which a phone's narrower line breaks again into ragged halves. Paragraphs stay.
         */
        fun reflow(text: String): String = text.trim()
            .split(Regex("""\n\s*\n"""))
            .joinToString("\n\n") { paragraph -> paragraph.lines().map(String::trim).filter(String::isNotEmpty).joinToString(" ") }

        fun read(context: Context): OpenSourceLicenses =
            context.assets.open("licenses.json").use { parse(it.reader().readText()) }

        private fun parse(json: String): OpenSourceLicenses {
            val root = JSONObject(json)
            return OpenSourceLicenses(
                texts = root.getJSONArray("texts").strings(),
                groups = root.getJSONArray("groups").objects().map {
                    Group(
                        group = it.getString("group"),
                        modules = it.getJSONArray("modules").strings(),
                        license = it.getString("license"),
                        text = if (it.has("text")) it.getInt("text") else null,
                        url = it.optString("url").takeIf(String::isNotEmpty),
                    )
                },
                notices = root.getJSONArray("notices").objects().map { Notice(it.getString("name"), it.getInt("text")) },
            )
        }

        private fun JSONArray.strings() = List(length()) { getString(it) }
        private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
    }
}
