package com.dieguito.miratela

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath

/**
 * Las tres vistas de «Mi yo» (v6): de frente, de lado y de espaldas.
 * Cada una se guarda como copia interna propia, con el mismo sistema de
 * la v3 (nunca se persiste el URI temporal del selector de fotos).
 */
enum class VistaFoto(val etiqueta: String, val nombreArchivo: String) {
    FRENTE("De frente", "foto-frente.jpg"),
    LADO("De lado", "foto-lado.jpg"),
    ESPALDAS("De espaldas", "foto-espaldas.jpg")
}

data class Perfil(
    /** Ruta absoluta de la copia interna de la foto de frente. */
    val fotoFrente: String = "",
    /** Ruta absoluta de la copia interna de la foto de lado. */
    val fotoLado: String = "",
    /** Ruta absoluta de la copia interna de la foto de espaldas. */
    val fotoEspaldas: String = "",
    /** Rotación aplicada al mostrar las tres fotos: 0, 90, 180 o 270 grados. */
    val rotacionFoto: Int = 0,
    val altura: String = "",
    val peso: String = "",
    val tallaPantalon: String = "",
    val tallaArriba: String = "",
    val pendientes: Int = 0,
    /** Una línea por pendiente guardado, separadas por saltos de línea. */
    val pendientesDetalle: String = "",
    /**
     * Contador que sube cada vez que se guarda o borra una foto. La
     * interfaz lo usa para recargar la imagen aunque la ruta no cambie
     * (la foto nueva sobrescribe el mismo archivo de su vista).
     */
    val fotosVersion: Long = 0
) {
    /** Ruta de la foto de la vista pedida ("" si esa vista aún no tiene foto). */
    fun fotoDe(vista: VistaFoto): String = when (vista) {
        VistaFoto.FRENTE -> fotoFrente
        VistaFoto.LADO -> fotoLado
        VistaFoto.ESPALDAS -> fotoEspaldas
    }

    /** True si hay al menos una de las tres fotos guardada. */
    val tieneAlgunaFoto: Boolean
        get() = fotoFrente.isNotBlank() || fotoLado.isNotBlank() || fotoEspaldas.isNotBlank()
}

/** Guardado local (DataStore + almacenamiento interno). Sin cuentas y sin Firebase. */
class PerfilStore {

    private object Keys {
        val FOTO_FRENTE = stringPreferencesKey("foto_frente")
        val FOTO_LADO = stringPreferencesKey("foto_lado")
        val FOTO_ESPALDAS = stringPreferencesKey("foto_espaldas")
        // Clave de la v3/v4/v5 (una sola foto): se lee como foto de frente
        // para no perder la foto que el usuario ya tenía guardada.
        val FOTO_ANTIGUA = stringPreferencesKey("foto_ruta_interna")
        val ROTACION_FOTO = intPreferencesKey("foto_rotacion")
        val ALTURA = stringPreferencesKey("altura")
        val PESO = stringPreferencesKey("peso")
        val TALLA_PANTALON = stringPreferencesKey("talla_pantalon")
        val TALLA_ARRIBA = stringPreferencesKey("talla_arriba")
        val PENDIENTES = intPreferencesKey("pendientes")
        val PENDIENTES_DETALLE = stringPreferencesKey("pendientes_detalle")
        val FOTOS_VERSION = longPreferencesKey("fotos_version")
    }

    private fun claveDe(vista: VistaFoto) = when (vista) {
        VistaFoto.FRENTE -> Keys.FOTO_FRENTE
        VistaFoto.LADO -> Keys.FOTO_LADO
        VistaFoto.ESPALDAS -> Keys.FOTO_ESPALDAS
    }

    private fun rutaDe(vista: VistaFoto): String =
        "${directorioArchivos()}/${vista.nombreArchivo}"

    private fun rutaTemporalDe(vista: VistaFoto): String =
        "${directorioArchivos()}/${vista.nombreArchivo}.tmp"

    private val rutaFotoAntigua: String
        get() = "${directorioArchivos()}/$NOMBRE_FOTO_ANTIGUA"

    val perfil: Flow<Perfil> = dataStore.data.map { prefs ->
        // Solo valen rutas de archivos internos que siguen existiendo; las
        // rutas antiguas del selector no se reutilizan (permiso caducado).
        fun rutaValida(ruta: String?): String =
            ruta?.takeIf { it.isNotBlank() && FileSystem.SYSTEM.exists(it.toPath()) } ?: ""
        Perfil(
            // La foto única de versiones anteriores cuenta como «De frente».
            fotoFrente = rutaValida(prefs[Keys.FOTO_FRENTE])
                .ifBlank { rutaValida(prefs[Keys.FOTO_ANTIGUA]) },
            fotoLado = rutaValida(prefs[Keys.FOTO_LADO]),
            fotoEspaldas = rutaValida(prefs[Keys.FOTO_ESPALDAS]),
            rotacionFoto = normalizarRotacion(prefs[Keys.ROTACION_FOTO] ?: 0),
            altura = prefs[Keys.ALTURA] ?: "",
            peso = prefs[Keys.PESO] ?: "",
            tallaPantalon = prefs[Keys.TALLA_PANTALON] ?: "",
            tallaArriba = prefs[Keys.TALLA_ARRIBA] ?: "",
            pendientes = prefs[Keys.PENDIENTES] ?: 0,
            pendientesDetalle = prefs[Keys.PENDIENTES_DETALLE] ?: "",
            fotosVersion = prefs[Keys.FOTOS_VERSION] ?: 0
        )
    }

    /**
     * Guarda los bytes de la foto elegida en el archivo interno de la
     * vista indicada y guarda su ruta en DataStore. Devuelve true solo si
     * la copia quedó completa. (En Android, antes se copiaba desde el URI
     * del Photo Picker; ahora el selector ya entrega los bytes en las dos
     * plataformas, ver Plataforma.kt.)
     */
    suspend fun guardarFotoDesdeBytes(bytes: ByteArray, vista: VistaFoto): Boolean =
        withContext(Dispatchers.Default) {
            if (bytes.isEmpty()) return@withContext false
            val destino = rutaDe(vista).toPath()
            val temporal = rutaTemporalDe(vista).toPath()
            try {
                FileSystem.SYSTEM.write(temporal) { write(bytes) }
                if (!FileSystem.SYSTEM.exists(temporal) ||
                    FileSystem.SYSTEM.metadata(temporal).size == 0L
                ) {
                    FileSystem.SYSTEM.delete(temporal)
                    return@withContext false
                }
                try {
                    if (FileSystem.SYSTEM.exists(destino)) {
                        FileSystem.SYSTEM.delete(destino)
                    }
                    FileSystem.SYSTEM.atomicMove(temporal, destino)
                } catch (_: Exception) {
                    FileSystem.SYSTEM.copy(temporal, destino)
                    FileSystem.SYSTEM.delete(temporal)
                }
            } catch (_: Exception) {
                try {
                    FileSystem.SYSTEM.delete(temporal)
                } catch (_: Exception) {
                }
                return@withContext false
            }

            dataStore.edit { prefs ->
                prefs[claveDe(vista)] = rutaDe(vista)
                prefs[Keys.FOTOS_VERSION] = (prefs[Keys.FOTOS_VERSION] ?: 0) + 1
            }
            true
        }

    /** Guarda la rotación elegida con «Girar foto», normalizada a 0, 90, 180 o 270. */
    suspend fun guardarRotacionFoto(grados: Int) {
        dataStore.edit { it[Keys.ROTACION_FOTO] = normalizarRotacion(grados) }
    }

    suspend fun guardarMedidas(altura: String, peso: String, tallaPantalon: String, tallaArriba: String) {
        dataStore.edit { prefs ->
            prefs[Keys.ALTURA] = altura
            prefs[Keys.PESO] = peso
            prefs[Keys.TALLA_PANTALON] = tallaPantalon
            prefs[Keys.TALLA_ARRIBA] = tallaArriba
        }
    }

    /** Añade un pendiente con su detalle (p. ej. «Enlace · Zara» o «Captura»). */
    suspend fun sumarPendiente(detalle: String) {
        dataStore.edit { prefs ->
            prefs[Keys.PENDIENTES] = (prefs[Keys.PENDIENTES] ?: 0) + 1
            val previo = prefs[Keys.PENDIENTES_DETALLE] ?: ""
            prefs[Keys.PENDIENTES_DETALLE] =
                if (previo.isBlank()) detalle else "$previo\n$detalle"
        }
    }

    /** Borra medidas, pendientes y las TRES fotos internas (y la antigua). */
    suspend fun borrarTodo() {
        withContext(Dispatchers.Default) {
            VistaFoto.entries.forEach { vista ->
                try {
                    FileSystem.SYSTEM.delete(rutaDe(vista).toPath())
                } catch (_: Exception) {
                }
                try {
                    FileSystem.SYSTEM.delete(rutaTemporalDe(vista).toPath())
                } catch (_: Exception) {
                }
            }
            try {
                FileSystem.SYSTEM.delete(rutaFotoAntigua.toPath())
            } catch (_: Exception) {
            }
            try {
                FileSystem.SYSTEM.delete("$rutaFotoAntigua.tmp".toPath())
            } catch (_: Exception) {
            }
        }
        dataStore.edit { prefs ->
            val version = (prefs[Keys.FOTOS_VERSION] ?: 0) + 1
            prefs.clear()
            prefs[Keys.FOTOS_VERSION] = version
        }
    }

    private companion object {
        const val NOMBRE_FOTO_ANTIGUA = "foto-miyo.jpg"

        // Un solo DataStore por archivo en toda la app (regla de DataStore).
        val dataStore = crearDataStore("miratela_local")
    }
}

/** Deja cualquier ángulo en el ciclo usado por la interfaz: 0, 90, 180 o 270. */
private fun normalizarRotacion(grados: Int): Int {
    val ciclo = ((grados % 360) + 360) % 360
    return (ciclo / 90) * 90
}
