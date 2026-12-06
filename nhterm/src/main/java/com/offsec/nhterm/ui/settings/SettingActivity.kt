package com.offsec.nhterm.ui.settings

import android.os.Build
import android.os.Bundle
import android.view.MenuItem
import com.offsec.nhterm.R

/**
 * @author Lody
 */
class SettingActivity : BasePreferenceActivity() {
  @Deprecated("Deprecated in Java")
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    supportActionBar?.title = getString(R.string.settings)
    supportActionBar?.setDisplayHomeAsUpEnabled(true)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      addPreferencesFromResource(R.xml.settings_main)
      bindGlobalGlassSwitch()
    } else {
      addPreferencesFromResource(R.xml.older_settings_main)
    }
  }

  /** 全局液态玻璃开关喵：唯一的总开关，影响所有界面 */
  private fun bindGlobalGlassSwitch() {
    com.offsec.nhterm.tools.ThemeManager.init(this)
    @Suppress("DEPRECATION")
    val sw = findPreference("pref_global_glass") as? android.preference.SwitchPreference ?: return
    sw.isChecked = com.offsec.nhterm.tools.ThemeManager.isGlass()
    sw.setOnPreferenceChangeListener { _, v ->
      com.offsec.nhterm.tools.ThemeManager.set(
        if (v == true) com.offsec.nhterm.tools.ThemeManager.GLASS
        else com.offsec.nhterm.tools.ThemeManager.CLASSIC
      )
      android.widget.Toast.makeText(
        this, getString(R.string.restart_to_apply), android.widget.Toast.LENGTH_SHORT
      ).show()
      true
    }
  }

  @Deprecated("Deprecated in Java")
  override fun onBuildHeaders(target: MutableList<Header>?) {
  }

  @Deprecated("Deprecated in Java")
  override fun onOptionsItemSelected(item: MenuItem): Boolean {
    when (item.itemId) {
      android.R.id.home ->
        finish()
    }
    return item.let { super.onOptionsItemSelected(it) }
  }
}
