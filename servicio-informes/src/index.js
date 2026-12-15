// Servicio intermediario de informes para SoundStickerStudio.
//
// Recibe informes de instalaciones sin token configurado y los reenvía
// al chat del propietario. Las credenciales viven SOLO como secretos
// del servidor (variables secretas del Worker), nunca en este código
// ni en la aplicación:
//
//   TELEGRAM_BOT_TOKEN  (secreto)
//   TELEGRAM_CHAT_ID    (secreto)
//
// Nivel gratuito de Cloudflare Workers. Sin dependencias.
//
// Anti-abuso: validación estricta de formato y tamaños, límite por IP
// y por instalación, deduplicación por clave+instalación (KV si está
// enlazado como INFORMES_KV; si no, memoria del isolate, best-effort)
// y rechazo de cualquier texto con forma de token.

const GRAVEDADES = new Set(["CRITICO", "ALTO", "MEDIO", "BAJO", "INFORMATIVO"]);
const MAX_CUERPO = 64 * 1024;
const MAX_MENSAJES = 12;
const MAX_TEXTO = 4096;
const MAX_CLAVES = 50;
const VENTANA_MS = 10 * 60 * 1000;
const MAX_POR_IP = 20;
const MAX_POR_INSTALACION = 20;
const DEDUPE_SEGUNDOS = 24 * 60 * 60;
const PATRON_TOKEN = /\d{5,}:[A-Za-z0-9_-]{20,}/;

const memoria = { limites: new Map(), dedupe: new Map() };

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
  const todo = datos.mensajes.join("\n");
  if (PATRON_TOKEN.test(todo)) return "texto rechazado";
  return null;
}

async function reenviar(env, mensajes) {
  for (const texto of mensajes) {
    const respuesta = await fetch(
      `https://api.telegram.org/bot${env.TELEGRAM_BOT_TOKEN}/sendMessage`,
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          chat_id: env.TELEGRAM_CHAT_ID,
          text: texto,
          disable_web_page_preview: true,
        }),
      },
    );
    const datos = await respuesta.json().catch(() => null);
    if (!respuesta.ok || !datos?.ok) {
      return { ok: false, estado: respuesta.status };
    }
  }
  return { ok: true };
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/salud" && request.method === "GET") {
      return json({ ok: true, servicio: "informes" });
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
      `:${datos.mensajes.join("").length}`;
    if (await yaVisto(env, claveDedupe)) {
      return json({ ok: true, duplicado: true });
    }

    const cabecera =
      `SoundStickerStudio ${datos.app} · informe de otra instalación ` +
      `(${datos.gravedad})`;
    const resultado = await reenviar(env, [cabecera, ...datos.mensajes]);
    if (!resultado.ok) {
      return json(
        { ok: false, error: "reenvío rechazado", estado: resultado.estado },
        502,
      );
    }
    await marcarVisto(env, claveDedupe);
    return json({ ok: true });
  },
};
