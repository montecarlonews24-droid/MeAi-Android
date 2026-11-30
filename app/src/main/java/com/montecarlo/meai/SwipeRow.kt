package com.montecarlo.meai

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.min

/** صف بتزيحه عالشمال بإصبعك فبيروح عالسلة. الكبس العادي على اللي جواه بيضل شغّال */
class SwipeRow(ctx: Context, private val onSwiped: () -> Unit) : LinearLayout(ctx) {
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var x0 = 0f
    private var y0 = 0f
    private var dragging = false

    init { orientation = VERTICAL }

    private fun horizontal(e: MotionEvent): Boolean {
        val dx = e.rawX - x0
        return dx < -slop * 1.5f && abs(dx) > abs(e.rawY - y0) * 1.5f
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; dragging = false }
            MotionEvent.ACTION_MOVE -> if (horizontal(e)) {
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
        }
        return false
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && horizontal(e)) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    translationX = min(0f, e.rawX - x0)
                    alpha = 1f - min(0.8f, abs(translationX) / width.coerceAtLeast(1))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging && e.actionMasked == MotionEvent.ACTION_UP && translationX < -width * 0.3f) {
                    animate().translationX(-width.toFloat()).alpha(0f).setDuration(160)
                        .withEndAction { onSwiped() }.start()
                } else {
                    animate().translationX(0f).alpha(1f).setDuration(140).start()
                }
                dragging = false
            }
        }
        return true
    }
}
