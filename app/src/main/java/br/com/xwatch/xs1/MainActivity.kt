package br.com.xwatch.xs1

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.text.InputType
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private var selectedRelease: AppRelease? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
        }
        val title = TextView(this).apply { text = "XWatch XS-1 • Atualizações"; textSize = 22f }
        val info = TextView(this).apply {
            text = "Versão instalada: ${BuildConfig.VERSION_NAME}\nRepositório privado. Token temporário mantido apenas nesta tela."
        }
        val token = EditText(this).apply {
            hint = "Token GitHub com acesso de leitura"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
        }
        val channels = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val stable = RadioButton(this).apply { text = "Estável"; id = 101 }
        val beta = RadioButton(this).apply { text = "Experimental"; id = 102 }
        channels.addView(stable)
        channels.addView(beta)
        channels.check(102)
        val result = TextView(this).apply { text = "Nenhuma consulta realizada." }
        val check = Button(this).apply { text = "Verificar atualizações" }
        val download = Button(this).apply { text = "Baixar e instalar"; isEnabled = false }

        channels.setOnCheckedChangeListener { _, _ ->
            selectedRelease = null
            download.isEnabled = false
            result.text = "Verifique as atualizações do canal selecionado."
        }
        check.setOnClickListener {
            val credential = token.text.toString().trim()
            if (credential.isBlank()) {
                result.text = "Informe um token com acesso de leitura ao repositório."
                return@setOnClickListener
            }
            selectedRelease = null
            download.isEnabled = false
            check.isEnabled = false
            result.text = "Consultando releases..."
            val experimental = channels.checkedRadioButtonId == 102
            executor.execute {
                try {
                    val release = AppUpdater.latest(credential, experimental)
                    runOnUiThread {
                        selectedRelease = release
                        val newer = release != null && AppUpdater.isNewer(release.tag)
                        download.isEnabled = newer
                        result.text = when {
                            release == null -> "Nenhuma release com APK encontrada neste canal."
                            newer -> "Atualização disponível: ${release.tag}\n\n${release.notes.take(1200)}"
                            else -> "Nenhuma atualização mais recente. Última release: ${release.tag}"
                        }
                        check.isEnabled = true
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        result.text = "Erro na consulta: ${e.message}"
                        check.isEnabled = true
                    }
                }
            }
        }
        download.setOnClickListener {
            val release = selectedRelease ?: return@setOnClickListener
            val credential = token.text.toString().trim()
            if (credential.isBlank()) {
                result.text = "Informe novamente o token para baixar."
                return@setOnClickListener
            }
            download.isEnabled = false
            result.text = "Baixando e verificando integridade..."
            executor.execute {
                try {
                    val uri = AppUpdater.download(this, credential, release) { current, total ->
                        runOnUiThread { result.text = "Download: $current / $total bytes" }
                    }
                    runOnUiThread {
                        result.text = "Download validado. Confirme a instalação no Android."
                        AppUpdater.install(this, uri)
                        download.isEnabled = true
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        result.text = "Atualização interrompida: ${e.message}"
                        download.isEnabled = true
                    }
                }
            }
        }
        layout.addView(title)
        layout.addView(info)
        layout.addView(token)
        layout.addView(channels)
        layout.addView(check)
        layout.addView(download)
        layout.addView(result)
        setContentView(ScrollView(this).apply { addView(layout) })
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
