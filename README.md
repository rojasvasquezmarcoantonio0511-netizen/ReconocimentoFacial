# Sistema Móvil de Verificación Biométrica Facial 1:1 en Android

Aplicación nativa en Android (`com.example.reconocimentofacial`) para **verificación biométrica facial 1:1 ejecutada completamente en el dispositivo (*on-device*)** mediante **AndroidX CameraX**, **Google ML Kit Face Detection**, **prueba de vida activa (*liveness detection*)** y **TensorFlow Lite** (`mobile_face_net.tflite`).

La identidad se valida frente a una imagen oficial de referencia (`MainActivity.officialReferenceBitmap`) sin enviar datos biométricos a servidores externos, manteniendo registro local de resultados y métricas de ejecución.

---

## Arquitectura y módulos principales

* **Acceso y registro (`RegisterActivity`, `LoginActivity`, `MainActivity`, `HistoryActivity`):** Gestión de registro con consentimiento informado, inicio de sesión con validación y bloqueo temporal ante fallos consecutivos, administración de la foto oficial de referencia, inicio del flujo de verificación y consulta del historial (`VerificationHistoryStore`)[cite: 2].
* **Interfaz adaptable (`res/layout/`):** Implementación de `ScrollView` (`android:fillViewport="true"`), alineación superior en casillas de consentimiento (`gravity="top|start"`) y alturas mínimas flexibles para evitar truncamientos en pantallas compactas o con mayor escala de fuente[cite: 2].
* **Captura multi-pose y estabilidad (`CameraActivity`):** Validación de encuadre, distancia, estabilidad (`650 ms`) y ángulo horizontal (`yaw`) en tres vistas:
  * **Frontal:** `|yaw| <= 12°`[cite: 2]
  * **Lateral derecho:** `18° <= yaw <= 55°`[cite: 2]
  * **Lateral izquierdo:** `-55° <= yaw <= -18°`[cite: 2]
* **Prueba de vida (`LivenessEvaluator`):** Evaluación de retos activos en tiempo real (parpadeo, sonrisa y giros de cabeza) a partir de probabilidades y ángulos provistos por ML Kit[cite: 2].
* **Preprocesamiento, inferencia y decisión (`FacePreprocessor`, `FaceEmbeddingEngine`, `ResultActivity`):** Recorte facial con margen del `15%` (`FACE_CROP_MARGIN_RATIO = 0.15f`), normalización de iluminación (`normalizeIllumination`), extracción de embeddings con `mobile_face_net.tflite` y decisión por similitud coseno (`>= 0.55` promedio y `>= 0.48` frontal) junto con la prueba de *liveness*[cite: 2].

---

## Resultados experimentales (`N = 54`)

Pruebas realizadas en el dispositivo físico `323951133800` sobre **25 intentos genuinos** y **29 intentos de impostor** en cuatro escenarios de iluminación[cite: 2]:

| Escenario de iluminación | Genuinos (TP / FN) | Impostores (TN / FP) | FRR | FAR | Exactitud combinada |
| :--- | :---: | :---: | :---: | :---: | :---: |
| Luz uniforme superior | `6 / 0` | `7 / 0` | `0.00%` | `0.00%` | `100.0%` (`13/13`) |
| Luz frontal | `7 / 0` | `7 / 0` | `0.00%` | `0.00%` | `100.0%` (`14/14`) |
| Luz lateral izquierda | `0 / 6` | `7 / 0` | `100.0%` | `0.00%` | `53.85%` (`7/13`) |
| Luz lateral derecha | `6 / 0` | `8 / 0` | `0.00%` | `0.00%` | `100.0%` (`14/14`) |
| **Total consolidado (`N = 54`)** | **`19 / 6`** | **`29 / 0`** | **`24.0%`** | **`0.00%`** | **`88.89%` (`48/54`)**[cite: 2] |

* **Latencia del ciclo completo:** Promedios entre `646 ms` y `672 ms` en intentos genuinos (`654 ms` promedio ponderado) y entre `650 ms` y `665 ms` en intentos de impostor[cite: 2].
* **Modelo y memoria:** `mobile_face_net.tflite` ocupa `5,243,108 bytes` (`~5.00 MB`) en `app/src/main/assets/`; el consumo `TOTAL PSS` pasa de `91,105 kB` (`~88.97 MB`) en reposo a `372,163 kB` (`~363.44 MB`) durante/tras la verificación[cite: 2].

---

## Documentación técnica y alcance

El detalle metodológico, la comparación frente a **BlazeFace** y **MTCNN + MobileFaceNet** (incluyendo el análisis del umbral euclidiano de `1.1` frente a similitud coseno) y los puntos no implementados de la propuesta original se encuentran en el informe técnico (`Informe_Tecnico_Verificacion_Biometrica_1_a_1-v8.docx`)[cite: 2].

---

## Cómo ejecutar el proyecto

1. Clona el repositorio y ábrelo en **Android Studio**:
   ```bash
   git clone [https://github.com/rojasvasquezmarcoantonio0511-netizen/ReconocimentoFacial.git](https://github.com/rojasvasquezmarcoantonio0511-netizen/ReconocimentoFacial.git)
