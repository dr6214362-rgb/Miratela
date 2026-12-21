# Miratela — portado a iOS (Kotlin Multiplatform + Compose Multiplatform)

Proyecto multiplataforma de Miratela preparado el 2026-12-21 a partir de la
app Android v2.3, siguiendo el plan de
`~/workspace/probador-virtual/ios-port-plan.md` y la estructura que ya
funcionó con Clikyamor. **Todavía no se ha compilado ninguna vez**: la
primera compilación es la de Codemagic (pasos al final).

## Estructura

- `composeApp/` — módulo KMP único (como en Clikyamor no hace falta un
  módulo «comun» aparte: no hay código compartido con otras apps).
  - `src/commonMain/kotlin/com/dieguito/miratela/` — toda la app:
    - `App.kt` — las 5 pantallas (Inicio, Mi yo, Probador, Compara,
      Ajustes), la simulación con Canvas y el comparador. Es el antiguo
      `MainActivity.kt` adaptado.
    - `Catalogo.kt`, `PasaporteTallas.kt`, `Tiendas.kt`,
      `Diferenciacion.kt` — datos y lógica, copiados tal cual (solo un
      arreglo: `String.format` no existe en Kotlin común y se sustituyó
      por redondeo manual en `Diferenciacion.formatoPrecio`).
    - `PerfilStore.kt` e `IaFashn.kt` — portados (ver «Cambios» abajo).
    - `Plataforma.kt` — **todas** las funciones expect/actual en un sitio.
  - `src/androidMain/` — `MainActivity` + actuals Android (Photo Picker,
    MediaStore, Bitmap: el mismo código de la app original).
  - `src/iosMain/` — `MainViewController` + actuals iOS (PHPicker,
    UIImage, PHPhotoLibrary, Ktor Darwin).
  - `src/commonMain/composeResources/files/prendas/` — las 35 fotos de
    prenda (antes assets de Android; ahora recursos Compose, se leen con
    `Res.readBytes`).
- `iosApp/` — proyecto Xcode mínimo (sin Firebase ni nada de Clikyamor):
  SwiftUI → `MainViewController` de Compose, `Config.xcconfig` con
  `BUNDLE_ID=com.dieguito.miratela`, icono generado desde el logo oficial
  e `Info.plist` con los textos de permisos en español +
  `en.lproj/InfoPlist.strings` en inglés.
- `codemagic.yaml` — workflow «Miratela iOS -> TestFlight» (ver abajo).

Versiones: Kotlin 2.0.21, Compose Multiplatform 1.7.3, AGP 8.7.3,
Gradle 8.10.2 (las que funcionaron en Clikyamor, builds 13/14).

## Cambios del portado (qué se tocó y por qué)

1. **Navegación**: fuera Navigation Compose (solo Android). La app ya
   navegaba por pestañas; ahora es un estado `ruta` en `MiratelaApp`.
2. **Selector de fotos**: el Photo Picker devolvía un `Uri` temporal; el
   nuevo `rememberSelectorFoto` (expect/actual) entrega directamente los
   **bytes** de la foto (Android: se leen del Uri al momento; iOS:
   PHPicker con `loadDataRepresentationForTypeIdentifier`). El guardado
   pasa a ser `PerfilStore.guardarFotoDesdeBytes(bytes, vista)`.
3. **Archivos**: `java.io.File` → Okio (`FileSystem.SYSTEM`), igual en
   las dos plataformas. Las rutas se construyen desde
   `directorioArchivos()` (filesDir en Android, Documentos en iOS).
4. **DataStore**: se usa el DataStore Preferences **multiplataforma**
   (1.1.1) creado con `PreferenceDataStoreFactory.createWithPath`. En
   Android la ruta reproduce la del delegado clásico
   (`filesDir/datastore/miratela_local.preferences_pb` y
   `miratela_ia.preferences_pb`), así que **los datos de la app Android
   publicada se conservan** si algún día se compila Android desde aquí.
   Se añadió un contador `fotosVersion` al perfil: sube al guardar/borrar
   fotos y la interfaz lo usa para recargar la imagen aunque la ruta no
   cambie (antes se lograba desactivando la caché de Coil).
5. **Imágenes en pantalla**: Coil 2 → **Coil 3** (`io.coil3.compose.
   AsyncImage`) alimentado con bytes (fotos del usuario y miniaturas de
   prenda). El resultado de la IA se decodifica a `ImageBitmap` con
   expect/actual (BitmapFactory en Android, Skia en iOS).
6. **Red FASHN**: `HttpURLConnection` + `org.json` + `android.util.
   Base64` → **Ktor 3** (OkHttp en Android, Darwin en iOS) +
   kotlinx.serialization + `kotlin.io.encoding.Base64`. El JSON que se
   manda y las claves de respuesta que se aceptan son los mismos.
   La preparación de la foto (rotación, tope 1296 px, JPEG 88) es
   expect/actual: Bitmap en Android (código original) y UIImage en iOS.
7. **Guardar prueba**: expect/actual que recibe la `GraphicsLayer` de la
   composición. Android: el código MediaStore original. iOS: PNG vía
   Skia → `PHPhotoLibrary` (permiso de «solo añadir»).
8. **Enlaces de compra**: `Intent.ACTION_VIEW` / `UIApplication.openURL`
   tras `rememberAbrirEnlace()`.
9. **SDK Android**: este proyecto compila con compileSdk/targetSdk **35**
   (AGP 8.7.3 no acepta 36 sin avisos); la app publicada usa 36 en su
   proyecto propio. Sin impacto funcional. La versión aquí es 1.0 (la
   ficha de App Store Connect ya está creada como 1.0).
10. **Info.plist**: incluye `ITSAppUsesNonExemptEncryption=false`
    (Miratela solo usa HTTPS estándar, cifrado exento). Esto evita que
    Apple pida la declaración de conformidad de exportación en cada
    build (lo que bloqueó el envío automático de la build 114 de
    Clikyamor).

## Pendiente o dudoso (revisar en la primera compilación / primera prueba)

- **Nada de esto se ha compilado.** En esta máquina no se pudo validar:
  no hay SDK de Android y la descarga de Gradle falló (error SSL a
  través del proxy de la máquina virtual), y compilar iOS exige macOS.
  Sí se verificó a mano: los 8 expect tienen su actual en Android y en
  iOS, llaves/paréntesis equilibrados en los 12 archivos Kotlin, y que
  `Info.plist`, `AndroidManifest.xml` y `codemagic.yaml` son válidos.
  La primera compilación de Codemagic dirá qué errores reales quedan;
  con Clikyamor hicieron falta varias rondas, aquí debería ser más
  corto porque la app es mucho más pequeña.
- **PHPicker (iOS)**: el delegado se retiene a mano porque PHPicker lo
  guarda en débil. Si en la primera prueba el selector no devolviera la
  foto, es el primer sitio a mirar (`Plataforma.ios.kt`).
- **Sentido de giro de la foto en iOS**: la rotación se aplica con el
  contexto de UIKit; si la foto saliera girada al contrario que en
  Android, el usuario puede corregirlo con el propio botón «Girar foto»
  de la app, y el arreglo en código es cambiar el signo del ángulo en
  `UIImage.rotada`.
- **DataStore en iOS**: la ruta es `Documentos/<nombre>.preferences_pb`;
  DataStore exige que no haya dos instancias del mismo archivo — los dos
  almacenes son singletons en sus clases, como debe ser.
- **`keyWindow` en iOS** para presentar el selector: funciona, aunque
  está marcado obsoleto desde iOS 13; si diera problemas se pasa a
  buscar el controlador superior de la escena activa.
- **Icono de iOS**: generado por escalado desde el logo de 512 px; el de
  1024 se verá algo blando. Cuando haya un original a 1024, sustituir
  `iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/icon-1024.png`.
- **Firma de Android**: si algún día se genera el AAB desde este
  proyecto, hay que copiar `keystore.properties` a la raíz (el de
  `C:\Miratela`); está en `.gitignore` y **no debe subirse a GitHub**
  (ya pasó una vez con Clikyamor).
- La integración de App Store Connect en Codemagic debe llamarse
  **«Codemagic»** (la misma de Clikyamor) y el grupo de variables
  **«signing»** debe contener `CERTIFICATE_PRIVATE_KEY`. Si el nombre de
  la integración fuera otro, se cambia en `codemagic.yaml`.

## Pasos para Dieguito en su PC (primera compilación)

Igual que se hizo con Clikyamor:

1. **Crear el repo en GitHub**: en github.com, cuenta `dr6214362-rgb`,
   repo **privado** nuevo llamado `miratela` (sin README ni .gitignore,
   vacío).
2. **Subir este proyecto**: copiar la carpeta `miratela` de este portado
   a tu PC (por ejemplo a `C:\Miratela-iOS`) y desde una ventana de
   PowerShell dentro de esa carpeta:
   `git init`, `git add .`, `git commit -m "Miratela multiplataforma: base iOS"`,
   `git remote add origin https://github.com/dr6214362-rgb/miratela.git`,
   `git push -u origin main`.
   (Muse te preparará el script .ps1 como la otra vez si lo prefieres.)
   **Antes de subir**: comprueba que NO hay ningún `keystore.properties`
   ni `*.keystore` dentro de la carpeta.
3. **Crear la app en Codemagic**: codemagic.io → Add application →
   conectar el repo `miratela` → tipo «Other / codemagic.yaml». La cuenta
   ya tiene la integración de App Store Connect «Codemagic» y el grupo
   «signing» de Clikyamor: sirven los mismos.
4. **Lanzar la primera compilación**: workflow «Miratela iOS ->
   TestFlight», rama `main`. El perfil de firma de
   `com.dieguito.miratela` se crea solo en el paso «Fetch or create
   signing files» (`--create`). El arreglo de pila `-Xss256m` ya va en
   el yaml desde el principio.
5. Cuando la build llegue a TestFlight (app «Miratela: probador
   virtual», ID 6849966210, ya creada en App Store Connect), añadirla al
   grupo interno de testers y probarla en el iPhone: selector de fotos
   en «Mi yo», guardar prueba, abrir un enlace de compra y una prueba
   con IA pegando la URL del servidor en Ajustes (la misma de Android:
   https://us-central1-miratela-7442e.cloudfunctions.net/tryOn).

La prueba cerrada de Android (Testers Community) sigue su curso con el
proyecto Android de siempre (`C:\Miratela`); este portado no la toca.
