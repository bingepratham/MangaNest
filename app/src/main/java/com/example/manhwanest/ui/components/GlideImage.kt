package com.example.manhwanest.ui.components

import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions

/** Loads a network image with Glide (already used across the app) and cross-fades it in. */
@Composable
fun GlideImage(url: String?, modifier: Modifier = Modifier, placeholderColor: Int = 0xFF252525.toInt()) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(placeholderColor)
            }
        },
        update = { view ->
            if (url.isNullOrBlank()) {
                Glide.with(view).clear(view)
                view.setImageDrawable(null)
            } else {
                Glide.with(view).load(url).centerCrop()
                    .transition(DrawableTransitionOptions.withCrossFade(180))
                    .into(view)
            }
        }
    )
}
