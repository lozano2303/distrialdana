/**
 * Para las consultas que traen una versión (ETag) y se editan en un formulario con If-Match. No se vuelven a pedir
 * solas al volver a la pestaña: si se pidieran, el formulario quedaría con lo que la persona escribió y la versión
 * nueva, y al guardar pisaría sin aviso lo que guardó otra pestaña. Con la versión con la que se abrió, el servidor
 * responde 412 y la pantalla avisa y recarga.
 */
export const editedWithVersion = { refetchOnWindowFocus: false, refetchOnReconnect: false } as const;
