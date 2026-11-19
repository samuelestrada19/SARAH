package com.samuel.sarahapp

data class ZonaPlanta(
    val nombre: String,          // Ej: "Suculentas"
    val valvulaAsignada: Int,    // 1 a 4
    val frecuenciaHoras: Int,    // Ej: 24
    var humedadActual: Int = 0   // Se actualiza automáticamente desde Blynk
) {
    override fun toString(): String {
        return "$nombre (Válvula $valvulaAsignada)\nHumedad: $humedadActual%  •  Riego cada ${frecuenciaHoras}h"
    }
}
