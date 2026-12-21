package com.dieguito.miratela

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalContext
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Contexto de aplicación, fijado por MainActivity al arrancar. */
object ContextoApp {
    lateinit var appContext: Context
}

actual fun directorioArchivos(): String = ContextoApp.appContext.filesDir.absolutePath

actual fun rutaArchivoDataStore(nombre: String): String =
    File(ContextoApp.appContext.filesDir, "datastore/$nombre.preferences_pb").absolutePath

actual fun crearClienteHttp(): HttpClient = HttpClient(OkHttp) {
    configurarMiratela()
}

@Composable
actual fun rememberSelectorFoto(alElegir: (ByteArray?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lanzador = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) {
            alElegir(null)
        } else {
            // Se leen los bytes aquí: el URI del Photo Picker es temporal
            // y la app solo guarda su copia interna (como en la v3+).
            scope.launch(Dispatchers.IO) {
                val bytes = try {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } catch (_: Exception) {
                    null
                }
                alElegir(bytes)
            }
        }
    }
    return remember {
        {
            lanzador.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    }
}

@Composable
actual fun rememberAbrirEnlace(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { url: String ->
            try {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
                // Sin navegador disponible: se ignora, como hacía la app.
            }
        }
    }
}

/**
 * Preparación de la foto para FASHN: el mismo código Bitmap de la app
 * Android original (rotación, lado mayor 1296 px, JPEG calidad 88).
 */
actual fun prepararFotoPersona(bytesOriginales: ByteArray, rotacion: Int): ByteArray {
    var bitmap = BitmapFactory.decodeByteArray(bytesOriginales, 0, bytesOriginales.size)
        ?: throw IaException("No se pudo leer tu foto de frente.")

    val rot = ((rotacion % 360) + 360) % 360
    if (rot != 0) {
        val matriz = Matrix().apply { postRotate(rot.toFloat()) }
        val girada = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matriz, true)
        if (girada !== bitmap) {
            bitmap.recycle()
            bitmap = girada
        }
    }

    val ladoMayor = maxOf(bitmap.width, bitmap.height)
    if (ladoMayor > 1296) {
        val escala = 1296f / ladoMayor.toFloat()
        val reducida = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * escala).toInt().coerceAtLeast(1),
            (bitmap.height * escala).toInt().coerceAtLeast(1),
            true
        )
        if (reducida !== bitmap) {
            bitmap.recycle()
            bitmap = reducida
        }
    }

    return ByteArrayOutputStream().use { salida ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 88, salida)
        bitmap.recycle()
        salida.toByteArray()
    }
}

actual fun ByteArray.aImageBitmap(): ImageBitmap? =
    BitmapFactory.decodeByteArray(this, 0, size)?.asImageBitmap()

/**
 * Guarda la foto de la prueba (foto + prenda) como PNG.
 * - Android 10 o superior: en la galería, álbum «Miratela» (MediaStore).
 * - Android 9 o inferior: en la carpeta de imágenes de la app y se avisa al
 *   sistema para que también aparezca en la galería.
 * Es el mismo código de la app original, recibiendo la capa gráfica en
 * vez del Bitmap ya extraído.
 */
actual suspend fun guardarPrueba(capa: GraphicsLayer): String {
    val bitmap = capa.toImageBitmap().asAndroidBitmap()
    val context = ContextoApp.appContext
    return withContext(Dispatchers.IO) {
        val nombre = "miratela-prueba-${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val valores = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, nombre)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/Miratela"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valores)
            if (uri == null) {
                "No se pudo guardar la prueba."
            } else {
                resolver.openOutputStream(uri)?.use { salida ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, salida)
                }
                valores.clear()
                valores.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, valores, null, null)
                "Prueba guardada en tu galería, álbum «Miratela»."
            }
        } else {
            val carpeta = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "Miratela"
            ).apply { mkdirs() }
            val archivo = File(carpeta, nombre)
            archivo.outputStream().use { salida ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, salida)
            }
            MediaScannerConnection.scanFile(
                context, arrayOf(archivo.absolutePath), arrayOf("image/png"), null
            )
            "Prueba guardada en ${archivo.absolutePath} y visible en tu galería."
        }
    }
}
