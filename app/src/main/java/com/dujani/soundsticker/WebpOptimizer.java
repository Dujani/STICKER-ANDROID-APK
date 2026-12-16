/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Optimizador adaptativo de WebP animado (punto 9.3).
 *
 * Estrategia multinivel, de la intervención menos agresiva a la más agresiva:
 *   1. codificación (bitrate)          · no toca la imagen
 *   2. paleta de color                 · reduce entropía
 *   3. FPS                             · menos fotogramas, misma duración
 *   4. cuadros diferenciales           · omite fotogramas casi idénticos
 *   5. resolución interna              · 448 → 512 y 384 → 512
 *
 * Siempre se parte del nivel 1 y se detiene en cuanto se cumple el objetivo
 * con la calidad mínima. Así un sticker normal no se degrada sin necesidad.
 * Para objetivos muy ajustados (modo personalizado) el motor compara las
 * alternativas y elige la que conserva mejor calidad bajo el límite.
 *
 * Las métricas SSIM y MS-SSIM se calculan entre el fotograma original y el
 * fotograma ya decodificado del WebP; VMAF se estima a partir de MS-SSIM y se
 * marca como estimación en el informe.
 */
public final class WebpOptimizer {

    public static final int[] OBJETIVOS_KB = {499, 450, 400, 350, 300};
    private static final int BYTES_POR_KB = 1024; // 499 KiB = 510976 B
    private static final double CALIDAD_MINIMA_POR_DEFECTO = 0.90;
    private static final String PREFS = "webp93";

    private WebpOptimizer() {
    }

    private static final Object CANDADO_ARCHIVOS = new Object();

    /**
     * Semilla por duración: perfil y bitrate ganadores del último sticker
     * de esa duración. Los segmentos de un mismo vídeo se parecen; empezar
     * por el ganador evita recorrer la escalera en cada sticker. La
     * aceptación no cambia (cabe + SSIM + duración exacta) y si la semilla
     * no sirve se recorre la escalera completa como antes.
     */
    // La clave incluye duración, objetivo, calidad mínima y huella del
    // vídeo: cambiar cualquiera invalida la semilla. Y la semilla ya no
    // salta niveles: solo aporta el bitrate de partida cuando la escalera
    // llega a ese nivel, tras probar los niveles mejores. Antes el nivel
    // ganador de un sticker difícil se aceptaba primero en el siguiente
    // sin probar niveles mejores y degradaba creaciones posteriores.
    private static final java.util.concurrent.ConcurrentHashMap<String, double[]>
            SEMILLA_POR_DURACION = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Relación aprendida bytes reales / bytes que el bitrate promete
     * (bitrate·segundos/8), por nivel y duración redondeada. El VP8 en
     * VBR sobrepasa el bitrate en material complejo: con la relación
     * medida en intentos/segmentos anteriores, el bitrate inicial del
     * siguiente nivel o segmento ya nace corregido y se evita el
     * segundo intento de ajuste. Sin datos se usa la complejidad
     * medida de los fotogramas (ver {@link #predecirBitrate}).
     */
    private static final java.util.concurrent.ConcurrentHashMap<String, Double>
            RATIO_POR_NIVEL = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Bitrate inicial predicho para caber en el objetivo en un intento.
     * Con relación aprendida: objetivo·0,97·8/segundos dividido por la
     * relación real medida. Sin ella: la fórmula histórica
     * (objetivo·8·0,90·factor/segundos) reducida según la complejidad
     * temporal medida — material casi estático (complejidad ≈ 0) no
     * cambia; movimiento continuo complejo (≥ 12) baja hasta el 62 %,
     * que es donde el primer intento solía pasarse y costaba un
     * segundo intento completo. La aceptación no cambia: cabe +
     * SSIM + duración exacta, y si queda margen con SSIM bajo el
     * mínimo, el relleno dirigido sigue subiendo la calidad.
     */
    static int predecirBitrate(int objetivoBytes, double segundos,
                               double factorBitrate, double complejidad,
                               double ratioAprendido) {
        double seg = Math.max(0.3, segundos);
        double bps;
        if (ratioAprendido > 0 && Double.isFinite(ratioAprendido)) {
            double ratio = Math.max(0.3, Math.min(3.0, ratioAprendido));
            bps = objetivoBytes * 8.0 * 0.97 / seg / ratio;
        } else {
            double c = Math.max(0, Math.min(1.0, complejidad / 12.0));
            bps = objetivoBytes * 8.0 * 0.90 / seg * factorBitrate
                    / (1.0 + 0.55 * c);
        }
        return (int) Math.round(Math.max(12_000, Math.min(1_200_000, bps)));
    }

    /** Relación real de un intento; se aprende con media móvil. */
    static double ratioDeIntento(int bytes, int bitrate, double segundos) {
        if (bytes <= 0 || bitrate <= 0 || segundos <= 0) return 0;
        double ratio = bytes * 8.0 / (bitrate * segundos);
        return Math.max(0.3, Math.min(3.0, ratio));
    }

    private static void aprenderRatio(int nivel, double segundos,
                                      int bytes, int bitrate) {
        double ratio = ratioDeIntento(bytes, bitrate, segundos);
        if (ratio <= 0) return;
        String clave = nivel + "|" + Math.round(segundos);
        RATIO_POR_NIVEL.merge(clave, ratio,
                (anterior, nuevo) -> anterior * 0.5 + nuevo * 0.5);
    }

    /**
     * Ratio aprendido para este nivel/duración. Antes solo valía la
     * clave exacta nivel|segundos: lo aprendido en 20 s no ayudaba al
     * primer sticker de 5, 10 o 30 s (ni al revés) y esos nacían solo
     * con la complejidad. Ahora, sin clave exacta, se promedia el
     * mismo nivel en otras duraciones —el sobrepaso del VP8 en VBR es
     * del nivel/material, no de la duración— y, si tampoco hay, la
     * misma duración en otros niveles.
     */
    static double elegirRatio(java.util.Map<String, Double> ratios,
                              int nivel, double segundos) {
        long seg = Math.round(segundos);
        Double exacto = ratios.get(nivel + "|" + seg);
        if (exacto != null && exacto > 0) return exacto;
        double sumaNivel = 0;
        int cuentaNivel = 0;
        double sumaDuracion = 0;
        int cuentaDuracion = 0;
        for (java.util.Map.Entry<String, Double> entrada
                : ratios.entrySet()) {
            String clave = entrada.getKey();
            int corte = clave.indexOf('|');
            if (corte <= 0 || entrada.getValue() == null
                    || entrada.getValue() <= 0) {
                continue;
            }
            try {
                int nivelClave = Integer.parseInt(clave.substring(0, corte));
                long segClave = Long.parseLong(clave.substring(corte + 1));
                if (nivelClave == nivel) {
                    sumaNivel += entrada.getValue();
                    cuentaNivel++;
                } else if (segClave == seg) {
                    sumaDuracion += entrada.getValue();
                    cuentaDuracion++;
                }
            } catch (NumberFormatException ignored) {
                // Clave ajena: no aporta ratio.
            }
        }
        if (cuentaNivel > 0) return sumaNivel / cuentaNivel;
        if (cuentaDuracion > 0) return sumaDuracion / cuentaDuracion;
        return 0;
    }

    private static double ratioAprendido(int nivel, double segundos) {
        return elegirRatio(RATIO_POR_NIVEL, nivel, segundos);
    }

    /**
     * Bitrate de semilla ajustado a la complejidad de ESTE segmento.
     * Antes la semilla saltaba la predicción por completo: en tandas
     * de 5/10 s (muchos segmentos) el nivel ganador reutilizaba el
     * bitrate del segmento anterior tal cual, aunque este fuera mucho
     * más complejo (sobrepasaba y costaba un reintento) o mucho más
     * quieto (calidad regalada). Se escala con la misma curva de
     * complejidad de {@link #predecirBitrate}, acotado a 0,60-1,40.
     * Sin complejidad de semilla (semillas antiguas) no se toca.
     */
    static int ajustarBitrateSemilla(double bpsSemilla,
                                     double complejidadSemilla,
                                     double complejidadActual) {
        if (bpsSemilla <= 0 || complejidadSemilla < 0
                || !Double.isFinite(complejidadSemilla)
                || !Double.isFinite(complejidadActual)) {
            return (int) Math.round(Math.max(12_000,
                    Math.min(1_200_000, bpsSemilla)));
        }
        double cs = Math.max(0, Math.min(1.0, complejidadSemilla / 12.0));
        double ca = Math.max(0, Math.min(1.0, complejidadActual / 12.0));
        double factor = (1.0 + 0.55 * cs) / (1.0 + 0.55 * ca);
        factor = Math.max(0.60, Math.min(1.40, factor));
        return (int) Math.round(Math.max(12_000,
                Math.min(1_200_000, bpsSemilla * factor)));
    }

    private static final java.util.concurrent.ConcurrentLinkedQueue<String>
            TRAZAS_PENDIENTES = new java.util.concurrent.ConcurrentLinkedQueue<>();

    private static void trazaArchivo(Context context, String texto) {
        // Encolada: escribir a disco sincronizado en cada intento y
        // desde varios hilos serializaba la creacion en paralelo.
        TRAZAS_PENDIENTES.add(texto);
    }

    /** Rota webp-intentos.log a .1 al pasar de 512 KB (sin fuga). */
    private static File archivoTrazas(Context context) {
        return archivoTrazasEn(context.getFilesDir());
    }

    static File archivoTrazasEn(File carpeta) {
        // Antes esta línea era «File f = archivoTrazas(context);»: el
        // método se llamaba a sí mismo sin condición de parada, así que
        // volcarTrazas() (en el finally de optimizar, con la animación ya
        // creada) recursaba hasta agotar la pila y el usuario veía
        // «stack size 4109KB» abortando toda la creación.
        File f = new File(carpeta, "webp-intentos.log");
        try {
            if (f.isFile() && f.length() > 512 * 1024) {
                File rotado = new File(carpeta, "webp-intentos.log.1");
                if (rotado.exists()) rotado.delete();
                f.renameTo(rotado);
            }
        } catch (RuntimeException ignored) {
        }
        return f;
    }

    private static void volcarTrazas(Context context) {
        String texto;
        StringBuilder sb = new StringBuilder();
        while ((texto = TRAZAS_PENDIENTES.poll()) != null) {
            sb.append(texto).append('\n');
        }
        if (sb.length() == 0) return;
        synchronized (CANDADO_ARCHIVOS) {
            try {
                File f = archivoTrazas(context);
                try (FileOutputStream out = new FileOutputStream(f, true)) {
                    out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception | StackOverflowError ignored) {
                // La traza es diagnóstico: jamás debe tumbar la creación.
            }
        }
    }

    private static void trazaArchivoInterno(Context context, String texto) {
        try {
            File f = archivoTrazas(context);
            try (FileOutputStream out = new FileOutputStream(f, true)) {
                out.write((texto + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception | StackOverflowError ignored) {
        }
    }

    public static final class Ajustes {
        /**
         * Solo true si el usuario eligió expresamente OPTIMIZAR
         * STICKERS (objetivo o personalizado): entonces el objetivo
         * puede ser menor de 499 KB. En creación normal (false) el
         * límite es 499 KB y el motor busca automáticamente la
         * mejor codificación que cabe (bitrate, paleta, FPS y
         * escala) maximizando el SSIM medido, sin quitar audio ni
         * acortar la duración; la creación no falla por calidad:
         * entrega el mejor candidato medido y, si quedó bajo el
         * mínimo fijado, lo dice con cifras en el aviso.
         */
        public boolean optimizarExpreso = false;
        public boolean automatico = true;
        public int objetivoKb = 499;
        public double calidadMinima = CALIDAD_MINIMA_POR_DEFECTO;
        /** Sólopara pruebas o usos avanzados: objetivo en bytes. */
        public int objetivoBytesDirecto = 0;

        public int objetivoBytes() {
            if (objetivoBytesDirecto > 0) return objetivoBytesDirecto;
            int kb = objetivoKb <= 0 ? 499 : objetivoKb;
            return kb * BYTES_POR_KB;
        }

        public String modoLegible() {
            return automatico ? "automático" : "personalizado";
        }
    }

    public static final class Intento {
        public int nivel;
        public String estrategia;
        public int fps;
        public int escala;
        public int paletaBits;
        public boolean diferencial;
        public int bitrate;
        public int bytes;
        public double ssim;
        public double msSsim;
        public double vmaf;
        public boolean bajoObjetivo;
        public boolean calidadSuficiente;
        public long duracionMs;
        public String archivoTemporal;
        /** Complejidad medida de los crudos (-1 si no se midió). */
        public double complejidad = -1;
    }

    public static final class Resultado {
        public File archivo;
        public int bytes;
        public int nivel;
        public String estrategia;
        public int fps;
        public int escala;
        public int paletaBits;
        public boolean diferencial;
        public double ssim;
        public double msSsim;
        public double vmaf;
        public boolean calidadSuficiente;
        /** Aviso en español si no se alcanzó la calidad mínima fijada. */
        public String avisoCalidad = "";
        public boolean medicionReal;
        public int objetivoBytes;
        public long duracionMs;
        public String modo;
        public JSONObject informe;
        public final List<Intento> intentos = new ArrayList<>();
    }

    // ------------------------------------------------------------------
    // Ajustes persistentes
    // ------------------------------------------------------------------

    public static Ajustes leerAjustes(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Ajustes ajustes = new Ajustes();
        ajustes.optimizarExpreso = prefs.getBoolean("optimizarExpreso", false);
        ajustes.automatico = prefs.getBoolean("automatico", true);
        ajustes.objetivoKb = prefs.getInt("objetivoKb", 499);
        ajustes.calidadMinima = prefs.getFloat("calidadMinima",
                (float) CALIDAD_MINIMA_POR_DEFECTO);
        if (ajustes.objetivoKb < 100 || ajustes.objetivoKb > 499) {
            ajustes.objetivoKb = 499;
        }
        if (!Double.isFinite(ajustes.calidadMinima)
                || ajustes.calidadMinima < 0.5 || ajustes.calidadMinima > 0.99) {
            ajustes.calidadMinima = CALIDAD_MINIMA_POR_DEFECTO;
        }
        return ajustes;
    }

    public static void guardarAjustes(Context context, Ajustes ajustes) {
        if (ajustes == null) return;
        SharedPreferences.Editor editor =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        editor.putBoolean("optimizarExpreso", ajustes.optimizarExpreso);
        editor.putBoolean("automatico", ajustes.automatico);
        editor.putInt("objetivoKb", ajustes.objetivoKb);
        editor.putFloat("calidadMinima", (float) ajustes.calidadMinima);
        editor.apply();
    }

    public static JSONObject ultimoInforme(Context context) {
        File archivo = new File(carpetaInformes(context), "ultimo.json");
        if (!archivo.isFile()) return null;
        try {
            String texto = new String(java.nio.file.Files.readAllBytes(archivo.toPath()),
                    StandardCharsets.UTF_8);
            return new JSONObject(texto);
        } catch (Exception e) {
            return null;
        }
    }

    private static File carpetaInformes(Context context) {
        File dir = new File(context.getFilesDir(), "terminal/informes");
        if (!dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    // ------------------------------------------------------------------
    // Motor
    // ------------------------------------------------------------------

    private static final class Perfil {
        int nivel;
        String nombre;
        int fps;
        int escala;
        int paletaBits;
        boolean diferencial;
        double factorBitrate;

        Perfil(int nivel, String nombre, int fps, int escala, int paletaBits,
               boolean diferencial, double factorBitrate) {
            this.nivel = nivel;
            this.nombre = nombre;
            this.fps = fps;
            this.escala = escala;
            this.paletaBits = paletaBits;
            this.diferencial = diferencial;
            this.factorBitrate = factorBitrate;
        }
    }

    /**
     * Niveles del optimizador. El nivel 1 usa toda la calidad posible; los
     * siguientes sólo se prueban si el objetivo no se alcanza con el anterior
     * por debajo del umbral de calidad.
     */
    private static List<Perfil> perfiles() {
        // Escalera fina de mejor a peor: perfiles intermedios de
        // paleta/FPS/escala para que la búsqueda automática encuentre
        // el candidato de mayor SSIM medido que cabe en el límite,
        // sin saltos bruscos de fluidez ni de resolución.
        List<Perfil> lista = new ArrayList<>();
        lista.add(new Perfil(1, "codificación 15 FPS", 15, 512, 8, false, 1.00));
        lista.add(new Perfil(2, "paleta de 7 bits", 15, 512, 7, false, 0.98));
        lista.add(new Perfil(3, "paleta de 6 bits", 15, 512, 6, false, 0.96));
        lista.add(new Perfil(4, "FPS 12 paleta completa", 12, 512, 8, false, 0.96));
        lista.add(new Perfil(5, "FPS 12", 12, 512, 6, false, 0.96));
        lista.add(new Perfil(6, "cuadros diferenciales", 12, 512, 5, true, 0.96));
        lista.add(new Perfil(7, "FPS 10", 10, 512, 6, true, 0.95));
        lista.add(new Perfil(8, "resolución interna 448", 10, 448, 5, true, 0.94));
        lista.add(new Perfil(9, "448 / 8 FPS", 8, 448, 5, true, 0.92));
        lista.add(new Perfil(10, "resolución interna 384", 8, 384, 4, true, 0.90));
        lista.add(new Perfil(11, "384 / 6 FPS", 6, 384, 4, true, 0.88));
        lista.add(new Perfil(12, "modo mínimo 320 / 6 FPS", 6, 320, 4, true, 0.86));
        // Duraciones largas (20/30 s): sin estos niveles el WebP no cabe
        // en 499 KiB (medido con vídeo real).
        lista.add(new Perfil(13, "largo 320 / 5 FPS", 5, 320, 3, true, 0.82));
        lista.add(new Perfil(14, "largo 256 / 5 FPS", 5, 256, 3, true, 0.78));
        lista.add(new Perfil(15, "largo 256 / 4 FPS", 4, 256, 3, true, 0.74));
        lista.add(new Perfil(16, "largo 192 / 4 FPS", 4, 192, 3, true, 0.60));
        lista.add(new Perfil(17, "largo 192 / 3 FPS", 3, 192, 2, true, 0.50));
        lista.add(new Perfil(18, "largo 160 / 2 FPS", 2, 160, 2, true, 0.45));
        lista.add(new Perfil(19, "largo 128 / 2 FPS", 2, 128, 2, true, 0.40));
        lista.add(new Perfil(20, "largo 128 / 1 FPS", 1, 128, 2, true, 0.30));
        lista.add(new Perfil(21, "largo 96 / 1 FPS", 1, 96, 2, true, 0.26));
        lista.add(new Perfil(22, "largo 64 / 1 FPS", 1, 64, 1, true, 0.22));
        return lista;
    }

    public static Resultado optimizar(Context context, File source, long startUs, long endUs,
                                      File salida, Ajustes ajustes,
                                      AnimatedWebpEncoder.Listener listener)
            throws IOException {
        if (source == null || !source.isFile()) {
            throw new IOException("No se encontró el vídeo de origen");
        }
        if (ajustes == null) ajustes = leerAjustes(context);
        int objetivo = Math.max(40 * BYTES_POR_KB, ajustes.objetivoBytes());
        objetivo = Math.min(objetivo, AnimatedWebpEncoder.MAX_BYTES - 2048); // margen EXIF
        double segundos = Math.max(0.3, (endUs - startUs) / 1_000_000.0);
        Resultado resultado = new Resultado();
        resultado.objetivoBytes = objetivo;
        resultado.modo = ajustes.modoLegible();

        File carpeta = salida.getParentFile();
        if (carpeta != null && !carpeta.isDirectory()) carpeta.mkdirs();

        // En duraciones largas los niveles altos nunca caben: se empieza
        // donde hay posibilidad real, sin perder minutos por sticker.
        boolean expreso = ajustes.optimizarExpreso;
        // Búsqueda automática de máxima calidad dentro del límite,
        // también en creación normal: se recorre la escalera de
        // mejor a peor y se elige el candidato que cabe con mayor
        // SSIM medido. En duraciones largas los niveles altos nunca
        // caben: se empieza donde hay posibilidad real.
        int nivelInicial = segundos > 25 ? 13
                : (segundos > 15 ? 9 : 1);
        // Tope de búsqueda por duración: no probar perfiles de
        // duraciones largas en stickers cortos ni al revés.
        int nivelMaximo = segundos > 25 ? 22
                : (segundos > 15 ? 19 : (segundos > 8 ? 14 : 12));
        String claveDuracion = Math.round(segundos) + "|" + objetivo + "|"
                + ajustes.calidadMinima + "|" + source.getAbsolutePath()
                + "|" + source.length() + "|" + source.lastModified();
        double[] semilla = SEMILLA_POR_DURACION.get(claveDuracion);
        // Orden natural de la escalera, de mejor a peor: la semilla no
        // reordena ni salta niveles, solo sugiere bitrate en su nivel.
        java.util.List<Perfil> ordenPerfiles = perfiles();
        // Progreso continuo entre intentos: cada codificación candidata
        // reiniciaba el porcentaje a 0 y la barra global (monotónica) se
        // quedaba estática en el máximo del primer intento mientras se
        // probaban perfiles. Ahora cada intento ocupa la mitad del tramo
        // restante hasta 97: el avance nunca retrocede ni se congela y
        // solo llega a 100 cuando el candidato elegido ya está guardado.
        final int[] intentoGlobal = {0};
        final int[] progresoMaximo = {0};
        final int[] ultimoPercent = {-1};
        AnimatedWebpEncoder.Listener progreso = listener == null ? null
                : (percent, stage) -> {
                    // Un percent que retrocede = nueva codificación candidata.
                    if (percent < ultimoPercent[0]) intentoGlobal[0]++;
                    ultimoPercent[0] = percent;
                    int n = intentoGlobal[0];
                    double base = 97.0 * (1.0 - Math.pow(0.5, n));
                    double tramo = 97.0 * Math.pow(0.5, n + 1);
                    int mapeado = (int) Math.round(
                            base + tramo * Math.max(0, Math.min(100, percent)) / 100.0);
                    synchronized (progresoMaximo) {
                        if (mapeado <= progresoMaximo[0]) return;
                        progresoMaximo[0] = mapeado;
                    }
                    listener.onProgress(mapeado, stage);
                };
        // Cache de fotogramas del segmento: los reintentos de bitrate
        // y los perfiles al mismo FPS reutilizan los YUV exactos.
        final AnimatedWebpEncoder.FrameCache cacheFotogramas =
                new AnimatedWebpEncoder.FrameCache();
        // Si la pila se agota codificando, se reintenta sin caché y el
        // resto de perfiles de este sticker sigue sin caché: un sticker
        // recuperable no aborta la creación entera.
        boolean sinCachePorPila = false;
        try {
        for (Perfil perfil : ordenPerfiles) {
            if (perfil.nivel < nivelInicial) continue;
            if (perfil.nivel > nivelMaximo) break;
            double bps = objetivo * 8.0 * 0.90 / segundos;
            bps = bps * perfil.factorBitrate;
            if (semilla != null && perfil.nivel == (int) semilla[0]
                    && semilla[1] > 0) {
                bps = semilla[1];
            }
            bps = Math.max(12_000, Math.min(1_200_000, bps));
            boolean rellenoHecho = false;
            boolean perfilConCalidad = false;
            boolean codecFalloEnPerfil = false;
            int bytesPrevios = Integer.MAX_VALUE;
            for (int intento = 0; intento < 4; intento++) {
                File temporal = new File(carpeta,
                        salida.getName() + ".n" + perfil.nivel + "." + intento + ".tmp");
                AnimatedWebpEncoder.EncodeOptions opciones =
                        new AnimatedWebpEncoder.EncodeOptions();
                opciones.fps = perfil.fps;
                opciones.scale = perfil.escala;
                opciones.paletteBits = perfil.paletaBits;
                opciones.dropSimilarFrames = perfil.diferencial;
                opciones.bitrate = (int) Math.round(bps);
                // Primer intento de cada nivel, en 5/10/20/30 s por
                // igual: el codificador mide la complejidad de los
                // crudos y predice el bitrate inicial (relación
                // aprendida o complejidad) para caber en un intento en
                // material complejo. Con semilla ya no se salta la
                // predicción: el bitrate ganador del segmento anterior
                // se ajusta a la complejidad de este. Los reintentos
                // ajustan por el tamaño real y no se predicen.
                final boolean conSemilla = semilla != null
                        && perfil.nivel == (int) semilla[0] && semilla[1] > 0;
                if (intento == 0) {
                    final double ratio = ratioAprendido(perfil.nivel, segundos);
                    final int objetivoFinal = objetivo;
                    final double segundosFinal = segundos;
                    final double factorFinal = perfil.factorBitrate;
                    final double bpsSemilla = conSemilla ? semilla[1] : 0;
                    final double complejidadSemilla = conSemilla
                            && semilla.length > 2 ? semilla[2] : -1;
                    opciones.bitratePredictor = (complejidad, fps, escala,
                            paleta) -> conSemilla
                                    ? ajustarBitrateSemilla(bpsSemilla,
                                            complejidadSemilla, complejidad)
                                    : predecirBitrate(objetivoFinal,
                                            segundosFinal, factorFinal,
                                            complejidad, ratio);
                }
                // El optimizador necesita ver el tamaño real aunque supere el
                // límite para poder bajar el bitrate y reintentar.
                opciones.maxBytes = 4_000_000;
                opciones.sampleFrames = 4;
                opciones.cache = sinCachePorPila ? null : cacheFotogramas;
                final Metricas metricas = new Metricas();
                opciones.qualitySink = (indice, referencia, codificada) -> {
                    metricas.agregar(referencia, codificada);
                    referencia.recycle();
                };
                long duracionCandidatoMs = codificarCandidato(context, source,
                        startUs, endUs, temporal, opciones, progreso,
                        cacheFotogramas, perfil.nivel);
                if (opciones.cache == null) sinCachePorPila = true;
                if (duracionCandidatoMs < 0) codecFalloEnPerfil = true;
                if (codecFalloEnPerfil) break;
                Intento registro = new Intento();
                registro.nivel = perfil.nivel;
                registro.estrategia = perfil.nombre;
                registro.fps = perfil.fps;
                registro.escala = perfil.escala;
                registro.paletaBits = perfil.paletaBits;
                registro.diferencial = perfil.diferencial;
                // Bitrate realmente usado (puede ser el predicho).
                registro.bitrate = opciones.bitrate;
                bps = opciones.bitrate;
                registro.bytes = (int) temporal.length();
                registro.complejidad = opciones.complejidadMedida;
                aprenderRatio(perfil.nivel, segundos, registro.bytes,
                        registro.bitrate);
                registro.ssim = metricas.ssim();
                registro.msSsim = metricas.msSsim();
                registro.vmaf = metricas.vmaf();
                registro.bajoObjetivo = registro.bytes <= objetivo;
                registro.calidadSuficiente =
                        registro.ssim >= ajustes.calidadMinima && metricas.hayMedicion;
                registro.duracionMs = duracionCandidatoMs;
                registro.archivoTemporal = temporal.getAbsolutePath();
                // Duración exacta o nada: un candidato que no sume el
                // segmento nominal no puede elegirse.
                if (duracionCandidatoMs
                        != Math.round((endUs - startUs) / 1000.0)) {
                    registro.bajoObjetivo = false;
                }
                resultado.intentos.add(registro);
                trazaArchivo(context, "nivel " + perfil.nivel + " fps "
                        + perfil.fps + " escala " + perfil.escala + " bps "
                        + registro.bitrate + " bytes " + registro.bytes
                        + " ssim " + registro.ssim);

                if (registro.bajoObjetivo) {
                    // Sin atajos por duración: antes en 20/30 s se aceptaba
                    // SSIM >= 0,50 aunque el usuario fijara 0,99.
                    if (registro.calidadSuficiente) {
                        perfilConCalidad = true;
                        break;
                    }
                    // Hay margen de tamaño: se sube la calidad en vez de bajar
                    // de nivel, para no degradar la imagen sin necesidad.
                    // Salto dirigido en un solo intento (antes pasos del
                    // +18 % que podían costar 2-3 codificaciones completas).
                    if (!rellenoHecho && registro.bytes < objetivo * 0.88
                            && bps < 1_150_000) {
                        rellenoHecho = true;
                        double factor = Math.max(1.05, Math.min(2.2,
                                objetivo * 0.97 / Math.max(1, registro.bytes)));
                        bps = Math.min(1_200_000, bps * factor);
                        continue;
                    }
                    // Cabe pero el SSIM quedó bajo el mínimo: un
                    // perfil siguiente (menos FPS/paleta/escala)
                    // puede dar más SSIM por byte dentro del mismo
                    // límite. Se conserva este candidato y se sigue
                    // buscando; al final se elige el mejor medido.
                    break;
                } else {
                    // Estancamiento: bajar el bitrate ya no reduce el
                    // tamaño (mínimo por fotograma del codificador).
                    // Seguir intentando en este nivel solo quema minutos.
                    if (registro.bytes >= bytesPrevios * 0.97) break;
                    bytesPrevios = registro.bytes;
                    if (bps <= 14_000) break;
                    double factor = Math.max(0.45, Math.min(0.85,
                            objetivo * 0.97 / Math.max(1, registro.bytes)));
                    bps = Math.max(12_000, bps * factor);
                }
            }
            if (perfilConCalidad) break;
        }
        } finally {
            cacheFotogramas.liberar();
            volcarTrazas(context);
        }

        Intento mejor = null;
        for (Intento intento : resultado.intentos) {
            if (!intento.bajoObjetivo) continue;
            if (mejor == null || esMejor(intento, mejor)) mejor = intento;
        }
        for (Intento intento : resultado.intentos) {
            if (mejor == null || !intento.archivoTemporal.equals(mejor.archivoTemporal)) {
                new File(intento.archivoTemporal).delete();
            }
        }
        if (mejor == null) {
            if (sinCachePorPila) {
                throw new IOException("No se pudo crear el sticker animado: "
                        + "se agotó la pila de codificación incluso "
                        + "reintentando sin caché y con perfiles menores. "
                        + "Prueba una duración menor o un fragmento más corto.");
            }
            throw new IOException(
                    "No se pudo generar un WebP animado por debajo de "
                            + objetivo + " bytes ni con el perfil menor. "
                            + "Prueba un fragmento más corto.");
        }
        File temporalFinal = new File(mejor.archivoTemporal);
        if (salida.exists()) salida.delete();
        if (!temporalFinal.renameTo(salida)) {
            copiar(temporalFinal, salida);
            temporalFinal.delete();
        }
        if (listener != null) listener.onProgress(100, "creando animación…");
        resultado.archivo = salida;
        resultado.bytes = (int) salida.length();
        resultado.nivel = mejor.nivel;
        resultado.estrategia = mejor.estrategia;
        resultado.fps = mejor.fps;
        resultado.escala = mejor.escala;
        resultado.paletaBits = mejor.paletaBits;
        resultado.diferencial = mejor.diferencial;
        resultado.ssim = mejor.ssim;
        resultado.msSsim = mejor.msSsim;
        resultado.vmaf = mejor.vmaf;
        resultado.calidadSuficiente = mejor.calidadSuficiente;
        if (!mejor.calidadSuficiente) {
            // No se elige en silencio: el aviso viaja en el resultado, en
            // el informe y a la interfaz. El sticker cabe y dura exacto,
            // pero su calidad medida quedó bajo el mínimo fijado.
            resultado.avisoCalidad = "Mejor calidad posible en 499 KB: SSIM "
                    + String.format(java.util.Locale.US, "%.3f", mejor.ssim)
                    + " < " + String.format(java.util.Locale.US, "%.2f",
                            ajustes.calidadMinima)
                    + " en " + Math.round(segundos) + " s ("
                    + mejor.fps + " FPS, " + mejor.escala + " px, "
                    + mejor.bytes + " bytes). Es el máximo medido dentro "
                    + "del límite con el audio íntegro y la duración exacta.";
            trazaArchivo(context, "AVISO " + resultado.avisoCalidad);
        }
        resultado.duracionMs = mejor.duracionMs;
        resultado.medicionReal = mejor.ssim > 0;
        // La semilla guarda también la complejidad del segmento
        // ganador para ajustar su bitrate al siguiente segmento.
        SEMILLA_POR_DURACION.put(claveDuracion,
                new double[]{mejor.nivel, mejor.bitrate, mejor.complejidad});
        resultado.informe = construirInforme(resultado);
        guardarInforme(context, resultado.informe);
        return resultado;
    }

    /**
     * Codifica un candidato con recuperación acotada. Devuelve la duración
     * real en ms, o -1 si este perfil debe abandonarse para probar el
     * siguiente (menor). Un StackOverflowError ya no sube tal cual
     * («stack size 4109KB» abortando todo): al desenrollarse la pila se
     * reintenta una vez sin caché de fotogramas y, si aun así falla, se
     * baja de perfil. IOException se propaga como antes.
     */
    private static long codificarCandidato(Context context, File source,
            long startUs, long endUs, File temporal,
            AnimatedWebpEncoder.EncodeOptions opciones,
            AnimatedWebpEncoder.Listener progreso,
            AnimatedWebpEncoder.FrameCache cache, int nivel)
            throws IOException {
        try {
            return AnimatedWebpEncoder.encode(context, source, startUs,
                    endUs, temporal, opciones, progreso);
        } catch (StackOverflowError e) {
            return reintentarSinCache(context, source, startUs, endUs,
                    temporal, opciones, progreso, cache, nivel);
        } catch (IOException e) {
            temporal.delete();
            throw e;
        } catch (IllegalStateException e) {
            trazaArchivo(context, "codec nivel " + nivel + " " + e + " "
                    + java.util.Arrays.toString(e.getStackTrace()));
            // Códec liberado por el sistema a mitad de codificación
            // (medido en emulador a 30 s): un reintento controlado
            // con códecs nuevos, nunca dar el sticker por perdido.
            temporal.delete();
            try { Thread.sleep(600); } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            try {
                return AnimatedWebpEncoder.encode(context, source, startUs,
                        endUs, temporal, opciones, progreso);
            } catch (StackOverflowError e2) {
                return reintentarSinCache(context, source, startUs, endUs,
                        temporal, opciones, progreso, cache, nivel);
            } catch (IllegalStateException e2) {
                temporal.delete();
                // Este nivel hace fallar al códec de forma determinista en
                // algunos inicios (medido a 30 s): se abandona el nivel y
                // se prueba el siguiente, nunca se da el sticker por perdido.
                return -1L;
            }
        }
    }

    /** Reintento único sin caché tras agotar la pila; -1 = bajar de perfil. */
    private static long reintentarSinCache(Context context, File source,
            long startUs, long endUs, File temporal,
            AnimatedWebpEncoder.EncodeOptions opciones,
            AnimatedWebpEncoder.Listener progreso,
            AnimatedWebpEncoder.FrameCache cache, int nivel)
            throws IOException {
        trazaArchivo(context, "pila agotada en nivel " + nivel
                + "; reintento sin caché de fotogramas");
        temporal.delete();
        if (cache != null) cache.liberar();
        opciones.cache = null;
        try {
            return AnimatedWebpEncoder.encode(context, source, startUs,
                    endUs, temporal, opciones, progreso);
        } catch (StackOverflowError | IllegalStateException e) {
            temporal.delete();
            return -1L;
        }
    }

    /** Puntuación de un candidato que cabe: MS-SSIM medido más un
     * pequeño bonus de fluidez/resolución, para no cambiar 15 FPS
     * 512×512 por una ganancia de SSIM insignificante a 5 FPS. */
    static double puntaje(Intento intento) {
        double bonus = intento.fps >= 12 ? 0.010
                : (intento.fps >= 8 ? 0.005 : 0.0);
        if (intento.escala >= 512) bonus += 0.005;
        else if (intento.escala >= 448) bonus += 0.002;
        return intento.msSsim + bonus;
    }

    private static boolean esMejor(Intento candidato, Intento actual) {
        if (candidato.calidadSuficiente != actual.calidadSuficiente) {
            return candidato.calidadSuficiente;
        }
        double diferencia = puntaje(candidato) - puntaje(actual);
        if (Math.abs(diferencia) > 0.002) return diferencia > 0;
        return candidato.nivel < actual.nivel;
    }

    private static JSONObject construirInforme(Resultado resultado) throws IOException {
        try {
            JSONObject raiz = new JSONObject();
            raiz.put("version", "9.3");
            raiz.put("modo", resultado.modo);
            raiz.put("objetivoBytes", resultado.objetivoBytes);
            raiz.put("objetivoKb", Math.round(resultado.objetivoBytes / 1024.0));
            raiz.put("elegido", new JSONObject()
                    .put("nivel", resultado.nivel)
                    .put("estrategia", resultado.estrategia)
                    .put("fps", resultado.fps)
                    .put("resolucionInterna", resultado.escala)
                    .put("paletaBits", resultado.paletaBits)
                    .put("cuadrosDiferenciales", resultado.diferencial)
                    .put("bytes", resultado.bytes)
                    .put("ssim", redondear(resultado.ssim))
                    .put("msSsim", redondear(resultado.msSsim))
                    .put("vmafEstimado", redondear(resultado.vmaf))
                    .put("calidadSuficiente", resultado.calidadSuficiente)
                    .put("avisoCalidad", resultado.avisoCalidad)
                    .put("medicionReal", resultado.medicionReal));
            JSONArray intentos = new JSONArray();
            for (Intento intento : resultado.intentos) {
                intentos.put(new JSONObject()
                        .put("nivel", intento.nivel)
                        .put("estrategia", intento.estrategia)
                        .put("fps", intento.fps)
                        .put("resolucionInterna", intento.escala)
                        .put("paletaBits", intento.paletaBits)
                        .put("cuadrosDiferenciales", intento.diferencial)
                        .put("bitrate", intento.bitrate)
                        .put("bytes", intento.bytes)
                        .put("bajoObjetivo", intento.bajoObjetivo)
                        .put("ssim", redondear(intento.ssim))
                        .put("msSsim", redondear(intento.msSsim))
                        .put("vmafEstimado", redondear(intento.vmaf))
                        .put("calidadSuficiente", intento.calidadSuficiente));
            }
            raiz.put("intentos", intentos);
            raiz.put("nota",
                    "SSIM/MS-SSIM medidos sobre fotogramas decodificados; VMAF es una "
                            + "estimación a partir de MS-SSIM. Los metadatos del muxer son "
                            + "mínimos (VP8X/ANIM/ANMF), sin EXIF ni ICC que recortar.");
            return raiz;
        } catch (org.json.JSONException e) {
            throw new IOException("No se pudo construir el informe del optimizador", e);
        }
    }

    private static double redondear(double valor) {
        return Math.round(valor * 10000.0) / 10000.0;
    }

    private static void guardarInforme(Context context, JSONObject informe) {
        synchronized (CANDADO_ARCHIVOS) {
            guardarInformeInterno(context, informe);
        }
    }

    private static void guardarInformeInterno(Context context,
                                               JSONObject informe) {
        try {
            File dir = carpetaInformes(context);
            String texto = informe.toString(2);
            // Solo el último informe: antes cada sticker dejaba un
            // JSON nuevo para siempre (fuga de disco progresiva).
            File[] viejos = dir.listFiles();
            if (viejos != null) {
                for (File viejo : viejos) {
                    if (viejo.isFile()
                            && viejo.getName().startsWith("webp-93-")
                            && viejo.getName().endsWith(".json")) {
                        viejo.delete();
                    }
                }
            }
            File ultimo = new File(dir, "ultimo.json");
            try (FileOutputStream out = new FileOutputStream(ultimo)) {
                out.write(texto.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
            // El informe es informativo; nunca debe romper la creación del pack.
        }
    }

    private static void copiar(File origen, File destino) throws IOException {
        try (java.io.InputStream in = new java.io.FileInputStream(origen);
             FileOutputStream out = new FileOutputStream(destino)) {
            byte[] buffer = new byte[32 * 1024];
            int leido;
            while ((leido = in.read(buffer)) > 0) out.write(buffer, 0, leido);
        }
    }

    // ------------------------------------------------------------------
    // Métricas de calidad
    // ------------------------------------------------------------------

    private static final class Metricas {
        double sumaSsim;
        double sumaMsSsim;
        int muestras;
        boolean hayMedicion;

        void agregar(Bitmap referencia, Bitmap codificada) {
            if (referencia == null || codificada == null) return;
            double ssim = Calidad.ssim(referencia, codificada);
            double ms = Calidad.msSsim(referencia, codificada);
            sumaSsim += ssim;
            sumaMsSsim += ms;
            muestras++;
            hayMedicion = true;
        }

        double ssim() {
            return muestras == 0 ? 0 : sumaSsim / muestras;
        }

        double msSsim() {
            return muestras == 0 ? 0 : sumaMsSsim / muestras;
        }

        double vmaf() {
            return Calidad.vmafEstimado(msSsim());
        }
    }

    static final class Calidad {
        private static final double C1 = 6.5025;    // (0.01*255)^2
        private static final double C2 = 58.5225;   // (0.03*255)^2
        private static final double[] PESOS_MS =
                {0.0448, 0.2856, 0.3001, 0.2363, 0.1333};

        static double ssim(Bitmap a, Bitmap b) {
            int ancho = Math.min(a.getWidth(), b.getWidth());
            int alto = Math.min(a.getHeight(), b.getHeight());
            if (ancho < 8 || alto < 8) return 0;
            int[] pa = new int[ancho * alto];
            int[] pb = new int[ancho * alto];
            a.getPixels(pa, 0, ancho, 0, 0, ancho, alto);
            b.getPixels(pb, 0, ancho, 0, 0, ancho, alto);
            int bloque = 8;
            double total = 0;
            int cuenta = 0;
            for (int y = 0; y + bloque <= alto; y += bloque) {
                for (int x = 0; x + bloque <= ancho; x += bloque) {
                    // SSIM de luminancia Y de crominancia (Cb/Cr): solo
                    // luma no detectaba el color desplazado del
                    // optimizador al bajar la resolución interna.
                    double[][] suma = new double[3][5];
                    for (int j = 0; j < bloque; j++) {
                        int fila = (y + j) * ancho + x;
                        for (int i = 0; i < bloque; i++) {
                            double[] ca = canales(pa[fila + i]);
                            double[] cb = canales(pb[fila + i]);
                            for (int c = 0; c < 3; c++) {
                                suma[c][0] += ca[c];
                                suma[c][1] += cb[c];
                                suma[c][2] += ca[c] * ca[c];
                                suma[c][3] += cb[c] * cb[c];
                                suma[c][4] += ca[c] * cb[c];
                            }
                        }
                    }
                    double n = bloque * bloque;
                    double[] pesos = {0.5, 0.25, 0.25};
                    double s = 0;
                    for (int c = 0; c < 3; c++) {
                        double mx = suma[c][0] / n;
                        double my = suma[c][1] / n;
                        double vx = suma[c][2] / n - mx * mx;
                        double vy = suma[c][3] / n - my * my;
                        double cov = suma[c][4] / n - mx * my;
                        double sc = ((2 * mx * my + C1) * (2 * cov + C2))
                                / ((mx * mx + my * my + C1)
                                        * (vx + vy + C2));
                        s += pesos[c] * Math.max(-1, Math.min(1, sc));
                    }
                    total += Math.max(-1, Math.min(1, s));
                    cuenta++;
                }
            }
            return cuenta == 0 ? 0 : total / cuenta;
        }

        static double msSsim(Bitmap a, Bitmap b) {
            double producto = 1;
            Bitmap x = a;
            Bitmap y = b;
            for (int escala = 0; escala < PESOS_MS.length; escala++) {
                double s = Math.max(0.0001, ssim(x, y));
                producto *= Math.pow(s, PESOS_MS[escala]);
                if (escala < PESOS_MS.length - 1) {
                    int ancho = Math.max(8, x.getWidth() / 2);
                    int alto = Math.max(8, x.getHeight() / 2);
                    Bitmap nx = Bitmap.createScaledBitmap(x, ancho, alto, true);
                    Bitmap ny = Bitmap.createScaledBitmap(y, ancho, alto, true);
                    if (x != a) x.recycle();
                    if (y != b) y.recycle();
                    x = nx;
                    y = ny;
                }
            }
            if (x != a) x.recycle();
            if (y != b) y.recycle();
            return producto;
        }

        static double vmafEstimado(double msSsim) {
            double v = Math.max(0, Math.min(1, msSsim));
            return Math.max(0, Math.min(100, 100.0 * Math.pow(v, 2.5)));
        }

        /** Y, Cb y Cr (0..255 aprox.) de un píxel ARGB. */
        private static double[] canales(int argb) {
            int r = (argb >> 16) & 0xFF;
            int g = (argb >> 8) & 0xFF;
            int b = argb & 0xFF;
            double y = 0.299 * r + 0.587 * g + 0.114 * b;
            double cb = 128 + (b - y) * 0.564;
            double cr = 128 + (r - y) * 0.713;
            return new double[]{y, cb, cr};
        }
    }
}
