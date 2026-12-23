/*
 * The before-and-after bookkeeping of Moonlight V+'s editor popovers (https://github.com/qiin2333/moonlight-vplus,
 * GPL-3.0), shared by everything that changes a button's settings.
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues

/** Changes to [element] that can be undone. What a slider does from press to release counts as one change. */
class ElementEdits(private val editor: ElementController, val element: Element) {
    private var going = false
    private var before: ContentValues? = null

    /** The button's size when the change now going on began. */
    var startWidth = 0
        private set
    var startHeight = 0
        private set
    private var startX = 0
    private var startY = 0

    /** Part of a change that goes on until [rest]. */
    fun during(change: () -> Unit) {
        if (!going) {
            going = true
            before = editor.captureSnapshot(element)
            startWidth = element.getElementWidth()
            startHeight = element.getElementHeight()
            startX = element.getElementCentralX()
            startY = element.getElementCentralY()
        }
        change()
    }

    /** The change is complete: saved, and one step to undo. */
    fun rest() {
        if (!going) return
        going = false
        element.save()
        if (element.getElementWidth() != startWidth || element.getElementHeight() != startHeight ||
            element.getElementCentralX() != startX || element.getElementCentralY() != startY) element.persistCrownLayoutExtras()
        editor.commitElementChange(element, before)
        before = null
    }

    /** A change made with one tap. */
    fun once(change: () -> Unit) {
        during(change)
        rest()
    }
}
