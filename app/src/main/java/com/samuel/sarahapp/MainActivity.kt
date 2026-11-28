package com.samuel.sarahapp

import android.annotation.SuppressLint
import android.os.Bundle
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    // TODO: PEGA AQUÍ TU TOKEN DE BLYNK ENTRE COMILLAS
    private val BLYNK_TOKEN = "hrmdSHDBHIEeUatqASA5wf33Tn2_h5wm"

    private val client = OkHttpClient()

    // Variables de la interfaz (Estado del Huerto)
    private lateinit var tvWaterLevel: TextView
    private lateinit var tvSunlight: TextView

    // Almacenamiento local y lista de zonas
    private lateinit var gestor: GestorConfiguracion
    private lateinit var listaZonas: MutableList<ZonaPlanta>
    private lateinit var adaptadorLista: ArrayAdapter<ZonaPlanta>

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        gestor = GestorConfiguracion(this)
        listaZonas = gestor.obtenerZonas()

        // Referencias de UI - Toldo y Estado del Huerto
        val switchAutoToldo = findViewById<SwitchMaterial>(R.id.switchAutoToldo)
        val layoutManualToldoControls = findViewById<LinearLayout>(R.id.layoutManualToldoControls)
        val btnOpenToldo = findViewById<Button>(R.id.btnOpenToldo)
        val btnCloseToldo = findViewById<Button>(R.id.btnCloseToldo)

        tvWaterLevel = findViewById(R.id.tvWaterLevel)
        tvSunlight = findViewById(R.id.tvSunlight)

        if (switchAutoToldo.isChecked) {
            layoutManualToldoControls.visibility = View.GONE
        }

        // 1. Modo Automático / Manual del Toldo (V3)
        switchAutoToldo.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                layoutManualToldoControls.visibility = View.GONE
                enviarComandoBlynk("v3", "1")
                Toast.makeText(this, "Modo Automático Activado", Toast.LENGTH_SHORT).show()
            } else {
                layoutManualToldoControls.visibility = View.VISIBLE
                enviarComandoBlynk("v3", "0")
                Toast.makeText(this, "Modo Manual Activado", Toast.LENGTH_SHORT).show()
            }
        }

        // 2. Botón Push para Extender Toldo (V4)
        btnOpenToldo.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    enviarComandoBlynk("v4", "1")
                    Toast.makeText(this, "Extendiendo...", Toast.LENGTH_SHORT).show()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    enviarComandoBlynk("v4", "0")
                    true
                }
                else -> false
            }
        }

        // 3. Botón Push para Retraer Toldo (V9)
        btnCloseToldo.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    enviarComandoBlynk("v9", "1")
                    Toast.makeText(this, "Retrayendo...", Toast.LENGTH_SHORT).show()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    enviarComandoBlynk("v9", "0")
                    true
                }
                else -> false
            }
        }

        // 4. Barra de porcentaje de luz del toldo (V10)
        configurarControlLuzToldo()

        // 5. Gestión de zonas y tipos de planta
        configurarGestionZonas()

        // 6. Monitoreo de sensores y humedad por zona
        iniciarLecturaDeSensores()
    }

    // --- PERSONALIZACIÓN DE LUZ PARA EL TOLDO (V10) ---

    private fun configurarControlLuzToldo() {
        val seekBarLuz = findViewById<SeekBar>(R.id.seekBarLuzToldo)
        val txtPorcentajeLuz = findViewById<TextView>(R.id.txtPorcentajeLuz)

        val luzGuardada = gestor.obtenerUmbralLuz()
        seekBarLuz.max = 100
        seekBarLuz.progress = luzGuardada
        txtPorcentajeLuz.text = "Extender toldo al: $luzGuardada% de luz"

        seekBarLuz.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                txtPorcentajeLuz.text = "Extender toldo al: $progress% de luz"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                val nuevoUmbral = seekBar?.progress ?: 75
                gestor.guardarUmbralLuz(nuevoUmbral)
                enviarComandoBlynk("v10", nuevoUmbral.toString())
                Toast.makeText(
                    this@MainActivity,
                    "Umbral de luz actualizado a $nuevoUmbral%",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })
    }

    // --- GESTIÓN DE ZONAS / TIPOS DE PLANTA ---

    private fun configurarGestionZonas() {
        val btnAgregarPlanta = findViewById<Button>(R.id.btnAgregarPlanta)
        val listViewZonas = findViewById<ListView>(R.id.listViewZonas)

        adaptadorLista = ArrayAdapter(this, android.R.layout.simple_list_item_1, listaZonas)
        listViewZonas.adapter = adaptadorLista

        // Botón para agregar una nueva zona/planta
        btnAgregarPlanta.setOnClickListener {
            mostrarDialogoNuevaZona()
        }

        // Al tocar cualquier planta/zona guardada, abre el panel de edición y riego manual
        listViewZonas.setOnItemClickListener { _, _, position, _ ->
            val zonaSeleccionada = listaZonas[position]
            mostrarDialogoEditarZona(zonaSeleccionada, position)
        }
    }

    private fun mostrarDialogoNuevaZona() {
        val contenedor = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 30, 50, 10)
        }

        val inputNombre = EditText(this).apply {
            hint = "Nombre o tipo de planta (Ej: Suculentas)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val inputValvula = EditText(this).apply {
            hint = "Válvula asignada (1 a 4)"
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val inputFrecuencia = EditText(this).apply {
            hint = "Frecuencia de riego en horas (Ej: 24)"
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        contenedor.addView(inputNombre)
        contenedor.addView(inputValvula)
        contenedor.addView(inputFrecuencia)

        val dialogo = AlertDialog.Builder(this)
            .setTitle("Nueva Zona / Tipo de Planta")
            .setView(contenedor)
            .setPositiveButton("Guardar y Aplicar") { _, _ ->
                val nombre = inputNombre.text.toString().trim().ifEmpty { "Zona Nueva" }
                val valvula = (inputValvula.text.toString().toIntOrNull() ?: 1).coerceIn(1, 4)
                val frecuencia = (inputFrecuencia.text.toString().toIntOrNull() ?: 24).coerceAtLeast(1)

                val nuevaZona = ZonaPlanta(nombre, valvula, frecuencia)

                listaZonas.removeAll { it.valvulaAsignada == valvula }
                listaZonas.add(nuevaZona)

                gestor.guardarZonas(listaZonas)
                adaptadorLista.notifyDataSetChanged()
                sincronizarZonaConESP32(nuevaZona)
            }
            .setNegativeButton("Cancelar", null)
            .create()

        inputNombre.requestFocus()
        dialogo.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialogo.show()
    }

    private fun mostrarDialogoEditarZona(zona: ZonaPlanta, posicion: Int) {
        val contenedor = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 25, 50, 10)
        }

        // Muestra la humedad actual de esta zona (solo lectura)
        val txtHumedadZona = TextView(this).apply {
            text = "Humedad actual de esta zona: ${zona.humedadActual}%"
            textSize = 15f
            setPadding(0, 0, 0, 20)
        }

        // Botón para regar manualmente esta zona al instante
        val btnRegarAhora = Button(this).apply {
            text = "💧 Regar ahora (Válvula ${zona.valvulaAsignada})"
        }

        val inputNombre = EditText(this).apply {
            hint = "Nombre o tipo de planta"
            setText(zona.nombre)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val inputValvula = EditText(this).apply {
            hint = "Válvula asignada (1 a 4)"
            setText(zona.valvulaAsignada.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val inputFrecuencia = EditText(this).apply {
            hint = "Frecuencia de riego en horas"
            setText(zona.frecuenciaHoras.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        contenedor.addView(txtHumedadZona)
        contenedor.addView(btnRegarAhora)
        contenedor.addView(inputNombre)
        contenedor.addView(inputValvula)
        contenedor.addView(inputFrecuencia)

        val dialogo = AlertDialog.Builder(this)
            .setTitle("Editar: ${zona.nombre}")
            .setView(contenedor)
            .setPositiveButton("Guardar cambios") { _, _ ->
                val nuevoNombre = inputNombre.text.toString().trim().ifEmpty { zona.nombre }
                val nuevaValvula = (inputValvula.text.toString().toIntOrNull() ?: zona.valvulaAsignada).coerceIn(1, 4)
                val nuevaFrecuencia = (inputFrecuencia.text.toString().toIntOrNull() ?: zona.frecuenciaHoras).coerceAtLeast(1)

                val zonaActualizada = ZonaPlanta(
                    nombre = nuevoNombre,
                    valvulaAsignada = nuevaValvula,
                    frecuenciaHoras = nuevaFrecuencia,
                    humedadActual = zona.humedadActual
                )

                listaZonas[posicion] = zonaActualizada
                // Evita duplicados si se cambió a una válvula que ya tenía otra tarjeta
                if (nuevaValvula != zona.valvulaAsignada) {
                    listaZonas.removeAll { it !== zonaActualizada && it.valvulaAsignada == nuevaValvula }
                }

                gestor.guardarZonas(listaZonas)
                adaptadorLista.notifyDataSetChanged()
                sincronizarZonaConESP32(zonaActualizada)
            }
            .setNeutralButton("Eliminar") { _, _ ->
                listaZonas.removeAt(posicion)
                gestor.guardarZonas(listaZonas)
                adaptadorLista.notifyDataSetChanged()
                Toast.makeText(this, "Zona eliminada", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .create()

        // Acción del botón "Regar ahora" dentro del diálogo
        btnRegarAhora.setOnClickListener {
            val valvulaActual = (inputValvula.text.toString().toIntOrNull() ?: zona.valvulaAsignada).coerceIn(1, 4)
            activarRiegoManualPulsado(valvulaActual, zona.nombre)
        }

        dialogo.show()
    }

    private fun pinFrecuenciaPorValvula(numeroValvula: Int): String {
        return when (numeroValvula) {
            1 -> "v12"
            2 -> "v13"
            3 -> "v14"
            4 -> "v15"
            else -> "v12"
        }
    }

    private fun activarRiegoManualPulsado(numeroValvula: Int, nombreZona: String) {
        // Verifica que exista una zona creada para esta válvula antes de activar
        if (listaZonas.none { it.valvulaAsignada == numeroValvula }) {
            Toast.makeText(this, "Primero crea una zona para la Válvula $numeroValvula", Toast.LENGTH_SHORT).show()
            return
        }

        // Mapea Válvula 1..4 -> Pines virtuales V5..V8 de Blynk
        val pinVirtualValvula = when (numeroValvula) {
            1 -> "v5"
            2 -> "v6"
            3 -> "v7"
            4 -> "v8"
            else -> "v5"
        }

        Toast.makeText(this, "Regando $nombreZona (5 seg)...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch(Dispatchers.IO) {
            enviarComandoBlynkSync(pinVirtualValvula, "1") // Abre electroválvula
            delay(5000)                                    // Riega durante 5 segundos
            enviarComandoBlynkSync(pinVirtualValvula, "0") // Cierra electroválvula
        }
    }

    private fun sincronizarZonaConESP32(zona: ZonaPlanta) {
        // Manda la frecuencia de esa zona a su pin virtual correspondiente: v12..v15
        val pinFrecuencia = pinFrecuenciaPorValvula(zona.valvulaAsignada)
        enviarComandoBlynk(pinFrecuencia, zona.frecuenciaHoras.toString())

        Toast.makeText(
            this,
            "Sincronizado: ${zona.nombre} ($pinFrecuencia = ${zona.frecuenciaHoras}h)",
            Toast.LENGTH_SHORT
        ).show()
    }

    // --- COMUNICACIÓN CON BLYNK ---

    private fun enviarComandoBlynk(pin: String, valor: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            enviarComandoBlynkSync(pin, valor)
        }
    }

    private fun enviarComandoBlynkSync(pin: String, valor: String) {
        val url = "https://blynk.cloud/external/api/update?token=$BLYNK_TOKEN&$pin=$valor"
        val request = Request.Builder().url(url).build()
        try {
            client.newCall(request).execute().close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun iniciarLecturaDeSensores() {
        lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                // Lee Tanque (v1), Luz (v2) y Humedades 1..4 (v0, v16, v17, v18)
                val url = "https://blynk.cloud/external/api/get?token=$BLYNK_TOKEN&v0&v1&v2&v16&v17&v18"
                val request = Request.Builder().url(url).build()
                try {
                    val response = client.newCall(request).execute()
                    val jsonResponse = response.body?.string()

                    if (jsonResponse != null && jsonResponse.startsWith("{")) {
                        val jsonObject = JSONObject(jsonResponse)
                        val agua = jsonObject.optString("v1", "--")
                        val luz = jsonObject.optString("v2", "--")

                        val humV1 = jsonObject.optInt("v0", 0)
                        val humV2 = jsonObject.optInt("v16", 0)
                        val humV3 = jsonObject.optInt("v17", 0)
                        val humV4 = jsonObject.optInt("v18", 0)

                        withContext(Dispatchers.Main) {
                            tvWaterLevel.text = "Nivel de Tanque: $agua %"
                            tvSunlight.text = "Radiación / Luz: $luz %"

                            var huboCambios = false
                            for (zona in listaZonas) {
                                val nuevaHumedad = when (zona.valvulaAsignada) {
                                    1 -> humV1
                                    2 -> humV2
                                    3 -> humV3
                                    4 -> humV4
                                    else -> 0
                                }
                                if (zona.humedadActual != nuevaHumedad) {
                                    zona.humedadActual = nuevaHumedad
                                    huboCambios = true
                                }
                            }
                            if (huboCambios) {
                                adaptadorLista.notifyDataSetChanged()
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                delay(2000)
            }
        }
    }
}