package com.dieguito.miratela

/**
 * Diferenciación v5: lo que no tiene ningún otro probador en España.
 *
 * 1. Comparador entre tiendas: la misma prenda en 3 tiendas a la vez,
 *    puesta sobre tu foto, con su precio en cada tienda.
 * 2. «¿Te quedará?»: aviso orientativo de talla según TU pasaporte de
 *    tallas y la tienda elegida (hay tiendas que tallan pequeño).
 * 3. Segunda mano: Miratela también vale con ropa de Vinted/Wallapop.
 *
 * Todo es local y de ejemplo: precios simulados a partir del precio base
 * del catálogo y equivalencias orientativas, sin red.
 */

/** Tiendas entre las que se puede comparar y pedir el aviso de talla. */
val tiendasComparables: List<String> = listOf("Zara", "H&M", "Mango", "Bershka", "ASOS")

/** Una oferta de la misma prenda en una tienda: tienda, precio y su valor. */
data class OfertaTienda(val tienda: String, val precio: String, val valor: Double)

/** Precio base del catálogo («29,99 €») como número; si no se entiende, 0. */
private fun precioBase(prenda: Prenda): Double =
    prenda.precio.replace("€", "").trim().replace(",", ".").toDoubleOrNull() ?: 0.0

/** Formatea un precio como «27,89 €». (Sin String.format: no existe en
 * Kotlin común; se redondea a céntimos a mano, igual que hacía «%.2f».) */
private fun formatoPrecio(valor: Double): String {
    val centimos = kotlin.math.round(valor * 100).toLong()
    val euros = centimos / 100
    val resto = (centimos % 100).toString().padStart(2, '0')
    return "$euros,$resto €"
}

/**
 * La misma prenda en 3 tiendas de ejemplo, con un precio distinto en cada
 * una: Zara a precio base, H&M algo más barata y Bershka algo más cara
 * (factores fijos sobre el precio del catálogo, solo para el prototipo).
 */
fun ofertasCompara(prenda: Prenda): List<OfertaTienda> {
    val base = precioBase(prenda)
    return listOf(
        OfertaTienda("Zara", formatoPrecio(base), base),
        OfertaTienda("H&M", formatoPrecio(base * 0.93), base * 0.93),
        OfertaTienda("Bershka", formatoPrecio(base * 1.07), base * 1.07)
    )
}

/**
 * Talla con la que se muestra la prenda en el comparador: la del usuario si
 * la tiene guardada y encaja con las tallas de la prenda; si no, la central.
 */
fun tallaParaComparar(prenda: Prenda, perfil: Perfil): String {
    val suya = when (prenda.tipo) {
        TipoPrenda.PANTALON -> perfil.tallaPantalon.trim()
        else -> perfil.tallaArriba.trim().uppercase()
    }
    return if (suya in prenda.tallas) suya else prenda.tallas[prenda.tallas.size / 2]
}

/**
 * «¿Te quedará?»: aviso ORIENTATIVO según el pasaporte de tallas del
 * usuario y la tienda elegida. Devuelve null si el usuario no tiene
 * guardada una talla válida para este tipo de prenda (en ese caso la
 * pantalla invita a rellenar «Mi yo»).
 */
fun avisoTeQuedara(prenda: Prenda, tienda: String, perfil: Perfil): String? {
    return when (prenda.tipo) {
        TipoPrenda.PANTALON -> avisoPantalon(tienda, perfil)
        else -> avisoLetra(prenda, tienda, perfil)
    }
}

private fun avisoPantalon(tienda: String, perfil: Perfil): String? {
    val eu = perfil.tallaPantalon.trim().toIntOrNull() ?: return null
    if (eu !in 34..48 || eu % 2 != 0) return null
    // Reutiliza las equivalencias del pasaporte de tallas (v1).
    val fila = pasaportePantalon(perfil.tallaPantalon)?.firstOrNull { it.marca == tienda }
    return if (fila != null) {
        "En $tienda: prueba la ${fila.talla}. ${fila.nota}."
    } else {
        "En $tienda no tenemos tabla propia: empieza por tu talla habitual, la $eu."
    }
}

private val ordenLetras = listOf("XS", "S", "M", "L", "XL")

private fun avisoLetra(prenda: Prenda, tienda: String, perfil: Perfil): String? {
    val suya = perfil.tallaArriba.trim().uppercase()
    val idx = ordenLetras.indexOf(suya)
    if (idx < 0) return null
    val unaMas = ordenLetras.getOrNull(idx + 1)
    return when (tienda) {
        "Bershka" ->
            if (unaMas != null) {
                "En Bershka suele tallar pequeño: prueba la $unaMas (tu talla habitual es la $suya)."
            } else {
                "En Bershka suele tallar pequeño: la $suya te puede quedar justa."
            }
        "H&M" -> "En H&M suele tallar algo amplio: tu $suya te debería ir bien."
        "Zara", "Mango" -> "En $tienda tu talla es la $suya: la misma que usas siempre."
        else -> "En $tienda no tenemos tabla propia: empieza por tu talla habitual, la $suya."
    }
}
