package com.upr.proxy

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

object ErrorDialog {

    @JvmStatic
    fun show(
        ctx: AppCompatActivity,
        title: String,
        message: String?,
        primaryText: String,
        onPrimary: Runnable?,
        secondaryText: String?,
        onSecondary: Runnable?,
    ) {
        val d = Dialog(ctx).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
        val v = LayoutInflater.from(ctx).inflate(R.layout.dialog_error, null)
        d.setContentView(v)

        d.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val lp = WindowManager.LayoutParams().apply {
                copyFrom(w.attributes)
                width = (ctx.resources.displayMetrics.widthPixels * 0.9).toInt()
            }
            w.attributes = lp
        }

        v.findViewById<TextView>(R.id.dialogTitle).text = title
        v.findViewById<TextView>(R.id.dialogMessage).text = message

        v.findViewById<MaterialButton>(R.id.dialogBtnPrimary).apply {
            text = primaryText
            setOnClickListener {
                d.dismiss()
                onPrimary?.run()
            }
        }

        v.findViewById<MaterialButton>(R.id.dialogBtnSecondary).apply {
            if (secondaryText != null) {
                visibility = View.VISIBLE
                text = secondaryText
                setOnClickListener {
                    d.dismiss()
                    onSecondary?.run()
                }
            }
        }

        d.setCancelable(true)
        d.show()
    }
}
