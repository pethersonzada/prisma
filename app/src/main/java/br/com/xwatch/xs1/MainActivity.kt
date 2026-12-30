package br.com.xwatch.xs1

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private var selectedRelease: AppRelease? = null
    private var lookupGeneration = 0
    private var destroyed = false
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun styleButton(button: Button, primary: Boolean = false) {
        button.isAllCaps = false
        button.textSize = 15f
        button.minHeight = dp(52)
        button.setTextColor(if (primary) Color.WHITE else getColor(R.color.brand_ink))
        button.background = GradientDrawable().apply {
            setColor(if (primary) getColor(R.color.brand_accent) else getColor(R.color.brand_surface))
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), getColor(R.color.brand_border))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val light = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK != android.content.res.Configuration.UI_MODE_NIGHT_YES
        androidx.core.view.WindowInsetsControllerCompat(window,window.decorView).apply {
            isAppearanceLightStatusBars=light;isAppearanceLightNavigationBars=light
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(28))
            setBackgroundColor(getColor(R.color.brand_background))
        }
        fun space(height: Int) { layout.addView(TextView(this).apply { minHeight = dp(height) }) }
        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 28f
            setTextColor(getColor(R.color.brand_ink))
            setTypeface(null, Typeface.BOLD)
        }
        val info = TextView(this).apply {
            text = "Versão instalada: ${BuildConfig.VERSION_NAME} (código ${BuildConfig.VERSION_CODE})"
            textSize = 14f
            setTextColor(getColor(R.color.brand_muted))
        }
        val channels = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val stable = RadioButton(this).apply { text = "Estável"; id = R.id.update_channel_stable }
        val beta = RadioButton(this).apply { text = "Experimental"; id = R.id.update_channel_experimental }
        channels.addView(stable)
        channels.addView(beta)
        val preferences = getSharedPreferences("atualizacoes", MODE_PRIVATE)
        channels.check(if (preferences.getBoolean("experimental", BuildConfig.VERSION_NAME.contains("-beta."))) R.id.update_channel_experimental else R.id.update_channel_stable)
        val result = TextView(this).apply {
            text = "Nenhuma consulta realizada."
            textSize = 14f
            setTextColor(getColor(R.color.brand_ink))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(getColor(R.color.brand_surface))
        }
        val check = Button(this).apply { text = "Verificar atualizações" }
        val download = Button(this).apply { text = "Baixar e instalar"; isEnabled = false }
        styleButton(check, true)
        styleButton(download)

        channels.setOnCheckedChangeListener { _, checkedId ->
            lookupGeneration++
            preferences.edit().putBoolean("experimental", checkedId == R.id.update_channel_experimental).apply()
            selectedRelease = null
            download.isEnabled = false
            check.isEnabled = true
            result.text = "Verifique as atualizações do canal selecionado."
        }
        check.setOnClickListener {
            val generation = ++lookupGeneration
            selectedRelease = null
            download.isEnabled = false
            check.isEnabled = false
            result.text = "Consultando releases..."
            val experimental = channels.checkedRadioButtonId == R.id.update_channel_experimental
            executor.execute {
                try {
                    val release = AppUpdater.latest(experimental)
                    runOnUiThread {
                        if (destroyed || generation != lookupGeneration || (channels.checkedRadioButtonId == R.id.update_channel_experimental) != experimental) {
                            return@runOnUiThread
                        }
                        selectedRelease = release
                        download.isEnabled = release != null
                        result.text = if (release == null) {
                            "Nenhuma atualização disponível neste canal."
                        } else {
                            val code = release.versionCode?.let { " (código $it)" }.orEmpty()
                            "Nova versão encontrada: ${release.tag}$code\n\n${release.notes.take(1200)}"
                        }
                        check.isEnabled = true
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        if (destroyed || generation != lookupGeneration) return@runOnUiThread
                        result.text = "Erro ao consultar GitHub: ${e.message ?: e.javaClass.simpleName}"
                        check.isEnabled = true
                    }
                }
            }
        }
        download.setOnClickListener {
            val release = selectedRelease ?: return@setOnClickListener
            download.isEnabled = false
            check.isEnabled = false
            stable.isEnabled = false
            beta.isEnabled = false
            result.text = "Baixando e verificando integridade..."
            executor.execute {
                try {
                    val uri = AppUpdater.download(this, release) { current, total ->
                        runOnUiThread { if (!destroyed) result.text = "Download: $current / $total bytes" }
                    }
                    runOnUiThread {
                        if (destroyed) return@runOnUiThread
                        try {
                            AppUpdater.install(this, uri)
                            result.text = "Download validado. Confirme a instalação no Android."
                        } catch (e: Exception) {
                            result.text = "Não foi possível iniciar a instalação: ${e.message}"
                        }
                        download.isEnabled = true
                        check.isEnabled = true
                        stable.isEnabled = true
                        beta.isEnabled = true
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        if (destroyed) return@runOnUiThread
                        result.text = "Atualização interrompida: ${e.message}"
                        download.isEnabled = true
                        check.isEnabled = true
                        stable.isEnabled = true
                        beta.isEnabled = true
                    }
                }
            }
        }
        layout.addView(title)
        space(6)
        layout.addView(info)
        space(24)
        layout.addView(TextView(this).apply {
            text = "Conectar ao relógio"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(getColor(R.color.brand_ink))
        })
        space(6)
        layout.addView(TextView(this).apply {
            text = "Encontre o relógio, conecte por Bluetooth e veja bateria, nome e serviços disponíveis. Tudo em modo somente leitura."
            textSize = 14f
            setTextColor(getColor(R.color.brand_muted))
        })
        space(12)
        layout.addView(Button(this).apply {
            text = "Começar conexão Bluetooth"
            styleButton(this, true)
            setOnClickListener { if (intent.getBooleanExtra("fromCompanion", false)) finish() else startActivity(Intent(this@MainActivity, BleDiagnosticActivity::class.java)) }
        })
        space(28)
        layout.addView(TextView(this).apply {
            text = "Versão do aplicativo"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(getColor(R.color.brand_ink))
        })
        space(8)
        layout.addView(channels)
        space(12)
        layout.addView(check)
        space(10)
        layout.addView(download)
        space(14)
        layout.addView(result)
        setContentView(ScrollView(this).apply { addView(layout); applySystemBarInsets() })
        check.performClick()
    }

    override fun onDestroy() {
        destroyed = true
        lookupGeneration++
        executor.shutdownNow()
        super.onDestroy()
    }
}

