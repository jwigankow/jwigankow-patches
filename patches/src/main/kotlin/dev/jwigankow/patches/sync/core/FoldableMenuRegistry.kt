package dev.jwigankow.patches.sync.core

internal enum class FoldableSection(val title: String) {
    FEED_AND_CARDS("Feed & Cards"),
    DISPLAY_AND_TEXT("Display & Text"),
    TABLET_AND_DUAL_PANE("Tablet & Dual Pane"),
    BOTTOM_SHEETS("Bottom Sheets"),
    MEDIA("Media"),
}

internal data class FoldablePrefSpec(
    val section: FoldableSection,
    val tag: String,
    val attrs: Map<String, String>,
)

internal object FoldableMenuRegistry {
    private val entries = linkedMapOf<FoldableSection, MutableList<FoldablePrefSpec>>()

    fun reset() {
        entries.clear()
    }

    fun register(
        section: FoldableSection,
        tag: String,
        attrs: Map<String, String>,
    ) {
        val sectionList = entries.getOrPut(section) { mutableListOf() }
        val key = attrs["android:key"]
        if (key != null && sectionList.any { it.attrs["android:key"] == key }) {
            return
        }
        sectionList.add(FoldablePrefSpec(section, tag, attrs))
    }

    fun hasEntries(): Boolean = entries.values.any { it.isNotEmpty() }

    fun buildXml(): String = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        appendLine(
            """<PreferenceScreen xmlns:android="http://schemas.android.com/apk/res/android" xmlns:app="http://schemas.android.com/apk/res-auto">""",
        )
        appendLine("""    <com.laurencedawson.reddit_sync.ui.preferences.HeaderPreference/>""")
        appendLine("""    <PreferenceCategory>""")
        appendLine(
            """        <com.laurencedawson.reddit_sync.ui.preferences.CategoryInfoHeaderPreference app:categoryInfoTitle="Customize how Sync adapts when your foldable device is folded, unfolded, or half-folded (tabletop mode). These settings are only shown on foldable devices."/>""",
        )
        appendLine("""    </PreferenceCategory>""")

        for (section in FoldableSection.entries) {
            val prefs = entries[section].orEmpty()
            if (prefs.isEmpty()) continue
            appendLine("""    <PreferenceCategory>""")
            appendLine(
                """        <com.laurencedawson.reddit_sync.ui.preferences.defaults.CategoryHeaderPreference app:categoryTitle="${escapeXml(section.title)}"/>""",
            )
            for (pref in prefs) {
                appendLine("""        <${pref.tag}""")
                val entriesList = pref.attrs.entries.toList()
                entriesList.forEachIndexed { index, (name, value) ->
                    val suffix = if (index == entriesList.lastIndex) "/>" else ""
                    appendLine("""            $name="${escapeXml(value)}"$suffix""")
                }
            }
            appendLine("""    </PreferenceCategory>""")
        }

        appendLine("""</PreferenceScreen>""")
    }

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
