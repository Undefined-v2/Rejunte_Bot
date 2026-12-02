# Frontend (Next.js)

Acá va la web de Rejunte: Next.js con App Router y TypeScript. Todavía no está creada; la arma quien tome el issue #49.

## Cómo crearla

Desde la raíz del repo:

```bash
npx create-next-app@latest frontend
```

Opciones sugeridas: TypeScript **sí**, ESLint **sí**, Tailwind **sí**, `src/` **sí**, App Router **sí**, import alias por defecto.

> `create-next-app` puede quejarse de que la carpeta no está vacía por este README: movelo afuera, creá el proyecto y volvelo a poner (o pegá este contenido en el README que genera).

## Reglas

- El front **solo** habla con el backend en `/api/*`. Nunca llama a NVIDIA ni a la API de búsqueda, y nunca tiene claves.
- En desarrollo, `next.config` redirige `/api/*` a `http://localhost:8080` con `rewrites` para evitar CORS.
- Los tipos de `/api/ingredients` y `/api/recipes` son los mismos que los `record` de Java en `backend/` (ver el README principal).
- Pensado primero para celular: la cámara y el micrófono solo funcionan en HTTPS o `localhost`.
