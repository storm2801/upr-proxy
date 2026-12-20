package com.upr.proxy

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.ChipGroup

class LogsActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var txtEmpty: TextView
    private val adapter = LogsAdapter()
    private var filterLevel: Char = 'A' // 'A' = All
    private val ui = Handler(Looper.getMainLooper())

    private val listener = LogBuffer.Listener { entry ->
        ui.post {
            if (filterLevel == 'A' || entry.level == filterLevel) {
                adapter.add(entry)
                recycler.scrollToPosition(adapter.itemCount - 1)
                updateEmpty()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // FLAG_SECURE eliminado: se permiten capturas de pantalla
        setContentView(R.layout.activity_logs)

        recycler = findViewById(R.id.recyclerLogs)
        txtEmpty = findViewById(R.id.txtEmpty)

        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        // Cargar logs ya existentes
        val existing = LogBuffer.snapshot()
        adapter.setAll(existing)
        updateEmpty()
        if (existing.isNotEmpty()) recycler.scrollToPosition(existing.size - 1)

        LogBuffer.register(listener)

        findViewById<View>(R.id.btnBackLogs).setOnClickListener { finish() }
        findViewById<View>(R.id.btnCopy).setOnClickListener { copiarTodo() }
        findViewById<View>(R.id.btnClear).setOnClickListener {
            LogBuffer.clear()
            adapter.setAll(emptyList())
            updateEmpty()
            L.i("LogsActivity", "Logs borrados por el usuario")
        }

        findViewById<ChipGroup>(R.id.chipGroup).setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            filterLevel = when (checkedIds[0]) {
                R.id.chipInfo -> 'I'
                R.id.chipWarn -> 'W'
                R.id.chipError -> 'E'
                else -> 'A'
            }
            aplicarFiltro()
        }
    }

    private fun aplicarFiltro() {
        val all = LogBuffer.snapshot()
        val shown = if (filterLevel == 'A') all else all.filter { it.level == filterLevel }
        adapter.setAll(shown)
        updateEmpty()
    }

    private fun updateEmpty() {
        val vacio = adapter.itemCount == 0
        txtEmpty.visibility = if (vacio) View.VISIBLE else View.GONE
        recycler.visibility = if (vacio) View.GONE else View.VISIBLE
    }

    private fun copiarTodo() {
        val texto = LogBuffer.fullText()
        if (texto.isEmpty()) {
            Toast.makeText(this, "No hay logs para copiar", Toast.LENGTH_SHORT).show()
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("UPR Proxy logs", texto))
        Toast.makeText(
            this,
            "Logs copiados (${texto.length} caracteres).\nSe borrarán del portapapeles en 60 segundos.",
            Toast.LENGTH_LONG,
        ).show()

        // Limpiar automáticamente en 60 s para que otras apps no puedan leerlos
        ui.postDelayed({
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    cm.clearPrimaryClip()
                } else {
                    cm.setPrimaryClip(ClipData.newPlainText("", ""))
                }
                L.i("LogsActivity", "Portapapeles limpiado automáticamente")
            }.onFailure { e -> L.w("LogsActivity", "No se pudo limpiar el portapapeles: ${e.message}") }
        }, 60000)
    }

    override fun onDestroy() {
        LogBuffer.unregister(listener)
        super.onDestroy()
    }

    private class LogsAdapter : RecyclerView.Adapter<LogsAdapter.VH>() {
        private val items = mutableListOf<LogBuffer.Entry>()

        fun add(e: LogBuffer.Entry) {
            items += e
            notifyItemInserted(items.size - 1)
        }

        fun setAll(list: List<LogBuffer.Entry>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_log, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(h: VH, position: Int) {
            val e = items[position]
            h.txt.text = LogBuffer.formatEntry(e)
            val ctx = h.txt.context
            h.txt.setTextColor(
                when (e.level) {
                    'E' -> ctx.getColor(R.color.log_error)
                    'W' -> ctx.getColor(R.color.log_warn)
                    'I' -> ctx.getColor(R.color.log_info)
                    else -> ctx.getColor(R.color.text_soft)
                }
            )
        }

        override fun getItemCount(): Int = items.size

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val txt: TextView = v.findViewById(R.id.txtLogLine)
        }
    }
}
