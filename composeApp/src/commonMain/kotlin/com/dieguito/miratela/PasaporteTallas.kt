package com.dieguito.miratela

/** Una fila del pasaporte: marca, talla equivalente y nota breve. */
data class FilaPasaporte(val marca: String, val talla: String, val nota: String)

/**
 * Pasaporte de tallas (v1): equivalencias ORIENTATIVAS de la talla europea
 * de pantalón del usuario en marcas de ejemplo, con una tabla fija.
 *
 * Base: tallas europeas pares de 34 a 48. La cintura en pulgadas es EU − 8
 * (36 → 28", 40 → 32", 46 → 38"). Zara y Mango usan la misma numeración
 * europea; H&M también, pero suele indicar además la cintura en pulgadas;
 * Bershka suele tallar pequeño, así que se recomienda una talla más.
 * Es una guía orientativa, no una medida exacta.
 */
fun pasaportePantalon(tallaTexto: String): List<FilaPasaporte>? {
    val eu = tallaTexto.trim().toIntOrNull() ?: return null
    if (eu !in 34..48 || eu % 2 != 0) return null
    val cintura = eu - 8
    return listOf(
        FilaPasaporte("Zara", "$eu", "Tu misma talla europea"),
        FilaPasaporte("H&M", "$eu · cintura $cintura", "La verás también en pulgadas: $cintura"),
        FilaPasaporte("Mango", "$eu", "Tu misma talla europea"),
        FilaPasaporte("Bershka", "${eu + 2}", "Suele tallar pequeño: pide una talla más")
    )
}
