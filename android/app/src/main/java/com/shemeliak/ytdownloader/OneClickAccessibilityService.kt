package com.shemeliak.ytdownloader

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

/**
 * Accessibility helper for SaveNook's 1-Click Floating Download Button.
 * - In browsers (Chrome/Brave/Edge/Firefox/Samsung/Opera): reads the active URL bar instantly (<15ms).
 * - In YouTube / YT Music / TikTok / Instagram / SoundCloud / Spotify: clicks Share -> Copy Link automatically.
 * Never logs or transmits anything outside an explicit user tap on the floating SaveNook button.
 */
class OneClickAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    companion object {
        @Volatile
        var instance: OneClickAccessibilityService? = null
            private set

        @Volatile
        var lastActivePackage: String = ""
            private set

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, OneClickAccessibilityService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabled)
            while (splitter.hasNext()) {
                val comp = splitter.next()
                if (comp.equals(expected, ignoreCase = true) ||
                    comp.endsWith("/.${OneClickAccessibilityService::class.java.simpleName}", ignoreCase = true)
                ) {
                    return true
                }
            }
            return false
        }

        private val BROWSER_URL_IDS = listOf(
            "com.android.chrome:id/url_bar",
            "com.chrome.beta:id/url_bar",
            "com.chrome.dev:id/url_bar",
            "com.brave.browser:id/url_bar",
            "com.microsoft.emmx:id/url_bar",
            "com.vivaldi.browser:id/url_bar",
            "com.kiwibrowser.browser:id/url_bar",
            "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
            "org.mozilla.firefox_beta:id/mozac_browser_toolbar_url_view",
            "com.sec.android.app.sbrowser:id/location_bar_edit_text",
            "com.opera.browser:id/url_field",
            "com.opera.gx:id/url_field",
            "com.yandex.browser:id/bro_omnibar_address_title_text",
            "com.duckduckgo.mobile.android:id/omnibarTextInput",
        )

        private val SHARE_KEYWORDS = listOf(
            "share", "поділитися", "поделиться", "udostępnij", "teilen", "compartir", "partager",
            "надіслати", "отправить", "send",
        )

        private val COPY_LINK_KEYWORDS = listOf(
            "copy link", "copy url", "копіювати посилання", "скопіювати посилання",
            "копировать ссылку", "скопировать ссылку", "kopiuj link", "skopiuj link",
            "link kopieren", "url kopieren", "copiar enlace", "copiar vínculo",
            "copier le lien", "copy", "копіювати", "копировать",
        )

        private val MEDIA_HOST_HINT = Regex(
            "(?:youtube\\.com|youtu\\.be|music\\.youtube\\.com|tiktok\\.com|vm\\.tiktok\\.com|" +
                "instagram\\.com|soundcloud\\.com|spotify\\.com|deezer\\.com|twitch\\.tv|" +
                "vimeo\\.com|twitter\\.com|x\\.com|reddit\\.com|facebook\\.com|fb\\.watch|pinterest\\.)",
            RegexOption.IGNORE_CASE,
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank() && pkg != packageName) {
            lastActivePackage = pkg
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /**
     * Captures the active media URL in 1 click.
     * Calls [onResult] with (directUrl, triggeredCopyFlow).
     * If directUrl != null, caller launches QuickShare immediately with that URL.
     * If triggeredCopyFlow == true, caller opens QuickShare with EXTRA_READ_CLIPBOARD=true after copy completes.
     */
    fun triggerOneClickCapture(onResult: (directUrl: String?, copiedToClipboard: Boolean) -> Unit) {
        handler.post {
            // 1) Fast path: Browser address bar URL extraction (0 clicks!)
            val direct = extractBrowserUrl()
            if (direct != null) {
                onResult(direct, false)
                return@post
            }

            // 2) App path (YouTube / YT Music / TikTok / Instagram / SoundCloud / Spotify):
            //    Click Share -> wait for Share sheet -> click Copy link -> callback!
            val root = rootInActiveWindow
            if (root == null) {
                onResult(null, false)
                return@post
            }
            val clickedShare = findAndClickNode(root, SHARE_KEYWORDS, idHints = listOf("share", "send_button"))
            if (!clickedShare) {
                // Maybe the user ALREADY opened a share sheet? Try clicking Copy link directly!
                val clickedCopy = findAndClickNode(root, COPY_LINK_KEYWORDS, idHints = listOf("copy_link", "copy"))
                if (clickedCopy) {
                    handler.postDelayed({ onResult(null, true) }, 220L)
                } else {
                    onResult(null, false)
                }
                return@post
            }

            // Poll for the Share sheet's "Copy link" button up to ~1.2s (8 attempts x 150ms)
            pollForCopyLink(attempt = 0, onResult = onResult)
        }
    }

    private fun pollForCopyLink(attempt: Int, onResult: (String?, Boolean) -> Unit) {
        handler.postDelayed({
            val roots = buildList {
                rootInActiveWindow?.let { add(it) }
                runCatching {
                    windows?.forEach { w -> w.root?.let { add(it) } }
                }
            }
            for (r in roots) {
                if (findAndClickNode(r, COPY_LINK_KEYWORDS, idHints = listOf("copy_link", "copy_url", "copy"))) {
                    handler.postDelayed({ onResult(null, true) }, 240L)
                    return@postDelayed
                }
            }
            if (attempt < 8) {
                pollForCopyLink(attempt + 1, onResult)
            } else {
                onResult(null, false)
            }
        }, if (attempt == 0) 220L else 140L)
    }

    private fun extractBrowserUrl(): String? {
        val roots = buildList {
            rootInActiveWindow?.let { add(it) }
            runCatching {
                windows?.forEach { w -> w.root?.let { add(it) } }
            }
        }
        for (root in roots) {
            for (id in BROWSER_URL_IDS) {
                val found = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
                if (!found.isNullOrEmpty()) {
                    for (node in found) {
                        val txt = node.text?.toString()?.trim().orEmpty()
                        normalizeCapturedUrl(txt)?.let { return it }
                    }
                }
            }
            // Generic URL bar scan (EditText or TextView containing a known media domain or https://)
            findUrlInTree(root, depth = 0)?.let { return it }
        }
        return null
    }

    private fun normalizeCapturedUrl(raw: String): String? {
        val s = raw.trim()
        if (s.length < 6 || s.contains(' ')) return null
        if (s.startsWith("http://", ignoreCase = true) || s.startsWith("https://", ignoreCase = true)) {
            return s
        }
        if (MEDIA_HOST_HINT.containsMatchIn(s) && s.contains('/')) {
            return "https://$s"
        }
        return null
    }

    private fun findUrlInTree(node: AccessibilityNodeInfo?, depth: Int): String? {
        if (node == null || depth > 8) return null
        val cls = node.className?.toString().orEmpty()
        if (cls.contains("EditText") || cls.contains("TextView")) {
            val txt = node.text?.toString()?.trim().orEmpty()
            normalizeCapturedUrl(txt)?.let { return it }
        }
        for (i in 0 until node.childCount) {
            val ch = node.getChild(i) ?: continue
            findUrlInTree(ch, depth + 1)?.let { return it }
        }
        return null
    }

    private fun findAndClickNode(
        root: AccessibilityNodeInfo,
        keywords: List<String>,
        idHints: List<String>,
    ): Boolean {
        val candidates = mutableListOf<Pair<Int, AccessibilityNodeInfo>>()
        collectCandidates(root, keywords, idHints, 0, candidates)
        val best = candidates.minByOrNull { it.first }?.second ?: return false
        return clickSelfOrParent(best)
    }

    private fun collectCandidates(
        node: AccessibilityNodeInfo?,
        keywords: List<String>,
        idHints: List<String>,
        depth: Int,
        out: MutableList<Pair<Int, AccessibilityNodeInfo>>,
    ) {
        if (node == null || depth > 14) return
        if (!node.isVisibleToUser) return
        val txt = node.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val vid = node.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()

        var score = Int.MAX_VALUE
        for ((idx, kw) in keywords.withIndex()) {
            if (txt == kw || desc == kw) {
                score = minOf(score, idx)
            } else if ((txt.isNotBlank() && txt.length <= 36 && txt.contains(kw)) ||
                (desc.isNotBlank() && desc.length <= 42 && desc.contains(kw))
            ) {
                score = minOf(score, 100 + idx)
            }
        }
        if (score == Int.MAX_VALUE && vid.isNotBlank()) {
            val idTail = vid.substringAfterLast('/')
            if (idHints.any { h -> idTail == h || idTail.contains(h) } && !idTail.contains("container")) {
                score = 220
            }
        }
        if (score < Int.MAX_VALUE) {
            out.add(score to node)
        }
        for (i in 0 until node.childCount) {
            collectCandidates(node.getChild(i), keywords, idHints, depth + 1, out)
        }
    }

    private fun clickSelfOrParent(start: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = start
        var hops = 0
        while (cur != null && hops < 5) {
            if (cur.isClickable && cur.isEnabled) {
                if (cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
            cur = cur.parent
            hops++
        }
        return start.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
}
