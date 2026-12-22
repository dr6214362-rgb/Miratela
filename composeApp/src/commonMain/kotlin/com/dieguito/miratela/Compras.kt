package com.dieguito.miratela

import androidx.compose.runtime.Composable

/**
 * Compras dentro de la app (Premium y packs de pruebas), con la misma
 * interfaz y los mismos IDs de producto en las dos plataformas:
 * - Android: Google Play (en la app Android nativa es ComprasPlay.kt).
 * - iOS: StoreKit 1 (ver Compras.ios.kt).
 *
 * La interfaz solo pide y restaura; el resultado de cada compra se aplica
 * sobre el saldo local de [IaStore] (pack -> sumarPruebasCompradas,
 * Premium -> aplicarPremium) y se comunica con [alAviso] para enseñarlo
 * en pantalla (snackbar).
 */

/** IDs de producto: deben coincidir con Play Console y App Store Connect. */
object ProductosTienda {
    const val PREMIUM = "miratela.premium.mensual"
    const val PACK_10 = "miratela.pack10"
    const val PACK_40 = "miratela.pack40"

    /** Pruebas que suma cada pack (los packs son consumibles). */
    fun pruebasDePack(producto: String): Int = when (producto) {
        PACK_10 -> 10
        PACK_40 -> 40
        else -> 0
    }

    /** Todos los IDs que hay que pedir a la tienda al arrancar. */
    val TODOS: Set<String> = setOf(PREMIUM, PACK_10, PACK_40)
}

/** Gestor de compras de la plataforma en curso. */
interface GestorCompras {

    /** Conecta con la tienda y carga los productos. */
    fun iniciar()

    /** Abre la pantalla de pago de la tienda para ese producto. */
    fun comprar(producto: String)

    /** Vuelve a pedir a la tienda las compras del usuario y las aplica. */
    fun restaurar()
}

/**
 * Crea (y recuerda) el gestor de compras de la plataforma. Al mostrarse
 * la interfaz se conecta solo; las compras anteriores se aplican cuando
 * el usuario pulsa «Restaurar compras» o cuando la tienda las entrega.
 */
@Composable
expect fun rememberGestorCompras(
    iaStore: IaStore,
    alAviso: (String) -> Unit
): GestorCompras
