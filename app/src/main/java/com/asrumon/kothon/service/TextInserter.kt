package com.asrumon.kothon.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class TextInserter(private val context: Context) {

    fun insertText(service: AccessibilityService?, textToInsert: String, directInsert: Boolean) {
        if (textToInsert.isBlank()) return

        val formattedText = textToInsert.trim()
        if (!directInsert) {
            copyToClipboard(formattedText)
            Toast.makeText(context, "Copied to clipboard!", Toast.LENGTH_SHORT).show()
            return
        }

        val focusedNode = service?.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focusedNode != null && isEditable(focusedNode)) {
            val currentText = getRealUserText(focusedNode)
            val selectionStart = focusedNode.textSelectionStart
            val selectionEnd = focusedNode.textSelectionEnd

            // Set the complete text and restore the caret, so normal direct typing does not
            // touch the clipboard at all.
            if (selectionStart >= 0 && selectionEnd >= 0 &&
                selectionStart <= currentText.length && selectionEnd <= currentText.length
            ) {
                val start = minOf(selectionStart, selectionEnd)
                val end = maxOf(selectionStart, selectionEnd)
                val beginsWithPunctuation = formattedText.firstOrNull()?.let {
                    it in ".,!?:;\u0964\u0965"
                } == true
                val separator = if (!beginsWithPunctuation && start > 0 && !currentText[start - 1].isWhitespace()) " " else ""
                val updatedText = currentText.substring(0, start) + separator + formattedText + currentText.substring(end)
                val setTextArguments = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updatedText)
                }
                if (focusedNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setTextArguments)) {
                    val cursor = start + separator.length + formattedText.length
                    focusedNode.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
                    })
                    return
                }
            }

            // A few editors expose paste but not usable selection metadata. Preserve the
            // user's previous clipboard contents around that fallback operation.
            if (pastePreservingClipboard(focusedNode, formattedText)) return
        }

        copyToClipboard(formattedText)
        Toast.makeText(context, "Text copied. Long press field to paste.", Toast.LENGTH_SHORT).show()
    }

    private fun pastePreservingClipboard(node: AccessibilityNodeInfo, text: String): Boolean {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val hadClip = clipboard.hasPrimaryClip()
        val previousClip = clipboard.primaryClip
        if (hadClip && previousClip == null) return false

        return try {
            clipboard.setPrimaryClip(ClipData.newPlainText("Kothon Voice Typing", text))
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        } finally {
            if (hadClip && previousClip != null) clipboard.setPrimaryClip(previousClip)
            else clipboard.clearPrimaryClip()
        }
    }

    private fun getRealUserText(node: AccessibilityNodeInfo): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && node.isShowingHintText) return ""

        val rawText = node.text?.toString() ?: return ""
        val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString() else null
        return if (hintText != null && rawText.equals(hintText, ignoreCase = true)) "" else rawText
    }

    private fun isEditable(node: AccessibilityNodeInfo): Boolean {
        return node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true
    }

    private fun copyToClipboard(text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Kothon Voice Typing", text))
    }
}
