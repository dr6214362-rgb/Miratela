package com.dieguito.miratela

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import okio.FileSystem
import okio.Path.Companion.toPath

/**
 * Todo lo que depende de la plataforma, en un solo sitio (expect/actual).
 * El resto de la app (pantallas, catálogo, pasaporte, IA) es código común
 * idéntico en Android e iOS.
 *
 * - Android: Photo Picker, MediaStore, Bitmap, Context de la app.
 * - iOS: PHPicker, PHPhotoLibrary, UIImage, documentos de la app.
 */

/** Carpeta privada de la app donde se guardan las fotos de «Mi yo». */
expect fun directorioArchivos(): String

/**
 * Ruta completa del archivo de un DataStore de preferencias.
 * En Android reproduce la ruta del delegado clásico
 * (filesDir/datastore/<nombre>.preferences_pb) para no perder los datos
 * que la app publicada ya tenía guardados.
 */
expect fun rutaArchivoDataStore(nombre: String): String

/** Crea un DataStore de preferencias multiplataforma con ese nombre. */
fun crearDataStore(nombre: String): DataStore<Preferences> =
    PreferenceDataStoreFactory.createWithPath(
        produceFile = { rutaArchivoDataStore(nombre).toPath() }
    )

/** Lee un archivo local como bytes; null si no existe o falla. */
fun leerBytesArchivo(ruta: String): ByteArray? = try {
    if (ruta.isBlank()) null
    else FileSystem.SYSTEM.read(ruta.toPath()) { readByteArray() }
} catch (_: Exception) {
    null
}

/**
 * Selector de UNA foto de la galería del sistema (Photo Picker en Android,
 * PHPicker en iOS). Devuelve la función que lo abre; al elegir, llama a
 * [alElegir] con los bytes de la imagen (null si se cancela). Nunca se
 * guarda el URI temporal: la app copia los bytes a su archivo interno.
 */
@Composable
expect fun rememberSelectorFoto(alElegir: (ByteArray?) -> Unit): () -> Unit

/** Devuelve la función para abrir un enlace en el navegador del sistema. */
@Composable
expect fun rememberAbrirEnlace(): (String) -> Unit

/**
 * Prepara la foto de la persona para FASHN a partir de sus bytes: aplica
 * la rotación elegida, limita el lado mayor a 1296 px y comprime en JPEG.
 * Lanza Exception con mensaje listo para mostrar si no se puede.
 */
expect fun prepararFotoPersona(bytesOriginales: ByteArray, rotacion: Int): ByteArray

/** Decodifica unos bytes de imagen (JPEG/PNG) a ImageBitmap; null si no se puede. */
expect fun ByteArray.aImageBitmap(): ImageBitmap?

/**
 * Guarda la composición capturada en [capa] (foto + prenda) como PNG en
 * la galería del móvil (MediaStore en Android, Fotos en iOS) y devuelve
 * un texto listo para mostrar diciendo dónde quedó.
 */
expect suspend fun guardarPrueba(capa: GraphicsLayer): String
