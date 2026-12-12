package com.blinkswipe.app.accessibility

import android.view.accessibility.AccessibilityNodeInfo

object ShortsDetector {

    const val PKG_YOUTUBE = "com.google.android.youtube"
    const val PKG_INSTAGRAM = "com.instagram.android"

    private val YOUTUBE_SHORTS_IDS = arrayOf(
        "com.google.android.youtube:id/reel_recycler",
        "com.google.android.youtube:id/reel_player_page_container",
        "com.google.android.youtube:id/shorts_player_view",
        "com.google.android.youtube:id/reel_watch_fragment_root"
    )

    private val YOUTUBE_EXCLUDE_IDS = arrayOf(
        "com.google.android.youtube:id/engagement_panel_content",
        "com.google.android.youtube:id/search_edit_text"
    )

    private val INSTAGRAM_REELS_IDS = arrayOf(
        "com.instagram.android:id/clips_viewer_view_pager",
        "com.instagram.android:id/clips_video_container",
        "com.instagram.android:id/reel_viewer_root",
        "com.instagram.android:id/clips_media_component"
    )

    private val INSTAGRAM_EXCLUDE_IDS = arrayOf(
        "com.instagram.android:id/layout_comment_thread_edittext",
        "com.instagram.android:id/action_bar_search_edit_text"
    )

    fun isInShortVideoFeed(
        root: AccessibilityNodeInfo?,
        packageName: String?,
        allowYouTube: Boolean,
        allowInstagram: Boolean
    ): Boolean {
        if (root == null || packageName == null) return false

        return when (packageName) {
            PKG_YOUTUBE -> allowYouTube && isYouTubeShorts(root)
            PKG_INSTAGRAM -> allowInstagram && isInstagramReels(root)
            else -> false
        }
    }

    private fun isYouTubeShorts(root: AccessibilityNodeInfo): Boolean {
        if (hasAnyViewId(root, YOUTUBE_EXCLUDE_IDS)) return false
        if (hasAnyViewId(root, YOUTUBE_SHORTS_IDS)) return true

        // Lightweight fallback heuristic: Shorts always have a Remix/Shorts-specific button or ViewPager
        return hasBoundedTextOrDesc(
            root = root,
            keywords = arrayOf("Remix", "Shorts"),
            maxNodes = 45
        )
    }

    private fun isInstagramReels(root: AccessibilityNodeInfo): Boolean {
        if (hasAnyViewId(root, INSTAGRAM_EXCLUDE_IDS)) return false
        if (hasAnyViewId(root, INSTAGRAM_REELS_IDS)) return true

        // Lightweight fallback heuristic
        return hasBoundedTextOrDesc(
            root = root,
            keywords = arrayOf("Reels", "Original audio"),
            maxNodes = 45
        )
    }

    private fun hasAnyViewId(root: AccessibilityNodeInfo, ids: Array<String>): Boolean {
        for (id in ids) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            if (!nodes.isNullOrEmpty()) {
                for (n in nodes) {
                    if (n.isVisibleToUser) return true
                }
            }
        }
        return false
    }

    private fun hasBoundedTextOrDesc(
        root: AccessibilityNodeInfo,
        keywords: Array<String>,
        maxNodes: Int
    ): Boolean {
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var visited = 0

        while (stack.isNotEmpty() && visited < maxNodes) {
            val node = stack.removeLast()
            visited++

            val className = node.className?.toString()
            if (className == "android.widget.EditText" && node.isFocused) {
                return false
            }

            val desc = node.contentDescription?.toString()
            val text = node.text?.toString()
            for (kw in keywords) {
                if ((desc != null && desc.contains(kw, ignoreCase = true)) ||
                    (text != null && text.contains(kw, ignoreCase = true))
                ) {
                    return true
                }
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                stack.addLast(child)
            }
        }
        return false
    }
}
