package app.purecalc

import android.os.Bundle
import app.purecalc.ui.Fonts
import app.purecalc.ui.dialogBuilder
import app.purecalc.ui.tintButtons

class AboutActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page(getString(R.string.about))
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        content.addView(label(getString(R.string.app_name), 22f, palette.text, Fonts.semibold(this)).apply { setPadding(16.dp, 0, 0, 0) })
        content.addView(label(getString(R.string.about_version, version), 15f, palette.textSecondary).apply { setPadding(16.dp, 2.dp, 0, 8.dp) })
        paragraph(getString(R.string.about_text))

        sectionHeader(getString(R.string.about_engine))
        paragraph(getString(R.string.about_engine_text))
        sectionHeader(getString(R.string.about_constants))
        paragraph(getString(R.string.about_constants_text))
        sectionHeader(getString(R.string.changelog))
        paragraph(getString(R.string.changelog_text))

        sectionHeader(getString(R.string.about_licences))
        val g = group()
        for ((name, file) in listOf("Algebrite (MIT)" to "algebrite-LICENSE.txt", "Inter typeface (SIL OFL 1.1)" to "inter-LICENSE.txt")) {
            row(g, name, null, chevron()) { showLicence(name, file) }
        }
    }

    private val Int.dp get() = (this * resources.displayMetrics.density).toInt()

    private fun showLicence(title: String, asset: String) {
        val text = assets.open(asset).bufferedReader().use { it.readText() }
        dialogBuilder(this, palette)
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton(R.string.ok, null)
            .create().tintButtons(palette).show()
    }
}
