package app.off.local

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : TauriActivity() {
    private var web: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        paint(resources.configuration)
        // Fermer l'activité arrête brutalement le processus (tao) et fait planter le rendu. Depuis l'accueil,
        // Retour met donc OFF en arrière-plan. Ajouté avant Tauri, dont le propre retour reste prioritaire.
        onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { moveTaskToBack(true) }
        })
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

    /** Choix fait dans les réglages : "light", "dark" ou vide pour suivre le téléphone. */
    fun look(value: String) {
        getSharedPreferences("look", MODE_PRIVATE).edit().putString("theme", value).apply()
        paint(resources.configuration)
    }

    /** Accorde les barres et le fond au thème choisi. */
    @Suppress("DEPRECATION")
    private fun paint(config: Configuration) {
        val night = when (getSharedPreferences("look", MODE_PRIVATE).getString("theme", "")) {
            "dark" -> true
            "light" -> false
            else -> config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        val bars = if (night) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        window.decorView.setBackgroundColor((if (night) 0xff101724 else 0xfff7f9fc).toInt())
        // Sans effet sur les WebView récentes, qui suivent déjà le thème de l'application
        web?.settings?.forceDark = if (night) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
    }
}
