package com.crowleysimon.browser.web

/**
 * Pure generator of the night-mode stylesheet and its injection snippet for
 * normal (non-reader) pages. Injecting an EMPTY css removes the style —
 * idempotent on re-apply.
 */
object PageCss {
    const val STYLE_ID = "night-css"
    const val NIGHT_BG = "#0e1114"
    const val NIGHT_FG = "#e6e4e1"

    fun nightOverrideCss(): String = buildString {
        append("html,body{background:").append(NIGHT_BG).append("!important;")
        append("color:").append(NIGHT_FG).append("!important;}")
        append("*{background-color:transparent!important;")
        append("border-color:#2a2f35!important;")
        append("color:inherit!important;}")
        append("img,video,svg,canvas{background-color:initial!important;}")
        append("a{color:#7fb4ff!important;}")
    }

    /**
     * JS that installs (or removes, when [css] is empty) the night style.
     * Idempotent: the style element is found by id and replaced.
     */
    fun injectJs(css: String): String {
        val escaped = css
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "\\n")
        return """
            (function () {
              var id = "$STYLE_ID";
              var existing = document.getElementById(id);
              if (${if (css.isEmpty()) "true" else "false"}) {
                if (existing) existing.remove();
                return;
              }
              var style = existing || document.createElement("style");
              style.id = id;
              style.textContent = "$escaped";
              if (!existing) (document.head || document.documentElement).appendChild(style);
            })();
        """.trimIndent()
    }
}
