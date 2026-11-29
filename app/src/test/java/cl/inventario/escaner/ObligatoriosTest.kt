package cl.inventario.escaner

import org.junit.Assert.assertEquals
import org.junit.Test

/** Series obligatorias: POS/SSCO, pantalla, impresora, gaveta y scanner. */
class ObligatoriosTest {
    private fun caja(tipo: String, piezas: Map<String, Pieza>, fotosSeries: Map<String, String> = emptyMap()) = Caja(
        id = 1, fecha = "", cliente = "", tienda = "", direccion = "", region = "", tipo = tipo, ubicacion = "",
        piezas = piezas, notas = "", fotosSeries = fotosSeries,
    )

    @Test
    fun faltantes() {
        // POS vacío: faltan las 5.
        assertEquals(listOf("POS", "Pantalla", "Impresora", "Gaveta", "Scanner"), Caja.faltantes(caja(Caja.POS, emptyMap())))
        // Serie escrita, «No presente» o foto de la serie cuentan como completo; el scanner puede ser cualquiera de los dos.
        val c = caja(
            Caja.POS,
            mapOf(Caja.PRINCIPAL to Pieza("TCx700", "S1"), "Pantalla" to Pieza("", Caja.NO_PRESENTE), "Scanner de mesón" to Pieza("", "X9")),
            mapOf("Impresora|serie" to "f.jpg"),
        )
        assertEquals(listOf("Gaveta"), Caja.faltantes(c))
        // El modelo solo no basta.
        // «Ilegible» y «No presente» no son series reales (no se avisan como repetidas).
        org.junit.Assert.assertFalse(Caja.esSerieReal("ILEGIBLE"))
        org.junit.Assert.assertFalse(Caja.esSerieReal("No presente"))
        org.junit.Assert.assertTrue(Caja.esSerieReal("41A2B3C"))
        assertEquals(listOf("SSCO", "Pantalla", "Impresora", "Scanner"), Caja.faltantes(caja(Caja.SSCO, mapOf(Caja.PRINCIPAL to Pieza("SS90", "")))))
    }
}
