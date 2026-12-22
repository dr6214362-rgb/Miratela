package com.dieguito.miratela

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * La app Android que se publica en Google Play es la nativa (otro
 * proyecto), donde las compras ya funcionan con ComprasPlay.kt y la
 * facturación de Google Play. Este actual solo existe para que el
 * objetivo Android de ESTE proyecto multiplataforma compile y se pueda
 * previsualizar: las compras aquí no están conectadas y se avisa.
 */
private class ComprasNoDisponibles(
    private val alAviso: (String) -> Unit
) : GestorCompras {
    override fun iniciar() = Unit

    override fun comprar(producto: String) {
        alAviso("Las compras se hacen desde la tienda de tu móvil.")
    }

    override fun restaurar() {
        alAviso("Las compras se hacen desde la tienda de tu móvil.")
    }
}

@Composable
actual fun rememberGestorCompras(
    iaStore: IaStore,
    alAviso: (String) -> Unit
): GestorCompras {
    val avisoActual = rememberUpdatedState(alAviso)
    return remember {
        ComprasNoDisponibles { mensaje -> avisoActual.value(mensaje) }
    }
}
