@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.dieguito.miratela

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jetbrains.skia.EncodedImageFormat
import platform.CoreGraphics.CGContextRotateCTM
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSMutableData
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.appendBytes
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHPhotoLibrary
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIGraphicsImageRenderer
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.darwin.NSObject
import platform.posix.memcpy

actual fun directorioArchivos(): String =
    NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        .firstOrNull() as? String ?: ""

actual fun rutaArchivoDataStore(nombre: String): String =
    "${directorioArchivos()}/$nombre.preferences_pb"

actual fun crearClienteHttp(): HttpClient = HttpClient(Darwin) {
    configurarMiratela()
}

// ---------------------------------------------------------------- NSData

@OptIn(ExperimentalForeignApi::class)
private fun ByteArray.aNSData(): NSData {
    if (isEmpty()) return NSData()
    val datos = NSMutableData()
    usePinned { pinned ->
        datos.appendBytes(pinned.addressOf(0), size.toULong())
    }
    return datos
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.aByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    val origen = bytes ?: return ByteArray(0)
    val result = ByteArray(size)
    result.usePinned { pinned ->
        memcpy(pinned.addressOf(0), origen, size.toULong())
    }
    return result
}

// ------------------------------------------------------- Selector de fotos

/**
 * Delegado de PHPicker. OJO: PHPickerViewController guarda su delegado
 * como débil, así que la composición lo retiene (ver rememberSelectorFoto)
 * mientras el selector está abierto.
 */
private class SelectorFotoDelegate(
    private val alElegir: (ByteArray?) -> Unit
) : NSObject(), PHPickerViewControllerDelegateProtocol {

    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val proveedor = (didFinishPicking.firstOrNull() as? PHPickerResult)?.itemProvider
        if (proveedor == null) {
            alElegir(null)
            return
        }
        proveedor.loadDataRepresentationForTypeIdentifier(UTTypeImage.identifier) { datos, _ ->
            alElegir(datos?.aByteArray())
        }
    }
}

@Composable
actual fun rememberSelectorFoto(alElegir: (ByteArray?) -> Unit): () -> Unit {
    val callback = rememberUpdatedState(alElegir)
    // Retenedor del delegado (PHPicker lo referencia en débil).
    val retenedor = remember { mutableListOf<Any>() }
    return remember {
        {
            val delegado = SelectorFotoDelegate { bytes -> callback.value(bytes) }
            retenedor.clear()
            retenedor.add(delegado)
            val configuracion = PHPickerConfiguration().apply {
                filter = PHPickerFilter.imagesFilter()
                selectionLimit = 1
            }
            val selector = PHPickerViewController(configuration = configuracion)
            selector.delegate = delegado
            UIApplication.sharedApplication.keyWindow?.rootViewController
                ?.presentViewController(selector, animated = true, completion = null)
        }
    }
}

@Composable
actual fun rememberAbrirEnlace(): (String) -> Unit {
    return remember {
        { url: String ->
            val nsUrl = NSURL.URLWithString(url)
            if (nsUrl != null) {
                UIApplication.sharedApplication.openURL(
                    nsUrl,
                    options = emptyMap<Any?, Any>(),
                    completionHandler = null
                )
            }
        }
    }
}

// ------------------------------------------------- Preparación foto FASHN

/**
 * Preparación de la foto para FASHN con UIKit: rotación elegida, lado
 * mayor máximo 1296 px y JPEG calidad 0,88 (igual que la versión Android
 * con Bitmap). El sentido de giro se aplica con el contexto de UIKit;
 * si en la primera prueba se viera al revés, la propia app permite
 * corregirlo con «Girar foto» (ver LEEME.md).
 */
actual fun prepararFotoPersona(bytesOriginales: ByteArray, rotacion: Int): ByteArray {
    var imagen = UIImage.imageWithData(bytesOriginales.aNSData())
        ?: throw IaException("No se pudo leer tu foto de frente.")

    val rot = ((rotacion % 360) + 360) % 360
    if (rot != 0) {
        imagen = imagen.rotada(rot)
    }
    val ladoMayor = maxOf(
        imagen.size.useContents { width },
        imagen.size.useContents { height }
    )
    if (ladoMayor > 1296.0) {
        imagen = imagen.escalada(1296.0 / ladoMayor)
    }
    val jpeg = UIImageJPEGRepresentation(imagen, 0.88)
        ?: throw IaException("No se pudo preparar tu foto de frente.")
    return jpeg.aByteArray()
}

private fun UIImage.rotada(grados: Int): UIImage {
    val ancho = size.useContents { width }
    val alto = size.useContents { height }
    val intercambia = grados % 180 != 0
    val nuevoAncho = if (intercambia) alto else ancho
    val nuevoAlto = if (intercambia) ancho else alto
    val renderer = UIGraphicsImageRenderer(size = CGSizeMake(nuevoAncho, nuevoAlto))
    return renderer.imageWithActions { contextoRenderer ->
        val contexto = contextoRenderer?.CGContext
        if (contexto != null) {
            CGContextTranslateCTM(contexto, nuevoAncho / 2, nuevoAlto / 2)
            CGContextRotateCTM(contexto, grados * PI / 180.0)
            drawInRect(CGRectMake(-ancho / 2, -alto / 2, ancho, alto))
        }
    }
}

private fun UIImage.escalada(escala: Double): UIImage {
    val ancho = size.useContents { width } * escala
    val alto = size.useContents { height } * escala
    val renderer = UIGraphicsImageRenderer(size = CGSizeMake(ancho, alto))
    return renderer.imageWithActions { _ ->
        drawInRect(CGRectMake(0.0, 0.0, ancho, alto))
    }
}

actual fun ByteArray.aImageBitmap(): ImageBitmap? = try {
    org.jetbrains.skia.Image.makeFromEncoded(this).toComposeImageBitmap()
} catch (_: Exception) {
    null
}

// --------------------------------------------------------- Guardar prueba

/**
 * Guarda la composición (foto + prenda) como PNG en la fototeca de iOS
 * (álbum general; PHPhotoLibrary pide permiso de «solo añadir», declarado
 * en el Info.plist). Devuelve el mismo tipo de mensaje que en Android.
 */
actual suspend fun guardarPrueba(capa: GraphicsLayer): String {
    val bitmap = capa.toImageBitmap()
    val datosSkia = org.jetbrains.skia.Image.makeFromBitmap(bitmap.asSkiaBitmap())
        .encodeToData(EncodedImageFormat.PNG)
        ?: return "No se pudo guardar la prueba."
    val uiImagen = UIImage.imageWithData(datosSkia.bytes.aNSData())
        ?: return "No se pudo guardar la prueba."
    return suspendCancellableCoroutine { cont ->
        PHPhotoLibrary.sharedPhotoLibrary().performChanges(
            changeBlock = {
                PHAssetChangeRequest.creationRequestForAssetFromImage(uiImagen)
            },
            completionHandler = { exito, _ ->
                if (cont.isActive) {
                    cont.resume(
                        if (exito) {
                            "Prueba guardada en tu galería de Fotos."
                        } else {
                            "No se pudo guardar la prueba."
                        }
                    )
                }
            }
        )
    }
}
