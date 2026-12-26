package cn.busradar.app.ui

import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import cn.busradar.app.R
import cn.busradar.app.data.Repo
import cn.busradar.app.databinding.ActivitySearchBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SearchActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySearchBinding
    private val adapter = ResultAdapter()
    private var job: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        binding.rvResults.layoutManager = LinearLayoutManager(this)
        binding.rvResults.adapter = adapter
        binding.tvEmpty.visibility = View.GONE

        binding.btnSearch.setOnClickListener { doSearch() }
        binding.btnClear.setOnClickListener {
            binding.etSearch.setText("")
            adapter.submit(emptyList())
        }
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val text = s?.toString()?.trim().orEmpty()
                binding.btnClear.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
                job?.cancel()
                if (text.length >= 1) {
                    job = lifecycleScope.launch {
                        delay(350)
                        search(text)
                    }
                }
            }
        })

        binding.etSearch.requestFocus()
        binding.etSearch.postDelayed({
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(binding.etSearch, InputMethodManager.SHOW_IMPLICIT)
        }, 200)
    }

    private fun doSearch() {
        val text = binding.etSearch.text.toString().trim()
        if (text.isEmpty()) return
        job?.cancel()
        job = lifecycleScope.launch { search(text) }
    }

    private suspend fun search(keyword: String) {
        try {
            val result = Repo.search(keyword)
            val items = ArrayList<Item>()
            result.lines.forEach { line ->
                items.add(
                    Item(
                        title = line.name.ifEmpty { "线路" },
                        sub = listOf(line.startSn, line.endSn).filter { it.isNotEmpty() }.joinToString(" → "),
                        tag = "线路",
                        isLine = true,
                    ) {
                        Nav.line(this@SearchActivity, line.lineId, line.name)
                    },
                )
            }
            result.stations.forEach { station ->
                items.add(
                    Item(
                        title = station.sn,
                        sub = station.address.ifEmpty { "公交站点" },
                        tag = "站点",
                        isLine = false,
                    ) {
                        Nav.stop(
                            this@SearchActivity,
                            station.physicalStId,
                            station.namesakeStId,
                            station.sId,
                            station.sn,
                        )
                    },
                )
            }
            adapter.submit(items)
            binding.tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            binding.tvHint.visibility = View.GONE
        } catch (e: Exception) {
            binding.tvEmpty.visibility = View.VISIBLE
            binding.tvEmpty.text = "搜索失败：${e.message}"
        }
    }

    private class Item(
        val title: String,
        val sub: String,
        val tag: String,
        val isLine: Boolean,
        val onClick: () -> Unit,
    )

    private inner class ResultAdapter : RecyclerView.Adapter<ResultVH>() {
        private val items = ArrayList<Item>()

        fun submit(list: List<Item>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ResultVH =
            ResultVH(LayoutInflater.from(parent.context).inflate(R.layout.item_search, parent, false))

        override fun onBindViewHolder(holder: ResultVH, position: Int) = holder.bind(items[position])
    }

    private inner class ResultVH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvTitle: TextView = view.findViewById(R.id.tvTitle)
        private val tvSub: TextView = view.findViewById(R.id.tvSub)
        private val tvTag: TextView = view.findViewById(R.id.tvTag)
        private val ivType: ImageView = view.findViewById(R.id.ivType)

        fun bind(item: Item) {
            tvTitle.text = item.title
            tvSub.text = item.sub
            tvTag.text = item.tag
            ivType.setImageResource(if (item.isLine) R.drawable.ic_bus else R.drawable.ic_place)
            ivType.imageTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(itemView.context, R.color.primary),
            )
            itemView.setOnClickListener { item.onClick() }
        }
    }
}
