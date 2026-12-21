package app.off.local

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : TauriActivity() {
    private var web: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        paint(resources.configuration)
        super.onCreate(savedInstanceState)
        // Les anciennes WebView ignorent env(safe-area-inset-*) : les marges sont posées ici
        ViewCompat.setOnApplyWindowInsetsListener(findViewById<View>(android.R.id.content)) { view, insets ->
            val edge = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(edge.left, edge.top, edge.right, edge.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    override fun onWebViewCreate(webView: WebView) {
        web = webView
        paint(resources.configuration)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        paint(newConfig)
    }

    /** Suit le thème clair ou sombre du téléphone. */
    @Suppress("DEPRECATION")
    private fun paint(config: Configuration) {
        val night = config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val bars = if (night) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        window.decorView.setBackgroundColor((if (night) 0xff101724 else 0xfff7f9fc).toInt())
        // Sans effet sur les WebView récentes, qui suivent déjà le thème de l'application
        web?.settings?.forceDark = if (night) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
    }
}
