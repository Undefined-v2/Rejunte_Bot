# Nemotron Omni de NVIDIA como modelo

Usamos Nemotron 3 Nano Omni por la API de NVIDIA (build.nvidia.com) porque recibe texto, imagen, video y audio en un mismo pedido. Con Claude u otros proveedores habría que extraer fotogramas del video y transcribir el audio con un segundo servicio antes de pedir las recetas. A cambio, es un modelo chico que no siempre sigue el prompt, así que algunas reglas se aplican además en el código y no solo en las instrucciones: que los **Ingredientes** de un mensaje de texto los haya nombrado el usuario, y que los **Básicos de despensa** no aparezcan como **Faltantes**.

Los audios que llegan solos los transcribe Gemini, porque Nemotron los entendía mal: ver [ADR 0004](0004-gemini-flash-para-audios.md).

## Considered Options

- **Claude, con ffmpeg para el video y un servicio de transcripción para el audio**: mejor calidad de respuesta, pero tres piezas y dos proveedores para un mismo pedido.
- **Prender el razonamiento de Nemotron** (`nvidia.enable-thinking`): sigue mejor las reglas, pero tarda unos 37 s por respuesta en vez de 4 a 10 s, y aun así hizo promesas médicas. Quedó apagado.
