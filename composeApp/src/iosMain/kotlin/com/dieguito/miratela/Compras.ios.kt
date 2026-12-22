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
import platform.StoreKit.SKPaymentTransactionState
import platform.StoreKit.SKPaymentTransactionObserverProtocol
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
 * La lógica vive en [ComprasStoreKit] (clase Kotlin normal) y los
 * callbacks de Apple en [DelegadoStoreKit] (NSObject): Kotlin/Native no
 * permite mezclar en una misma clase supertipos Kotlin y de Objective-C
 * («Mixing Kotlin and Objective-C supertypes is not supported»).
 *
 * Limitación conocida (v1, igual que en Android se confía en Google
 * Play): no hay validación del recibo en el servidor; el estado Premium
 * es el que entrega StoreKit en este dispositivo.
 */
private class ComprasStoreKit(
    private val iaStore: IaStore,
    private val ambito: CoroutineScope,
    private val alAviso: (String) -> Unit
) : GestorCompras {

    /** Productos ya devueltos por la App Store, listos para pagar. */
    private val productos = mutableMapOf<String, SKProduct>()

    /**
     * Peticiones de productos en curso. StoreKit no retiene a su
     * delegado, así que hay que mantenerlas vivas hasta que respondan
     * (mismo cuidado que con el delegado de PHPicker en Plataforma.ios).
     */
    private val peticiones = mutableListOf<SKProductsRequest>()

    /**
     * Delegado de StoreKit retenido por el gestor: StoreKit tampoco
     * retiene al observador de la cola de pagos.
     */
    private val delegado = DelegadoStoreKit(this)

    private var iniciado = false

    /** Producto cuyo pago se pidió antes de tenerlo cargado. */
    private var compraPendiente: String? = null

    override fun iniciar() {
        if (iniciado) return
        iniciado = true
        SKPaymentQueue.defaultQueue().addTransactionObserver(delegado)
        cargarProductos()
    }

    private fun cargarProductos() {
        val peticion = SKProductsRequest(productIdentifiers = ProductosTienda.TODOS)
        peticion.delegate = delegado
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

    // ------------------------------------- Respuestas de DelegadoStoreKit

    /** Llega la respuesta de productos de la App Store. */
    internal fun alRecibirProductos(
        request: SKProductsRequest,
        respuesta: SKProductsResponse
    ) {
        respuesta.products.forEach { elemento ->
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

    /** Una petición de productos terminó (bien o ya respondida). */
    internal fun alTerminarPeticion(request: SKRequest) {
        (request as? SKProductsRequest)?.let { peticiones.remove(it) }
    }

    /** Una petición de productos falló: se descarta la compra en espera. */
    internal fun alFallarPeticion(request: SKRequest) {
        (request as? SKProductsRequest)?.let { peticiones.remove(it) }
        compraPendiente = null
    }

    /** Llegan transacciones nuevas o actualizadas de la cola de pagos. */
    internal fun alActualizarTransacciones(
        queue: SKPaymentQueue,
        transacciones: List<*>
    ) {
        transacciones.forEach { elemento ->
            val transaccion = elemento as? SKPaymentTransaction ?: return@forEach
            when (transaccion.transactionState) {
                SKPaymentTransactionState.SKPaymentTransactionStatePurchased -> {
                    aplicarCompra(transaccion, esRestaurada = false)
                    queue.finishTransaction(transaccion)
                }
                SKPaymentTransactionState.SKPaymentTransactionStateRestored -> {
                    aplicarCompra(transaccion, esRestaurada = true)
                    queue.finishTransaction(transaccion)
                }
                SKPaymentTransactionState.SKPaymentTransactionStateFailed -> {
                    // Apple ya enseña su propio mensaje de error o de
                    // cancelación; aquí solo se cierra la transacción.
                    queue.finishTransaction(transaccion)
                }
                else -> Unit // Purchasing / Deferred: se espera al final.
            }
        }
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

/**
 * Delegado de StoreKit: solo traduce los callbacks de Apple a llamadas
 * de [ComprasStoreKit]. Vive en su propia clase NSObject porque
 * Kotlin/Native no permite que una clase herede a la vez de tipos
 * Kotlin (la interfaz GestorCompras) y de tipos Objective-C.
 */
private class DelegadoStoreKit(
    private val gestor: ComprasStoreKit
) : NSObject(),
    SKPaymentTransactionObserverProtocol,
    SKProductsRequestDelegateProtocol {

    override fun productsRequest(
        request: SKProductsRequest,
        didReceiveResponse: SKProductsResponse
    ) {
        gestor.alRecibirProductos(request, didReceiveResponse)
    }

    override fun requestDidFinish(request: SKRequest) {
        gestor.alTerminarPeticion(request)
    }

    override fun request(request: SKRequest, didFailWithError: NSError) {
        gestor.alFallarPeticion(request)
    }

    override fun paymentQueue(queue: SKPaymentQueue, updatedTransactions: List<*>) {
        gestor.alActualizarTransacciones(queue, updatedTransactions)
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
