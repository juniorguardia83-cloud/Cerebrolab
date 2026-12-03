# CerebroLab

App Android nativa para **crear y entrenar tus propias IAs pequeñas directamente en el celular**.

## Qué hace

- **Pregunta primero para qué quieres la IA**: código, chat / conversación natural, general (imágenes y vídeos aparecen como "próximamente").
- **Editor de arquitectura por bloques** (estilo n8n): arrastra, une y edita bloques; cada uno muestra su peso en MB.
- **Entrenamiento por capas**: entrena una capa a la vez para gastar poca RAM (o "todo junto" si prefieres).
- **Repasos de 1 a 5**: cuántas veces lee los mismos datos al aprender.
- **Analiza tu celular** (RAM, núcleos, almacenamiento, batería, temperatura) y fija el límite de RAM (máximo 1–2 GB).
- **Segundo plano**: servicio con notificación y botones de pausa / detener. Pausa sola si el celular se calienta o la batería baja.
- **Gráfica del error** bajando mientras aprende y **peso del modelo en MB**.
- **Guarda las IAs en el celular**: renombrar, borrar, reiniciar, seguir entrenando la misma o crear otra.
- **Chat** para hablar con cada IA (incluso mientras entrena) y corregir sus respuestas para enseñarle.
- **Datos gratis**: Wikipedia en español, Project Gutenberg, Hugging Face Datasets, URL de texto (GitHub raw, otro celular, API de una empresa), pegar texto o importar archivos.

## Cómo funciona por dentro

Cada IA es un modelo de lenguaje por caracteres (memoria de palabras → capas de aprendizaje → salida) escrito en Java puro, sin librerías externas. El código está separado en módulos:

- `engine/` — motor de redes neuronales (capas, entrenamiento, generación). No depende de Android.
- `app/` — pantallas, almacenamiento, servicio de entrenamiento y fuentes de datos (`DataSources`: aquí se añaden nuevas conexiones).

Son IAs **pequeñas** (de miles a pocos millones de parámetros): sirven para aprender cómo funciona una IA y para tareas simples, no son un ChatGPT.

## Compilar

GitHub compila el APK solo en cada cambio a `main` (pestaña **Actions**). El APK queda en **Releases**.
Local: `gradle assembleDebug` (Android SDK 34, JDK 17).
