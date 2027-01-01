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
    /** All buttons, where others change along with this one. */
    private var beforeAll: List<ContentValues>? = null

    /** The button's size when the change now going on began. */
    var startWidth = 0
        private set
    var startHeight = 0
        private set
    private var places: Map<Element, List<Int>> = emptyMap()

    private fun place(of: Element) =
        listOf(of.getElementCentralX(), of.getElementCentralY(), of.getElementWidth(), of.getElementHeight(), of.stickRadius)

    /** Part of a change that goes on until [rest]. */
    fun during(change: () -> Unit) {
        if (!going) {
            going = true
            if (element.followers().isEmpty()) before = editor.captureSnapshot(element) else beforeAll = editor.captureAll()
            startWidth = element.getElementWidth()
            startHeight = element.getElementHeight()
            places = (element.followers() + element).associateWith(::place)
            element.beginEdit()
        }
        change()
    }

    /** The change is complete: saved, and one step to undo. */
    fun rest() {
        if (!going) return
        going = false
        element.save()
        // Only those that were moved: the rest may be on a screen of another shape than their place is for
        for ((one, was) in places) if (place(one) != was) one.persistCrownLayoutExtras()
        places = emptyMap()
        val all = beforeAll
        if (all != null) editor.commitAll(element, all) else editor.commitElementChange(element, before)
        before = null
        beforeAll = null
    }

    /** A change made with one tap. */
    fun once(change: () -> Unit) {
        during(change)
        rest()
    }
}
