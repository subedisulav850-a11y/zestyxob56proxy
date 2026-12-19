package com.zesty.capture.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.zesty.capture.R
import com.zesty.capture.databinding.ItemSessionBinding
import com.zesty.capture.model.HttpSession
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SessionAdapter(
    private val onClick: (HttpSession) -> Unit,
) : RecyclerView.Adapter<SessionAdapter.VH>() {

    private val items = mutableListOf<HttpSession>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun submit(list: List<HttpSession>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemSessionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])

    inner class VH(private val b: ItemSessionBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(s: HttpSession) {
            b.method.text = s.method
            b.method.setTextColor(
                ContextCompat.getColor(
                    b.root.context,
                    when (s.method.uppercase()) {
                        "GET" -> R.color.method_get
                        "POST" -> R.color.method_post
                        "PUT", "PATCH" -> R.color.method_put
                        "DELETE" -> R.color.method_delete
                        else -> R.color.muted
                    }
                )
            )
            b.status.text = if (s.statusCode > 0) s.statusCode.toString() else "—"
            b.status.setTextColor(
                ContextCompat.getColor(
                    b.root.context,
                    when {
                        s.statusCode in 200..299 -> R.color.ok
                        s.statusCode in 400..599 -> R.color.danger
                        s.error != null -> R.color.danger
                        else -> R.color.muted
                    }
                )
            )
            b.duration.text = if (s.durationMs > 0) "${s.durationMs}ms" else ""
            b.time.text = timeFmt.format(Date(s.timestampMs))
            b.host.text = s.host().ifEmpty { s.url }
            b.path.text = s.path()
            b.root.setOnClickListener { onClick(s) }
        }
    }
}
