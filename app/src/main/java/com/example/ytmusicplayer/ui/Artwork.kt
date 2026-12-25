package com.example.ytmusicplayer.ui

import android.graphics.*
import android.graphics.drawable.Drawable
import android.widget.ImageView
import com.bumptech.glide.Glide
import kotlin.math.abs

/** Local covers and Glide's existing cache only. Search can request its result thumbnails. */
fun ImageView.cover(model: Any?, key: String, category: Boolean = false, online: Boolean = false) {
    val remote = model.toString().startsWith("http", true)
    val fallback = RecordCover(key, category)
    clipToOutline = true
    background = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = resources.displayMetrics.density * 10
        setColor(Color.TRANSPARENT)
    }
    Glide.with(this).load(if (remote) model.toString() else model).onlyRetrieveFromCache(remote && !online)
        .centerCrop().placeholder(fallback).error(fallback).into(this)
}

private class RecordCover(key: String, private val category: Boolean) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hue = floatArrayOf(265f, 24f, 338f, 171f, 207f, 237f, 38f, 89f)[abs((key.toIntOrNull() ?: key.hashCode()) % 8)]
    private fun shade(value: Float) = Color.HSVToColor(floatArrayOf(hue, .48f, value))

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0 || h <= 0) return
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        paint.shader = LinearGradient(0f, 0f, w, h, shade(.55f), shade(.2f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        paint.color = 0x25ffffff
        for (i in 3..6) canvas.drawCircle(w * .12f, 0f, h * i / 5, paint)
        val x = w * (if (category) .76f else .64f)
        val y = h * (if (category) .74f else .5f)
        val radius = minOf(w, h) * (if (category) .73f else .46f)
        paint.color = if (category) 0x55000000 else 0xff0b151b.toInt()
        canvas.drawCircle(x, y, radius, paint)
        paint.color = 0x20ffffff
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = radius / 27
        for (i in 4..10) canvas.drawCircle(x, y, radius * i / 11, paint)
        paint.style = Paint.Style.FILL
        paint.color = if (category) shade(.85f) else 0xffdcc69a.toInt()
        canvas.drawCircle(x, y, radius * .28f, paint)
        paint.color = Color.BLACK
        canvas.drawCircle(x, y, radius * .04f, paint)
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Drawable") override fun getOpacity() = PixelFormat.OPAQUE
}
