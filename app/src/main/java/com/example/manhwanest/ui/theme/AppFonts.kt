package com.example.manhwanest.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.example.manhwanest.R

/** The app font for views built in code. System fonts until [init] has run. */
object AppFonts {
    @JvmField var regular: Typeface = Typeface.DEFAULT
    @JvmField var medium: Typeface = Typeface.DEFAULT
    @JvmField var bold: Typeface = Typeface.DEFAULT_BOLD

    fun init(context: Context) {
        val family = ResourcesCompat.getFont(context, R.font.body) ?: return
        regular = Typeface.create(family, Typeface.NORMAL)
        bold = Typeface.create(family, Typeface.BOLD)
        medium = ResourcesCompat.getFont(context, R.font.inter_medium) ?: regular
    }
}
