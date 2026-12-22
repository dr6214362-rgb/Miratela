package com.dieguito.miratela

import androidx.compose.ui.graphics.ImageBitmap
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.dieguito.miratela.resources.Res
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.jetbrains.compose.resources.ExperimentalResourceApi

/** Número de pruebas con IA que trae gratis cada instalación del prototipo. */
const val PRUEBAS_IA_GRATIS_INICIALES = 5

/** Pruebas al mes que incluye la suscripción Premium. */
const val PRUEBAS_PREMIUM_MES = 60

/** Servidor de IA de Miratela (Cloud Function tryOn). Viene fijo en la app:
 * el usuario no tiene que pegar ninguna URL. */
const val URL_SERVIDOR_IA =
    "https://us-central1-miratela-7442e.cloudfunctions.net/tryOnGenlook"

/** Cliente HTTP de la plataforma (OkHttp en Android, Darwin en iOS). */
expect fun crearClienteHttp(): HttpClient

/** Configuración común del cliente: JSON y tiempos de espera generosos. */
internal fun HttpClientConfig<*>.configurarMiratela() {
    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true })
    }
    install(HttpTimeout) {
        connectTimeoutMillis = 15_000
        // El servidor espera a FASHN; damos margen de sobra a la respuesta.
        socketTimeoutMillis = 180_000
        requestTimeoutMillis = 195_000
    }
}

private val clienteHttp: HttpClient by lazy { crearClienteHttp() }

/** Configuración local de la prueba realista con FASHN (v7). */
data class IaConfig(
    /** URL completa de la Cloud Function `tryOn`; por defecto, la de Miratela. */
    val servidorUrl: String = URL_SERVIDOR_IA,
    /** Pruebas de IA restantes en ESTA instalación. */
    val pruebasGratisRestantes: Int = PRUEBAS_IA_GRATIS_INICIALES,
    /** Pruebas compradas con packs y aún no usadas (no caducan). */
    val pruebasCompradas: Int = 0,
    /** True si la suscripción Premium está activa. */
    val premiumActivo: Boolean = false,
    /** Pruebas del cupo Premium que quedan en el mes en curso. */
    val pruebasPremiumRestantes: Int = 0
) {
    /** Total de pruebas que el usuario puede hacer ahora mismo. */
    val pruebasDisponibles: Int
        get() = pruebasGratisRestantes + pruebasCompradas +
            if (premiumActivo) pruebasPremiumRestantes else 0
}

/**
 * Guarda solo la URL del servidor y el contador local de pruebas.
 * La clave de FASHN nunca llega a la app: vive como secreto en Firebase.
 */
class IaStore {

    private object Keys {
        val SERVIDOR_URL = stringPreferencesKey("servidor_ia_url")
        val PRUEBAS_RESTANTES = intPreferencesKey("pruebas_ia_restantes")
        val PRUEBAS_COMPRADAS = intPreferencesKey("pruebas_compradas")
        val PREMIUM_ACTIVO = booleanPreferencesKey("premium_activo")
        val PREMIUM_MES = stringPreferencesKey("premium_mes")
        val PRUEBAS_PREMIUM = intPreferencesKey("pruebas_premium_restantes")
    }

    /** Mes en curso como «aaaa-mm»: el cupo Premium se renueva al cambiar. */
    private fun mesActual(): String {
        val ahora = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        return "${ahora.year}-${ahora.monthNumber.toString().padStart(2, '0')}"
    }

    val config: Flow<IaConfig> = dataStore.data.map { prefs ->
        val premium = prefs[Keys.PREMIUM_ACTIVO] ?: false
        // Al cambiar de mes, el cupo Premium se renueva entero.
        val premiumRestantes = when {
            !premium -> 0
            prefs[Keys.PREMIUM_MES] != mesActual() -> PRUEBAS_PREMIUM_MES
            else -> (prefs[Keys.PRUEBAS_PREMIUM] ?: PRUEBAS_PREMIUM_MES)
                .coerceAtLeast(0)
        }
        IaConfig(
            servidorUrl = prefs[Keys.SERVIDOR_URL]?.takeIf { it.isNotBlank() } ?: URL_SERVIDOR_IA,
            pruebasGratisRestantes =
                (prefs[Keys.PRUEBAS_RESTANTES] ?: PRUEBAS_IA_GRATIS_INICIALES)
                    .coerceAtLeast(0),
            pruebasCompradas = (prefs[Keys.PRUEBAS_COMPRADAS] ?: 0)
                .coerceAtLeast(0),
            premiumActivo = premium,
            pruebasPremiumRestantes = premiumRestantes
        )
    }

    suspend fun guardarServidorUrl(url: String) {
        dataStore.edit { it[Keys.SERVIDOR_URL] = url.trim() }
    }

    /**
     * Descuenta una prueba solo si quedaba alguna, en este orden: gratis,
     * cupo Premium del mes y pruebas compradas. Devuelve true si se pudo
     * descontar. La interfaz llama a esto únicamente cuando el servidor ya
     * ha devuelto una imagen buena, para no gastar una prueba por un error.
     */
    suspend fun consumirPruebaSiQueda(): Boolean {
        var consumida = false
        dataStore.edit { prefs ->
            val gratis = prefs[Keys.PRUEBAS_RESTANTES]
                ?: PRUEBAS_IA_GRATIS_INICIALES
            val premium = prefs[Keys.PREMIUM_ACTIVO] ?: false
            val mes = mesActual()
            val premiumRestantes = when {
                !premium -> 0
                prefs[Keys.PREMIUM_MES] != mes -> PRUEBAS_PREMIUM_MES
                else -> prefs[Keys.PRUEBAS_PREMIUM] ?: PRUEBAS_PREMIUM_MES
            }
            val compradas = prefs[Keys.PRUEBAS_COMPRADAS] ?: 0
            when {
                gratis > 0 -> {
                    prefs[Keys.PRUEBAS_RESTANTES] = gratis - 1
                    consumida = true
                }
                premiumRestantes > 0 -> {
                    prefs[Keys.PREMIUM_MES] = mes
                    prefs[Keys.PRUEBAS_PREMIUM] = premiumRestantes - 1
                    consumida = true
                }
                compradas > 0 -> {
                    prefs[Keys.PRUEBAS_COMPRADAS] = compradas - 1
                    consumida = true
                }
            }
        }
        return consumida
    }

    /** Suma las pruebas de un pack comprado (10 o 40). */
    suspend fun sumarPruebasCompradas(cantidad: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.PRUEBAS_COMPRADAS] =
                (prefs[Keys.PRUEBAS_COMPRADAS] ?: 0) + cantidad
        }
    }

    /**
     * Marca si la suscripción Premium está activa según la tienda
     * (Google Play en Android, App Store en iOS). Al activarse (o al
     * cambiar de mes) el cupo vuelve a 60.
     */
    suspend fun aplicarPremium(activo: Boolean) {
        dataStore.edit { prefs ->
            val estabaActivo = prefs[Keys.PREMIUM_ACTIVO] ?: false
            prefs[Keys.PREMIUM_ACTIVO] = activo
            if (activo && (!estabaActivo || prefs[Keys.PREMIUM_MES] != mesActual())) {
                prefs[Keys.PREMIUM_MES] = mesActual()
                prefs[Keys.PRUEBAS_PREMIUM] = PRUEBAS_PREMIUM_MES
            }
            if (!activo) {
                prefs[Keys.PRUEBAS_PREMIUM] = 0
            }
        }
    }

    private companion object {
        // Un solo DataStore por archivo en toda la app (regla de DataStore).
        val dataStore = crearDataStore("miratela_ia")
    }
}

class IaException(message: String) : Exception(message)

/**
 * Asset de cada prenda del catálogo, con el mismo nombre para todas:
 * desde la v8, seis prendas llevan una foto de producto realista
 * (ver [idsConFotoReal] en Catalogo.kt) y el resto un dibujo sencillo
 * con su color y tipo. Es esta imagen la que se manda a FASHN.
 * En el proyecto multiplataforma los assets viven como recursos Compose
 * en composeResources/files/prendas/.
 */
fun rutaAssetPrenda(prenda: Prenda): String =
    "prendas/prenda-" + prenda.id.toString().padStart(2, '0') + ".png"

/** Categoría que entiende la API tryon-v1.6 de FASHN. */
fun categoriaFashn(prenda: Prenda): String = when (prenda.tipo) {
    TipoPrenda.PANTALON -> "bottoms"
    TipoPrenda.ARRIBA -> "tops"
    TipoPrenda.COMPLETA -> "one-pieces"
}

/**
 * Manda la foto de frente y el asset de la prenda a la Cloud Function
 * configurada en Ajustes. La función es la única que conoce la clave de
 * FASHN. Se usa Ktor (multiplataforma) en vez de HttpURLConnection, que
 * solo existía en Android.
 */
@OptIn(ExperimentalEncodingApi::class, ExperimentalResourceApi::class)
suspend fun pedirPruebaIa(
    servidorUrl: String,
    perfil: Perfil,
    prenda: Prenda
): ImageBitmap = withContext(Dispatchers.Default) {
    val urlTexto = servidorUrl.trim()
    if (urlTexto.isBlank()) {
        throw IaException("Falta configurar el servidor: pega su URL en Ajustes.")
    }
    if (!urlTexto.startsWith("https://", ignoreCase = true)) {
        throw IaException("La URL del servidor debe empezar por https://")
    }

    // Prepara la foto de frente para FASHN: aplica la rotación elegida en
    // «Mi yo», limita el lado mayor a 1296 px y la comprime en JPEG
    // (la preparación en sí es de plataforma: Bitmap / UIImage).
    val bytesFoto = leerBytesArchivo(perfil.fotoFrente)
        ?: throw IaException("Primero guarda tu foto de frente en «Mi yo».")
    val fotoPersona = try {
        prepararFotoPersona(bytesFoto, perfil.rotacionFoto)
    } catch (e: IaException) {
        throw e
    } catch (_: Exception) {
        throw IaException("No se pudo leer tu foto de frente.")
    }

    val fotoPrenda = try {
        Res.readBytes("files/${rutaAssetPrenda(prenda)}")
    } catch (_: Exception) {
        throw IaException("No se encontró la imagen de ejemplo de esta prenda.")
    }

    val cuerpo = buildJsonObject {
        put("personImageBase64", Base64.encode(fotoPersona))
        put("personImageMimeType", "image/jpeg")
        put("garmentImageBase64", Base64.encode(fotoPrenda))
        put("garmentImageMimeType", "image/png")
        put("category", categoriaFashn(prenda))
    }.toString()

    try {
        val respuesta = clienteHttp.post(urlTexto) {
            contentType(ContentType.Application.Json)
            setBody(cuerpo)
        }
        val codigo = respuesta.status.value
        val texto = try {
            respuesta.bodyAsText()
        } catch (_: Exception) {
            ""
        }

        val json = try {
            Json.parseToJsonElement(texto).jsonObject
        } catch (_: Exception) {
            null
        }

        if (codigo !in 200..299) {
            val detalle = json?.get("error")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            throw IaException(
                detalle ?: "El servidor respondió con un error ($codigo). Revisa la URL de Ajustes."
            )
        }

        val base64 = listOf("resultImageBase64", "imageBase64", "outputBase64")
            .firstNotNullOfOrNull { clave ->
                json?.get(clave)?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            }
            ?: throw IaException("El servidor no devolvió la imagen de la prueba.")

        val limpio = base64.substringAfter(",", base64).trim()
        val bytes = try {
            Base64.decode(limpio)
        } catch (_: Exception) {
            throw IaException("La imagen que devolvió el servidor no se pudo leer.")
        }
        bytes.aImageBitmap()
            ?: throw IaException("La imagen que devolvió el servidor no se pudo abrir.")
    } catch (e: IaException) {
        throw e
    } catch (e: Exception) {
        throw IaException("No se pudo conectar con el servidor. Revisa internet y la URL de Ajustes.")
    }
}

/**
 * Manda un comentario del usuario al servidor de Miratela (función
 * «feedback», hermana de «tryOn»): es el mecanismo de comentarios dentro
 * de la app, sin salir de ella. Devuelve true si el servidor lo guardó.
 */
suspend fun enviarFeedback(servidorUrl: String, mensaje: String): Boolean =
    withContext(Dispatchers.Default) {
        val base = servidorUrl.trim()
        if (!base.startsWith("https://", ignoreCase = true)) return@withContext false
        val raiz = when {
            base.endsWith("/tryOnGenlook") -> base.removeSuffix("/tryOnGenlook")
            base.endsWith("/tryOnGenlook/") -> base.removeSuffix("/tryOnGenlook/")
            base.endsWith("/tryOn") -> base.removeSuffix("/tryOn")
            base.endsWith("/tryOn/") -> base.removeSuffix("/tryOn/")
            else -> return@withContext false
        }
        val urlFeedback = raiz + "/feedback"
        val cuerpo = buildJsonObject {
            put("message", mensaje.trim())
        }.toString()
        try {
            val respuesta = clienteHttp.post(urlFeedback) {
                contentType(ContentType.Application.Json)
                setBody(cuerpo)
            }
            respuesta.status.value in 200..299
        } catch (_: Exception) {
            false
        }
    }
