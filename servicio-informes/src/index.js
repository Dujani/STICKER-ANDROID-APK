// Servicio intermediario de informes para SoundStickerStudio.
//
// Recibe informes de instalaciones sin token configurado y los reenvía
// al chat del propietario. Las credenciales viven SOLO como secretos
// del servidor (variables secretas del Worker), nunca en este código
// ni en la aplicación:
//
//   TELEGRAM_BOT_TOKEN  (secreto)
//   TELEGRAM_CHAT_ID    (secreto)
//   CLAVE_LECTURA       (secreto; protege GET /informes)
//   INFORMES_KV         (binding KV: copia privada de los últimos
//                        informes, máx. 50 y 30 días; sin KV no se
//                        guarda copia y la lectura responde 503)
//
// Nivel gratuito de Cloudflare Workers. Sin dependencias.
//
// Formato de los informes: resumen con titular destacado y bloque
// citado de puntos clave (HTML de Telegram) y, aparte, el log
// completo en TXT como documento adjunto (sendDocument), además del
// registro técnico en texto plano cuando la app lo incluye.
//
// Anti-abuso: validación estricta de formato y tamaños, límite por IP
// y por instalación, deduplicación por clave+instalación (KV si está
// enlazado como INFORMES_KV; si no, memoria del isolate, best-effort)
// y rechazo de cualquier texto con forma de token.

const GRAVEDADES = new Set(["CRITICO", "ALTO", "MEDIO", "BAJO", "INFORMATIVO"]);
const MAX_CUERPO = 512 * 1024;
const MAX_DOCUMENTO = 256 * 1024;
const MAX_MENSAJES = 12;
const MAX_TEXTO = 4096;
const MAX_CLAVES = 50;
const VENTANA_MS = 10 * 60 * 1000;
const MAX_POR_IP = 20;
const MAX_POR_INSTALACION = 20;
const DEDUPE_SEGUNDOS = 24 * 60 * 60;
const MAX_COPIAS = 50;
const COPIA_SEGUNDOS = 30 * 24 * 60 * 60;
const PATRON_TOKEN = /\d{5,}:[A-Za-z0-9_-]{20,}/;

const memoria = { limites: new Map(), dedupe: new Map() };

function escaparHtml(texto) {
  return String(texto)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;");
}

function json(respuesta, estado = 200) {
  return new Response(JSON.stringify(respuesta), {
    status: estado,
    headers: { "content-type": "application/json; charset=utf-8" },
  });
}

function limitado(clave, maximo, ahora) {
  const registro = memoria.limites.get(clave) || [];
  const recientes = registro.filter((t) => ahora - t < VENTANA_MS);
  recientes.push(ahora);
  memoria.limites.set(clave, recientes);
  if (memoria.limites.size > 5000) memoria.limites.clear();
  return recientes.length > maximo;
}

async function yaVisto(env, clave) {
  if (env.INFORMES_KV) {
    return (await env.INFORMES_KV.get(clave)) !== null;
  }
  const hasta = memoria.dedupe.get(clave) || 0;
  return hasta > Date.now();
}

async function marcarVisto(env, clave) {
  if (env.INFORMES_KV) {
    await env.INFORMES_KV.put(clave, "1", { expirationTtl: DEDUPE_SEGUNDOS });
  } else {
    memoria.dedupe.set(clave, Date.now() + DEDUPE_SEGUNDOS * 1000);
    if (memoria.dedupe.size > 5000) memoria.dedupe.clear();
  }
}

function validar(datos) {
  if (!datos || typeof datos !== "object") return "cuerpo no válido";
  if (datos.version !== 1) return "versión no soportada";
  if (typeof datos.instalacion !== "string" ||
      !/^[0-9a-f-]{36}$/i.test(datos.instalacion)) {
    return "instalación no válida";
  }
  if (typeof datos.app !== "string" || datos.app.length > 32) {
    return "versión de app no válida";
  }
  if (!GRAVEDADES.has(datos.gravedad)) return "gravedad no válida";
  if (!Array.isArray(datos.claves) || datos.claves.length === 0 ||
      datos.claves.length > MAX_CLAVES ||
      datos.claves.some((c) => typeof c !== "string" || c.length > 128)) {
    return "claves no válidas";
  }
  if (!Array.isArray(datos.mensajes) || datos.mensajes.length === 0 ||
      datos.mensajes.length > MAX_MENSAJES ||
      datos.mensajes.some(
        (m) => typeof m !== "string" || m.length === 0 ||
          m.length > MAX_TEXTO)) {
    return "mensajes no válidos";
  }
  if (datos.formatos !== undefined &&
      (!Array.isArray(datos.formatos) ||
       datos.formatos.length !== datos.mensajes.length ||
       datos.formatos.some((f) => f !== "HTML" && f !== "TEXTO"))) {
    return "formatos no válidos";
  }
  if (datos.documento !== undefined) {
    const doc = datos.documento;
    if (!doc || typeof doc !== "object" ||
        typeof doc.nombre !== "string" ||
        !/^[A-Za-z0-9._-]{1,80}\.txt$/i.test(doc.nombre) ||
        typeof doc.contenido !== "string" ||
        doc.contenido.length === 0 ||
        doc.contenido.length > MAX_DOCUMENTO) {
      return "documento no válido";
    }
  }
  const todo = datos.mensajes.join("\n") +
    (datos.documento ? "\n" + datos.documento.contenido : "");
  if (PATRON_TOKEN.test(todo)) return "texto rechazado";
  return null;
}

async function reenviar(env, mensajes, formatos = []) {
  for (let i = 0; i < mensajes.length; i++) {
    const cuerpo = {
      chat_id: env.TELEGRAM_CHAT_ID,
      text: mensajes[i],
      disable_web_page_preview: true,
    };
    // HTML: titular destacado + bloque citado de puntos clave.
    if (formatos[i] === "HTML") cuerpo.parse_mode = "HTML";
    const respuesta = await fetch(
      `https://api.telegram.org/bot${env.TELEGRAM_BOT_TOKEN}/sendMessage`,
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify(cuerpo),
      },
    );
    const datos = await respuesta.json().catch(() => null);
    if (!respuesta.ok || !datos?.ok) {
      return { ok: false, estado: respuesta.status };
    }
  }
  return { ok: true };
}

// Log completo en TXT como documento adjunto (sendDocument).
async function reenviarDocumento(env, documento) {
  const formulario = new FormData();
  formulario.append("chat_id", String(env.TELEGRAM_CHAT_ID));
  formulario.append("caption", "Log completo del informe (.txt)");
  formulario.append(
    "document",
    new Blob([documento.contenido], { type: "text/plain; charset=utf-8" }),
    documento.nombre,
  );
  const respuesta = await fetch(
    `https://api.telegram.org/bot${env.TELEGRAM_BOT_TOKEN}/sendDocument`,
    { method: "POST", body: formulario },
  );
  const datos = await respuesta.json().catch(() => null);
  if (!respuesta.ok || !datos?.ok) {
    return { ok: false, estado: respuesta.status };
  }
  return { ok: true };
}


// Copia privada del informe ya enviado, para que el propietario (o su
// asistente autorizado) pueda leer los logs sin entrar a Telegram.
// Solo en KV de su cuenta, con retención limitada; nunca pública.
async function guardarCopia(env, datos, cabecera) {
  if (!env.INFORMES_KV) return;
  const ahora = new Date();
  const clave = `informe:${ahora.toISOString()}:${crypto.randomUUID()}`;
  const copia = {
    recibido: ahora.toISOString(),
    app: datos.app,
    gravedad: datos.gravedad,
    instalacion: datos.instalacion,
    claves: datos.claves,
    cabecera: cabecera.replace(/<[^>]+>/g, ""),
    mensajes: datos.mensajes,
    documento: datos.documento || null,
  };
  await env.INFORMES_KV.put(clave, JSON.stringify(copia), {
    expirationTtl: COPIA_SEGUNDOS,
  });
  // Retención: conservar solo las MAX_COPIAS más recientes.
  const lista = await env.INFORMES_KV.list({ prefix: "informe:" });
  const claves = lista.keys.map((k) => k.name).sort();
  for (const vieja of claves.slice(0, Math.max(0, claves.length - MAX_COPIAS))) {
    await env.INFORMES_KV.delete(vieja);
  }
}

function claveValida(request, env) {
  if (!env.CLAVE_LECTURA) return false;
  const cab = request.headers.get("authorization") || "";
  const presentada = cab.startsWith("Bearer ") ? cab.slice(7) : "";
  if (presentada.length !== env.CLAVE_LECTURA.length) return false;
  let diferencia = 0;
  for (let i = 0; i < presentada.length; i++) {
    diferencia |= presentada.charCodeAt(i) ^ env.CLAVE_LECTURA.charCodeAt(i);
  }
  return diferencia === 0;
}

async function leerCopias(request, env) {
  if (!env.INFORMES_KV || !env.CLAVE_LECTURA) {
    return json({ ok: false, error: "lectura no configurada" }, 503);
  }
  if (!claveValida(request, env)) {
    return json({ ok: false, error: "no autorizado" }, 401);
  }
  const url = new URL(request.url);
  const limite = Math.min(
    MAX_COPIAS,
    Math.max(1, Number(url.searchParams.get("limite") || 20) || 20),
  );
  const lista = await env.INFORMES_KV.list({ prefix: "informe:" });
  const claves = lista.keys.map((k) => k.name).sort().slice(-limite).reverse();
  const informes = [];
  for (const clave of claves) {
    const valor = await env.INFORMES_KV.get(clave);
    if (valor) {
      try { informes.push(JSON.parse(valor)); } catch { /* copia dañada: se omite */ }
    }
  }
  return json({ ok: true, total: informes.length, informes });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/salud" && request.method === "GET") {
      return json({ ok: true, servicio: "informes" });
    }
    if (url.pathname === "/informes" && request.method === "GET") {
      return leerCopias(request, env);
    }
    if (url.pathname !== "/informe" || request.method !== "POST") {
      return json({ ok: false, error: "ruta no encontrada" }, 404);
    }
    if (!env.TELEGRAM_BOT_TOKEN || !env.TELEGRAM_CHAT_ID) {
      return json({ ok: false, error: "servicio no configurado" }, 503);
    }
    const longitud = Number(request.headers.get("content-length") || 0);
    if (longitud > MAX_CUERPO) {
      return json({ ok: false, error: "cuerpo demasiado grande" }, 413);
    }
    const texto = await request.text();
    if (texto.length > MAX_CUERPO) {
      return json({ ok: false, error: "cuerpo demasiado grande" }, 413);
    }
    let datos;
    try {
      datos = JSON.parse(texto);
    } catch {
      return json({ ok: false, error: "json no válido" }, 400);
    }
    const error = validar(datos);
    if (error) return json({ ok: false, error }, 400);

    const ahora = Date.now();
    const ip = request.headers.get("cf-connecting-ip") || "desconocida";
    if (limitado(`ip:${ip}`, MAX_POR_IP, ahora) ||
        limitado(`inst:${datos.instalacion}`, MAX_POR_INSTALACION, ahora)) {
      return json({ ok: false, error: "demasiadas peticiones" }, 429);
    }

    // Deduplicación: mismo informe de la misma instalación en 24 h no
    // se reenvía; se responde ok para que la app lo marque enviado.
    const claveDedupe =
      `dedupe:${datos.instalacion}:${datos.claves.slice().sort().join("|")}` +
      `:${datos.mensajes.join("").length}` +
      `:${datos.documento ? datos.documento.contenido.length : 0}`;
    if (await yaVisto(env, claveDedupe)) {
      return json({ ok: true, duplicado: true });
    }

    const cabecera =
      `<b><i>Laboratorio de Sticker ${escaparHtml(datos.app)} · informe de otra ` +
      `instalación (${datos.gravedad})</i></b>`;
    const formatos = ["HTML", ...(datos.formatos ||
      datos.mensajes.map(() => "TEXTO"))];
    let resultado = await reenviar(
      env, [cabecera, ...datos.mensajes], formatos);
    if (resultado.ok && datos.documento) {
      resultado = await reenviarDocumento(env, datos.documento);
    }
    if (!resultado.ok) {
      return json(
        { ok: false, error: "reenvío rechazado", estado: resultado.estado },
        502,
      );
    }
    await marcarVisto(env, claveDedupe);
    // Copia privada best-effort: si KV falla, el informe ya llegó al
    // bot y no se marca error para no provocar reenvíos duplicados.
    try { await guardarCopia(env, datos, cabecera); } catch { /* sin copia */ }
    return json({ ok: true });
  },
};
