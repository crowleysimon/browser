package com.crowleysimon.browser.web

import org.json.JSONArray
import org.json.JSONTokener

/**
 * The page's link mode: a JS overlay numbers the visible HTTPS links 1-9 and
 * reports their hrefs so a keypad digit can open one. The overlay is DOM plus
 * outline attributes, so it disappears with the document and can be removed
 * explicitly when the mode closes.
 */
object LinkMode {
    const val MAX_LINKS = 9
    private const val OVERLAY_ID = "keypad-link-overlay"

    /**
     * Clears any previous overlay, then numbers the first [MAX_LINKS] visible
     * HTTPS links and returns their hrefs as a JSON array string.
     */
    fun collectJs(): String = """
        (function () {
          var old = document.getElementById('$OVERLAY_ID');
          if (old && old.parentNode) old.parentNode.removeChild(old);
          var oldStyle = document.getElementById('keypad-link-style');
          if (oldStyle && oldStyle.parentNode) oldStyle.parentNode.removeChild(oldStyle);
          var marked = document.querySelectorAll('[data-keypad-link]');
          for (var i = 0; i < marked.length; i++) {
            marked[i].removeAttribute('data-keypad-link');
            marked[i].removeAttribute('data-keypad-selected');
          }
          var style = document.createElement('style');
          style.id = 'keypad-link-style';
          style.textContent =
            'a[data-keypad-link]{outline:3px solid #ffb300 !important;outline-offset:2px !important;}' +
            'a[data-keypad-selected]{outline-color:#ff3d00 !important;background:rgba(255,179,0,.18) !important;}';
          document.documentElement.appendChild(style);
          var overlay = document.createElement('div');
          overlay.id = '$OVERLAY_ID';
          overlay.style.cssText = 'position:fixed;left:0;top:0;right:0;bottom:0;pointer-events:none;z-index:2147483647;';
          (document.body || document.documentElement).appendChild(overlay);
          var viewportHeight = window.innerHeight || document.documentElement.clientHeight;
          var viewportWidth = window.innerWidth || document.documentElement.clientWidth;
          var links = [];
          var seen = {};
          var nodes = document.querySelectorAll('a[href]');
          for (var i = 0; i < nodes.length && links.length < $MAX_LINKS; i++) {
            var a = nodes[i];
            var href = a.href || '';
            if (!/^https:/i.test(href) || seen[href]) continue;
            var rect = a.getBoundingClientRect();
            if (rect.width <= 0 || rect.height <= 0) continue;
            if (rect.bottom <= 0 || rect.top >= viewportHeight) continue;
            if (rect.right <= 0 || rect.left >= viewportWidth) continue;
            seen[href] = true;
            links.push(href);
            a.setAttribute('data-keypad-link', String(links.length));
            var badge = document.createElement('div');
            badge.textContent = String(links.length);
            badge.style.cssText =
              'position:fixed;left:' + Math.max(0, rect.left + 2) + 'px;' +
              'top:' + Math.max(0, rect.top + 2) + 'px;' +
              'min-width:18px;height:18px;line-height:18px;text-align:center;' +
              'border-radius:9px;background:#ffb300;color:#111;' +
              'font:bold 12px sans-serif;padding:0 3px;box-shadow:0 1px 3px rgba(0,0,0,.5);';
            overlay.appendChild(badge);
          }
          return JSON.stringify(links);
        })();
    """.trimIndent()

    /** Marks the numbered link at [index] as the cursor's current selection. */
    fun selectJs(index: Int): String {
        val number = index + 1
        return """
            (function () {
              var marked = document.querySelectorAll('[data-keypad-link]');
              for (var i = 0; i < marked.length; i++) {
                marked[i].removeAttribute('data-keypad-selected');
              }
              var target = document.querySelector('[data-keypad-link="$number"]');
              if (target) target.setAttribute('data-keypad-selected', 'true');
            })();
        """.trimIndent()
    }

    /** Removes the overlay, its stylesheet and every link marker. */
    fun clearJs(): String = """
        (function () {
          var overlay = document.getElementById('$OVERLAY_ID');
          if (overlay && overlay.parentNode) overlay.parentNode.removeChild(overlay);
          var style = document.getElementById('keypad-link-style');
          if (style && style.parentNode) style.parentNode.removeChild(style);
          var marked = document.querySelectorAll('[data-keypad-link]');
          for (var i = 0; i < marked.length; i++) {
            marked[i].removeAttribute('data-keypad-link');
            marked[i].removeAttribute('data-keypad-selected');
          }
        })();
    """.trimIndent()

    /**
     * Parses the JSON array returned by [collectJs]. `evaluateJavascript`
     * quotes string results, so a bare array is accepted too.
     */
    fun parseLinks(raw: String?): List<String> {
        if (raw.isNullOrBlank() || raw.trim() == "null") return emptyList()
        var value: Any? = try {
            JSONTokener(raw.trim()).nextValue()
        } catch (_: Exception) {
            return emptyList()
        }
        if (value is String) {
            value = try {
                JSONTokener(value).nextValue()
            } catch (_: Exception) {
                return emptyList()
            }
        }
        if (value !is JSONArray) return emptyList()
        val links = ArrayList<String>(value.length())
        for (i in 0 until value.length()) {
            val url = value.optString(i, "")
            if (url.startsWith("https://", ignoreCase = true)) links.add(url)
            if (links.size == MAX_LINKS) break
        }
        return links
    }
}
