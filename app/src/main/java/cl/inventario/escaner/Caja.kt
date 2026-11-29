package cl.inventario.escaner

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Modelo y número de serie de un componente de la caja (pantalla, impresora…). */
data class Pieza(val modelo: String = "", val serie: String = "") {
    fun vacia() = modelo.isBlank() && serie.isBlank()
}

/** Una caja (POS o SSCO) con todos sus componentes: es una fila del Excel. */
data class Caja(
    val id: Long,
    val fecha: String,
    val cliente: String,
    val tienda: String,
    val direccion: String,
    val region: String,
    val tipo: String,
    val ubicacion: String,
    val numeroPos: String = "",
    val piezas: Map<String, Pieza>,
    val notas: String,
    /** Observación de cómo quedó el POS. */
    val estado: String = "",
    /** Fotos del POS: clave de [FOTOS_POS] → nombre del archivo guardado. */
    val fotos: Map<String, String> = emptyMap(),
    /** «Retiro» o «Instalación». */
    val trabajo: String = "",
    /** Fotos usadas para leer modelo y serie: «componente|campo» → archivo. No van al Excel; se envían aparte. */
    val fotosSeries: Map<String, String> = emptyMap(),
) {
    fun pieza(nombre: String) = piezas[nombre] ?: Pieza()

    /** Columnas en el mismo orden que la planilla Excel ([columnasFoto] = cuántas columnas de foto tiene la hoja). */
    fun comoFila(numero: Int, columnasFoto: Int = FOTOS_POS.size): List<String> {
        val f = mutableListOf(numero.toString(), fecha, trabajo, cliente, tienda, direccion, region, tipo, ubicacion, numeroPos)
        for (c in COMPONENTES) {
            f.add(pieza(c).modelo)
            f.add(pieza(c).serie)
        }
        f.add(notas)
        f.add(estado)
        // Las fotos van como imágenes encima de estas celdas; el texto queda en blanco.
        repeat(columnasFoto) { f.add("") }
        return f
    }

    companion object {
        const val POS = "POS"
        const val SSCO = "SSCO"
        const val RETIRO = "Retiro"
        const val INSTALACION = "Instalación"

        /** Todas las fotos posibles de una caja: clave → nombre para la pantalla y el Excel. */
        val FOTOS_POS = listOf(
            "foto_serie" to "Serie del POS",
            "foto_equipo" to "Cómo quedó el equipo",
            "foto_lugar" to "Dónde quedó el equipo",
            "foto_cableado" to "Cableado del POS",
            "foto_boleta" to "Boleta POS certificado",
            "foto_adicional" to "Adicional",
        )

        /** Texto para una serie que el equipo no tiene: cuenta como campo completo. */
        const val NO_PRESENTE = "No presente"

        /** Textos que no son una serie real («Ilegible», «No presente»…): no se revisan como series repetidas. */
        private val SIN_SERIE = setOf("nopresente", "ilegible", "sinserie", "notiene", "na", "sn", "")

        fun esSerieReal(serie: String) = serie.lowercase().filter { it.isLetterOrDigit() } !in SIN_SERIE

        /**
         * Series obligatorias: POS/SSCO, pantalla, impresora, gaveta y scanner (cualquiera de los dos).
         * Solo se piden las que corresponden al tipo de caja (el SSCO no tiene gaveta).
         */
        val OBLIGATORIOS: List<Pair<String, List<String>>> by lazy {
            listOf(
            PRINCIPAL to listOf(PRINCIPAL),
            "Pantalla" to listOf("Pantalla"),
            "Impresora" to listOf("Impresora"),
            "Gaveta" to listOf("Gaveta"),
            "Scanner" to listOf("Scanner de mano", "Scanner de mesón"),
            )
        }

        fun esObligatorio(componente: String) = OBLIGATORIOS.any { componente in it.second }

        /** Series obligatorias que faltan: sin texto (ni «No presente») y sin foto de la serie. */
        fun faltantes(c: Caja): List<String> {
            val delTipo = POR_TIPO[c.tipo] ?: COMPONENTES
            return OBLIGATORIOS.filter { (_, comps) -> comps.any { it in delTipo } }
                .filter { (_, comps) -> comps.none { comp -> c.pieza(comp).serie.isNotBlank() || c.fotosSeries.containsKey("$comp|serie") } }
                .map { (nombre, _) -> etiqueta(nombre, c.tipo) }
        }

        /** Fotos que se piden según el trabajo. */
        fun fotosDe(trabajo: String): List<Pair<String, String>> {
            val claves = when (trabajo) {
                RETIRO -> listOf("foto_equipo", "foto_lugar", "foto_adicional")
                INSTALACION -> listOf("foto_serie", "foto_equipo", "foto_cableado", "foto_boleta", "foto_adicional")
                else -> FOTOS_POS.map { it.first }
            }
            return claves.map { k -> FOTOS_POS.first { it.first == k } }
        }

        fun nombreFoto(k: String) = FOTOS_POS.firstOrNull { it.first == k }?.second ?: k

        /** Orden de las columnas en el Excel (todas las cajas usan las mismas columnas). */
        /** El propio equipo POS o SSCO; en pantalla se muestra con el nombre del tipo de caja. */
        const val PRINCIPAL = "POS/SSCO"

        val COMPONENTES = listOf(
            PRINCIPAL, "Pantalla", "Segunda pantalla", "Impresora", "Gaveta", "Teclado", "Scanner de mano", "Scanner de mesón",
        )

        /** Componentes que se piden según el tipo de caja. */
        val POR_TIPO = mapOf(
            POS to COMPONENTES,
            SSCO to listOf(PRINCIPAL, "Pantalla", "Impresora", "Scanner de mesón", "Scanner de mano"),
        )

        /** Nombre que se ve en pantalla: el componente principal se llama como el tipo de caja. */
        fun etiqueta(nombre: String, tipo: String) = if (nombre == PRINCIPAL) tipo.ifEmpty { PRINCIPAL } else nombre

        /** Ancho (en caracteres) de las columnas con fotos en el Excel. */
        const val ANCHO_COLUMNA_FOTO = 30

        /** Índice de la primera columna de fotos en el Excel (las fotos van al final). */
        val PRIMERA_COLUMNA_FOTO: Int get() = ENCABEZADO.size - FOTOS_POS.size

        /** Encabezado de una hoja con las columnas de foto [fotos]. */
        fun encabezado(fotos: List<Pair<String, String>>) = ENCABEZADO.take(PRIMERA_COLUMNA_FOTO) + fotos.map { "Foto: ${it.second}" }

        fun anchos(columnasFoto: Int) = ANCHOS.take(PRIMERA_COLUMNA_FOTO) + List(columnasFoto) { ANCHO_COLUMNA_FOTO }

        val ENCABEZADO: List<String> by lazy {
            val e = mutableListOf("N°", "Fecha", "Trabajo", "Cliente", "N° Tienda", "Dirección", "Región", "Tipo", "Ubicación POS", "N° POS")
            for (c in COMPONENTES) {
                e.add("$c - Modelo")
                e.add("$c - Serie")
            }
            e.add("Notas")
            e.add("Estado POS")
            FOTOS_POS.forEach { (_, nombre) -> e.add("Foto: $nombre") }
            e
        }

        val ANCHOS: List<Int> by lazy {
            val a = mutableListOf(6, 12, 12, 16, 11, 34, 26, 8, 14, 9)
            repeat(COMPONENTES.size) { a.add(20); a.add(20) }
            a.add(30)
            a.add(34)
            repeat(FOTOS_POS.size) { a.add(ANCHO_COLUMNA_FOTO) }
            a
        }
    }
}

/** Guarda la planilla en el propio teléfono. */
class Almacen(context: Context) {
    private val prefs = context.getSharedPreferences("datos", Context.MODE_PRIVATE)

    fun cargar(): MutableList<Caja> {
        val texto = prefs.getString("cajas", null)
        if (texto == null) {
            // Datos de la versión anterior (una fila por equipo): se convierten una sola vez.
            val viejas = prefs.getString("filas", null) ?: return mutableListOf()
            val convertidas = convertirViejas(viejas)
            guardar(convertidas)
            return convertidas
        }
        val lista = mutableListOf<Caja>()
        try {
            val arr = JSONArray(texto)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val piezas = mutableMapOf<String, Pieza>()
                o.optJSONObject("piezas")?.let { p ->
                    for (k in p.keys()) {
                        val x = p.getJSONObject(k)
                        piezas[k] = Pieza(x.optString("modelo"), x.optString("serie"))
                    }
                }
                lista.add(
                    Caja(
                        id = o.optLong("id"),
                        fecha = o.optString("fecha"),
                        cliente = o.optString("cliente"),
                        tienda = o.optString("tienda"),
                        direccion = o.optString("direccion"),
                        region = o.optString("region"),
                        tipo = o.optString("tipo"),
                        ubicacion = o.optString("ubicacion"),
                        numeroPos = o.optString("numeroPos"),
                        piezas = piezas,
                        notas = o.optString("notas"),
                        estado = o.optString("estado"),
                        fotos = migrarFotos(
                            o.optJSONObject("fotos")?.let { f -> f.keys().asSequence().associateWith { k -> f.optString(k) } }
                                ?: emptyMap(),
                        ),
                        trabajo = o.optString("trabajo"),
                        fotosSeries = o.optJSONObject("fotosSeries")?.let { f -> f.keys().asSequence().associateWith { k -> f.optString(k) } }
                            ?: emptyMap(),
                    )
                )
            }
        } catch (_: Exception) {
        }
        return lista
    }

    fun guardar(lista: List<Caja>) {
        val arr = JSONArray()
        for (c in lista) {
            val piezas = JSONObject()
            c.piezas.filterValues { !it.vacia() }.forEach { (k, v) ->
                piezas.put(k, JSONObject().put("modelo", v.modelo).put("serie", v.serie))
            }
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("fecha", c.fecha)
                    .put("cliente", c.cliente)
                    .put("tienda", c.tienda)
                    .put("direccion", c.direccion)
                    .put("region", c.region)
                    .put("tipo", c.tipo)
                    .put("ubicacion", c.ubicacion)
                    .put("numeroPos", c.numeroPos)
                    .put("piezas", piezas)
                    .put("notas", c.notas)
                    .put("estado", c.estado)
                    .put("fotos", JSONObject(c.fotos))
                    .put("trabajo", c.trabajo)
                    .put("fotosSeries", JSONObject(c.fotosSeries))
            )
        }
        prefs.edit().putString("cajas", arr.toString()).apply()
    }

    /** Fotos guardadas con la versión anterior: se pasan a los 5 espacios nuevos cuando corresponde. */
    private fun migrarFotos(viejas: Map<String, String>): Map<String, String> {
        val validas = Caja.FOTOS_POS.map { it.first }.toSet()
        val r = viejas.filterKeys { it in validas }.toMutableMap()
        val equivalencias = mapOf(
            "${Caja.PRINCIPAL}|serie" to "foto_serie",
            "estado" to "foto_equipo",
            "notas" to "foto_adicional",
        )
        for ((vieja, nueva) in equivalencias) viejas[vieja]?.let { r.putIfAbsent(nueva, it) }
        return r
    }

    private fun convertirViejas(texto: String): MutableList<Caja> {
        val lista = mutableListOf<Caja>()
        try {
            val arr = JSONArray(texto)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                lista.add(
                    Convertidor.desdeFilaVieja(
                        id = o.optLong("id"), fecha = o.optString("fecha"), cliente = o.optString("cliente"),
                        tienda = o.optString("tienda"), direccion = o.optString("direccion"), region = o.optString("region"),
                        tipoEquipo = o.optString("tipo"), modelo = o.optString("modelo"), serie = o.optString("serie"),
                        ubicacion = o.optString("ubicacion"), notas = o.optString("notas"),
                    )
                )
            }
        } catch (_: Exception) {
        }
        return lista
    }

    /** Datos de la tienda que se mantienen entre una caja y otra. */
    fun leerTienda(clave: String): String = prefs.getString("tienda_$clave", "") ?: ""
    fun guardarTienda(valores: Map<String, String>) {
        val ed = prefs.edit()
        valores.forEach { (k, v) -> ed.putString("tienda_$k", v) }
        ed.apply()
    }
}

/** Convierte una fila del formato anterior (un equipo por fila) en una caja con un solo componente. */
object Convertidor {
    fun desdeFilaVieja(
        id: Long, fecha: String, cliente: String, tienda: String, direccion: String, region: String,
        tipoEquipo: String, modelo: String, serie: String, ubicacion: String, notas: String, numeroPos: String = "",
    ): Caja {
        val comp = Caja.COMPONENTES.firstOrNull { it.equals(tipoEquipo.trim(), ignoreCase = true) }
        val esTipoCaja = tipoEquipo.trim().equals(Caja.SSCO, true) || tipoEquipo.trim().equals(Caja.POS, true)
        val piezas = mutableMapOf<String, Pieza>()
        var notasFinal = notas
        when {
            comp != null -> piezas[comp] = Pieza(modelo, serie)
            esTipoCaja -> piezas[Caja.PRINCIPAL] = Pieza(modelo, serie)
            modelo.isNotBlank() || serie.isNotBlank() -> {
                val extra = listOf(tipoEquipo, modelo.takeIf { it.isNotBlank() }?.let { "Mod: $it" }, serie.takeIf { it.isNotBlank() }?.let { "S/N: $it" })
                    .filterNotNull().filter { it.isNotBlank() }.joinToString(" ")
                notasFinal = listOf(notas, extra).filter { it.isNotBlank() }.joinToString(" · ")
            }
        }
        return Caja(
            id = id, fecha = fecha, cliente = cliente, tienda = tienda, direccion = direccion, region = region,
            tipo = if (tipoEquipo.trim().equals(Caja.SSCO, true)) Caja.SSCO else Caja.POS,
            ubicacion = ubicacion, numeroPos = numeroPos, piezas = piezas, notas = notasFinal,
        )
    }
}

/** Arma las pestañas del Excel del inventario: una para Retiro y otra para Instalación. */
object ExcelInventario {

    fun textoCaja(c: Caja): String = listOf(
        c.tipo + (c.numeroPos.takeIf { it.isNotEmpty() }?.let { " N° $it" } ?: ""),
        c.ubicacion,
        listOf(c.cliente, c.tienda).filter { it.isNotEmpty() }.joinToString(" "),
    ).filter { it.isNotBlank() }.joinToString(" · ")

    /**
     * Pestañas «Retiro» e «Instalación» (siempre las dos, aunque una esté vacía).
     * Si hay cajas antiguas sin trabajo, van a una tercera pestaña «Sin trabajo».
     * [archivoFoto] entrega el archivo de cada foto guardada.
     */
    /**
     * Columnas de foto de una pestaña: las del trabajo y, si alguna caja trae otra foto
     * (por ejemplo, de una versión anterior), también esa para no perderla.
     */
    fun columnasFoto(trabajo: String, cajas: List<Caja>): List<Pair<String, String>> {
        val base = Caja.fotosDe(trabajo)
        val extra = Caja.FOTOS_POS.filter { f -> f !in base && cajas.any { it.fotos.containsKey(f.first) } }
        return base + extra
    }

    /** Encabezado de las columnas con la foto de la serie de cada componente. */
    const val PREFIJO_SERIE = "Foto serie: "

    /** Componentes que tienen foto de serie en alguna caja de la pestaña (en el orden de la caja). */
    fun columnasSerie(cajas: List<Caja>): List<String> =
        Caja.COMPONENTES.filter { comp -> cajas.any { it.fotosSeries.containsKey("$comp|serie") } }

    fun hojas(cajas: List<Caja>, archivoFoto: (String) -> java.io.File): List<XlsxWriter.Hoja> {
        val grupos = linkedMapOf(
            Caja.RETIRO to cajas.filter { it.trabajo == Caja.RETIRO },
            Caja.INSTALACION to cajas.filter { it.trabajo == Caja.INSTALACION },
        )
        val otras = cajas.filter { it.trabajo != Caja.RETIRO && it.trabajo != Caja.INSTALACION }
        if (otras.isNotEmpty()) grupos["Sin trabajo"] = otras

        return grupos.map { (nombre, lista) ->
            val columnas = columnasFoto(nombre, lista)
            val series = columnasSerie(lista)
            val fotos = mutableListOf<XlsxWriter.FotoCelda>()
            lista.forEachIndexed { i, c ->
                columnas.forEachIndexed { j, (k, titulo) ->
                    val f = c.fotos[k] ?: return@forEachIndexed
                    fotos.add(XlsxWriter.FotoCelda(i, Caja.PRIMERA_COLUMNA_FOTO + j, archivoFoto(f), "$titulo · ${textoCaja(c)}"))
                }
                // Fotos de la serie de cada componente, en columnas «Foto serie: …» después de las del POS.
                series.forEachIndexed { j, comp ->
                    val f = c.fotosSeries["$comp|serie"] ?: return@forEachIndexed
                    fotos.add(XlsxWriter.FotoCelda(i, Caja.PRIMERA_COLUMNA_FOTO + columnas.size + j, archivoFoto(f),
                        "Serie ${Caja.etiqueta(comp, c.tipo)}: ${c.pieza(comp).serie} · ${textoCaja(c)}"))
                }
            }
            val total = columnas.size + series.size
            XlsxWriter.Hoja(
                nombre, Caja.encabezado(columnas) + series.map { "$PREFIJO_SERIE$it" }, lista.mapIndexed { i, c -> c.comoFila(i + 1, total) },
                Caja.anchos(total), fotos,
            )
        }
    }
}
