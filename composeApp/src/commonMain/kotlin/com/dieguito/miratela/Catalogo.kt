package com.dieguito.miratela

import androidx.compose.ui.graphics.Color

/** Tipo de prenda: decide en qué zona del cuerpo se dibuja la silueta. */
enum class TipoPrenda { PANTALON, ARRIBA, COMPLETA }

/** Silueta que se dibuja de la prenda en el Probador (v1). */
enum class Silueta { PANTALON, CAMISETA, SUDADERA, VESTIDO }

/**
 * Silueta de cada prenda del catálogo: los pantalones son PANTALON, el
 * vestido es VESTIDO, las prendas de arriba con manga larga (sudadera,
 * chaqueta, abrigo, cazadora, camisa, jersey, blusa) son SUDADERA y el
 * resto de arriba (camisetas) son CAMISETA.
 */
fun siluetaDe(prenda: Prenda): Silueta = when (prenda.tipo) {
    TipoPrenda.PANTALON -> Silueta.PANTALON
    TipoPrenda.COMPLETA -> Silueta.VESTIDO
    TipoPrenda.ARRIBA -> {
        val nombre = prenda.nombre.lowercase()
        val mangaLarga = listOf(
            "sudadera", "chaqueta", "abrigo", "cazadora", "camisa", "jersey", "blusa"
        )
        if (mangaLarga.any { nombre.contains(it) }) Silueta.SUDADERA else Silueta.CAMISETA
    }
}

data class Prenda(
    val id: Int,
    val nombre: String,
    val tipo: TipoPrenda,
    val color: Color,
    val colorNombre: String,
    val precio: String,
    val tienda: String,
    val tallas: List<String>,
    val urlCompra: String = ""
)

private val tallasLetra = listOf("XS", "S", "M", "L", "XL")
private val tallasPantalon = listOf("36", "38", "40", "42", "44", "46")

/**
 * Catálogo local de ejemplo del prototipo: 21 prendas, sin red.
 * Desde la v8, seis prendas llevan FOTO DE PRODUCTO realista como asset
 * (ver [idsConFotoReal]); el resto mantiene su dibujo sencillo.
 */
val catalogo: List<Prenda> = listOf(
    // --- Catálogo real: Amazon (enlaces de afiliado miratela-21) ---
    Prenda(101, "Levi's 501 Original Fit", TipoPrenda.PANTALON, Color(0xFF1E2E4A), "Azul oscuro", "65,64 €", "Amazon", tallasPantalon, "https://www.amazon.es/dp/B001QOJ1MM?tag=miratela-21"),
    Prenda(102, "Levi's 513 Slim Straight", TipoPrenda.PANTALON, Color(0xFF3A5A8C), "Azul medio", "89,00 €", "Amazon", tallasPantalon, "https://www.amazon.es/dp/B08D3N7FVL?tag=miratela-21"),
    Prenda(103, "Levi's 502 Taper", TipoPrenda.PANTALON, Color(0xFF7FA8C9), "Azul claro", "57,20 €", "Amazon", tallasPantalon, "https://www.amazon.es/dp/B0D5HQB5SB?tag=miratela-21"),
    Prenda(104, "Sudadera con capucha Amazon Essentials", TipoPrenda.ARRIBA, Color(0xFFB9BDC2), "Gris", "27,90 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B07PC6WHLV?tag=miratela-21"),
    Prenda(105, "Sudadera con capucha Vans Classic", TipoPrenda.ARRIBA, Color(0xFF141414), "Negro", "64,00 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B0B3JTF7Y4?tag=miratela-21"),
    Prenda(106, "Sudadera con capucha Hummel", TipoPrenda.ARRIBA, Color(0xFFE8DCC3), "Crema", "30,83 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B0D94KJP2Q?tag=miratela-21"),
    Prenda(107, "Sudadera con capucha Tommy Hilfiger", TipoPrenda.ARRIBA, Color(0xFFB02020), "Rojo", "99,90 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B0DSYJMK3M?tag=miratela-21"),
    Prenda(108, "Cazadora vaquera Levi's Sherpa Trucker", TipoPrenda.ARRIBA, Color(0xFF2E4A7A), "Azul", "83,97 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B0FCSK8W73?tag=miratela-21"),
    Prenda(109, "Bomber Jack & Jones azul marino", TipoPrenda.ARRIBA, Color(0xFF1F2A52), "Azul marino", "29,49 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B091TVM42Z?tag=miratela-21"),
    Prenda(110, "Bomber Jack & Jones negra", TipoPrenda.ARRIBA, Color(0xFF1A1A1A), "Negro", "32,99 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B091TWVS5D?tag=miratela-21"),
    Prenda(111, "Chaqueta de cuero sintético Red Bridge", TipoPrenda.ARRIBA, Color(0xFF202024), "Negro", "89,90 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B00Z7W6OG0?tag=miratela-21"),
    Prenda(112, "Camiseta básica Tom Tailor (pack 2)", TipoPrenda.ARRIBA, Color(0xFFF5F5F5), "Blanco", "12,00 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B00KGWMF9G?tag=miratela-21"),
    Prenda(113, "Camisetas básicas Urban Classics (pack 6)", TipoPrenda.ARRIBA, Color(0xFFD8D8D8), "Varios", "29,99 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B0CLXPQ64N?tag=miratela-21"),
    Prenda(114, "Camisetas básicas Jack & Jones (pack 3)", TipoPrenda.ARRIBA, Color(0xFFEEEEEE), "Varios", "44,95 €", "Amazon", tallasLetra, "https://www.amazon.es/dp/B073XM7N4M?tag=miratela-21"),
    // --- Catálogo de ejemplo ---
    Prenda(1, "Vaquero recto azul", TipoPrenda.PANTALON, Color(0xFF2E4A7A), "Azul", "29,99 €", "Tienda ejemplo", tallasPantalon),
    Prenda(2, "Vaquero negro pitillo", TipoPrenda.PANTALON, Color(0xFF1A1A1A), "Negro", "27,99 €", "Tienda ejemplo", tallasPantalon),
    Prenda(3, "Pantalón chino beige", TipoPrenda.PANTALON, Color(0xFFD9C29A), "Beige", "34,99 €", "Tienda ejemplo", tallasPantalon),
    Prenda(4, "Pantalón cargo verde", TipoPrenda.PANTALON, Color(0xFF5A6B3F), "Verde", "32,99 €", "Tienda ejemplo", tallasPantalon),
    Prenda(5, "Vaquero blanco", TipoPrenda.PANTALON, Color(0xFFF2F2F2), "Blanco", "29,99 €", "Tienda ejemplo", tallasPantalon),
    Prenda(6, "Pantalón ancho de lino gris", TipoPrenda.PANTALON, Color(0xFF9AA0A3), "Gris", "31,99 €", "Tienda ejemplo", tallasPantalon),
    Prenda(7, "Jogger negro", TipoPrenda.PANTALON, Color(0xFF26262B), "Negro", "24,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(8, "Pantalón chino azul marino", TipoPrenda.PANTALON, Color(0xFF1F2A52), "Azul marino", "28,99 €", "Tienda ejemplo", tallasPantalon),
    Prenda(9, "Vaquero mom claro", TipoPrenda.PANTALON, Color(0xFF8FB4D9), "Azul claro", "29,99 €", "Tienda ejemplo", tallasPantalon),
    Prenda(10, "Pantalón palazzo estampado", TipoPrenda.PANTALON, Color(0xFFB0562F), "Estampado terracota", "33,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(11, "Camiseta blanca básica", TipoPrenda.ARRIBA, Color(0xFFF5F5F5), "Blanco", "9,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(12, "Camiseta negra con logo", TipoPrenda.ARRIBA, Color(0xFF202024), "Negro", "14,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(13, "Camisa de cuadros", TipoPrenda.ARRIBA, Color(0xFF8A3B2E), "Cuadros rojos", "26,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(14, "Sudadera con capucha gris", TipoPrenda.ARRIBA, Color(0xFFB9BDC2), "Gris", "29,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(15, "Cazadora vaquera", TipoPrenda.ARRIBA, Color(0xFF3D6391), "Azul vaquero", "39,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(16, "Abrigo largo beige", TipoPrenda.ARRIBA, Color(0xFFCDB287), "Beige", "59,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(17, "Jersey de punto crema", TipoPrenda.ARRIBA, Color(0xFFEDE3CC), "Crema", "27,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(18, "Blusa blanca", TipoPrenda.ARRIBA, Color(0xFFFAFAF7), "Blanco", "22,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(19, "Cazadora efecto cuero negra", TipoPrenda.ARRIBA, Color(0xFF17171A), "Negro", "44,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(20, "Vestido negro de tirantes", TipoPrenda.COMPLETA, Color(0xFF23232A), "Negro", "35,99 €", "Tienda ejemplo", tallasLetra),
    Prenda(21, "Chaqueta negra", TipoPrenda.ARRIBA, Color(0xFF17171A), "Negro", "49,99 €", "Tienda ejemplo", tallasLetra)
)

/**
 * Prendas cuyo asset es una FOTO DE PRODUCTO realista (v8) en vez del
 * dibujo sencillo de color: 1 vaquero azul, 3 chino beige, 11 camiseta
 * blanca, 14 sudadera gris, 15 cazadora vaquera y 21 chaqueta negra.
 * Esas fotos son las que se mandan a la IA de FASHN y las que se enseñan
 * como miniatura en las tarjetas del catálogo.
 */
val idsConFotoReal: Set<Int> = setOf(1, 3, 11, 14, 15, 21, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113, 114)

/** True si la prenda tiene foto de producto realista como asset. */
fun tieneFotoReal(prenda: Prenda): Boolean = prenda.id in idsConFotoReal

/**
 * Factor de escala de la silueta de simulación según la talla elegida:
 * la talla central de la lista es 1,0 y cada paso cambia un 6 %.
 */
fun factorTalla(prenda: Prenda, talla: String): Float {
    val idx = prenda.tallas.indexOf(talla).coerceAtLeast(0)
    val centro = (prenda.tallas.size - 1) / 2f
    return 1f + (idx - centro) * 0.06f
}
