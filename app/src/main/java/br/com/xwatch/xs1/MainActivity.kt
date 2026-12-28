package br.com.xwatch.xs1

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.RadioGroup
import android.widget.RadioButton
import android.widget.EditText
import android.text.InputType
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
        }
        val title = TextView(this).apply { text = "XWatch XS-1 • Atualizações"; textSize = 22f }
        val info = TextView(this).apply {
            text = "Versão instalada: ${BuildConfig.VERSION_NAME}\nRepositório privado: autenticação temporária para consulta.\nNenhum token é salvo."
        }
        val token = EditText(this).apply {
            hint = "Token GitHub temporário (somente leitura)"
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
        check.setOnClickListener {
            val credential = token.text.toString().trim()
            if (credential.isEmpty()) {
                result.text = "Informe um token de acesso de leitura ao repositório privado."
                return@setOnClickListener
            }
            result.text = "Consultando GitHub..."
            val experimental = channels.checkedRadioButtonId == 102
            executor.execute {
                try {
                    val conn = (URL("https://api.github.com/repos/pethersonzada/xwatch-xs1/releases?per_page=30").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10000
                        readTimeout = 10000
                        setRequestProperty("Accept", "application/vnd.github+json")
                        setRequestProperty("Authorization", "Bearer $credential")
                        setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                    }
                    val code = conn.responseCode
                    val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else ""
                    conn.disconnect()
                    val message = if (code == 200) {
                        val releases = JSONArray(body)
                        val found = (0 until releases.length()).map { releases.getJSONObject(it) }
                            .firstOrNull {
                                !it.optBoolean("draft") &&
                                it.optBoolean("prerelease") == experimental &&
                                it.optString("tag_name").matches(Regex("v\\d+\\.\\d+\\.\\d+(-beta\\.\\d+)?"))
                            }
                        if (found == null) {
                            "Nenhuma release encontrada para este canal."
                        } else {
                            "Última release do canal: ${found.optString("tag_name")}\n${found.optString("name")}\n\n${found.optString("body").take(1200)}\n\nDownload e instalação ainda não implementados."
                        }
                    } else {
                        "Falha ao consultar releases: HTTP $code. Confira as permissões do token."
                    }
                    runOnUiThread { result.text = message }
                } catch (e: Exception) {
                    runOnUiThread { result.text = "Erro de conexão: ${e.javaClass.simpleName}" }
                }
            }
        }
        layout.addView(title)
        layout.addView(info)
        layout.addView(token)
        layout.addView(channels)
        layout.addView(check)
        layout.addView(result)
        setContentView(layout)
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
