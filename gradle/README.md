# Sistema Móvil de Verificación Biométrica Facial 1:1

Aplicación nativa en **Android (Java)** para verificación biométrica facial **1:1** completamente en el dispositivo (*on-device*), que integra detección facial, normalización de iluminación, extracción de *embeddings* con TensorFlow Lite, prueba de vida activa (*liveness detection*), persistencia local y registro histórico de métricas de desempeño.

---

## 1. Características principales

- **Control de acceso local:** inicio de sesión con validación de credenciales y bloqueo temporal tras intentos fallidos consecutivos.
- **Gestión de referencia biométrica:** carga y uso de imagen oficial de referencia (`MainActivity.officialReferenceBitmap`) para comparación 1:1.
- **Captura guiada multi-pose:** validación en tiempo real de encuadre, distancia, estabilidad (`650 ms`) y ángulo de rotación horizontal de cabeza (*yaw*) en tres vistas:
    1. Frontal (`|yaw| <= 12°`)
    2. Lateral derecho (`18° <= yaw <= 55°`)
    3. Lateral izquierdo (`-55° <= yaw <= -18°`)
- **Prueba de vida activa (*Liveness Detection*):** desafíos combinados evaluados en tiempo real mediante probabilidades oculares/de sonrisa y ángulos de Euler de Google ML Kit (por ejemplo, parpadeo, sonrisa y giros de cabeza).
- **Preprocesamiento e inferencia *on-device*:**
    - Recorte facial con margen del `15 %` (`FACE_CROP_MARGIN_RATIO = 0.15f`).
    - Normalización de iluminación mediante `FacePreprocessor.normalizeIllumination(...)`.
    - Extracción de *embeddings* con `mobile_face_net.tflite` a través de `FaceEmbeddingEngine`.
- **Decisión biométrica y trazabilidad:**
    - Cálculo de similitud coseno por pose (`F`, `D`, `I`) y promedio global de las tres vistas.
    - Umbrales de decisión: similitud promedio `>= 0.55` (`COSINE_THRESHOLD = 0.55f`) y similitud frontal mínima `>= 0.48` (`MIN_FRONTAL_SIMILARITY = 0.48f`), exigiendo además la aprobación del reto de *liveness*.
    - Medición de latencia de procesamiento en milisegundos (`SystemClock.elapsedRealtime()`) y registro automático en `VerificationHistoryStore` con visualización en `HistoryActivity`.

---

## 2. Arquitectura del proyecto

```text
app/src/main/
├── assets/
│   └── mobile_face_net.tflite                  # Modelo TFLite para extracción de embeddings faciales
├── java/com/example/reconocimentofacial/
│   ├── LoginActivity.java                      # Inicio de sesión y control de intentos fallidos
│   ├── MainActivity.java                       # Panel principal: referencia, verificación e historial
│   ├── CameraActivity.java                     # Pipeline CameraX + ML Kit + Liveness + TFLite
│   ├── ResultActivity.java                     # Resultado final, similitudes por pose y latencia
│   ├── HistoryActivity.java                    # Historial, métricas agregadas y latencia promedio
│   ├── FacePreprocessor.java                   # Normalización de iluminación previa a la inferencia
│   ├── FaceEmbeddingEngine.java                # Inferencia TFLite y cálculo de similitud coseno
│   ├── LivenessEvaluator.java                  # Evaluación de retos activos de prueba de vida
│   └── VerificationHistoryStore.java           # Persistencia local del historial de verificaciones
└── res/layout/                                 # Layouts XML de la interfaz

## 3. Requisitos y configuración del entorno

- **IDE:** Android Studio (proyectos Android Gradle con Kotlin DSL: `build.gradle.kts` / `settings.gradle.kts`).
- **Lenguaje:** Java (JDK 17 recomendado).
- **Dispositivo de prueba:** Android con cámara frontal y depuración USB habilitada.
- **Bibliotecas principales:**
    - AndroidX CameraX (`Preview`, `ImageAnalysis`, `ProcessCameraProvider`, `PreviewView`)
    - Google ML Kit Face Detection (`FaceDetection`, `FaceDetector`, `FaceDetectorOptions`)
    - TensorFlow Lite (`Interpreter` / `mobile_face_net.tflite`)
    - AndroidX / Material Components

---

## 4. Cómo compilar y ejecutar

1. Clonar o abrir el repositorio en **Android Studio**:
   git clone <URL_DEL_REPOSITORIO>
   cd ReconocimentoFacial
2. Esperar a que Gradle sincronice las dependencias del proyecto.
3. Comprobar que `mobile_face_net.tflite` esté presente en `app/src/main/assets/`.
4. Conectar un dispositivo Android con cámara frontal y ejecutar la configuración `app`.
5. Otorgar el permiso de cámara (`android.permission.CAMERA`) al iniciar la captura.

---

## 5. Pruebas unitarias

Las pruebas unitarias de la lógica de dominio (similitud coseno y reglas de decisión de verificación) se ubican en `app/src/test/java/com/example/reconocimentofacial/`.

Para ejecutarlas desde la terminal del proyecto en Linux/macOS:
./gradlew testDebugUnitTest

En Windows (CMD / PowerShell):
gradlew.bat testDebugUnitTest

---

## 6. Protocolo, métricas y recursos del sistema (en actualización)

### 6.1 Pruebas genuinas registradas por iluminación

| Condición de iluminación | Intentos genuinos | Aceptados (TP) | Rechazados (FN) | FRR | Latencia promedio |
| :--- | :---: | :---: | :---: | :---: | :---: |
| Luz uniforme superior | 6 | 6 | 0 | 0.00 (0%) | 672 ms |
| Luz frontal | 7 | 7 | 0 | 0.00 (0%) | 648 ms |
| Luz lateral izquierda | 6 | 0 | 6 | 1.00 (100%) | 649 ms |
| Luz lateral derecha | 6 | 6 | 0 | 0.00 (0%) | 646 ms |

### 6.2 Pruebas de impostor / ataque (FAR y exactitud) — Pendiente de completar

| Escenario / Tipo de ataque | Intentos impostor | Falsos positivos (FP) | Verdaderos negativos (TN) | FAR | Exactitud del escenario |
| :--- | :---: | :---: | :---: | :---: | :---: |
| Luz uniforme superior | [Pendiente] | [Pendiente] | [Pendiente] | [Pendiente] | [Pendiente] |
| Luz frontal | [Pendiente] | [Pendiente] | [Pendiente] | [Pendiente] | [Pendiente] |
| Luz lateral izquierda | [Pendiente] | [Pendiente] | [Pendiente] | [Pendiente] | [Pendiente] |
| Luz lateral derecha | [Pendiente] | [Pendiente] | [Pendiente] | [Pendiente] | [Pendiente] |

### 6.3 Tamaño de modelo y consumo de memoria — Pendiente de medición

- **Tamaño de `mobile_face_net.tflite`:** [Pendiente medir en KB / MB desde `app/src/main/assets/`]
- **Memoria `TOTAL PSS` (reposo / modelo cargado):** [Pendiente medir con `adb shell dumpsys meminfo <paquete>`]
- **Memoria `TOTAL PSS` (durante / tras verificación):** [Pendiente medir con `adb shell dumpsys meminfo <paquete>`]

---

## 7. Alcance y consideraciones técnicas

- Proyecto orientado a verificación biométrica **1:1** en dispositivo móvil con fines académicos.
- Condiciones de iluminación asimétrica o lateral pronunciada pueden afectar la similitud coseno y aumentar el falso rechazo (FRR) pese a la normalización de iluminación.
- Los resultados obtenidos en dispositivo bajo iluminación real y captura en vivo no equivalen directamente a *benchmarks* estáticos de laboratorio reportados en la literatura.