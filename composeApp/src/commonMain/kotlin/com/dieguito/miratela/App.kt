package com.dieguito.miratela

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import com.dieguito.miratela.resources.Res
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi

private val Coral = Color(0xFFFF6F61)

private val MiratelaColors = lightColorScheme(
    primary = Coral,
    onPrimary = Color.White,
    surface = Color.White,
    background = Color(0xFFFFFBF9)
)

/**
 * Ajustes de la prenda sobre la foto (tamaño y posición).
 * Se cambian con los deslizadores del Probador o manteniendo pulsada la
 * prenda sobre la foto para arrastrarla. Sin gestos de pellizco: bloquearían
 * el scroll de la página.
 * Se guardan solo durante la sesión: viven en el estado de la app, así que
 * se mantienen al cambiar de pestaña, pero no se escriben en el móvil.
 * escala: 1 = tamaño según la talla elegida. offsetX/offsetY: fracción del
 * ancho/alto de la foto que se desplaza la prenda (positivo = derecha/abajo).
 */
private data class AjustePrenda(
    val escala: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
)

/**
 * Zoom de la FOTO completa en la simulación (v6): acerca o aleja la foto
 * entera (con la prenda puesta) para verla de cerca. Se controla SOLO con
 * los botones + / − y «Restablecer vista», sin gestos de pellizco sobre la
 * simulación: un detector de transformación consumía los arrastres
 * normales y bloqueaba el scroll de la página (fallo de la v5). Es
 * independiente del tamaño de la prenda ([AjustePrenda]): este zoom mueve
 * la foto, no la prenda. escala: 1 = foto completa encajada;
 * offsetX/offsetY: desplazamiento en píxeles de la foto ya ampliada
 * (en esta versión queda a 0: el acercamiento es centrado). También es
 * estado de sesión.
 */
private data class ZoomFoto(
    val escala: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
)

/**
 * Muestra la copia interna de la foto. Al cambiarla se sobrescribe
 * siempre el mismo archivo de su vista, así que se lee por bytes (sin
 * pasar por la caché de imágenes) y se recarga cuando cambia [version]
 * (el contador de fotos del perfil). En la app Android se hacía lo
 * mismo desactivando la caché de Coil 2.
 */
@Composable
private fun FotoInterna(
    ruta: String,
    version: Long,
    contentDescription: String,
    modifier: Modifier = Modifier,
    rotacion: Int = 0
) {
    val bytes by produceState<ByteArray?>(null, ruta, version) {
        value = withContext(Dispatchers.Default) { leerBytesArchivo(ruta) }
    }
    val foto = bytes
    if (foto != null) {
        AsyncImage(
            model = foto,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier.rotate(rotacion.toFloat())
        )
    } else {
        Box(modifier = modifier.background(Color(0xFFF3E7E2)))
    }
}

/**
 * Miniatura de la tarjeta del catálogo (Probador y Compara). Desde la v8,
 * las prendas con foto real (ver [idsConFotoReal]) enseñan su foto de
 * producto desde el mismo asset que se manda a la IA; el resto sigue con
 * el recuadro de su color, como hasta ahora.
 */
@OptIn(ExperimentalResourceApi::class)
@Composable
private fun MiniaturaPrenda(prenda: Prenda, modifier: Modifier = Modifier) {
    if (tieneFotoReal(prenda)) {
        // La foto de producto vive como recurso Compose (vale en las dos
        // plataformas); se lee por bytes y se enseña con Coil 3.
        val bytes by produceState<ByteArray?>(null, prenda.id) {
            value = try {
                Res.readBytes("files/${rutaAssetPrenda(prenda)}")
            } catch (_: Exception) {
                null
            }
        }
        AsyncImage(
            model = bytes,
            contentDescription = "Foto de ${prenda.nombre}",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(1.4f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFF3E7E2))
        )
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(1.4f)
                .clip(RoundedCornerShape(10.dp))
                .background(prenda.color)
        )
    }
}

/**
 * Selector de vista (v6): De frente / De lado / De espaldas. Lo comparten
 * el Probador y el comparador; cambia qué foto de «Mi yo» se muestra.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectorVista(vista: VistaFoto, onVistaChange: (VistaFoto) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VistaFoto.entries.forEach { v ->
            FilterChip(
                selected = vista == v,
                onClick = { onVistaChange(v) },
                label = { Text(v.etiqueta) }
            )
        }
    }
}

/**
 * Raíz de la interfaz, compartida por Android e iOS: crea los almacenes
 * locales y aplica el tema. La actividad de Android y el
 * MainViewController de iOS solo llaman a esta función.
 */
@Composable
fun App() {
    // Coil 3 en multiplataforma: sin esto, AsyncImage no sabe descargar
    // las fotos de las prendas por red (solo funcionaría en local).
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components { add(KtorNetworkFetcherFactory()) }
            .build()
    }
    val store = remember { PerfilStore() }
    val iaStore = remember { IaStore() }
    MaterialTheme(colorScheme = MiratelaColors) {
        MiratelaApp(store, iaStore)
    }
}

@Composable
private fun MiratelaApp(store: PerfilStore, iaStore: IaStore) {
    // Navegación por pestañas con estado propio: la app ya navegaba por
    // pestañas, así que se deja Navigation Compose (solo era de Android).
    var ruta by remember { mutableStateOf("inicio") }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Compras dentro de la app (Premium y packs): el gestor se conecta
    // solo al abrir la app y sus avisos llegan por el snackbar.
    val compras = rememberGestorCompras(iaStore) { mensaje ->
        scope.launch { snackbar.showSnackbar(mensaje) }
    }
    // Ajustes del Probador: estado de sesión, compartido por toda la app.
    var ajuste by remember { mutableStateOf(AjustePrenda()) }
    // Vista elegida (frente/lado/espaldas) y zoom de la foto (v6): también
    // de sesión y compartidos entre el Probador y el comparador. Al cambiar
    // de vista, el zoom vuelve a la foto completa.
    var vista by remember { mutableStateOf(VistaFoto.FRENTE) }
    var zoomFoto by remember { mutableStateOf(ZoomFoto()) }
    val cambiarVista: (VistaFoto) -> Unit = { nueva ->
        vista = nueva
        zoomFoto = ZoomFoto()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = ruta == "inicio",
                    onClick = { ruta = "inicio" },
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                    label = { Text("Inicio") }
                )
                NavigationBarItem(
                    selected = ruta == "miyo",
                    onClick = { ruta = "miyo" },
                    icon = { Icon(Icons.Filled.Person, contentDescription = null) },
                    label = { Text("Mi yo") }
                )
                NavigationBarItem(
                    selected = ruta == "probador",
                    onClick = { ruta = "probador" },
                    icon = { Icon(Icons.Filled.Checkroom, contentDescription = null) },
                    label = { Text("Probador") }
                )
                NavigationBarItem(
                    selected = ruta == "compara",
                    onClick = { ruta = "compara" },
                    icon = { Icon(Icons.Filled.CompareArrows, contentDescription = null) },
                    label = { Text("Compara") }
                )
                NavigationBarItem(
                    selected = ruta == "ajustes",
                    onClick = { ruta = "ajustes" },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text("Ajustes") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (ruta) {
                "inicio" -> PantallaInicio(store, iaStore, compras, snackbar, vista, cambiarVista)
                "miyo" -> PantallaMiYo(store, snackbar)
                "probador" -> PantallaProbador(
                    store = store,
                    iaStore = iaStore,
                    compras = compras,
                    snackbar = snackbar,
                    ajuste = ajuste,
                    onAjusteChange = { ajuste = it },
                    vista = vista,
                    onVistaChange = cambiarVista,
                    zoomFoto = zoomFoto,
                    onZoomChange = { zoomFoto = it }
                )
                "compara" -> PantallaCompara(
                    store = store,
                    iaStore = iaStore,
                    compras = compras,
                    snackbar = snackbar,
                    vista = vista,
                    onVistaChange = cambiarVista,
                    zoomFoto = zoomFoto,
                    onZoomChange = { zoomFoto = it }
                )
                else -> PantallaAjustes(iaStore, compras, snackbar)
            }
        }
    }
}

/* ---------------- Inicio: «Pruébate lo que sea» ---------------- */

@Composable
private fun PantallaInicio(
    store: PerfilStore,
    iaStore: IaStore,
    compras: GestorCompras,
    snackbar: SnackbarHostState,
    vista: VistaFoto,
    onVistaChange: (VistaFoto) -> Unit
) {
    val scope = rememberCoroutineScope()
    val perfil by store.perfil.collectAsState(initial = Perfil())
    var enlace by remember { mutableStateOf("") }
    // Prenda externa lista para probar: los bytes de su foto y de dónde
    // salió (enlace de una tienda o captura de la galería).
    var bytesExterna by remember { mutableStateOf<ByteArray?>(null) }
    var origenExterna by remember { mutableStateOf("") }
    var descargando by remember { mutableStateOf(false) }

    val pickerCaptura = rememberSelectorFoto { bytes ->
        if (bytes != null) {
            bytesExterna = bytes
            origenExterna = "Captura"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Miratela", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "El único probador para TODAS las tiendas",
            style = MaterialTheme.typography.titleMedium,
            color = Coral,
            fontWeight = FontWeight.Bold
        )
        Text(
            "Pruébate lo que sea",
            style = MaterialTheme.typography.titleLarge,
            color = Coral,
            fontWeight = FontWeight.Bold
        )
        Text("Pega el enlace de una prenda de cualquier tienda o sube una captura y pruébatela en tu foto.")

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Cómo funciona", fontWeight = FontWeight.Bold, color = Coral)
                Text("1. Ve a «Mi yo» y sube tus fotos de cuerpo entero.")
                Text("2. Pega aquí el enlace de una prenda o sube una captura, o elige una del catálogo en el Probador.")
                Text("3. Pulsa «Probar con IA (realista)» y míratela puesta.")
                Text(
                    "Tienes 5 pruebas con IA gratis para probarte la ropa que quieras. " +
                        "Cuando se te acaben, puedes seguir con Premium " +
                        "(60 pruebas al mes por 5,99 €) o con packs sueltos: " +
                        "10 pruebas por 1,99 € y 40 pruebas por 5,99 €."
                )
            }
        }

        OutlinedTextField(
            value = enlace,
            onValueChange = { enlace = it },
            label = { Text("Pega aquí el enlace de la prenda") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Button(
            onClick = {
                val texto = enlace.trim()
                if (texto.isNotBlank() && !descargando) {
                    descargando = true
                    scope.launch {
                        try {
                            val (bytes, _) = descargarImagenDeEnlace(texto)
                            bytesExterna = bytes
                            origenExterna = detectarTienda(texto)?.let { "Enlace · $it" } ?: "Enlace"
                            snackbar.showSnackbar("Foto de la prenda lista: elige el tipo y pruébatela.")
                        } catch (e: IaException) {
                            snackbar.showSnackbar(e.message ?: "No se pudo descargar la prenda.")
                        } catch (e: Exception) {
                            snackbar.showSnackbar("No se pudo descargar la prenda. Prueba con una captura.")
                        } finally {
                            descargando = false
                        }
                    }
                }
            },
            enabled = enlace.isNotBlank() && !descargando,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (descargando) "Buscando la prenda…" else "Buscar la prenda del enlace") }

        OutlinedButton(
            onClick = { pickerCaptura() },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Subir una captura") }

        // Diferenciación v5: Miratela también vale con ropa de segunda mano.
        OutlinedButton(
            onClick = {
                scope.launch {
                    snackbar.showSnackbar("Pega arriba el enlace del anuncio de Vinted o Wallapop, o sube una captura del anuncio.")
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Buscar de segunda mano") }
        Text(
            "¿Lo has visto en Vinted o Wallapop? Pruébatelo aquí antes de comprarlo: Miratela también vale con ropa de segunda mano.",
            style = MaterialTheme.typography.bodySmall,
            color = Color.Gray
        )

        if (descargando) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator()
                Text("Descargando la foto de la prenda…")
            }
        }

        bytesExterna?.let { bytes ->
            TarjetaPruebaExterna(
                iaStore = iaStore,
                compras = compras,
                snackbar = snackbar,
                perfil = perfil,
                vista = vista,
                onVistaChange = onVistaChange,
                bytesPrenda = bytes,
                origen = origenExterna,
                onQuitar = { bytesExterna = null }
            )
        }

        if (perfil.pendientes > 0) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Pendientes: ${perfil.pendientes}", fontWeight = FontWeight.Bold)
                    perfil.pendientesDetalle.lines()
                        .filter { it.isNotBlank() }
                        .forEach { Text("• $it") }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Cómo funciona", fontWeight = FontWeight.Bold)
                Text("1. Crea tu «Mi yo» con tus fotos de cuerpo entero (frente, lado y espaldas).\n2. Elige una prenda en el Probador.\n3. Míratela puesta desde todos los lados y cambia de talla.\n4. Compárala puesta en 3 tiendas a la vez en «Compara» y mira dónde sale más barata.")
            }
        }
    }
}

/**
 * Tarjeta de prueba con IA para una prenda EXTERNA (de un enlace o una
 * captura): enseña la foto de la prenda, deja elegir su tipo y la vista
 * de «Mi yo» y genera la prueba realista. La prueba solo se descuenta
 * si llega una imagen buena, igual que en el Probador.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TarjetaPruebaExterna(
    iaStore: IaStore,
    compras: GestorCompras,
    snackbar: SnackbarHostState,
    perfil: Perfil,
    vista: VistaFoto,
    onVistaChange: (VistaFoto) -> Unit,
    bytesPrenda: ByteArray,
    origen: String,
    onQuitar: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val iaConfig by iaStore.config.collectAsState(initial = IaConfig())
    var tipo by remember(bytesPrenda) { mutableStateOf(TipoPrenda.ARRIBA) }
    var cargando by remember(bytesPrenda) { mutableStateOf(false) }
    var resultado by remember(bytesPrenda) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(bytesPrenda) { mutableStateOf("") }
    // Prueba en las 3 vistas de golpe: SOLO 1 prueba por las tres.
    var cargando3 by remember(bytesPrenda) { mutableStateOf(false) }
    var vistaEnCurso by remember(bytesPrenda) { mutableStateOf<VistaFoto?>(null) }
    var resultados3 by remember(bytesPrenda) { mutableStateOf<Map<VistaFoto, ImageBitmap>>(emptyMap()) }
    var avisos3 by remember(bytesPrenda) { mutableStateOf("") }
    val fotoVista = perfil.fotoDe(vista)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Prenda lista · $origen", fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onQuitar) { Text("Quitar") }
            }
            AsyncImage(
                model = bytesPrenda,
                contentDescription = "Foto de la prenda",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.4f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFF3E7E2))
            )
            Text("¿Qué tipo de prenda es?", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = tipo == TipoPrenda.ARRIBA,
                    onClick = { tipo = TipoPrenda.ARRIBA },
                    label = { Text("De arriba") }
                )
                FilterChip(
                    selected = tipo == TipoPrenda.PANTALON,
                    onClick = { tipo = TipoPrenda.PANTALON },
                    label = { Text("Pantalón") }
                )
                FilterChip(
                    selected = tipo == TipoPrenda.COMPLETA,
                    onClick = { tipo = TipoPrenda.COMPLETA },
                    label = { Text("Completa") }
                )
            }
            Text("¿Con qué foto te la pruebas?", fontWeight = FontWeight.Bold)
            SelectorVista(vista, onVistaChange)
            Text("Te quedan ${iaConfig.pruebasDisponibles} pruebas de IA.")
            when {
                iaConfig.servidorUrl.isBlank() -> Text(
                    "El servidor de IA no está configurado en esta versión de la app."
                )
                iaConfig.pruebasDisponibles <= 0 -> Text(
                    "Ya no te quedan pruebas de IA. Sigue con Premium " +
                        "(60 pruebas al mes · 5,99 €/mes) o compra un " +
                        "pack: 10 pruebas · 1,99 € / 40 pruebas · 5,99 €."
                )
                fotoVista.isBlank() -> Text(
                    "Primero guarda tu foto ${vista.etiqueta.lowercase()} en «Mi yo»."
                )
                else -> Text(
                    "Usará tu foto ${vista.etiqueta.lowercase()} y la foto de esta prenda. Puede tardar un poco."
                )
            }
            Button(
                onClick = {
                    scope.launch {
                        cargando = true
                        error = ""
                        resultado = null
                        try {
                            resultado = pedirPruebaIaExterna(
                                servidorUrl = iaConfig.servidorUrl,
                                perfil = perfil,
                                vista = vista,
                                bytesPrenda = bytesPrenda,
                                mimePrenda = mimeDeImagen(bytesPrenda),
                                tipo = tipo
                            )
                            iaStore.consumirPruebaSiQueda()
                            snackbar.showSnackbar("Prueba con IA lista.")
                        } catch (e: IaException) {
                            error = e.message ?: "No se pudo hacer la prueba con IA."
                        } catch (e: Exception) {
                            error = "No se pudo hacer la prueba con IA. Inténtalo otra vez."
                        } finally {
                            cargando = false
                        }
                    }
                },
                enabled = !cargando &&
                    iaConfig.servidorUrl.isNotBlank() &&
                    iaConfig.pruebasDisponibles > 0 &&
                    fotoVista.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Probar con IA (realista)") }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        cargando3 = true
                        avisos3 = ""
                        resultados3 = emptyMap()
                        var alguna = false
                        val fallos = mutableListOf<String>()
                        for (v in VistaFoto.entries) {
                            if (perfil.fotoDe(v).isBlank()) {
                                fallos += "${v.etiqueta}: te falta esa foto en «Mi yo»."
                                continue
                            }
                            vistaEnCurso = v
                            try {
                                val bmp = pedirPruebaIaExterna(
                                    servidorUrl = iaConfig.servidorUrl,
                                    perfil = perfil,
                                    vista = v,
                                    bytesPrenda = bytesPrenda,
                                    mimePrenda = mimeDeImagen(bytesPrenda),
                                    tipo = tipo
                                )
                                resultados3 = resultados3 + (v to bmp)
                                alguna = true
                            } catch (e: Exception) {
                                fallos += "${v.etiqueta}: ${e.message ?: "no se pudo generar."}"
                            }
                        }
                        vistaEnCurso = null
                        if (alguna) {
                            iaStore.consumirPruebaSiQueda()
                            snackbar.showSnackbar("Tus 3 vistas están listas (1 prueba).")
                        }
                        avisos3 = fallos.joinToString("\n")
                        cargando3 = false
                    }
                },
                enabled = !cargando3 && !cargando &&
                    iaConfig.servidorUrl.isNotBlank() &&
                    iaConfig.pruebasDisponibles > 0 &&
                    perfil.tieneAlgunaFoto,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Probar en las 3 vistas (1 prueba)") }

            if (iaConfig.pruebasDisponibles <= 0) {
                Button(
                    onClick = { compras.comprar(ProductosTienda.PREMIUM) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Hacerme Premium · 5,99 €/mes") }
                OutlinedButton(
                    onClick = { compras.comprar(ProductosTienda.PACK_10) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Pack 10 pruebas · 1,99 €") }
                OutlinedButton(
                    onClick = { compras.comprar(ProductosTienda.PACK_40) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Pack 40 pruebas · 5,99 €") }
                OutlinedButton(
                    onClick = { compras.restaurar() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Restaurar compras") }
            }

            if (cargando) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator()
                    Text("La IA está generando tu prueba… no cierres la app.")
                }
            }
            if (error.isNotBlank()) {
                Text(error, color = MaterialTheme.colorScheme.error)
            }
            resultado?.let { bitmap ->
                Text("Resultado con IA", fontWeight = FontWeight.Bold)
                Image(
                    bitmap = bitmap,
                    contentDescription = "Resultado realista de la prueba con IA",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat())
                        .clip(RoundedCornerShape(12.dp))
                )
                Text("Imagen generada por IA desde tu foto ${vista.etiqueta.lowercase()}.")
            }
            if (cargando3) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator()
                    Text("Generando tus 3 vistas… ahora: ${vistaEnCurso?.etiqueta ?: ""}")
                }
            }
            if (avisos3.isNotBlank()) {
                Text(avisos3, color = Color.Gray)
            }
            resultados3.forEach { (v, bmp) ->
                Text("Resultado · ${v.etiqueta}", fontWeight = FontWeight.Bold)
                Image(
                    bitmap = bmp,
                    contentDescription = "Resultado realista ${v.etiqueta.lowercase()}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat())
                        .clip(RoundedCornerShape(12.dp))
                )
            }
        }
    }
}

/**
 * Bloque de una vista en «Mi yo» (v6): título, vista previa de su foto (o
 * hueco vacío) y botón para elegirla o cambiarla de la galería.
 */
@Composable
private fun BloqueFotoVista(
    vista: VistaFoto,
    ruta: String,
    version: Long,
    rotacion: Int,
    onElegir: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(vista.etiqueta, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (ruta.isNotBlank()) {
            FotoInterna(
                ruta = ruta,
                version = version,
                contentDescription = "Tu foto ${vista.etiqueta.lowercase()}",
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(16.dp)),
                rotacion = rotacion
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFF3E7E2)),
                contentAlignment = Alignment.Center
            ) { Text("Todavía no tienes foto ${vista.etiqueta.lowercase()}") }
        }
        Button(onClick = onElegir, modifier = Modifier.fillMaxWidth()) {
            Text(if (ruta.isBlank()) "Elegir foto ${vista.etiqueta.lowercase()}" else "Cambiar foto ${vista.etiqueta.lowercase()}")
        }
    }
}

/* ---------------- Mi yo: foto con Photo Picker + medidas + pasaporte ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PantallaMiYo(store: PerfilStore, snackbar: SnackbarHostState) {
    val scope = rememberCoroutineScope()
    val perfil by store.perfil.collectAsState(initial = Perfil())

    var altura by remember(perfil.altura) { mutableStateOf(perfil.altura) }
    var peso by remember(perfil.peso) { mutableStateOf(perfil.peso) }
    var tallaPantalon by remember(perfil.tallaPantalon) { mutableStateOf(perfil.tallaPantalon) }
    var tallaArriba by remember(perfil.tallaArriba) { mutableStateOf(perfil.tallaArriba) }

    // Un selector por vista (v6): cada uno copia la imagen al archivo
    // interno de su vista (foto-frente.jpg, foto-lado.jpg o
    // foto-espaldas.jpg); nunca se guarda el URI temporal del selector.
    fun alElegirFoto(vista: VistaFoto, bytes: ByteArray?) {
        if (bytes != null) {
            scope.launch {
                if (store.guardarFotoDesdeBytes(bytes, vista)) {
                    snackbar.showSnackbar("Foto ${vista.etiqueta.lowercase()} guardada solo en este móvil.")
                } else {
                    snackbar.showSnackbar("No se pudo guardar la foto, inténtalo otra vez.")
                }
            }
        }
    }
    val pickerFrente = rememberSelectorFoto { bytes -> alElegirFoto(VistaFoto.FRENTE, bytes) }
    val pickerLado = rememberSelectorFoto { bytes -> alElegirFoto(VistaFoto.LADO, bytes) }
    val pickerEspaldas = rememberSelectorFoto { bytes -> alElegirFoto(VistaFoto.ESPALDAS, bytes) }
    fun lanzarPicker(vista: VistaFoto) {
        when (vista) {
            VistaFoto.FRENTE -> pickerFrente()
            VistaFoto.LADO -> pickerLado()
            VistaFoto.ESPALDAS -> pickerEspaldas()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Mi yo", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Tres fotos de cuerpo entero: de frente, de lado y de espaldas. Así podrás mirarte la prenda desde todos los lados en el Probador. Se guardan solo en tu móvil.")

        VistaFoto.entries.forEach { vista ->
            BloqueFotoVista(
                vista = vista,
                ruta = perfil.fotoDe(vista),
                version = perfil.fotosVersion,
                rotacion = perfil.rotacionFoto,
                onElegir = { lanzarPicker(vista) }
            )
        }

        if (perfil.tieneAlgunaFoto) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        store.guardarRotacionFoto(perfil.rotacionFoto + 90)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Girar fotos (se aplica a las tres)") }
        }

        OutlinedTextField(
            value = altura, onValueChange = { altura = it },
            label = { Text("Altura (cm)") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        OutlinedTextField(
            value = peso, onValueChange = { peso = it },
            label = { Text("Peso (kg)") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        OutlinedTextField(
            value = tallaPantalon, onValueChange = { tallaPantalon = it },
            label = { Text("Tu talla de pantalón (ej. 40)") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        OutlinedTextField(
            value = tallaArriba, onValueChange = { tallaArriba = it },
            label = { Text("Tu talla de arriba (ej. M)") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )

        Button(
            onClick = {
                scope.launch {
                    store.guardarMedidas(altura, peso, tallaPantalon, tallaArriba)
                    snackbar.showSnackbar("Medidas guardadas en este móvil.")
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Guardar") }

        // Pasaporte de tallas: equivalencias orientativas según la talla escrita.
        val filasPasaporte = pasaportePantalon(tallaPantalon)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Pasaporte de tallas", fontWeight = FontWeight.Bold)
                if (filasPasaporte == null) {
                    Text("Escribe tu talla de pantalón (un número par entre 34 y 48) y aquí verás a qué talla equivale en cada tienda.")
                } else {
                    filasPasaporte.forEach { fila ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                fila.marca,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(84.dp)
                            )
                            Column {
                                Text(fila.talla)
                                Text(
                                    fila.nota,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.Gray
                                )
                            }
                        }
                    }
                }
                Text(
                    "Tabla orientativa: cada marca talla un poco distinto; úsala como guía, no como medida exacta.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray
                )
            }
        }

        OutlinedButton(
            onClick = {
                scope.launch {
                    store.borrarTodo()
                    snackbar.showSnackbar("Tu foto y tus medidas se han borrado.")
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Borrar mi foto y mis medidas") }
    }
}

/* ---------------- Ajustes: servidor de IA (v7) ---------------- */

@Composable
private fun PantallaAjustes(
    iaStore: IaStore,
    compras: GestorCompras,
    snackbar: SnackbarHostState
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val config by iaStore.config.collectAsState(initial = IaConfig())
    var urlServidor by remember { mutableStateOf("") }

    // Al abrir Ajustes (y si la URL guardada cambia) se enseña la guardada.
    LaunchedEffect(config.servidorUrl) {
        urlServidor = config.servidorUrl
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { focusManager.clearFocus() }
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Ajustes", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Prueba realista con IA", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "El servidor de Miratela ya viene configurado en la app. " +
                "Solo cambia esta dirección si te lo pide el equipo de " +
                "Miratela."
        )
        OutlinedTextField(
            value = urlServidor,
            onValueChange = { urlServidor = it },
            label = { Text("URL del servidor de IA") },
            placeholder = { Text("https://.../tryOnGenlook") },
            singleLine = false,
            modifier = Modifier.fillMaxWidth()
        )
        if (config.servidorUrl.isBlank()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Falta configurar el servidor: hasta que pegues su URL, " +
                        "la prueba con IA no podrá funcionar.",
                    modifier = Modifier.padding(14.dp),
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Button(
            onClick = {
                focusManager.clearFocus()
                scope.launch {
                    iaStore.guardarServidorUrl(urlServidor)
                    snackbar.showSnackbar("URL del servidor guardada.")
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Guardar URL") }
        Text("Te quedan ${config.pruebasDisponibles} pruebas de IA en esta instalación.")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Premium y packs", fontWeight = FontWeight.Bold)
                Text(
                    "Tienes $PRUEBAS_IA_GRATIS_INICIALES pruebas con IA gratis. " +
                        "Cuando se te acaben, puedes seguir con Premium " +
                        "(60 pruebas al mes por 5,99 €) o con packs sueltos: " +
                        "10 pruebas por 1,99 € y 40 pruebas por 5,99 €."
                )
                if (config.premiumActivo) {
                    Text(
                        "Ya eres Premium: te quedan " +
                            "${config.pruebasPremiumRestantes} pruebas este mes."
                    )
                } else {
                    Button(
                        onClick = { compras.comprar(ProductosTienda.PREMIUM) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Hacerme Premium · 5,99 €/mes") }
                }
                OutlinedButton(
                    onClick = { compras.comprar(ProductosTienda.PACK_10) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Pack 10 pruebas · 1,99 €") }
                OutlinedButton(
                    onClick = { compras.comprar(ProductosTienda.PACK_40) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Pack 40 pruebas · 5,99 €") }
                OutlinedButton(
                    onClick = { compras.restaurar() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Restaurar compras") }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Privacidad y clave", fontWeight = FontWeight.Bold)
                Text(
                    "Al usar la prueba con IA, tu foto de frente y la imagen " +
                        "de la prenda viajan al servidor de Miratela y al proveedor " +
                        "de IA que genera la imagen. Las claves de la IA no se " +
                        "escriben nunca en la app: viven " +
                        "guardada como secreto en el servidor."
                )
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Contacto y ayuda", fontWeight = FontWeight.Bold)
                Text(
                    "¿Algo no funciona o tienes alguna duda? Cuéntanoslo " +
                        "aquí mismo, sin salir de la app:"
                )
                var mensajeFeedback by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = mensajeFeedback,
                    onValueChange = { mensajeFeedback = it },
                    label = { Text("Tu comentario o problema") },
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        val texto = mensajeFeedback.trim()
                        scope.launch {
                            val enviado = texto.length >= 3 &&
                                enviarFeedback(config.servidorUrl, texto)
                            if (enviado) {
                                mensajeFeedback = ""
                                snackbar.showSnackbar("Comentario enviado. ¡Gracias!")
                            } else {
                                snackbar.showSnackbar(
                                    "No se pudo enviar. Escríbenos a hola@miratela.com"
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Enviar comentario") }
                Text(
                    "Si lo prefieres, escríbenos a hola@miratela.com " +
                        "y te ayudamos."
                )
                val abrirEnlace = rememberAbrirEnlace()
                Button(
                    onClick = {
                        abrirEnlace(
                            "mailto:hola@miratela.com" +
                                "?subject=Ayuda%20con%20Miratela"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Escribir un correo") }
            }
        }
    }
}

/* ---------------- Probador: catálogo local + silueta sobre la foto ---------------- */

/**
 * Tarjeta de la prueba realista con IA (FASHN): la usan el Probador y
 * el Comparador, para poder probarte la prenda con IA desde las dos
 * pantallas. Manda la foto de la VISTA elegida (frente, lado o
 * espaldas) y la imagen de la prenda al servidor de Miratela. El
 * contador solo baja si llega una imagen buena.
 */
@Composable
private fun TarjetaPruebaIa(
    iaStore: IaStore,
    compras: GestorCompras,
    snackbar: SnackbarHostState,
    perfil: Perfil,
    prenda: Prenda,
    vista: VistaFoto
) {
    val scope = rememberCoroutineScope()
    val iaConfig by iaStore.config.collectAsState(initial = IaConfig())
    var iaCargando by remember { mutableStateOf(false) }
    var iaResultado by remember { mutableStateOf<ImageBitmap?>(null) }
    var iaError by remember { mutableStateOf("") }
    // Prueba en las 3 vistas de golpe (decisión de Dieguito, 2027-01-01):
    // genera frente, lado y espaldas seguidas y gasta SOLO 1 prueba.
    var iaCargando3 by remember { mutableStateOf(false) }
    var iaVistaEnCurso by remember { mutableStateOf<VistaFoto?>(null) }
    var iaResultados3 by remember { mutableStateOf<Map<VistaFoto, ImageBitmap>>(emptyMap()) }
    var iaAvisos3 by remember { mutableStateOf("") }

        // Prueba realista con IA/FASHN (v7). A diferencia de la silueta,
        // esta manda la foto de la vista elegida y el asset de la prenda
        // al servidor configurado en Ajustes. La clave de FASHN nunca
        // está en la app. El contador solo baja si llega una imagen buena.
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Prueba realista con IA", fontWeight = FontWeight.Bold)
                Text("Te quedan ${iaConfig.pruebasDisponibles} pruebas de IA.")
                when {
                    iaConfig.servidorUrl.isBlank() -> Text(
                        "El servidor de IA no está configurado en esta versión de la app."
                    )
                    iaConfig.pruebasDisponibles <= 0 -> Text(
                        "Ya no te quedan pruebas de IA. Sigue con Premium " +
                            "(60 pruebas al mes · 5,99 €/mes) o compra un " +
                            "pack: 10 pruebas · 1,99 € / 40 pruebas · 5,99 €."
                    )
                    perfil.fotoDe(vista).isBlank() -> Text(
                        "Primero guarda tu foto ${vista.etiqueta.lowercase()} en «Mi yo»."
                    )
                    else -> Text(
                        "Usará tu foto ${vista.etiqueta.lowercase()} y la imagen de ejemplo de " +
                            "esta prenda. Puede tardar un poco."
                    )
                }
                Button(
                    onClick = {
                        scope.launch {
                            iaCargando = true
                            iaError = ""
                            iaResultado = null
                            try {
                                iaResultado = pedirPruebaIaVista(
                                    servidorUrl = iaConfig.servidorUrl,
                                    perfil = perfil,
                                    prenda = prenda,
                                    vista = vista
                                )
                                iaStore.consumirPruebaSiQueda()
                                snackbar.showSnackbar("Prueba con IA lista.")
                            } catch (e: IaException) {
                                iaError = e.message ?: "No se pudo hacer la prueba con IA."
                            } catch (e: Exception) {
                                iaError = "No se pudo hacer la prueba con IA. Inténtalo otra vez."
                            } finally {
                                iaCargando = false
                            }
                        }
                    },
                    enabled = !iaCargando &&
                        iaConfig.servidorUrl.isNotBlank() &&
                        iaConfig.pruebasDisponibles > 0 &&
                        perfil.fotoDe(vista).isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Probar con IA (realista)") }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            iaCargando3 = true
                            iaAvisos3 = ""
                            iaResultados3 = emptyMap()
                            var alguna = false
                            val fallos = mutableListOf<String>()
                            for (v in VistaFoto.entries) {
                                if (perfil.fotoDe(v).isBlank()) {
                                    fallos += "${v.etiqueta}: te falta esa foto en «Mi yo»."
                                    continue
                                }
                                iaVistaEnCurso = v
                                try {
                                    val bmp = pedirPruebaIaVista(
                                        servidorUrl = iaConfig.servidorUrl,
                                        perfil = perfil,
                                        prenda = prenda,
                                        vista = v
                                    )
                                    iaResultados3 = iaResultados3 + (v to bmp)
                                    alguna = true
                                } catch (e: Exception) {
                                    fallos += "${v.etiqueta}: ${e.message ?: "no se pudo generar."}"
                                }
                            }
                            iaVistaEnCurso = null
                            if (alguna) {
                                iaStore.consumirPruebaSiQueda()
                                snackbar.showSnackbar("Tus 3 vistas están listas (1 prueba).")
                            }
                            iaAvisos3 = fallos.joinToString("\n")
                            iaCargando3 = false
                        }
                    },
                    enabled = !iaCargando3 && !iaCargando &&
                        iaConfig.servidorUrl.isNotBlank() &&
                        iaConfig.pruebasDisponibles > 0 &&
                        perfil.tieneAlgunaFoto,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Probar en las 3 vistas (1 prueba)") }

                if (iaConfig.pruebasDisponibles <= 0) {
                    Button(
                        onClick = { compras.comprar(ProductosTienda.PREMIUM) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Hacerme Premium · 5,99 €/mes") }
                    OutlinedButton(
                        onClick = { compras.comprar(ProductosTienda.PACK_10) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Pack 10 pruebas · 1,99 €") }
                    OutlinedButton(
                        onClick = { compras.comprar(ProductosTienda.PACK_40) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Pack 40 pruebas · 5,99 €") }
                    OutlinedButton(
                        onClick = { compras.restaurar() },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Restaurar compras") }
                }

                if (iaCargando) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator()
                        Text("La IA está generando tu prueba… no cierres la app.")
                    }
                }
                if (iaError.isNotBlank()) {
                    Text(iaError, color = MaterialTheme.colorScheme.error)
                }
                iaResultado?.let { bitmap ->
                    Text("Resultado con IA", fontWeight = FontWeight.Bold)
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Resultado realista de la prueba con IA",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat())
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Text("Imagen generada por IA desde tu foto ${vista.etiqueta.lowercase()}.")
                }
                if (iaCargando3) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator()
                        Text("Generando tus 3 vistas… ahora: ${iaVistaEnCurso?.etiqueta ?: ""}")
                    }
                }
                if (iaAvisos3.isNotBlank()) {
                    Text(iaAvisos3, color = Color.Gray)
                }
                iaResultados3.forEach { (v, bmp) ->
                    Text("Resultado · ${v.etiqueta}", fontWeight = FontWeight.Bold)
                    Image(
                        bitmap = bmp,
                        contentDescription = "Resultado realista ${v.etiqueta.lowercase()}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat())
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
            }
        }
}

@Composable
private fun PantallaProbador(
    store: PerfilStore,
    iaStore: IaStore,
    compras: GestorCompras,
    snackbar: SnackbarHostState,
    ajuste: AjustePrenda,
    onAjusteChange: (AjustePrenda) -> Unit,
    vista: VistaFoto,
    onVistaChange: (VistaFoto) -> Unit,
    zoomFoto: ZoomFoto,
    onZoomChange: (ZoomFoto) -> Unit
) {
    val scope = rememberCoroutineScope()
    val abrirEnlace = rememberAbrirEnlace()
    val perfil by store.perfil.collectAsState(initial = Perfil())
    var seleccionada by remember { mutableStateOf<Prenda?>(null) }
    var talla by remember { mutableStateOf("") }
    // Tienda elegida para el aviso «¿Te quedará?» (v5).
    var tienda by remember { mutableStateOf(tiendasComparables.first()) }
    // Capa gráfica que captura la composición (foto + prenda) para guardarla.
    val capaPrueba = rememberGraphicsLayer()

    val prenda = seleccionada
    if (prenda == null) {
        Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
            Text("Probador", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("Elige una prenda de ejemplo para míratela puesta:")
            if (perfil.tieneAlgunaFoto) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            store.guardarRotacionFoto(perfil.rotacionFoto + 90)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Girar foto") }
            }
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(catalogo) { p ->
                    Card(
                        modifier = Modifier.clickable {
                            seleccionada = p
                            talla = p.tallas[p.tallas.size / 2]
                        }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            MiniaturaPrenda(p)
                            Spacer(Modifier.height(8.dp))
                            Text(p.nombre, fontWeight = FontWeight.Bold)
                            Text("${p.colorNombre} · ${p.precio}")
                            Text(p.tienda, color = Color.Gray)
                        }
                    }
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = { seleccionada = null }) { Text("← Volver al catálogo") }
            Text(prenda.nombre, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("${prenda.colorNombre} · ${prenda.precio} · ${prenda.tienda}")
            if (prenda.urlCompra.isNotBlank()) {
                Button(onClick = { abrirEnlace(prenda.urlCompra) }) {
                    Text("Comprar en ${prenda.tienda}")
                }
            }
            if (perfil.fotoFrente.isBlank()) {
                Text(
                    "⚠️ Para probártela con IA primero sube tu foto en la pestaña «Mi yo».",
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold
                )
            }
            Text("👇 Baja hasta abajo del todo para probártela con IA realista.")

            Text("¿Desde dónde te miras?", fontWeight = FontWeight.Bold)
            SelectorVista(vista, onVistaChange)

            Simulacion(
                perfil = perfil,
                prenda = prenda,
                talla = talla,
                ajuste = ajuste,
                onAjusteChange = onAjusteChange,
                vista = vista,
                zoom = zoomFoto,
                capa = capaPrueba
            )

            if (perfil.tieneAlgunaFoto) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            store.guardarRotacionFoto(perfil.rotacionFoto + 90)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Girar foto") }
            }

            Text("Elige tu talla:", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                prenda.tallas.forEach { t ->
                    FilterChip(
                        selected = talla == t,
                        onClick = { talla = t },
                        label = { Text(t) }
                    )
                }
            }

            // Diferenciación v5: «¿Te quedará?» según tu pasaporte y la tienda.
            Text("¿En qué tienda la mirarías?", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tiendasComparables.forEach { t ->
                    FilterChip(
                        selected = tienda == t,
                        onClick = { tienda = t },
                        label = { Text(t) }
                    )
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("¿Te quedará?", fontWeight = FontWeight.Bold)
                    val aviso = avisoTeQuedara(prenda, tienda, perfil)
                    if (aviso != null) {
                        Text(aviso)
                    } else {
                        Text("Guarda tu talla en «Mi yo» y te diremos qué talla probar en cada tienda.")
                    }
                    Text(
                        "Aviso orientativo según tu pasaporte de tallas, no una medida exacta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                }
            }

            Text("Ajusta la prenda sobre tu foto:", fontWeight = FontWeight.Bold)
            Text("Mantén pulsada la prenda y arrástrala para colocarla, o usa los deslizadores de abajo.")
            Text("Para verte de cerca usa los botones de zoom de la foto ( + / − ): acercan la foto entera, no la prenda. La página se sigue pudiendo bajar con normalidad.")
            Text("Tamaño: ${(ajuste.escala * 100).toInt()} %")
            Slider(
                value = ajuste.escala,
                onValueChange = { onAjusteChange(ajuste.copy(escala = it)) },
                valueRange = 0.6f..1.5f,
                modifier = Modifier.fillMaxWidth()
            )
            Text("Posición vertical: ${(ajuste.offsetY * 100).toInt()} %")
            Slider(
                value = ajuste.offsetY,
                onValueChange = { onAjusteChange(ajuste.copy(offsetY = it)) },
                valueRange = -0.35f..0.35f,
                modifier = Modifier.fillMaxWidth()
            )
            Text("Posición horizontal: ${(ajuste.offsetX * 100).toInt()} %")
            Slider(
                value = ajuste.offsetX,
                onValueChange = { onAjusteChange(ajuste.copy(offsetX = it)) },
                valueRange = -0.35f..0.35f,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { onAjusteChange(AjustePrenda()) }) {
                Text("Restablecer ajustes")
            }

            // Zoom de la FOTO con botones (v6): sin gestos de pellizco,
            // para que el scroll de la página funcione siempre.
            Text("Zoom de la foto: ${(zoomFoto.escala * 100).toInt()} %", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val nueva = (zoomFoto.escala - 0.25f).coerceAtLeast(1f)
                        onZoomChange(
                            if (nueva <= 1f) ZoomFoto()
                            else zoomFoto.copy(escala = nueva)
                        )
                    }
                ) { Text("− Alejar") }
                OutlinedButton(
                    onClick = {
                        onZoomChange(
                            zoomFoto.copy(
                                escala = (zoomFoto.escala + 0.25f).coerceAtMost(4f)
                            )
                        )
                    }
                ) { Text("+ Acercar") }
                if (zoomFoto != ZoomFoto()) {
                    OutlinedButton(onClick = { onZoomChange(ZoomFoto()) }) {
                        Text("Restablecer vista")
                    }
                }
            }

            Button(
                onClick = {
                    scope.launch {
                        try {
                            snackbar.showSnackbar(guardarPrueba(capaPrueba))
                        } catch (e: Exception) {
                            snackbar.showSnackbar("No se pudo guardar la prueba, inténtalo otra vez.")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Guardar prueba") }

            TarjetaPruebaIa(
                iaStore = iaStore,
                compras = compras,
                snackbar = snackbar,
                perfil = perfil,
                prenda = prenda,
                vista = vista
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Simulación visual, no es tu talla exacta. Sirve para hacerte una idea de cómo te quedaría.",
                    modifier = Modifier.padding(14.dp),
                    fontWeight = FontWeight.Bold
                )
            }
            if (perfil.fotoDe(vista).isBlank()) {
                Text("Consejo: añade tu foto ${vista.etiqueta.lowercase()} en «Mi yo» para verte desde esta vista.")
            }
        }
    }
}

/**
 * Simulación v6: sobre la foto del usuario (la de la vista elegida:
 * frente, lado o espaldas) se dibuja la SILUETA de la prenda con Canvas,
 * en el color de la prenda, escalada según la talla y los ajustes de
 * tamaño/posición de la sesión.
 *
 * Gestos: SOLO mantener pulsada la prenda y arrastrarla
 * (detectDragGesturesAfterLongPress) para moverla. No hay ningún detector
 * de transformación/pellizco sobre la simulación: detectTransformGestures
 * consumía también los arrastres normales y la página no podía bajar con
 * una prenda elegida (fallo confirmado en la v5). El arrastre normal hace
 * scroll de la página siempre, y el zoom de la foto se hace con los
 * botones + / − y «Restablecer vista» del Probador, que escriben en
 * [ZoomFoto]; aquí el zoom solo se APLICA como capa gráfica sobre todo el
 * contenido (foto + prenda), sin interceptar toques.
 *
 * Toda la composición (con el zoom aplicado) se graba en [capa] para
 * poder guardarla con «Guardar prueba».
 */
@Composable
private fun Simulacion(
    perfil: Perfil,
    prenda: Prenda,
    talla: String,
    ajuste: AjustePrenda,
    onAjusteChange: (AjustePrenda) -> Unit,
    vista: VistaFoto,
    zoom: ZoomFoto,
    capa: GraphicsLayer
) {
    // Estado siempre fresco dentro del detector de gestos, sin tener que
    // reiniciarlo en cada recomposición.
    val ajusteActual by rememberUpdatedState(ajuste)
    val onAjusteActual by rememberUpdatedState(onAjusteChange)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.6f)
            // ÚNICO gesto sobre la simulación: mantener pulsada la prenda y
            // arrastrar la mueve sin bloquear el scroll normal de la página.
            // El desplazamiento en píxeles se pasa a fracción del tamaño de
            // la foto, que es la unidad de offsetX/offsetY (los mismos
            // rangos que los deslizadores).
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress { change, dragAmount ->
                    change.consume()
                    val actual = ajusteActual
                    onAjusteActual(
                        actual.copy(
                            offsetX = (actual.offsetX + dragAmount.x / size.width)
                                .coerceIn(-0.35f, 0.35f),
                            offsetY = (actual.offsetY + dragAmount.y / size.height)
                                .coerceIn(-0.35f, 0.35f)
                        )
                    )
                }
            }
            .drawWithContent {
                capa.record { this@drawWithContent.drawContent() }
                drawLayer(capa)
            }
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFF3E7E2))
    ) {
        // Zoom de la foto (v6): capa gráfica con la escala y el
        // desplazamiento elegidos con los botones + / −. Al ser solo una
        // transformación de dibujo, no consume gestos: el scroll de la
        // página y el arrastre tras pulsación larga siguen funcionando.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom.escala
                    scaleY = zoom.escala
                    translationX = zoom.offsetX
                    translationY = zoom.offsetY
                }
        ) {
            ContenidoSimulacion(
                perfil = perfil,
                prenda = prenda,
                talla = talla,
                ajuste = ajuste,
                vista = vista,
                etiqueta = "${prenda.nombre} · Talla $talla"
            )
        }
    }
}

/**
 * Contenido visual de una simulación (foto + silueta + etiqueta), sin
 * gestos ni captura: lo comparten el Probador (dentro de [Simulacion]) y
 * el comparador de tiendas (v5), donde basta con ver la prenda puesta.
 */
@Composable
private fun BoxScope.ContenidoSimulacion(
    perfil: Perfil,
    prenda: Prenda,
    talla: String,
    ajuste: AjustePrenda,
    vista: VistaFoto,
    etiqueta: String
) {
        val rutaFoto = perfil.fotoDe(vista)
        if (rutaFoto.isNotBlank()) {
            FotoInterna(
                ruta = rutaFoto,
                version = perfil.fotosVersion,
                contentDescription = "Tu foto ${vista.etiqueta.lowercase()} con la prenda",
                modifier = Modifier.fillMaxSize(),
                rotacion = perfil.rotacionFoto
            )
        } else {
            Text(
                "Sin foto ${vista.etiqueta.lowercase()}: añádela en «Mi yo»",
                modifier = Modifier.align(Alignment.Center),
                color = Color.Gray
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            // Zona base según el tipo de prenda (fracciones del alto de la foto).
            val (topBase, altoBase) = when (prenda.tipo) {
                TipoPrenda.PANTALON -> 0.52f to 0.44f
                TipoPrenda.ARRIBA -> 0.16f to 0.40f
                TipoPrenda.COMPLETA -> 0.16f to 0.72f
            }
            val factor = factorTalla(prenda, talla) * ajuste.escala
            // El pantalón sale un 25 % más estrecho que el resto de prendas
            // para que encaje mejor sobre las piernas sin tanto ajuste.
            val anchoBase = if (prenda.tipo == TipoPrenda.PANTALON) 0.62f * 0.75f else 0.62f
            val ancho = (size.width * anchoBase * factor)
                .coerceIn(size.width * 0.15f, size.width * 1.15f)
            val alto = (size.height * altoBase * factor)
                .coerceIn(size.height * 0.15f, size.height * 1.1f)
            val izquierda = size.width / 2f + ajuste.offsetX * size.width - ancho / 2f
            val arriba = size.height * topBase + ajuste.offsetY * size.height
            dibujarSilueta(
                siluetaDe(prenda), prenda.color, izquierda, arriba, ancho, alto,
                trasera = vista == VistaFoto.ESPALDAS
            )
        }

        Text(
            etiqueta,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(10.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            color = Color.White
        )
}

/**
 * Simulación sin gestos ni captura, para el comparador: la foto de la
 * vista elegida con la silueta de la prenda y una etiqueta libre (tienda
 * y precio). Aplica el mismo zoom de foto que el Probador (solo como
 * capa gráfica, sin interceptar toques, para no romper el scroll).
 */
@Composable
private fun SimulacionVisual(
    perfil: Perfil,
    prenda: Prenda,
    talla: String,
    vista: VistaFoto,
    zoom: ZoomFoto,
    etiqueta: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.6f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFF3E7E2))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom.escala
                    scaleY = zoom.escala
                    translationX = zoom.offsetX
                    translationY = zoom.offsetY
                }
        ) {
            ContenidoSimulacion(
                perfil = perfil,
                prenda = prenda,
                talla = talla,
                ajuste = AjustePrenda(),
                vista = vista,
                etiqueta = etiqueta
            )
        }
    }
}

/* ---------------- Compara (v5): la misma prenda en 3 tiendas ---------------- */

@Composable
private fun PantallaCompara(
    store: PerfilStore,
    iaStore: IaStore,
    compras: GestorCompras,
    snackbar: SnackbarHostState,
    vista: VistaFoto,
    onVistaChange: (VistaFoto) -> Unit,
    zoomFoto: ZoomFoto,
    onZoomChange: (ZoomFoto) -> Unit
) {
    val perfil by store.perfil.collectAsState(initial = Perfil())
    var seleccionada by remember { mutableStateOf<Prenda?>(null) }
    val prenda = seleccionada

    if (prenda == null) {
        Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
            Text("Compara", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("Elige una prenda y míratela puesta en 3 tiendas a la vez, con el precio de cada una. Esto no lo hace ningún otro probador.")
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(catalogo) { p ->
                    Card(
                        modifier = Modifier.clickable { seleccionada = p }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            MiniaturaPrenda(p)
                            Spacer(Modifier.height(8.dp))
                            Text(p.nombre, fontWeight = FontWeight.Bold)
                            Text("${p.colorNombre} · desde ${ofertasCompara(p).minBy { it.valor }.precio}")
                            Text("3 tiendas", color = Color.Gray)
                        }
                    }
                }
            }
        }
    } else {
        val talla = tallaParaComparar(prenda, perfil)
        val ofertas = ofertasCompara(prenda)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = { seleccionada = null }) { Text("← Volver al catálogo") }
            Text(prenda.nombre, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("¿Desde dónde te miras?", fontWeight = FontWeight.Bold)
            SelectorVista(vista, onVistaChange)
            Text("La misma prenda en 3 tiendas, puesta sobre tu foto. Desliza para verlas:")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val nueva = (zoomFoto.escala - 0.25f).coerceAtLeast(1f)
                        onZoomChange(
                            if (nueva <= 1f) ZoomFoto()
                            else zoomFoto.copy(escala = nueva)
                        )
                    }
                ) { Text("− Alejar") }
                OutlinedButton(
                    onClick = {
                        onZoomChange(
                            zoomFoto.copy(
                                escala = (zoomFoto.escala + 0.25f).coerceAtMost(4f)
                            )
                        )
                    }
                ) { Text("+ Acercar") }
                if (zoomFoto != ZoomFoto()) {
                    OutlinedButton(onClick = { onZoomChange(ZoomFoto()) }) {
                        Text("Restablecer vista")
                    }
                }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(4.dp)
            ) {
                items(ofertas) { oferta ->
                    Column(modifier = Modifier.width(280.dp)) {
                        SimulacionVisual(
                            perfil = perfil,
                            prenda = prenda,
                            talla = talla,
                            vista = vista,
                            zoom = zoomFoto,
                            etiqueta = "${oferta.tienda} · ${oferta.precio}"
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${oferta.tienda} · ${oferta.precio}",
                            fontWeight = FontWeight.Bold
                        )
                        val aviso = avisoTeQuedara(prenda, oferta.tienda, perfil)
                        if (aviso != null) {
                            Text(aviso, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                        }
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Precios de ejemplo para el prototipo. La gracia de Miratela: no tienes que ir tienda por tienda, aquí las ves todas puestas en ti.",
                    modifier = Modifier.padding(14.dp),
                    fontWeight = FontWeight.Bold
                )
            }
            TarjetaPruebaIa(
                iaStore = iaStore,
                compras = compras,
                snackbar = snackbar,
                perfil = perfil,
                prenda = prenda,
                vista = vista
            )
            if (perfil.fotoDe(vista).isBlank()) {
                Text("Consejo: añade tu foto ${vista.etiqueta.lowercase()} en «Mi yo» para verte desde esta vista.")
            }
        }
    }
}

/** Oscurece un color multiplicando sus componentes (para bordes y detalles). */
private fun oscurecer(color: Color, factor: Float = 0.62f): Color = Color(
    red = color.red * factor,
    green = color.green * factor,
    blue = color.blue * factor,
    alpha = color.alpha
)

/**
 * Dibuja la silueta de la prenda dentro del rectángulo dado (left/top/w/h en
 * píxeles), rellena con el color de la prenda semitransparente y bordeada en
 * el mismo color oscurecido. Las formas están definidas en coordenadas
 * normalizadas 0..1 sobre ese rectángulo.
 * Con [trasera] = true (vista de espaldas, v6) se dibuja la variante
 * trasera simple: sin cuello redondo ni bolsillo canguro delanteros, y el
 * pantalón con sus dos bolsillos traseros.
 */
private fun DrawScope.dibujarSilueta(
    silueta: Silueta,
    color: Color,
    left: Float,
    top: Float,
    w: Float,
    h: Float,
    trasera: Boolean = false
) {
    fun x(nx: Float) = left + nx * w
    fun y(ny: Float) = top + ny * h
    fun pathDe(vararg puntos: Pair<Float, Float>): Path = Path().apply {
        puntos.forEachIndexed { i, (nx, ny) ->
            if (i == 0) moveTo(x(nx), y(ny)) else lineTo(x(nx), y(ny))
        }
        close()
    }

    val relleno = color.copy(alpha = 0.8f)
    val borde = oscurecer(color)
    val grosor = 3.dp.toPx()

    when (silueta) {
        Silueta.PANTALON -> {
            val cuerpo = pathDe(
                0.14f to 0.00f, 0.86f to 0.00f, 0.96f to 1.00f, 0.60f to 1.00f,
                0.50f to 0.32f, 0.40f to 1.00f, 0.04f to 1.00f
            )
            drawPath(cuerpo, relleno)
            drawPath(cuerpo, borde, style = Stroke(width = grosor))
            // Cinturilla.
            drawLine(
                borde, Offset(x(0.145f), y(0.08f)), Offset(x(0.855f), y(0.08f)),
                strokeWidth = grosor
            )
            if (trasera) {
                // Bolsillos traseros (solo en la vista de espaldas).
                val bolsilloIzq = pathDe(
                    0.20f to 0.14f, 0.42f to 0.14f, 0.40f to 0.30f, 0.22f to 0.30f
                )
                val bolsilloDer = pathDe(
                    0.58f to 0.14f, 0.80f to 0.14f, 0.78f to 0.30f, 0.60f to 0.30f
                )
                drawPath(bolsilloIzq, borde, style = Stroke(width = grosor))
                drawPath(bolsilloDer, borde, style = Stroke(width = grosor))
            }
        }

        Silueta.CAMISETA -> {
            val cuerpo = pathDe(
                0.33f to 0.02f, 0.40f to 0.09f, 0.60f to 0.09f, 0.67f to 0.02f,
                0.86f to 0.10f, 1.00f to 0.36f, 0.79f to 0.46f, 0.73f to 0.31f,
                0.73f to 1.00f, 0.27f to 1.00f, 0.27f to 0.31f, 0.21f to 0.46f,
                0.00f to 0.36f, 0.14f to 0.10f
            )
            drawPath(cuerpo, relleno)
            drawPath(cuerpo, borde, style = Stroke(width = grosor))
            if (trasera) {
                // De espaldas no hay cuello redondo: solo la línea recta
                // del cuello trasero.
                drawLine(
                    borde, Offset(x(0.40f), y(0.09f)), Offset(x(0.60f), y(0.09f)),
                    strokeWidth = grosor
                )
            } else {
                // Cuello redondo delantero.
                val cuello = Path().apply {
                    moveTo(x(0.40f), y(0.09f))
                    quadraticBezierTo(x(0.50f), y(0.22f), x(0.60f), y(0.09f))
                }
                drawPath(cuello, borde, style = Stroke(width = grosor))
            }
        }

        Silueta.SUDADERA -> {
            if (!trasera) {
                // Capucha detrás del cuello (solo se insinúa de frente).
                drawOval(
                    color = oscurecer(color, 0.8f).copy(alpha = 0.8f),
                    topLeft = Offset(x(0.30f), y(-0.03f)),
                    size = Size(w * 0.40f, h * 0.20f)
                )
            }
            val cuerpo = pathDe(
                0.35f to 0.08f, 0.65f to 0.08f, 0.83f to 0.15f, 0.97f to 0.92f,
                0.83f to 0.97f, 0.75f to 0.48f, 0.75f to 1.00f, 0.25f to 1.00f,
                0.25f to 0.48f, 0.17f to 0.97f, 0.03f to 0.92f, 0.17f to 0.15f
            )
            drawPath(cuerpo, relleno)
            drawPath(cuerpo, borde, style = Stroke(width = grosor))
            if (trasera) {
                // Espalda lisa: línea recta del cuello, sin bolsillo.
                drawLine(
                    borde, Offset(x(0.35f), y(0.08f)), Offset(x(0.65f), y(0.08f)),
                    strokeWidth = grosor
                )
            } else {
                // Bolsillo canguro delantero.
                val bolsillo = pathDe(
                    0.38f to 0.72f, 0.62f to 0.72f, 0.58f to 0.92f, 0.42f to 0.92f
                )
                drawPath(bolsillo, borde, style = Stroke(width = grosor))
            }
        }

        Silueta.VESTIDO -> {
            val cuerpo = pathDe(
                0.37f to 0.00f, 0.63f to 0.00f, 0.585f to 0.32f, 0.90f to 1.00f,
                0.10f to 1.00f, 0.415f to 0.32f
            )
            drawPath(cuerpo, relleno)
            drawPath(cuerpo, borde, style = Stroke(width = grosor))
            // Cintura.
            drawLine(
                borde, Offset(x(0.415f), y(0.32f)), Offset(x(0.585f), y(0.32f)),
                strokeWidth = grosor
            )
        }
    }
}
