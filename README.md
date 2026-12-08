# Adeus

**Adeus** es un simulador espacial de creación y observación de universos para Android. Se puede crear un planeta, una estrella o un sistema entero, abrir galaxias procedurales y recorrerlas en nave, y dejar correr el tiempo para ver cómo evolucionan: órbitas, climas, vida y civilizaciones.

Desarrollado por **Lexus YTG**.

## Qué simula

Todo está generado de forma determinista a partir de semillas, así que el mismo universo sale idéntico cada vez y solo se guarda lo que el jugador toca.

- **Cosmos.** Un campo infinito de galaxias con filamentos y vacíos (aproximación de Zel'dovich sobre una grilla desplazada por ruido). Las elípticas se concentran en los nudos y las espirales en el campo abierto.
- **Galaxias.** Espirales, barradas, lenticulares, elípticas e irregulares, con brazos como ondas de densidad de velocidad de patrón fija, masas estelares según la IMF de Kroupa, gradiente de metalicidad y zona galáctica habitable. Se entra en ellas y se vuela hasta cualquier estrella del campo.
- **Estrellas.** Evolución con ajustes analíticos en masa, metalicidad y edad: secuencia principal, rama gigante, rama horizontal, AGB y remanentes (enanas blancas, púlsares, agujeros negros).
- **Sistemas planetarios.** N-cuerpos con integrador Wisdom-Holman en doble precisión, partículas de prueba para el escombro, colisiones, acreción, captura y un Guardián que vigila la conservación de energía y reduce el paso cuando hace falta.
- **Clima.** Balance de energía unidimensional por bandas de latitud con realimentación hielo-albedo, casquetes polares, planetas bola de nieve y ciclos de Milankovitch.
- **Ecosistemas.** Linajes de organismos sobre un mapa de 32 768 celdas, con nutrientes, depredación por tamaños, teoría metabólica, dinámica adaptativa y mutaciones.
- **Civilizaciones.** Un modelo tipo HANDY (población, élites, naturaleza y riqueza) del que salen crecimiento, desigualdad y colapso.
- **Render procedural.** Plantas y animales generados una vez por especie y animados en el vertex shader.

## Cómo se usa

La app abre en un menú con tres entradas:

- **Cargar simulación**: el universo guardado.
- **El ojo** (abajo a la izquierda): modo visitante, con un universo recién nacido y una introducción.
- **El bicho** (arriba a la derecha): abre el juego con el panel de depuración ya desplegado, con tiempos por etapa, memoria, hilos y recolector de basura.

## Requisitos

- Android 8.0 o superior (API 26).
- Arquitectura arm64-v8a.
- OpenGL ES 3.0.
- Pantalla en horizontal.

## Compilar

Hace falta JDK 17, el SDK de Android (plataforma 35), el NDK, `git` y `ant`.

```sh
./build.sh
```

Todo el trabajo de las librerías nativas vive dentro de Gradle (`app/build.gradle`), enganchado a `preBuild`, así que `./gradlew assembleRelease` por sí solo ya hace lo mismo que el script:

1. `clonarLibgdx`: clona libgdx `1.13.1` en `build-natives/`.
2. `compilarLibgdx`: compila `libgdx.so` con el NDK.
3. `nativasGdx`: la copia a `app/src/main/jniLibs/arm64-v8a/`.
4. Compila la app en modo release, firmada con la clave de depuración de Android.

`build.sh` agrega el APK en `dist/Adeus-v<versión>.apk` y la publicación.

Propiedades de Gradle: `-PnativasModo=compilar|maven|nada`, `-PgdxDir=<carpeta>` para usar un checkout de libgdx que ya exista, `-PgdxRepo=<url>` y `-PfirmarDebug=false` para dejar el APK sin firmar.

Opciones:

| Opción | Efecto |
| --- | --- |
| `--publicar` | Sube el APK como release de GitHub (necesita `gh` autenticado o `GH_TOKEN`). |
| `--nativas-maven` | Extrae `libgdx.so` del artefacto oficial en lugar de compilarla. |
| `--sin-nativas` | Conserva las librerías nativas que ya están en `jniLibs`. |

Si el script no puede compilar libgdx desde el código fuente, reintenta con la de Maven y lo avisa.

`./gradlew` es un lanzador mínimo que descarga Gradle 8.11.1 la primera vez. Se puede forzar otro Gradle con `ADEUS_GRADLE_BIN`.

El workflow `.github/workflows/release.yml` hace lo mismo en GitHub Actions al subir una etiqueta `v*`.

Como el APK va firmado con la clave de depuración, no es una firma de tienda: compilaciones hechas en máquinas distintas pueden tener firmas distintas y obligar a desinstalar antes de actualizar.

## F-Droid

La carpeta `fdroid/` trae un borrador de metadatos: compila con Gradle, toma libgdx como srclib, borra `jniLibs` para que las nativas se compilen desde el código fuente y deja el APK sin firmar (`firmarDebug=false`) para que lo firme F-Droid. Hay que ajustar la URL del repositorio y la licencia.

## Mantené Android abierto

Google planea exigir que todo desarrollador esté registrado y verificado en su consola para que sus apps puedan instalarse en Android. Adeus y todas las apps de Lexus YTG no cumplen ni van a cumplir ese requisito: el autor se niega a registrarse ante Google por razones económicas, políticas y morales. Cuando esa verificación se aplique por completo, estas apps dejarán de poder instalarse de forma normal, y el usuario dejará de decidir qué software corre en su propio teléfono.

La app muestra este aviso la primera vez que se abre. Más información y cómo oponerse: <https://keepandroidopen.org/es/>
