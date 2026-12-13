# Auditoría y corrección del audio integrado en stickers

**Proyecto:** SoundStickerStudio  
**Fecha:** 2026-12-13  
**Dispositivo:** emulador `emulator-5554`, Android 16 ARM64  
**Paquete:** `com.dujani.soundsticker` (debug)  
**Destino real de prueba:** grupo `120363431530305052@g.us` («Stickers con audio»)

---

## 1. Resumen de estados

| Área | Estado | Alcance real |
|---|---|---|
| Flujo principal nativo | **CORREGIDO Y VERIFICADO** | Predeterminado `nativo`; un `audioStickerMessage` por sticker |
| Predeterminado persistido | **CORREGIDO Y VERIFICADO** | `ExperimentalAudio.activo()` devuelve `true` sin preferencia guardada |
| Guiones y CLI | **CORREGIDO Y VERIFICADO** | `modo: "nativo"` por defecto; `separado` sigue disponible |
| Duración completa 1–30 s | **CORREGIDO Y VERIFICADO** | Ogg de 30.0065 s enviado sin truncar |
| Lote nativo >10 | **CORREGIDO Y VERIFICADO** | 12 stickers mixtos, 12/12 aceptados, 0 fallidos |
| Reproducción en el receptor | **IMPLEMENTADO PERO NO VERIFICADO VISUALMENTE** | Depende del cliente de WhatsApp/Meta |
| Recepción/acuses | **VERIFICADO PARCIALMENTE** | 6/12 con acuse de leído; 6/12 sin confirmación |

---

## 2. Correcciones aplicadas

### 2.1 Predeterminado nativo

`ExperimentalAudio.activo()` ahora devuelve `true` cuando no existe la preferencia:

```kotlin
.getBoolean(PREF_KEY, true)
```

La pantalla de destinatarios inicia la casilla con ese valor y, si la casilla no está disponible, usa el valor persistido en lugar de caer silenciosamente en `separado`.

Textos actualizados:

- «Audio integrado en el sticker (nativo)».
- Nota: predeterminado, un solo `audioStickerMessage`, Ogg completo; «desmarcado: sticker + nota de voz (separado)».

**Importante:** una instalación que ya tenga guardado `false` explícitamente seguirá en modo separado hasta que el usuario marque la casilla. El nuevo valor predeterminado aplica a instalaciones sin preferencia.

### 2.2 Guiones y CLI

- `SoundStickerSendFlow`: todos los guiones usan `modo: String = "nativo"` por defecto.
- `tools/terminal/whatsapp.mjs`: `--modo` sin valor usa `nativo` en `enviar-audio`, `enviar-lote`, `enviar-seleccion`.
- `sticker.sh`: la ayuda declara `nativo` como predeterminado y `separado` como alternativa garantizada.
- Los mensajes de error ya no llaman «experimental» al modo nativo.
- `node.zip` se regeneró con el motor actualizado y `TerminalEnvironment.VERSION` subió a `62`; tras reabrir la app, el motor extraído quedó en versión 62 y `whatsapp/auth/creds.json` se conservó.

### 2.3 Truncamiento a 10 s eliminado

En `MainActivity`, la ruta de selección desde vídeo usaba:

```java
Math.min(10, segundos)
```

Eso convertía una selección de 20/30 s en 10 s. Ahora usa:

```java
Math.max(1, Math.min(30, segundos))
```

El resto del pipeline ya generaba el Ogg completo; la comprobación de duración se hizo sobre los archivos reales.

### 2.4 Integración real

El modo `nativo`:

- valida el par WebP + Ogg;
- integra el audio en `audioStickerMessage` (campo 134);
- usa la duración completa del Ogg;
- conserva `seconds` y waveform;
- emite un solo mensaje por sticker.

El modo `separado` sigue emitiendo sticker + nota de voz y no se eliminó.

---

## 3. Prueba real de envío

### 3.1 Pares generados

Se generaron 12 pares desde `prueba_movil_900s.mp4` con duración independiente:

| # | Duración solicitada | Duración real del Ogg | Paquetes Opus | EOS |
|---:|---:|---:|---:|---|
| 1 | 5 s | 5.0065 s | 251 | sí |
| 2 | 10 s | 10.0065 s | 501 | sí |
| 3 | 20 s | 20.0065 s | 1001 | sí |
| 4 | 30 s | 30.0065 s | 1501 | sí |
| 5 | 1 s | 1.0065 s | 51 | sí |
| 6 | 2 s | 2.0065 s | 101 | sí |
| 7 | 11 s | 11.0065 s | 551 | sí |
| 8 | 15 s | 15.0065 s | 751 | sí |
| 9 | 25 s | 25.0065 s | 1251 | sí |
| 10 | 7 s | 7.0065 s | 351 | sí |
| 11 | 13 s | 13.0065 s | 651 | sí |
| 12 | 6 s | 6.0065 s | 301 | sí |

Los 12 archivos se validaron con `EOS presente`; ninguno fue truncado a 10 s.

### 3.2 Envío

Comando real:

```text
sticker whatsapp enviar-lote \
  --destino <lotes/mixto_nativo> \
  --jid 120363431530305052@g.us \
  --modo nativo \
  --nombres "Nativo 5s|Nativo 10s|...|Nativo 6s"
```

Resultado:

```text
Enviados: 12 · Fallidos: 0
modo: nativo
contenido: audioStickerMessage
audioIntegrado: true
```

| # | Nombre aplicado | Message ID | Estado |
|---:|---|---|---|
| 1 | Nativo 5s | `3EB0B1D05E73EFFC167E39` | sin confirmación |
| 2 | Nativo 10s | `3EB0E0D54723B67E052F34` | **leído** |
| 3 | Nativo 20s | `3EB04F767D8EA458C01BE7` | sin confirmación |
| 4 | Nativo 30s | `3EB03A0A6B62B7DE451A48` | **leído** |
| 5 | Nativo 1s | `3EB0916D2658FFF5D0B902` | sin confirmación |
| 6 | Nativo 2s | `3EB096BF45C0A31A42DA22` | sin confirmación |
| 7 | Nativo 11s | `3EB041A100067BB71F1E85` | **leído** |
| 8 | Nativo 15s | `3EB02FEE37BD44919DBE91` | sin confirmación |
| 9 | Nativo 25s | `3EB0F95F47A9CFAA549F51` | **leído** |
| 10 | Nativo 7s | `3EB057DB9F1579E8A1DAA0` | sin confirmación |
| 11 | Nativo 13s | `3EB0C164BCF3B9914AC0FA` | **leído** |
| 12 | Nativo 6s | `3EB074860F01CBEF6E0DD8` | sin confirmación |

Resultado JSON real en el dispositivo:

```text
/data/user/0/com.dujani.soundsticker/files/terminal/informes/nativo_mixto_12.json
```

Campos verificados en cada mensaje:

```json
"modo": "nativo",
"audioIntegrado": true,
"contenido": "audioStickerMessage",
"etapas": {
  "generado": true,
  "audioValidado": true,
  "integrado": true,
  "enviado": true,
  "recibido": true,
  "reproducido": "pendiente_verificacion"
}
```

### 3.3 Recepción

- 12/12 fueron aceptados por el servidor y recibieron `messageId`.
- 6/12 obtuvieron acuse de **leído** en el tiempo de espera.
- 6/12 quedaron en `sin_confirmacion`; no se declararon fallidos.
- 0 fallidos.

La recepción de un acuse no demuestra que el audio se reproduzca en el dispositivo receptor.

---

## 4. Pruebas automatizadas

| Clase | Pruebas | Resultado |
|---|---:|---|
| `ExperimentalAudioTest` | 3 | OK |
| `SoundStickerSendFlowTest` | 15 | OK |
| `AudioPairPipelineTest` | 12 | OK |

Cambios cubiertos:

- el valor sin preferencia es `nativo`;
- el guion sin `modo` declara `--modo 'nativo'`;
- el modo `separado` explícito sigue funcionando;
- el campo 134 y la validación del Ogg siguen pasando `AudioPairPipelineTest`;
- la ruta de selección ya no recorta a 10 s (corrección de código; el envío real de 20/30 s lo confirma).

---

## 5. Límites honestos

1. **No se verificó visualmente** que el receptor reproduzca los 12 audios. El informe usa `REPRODUCIDO: pendiente de verificación`, no «funciona».
2. 20 s y 30 s se generan y envían completos, pero la reproducción real depende del cliente de WhatsApp. La garantía práctica sigue siendo más firme en 1–10 s.
3. El acuse de leído no equivale a reproducción de audio.
4. El grupo de prueba recibió 12 stickers reales; no se hicieron envíos masivos a contactos ajenos.
5. La preferencia guardada `false` de versiones anteriores no se migra automáticamente: se respeta la elección explícita del usuario.

---

## 6. Conclusión

El flujo principal ya es `nativo`, el Ogg completo viaja dentro de `audioStickerMessage` y un lote mixto de 12 stickers con duraciones de 1 a 30 s se envió sin fallos. La integración y la aceptación del servidor están **verificadas**; la reproducción en el cliente receptor permanece **pendiente de verificación visual**, tal como exige la auditoría.
