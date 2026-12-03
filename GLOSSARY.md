# Rejunte

Asistente de cocina orientado al bienestar: la persona cuenta qué tiene en casa y recibe recetas que aprovechan eso con el mejor valor nutricional posible.

## Language

### Ingredientes

**Ingrediente**:
Alimento o producto que el usuario tiene y nos contó, ya sea escribiéndolo, mostrándolo en una foto o video, o diciéndolo en un audio. Deja de serlo si el usuario dice que ya no lo tiene.
_Avoid_: ingrediente detectado, ingrediente disponible

**Ingrediente dudoso**:
Algo que parece un **Ingrediente** en una foto o video (o en un audio que llega junto con ellos), pero no se distingue con seguridad. Pasa a ser **Ingrediente** cuando el usuario lo confirma; mientras haya alguno sin confirmar, no se proponen **Recetas**. Lo que el usuario escribe nunca es dudoso, y tampoco lo que confirmó en una **Transcripción**.
_Avoid_: ingrediente incierto, ingrediente probable

**Básico de despensa**:
Cada uno de los cuatro elementos que se dan por hechos en cualquier cocina: sal, pimienta, aceite y agua. Cuentan como **Ingredientes** aunque el usuario no los nombre, salvo que diga explícitamente que no tiene alguno.
_Avoid_: básicos, condimentos básicos

**Faltante**:
Lo que una **Receta** necesita y el usuario no tiene. No es un **Ingrediente**, porque el usuario no lo tiene.
_Avoid_: ingrediente faltante, lo que falta

### Recetas

**Receta**:
Preparación que Rejunte propone a partir de los **Ingredientes** del usuario. Por defecto es, entre las posibles, la de mejor valor nutricional; si el usuario pide explícitamente algo menos saludable, se le da lo que pidió, seguido de una **Alternativa saludable**.
_Avoid_: receta saludable, sugerencia

**Alternativa saludable**:
**Receta** de mejor valor nutricional que se ofrece después de la que el usuario pidió explícitamente, con sus mismos **Ingredientes** y como mucho uno o dos **Faltantes**.
_Avoid_: opción saludable, versión light

**Categoría**:
Etiqueta que describe una **Receta**: Saludable, Más rica pero menos sana, Bajonera o Rápida. Solo la describe: no cambia qué **Recetas** se proponen ni reemplaza a la **Alternativa saludable**.
_Avoid_: tipo de receta, etiqueta

**Balance del plato**:
Resumen visual y descriptivo de los cuatro pilares que cubre una **Receta** (verduras y fibra, proteína, carbohidratos y grasas saludables), acompañado de una sugerencia simple para redondear el plato si falta alguno. Es informativo y sin juicios: nunca prohíbe ni penaliza alimentos.
_Avoid_: puntaje nutricional, semáforo de calorías, score saludable

**Receta favorita**:
Copia de una **Receta** que el usuario marcó para tenerla a mano. Es independiente de la **Conversación** donde apareció: sigue existiendo aunque esa Conversación se borre.
_Avoid_: receta guardada

### Conversación

**Conversación**:
Hilo de mensajes entre el usuario y Rejunte, con todo lo que se habló en él: **Ingredientes**, preferencias y **Recetas** ya propuestas.
_Avoid_: chat, sesión

### Respuestas

Cada respuesta de Rejunte en una **Conversación** es de uno de cuatro tipos: con **Recetas**, una **Consulta**, una **Guía** o una **Transcripción**.

**Consulta**:
Respuesta sin **Recetas** que le pide al usuario confirmar sus **Ingredientes dudosos**. Lo que el usuario niega o deja sin responder se descarta, y Rejunte sigue con los **Ingredientes** que quedan.
_Avoid_: confirmación, pregunta

**Guía**:
Respuesta sin **Recetas** que le explica al usuario cómo pasarnos sus **Ingredientes**. Se da cuando no hay ninguno, ni siquiera un **Ingrediente dudoso**.
_Avoid_: respuesta vacía, ayuda, fallback

**Transcripción**:
Respuesta sin **Recetas** que le muestra al usuario lo que Rejunte entendió de su audio, para que lo confirme o lo corrija antes de seguir. Lo que confirma o corrige cuenta como escrito por el usuario. Si dice que no sin aclarar qué era, se le pide que lo repita; si Rejunte no entendió el audio, responde con una **Guía**.
_Avoid_: confirmación de audio, dictado, transcripción literal
