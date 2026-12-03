# Gemini Flash para entender los audios

Los audios que llegan solos (sin fotos ni videos) los transcribe Gemini (`gemini-3.5-flash-lite`) y no Nemotron: Nemotron entendía mal lo que decía el usuario, y la **Transcripción** que se le mostraba para confirmar salía con errores. Gemini se usa solo para eso: decir qué entendió del audio. Las **Recetas**, las fotos y los videos siguen en Nemotron ([ADR 0001](0001-nemotron-omni-como-modelo.md)). Se llama por la API de Gemini compatible con OpenAI (`/chat/completions`, con el audio como `input_audio`) y se le pide el JSON con un esquema. Si falta `GEMINI_API_KEY` o Gemini falla (error, 429, timeout, respuesta inválida), transcribe Nemotron, así el usuario nunca ve un error por esto.

El costo: un segundo proveedor y una segunda clave, y los audios del usuario viajan también a Google. Con una clave del plan gratis de la Gemini API, Google puede usar ese contenido para mejorar sus productos. Para la demo lo aceptamos; si Rejunte sale a usuarios reales, hay que usar una clave paga.

## Considered Options

- **Mejorar el prompt de Nemotron**: el problema era entender el audio, no seguir las instrucciones.
- **Un servicio de speech-to-text (Whisper u otro)**: transcribe literal, pero no junta lo dicho con lo que el usuario escribió ni limpia muletillas, que es lo que se le muestra para confirmar.
- **Pasar todo a Gemini**: fuera de alcance; obligaría a revisar todas las reglas que hoy compensan al modelo chico.
- **La API nativa de Gemini (`generateContent`)**: equivalente, pero la compatible con OpenAI se parece a la de NVIDIA y deja el código más parejo.
