package com.group33.medicationreminder.caregiver.photo

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/** Keeps photo taps on the image and only intercepts a horizontal drag. */
class MedicationPhotoPager @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val swipeDistance = 48 * resources.displayMetrics.density
    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    private var multiTouch = false

    internal var onSwipe: ((Int) -> Unit)? = null

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> begin(event)
            MotionEvent.ACTION_MOVE -> if (trackHorizontalDrag(event)) return true
            MotionEvent.ACTION_POINTER_DOWN -> multiTouch = true
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> begin(event)
            MotionEvent.ACTION_MOVE -> trackHorizontalDrag(event)
            MotionEvent.ACTION_POINTER_DOWN -> multiTouch = true
            MotionEvent.ACTION_UP -> {
                val distance = event.x - startX
                if (dragging && !multiTouch && abs(distance) >= swipeDistance) {
                    val next = (distance < 0) != (layoutDirection == LAYOUT_DIRECTION_RTL)
                    onSwipe?.invoke(if (next) 1 else -1)
                }
            }
        }
        return true
    }

    private fun begin(event: MotionEvent) {
        startX = event.x
        startY = event.y
        dragging = false
        multiTouch = false
    }

    private fun trackHorizontalDrag(event: MotionEvent): Boolean {
        if (multiTouch || onSwipe == null) return false
        val dx = abs(event.x - startX)
        if (!dragging && dx > slop && dx > abs(event.y - startY)) {
            dragging = true
            parent.requestDisallowInterceptTouchEvent(true)
        }
        return dragging
    }
}
