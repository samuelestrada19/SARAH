package com.samuel.sarahapp

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class GestorConfiguracion(context: Context) {
    // Abre o crea un archivo privado de preferencias en el teléfono
    private val prefs = context.getSharedPreferences("SARAH_PREFS", Context.MODE_PRIVATE)
    private val gson = Gson()

    // Convierte toda la lista de plantas a texto JSON y la guarda
    fun guardarZonas(lista: List<ZonaPlanta>) {
        val json = gson.toJson(lista)
        prefs.edit().putString("lista_zonas", json).apply()
    }

    // Lee el texto JSON guardado y lo reconstruye como una lista editable de Kotlin
    fun obtenerZonas(): MutableList<ZonaPlanta> {
        val json = prefs.getString("lista_zonas", null) ?: return mutableListOf()
        val tipoLista = object : TypeToken<MutableList<ZonaPlanta>>() {}.type
        return gson.fromJson(json, tipoLista)
    }

    // Guarda el porcentaje de luz elegido para el toldo
    fun guardarUmbralLuz(porcentaje: Int) {
        prefs.edit().putInt("umbral_luz", porcentaje).apply()
    }

    // Recupera el porcentaje de luz (si es la primera vez que se abre, devuelve 75)
    fun obtenerUmbralLuz(): Int {
        return prefs.getInt("umbral_luz", 75)
    }
}
