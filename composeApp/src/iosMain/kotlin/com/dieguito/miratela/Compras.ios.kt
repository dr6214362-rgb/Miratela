@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.dieguito.miratela

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import platform.Foundation.NSError
import platform.StoreKit.SKPayment
import platform.StoreKit.SKPaymentQueue
import platform.StoreKit.SKPaymentTransaction
import platform.StoreKit.SKPaymentTransactionObserverProtocol
import platform.StoreKit.SKPaymentTransactionStateFailed
import platform.StoreKit.SKPaymentTransactionStatePurchased
import platform.StoreKit.SKPaymentTransactionStateRestored
import platform.StoreKit.SKProduct
import platform.StoreKit.SKProductsRequest
import platform.StoreKit.SKProductsRequestDelegateProtocol
import platform.StoreKit.SKProductsResponse
import platform.StoreKit.SKRequest
import platform.darwin.NSObject

/**
 * Compras con StoreKit 1 (el clásico, disponible desde Kotlin/Native sin
 * librerías extra): suscripción Premium y packs de pruebas, con los
 * mismos IDs que en Google Play y App Store Connect.
 *
 * Es el equivalente iOS de ComprasPlay.kt de la app Android:
 * - Al arrancar se registra como observador de la cola de pagos y pide
 *   los productos a la App Store. Las transacciones que hubieran quedado
 *   sin finalizar se entregan solas al registrar el observador.
 * - Pack comprado: se suman sus pruebas a [IaStore] y la transacción se
 *   finaliza (finishTransaction = el «consumir» de Google Play).
 * - Premium comprado o restaurado: se activa Premium en [IaStore] y la
 *   transacción también se finaliza (el «reconocer» de Google Play).
 * - Los packs NO se vuelven a sumar al restaurar: StoreKit devuelve el
 *   historial entero de consumibles y se duplicaría el saldo. Al
 *   restaurar solo se aplica la suscripción, que es idempotente.
 * - No se restaura solo al arrancar: en iOS restaurar puede pedir la
 *   contraseña del ID de Apple, así que lo lanza el usuario desde
 *   Ajustes o el paywall con «Restaurar compras».
 *
 * Limitación conocida (v1, igual que en Android se confía en Google
 * Play): no hay validación del recibo en el servidor; el estado Premium
 * es el que entrega StoreKit en este dispositivo.
 */
private class ComprasStoreKit(
    private val iaStore: IaStore,
    private val ambito: CoroutineScope,
    private val alAviso: (String) -> Unit
) : NSObject(), GestorCompras,
    SKPaymentTransactionObserverProtocol,
    SKProductsRequestDelegateProtocol {

    /** Productos ya devueltos por la App Store, listos para pagar. */
    private val productos = mutableMapOf<String, SKProduct>()

    /**
     * Peticiones de productos en curso. StoreKit no retiene a su
     * delegado, así que hay que mantenerlas vivas hasta que respondan
     * (mismo cuidado que con el delegado de PHPicker en Plataforma.ios).
     */
    private val peticiones = mutableListOf<SKProductsRequest>()

    private var iniciado = false

    /** Producto cuyo pago se pidió antes de tenerlo cargado. */
    private var compraPendiente: String? = null

    override fun iniciar() {
        if (iniciado) return
        iniciado = true
        SKPaymentQueue.defaultQueue().addTransactionObserver(this)
        cargarProductos()
    }

    private fun cargarProductos() {
        val peticion = SKProductsRequest(productIdentifiers = ProductosTienda.TODOS)
        peticion.delegate = this
        peticiones.add(peticion)
        peticion.start()
    }

    override fun comprar(producto: String) {
        if (!SKPaymentQueue.canMakePayments()) {
            alAviso("Las compras están desactivadas en este dispositivo.")
            return
        }
        val skProducto = productos[producto]
        if (skProducto == null) {
            // Aún no han llegado los productos de la tienda: se piden y,
            // cuando respondan, se abre el pago de este producto.
            compraPendiente = producto
            cargarProductos()
            return
        }
        SKPaymentQueue.defaultQueue().addPayment(
            SKPayment.paymentWithProduct(skProducto)
        )
    }

    override fun restaurar() {
        SKPaymentQueue.defaultQueue().restoreCompletedTransactions()
    }

    // ------------------------------------------------ SKProductsRequest

    override fun productsRequest(
        request: SKProductsRequest,
        didReceiveResponse: SKProductsResponse
    ) {
        didReceiveResponse.products.forEach { elemento ->
            val producto = elemento as? SKProduct ?: return@forEach
            producto.productIdentifier?.let { id ->
                productos[id] = producto
            }
        }
        peticiones.remove(request)
        val pendiente = compraPendiente ?: return
        compraPendiente = null
        val skProducto = productos[pendiente]
        if (skProducto != null && SKPaymentQueue.canMakePayments()) {
            SKPaymentQueue.defaultQueue().addPayment(
                SKPayment.paymentWithProduct(skProducto)
            )
        } else if (skProducto == null) {
            alAviso("Ese producto no está disponible ahora mismo.")
        }
    }

    override fun requestDidFinish(request: SKRequest) {
        (request as? SKProductsRequest)?.let { peticiones.remove(it) }
    }

    override fun request(request: SKRequest, didFailWithError: NSError) {
        (request as? SKProductsRequest)?.let { peticiones.remove(it) }
        compraPendiente = null
    }

    // --------------------------------------- SKPaymentTransactionObserver

    override fun paymentQueue(queue: SKPaymentQueue, updatedTransactions: List<*>) {
        updatedTransactions.forEach { elemento ->
            val transaccion = elemento as? SKPaymentTransaction ?: return@forEach
            when (transaccion.transactionState) {
                SKPaymentTransactionStatePurchased -> {
                    aplicarCompra(transaccion, esRestaurada = false)
                    queue.finishTransaction(transaccion)
                }
                SKPaymentTransactionStateRestored -> {
                    aplicarCompra(transaccion, esRestaurada = true)
                    queue.finishTransaction(transaccion)
                }
                SKPaymentTransactionStateFailed -> {
                    // Apple ya enseña su propio mensaje de error o de
                    // cancelación; aquí solo se cierra la transacción.
                    queue.finishTransaction(transaccion)
                }
                else -> Unit // Purchasing / Deferred: se espera al final.
            }
        }
    }

    override fun paymentQueue(
        queue: SKPaymentQueue,
        restoreCompletedTransactionsFailedWithError: NSError
    ) {
        // Sin aviso: un fallo de red al restaurar no debe asustar.
    }

    override fun paymentQueueRestoreCompletedTransactionsFinished(queue: SKPaymentQueue) {
        // Nada: cada compra restaurada ya llegó por updatedTransactions.
    }

    /**
     * Aplica una compra ya pagada sobre el saldo local de [IaStore].
     * Los packs solo se suman en la compra original (no al restaurar,
     * para no duplicar); Premium se aplica siempre (es idempotente).
     */
    private fun aplicarCompra(transaccion: SKPaymentTransaction, esRestaurada: Boolean) {
        val producto = transaccion.payment.productIdentifier ?: return
        when {
            producto == ProductosTienda.PREMIUM -> {
                ambito.launch {
                    iaStore.aplicarPremium(true)
                    if (!esRestaurada) {
                        alAviso("Premium activado: tienes 60 pruebas al mes.")
                    }
                }
            }
            ProductosTienda.pruebasDePack(producto) > 0 && !esRestaurada -> {
                val cantidad = ProductosTienda.pruebasDePack(producto)
                ambito.launch {
                    iaStore.sumarPruebasCompradas(cantidad)
                    alAviso("Pack aplicado: +$cantidad pruebas.")
                }
            }
        }
    }
}

@Composable
actual fun rememberGestorCompras(
    iaStore: IaStore,
    alAviso: (String) -> Unit
): GestorCompras {
    val ambito = rememberCoroutineScope()
    val avisoActual = rememberUpdatedState(alAviso)
    // El gestor se crea una sola vez por IaStore y la composición lo
    // retiene toda la vida de la app (StoreKit no retiene a su
    // observador: si se soltara, dejarían de llegar las compras).
    val gestor = remember(iaStore) {
        ComprasStoreKit(iaStore, ambito) { mensaje -> avisoActual.value(mensaje) }
    }
    LaunchedEffect(gestor) { gestor.iniciar() }
    return gestor
}
