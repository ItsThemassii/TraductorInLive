# Traductor en vivo (Android)

App de cámara que **lee el texto que ves y pone la traducción encima, en el mismo lugar**, en tiempo real. No toma ni guarda fotos: cada imagen se analiza en memoria y se descarta.

Por ejemplo, apuntas a un letrero que dice `A GOAL WITHOUT A PLAN IS JUST A WISH` y en la pantalla ves `UNA META SIN UN PLAN ES SOLO UN DESEO`, con el mismo tamaño y colores parecidos al letrero.

Esta guía explica, paso a paso y para principiantes, cómo está hecha la app y cómo compilarla.

---

## Índice
1. [Qué hace la app](#1-qué-hace-la-app)
2. [Herramientas que se usaron](#2-herramientas-que-se-usaron)
3. [Preparar la computadora](#3-preparar-la-computadora)
4. [Compilar e instalar en el teléfono](#4-compilar-e-instalar-en-el-teléfono)
5. [Cómo funciona por dentro, paso a paso](#5-cómo-funciona-por-dentro-paso-a-paso)
6. [Problemas que aparecieron y cómo se resolvieron](#6-problemas-que-aparecieron-y-cómo-se-resolvieron)
7. [Mapa de archivos](#7-mapa-de-archivos)
8. [Privacidad](#8-privacidad)
9. [Ideas para seguir](#9-ideas-para-seguir)

---

## 1. Qué hace la app

La app tiene **dos modos**, que se eligen abajo en la pantalla:

- **En vivo**: traduce al instante lo que ves con la cámara, sin tomar foto.
- **Foto**: tomas una foto y la app la lee con la **máxima precisión** posible. Luego puedes acercar la imagen, tocar cualquier texto para ver el original y la traducción, y **corregir** una palabra mal leída para que se vuelva a traducir. La foto solo vive en memoria y se borra al cerrarla.

Además:

- En el modo Foto, un **marco animado** muestra exactamente lo que saldrá en la foto, y un indicador que gira con el teléfono avisa si saldrá **vertical u horizontal**. Si la foto sale de lado o inclinada, la app detecta la dirección del texto y dibuja cada traducción con la misma inclinación.
- **Zoom** como la cámara del teléfono (por ejemplo 0.6 · 1x · 2 · 5 · 10, según cada celular), con botones o pellizcando la pantalla.
- El botón de **orientación** (abajo a la derecha) cambia entre Automática, Vertical y Horizontal sin entrar a Ajustes.
- Coloca cada traducción **exactamente encima** del renglón original, con un fondo casi opaco del color del letrero.
- Las traducciones **se quedan pegadas al texto** aunque muevas un poco el teléfono.
- Elige idiomas de origen y destino (por ejemplo *Japonés → Inglés*), con botón para intercambiarlos.
- **No traduce lo obvio**: palabras que ya están en tu idioma, marcas (Facebook, YouTube…) y direcciones web.
- Toca la pantalla para **enfocar** en ese punto, como una cámara normal.
- Funciona en **vertical y horizontal**.
- Menú ⋮ con **Ajustes** (calidad, orientación, filtros), **Personalización** (colores, fuente, opacidad, color de acento), copiar traducciones y "Acerca de".
- Linterna y botón de pausa.
- Después de descargar cada idioma la primera vez, **funciona sin internet**.

Idiomas que se pueden leer: inglés, español, francés, alemán, italiano, portugués, neerlandés, japonés, chino, coreano e hindi. Además se puede traducir **hacia** ruso y árabe.

---

## 2. Herramientas que se usaron

| Herramienta | Para qué sirve |
|---|---|
| **Kotlin** | El lenguaje de programación de la app. |
| **Jetpack Compose** (Material 3) | Dibuja la interfaz: botones, menús, pantallas de ajustes. |
| **CameraX** | Muestra la cámara y entrega cada imagen para analizarla. |
| **ML Kit Text Recognition** (Google) | Lee el texto de la imagen (esto se llama *OCR*). Funciona dentro del teléfono. |
| **ML Kit Translation** | Traduce el texto dentro del teléfono, sin enviar nada a internet. |
| **ML Kit Language ID** | Detecta en qué idioma está un texto, para no traducir lo que ya está en tu idioma. |
| **Giroscopio** del teléfono | Mide cuánto giras el teléfono para mover las traducciones al mismo ritmo que la imagen. |
| **Gradle** | Compila el código y lo convierte en un APK instalable. |

---

## 3. Preparar la computadora

Estas instrucciones son para **Windows**. Necesitas:

### 3.1 Java (JDK 17)
Abre PowerShell y ejecuta:
```powershell
winget install --source winget Microsoft.OpenJDK.17
```

### 3.2 Android SDK
La forma más fácil es instalar **[Android Studio](https://developer.android.com/studio)**, que trae el SDK. Al abrirlo por primera vez, deja que descargue lo que pide y acepta las licencias.

Si no quieres Android Studio, puedes instalar solo las *command-line tools* y luego:
```powershell
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
```
```powershell
sdkmanager --licenses
```

### 3.3 Decirle a Gradle dónde está el SDK
Crea un archivo llamado `local.properties` en la carpeta del proyecto con una línea como esta (cambia `TU_USUARIO`):
```
sdk.dir=C\:\\Users\\TU_USUARIO\\AppData\\Local\\Android\\Sdk
```
Este archivo es personal y **no se sube a GitHub** (está en `.gitignore`).

> **Si aparece un error `PKIX` o de certificados SSL** al descargar cosas (pasa con algunos antivirus o redes de empresa), ejecuta esto antes de compilar para que Java use los certificados de Windows:
> ```powershell
> $env:JAVA_TOOL_OPTIONS = "-Djavax.net.ssl.trustStoreType=Windows-ROOT"
> ```

---

## 4. Compilar e instalar en el teléfono

### 4.1 Preparar el teléfono
1. Ve a **Ajustes → Acerca del teléfono** y toca 7 veces **Número de compilación** (en Xiaomi: **Versión de MIUI/HyperOS**). Así se activan las *Opciones de desarrollador*.
2. En **Opciones de desarrollador** activa **Depuración USB** (en Xiaomi también **Instalar vía USB**).
3. Conecta el teléfono por cable y acepta el mensaje "¿Permitir depuración USB?".

### 4.2 Compilar
Desde la carpeta del proyecto:
```powershell
.\gradlew.bat assembleDebug
```
El APK queda en `app\build\outputs\apk\debug\app-debug.apk`.

### 4.3 Instalar
```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```
Si el teléfono pregunta si quieres instalar la app, acepta. Si sale `INSTALL_FAILED_USER_RESTRICTED`, es porque se rechazó ese mensaje: vuelve a ejecutar el comando y acepta.

### 4.4 Primer uso
1. Abre **Traductor en vivo** y dale permiso de cámara.
2. Espera a que diga que el idioma está listo (la primera vez descarga el modelo de traducción, unos 30 MB por idioma).
3. Apunta a un texto.

---

## 5. Cómo funciona por dentro, paso a paso

Cada vez que la cámara entrega una imagen (varias veces por segundo) pasa esto:

```
Cámara → Leer texto (OCR) → Armar frases → Seguir cada renglón → Traducir → Dibujar encima
                                             ↑
                                    Giroscopio (movimiento)
```

### Paso 1: La cámara entrega la imagen
`camera/CameraPreview.kt` usa **CameraX** para mostrar la vista previa y, en paralelo, pasar cada imagen al analizador. No hay botón de foto: la imagen solo existe en memoria unos milisegundos.

### Paso 2: Convertir coordenadas
La imagen del sensor no tiene el mismo tamaño ni la misma orientación que la pantalla. `vision/Transforms.kt` calcula las **matrices** (fórmulas de conversión) que dicen "este píxel de la imagen corresponde a este punto de la pantalla". La rotación se deduce de esa misma matriz, así funciona igual en vertical y en horizontal. Sin este paso las traducciones salían en otro lugar.

### Paso 3: Leer el texto (OCR)
`vision/TextAnalyzer.kt` le pasa la imagen a **ML Kit**, que devuelve cada renglón de texto con sus cuatro esquinas. `vision/LineGeometry.kt` comprueba que esas esquinas estén bien convertidas a la pantalla y calcula el centro, el tamaño y la inclinación de cada renglón.

### Paso 4: Tomar los colores
`vision/ColorSampler.kt` mira una cuadrícula de puntos dentro de cada renglón. Separa los puntos claros de los oscuros: el grupo más grande es el **fondo** y el otro es la **letra**. Así la traducción se dibuja con colores parecidos al letrero original.

### Paso 5: Armar las frases
ML Kit a veces agrupa un mismo letrero de forma distinta en cada imagen (una vez en 1 bloque, otra en 4, o desordenado). Eso hacía que la traducción cambiara aunque la cámara estuviera quieta.

Por eso `vision/PhraseBuilder.kt` arma las frases por su cuenta:
1. Dos renglones son de la misma frase si tienen letra de tamaño parecido y están uno debajo del otro o uno al lado del otro.
2. Los ordena como se lee: de arriba a abajo y de izquierda a derecha.
3. Corta la frase donde termina una oración (`. ! ?`) o donde claramente empieza otra.

Se traduce la **frase completa** (no renglón por renglón) porque así la traducción tiene sentido.

### Paso 6: Seguir cada renglón entre imágenes
`tracking/TextTracker.kt` reconoce que el renglón de esta imagen es el mismo de la anterior (por texto parecido y posición cercana) y le da una identidad. Esto permite:
- **No temblar**: si el renglón se movió muy poco, la caja casi no se mueve (zona muerta).
- **No parpadear**: un renglón tiene que verse en 2 imágenes antes de mostrarse y se borra si desaparece en varias seguidas.
- **No cambiar por errores sueltos**: `tracking/PhraseStabilizer.kt` hace una *votación*. Si el OCR lee "WISA" una vez en lugar de "WISH", no gana la votación y la traducción no cambia. Además, un renglón solo cambia de frase si la nueva aparece 4 veces seguidas.

### Paso 7: Moverse con el teléfono (giroscopio)
El OCR tarda cerca de medio segundo. Mientras tanto, si mueves el teléfono, el texto se desplaza en la pantalla. `motion/MotionSensor.kt` lee el **giroscopio** y calcula cuántos píxeles se movió la imagen; las cajas se mueven lo mismo, así siguen pegadas al texto.

`tracking/GainCalibrator.kt` **aprende** automáticamente cuánto mover las cajas por cada grado de giro, comparando lo que dijo el giroscopio con lo que vio el OCR.

### Paso 8: Traducir
`translation/TranslationManager.kt`:
1. Revisa con `translation/TextFilter.kt` si vale la pena traducir (no traduce marcas ni direcciones web).
2. Detecta el idioma: si el texto ya está en tu idioma, lo omite.
3. Traduce con ML Kit y guarda el resultado en memoria para no repetir el trabajo.
4. Si la traducción es igual al original (por ejemplo "Hotel" → "Hotel"), no la muestra.

Luego `translation/LineSplitter.kt` reparte las palabras traducidas entre los renglones originales, en proporción al largo de cada uno.

### Paso 9: Dibujar encima
`ui/TranslationOverlay.kt` dibuja, para cada renglón, una caja redondeada con la misma inclinación y la traducción dentro. El tamaño de letra se ajusta para que el texto **quepa exacto** en la caja: primero se estrecha un poco la letra y, si no alcanza, se achica.

### Paso 10: El modo Foto (precisión máxima)
En el modo en vivo la imagen es pequeña y hay que leer rápido. En el modo Foto hay tiempo, así que se hace todo con más cuidado:
1. `camera/CameraPreview.kt` toma la foto en **máxima calidad** y la guarda solo en memoria, nunca en un archivo.
2. `vision/PhotoReader.kt` lee la foto completa en alta resolución.
3. Cada renglón **pequeño o dudoso** (el OCR dice qué tan seguro está) se recorta, se **amplía** y se vuelve a leer. La segunda lectura se usa solo si el OCR está más seguro y el texto se parece al de la primera.
4. Las palabras partidas con guion al final del renglón se unen ("transla-" + "tion" → "translation").
5. `translation/TranslationManager.kt` traduce los textos **TODO EN MAYÚSCULAS** pasándolos antes a minúsculas normales, porque el traductor se equivoca mucho más con mayúsculas. Al final la traducción se vuelve a poner en mayúsculas.
6. `ui/PhotoResultScreen.kt` muestra la foto con las traducciones encima. Se puede acercar, ver el original y corregir cualquier texto a mano.

### Paso 11: Interfaz y ajustes
- `ui/CameraScreen.kt`: pantalla principal (barra de idiomas, menú ⋮, linterna, pausa, copiar, tocar para enfocar).
- `ui/SettingsScreen.kt`: ajustes y personalización.
- `settings/AppSettings.kt`: guarda tus preferencias en el teléfono.

---

## 6. Problemas que aparecieron y cómo se resolvieron

| Problema | Causa | Solución |
|---|---|---|
| No aparecía ninguna traducción | El OCR tardaba ~550 ms y las detecciones se descartaban por "viejas" a los 400 ms | Se cambió el límite de tiempo por un conteo de imágenes perdidas y se agregó el giroscopio |
| Traducciones diminutas y arriba de la pantalla | Se usaba mal la matriz de CameraX | Se rehízo la cadena de conversión de coordenadas (`Transforms.kt`) |
| Cajas verticales en el borde | Las esquinas de ML Kit venían en otro sistema de coordenadas | Se prueban varias conversiones y se elige la que coincide con el recuadro |
| Las cajas casi no seguían el movimiento | La estabilización óptica (OIS) del teléfono cancela el temblor de la mano | Filtro de suavizado y aprendizaje solo con movimientos grandes |
| En horizontal, cajas altas y letra diminuta | La rotación que informaba la cámara era incorrecta | La rotación se calcula a partir de la matriz |
| La traducción cambiaba con la cámara quieta | ML Kit agrupaba y ordenaba el letrero distinto en cada imagen | Frases armadas por posición (`PhraseBuilder.kt`) + votación |

---

## 7. Mapa de archivos

Todo el código está en `app/src/main/java/com/traductor/camara/`:

```
MainActivity.kt            Arranque, permiso de cámara, navegación y orientación
camera/
  CameraPreview.kt         Vista de cámara, enfoque al tocar, linterna
  CameraOptics.kt          Distancia focal del lente (para el giroscopio)
vision/
  TextAnalyzer.kt          Analiza cada imagen: OCR + frases + colores
  Transforms.kt            Conversión de coordenadas imagen ↔ pantalla
  LineGeometry.kt          Posición, tamaño e inclinación de cada renglón
  PhraseBuilder.kt         Agrupa renglones en frases
  PhotoReader.kt           Lectura precisa de la foto (con relectura ampliada)
  ColorSampler.kt          Color de fondo y de letra
  RecognizerFactory.kt     Elige el lector según el alfabeto (latino, japonés…)
tracking/
  TextTracker.kt           Sigue cada renglón entre imágenes
  PhraseStabilizer.kt      Votación para que la frase no cambie por errores
  GainCalibrator.kt        Aprende cuánto mover las cajas con el giroscopio
  TextSimilarity.kt        Mide qué tan parecidos son dos textos
motion/
  MotionSensor.kt          Lee el giroscopio
translation/
  TranslationManager.kt    Traduce, detecta idioma y guarda en memoria
  TextFilter.kt            Filtra marcas, direcciones web y traducciones redundantes
  LineSplitter.kt          Reparte la traducción entre los renglones
language/
  Languages.kt             Lista de idiomas
  LanguagePreferences.kt   Recuerda los idiomas elegidos
settings/
  AppSettings.kt           Ajustes y personalización guardados
model/
  Models.kt                Estructuras de datos compartidas
  PhotoModels.kt           Datos del modo Foto
viewmodel/
  CameraViewModel.kt       Une todo: cámara, seguimiento, traducción e interfaz
ui/
  CameraScreen.kt          Pantalla principal (modos En vivo / Foto, orientación)
  PhotoResultScreen.kt     Resultado del modo Foto (zoom, ver original, corregir)
  TranslationOverlay.kt    Dibuja las traducciones encima del texto
  LanguageBar.kt           Barra "Inglés ⇄ Español"
  LanguagePickerSheet.kt   Lista para elegir idioma
  SettingsScreen.kt        Ajustes y personalización
  FocusRing.kt             Animación del anillo de enfoque
  theme/Theme.kt           Colores y fuentes
```

---

## 8. Privacidad

- Las imágenes de la cámara se procesan en memoria y se descartan; **nunca se guardan**.
- El texto y la traducción se procesan **dentro del teléfono**.
- Internet solo se usa para descargar los modelos de idioma la primera vez.

---

## 9. Ideas para seguir

- Agregar más idiomas en `language/Languages.kt`.
- Traducir texto escrito a mano.
- Traducir una foto de la galería.
