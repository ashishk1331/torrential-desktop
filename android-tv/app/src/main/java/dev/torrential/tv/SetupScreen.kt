package dev.torrential.tv

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import android.widget.Button
import android.widget.EditText
import android.widget.TextView

class FormColumn @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val tv = (context.getSystemService(Context.UI_MODE_SERVICE) as? android.app.UiModeManager)
            ?.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
        val limit = ((if (tv) 720f else 560f) * resources.displayMetrics.density).toInt()
        val available = MeasureSpec.getSize(widthMeasureSpec)
        val width = minOf(limit, available)
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec)
    }
}

class SetupScreen(
    private val root: View,
    private val onConnect: (EngineOrigin) -> Unit,
) {
    private val input: EditText = root.findViewById(R.id.address_input)
    private val preview: TextView = root.findViewById(R.id.address_preview)
    private val connectButton: Button = root.findViewById(R.id.connect_button)
    private val errorText: TextView = root.findViewById(R.id.setup_error)

    init {
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = updatePreview()
        })
        input.setOnEditorActionListener { _, _, _ ->
            submit()
            true
        }
        connectButton.setOnClickListener { submit() }
    }

    fun show(initialAddress: String?) {
        root.visibility = View.VISIBLE
        errorText.visibility = View.GONE
        if (!initialAddress.isNullOrBlank()) {
            input.setText(initialAddress)
            input.setSelection(input.text.length)
        }
        updatePreview()
        input.requestFocus()
    }

    fun hide() {
        root.visibility = View.GONE
    }

    private fun updatePreview() {
        val result = EngineOrigin.normalize(input.text.toString())
        if (result.isSuccess) {
            preview.text = root.context.getString(R.string.preview_address, result.getOrThrow().origin)
        } else {
            preview.text = ""
        }
    }

    private fun submit() {
        val result = EngineOrigin.normalize(input.text.toString())
        if (result.isFailure) {
            errorText.setText(R.string.error_invalid_address)
            errorText.visibility = View.VISIBLE
            input.requestFocus()
            return
        }
        errorText.visibility = View.GONE
        onConnect(result.getOrThrow())
    }
}
