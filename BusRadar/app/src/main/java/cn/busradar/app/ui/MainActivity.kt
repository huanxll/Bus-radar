package cn.busradar.app.ui

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import cn.busradar.app.R
import cn.busradar.app.data.Repo
import com.google.android.material.bottomnavigation.BottomNavigationView

interface Refreshable {
    fun refreshNow()
}

class MainActivity : AppCompatActivity() {

    private lateinit var tvCity: TextView
    private var currentTag = "nearby"

    private val cityLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == RESULT_OK) {
                tvCity.text = Repo.cityName
                (supportFragmentManager.findFragmentByTag("nearby") as? Refreshable)?.refreshNow()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.init(this)
        setContentView(R.layout.activity_main)

        tvCity = findViewById(R.id.tvCity)
        tvCity.text = Repo.cityName

        tvCity.setOnClickListener { openCityPicker() }
        findViewById<android.view.View>(R.id.searchBar).setOnClickListener {
            startActivity(Intent(this, SearchActivity::class.java))
        }
        findViewById<android.view.View>(R.id.btnRefresh).setOnClickListener { refreshCurrent() }

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNav)
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_nearby -> switchTo("nearby")
                R.id.nav_fav -> switchTo("fav")
                R.id.nav_me -> switchTo("me")
            }
            true
        }
        if (savedInstanceState == null) {
            switchTo("nearby")
        } else {
            currentTag = savedInstanceState.getString("tab") ?: "nearby"
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("tab", currentTag)
    }

    override fun onResume() {
        super.onResume()
        tvCity.text = Repo.cityName
    }

    fun updateCityLabel() {
        tvCity.text = Repo.cityName
    }

    private fun openCityPicker() {
        cityLauncher.launch(Intent(this, CityPickerActivity::class.java))
    }

    private fun switchTo(tag: String) {
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        fm.fragments.forEach { tx.hide(it) }
        var target = fm.findFragmentByTag(tag)
        if (target == null) {
            target = when (tag) {
                "nearby" -> NearbyFragment()
                "fav" -> FavoritesFragment()
                else -> SettingsFragment()
            }
            tx.add(R.id.container, target, tag)
        } else {
            tx.show(target)
        }
        tx.commit()
        currentTag = tag
    }

    private fun refreshCurrent() {
        val f: Fragment? = supportFragmentManager.findFragmentByTag(currentTag)
        (f as? Refreshable)?.refreshNow()
    }
}
