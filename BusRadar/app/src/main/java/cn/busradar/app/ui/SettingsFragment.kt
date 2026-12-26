package cn.busradar.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import cn.busradar.app.R
import cn.busradar.app.data.Repo
import cn.busradar.app.databinding.FragmentSettingsBinding

class SettingsFragment : Fragment(R.layout.fragment_settings) {

    private var binding: FragmentSettingsBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentSettingsBinding.bind(view)
        binding = b

        b.tvVersion.text = "版本 ${versionName()}"

        b.rowCity.setOnClickListener {
            startActivity(Intent(requireContext(), CityPickerActivity::class.java))
        }
        b.rowInterval.setOnClickListener { chooseInterval() }
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val b = binding ?: return
        b.tvCityValue.text = Repo.cityName
        b.tvIntervalValue.text = "${Repo.refreshSeconds} 秒"
    }

    private fun chooseInterval() {
        val options = arrayOf("10 秒", "15 秒", "30 秒", "60 秒")
        val values = intArrayOf(10, 15, 30, 60)
        val checked = values.indexOf(Repo.refreshSeconds).coerceAtLeast(0)
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("自动刷新间隔")
            .setSingleChoiceItems(options, checked) { dialog, which ->
                Repo.refreshSeconds = values[which]
                render()
                dialog.dismiss()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun versionName(): String = runCatching {
        requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName
    }.getOrNull() ?: "1.0.0"
}
