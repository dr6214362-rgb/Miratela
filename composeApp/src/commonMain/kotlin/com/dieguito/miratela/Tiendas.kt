package com.dieguito.miratela

/** Tiendas conocidas que Miratela reconoce en un enlace pegado (v1). */
private val tiendasConocidas: List<Pair<String, String>> = listOf(
    "zara.com" to "Zara",
    "hm.com" to "H&M",
    "mango.com" to "Mango",
    "bershka.com" to "Bershka",
    "asos.com" to "ASOS"
)

/**
 * Devuelve el nombre de la tienda si el enlace contiene el dominio de una
 * tienda conocida (con o sin «www.» delante); si no, null. Sin red: solo
 * mira el texto del enlace.
 */
fun detectarTienda(enlace: String): String? {
    val texto = enlace.trim().lowercase()
    if (texto.isBlank()) return null
    return tiendasConocidas.firstOrNull { (dominio, _) -> texto.contains(dominio) }?.second
}
