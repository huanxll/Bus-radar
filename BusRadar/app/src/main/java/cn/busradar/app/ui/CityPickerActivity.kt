package cn.busradar.app.ui

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import cn.busradar.app.R
import cn.busradar.app.data.City
import cn.busradar.app.data.Repo
import cn.busradar.app.databinding.ActivityCityBinding
import kotlinx.coroutines.launch

class CityPickerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCityBinding
    private val adapter = CityAdapter()
    private var all: List<City> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCityBinding.inflate(layoutInflater)
        setContentView(binding.root)

        findViewById<TextView>(R.id.tvTitle).text = "选择城市"
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        binding.rvCity.layoutManager = LinearLayoutManager(this)
        binding.rvCity.adapter = adapter

        binding.etFilter.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                applyFilter(s?.toString().orEmpty())
            }
        })

        lifecycleScope.launch {
            val cities = runCatching { Repo.cities() }.getOrElse { emptyList() }
            all = cities
            applyFilter("")
        }
    }

    private fun applyFilter(keyword: String) {
        val q = keyword.trim().lowercase()
        val list = if (q.isEmpty()) {
            all.sortedByDescending { it.hot }
        } else {
            all.filter {
                it.name.contains(keyword.trim()) || it.pinyin.lowercase().contains(q)
            }
        }
        adapter.submit(list)
    }

    private inner class CityAdapter : RecyclerView.Adapter<CityVH>() {
        private val items = ArrayList<City>()

        fun submit(list: List<City>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CityVH =
            CityVH(LayoutInflater.from(parent.context).inflate(R.layout.item_city, parent, false))

        override fun onBindViewHolder(holder: CityVH, position: Int) = holder.bind(items[position])
    }

    private inner class CityVH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvName: TextView = view.findViewById(R.id.tvName)
        private val tvHot: TextView = view.findViewById(R.id.tvHot)

        fun bind(city: City) {
            tvName.text = city.name
            tvHot.text = if (city.hot) "热门" else ""
            if (city.id == Repo.cityId) {
                tvName.setTextColor(getColor(R.color.primary))
            } else {
                tvName.setTextColor(getColor(R.color.text_primary))
            }
            itemView.setOnClickListener {
                if (city.id != Repo.cityId) {
                    Repo.cityId = city.id
                    Repo.cityName = city.name
                    Repo.useCityCenter = true
                }
                Repo.cityManual = true
                setResult(Activity.RESULT_OK)
                finish()
            }
        }
    }
}
